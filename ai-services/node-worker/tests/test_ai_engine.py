import asyncio

from app.ai_engine import AiEngine
from app.config import get_settings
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