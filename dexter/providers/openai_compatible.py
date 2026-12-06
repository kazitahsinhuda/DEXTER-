import httpx


class OpenAICompatibleProvider:
    name = "openai_compatible"

    def __init__(self, base_url: str, api_key: str, model: str) -> None:
        if not base_url or not model:
            raise ValueError("API base URL and model are required")
        self.base_url = base_url.rstrip("/")
        self.api_key = api_key.strip()
        self.model = model

    async def reply(self, message: str, history: list[dict[str, str]]) -> str:
        messages = history + [{"role": "user", "content": message}]
        headers = {"Content-Type": "application/json"}
        if self.api_key:
            headers["Authorization"] = f"Bearer {self.api_key}"
        async with httpx.AsyncClient(timeout=120) as client:
            response = await client.post(
                f"{self.base_url}/chat/completions",
                headers=headers,
                json={"model": self.model, "messages": messages},
            )
            response.raise_for_status()
            data = response.json()
        return data["choices"][0]["message"]["content"]
