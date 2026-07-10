import asyncio

from app.main import app
import httpx


def app_request(
    method: str,
    path: str,
    headers: dict[str, str] | None = None,
) -> httpx.Response:
    async def send_request() -> httpx.Response:
        transport = httpx.ASGITransport(app=app)

        async with httpx.AsyncClient(
            transport=transport,
            base_url="http://testserver",
        ) as client:
            return await client.request(method, path, headers=headers)

    return asyncio.run(send_request())


def test_health_check() -> None:
    response = app_request("GET", "/health")

    assert response.status_code == 200

    body = response.json()

    assert body["status"] == "UP"
    assert body["service_name"] == "devforge-node-worker"
    assert body["node_name"] == "local-windows-worker"
    assert body["coordinator_url"] == "http://localhost:8080"
