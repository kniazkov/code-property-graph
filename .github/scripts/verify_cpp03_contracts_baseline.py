"""Check the immutable #308 starting coverage against the archived CI report.

This is a historical comparison, not a requirement that future reports retain
the original UNCOVERED/PARTIAL statuses. The optional initial-report check is
for the #309 baseline-only change, with a separately generated local report.
"""

import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import sys

from verify_cpp03_preprocessor import AcceptanceError, read_json, verify_report


ROOT = Path(__file__).resolve().parents[2]
SNAPSHOT = ROOT / "docs/cpp03-contracts-baseline.json"


def check_selection(report, snapshot):
    corpus = {
        row["id"]: row for row in report["statements"] if row["corpus"] == "cpp/03"
    }
    if len(corpus) != sum(row["corpus"] == "cpp/03" for row in report["statements"]):
        raise AcceptanceError("Duplicate C++03 coverage locator in archived report")
    scope = snapshot["selection"]
    chapters = {
        locator for locator in corpus
        if locator.split("/")[0].split(".")[0] in scope["chapters"]
    }
    deferred = scope["deferred"]
    excluded = set(deferred) | {scope["excludedAlreadyFull"]}
    if len(deferred) != 57 or len(excluded) != 58 or not excluded <= chapters:
        raise AcceptanceError("Invalid 57 deferred locators or previously accepted concatenation")
    ids = chapters - excluded
    expected = {row["id"]: row for row in snapshot["statements"]}
    if len(expected) != len(snapshot["statements"]) or len(expected) != 332 or ids != expected.keys():
        raise AcceptanceError("The archived report does not match the exact 332-locator selection")
    for locator, expected_row in expected.items():
        actual = {key: corpus[locator][key] for key in expected_row}
        if actual != expected_row:
            raise AcceptanceError(f"Historical title/status or missing requirements differ at cpp/03:{locator}")
    counts = Counter(row["status"] for row in expected.values())
    actual_counts = {status: counts[status] for status in ("FULL", "PARTIAL", "UNCOVERED")}
    if actual_counts != snapshot["statusCounts"] or actual_counts != {"FULL": 0, "PARTIAL": 2, "UNCOVERED": 330}:
        raise AcceptanceError("The historical status counts do not match 0/2/330")
    return actual_counts


def verify_baseline(archived_path, snapshot):
    if hashlib.sha256(archived_path.read_bytes()).hexdigest() != snapshot["currentJsonSha256"]:
        raise AcceptanceError("The archived current.json SHA-256 does not match the accepted CI artifact")
    report = read_json(archived_path)
    if len(report["statements"]) != snapshot["published"] or report["summary"]["cpp/03/language"] != snapshot["language"]:
        raise AcceptanceError("The archived published inventory or language counts differ")
    verify_report(report)
    return report, check_selection(report, snapshot)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archived_report", type=Path, help="original current.json from the recorded CI artifact")
    parser.add_argument("--initial-report", type=Path,
                        help="separate local report from the baseline-only #309 revision")
    args = parser.parse_args(argv)
    try:
        snapshot = read_json(SNAPSHOT)
        archived, counts = verify_baseline(args.archived_report, snapshot)
        print("C++03 #308 baseline: 332 locators; "
              f"{counts['FULL']} FULL, {counts['PARTIAL']} PARTIAL, {counts['UNCOVERED']} UNCOVERED")
        if args.initial_report:
            if args.initial_report.samefile(args.archived_report):
                raise AcceptanceError("The initial report must be separately generated, not the archived file")
            if read_json(args.initial_report) != archived:
                raise AcceptanceError("The baseline-only revision changed the analyzer coverage report")
            print("Initial local report matches the complete archived report; 48 preprocessing statements remain FULL")
        return 0
    except (AcceptanceError, OSError, KeyError, TypeError, json.JSONDecodeError) as failure:
        print(f"C++03 contracts baseline verification failed: {failure}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
