from pathlib import PurePosixPath
from typing import Literal

from pydantic import BaseModel, Field, field_validator, model_validator


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=12000)
    conversation_id: str | None = None
    tone: Literal["everyday", "polished"] = "everyday"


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


class WorkspaceFileContent(BaseModel):
    path: str = Field(min_length=1, max_length=500)
    content: str = Field(max_length=100_000)

    @field_validator("path")
    @classmethod
    def path_must_be_relative_and_safe(cls, value: str) -> str:
        if not value or "\\" in value or "\x00" in value:
            raise ValueError("Workspace paths must be non-empty relative paths using forward slashes")
        parts = value.split("/")
        path = PurePosixPath(value)
        if path.is_absolute() or any(part in {"", ".", ".."} for part in parts):
            raise ValueError("Workspace paths must stay inside the project root")
        return value


class WorkspaceInspectRequest(BaseModel):
    project_name: str = Field(default="Untitled project", min_length=1, max_length=120)
    files: list[WorkspaceFileContent] = Field(max_length=200)

    @model_validator(mode="after")
    def validate_manifest(self):
        paths = [item.path for item in self.files]
        if len(paths) != len(set(paths)):
            raise ValueError("Workspace file paths must be unique")
        if sum(len(item.content.encode("utf-8")) for item in self.files) > 2_000_000:
            raise ValueError("Workspace snapshot exceeds the 2 MB request limit")
        return self


class InspectedFile(BaseModel):
    path: str
    extension: str
    bytes: int
    lines: int
    imports: list[str]
    declarations: list[str]
    todo_count: int


class WorkspaceInspection(BaseModel):
    inspection_id: str
    project_name: str
    file_count: int
    total_bytes: int
    directories: list[str]
    files: list[InspectedFile]
    notes: list[str]
