from fastapi import FastAPI, HTTPException

from dexter.agent.planner import create_plan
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

app = FastAPI(title="Dexter Core", version="0.3.0")
store = ConversationStore(settings.database_path)


def make_provider():
    if settings.provider == "mock":
        return MockProvider(settings.model)
    if settings.provider == "openai_compatible":
        return OpenAICompatibleProvider(
            settings.api_base_url, settings.api_key, settings.model
        )
    raise ValueError(f"Unknown provider: {settings.provider}")


@app.get("/health")
async def health():
    return {"status": "ok", "service": "dexter-core", "version": "0.3.0"}


@app.post("/v1/chat", response_model=ChatResponse)
async def chat(request: ChatRequest):
    conversation_id = request.conversation_id or store.new_id()
    history = store.history(conversation_id)
    try:
        provider = make_provider()
        reply = await provider.reply(request.message, history)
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
    except Exception as exc:
        raise HTTPException(status_code=502, detail=str(exc)) from exc


@app.get("/v1/agent/tasks/{task_id}", response_model=AgentPlan)
async def get_agent_task(task_id: str):
    saved = store.get_plan(task_id)
    if saved is None:
        raise HTTPException(status_code=404, detail="Task not found")
    return AgentPlan.model_validate(saved)
