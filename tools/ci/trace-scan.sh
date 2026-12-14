#!/usr/bin/env bash
# CI-side implementation of the harness verify-project.ps1 trace scope.
#
# Synchronization obligation: the harness script `verify-project.ps1` lives
# in an untracked, local-only skill directory (CI cannot read it), so this
# file is the in-repo CI equivalent of its trace scope. The TRACE_PATTERN
# below and every AGENT_PATH_PATTERN segment must stay verbatim identical to
# that script's trace scope ($tracePattern and $agentPathPattern). Changing
# one side requires changing the other in the same change.
#
# Usage:
#   CI:    bash tools/ci/trace-scan.sh
#   Local: the same command from any directory inside the repository; the
#          script always re-roots itself at the repository top so the scans
#          cover the whole tree. Git Bash on Windows behaves identically.
#          The script is invoked through `bash`, so no executable bit or
#          chmod is required.
#   Optional: set TRACE_BASE_SHA to scope the three history scans to
#          `<base>..HEAD` for a pull-request run (D-302, T2). The tracked-file
#          scan always covers the whole tree. An unresolvable base aborts with
#          exit code 2 rather than falling back to the full scan: a privacy gate
#          must go red, never quietly widen or narrow what it covers. `main`
#          runs and manual dispatches leave the variable unset, which keeps the
#          full-history default and is what proves every landed commit was
#          scanned at least once.
#   Optional: tools/ci/trace-exempt-commits.txt lists full 40-char commit SHAs
#          whose MESSAGE hits are exempted from scan 2 only (one `SHA reason`
#          per line, `#` comments allowed). Mechanically it drops those
#          commits' message blocks before the grep: the pattern itself is
#          untouched and non-exempt commits behave exactly as before. The
#          paths/tree scans and the tracked-file scan never consult it, and a
#          missing or empty file is the zero-exemption default (the mechanism
#          is dormant). Use it only for commits that are already merged into a
#          protected branch and cannot be rewritten, never as a pre-approval.
#   Optional: set ALLOWED_TRACE_PATH to a colon- or newline-separated list of
#          exact repository-relative paths to exempt from the path-based
#          scans (default: empty). CI runs with the default empty allowlist.
#          The script always exempts its own file as well: it embeds the
#          pattern literals verbatim and would otherwise match every scan.
#
# Known deviations from the harness trace scope:
#   - This script's own repository-relative path is permanently invisible to
#     the tracked-file, history-path and history-tree scans (self-exemption
#     above). Trace words inside tools/ci/trace-scan.sh itself can therefore
#     only be caught by human PR review.
#   - On scan exit codes {0, 1} the git stderr is discarded; the harness
#     merges stderr into its captured output (2>&1). Nothing is printed on
#     stderr unless a scan fails or a hit is reported.
#
# Scans, mirroring the harness trace scope:
#   1. Tracked files: `git grep` over the current worktree/index content.
#   2. History messages: every commit subject and body across `--all`.
#   3. History paths: every path ever touched, filtered against the agent
#      path pattern (with allowlist exemption).
#   4. History trees: `git grep` over every commit in `--all`, batched 200
#      commits at a time to stay inside the Windows 32K argv limit; Linux CI
#      keeps the same batching for parity. Only the path part of the
#      `SHA:path` output is judged, and the allowlist applies.
#
# Exit codes: 0 = all scans clean; 1 = forbidden trace found (hits are
# printed); 2 = unexpected git failure (exit code outside {0, 1}) or an
# invalid ALLOWED_TRACE_PATH entry.

set -u

# Verbatim from verify-project.ps1 trace scope. Do not edit here alone.
TRACE_PATTERN='Codex|Codex Cloud|Claude|Claude Code|ChatGPT|OpenAI|Copilot|Gemini|Qwen|ZCode|Z\.ai|GLM|DeepSeek|Co-authored-by|Generated-by|Assisted-by'

# Verbatim from verify-project.ps1 trace scope ($agentPathPattern, segments
# joined by '|'). Do not edit here alone.
AGENT_PATH_PATTERN='^(AGENTS?\.md|CLAUDE[^/]*\.md|GEMINI\.md|QWEN\.md)$|^(\.cursorrules|\.cursorignore|\.cursorindexingignore|\.windsurfrules|\.clineignore|\.rooignore|\.roomodes|\.roorules[^/]*|\.augment-guidelines|\.geminiignore|\.aiexclude|\.mcp\.json|opencode\.jsonc?|\.aider[^/]*)$|^(\.worktrees|\.agents|\.agent|\.codex|\.claude|\.gemini|\.qwen|\.copilot|\.cursor|\.windsurf|\.devin|\.cline|\.clinerules|\.roo|\.continue|\.kiro|\.opencode|\.trae|\.qoder|\.augment|\.junie|\.amazonq)/|(^|/)(prompt|transcript|conversation)([-_.][^/]*)?\.(md|txt|jsonl?|ya?ml)$|(^|/)session([-_.](notes?|log|transcript|context|handoff))?\.(md|txt|jsonl?|ya?ml)$|^\.github/(copilot-instructions\.md$|(instructions|prompts|agents|skills)/)|^\.vscode/mcp\.json$|^docs/(SOURCE_REFERENCES\.md|WORK_PLAN\.local\.md|[^/]+\.local\.md)$'

