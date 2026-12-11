"""Render a GitHub Actions summary and compare two analyzer coverage reports."""

import html
import json
from collections import defaultdict
from pathlib import Path
import sys


CURRENT_REPORT = "current.json"
BASELINE_REPORT = "baseline.json"
SUMMARY_BUDGET = 900_000  # GitHub limits each step summary to 1 MiB.


def read_report(path):
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else None


def index(report):
    rows = {}
    for row in report["statements"]:
        key = (row["corpus"], row["id"])
        if key in rows:
            raise ValueError(f"Duplicate coverage locator: {key}")
        rows[key] = row
    return rows


def compare(baseline, current):
    before = index(baseline)
    after = index(current)
    old_groups = {key for key, row in before.items() if row["hasGroup"]}
    new_groups = {key for key, row in after.items() if row["hasGroup"]}
    return {
        "addedGroups": sorted(new_groups - old_groups),
        "lostGroups": sorted(old_groups - new_groups),
        "publishedAdded": sorted(after.keys() - before.keys()),
        "publishedRemoved": sorted(before.keys() - after.keys()),
        "statusChanges": [
            (*key, before[key]["status"], after[key]["status"])
            for key in sorted(before.keys() & after.keys())
            if before[key]["status"] != after[key]["status"]
        ],
    }


def details(title, lines):
    return "\n".join([f"<details><summary>{title}</summary>", "", *lines, "", "</details>", ""])


def locator_lists(rows):
    by_corpus = defaultdict(list)
    for row in rows:
        by_corpus[row["corpus"]].append(row["id"])
    for corpus, ids in sorted(by_corpus.items()):
        yield f"- **{escape(corpus)}** ({len(ids)}): " + ", ".join(map(escape, sorted(ids)))


def escape(value):
    return html.escape(str(value)).replace("|", "&#124;")


def totals_table(items):
    yield "| Scope | Published | Full | Partial | Uncovered | Excluded | Full % |"
    yield "| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |"
    for key, counts in items:
        values = [counts[name] for name in ("published", "full", "partial", "uncovered", "excluded")]
        yield f"| {escape(key)} | " + " | ".join(map(str, values)) + f" | {counts['percent']:.2f}% |"


def report_sections(current, baseline, baseline_status):
    yield "# Analyzer statement coverage\n"
    yield ("Full coverage requires passing analyzer scenarios without gaps. "
           "Compiling an example does not count. Download the **statement-coverage** "
           "artifact for the complete report, including outcome counts and reasons.\n")
    if current is None:
        yield "No current report was generated. See the statement test logs.\n"
        return

    totals = current["summary"]
    yield "\n".join(totals_table(
        (key, totals[key]) for key in ["total", *sorted(set(totals) - {"total"})]
        if "/section/" not in key
    )) + "\n"
    yield "## Changes from baseline\n"
    yield escape(baseline_status) + "\n"
    if baseline is not None:
        changes = compare(baseline, current)
        for name, label in [
            ("addedGroups", "Added checks"),
            ("lostGroups", "Lost checks"),
            ("statusChanges", "Changed coverage status"),
            ("publishedAdded", "Published locators added"),
            ("publishedRemoved", "Published locators removed"),
        ]:
            entries = changes[name]
            yield details(f"{label} ({len(entries)})", [
                f"- {escape(corpus)}:{escape(locator)}"
                + (f": {escape(status[0])} → {escape(status[1])}" if status else "")
                for corpus, locator, *status in entries
            ] or ["None."])

    yield "## Current locators\n"
    statements = current["statements"]
    for status, label in (("FULL", "Fully covered"), ("PARTIAL", "Partially covered"),
                          ("UNCOVERED", "Uncovered")):
        rows = [row for row in statements if row["status"] == status]
        yield details(f"{label} ({len(rows)})", list(locator_lists(rows)) or ["None."])
    sections = sorted((key, counts) for key, counts in totals.items() if "/section/" in key)
    yield details(f"Section breakdown ({len(sections)})", list(totals_table(sections)))


def bounded_summary(sections, budget=SUMMARY_BUDGET):
    results = []
    notice = "Some details were omitted from this summary; see summary.md in the artifact."
    remaining = budget - len(notice.encode("utf-8")) - 2
    omitted = False
    for section in sections:
        size = len(section.encode("utf-8")) + 1
        if size <= remaining:
            results.append(section)
            remaining -= size
        else:
            omitted = True
    if omitted:
        results.append(notice)
    return "\n".join(results) + "\n"


def publish(directory):
    current = read_report(directory / CURRENT_REPORT)
    baseline = read_report(directory / BASELINE_REPORT)
    status_file = directory / "baseline-status.txt"
    status = status_file.read_text(encoding="utf-8").strip() if status_file.exists() else (
        "Baseline report unavailable; see the baseline step logs."
    )
    if current is not None and baseline is not None:
        (directory / "changes.json").write_text(
            json.dumps(compare(baseline, current), indent=2) + "\n", encoding="utf-8"
        )
    sections = list(report_sections(current, baseline, status))
    (directory / "summary.md").write_text("\n".join(sections), encoding="utf-8")
    return bounded_summary(sections)


if __name__ == "__main__":
    print(publish(Path(sys.argv[1])), end="")
