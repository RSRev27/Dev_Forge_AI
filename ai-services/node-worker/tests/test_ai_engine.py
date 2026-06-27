import asyncio

import pytest

import app.ai_engine as ai_engine_module
from app.ai_engine import AiEngine
from app.config import get_settings
from app.ollama_client import OllamaClientError
from app.models import TaskResponse


def test_ai_engine_generates_spring_mvc_webflux_response() -> None:
    task = TaskResponse(
        id="test-task-id",
        prompt="Explain the difference between Spring MVC and Spring WebFlux",
        taskType="CHAT",
        status="RUNNING",
    )

    settings = get_settings()
    settings.llm_provider = "rule_based"

    engine = AiEngine(settings)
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

    result = asyncio.run(AiEngine(settings).generate_response(task))

    assert "SUMMARY" in result
    assert "Summarize this" in result


def test_ai_engine_uses_ollama_chat_and_stores_conversation(monkeypatch) -> None:
    calls: list[list[dict[str, str]]] = []

    class FakeOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            assert model == "llama3.2"

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            calls.append(messages)
            return "assistant answer"

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FakeOllamaClient)
    ai_engine_module.conversation_memory.clear()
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

    result = asyncio.run(AiEngine(settings).generate_response(task))

    assert result == "assistant answer"
    assert calls[0] == [{"role": "user", "content": "Hello"}]
    assert ai_engine_module.conversation_memory["conversation-1"][-1] == {
        "role": "assistant",
        "content": "assistant answer",
    }


def test_ai_engine_reuses_existing_conversation_history(monkeypatch) -> None:
    calls: list[list[dict[str, str]]] = []

    class FakeOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            pass

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            calls.append(messages)
            return "new answer"

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FakeOllamaClient)
    ai_engine_module.conversation_memory.clear()
    ai_engine_module.conversation_memory["conversation-1"] = [
        {"role": "user", "content": "Earlier question"},
        {"role": "assistant", "content": "Earlier answer"},
    ]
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

    result = asyncio.run(AiEngine(settings).generate_response(task))

    assert result == "new answer"
    assert calls[0][-1] == {"role": "user", "content": "Follow up"}
    assert len(calls[0]) == 3


def test_ai_engine_ollama_success_without_conversation_id(monkeypatch) -> None:
    calls: list[list[dict[str, str]]] = []

    class FakeOllamaClient:
        def __init__(self, base_url: str, model: str, timeout_seconds: int):
            pass

        async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
            calls.append(messages)
            return "standalone answer"

    monkeypatch.setattr(ai_engine_module, "OllamaClient", FakeOllamaClient)
    ai_engine_module.conversation_memory.clear()
    settings = get_settings()
    settings.llm_provider = "ollama"
    task = TaskResponse(
        id="task-3",
        prompt="No stored conversation",
        taskType="CHAT",
        status="RUNNING",
        conversationId=None,
    )

    result = asyncio.run(AiEngine(settings).generate_response(task))

    assert result == "standalone answer"
    assert calls[0] == [{"role": "user", "content": "No stored conversation"}]
    assert ai_engine_module.conversation_memory == {}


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

    result = asyncio.run(AiEngine(settings).generate_response(task))

    assert "Spring Boot is a Java framework" in result
    assert "Fallback used because Ollama failed" in result


def test_ai_engine_handles_empty_prompt() -> None:
    settings = get_settings()
    settings.llm_provider = "rule_based"
    task = TaskResponse(id="task-1", prompt="   ", taskType="CHAT", status="RUNNING")

    result = asyncio.run(AiEngine(settings).generate_response(task))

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

    result = asyncio.run(AiEngine(settings).generate_response(task))

    assert "temporary DevForge AI worker response" in result
    assert "local inference" in result