BATCH_SIZE=200

# The exemption manifest for the history-message scan (scan 2 only). Format:
# one `40-hex-sha reason phrase` per line, `#` comment lines allowed. See the
# usage block above for the scope and the dormancy guarantee.
EXEMPT_COMMITS_FILE="tools/ci/trace-exempt-commits.txt"

# Revision selector for the three history scans. `--all` is the full-history
# default; select_history_revision narrows it for a pull-request run.
HISTORY_REV="--all"

fatal() {
    echo "trace-scan: $1" >&2
    exit 2
}

# Normalize a repository-relative path: backslashes to forward slashes, drop
# a leading "./", lowercase (harness compares OrdinalIgnoreCase).
normalize_path() {
    local p="${1//\\//}"
    p="${p#./}"
    printf '%s' "${p,,}"
}

# Parse ALLOWED_TRACE_PATH (colon- or newline-separated) into a normalized,
# lowercased set. Invalid entries abort with exit code 2, mirroring the
# harness validation of exact repository-relative paths.
load_allowlist() {
    ALLOWED_SET=""
    local raw="${ALLOWED_TRACE_PATH:-}"
    [ -n "$raw" ] || return 0
    local entry normalized
    raw="${raw//$'\n'/:}"
    while IFS= read -r entry; do
        [ -n "$entry" ] || continue
        normalized="$(normalize_path "$entry")"
        case "$normalized" in
            ''|/*|*/|..|*/..|../*|*/../*)
                fatal "ALLOWED_TRACE_PATH entry must be an exact repository-relative path: $entry"
                ;;
        esac
        ALLOWED_SET="${ALLOWED_SET:+$ALLOWED_SET:}$normalized"
    done < <(printf '%s\n' "$raw" | tr ':' '\n')
}

is_allowed_path() {
    local needle
    [ -n "$ALLOWED_SET" ] || return 1
    needle="$(normalize_path "$1")"
    case ":$ALLOWED_SET:" in
        *":$needle:"*) return 0 ;;
    esac
    return 1
}

# Exempt this script's own repository-relative path: it must embed
# TRACE_PATTERN and AGENT_PATH_PATTERN verbatim, so its content always
# matches the trace scans. Without the exemption the scan would always fail
# on its own implementation. Three membership cases are distinguished:
#   - The script belongs to another repository (or to no repository at all):
#     the content scans of this repository cannot see it -> normal skip.
#   - It belongs to this repository but git fails to resolve its path:
#     unexpected failure -> exit 2.
#   - It belongs to this repository and resolves: the path joins the
#     allowlist (an untracked-but-present file also resolves here and stays
#     harmless, because untracked files are invisible to git grep).
add_self_exemption() {
    local self_ref="$0" script_top self_rel rc
    case "$self_ref" in
        /*|[a-zA-Z]:*) : ;;
        *) self_ref="$ORIGINAL_PWD/$self_ref" ;;
    esac
    script_top="$(git -C "$(dirname "$self_ref")" rev-parse --show-toplevel 2>/dev/null)"
    if [ -z "$script_top" ] || [ "$script_top" != "$REPO_TOP" ]; then
        return 0
    fi
    self_rel="$(git ls-files --full-name -- "$self_ref")"
    rc=$?
    if [ "$rc" -ne 0 ]; then
        fatal "git ls-files failed while resolving the script path for self-exemption."
    fi
    [ -n "$self_rel" ] || return 0
    ALLOWED_SET="${ALLOWED_SET:+$ALLOWED_SET:}$(normalize_path "$self_rel")"
}

# Load the message-exemption manifest into a newline-joined set of full SHAs.
# A missing or empty file leaves EXEMPT_SHA_SET empty: the mechanism is dormant
# and the message scan behaves exactly as without it. Only well-formed 40-hex
# tokens are collected; any other non-comment content aborts with exit code 2,
# mirroring the ALLOWED_TRACE_PATH validation discipline.
load_message_exemptions() {
    EXEMPT_SHA_SET=""
    [ -f "$EXEMPT_COMMITS_FILE" ] || return 0
    while IFS= read -r line || [ -n "$line" ]; do
        line="${line%%#*}"
        # shellcheck disable=SC2086 # the first token must survive quote stripping
        line="${line#"${line%%[![:space:]]*}"}"
        line="${line%"${line##*[![:space:]]}"}"
        [ -n "$line" ] || continue
        sha="${line%%[[:space:]]*}"
        if ! printf '%s' "$sha" | grep -q -E '^[0-9a-fA-F]{40}$'; then
            fatal "$EXEMPT_COMMITS_FILE entry must start with a full 40-character SHA: $line"
        fi
        EXEMPT_SHA_SET="${EXEMPT_SHA_SET:+$EXEMPT_SHA_SET
}$(printf '%s' "$sha" | tr 'A-F' 'a-f')"
    done < "$EXEMPT_COMMITS_FILE"
}

# Drop the message blocks of exempted commits from `git log --format=
# '%H%x09%s%x09%b'` output. Each block starts at a `40-hex<TAB>` line; the
# grep happens AFTER this filter, so the pattern, the format and every
# non-exempt commit are untouched. One process, two channels: the kept
# blocks are written to the file passed via `-v out=...` (awk keeps one
# `>` redirect per filename open for the whole run, so writes append and
# never re-truncate), while the count of dropped blocks is printed on
# stdout for the caller's command substitution. A failing awk returns
# non-zero so the caller's fatal guard fires.
filter_message_exemptions() {
    awk -v exempt="$EXEMPT_SHA_SET" -v out="$TMP_OUT.filtered" '
        BEGIN { split(exempt, list, "\n"); for (i in list) set[list[i]] = 1; dropped = 0 }
        /^[0-9a-fA-F]{40}\t/ {
            sha = tolower(substr($0, 1, 40))
            in_exempt = (sha in set) ? 1 : 0
            if (in_exempt) dropped++
        }
        !in_exempt { print > out }
        END { print dropped }
    ' "$1" || return 1
}

# Narrow the history scans to the commits of one pull request when
# TRACE_BASE_SHA is set. An unset or empty value keeps the full-history default.
# An unresolvable base is fatal, so a broken scope can never read as clean.
select_history_revision() {
    local base="${TRACE_BASE_SHA:-}"
    HISTORY_REV="--all"
    [ -n "$base" ] || return 0
    if ! git rev-parse --verify --quiet "${base}^{commit}" >/dev/null; then
        fatal "TRACE_BASE_SHA does not resolve to a commit: $base"
    fi
    HISTORY_REV="${base}..HEAD"
    echo "trace-scan: history scans limited to $HISTORY_REV" >&2
}

# Shared runner for a git command whose {0,1} exit codes both mean "the scan
# ran" (0 = matches found, 1 = no matches); anything else is an unexpected
# failure. The git command's stdout is captured in $TMP_OUT.
run_git_scan() {
    # $1: label used in the failure message; the git command follows as "$@".
    local label="$1" rc
    shift
    "$@" > "$TMP_OUT" 2> "$TMP_ERR"
    rc=$?
    if [ "$rc" -ne 0 ] && [ "$rc" -ne 1 ]; then
        cat "$TMP_ERR" >&2
        fatal "$label failed with unexpected exit code $rc."
    fi
}

report_hits() {
    echo "Forbidden Agent trace found: $1" >&2
    cat "$TMP_HITS" >&2
    exit 1
}

scan_tracked_files() {
    run_git_scan "Tracked Agent trace scan" \
        git grep -l -i -I -E "$TRACE_PATTERN" -- .
    : > "$TMP_HITS"
    while IFS= read -r p; do
        [ -n "$p" ] || continue
        if ! is_allowed_path "$p"; then
            printf '%s\n' "$p" >> "$TMP_HITS"
        fi
    done < "$TMP_OUT"
    if [ -s "$TMP_HITS" ]; then
        report_hits "tracked paths"
    fi
}

scan_history_messages() {
    # The allowlist does not apply to commit messages. $HISTORY_REV is
    # intentionally unquoted: it is either `--all` or `<sha>..HEAD`, both of
    # which must reach git as one argument and neither contains whitespace.
    run_git_scan "Git history message scan" \
        git log $HISTORY_REV --format='%H%x09%s%x09%b'
    if [ -n "$EXEMPT_SHA_SET" ]; then
        # Block-level exemption (scan 2 only): drop the exempted commits'
        # message blocks BEFORE the grep. The pattern and the format are
        # untouched; non-exempt commits keep the exact legacy behavior.
        # The awk writes the kept blocks to a side file and reports the
        # dropped count on stdout, so the capture stays a bare number; the
        # filtered file replaces TMP_OUT only after the awk succeeded.
        # Truncate first: awk opens the redirect only on its first print, so an
        # empty range or an all-exempt history would otherwise leave no file
        # for the rename below.
        : > "$TMP_OUT.filtered"
        dropped="$(filter_message_exemptions "$TMP_OUT")" ||
            fatal "Awk failed during the message exemption filter."
        if [ "${dropped:-0}" -gt 0 ]; then
            echo "trace-scan: exempted $dropped historical message hit(s)" >&2
        fi
        mv "$TMP_OUT.filtered" "$TMP_OUT" ||
            fatal "Cannot install the filtered message scan output."
    fi
    grep -i -I -E "$TRACE_PATTERN" "$TMP_OUT" > "$TMP_HITS"
    case $? in
        0) report_hits "Git history messages" ;;
        1) : ;;
        *) fatal "Grep failed during Git history message scan." ;;
    esac
}

scan_history_paths() {
    run_git_scan "Git history path scan" \
        git log $HISTORY_REV --name-only --pretty=format:
    # Drop blank lines, drop allowlisted paths, match the agent path pattern.
    awk 'NF' "$TMP_OUT" > "$TMP_ERR" ||
        fatal "Awk failed during Git history path scan."
    : > "$TMP_HITS"
    while IFS= read -r p; do
        if ! is_allowed_path "$p"; then
            printf '%s\n' "$p" >> "$TMP_HITS"
        fi
    done < "$TMP_ERR"
    grep -i -E "$AGENT_PATH_PATTERN" "$TMP_HITS" > "$TMP_ERR"
    case $? in
        0)
            head -n 10 "$TMP_ERR" > "$TMP_HITS" ||
                fatal "Head failed during Git history path scan."
            report_hits "Agent-specific paths in Git history (first 10 shown)"
            ;;
        1) : ;;
        *) fatal "Grep failed during Git history path scan." ;;
    esac
}

scan_history_trees() {
    local shas rc
    shas="$(git rev-list $HISTORY_REV)"
    rc=$?
    if [ "$rc" -ne 0 ]; then
        fatal "Git commit enumeration failed."
    fi
    : > "$TMP_HITS"
    local batch=() sha
    for sha in $shas; do
        batch+=("$sha")
        if [ "${#batch[@]}" -ge "$BATCH_SIZE" ]; then
            run_git_scan "Historical tree trace scan" \
                git grep -l -i -I -E "$TRACE_PATTERN" "${batch[@]}" -- .
            if [ -s "$TMP_OUT" ]; then
                sed -E 's/^[0-9a-fA-F]{40}://' "$TMP_OUT" >> "$TMP_HITS" ||
                    fatal "Sed failed during historical tree trace scan."
            fi
            batch=()
        fi
    done
    if [ "${#batch[@]}" -gt 0 ]; then
        run_git_scan "Historical tree trace scan" \
            git grep -l -i -I -E "$TRACE_PATTERN" "${batch[@]}" -- .
        if [ -s "$TMP_OUT" ]; then
            sed -E 's/^[0-9a-fA-F]{40}://' "$TMP_OUT" >> "$TMP_HITS" ||
                fatal "Sed failed during historical tree trace scan."
        fi
    fi
    # Deduplicate: one file can appear in many commits; judge paths only.
    sort -u "$TMP_HITS" > "$TMP_OUT" ||
        fatal "Sort failed during historical tree deduplication."
    : > "$TMP_ERR"
    while IFS= read -r p; do
        [ -n "$p" ] || continue
        if ! is_allowed_path "$p"; then
            printf '%s\n' "$p" >> "$TMP_ERR"
        fi
    done < "$TMP_OUT"
    if [ -s "$TMP_ERR" ]; then
        head -n 10 "$TMP_ERR" > "$TMP_HITS" ||
            fatal "Head failed during historical tree deduplication."
        report_hits "historical trees (first 10 unique paths shown)"
    fi
}

main() {
    git rev-parse --is-inside-work-tree >/dev/null 2>&1 ||
        fatal "Not a Git repository; run from the repository root."
    # Mirror the harness Push-Location: scans must cover the whole repository
    # tree regardless of the directory the script was started from.
    ORIGINAL_PWD="$(pwd)"
    REPO_TOP="$(git rev-parse --show-toplevel)" || fatal "Cannot resolve the repository root."
    cd "$REPO_TOP" || fatal "Cannot enter the repository root."
    # Per-process scratch files: concurrent invocations must not interfere.
    TMP_OUT="$(mktemp)" || fatal "mktemp failed."
    TMP_ERR="$(mktemp)" || fatal "mktemp failed."
    TMP_HITS="$(mktemp)" || fatal "mktemp failed."
    trap 'rm -f "$TMP_OUT" "$TMP_OUT.filtered" "$TMP_ERR" "$TMP_HITS"' EXIT
    load_allowlist
    load_message_exemptions
    add_self_exemption
    select_history_revision
    scan_tracked_files
    scan_history_messages
    scan_history_paths
    scan_history_trees
    echo "trace-scan: all scans clean."
    exit 0
}

main "$@"
