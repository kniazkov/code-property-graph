import json
from pathlib import Path
import tempfile
import unittest

from statement_coverage_summary import bounded_summary, compare, publish


def report(*rows):
    return {
        "summary": {
            "total": dict(published=len(rows), full=0, partial=0, uncovered=len(rows),
                          excluded=0, percent=0),
        },
        "statements": [
            dict(corpus=corpus, id=locator, status=status, hasGroup=has_group,
                 missing=["Boundary case"] if status == "PARTIAL" else [],
                 failed=int(status == "PARTIAL"))
            for corpus, locator, status, has_group in rows
        ],
    }


class StatementCoverageSummaryTest(unittest.TestCase):

    def test_regression_in_analyzer_coverage_is_reported(self):
        baseline = report(("cpp/03", "1/1", "FULL", True), ("cpp/03", "1/2", "PARTIAL", True),
                          ("cpp/03", "1/3", "UNCOVERED", False), ("cpp/03", "1/4", "FULL", True),
                          ("cpp/03", "1/6", "UNCOVERED", True),
                          ("java/21", "1/1", "FULL", True))
        current = report(("cpp/03", "1/1", "PARTIAL", True), ("cpp/03", "1/2", "UNCOVERED", False),
                         ("cpp/03", "1/3", "FULL", True), ("cpp/03", "1/5", "UNCOVERED", False),
                         ("cpp/03", "1/6", "UNCOVERED", False),
                         ("java/21", "1/1", "FULL", True))
        changes = compare(baseline, current)
        self.assertEqual([("cpp/03", "1/3")], changes["addedGroups"])
        self.assertEqual([("cpp/03", key) for key in ("1/2", "1/4", "1/6")], changes["lostGroups"])
        self.assertEqual([("cpp/03", "1/5")], changes["publishedAdded"])
        self.assertEqual([("cpp/03", "1/4")], changes["publishedRemoved"])
        self.assertEqual([
            ("cpp/03", "1/1", "FULL", "PARTIAL"),
            ("cpp/03", "1/2", "PARTIAL", "UNCOVERED"),
            ("cpp/03", "1/3", "UNCOVERED", "FULL"),
        ], changes["statusChanges"])
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory / "baseline.json").write_text(json.dumps(baseline), encoding="utf-8")
            current_file = directory / "current.json"
            current_file.write_text(json.dumps(current), encoding="utf-8")
            summary = publish(directory)
            self.assertIn("cpp/03:1/1: FULL → PARTIAL", summary)
            self.assertIn("Lost checks (3)", summary)
            self.assertIn("Partially covered (1)", summary)
            self.assertEqual(["cpp/03", "1/1", "FULL", "PARTIAL"],
                             json.loads((directory / "changes.json").read_text())["statusChanges"][0])
            self.assertEqual(current, json.loads(current_file.read_text()))

    def test_first_run_is_not_a_regression(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            current = report(("cpp/03", "1/1", "FULL", True))
            (directory / "current.json").write_text(json.dumps(current), encoding="utf-8")
            (directory / "baseline-status.txt").write_text("No baseline report: initial run.")
            summary = publish(directory)
            self.assertIn("No baseline report: initial run.", summary)
            self.assertIn("Fully covered (1)", summary)
            self.assertNotIn("Lost checks", summary)
            self.assertFalse((directory / "changes.json").exists())

    def test_no_current_report_has_a_diagnostic(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            self.assertIn("No current report was generated", publish(directory))
            self.assertTrue((directory / "summary.md").is_file())

    def test_job_summary_respects_a_byte_limit(self):
        summary = bounded_summary(["Overview", "→" * 500, "Small section"], budget=200)
        self.assertLess(len(summary.encode("utf-8")), 200)
        self.assertIn("Small section", summary)
        self.assertIn("summary.md", summary)
