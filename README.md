# Dexter Core

Dexter is the core service for a personal AI assistant and coding agent.

## Current milestone: Chat + coding-task planning

The service provides:
- A provider-neutral chat API and persistent conversation history.
- A coding-agent planning endpoint that turns a task and supplied project manifest into a proposed plan.
- Persistent task-plan lookup by task ID.
- A mock provider for no-key development and a generic OpenAI-compatible provider adapter.

**Important:** planning is not execution. Dexter does not yet inspect local files, edit project files, run commands, publish builds, or delegate to multiple agents. A plan is always marked as proposed and requires approval.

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
- `POST /v1/chat`
- `POST /v1/agent/plan`
- `GET /v1/agent/tasks/{task_id}`

Example plan request:

```json
{
  "task": "Add a settings screen",
  "project_context": "Android application using Kotlin",
  "files": [
    {"path": "app/src/main/MainActivity.kt", "size": 2048}
  ]
}
```

## Safety and roadmap

The planning API accepts only a project-file manifest supplied by the caller; it does not read those files. Paths are validated as relative project paths. There is no arbitrary command execution or filesystem write capability in this milestone.

Future execution must be restricted to an explicitly selected workspace and require approval for destructive or external actions, with authentication, audit logs, and rollback. Multi-agent delegation is reserved for genuinely large tasks.
