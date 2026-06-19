from datetime import datetime, timezone
#from xmlrpc import client
from app.ai_engine import AiEngine

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel

from app.config import get_settings
from app.coordinator_client import CoordinatorClient, CoordinatorClientError
from app.models import MachineNode, NodeRegistrationRequest, RunOnceResponse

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
    
@app.post("/worker/run-once/{node_id}", response_model=RunOnceResponse)
async def run_one_task(node_id: str) -> RunOnceResponse:
    client = CoordinatorClient(settings)

    try:
        tasks = await client.get_tasks()

        next_task = next(
            (
                task
                for task in tasks
                if task.status.upper() in {"ASSIGNED", "RUNNING"}
                and task.assignedNodeId == node_id
            ),
            None,
        )

        if next_task is None:
            return RunOnceResponse(
                status="IDLE",
                message="No assigned or running task found for this node.",
            )

        if next_task.status.upper() == "ASSIGNED":
            task_to_complete = await client.start_task(next_task.id, node_id)
        else:
            task_to_complete = next_task

        ai_engine = AiEngine()
        result = await ai_engine.generate_response(task_to_complete)

        completed_task = await client.complete_task(
            task_to_complete.id,
            result,
        )

        return RunOnceResponse(
            status="COMPLETED",
            message="Task started and completed by Python worker.",
            taskId=completed_task.id,
            taskStatus=completed_task.status,
        )

    except CoordinatorClientError as error:
        raise HTTPException(status_code=502, detail=str(error)) from error