import json
import sqlite3
from pathlib import Path
from uuid import uuid4


class ConversationStore:
    def __init__(self, database_path: str) -> None:
        self.database_path = database_path
        Path(database_path).parent.mkdir(parents=True, exist_ok=True)
        with self._connect() as db:
            db.execute("""
                CREATE TABLE IF NOT EXISTS messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    conversation_id TEXT NOT NULL,
                    role TEXT NOT NULL,
                    content TEXT NOT NULL,
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
            """)
            db.execute("""
                CREATE TABLE IF NOT EXISTS agent_tasks (
                    task_id TEXT PRIMARY KEY,
                    plan_json TEXT NOT NULL,
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
            """)
            db.execute("""
                CREATE TABLE IF NOT EXISTS agent_proposals (
                    proposal_id TEXT PRIMARY KEY,
                    proposal_json TEXT NOT NULL,
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
            """)
            db.execute("""
                CREATE TABLE IF NOT EXISTS agent_teams (
                    team_id TEXT PRIMARY KEY,
                    team_json TEXT NOT NULL,
                    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
            """)

    def _connect(self):
        return sqlite3.connect(self.database_path)

    def new_id(self) -> str:
        return str(uuid4())

    def history(self, conversation_id: str, limit: int = 30) -> list[dict[str, str]]:
        """Return only the most recent messages, in chronological order."""
        safe_limit = max(1, min(int(limit), 100))
        with self._connect() as db:
            rows = db.execute(
                "SELECT role, content FROM messages WHERE conversation_id=? "
                "ORDER BY id DESC LIMIT ?",
                (conversation_id, safe_limit),
            ).fetchall()
        rows.reverse()
        return [{"role": role, "content": content} for role, content in rows]

    def add(self, conversation_id: str, role: str, content: str) -> None:
        with self._connect() as db:
            db.execute(
                "INSERT INTO messages (conversation_id, role, content) VALUES (?, ?, ?)",
                (conversation_id, role, content),
            )

    def save_plan(self, plan: dict) -> None:
        with self._connect() as db:
            db.execute(
                "INSERT OR REPLACE INTO agent_tasks (task_id, plan_json) VALUES (?, ?)",
                (plan["task_id"], json.dumps(plan)),
            )

    def get_plan(self, task_id: str) -> dict | None:
        with self._connect() as db:
            row = db.execute(
                "SELECT plan_json FROM agent_tasks WHERE task_id=?", (task_id,)
            ).fetchone()
        return json.loads(row[0]) if row else None

    def save_proposal(self, proposal: dict) -> None:
        with self._connect() as db:
            db.execute(
                "INSERT OR REPLACE INTO agent_proposals (proposal_id, proposal_json) VALUES (?, ?)",
                (proposal["proposal_id"], json.dumps(proposal)),
            )

    def get_proposal(self, proposal_id: str) -> dict | None:
        with self._connect() as db:
            row = db.execute(
                "SELECT proposal_json FROM agent_proposals WHERE proposal_id=?",
                (proposal_id,),
            ).fetchone()
        return json.loads(row[0]) if row else None

    def update_proposal(self, proposal_id: str, changes: dict) -> dict | None:
        proposal = self.get_proposal(proposal_id)
        if proposal is None:
            return None
        proposal.update(changes)
        self.save_proposal(proposal)
        return proposal

    def save_team(self, team: dict) -> None:
        with self._connect() as db:
            db.execute(
                "INSERT OR REPLACE INTO agent_teams (team_id, team_json) VALUES (?, ?)",
                (team["team_id"], json.dumps(team)),
            )

    def get_team(self, team_id: str) -> dict | None:
        with self._connect() as db:
            row = db.execute(
                "SELECT team_json FROM agent_teams WHERE team_id=?", (team_id,)
            ).fetchone()
        return json.loads(row[0]) if row else None
