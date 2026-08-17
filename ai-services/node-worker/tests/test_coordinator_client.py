import asyncio

import httpx
import pytest

from app.config import Settings
from app.coordinator_client import CoordinatorClient, CoordinatorClientError
from app.models import NodeRegistrationRequest, WorkerRegistrationRequest


class FakeRequestClient:
    def __init__(self, response: httpx.Response | Exception, calls: list[dict]):
        self.response = response
        self.calls = calls

    async def __aenter__(self):
        return self

    async def __aexit__(self, exc_type, exc, traceback):
        return None

    async def request(
        self,
        method: str,
        url: str,
        json: dict | None = None,
        headers: dict[str, str] | None = None,
    ):
        self.calls.append({
            "method": method,
            "url": url,
            "json": json,
            "headers": headers,
        })

        if isinstance(self.response, Exception):
            raise self.response

        return self.response


def install_fake_async_client(monkeypatch, response: httpx.Response | Exception):
    calls: list[dict] = []

    def factory(*args, **kwargs):
        return FakeRequestClient(response, calls)

    monkeypatch.setattr(httpx, "AsyncClient", factory)
    return calls


def backend_settings() -> Settings:
    settings = Settings()
    settings.backend_base_url = "http://backend"
    return settings


def test_register_worker_posts_expected_payload(monkeypatch) -> None:
    response = httpx.Response(
        201,
        json={
            "id": "worker-1",
            "name": "worker",
            "host": "localhost",
            "port": 8001,
            "cpuCores": 4,
            "ramGb": 8,
            "gpu": "NONE",
            "vramGb": 0,
            "supportedModels": ["llama3.2"],
            "currentLoad": 0,
            "maxConcurrentTasks": 1,
            "status": "ONLINE",
        },
        request=httpx.Request("POST", "http://backend/api/worker/register"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    worker = asyncio.run(
        client.register_worker(
            WorkerRegistrationRequest(
                name="worker",
                host="localhost",
                port=8001,
                cpuCores=4,
                ramGb=8,
                gpu="NONE",
                vramGb=0,
                supportedModels=["llama3.2"],
            )
        )
    )

    assert worker.id == "worker-1"
    assert calls[0]["method"] == "POST"
    assert calls[0]["url"] == "http://backend/api/worker/register"
    assert calls[0]["json"]["supportedModels"] == ["llama3.2"]
    assert calls[0]["headers"] == {}


def test_configured_api_key_is_sent_to_backend(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json=[],
        request=httpx.Request("GET", "http://backend/api/tasks"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    settings = backend_settings()
    settings.api_key = "secret-key"
    client = CoordinatorClient(settings)

    asyncio.run(client.get_tasks())

    assert calls[0]["headers"] == {"X-DevForge-Api-Key": "secret-key"}


def test_next_task_allows_no_content(monkeypatch) -> None:
    response = httpx.Response(
        204,
        request=httpx.Request("POST", "http://backend/api/worker/tasks/next"),
    )
    install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    task = asyncio.run(client.get_next_task("worker-1"))

    assert task is None


def test_send_heartbeat_maps_worker_response(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json={
            "id": "worker-1",
            "name": "worker",
            "host": "localhost",
            "port": 8001,
            "cpuCores": 4,
            "ramGb": 8,
            "gpu": "NONE",
            "vramGb": 0,
            "supportedModels": ["llama3.2"],
            "currentLoad": 0,
            "maxConcurrentTasks": 1,
            "status": "ONLINE",
        },
        request=httpx.Request("POST", "http://backend/api/worker/heartbeat/worker-1"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    worker = asyncio.run(client.send_heartbeat("worker-1"))

    assert worker.id == "worker-1"
    assert calls[0]["url"].endswith("/api/worker/heartbeat/worker-1")


def test_next_task_maps_task_body(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json={
            "id": "task-1",
            "prompt": "hello",
            "taskType": "CHAT",
            "status": "ASSIGNED",
        },
        request=httpx.Request("POST", "http://backend/api/worker/tasks/next"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    task = asyncio.run(client.get_next_task("worker-1"))

    assert task.id == "task-1"
    assert calls[0]["json"] == {"workerId": "worker-1"}


def test_register_legacy_node_maps_to_machine_node(monkeypatch) -> None:
    response = httpx.Response(
        201,
        json={
            "id": "worker-1",
            "name": "worker",
            "host": "localhost",
            "port": 8001,
            "cpuCores": 4,
            "ramGb": 8,
            "gpu": "NONE",
            "vramGb": 0,
            "supportedModels": ["llama3.2"],
            "currentLoad": 0,
            "maxConcurrentTasks": 1,
            "status": "ONLINE",
        },
        request=httpx.Request("POST", "http://backend/api/worker/register"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    settings = backend_settings()
    settings.supported_models = "llama3.2"
    client = CoordinatorClient(settings)

    node = asyncio.run(
        client.register_node(
            NodeRegistrationRequest(
                name="worker",
                host="localhost",
                port=8001,
                cpuCores=4,
                ramGb=8,
                gpu="NONE",
                vramGb=0,
            )
        )
    )

    assert node.id == "worker-1"
    assert calls[0]["json"]["maxConcurrentTasks"] == 1


def test_worker_task_client_methods_hit_expected_paths(monkeypatch) -> None:
    task_body = {
        "id": "task-1",
        "prompt": "hello",
        "taskType": "CHAT",
        "status": "ASSIGNED",
    }
    response = httpx.Response(
        200,
        json=task_body,
        request=httpx.Request("POST", "http://backend/api/worker/tasks/task-1/started"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    started = asyncio.run(client.mark_task_started("task-1"))
    failed = asyncio.run(client.fail_task("task-1", "boom"))
    started_again = asyncio.run(client.start_task("task-1", "worker-1"))

    assert started.id == "task-1"
    assert failed.id == "task-1"
    assert started_again.id == "task-1"
    assert calls[0]["url"].endswith("/api/worker/tasks/task-1/started")
    assert calls[1]["json"] == {"errorMessage": "boom"}


def test_get_tasks_maps_task_list(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json=[
            {
                "id": "task-1",
                "prompt": "hello",
                "taskType": "CHAT",
                "status": "QUEUED",
            }
        ],
        request=httpx.Request("GET", "http://backend/api/tasks"),
    )
    install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    tasks = asyncio.run(client.get_tasks())

    assert len(tasks) == 1
    assert tasks[0].id == "task-1"


def test_task_completion_and_failure_payloads(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json={
            "id": "task-1",
            "prompt": "hello",
            "taskType": "CHAT",
            "status": "COMPLETED",
            "result": "done",
        },
        request=httpx.Request("POST", "http://backend/api/worker/tasks/task-1/completed"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    completed = asyncio.run(client.complete_task("task-1", "done"))

    assert completed.result == "done"
    assert calls[0]["json"] == {"result": "done"}


def test_get_conversation_maps_conversation_detail(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json={
            "id": "conversation-1",
            "title": "hello",
            "tasks": [
                {
                    "id": "task-1",
                    "prompt": "hello",
                    "taskType": "CHAT",
                    "status": "COMPLETED",
                    "result": "hi there",
                }
            ],
        },
        request=httpx.Request("GET", "http://backend/api/worker/conversations/conversation-1"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    conversation = asyncio.run(client.get_conversation("conversation-1"))

    assert conversation.id == "conversation-1"
    assert conversation.tasks[0].result == "hi there"
    assert calls[0]["url"].endswith("/api/worker/conversations/conversation-1")


def test_get_conversation_returns_none_when_not_found(monkeypatch) -> None:
    response = httpx.Response(
        404,
        text="not found",
        request=httpx.Request("GET", "http://backend/api/worker/conversations/missing"),
    )
    install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    conversation = asyncio.run(client.get_conversation("missing"))

    assert conversation is None


def test_get_conversation_raises_on_server_error(monkeypatch) -> None:
    response = httpx.Response(
        500,
        text="backend error",
        request=httpx.Request("GET", "http://backend/api/worker/conversations/conversation-1"),
    )
    install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    with pytest.raises(CoordinatorClientError):
        asyncio.run(client.get_conversation("conversation-1"))


@pytest.mark.parametrize(
    "response",
    [
        httpx.Response(
            500,
            text="backend error",
            request=httpx.Request("GET", "http://backend/api/tasks"),
        ),
        httpx.ConnectError(
            "connection refused",
            request=httpx.Request("GET", "http://backend/api/tasks"),
        ),
    ],
)
def test_request_errors_raise_coordinator_error(monkeypatch, response) -> None:
    install_fake_async_client(monkeypatch, response)
    client = CoordinatorClient(backend_settings())

    with pytest.raises(CoordinatorClientError):
        asyncio.run(client.get_tasks())
