"""Static source rules for the UnifiedLedger repository.

Every rule uses only the Python standard library. Kotlin and SQL inputs are
lexed first so that comments and string literals cannot create false
positives: a forbidden token is only reported when it survives the lexer.

The public entry point is :func:`check_repository`, which returns a sorted
list of :class:`Issue` objects. ``python -m source_rules <root>`` prints one
``[rule-id] path:line: message`` line per issue and exits non-zero when any
issue survives.
"""

from __future__ import annotations

import os
import re
import subprocess
from collections import Counter
from dataclasses import dataclass
from pathlib import Path

RULES = (
    "commonmain-no-jvm-api",
    "sqldelight-no-inline-table-comments",
    "schema-version-sync",
    "no-binary-float-in-accounting-core",
    "module-dependency-direction",
    "tracked-no-external-or-machine-paths",
    "shard-manifests-sync",
    "unique-test-class-names",
    "function-size-budget",
)

SKIPPED_DIRECTORIES = frozenset(
    {".git", ".external", "build", ".gradle", ".agents", ".idea", "node_modules"}
)
KOTLIN_SUFFIXES = frozenset({".kt"})
SQL_SUFFIXES = frozenset({".sq", ".sqm"})
PATH_SCAN_SUFFIXES = frozenset(
    {".kt", ".kts", ".py", ".sh", ".yml", ".yaml", ".sq", ".sqm", ".properties"}
)

ACCOUNTING_MODULES = ("ledger-domain", "ledger-application", "ledger-data")
DEPENDENCY_MODULES = (
    "ledger-domain",
    "ledger-application",
    "ledger-data",
    "app-ui",
    "android-app",
    "desktop-app",
)

ALLOWED_PROJECT_DEPENDENCIES = {
    "ledger-domain": frozenset(),
    "ledger-application": frozenset({"ledger-domain"}),
    "ledger-data": frozenset({"ledger-application", "ledger-domain"}),
    "app-ui": frozenset({"ledger-application", "ledger-domain"}),
    "android-app": frozenset(
        {"app-ui", "ledger-application", "ledger-data", "ledger-domain"}
    ),
    "desktop-app": frozenset(
        {"app-ui", "ledger-application", "ledger-data", "ledger-domain"}
    ),
}

FORBIDDEN_PRODUCTION_IMPORTS = {
    "ledger-domain": (
        "com.unifiedledger.application.",
        "com.unifiedledger.data.",
        "app.cash.sqldelight.",
    ),
    "ledger-application": (
        "com.unifiedledger.data.",
        "app.cash.sqldelight.",
    ),
    "app-ui": (
        "com.unifiedledger.data.",
        "app.cash.sqldelight.",
    ),
}

FORMAL_SCHEMA_DOCUMENTS = (
    "docs/ARCHITECTURE.md",
    "docs/CURRENT_STATE.md",
    "docs/ROADMAP.md",
)

LEDGER_DATA_SHARD_COUNT = 5
PYTHON_SHARD_COUNT = 2

# The six commonTest suites below belong to modules whose test compilations are
# only realized on the JVM/Android host-test faces. They use host thread and
# file helpers to drive host-pipeline and fixture tests directly. The
# exemptions name the exact import lines and the one current-thread token; any
# other commonTest file, import, or JVM API category still fails the rule.
COMMON_TEST_ALLOWED_JVM_IMPORTS = {
    "app-ui/src/commonTest/kotlin/com/unifiedledger/ui/P503BackupExportHostPipelineTest.kt": frozenset(
        {"import java.util.concurrent.Executors"}
    ),
    "app-ui/src/commonTest/kotlin/com/unifiedledger/ui/P503ReadableExportHostPipelineTest.kt": frozenset(
        {"import java.util.concurrent.Executors"}
    ),
    "app-ui/src/commonTest/kotlin/com/unifiedledger/ui/P503RestoreHostPipelineTest.kt": frozenset(
        {"import java.util.concurrent.Executors"}
    ),
    "ledger-application/src/commonTest/kotlin/com/unifiedledger/application/Rg09CrossAdjustmentRegressionTest.kt": frozenset(
        {"import java.nio.file.Files"}
    ),
    "ledger-application/src/commonTest/kotlin/com/unifiedledger/application/Rg09NegativeDeltaTest.kt": frozenset(
        {"import java.nio.file.Files"}
    ),
    "ledger-application/src/commonTest/kotlin/com/unifiedledger/application/Rg10OperationsTest.kt": frozenset(
        {"import java.nio.file.Files"}
    ),
}
COMMON_TEST_ALLOWED_JVM_TOKENS = {
    "app-ui/src/commonTest/kotlin/com/unifiedledger/ui/P503BackupExportHostPipelineTest.kt": frozenset(
        {"thread"}
    ),
    "app-ui/src/commonTest/kotlin/com/unifiedledger/ui/P503ReadableExportHostPipelineTest.kt": frozenset(
        {"thread"}
    ),
    "app-ui/src/commonTest/kotlin/com/unifiedledger/ui/P503RestoreHostPipelineTest.kt": frozenset(
        {"thread"}
    ),
}

# Portable CI cache locations. GitHub Actions caches under the runner home
# directory; they are not machine-specific absolute paths. The exemption only
# applies to workflow files and only to the Gradle cache prefix.
_WORKFLOW_CACHE_PREFIX = "~" + "/.gradle/"

JVM_API_CHECKS = (
    ("java-import", re.compile(r"(?m)^[ \t]*import[ \t]+java\."), "JVM java.* import"),
    ("javax-import", re.compile(r"(?m)^[ \t]*import[ \t]+javax\."), "JVM javax.* import"),
    (
        "kotlin-jvm-import",
        re.compile(r"(?m)^[ \t]*import[ \t]+kotlin\.jvm\."),
        "JVM kotlin.jvm.* import",
    ),
    (
        "system-clock",
        re.compile(r"\bSystem\.currentTimeMillis\b"),
        "System.currentTimeMillis",
    ),
    ("thread", re.compile(r"\bThread\."), "Thread API"),
    ("string-format", re.compile(r"\bString\.format[ \t]*\("), "String.format"),
    ("char-at", re.compile(r"\.charAt[ \t]*\("), "charAt"),
    ("locale", re.compile(r"\bLocale\."), "Locale API"),
    ("java-time", re.compile(r"\bjava\.time\."), "java.time API"),
)

