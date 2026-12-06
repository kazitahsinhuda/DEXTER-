from fastapi import FastAPI, HTTPException

from dexter.config import settings
from dexter.providers.mock import MockProvider
from dexter.providers.openai_compatible import OpenAICompatibleProvider
from dexter.schemas import ChatRequest, ChatResponse
from dexter.storage.sqlite import ConversationStore

app = FastAPI(title="Dexter Core", version="0.1.0")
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
    return {"status": "ok", "service": "dexter-core"}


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
