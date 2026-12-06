import unittest

from dexter.agent.planner import create_plan
from dexter.providers.mock import MockProvider
from pydantic import ValidationError

from dexter.schemas import AgentPlanRequest, ProjectFile


class AgentPlannerTests(unittest.IsolatedAsyncioTestCase):
    async def test_mock_plan_is_proposed_and_requires_approval(self):
        request = AgentPlanRequest(
            task="Add a settings screen",
            project_context="Android app",
            files=[ProjectFile(path="app/Main.kt", size=120)],
        )
        plan = await create_plan(MockProvider(), request)
        self.assertEqual(plan.status, "proposed")
        self.assertTrue(plan.requires_approval)
        self.assertEqual(plan.files_to_inspect, ["app/Main.kt"])
        self.assertEqual(plan.files_to_change, [])

    def test_manifest_rejects_parent_directory_paths(self):
        with self.assertRaises(ValidationError):
            ProjectFile(path="../outside.txt", size=1)

    async def test_mock_plan_does_not_invent_paths(self):
        request = AgentPlanRequest(
            task="Fix a bug",
            files=[ProjectFile(path="src/main.py", size=50)],
        )
        plan = await create_plan(MockProvider(), request)
        self.assertTrue(set(plan.files_to_inspect).issubset({"src/main.py"}))


if __name__ == "__main__":
    unittest.main()
