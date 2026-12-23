import copy
import hashlib
import unittest

from verify_cpp03_contracts_baseline import AcceptanceError, ROOT, SNAPSHOT, check_selection, read_json


class ContractsBaselineTest(unittest.TestCase):
    def setUp(self):
        self.snapshot = read_json(SNAPSHOT)
        scope = self.snapshot["selection"]
        # The deferred locators participate in selection, but their statuses are not constrained.
        rows = [dict(corpus="cpp/03", **row) for row in self.snapshot["statements"]]
        rows.extend(dict(corpus="cpp/03", id=locator) for locator in
                    [*scope["deferred"], scope["excludedAlreadyFull"]])
        rows.append(dict(corpus="java/21", id=rows[0]["id"], title="Unrelated"))
        self.report = {"statements": rows}

    def test_historical_snapshot_includes_suffix_locators_and_exact_counts(self):
        ids = {row["id"] for row in self.snapshot["statements"]}
        self.assertTrue({"3.4.3.1/1a", "3.4.2/2a"} <= ids)
        self.assertEqual({"FULL": 0, "PARTIAL": 2, "UNCOVERED": 330},
                         check_selection(self.report, self.snapshot))

    def test_historical_graph_files_and_sources_match_the_recorded_hashes(self):
        fixtures = ROOT / "src/test/resources/fixtures/cpp/03"
        directory = fixtures / "contracts"
        manifest = read_json(directory / "snapshot-manifest.json")
        self.assertEqual(self.snapshot["commit"], manifest["commit"])
        self.assertEqual(self.snapshot["tree"], manifest["tree"])
        self.assertEqual(12, len(manifest["snapshotSha256"]))
        for name, expected in manifest["snapshotSha256"].items():
            self.assertEqual(expected, hashlib.sha256((directory / "historical" / name).read_bytes()).hexdigest())
        for name, expected in manifest["sourceSha256"].items():
            source = (fixtures if name == "Counter.cpp" else directory) / name
            self.assertEqual(expected, hashlib.sha256(source.read_bytes()).hexdigest())

    def test_historical_title_status_or_missing_requirement_cannot_change(self):
        for key, value in (("title", "Wrong title"), ("status", "FULL"), ("missing", ["Different gap"])):
            with self.subTest(key=key):
                wrong = copy.deepcopy(self.report)
                wrong["statements"][0][key] = value
                with self.assertRaisesRegex(AcceptanceError, "Historical title/status"):
                    check_selection(wrong, self.snapshot)

    def test_foreign_corpus_does_not_replace_a_missing_locator(self):
        wrong = copy.deepcopy(self.report)
        wrong["statements"].pop(0)
        with self.assertRaisesRegex(AcceptanceError, "exact 332-locator"):
            check_selection(wrong, self.snapshot)


if __name__ == "__main__":
    unittest.main()
