class MockProvider:
    name = "mock"

    def __init__(self, model: str = "mock-model") -> None:
        self.model = model

    async def reply(self, message: str, history: list[dict[str, str]]) -> str:
        return f"Dexter Core is connected. You said: {message}"
