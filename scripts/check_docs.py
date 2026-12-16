#!/usr/bin/env python3
"""Fail when a Markdown doc refers to something this repository no longer has.

Usage, from anywhere in the repo:  python3 scripts/check_docs.py

Checked in every Markdown file git tracks or would track:
  * relative links, and #anchors into other Markdown files, resolve
  * `paths/like/this.kt` and `directories/` in backticks exist
  * `ClassNames` and `functions()` in backticks appear in the source
  * nothing links to a line number, because those shift on every edit
  * every `paths:` glob in .claude/rules/ matches at least one file

It cannot tell whether a sentence is true. Reviewers do that.

ADRs describe the code as it was when a decision was made, so the names in them
are not checked. Their links are.
"""

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCE_SUFFIXES = {".kt", ".kts", ".xml", ".toml", ".yml", ".py"}
HISTORICAL = "docs/adr/"

# Library names the rules mention that the source does not use: banned ones, and
# SharingStarted, which no ViewModel has needed yet.
NOT_IN_SOURCE = {"SharedFlow", "collectAsState", "SharingStarted"}

FENCE = re.compile(r"^\s*(```|~~~)")
LINK = re.compile(r"\]\(<?([^)\s>]+)>?(?:\s+\"[^\"]*\")?\)")
CODE_SPAN = re.compile(r"`([^`\n]+)`")
LINE_REFERENCE = re.compile(r"\.(?:kts?|xml|md|py|toml):\d+|#L\d+")
FILE_PATH = re.compile(r"[\w.\-/]+\.(?:kts?|xml|md|py|toml|ya?ml)")
DIRECTORY = re.compile(r"[\w.\-]+(?:/[\w.\-]+)*/")
CLASS_NAME = re.compile(r"\b[A-Z][a-z0-9]+(?:[A-Z][a-z0-9]*)+\b")
FUNCTION_CALL = re.compile(r"\b([a-z]\w+)\(")


def repo_files() -> list[str]:
    listed = subprocess.run(
        ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"],
        cwd=ROOT, capture_output=True, text=True, check=True,
    ).stdout.split("\0")
    return sorted({f for f in listed if f and (ROOT / f).is_file()})


def anchors(markdown: str) -> set[str]:
    """The ids GitHub gives the headings of a Markdown file."""
    found, in_fence = set(), False
    for line in markdown.splitlines():
        if FENCE.match(line):
            in_fence = not in_fence
        elif not in_fence and (heading := re.match(r"#{1,6}\s+(.*)", line)):
            text = re.sub(r"[^\w\- ]", "", heading[1].strip().lower())
            found.add(text.replace(" ", "-"))
    return found


def link_problem(doc: str, target: str) -> str | None:
    if re.match(r"[a-z][a-z0-9+.\-]*:", target):
        return None
    path, _, anchor = target.partition("#")
    resolved = (ROOT / doc).parent / path if path else ROOT / doc
    if not resolved.exists():
        return f"broken link: {target}"
    if anchor and resolved.suffix == ".md" and anchor not in anchors(resolved.read_text("utf-8")):
        return f"no such heading: {target}"
    return None


def name_problems(text: str, words: set[str]) -> list[str]:
    names = set(CLASS_NAME.findall(text)) | set(FUNCTION_CALL.findall(text))
    return [f"not in the source: {name}" for name in sorted(names - words - NOT_IN_SOURCE)]


def span_problems(span: str, files: list[str], folders: set[str], words: set[str]) -> list[str]:
    # A route, glob, placeholder or command line is not a reference to one file.
    if re.search(r"[*{}<>]|^\W*\./|\s-", span) or span.startswith("build/") or "/build/" in span:
        return []
    if FILE_PATH.fullmatch(span):
        exists = any(f == span or f.endswith("/" + span) for f in files)
        return [] if exists else [f"no such file: {span}"]
    if DIRECTORY.fullmatch(span):
        exists = any(("/" + f).endswith("/" + span) for f in folders)
        return [] if exists else [f"no such directory: {span}"]
    return name_problems(span, words)


def rule_glob_problems(text: str) -> list[str]:
    front_matter = re.match(r"---\n(.*?)\n---\n", text, re.S)
    globs = re.findall(r"^\s+-\s+[\"']?([^\"'\n]+)", front_matter[1], re.M) if front_matter else []
    return [f"rule glob matches nothing: {g}" for g in globs if not any(ROOT.glob(g))]


def check(doc: str, files: list[str], folders: set[str], words: set[str]) -> list[str]:
    text = (ROOT / doc).read_text("utf-8")
    problems = [(1, p) for p in rule_glob_problems(text)] if doc.startswith(".claude/rules/") else []
    fence = None
    for number, line in enumerate(text.splitlines(), 1):
        if FENCE.match(line):
            fence = None if fence is not None else line.strip(" `~").lower()
            continue
        problems += [(number, f"line-number reference: {r}") for r in LINE_REFERENCE.findall(line)]
        if fence is None:
            problems += [(number, p) for t in LINK.findall(line) if (p := link_problem(doc, t))]
        if doc.startswith(HISTORICAL):
            continue
        if fence is None:
            spans = CODE_SPAN.findall(line)
            problems += [(number, p) for s in spans for p in span_problems(s, files, folders, words)]
        elif fence in {"kotlin", "mermaid"}:
            problems += [(number, p) for p in name_problems(line, words)]
    return [f"{doc}:{number}: {problem}" for number, problem in problems]


def main() -> int:
    files = repo_files()
    folders = {f"{parent}/" for f in files for parent in Path(f).parents if str(parent) != "."}
    source = [f for f in files if Path(f).suffix in SOURCE_SUFFIXES and f != "scripts/check_docs.py"]
    words = set(re.findall(r"\w+", "\n".join((ROOT / f).read_text("utf-8", "replace") for f in source)))
    docs = [f for f in files if f.endswith(".md")]
    problems = [p for doc in docs for p in check(doc, files, folders, words)]
    print("\n".join(problems) or f"{len(docs)} docs checked, no stale references")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
