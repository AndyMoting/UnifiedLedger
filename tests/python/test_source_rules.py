"""Tests for the executable static source rules in tools/python/source_rules."""

from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from source_rules import RULE_CHECKERS, check_repository

REPO_ROOT = Path(__file__).resolve().parents[2]


def write_file(root: Path, relative: str, text: str) -> Path:
    path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    return path


def run_rule(rule_id: str, root: Path):
    return RULE_CHECKERS[rule_id](root.resolve())


def rule_ids(issues) -> set[str]:
    return {issue.rule_id for issue in issues}


def _write_migrations(root: Path, numbers):
    for number in numbers:
        write_file(
            root,
            f"ledger-data/src/commonMain/sqldelight/com/example/{number}.sqm",
            f"-- migration {number}\n",
        )


def _write_restore_set(root: Path, module: str, filename: str, versions):
    body = ", ".join(f"{value}L" for value in versions)
    write_file(
        root,
        f"{module}/src/main/kotlin/com/example/{filename}",
        "internal val RESTORE_SUPPORTED_SOURCE_VERSIONS: Set<Long> = "
        f"setOf({body})\n",
    )


def _write_schema_docs(root: Path, version: int, range_end: int) -> None:
    statement = (
        f"SQLite schema 当前为 `v{version}`，迁移文件 "
        f"`1.sqm`～`{range_end}.sqm`。\n"
    )
    write_file(root, "docs/ARCHITECTURE.md", statement)
    write_file(root, "docs/CURRENT_STATE.md", statement)
    write_file(root, "docs/ROADMAP.md", f"SQLite `v{version}` 已落地。\n")


def _write_consistent_schema(root: Path, current: int = 4):
    _write_migrations(root, range(1, current))
    versions = list(range(1, current))
    _write_restore_set(root, "android-app", "App.kt", versions)
    _write_restore_set(root, "desktop-app", "Main.kt", versions)
    _write_schema_docs(root, current, current - 1)


def _write_shard_manifest(root: Path, relative: str, entries):
    lines = "".join(f"{shard}\t{name}\n" for shard, name in entries)
    write_file(root, relative, lines)


def _write_consistent_shard_fixture(root: Path, class_count: int = 5):
    names = ["Alpha", "Beta", "Gamma", "Delta", "Epsilon"][:class_count]
    classes = "\n".join(f"class {name}Test" for name in names)
    write_file(
        root,
        "ledger-data/src/jvmTest/kotlin/com/example/ShardTests.kt",
        "package com.example\n\n"
        f"abstract class SharedTestSupport\n\n{classes}\n",
    )
    _write_shard_manifest(
        root,
        "tools/ci/ledger-data-shards.txt",
        [
            (index, f"com.example.{name}Test")
            for index, name in enumerate(names, 1)
        ],
    )
    write_file(root, "tests/python/test_one.py", "")
    write_file(root, "tests/python/test_two.py", "")
    _write_shard_manifest(
        root,
        "tools/ci/python-shards.txt",
        [
            (1, "tests.python.test_one"),
            (2, "tests.python.test_two"),
        ],
    )


class CommonMainNoJvmApiTests(unittest.TestCase):
    def test_detects_imports_and_tokens_in_common_sources(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "demo/src/commonMain/kotlin/A.kt",
                "import java.util.ArrayList\n"
                "import javax.inject.Inject\n"
                "import kotlin.jvm.JvmStatic\n"
                "\n"
                "val a = System.currentTimeMillis()\n"
                "val b = Thread.currentThread()\n"
                "val c = String.format(\"%d\", 1)\n"
                "val d = \"x\".charAt(0)\n"
                "val e = Locale.getDefault()\n"
                "val f = java.time.Instant.now()\n",
            )
            issues = run_rule("commonmain-no-jvm-api", root)
        self.assertTrue(issues)
        self.assertEqual({"commonmain-no-jvm-api"}, rule_ids(issues))
        self.assertGreaterEqual(len(issues), 6)

    def test_ignores_comments_and_string_literals(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "demo/src/commonMain/kotlin/A.kt",
                "// import java.util.ArrayList\n"
                "/* System.currentTimeMillis() */\n"
                "/** Thread.currentThread() */\n"
                'val normal = "import java.util.ArrayList Thread.currentThread()"\n'
                'val raw = """\nimport javax.swing.JFrame\nLocale.ROOT\n"""\n',
            )
            issues = run_rule("commonmain-no-jvm-api", root)
        self.assertEqual([], issues)

    def test_scans_common_test_sources(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "demo/src/commonTest/kotlin/A.kt",
                "import java.util.concurrent.Executors\n",
            )
            issues = run_rule("commonmain-no-jvm-api", root)
        self.assertEqual({"commonmain-no-jvm-api"}, rule_ids(issues))

    def test_detects_jvm_api_inside_a_string_template_expression(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "demo/src/commonMain/kotlin/A.kt",
                'val t = "${System.currentTimeMillis()}"\n',
            )
            issues = run_rule("commonmain-no-jvm-api", root)
        self.assertEqual(1, len(issues))
        self.assertIn("System.currentTimeMillis", issues[0].message)


