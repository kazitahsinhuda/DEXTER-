# Dexter

Dexter is a personal AI chat and coding assistant. This repository now contains both the backend and the Android app.

## What the app can do

- Chat with your configured AI model in a dark, ChatGPT-style interface.
- Use voice dictation (through Android speech recognition).
- Start a new chat and keep recent chat messages on the phone.
- Choose a project folder or individual source files from your device.
- Start a project from an empty folder; Dexter can create nested folders and new files after you approve the proposal.
- Inspect the selected project files.
- Ask Dexter to create a step-by-step plan.
- Run a five-pass engineering review: Architect, Platform Engineer, Implementer, QA & Test Engineer, and Security & Production Reviewer (five specialist passes using the configured model).
- Generate code changes and view the exact diff before applying.
- Approve or reject a proposal.
- Apply approved changes to the selected Android document folder, including safe new files.
- Check that existing files have not changed since the proposal was made; attempt rollback if a write fails.

Dexter only reads the files selected in the app. The model cannot directly browse the phone. Code changes are applied locally by the Android app after you tap **Approve & apply**.

### Connect OpenJarvis (no Gemini API key)

Dexter can use an OpenJarvis server directly. OpenJarvis exposes an OpenAI-compatible endpoint at `/v1/chat/completions`.

On the machine running OpenJarvis:

```bash
uv sync --extra server
jarvis model list
jarvis serve --host 0.0.0.0 --port 8000 --agent orchestrator
```

In Dexter Core's environment, set:

```env
DEXTER_PROVIDER=openai_compatible
DEXTER_MODEL=YOUR_OPENJARVIS_MODEL_ID
DEXTER_API_BASE_URL=http://OPENJARVIS_HOST:8000/v1
DEXTER_API_KEY=
```

Use the exact model ID shown by `jarvis model list`. OpenJarvis does not require a provider API key for its local API server, so leave `DEXTER_API_KEY` empty. Dexter now omits the Authorization header when that value is empty.

**Network requirement:** the Dexter backend must be able to reach the OpenJarvis host. If both run on the same computer, use `http://127.0.0.1:8000/v1`. If Dexter Core is deployed on Render while OpenJarvis runs on a home computer, `localhost` or a private LAN address will not work from Render; you need a secure private network/tunnel or host Dexter Core alongside OpenJarvis. Do not expose an unauthenticated OpenJarvis server directly to the public internet.

OpenJarvis server documentation: https://github.com/open-jarvis/OpenJarvis/blob/main/docs/deployment/api-server.md

## Android APK

The Android app source is in `app/`.

Every push to `main` that changes the Android project starts the **Android APK** workflow. To build manually:

```bash
gradle --no-daemon :app:assembleDebug
```

The debug APK is created at:

`app/build/outputs/apk/debug/app-debug.apk`

On GitHub:
1. Open the repository's **Actions** tab.
2. Open the latest **Android APK** run.
3. Wait for it to finish successfully.
4. Download the `dexter-debug-apk` artifact.

The APK is a debug build. A Play Store/release build still needs a private signing key.

## Start Dexter Core

The backend runs separately from the Android app. It is the part that holds the AI provider credentials.

1. Copy `.env.example` to `.env`.
2. Set your provider details using the OpenJarvis settings above (or another OpenAI-compatible provider).
3. Set `DEXTER_ACCESS_TOKEN` to a long random secret. The Android app uses this token to access the backend.
4. Start the server:

```bash
python -m venv .venv
pip install -r requirements.txt
uvicorn dexter.api.app:app --host 0.0.0.0 --port 8000
```

Or use Docker:

```bash
docker compose up --build -d
```

The backend health check is `/health`. Do not expose the service publicly without setting `DEXTER_ACCESS_TOKEN` and using HTTPS.

## Deploy from your phone

The repository includes a `render.yaml` blueprint for a small Render web service.

1. Open Render in your phone browser and sign in.
2. Choose **New → Blueprint** and connect this GitHub repository.
3. Review the `dexter-core` service.
4. Fill in the provider model, OpenAI-compatible API base URL, provider API key, and a long random `DEXTER_ACCESS_TOKEN`.
5. Deploy. Copy the generated HTTPS service URL.
6. In the Android app, open Settings and paste the service URL and the same access token.

The free service uses temporary storage, so saved conversations and proposals may be cleared when the service restarts. For durable history, use a persistent database/storage service. Keep the provider key and access token private.

## Connect the Android app

Open Dexter → Settings (gear icon) and enter:
- **Server address:** your backend URL, for example `http://192.168.1.20:8000` when the phone and computer are on the same trusted Wi-Fi network.
- **Server access token:** the value of `DEXTER_ACCESS_TOKEN`.

The AI provider key is never entered into the app and must never be placed in the Android source code.

## API

- `GET /health`
- `GET /v1/config`
- `POST /v1/chat`
- `POST /v1/workspace/inspect`
- `POST /v1/agent/plan`
- `GET /v1/agent/tasks/{task_id}`
- `POST /v1/agent/team-review`
- `GET /v1/agent/team-review/{team_id}`
- `POST /v1/agent/propose`
- `GET /v1/agent/proposals/{proposal_id}`
- `POST /v1/agent/proposals/{proposal_id}/approve`
- `POST /v1/agent/proposals/{proposal_id}/reject`
- `POST /v1/agent/proposals/{proposal_id}/applied`

All `/v1/*` routes require a bearer token when `DEXTER_ACCESS_TOKEN` is set.

## Current limits

- Up to 100 source files and 1 MB of supplied source per code proposal; individual files are limited to 100 KB.
- A proposal can create up to 80 files and 1 MB of generated source. Large codebases should be built in focused stages so the model receives the relevant modules without an oversized prompt.
- Dexter can write new files and create their parent folders inside the project folder you explicitly grant through Android’s folder picker. It cannot write elsewhere on the phone.
- Folder import scans common programming/text extensions.
- Team review is five specialist passes using the same configured provider/model; it is not five separately hosted AI services.
- The app does not yet run arbitrary shell commands, compile/test every generated project on-device, or automatically publish projects. Build and test execution is a separate capability; generated changes remain reviewable and require your approval.
- OpenJarvis is supported through its OpenAI-compatible chat-completions API. Other providers may also work if they implement the same API.
- The app currently targets Android 7.0+ (API 24).

## Development status

The backend has automated Python tests. The Android workflow compiles the app and publishes a downloadable debug APK artifact. Keep the AI key and access token private.
