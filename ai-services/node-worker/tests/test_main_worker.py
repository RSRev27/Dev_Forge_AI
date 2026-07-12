import asyncio

import httpx
import pytest

import app.main as worker_main
from app.coordinator_client import CoordinatorClientError
from app.models import RunOnceResponse, TaskResponse, WorkerNode


def app_request(
    method: str,
    path: str,
    headers: dict[str, str] | None = None,
) -> httpx.Response:
    async def send_request() -> httpx.Response:
        transport = httpx.ASGITransport(app=worker_main.app)

        async with httpx.AsyncClient(
            transport=transport,
            base_url="http://testserver",
        ) as client:
            return await client.request(method, path, headers=headers)

    return asyncio.run(send_request())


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


@pytest.fixture(autouse=True)
def reset_worker_state():
    worker_main.worker_id = None
    worker_main.worker_node = None
    worker_main.worker_last_status = None
    worker_main.worker_last_message = None
    worker_main.worker_last_task_id = None
    worker_main.background_tasks.clear()
    worker_main.active_processing_tasks.clear()
    worker_main.worker_execution_history.clear()

    yield

    worker_main.worker_id = None
    worker_main.worker_node = None
    worker_main.worker_last_status = None
    worker_main.worker_last_message = None
    worker_main.worker_last_task_id = None
    worker_main.background_tasks.clear()
    worker_main.active_processing_tasks.clear()
    worker_main.worker_execution_history.clear()


def test_register_worker_endpoint_uses_backend_registration(monkeypatch) -> None:
    async def fake_register_worker():
        return make_worker()

    monkeypatch.setattr(worker_main, "register_worker_with_backend", fake_register_worker)
    response = app_request("POST", "/worker/register")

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
    response = app_request("POST", "/worker/run-once/worker-1")

    assert response.status_code == 200
    assert response.json()["status"] == "COMPLETED"


def test_status_and_execution_history_endpoints() -> None:
    worker_main.worker_id = "worker-1"
    worker_main.worker_last_status = "IDLE"
    worker_main.worker_last_message = "No queued task available."
    worker_main.worker_last_task_id = None
    worker_main.worker_execution_history.clear()

    status_response = app_request("GET", "/worker/status/worker-1")
    history_response = app_request("GET", "/worker/executions")

    assert status_response.status_code == 200
    assert status_response.json()["running"] is True
    assert history_response.status_code == 200
    assert history_response.json() == []


def test_worker_api_key_middleware_protects_control_routes() -> None:
    worker_main.settings.api_key = "secret-key"

    try:
        rejected = app_request("GET", "/worker/status/worker-1")
        wrong_key = app_request(
            "GET",
            "/worker/status/worker-1",
            headers={worker_main.API_KEY_HEADER: "wrong-key"},
        )
        accepted = app_request(
            "GET",
            "/worker/status/worker-1",
            headers={worker_main.API_KEY_HEADER: " secret-key "},
        )
        health = app_request("GET", "/health")
        preflight = app_request("OPTIONS", "/worker/status/worker-1")

        assert rejected.status_code == 401
        assert wrong_key.status_code == 401
        assert rejected.json()["error"] == "Missing or invalid API key"
        assert accepted.status_code == 200
        assert accepted.headers["x-content-type-options"] == "nosniff"
        assert accepted.headers["x-frame-options"] == "DENY"
        assert accepted.headers["referrer-policy"] == "no-referrer"
        assert accepted.headers["cache-control"] == "no-store"
        assert health.status_code == 200
        assert preflight.status_code != 401
    finally:
        worker_main.settings.api_key = ""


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
        def __init__(self, settings, coordinator_client):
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
        def __init__(self, settings, coordinator_client):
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
    response = app_request("DELETE", "/worker/executions")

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


