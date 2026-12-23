"""Dry acceptance gate for the 48 published C++03 preprocessing statements.

This is intentionally independent of coverage totals. A wrong title or an empty
or incomplete group cannot be hidden by an otherwise plausible FULL row.
"""

import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys


CORPUS = "cpp/03"
REPOSITORY = Path(__file__).resolve().parents[2]
# Pinned requirements of #158/#207, cross-checked with the published manifest.
# Do not replace this inventory with a count obtained from the report.
EXPECTED = {
    "16.1/1": "Controlling Conditional Inclusion",
    "16.1/2": "Tokens After Macro Replacement",
    "16.1/3": "Nonzero Conditions for #if and #elif",
    "16.1/4": "Evaluating the Controlling Expression",
    "16.1/5": "#ifdef and #ifndef",
    "16.1/6": "Order of Conditional Groups",
    "16.2/1": "Source File Inclusion",
    "16.2/2": "Angle-Bracket Inclusion",
    "16.2/3": "Quoted Inclusion",
    "16.2/4": "Computed Inclusion",
    "16.2/5": "Mapping Header Names to Files",
    "16.2/6": "Nested Inclusion",
    "16.3.1/1": "Argument Substitution",
    "16.3.2/1": "The # Operator Requires a Parameter",
    "16.3.2/2": "How # Stringizes",
    "16.3.3/1": "Placement of ##",
    "16.3.3/2": "Parameters Next to ##",
    "16.3.3/3": "Concatenation by ##",
    "16.3.4/1": "Rescanning After Substitution",
    "16.3.4/2": "Self-Reference During Rescanning",
    "16.3.5/1": "Lifetime of a Macro Definition",
    "16.3.5/2": "The #undef Directive",
    "16.3/1": "Identical Replacement Lists",
    "16.3/10": "Building the Argument List",
    "16.3/2": "Redefining Object-Like Macros",
    "16.3/3": "Redefining Function-Like Macros",
    "16.3/4": "Invocation Argument Count",
    "16.3/5": "Unique Parameter Names",
    "16.3/6": "Macro Names and White Space",
    "16.3/7": "Identifier After # at Directive Position",
    "16.3/8": "Object-Like Macro Expansion",
    "16.3/9": "Function-Like Macro Expansion",
    "16.4/1": "The #line String Literal",
    "16.4/2": "Counting Source Lines",
    "16.4/3": "#line With a Digit Sequence",
    "16.4/4": "#line With a File Name",
    "16.4/5": "#line With Macro Tokens",
    "16.5/1": "The #error Directive",
    "16.6/1": "The #pragma Directive",
    "16.7/1": "The Null Directive",
    "16.8/1": "Predefined Macro Names",
    "16.8/2": "Stability of Predefined Values",
    "16.8/3": "Redefining Predefined Names",
    "16/1": "Preprocessing Directives",
    "16/2": "White Space Inside a Directive",
    "16/3": "What Preprocessing Does",
    "16/4": "Macro Expansion Inside Directives",
    "2.13.4/3": "String Literal Concatenation",
}
GAPS = ("failed", "skipped", "aborted", "notRun", "incompleteContainers")


class AcceptanceError(ValueError):
    """A reproducible acceptance failure, not an unexpected tool crash."""


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise AcceptanceError(f"Duplicate JSON field: {key}")
        result[key] = value
    return result


def parse_json(text):
    return json.loads(text, object_pairs_hook=unique_object)


def read_json(path):
    return parse_json(path.read_text(encoding="utf-8-sig"))


def in_scope(locator):
    return isinstance(locator, str) and (
        locator == "2.13.4/3" or locator.startswith(("16/", "16."))
    )


def exact_inventory(actual, origin):
    missing = sorted(EXPECTED.keys() - actual.keys())
    extra = sorted(actual.keys() - EXPECTED.keys())
    errors = [f"{origin}: missing {CORPUS}:{key}" for key in missing]
    errors.extend(f"{origin}: unexpected published {CORPUS}:{key}" for key in extra)
    for key in sorted(actual.keys() & EXPECTED.keys()):
        if actual[key] != EXPECTED[key]:
            errors.append(f"{origin}: wrong title for {CORPUS}:{key}: {actual[key]!r} "
                          f"(expected {EXPECTED[key]!r})")
    if errors:
        raise AcceptanceError("\n".join(errors))


