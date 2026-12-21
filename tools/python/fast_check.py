"""Run the fast, offline guards a change needs before CI.

This is the local counterpart of the CI checks: the executable source rules,
the formal-document validator, the offline contract tests, the trace gate, and
(optionally) the standalone Kotlin formatter. Every step is timed and reported
so a failure points at one guard instead of the whole pipeline. The runner
needs no Gradle, emulator, or network access.

Usage:
    PYTHONPATH=tools/python python -m fast_check [flags]
    python tools/python/fast_check.py [flags]
"""

from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys
import time
from dataclasses import dataclass
from pathlib import Path
from typing import Callable

import source_rules
from project_docs.validator import validate_formal_docs

KOTLIN_SUFFIXES = frozenset({".kt", ".kts"})
EXCLUDED_PATH_SEGMENTS = frozenset({"build", ".agents", ".external", "local"})
BASE_CANDIDATES = ("origin/main", "main", "HEAD")
TRACE_SCRIPT = "tools/ci/trace-scan.sh"

# The fast offline contract suites that must stay green before expensive Gradle
# jobs start. Steps 1, 2 and 4 already run `source_rules`, `project_docs`, and
# `trace-scan` directly; pass `--full-tests` to also execute the slower
# whole-repo regression suites (`test_source_rules` and `test_trace_scan_scope`).
CONTRACT_TEST_MODULES = (
    "tests.python.test_project_docs",
    "tests.python.test_android_presentation_rig",
    "tests.python.test_android_instrumented_shards",
    "tests.python.test_shard_packing",
    "tests.python.test_fast_check",
)
EXTRA_FULL_TEST_MODULES = (
    "tests.python.test_source_rules",
    "tests.python.test_trace_scan_scope",
)
FULL_CONTRACT_TEST_MODULES = CONTRACT_TEST_MODULES + EXTRA_FULL_TEST_MODULES


@dataclass(frozen=True)
class StepResult:
    name: str
    status: str
    seconds: float
    detail: str = ""


def resolve_base(root: Path, requested: str | None) -> str | None:
    """Return the revision change discovery compares against.

    An explicit ``--base`` is verified to resolve to a commit so typos fail
    loudly instead of silently reporting zero changed files. Otherwise the
    first of ``origin/main``, ``main`` and ``HEAD`` that resolves to a commit
    is used; without git or commits there is no base and change discovery falls
    back to the working tree and index.
    """
    if requested:
        completed = subprocess.run(
            ["git", "rev-parse", "--verify", "--quiet", f"{requested}^{{commit}}"],
            cwd=root,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
        )
        if completed.returncode != 0:
            raise ValueError(f"--base does not resolve to a commit: {requested}")
        return requested
    for candidate in BASE_CANDIDATES:
        try:
            completed = subprocess.run(
                ["git", "rev-parse", "--verify", "--quiet", f"{candidate}^{{commit}}"],
                cwd=root,
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
            )
        except OSError:
            return None
        if completed.returncode == 0:
            return candidate
    return None


def _git_names(root: Path, arguments: list[str]) -> list[str]:
    try:
        completed = subprocess.run(
            ["git", "-c", "core.quotePath=false", *arguments],
            cwd=root,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
        )
    except OSError:
        return []
    if completed.returncode != 0:
        return []
    return [line.strip() for line in completed.stdout.splitlines() if line.strip()]


def _is_excluded(relative: str) -> bool:
    return any(part in EXCLUDED_PATH_SEGMENTS for part in relative.split("/"))


def changed_kotlin_files(root: Path, base: str | None) -> list[str]:
    """Return sorted, de-duplicated changed or untracked Kotlin files.

    Deleted files are dropped by ``--diff-filter=ACMR`` and by the existence
    check; generated and untracked sandbox trees are filtered by path segment.
    """
    root = root.resolve()
    names: list[str] = []
    if base:
        names.extend(
            _git_names(root, ["diff", "--name-only", "--diff-filter=ACMR", base])
        )
    else:
        names.extend(_git_names(root, ["diff", "--name-only", "--diff-filter=ACMR"]))
    names.extend(
        _git_names(root, ["diff", "--name-only", "--cached", "--diff-filter=ACMR"])
    )
    names.extend(_git_names(root, ["ls-files", "--others", "--exclude-standard"]))

    discovered: set[str] = set()
    for name in names:
        relative = name.replace("\\", "/")
        path = root / relative
        if path.suffix not in KOTLIN_SUFFIXES or not path.is_file():
            continue
        if _is_excluded(relative):
            continue
        discovered.add(relative)
    return sorted(discovered)


def run_source_rules(root: Path) -> tuple[str, str]:
    issues = source_rules.check_repository(root)
    if not issues:
        return "pass", ""
    return "fail", "\n".join(
        f"[{issue.rule_id}] {issue.path}:{issue.line}: {issue.message}"
        for issue in issues
    )


def run_project_docs(root: Path) -> tuple[str, str]:
    issues = validate_formal_docs(root)
    if not issues:
        return "pass", ""
    return "fail", "\n".join(
        f"{issue.path}: {issue.code}: {issue.message}" for issue in issues
    )