BINARY_FLOAT_CHECKS = (
    (re.compile(r"\bDouble\b"), "binary floating-point type Double"),
    (re.compile(r"\bFloat\b"), "binary floating-point type Float"),
    (re.compile(r"\bDoubleArray\b"), "binary floating-point type DoubleArray"),
    (re.compile(r"\bFloatArray\b"), "binary floating-point type FloatArray"),
    (re.compile(r"\bdoubleArrayOf\b"), "doubleArrayOf builder"),
    (re.compile(r"\bfloatArrayOf\b"), "floatArrayOf builder"),
    (re.compile(r"\.toDouble[ \t]*\("), "toDouble converter"),
    (re.compile(r"\.toFloat[ \t]*\("), "toFloat converter"),
    (re.compile(r"\.toDoubleOrNull[ \t]*\("), "toDoubleOrNull converter"),
    (re.compile(r"\.toFloatOrNull[ \t]*\("), "toFloatOrNull converter"),
    (re.compile(r"\bparseDouble\b"), "parseDouble converter"),
    (re.compile(r"\bparseFloat\b"), "parseFloat converter"),
)

_TOP_LEVEL_TEST_CLASS = re.compile(
    r"(?m)^"
    r"(?:@[A-Za-z_][\w.]*(?:\([^)\n]*\))?[ \t]+)*"
    r"(?:(?:internal|private|public|protected|abstract|open|sealed|data|enum|"
    r"annotation|value|inline|fun|expect|actual|const)[ \t]+)*"
    r"(?:class|object|interface)[ \t]+([A-Za-z0-9_]*Test)\b"
)

_IMPORT = re.compile(r"(?m)^[ \t]*import[ \t]+([A-Za-z0-9_.*]+)")

_PROJECT_DEPENDENCY = re.compile(
    r"""project\s*\(\s*["']:?([A-Za-z0-9_.:-]+)["']\s*\)"""
)

_CREATE_TABLE_HEAD = re.compile(
    r"(?i)\bCREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?"
)

_RESTORE_VERSIONS = re.compile(
    r"RESTORE_SUPPORTED_SOURCE_VERSIONS\s*:\s*Set<Long>\s*=\s*"
    r"setOf\s*(?:<[^>]*>)?\s*\(([^)]*)\)"
)

_SCHEMA_VERSION = re.compile(
    r"(?:schema[ \t]*(?:当前[ \t]*)?(?:为[ \t]*)?|SQLite[ \t]+)`?v(\d+)`?"
)
_SCHEMA_RANGE = re.compile(
    r"`?1\.sqm`?[ \t]*[～~–—-][ \t]*`?(\d+)\.sqm`?"
)
# Historical merged-PR records cite the schema of their point in time and must not be
# rewritten when the current schema advances. Lines carrying a PR reference are history,
# not active schema declarations.
_HISTORICAL_PR_RECORD = re.compile(r"#[0-9]+")

_MACHINE_PATH = re.compile(
    r"(?P<external>\.external[\\/])"
    r"|(?P<drive>(?<![A-Za-z0-9])[A-Za-z]:[\\/])"
    r"|(?P<unc>\\\\[A-Za-z0-9._-]+[\\/][A-Za-z0-9._$-]+)"
    r"|(?P<user>/(?:Users|home)/[^/\s]+)"
    r"|(?P<home>(?<![A-Za-z0-9_])~[\\/])"
)
_MACHINE_PATH_LABELS = {
    "external": "external directory reference",
    "drive": "Windows drive path",
    "unc": "UNC machine path",
    "user": "Unix home directory path",
    "home": "home shorthand path",
}


@dataclass(frozen=True)
class Issue:
    rule_id: str
    path: str
    line: int
    message: str


# ---------------------------------------------------------------------------
# Generic helpers
# ---------------------------------------------------------------------------


def _relative(root: Path, path: Path) -> str:
    try:
        return path.resolve().relative_to(root).as_posix()
    except (OSError, ValueError):
        return path.as_posix()


def _issue(rule_id: str, root: Path, path: Path, line: int, message: str) -> Issue:
    return Issue(rule_id, _relative(root, path), line, message)


def _line_at(text: str, offset: int) -> int:
    return text.count("\n", 0, offset) + 1


def _read_text(path: Path) -> str | None:
    try:
        return path.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return None


def _walk_under(base: Path, suffixes: frozenset[str]):
    """Yield files with one of *suffixes* under *base*, pruning generated trees."""
    for current, directories, names in os.walk(base):
        directories[:] = sorted(
            name for name in directories if name not in SKIPPED_DIRECTORIES
        )
        for name in sorted(names):
            path = Path(current) / name
            if path.suffix in suffixes:
                yield path


def _walk_files(root: Path, suffixes: frozenset[str]):
    """Yield files with one of *suffixes* under *root* (whole-tree fallback)."""
    yield from _walk_under(root, suffixes)


def _iter_module_sources(
    root: Path, modules: tuple[str, ...] | set[str], source_set: str
):
    for module in sorted(modules):
        if module in SKIPPED_DIRECTORIES:
            continue
        base = root / module / "src" / source_set
        if not base.is_dir():
            continue
        for path in _walk_under(base, KOTLIN_SUFFIXES):
            yield path, path.relative_to(root)


def _iter_production_sources(root: Path, module: str):
    if module in SKIPPED_DIRECTORIES:
        return
    src = root / module / "src"
    if not src.is_dir():
        return
    for source_set in sorted(src.iterdir()):
        if not source_set.is_dir() or not source_set.name.endswith("Main"):
            continue
        for path in _walk_under(source_set, KOTLIN_SUFFIXES):
            yield path, path.relative_to(root)


# ---------------------------------------------------------------------------
# Lexers
# ---------------------------------------------------------------------------


_KOTLIN_LEX = re.compile(
    r'//[^\n]*|/\*[\s\S]*?\*/|"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'',
    re.DOTALL,
)


