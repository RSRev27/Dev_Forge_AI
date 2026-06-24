import asyncio
from datetime import datetime, timezone
from time import perf_counter

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel

from app.ai_engine import AiEngine
from app.config import get_settings
from app.coordinator_client import CoordinatorClient, CoordinatorClientError
from app.models import (
    MachineNode,
    NodeRegistrationRequest,
    RunOnceResponse,
    WorkerExecutionRecord,
)

settings = get_settings()

app = FastAPI(
    title="DevForge AI Node Worker",
    version="0.3.0",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=[
        "http://localhost:5173",
        "http://127.0.0.1:5173",
    ],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

worker_loop_tasks: dict[str, asyncio.Task] = {}
worker_loop_running: dict[str, bool] = {}
worker_last_status: str | None = None
worker_last_message: str | None = None
worker_last_task_id: str | None = None

worker_execution_history: list[WorkerExecutionRecord] = []


class HealthResponse(BaseModel):
    status: str
    service_name: str
    node_name: str
    coordinator_url: str
    timestamp: str


class WorkerAutoStatusResponse(BaseModel):
    running: bool
    nodeId: str | None = None
    pollIntervalSeconds: int
    lastStatus: str | None = None
    lastMessage: str | None = None
    lastTaskId: str | None = None


@app.get("/health", response_model=HealthResponse)
def health_check() -> HealthResponse:
    return HealthResponse(
        status="UP",
        service_name=settings.service_name,
        node_name=settings.node_name,
        coordinator_url=settings.coordinator_url,
        timestamp=datetime.now(timezone.utc).isoformat(),
    )


async def register_node_with_coordinator() -> MachineNode:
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
    return await client.register_node(request)


@app.post("/worker/register", response_model=MachineNode)
async def register_worker() -> MachineNode:
    global worker_loop_node_id

    try:
        node = await register_node_with_coordinator()
        worker_loop_node_id = node.id
        return node
    except CoordinatorClientError as error:
        raise HTTPException(status_code=502, detail=str(error)) from error


@app.post("/worker/heartbeat/{node_id}", response_model=MachineNode)
async def send_worker_heartbeat(node_id: str) -> MachineNode:
    client = CoordinatorClient(settings)

    try:
        return await client.send_heartbeat(node_id)
    except CoordinatorClientError as error:
        raise HTTPException(status_code=502, detail=str(error)) from error


async def process_one_task_for_node(node_id: str) -> RunOnceResponse:
    client = CoordinatorClient(settings)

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

    started_at = datetime.now(timezone.utc)
    timer_start = perf_counter()

    try:
        ai_engine = AiEngine(settings)
        result = await ai_engine.generate_response(task_to_complete)

        completed_task = await client.complete_task(
            task_to_complete.id,
            result,
        )

        completed_at = datetime.now(timezone.utc)
        duration_ms = int((perf_counter() - timer_start) * 1000)

        worker_execution_history.append(
            WorkerExecutionRecord(
                taskId=completed_task.id,
                nodeId=node_id,
                prompt=task_to_complete.prompt,
                taskType=task_to_complete.taskType,
                status=completed_task.status,
                startedAt=started_at.isoformat(),
                completedAt=completed_at.isoformat(),
                durationMs=duration_ms,
                resultPreview=result[:250],
                errorMessage=None,
            )
        )

        return RunOnceResponse(
            status="COMPLETED",
            message="Task started and completed by Python worker.",
            taskId=completed_task.id,
            taskStatus=completed_task.status,
        )

    except Exception as error:
        completed_at = datetime.now(timezone.utc)
        duration_ms = int((perf_counter() - timer_start) * 1000)

        worker_execution_history.append(
            WorkerExecutionRecord(
                taskId=task_to_complete.id,
                nodeId=node_id,
                prompt=task_to_complete.prompt,
                taskType=task_to_complete.taskType,
                status="FAILED",
                startedAt=started_at.isoformat(),
                completedAt=completed_at.isoformat(),
                durationMs=duration_ms,
                resultPreview=None,
                errorMessage=str(error),
            )
        )

        raise


@app.post("/worker/run-once/{node_id}", response_model=RunOnceResponse)
async def run_one_task(node_id: str) -> RunOnceResponse:
    try:
        return await process_one_task_for_node(node_id)
    except CoordinatorClientError as error:
        raise HTTPException(status_code=502, detail=str(error)) from error


async def auto_worker_loop(node_id: str) -> None:
    global worker_last_status
    global worker_last_message
    global worker_last_task_id

    client = CoordinatorClient(settings)

    try:
        while worker_loop_running.get(node_id, False):
            try:
                await client.send_heartbeat(node_id)

                result = await process_one_task_for_node(node_id)

                worker_last_status = result.status
                worker_last_message = result.message
                worker_last_task_id = result.taskId

            except Exception as error:
                worker_last_status = "ERROR"
                worker_last_message = str(error)
                worker_last_task_id = None

            await asyncio.sleep(settings.poll_interval_seconds)

    except asyncio.CancelledError:
        worker_last_status = "STOPPED"
        worker_last_message = f"Auto worker loop stopped for node {node_id}."
        raise


@app.post("/worker/start-auto/{node_id}", response_model=WorkerAutoStatusResponse)
async def start_auto_worker(node_id: str) -> WorkerAutoStatusResponse:
    global worker_last_status
    global worker_last_message

    existing_task = worker_loop_tasks.get(node_id)

    if existing_task is not None and not existing_task.done():
        return WorkerAutoStatusResponse(
            running=True,
            nodeId=node_id,
            pollIntervalSeconds=settings.poll_interval_seconds,
            lastStatus=worker_last_status,
            lastMessage="Auto worker is already running for this node.",
            lastTaskId=worker_last_task_id,
        )

    worker_loop_running[node_id] = True
    worker_last_status = "STARTED"
    worker_last_message = f"Auto worker loop started for node {node_id}."

    worker_loop_tasks[node_id] = asyncio.create_task(auto_worker_loop(node_id))

    return WorkerAutoStatusResponse(
        running=True,
        nodeId=node_id,
        pollIntervalSeconds=settings.poll_interval_seconds,
        lastStatus=worker_last_status,
        lastMessage=worker_last_message,
        lastTaskId=worker_last_task_id,
    )


@app.post("/worker/stop-auto/{node_id}", response_model=WorkerAutoStatusResponse)
async def stop_auto_worker(node_id: str) -> WorkerAutoStatusResponse:
    global worker_last_status
    global worker_last_message

    worker_loop_running[node_id] = False

    task = worker_loop_tasks.get(node_id)

    if task is not None and not task.done():
        task.cancel()

        try:
            await task
        except asyncio.CancelledError:
            pass

    worker_loop_tasks.pop(node_id, None)

    worker_last_status = "STOPPED"
    worker_last_message = f"Auto worker loop stopped for node {node_id}."

    return WorkerAutoStatusResponse(
        running=False,
        nodeId=node_id,
        pollIntervalSeconds=settings.poll_interval_seconds,
        lastStatus=worker_last_status,
        lastMessage=worker_last_message,
        lastTaskId=worker_last_task_id,
    )


@app.get("/worker/status/{node_id}", response_model=WorkerAutoStatusResponse)
def get_worker_status(node_id: str) -> WorkerAutoStatusResponse:
    task = worker_loop_tasks.get(node_id)
    is_running = task is not None and not task.done()

    return WorkerAutoStatusResponse(
        running=is_running,
        nodeId=node_id,
        pollIntervalSeconds=settings.poll_interval_seconds,
        lastStatus=worker_last_status,
        lastMessage=worker_last_message,
        lastTaskId=worker_last_task_id,
    )


@app.get("/worker/executions", response_model=list[WorkerExecutionRecord])
def get_worker_executions() -> list[WorkerExecutionRecord]:
    return worker_execution_history[-50:]


@app.delete("/worker/executions")
def clear_worker_executions() -> dict[str, str]:
    worker_execution_history.clear()
    return {"message": "Worker execution history cleared."}