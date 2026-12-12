import tempfile
import unittest
from pathlib import Path

from dexter.storage.sqlite import ConversationStore


class ConversationStoreTests(unittest.TestCase):
    def test_proposal_state_is_persisted(self):
        with tempfile.TemporaryDirectory() as directory:
            store = ConversationStore(str(Path(directory) / "dexter.sqlite3"))
            proposal = {
                "proposal_id": "proposal-1",
                "status": "proposed",
                "requires_approval": True,
                "applied": False,
            }
            store.save_proposal(proposal)
            approved = store.update_proposal(
                "proposal-1", {"status": "approved", "requires_approval": False}
            )
            self.assertEqual(approved["status"], "approved")
            self.assertFalse(approved["requires_approval"])
            self.assertFalse(approved["applied"])
            self.assertEqual(store.get_proposal("proposal-1")["status"], "approved")

    def test_team_review_is_persisted(self):
        with tempfile.TemporaryDirectory() as directory:
            store = ConversationStore(str(Path(directory) / "dexter.sqlite3"))
            team = {"team_id": "team-1", "agents": [{"role": "Architect"}]}
            store.save_team(team)
            self.assertEqual(store.get_team("team-1"), team)

    def test_history_keeps_recent_messages_in_chronological_order(self):
        with tempfile.TemporaryDirectory() as directory:
            store = ConversationStore(str(Path(directory) / "dexter.sqlite3"))
            for index in range(5):
                store.add("conversation-1", "user", f"message-{index}")
            history = store.history("conversation-1", limit=3)
            self.assertEqual(
                [item["content"] for item in history],
                ["message-2", "message-3", "message-4"],
            )

    def test_history_limit_is_bounded(self):
        with tempfile.TemporaryDirectory() as directory:
            store = ConversationStore(str(Path(directory) / "dexter.sqlite3"))
            store.add("conversation-1", "user", "only-message")
            self.assertEqual(len(store.history("conversation-1", limit=100000)), 1)


if __name__ == "__main__":
    unittest.main()