def strip_kotlin_nested(text: str, keep_strings: bool = False) -> str:
    """Slow stack-based stripper used for nested comments and string templates.

    Newlines are preserved, so offsets map one-to-one onto the original text.
    Block comments nest, as Kotlin allows. Triple-quoted strings and escaped
    quotes are handled so comment markers inside literals are ignored.

    String templates keep their ``${...}`` expressions visible to the rules:
    the literal parts are blanked, while the balanced expression is scanned
    recursively (comments and nested string literals inside it are still
    blanked). Nested strings therefore neither leak their contents nor
    terminate the enclosing literal early.
    """
    output = list(text)
    length = len(text)

    def blank(start: int, end: int) -> None:
        for position in range(start, min(end, length)):
            if output[position] != "\n":
                output[position] = " "

    def scan_expression(index: int) -> int:
        """Scan after an opening ``${`` and return the index past its ``}``."""
        depth = 0
        while index < length:
            if text.startswith("//", index):
                index = skip_line_comment(index)
            elif text.startswith("/*", index):
                index = skip_block_comment(index)
            elif text.startswith('"""', index) or text[index] == '"':
                index = skip_string(index)
            elif text[index] == "'":
                index = skip_char(index)
            elif text[index] == "{":
                depth += 1
                index += 1
            elif text[index] == "}":
                if depth == 0:
                    return index + 1
                depth -= 1
                index += 1
            else:
                index += 1
        return index

    def skip_line_comment(index: int) -> int:
        end = text.find("\n", index)
        end = length if end < 0 else end
        blank(index, end)
        return end

    def skip_block_comment(index: int) -> int:
        depth = 1
        end = index + 2
        while end < length and depth:
            if text.startswith("/*", end):
                depth += 1
                end += 2
            elif text.startswith("*/", end):
                depth -= 1
                end += 2
            else:
                end += 1
        blank(index, end)
        return end

    def skip_char(index: int) -> int:
        end = index + 1
        while end < length:
            if text[end] == "\\":
                end += 2
                continue
            if text[end] == "'":
                end += 1
                break
            end += 1
        if not keep_strings:
            blank(index, end)
        return end

    def skip_string(index: int) -> int:
        triple = text.startswith('"""', index)
        quote_length = 3 if triple else 1
        if not keep_strings:
            blank(index, index + quote_length)
        index += quote_length
        while index < length:
            if triple:
                if text.startswith('"""', index):
                    if not keep_strings:
                        blank(index, index + 3)
                    return index + 3
            else:
                if text[index] == "\\":
                    end = min(index + 2, length)
                    if not keep_strings:
                        blank(index, end)
                    index = end
                    continue
                if text[index] == '"':
                    if not keep_strings:
                        blank(index, index + 1)
                    return index + 1
            if text.startswith("${", index):
                index = scan_expression(index + 2)
                continue
            if not keep_strings:
                blank(index, index + 1)
            index += 1
        return index

    index = 0
    while index < length:
        if text.startswith("//", index):
            index = skip_line_comment(index)
        elif text.startswith("/*", index):
            index = skip_block_comment(index)
        elif text.startswith('"""', index) or text[index] == '"':
            index = skip_string(index)
        elif text[index] == "'":
            index = skip_char(index)
        else:
            index += 1
    return "".join(output)


def _blank_token(token: str) -> str:
    return "".join("\n" if character == "\n" else " " for character in token)


def strip_kotlin(text: str, keep_strings: bool = False) -> str:
    """Fast Kotlin stripper; falls back for nested comments and templates.

    A single compiled regex finds line/block comments, raw strings, normal
    strings and character literals. Files whose block comment contains a
    nested ``/*`` or that use a ``${...}`` string template take the
    stack-based :func:`strip_kotlin_nested`, which keeps template expressions
    visible to the rules; ordinary files keep the regex fast path.
    """
    if "${" in text:
        return strip_kotlin_nested(text, keep_strings)

    nested = False

    def replace(match: re.Match[str]) -> str:
        nonlocal nested
        token = match.group(0)
        if token.startswith("/*"):
            if "/*" in token[2:]:
                nested = True
            return _blank_token(token)
        if token.startswith("//"):
            return _blank_token(token)
        return token if keep_strings else _blank_token(token)

    masked = _KOTLIN_LEX.sub(replace, text)
    if nested:
        return strip_kotlin_nested(text, keep_strings)
    return masked


def scan_sql(text: str) -> tuple[str, list[tuple[int, int, int]]]:
    """Blank SQL comments/strings and return the comment spans.

    Comment spans are ``(start, end, line)`` offsets into *text*. The returned
    masked text preserves offsets so parentheses can be matched.
    """
    output = list(text)
    length = len(text)
    comments: list[tuple[int, int, int]] = []
    index = 0

    def blank(start: int, end: int) -> None:
        for position in range(start, min(end, length)):
            if output[position] != "\n":
                output[position] = " "

    while index < length:
        if text.startswith("--", index):
            end = text.find("\n", index)
            end = length if end < 0 else end
            comments.append((index, end, _line_at(text, index)))
            blank(index, end)
            index = end
            continue
        if text.startswith("/*", index):
            end = text.find("*/", index + 2)
            end = length if end < 0 else end + 2
            comments.append((index, end, _line_at(text, index)))
            blank(index, end)
            index = end
            continue
        character = text[index]
        if character in {"'", '"', "`"}:
            end = index + 1
            while end < length:
                if text[end] == character:
                    if end + 1 < length and text[end + 1] == character:
                        end += 2
                        continue
                    end += 1
                    break
                end += 1
            blank(index, end)
            index = end
            continue
        if character == "[":
            end = text.find("]", index + 1)
            end = length if end < 0 else end + 1
            blank(index, end)
            index = end
            continue
        index += 1
    return "".join(output), comments


def _matching_paren(masked: str, open_index: int) -> int | None:
    depth = 0
    for index in range(open_index, len(masked)):
        if masked[index] == "(":
            depth += 1
        elif masked[index] == ")":
            depth -= 1
            if depth == 0:
                return index
    return None


def _skip_sql_trivia(raw: str, cursor: int) -> int:
    """Skip whitespace and SQL comments in *raw* text."""
    length = len(raw)
    while cursor < length:
        if raw[cursor] in " \t\r\n":
            cursor += 1
        elif raw.startswith("--", cursor):
            end = raw.find("\n", cursor)
            cursor = length if end < 0 else end
        elif raw.startswith("/*", cursor):
            end = raw.find("*/", cursor + 2)
            cursor = length if end < 0 else end + 2
        else:
            break
    return cursor


