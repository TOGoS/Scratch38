#!/usr/bin/env -S uv run --script
"""Normalize leading indentation in Java source files.

Indentation is rewritten as tabs in multiples of four columns, with any
remaining columns as spaces. Blank lines are re-indented to match the
surrounding code. Indentation increases are clamped to one level beyond
the previous content line: a jump of two or more levels is assumed to be
a continuation double-indent (or stray deeper block), since this style's
delimiters already reveal nesting. Decreases are never touched (closing
braces may legitimately dedent several levels). Files that need no
changes are left untouched.
"""

from pathlib import Path
import argparse
import re
import sys

TAB_WIDTH = 4


def indent_width(prefix: str) -> int:
    return len(prefix.expandtabs(TAB_WIDTH))


def indent_for_width(width: int) -> str:
    return ("\t" * (width // TAB_WIDTH)) + (" " * (width % TAB_WIDTH))


def leading_indent(line: str) -> str:
    return re.match(r"^[ \t]*", line).group(0)


def split_newline(line: str) -> tuple[str, str]:
    if line.endswith("\r\n"):
        return line[:-2], "\r\n"
    if line.endswith("\n"):
        return line[:-1], "\n"
    return line, ""


def parse_lines(text: str) -> list[dict]:
    """One entry per source line: width (None for blank) + newline."""
    entries: list[dict] = []
    for line in text.splitlines(True):
        body, newline = split_newline(line)
        if body.strip() == "":
            entries.append({"width": None, "suffix": "", "newline": newline})
        else:
            prefix = leading_indent(body)
            entries.append({
                "width": indent_width(prefix),
                "suffix": body[len(prefix):],
                "newline": newline,
            })
    return entries


def clamp_increases(entries: list[dict]) -> int:
    """Cap each content line at one indent level beyond the previous one.

    Siblings (same original indent as the preceding content line) inherit
    its clamped indent, so a whole run of over-indented continuation lines
    collapses to one level rather than descending a staircase one line at a
    time. Blanks don't reset the reference (they take their indent from
    their neighbors later). Returns the number of lines clamped.
    """
    clamped = 0
    prev_orig: int | None = None
    prev_corr: int | None = None
    for entry in entries:
        if entry["width"] is None:
            continue
        w = entry["width"]
        if prev_orig is None:
            corr = w
        elif w == prev_orig:
            corr = prev_corr
        else:
            ceiling = prev_corr + TAB_WIDTH
            corr = min(w, ceiling)
            if corr != w:
                clamped += 1
        entry["width"] = corr
        prev_orig, prev_corr = w, corr
    return clamped


def render_lines(entries: list[dict]) -> str:
    out: list[str] = []
    prev_content_width = 0
    for i, entry in enumerate(entries):
        if entry["width"] is None:
            next_content_width = 0
            for j in range(i + 1, len(entries)):
                if entries[j]["width"] is not None:
                    next_content_width = entries[j]["width"]
                    break
            width = max(prev_content_width, next_content_width)
            out.append(indent_for_width(width) + entry["newline"])
            continue
        prev_content_width = entry["width"]
        out.append(indent_for_width(entry["width"]) + entry["suffix"] + entry["newline"])
    return "".join(out)


def normalize_text(text: str) -> tuple[str, int]:
    """Returns (normalized text, number of over-indented lines clamped)."""
    entries = parse_lines(text)
    clamped = clamp_increases(entries)
    return render_lines(entries), clamped


def find_java_files(roots: list[Path]) -> list[Path]:
    java_files: list[Path] = []
    for root in roots:
        if not root.exists():
            raise SystemExit(f"Path does not exist: {root}")
        if root.is_file():
            if root.suffix == ".java":
                java_files.append(root)
            continue
        java_files.extend(sorted(root.rglob("*.java")))
    return java_files


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(
        description="Normalize leading indentation in Java source files.",
    )
    parser.add_argument(
        "roots",
        nargs="*",
        metavar="PATH",
        help="Java file or directory to format",
    )
    parser.add_argument(
        "--check",
        action="store_true",
        help="report what would change (including clamp counts) without writing",
    )
    args = parser.parse_args(argv)

    roots = [Path(p) for p in args.roots]
    if not roots:
        print("warning: no targets specified; nothing to format", file=sys.stderr)

    for path in find_java_files(roots):
        text = path.read_text(encoding="utf-8")
        new_text, clamped = normalize_text(text)
        if new_text == text:
            continue
        if args.check:
            print(f"{path}: would change ({clamped} line(s) clamped)")
        else:
            path.write_text(new_text, encoding="utf-8")
            if clamped:
                print(f"{path}: clamped {clamped} over-indented line(s)")

    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
