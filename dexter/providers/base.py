from typing import Protocol


class ChatProvider(Protocol):
    name: str
    model: str

    async def reply(self, message: str, history: list[dict[str, str]]) -> str: ...
