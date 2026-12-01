#!/usr/bin/env python3
"""Extract the section inventory from the C++ specification text.

The source text is local and must not be committed. The generated inventory is
the public manifest of numbered sections and annexes.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

CLAUSE_RE = re.compile(
    r"^\s*(\d+(?:\.\d+)*)\s+(.+?)\s*\|?\s*\[([^\]]+)\]\s*\|?\s*$"
)
ANNEX_RE = re.compile(r"^\s*Annex\s+([A-E])\s*\((informative|normative)\)\s*$")
ANNEX_HEAD_RE = re.compile(r"^\s*(.+?)\s{2,}\[([^\]]+)\]\s*$")


def extract(text: str) -> list[dict]:
    lines = text.splitlines()
    rows: list[dict] = []
    seen: set[str] = set()

    for line in lines:
        match = CLAUSE_RE.match(line)
        if not match:
            continue

        section = match.group(1)
        title = match.group(2).strip().rstrip("|").strip()
        anchor = match.group(3)
        if section in seen:
            continue
        if not title or title.startswith("[") or not re.search(r"[A-Za-z]", title):
            continue

        seen.add(section)
        rows.append(
            {
                "order": len(rows) + 1,
                "section": section,
                "title": title,
                "anchor": anchor,
                "kind": "clause",
                "normative": True,
                "status": "untriaged",
            }
        )

    for index, line in enumerate(lines):
        match = ANNEX_RE.match(line)
        if not match:
            continue

        title = ""
        anchor = ""
        for candidate in lines[index + 1 : index + 5]:
            head = ANNEX_HEAD_RE.match(candidate)
            if head:
                title = head.group(1).strip()
                anchor = head.group(2)
                break

        if not title:
            raise ValueError(f"missing title for Annex {match.group(1)}")

        rows.append(
            {
                "order": len(rows) + 1,
                "section": f"Annex {match.group(1)}",
                "title": title,
                "anchor": anchor,
                "kind": "annex",
                "normative": match.group(2) == "normative",
                "status": "untriaged",
            }
        )

    return rows


def render(rows: list[dict]) -> str:
    return "".join(
        json.dumps(row, ensure_ascii=False, separators=(",", ":")) + "\n"
        for row in rows
    )


def preserve_statuses(rows: list[dict], path: Path) -> None:
    if not path.exists():
        return
    statuses = {}
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        if not line.strip():
            continue
        row = json.loads(line)
        statuses[row["section"]] = row.get("status", "untriaged")
    for row in rows:
        row["status"] = statuses.get(row["section"], "untriaged")


def main() -> int:
    default_output = Path(__file__).resolve().parent.parent / "meta" / "sections.jsonl"

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help="path to the local specification text")
    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        default=default_output,
        help=f"inventory path (default: {default_output})",
    )
    parser.add_argument(
        "--check",
        action="store_true",
        help="compare the generated inventory with the existing file",
    )
    args = parser.parse_args()

    text = args.source.read_text(encoding="utf-8-sig", errors="replace")
    rows = extract(text)
    preserve_statuses(rows, args.output)
    actual = render(rows)

    if args.check:
        expected = args.output.read_text(encoding="utf-8-sig")
        if actual != expected:
            print(
                f"section inventory mismatch: generated {len(rows)} rows, "
                f"expected file {args.output}",
                file=sys.stderr,
            )
            return 1
        print(f"OK: {len(rows)} rows match {args.output}")
        return 0

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(actual, encoding="utf-8", newline="\n")
    print(f"wrote {len(rows)} rows to {args.output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())


