import unittest

from fastapi.testclient import TestClient

from dexter.api.app import app, store
from dexter.config import settings


class ApiSecurityTests(unittest.TestCase):
    def test_health_is_public_and_api_routes_require_token_when_configured(self):
        original = settings.access_token
        settings.access_token = "test-secret-token"
        try:
            client = TestClient(app)
            self.assertEqual(client.get("/health").status_code, 200)
            self.assertEqual(client.get("/v1/config").status_code, 401)
            response = client.get(
                "/v1/config",
                headers={"Authorization": "Bearer test-secret-token"},
            )
            self.assertEqual(response.status_code, 200)
            self.assertTrue(response.json()["authentication_required"])
            self.assertNotIn("api_key", response.json())
        finally:
            settings.access_token = original

    def test_approved_proposal_can_be_cancelled_before_apply(self):
        original = settings.access_token
        settings.access_token = ""
        proposal_id = "test-approval-state"
        store.save_proposal({
            "proposal_id": proposal_id,
            "status": "proposed",
            "task": "test",
            "summary": "test",
            "changes": [],
            "requires_approval": True,
            "applied": False,
            "provider": "test",
            "model": "test",
        })
        try:
            client = TestClient(app)
            approved = client.post(f"/v1/agent/proposals/{proposal_id}/approve")
            self.assertEqual(approved.status_code, 200)
            self.assertEqual(approved.json()["status"], "approved")
            rejected = client.post(f"/v1/agent/proposals/{proposal_id}/reject")
            self.assertEqual(rejected.status_code, 200)
            self.assertEqual(rejected.json()["status"], "rejected")
        finally:
            settings.access_token = original


if __name__ == "__main__":
    unittest.main()
