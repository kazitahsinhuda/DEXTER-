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


if __name__ == "__main__":
    unittest.main()
