from app.config import Settings, get_settings


def test_settings_support_environment_aliases(monkeypatch) -> None:
    monkeypatch.setenv("COORDINATOR_URL", "http://backend:8080")
    monkeypatch.setenv("NODE_NAME", "alias-worker")
    monkeypatch.setenv("NODE_HOST", "worker")
    monkeypatch.setenv("NODE_PORT", "9001")
    monkeypatch.setenv("DEVFORGE_API_KEY", "secret-key")
    monkeypatch.setenv("OLLAMA_MODEL", "tinyllama")
    monkeypatch.setenv("SUPPORTED_MODELS", "llama3.2, tinyllama, ")

    settings = Settings()

    assert settings.backend_base_url == "http://backend:8080"
    assert settings.coordinator_url == "http://backend:8080"
    assert settings.worker_name == "alias-worker"
    assert settings.node_name == "alias-worker"
    assert settings.node_host == "worker"
    assert settings.node_port == 9001
    assert settings.api_key == "secret-key"
    assert settings.ollama_model == "tinyllama"
    assert settings.supported_model_list() == ["llama3.2", "tinyllama"]


def test_get_settings_is_cached(monkeypatch) -> None:
    get_settings.cache_clear()
    monkeypatch.setenv("WORKER_NAME", "cached-worker")

    first = get_settings()
    second = get_settings()

    assert first is second
    assert first.worker_name == "cached-worker"

    get_settings.cache_clear()
