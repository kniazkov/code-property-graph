#!/usr/bin/env python3
"""Detect long word overlaps between statement prose and the source text."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

WORD_RE = re.compile(r"[A-Za-z][A-Za-z0-9_'-]*")
FENCE_RE = re.compile(r"```.*?```", re.DOTALL)
INLINE_CODE_RE = re.compile(r"`[^`]*`")
LINK_RE = re.compile(r"\[([^\]]*)\]\([^)]*\)")
HTML_TAG_RE = re.compile(r"<[^>]+>")


def prose(text: str) -> str:
    text = FENCE_RE.sub(" ", text)
    text = INLINE_CODE_RE.sub(" ", text)
    text = LINK_RE.sub(r"\1", text)
    text = HTML_TAG_RE.sub(" ", text)
    return text


def words(text: str) -> list[str]:
    return [match.group(0).lower() for match in WORD_RE.finditer(prose(text))]


def longest_overlap(
    statement_words: list[str],
    source_words: set[tuple[str, ...]],
    source_text: str,
    threshold: int,
) -> tuple[int, str]:
    best = 0
    best_snippet = ""
    for index in range(len(statement_words) - threshold + 1):
        if tuple(statement_words[index : index + threshold]) not in source_words:
            continue
        length = threshold
        while index + length <= len(statement_words):
            candidate = statement_words[index : index + length]
            if " " + " ".join(candidate) + " " not in source_text:
                break
            length += 1
        length -= 1
        if length > best:
            best = length
            best_snippet = " ".join(statement_words[index : index + length])
    return best, best_snippet


def main() -> int:
    default_statements = Path(__file__).resolve().parent.parent / "statements"
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help="path to the local specification text")
    parser.add_argument(
        "--statements",
        type=Path,
        default=default_statements,
        help=f"statement directory (default: {default_statements})",
    )
    parser.add_argument(
        "--threshold",
        type=int,
        default=8,
        help="minimum contiguous word overlap to report (default: 8)",
    )
    args = parser.parse_args()

    source_words = words(args.source.read_text(encoding="utf-8-sig", errors="replace"))
    if len(source_words) < args.threshold:
        print("source is shorter than the threshold", file=sys.stderr)
        return 2

    source_ngrams = {
        tuple(source_words[index : index + args.threshold])
        for index in range(len(source_words) - args.threshold + 1)
    }
    source_text = " " + " ".join(source_words) + " "

    failed = False
    paths = sorted(args.statements.glob("*.md"))
    for path in paths:
        statement_words = words(path.read_text(encoding="utf-8-sig"))
        length, snippet = longest_overlap(
            statement_words, source_ngrams, source_text, args.threshold
        )
        if length >= args.threshold:
            failed = True
            print(
                f"{path}: overlap of {length} words: {snippet!r}",
                file=sys.stderr,
            )
        else:
            print(f"OK: {path} (longest overlap: {length} words)")

    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())

