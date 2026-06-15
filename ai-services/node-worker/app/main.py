from datetime import datetime, timezone

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel

from app.config import get_settings
from app.coordinator_client import CoordinatorClient, CoordinatorClientError
from app.models import MachineNode, NodeRegistrationRequest

settings = get_settings()

app = FastAPI(
    title="DevForge AI Node Worker",
    version="0.2.0",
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


@app.post("/worker/register", response_model=MachineNode)
async def register_worker() -> MachineNode:
    request = NodeRegistrationRequest(
        name=settings.node_name,
        host=settings.node_host,
        port=settings.node_port,
        cpuCores=settings.cpu_cores,
        ramGb=settings.ram_gb,
        gpu=settings.gpu,
        vramGb=settings.vram_gb,
    )

    client = CoordinatorClient(settings)

    try:
        return await client.register_node(request)
    except CoordinatorClientError as error:
        raise HTTPException(status_code=502, detail=str(error)) from error


@app.post("/worker/heartbeat/{node_id}", response_model=MachineNode)
async def send_worker_heartbeat(node_id: str) -> MachineNode:
    client = CoordinatorClient(settings)

    try:
        return await client.send_heartbeat(node_id)
    except CoordinatorClientError as error:
        raise HTTPException(status_code=502, detail=str(error)) from error