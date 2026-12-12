import hmac

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse

from dexter.agent.planner import create_plan
from dexter.agent.proposal import CodeProposal, CodeProposalRequest, create_code_proposal
from dexter.agent.team import TeamReview, run_team_review
from dexter.agent.workspace import inspect_workspace
from dexter.config import settings
from dexter.providers.mock import MockProvider
from dexter.providers.openai_compatible import OpenAICompatibleProvider
from dexter.schemas import (
    AgentPlan,
    AgentPlanRequest,
    WorkspaceInspection,
    WorkspaceInspectRequest,
    ChatRequest,
    ChatResponse,
)
from dexter.storage.sqlite import ConversationStore

app = FastAPI(title="Dexter Core", version="0.5.0")
store = ConversationStore(settings.database_path)


def make_provider():
    if settings.provider == "mock":
        return MockProvider(settings.model)
    if settings.provider == "openai_compatible":
        return OpenAICompatibleProvider(
            settings.api_base_url, settings.api_key, settings.model, settings.max_output_tokens
        )
    raise ValueError(f"Unknown provider: {settings.provider}")


@app.middleware("http")
async def optional_bearer_auth(request: Request, call_next):
    if settings.access_token and request.url.path.startswith("/v1/"):
        supplied = request.headers.get("Authorization", "")
        expected = "Bearer " + settings.access_token
        if not hmac.compare_digest(supplied, expected):
            return JSONResponse(status_code=401, content={"detail": "Invalid or missing Dexter access token"})
    return await call_next(request)


@app.get("/v1/config")
async def public_config():
    """Return safe client configuration without exposing credentials."""
    return {
        "service": "Dexter Core",
        "version": "0.5.0",
        "provider": settings.provider,
        "model": settings.model,
        "authentication_required": bool(settings.access_token),
        "features": ["chat", "planning", "workspace-inspection", "code-proposals", "team-review", "proposal-approval", "empty-project-scaffolding", "expanded-workspaces"],
    }


@app.get("/health")
async def health():
    return {"status": "ok", "service": "dexter-core", "version": "0.5.0"}


@app.post("/v1/chat", response_model=ChatResponse)
async def chat(request: ChatRequest):
    conversation_id = request.conversation_id or store.new_id()
    history = store.history(conversation_id)
    try:
        provider = make_provider()
        reply = await provider.reply(request.message, history, tone=request.tone)
    except Exception as exc:
        raise HTTPException(status_code=502, detail=str(exc)) from exc
    store.add(conversation_id, "user", request.message)
    store.add(conversation_id, "assistant", reply)
    return ChatResponse(
        conversation_id=conversation_id,
        reply=reply,
        provider=provider.name,
        model=provider.model,
    )


@app.post("/v1/workspace/inspect", response_model=WorkspaceInspection)
async def inspect_project_workspace(request: WorkspaceInspectRequest):
    """Inspect a bounded snapshot of files supplied by the client; no disk access."""
    return inspect_workspace(request)


@app.post("/v1/agent/plan", response_model=AgentPlan)
async def plan_agent_task(request: AgentPlanRequest):
    """Create and persist a proposed coding plan. This endpoint never edits files."""
    try:
        provider = make_provider()
        plan = await create_plan(provider, request)
        store.save_plan(plan.model_dump())
        return plan
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=502, detail=str(exc)) from exc


@app.get("/v1/agent/tasks/{task_id}", response_model=AgentPlan)
async def get_agent_task(task_id: str):
    saved = store.get_plan(task_id)
    if saved is None:
        raise HTTPException(status_code=404, detail="Task not found")
    return AgentPlan.model_validate(saved)


@app.post("/v1/agent/propose", response_model=CodeProposal)
async def propose_code_changes(request: CodeProposalRequest):
    """Generate a review-only code diff from a client-supplied file snapshot."""
    try:
        provider = make_provider()
        proposal = await create_code_proposal(provider, request)
        store.save_proposal(proposal.model_dump())
        return proposal
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=502, detail=str(exc)) from exc


@app.get("/v1/agent/proposals/{proposal_id}", response_model=CodeProposal)
async def get_code_proposal(proposal_id: str):
    saved = store.get_proposal(proposal_id)
    if saved is None:
        raise HTTPException(status_code=404, detail="Proposal not found")
    return CodeProposal.model_validate(saved)


@app.post("/v1/agent/proposals/{proposal_id}/approve", response_model=CodeProposal)
async def approve_code_proposal(proposal_id: str):
    saved = store.get_proposal(proposal_id)
    if saved is None:
        raise HTTPException(status_code=404, detail="Proposal not found")
    if saved.get("status") != "proposed":
        raise HTTPException(status_code=409, detail="Only proposed changes can be approved")
    updated = store.update_proposal(proposal_id, {"status": "approved", "requires_approval": False})
    return CodeProposal.model_validate(updated)


@app.post("/v1/agent/proposals/{proposal_id}/reject", response_model=CodeProposal)
async def reject_code_proposal(proposal_id: str):
    saved = store.get_proposal(proposal_id)
    if saved is None:
        raise HTTPException(status_code=404, detail="Proposal not found")
    if saved.get("status") not in {"proposed", "approved"} or saved.get("applied"):
        raise HTTPException(status_code=409, detail="Only unapplied proposals can be rejected")
    updated = store.update_proposal(proposal_id, {"status": "rejected", "requires_approval": False})
    return CodeProposal.model_validate(updated)


@app.post("/v1/agent/proposals/{proposal_id}/applied", response_model=CodeProposal)
async def mark_code_proposal_applied(proposal_id: str):
    saved = store.get_proposal(proposal_id)
    if saved is None:
        raise HTTPException(status_code=404, detail="Proposal not found")
    if saved.get("status") != "approved":
        raise HTTPException(status_code=409, detail="Approve the proposal before marking it applied")
    updated = store.update_proposal(proposal_id, {"status": "applied", "applied": True})
    return CodeProposal.model_validate(updated)


@app.post("/v1/agent/team-review", response_model=TeamReview)
async def create_team_review(request: CodeProposalRequest):
    try:
        review = await run_team_review(make_provider(), request)
        store.save_team(review.model_dump())
        return review
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=502, detail=str(exc)) from exc


@app.get("/v1/agent/team-review/{team_id}", response_model=TeamReview)
async def get_team_review(team_id: str):
    saved = store.get_team(team_id)
    if saved is None:
        raise HTTPException(status_code=404, detail="Team review not found")
    return TeamReview.model_validate(saved)
