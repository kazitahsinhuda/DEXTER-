# Dexter Core

Dexter is the core service for a personal AI assistant and coding agent.

## Current milestone: Reviewable code proposals

The service provides:
- A provider-neutral chat API and persistent conversation history.
- A coding-agent planning endpoint that turns a task and supplied project manifest into a proposed plan.
- A workspace inspection endpoint that analyzes a bounded snapshot of source files supplied by the client, including directories, imports, declarations, line counts, and TODO markers.
- A code-proposal endpoint that asks the configured model for complete replacement contents, validates every changed path against the supplied manifest, and returns unified diffs.
- Persistent proposal lookup by proposal ID.
- Persistent task-plan lookup by task ID.
- A mock provider for no-key development and a generic OpenAI-compatible provider adapter.

**Important:** inspection analyzes only file contents explicitly sent by the client; it does not have direct access to the phone or PC filesystem. Dexter does not yet apply proposed changes, run commands, publish builds, or delegate to multiple agents. Plans remain proposed and require approval.

## Run locally

```bash
python -m venv .venv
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
- `POST /v1/workspace/inspect`
- `POST /v1/agent/propose`
- `GET /v1/agent/proposals/{proposal_id}`
- `POST /v1/agent/plan`
- `GET /v1/agent/tasks/{task_id}`

Example code proposal request (requires a configured language-model provider):

```json
{
  "task": "Add a friendly greeting to the app",
  "project_name": "Sample app",
  "files": [
    {"path": "src/main.py", "content": "def main():\\n    pass\\n"}
  ]
}
```

The response includes a proposal ID, summary, proposed file contents, and unified diff. Retrieve it later with `GET /v1/agent/proposals/{proposal_id}`.

Example workspace inspection request:

```json
{
  "project_name": "Sample app",
  "files": [
    {"path": "src/main.py", "content": "import os\
\
class App: pass\
"}
  ]
}
```

## Safety and roadmap

Workspace inspection and code proposals are request-scoped and read-only. Proposals are stored for review, are never applied by the API, and are limited to paths in the supplied manifest. Both endpoints accept relative project paths and reject duplicates and parent-directory traversal. Workspace inspection limits each file to 100 KB and each snapshot to 1 MB; code proposals accept up to 40 files and 500 KB total. It does not read or write the server's filesystem.

Future execution must be restricted to an explicitly selected workspace and require approval for destructive or external actions, with authentication, audit logs, and rollback. Multi-agent delegation is reserved for genuinely large tasks.
