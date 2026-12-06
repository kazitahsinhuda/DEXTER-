# Dexter Core

Dexter is the core service for a personal AI assistant and coding agent.

## Current milestone: Core scaffold

This first commit establishes a small, provider-neutral chat API and persistent conversation history. It deliberately does **not** execute shell commands or edit project files yet.

## Run locally

```bash
python -m venv .venv
# Activate the environment, then:
pip install -r requirements.txt
uvicorn dexter.api.app:app --reload
```

Open `http://127.0.0.1:8000/docs`.

## Configuration

Copy `.env.example` to `.env`. The default provider is `mock`, so the API can be tested without an API key. An OpenAI-compatible provider can be configured with `DEXTER_PROVIDER=openai_compatible`, `DEXTER_API_BASE_URL`, `DEXTER_API_KEY`, and `DEXTER_MODEL`.

The OpenAI-compatible adapter is a generic integration point; it is not yet a verified integration with OpenJarvis.

## API

- `GET /health`
- `POST /v1/chat` with `{"message":"Hello","conversation_id":null}`

## Safety and roadmap

No arbitrary command execution, filesystem editing, publishing, remote-control channel, or multi-agent team orchestration is included in this milestone. Those capabilities require workspace boundaries, explicit approvals, authentication, audit logs, and rollback.

See [BUILD_REPORT.md](BUILD_REPORT.md).
