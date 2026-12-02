#!/usr/bin/env python3
"""Check statement-to-test traceability and manifest consistency."""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

LOCATOR_RE = re.compile(
    r"^Paragraph \*\*([0-9A-E]+(?:\.[0-9]+[a-z]?)*/[0-9]+[a-z]?(?:\.[0-9]+[a-z]?)*)\*\*\.$"
)
PUBLISHED_STATUSES = {"published", "tested"}


def statement_locator(path: Path) -> str | None:
    in_locator = False
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        if line.strip() == "## Locator":
            in_locator = True
            continue
        if in_locator and line.startswith("## "):
            return None
        if in_locator:
            match = LOCATOR_RE.match(line.strip())
            if match:
                return match.group(1)
    return None


def find_test(tests_dir: Path, test_id: str) -> Path | None:
    for candidate in tests_dir.rglob(f"{test_id}.*"):
        if candidate.is_file():
            return candidate
    return None


def main() -> int:
    default_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--manifest",
        type=Path,
        default=default_root / "meta" / "paragraphs.jsonl",
        help="paragraph manifest (default: meta/paragraphs.jsonl)",
    )
    parser.add_argument(
        "--statements",
        type=Path,
        default=default_root / "statements",
        help="statement directory (default: statements/)",
    )
    parser.add_argument(
        "--tests",
        type=Path,
        default=default_root / "tests",
        help="test directory (default: tests/)",
    )
    args = parser.parse_args()
    root = args.manifest.resolve().parent.parent

    if not args.manifest.exists():
        print(f"manifest not found: {args.manifest}", file=sys.stderr)
        return 1

    errors: list[str] = []
    rows: dict[str, dict] = {}
    for line_number, line in enumerate(
        args.manifest.read_text(encoding="utf-8-sig").splitlines(), 1
    ):
        if not line.strip():
            continue
        try:
            row = json.loads(line)
        except json.JSONDecodeError as error:
            errors.append(f"{args.manifest}:{line_number}: invalid JSON: {error}")
            continue
        paragraph = row.get("paragraph")
        if not paragraph:
            errors.append(f"{args.manifest}:{line_number}: missing paragraph")
            continue
        if paragraph in rows:
            errors.append(f"{args.manifest}:{line_number}: duplicate paragraph {paragraph}")
        rows[paragraph] = row

    statement_files = sorted(args.statements.glob("*.md"))
    for path in statement_files:
        locator = statement_locator(path)
        if not locator:
            errors.append(f"{path}: missing or invalid Locator")
            continue
        if locator not in rows:
            errors.append(f"{path}: paragraph {locator} is not in the manifest")
            continue
        row = rows[locator]
        if row.get("file") and Path(root / row["file"]).resolve() != path.resolve():
            errors.append(
                f"{path}: manifest file mismatch: {row['file']!r}"
            )

    for paragraph, row in rows.items():
        status = row.get("status")
        if status in PUBLISHED_STATUSES:
            file_name = row.get("file")
            if not file_name:
                errors.append(f"{paragraph}: published row has no file")
            elif not (root / file_name).exists():
                errors.append(f"{paragraph}: statement file not found: {file_name}")
        tests = row.get("tests", [])
        if status in PUBLISHED_STATUSES and not tests:
            errors.append(f"{paragraph}: published row has no tests")
        for test_id in tests:
            if not find_test(args.tests, test_id):
                errors.append(f"{paragraph}: test not found: {test_id}")

    if errors:
        for error in errors:
            print(error, file=sys.stderr)
        return 1

    print(f"OK: {len(statement_files)} statements, {len(rows)} manifest rows")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())


