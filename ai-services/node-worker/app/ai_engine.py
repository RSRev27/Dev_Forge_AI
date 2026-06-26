from app.config import Settings
from app.models import TaskResponse
from app.ollama_client import OllamaClient, OllamaClientError


conversation_memory: dict[str, list[dict[str, str]]] = {}


class AiEngine:
    def __init__(self, settings: Settings):
        self.settings = settings

    async def generate_response(self, task: TaskResponse) -> str:
        prompt = (task.prompt or "").strip()

        if not prompt:
            return "No prompt was provided for this task."

        if self.settings.llm_provider.lower() == "ollama":
            try:
                conversation_id = task.conversationId
                conversation_mode = task.conversationMode or "NEW_CHAT"
                model = task.requestedModel or self.settings.default_model

                return await self._generate_with_ollama_chat(
                    prompt=prompt,
                    conversation_id=conversation_id,
                    conversation_mode=conversation_mode,
                    model=model,
                )
            except OllamaClientError as error:
                fallback = self._generate_rule_based_response(task)
                return (
                    f"{fallback}\n\n"
                    f"[Fallback used because Ollama failed: {error}]"
                )

        return self._generate_rule_based_response(task)

    async def _generate_with_ollama_chat(
        self,
        prompt: str,
        conversation_id: str | None,
        conversation_mode: str,
        model: str,
    ) -> str:
        client = OllamaClient(
            base_url=self.settings.ollama_base_url,
            model=model,
            timeout_seconds=self.settings.ollama_timeout_seconds,
        )

        if not conversation_id or conversation_id not in conversation_memory:
            messages = [{"role": "user", "content": prompt}]
        else:
            messages = list(conversation_memory.get(conversation_id, []))
            messages.append({"role": "user", "content": prompt})

        result = await client.generate_chat_response(messages)

        if conversation_id:
            conversation_memory[conversation_id] = messages + [
                {"role": "assistant", "content": result}
            ]

        return result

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