def _create_table_blocks(raw: str, masked: str) -> list[tuple[str, int]]:
    """Return ``(table_name, open_paren_index)`` for CREATE TABLE statements.

    ``masked`` locates the statement heads (comments are blanked there), while
    ``raw`` supplies the identifier text and skips comments between ``TABLE``
    and the name or the opening parenthesis.
    """
    blocks: list[tuple[str, int]] = []
    for match in _CREATE_TABLE_HEAD.finditer(masked):
        cursor = _skip_sql_trivia(raw, match.end())
        if cursor >= len(raw):
            continue
        name = ""
        if raw[cursor] in {'"', "`", "["}:
            closing = {"\"": '"', "`": "`", "[": "]"}[raw[cursor]]
            end = raw.find(closing, cursor + 1)
            if end < 0:
                continue
            name = raw[cursor + 1 : end]
            cursor = end + 1
        else:
            name_match = re.match(r"[A-Za-z_][A-Za-z0-9_]*", raw[cursor:])
            if not name_match:
                continue
            name = name_match.group(0)
            cursor += len(name)
        cursor = _skip_sql_trivia(raw, cursor)
        if cursor >= len(raw) or raw[cursor] != "(":
            continue
        blocks.append((name, cursor))
    return blocks


# ---------------------------------------------------------------------------
# Rule 1: common source must not use JVM-only APIs
# ---------------------------------------------------------------------------


def check_commonmain_no_jvm_api(root: Path) -> list[Issue]:
    issues: list[Issue] = []
    modules = {
        path.name
        for path in root.iterdir()
        if path.is_dir() and (path / "src").is_dir()
    }
    for source_set in ("commonMain", "commonTest"):
        for path, relative in _iter_module_sources(root, modules, source_set):
            text = _read_text(path)
            if text is None:
                continue
            code = strip_kotlin(text)
            relative_key = relative.as_posix() if source_set == "commonTest" else ""
            allowed_imports = COMMON_TEST_ALLOWED_JVM_IMPORTS.get(
                relative_key, frozenset()
            )
            allowed_tokens = COMMON_TEST_ALLOWED_JVM_TOKENS.get(
                relative_key, frozenset()
            )
            for category, pattern, label in JVM_API_CHECKS:
                for match in pattern.finditer(code):
                    line_start = code.rfind("\n", 0, match.start()) + 1
                    line_end = code.find("\n", match.start())
                    if line_end < 0:
                        line_end = len(code)
                    line = code[line_start:line_end]
                    if category == "java-import" and line.strip() in allowed_imports:
                        continue
                    if (
                        category == "thread"
                        and category in allowed_tokens
                        and "Thread.currentThread" in line
                    ):
                        continue
                    issues.append(
                        _issue(
                            "commonmain-no-jvm-api",
                            root,
                            path,
                            _line_at(code, match.start()),
                            f"{source_set} source uses JVM-only {label}",
                        )
                    )
    return issues


# ---------------------------------------------------------------------------
# Rule 2: no SQL comments inside CREATE TABLE column lists
# ---------------------------------------------------------------------------


def check_sqldelight_no_inline_table_comments(root: Path) -> list[Issue]:
    issues: list[Issue] = []
    base = root / "ledger-data/src/commonMain/sqldelight"
    if not base.is_dir():
        return issues
    for path in _walk_under(base, SQL_SUFFIXES):
        text = _read_text(path)
        if text is None:
            continue
        masked, comments = scan_sql(text)
        for table_name, open_index in _create_table_blocks(text, masked):
            close_index = _matching_paren(masked, open_index)
            if close_index is None:
                continue
            for start, _end, line in comments:
                if open_index < start < close_index:
                    issues.append(
                        _issue(
                            "sqldelight-no-inline-table-comments",
                            root,
                            path,
                            line,
                            f"CREATE TABLE {table_name} has a SQL comment "
                            "inside its column list",
                        )
                    )
    return issues


# ---------------------------------------------------------------------------
# Rule 3: schema version, restore sets, and formal documents agree
# ---------------------------------------------------------------------------


def _read_restore_versions(path: Path) -> tuple[str, int, set[int]] | None:
    text = _read_text(path)
    if text is None:
        return None
    code = strip_kotlin(text)
    match = _RESTORE_VERSIONS.search(code)
    if match is None:
        return None
    versions = {int(token) for token in re.findall(r"\d+", match.group(1))}
    return code, _line_at(code, match.start()), versions


def _locate_single(root: Path, pattern: str, fallback: str) -> Path:
    matches = sorted(root.glob(pattern))
    if matches:
        return matches[0]
    return root / fallback


