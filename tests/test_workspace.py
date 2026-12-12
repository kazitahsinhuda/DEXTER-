import unittest

from pydantic import ValidationError

from dexter.agent.workspace import inspect_workspace
from dexter.schemas import WorkspaceInspectRequest


class WorkspaceInspectionTests(unittest.TestCase):
    def test_inspects_file_structure_imports_and_declarations(self):
        request = WorkspaceInspectRequest(
            project_name="Demo",
            files=[
                {
                    "path": "src/main.py",
                    "content": "import os\nfrom pathlib import Path\n\nclass App:\n    pass\n# TODO: finish",
                },
                {"path": "README.md", "content": "# Demo\n"},
            ],
        )
        result = inspect_workspace(request)
        self.assertEqual(result.file_count, 2)
        self.assertIn("src", result.directories)
        main = result.files[0]
        self.assertEqual(main.path, "src/main.py")
        self.assertIn("os", main.imports)
        self.assertIn("Path", main.imports)
        self.assertIn("App", main.declarations)
        self.assertEqual(main.todo_count, 1)

    def test_rejects_duplicate_paths(self):
        with self.assertRaises(ValidationError):
            WorkspaceInspectRequest(files=[
                {"path": "same.py", "content": "x=1"},
                {"path": "same.py", "content": "x=2"},
            ])

    def test_rejects_unsafe_path_segments(self):
        for path in ("/absolute.py", "src//main.py", "src/./main.py", "src\\\\main.py"):
            with self.subTest(path=path):
                with self.assertRaises(ValidationError):
                    WorkspaceInspectRequest(files=[{"path": path, "content": "x"}])

    def test_rejects_parent_directory_traversal(self):
        with self.assertRaises(ValidationError):
            WorkspaceInspectRequest(files=[
                {"path": "../outside.py", "content": "unsafe"}
            ])

    def test_rejects_oversized_snapshot(self):
        with self.assertRaises(ValidationError):
            WorkspaceInspectRequest(files=[
                {"path": "large.txt", "content": "x" * 1_000_001}
            ])


if __name__ == "__main__":
    unittest.main()