def verify_catalog(root):
    corpus = root / "specifications" / CORPUS
    manifest = corpus / "meta/paragraphs.jsonl"
    published = {}
    seen = set()
    for line in manifest.read_text(encoding="utf-8-sig").splitlines():
        if not line.strip():
            continue
        entry = parse_json(line)
        locator = entry["paragraph"]
        if not in_scope(locator):
            continue
        if locator in seen:
            raise AcceptanceError(f"Manifest: duplicate {CORPUS}:{locator}")
        seen.add(locator)
        if entry["status"] == "excluded":
            continue
        if entry["status"] not in ("published", "tested"):
            raise AcceptanceError(f"Manifest: invalid status for {CORPUS}:{locator}")
        path = (corpus / entry["file"]).resolve()
        if path.parent != (corpus / "statements").resolve():
            raise AcceptanceError(f"Manifest: invalid statement path for {CORPUS}:{locator}")
        title = next((line[2:].strip() for line in path.read_text(encoding="utf-8-sig").splitlines()
                      if line.startswith("# ")), None)
        published[locator] = title
    exact_inventory(published, "Manifest")


def verify_report(report):
    if not isinstance(report, dict) or not isinstance(report.get("statements"), list):
        raise AcceptanceError("Report: missing statement rows")
    rows = {}
    for row in report["statements"]:
        # Other corpora may intentionally reuse a locator; they never satisfy this gate.
        if row.get("corpus") != CORPUS or not in_scope(row.get("id")):
            continue
        locator = row["id"]
        if locator in rows:
            raise AcceptanceError(f"Report: duplicate {CORPUS}:{locator}")
        rows[locator] = row
    exact_inventory({key: row.get("title") for key, row in rows.items()}, "Report")
    errors = []
    for locator, row in sorted(rows.items()):
        defects = []
        if row.get("status") != "FULL":
            defects.append(f"status={row.get('status')!r}")
        if row.get("hasGroup") is not True:
            defects.append("no executable group")
        passed = row.get("passed")
        if type(passed) is not int or passed <= 0:
            defects.append(f"passed={passed!r}; expected a positive integer")
        for field in GAPS:
            count = row.get(field)
            # bool and a missing field must not masquerade as an integer zero.
            if type(count) is not int or count != 0:
                defects.append(f"{field}={count!r}; expected zero")
        if row.get("missing") != []:
            defects.append(f"missing={row.get('missing')!r}; expected an empty list")
        if defects:
            errors.append(f"{CORPUS}:{locator}: " + "; ".join(defects))
    if errors:
        raise AcceptanceError("\n".join(errors))
    return len(rows)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def git_revision(root):
    def git(*args):
        return subprocess.check_output(["git", "-C", str(root), *args], text=True).strip()

    # An artifact comparison must identify the revision that actually supplied the tests.
    if git("status", "--porcelain", "--untracked-files=normal"):
        raise AcceptanceError("Revision metadata requires a clean source checkout")
    return {"commit": git("rev-parse", "HEAD"), "tree": git("rev-parse", "HEAD^{tree}")}


def record_revision(report_path, metadata_path, revision):
    metadata = {**revision, "reportSha256": digest(report_path)}
    metadata_path.write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")


def compare_artifact(local, directory, revision):
    ci_path = directory / "current.json"
    metadata = read_json(directory / "current-revision.json")
    if any(metadata.get(key) != value for key, value in revision.items()):
        raise AcceptanceError("CI artifact revision does not match the exact local commit/tree")
    if metadata.get("reportSha256") != digest(ci_path):
        raise AcceptanceError("CI artifact current.json SHA-256 does not match revision metadata")
    ci = read_json(ci_path)
    verify_report(ci)
    # At one revision the complete report, including non-target rows and counters,
    # must agree. This is a reproducibility check, not a FULL requirement for other rows.
    if local != ci:
        raise AcceptanceError("CI and local reports differ at the same revision")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("report", type=Path, help="Maven statement-coverage.json or downloaded current.json")
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--record-revision", type=Path, help="write commit/tree/report SHA-256 metadata")
    modes.add_argument("--compare-artifact", type=Path, help="compare against the downloaded CI artifact directory")
    args = parser.parse_args(argv)
    try:
        verify_catalog(REPOSITORY)
        report = read_json(args.report)
        count = verify_report(report)
        if args.record_revision:
            record_revision(args.report, args.record_revision, git_revision(REPOSITORY))
        if args.compare_artifact:
            compare_artifact(report, args.compare_artifact, git_revision(REPOSITORY))
        print(f"C++03 preprocessor: {count}/{len(EXPECTED)} FULL; every required group passed")
        if args.compare_artifact:
            print("CI and local reports match at the exact commit/tree")
        return 0
    except (AcceptanceError, OSError, KeyError, TypeError, AttributeError, json.JSONDecodeError,
            subprocess.CalledProcessError) as failure:
        print(f"C++03 preprocessor acceptance failed:\n{failure}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
