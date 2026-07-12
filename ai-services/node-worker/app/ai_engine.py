from app.config import Settings
from app.coordinator_client import CoordinatorClient, CoordinatorClientError
from app.models import TaskResponse
from app.ollama_client import OllamaClient, OllamaClientError


class AiEngine:
    def __init__(self, settings: Settings, coordinator_client: CoordinatorClient):
        self.settings = settings
        self.coordinator_client = coordinator_client

    async def generate_response(self, task: TaskResponse) -> str:
        prompt = (task.prompt or "").strip()

        if not prompt:
            return "No prompt was provided for this task."

        if self.settings.llm_provider.lower() == "ollama":
            try:
                model = task.requestedModel or self.settings.default_model

                return await self._generate_with_ollama_chat(
                    prompt=prompt,
                    conversation_id=task.conversationId,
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
        model: str,
    ) -> str:
        client = OllamaClient(
            base_url=self.settings.ollama_base_url,
            model=model,
            timeout_seconds=self.settings.ollama_timeout_seconds,
        )

        messages = await self._build_conversation_messages(conversation_id)
        messages.append({"role": "user", "content": prompt})

        return await client.generate_chat_response(messages)

    async def _build_conversation_messages(self, conversation_id: str | None) -> list[dict[str, str]]:
        if not conversation_id:
            return []

        try:
            conversation = await self.coordinator_client.get_conversation(conversation_id)
        except CoordinatorClientError:
            return []

        if conversation is None:
            return []

        messages: list[dict[str, str]] = []

        # The current in-flight task is still RUNNING when this is fetched, so
        # filtering to COMPLETED turns naturally excludes it without needing to
        # compare task IDs.
        for previous_task in conversation.tasks:
            if previous_task.status == "COMPLETED" and previous_task.prompt and previous_task.result:
                messages.append({"role": "user", "content": previous_task.prompt})
                messages.append({"role": "assistant", "content": previous_task.result})

        return messages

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
