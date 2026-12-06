import re
from uuid import uuid4

from dexter.schemas import (
    InspectedFile,
    WorkspaceFileContent,
    WorkspaceInspection,
    WorkspaceInspectRequest,
)


IMPORT_PATTERNS = (
    re.compile(r"^\s*import\s+([^\r\n;]+)", re.MULTILINE),
    re.compile(r"^\s*from\s+([\w.]+)\s+import\s+([^\r\n]+)", re.MULTILINE),
    re.compile(r"^\s*#include\s*[<\"]([^>\"]+)", re.MULTILINE),
)
DECLARATION_PATTERN = re.compile(
    r"^\s*(?:export\s+)?(?:async\s+)?"
    r"(?:class|interface|enum|function|def|fun|object|struct|type)\s+"
    r"([A-Za-z_$][\w$]*)",
    re.MULTILINE,
)


def inspect_file(file: WorkspaceFileContent) -> InspectedFile:
    content = file.content
    imports: list[str] = []
    for index, pattern in enumerate(IMPORT_PATTERNS):
        matches = pattern.findall(content)
        if index == 1:
            for module, names in matches:
                imports.append(module)
                imports.extend(part.strip().split(" as ")[0] for part in names.split(","))
        else:
            for match in matches:
                imports.extend(part.strip().split(" as ")[0] for part in match.split(","))
    declarations = DECLARATION_PATTERN.findall(content)
    suffix = file.path.rsplit(".", 1)[-1].lower() if "." in file.path.rsplit("/", 1)[-1] else ""
    return InspectedFile(
        path=file.path,
        extension=suffix,
        bytes=len(content.encode("utf-8")),
        lines=0 if not content else len(content.splitlines()),
        imports=list(dict.fromkeys(item.strip() for item in imports))[:40],
        declarations=list(dict.fromkeys(declarations))[:60],
        todo_count=len(re.findall(r"\b(?:TODO|FIXME|XXX)\b", content, re.IGNORECASE)),
    )


def inspect_workspace(request: WorkspaceInspectRequest) -> WorkspaceInspection:
    directories = set()
    for file in request.files:
        parts = file.path.split("/")[:-1]
        for index in range(1, len(parts) + 1):
            directories.add("/".join(parts[:index]))
    inspected = [inspect_file(item) for item in request.files]
    total = sum(item.bytes for item in inspected)
    notes = [
        "Inspection is based only on file contents explicitly supplied in this request.",
        "No files were read from or written to the server's filesystem.",
    ]
    if any(item.todo_count for item in inspected):
        notes.append("TODO/FIXME markers were found; review them during task planning.")
    return WorkspaceInspection(
        inspection_id=str(uuid4()),
        project_name=request.project_name,
        file_count=len(inspected),
        total_bytes=total,
        directories=sorted(directories),
        files=inspected,
        notes=notes,
    )
