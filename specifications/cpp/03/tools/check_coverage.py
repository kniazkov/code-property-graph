#!/usr/bin/env python3
"""Validate the C++03 corpus and build its published statement index."""

from __future__ import annotations

import argparse
from collections import Counter
import json
from pathlib import Path, PurePosixPath
import re
import sys

from check_statement import LOCATOR_RE, split_sections

PUBLISHED_STATUSES = {"published", "tested"}
TEST_ID_RE = re.compile(r"t_[A-Za-z0-9_]+")
SECTION_RE = re.compile(r"[0-9A-E]+(?:\.[0-9]+[a-z]?)*")


def read_manifest(manifest: Path, errors: list[str]) -> dict[str, dict]:
    rows = {}
    for number, line in enumerate(manifest.read_text(encoding="utf-8-sig").splitlines(), 1):
        if not line.strip():
            continue
        label = f"{manifest}:{number}"
        try:
            row = json.loads(line)
        except json.JSONDecodeError as error:
            errors.append(f"{label}: invalid JSON: {error}")
            continue
        locator = row.get("paragraph") if isinstance(row, dict) else None
        if not isinstance(locator, str):
            errors.append(f"{label}: invalid paragraph locator: {locator!r}")
            continue
        numbered = LOCATOR_RE.fullmatch(f"Paragraph **{locator}**.")
        excluded_section = row.get("status") == "excluded" and SECTION_RE.fullmatch(locator)
        if not (numbered or excluded_section):
            errors.append(f"{label}: invalid paragraph locator: {locator!r}")
            continue
        if locator in rows:
            errors.append(f"{label}: duplicate paragraph {locator}")
            continue
        rows[locator] = row
    if not rows:
        errors.append(f"{manifest}: no paragraph rows")
    return rows


def statement_details(
    statements: Path, published: dict[str, dict], errors: list[str]
) -> dict[str, str]:
    declared = {}
    for locator, row in published.items():
        name = row.get("file")
        if not isinstance(name, str):
            errors.append(f"{locator}: published row has no statement file")
            continue
        path = PurePosixPath(name)
        if path.parts[:-1] != ("statements",) or path.suffix != ".md" or name != path.as_posix():
            errors.append(f"{locator}: invalid statement path: {name!r}")
            continue
        if path.name in declared:
            errors.append(f"{locator}: statement path also declared by {declared[path.name]}: {name}")
            continue
        declared[path.name] = locator

    titles = {}
    for path in sorted(statements.rglob("*.md")):
        if path.parent != statements:
            errors.append(f"{path}: statement must be directly in {statements}")
            continue
        title, sections, _ = split_sections(path.read_text(encoding="utf-8-sig"))
        lines = [line.strip() for line in sections.get("Locator", []) if line.strip()]
        match = LOCATOR_RE.fullmatch(lines[0]) if len(lines) == 1 else None
        locator = declared.pop(path.name, None)
        if locator is None:
            errors.append(f"{path}: statement is not declared by a published row")
        elif not match or match[1] != locator:
            errors.append(f"{path}: Locator does not match manifest paragraph {locator}")
        elif not title:
            errors.append(f"{path}: missing statement title")
        else:
            titles[locator] = title
    for name, locator in declared.items():
        errors.append(f"{locator}: statement file not found: {statements / name}")
    return titles


def example_details(
    tests: Path, published: dict[str, dict], errors: list[str]
) -> dict[str, str]:
    owners = {}
    for locator, row in published.items():
        declared = row.get("tests")
        if not isinstance(declared, list) or not declared:
            errors.append(f"{locator}: published row has no example IDs")
            continue
        for test_id in declared:
            if not isinstance(test_id, str) or not TEST_ID_RE.fullmatch(test_id):
                errors.append(f"{locator}: invalid example ID: {test_id!r}")
                continue
            if test_id in owners:
                errors.append(f"{locator}: duplicate example ID {test_id} (also in {owners[test_id]})")
                continue
            owners[test_id] = locator

    paths = {}
    seen = {}
    for path in sorted(tests.rglob("*.cpp")):
        if not path.is_file():
            continue
        test_id = path.name.split(".", 1)[0]  # Also handles *.fail.cpp.
        relative = path.relative_to(tests)
        if test_id in seen:
            errors.append(f"{path}: duplicate example file ID {test_id} (also {seen[test_id]})")
        else:
            seen[test_id] = path

        owner = owners.get(test_id)
        if owner is None:
            errors.append(f"{path}: example ID {test_id} is not in the manifest")
            continue
        directory = Path(owner.replace("/", "-"))
        if relative.parent != directory:
            errors.append(f"{path}: example {test_id} must be directly in {tests / directory}")
        else:
            paths[test_id] = (PurePosixPath("tests") / relative.as_posix()).as_posix()
    for test_id in owners.keys() - seen.keys():
        errors.append(f"{owners[test_id]}: example file not found for {test_id}")
    return paths


def build_index(manifest: Path, statements: Path, tests: Path) -> tuple[dict, list[str]]:
    errors: list[str] = []
    rows = read_manifest(manifest, errors)
    published = {}
    excluded = 0
    for locator, row in rows.items():
        status = row.get("status")
        if isinstance(status, str) and status in PUBLISHED_STATUSES:
            published[locator] = row
        elif status == "excluded":
            excluded += 1
            if row.get("file") or row.get("tests"):
                errors.append(f"{locator}: excluded row must not declare a statement or examples")
        else:
            errors.append(f"{locator}: unknown status: {status!r}")

    titles = statement_details(statements, published, errors)
    examples = example_details(tests, published, errors)
    if errors:
        return {}, errors

    index = {}
    groups: Counter[str] = Counter()
    for locator, row in sorted(published.items()):
        clause = locator.split("/", 1)[0].split(".", 1)[0]
        if not clause.isdecimal():
            groups["annex"] += 1
        else:
            groups["language" if int(clause) <= 16 else "library"] += 1
        index[locator] = {
            "title": titles[locator],
            "file": row["file"],
            "examples": [{"id": test_id, "file": examples[test_id]} for test_id in row["tests"]],
        }
    summary = {
        "inventory": len(rows),
        "published": len(published),
        "language": groups["language"],
        "library": groups["library"],
        "annex": groups["annex"],
        "excluded": excluded,
        "examples": len(examples),
    }
    return {"summary": summary, "statements": index}, []


def main() -> int:
    default_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, default=default_root / "meta" / "paragraphs.jsonl")
    parser.add_argument("--statements", type=Path, default=default_root / "statements")
    parser.add_argument("--tests", type=Path, default=default_root / "tests")
    parser.add_argument("--index-out", type=Path, help="write the validated JSON index to this path")
    args = parser.parse_args()
    try:
        index, errors = build_index(args.manifest, args.statements, args.tests)
        if errors:
            print("\n".join(sorted(errors)), file=sys.stderr)
            return 1
        if args.index_out:
            args.index_out.write_text(json.dumps(index, ensure_ascii=False, indent=2) + "\n",
                                      encoding="utf-8")
    except (OSError, UnicodeError) as error:
        print(error, file=sys.stderr)
        return 1
    print("OK: " + ", ".join(f"{key}={value}" for key, value in index["summary"].items()))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