def test_worker_runtime_startup_and_shutdown(monkeypatch) -> None:
    async def sleepy_loop():
        await asyncio.sleep(60)

    monkeypatch.setattr(worker_main, "heartbeat_loop", sleepy_loop)
    monkeypatch.setattr(worker_main, "task_polling_loop", sleepy_loop)
    worker_main.background_tasks.clear()

    async def exercise_runtime():
        await worker_main.start_worker_runtime()
        assert len(worker_main.background_tasks) == 2
        await worker_main.stop_worker_runtime()

    asyncio.run(exercise_runtime())

    assert worker_main.background_tasks == []
    assert worker_main.active_processing_tasks == set()


def test_worker_lifespan_starts_and_stops_runtime(monkeypatch) -> None:
    events: list[str] = []

    async def fake_start_runtime() -> None:
        events.append("start")

    async def fake_stop_runtime() -> None:
        events.append("stop")

    monkeypatch.setattr(worker_main, "start_worker_runtime", fake_start_runtime)
    monkeypatch.setattr(worker_main, "stop_worker_runtime", fake_stop_runtime)

    async def exercise_lifespan() -> None:
        async with worker_main.worker_lifespan(worker_main.app):
            events.append("inside")

    asyncio.run(exercise_lifespan())

    assert events == ["start", "inside", "stop"]


def test_register_worker_with_backend_caches_registered_worker(monkeypatch) -> None:
    calls = 0

    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def register_worker(self, request):
            nonlocal calls
            calls += 1
            return make_worker()

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)

    first = asyncio.run(worker_main.register_worker_with_backend())
    second = asyncio.run(worker_main.register_worker_with_backend())

    assert first.id == "worker-1"
    assert second.id == "worker-1"
    assert calls == 1
    assert worker_main.worker_last_status == "REGISTERED"
    assert "Registered worker" in worker_main.worker_last_message


def test_ensure_worker_registered_retries_after_registration_error(monkeypatch) -> None:
    sleeps: list[int] = []
    attempts = 0

    async def fake_register_worker():
        nonlocal attempts
        attempts += 1

        if attempts == 1:
            raise CoordinatorClientError("backend offline")

        return make_worker()

    async def fake_sleep(seconds: int):
        sleeps.append(seconds)

    monkeypatch.setattr(worker_main, "register_worker_with_backend", fake_register_worker)
    monkeypatch.setattr(worker_main.asyncio, "sleep", fake_sleep)

    result = asyncio.run(worker_main.ensure_worker_registered())

    assert result.id == "worker-1"
    assert attempts == 2
    assert sleeps == [worker_main.settings.registration_retry_seconds]


def test_heartbeat_loop_sends_heartbeat_until_cancelled(monkeypatch) -> None:
    heartbeats: list[str] = []
    worker_main.worker_id = "worker-1"

    async def fake_ensure_registered():
        return make_worker()

    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def send_heartbeat(self, worker_id: str):
            heartbeats.append(worker_id)
            return make_worker()

    async def cancel_after_one_sleep(seconds: int):
        raise asyncio.CancelledError

    monkeypatch.setattr(worker_main, "ensure_worker_registered", fake_ensure_registered)
    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main.asyncio, "sleep", cancel_after_one_sleep)

    with pytest.raises(asyncio.CancelledError):
        asyncio.run(worker_main.heartbeat_loop())

    assert heartbeats == ["worker-1"]
    assert worker_main.worker_last_status == "HEARTBEAT"
    assert worker_main.worker_last_message == "Heartbeat sent."


def test_heartbeat_loop_clears_worker_after_missing_backend_worker(monkeypatch) -> None:
    worker_main.worker_id = "missing-worker"
    worker_main.worker_node = make_worker()

    async def fake_ensure_registered():
        return make_worker()

    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def send_heartbeat(self, worker_id: str):
            raise CoordinatorClientError("404 not found")

    async def cancel_after_one_sleep(seconds: int):
        raise asyncio.CancelledError

    monkeypatch.setattr(worker_main, "ensure_worker_registered", fake_ensure_registered)
    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main.asyncio, "sleep", cancel_after_one_sleep)

    with pytest.raises(asyncio.CancelledError):
        asyncio.run(worker_main.heartbeat_loop())

    assert worker_main.worker_id is None
    assert worker_main.worker_node is None
    assert worker_main.worker_last_status == "ERROR"


