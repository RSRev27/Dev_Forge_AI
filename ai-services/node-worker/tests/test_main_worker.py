import asyncio

from fastapi.testclient import TestClient

import app.main as worker_main
from app.models import RunOnceResponse, TaskResponse, WorkerNode


def make_worker() -> WorkerNode:
    return WorkerNode(
        id="worker-1",
        name="worker",
        host="localhost",
        port=8001,
        cpuCores=4,
        ramGb=8,
        gpu="NONE",
        vramGb=0,
        supportedModels=["llama3.2"],
        currentLoad=0,
        maxConcurrentTasks=1,
        status="ONLINE",
    )


def make_task(status: str = "ASSIGNED") -> TaskResponse:
    return TaskResponse(
        id="task-1",
        prompt="Explain Spring Boot",
        taskType="CHAT",
        requestedModel="llama3.2",
        conversationId="conversation-1",
        conversationMode="NEW_CHAT",
        assignedWorkerId="worker-1",
        status=status,
    )


def test_register_worker_endpoint_uses_backend_registration(monkeypatch) -> None:
    async def fake_register_worker():
        return make_worker()

    monkeypatch.setattr(worker_main, "register_worker_with_backend", fake_register_worker)
    client = TestClient(worker_main.app)

    response = client.post("/worker/register")

    assert response.status_code == 200
    assert response.json()["id"] == "worker-1"


def test_run_once_endpoint_returns_processing_result(monkeypatch) -> None:
    async def fake_process_one_task(node_id: str):
        return RunOnceResponse(
            status="COMPLETED",
            message=f"processed by {node_id}",
            taskId="task-1",
            taskStatus="COMPLETED",
        )

    monkeypatch.setattr(worker_main, "process_one_task_for_node", fake_process_one_task)
    client = TestClient(worker_main.app)

    response = client.post("/worker/run-once/worker-1")

    assert response.status_code == 200
    assert response.json()["status"] == "COMPLETED"


def test_status_and_execution_history_endpoints() -> None:
    worker_main.worker_id = "worker-1"
    worker_main.worker_last_status = "IDLE"
    worker_main.worker_last_message = "No queued task available."
    worker_main.worker_last_task_id = None
    worker_main.worker_execution_history.clear()

    client = TestClient(worker_main.app)
    status_response = client.get("/worker/status/worker-1")
    history_response = client.get("/worker/executions")

    assert status_response.status_code == 200
    assert status_response.json()["running"] is True
    assert history_response.status_code == 200
    assert history_response.json() == []


def test_handle_task_success_records_execution(monkeypatch) -> None:
    completed_task = make_task("COMPLETED")
    completed_task.result = "answer"

    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def mark_task_started(self, task_id: str):
            assert task_id == "task-1"
            return make_task("RUNNING")

        async def complete_task(self, task_id: str, result: str):
            assert result == "answer"
            return completed_task

    class FakeAiEngine:
        def __init__(self, settings):
            pass

        async def generate_response(self, task: TaskResponse):
            return "answer"

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main, "AiEngine", FakeAiEngine)
    worker_main.worker_execution_history.clear()

    result = asyncio.run(worker_main.handle_task(make_task(), "worker-1"))

    assert result.status == "COMPLETED"
    assert worker_main.worker_execution_history[-1].resultPreview == "answer"


def test_handle_task_failure_reports_failure(monkeypatch) -> None:
    failures: list[str] = []

    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def mark_task_started(self, task_id: str):
            return make_task("RUNNING")

        async def fail_task(self, task_id: str, error_message: str):
            failures.append(error_message)
            return make_task("FAILED")

    class FailingAiEngine:
        def __init__(self, settings):
            pass

        async def generate_response(self, task: TaskResponse):
            raise RuntimeError("model failed")

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main, "AiEngine", FailingAiEngine)
    worker_main.worker_execution_history.clear()

    result = asyncio.run(worker_main.handle_task(make_task(), "worker-1"))

    assert result.status == "FAILED"
    assert "model failed" in result.message
    assert "model failed" in failures[0]
    assert worker_main.worker_execution_history[-1].status == "FAILED"


def test_clear_worker_executions_endpoint() -> None:
    worker_main.worker_execution_history.append(
        worker_main.WorkerExecutionRecord(
            taskId="task-1",
            nodeId="worker-1",
            status="COMPLETED",
            startedAt="2026-01-01T00:00:00Z",
        )
    )
    client = TestClient(worker_main.app)

    response = client.delete("/worker/executions")

    assert response.status_code == 200
    assert worker_main.worker_execution_history == []


def test_build_worker_registration_request_uses_settings() -> None:
    request = worker_main.build_worker_registration_request()

    assert request.name == worker_main.settings.worker_name
    assert request.host == worker_main.settings.worker_host
    assert request.supportedModels == worker_main.settings.supported_model_list()
    assert request.maxConcurrentTasks == worker_main.settings.max_concurrent_tasks


def test_idle_error_and_cleanup_helpers() -> None:
    async def exercise_cleanup():
        async def done_task():
            return None

        task = asyncio.create_task(done_task())
        await task
        worker_main.active_processing_tasks.add(task)

        worker_main.cleanup_finished_processing_tasks()
        return task

    task = asyncio.run(exercise_cleanup())
    worker_main.set_worker_idle()
    worker_main.set_worker_error("bad thing")

    assert task not in worker_main.active_processing_tasks
    assert worker_main.worker_last_status == "ERROR"
    assert worker_main.worker_last_message == "bad thing"
    assert worker_main.worker_last_task_id is None


def test_process_worker_task_updates_last_status(monkeypatch) -> None:
    async def fake_handle_task(task: TaskResponse, current_worker_id: str):
        return RunOnceResponse(
            status="COMPLETED",
            message=f"done by {current_worker_id}",
            taskId=task.id,
            taskStatus="COMPLETED",
        )

    monkeypatch.setattr(worker_main, "handle_task", fake_handle_task)

    asyncio.run(worker_main.process_worker_task(make_task(), "worker-1"))

    assert worker_main.worker_last_status == "COMPLETED"
    assert worker_main.worker_last_task_id == "task-1"


def test_process_one_task_for_node_returns_idle_when_no_task(monkeypatch) -> None:
    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def get_next_task(self, node_id: str):
            return None

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)

    result = asyncio.run(worker_main.process_one_task_for_node("worker-1"))

    assert result.status == "IDLE"


def test_fill_available_task_slots_sets_idle_when_queue_empty(monkeypatch) -> None:
    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def get_next_task(self, worker_id: str):
            return None

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    worker_main.active_processing_tasks.clear()

    asyncio.run(worker_main.fill_available_task_slots("worker-1"))

    assert worker_main.worker_last_status == "IDLE"
