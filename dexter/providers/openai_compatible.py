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
        # A stable system message helps small models follow the requested format.
        # Task-specific instructions (such as strict JSON) remain in the user prompt.
        messages = [
            {
                "role": "system",
                "content": (
                    "You are Dexter, a careful and practical assistant. "
                    "Follow the requested output format exactly. "
                    "For coding tasks, prefer the smallest correct change, preserve "
                    "existing behavior, and never invent files, APIs, test results, "
                    "or capabilities. If context is missing, say what is missing. "
                    "Be concise and do not add unrelated explanations."
                ),
            },
            *history,
            {"role": "user", "content": message},
        ]
        headers = {"Content-Type": "application/json"}
        if self.api_key:
            headers["Authorization"] = f"Bearer {self.api_key}"
        async with httpx.AsyncClient(timeout=180) as client:
            response = await client.post(
                f"{self.base_url}/chat/completions",
                headers=headers,
                json={
                    "model": self.model,
                    "messages": messages,
                    "temperature": 0.2,
                    "top_p": 0.9,
                    "max_tokens": 4096,
                },
            )
            response.raise_for_status()
            data = response.json()
        content = data["choices"][0]["message"].get("content")
        if not isinstance(content, str) or not content.strip():
            raise ValueError("The model returned an empty response")
        return content.strip()