class SqlDelightInlineTableCommentTests(unittest.TestCase):
    def test_reports_line_comment_inside_column_list(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-data/src/commonMain/sqldelight/com/example/1.sqm",
                "CREATE TABLE sample (\n"
                "  id TEXT NOT NULL, -- inline\n"
                "  value INTEGER NOT NULL\n"
                ");\n",
            )
            issues = run_rule("sqldelight-no-inline-table-comments", root)
        self.assertEqual(1, len(issues))
        self.assertIn("sample", issues[0].message)

    def test_allows_comments_outside_the_column_list(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-data/src/commonMain/sqldelight/com/example/1.sqm",
                "-- header comment\n"
                "CREATE TABLE sample (\n"
                "  id TEXT NOT NULL,\n"
                "  note TEXT DEFAULT '-- not a comment'\n"
                ");\n"
                "-- trailing comment\n",
            )
            issues = run_rule("sqldelight-no-inline-table-comments", root)
        self.assertEqual([], issues)

    def test_reports_block_comment_inside_column_list(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-data/src/commonMain/sqldelight/com/example/1.sqm",
                "CREATE TABLE IF NOT EXISTS other (\n"
                "  id TEXT NOT NULL, /* block */\n"
                "  value INTEGER NOT NULL\n"
                ");\n",
            )
            issues = run_rule("sqldelight-no-inline-table-comments", root)
        self.assertEqual(1, len(issues))
        self.assertIn("other", issues[0].message)

    def test_finds_a_table_head_after_a_block_comment(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-data/src/commonMain/sqldelight/com/example/1.sqm",
                "CREATE TABLE /* header note */ sample (\n"
                "  id TEXT NOT NULL, -- inline\n"
                "  value INTEGER NOT NULL\n"
                ");\n",
            )
            issues = run_rule("sqldelight-no-inline-table-comments", root)
        self.assertEqual(1, len(issues))
        self.assertIn("sample", issues[0].message)


