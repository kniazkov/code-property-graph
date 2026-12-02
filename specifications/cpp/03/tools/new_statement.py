#!/usr/bin/env python3
"""Create a statement skeleton from the frozen statement template."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

PARAGRAPH_RE = re.compile(
    r"^[0-9A-E]+(?:\.[0-9]+[a-z]?)*/[0-9]+[a-z]?(?:\.[0-9]+[a-z]?)*$"
)

TEMPLATE = """# {title}

## Locator

Paragraph **{paragraph}**.

## Paraphrased statement

TODO: restate the paragraph in original prose. Preserve modality, quantifiers,
scope, and exceptions.

## Normalized rules

TODO: define inputs, preconditions, and expected results as numbered rules.

## Example

```cpp
// TODO: add an original example.
```

## Test vectors

| # | Input | Expected result |
|---|---|---|
| T1 | TODO | TODO |

## Notes for parser and tests

- TODO: add boundaries, undefined-behavior handling, and exclusions.

## Related statements

- TODO: link related statements, or write "None." if there are none.
"""


def default_output(paragraph: str) -> Path:
    return Path(__file__).resolve().parent.parent / "statements" / (
        paragraph.replace("/", "-") + ".md"
    )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("paragraph", help="paragraph locator, for example 5.7/5")
    parser.add_argument("title", help="short descriptive title")
    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        help="output path (default: statements/<paragraph>.md)",
    )
    parser.add_argument(
        "--force",
        action="store_true",
        help="overwrite an existing file",
    )
    args = parser.parse_args()

    if not PARAGRAPH_RE.match(args.paragraph):
        print(
            f"invalid paragraph locator: {args.paragraph!r}; expected clause.paragraph",
            file=sys.stderr,
        )
        return 2

    title = args.title.strip()
    if not title:
        print("title must not be empty", file=sys.stderr)
        return 2

    output = args.output or default_output(args.paragraph)
    if output.exists() and not args.force:
        print(f"refusing to overwrite existing file: {output}", file=sys.stderr)
        return 1

    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(
        TEMPLATE.format(title=title, paragraph=args.paragraph),
        encoding="utf-8",
        newline="\n",
    )
    print(f"wrote {output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
