"""Command-line entry point: ``python -m source_rules [root]``."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from .checker import check_repository


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        prog="source_rules",
        description="Check the repository's static source rules.",
    )
    parser.add_argument("root", nargs="?", default=".")
    args = parser.parse_args(argv)

    root = Path(args.root)
    if not root.is_dir():
        print(f"source_rules: not a directory: {args.root}", file=sys.stderr)
        return 2

    issues = check_repository(root.resolve())
    for issue in issues:
        print(f"[{issue.rule_id}] {issue.path}:{issue.line}: {issue.message}")
    return 1 if issues else 0


if __name__ == "__main__":
    raise SystemExit(main())
