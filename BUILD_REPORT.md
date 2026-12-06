# Dexter Core — Build Report 002

## Delivered in this milestone
- `POST /v1/agent/plan`: creates a structured proposed coding plan from a task and caller-supplied project manifest.
- `GET /v1/agent/tasks/{task_id}`: retrieves a saved plan.
- SQLite persistence for plans.
- Provider-backed planning for the configured OpenAI-compatible endpoint and deterministic mock planning for no-key development.
- Project manifest path validation and filtering so a model cannot introduce paths absent from the supplied manifest.
- GitHub Actions workflow for Python compile checks and unit tests.

## Safety boundary
This milestone is planning-only. It does not read project files, write files, execute shell commands, install software, publish projects, or connect remotely. Every plan is marked `proposed` and `requires_approval=true`.

## Validation status
The unit tests and CI workflow have been added. GitHub Actions must complete on the repository before this milestone can be marked CI-verified. No claim is made that the hosted workflow has passed yet.

## Next milestone
Add a workspace service that can inspect files only inside a user-approved project root, then generate reviewable diffs. Applying a diff and running commands must remain separate approval-gated actions.
