from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    service_name: str = "devforge-node-worker"

    coordinator_url: str = "http://localhost:8080"

    node_name: str = "local-windows-node"
    node_host: str = "127.0.0.1"
    node_port: int = 8001
    cpu_cores: int = 8
    ram_gb: int = 16
    gpu: str = "GTX 1660 Ti"
    vram_gb: int = 6
    
    poll_interval_seconds: int = 10
    
    
    llm_provider: str = "rule_based"
    ollama_base_url: str = "http://localhost:11434"
    ollama_model: str = "tinyllama"
    ollama_timeout_seconds: int = 60

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )


@lru_cache
def get_settings() -> Settings:
    return Settings()