import json
import unittest

from pydantic import ValidationError

from dexter.agent.proposal import CodeProposalRequest, create_code_proposal
from dexter.providers.openai_compatible import build_system_prompt


class FakeProvider:
    name = "test-provider"
    model = "test-model"

    def __init__(self, payload):
        self.payload = payload
        self.last_message = ""

    async def reply(self, message, history):
        self.last_message = message
        return json.dumps(self.payload)


class ProposalTests(unittest.IsolatedAsyncioTestCase):
    def request(self):
        return CodeProposalRequest(
            task="Add a greeting",
            files=[{"path": "app.py", "content": "def main():\n    pass\n"}],
        )

    async def test_creates_reviewable_diff_without_applying(self):
        provider = FakeProvider({
            "summary": "Add a greeting function",
            "changes": [{
                "path": "app.py",
                "rationale": "Implement the requested output.",
                "content": "def main():\n    print('Hello')\n",
            }],
        })
        proposal = await create_code_proposal(provider, self.request())
        self.assertEqual(proposal.status, "proposed")
        self.assertTrue(proposal.requires_approval)
        self.assertFalse(proposal.applied)
        self.assertEqual(proposal.changes[0].path, "app.py")
        self.assertIn("-    pass", proposal.changes[0].unified_diff)
        self.assertIn("+    print", proposal.changes[0].unified_diff)



    async def test_can_create_a_project_from_an_empty_folder_snapshot(self):
        provider = FakeProvider({
            "summary": "Create a starter Python project",
            "changes": [{
                "path": "src/main.py",
                "rationale": "Create the application entry point.",
                "content": "def main():\n    print('Hello from Dexter')\n\nif __name__ == '__main__':\n    main()\n",
            }, {
                "path": "README.md",
                "rationale": "Document how to run the starter project.",
                "content": "# New project\n\nRun `python src/main.py`.\n",
            }],
        })
        request = CodeProposalRequest(
            task="Create a starter Python project",
            project_name="New project",
            files=[],
            allow_new_files=True,
        )
        proposal = await create_code_proposal(provider, request)
        self.assertEqual({item.path for item in proposal.changes}, {"src/main.py", "README.md"})
        self.assertTrue(proposal.requires_approval)

    async def test_allows_safe_new_file_only_when_enabled(self):
        provider = FakeProvider({
            "summary": "Add a helper module",
            "changes": [{
                "path": "helpers/math_tools.py",
                "rationale": "Keep helper logic separate.",
                "content": "def add(a, b): return a + b\n",
            }],
        })
        request = CodeProposalRequest(
            task="Add helper module",
            allow_new_files=True,
            files=[{"path": "main.py", "content": "print('ready')\n"}],
        )
        proposal = await create_code_proposal(provider, request)
        self.assertEqual(proposal.changes[0].path, "helpers/math_tools.py")
        self.assertIn("+def add", proposal.changes[0].unified_diff)

    async def test_rejects_unsafe_new_file_path(self):
        provider = FakeProvider({
            "summary": "Unsafe",
            "changes": [{"path": "../outside.py", "rationale": "bad", "content": "bad"}],
        })
        request = CodeProposalRequest(
            task="Add unsafe file", allow_new_files=True,
            files=[{"path": "main.py", "content": ""}],
        )
        with self.assertRaises(ValueError):
            await create_code_proposal(provider, request)

    async def test_rejects_model_path_not_in_manifest(self):
        provider = FakeProvider({
            "summary": "Unsafe",
            "changes": [{
                "path": "../outside.py",
                "rationale": "bad",
                "content": "unsafe",
            }],
        })
        with self.assertRaises(ValueError):
            await create_code_proposal(provider, self.request())

    async def test_large_workspace_is_reduced_before_calling_provider(self):
        provider = FakeProvider({
            "summary": "Update the app entry point",
            "changes": [{
                "path": "src/main.py",
                "rationale": "Implement the requested change.",
                "content": "print('updated')\n",
            }],
        })
        files = [
            {"path": "README.md", "content": "# Project\n"},
            {"path": "src/main.py", "content": "print('original')\n"},
        ]
        files.extend(
            {"path": f"docs/archive-{index}.txt", "content": "x" * 90_000}
            for index in range(10)
        )
        request = CodeProposalRequest(
            task="Update the app entry point",
            files=files,
            allow_new_files=False,
        )
        proposal = await create_code_proposal(provider, request)
        self.assertEqual(proposal.changes[0].path, "src/main.py")
        self.assertIn('"included_file_count": 2', provider.last_message)
        self.assertIn("docs/archive-", provider.last_message)
        self.assertLess(len(provider.last_message), 130_000)

    async def test_retries_provider_413_with_smaller_context(self):
        class RetryingProvider(FakeProvider):
            def __init__(self, payload):
                super().__init__(payload)
                self.prompt_sizes = []

            async def reply(self, message, history):
                self.prompt_sizes.append(len(message))
                if len(self.prompt_sizes) < 3:
                    raise RuntimeError("upstream rejected request (HTTP 413)")
                return json.dumps(self.payload)

        provider = RetryingProvider({
            "summary": "Update the entry point",
            "changes": [{
                "path": "main.py",
                "rationale": "Apply the requested change.",
                "content": "print('updated')\\n",
            }],
        })
        request = CodeProposalRequest(
            task="Update the entry point",
            files=[
                {"path": "main.py", "content": "print('old')\\n"},
                {"path": "docs/large-a.txt", "content": "a" * 20_000},
                {"path": "docs/large-b.txt", "content": "b" * 20_000},
            ],
        )
        proposal = await create_code_proposal(provider, request)
        self.assertEqual(proposal.changes[0].path, "main.py")
        self.assertEqual(len(provider.prompt_sizes), 3)
        self.assertGreater(provider.prompt_sizes[0], provider.prompt_sizes[1])
        self.assertGreater(provider.prompt_sizes[1], provider.prompt_sizes[2])

    async def test_rejects_oversized_model_response(self):
        class OversizedProvider(FakeProvider):
            async def reply(self, message, history):
                return "x" * 2_000_001

        with self.assertRaisesRegex(ValueError, "2 MB proposal limit"):
            await create_code_proposal(OversizedProvider({}), self.request())

    async def test_mock_provider_cannot_fabricate_code(self):
        provider = FakeProvider({})
        provider.name = "mock"
        with self.assertRaisesRegex(ValueError, "cannot generate real code"):
            await create_code_proposal(provider, self.request())

    def test_empty_snapshot_requires_new_file_permission(self):
        with self.assertRaisesRegex(ValidationError, "allow_new_files"):
            CodeProposalRequest(task="Create a project", files=[], allow_new_files=False)

    def test_rejects_duplicate_paths_and_large_snapshots(self):
        with self.assertRaises(ValidationError):
            CodeProposalRequest(task="Change it", files=[
                {"path": "same.py", "content": "a"},
                {"path": "same.py", "content": "b"},
            ])
        with self.assertRaises(ValidationError):
            CodeProposalRequest(task="Change it", files=[
                *[{"path": f"large-{index}.py", "content": "x" * 100_000} for index in range(11)],
            ])

    async def test_rejects_plan_only_response_with_no_file_changes(self):
        provider = FakeProvider({
            "summary": "Here is the proposed directory tree. Say go to continue.",
            "changes": [],
        })
        request = CodeProposalRequest(
            task="Build a complete study planner",
            project_name="Study Planner",
            files=[],
            allow_new_files=True,
        )
        with self.assertRaisesRegex(ValueError, "no actual file changes"):
            await create_code_proposal(provider, request)

    async def test_prompt_requires_working_implementation_not_a_plan(self):
        class CapturingProvider(FakeProvider):
            async def reply(self, message, history):
                self.prompt = message
                return json.dumps({
                    "summary": "Create a runnable app",
                    "changes": [{
                        "path": "main.py",
                        "rationale": "Implement the requested app.",
                        "content": "print('ready')\n",
                    }],
                })

        provider = CapturingProvider({})
        request = CodeProposalRequest(
            task="Build a complete app",
            files=[],
            allow_new_files=True,
        )
        await create_code_proposal(provider, request)
        self.assertIn("not merely plan", provider.prompt)
        self.assertIn("Do not ask", provider.prompt)
        self.assertIn("complete, runnable first version", provider.prompt)


    async def test_chat_request_sends_capability_boundary_to_provider(self):
        from unittest.mock import patch
        from dexter.providers.openai_compatible import OpenAICompatibleProvider

        class FakeResponse:
            status_code = 200

            def raise_for_status(self):
                pass

            def json(self):
                return {"choices": [{"message": {"content": "Open Build to generate the project."}}]}

        class FakeAsyncClient:
            def __init__(self):
                self.request_payload = None

            async def __aenter__(self):
                return self

            async def __aexit__(self, exc_type, exc, tb):
                return False

            async def post(self, url, headers, json):
                self.request_payload = json
                return FakeResponse()

        fake_client = FakeAsyncClient()
        provider = OpenAICompatibleProvider(
            base_url="https://provider.example/v1",
            api_key="test-key",
            model="test-model",
        )
        with patch("dexter.providers.openai_compatible.httpx.AsyncClient", return_value=fake_client):
            reply = await provider.reply("Go ahead and build it.", [])

        self.assertEqual(reply, "Open Build to generate the project.")
        messages = fake_client.request_payload["messages"]
        self.assertEqual(messages[-1], {"role": "user", "content": "Go ahead and build it."})
        system_prompt = messages[0]["content"]
        self.assertIn("Normal Chat can discuss, design, explain", system_prompt)
        self.assertIn("do not produce a giant fake", system_prompt)
        self.assertIn("do not repeat the outline or ask for approval again", system_prompt)
        self.assertIn("Build > Generate project files", system_prompt)
        self.assertIn("A code proposal is not a ZIP or a built APK", system_prompt)


if __name__ == "__main__":
    unittest.main()
