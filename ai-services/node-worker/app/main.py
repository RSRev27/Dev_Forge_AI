from datetime import datetime, timezone

from fastapi import FastAPI
from pydantic import BaseModel

from app.config import get_settings

settings = get_settings()

app = FastAPI(
    title="DevForge AI Node Worker",
    version="0.1.0",
)


class HealthResponse(BaseModel):
    status: str
    service_name: str
    node_name: str
    coordinator_url: str
    timestamp: str


@app.get("/health", response_model=HealthResponse)
def health_check() -> HealthResponse:
    return HealthResponse(
        status="UP",
        service_name=settings.service_name,
        node_name=settings.node_name,
        coordinator_url=settings.coordinator_url,
        timestamp=datetime.now(timezone.utc).isoformat(),
    )
