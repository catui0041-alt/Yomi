#!/usr/bin/env python3
"""Generate Markdown release notes from the commits between two Git refs.

The output is deterministic for a fixed range and repository: every commit is
listed once, oldest first, with its author, subject, and a link to the commit.
A link to the CI run that produced the notes is included when supplied.

Usage:
  python3 tools/release_notes.py --tag v0.8.0 --from v0.7.0 --to v0.8.0 \
      --repository owner/repo --run-url https://github.com/owner/repo/actions/runs/123
"""

from __future__ import annotations

import argparse
import subprocess
import sys


def git(*args: str) -> str:
    result = subprocess.run(
        ["git", *args],
        check=False,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    if result.returncode != 0:
        raise RuntimeError(result.stderr.strip() or f"git {' '.join(args)} failed")
    return result.stdout


def markdown(
    *,
    tag: str,
    since: str,
    until: str,
    commits: list[tuple[str, str, str, str]],
    repository: str,
    run_url: str,
) -> str:
    lines: list[str] = [f"# ملاحظات الإصدار {tag}", ""]
    lines.append(f"- النطاق: `{since or '(البداية)'}` ← `{until}`")
    lines.append(f"- عدد الالتزامات: {len(commits)}")
    if repository:
        lines.append(f"- المستودع: [{repository}](https://github.com/{repository})")
    if run_url:
        lines.append(f"- تشغيل CI المولِّد: [سجل التشغيل]({run_url})")
    lines.extend(["", "## الالتزامات", ""])
    for full_hash, short_hash, author, subject in commits:
        if repository:
            reference = f"[`{short_hash}`](https://github.com/{repository}/commit/{full_hash})"
        else:
            reference = f"`{short_hash}`"
        lines.append(f"- {reference} — {subject} — {author}")
    lines.append("")
    return "\n".join(lines)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", default="", help="Release label (defaults to --to)")
    parser.add_argument("--from", dest="since", default="", help="Previous ref/tag; empty means first commit")
    parser.add_argument("--to", dest="until", default="HEAD", help="Release ref/tag")
    parser.add_argument("--repository", default="", help="GitHub owner/name for commit links")
    parser.add_argument("--run-url", default="", help="CI run URL that generated these notes")
    parser.add_argument("--output", default="", help="Write Markdown to this file instead of stdout")
    args = parser.parse_args(argv)

    since = args.since.strip()
    until = args.until.strip()
    tag = args.tag.strip() or until

    try:
        until_commit = git("rev-parse", "--verify", f"{until}^{{commit}}").strip()
    except RuntimeError as error:
        print(f"release_notes: unknown release ref {until!r}: {error}", file=sys.stderr)
        return 2
    if since:
        try:
            git("rev-parse", "--verify", f"{since}^{{commit}}")
        except RuntimeError as error:
            print(f"release_notes: unknown previous ref {since!r}: {error}", file=sys.stderr)
            return 2
        if since == until:
            print("release_notes: --from and --to are the same ref", file=sys.stderr)
            return 2
        rev_range = f"{since}..{until_commit}"
    else:
        rev_range = until_commit

    raw = git("log", "--reverse", "--format=%H%x1f%h%x1f%an%x1f%s", rev_range)
    commits = [tuple(line.split("\x1f", 3)) for line in raw.splitlines() if line.strip()]
    commits = [(a, b, c, d) for a, b, c, d in commits]  # type: ignore[misc]
    if not commits:
        print(f"release_notes: no commits in {rev_range}", file=sys.stderr)
        return 3

    text = markdown(
        tag=tag,
        since=since,
        until=until,
        commits=commits,
        repository=args.repository,
        run_url=args.run_url,
    )
    if args.output:
        with open(args.output, "w", encoding="utf-8") as handle:
            handle.write(text)
    else:
        sys.stdout.write(text)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