class SchemaVersionSyncTests(unittest.TestCase):
    def test_accepts_a_consistent_chain_sets_and_documents(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_schema(root, current=4)
            issues = run_rule("schema-version-sync", root)
        self.assertEqual([], issues)

    def test_reports_a_missing_migration_number(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_migrations(root, [1, 3])
            _write_restore_set(root, "android-app", "App.kt", [1, 2, 3])
            _write_restore_set(root, "desktop-app", "Main.kt", [1, 2, 3])
            _write_schema_docs(root, 4, 3)
            issues = run_rule("schema-version-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("missing 2.sqm", issues[0].message)

    def test_reports_a_duplicate_migration_number(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-data/src/commonMain/sqldelight/com/a/1.sqm",
                "-- a\n",
            )
            write_file(
                root,
                "ledger-data/src/commonMain/sqldelight/com/b/1.sqm",
                "-- b\n",
            )
            _write_migrations(root, [2])
            _write_restore_set(root, "android-app", "App.kt", [1, 2])
            _write_restore_set(root, "desktop-app", "Main.kt", [1, 2])
            _write_schema_docs(root, 3, 2)
            issues = run_rule("schema-version-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("more than once", issues[0].message)

    def test_reports_restore_set_drift(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_schema(root, current=4)
            _write_restore_set(root, "desktop-app", "Main.kt", [1, 3])
            issues = run_rule("schema-version-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("differs", issues[0].message)

    def test_requires_the_previous_schema_version(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_schema(root, current=4)
            _write_restore_set(root, "android-app", "App.kt", [1, 2])
            _write_restore_set(root, "desktop-app", "Main.kt", [1, 2])
            issues = run_rule("schema-version-sync", root)
        self.assertEqual(2, len(issues))
        self.assertTrue(all("must include" in issue.message for issue in issues))

    def test_rejects_a_current_version_in_the_restore_set(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_schema(root, current=4)
            _write_restore_set(root, "android-app", "App.kt", [1, 2, 3, 4])
            _write_restore_set(root, "desktop-app", "Main.kt", [1, 2, 3, 4])
            issues = run_rule("schema-version-sync", root)
        self.assertEqual(2, len(issues))
        self.assertTrue(all("not older" in issue.message for issue in issues))

    def test_reports_document_drift(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_schema(root, current=4)
            write_file(
                root,
                "docs/CURRENT_STATE.md",
                "当前 schema 为 `v5`，迁移文件 `1.sqm`～`2.sqm`。\n",
            )
            issues = run_rule("schema-version-sync", root)
        self.assertEqual(2, len(issues))
        self.assertTrue(any("v5" in issue.message for issue in issues))
        self.assertTrue(any("2.sqm" in issue.message for issue in issues))

    def test_requires_restore_declarations(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_migrations(root, [1, 2, 3])
            _write_schema_docs(root, 4, 3)
            issues = run_rule("schema-version-sync", root)
        self.assertEqual(2, len(issues))
        self.assertTrue(
            all("missing RESTORE_SUPPORTED_SOURCE_VERSIONS" in issue.message
                for issue in issues)
        )

    def test_reports_document_drift_in_the_roadmap(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_schema(root, current=4)
            write_file(root, "docs/ROADMAP.md", "SQLite `v5` 已落地。\n")
            issues = run_rule("schema-version-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("v5", issues[0].message)

    def test_historical_merged_pr_schema_records_are_not_document_drift(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_schema(root, current=4)
            write_file(
                root,
                "docs/CURRENT_STATE.md",
                "当前 schema 为 `v4`，迁移文件 `1.sqm`～`3.sqm`。\n"
                "- 已合入 `main`：`#524` SQLite `v2`（`1.sqm`～`1.sqm`）。\n",
            )
            issues = run_rule("schema-version-sync", root)
        self.assertEqual([], issues)


class NoBinaryFloatTests(unittest.TestCase):
    def test_reports_binary_float_usage_in_each_accounting_module(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            body = (
                "val a: Double = 1.0\n"
                "val b: Float = 1.0f\n"
                "val c = a.toDouble()\n"
                "val d = a.toFloat()\n"
                "val e = parseDouble(\"1\")\n"
                "val f = parseFloat(\"1\")\n"
            )
            for module in ("ledger-domain", "ledger-application", "ledger-data"):
                write_file(
                    root,
                    f"{module}/src/commonMain/kotlin/com/example/A.kt",
                    body,
                )
            issues = run_rule("no-binary-float-in-accounting-core", root)
        self.assertEqual(18, len(issues))
        self.assertEqual(
            {"no-binary-float-in-accounting-core"}, rule_ids(issues)
        )

    def test_ignores_comments_and_string_literals(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-domain/src/commonMain/kotlin/com/example/A.kt",
                "// val a: Double = 1.0\n"
                "/** `.toDouble()` and `parseFloat` are not used. */\n"
                'val text = "Double Float toDouble parseFloat"\n'
                'val raw = """\nval b: Float = 1f\n"""\n',
            )
            issues = run_rule("no-binary-float-in-accounting-core", root)
        self.assertEqual([], issues)

    def test_ignores_nested_string_literals_inside_a_template(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-domain/src/commonMain/kotlin/com/example/A.kt",
                'val t = "${render("Double")}"\n',
            )
            issues = run_rule("no-binary-float-in-accounting-core", root)
        self.assertEqual([], issues)

    def test_ignores_nested_block_comments(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-domain/src/commonMain/kotlin/com/example/A.kt",
                "/* outer /* inner Double */ still comment */\n"
                "val amount = 1\n",
            )
            issues = run_rule("no-binary-float-in-accounting-core", root)
        self.assertEqual([], issues)

    def test_reports_array_builders_and_or_null_converters(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-domain/src/commonMain/kotlin/com/example/A.kt",
                "val a: DoubleArray = doubleArrayOf(1.0)\n"
                "val b: FloatArray = floatArrayOf(1.0f)\n"
                "val c = text.toDoubleOrNull()\n"
                "val d = text.toFloatOrNull()\n",
            )
            issues = run_rule("no-binary-float-in-accounting-core", root)
        self.assertEqual(6, len(issues))
        self.assertEqual(
            {"no-binary-float-in-accounting-core"}, rule_ids(issues)
        )


class ModuleDependencyDirectionTests(unittest.TestCase):
    def test_reports_a_forbidden_project_dependency(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-domain/build.gradle.kts",
                "dependencies {\n"
                "    implementation(project(\":ledger-application\"))\n"
                "}\n",
            )
            issues = run_rule("module-dependency-direction", root)
        self.assertEqual(1, len(issues))
        self.assertIn(":ledger-application", issues[0].message)

    def test_reports_a_forbidden_production_import(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-domain/src/commonMain/kotlin/com/example/A.kt",
                "import com.unifiedledger.application.LedgerFacade\n",
            )
            issues = run_rule("module-dependency-direction", root)
        self.assertEqual(1, len(issues))
        self.assertIn("com.unifiedledger.application", issues[0].message)

    def test_accepts_allowed_edges_and_test_only_project_dependencies(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "ledger-application/build.gradle.kts",
                "dependencies {\n"
                "    api(project(\":ledger-domain\"))\n"
                "    testImplementation(project(\":ledger-data\"))\n"
                "}\n",
            )
            write_file(
                root,
                "ledger-data/build.gradle.kts",
                "dependencies {\n"
                "    api(project(\":ledger-application\"))\n"
                "}\n",
            )
            write_file(
                root,
                "ledger-domain/src/commonMain/kotlin/com/example/A.kt",
                "import com.unifiedledger.domain.Money\n",
            )
            issues = run_rule("module-dependency-direction", root)
        self.assertEqual([], issues)


class TrackedPathTests(unittest.TestCase):
    def test_reports_external_directory_reference(self):
        marker = "." + "external" + "/"
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "demo/src/commonMain/kotlin/A.kt",
                f'val path = "{marker}artifact"\n',
            )
            issues = run_rule("tracked-no-external-or-machine-paths", root)
        self.assertEqual(1, len(issues))
        self.assertIn("external", issues[0].message)

    def test_reports_drive_letter_path(self):
        machine_path = "C" + ":" + "\\" + "work" + "\\" + "ledger"
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "demo/src/commonMain/kotlin/A.kt",
                f'val path = "{machine_path}"\n',
            )
            issues = run_rule("tracked-no-external-or-machine-paths", root)
        self.assertEqual(1, len(issues))
        self.assertIn("drive", issues[0].message)

    def test_reports_unc_path(self):
        unc_path = "\\\\" + "server" + "\\" + "share"
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "demo/src/commonMain/kotlin/A.kt",
                f'val path = "{unc_path}"\n',
            )
            issues = run_rule("tracked-no-external-or-machine-paths", root)
        self.assertEqual(1, len(issues))
        self.assertIn("UNC", issues[0].message)

    def test_reports_unix_home_and_home_shorthand_paths(self):
        users_path = "/" + "Users" + "/" + "someone"
        home_path = "/" + "home" + "/" + "someone"
        shorthand = "~" + "/" + "project"
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "demo/src/commonMain/kotlin/A.kt",
                f'val a = "{users_path}"\n'
                f'val b = "{home_path}"\n'
                f'val c = "{shorthand}"\n',
            )
            issues = run_rule("tracked-no-external-or-machine-paths", root)
        self.assertEqual(3, len(issues))

    def test_ignores_portable_urls_and_relative_paths(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "demo/src/commonMain/kotlin/A.kt",
                'val url = "https://example.test/docs"\n'
                'val relative = "docs/project-map.md"\n'
                'val build = "build/generated/source.kt"\n',
            )
            issues = run_rule("tracked-no-external-or-machine-paths", root)
        self.assertEqual([], issues)

    def test_allows_the_portable_workflow_cache_location(self):
        cache_path = "~" + "/" + ".gradle" + "/" + "caches"
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                ".github/workflows/ci.yml",
                "steps:\n"
                "  - uses: actions/cache@v4\n"
                "    with:\n"
                f"      path: {cache_path}\n",
            )
            issues = run_rule("tracked-no-external-or-machine-paths", root)
        self.assertEqual([], issues)

    def test_rejects_other_home_shorthand_paths_in_workflows(self):
        shorthand = "~" + "/" + "project"
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                ".github/workflows/ci.yml",
                "steps:\n"
                f"  - run: ls {shorthand}\n",
            )
            issues = run_rule("tracked-no-external-or-machine-paths", root)
        self.assertEqual(1, len(issues))

    def test_ignores_machine_paths_in_extensions_outside_the_scope(self):
        machine_path = "C" + ":" + "\\" + "work"
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(root, "notes.md", f"path = {machine_path}\n")
            issues = run_rule("tracked-no-external-or-machine-paths", root)
        self.assertEqual([], issues)


class ShardManifestTests(unittest.TestCase):
    def test_accepts_a_consistent_manifest_pair(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_shard_fixture(root)
            issues = run_rule("shard-manifests-sync", root)
        self.assertEqual([], issues)

    def test_reports_a_test_class_that_is_not_listed(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_shard_fixture(root)
            write_file(
                root,
                "ledger-data/src/jvmTest/kotlin/com/example/ExtraTests.kt",
                "package com.example\n\nclass ExtraTest\n",
            )
            issues = run_rule("shard-manifests-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("ExtraTest", issues[0].message)

    def test_reports_a_manifest_entry_without_a_test_class(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_shard_fixture(root)
            _write_shard_manifest(
                root,
                "tools/ci/ledger-data-shards.txt",
                [
                    (1, "com.example.AlphaTest"),
                    (2, "com.example.BetaTest"),
                    (3, "com.example.GammaTest"),
                    (4, "com.example.DeltaTest"),
                    (5, "com.example.EpsilonTest"),
                    (5, "com.example.GhostTest"),
                ],
            )
            issues = run_rule("shard-manifests-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("GhostTest", issues[0].message)

    def test_reports_a_duplicate_manifest_entry(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_shard_fixture(root)
            _write_shard_manifest(
                root,
                "tools/ci/ledger-data-shards.txt",
                [
                    (1, "com.example.AlphaTest"),
                    (2, "com.example.AlphaTest"),
                    (3, "com.example.BetaTest"),
                    (4, "com.example.GammaTest"),
                    (5, "com.example.DeltaTest"),
                    (1, "com.example.EpsilonTest"),
                ],
            )
            issues = run_rule("shard-manifests-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("more than once", issues[0].message)

    def test_reports_python_modules_that_are_not_listed(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_shard_fixture(root)
            write_file(root, "tests/python/test_three.py", "")
            issues = run_rule("shard-manifests-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("test_three", issues[0].message)

    def test_reports_python_manifest_entries_without_a_module(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_shard_fixture(root)
            _write_shard_manifest(
                root,
                "tools/ci/python-shards.txt",
                [
                    (1, "tests.python.test_one"),
                    (2, "tests.python.test_two"),
                    (1, "tests.python.test_ghost"),
                ],
            )
            issues = run_rule("shard-manifests-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("test_ghost", issues[0].message)

    def test_reports_a_python_shard_outside_the_configured_range(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_shard_fixture(root)
            write_file(root, "tests/python/test_three.py", "")
            _write_shard_manifest(
                root,
                "tools/ci/python-shards.txt",
                [
                    (1, "tests.python.test_one"),
                    (2, "tests.python.test_two"),
                    (3, "tests.python.test_three"),
                ],
            )
            issues = run_rule("shard-manifests-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("outside 1..2", issues[0].message)

    def test_reports_a_missing_python_shard(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            _write_consistent_shard_fixture(root)
            _write_shard_manifest(
                root,
                "tools/ci/python-shards.txt",
                [
                    (1, "tests.python.test_one"),
                    (1, "tests.python.test_two"),
                ],
            )
            issues = run_rule("shard-manifests-sync", root)
        self.assertEqual(1, len(issues))
        self.assertIn("shard id 2 has no entries", issues[0].message)


class UniqueTestClassTests(unittest.TestCase):
    def test_reports_a_duplicate_top_level_test_class(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "app-a/src/commonTest/kotlin/com/example/A.kt",
                "package com.example\n\nclass SameTest\n",
            )
            write_file(
                root,
                "app-b/src/jvmTest/kotlin/com/example/B.kt",
                "package com.b\n\nclass SameTest\n",
            )
            issues = run_rule("unique-test-class-names", root)
        self.assertEqual(1, len(issues))
        self.assertEqual({"unique-test-class-names"}, rule_ids(issues))

    def test_reports_a_duplicate_between_lowercase_test_and_common_test(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "android-app/src/test/kotlin/com/example/A.kt",
                "package com.example.android\n\nclass SameTest\n",
            )
            write_file(
                root,
                "app-ui/src/commonTest/kotlin/com/example/B.kt",
                "package com.example.ui\n\nclass SameTest\n",
            )
            issues = run_rule("unique-test-class-names", root)
        self.assertEqual(1, len(issues))
        self.assertEqual({"unique-test-class-names"}, rule_ids(issues))

    def test_allows_unique_names_support_classes_and_nested_classes(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            write_file(
                root,
                "app-a/src/commonTest/kotlin/com/example/A.kt",
                "package com.example\n\n"
                "class FirstTest\n"
                "abstract class SharedTestSupport\n"
                "class Outer {\n    class SameTest\n}\n",
            )
            write_file(
                root,
                "app-b/src/commonTest/kotlin/com/example/B.kt",
                "package com.example\n\n"
                "class SecondTest\n"
                "abstract class SharedTestSupport\n"
                "class Another {\n    class SameTest\n}\n",
            )
            issues = run_rule("unique-test-class-names", root)
        self.assertEqual([], issues)


def _block_function(name: str, span: int, signature: str | None = None) -> str:
    """Build a block-body function whose declaration occupies exactly *span* lines."""
    header = signature if signature is not None else f"fun {name}()"
    header_lines = header.count("\n") + 1
    body_lines = span - header_lines - 1
    if body_lines < 0:
        raise ValueError("a block-body function needs at least one body line")
    return "\n".join(
        [f"{header} {{"] + ["    val value = 1"] * body_lines + ["}"]
    ) + "\n"


class FunctionSizeBudgetTests(unittest.TestCase):
    """Rule 9 keeps production functions inside their frozen size budget."""

    def setUp(self) -> None:
        self._tmp = TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.root = Path(self._tmp.name)

    def test_accepts_a_production_function_at_the_default_budget(self):
        write_file(
            self.root,
            "app-ui/src/commonMain/kotlin/com/example/A.kt",
            _block_function("fitsTheBudget", 500),
        )
        self.assertEqual([], run_rule("function-size-budget", self.root))

    def test_reports_a_production_function_over_the_default_budget(self):
        write_file(
            self.root,
            "ledger-application/src/commonMain/kotlin/com/example/A.kt",
            _block_function("tooLong", 501),
        )
        issues = run_rule("function-size-budget", self.root)
        self.assertEqual(1, len(issues))
        self.assertEqual("function-size-budget", issues[0].rule_id)
        self.assertIn("tooLong", issues[0].message)
        self.assertIn("501", issues[0].message)
        self.assertIn("500", issues[0].message)

    def test_ignores_test_source_sets(self):
        for source_set in ("commonTest", "jvmTest", "androidTest"):
            write_file(
                self.root,
                f"app-ui/src/{source_set}/kotlin/com/example/A.kt",
                _block_function(f"big{source_set}", 900),
            )
        write_file(
            self.root,
            "android-app/src/test/kotlin/com/example/B.kt",
            _block_function("bigTest", 900),
        )
        self.assertEqual([], run_rule("function-size-budget", self.root))

    def test_bodyless_declarations_do_not_swallow_a_later_body(self):
        # If a declaration without a body attached the next class body, its
        # reported span would exceed the budget.
        declarations = (
            "interface Contract {\n"
            "    fun first(): String\n"
            "\n"
            "    fun second(\n"
            "        value: Int,\n"
            "    ): String\n"
            "}\n"
            "\n"
            "abstract class AbstractContract {\n"
            "    abstract fun third(): String\n"
            "}\n"
            "\n"
            "expect fun fourth(): String\n"
        )
        large_class = "class Large {\n" + "    val value = 1\n" * 600 + "}\n"
        write_file(
            self.root,
            "app-ui/src/commonMain/kotlin/com/example/A.kt",
            declarations + "\n" + large_class,
        )
        self.assertEqual([], run_rule("function-size-budget", self.root))

    def test_parses_lambda_parameter_types_and_default_blocks(self):
        signature = (
            "fun render(\n"
            "    content: (@Composable (a: Int) -> Unit)? = null,\n"
            '    callback: () -> Unit = { println("noop") },\n'
            ")"
        )
        write_file(
            self.root,
            "app-ui/src/commonMain/kotlin/com/example/A.kt",
            _block_function("render", 501, signature),
        )
        issues = run_rule("function-size-budget", self.root)
        self.assertEqual(1, len(issues))
        self.assertIn("render", issues[0].message)
        self.assertIn("501", issues[0].message)
        self.assertIn("500", issues[0].message)

    def test_ignores_fun_interface_declarations(self):
        source = (
            "fun interface Callback {\n"
            "    fun invoke(value: Int)\n"
            "}\n"
            "\n"
            "class Large {\n"
            + "    val value = 1\n" * 600
            + "}\n"
        )
        write_file(
            self.root,
            "app-ui/src/commonMain/kotlin/com/example/A.kt",
            source,
        )
        self.assertEqual([], run_rule("function-size-budget", self.root))

    def test_enforces_the_legacy_allowlist_cap(self):
        relative = (
            "ledger-data/src/commonMain/kotlin/com/unifiedledger/data/"
            "SqlDelightImportRouteReplacementStore.kt"
        )
        write_file(self.root, relative, _block_function("commitClaimed", 530))
        self.assertEqual([], run_rule("function-size-budget", self.root))

        write_file(self.root, relative, _block_function("commitClaimed", 531))
        issues = run_rule("function-size-budget", self.root)
        self.assertEqual(1, len(issues))
        self.assertIn("531", issues[0].message)
        self.assertIn("530", issues[0].message)

    def test_legacy_cap_is_keyed_by_path_and_name(self):
        write_file(
            self.root,
            "app-ui/src/commonMain/kotlin/com/example/Other.kt",
            _block_function("commitClaimed", 501),
        )
        issues = run_rule("function-size-budget", self.root)
        self.assertEqual(1, len(issues))
        self.assertIn("500", issues[0].message)


class RepositoryIntegrationTests(unittest.TestCase):
    """The checked-in repository must satisfy every rule."""

    def test_commonmain_no_jvm_api_is_clean(self):
        self.assertEqual([], run_rule("commonmain-no-jvm-api", REPO_ROOT))

    def test_sqldelight_no_inline_table_comments_is_clean(self):
        self.assertEqual(
            [], run_rule("sqldelight-no-inline-table-comments", REPO_ROOT)
        )

    def test_schema_version_sync_is_clean(self):
        self.assertEqual([], run_rule("schema-version-sync", REPO_ROOT))

    def test_no_binary_float_in_accounting_core_is_clean(self):
        self.assertEqual(
            [], run_rule("no-binary-float-in-accounting-core", REPO_ROOT)
        )

    def test_module_dependency_direction_is_clean(self):
        self.assertEqual(
            [], run_rule("module-dependency-direction", REPO_ROOT)
        )

    def test_tracked_no_external_or_machine_paths_is_clean(self):
        self.assertEqual(
            [], run_rule("tracked-no-external-or-machine-paths", REPO_ROOT)
        )

    def test_shard_manifests_sync_is_clean(self):
        self.assertEqual([], run_rule("shard-manifests-sync", REPO_ROOT))

    def test_unique_test_class_names_is_clean(self):
        self.assertEqual([], run_rule("unique-test-class-names", REPO_ROOT))

    def test_function_size_budget_is_clean(self):
        self.assertEqual([], run_rule("function-size-budget", REPO_ROOT))

    def test_the_whole_repository_is_clean(self):
        self.assertEqual([], check_repository(REPO_ROOT))


if __name__ == "__main__":
    unittest.main()
