#!/usr/bin/env -S uv run --script
"""Normalize leading indentation in Java source files.

Indent = leading tabs (one per level, continuation indents included) plus
post-tab spaces, which are alignment and left untouched. Increases in tab
depth are clamped to one level beyond the previous content line: two or
more extra tabs is a continuation double-indent (or stray deeper block),
since this style's delimiters already reveal nesting. Decreases are never
touched (closing braces may legitimately dedent several levels). Blank
lines get the block's indent: after an opener, one level in; before a
closer, the body level; else the shallower neighbor. Files that need no
changes are left untouched.
"""

from pathlib import Path
import argparse
import re
import sys

TAB_WIDTH = 4


def split_newline(line: str) -> tuple[str, str]:
    if line.endswith("\r\n"):
        return line[:-2], "\r\n"
    if line.endswith("\n"):
        return line[:-1], "\n"
    return line, ""


def parse_indent(body: str) -> tuple[int, int]:
    """(tab depth, trailing alignment spaces) for a content line.

    Spaces before the first tab count as indent in TAB_WIDTH chunks;
    spaces after the last tab are alignment and are kept verbatim.
    """
    m = re.match(r"[ \t]*", body).group(0)
    if "\t" not in m:
        return len(m) // TAB_WIDTH, len(m) % TAB_WIDTH
    before = m.find("\t")
    tabs = m.count("\t") + before // TAB_WIDTH
    align = len(m) - m.rfind("\t") - 1
    return tabs, align


def parse_lines(text: str) -> list[dict]:
    """One entry per source line: tabs/align (None for blank) + suffix."""
    entries: list[dict] = []
    for line in text.splitlines(True):
        body, newline = split_newline(line)
        if body.strip() == "":
            entries.append({"tabs": None, "align": 0, "suffix": "", "newline": newline})
        else:
            tabs, align = parse_indent(body)
            entries.append({
                "tabs": tabs,
                "align": align,
                "suffix": body[len(re.match(r"[ \t]*", body).group(0)):],
                "newline": newline,
            })
    return entries


def clamp_increases(entries: list[dict]) -> int:
    """Cap each content line at one tab beyond the previous one.

    Siblings (same original depth as the preceding content line) inherit
    its clamped depth, so a whole run of over-indented continuation lines
    collapses to one level rather than descending a staircase one line at a
    time. Blanks don't reset the reference (they take their indent from
    their neighbors later). Returns the number of lines clamped.
    """
    clamped = 0
    prev_orig: int | None = None
    prev_corr: int | None = None
    for entry in entries:
        if entry["tabs"] is None:
            continue
        d = entry["tabs"]
        if prev_orig is None:
            corr = d
        elif d == prev_orig:
            corr = prev_corr
        else:
            corr = min(d, prev_corr + 1)
            if corr != d:
                clamped += 1
        entry["tabs"] = corr
        prev_orig, prev_corr = d, corr
    return clamped


OPENERS = "{(["
CLOSERS = "})]"


def ends_opening(suffix: str) -> bool:
    """Whether a content line (trailing `//` comment stripped) opens a run.
    String/char literals end in quotes, so bracket-heavy fixture lines
    naturally don't trip this."""
    s = re.sub(r"\s*//.*$", "", suffix.rstrip())
    return bool(s) and s[-1] in OPENERS


def starts_closing(suffix: str) -> bool:
    """Whether a content line begins with a closer (it dedents itself)."""
    s = suffix.lstrip()
    return bool(s) and s[0] in CLOSERS


def blank_line_tabs(prev: dict | None, nxt: dict | None) -> int:
    """Tab indent for a blank line, given its neighboring content entries."""
    if prev is None:
        return nxt["tabs"] if nxt is not None else 0
    if nxt is None:
        return prev["tabs"] + (1 if ends_opening(prev["suffix"]) else 0)
    if ends_opening(prev["suffix"]):
        return prev["tabs"] + 1
    if starts_closing(nxt["suffix"]):
        return prev["tabs"]
    return min(prev["tabs"], nxt["tabs"])


def render_lines(entries: list[dict]) -> str:
    out: list[str] = []
    prev_content: dict | None = None
    for i, entry in enumerate(entries):
        if entry["tabs"] is None:
            next_content = None
            for j in range(i + 1, len(entries)):
                if entries[j]["tabs"] is not None:
                    next_content = entries[j]
                    break
            tabs = blank_line_tabs(prev_content, next_content)
            out.append("\t" * tabs + entry["newline"])
            continue
        prev_content = entry
        out.append("\t" * entry["tabs"] + " " * entry["align"] + entry["suffix"] + entry["newline"])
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