def run_contract_tests(
    root: Path, *, full_tests: bool = False
) -> tuple[str, str]:
    root = root.resolve()
    environment = os.environ.copy()
    paths = [str(root / "tools" / "python")]
    existing = environment.get("PYTHONPATH")
    if existing:
        paths.append(existing)
    environment["PYTHONPATH"] = os.pathsep.join(paths)
    modules = FULL_CONTRACT_TEST_MODULES if full_tests else CONTRACT_TEST_MODULES
    completed = subprocess.run(
        [sys.executable, "-m", "unittest", *modules],
        cwd=root,
        env=environment,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if completed.returncode == 0:
        return "pass", ""
    return "fail", (completed.stderr or completed.stdout).strip()


def run_trace_scan(root: Path, base: str | None) -> tuple[str, str]:
    bash = shutil.which("bash")
    if bash is None:
        return "skip", "bash not found on PATH"
    if not (root / TRACE_SCRIPT).is_file():
        return "skip", f"{TRACE_SCRIPT} not found"
    environment = os.environ.copy()
    if base:
        environment["TRACE_BASE_SHA"] = base
    else:
        environment.pop("TRACE_BASE_SHA", None)
    completed = subprocess.run(
        [bash, TRACE_SCRIPT],
        cwd=root,
        env=environment,
        capture_output=True,
        text=True,
    )
    if completed.returncode == 0:
        return "pass", ""
    return "fail", (completed.stderr or completed.stdout).strip()


def run_ktlint(
    root: Path,
    files: list[str],
    format_files: bool = False,
    require_ktlint: bool = False,
) -> tuple[str, str]:
    if not files:
        return "pass", "ok (0 changed .kt/.kts files)"
    ktlint_bin = shutil.which("ktlint")
    if ktlint_bin is None:
        if require_ktlint:
            return "fail", "ktlint CLI not found on PATH (--require-ktlint)"
        return "skip", "ktlint CLI not found on PATH"
    command = [ktlint_bin]
    if format_files:
        command.append("--format")
    command.extend(files)
    completed = subprocess.run(command, cwd=root, capture_output=True, text=True)
    if completed.returncode == 0:
        return "pass", ""
    return "fail", (completed.stderr or completed.stdout).strip()


def _run_step(name: str, action: Callable[[], tuple[str, str]]) -> StepResult:
    started = time.monotonic()
    try:
        status, detail = action()
    except Exception as error:  # surface any step failure as a red step
        status, detail = "fail", f"{type(error).__name__}: {error}"
    return StepResult(name, status, time.monotonic() - started, detail)


def _print_summary(results: list[StepResult]) -> None:
    labels = {"pass": "PASS", "fail": "FAIL", "skip": "SKIP"}
    for result in results:
        line = f"{labels[result.status]} {result.name} ({result.seconds:.2f}s)"
        lines = result.detail.splitlines() if result.detail else []
        if lines:
            line += f" - {lines[0]}"
        print(line)
        for extra in lines[1:]:
            print(f"    {extra}")
    failed = sum(1 for result in results if result.status == "fail")
    skipped = [result for result in results if result.status == "skip"]
    if skipped:
        print(f"fast-check: {len(skipped)} step(s) skipped")
        for result in skipped:
            detail = result.detail.strip()
            reason = detail.splitlines()[0] if detail else "no reason provided"
            print(f"    {result.name}: {reason}")
    if failed:
        print(f"fast-check: {failed} step(s) failed")
    elif not skipped:
        print("fast-check: all checks passed")


def run_fast_check(
    root: Path,
    *,
    base: str | None = None,
    format_files: bool = False,
    skip_trace: bool = False,
    skip_ktlint: bool = False,
    require_ktlint: bool = False,
    full_tests: bool = False,
) -> int:
    """Run every fast guard in order and return 0 only when none failed."""
    root = root.resolve()
    try:
        resolved_base = resolve_base(root, base)
    except ValueError as error:
        print(f"FAIL base (0.00s) - {error}")
        print("fast-check: 1 step(s) failed")
        return 1

    def trace_step() -> tuple[str, str]:
        if skip_trace:
            return "skip", "disabled by --skip-trace"
        return run_trace_scan(root, resolved_base)

    def ktlint_step() -> tuple[str, str]:
        if skip_ktlint:
            return "skip", "disabled by --skip-ktlint"
        return run_ktlint(
            root,
            changed_kotlin_files(root, resolved_base),
            format_files,
            require_ktlint,
        )

    steps = (
        ("source_rules", lambda: run_source_rules(root)),
        ("project_docs", lambda: run_project_docs(root)),
        ("contract_tests", lambda: run_contract_tests(root, full_tests=full_tests)),
        ("trace_scan", trace_step),
        ("ktlint", ktlint_step),
    )
    results = [_run_step(name, action) for name, action in steps]
    _print_summary(results)
    return 0 if all(result.status != "fail" for result in results) else 1


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Run the fast, offline pre-CI checks."
    )
    parser.add_argument(
        "--root", default=".", help="repository root (default: current directory)"
    )
    parser.add_argument(
        "--base",
        default=None,
        help="git revision for change discovery (default: origin/main, main, HEAD)",
    )
    parser.add_argument(
        "--format",
        action="store_true",
        dest="format_files",
        help="run `ktlint --format` on the changed Kotlin files",
    )
    parser.add_argument(
        "--skip-trace", action="store_true", help="skip the trace gate"
    )
    parser.add_argument(
        "--skip-ktlint", action="store_true", help="skip the standalone ktlint step"
    )
    parser.add_argument(
        "--require-ktlint",
        action="store_true",
        help="fail instead of skipping when ktlint is not on PATH",
    )
    parser.add_argument(
        "--full-tests",
        action="store_true",
        help="also run the slower source_rules and trace_scan regression suites",
    )
    arguments = parser.parse_args(argv)
    return run_fast_check(
        Path(arguments.root),
        base=arguments.base,
        format_files=arguments.format_files,
        skip_trace=arguments.skip_trace,
        skip_ktlint=arguments.skip_ktlint,
        require_ktlint=arguments.require_ktlint,
        full_tests=arguments.full_tests,
    )


if __name__ == "__main__":
    raise SystemExit(main())