def check_schema_version_sync(root: Path) -> list[Issue]:
    issues: list[Issue] = []
    base = root / "ledger-data/src/commonMain/sqldelight"
    migrations: list[tuple[int, Path]] = []
    if base.is_dir():
        for path in sorted(base.rglob("*.sqm")):
            match = re.fullmatch(r"(\d+)\.sqm", path.name)
            if match:
                migrations.append((int(match.group(1)), path))

    if not migrations:
        issues.append(
            _issue(
                "schema-version-sync",
                root,
                base,
                1,
                "no numbered SQLDelight migration files found",
            )
        )
        return issues

    numbers = [number for number, _path in migrations]
    counts = Counter(numbers)
    first_path = migrations[0][1]
    for number in sorted(counts):
        if counts[number] > 1:
            duplicates = ", ".join(
                _relative(root, path) for value, path in migrations if value == number
            )
            issues.append(
                _issue(
                    "schema-version-sync",
                    root,
                    first_path,
                    1,
                    f"migration number {number} appears more than once: {duplicates}",
                )
            )
    highest = max(numbers)
    for number in range(1, highest + 1):
        if number not in counts:
            issues.append(
                _issue(
                    "schema-version-sync",
                    root,
                    first_path,
                    1,
                    f"migration chain is missing {number}.sqm",
                )
            )
    for number, path in migrations:
        if number < 1:
            issues.append(
                _issue(
                    "schema-version-sync",
                    root,
                    path,
                    1,
                    f"migration number {number} is outside the 1-based chain",
                )
            )

    current = highest + 1

    app_path = _locate_single(root, "android-app/src/**/App.kt", "android-app/src")
    desktop_path = _locate_single(
        root, "desktop-app/src/**/Main.kt", "desktop-app/src"
    )
    app = _read_restore_versions(app_path)
    desktop = _read_restore_versions(desktop_path)

    if app is None:
        issues.append(
            _issue(
                "schema-version-sync",
                root,
                app_path,
                1,
                "missing RESTORE_SUPPORTED_SOURCE_VERSIONS declaration",
            )
        )
    if desktop is None:
        issues.append(
            _issue(
                "schema-version-sync",
                root,
                desktop_path,
                1,
                "missing RESTORE_SUPPORTED_SOURCE_VERSIONS declaration",
            )
        )
    if app is not None and desktop is not None:
        _app_code, app_line, app_versions = app
        _desktop_code, desktop_line, desktop_versions = desktop
        if app_versions != desktop_versions:
            issues.append(
                _issue(
                    "schema-version-sync",
                    root,
                    app_path,
                    app_line,
                    "RESTORE_SUPPORTED_SOURCE_VERSIONS differs between "
                    f"android-app {sorted(app_versions)} and "
                    f"desktop-app {sorted(desktop_versions)}",
                )
            )
        for path, line, versions, label in (
            (app_path, app_line, app_versions, "android-app"),
            (desktop_path, desktop_line, desktop_versions, "desktop-app"),
        ):
            if (current - 1) not in versions:
                issues.append(
                    _issue(
                        "schema-version-sync",
                        root,
                        path,
                        line,
                        f"{label} RESTORE_SUPPORTED_SOURCE_VERSIONS must include "
                        f"the previous schema version v{current - 1}",
                    )
                )
            invalid = sorted(value for value in versions if value >= current)
            if invalid:
                issues.append(
                    _issue(
                        "schema-version-sync",
                        root,
                        path,
                        line,
                        f"{label} RESTORE_SUPPORTED_SOURCE_VERSIONS contains "
                        f"{invalid}, which is not older than current schema "
                        f"v{current}",
                    )
                )

    for document in FORMAL_SCHEMA_DOCUMENTS:
        path = root / document
        text = _read_text(path)
        if text is None:
            continue
        historical_lines = {
            number
            for number, line in enumerate(text.splitlines(), start=1)
            if _HISTORICAL_PR_RECORD.search(line)
        }
        for match in _SCHEMA_VERSION.finditer(text):
            if _line_at(text, match.start()) in historical_lines:
                continue
            value = int(match.group(1))
            if value != current:
                issues.append(
                    _issue(
                        "schema-version-sync",
                        root,
                        path,
                        _line_at(text, match.start()),
                        f"document claims schema v{value}, current schema is "
                        f"v{current}",
                    )
                )
        for match in _SCHEMA_RANGE.finditer(text):
            if _line_at(text, match.start()) in historical_lines:
                continue
            value = int(match.group(1))
            if value != current - 1:
                issues.append(
                    _issue(
                        "schema-version-sync",
                        root,
                        path,
                        _line_at(text, match.start()),
                        f"document claims migrations end at {value}.sqm, the "
                        f"chain ends at {current - 1}.sqm",
                    )
                )
    return issues


# ---------------------------------------------------------------------------
# Rule 4: no binary floating point in the accounting core
# ---------------------------------------------------------------------------


def check_no_binary_float_in_accounting_core(root: Path) -> list[Issue]:
    issues: list[Issue] = []
    for path, _relative_path in _iter_module_sources(
        root, ACCOUNTING_MODULES, "commonMain"
    ):
        text = _read_text(path)
        if text is None:
            continue
        code = strip_kotlin(text)
        for pattern, label in BINARY_FLOAT_CHECKS:
            for match in pattern.finditer(code):
                issues.append(
                    _issue(
                        "no-binary-float-in-accounting-core",
                        root,
                        path,
                        _line_at(code, match.start()),
                        f"accounting core uses {label}",
                    )
                )
    return issues


# ---------------------------------------------------------------------------
# Rule 5: module dependency direction and production imports
# ---------------------------------------------------------------------------


def check_module_dependency_direction(root: Path) -> list[Issue]:
    issues: list[Issue] = []
    for module in DEPENDENCY_MODULES:
        path = root / module / "build.gradle.kts"
        text = _read_text(path)
        if text is None:
            continue
        kept = strip_kotlin(text, keep_strings=True)
        for match in _PROJECT_DEPENDENCY.finditer(kept):
            line_start = kept.rfind("\n", 0, match.start()) + 1
            prefix = kept[line_start : match.start()]
            if re.search(
                r"(?:^|[^A-Za-z0-9_])"
                r"(?:test|androidTest|jvmTest|commonTest|androidHostTest)"
                r"\w*[ \t]*\([ \t]*$",
                prefix,
            ):
                continue
            dependency = match.group(1).strip().lstrip(":")
            if dependency not in ALLOWED_PROJECT_DEPENDENCIES[module]:
                issues.append(
                    _issue(
                        "module-dependency-direction",
                        root,
                        path,
                        _line_at(kept, match.start()),
                        f"{module} declares project dependency :{dependency}, "
                        "which is outside the allowed dependency direction",
                    )
                )

    for module, forbidden in FORBIDDEN_PRODUCTION_IMPORTS.items():
        for path, _relative_path in _iter_production_sources(root, module):
            text = _read_text(path)
            if text is None:
                continue
            code = strip_kotlin(text)
            for match in _IMPORT.finditer(code):
                imported = match.group(1)
                if any(imported.startswith(prefix) for prefix in forbidden):
                    issues.append(
                        _issue(
                            "module-dependency-direction",
                            root,
                            path,
                            _line_at(code, match.start()),
                            f"{module} production source imports {imported}, "
                            "which crosses the dependency boundary",
                        )
                    )
    return issues


# ---------------------------------------------------------------------------
# Rule 6: no repository-external or machine-specific paths in tracked files
# ---------------------------------------------------------------------------


def _tracked_files(root: Path):
    try:
        completed = subprocess.run(
            ["git", "ls-files", "-z"],
            cwd=root,
            capture_output=True,
            check=False,
        )
    except OSError:
        completed = None
    if completed is not None and completed.returncode == 0:
        names = [name for name in completed.stdout.decode("utf-8", "replace").split("\0") if name]
        if names:
            for name in names:
                path = root / name
                if path.suffix in PATH_SCAN_SUFFIXES and path.is_file():
                    yield path, Path(name)
            return
    for path in _walk_files(root, PATH_SCAN_SUFFIXES):
        yield path, path.relative_to(root)