def test_heartbeat_loop_skips_send_when_worker_id_is_missing(monkeypatch) -> None:
    async def fake_ensure_registered():
        return make_worker()

    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def send_heartbeat(self, worker_id: str):
            raise AssertionError("heartbeat should not be sent without worker id")

    async def cancel_after_one_sleep(seconds: int):
        raise asyncio.CancelledError

    monkeypatch.setattr(worker_main, "ensure_worker_registered", fake_ensure_registered)
    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main.asyncio, "sleep", cancel_after_one_sleep)

    with pytest.raises(asyncio.CancelledError):
        asyncio.run(worker_main.heartbeat_loop())


def test_heartbeat_loop_keeps_worker_after_non_not_found_error(monkeypatch) -> None:
    worker_main.worker_id = "worker-1"
    worker_main.worker_node = make_worker()

    async def fake_ensure_registered():
        return make_worker()

    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def send_heartbeat(self, worker_id: str):
            raise CoordinatorClientError("503 unavailable")

    async def cancel_after_one_sleep(seconds: int):
        raise asyncio.CancelledError

    monkeypatch.setattr(worker_main, "ensure_worker_registered", fake_ensure_registered)
    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main.asyncio, "sleep", cancel_after_one_sleep)

    with pytest.raises(asyncio.CancelledError):
        asyncio.run(worker_main.heartbeat_loop())

    assert worker_main.worker_id == "worker-1"
    assert worker_main.worker_node is not None
    assert worker_main.worker_last_status == "ERROR"


def test_task_polling_loop_fills_slots_until_cancelled(monkeypatch) -> None:
    calls: list[str] = []
    worker_main.worker_id = "worker-1"

    async def fake_ensure_registered():
        return make_worker()

    async def fake_fill(worker_id: str):
        calls.append(worker_id)

    async def cancel_after_one_sleep(seconds: int):
        raise asyncio.CancelledError

    monkeypatch.setattr(worker_main, "ensure_worker_registered", fake_ensure_registered)
    monkeypatch.setattr(worker_main, "fill_available_task_slots", fake_fill)
    monkeypatch.setattr(worker_main.asyncio, "sleep", cancel_after_one_sleep)

    with pytest.raises(asyncio.CancelledError):
        asyncio.run(worker_main.task_polling_loop())

    assert calls == ["worker-1"]


def test_task_polling_loop_skips_fill_when_worker_id_is_missing(monkeypatch) -> None:
    async def fake_ensure_registered():
        return make_worker()

    async def fake_fill(worker_id: str):
        raise AssertionError("fill should not be called without worker id")

    async def cancel_after_one_sleep(seconds: int):
        raise asyncio.CancelledError

    monkeypatch.setattr(worker_main, "ensure_worker_registered", fake_ensure_registered)
    monkeypatch.setattr(worker_main, "fill_available_task_slots", fake_fill)
    monkeypatch.setattr(worker_main.asyncio, "sleep", cancel_after_one_sleep)

    with pytest.raises(asyncio.CancelledError):
        asyncio.run(worker_main.task_polling_loop())


def test_fill_available_task_slots_processes_assigned_task(monkeypatch) -> None:
    processed: list[tuple[str, str]] = []
    responses = [make_task(), None]

    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def get_next_task(self, worker_id: str):
            await asyncio.sleep(0)
            return responses.pop(0)

    async def fake_process_task(task: TaskResponse, worker_id: str):
        processed.append((task.id, worker_id))

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main, "process_worker_task", fake_process_task)
    monkeypatch.setattr(worker_main.settings, "max_concurrent_tasks", 2)

    asyncio.run(worker_main.fill_available_task_slots("worker-1"))

    assert processed == [("task-1", "worker-1")]


