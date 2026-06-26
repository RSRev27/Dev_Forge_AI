from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_health_check() -> None:
    response = client.get("/health")

    assert response.status_code == 200

    body = response.json()

    assert body["status"] == "UP"
    assert body["service_name"] == "devforge-node-worker"
    assert body["node_name"] == "local-windows-worker"
    assert body["coordinator_url"] == "http://localhost:8080"