def check_tracked_no_external_or_machine_paths(root: Path) -> list[Issue]:
    issues: list[Issue] = []
    for path, relative in _tracked_files(root):
        text = _read_text(path)
        if text is None:
            continue
        relative_text = relative.as_posix()
        for match in _MACHINE_PATH.finditer(text):
            label = _MACHINE_PATH_LABELS[match.lastgroup]
            if (
                label == "home shorthand path"
                and relative_text.startswith(".github/workflows/")
            ):
                line_start = text.rfind("\n", 0, match.start()) + 1
                line_end = text.find("\n", match.start())
                if line_end < 0:
                    line_end = len(text)
                if _WORKFLOW_CACHE_PREFIX in text[line_start:line_end]:
                    continue
            issues.append(
                _issue(
                    "tracked-no-external-or-machine-paths",
                    root,
                    path,
                    text.count("\n", 0, match.start()) + 1,
                    f"tracked file contains a {label}",
                )
            )
    return issues


# ---------------------------------------------------------------------------
# Rule 7: shard manifests match the statically discovered tests
# ---------------------------------------------------------------------------


def _parse_shard_manifest(
    path: Path, rule_id: str, root: Path
) -> tuple[list[tuple[int, str, int]], list[Issue]]:
    entries: list[tuple[int, str, int]] = []
    issues: list[Issue] = []
    text = _read_text(path)
    if text is None:
        issues.append(_issue(rule_id, root, path, 1, "shard manifest is missing"))
        return entries, issues
    for line_number, raw in enumerate(text.splitlines(), 1):
        stripped = raw.strip()
        if not stripped or stripped.startswith("#"):
            continue
        parts = raw.split("\t")
        if len(parts) != 2:
            issues.append(
                _issue(
                    rule_id,
                    root,
                    path,
                    line_number,
                    "malformed shard manifest line; expected <shard><TAB><name>",
                )
            )
            continue
        try:
            shard = int(parts[0].strip())
        except ValueError:
            issues.append(
                _issue(
                    rule_id,
                    root,
                    path,
                    line_number,
                    f"shard id is not an integer: {parts[0].strip()}",
                )
            )
            continue
        entries.append((shard, parts[1].strip(), line_number))
    return entries, issues


def _extract_top_level_tests(text: str) -> list[tuple[str, int]]:
    code = strip_kotlin(text)
    package_match = re.search(
        r"(?m)^[ \t]*package[ \t]+([A-Za-z0-9_.]+)", code
    )
    package = package_match.group(1) if package_match else ""
    found: list[tuple[str, int]] = []
    for match in _TOP_LEVEL_TEST_CLASS.finditer(code):
        name = match.group(1)
        qualified = f"{package}.{name}" if package else name
        found.append((qualified, _line_at(code, match.start())))
    return found


def _check_ledger_data_manifest(
    root: Path, issues: list[Issue]
) -> None:
    actual: dict[str, tuple[Path, int]] = {}
    for path, _relative_path in _iter_module_sources(
        root, ("ledger-data",), "jvmTest"
    ):
        text = _read_text(path)
        if text is None:
            continue
        for name, line in _extract_top_level_tests(text):
            actual.setdefault(name, (path, line))

    manifest_path = root / "tools/ci/ledger-data-shards.txt"
    entries, manifest_issues = _parse_shard_manifest(
        manifest_path, "shard-manifests-sync", root
    )
    issues.extend(manifest_issues)
    if not manifest_path.is_file():
        return

    names = [name for _shard, name, _line in entries]
    for name, count in Counter(names).items():
        if count > 1:
            duplicate_lines = [
                line for _shard, entry_name, line in entries if entry_name == name
            ]
            issues.append(
                _issue(
                    "shard-manifests-sync",
                    root,
                    manifest_path,
                    duplicate_lines[1],
                    f"{name} is listed more than once "
                    f"(lines {duplicate_lines})",
                )
            )

    listed = {name for _shard, name, _line in entries}
    actual_names = set(actual)
    for name in sorted(actual_names - listed):
        path, line = actual[name]
        issues.append(
            _issue(
                "shard-manifests-sync",
                root,
                path,
                line,
                f"test class {name} is not listed in "
                "tools/ci/ledger-data-shards.txt",
            )
        )
    for name in sorted(listed - actual_names):
        line = next(
            entry_line for _shard, entry_name, entry_line in entries
            if entry_name == name
        )
        issues.append(
            _issue(
                "shard-manifests-sync",
                root,
                manifest_path,
                line,
                f"manifest lists {name} but no top-level *Test class exists",
            )
        )

    used = {shard for shard, _name, _line in entries}
    expected = set(range(1, LEDGER_DATA_SHARD_COUNT + 1))
    for shard in sorted(expected - used):
        issues.append(
            _issue(
                "shard-manifests-sync",
                root,
                manifest_path,
                1,
                f"shard id {shard} has no entries",
            )
        )
    for shard in sorted(used - expected):
        line = next(
            entry_line for entry_shard, _name, entry_line in entries
            if entry_shard == shard
        )
        issues.append(
            _issue(
                "shard-manifests-sync",
                root,
                manifest_path,
                line,
                f"shard id {shard} is outside 1..{LEDGER_DATA_SHARD_COUNT}",
            )
        )


def _check_python_manifest(root: Path, issues: list[Issue]) -> None:
    tests_dir = root / "tests/python"
    actual = {
        f"tests.python.{path.stem}"
        for path in tests_dir.glob("test_*.py")
        if path.is_file()
    }
    manifest_path = root / "tools/ci/python-shards.txt"
    entries, manifest_issues = _parse_shard_manifest(
        manifest_path, "shard-manifests-sync", root
    )
    issues.extend(manifest_issues)
    if not manifest_path.is_file():
        return

    names = [name for _shard, name, _line in entries]
    for name, count in Counter(names).items():
        if count > 1:
            duplicate_lines = [
                line for _shard, entry_name, line in entries if entry_name == name
            ]
            issues.append(
                _issue(
                    "shard-manifests-sync",
                    root,
                    manifest_path,
                    duplicate_lines[1],
                    f"{name} is listed more than once "
                    f"(lines {duplicate_lines})",
                )
            )

    listed = {name for _shard, name, _line in entries}
    for name in sorted(actual - listed):
        issues.append(
            _issue(
                "shard-manifests-sync",
                root,
                tests_dir / f"{name.rsplit('.', 1)[-1]}.py",
                1,
                f"test module {name} is not listed in "
                "tools/ci/python-shards.txt",
            )
        )
    for name in sorted(listed - actual):
        line = next(
            entry_line for _shard, entry_name, entry_line in entries
            if entry_name == name
        )
        issues.append(
            _issue(
                "shard-manifests-sync",
                root,
                manifest_path,
                line,
                f"manifest lists {name} but tests/python has no such module",
            )
        )

    used = {shard for shard, _name, _line in entries}
    expected = set(range(1, PYTHON_SHARD_COUNT + 1))
    for shard in sorted(expected - used):
        issues.append(
            _issue(
                "shard-manifests-sync",
                root,
                manifest_path,
                1,
                f"shard id {shard} has no entries",
            )
        )
    for shard in sorted(used - expected):
        line = next(
            entry_line for entry_shard, _name, entry_line in entries
            if entry_shard == shard
        )
        issues.append(
            _issue(
                "shard-manifests-sync",
                root,
                manifest_path,
                line,
                f"shard id {shard} is outside 1..{PYTHON_SHARD_COUNT}",
            )
        )


