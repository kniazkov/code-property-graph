import copy
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

from verify_cpp03_preprocessor import (
    AcceptanceError, CORPUS, EXPECTED, GAPS, REPOSITORY, compare_artifact,
    digest, read_json, record_revision, verify_catalog, verify_report,
)


def complete_report():
    rows = [
        dict(corpus=CORPUS, id=locator, title=title, status="FULL",
             hasGroup=True, missing=[], passed=1, **{gap: 0 for gap in GAPS})
        for locator, title in EXPECTED.items()
    ]
    # Other statements are not required to be FULL by this acceptance gate.
    rows.append(dict(corpus=CORPUS, id="1/1", title="Unrelated",
                     status="PARTIAL", hasGroup=True, missing=["Other work"],
                     passed=1, failed=1))
    return dict(summary={"total": {"full": 48}}, statements=rows)


class PreprocessorAcceptanceTest(unittest.TestCase):
    def test_exact_target_set_is_independent_of_report_totals_and_other_corpora(self):
        self.assertEqual(48, len(EXPECTED))
        self.assertEqual(47, sum(key.startswith(("16/", "16.")) for key in EXPECTED))
        self.assertEqual("String Literal Concatenation", EXPECTED["2.13.4/3"])
        verify_catalog(REPOSITORY)
        report = complete_report()
        report["summary"]["total"]["full"] = 0
        report["statements"].append(dict(report["statements"][0], corpus="java/21", status="UNCOVERED"))
        self.assertEqual(48, verify_report(report))

    def test_missing_row_cannot_be_replaced_by_a_different_corpus(self):
        report = complete_report()
        missing = report["statements"].pop(0)
        report["statements"].append(dict(missing, corpus="java/21"))
        with self.assertRaisesRegex(AcceptanceError, "missing cpp/03:"):
            verify_report(report)

    def test_in_scope_duplicate_and_unexpected_rows_are_rejected(self):
        report = complete_report()
        report["statements"].append(copy.deepcopy(report["statements"][0]))
        with self.assertRaisesRegex(AcceptanceError, "duplicate cpp/03:"):
            verify_report(report)
        report = complete_report()
        report["statements"].append(dict(report["statements"][0], id="16/99"))
        with self.assertRaisesRegex(AcceptanceError, "unexpected published cpp/03:16/99"):
            verify_report(report)

    def test_full_label_cannot_hide_a_false_or_incomplete_group(self):
        cases = {
            "status": ["PARTIAL", "UNCOVERED", None],
            "hasGroup": [False, 1, None],
            "passed": [0, -1, True, "1", "", [], None],
            "missing": [["Unproved boundary"], None, ""],
            **{field: [1, -1, False, "0", "", [], None] for field in GAPS},
        }
        for field, values in cases.items():
            for value in values:
                with self.subTest(field=field, value=value):
                    report = complete_report()
                    report["statements"][0][field] = value
                    with self.assertRaises(AcceptanceError):
                        verify_report(report)
        for field in ("status", "hasGroup", "passed", "missing", *GAPS):
            with self.subTest(absent_field=field):
                report = complete_report()
                del report["statements"][0][field]
                with self.assertRaises(AcceptanceError):
                    verify_report(report)

    def test_wrong_title_rejected_even_when_the_id_exists_and_is_full(self):
        report = complete_report()
        report["statements"][0]["title"] = "Incorrect heading"
        with self.assertRaisesRegex(AcceptanceError, "wrong title"):
            verify_report(report)

    def test_empty_or_missing_report_is_rejected(self):
        for report in ({}, {"statements": []}, {"statements": None}):
            with self.subTest(report=report), self.assertRaises(AcceptanceError):
                verify_report(report)

    def test_manifest_cannot_hide_a_missing_duplicate_or_excluded_target(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            original = REPOSITORY / "specifications" / CORPUS
            fixture = root / "specifications" / CORPUS
            (fixture / "meta").mkdir(parents=True)
            (fixture / "statements").mkdir()
            rows = [json.loads(line) for line in (original / "meta/paragraphs.jsonl").read_text().splitlines()
                    if line.strip()]
            for row in rows:
                if row["paragraph"] in EXPECTED:
                    shutil.copyfile(original / row["file"], fixture / row["file"])
            manifest = fixture / "meta/paragraphs.jsonl"

            def set_rows(items):
                manifest.write_text("\n".join(json.dumps(item) for item in items) + "\n", encoding="utf-8")

            set_rows(rows)
            verify_catalog(root)
            target = next(row for row in rows if row["paragraph"] in EXPECTED)
            set_rows([row for row in rows if row != target])
            with self.assertRaisesRegex(AcceptanceError, "Manifest: missing"):
                verify_catalog(root)
            set_rows(rows + [target])
            with self.assertRaisesRegex(AcceptanceError, "Manifest: duplicate"):
                verify_catalog(root)
            set_rows([dict(row, status="excluded") if row == target else row for row in rows])
            with self.assertRaisesRegex(AcceptanceError, "Manifest: missing"):
                verify_catalog(root)
            set_rows(rows)
            (fixture / target["file"]).write_text("# Incorrect heading\n", encoding="utf-8")
            with self.assertRaisesRegex(AcceptanceError, "Manifest: wrong title"):
                verify_catalog(root)

    def test_artifact_comparison_requires_exact_revision_digest_and_complete_report(self):
        revision = {"commit": "a" * 40, "tree": "b" * 40}
        report = complete_report()
        with tempfile.TemporaryDirectory() as directory:
            artifact = Path(directory)
            current = artifact / "current.json"
            metadata = artifact / "current-revision.json"
            current.write_text(json.dumps(report), encoding="utf-8")
            record_revision(current, metadata, revision)
            compare_artifact(report, artifact, revision)
            self.assertEqual(digest(current), read_json(metadata)["reportSha256"])
            for field in ("commit", "tree"):
                with self.subTest(field=field), self.assertRaisesRegex(AcceptanceError, "exact local commit/tree"):
                    compare_artifact(report, artifact, dict(revision, **{field: "c" * 40}))
            changed = copy.deepcopy(report)
            changed["statements"][-1]["status"] = "UNCOVERED"
            current.write_text(json.dumps(changed), encoding="utf-8")
            with self.assertRaisesRegex(AcceptanceError, "SHA-256"):
                compare_artifact(report, artifact, revision)
            record_revision(current, metadata, revision)
            with self.assertRaisesRegex(AcceptanceError, "reports differ"):
                compare_artifact(report, artifact, revision)
            changed["statements"][0]["skipped"] = 1
            current.write_text(json.dumps(changed), encoding="utf-8")
            record_revision(current, metadata, revision)
            with self.assertRaisesRegex(AcceptanceError, "skipped=1"):
                compare_artifact(report, artifact, revision)

    def test_dry_cli_has_exit_status_and_leaves_report_untouched(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "current.json"
            report = complete_report()
            command = [sys.executable, "-B", str(REPOSITORY / ".github/scripts/verify_cpp03_preprocessor.py"), str(path)]
            path.write_text(json.dumps(report), encoding="utf-8")
            original = path.read_bytes()
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual(0, result.returncode, result.stderr)
            self.assertIn("48/48 FULL", result.stdout)
            self.assertEqual(original, path.read_bytes())
            report["statements"][0]["aborted"] = 1
            path.write_text(json.dumps(report), encoding="utf-8")
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual(1, result.returncode)
            self.assertIn("aborted=1", result.stderr)
            self.assertEqual(["current.json"], [item.name for item in path.parent.iterdir()])


if __name__ == "__main__":
    unittest.main()
