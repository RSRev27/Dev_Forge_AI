import httpx

from app.config import Settings
from app.models import (
    ConversationDetail,
    MachineNode,
    NodeRegistrationRequest,
    TaskResponse,
    WorkerNode,
    WorkerRegistrationRequest,
)


class CoordinatorClientError(Exception):
    pass


class CoordinatorClient:
    def __init__(self, settings: Settings):
        self.settings = settings
        self.base_url = settings.backend_base_url.rstrip("/")
        self.headers = self._build_headers()

    # All worker calls target /api/worker/**, which the backend guards with the shared API key.
    # The equivalent /api/workers/** and /api/conversations/** routes are reserved for signed-in
    # users and would reject the worker, which has no login.
    async def register_worker(self, request: WorkerRegistrationRequest) -> WorkerNode:
        body = await self._request_json(
            "POST",
            "/api/worker/register",
            json=request.model_dump(),
        )

        return WorkerNode(**body)

    async def register_node(self, request: NodeRegistrationRequest) -> MachineNode:
        worker = await self.register_worker(
            WorkerRegistrationRequest(
                **request.model_dump(),
                supportedModels=self.settings.supported_model_list(),
                currentLoad=0,
                maxConcurrentTasks=self.settings.max_concurrent_tasks,
            )
        )

        return MachineNode(**worker.model_dump())

    async def send_heartbeat(self, worker_id: str) -> WorkerNode:
        body = await self._request_json(
            "POST",
            f"/api/worker/heartbeat/{worker_id}",
        )

        return WorkerNode(**body)

    async def get_next_task(self, worker_id: str) -> TaskResponse | None:
        body = await self._request_json(
            "POST",
            "/api/worker/tasks/next",
            json={"workerId": worker_id},
            allow_no_content=True,
        )

        if body is None:
            return None

        return TaskResponse(**body)

    async def mark_task_started(self, task_id: str) -> TaskResponse:
        body = await self._request_json(
            "POST",
            f"/api/worker/tasks/{task_id}/started",
        )

        return TaskResponse(**body)

    async def complete_task(self, task_id: str, result: str) -> TaskResponse:
        body = await self._request_json(
            "POST",
            f"/api/worker/tasks/{task_id}/completed",
            json={"result": result},
        )

        return TaskResponse(**body)

    async def fail_task(self, task_id: str, error_message: str) -> TaskResponse:
        body = await self._request_json(
            "POST",
            f"/api/worker/tasks/{task_id}/failed",
            json={"errorMessage": error_message},
        )

        return TaskResponse(**body)

    async def get_tasks(self) -> list[TaskResponse]:
        body = await self._request_json("GET", "/api/tasks")
        return [TaskResponse(**task) for task in body]

    async def get_conversation(self, conversation_id: str) -> ConversationDetail | None:
        body = await self._request_json(
            "GET",
            f"/api/worker/conversations/{conversation_id}",
            allow_not_found=True,
        )

        if body is None:
            return None

        return ConversationDetail(**body)

    async def start_task(self, task_id: str, node_id: str) -> TaskResponse:
        return await self.mark_task_started(task_id)

    async def _request_json(
        self,
        method: str,
        path: str,
        json: dict | None = None,
        allow_no_content: bool = False,
        allow_not_found: bool = False,
    ) -> dict | list | None:
        url = f"{self.base_url}{path}"

        try:
            async with httpx.AsyncClient(timeout=10.0) as client:
                response = await client.request(
                    method,
                    url,
                    json=json,
                    headers=self.headers,
                )

                if allow_no_content and response.status_code == 204:
                    return None

                if allow_not_found and response.status_code == 404:
                    return None

                response.raise_for_status()

                return response.json()

        except httpx.HTTPStatusError as error:
            raise CoordinatorClientError(
                f"Coordinator returned error {error.response.status_code}: {error.response.text}"
            ) from error

        except httpx.RequestError as error:
            raise CoordinatorClientError(
                f"Could not connect to coordinator: {error}"
            ) from error

    def _build_headers(self) -> dict[str, str]:
        api_key = (self.settings.api_key or "").strip()

        if not api_key:
            return {}

        return {"X-DevForge-Api-Key": api_key}
