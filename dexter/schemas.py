from pathlib import PurePosixPath

from pydantic import BaseModel, Field, field_validator


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=12000)
    conversation_id: str | None = None


class ChatResponse(BaseModel):
    conversation_id: str
    reply: str
    provider: str
    model: str


class ProjectFile(BaseModel):
    path: str = Field(min_length=1, max_length=500)
    size: int = Field(ge=0, le=100_000_000)

    @field_validator("path")
    @classmethod
    def path_must_be_relative_and_safe(cls, value: str) -> str:
        if "\\" in value:
            raise ValueError("Use forward slashes in project paths")
        path = PurePosixPath(value)
        if path.is_absolute() or ".." in path.parts or value in {".", ""}:
            raise ValueError("Project paths must stay inside the project root")
        return value


class AgentPlanRequest(BaseModel):
    task: str = Field(min_length=3, max_length=8000)
    project_context: str = Field(default="", max_length=12000)
    files: list[ProjectFile] = Field(default_factory=list, max_length=500)


class AgentPlan(BaseModel):
    task_id: str = ""
    status: str = "proposed"
    summary: str
    steps: list[str] = Field(min_length=1, max_length=20)
    files_to_inspect: list[str] = Field(default_factory=list, max_length=100)
    files_to_change: list[str] = Field(default_factory=list, max_length=100)
    risks: list[str] = Field(default_factory=list, max_length=20)
    requires_approval: bool = True
    provider: str = ""
    model: str = ""
