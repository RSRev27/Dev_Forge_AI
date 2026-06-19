from app.models import TaskResponse


class AiEngine:
    async def generate_response(self, task: TaskResponse) -> str:
        prompt = (task.prompt or "").strip()
        task_type = (task.taskType or "CHAT").upper()

        if not prompt:
            return "No prompt was provided for this task."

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