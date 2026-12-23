"""Test the recorded experiment and classifier without requiring a host compiler."""

import json
import unittest

from probe_cpp03_ucn import ROOT, MODES, classify, inputs


class UcnProbeTest(unittest.TestCase):
    def test_outcome_classification_does_not_equate_nonzero_with_ucn_rejection(self):
        self.assertEqual("accepted_without_output", classify(0, ""))
        self.assertEqual("accepted_with_output", classify(0, "a.cpp:2: warning: extension"))
        self.assertEqual("rejected_with_ucn_diagnostic",
                         classify(1, "a.cpp:1:10: error: universal character name refers to a control character"))
        self.assertEqual("inconclusive_other_failure", classify(1, "error: unknown argument -std=c++03"))
        self.assertEqual("inconclusive_other_failure", classify(1, "fatal error: header not found"))
        self.assertEqual("inconclusive_environment", classify(-9, ""))
        self.assertEqual("inconclusive_environment", classify(None, "", execution_error="compiler missing"))

    def test_archived_observations_cover_every_input_and_flag_without_environment_failure(self):
        archive = json.loads((ROOT / "docs/cpp03-ucn-research.json").read_text(encoding="utf-8"))
        self.assertEqual(1, archive["schema"])
        self.assertEqual("C", archive["locale"])
        cases = {(item["source"], mode): item for item in inputs() for mode in MODES}
        self.assertEqual(24, len(cases))
        self.assertEqual(["g++", "clang++"], [item["command"] for item in archive["compilers"]])
        for compiler in archive["compilers"]:
            self.assertEqual(0, compiler["version"]["exitStatus"])
            self.assertEqual(0, compiler["target"]["exitStatus"])
            self.assertTrue(compiler["version"]["stdout"].strip())
            self.assertTrue(compiler["target"]["stdout"].strip())
            observed = {(item["source"], item["flags"][1]): item for item in compiler["observations"]}
            self.assertEqual(len(compiler["observations"]), len(observed))
            self.assertEqual(cases.keys(), observed.keys())
            for key, item in observed.items():
                with self.subTest(compiler=compiler["command"], source=key):
                    source, mode = key
                    self.assertEqual(["-std=c++03", mode, "-fsyntax-only", "-fdiagnostics-color=never"], item["flags"])
                    expected = cases[key]
                    self.assertEqual(expected, {name: item[name] for name in expected})
                    self.assertIsNone(item["executionError"])
                    self.assertEqual(item["classification"], classify(item["exitStatus"], item["stderr"],
                                                                      item["stdout"], item["executionError"]))
                    # These checks describe the ARCHIVED versions, not whatever
                    # compiler happens to be installed on a future CI worker.
                    accepted = compiler["command"] == "g++" or item["codePoint"] == "U+00E9"
                    self.assertEqual(0 if accepted else 1, item["exitStatus"])
                    warning = compiler["command"] == "clang++" and accepted and item["kind"] == "direct"
                    expected_class = "accepted_with_output" if warning else (
                        "accepted_without_output" if accepted else "rejected_with_ucn_diagnostic")
                    self.assertEqual(expected_class, item["classification"])
                    if warning:
                        self.assertIn("expression result unused", item["stderr"])
                        self.assertNotIn("error:", item["stderr"])
                    if not accepted:
                        self.assertIn("universal character name", item["stderr"].lower())


if __name__ == "__main__":
    unittest.main()
