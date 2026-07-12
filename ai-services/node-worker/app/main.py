import asyncio
import hmac
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from time import perf_counter

from fastapi import FastAPI, HTTPException, Request, Response
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel
from starlette.responses import JSONResponse

from app.ai_engine import AiEngine
from app.config import get_settings
from app.coordinator_client import CoordinatorClient, CoordinatorClientError
from app.models import RunOnceResponse, TaskResponse, WorkerExecutionRecord, WorkerNode, WorkerRegistrationRequest

settings = get_settings()
API_KEY_HEADER = "X-DevForge-Api-Key"


@asynccontextmanager
async def worker_lifespan(_: FastAPI):
    await start_worker_runtime()

    try:
        yield
    finally:
        await stop_worker_runtime()


app = FastAPI(
    title="DevForge AI Node Worker",
    version="0.4.0",
    lifespan=worker_lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=[
        "http://localhost:5173",
        "http://127.0.0.1:5173",
    ],
    allow_credentials=False,
    allow_methods=["GET", "POST", "OPTIONS"],
    allow_headers=["Content-Type", API_KEY_HEADER],
)


@app.middleware("http")
async def api_key_middleware(request: Request, call_next) -> Response:
    if should_allow_request_without_api_key(request):
        response = await call_next(request)
    elif not api_key_matches(request.headers.get(API_KEY_HEADER)):
        response = JSONResponse(
            {"error": "Missing or invalid API key"},
            status_code=401,
        )
    else:
        response = await call_next(request)

    add_security_headers(response)
    return response


def should_allow_request_without_api_key(request: Request) -> bool:
    return not settings.api_key.strip() \
        or request.method.upper() == "OPTIONS" \
        or request.url.path == "/health"


def api_key_matches(provided_api_key: str | None) -> bool:
    return bool(provided_api_key) and hmac.compare_digest(
        settings.api_key.strip(),
        provided_api_key.strip(),
    )


def add_security_headers(response: Response) -> None:
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["Referrer-Policy"] = "no-referrer"
    response.headers["Cache-Control"] = "no-store"

worker_id: str | None = None
worker_node: WorkerNode | None = None
worker_last_status: str | None = None
worker_last_message: str | None = None
worker_last_task_id: str | None = None

registration_lock = asyncio.Lock()
background_tasks: list[asyncio.Task] = []
active_processing_tasks: set[asyncio.Task] = set()
worker_execution_history: list[WorkerExecutionRecord] = []


class HealthResponse(BaseModel):
    status: str
    service_name: str
    node_name: str
    coordinator_url: str
    workerId: str | None = None
    timestamp: str


class WorkerAutoStatusResponse(BaseModel):
    running: bool
    nodeId: str | None = None
    workerId: str | None = None
    pollIntervalSeconds: int
    lastStatus: str | None = None
    lastMessage: str | None = None
    lastTaskId: str | None = None


async def start_worker_runtime() -> None:
    background_tasks.append(asyncio.create_task(heartbeat_loop()))
    background_tasks.append(asyncio.create_task(task_polling_loop()))


async def stop_worker_runtime() -> None:
    for task in [*background_tasks, *active_processing_tasks]:
        task.cancel()

    for task in [*background_tasks, *active_processing_tasks]:
        try:
            await task
        except asyncio.CancelledError:
            pass

    background_tasks.clear()
    active_processing_tasks.clear()


@app.get("/health", response_model=HealthResponse)
def health_check() -> HealthResponse:
    return HealthResponse(
        status="UP",
        service_name=settings.service_name,
        node_name=settings.worker_name,
        coordinator_url=settings.backend_base_url,
        workerId=worker_id,
        timestamp=datetime.now(timezone.utc).isoformat(),
    )


