# Dexter Core — Build Report 004

## Delivered
- Added `POST /v1/agent/propose` to generate reviewable code proposals from a client-supplied source snapshot.
- Added unified diffs and complete proposed file contents for each changed file.
- Added strict path allowlisting: the model cannot introduce or modify paths absent from the supplied manifest.
- Added duplicate-path checks, per-file and total input/output size limits, and structured response validation.
- Added `GET /v1/agent/proposals/{proposal_id}` and SQLite persistence for proposals.
- Every proposal remains `proposed`, `requires_approval=true`, and `applied=false`.
- Added tests for successful diff generation, path rejection, mock-provider behavior, and input validation.

## Safety boundary
This milestone does not write to a project workspace, execute code or shell commands, install dependencies, publish builds, or approve changes. The caller must supply file contents. The mock provider intentionally refuses to invent code; a configured language-model provider is required for real proposals.

## Validation
GitHub Actions is the source of truth for the test result. Check the latest `Python checks` workflow run for the commit after this report.

## Next milestone
Add an explicit approval and patch-application workflow against a user-selected workspace, with path revalidation, backups/rollback, and audit history. Only after that should Dexter gain controlled test execution. The ChatGPT-style Android interface remains a separate companion-app milestone.
