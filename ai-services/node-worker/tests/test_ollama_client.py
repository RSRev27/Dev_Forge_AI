import asyncio

import httpx
import pytest

from app.ollama_client import OllamaClient, OllamaClientError


class FakePostClient:
    def __init__(self, response: httpx.Response | Exception, calls: list[dict]):
        self.response = response
        self.calls = calls

    async def __aenter__(self):
        return self

    async def __aexit__(self, exc_type, exc, traceback):
        return None

    async def post(self, url: str, json: dict):
        self.calls.append({"url": url, "json": json})

        if isinstance(self.response, Exception):
            raise self.response

        return self.response


def install_fake_async_client(monkeypatch, response: httpx.Response | Exception):
    calls: list[dict] = []

    def factory(*args, **kwargs):
        return FakePostClient(response, calls)

    monkeypatch.setattr(httpx, "AsyncClient", factory)
    return calls


def test_generate_response_returns_text(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json={"response": " hello "},
        request=httpx.Request("POST", "http://ollama/api/generate"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    client = OllamaClient("http://ollama", "llama3.2", 10)

    result = asyncio.run(client.generate_response("Prompt"))

    assert result == "hello"
    assert calls[0]["url"] == "http://ollama/api/generate"
    assert calls[0]["json"]["stream"] is False


def test_generate_chat_response_returns_message_content(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json={"message": {"content": " chat answer "}},
        request=httpx.Request("POST", "http://ollama/api/chat"),
    )
    calls = install_fake_async_client(monkeypatch, response)
    client = OllamaClient("http://ollama/", "llama3.2", 10)

    result = asyncio.run(client.generate_chat_response([{"role": "user", "content": "Hi"}]))

    assert result == "chat answer"
    assert calls[0]["url"] == "http://ollama/api/chat"


def test_empty_ollama_response_raises(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json={"response": "  "},
        request=httpx.Request("POST", "http://ollama/api/generate"),
    )
    install_fake_async_client(monkeypatch, response)
    client = OllamaClient("http://ollama", "llama3.2", 10)

    with pytest.raises(OllamaClientError):
        asyncio.run(client.generate_response("Prompt"))


def test_empty_ollama_chat_response_raises(monkeypatch) -> None:
    response = httpx.Response(
        200,
        json={"message": {"content": "  "}},
        request=httpx.Request("POST", "http://ollama/api/chat"),
    )
    install_fake_async_client(monkeypatch, response)
    client = OllamaClient("http://ollama", "llama3.2", 10)

    with pytest.raises(OllamaClientError):
        asyncio.run(client.generate_chat_response([{"role": "user", "content": "Hi"}]))


@pytest.mark.parametrize(
    "response",
    [
        httpx.Response(
            500,
            text="generate failed",
            request=httpx.Request("POST", "http://ollama/api/generate"),
        ),
        httpx.ConnectError(
            "connection refused",
            request=httpx.Request("POST", "http://ollama/api/generate"),
        ),
    ],
)
def test_generate_response_errors_are_wrapped(monkeypatch, response) -> None:
    install_fake_async_client(monkeypatch, response)
    client = OllamaClient("http://ollama", "llama3.2", 10)

    with pytest.raises(OllamaClientError):
        asyncio.run(client.generate_response("Prompt"))


@pytest.mark.parametrize(
    "response",
    [
        httpx.Response(
            404,
            text="model not found",
            request=httpx.Request("POST", "http://ollama/api/chat"),
        ),
        httpx.ConnectError(
            "connection refused",
            request=httpx.Request("POST", "http://ollama/api/chat"),
        ),
    ],
)
def test_ollama_errors_are_wrapped(monkeypatch, response) -> None:
    install_fake_async_client(monkeypatch, response)
    client = OllamaClient("http://ollama", "llama3.2", 10)

    with pytest.raises(OllamaClientError):
        asyncio.run(client.generate_chat_response([{"role": "user", "content": "Hi"}]))
