"""Regression fixtures for the corpus inventory validator."""

import json
from pathlib import Path
import tempfile
import unittest

from check_coverage import build_index


class CorpusIndexTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        root = Path(directory.name)
        self.manifest = root / "paragraphs.jsonl"
        self.statements = root / "statements"
        self.tests = root / "tests"
        self.statements.mkdir()
        self.tests.mkdir()
        self.rows = []

    def statement(self, locator, test_id, suffix=".cpp", *, directory=None, markdown_locator=None):
        stem = locator.replace("/", "-")
        self.rows.append({
            "paragraph": locator,
            "status": "published",
            "file": f"statements/{stem}.md",
            "tests": [test_id],
        })
        (self.statements / f"{stem}.md").write_text(
            f"# Title for {locator}\n\n## Locator\n\n"
            f"Paragraph **{markdown_locator or locator}**.\n",
            encoding="utf-8",
        )
        self.example(directory or stem, test_id, suffix)

    def example(self, directory, test_id, suffix=".cpp"):
        parent = self.tests / directory
        parent.mkdir(parents=True, exist_ok=True)
        (parent / (test_id + suffix)).write_text("// fixture\n", encoding="utf-8")

    def index(self):
        self.manifest.write_text(
            "".join(json.dumps(row) + "\n" for row in self.rows), encoding="utf-8"
        )
        return build_index(self.manifest, self.statements, self.tests)

    def test_builds_published_index_and_counts_exclusions_separately(self):
        self.statement("5/3", "t_5_3_001")
        self.statement("17.1/2", "t_17_1_2_001", ".fail.cpp")
        self.rows.append({"paragraph": "1.3.2", "status": "excluded"})

        index, errors = self.index()

        self.assertEqual([], errors)
        self.assertEqual({
            "inventory": 3, "published": 2, "language": 1, "library": 1,
            "annex": 0, "excluded": 1, "examples": 2,
        }, index["summary"])
        self.assertEqual({
            "title": "Title for 17.1/2", "file": "statements/17.1-2.md",
            "examples": [{"id": "t_17_1_2_001", "file": "tests/17.1-2/t_17_1_2_001.fail.cpp"}],
        }, index["statements"]["17.1/2"])

    def test_rejects_artificial_5_3_collision(self):
        self.statement("5/3", "t_5_3_001")
        self.statement("5.3/1", "t_5_3_001")

        index, errors = self.index()

        self.assertEqual({}, index)
        self.assertTrue(any("duplicate example ID t_5_3_001" in error for error in errors))
        self.assertTrue(any("duplicate example file ID t_5_3_001" in error for error in errors))

    def test_rejects_even_unique_example_id_in_wrong_directory(self):
        self.statement("5.3/1", "t_5_3_1_001", directory="5-3")

        _, errors = self.index()

        self.assertTrue(any("must be directly in" in error and "5.3-1" in error for error in errors))

    def test_rejects_unlisted_example_and_missing_manifest_example(self):
        self.statement("5/3", "t_5_3_001")
        self.rows[0]["tests"] = ["t_missing"]

        _, errors = self.index()

        self.assertTrue(any("not in the manifest" in error for error in errors))
        self.assertTrue(any("example file not found for t_missing" in error for error in errors))

    def test_rejects_wrong_locator_and_undeclared_statement(self):
        self.statement("5/3", "t_5_3_001", markdown_locator="5.3/1")
        (self.statements / "other.md").write_text("# Orphan\n", encoding="utf-8")

        _, errors = self.index()

        self.assertTrue(any("Locator does not match" in error for error in errors))
        self.assertTrue(any("not declared by a published row" in error for error in errors))

    def test_rejects_duplicate_manifest_paragraph_and_missing_statement(self):
        self.statement("5/3", "t_5_3_001")
        self.rows.append(dict(self.rows[0]))
        (self.statements / "5-3.md").unlink()

        _, errors = self.index()

        self.assertTrue(any("duplicate paragraph 5/3" in error for error in errors))
        self.assertTrue(any("statement file not found" in error for error in errors))


if __name__ == "__main__":
    unittest.main()