def check_shard_manifests_sync(root: Path) -> list[Issue]:
    issues: list[Issue] = []
    _check_ledger_data_manifest(root, issues)
    _check_python_manifest(root, issues)
    return issues


# ---------------------------------------------------------------------------
# Rule 8: every top-level *Test class name is unique repository-wide
# ---------------------------------------------------------------------------


def check_unique_test_class_names(root: Path) -> list[Issue]:
    issues: list[Issue] = []
    seen: dict[str, tuple[str, int]] = {}
    for module_dir in sorted(root.iterdir()):
        if module_dir.name in SKIPPED_DIRECTORIES:
            continue
        src = module_dir / "src"
        if not src.is_dir():
            continue
        for source_set in sorted(src.iterdir()):
            if not source_set.is_dir() or not source_set.name.lower().endswith("test"):
                continue
            for path in _walk_under(source_set, KOTLIN_SUFFIXES):
                relative = path.relative_to(root)
                text = _read_text(path)
                if text is None:
                    continue
                code = strip_kotlin(text)
                for match in _TOP_LEVEL_TEST_CLASS.finditer(code):
                    name = match.group(1)
                    line = _line_at(code, match.start())
                    previous = seen.get(name)
                    if previous is not None:
                        first_path, first_line = previous
                        issues.append(
                            _issue(
                                "unique-test-class-names",
                                root,
                                path,
                                line,
                                f"test class {name} is also declared at "
                                f"{first_path}:{first_line}",
                            )
                        )
                    else:
                        seen[name] = (relative.as_posix(), line)
    return issues


# ---------------------------------------------------------------------------
# Rule 9: production block-body functions stay within their size budget
# ---------------------------------------------------------------------------

PRODUCTION_MODULES = (
    "ledger-domain",
    "ledger-application",
    "ledger-data",
    "app-ui",
    "android-app",
    "desktop-app",
)
PRODUCTION_SOURCE_SETS = frozenset({"commonMain", "main", "jvmMain", "androidMain"})
DEFAULT_MAX_FUNCTION_LINES = 500

# Frozen ratchet: the production functions that already exceed the default
# budget keep a cap at their current size, so a change may shrink or keep them
# but never grow them. Every other production function is held to the default.
LEGACY_FUNCTION_SIZE_LIMITS: dict[tuple[str, str], int] = {
    (
        "app-ui/src/commonMain/kotlin/com/unifiedledger/ui/P503App.kt",
        "P503AppContent",
    ): 9700,
    (
        "ledger-data/src/commonMain/kotlin/com/unifiedledger/data/"
        "SqlDelightImportSpineStore.kt",
        "commitOnce",
    ): 850,
    (
        "app-ui/src/commonMain/kotlin/com/unifiedledger/ui/P503EditScreen.kt",
        "P503EditScreen",
    ): 830,
    (
        "android-app/src/main/kotlin/com/unifiedledger/android/App.kt",
        "buildLedgerGraph",
    ): 700,
    (
        "desktop-app/src/jvmMain/kotlin/com/unifiedledger/desktop/Main.kt",
        "buildLedgerGraph",
    ): 700,
    (
        "ledger-data/src/commonMain/kotlin/com/unifiedledger/data/"
        "SqlDelightImportRouteReplacementStore.kt",
        "commitClaimed",
    ): 530,
}

# Tokens that can only start a new declaration, never continue a return type.
# `suspend` is excluded from the type-side set because a return type can itself
# be a `suspend` function type.
_DECLARATION_STARTERS = frozenset(
    {
        "fun",
        "val",
        "var",
        "class",
        "interface",
        "object",
        "override",
        "private",
        "internal",
        "public",
        "protected",
        "abstract",
        "expect",
        "actual",
        "suspend",
        "inline",
        "operator",
        "infix",
        "tailrec",
        "sealed",
        "data",
        "enum",
        "companion",
        "typealias",
        "init",
        "constructor",
        "const",
        "lateinit",
        "external",
        "annotation",
        "value",
        "open",
    }
)
_TYPE_STARTERS = _DECLARATION_STARTERS - {"suspend"}

_FUNCTION_KEYWORD = re.compile(r"\bfun\b")
_FUNCTION_NAME = re.compile(r"(`[^`\n]+`|[A-Za-z_][A-Za-z0-9_]*)\s*$")
_WORD = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")
_DELIMITER_PATTERNS: dict[tuple[str, str], re.Pattern[str]] = {
    ("{", "}"): re.compile(r"[{}]"),
    ("(", ")"): re.compile(r"[()]"),
}


def _skip_whitespace(code: str, index: int) -> int:
    length = len(code)
    while index < length and code[index].isspace():
        index += 1
    return index


def _word_at(code: str, index: int) -> str:
    match = _WORD.match(code, index)
    return match.group(0) if match else ""


def _matching_delimiter(
    code: str, open_index: int, opener: str, closer: str
) -> int | None:
    pattern = _DELIMITER_PATTERNS.get((opener, closer))
    if pattern is not None:
        depth = 0
        for match in pattern.finditer(code, open_index):
            if match.group(0) == opener:
                depth += 1
            else:
                depth -= 1
                if depth == 0:
                    return match.start()
        return None
    depth = 0
    for index in range(open_index, len(code)):
        character = code[index]
        if character == opener:
            depth += 1
        elif character == closer:
            depth -= 1
            if depth == 0:
                return index
    return None


def _matching_angle(code: str, open_index: int) -> int | None:
    """Return the index of the ``>`` closing a type-parameter list."""
    depth = 0
    for index in range(open_index, len(code)):
        character = code[index]
        if character == "<":
            depth += 1
        elif character == ">":
            if index > 0 and code[index - 1] == "-":
                continue  # an arrow in a function type, not a closing bracket
            depth -= 1
            if depth == 0:
                return index
    return None


