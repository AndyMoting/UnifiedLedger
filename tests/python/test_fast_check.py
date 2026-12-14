"""Offline proofs for the fast pre-CI runner (tools/python/fast_check.py)."""

from __future__ import annotations

import contextlib
import io
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import fast_check

GIT = shutil.which("git")


def git(repo: Path, *args: str) -> str:
    env = os.environ.copy()
    env.update(
        {
            "GIT_AUTHOR_NAME": "Fast Check Test",
            "GIT_AUTHOR_EMAIL": "fast-check@example.invalid",
            "GIT_COMMITTER_NAME": "Fast Check Test",
            "GIT_COMMITTER_EMAIL": "fast-check@example.invalid",
            "GIT_CONFIG_GLOBAL": os.devnull,
            "GIT_CONFIG_SYSTEM": os.devnull,
        }
    )
    completed = subprocess.run(
        ["git", *args], cwd=repo, env=env, check=True, capture_output=True, text=True
    )
    return completed.stdout.strip()


def write(repo: Path, relative: str, text: str) -> Path:
    path = repo / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    return path


class ContractModulesTests(unittest.TestCase):
    def test_this_module_is_in_the_contract_list(self):
        self.assertIn(
            "tests.python.test_fast_check", fast_check.CONTRACT_TEST_MODULES
        )
        self.assertTrue(
            set(fast_check.CONTRACT_TEST_MODULES).issubset(
                set(fast_check.FULL_CONTRACT_TEST_MODULES)
            )
        )
        self.assertIn(
            "tests.python.test_source_rules",
            fast_check.FULL_CONTRACT_TEST_MODULES,
        )