def build_worker_registration_request() -> WorkerRegistrationRequest:
    return WorkerRegistrationRequest(
        name=settings.worker_name,
        host=settings.worker_host,
        port=settings.worker_port,
        cpuCores=settings.cpu_cores,
        ramGb=settings.ram_gb,
        gpu=settings.gpu,
        vramGb=settings.vram_gb,
        supportedModels=settings.supported_model_list(),
        currentLoad=0,
        maxConcurrentTasks=settings.max_concurrent_tasks,
    )


async def register_worker_with_backend() -> WorkerNode:
    global worker_id
    global worker_node
    global worker_last_message
    global worker_last_status

    async with registration_lock:
        if worker_id is not None and worker_node is not None:
            return worker_node

        client = CoordinatorClient(settings)
        registered_worker = await client.register_worker(build_worker_registration_request())

        worker_id = registered_worker.id
        worker_node = registered_worker
        worker_last_status = "REGISTERED"
        worker_last_message = f"Registered worker {registered_worker.name}."

        return registered_worker


async def ensure_worker_registered() -> WorkerNode:
    while True:
        try:
            return await register_worker_with_backend()
        except CoordinatorClientError as error:
            set_worker_error(f"Worker registration failed: {error}")
            await asyncio.sleep(settings.registration_retry_seconds)


async def heartbeat_loop() -> None:
    global worker_id
    global worker_node
    global worker_last_message
    global worker_last_status

    client = CoordinatorClient(settings)

    while True:
        await ensure_worker_registered()

        if worker_id is not None:
            try:
                worker_node = await client.send_heartbeat(worker_id)
                worker_last_status = "HEARTBEAT"
                worker_last_message = "Heartbeat sent."
            except CoordinatorClientError as error:
                set_worker_error(f"Heartbeat failed: {error}")

                if "404" in str(error):
                    worker_id = None
                    worker_node = None

        await asyncio.sleep(settings.heartbeat_interval_seconds)


async def task_polling_loop() -> None:
    while True:
        await ensure_worker_registered()
        cleanup_finished_processing_tasks()

        if worker_id is not None:
            await fill_available_task_slots(worker_id)

        await asyncio.sleep(settings.poll_interval_seconds)


async def fill_available_task_slots(current_worker_id: str) -> None:
    client = CoordinatorClient(settings)

    while len(active_processing_tasks) < settings.max_concurrent_tasks:
        try:
            task = await client.get_next_task(current_worker_id)
        except CoordinatorClientError as error:
            set_worker_error(f"Task polling failed: {error}")
            return

        if task is None:
            set_worker_idle()
            return

        processing_task = asyncio.create_task(process_worker_task(task, current_worker_id))
        active_processing_tasks.add(processing_task)
        cleanup_finished_processing_tasks()


async def process_worker_task(task: TaskResponse, current_worker_id: str) -> None:
    result = await handle_task(task, current_worker_id)

    global worker_last_status
    global worker_last_message
    global worker_last_task_id

    worker_last_status = result.status
    worker_last_message = result.message
    worker_last_task_id = result.taskId


async def process_one_task_for_node(node_id: str) -> RunOnceResponse:
    client = CoordinatorClient(settings)
    task = await client.get_next_task(node_id)

    if task is None:
        return RunOnceResponse(
            status="IDLE",
            message="No queued task available for this worker.",
        )

    return await handle_task(task, node_id)


