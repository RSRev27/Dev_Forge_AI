from functools import lru_cache

from pydantic import AliasChoices, Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    service_name: str = "devforge-node-worker"

    backend_base_url: str = Field(
        "http://localhost:8080",
        validation_alias=AliasChoices("BACKEND_BASE_URL", "COORDINATOR_URL"),
    )
    api_key: str = Field(
        "",
        validation_alias=AliasChoices("DEVFORGE_API_KEY", "API_KEY"),
    )

    worker_name: str = Field(
        "local-windows-worker",
        validation_alias=AliasChoices("WORKER_NAME", "NODE_NAME"),
    )
    worker_host: str = Field(
        "127.0.0.1",
        validation_alias=AliasChoices("WORKER_HOST", "NODE_HOST"),
    )
    worker_port: int = Field(
        8001,
        validation_alias=AliasChoices("WORKER_PORT", "NODE_PORT"),
    )
    cpu_cores: int = 8
    ram_gb: int = 16
    gpu: str = "GTX 1660 Ti"
    vram_gb: int = 6
    supported_models: str = Field(
        "llama3.2,tinyllama",
        validation_alias=AliasChoices("SUPPORTED_MODELS", "OLLAMA_MODEL"),
    )
    max_concurrent_tasks: int = Field(
        1,
        validation_alias=AliasChoices("MAX_CONCURRENT_TASKS"),
    )
    
    heartbeat_interval_seconds: int = 10
    poll_interval_seconds: int = 3
    registration_retry_seconds: int = 5
    
    
    llm_provider: str = "ollama"
    ollama_base_url: str = "http://localhost:11434"
    default_model: str = Field(
        "llama3.2",
        validation_alias=AliasChoices("DEFAULT_MODEL", "OLLAMA_MODEL"),
    )
    ollama_timeout_seconds: int = 60

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    @property
    def coordinator_url(self) -> str:
        return self.backend_base_url

    @property
    def node_name(self) -> str:
        return self.worker_name

    @property
    def node_host(self) -> str:
        return self.worker_host

    @property
    def node_port(self) -> int:
        return self.worker_port

    @property
    def ollama_model(self) -> str:
        return self.default_model

    def supported_model_list(self) -> list[str]:
        return [
            model.strip()
            for model in self.supported_models.split(",")
            if model.strip()
        ]


@lru_cache
def get_settings() -> Settings:
    return Settings()
