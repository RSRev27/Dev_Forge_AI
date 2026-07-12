import asyncio

import pytest

import app.ai_engine as ai_engine_module
from app.ai_engine import AiEngine
from app.config import get_settings
from app.coordinator_client import CoordinatorClientError
from app.ollama_client import OllamaClientError
from app.models import ConversationDetail, TaskResponse


class FakeCoordinatorClient:
    def __init__(self, conversation: ConversationDetail | None = None, error: Exception | None = None):
        self.conversation = conversation
        self.error = error
        self.requested_conversation_ids: list[str] = []

    async def get_conversation(self, conversation_id: str) -> ConversationDetail | None:
        self.requested_conversation_ids.append(conversation_id)

        if self.error is not None:
            raise self.error

        return self.conversation


def test_ai_engine_generates_spring_mvc_webflux_response() -> None:
    task = TaskResponse(
        id="test-task-id",
        prompt="Explain the difference between Spring MVC and Spring WebFlux",
        taskType="CHAT",
        status="RUNNING",
    )

    settings = get_settings()
    settings.llm_provider = "rule_based"

    engine = AiEngine(settings, FakeCoordinatorClient())
    result = asyncio.run(engine.generate_response(task))

    assert "Spring MVC" in result
    assert "Spring WebFlux" in result
    assert "non-blocking" in result


def test_ai_engine_returns_generic_rule_based_response_for_non_chat() -> None:
    task = TaskResponse(
        id="test-task-id",
        prompt="Summarize this",
        taskType="SUMMARY",
        status="RUNNING",
    )
    settings = get_settings()
    settings.llm_provider = "rule_based"

    result = asyncio.run(AiEngine(settings, FakeCoordinatorClient()).generate_response(task))

    assert "SUMMARY" in result
    assert "Summarize this" in result


def test_ai_engine_uses_ollama_chat_with_no_prior_history(monkeypatch) -> None:
    calls: list[list[dict[str, str]]] = []

    class FakeOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            assert model == "llama3.2"

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            calls.append(messages)
            return "assistant answer"

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FakeOllamaClient)
    settings = get_settings()
    settings.llm_provider = "ollama"
    settings.default_model = "llama3.2"
    task = TaskResponse(
        id="task-1",
        prompt="Hello",
        taskType="CHAT",
        status="RUNNING",
        conversationId="conversation-1",
        conversationMode="NEW_CHAT",
    )
    conversation = ConversationDetail(id="conversation-1", title="Hello", tasks=[])
    coordinator_client = FakeCoordinatorClient(conversation=conversation)

    result = asyncio.run(AiEngine(settings, coordinator_client).generate_response(task))

    assert result == "assistant answer"
    assert calls[0] == [{"role": "user", "content": "Hello"}]
    assert coordinator_client.requested_conversation_ids == ["conversation-1"]


def test_ai_engine_builds_history_from_completed_backend_tasks(monkeypatch) -> None:
    calls: list[list[dict[str, str]]] = []

    class FakeOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            pass

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            calls.append(messages)
            return "new answer"

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FakeOllamaClient)
    settings = get_settings()
    settings.llm_provider = "ollama"
    task = TaskResponse(
        id="task-2",
        prompt="Follow up",
        taskType="CHAT",
        status="RUNNING",
        conversationId="conversation-1",
        conversationMode="SAME_CHAT",
    )
    conversation = ConversationDetail(
        id="conversation-1",
        title="Earlier question",
        tasks=[
            TaskResponse(
                id="task-1",
                prompt="Earlier question",
                taskType="CHAT",
                status="COMPLETED",
                result="Earlier answer",
                conversationId="conversation-1",
            ),
            # The current task is still RUNNING when the worker fetches history,
            # and must not be echoed back into the message list.
            TaskResponse(
                id="task-2",
                prompt="Follow up",
                taskType="CHAT",
                status="RUNNING",
                conversationId="conversation-1",
            ),
        ],
    )
    coordinator_client = FakeCoordinatorClient(conversation=conversation)

    result = asyncio.run(AiEngine(settings, coordinator_client).generate_response(task))

    assert result == "new answer"
    assert calls[0] == [
        {"role": "user", "content": "Earlier question"},
        {"role": "assistant", "content": "Earlier answer"},
        {"role": "user", "content": "Follow up"},
    ]