@unittest.skipUnless(GIT, "git is required for change discovery")
class ChangedKotlinFilesTests(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.root = Path(self._tmp.name)
        git(self.root, "init", "-q", "-b", "main")
        write(self.root, "keep.kt", "fun keep() {}\n")
        write(self.root, "gone.kt", "fun gone() {}\n")
        write(self.root, "notes.md", "notes\n")
        git(self.root, "add", "-A")
        git(self.root, "commit", "-m", "base")
        self.base = git(self.root, "rev-parse", "HEAD")

    def test_discovers_changed_and_untracked_kotlin_files(self):
        write(self.root, "keep.kt", "fun keep() { }\n")
        (self.root / "gone.kt").unlink()
        write(self.root, "fresh.kts", "val value = 1\n")
        self.assertEqual(
            ["fresh.kts", "keep.kt"],
            fast_check.changed_kotlin_files(self.root, self.base),
        )

    def test_ignores_generated_and_sandbox_trees(self):
        for parts in (
            ("build", "Gen.kt"),
            (".agents", "Work.kt"),
            (".external", "Lib.kt"),
            ("local", "Scratch.kt"),
        ):
            write(self.root, str(Path(*parts)), "fun hidden() {}\n")
        self.assertEqual(
            [], fast_check.changed_kotlin_files(self.root, self.base)
        )
        self.assertTrue((self.root / ".external" / "Lib.kt").is_file())

    def test_ignores_non_kotlin_files(self):
        write(self.root, "notes.md", "changed\n")
        write(self.root, "run.sh", "echo changed\n")
        self.assertEqual(
            [], fast_check.changed_kotlin_files(self.root, self.base)
        )

    def test_deduplicates_a_staged_then_modified_file(self):
        path = write(self.root, "keep.kt", "fun keep() { 1 }\n")
        git(self.root, "add", "keep.kt")
        path.write_text("fun keep() { 2 }\n", encoding="utf-8")
        self.assertEqual(
            ["keep.kt"], fast_check.changed_kotlin_files(self.root, self.base)
        )

    def test_clean_tree_has_no_changed_files(self):
        self.assertEqual(
            [], fast_check.changed_kotlin_files(self.root, self.base)
        )


class KtlintStepTests(unittest.TestCase):
    def test_passes_without_invoking_ktlint_when_nothing_changed(self):
        with mock.patch("fast_check.subprocess.run") as run:
            status, detail = fast_check.run_ktlint(Path("."), [])
        self.assertEqual("pass", status)
        self.assertEqual("ok (0 changed .kt/.kts files)", detail)
        run.assert_not_called()

    def test_skips_when_ktlint_is_absent_by_default(self):
        with mock.patch("fast_check.shutil.which", return_value=None):
            status, detail = fast_check.run_ktlint(Path("."), ["A.kt"])
        self.assertEqual("skip", status)
        self.assertIn("not found", detail)

    def test_fails_when_ktlint_is_required_but_absent(self):
        with mock.patch("fast_check.shutil.which", return_value=None):
            status, detail = fast_check.run_ktlint(
                Path("."), ["A.kt"], require_ktlint=True
            )
        self.assertEqual("fail", status)
        self.assertIn("--require-ktlint", detail)

    def test_invokes_ktlint_with_format_when_requested(self):
        completed = subprocess.CompletedProcess(
            args=[], returncode=0, stdout="", stderr=""
        )
        with mock.patch(
            "fast_check.shutil.which", return_value="ktlint"
        ), mock.patch(
            "fast_check.subprocess.run", return_value=completed
        ) as run:
            status, detail = fast_check.run_ktlint(
                Path("."), ["A.kt"], format_files=True
            )
        self.assertEqual("pass", status)
        self.assertEqual("", detail)
        self.assertEqual(["ktlint", "--format", "A.kt"], run.call_args.args[0])
        self.assertEqual(Path("."), run.call_args.kwargs["cwd"])

    def test_invokes_ktlint_without_format_by_default(self):
        completed = subprocess.CompletedProcess(
            args=[], returncode=0, stdout="", stderr=""
        )
        with mock.patch(
            "fast_check.shutil.which", return_value="ktlint"
        ), mock.patch(
            "fast_check.subprocess.run", return_value=completed
        ) as run:
            status, _detail = fast_check.run_ktlint(Path("."), ["A.kt"])
        self.assertEqual("pass", status)
        self.assertEqual(["ktlint", "A.kt"], run.call_args.args[0])

    def test_reports_ktlint_failure_output(self):
        completed = subprocess.CompletedProcess(
            args=[], returncode=1, stdout="", stderr="lint boom\n"
        )
        with mock.patch(
            "fast_check.shutil.which", return_value="ktlint"
        ), mock.patch("fast_check.subprocess.run", return_value=completed):
            status, detail = fast_check.run_ktlint(Path("."), ["A.kt"])
        self.assertEqual("fail", status)
        self.assertIn("lint boom", detail)


class RunFastCheckTests(unittest.TestCase):
    def invoke(self, skip_trace: bool = False, skip_ktlint: bool = False, **overrides):
        defaults = {
            "resolve_base": mock.Mock(return_value="HEAD"),
            "changed_kotlin_files": mock.Mock(return_value=[]),
            "run_source_rules": mock.Mock(return_value=("pass", "")),
            "run_project_docs": mock.Mock(return_value=("pass", "")),
            "run_contract_tests": mock.Mock(return_value=("pass", "")),
            "run_trace_scan": mock.Mock(return_value=("pass", "")),
            "run_ktlint": mock.Mock(return_value=("pass", "")),
        }
        defaults.update(overrides)
        with mock.patch.multiple(
            fast_check, **defaults
        ), contextlib.redirect_stdout(io.StringIO()) as output:
            code = fast_check.run_fast_check(
                Path("."), skip_trace=skip_trace, skip_ktlint=skip_ktlint
            )
        return code, output.getvalue()

    def test_returns_zero_when_every_step_passes(self):
        code, output = self.invoke()
        self.assertEqual(0, code)
        self.assertEqual(5, output.count("PASS "))
        self.assertIn("all checks passed", output)

    def test_returns_one_when_any_step_fails(self):
        code, output = self.invoke(
            run_project_docs=mock.Mock(return_value=("fail", "boom"))
        )
        self.assertEqual(1, code)
        self.assertIn("FAIL project_docs", output)
        self.assertIn("1 step(s) failed", output)

    def test_skip_flags_mark_steps_skipped(self):
        code, output = self.invoke(skip_trace=True, skip_ktlint=True)
        self.assertEqual(0, code)
        self.assertIn("SKIP trace_scan", output)
        self.assertIn("SKIP ktlint", output)

    def test_invalid_explicit_base_fails_loudly(self):
        code, output = self.invoke(
            resolve_base=mock.Mock(
                side_effect=ValueError("--base does not resolve to a commit: nope")
            )
        )
        self.assertEqual(1, code)
        self.assertIn("FAIL base", output)


if __name__ == "__main__":
    unittest.main()