async def handle_task(task: TaskResponse, current_worker_id: str) -> RunOnceResponse:
    client = CoordinatorClient(settings)
    started_at = datetime.now(timezone.utc)
    timer_start = perf_counter()

    try:
        started_task = await client.mark_task_started(task.id)

        ai_engine = AiEngine(settings, client)
        result = await ai_engine.generate_response(started_task)

        completed_task = await client.complete_task(started_task.id, result)

        completed_at = datetime.now(timezone.utc)
        duration_ms = int((perf_counter() - timer_start) * 1000)

        worker_execution_history.append(
            WorkerExecutionRecord(
                taskId=completed_task.id,
                nodeId=current_worker_id,
                prompt=started_task.prompt,
                taskType=started_task.taskType,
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
            message="Task completed by Python worker.",
            taskId=completed_task.id,
            taskStatus=completed_task.status,
        )

    except Exception as error:
        completed_at = datetime.now(timezone.utc)
        duration_ms = int((perf_counter() - timer_start) * 1000)
        error_message = str(error)

        try:
            await client.fail_task(task.id, error_message)
        except CoordinatorClientError as coordinator_error:
            error_message = f"{error_message}; failed to report task failure: {coordinator_error}"

        worker_execution_history.append(
            WorkerExecutionRecord(
                taskId=task.id,
                nodeId=current_worker_id,
                prompt=task.prompt,
                taskType=task.taskType,
                status="FAILED",
                startedAt=started_at.isoformat(),
                completedAt=completed_at.isoformat(),
                durationMs=duration_ms,
                resultPreview=None,
                errorMessage=error_message,
            )
        )

        return RunOnceResponse(
            status="FAILED",
            message=error_message,
            taskId=task.id,
            taskStatus="FAILED",
        )


@app.post("/worker/register", response_model=WorkerNode)
async def register_worker() -> WorkerNode:
    try:
        return await register_worker_with_backend()
    except CoordinatorClientError as error:
        raise HTTPException(status_code=502, detail=str(error)) from error


@app.post("/worker/heartbeat/{node_id}", response_model=WorkerNode)
async def send_worker_heartbeat(node_id: str) -> WorkerNode:
    client = CoordinatorClient(settings)

    try:
        return await client.send_heartbeat(node_id)
    except CoordinatorClientError as error:
        raise HTTPException(status_code=502, detail=str(error)) from error


@app.post("/worker/run-once/{node_id}", response_model=RunOnceResponse)
async def run_one_task(node_id: str) -> RunOnceResponse:
    try:
        return await process_one_task_for_node(node_id)
    except CoordinatorClientError as error:
        raise HTTPException(status_code=502, detail=str(error)) from error


@app.post("/worker/start-auto/{node_id}", response_model=WorkerAutoStatusResponse)
async def start_auto_worker(node_id: str) -> WorkerAutoStatusResponse:
    return WorkerAutoStatusResponse(
        running=True,
        nodeId=node_id,
        workerId=worker_id,
        pollIntervalSeconds=settings.poll_interval_seconds,
        lastStatus=worker_last_status,
        lastMessage="Auto worker starts automatically when the service starts.",
        lastTaskId=worker_last_task_id,
    )


@app.post("/worker/stop-auto/{node_id}", response_model=WorkerAutoStatusResponse)
async def stop_auto_worker(node_id: str) -> WorkerAutoStatusResponse:
    return WorkerAutoStatusResponse(
        running=True,
        nodeId=node_id,
        workerId=worker_id,
        pollIntervalSeconds=settings.poll_interval_seconds,
        lastStatus=worker_last_status,
        lastMessage="Auto worker is managed by the service lifecycle.",
        lastTaskId=worker_last_task_id,
    )


@app.get("/worker/status/{node_id}", response_model=WorkerAutoStatusResponse)
def get_worker_status(node_id: str) -> WorkerAutoStatusResponse:
    return WorkerAutoStatusResponse(
        running=worker_id is not None,
        nodeId=node_id,
        workerId=worker_id,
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


def cleanup_finished_processing_tasks() -> None:
    finished_tasks = {task for task in active_processing_tasks if task.done()}
    active_processing_tasks.difference_update(finished_tasks)


def set_worker_idle() -> None:
    global worker_last_status
    global worker_last_message

    worker_last_status = "IDLE"
    worker_last_message = "No queued task available."


def set_worker_error(message: str) -> None:
    global worker_last_status
    global worker_last_message
    global worker_last_task_id

    worker_last_status = "ERROR"
    worker_last_message = message
    worker_last_task_id = None