def _parameter_open(code: str, index: int) -> int | None:
    """Return the ``(`` that opens the parameter list after the receiver name."""
    angles = 0
    length = len(code)
    while index < length:
        character = code[index]
        if character == "<":
            angles += 1
        elif character == ">":
            if not (index > 0 and code[index - 1] == "-") and angles:
                angles -= 1
        elif character == "(":
            if angles == 0:
                return index
        elif character in "{};" and angles == 0:
            return None
        index += 1
    return None


def _function_name(code: str, start: int, end: int) -> str:
    match = _FUNCTION_NAME.search(code[start:end])
    if match is None:
        return "<anonymous>"
    name = match.group(1)
    if name.startswith("`") and name.endswith("`"):
        return name[1:-1]
    return name


def _skip_type(code: str, index: int) -> int:
    """Advance past a return type or ``where`` clause.

    Stops at the first top-level ``{``, ``=``, ``;``, ``}`` or ``@``, and at a
    newline whose next token can only start a new declaration. Nested
    parentheses, brackets and angle brackets (including ``->``) are tracked so
    a multiline function type never ends the type early.
    """
    length = len(code)
    parens = brackets = angles = 0
    # `suspend` may begin a function type, so it continues a type only when no
    # type token has been seen yet; once the type has started it can only be a
    # new declaration's modifier.
    type_started = False
    while index < length:
        character = code[index]
        if character == "(":
            parens += 1
        elif character == ")":
            if parens:
                parens -= 1
        elif character == "[":
            brackets += 1
        elif character == "]":
            if brackets:
                brackets -= 1
        elif character == "<":
            angles += 1
        elif character == ">":
            if not (index > 0 and code[index - 1] == "-") and angles:
                angles -= 1
        elif parens == 0 and brackets == 0 and angles == 0:
            if character in "{=;}" or character == "@":
                return index
            if character == "\n":
                following = _skip_whitespace(code, index)
                if following >= length:
                    return following
                if code[following] in "{=;}" or code[following] == "@":
                    return following
                following_word = _word_at(code, following)
                if following_word in _TYPE_STARTERS:
                    return following
                if following_word == "suspend" and type_started:
                    return following
        if not character.isspace():
            type_started = True
        index += 1
    return index


def _declaration_body_open(code: str, index: int) -> int | None:
    """Return the body ``{`` of a declaration, or ``None`` when it has none.

    The optional return type and ``where`` clause are skipped; anything other
    than a body opener afterwards (``=``, ``;``, ``}``, the next declaration)
    means the function is bodyless, so it must never swallow a later body.
    """
    index = _skip_whitespace(code, index)
    if index < len(code) and code[index] == ":":
        index = _skip_type(code, index + 1)
        index = _skip_whitespace(code, index)
    if _word_at(code, index) == "where":
        index = _skip_type(code, index + len("where"))
        index = _skip_whitespace(code, index)
    if index < len(code) and code[index] == "{":
        return index
    return None


def _iter_block_functions(code: str):
    """Yield ``(name, start_line, span)`` for each function with a block body."""
    for match in _FUNCTION_KEYWORD.finditer(code):
        start = match.start()
        if start > 0 and code[start - 1] == "`":
            continue  # an escaped identifier such as a backticked `fun`
        if match.end() < len(code) and code[match.end()] == "`":
            continue
        index = _skip_whitespace(code, match.end())
        if _word_at(code, index) == "interface":
            continue  # `fun interface` declares an interface, not a function
        if index < len(code) and code[index] == "<":
            closing = _matching_angle(code, index)
            if closing is None:
                continue
            index = _skip_whitespace(code, closing + 1)
        open_paren = _parameter_open(code, index)
        if open_paren is None:
            continue
        close_paren = _matching_delimiter(code, open_paren, "(", ")")
        if close_paren is None:
            continue
        body_open = _declaration_body_open(code, close_paren + 1)
        if body_open is None:
            continue
        body_close = _matching_delimiter(code, body_open, "{", "}")
        if body_close is None:
            continue
        name = _function_name(code, index, open_paren)
        span = code.count("\n", start, body_close) + 1
        start_line = _line_at(code, start) if span > DEFAULT_MAX_FUNCTION_LINES else 0
        yield name, start_line, span


def check_function_size_budget(root: Path) -> list[Issue]:
    issues: list[Issue] = []
    for module in PRODUCTION_MODULES:
        src = root / module / "src"
        if not src.is_dir():
            continue
        for source_set in sorted(src.iterdir()):
            if not source_set.is_dir() or source_set.name not in PRODUCTION_SOURCE_SETS:
                continue
            for path in _walk_under(source_set, KOTLIN_SUFFIXES):
                text = _read_text(path)
                if text is None or text.count("\n") < DEFAULT_MAX_FUNCTION_LINES:
                    continue
                code = strip_kotlin(text)
                relative = path.relative_to(root).as_posix()
                for name, line, span in _iter_block_functions(code):
                    budget = LEGACY_FUNCTION_SIZE_LIMITS.get(
                        (relative, name), DEFAULT_MAX_FUNCTION_LINES
                    )
                    if span > budget:
                        issues.append(
                            _issue(
                                "function-size-budget",
                                root,
                                path,
                                line,
                                f"function {name} spans {span} lines, over its "
                                f"{budget}-line budget",
                            )
                        )
    return issues


RULE_CHECKERS = {
    "commonmain-no-jvm-api": check_commonmain_no_jvm_api,
    "sqldelight-no-inline-table-comments": check_sqldelight_no_inline_table_comments,
    "schema-version-sync": check_schema_version_sync,
    "no-binary-float-in-accounting-core": check_no_binary_float_in_accounting_core,
    "module-dependency-direction": check_module_dependency_direction,
    "tracked-no-external-or-machine-paths": check_tracked_no_external_or_machine_paths,
    "shard-manifests-sync": check_shard_manifests_sync,
    "unique-test-class-names": check_unique_test_class_names,
    "function-size-budget": check_function_size_budget,
}


def check_repository(root: Path) -> list[Issue]:
    """Run every rule and return issues sorted by path, line, and rule id."""
    root = root.resolve()
    issues: list[Issue] = []
    for rule_id in RULES:
        issues.extend(RULE_CHECKERS[rule_id](root))
    return sorted(issues, key=lambda issue: (issue.path, issue.line, issue.rule_id, issue.message))