def test_fill_available_task_slots_returns_when_capacity_is_full(monkeypatch) -> None:
    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def get_next_task(self, worker_id: str):
            raise AssertionError("queue should not be polled when capacity is full")

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main.settings, "max_concurrent_tasks", 0)

    asyncio.run(worker_main.fill_available_task_slots("worker-1"))


def test_fill_available_task_slots_records_polling_error(monkeypatch) -> None:
    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def get_next_task(self, worker_id: str):
            raise CoordinatorClientError("queue unavailable")

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)

    asyncio.run(worker_main.fill_available_task_slots("worker-1"))

    assert worker_main.worker_last_status == "ERROR"
    assert "Task polling failed" in worker_main.worker_last_message


def test_process_one_task_for_node_handles_available_task(monkeypatch) -> None:
    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def get_next_task(self, node_id: str):
            return make_task()

    async def fake_handle_task(task: TaskResponse, current_worker_id: str):
        return RunOnceResponse(
            status="COMPLETED",
            message=f"handled {task.id}",
            taskId=task.id,
            taskStatus="COMPLETED",
        )

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main, "handle_task", fake_handle_task)

    result = asyncio.run(worker_main.process_one_task_for_node("worker-1"))

    assert result.status == "COMPLETED"
    assert result.taskId == "task-1"


def test_handle_task_failure_records_failed_failure_report(monkeypatch) -> None:
    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def mark_task_started(self, task_id: str):
            return make_task("RUNNING")

        async def fail_task(self, task_id: str, error_message: str):
            raise CoordinatorClientError("backend unavailable")

    class FailingAiEngine:
        def __init__(self, settings, coordinator_client):
            pass

        async def generate_response(self, task: TaskResponse):
            raise RuntimeError("model failed")

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    monkeypatch.setattr(worker_main, "AiEngine", FailingAiEngine)

    result = asyncio.run(worker_main.handle_task(make_task(), "worker-1"))

    assert result.status == "FAILED"
    assert "failed to report task failure" in result.message
    assert "backend unavailable" in worker_main.worker_execution_history[-1].errorMessage


def test_worker_endpoint_error_paths(monkeypatch) -> None:
    async def fail_registration():
        raise CoordinatorClientError("registration failed")

    async def fail_run_once(node_id: str):
        raise CoordinatorClientError("run once failed")

    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def send_heartbeat(self, node_id: str):
            raise CoordinatorClientError("heartbeat failed")

    monkeypatch.setattr(worker_main, "register_worker_with_backend", fail_registration)
    monkeypatch.setattr(worker_main, "process_one_task_for_node", fail_run_once)
    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    assert app_request("POST", "/worker/register").status_code == 502
    assert app_request("POST", "/worker/heartbeat/worker-1").status_code == 502
    assert app_request("POST", "/worker/run-once/worker-1").status_code == 502


def test_worker_heartbeat_and_auto_control_endpoints(monkeypatch) -> None:
    class FakeCoordinatorClient:
        def __init__(self, settings):
            pass

        async def send_heartbeat(self, node_id: str):
            return make_worker()

    monkeypatch.setattr(worker_main, "CoordinatorClient", FakeCoordinatorClient)
    worker_main.worker_id = "worker-1"
    worker_main.worker_last_status = "IDLE"
    worker_main.worker_last_message = "ready"
    worker_main.worker_last_task_id = "task-1"
    heartbeat = app_request("POST", "/worker/heartbeat/worker-1")
    start = app_request("POST", "/worker/start-auto/worker-1")
    stop = app_request("POST", "/worker/stop-auto/worker-1")
    idle_status = app_request("GET", "/worker/status/worker-2")

    assert heartbeat.status_code == 200
    assert heartbeat.json()["id"] == "worker-1"
    assert start.json()["lastMessage"] == "Auto worker starts automatically when the service starts."
    assert stop.json()["lastMessage"] == "Auto worker is managed by the service lifecycle."
    assert idle_status.json()["running"] is True
