# syntax=docker/dockerfile:1.7

FROM python:3.12-slim AS base
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends \
    curl git build-essential \
    && rm -rf /var/lib/apt/lists/*

# Install uv for fast dependency install
RUN pip install --no-cache-dir uv

# ---------- Dep install ----------
COPY pyproject.toml ./
RUN uv pip install --system -e .

# ---------- Source ----------
COPY src/ ./src/

EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD curl -f http://localhost:8000/health || exit 1

CMD ["uvicorn", "nova_agents.api:app", "--host", "0.0.0.0", "--port", "8000"]
