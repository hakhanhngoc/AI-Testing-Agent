"""Runtime configuration loaded from environment."""

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
        # Allow both the field name (e.g. INTERNAL_SECRET) and the
        # explicit alias (e.g. NOVA_INTERNAL_SECRET) so we can match the
        # backend's env-var convention without renaming every existing
        # field.
        populate_by_name=True,
    )

    # Service
    service_name: str = "nova-ai-agents"
    log_level: str = "INFO"

    # Database
    postgres_host: str = "localhost"
    postgres_port: int = 5432
    postgres_db: str = "nova"
    postgres_user: str = "nova"
    postgres_password: str = "nova_dev_password_change_me"

    # Redis
    redis_host: str = "localhost"
    redis_port: int = 6379
    redis_password: str = ""

    # LLM — Anthropic
    anthropic_api_key: str = ""
    anthropic_model_sonnet: str = "claude-sonnet-4-6"
    anthropic_model_haiku: str = "claude-haiku-4-5-20251001"

    # LLM — Google Vertex
    google_vertex_project_id: str = ""
    google_vertex_location: str = "asia-northeast3"
    google_vertex_model_gemini: str = "gemini-2.5-pro"

    # Cost caps
    llm_max_cost_per_run: float = 2.0
    llm_max_output_tokens_per_call: int = 8000

    # Backend callback
    backend_url: str = "http://backend:8080"
    # Phase 2 hardening: shared secret for /api/internal/** auth.
    # Same env var as the BE filter (NOVA_INTERNAL_SECRET) so a single
    # docker-compose .env line provisions both services. When empty
    # the BE filter is a no-op (local-dev mode); for any deployment
    # beyond a single host both sides MUST be set.
    internal_secret: str = Field(default="", alias="NOVA_INTERNAL_SECRET")
    internal_secret_header: str = Field(
        default="X-Internal-Secret", alias="NOVA_INTERNAL_SECRET_HEADER"
    )

    # Observability
    otel_exporter_otlp_endpoint: str = "http://tempo:4317"

    # Feature flags
    feature_token_tracking_enabled: bool = True
    feature_llm_cache_enabled: bool = True
    feature_prompt_eval_sampling_rate: float = Field(default=0.1, ge=0.0, le=1.0)

    # Mock mode (Sprint 1 default — unblocks dev without real API keys).
    # When true, factory returns MockLlmProvider for every agent.
    llm_mock_mode: bool = True

    @property
    def postgres_dsn(self) -> str:
        return (
            f"postgresql+asyncpg://{self.postgres_user}:{self.postgres_password}"
            f"@{self.postgres_host}:{self.postgres_port}/{self.postgres_db}"
        )


settings = Settings()
