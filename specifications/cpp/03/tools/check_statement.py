#!/usr/bin/env python3
"""Validate statement files against the frozen statement template."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

REQUIRED_SECTIONS = [
    "Locator",
    "Paraphrased statement",
    "Normalized rules",
    "Example",
    "Test vectors",
    "Notes for parser and tests",
    "Related statements",
]

LOCATOR_RE = re.compile(
    r"^Paragraph \*\*([0-9A-E]+(?:\.[0-9]+[a-z]?)*/[0-9]+[a-z]?(?:\.[0-9]+[a-z]?)*)\*\*\.$"
)
LINK_RE = re.compile(r"\[([^\]]+)\]\(([^)]+)\)")
FORBIDDEN_LINK_SUFFIXES = (".txt", ".html", ".pdf")


def split_sections(text: str) -> tuple[str, dict[str, list[str]], list[str]]:
    lines = text.splitlines()
    title = ""
    sections: dict[str, list[str]] = {}
    current: str | None = None
    in_fence = False
    body: list[str] = []

    for line in lines:
        if line.strip().startswith("```"):
            in_fence = not in_fence
        if not in_fence and line.startswith("## "):
            current = line[3:].strip()
            sections.setdefault(current, [])
            continue
        if not in_fence and line.startswith("# ") and not title:
            title = line[2:].strip()
            continue
        if current is not None:
            sections[current].append(line)
        else:
            body.append(line)

    return title, sections, body


def check_file(path: Path, statements_dir: Path) -> list[str]:
    errors: list[str] = []
    text = path.read_text(encoding="utf-8-sig")
    title, sections, body = split_sections(text)

    if not title:
        errors.append("missing title")
    if any(line.strip() == "---" for line in body):
        errors.append("YAML frontmatter is not allowed")

    for name in REQUIRED_SECTIONS:
        count = sum(1 for line in text.splitlines() if line.strip() == f"## {name}")
        if count != 1:
            errors.append(f"section '## {name}' must appear exactly once (found {count})")

    locator_lines = [
        line.strip() for line in sections.get("Locator", []) if line.strip()
    ]
    if len(locator_lines) != 1:
        errors.append("Locator must contain exactly one non-empty line")
    elif not LOCATOR_RE.match(locator_lines[0]):
        errors.append(f"invalid locator line: {locator_lines[0]!r}")

    in_fence = False
    for line in text.splitlines():
        if line.strip().startswith("```"):
            in_fence = not in_fence
        elif not in_fence and line.lstrip().startswith(">"):
            errors.append("block quotations are not allowed")
            break

    example = "\n".join(sections.get("Example", []))
    if example.count("```") < 2:
        errors.append("Example must contain a fenced code block")

    vectors = "\n".join(sections.get("Test vectors", []))
    if not re.search(r"^\|\s*T1\s*\|", vectors, re.MULTILINE):
        errors.append("Test vectors must contain a T1 row")

    related = "\n".join(sections.get("Related statements", [])).strip()
    if related == "None.":
        pass
    elif related:
        links = LINK_RE.findall(related)
        if not links:
            errors.append("Related statements must contain links or 'None.'")
        for link_text, target in links:
            if target.startswith(("http://", "https://")):
                errors.append(f"Related statements link must be local: {target}")
            if target.lower().endswith(FORBIDDEN_LINK_SUFFIXES):
                errors.append(f"Related statements link points to source material: {target}")
            if not target.endswith(".md"):
                errors.append(f"Related statements link must point to a .md file: {target}")
            if not (path.parent / target).resolve().exists():
                errors.append(f"Related statements link is dangling: {target}")
            if not LOCATOR_RE.match(f"Paragraph **{link_text}**."):
                errors.append(f"Related statements link text is not a paragraph number: {link_text}")
    else:
        errors.append("Related statements section is empty")

    for target in LINK_RE.findall(text):
        url = target[1]
        if url.lower().endswith(FORBIDDEN_LINK_SUFFIXES):
            errors.append(f"link to source material is not allowed: {url}")

    return errors


def main() -> int:
    default_statements = Path(__file__).resolve().parent.parent / "statements"
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "paths",
        nargs="*",
        type=Path,
        help="statement files (default: all statements/*.md)",
    )
    parser.add_argument(
        "--statements",
        type=Path,
        default=default_statements,
        help=f"statement directory (default: {default_statements})",
    )
    args = parser.parse_args()

    paths = args.paths or sorted(args.statements.glob("*.md"))
    if not paths:
        print("no statement files found", file=sys.stderr)
        return 1

    failed = False
    for path in paths:
        errors = check_file(path, args.statements)
        if errors:
            failed = True
            for error in errors:
                print(f"{path}: {error}", file=sys.stderr)
        else:
            print(f"OK: {path}")

    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())

