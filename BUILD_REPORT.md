# Dexter — Build Report 005

## Delivered

### Android app
- Native Kotlin Android application with a dark, ChatGPT-style chat interface.
- Chat bubbles, persistent recent messages, new-chat action, plus menu, voice dictation, and server settings.
- Backend URL and bearer-token settings; provider secrets are never stored in the APK.
- Project-folder import through Android's document picker, plus individual file selection.
- Source-file scanning with ignored build/dependency folders and strict file-count/size limits.
- Build screen with plan generation, source inspection, specialist team review, code generation, unified diff review, approve, and reject.
- Explicit local apply flow for approved changes, snapshot re-checking, backup/rollback attempts, and safe creation of new files inside the selected project folder.

### Backend
- Chat and conversation persistence.
- Coding plans and workspace inspection.
- Reviewable code proposals with path validation, size limits, and diff generation.
- Proposal approval, rejection, and applied-state tracking.
- Three-role specialist review (Architect, Implementer, Reviewer), saved for later retrieval.
- Optional bearer-token authentication for all /v1 API routes.
- Docker Compose and Render deployment templates.

## Verification

- Python CI run 47678901938 passed: compile checks and 20 unit tests.
- Android CI run 47678846749 passed: Gradle compiled the app and uploaded the dexter-debug-apk artifact.
- Android artifact: dexter-debug-apk, approximately 846 KB, available from the linked Actions run. The APK was also downloaded and verified as a valid Android package.

## Important boundaries

- Team review uses three specialist prompts through the same configured AI provider; it is not three independently hosted AI models.
- The app only reads files selected by the user. It does not get unrestricted access to the phone.
- Changes are written by the Android app only after the user approves. Existing files are checked against the original snapshot first.
- Rollback is best-effort because cloud document providers may not support every write/delete operation.
- Dexter does not execute arbitrary shell commands, install packages, or publish projects automatically.
- The OpenAI-compatible adapter is generic; actual compatibility depends on the selected provider.
- A debug APK is built. A Play Store/release APK still needs a private signing key.

## Connect it

1. Deploy the backend using render.yaml or run it with Docker Compose.
2. Configure the model provider and a private DEXTER_ACCESS_TOKEN on the backend.
3. Install the debug APK from the GitHub Actions artifact.
4. In Dexter Settings, enter the backend HTTPS URL and the same access token.
5. Select a project folder in the Files tab, then use Build.

See README.md for the phone-friendly setup steps.
