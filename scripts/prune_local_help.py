#!/usr/bin/env python3
"""Keep only local-help sections linked to by Java openHelp(..., "#section") calls."""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
JAVA_DIR = ROOT / "src/main/java"
HELP_DIR = ROOT / "src/main/assets/help"

BLACKLISTED_SECTIONS = ["statssending", "e2ee"]
CALL_RE = re.compile(
    r"\bopenHelp\s*\([^)]*?['\"]#([A-Za-z0-9_-]+)['\"][^)]*\)", re.DOTALL
)
HEADING_RE = re.compile(r"<h([1-6])\b[^>]*>", re.IGNORECASE)
ID_RE = re.compile(r"\bid\s*=\s*(['\"])(.*?)\1", re.IGNORECASE | re.DOTALL)
HTML_RE = re.compile(r"(<html\b[^>]*>.*?</head>)", re.IGNORECASE | re.DOTALL)
DOCTYPE_RE = re.compile(r"^\s*(<!doctype\s+html[^>]*>)", re.IGNORECASE)


def java_help_sections() -> list[str]:
    sections: set[str] = set()
    for java_file in JAVA_DIR.rglob("*.java"):
        source = java_file.read_text(encoding="utf-8")
        sections.update(CALL_RE.findall(source))
    for section in BLACKLISTED_SECTIONS:
        if section in sections:
            sections.remove(section)
    if not sections:
        raise RuntimeError(f"No openHelp() section links found under {JAVA_DIR}")
    return sorted(sections)


def filter_help_file(path: Path, wanted: set[str]) -> None:
    source = path.read_text(encoding="utf-8")
    html_match = HTML_RE.search(source)
    if not html_match:
        raise RuntimeError(f"Could not find an HTML head in {path}")

    headings: list[tuple[int, int, int, str]] = []
    for match in HEADING_RE.finditer(source):
        attrs = ID_RE.search(match.group(0))
        if attrs:
            headings.append(
                (match.start(), match.end(), int(match.group(1)), attrs.group(2))
            )

    selected: list[tuple[int, int]] = []
    found: set[str] = set()
    for index, (start, _end, level, section_id) in enumerate(headings):
        if section_id not in wanted:
            continue
        found.add(section_id)
        stop = len(source)
        for next_start, _next_end, next_level, _next_id in headings[index + 1 :]:
            if next_level <= level:
                stop = next_start
                break
        selected.append((start, stop))

    missing = wanted - found
    if missing:
        raise RuntimeError(
            f"{path}: missing linked section(s): {', '.join(sorted(missing))}"
        )

    # The anchor sections are disjoint, but sort and merge defensively in case the
    # heading hierarchy in a translated page differs from English.
    selected.sort()
    merged: list[tuple[int, int]] = []
    for start, stop in selected:
        if merged and start <= merged[-1][1]:
            merged[-1] = (merged[-1][0], max(merged[-1][1], stop))
        else:
            merged.append((start, stop))

    doctype = DOCTYPE_RE.match(source)
    prefix = doctype.group(1) + "\n" if doctype else ""
    retained = "\n\n".join(source[start:stop].strip() for start, stop in merged)
    result = f"{prefix}{html_match.group(1)}\n<body>\n{retained}\n</body></html>\n"
    path.write_text(result, encoding="utf-8")


def main() -> int:
    sections = java_help_sections()
    help_files = sorted(HELP_DIR.glob("*/help.html"))
    if not help_files:
        raise RuntimeError(f"No localized help pages found in {HELP_DIR}")
    for help_file in help_files:
        filter_help_file(help_file, set(sections))
    print(
        f"Kept {len(sections)} Java-linked help sections in {len(help_files)} localized pages: {', '.join(sections)}"
    )
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as error:
        print(f"prune_local_help.py: {error}", file=sys.stderr)
        raise SystemExit(1)