def test_ai_engine_ignores_failed_and_queued_tasks_in_history(monkeypatch) -> None:
    calls: list[list[dict[str, str]]] = []

    class FakeOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            pass

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            calls.append(messages)
            return "answer"

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FakeOllamaClient)
    settings = get_settings()
    settings.llm_provider = "ollama"
    task = TaskResponse(
        id="task-3",
        prompt="Another follow up",
        taskType="CHAT",
        status="RUNNING",
        conversationId="conversation-1",
    )
    conversation = ConversationDetail(
        id="conversation-1",
        tasks=[
            TaskResponse(id="task-failed", prompt="Broke", taskType="CHAT", status="FAILED", conversationId="conversation-1"),
            TaskResponse(id="task-queued", prompt="Waiting", taskType="CHAT", status="QUEUED", conversationId="conversation-1"),
        ],
    )
    coordinator_client = FakeCoordinatorClient(conversation=conversation)

    result = asyncio.run(AiEngine(settings, coordinator_client).generate_response(task))

    assert result == "answer"
    assert calls[0] == [{"role": "user", "content": "Another follow up"}]


def test_ai_engine_degrades_to_single_turn_when_backend_lookup_fails(monkeypatch) -> None:
    calls: list[list[dict[str, str]]] = []

    class FakeOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            pass

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            calls.append(messages)
            return "standalone answer"

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FakeOllamaClient)
    settings = get_settings()
    settings.llm_provider = "ollama"
    task = TaskResponse(
        id="task-4",
        prompt="No history available",
        taskType="CHAT",
        status="RUNNING",
        conversationId="conversation-missing",
    )
    coordinator_client = FakeCoordinatorClient(error=CoordinatorClientError("backend unreachable"))

    result = asyncio.run(AiEngine(settings, coordinator_client).generate_response(task))

    assert result == "standalone answer"
    assert calls[0] == [{"role": "user", "content": "No history available"}]


def test_ai_engine_degrades_to_single_turn_when_conversation_not_found(monkeypatch) -> None:
    calls: list[list[dict[str, str]]] = []

    class FakeOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            pass

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            calls.append(messages)
            return "standalone answer"

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FakeOllamaClient)
    settings = get_settings()
    settings.llm_provider = "ollama"
    task = TaskResponse(
        id="task-6",
        prompt="Conversation expired",
        taskType="CHAT",
        status="RUNNING",
        conversationId="conversation-expired",
    )
    coordinator_client = FakeCoordinatorClient(conversation=None)

    result = asyncio.run(AiEngine(settings, coordinator_client).generate_response(task))

    assert result == "standalone answer"
    assert calls[0] == [{"role": "user", "content": "Conversation expired"}]


def test_ai_engine_skips_history_lookup_without_conversation_id(monkeypatch) -> None:
    calls: list[list[dict[str, str]]] = []

    class FakeOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            pass

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            calls.append(messages)
            return "standalone answer"

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FakeOllamaClient)
    settings = get_settings()
    settings.llm_provider = "ollama"
    task = TaskResponse(
        id="task-5",
        prompt="No stored conversation",
        taskType="CHAT",
        status="RUNNING",
        conversationId=None,
    )
    coordinator_client = FakeCoordinatorClient()

    result = asyncio.run(AiEngine(settings, coordinator_client).generate_response(task))

    assert result == "standalone answer"
    assert calls[0] == [{"role": "user", "content": "No stored conversation"}]
    assert coordinator_client.requested_conversation_ids == []


def test_ai_engine_falls_back_when_ollama_fails(monkeypatch) -> None:
    class FailingOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            pass

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            raise OllamaClientError("missing model")

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FailingOllamaClient)
    settings = get_settings()
    settings.llm_provider = "ollama"
    task = TaskResponse(
        id="task-1",
        prompt="Explain Spring Boot",
        taskType="CHAT",
        status="RUNNING",
    )

    result = asyncio.run(AiEngine(settings, FakeCoordinatorClient()).generate_response(task))

    assert "Spring Boot is a Java framework" in result
    assert "Fallback used because Ollama failed" in result


def test_ai_engine_handles_empty_prompt() -> None:
    settings = get_settings()
    settings.llm_provider = "rule_based"
    task = TaskResponse(id="task-1", prompt="   ", taskType="CHAT", status="RUNNING")

    result = asyncio.run(AiEngine(settings, FakeCoordinatorClient()).generate_response(task))

    assert result == "No prompt was provided for this task."


def test_ai_engine_returns_generic_chat_response() -> None:
    settings = get_settings()
    settings.llm_provider = "rule_based"
    task = TaskResponse(
        id="task-1",
        prompt="Tell me something about local inference",
        taskType="CHAT",
        status="RUNNING",
    )

    result = asyncio.run(AiEngine(settings, FakeCoordinatorClient()).generate_response(task))

    assert "temporary DevForge AI worker response" in result
    assert "local inference" in result
