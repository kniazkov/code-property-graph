"""Reproduce the #319 compiler observations without linking, headers or execution.

Archived observations are evidence about the named compiler versions, not a
golden answer for another compiler or a normative definition of C++03.
"""

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[2]
CORPUS = Path("specifications/cpp/03/tests/2.2-2")
MINIMAL = Path("src/test/resources/fixtures/cpp/03/lexical/ucn")
VALUES = ("00E9", "0041", "001F", "007F")
MODES = ("-pedantic", "-pedantic-errors")
CORPUS_NAMES = ("t_2_2_2_001.cpp", "t_2_2_2_002.fail.cpp",
                "t_2_2_2_003.fail.cpp", "t_2_2_2_004.fail.cpp")


def inputs():
    rows = []
    for value, corpus_name in zip(VALUES, CORPUS_NAMES):
        for kind, path in (("corpus", CORPUS / corpus_name),
                           ("direct", MINIMAL / f"U{value}-direct.cpp"),
                           ("macro", MINIMAL / f"U{value}-macro.cpp")):
            rows.append({"codePoint": f"U+{value}", "kind": kind, "source": path.as_posix(),
                         "sourceSha256": hashlib.sha256((ROOT / path).read_bytes()).hexdigest(),
                         "corpusExpectation": "well_formed" if value == "00E9" else "ill_formed"})
    return rows


def classify(returncode, stderr, stdout="", execution_error=None):
    """A failure of invocation or a different diagnostic is not a rejected UCN."""
    if execution_error is not None or returncode is None or returncode < 0:
        return "inconclusive_environment"
    if returncode == 0:
        return "accepted_without_output" if not stderr.strip() and not stdout.strip() else "accepted_with_output"
    errors = [line.lower() for line in stderr.splitlines() if "error:" in line.lower()]
    if any("universal character name" in line or "universal-character-name" in line
           for line in errors):
        return "rejected_with_ucn_diagnostic"
    return "inconclusive_other_failure"


def run(command):
    try:
        process = subprocess.run(command, cwd=ROOT, env=dict(os.environ, LC_ALL="C"),
                                 capture_output=True, text=True, encoding="utf-8", errors="replace",
                                 timeout=30, check=False)
        return {"exitStatus": process.returncode, "stdout": process.stdout, "stderr": process.stderr,
                "executionError": None}
    except (OSError, subprocess.TimeoutExpired) as failure:
        return {"exitStatus": None, "stdout": "", "stderr": "", "executionError": str(failure)}


def probe(compilers):
    records = []
    for compiler in compilers:
        version = run([compiler, "--version"])
        target = run([compiler, "-dumpmachine"])
        observations = []
        for case in inputs():
            for mode in MODES:
                flags = ["-std=c++03", mode, "-fsyntax-only", "-fdiagnostics-color=never"]
                result = run([compiler, *flags, case["source"]])
                observations.append(dict(case, flags=flags, **result,
                    classification=classify(result["exitStatus"], result["stderr"],
                                            result["stdout"], result["executionError"])))
        records.append({"command": compiler, "version": version, "target": target, "observations": observations})
    return {"schema": 1, "locale": "C", "compilers": records}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gcc", default="g++")
    parser.add_argument("--clang", default="clang++")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args(argv)
    result = probe([args.gcc, args.clang])
    data = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
    if args.output:
        args.output.write_text(data, encoding="utf-8")
    else:
        print(data, end="")
    # A report remains useful on a different compiler, but an environmental/other
    # failure leaves a case inconclusive and must not be presented as evidence.
    return int(any(item["classification"].startswith("inconclusive")
                   for compiler in result["compilers"] for item in compiler["observations"]))


if __name__ == "__main__":
    sys.exit(main())
