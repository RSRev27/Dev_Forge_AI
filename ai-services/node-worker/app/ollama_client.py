import httpx


class OllamaClientError(Exception):
    pass


class OllamaClient:
    def __init__(self, base_url: str, model: str, timeout_seconds: int):
        self.base_url = base_url.rstrip("/")
        self.model = model
        self.timeout_seconds = timeout_seconds

    async def generate_response(self, prompt: str) -> str:
        url = f"{self.base_url}/api/generate"

        payload = {
            "model": self.model,
            "prompt": prompt,
            "stream": False,
        }

        try:
            async with httpx.AsyncClient(timeout=self.timeout_seconds) as client:
                response = await client.post(url, json=payload)
                response.raise_for_status()

                body = response.json()
                generated_text = body.get("response", "").strip()

                if not generated_text:
                    raise OllamaClientError("Ollama returned an empty response.")

                return generated_text

        except httpx.HTTPStatusError as error:
            raise OllamaClientError(
                f"Ollama returned error {error.response.status_code}: {error.response.text}"
            ) from error

        except httpx.RequestError as error:
            raise OllamaClientError(
                f"Could not connect to Ollama: {error}"
            ) from error

    async def generate_chat_response(self, messages: list[dict[str, str]]) -> str:
        url = f"{self.base_url}/api/chat"

        payload = {
            "model": self.model,
            "messages": messages,
            "stream": False,
        }

        try:
            async with httpx.AsyncClient(timeout=self.timeout_seconds) as client:
                response = await client.post(url, json=payload)
                response.raise_for_status()

                body = response.json()
                message = body.get("message", {})
                generated_text = message.get("content", "").strip()

                if not generated_text:
                    raise OllamaClientError("Ollama returned an empty chat response.")

                return generated_text

        except httpx.HTTPStatusError as error:
            raise OllamaClientError(
                f"Ollama returned error {error.response.status_code}: {error.response.text}"
            ) from error

        except httpx.RequestError as error:
            raise OllamaClientError(
                f"Could not connect to Ollama: {error}"
            ) from error
