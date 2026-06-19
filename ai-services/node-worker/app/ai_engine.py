from app.config import Settings
from app.models import TaskResponse
from app.ollama_client import OllamaClient, OllamaClientError


class AiEngine:
    def __init__(self, settings: Settings):
        self.settings = settings

    async def generate_response(self, task: TaskResponse) -> str:
        prompt = (task.prompt or "").strip()

        if not prompt:
            return "No prompt was provided for this task."

        if self.settings.llm_provider.lower() == "ollama":
            try:
                return await self._generate_with_ollama(prompt)
            except OllamaClientError as error:
                fallback = self._generate_rule_based_response(task)
                return (
                    f"{fallback}\n\n"
                    f"[Fallback used because Ollama failed: {error}]"
                )

        return self._generate_rule_based_response(task)

    async def _generate_with_ollama(self, prompt: str) -> str:
        client = OllamaClient(
            base_url=self.settings.ollama_base_url,
            model=self.settings.ollama_model,
            timeout_seconds=self.settings.ollama_timeout_seconds,
        )

        return await client.generate_response(prompt)

    def _generate_rule_based_response(self, task: TaskResponse) -> str:
        prompt = (task.prompt or "").strip()
        task_type = (task.taskType or "CHAT").upper()

        if task_type == "CHAT":
            return self._handle_chat_prompt(prompt)

        return (
            f"DevForge AI worker processed task type '{task_type}'. "
            f"Prompt received: {prompt}"
        )

    def _handle_chat_prompt(self, prompt: str) -> str:
        normalized_prompt = prompt.lower()

        if "spring mvc" in normalized_prompt and "webflux" in normalized_prompt:
            return (
                "Spring MVC is based on the traditional Servlet model and is usually "
                "blocking/thread-per-request. Spring WebFlux is designed for reactive, "
                "non-blocking request handling and is useful for high-concurrency or "
                "streaming workloads."
            )

        if "spring boot" in normalized_prompt:
            return (
                "Spring Boot is a Java framework that simplifies building production-ready "
                "applications by providing auto-configuration, embedded servers, and starter "
                "dependencies."
            )

        return (
            "This is a temporary DevForge AI worker response. "
            f"The worker received this prompt: {prompt}"
        )