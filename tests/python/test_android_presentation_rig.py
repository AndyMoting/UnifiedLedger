"""D-369 E1 presentation rig configuration proofs (no device, no emulator, no Gradle)."""
from __future__ import annotations

import base64
import contextlib
import io
import json
import os
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from unittest import mock

from android_fontscale import sampler as sampler_module
from android_fontscale.sampler import (
    ACCOUNT_FLOW_HEADER,
    APP_PACKAGE,
    BACK,
    BackStep,
    DEFAULT_UI_MODE,
    NOTIFICATION_DIALOG_SETTLE_ROUNDS,
    P8_00_ASSET_TARGET,
    P806_REPORT_TITLE,
    P806_TALKBACK_LEVEL,
    PRESENTATION_CALENDAR_EMPTY_MARKER,
    PRESENTATION_CALENDAR_EMPTY_TITLE,
    PRESENTATION_CALENDAR_EMPTY_VISIBLE_ABSENT,
    PRESENTATION_CATEGORY_DAILY,
    PRESENTATION_CATEGORY_FOOD,
    PRESENTATION_CATEGORY_FOOD_LUNCH,
    PRESENTATION_CATEGORY_TRANSPORT,
    PRESENTATION_CATEGORY_TRANSPORT_BREAKFAST,
    PRESENTATION_CATEGORY_TRAVEL,
    PRESENTATION_CATEGORY_TRAVEL_FLIGHT,
    PRESENTATION_CROSS_DAY_ACCOUNT,
    PRESENTATION_CROSS_DAY_AMOUNT_B,
    PRESENTATION_CROSS_DAY_DATE_A,
    PRESENTATION_CROSS_DAY_DATE_B,
    PRESENTATION_CROSS_DAY_NOTE_B,
    PRESENTATION_CROSS_DAY_QUEUE_COUNT,
    PRESENTATION_CROSS_DAY_ROW_A,
    PRESENTATION_CROSS_DAY_ROW_B,
    PRESENTATION_CROSS_DAY_UTC_ERROR,
    PRESENTATION_EVIDENCE_PLAN,
    PRESENTATION_HOME_COUNT,
    PRESENTATION_MANAGEMENT_ABSENT,
    PRESENTATION_MANAGEMENT_ACCOUNTS,
    PRESENTATION_MANAGEMENT_CATEGORIES,
    PRESENTATION_MANAGEMENT_MARKER,
    PRESENTATION_MANAGEMENT_STEMS,
    PRESENTATION_MANAGEMENT_TITLE,
    PRESENTATION_MULTI_CATEGORY_LEDGER_ID,
    PRESENTATION_MULTI_CATEGORY_NOTE,
    PRESENTATION_MULTI_CATEGORY_PAYMENT_POSTING_ID,
    PRESENTATION_MULTI_CATEGORY_REMAINING,
    PRESENTATION_MULTI_CATEGORY_TRANSACTION_ID,
    PRESENTATION_MULTI_CATEGORY_VERSION_ID,
    PRESENTATION_MULTI_CURRENCY_MARKER,
    PRESENTATION_MULTI_CURRENCY_NOTE,
    PRESENTATION_PROFILE_NAME,
    PRESENTATION_RANKING_MARKER,
    PRESENTATION_RANKING_TEXT,
    PRESENTATION_SCENARIO_STEMS,
    PRESENTATION_SCREENS,
    PRESENTATION_TECHNICAL_COLLAPSED,
    PRESENTATION_TECHNICAL_EXPANDED,
    PRESENTATION_TECHNICAL_EXPAND_LABEL,
    PRESENTATION_TECHNICAL_HEADER,
    PRESENTATION_TECHNICAL_ROW_COUNT,
    PRODUCT_APP_LABEL,
    PROFILES,
    RECONCILIATION_TITLE,
    SCROLL_END_TIMEOUT_S,
    SEEDED_ACCOUNT_NAME,
    SEEDED_QUEUE_MARKER,
    SYSTEM_ANR_ARTIFACT,
    SYSTEM_ANR_CLOSE_ID,
    SYSTEM_ANR_DISMISSAL_BUDGET,
    SYSTEM_ANR_WAIT_ID,
    SYSTEM_ANR_WAIT_EXTENSION_S,
    SYSTEM_STEP_REISSUE_BUDGET,
    Sampler,
    SampleError,
    SystemDialogWaitTimeout,
    ScrollStep,
    Screen,
    SpeechCheck,
    TALKBACK_COMMAND_ATTEMPTS,
    TALKBACK_FOCUS_RETRY_BUDGET,
    TALKBACK_LOST_COMMAND_RETRY_BUDGET,
    TALKBACK_NEVER_ENDED_RETRY_BUDGET,
    TALKBACK_SILENT_RETRY_BUDGET,
    TapStep,
    UI_MODE_READBACK_ATTEMPTS,
    UI_MODE_READBACK_INTERVAL_S,
    UI_MODES,
    dismiss_ime,
    expanded_body_problems,
    gate_evidence_plan_problems,
    gate_profile_problems,
    gate_ui_mode_problems,
    input_text,
    isolate_talkback_window,
    marker_problems,
    profile_by_name,
    screen_problems,
    scroll_until,
    scroll_until_body_end,
    speech_fragments,
    system_anr_dialog_identity,
    system_anr_dialog_names_product,
    talkback_check_verdict,
    talkback_lost_command_retry_reason,
    talkback_never_ended_retry_reason,
    talkback_readiness,
    talkback_silent_retry_reason,
    talkback_window_began,
    talkback_window_never_ended,
    ui_mode_apply_and_readback,
    ui_mode_night_value,
    ui_mode_readback_problem,
    visible_absent_problems,
)

PRESENTATION_STEMS = [
    "presentation-home",
    "presentation-search-results",
    "presentation-ordinary-expense",
    "presentation-detail",
    "presentation-technical-collapsed",
    "presentation-technical-expanded",
    "presentation-multiple-categories",
    "presentation-multi-currency",
    "presentation-asset",
    "presentation-account-flow",
    "presentation-reconciliation",
    "presentation-reconciliation-cross-day",
    "presentation-catalog-management",
    "presentation-catalog-categories-upper",
    "presentation-catalog-categories-middle",
    "presentation-catalog-categories-lower",
    "presentation-analysis",
    "presentation-calendar-empty",
]

# The presentation seed's expense tree as the route renders it (P503CatalogManagementScreen.kt:
# CategoriesSection renders each group row followed by that group's child rows): CatalogProjection.kt
# sorts each level by (parentId, name), so the groups are 交通 < 差旅 < 日用品 < 餐饮 and each group's
# children follow its own row. The second column is the row's height at 1.3, derived in sampler.py's
# block comment from run 46058888914's account rows: one bodyLarge line (80 px, group rows) or one
# bodyMedium line (71 px, leaf rows) plus one measured 127 px TextButton row plus the 4 dp paddings
# (21 px) that both row kinds carry.
CATEGORY_ROWS = (
    ("交通", 228),
    ("交通 / 早餐", 219),
    ("差旅", 228),
    ("差旅 / 机票", 219),
    ("日用品", 228),
    ("日用品 / 咖啡", 219),
    ("日用品 / 零食", 219),
    ("餐饮", 228),
    ("餐饮 / 午餐", 219),
    ("餐饮 / 早餐", 219),
)
# The management route's 1.3 viewport: the top bar's own nodes end at y=275, the dock clips the
# scrolling content at y=2133, and one `scroll_swipe_points` swipe moves the content by
# window_height/3 = 800 px over the dump's 2400 px window.
CATEGORY_VIEWPORT_TOP = 275
CATEGORY_VIEWPORT_BOTTOM = 2133
CATEGORY_SWIPE_STEP = 800


class PresentationProfileTests(unittest.TestCase):
    def test_presentation_profile_is_registered_with_its_own_screens(self):
        profile = PROFILES[PRESENTATION_PROFILE_NAME]
        self.assertEqual(profile.name, PRESENTATION_PROFILE_NAME)
        self.assertTrue(profile.seeded)
        self.assertTrue(profile.talkback)
        self.assertEqual([screen.stem for screen in PRESENTATION_SCREENS], [screen.stem for screen in profile.screens])
        self.assertEqual(PRESENTATION_HOME_COUNT, profile.launch_marker)
        self.assertEqual(PRESENTATION_STEMS, [screen.stem for screen in profile.screens])

    def test_existing_profiles_keep_their_screen_sets(self):
        # Adding the presentation target must not move an existing profile's evidence contract.
        self.assertEqual(
            ["home", "asset", "analysis"], [screen.stem for screen in PROFILES["empty"].screens]
        )
        self.assertEqual(
            ["search-guide", "search-results", "detail", "reconciliation"],
            [screen.stem for screen in PROFILES["seeded"].screens],
        )
        self.assertEqual(
            ["refund-entry", "refund-confirmation"],
            [screen.stem for screen in PROFILES["refund"].screens],
        )
        self.assertEqual("p806", PROFILES["p806"].name)

    def test_android_analysis_expands_more_analysis_and_scrolls_the_report_region_on(self):
        # D-369 B keeps the independent report behind 更多分析 on Android. Both Android report
        # captures must expand that labelled section and then scroll the report header on screen
        # (QR-A4: the report itself is visible, not merely present in the tree).
        expected_lead = (
            TapStep("分析"),
            ScrollStep("更多分析"),
            TapStep("更多分析"),
            ScrollStep(P806_REPORT_TITLE),
        )

        p806_report = next(screen for screen in PROFILES["p806"].screens if screen.stem == "report")
        self.assertEqual(expected_lead, p806_report.steps[:4])
        self.assertEqual(P806_REPORT_TITLE, p806_report.marker)
        self.assertIsInstance(p806_report.steps[4], ScrollStep)

    def test_presentation_analysis_captures_the_single_category_ranking(self):
        # E1 replaces the old report-face capture with the plan's single-category ranking: the
        # analysis page opens and the one 100.0% row is scrolled into view.
        presentation = next(screen for screen in PRESENTATION_SCREENS if screen.stem == "presentation-analysis")
        self.assertEqual((TapStep("分析"), ScrollStep(PRESENTATION_RANKING_TEXT)), presentation.steps)
        self.assertEqual(PRESENTATION_RANKING_MARKER, presentation.marker)
        self.assertEqual((PRESENTATION_RANKING_TEXT,), presentation.required)

    def test_home_rows_are_filmed_in_their_statistics_order_and_taps_pre_scroll(self):
        # The HOME flow is statistics_at DESC: the multi-category row (last month 10:00) sits ABOVE
        # the USD row (09:00). ScrollStep only moves forward, so the screens must be captured in
        # that same order; reversing them leaves the multi-category row above the restored viewport.
        by_stem = {screen.stem: screen for screen in PRESENTATION_SCREENS}
        stems = [screen.stem for screen in PRESENTATION_SCREENS]
        self.assertLess(
            stems.index("presentation-multiple-categories"),
            stems.index("presentation-multi-currency"),
        )
        self.assertEqual(
            (BACK, ScrollStep(PRESENTATION_MULTI_CATEGORY_NOTE)),
            by_stem["presentation-multiple-categories"].steps,
        )
        self.assertEqual(
            (
                ScrollStep(PRESENTATION_MULTI_CURRENCY_NOTE),
                TapStep(PRESENTATION_MULTI_CURRENCY_NOTE, contains=True),
            ),
            by_stem["presentation-multi-currency"].steps,
        )
        # TapStep only reads find_center and never checks reachability: the composed account row and
        # the composed management entry both need a forward ScrollStep before their tap.
        account_steps = by_stem["presentation-account-flow"].steps
        account_tap = account_steps.index(TapStep(SEEDED_ACCOUNT_NAME, contains=True))
        self.assertIn(ScrollStep(SEEDED_ACCOUNT_NAME), account_steps[:account_tap])
        management_steps = by_stem["presentation-catalog-management"].steps
        management_tap = management_steps.index(TapStep(PRESENTATION_MANAGEMENT_TITLE, contains=True))
        self.assertIn(ScrollStep(PRESENTATION_MANAGEMENT_TITLE), management_steps[:management_tap])
        # The route opens at the top of its list, so the accounts frame's speech target is the
        # account row the capture already requires: the TalkBack limb proves the DATA row is
        # announced instead of repeating the screenshot marker. The button ScrollStep is still the
        # last step; it is what puts that row inside the frame.
        self.assertEqual(ScrollStep(PRESENTATION_MANAGEMENT_MARKER), management_steps[-1])
        self.assertEqual(
            (PRESENTATION_MANAGEMENT_ACCOUNTS[0],),
            tuple(check.target for check in by_stem["presentation-catalog-management"].speech),
        )
        # I3: a real TalkBack target must be IN the window, so the two screens whose speech target
        # can sit below the fold scroll to the exact target before the speech pass.
        self.assertEqual(
            (BACK, TapStep("账户"), ScrollStep(P8_00_ASSET_TARGET)),
            by_stem["presentation-asset"].steps,
        )
        self.assertEqual(
            (TapStep(RECONCILIATION_TITLE), ScrollStep(SEEDED_QUEUE_MARKER)),
            by_stem["presentation-reconciliation"].steps,
        )
        # The ACCOUNTS first screen must be filmed from a FRESH top: after the account-flow Back the
        # list restores to the tapped account row, which puts 总借入 above the viewport where a
        # forward-only ScrollStep cannot reach it.
        self.assertLess(stems.index("presentation-asset"), stems.index("presentation-account-flow"))
        # I4: the USD detail's absent proves it left the HOME list, not merely the multi-category row.
        self.assertEqual(
            (PRESENTATION_HOME_COUNT, PRESENTATION_MULTI_CATEGORY_REMAINING),
            by_stem["presentation-multi-currency"].absent,
        )

    def test_the_management_categories_are_split_across_viewports_without_dropping_one(self):
        # D-369 E2d: the management route is one verticalScroll Column, but the device dump carries
        # only the rows inside the scroll viewport (run 46058888914: the 1.3 frame ends at the
        # 支出分类 header, clipped at the dock's top edge y=2133, and holds no 交通 row although the
        # window node still reports [0,0][1080,2400]). The ten rows of CATEGORY_ROWS are ~2226 px at
        # 1.3 against an ~1858 px viewport, so the tree is captured as three frames, each anchored
        # on the row that bounds its own required block.
        by_stem = {screen.stem: screen for screen in PRESENTATION_SCREENS}
        management = by_stem["presentation-catalog-management"]
        upper = by_stem["presentation-catalog-categories-upper"]
        middle = by_stem["presentation-catalog-categories-middle"]
        lower = by_stem["presentation-catalog-categories-lower"]
        # The accounts screen keeps the route guard and names the account rows it photographs.
        self.assertEqual((PRESENTATION_MANAGEMENT_ABSENT,), management.absent)
        self.assertEqual(PRESENTATION_MANAGEMENT_MARKER, management.marker)
        self.assertEqual(PRESENTATION_MANAGEMENT_ACCOUNTS, management.required)
        # All four seeded group names stay required, each on exactly one of the three captures.
        required = upper.required + middle.required + lower.required
        for name in PRESENTATION_MANAGEMENT_CATEGORIES:
            self.assertEqual(1, required.count(name), name)
        self.assertEqual(
            (PRESENTATION_CATEGORY_TRANSPORT, PRESENTATION_CATEGORY_TRAVEL, PRESENTATION_CATEGORY_TRAVEL_FLIGHT),
            upper.required,
        )
        # 日用品 is the middle frame's OWN anchor: the stop condition puts it inside the viewport by
        # construction, so the frame needs no group row above it. Its other entry is the leaf row
        # directly under 交通 — the row the old 交通-to-anchor arithmetic left out — so the frame
        # proves a leaf path and a group row, not one group name alone.
        self.assertEqual(
            (PRESENTATION_CATEGORY_TRANSPORT_BREAKFAST, PRESENTATION_CATEGORY_DAILY),
            middle.required,
        )
        self.assertEqual(
            (PRESENTATION_CATEGORY_FOOD, PRESENTATION_CATEGORY_FOOD_LUNCH),
            lower.required,
        )
        # Each frame scrolls forward to its own anchor (the leaf row one step BELOW its group block,
        # or the group row itself) and uses that same string as its marker: the forward-only swipe
        # stops at first appearance, so the block above the anchor is what stays in the window.
        self.assertEqual((ScrollStep(PRESENTATION_CATEGORY_TRAVEL_FLIGHT),), upper.steps)
        self.assertEqual(PRESENTATION_CATEGORY_TRAVEL_FLIGHT, upper.marker)
        self.assertEqual((ScrollStep(PRESENTATION_CATEGORY_DAILY),), middle.steps)
        self.assertEqual(PRESENTATION_CATEGORY_DAILY, middle.marker)
        self.assertEqual((ScrollStep(PRESENTATION_CATEGORY_FOOD_LUNCH),), lower.steps)
        self.assertEqual(PRESENTATION_CATEGORY_FOOD_LUNCH, lower.marker)
        # Each frame speaks its own group name; the leaf paths stay out of speech because TalkBack's
        # reading of `/` is unverified.
        self.assertEqual((PRESENTATION_CATEGORY_TRAVEL,), tuple(check.target for check in upper.speech))
        self.assertEqual((PRESENTATION_CATEGORY_DAILY,), tuple(check.target for check in middle.speech))
        self.assertEqual((PRESENTATION_CATEGORY_FOOD,), tuple(check.target for check in lower.speech))
        # They sit straight after the accounts screen, in the rendered (name-sorted) order, so every
        # swipe moves forward and no capture ever needs to scroll back up.
        stems = [screen.stem for screen in PRESENTATION_SCREENS]
        self.assertEqual(
            [
                stems.index("presentation-catalog-management") + 1,
                stems.index("presentation-catalog-categories-upper") + 1,
                stems.index("presentation-catalog-categories-middle") + 1,
            ],
            [
                stems.index("presentation-catalog-categories-upper"),
                stems.index("presentation-catalog-categories-middle"),
                stems.index("presentation-catalog-categories-lower"),
            ],
        )
        # Dropping any capture un-covers at least one group name: the split is load bearing.
        for dropped in (
            "presentation-catalog-categories-upper",
            "presentation-catalog-categories-middle",
            "presentation-catalog-categories-lower",
        ):
            remaining = [name for screen in PRESENTATION_SCREENS if screen.stem != dropped for name in screen.required]
            self.assertTrue(
                [name for name in PRESENTATION_MANAGEMENT_CATEGORIES if name not in remaining],
                dropped,
            )
        # The gate requires the whole management set, so dropping any one of the four stems is red.
        self.assertEqual([], gate_evidence_plan_problems(PRESENTATION_PROFILE_NAME))
        for dropped in PRESENTATION_MANAGEMENT_STEMS:
            remaining = tuple(screen for screen in PRESENTATION_SCREENS if screen.stem != dropped)
            self.assertTrue(
                gate_evidence_plan_problems(PRESENTATION_PROFILE_NAME, screens=remaining),
                dropped,
            )

    def _assert_category_frame_margin(self, screen: Screen) -> None:
        """F-03's one-row-of-slack rule for one category frame (the positive control below reuses it)."""
        heights = {name: height for name, height in CATEGORY_ROWS}
        rows = [name for name, _ in CATEGORY_ROWS]
        band = (CATEGORY_VIEWPORT_BOTTOM - CATEGORY_SWIPE_STEP) - CATEGORY_VIEWPORT_TOP
        # Each frame's required block is listed in rendered order and ends on its own anchor.
        self.assertEqual(screen.marker, screen.required[-1], screen.stem)
        self.assertEqual(
            [],
            [name for name in screen.required if name not in heights],
            f"{screen.stem}: a required row outside CATEGORY_ROWS cannot be margin-proven; add it",
        )
        indexes = [rows.index(name) for name in screen.required]
        self.assertEqual(sorted(indexes), indexes, screen.stem)
        top, anchor = indexes[0], indexes[-1]
        self.assertGreater(anchor, top, f"{screen.stem} must require at least one row above its anchor")
        # Consecutive row text tops differ by the upper row's height, so the distance from the
        # topmost required row to the anchor is the sum of the heights it spans.
        distance = sum(heights[rows[index]] for index in range(top, anchor))
        self.assertLess(
            distance,
            band,
            f"{screen.stem}: {rows[top]} sits {distance} px above {screen.marker}, outside the {band} px band",
        )
        self.assertLess(
            distance,
            band - 219,
            f"{screen.stem}: {rows[top]} leaves under one leaf row of slack above {screen.marker}",
        )

    def test_every_category_frame_keeps_a_row_of_slack_above_its_anchor(self):
        # F-03: a forward swipe can leave its target a whole swipe above the dock edge, so a required
        # row is proven only while its distance above the frame's own anchor leaves at least one leaf
        # row of slack inside the viewport: the worst stop puts the anchor at
        # CATEGORY_VIEWPORT_BOTTOM - CATEGORY_SWIPE_STEP = 1333, and the row above it must stay below
        # CATEGORY_VIEWPORT_TOP = 275 with one 219 px leaf row to spare. 1.3 is the binding scale —
        # its rows are taller and its dock sits 9 px higher — so the model is stated there; at 1.0
        # the same blocks keep more room.
        by_stem = {screen.stem: screen for screen in PRESENTATION_SCREENS}
        for stem in (
            "presentation-catalog-categories-upper",
            "presentation-catalog-categories-middle",
            "presentation-catalog-categories-lower",
        ):
            self._assert_category_frame_margin(by_stem[stem])
        # Positive control: the old two-frame split put 日用品 on the same capture as the 餐饮 / 午餐
        # anchor, four rendered rows (894 px) above it, leaving 164 px of slack — under the one-leaf
        # row this rule demands. The control shows the rule rejects that arrangement rather than
        # describing it.
        old_lower = Screen(
            "presentation-catalog-categories-lower",
            (ScrollStep(PRESENTATION_CATEGORY_FOOD_LUNCH),),
            PRESENTATION_CATEGORY_FOOD_LUNCH,
            required=(
                PRESENTATION_CATEGORY_DAILY,
                PRESENTATION_CATEGORY_FOOD,
                PRESENTATION_CATEGORY_FOOD_LUNCH,
            ),
        )
        with self.assertRaises(AssertionError):
            self._assert_category_frame_margin(old_lower)

    def test_a_screen_after_a_detail_capture_starts_with_back(self):
        # The detail surface is a sibling of the tab shell (P503App.kt:5804 against the shell's
        # :5508), so the dock a later screen taps does not exist there and that screen's first
        # TapStep would abort the remaining captures. Every capture whose marker is the detail's
        # Success-only 备注 row ends on that surface, so the capture after one must press Back onto
        # the retained HOME overview first.
        detail_stems = {
            "presentation-ordinary-expense",
            "presentation-detail",
            "presentation-multi-currency",
        }
        # Pinning the set keeps the rule below from going vacuous when a marker changes.
        self.assertEqual(
            detail_stems,
            {screen.stem for screen in PRESENTATION_SCREENS if screen.marker.startswith("备注：")},
        )
        stems = [screen.stem for screen in PRESENTATION_SCREENS]
        for stem in sorted(detail_stems):
            index = stems.index(stem)
            self.assertLess(index + 1, len(stems), f"{stem} ends the table, so nothing follows it")
            follower = PRESENTATION_SCREENS[index + 1]
            self.assertTrue(follower.steps, follower.stem)
            self.assertIsInstance(follower.steps[0], BackStep, follower.stem)

    def test_non_android_profiles_keep_the_default_analysis_steps(self):
        # The presentation/profile path must not leak the extra toggle into a screen set that never
        # had the Android subtraction (the LEGACY analysis page keeps the report inline).
        empty_analysis = next(screen for screen in PROFILES["empty"].screens if screen.stem == "analysis")
        self.assertEqual((TapStep("分析"),), empty_analysis.steps)
        self.assertNotIn(TapStep("更多分析"), list(empty_analysis.steps))

    def test_the_eight_plan_scenarios_are_named_in_one_configuration(self):
        self.assertEqual(
            (
                "ordinary-expense",
                "multiple-categories",
                "transfer",
                "multi-currency",
                "empty-day",
                "single-category-ranking",
                "cross-day-reconciliation",
                "technical-details",
            ),
            PRESENTATION_EVIDENCE_PLAN,
        )

    def test_every_plan_scenario_resolves_to_a_captured_screen(self):
        # E2's eight-scenario contract: every plan scenario resolves to at least one screen of THIS
        # profile, every mapped stem is captured, no stem stands for two scenarios, and the mapping
        # names the plan in its own order. There is no deferred list any more, so this assertion is
        # the one place the "all eight are captured" claim lives.
        captured = {screen.stem for screen in PRESENTATION_SCREENS}
        mapped: list[str] = []
        for name, stems in PRESENTATION_SCENARIO_STEMS:
            self.assertTrue(stems, name)
            self.assertTrue(set(stems) <= captured, name)
            mapped.extend(stems)
        self.assertEqual(len(mapped), len(set(mapped)))
        self.assertEqual(list(PRESENTATION_EVIDENCE_PLAN), [name for name, _ in PRESENTATION_SCENARIO_STEMS])
        self.assertEqual([], gate_evidence_plan_problems(PRESENTATION_PROFILE_NAME))
        self.assertEqual([], gate_evidence_plan_problems("seeded"))
        # The anti-regression core: dropping the screen(s) of ANY one scenario turns the gate red, so
        # a later edit cannot quietly shrink the evidence set back to six or seven scenarios.
        for name, stems in PRESENTATION_SCENARIO_STEMS:
            remaining = tuple(screen for screen in PRESENTATION_SCREENS if screen.stem not in stems)
            self.assertTrue(
                gate_evidence_plan_problems(PRESENTATION_PROFILE_NAME, screens=remaining),
                name,
            )
        self.assertIn(PRESENTATION_MANAGEMENT_MARKER, {screen.marker for screen in PRESENTATION_SCREENS})
        self.assertIn("presentation-catalog-management", captured)

    def test_evidence_plan_gate_rejects_a_broken_mapping(self):
        screens = (
            Screen("presentation-home", (), PRESENTATION_HOME_COUNT),
            # The technical stem is captured by a synthetic table entry so the `complete` case below
            # can isolate the management-screen problem; the gate reads stems, never captures.
            Screen("presentation-technical-collapsed", (), "x"),
        )
        plan = ("ordinary-expense", "technical-details")

        def problems(scenario_stems):
            return gate_evidence_plan_problems(
                PRESENTATION_PROFILE_NAME,
                screens=screens,
                evidence_plan=plan,
                scenario_stems=scenario_stems,
            )

        complete = (
            ("ordinary-expense", ("presentation-home",)),
            ("technical-details", ("presentation-technical-collapsed",)),
        )
        # The management screen is missing from the synthetic table, which is a problem by itself:
        # the whole D7 management set (accounts + all three category viewports) is required.
        self.assertEqual(
            [f"the D7 management screen stem {stem} is absent" for stem in PRESENTATION_MANAGEMENT_STEMS],
            problems(complete),
        )
        # Dropping ONE of the split category frames is red by itself: the three together are what
        # keeps all four seeded group names required.
        one_gone = screens + tuple(
            Screen(stem, (), "x")
            for stem in PRESENTATION_MANAGEMENT_STEMS
            if stem != "presentation-catalog-categories-lower"
        )
        self.assertEqual(
            ["the D7 management screen stem presentation-catalog-categories-lower is absent"],
            gate_evidence_plan_problems(
                PRESENTATION_PROFILE_NAME,
                screens=one_gone,
                evidence_plan=plan,
                scenario_stems=complete,
            ),
        )
        # A mapped stem the profile does not capture is red. This is the branch that replaced the E1
        # deferred list: a scenario can no longer be excused by declaring it deferred.
        uncaptured = (
            ("ordinary-expense", ("presentation-ordinary-expense",)),
            ("technical-details", ("presentation-technical-collapsed",)),
        )
        self.assertTrue(any("does not capture" in problem for problem in problems(uncaptured)))
        # One captured stem standing for two scenarios is red.
        shared = (
            ("ordinary-expense", ("presentation-home",)),
            ("technical-details", ("presentation-technical-collapsed", "presentation-home")),
        )
        self.assertTrue(any("is mapped to both" in problem for problem in problems(shared)))
        # A scenario the plan names but the mapping omits is red.
        incomplete = (("ordinary-expense", ("presentation-home",)),)
        self.assertTrue(any("PRESENTATION_EVIDENCE_PLAN names" in problem for problem in problems(incomplete)))
        # An empty scenario is red.
        empty = (
            ("ordinary-expense", ()),
            ("technical-details", ("presentation-technical-collapsed",)),
        )
        self.assertTrue(any("maps no screen" in problem for problem in problems(empty)))

    def test_ui_modes_map_to_the_platform_night_value(self):
        self.assertEqual(("light", "dark"), UI_MODES)
        self.assertEqual("light", DEFAULT_UI_MODE)
        self.assertEqual("no", ui_mode_night_value("light"))
        self.assertEqual("yes", ui_mode_night_value("dark"))
        with self.assertRaises(SampleError):
            ui_mode_night_value("sepia")

    def test_ui_mode_readback_requires_the_exact_independent_line(self):
        self.assertIsNone(ui_mode_readback_problem("Night mode: no\n", "light"))
        self.assertIsNone(ui_mode_readback_problem("Night mode: yes\n", "dark"))
        # Unknown commands, a stale other mode, a duplicated line and a prefixed line all fail.
        for raw in (
            "Unknown command: uimode",
            "",
            "Night mode: yes\n",
            "night mode: no\n",
            "Night mode: no\nNight mode: no\n",
            "Night mode: no (cached)",
        ):
            self.assertIsNotNone(ui_mode_readback_problem(raw, "light"), raw)
        self.assertIsNotNone(ui_mode_readback_problem("Night mode: yes", "light"))

    def test_gate_ui_mode_must_match_the_host_record(self):
        self.assertEqual([], gate_ui_mode_problems({"ui_mode": "light"}, "light"))
        self.assertTrue(gate_ui_mode_problems({}, "light"))
        self.assertTrue(gate_ui_mode_problems({"ui_mode": "dark"}, "light"))


# The failure run 46088630336 (`light-1.0`, the first combination, exit 1 after 6.3 s) printed,
# verbatim below its `run: ` prefix. It is the ui_mode readback check, not a TalkBack verdict, and it
# is the whole reason the readback is retried; the console line is the only artifact that run left
# (it produced no evidence directory).
_SWEEP5_UI_MODE_FAILURE = (
    "ui_mode 'light' did not take effect: `cmd uimode night` did not report exactly one "
    "'Night mode: no' line"
)


class UiModeReadbackRetry(unittest.TestCase):
    """D-369 E2g: a boot-time unsettled `cmd uimode night` readback earns a bounded retry.

    The first combination of run 46088630336 began 6.3 s after the AVD booted and died inside this
    check, before any screen. A readback that reports no unique `Night mode: no` line there is a
    system service still starting, so the write and its readback are re-attempted; the bound and
    the final message stay exactly as the single attempt had them.
    """

    def test_a_boot_transient_readback_is_retried_until_it_is_unique(self):
        answers = iter(["", "Night mode: no\n"])
        applied: list[int] = []
        slept: list[float] = []
        mode = ui_mode_apply_and_readback(
            lambda: applied.append(1),
            lambda: next(answers),
            "light",
            sleep=slept.append,
        )
        self.assertEqual("light", mode)
        # The write is re-issued with the second attempt: a booting service can lose it too.
        self.assertEqual(2, len(applied))
        self.assertEqual([UI_MODE_READBACK_INTERVAL_S], slept)

    def test_a_multi_line_readback_is_also_a_retried_transient(self):
        answers = iter(["Night mode: no (cached)\n", "Night mode: no\n"])
        self.assertEqual(
            "light",
            ui_mode_apply_and_readback(
                lambda: None, lambda: next(answers), "light", sleep=lambda _seconds: None
            ),
        )

    def test_three_bad_readbacks_fail_with_the_unchanged_message(self):
        raws = ["", "Unknown command: uimode", "Night mode: yes\n"]
        answers = iter(raws)
        applied: list[int] = []
        slept: list[float] = []
        with self.assertRaises(SampleError) as caught:
            ui_mode_apply_and_readback(
                lambda: applied.append(1), lambda: next(answers), "light", sleep=slept.append
            )
        message = str(caught.exception)
        self.assertEqual(
            f"ui_mode 'light' did not take effect: {ui_mode_readback_problem(raws[-1], 'light')}",
            message,
        )
        # The run's own opening line is what a red still reports.
        self.assertTrue(message.startswith(_SWEEP5_UI_MODE_FAILURE), message)
        self.assertEqual(UI_MODE_READBACK_ATTEMPTS, len(applied))
        self.assertEqual([UI_MODE_READBACK_INTERVAL_S] * (UI_MODE_READBACK_ATTEMPTS - 1), slept)

    def test_a_unique_first_readback_needs_no_second_attempt(self):
        applied: list[int] = []
        self.assertEqual(
            "dark",
            ui_mode_apply_and_readback(
                lambda: applied.append(1),
                lambda: "Night mode: yes\n",
                "dark",
                sleep=lambda _seconds: self.fail("a passing readback must not sleep"),
            ),
        )
        self.assertEqual(1, len(applied))

    def test_gate_accepts_a_presentation_host_and_rejects_a_swapped_profile(self):
        expected = [screen.stem for screen in PRESENTATION_SCREENS]
        host = {"profile": PRESENTATION_PROFILE_NAME, "screens": expected}
        self.assertEqual([], gate_profile_problems(host, PRESENTATION_PROFILE_NAME))

        swapped = {"profile": "seeded", "screens": expected}
        self.assertTrue(gate_profile_problems(swapped, PRESENTATION_PROFILE_NAME))

    def test_every_presentation_screen_carries_a_real_talkback_target(self):
        # Plan section 2.2 requires each screen to declare marker, absent, required and speech. E2
        # captures all eight scenarios, so every screen — including the cross-day queue and both
        # technical states — carries all four, and every speech target names its required literal.
        for screen in PRESENTATION_SCREENS:
            self.assertTrue(screen.marker, screen.stem)
            self.assertTrue(screen.absent, screen.stem)
            self.assertTrue(screen.required, screen.stem)
            self.assertTrue(screen.speech, screen.stem)
            for check in screen.speech:
                self.assertTrue(check.target, screen.stem)
                self.assertTrue(check.required, screen.stem)
        self.assertEqual(
            ["presentation-calendar-empty"],
            [screen.stem for screen in PRESENTATION_SCREENS if screen.visible_absent],
        )

    def test_every_presentation_screen_marker_is_a_product_literal(self):
        # The four home-row screens plus the tab screens are the evidence; each marker is the
        # production copy named in sampler.py's constant block, never a seed-derived number except
        # where the screen's own copy carries it.
        by_stem = {screen.stem: screen for screen in PRESENTATION_SCREENS}
        self.assertEqual(PRESENTATION_MANAGEMENT_MARKER, by_stem["presentation-catalog-management"].marker)
        self.assertEqual((PRESENTATION_MANAGEMENT_ABSENT,), by_stem["presentation-catalog-management"].absent)
        self.assertEqual(PRESENTATION_MULTI_CATEGORY_REMAINING, by_stem["presentation-multiple-categories"].marker)
        self.assertEqual(PRESENTATION_MULTI_CURRENCY_MARKER, by_stem["presentation-multi-currency"].marker)
        self.assertEqual(P8_00_ASSET_TARGET, by_stem["presentation-asset"].marker)
        self.assertEqual(PRESENTATION_CALENDAR_EMPTY_MARKER, by_stem["presentation-calendar-empty"].marker)
        self.assertEqual(
            PRESENTATION_CALENDAR_EMPTY_VISIBLE_ABSENT,
            by_stem["presentation-calendar-empty"].visible_absent,
        )

    def test_cross_day_rows_print_the_shanghai_day_and_veto_the_utc_day(self):
        # The two 2020 transfers share ONE UTC day (01-15) and straddle the Shanghai midnight, so
        # the queue must print 01-15 for A and 01-16 for B. Both full row lines are pinned from the
        # production formatter (reconciliationQueueRowText over the seed's fixed instants), and the
        # negative marker is B's line under the OLD UTC bucket — 01-15 with B's own note — so a
        # regression to the stored-date rendering reds the capture instead of passing it.
        cross_day = next(screen for screen in PRESENTATION_SCREENS if screen.stem == "presentation-reconciliation-cross-day")
        self.assertEqual(PRESENTATION_CROSS_DAY_ROW_B, cross_day.marker)
        self.assertEqual(
            (PRESENTATION_CROSS_DAY_QUEUE_COUNT, PRESENTATION_CROSS_DAY_ROW_A),
            cross_day.required,
        )
        self.assertEqual((PRESENTATION_CROSS_DAY_UTC_ERROR, ACCOUNT_FLOW_HEADER), cross_day.absent)
        # The two rows are the SAME note shape under DIFFERENT natural days, and the veto names B's
        # note under A's day — the precise shape the old UTC bucket produced.
        self.assertNotEqual(PRESENTATION_CROSS_DAY_DATE_A, PRESENTATION_CROSS_DAY_DATE_B)
        self.assertTrue(PRESENTATION_CROSS_DAY_ROW_A.startswith(f"{PRESENTATION_CROSS_DAY_DATE_A} · "))
        self.assertTrue(PRESENTATION_CROSS_DAY_ROW_B.startswith(f"{PRESENTATION_CROSS_DAY_DATE_B} · "))
        self.assertEqual(
            f"{PRESENTATION_CROSS_DAY_DATE_A} · {PRESENTATION_CROSS_DAY_NOTE_B}",
            PRESENTATION_CROSS_DAY_UTC_ERROR,
        )
        # The speech window is the row's OWN text node, and its required facts are the same day,
        # note and exact amount the marker carries.
        self.assertEqual((PRESENTATION_CROSS_DAY_ROW_B,), tuple(check.target for check in cross_day.speech))
        self.assertEqual(
            (PRESENTATION_CROSS_DAY_DATE_B, PRESENTATION_CROSS_DAY_NOTE_B, PRESENTATION_CROSS_DAY_AMOUNT_B),
            cross_day.speech[0].required,
        )
        # The row is scrolled to EXACTLY: a marker merely present in a scrollable tree would not put
        # the speech target inside the window, which is the failure a missing ScrollStep produces.
        self.assertEqual(ScrollStep(PRESENTATION_CROSS_DAY_ROW_B), cross_day.steps[-1])
        self.assertEqual((BACK, BACK), cross_day.steps[:2])
        # The queue is reached through the WINDOW account row: the forward-only scroll must address
        # that seeded account by name, and the tap must be preceded by it (its row can sit far below
        # the restored list position).
        self.assertIn(ScrollStep(PRESENTATION_CROSS_DAY_ACCOUNT), cross_day.steps)
        self.assertLess(
            cross_day.steps.index(ScrollStep(PRESENTATION_CROSS_DAY_ACCOUNT)),
            cross_day.steps.index(TapStep(PRESENTATION_CROSS_DAY_ACCOUNT, contains=True)),
        )

    def test_the_technical_disclosure_is_collapsed_by_default_then_expanded(self):
        # spokenText() (P503LedgerViewPresentation.kt:1135-1142) is the toggle's one content
        # description in both states, so each state is a distinct announcement a screen can pin.
        by_stem = {screen.stem: screen for screen in PRESENTATION_SCREENS}
        collapsed = by_stem["presentation-technical-collapsed"]
        expanded = by_stem["presentation-technical-expanded"]
        # Collapsed: the default state, with no tap on the toggle before the capture, and the
        # transaction id the normal rows never print named as an absence.
        self.assertEqual(PRESENTATION_TECHNICAL_COLLAPSED, collapsed.marker)
        self.assertIn("已收起", collapsed.marker)
        self.assertIn(PRESENTATION_TECHNICAL_EXPAND_LABEL, collapsed.marker)
        self.assertNotIn(PRESENTATION_MULTI_CATEGORY_TRANSACTION_ID, collapsed.marker)
        self.assertFalse(
            any(isinstance(step, TapStep) and step.target == PRESENTATION_TECHNICAL_COLLAPSED for step in collapsed.steps)
        )
        self.assertIn(PRESENTATION_MULTI_CATEGORY_TRANSACTION_ID, collapsed.absent)
        self.assertEqual((PRESENTATION_TECHNICAL_EXPAND_LABEL,), collapsed.required)
        self.assertEqual(
            ScrollStep(PRESENTATION_TECHNICAL_COLLAPSED, 8),
            collapsed.steps[-1],
        )
        # Expanded: the SAME toggle after exactly one tap, then a bounded scroll to the CONTENT END,
        # not to the first rect that looks tall enough. The body Text is clearAndSetSemantics in the
        # product, so the announcement below only marks the row; the separate next-sibling body node
        # is the contract, never the merged description.
        self.assertEqual(
            (
                TapStep(PRESENTATION_TECHNICAL_COLLAPSED),
                scroll_until_body_end(PRESENTATION_TECHNICAL_EXPANDED, 8),
            ),
            expanded.steps,
        )
        self.assertEqual(PRESENTATION_TECHNICAL_EXPANDED, expanded.marker)
        self.assertEqual(PRESENTATION_TECHNICAL_EXPANDED, expanded.expanded_body)
        self.assertEqual((PRESENTATION_TECHNICAL_COLLAPSED,), expanded.absent)
        self.assertEqual(
            (
                PRESENTATION_MULTI_CATEGORY_LEDGER_ID,
                PRESENTATION_MULTI_CATEGORY_VERSION_ID,
                PRESENTATION_MULTI_CATEGORY_PAYMENT_POSTING_ID,
            ),
            expanded.required,
        )
        # The row count is the page's own: three detail ids plus the seed's five posting ids. A drift
        # in either direction changes the announcement and reds the marker, never passes silently.
        self.assertEqual(3 + 5, PRESENTATION_TECHNICAL_ROW_COUNT)
        self.assertIn(f"共 {PRESENTATION_TECHNICAL_ROW_COUNT} 项", PRESENTATION_TECHNICAL_COLLAPSED)
        self.assertIn(
            f"{PRESENTATION_TECHNICAL_HEADER}，共 {PRESENTATION_TECHNICAL_ROW_COUNT} 项：",
            PRESENTATION_TECHNICAL_EXPANDED,
        )
        # The spoken limb covers both directions of the control: the collapsed announcement names
        # the expand affordance, the expanded one speaks the full original values.
        self.assertEqual(
            (PRESENTATION_TECHNICAL_COLLAPSED,),
            tuple(check.target for check in collapsed.speech),
        )
        self.assertEqual((PRESENTATION_TECHNICAL_EXPAND_LABEL,), collapsed.speech[0].required)
        self.assertEqual(
            (PRESENTATION_MULTI_CATEGORY_PAYMENT_POSTING_ID,),
            tuple(check.target for check in expanded.speech),
        )
        self.assertEqual(
            (PRESENTATION_MULTI_CATEGORY_VERSION_ID, PRESENTATION_MULTI_CATEGORY_PAYMENT_POSTING_ID),
            expanded.speech[0].required,
        )

    def test_the_expanded_frame_requires_the_body_to_end_above_the_scroll_viewport(self):
        expanded = next(
            screen for screen in PRESENTATION_SCREENS if screen.stem == "presentation-technical-expanded"
        )
        # The 1.0 cloud shape: the body is the row's next sibling and its rect ends one pixel above
        # the scroll viewport edge (2357 < 2358), so the expansion is complete in that frame.
        complete = _expanded_dump(
            "[84,2017][812,2357]",
            "账本 ID：ledger-local-test&#10;交易 ID：p369-multi-category",
        )
        self.assertEqual([], screen_problems(complete, expanded))
        # The 1.3 cloud shape: the same node is the 9 px sliver clamped to the viewport edge.
        clipped = _expanded_dump("[84,2349][996,2358]", toggle_bounds="[84,2223][996,2349]")
        problems = screen_problems(clipped, expanded)
        self.assertTrue(
            any("clipped at the scroll viewport edge" in problem for problem in problems), problems
        )
        # 200 px is taller than the 126 px row and still only a clipped part of the body: the
        # viewport edge, not a height comparison, decides.
        partial = _expanded_dump("[84,2158][996,2358]", toggle_bounds="[84,2223][996,2349]")
        self.assertTrue(any("clipped" in problem for problem in screen_problems(partial, expanded)))
        # A taller empty decoy on the same row edge in ANOTHER parent must not be picked: the body is
        # the row's own next sibling, and that node is complete here.
        decoy = _expanded_dump("[84,2017][812,2357]", decoy_bounds="[84,2017][996,2640]")
        self.assertEqual([], screen_problems(decoy, expanded))
        # Missing sibling, zero-height body, body outside the viewport, and a missing announcement.
        self.assertEqual(
            ["the expanded body is not the disclosure's next sibling"],
            screen_problems(_expanded_dump(None), expanded),
        )
        self.assertEqual(
            ["the expanded body region below the announcement is absent"],
            screen_problems(_expanded_dump("[84,2017][996,2017]"), expanded),
        )
        outside = _expanded_dump("[84,2017][1200,2357]")
        self.assertTrue(
            any(
                "outside the scroll viewport" in problem
                for problem in screen_problems(outside, expanded)
            )
        )
        # No enclosing ScrollView: fail closed. The root window is 2400 px tall, so a root fallback
        # would turn the clipped 1.3 9 px body (and any clipped body) into a false pass.
        no_viewport = clipped.replace(
            'class="android.widget.ScrollView"', 'class="android.view.View"'
        )
        self.assertEqual(
            ["the expanded body's scroll viewport is absent"],
            screen_problems(no_viewport, expanded),
        )
        complete_without_viewport = complete.replace(
            'class="android.widget.ScrollView"', 'class="android.view.View"'
        )
        self.assertEqual(
            ["the expanded body's scroll viewport is absent"],
            screen_problems(complete_without_viewport, expanded),
        )
        no_announcement = _expanded_dump("[84,2017][812,2357]").replace(
            PRESENTATION_TECHNICAL_EXPANDED, "技术信息，已展开："
        )
        self.assertEqual(
            [f"expanded announcement {PRESENTATION_TECHNICAL_EXPANDED!r} is absent"],
            expanded_body_problems(no_announcement, PRESENTATION_TECHNICAL_EXPANDED),
        )

    def test_the_expanded_body_scroll_stops_only_at_the_content_end(self):
        clipped = _expanded_dump("[84,2349][996,2358]", toggle_bounds="[84,2223][996,2349]")
        partial = _expanded_dump("[84,2158][996,2358]", toggle_bounds="[84,2223][996,2349]")
        complete = _expanded_dump("[84,2017][812,2357]")
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _ScrollEndSampler(
                Path(tmp), [clipped, partial, complete], static_swipes={3}
            )
            tree = sampler.scroll_to_body_end(PRESENTATION_TECHNICAL_EXPANDED, max_swipes=8)
        self.assertEqual(complete, tree)
        self.assertEqual(3, sampler.swipes)
        self.assertIn("scroll-end", sampler.dumps)

    def test_a_partial_body_at_the_content_end_fails_instead_of_passing(self):
        clipped = _expanded_dump("[84,2349][996,2358]", toggle_bounds="[84,2223][996,2349]")
        partial = _expanded_dump("[84,2158][996,2358]", toggle_bounds="[84,2223][996,2349]")
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _ScrollEndSampler(Path(tmp), [clipped, partial], static_swipes={2})
            with self.assertRaises(SampleError) as raised:
                sampler.scroll_to_body_end(PRESENTATION_TECHNICAL_EXPANDED, max_swipes=8)
        self.assertEqual(2, sampler.swipes)
        self.assertIn("end of the content", str(raised.exception))
        self.assertIn("clipped", str(raised.exception))

    def test_the_expanded_body_scroll_fails_when_the_budget_runs_out_mid_scroll(self):
        clipped = _expanded_dump("[84,2349][996,2358]", toggle_bounds="[84,2223][996,2349]")
        partial = _expanded_dump("[84,2158][996,2358]", toggle_bounds="[84,2223][996,2349]")
        complete = _expanded_dump("[84,2017][812,2357]")
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _ScrollEndSampler(Path(tmp), [clipped, partial, complete], static_swipes=set())
            with self.assertRaises(SampleError) as raised:
                sampler.scroll_to_body_end(PRESENTATION_TECHNICAL_EXPANDED, max_swipes=2)
        self.assertEqual(2, sampler.swipes)
        self.assertIn("did not reach the end", str(raised.exception))

    def test_an_already_complete_body_is_accepted_without_a_swipe(self):
        complete = _expanded_dump("[84,2017][812,2357]")
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _ScrollEndSampler(Path(tmp), [complete], static_swipes=set())
            tree = sampler.scroll_to_body_end(PRESENTATION_TECHNICAL_EXPANDED, max_swipes=8)
        self.assertEqual(complete, tree)
        self.assertEqual(0, sampler.swipes)

    def test_only_the_no_change_timeout_is_the_end_and_an_empty_marker_is_refused(self):
        clipped = _expanded_dump("[84,2349][996,2358]", toggle_bounds="[84,2223][996,2349]")
        complete = _expanded_dump("[84,2017][812,2357]")

        class _DumpFailure(_ScrollEndSampler):
            def wait_for_change(self, previous: str, timeout_s: int = 60, target: str = "") -> str:
                self.timeouts.append(timeout_s)
                raise SampleError("the accessibility dump failed after the swipe")

        with tempfile.TemporaryDirectory() as tmp:
            failing = _DumpFailure(Path(tmp), [clipped], static_swipes=set())
            with self.assertRaises(SampleError) as raised:
                failing.scroll_to_body_end(PRESENTATION_TECHNICAL_EXPANDED, max_swipes=8)
            self.assertEqual([SCROLL_END_TIMEOUT_S], failing.timeouts)
            self.assertNotIn("scroll-end", failing.dumps)

            sampler = _ScrollEndSampler(Path(tmp), [clipped, complete], static_swipes={1})
            self.assertEqual(
                complete, sampler.scroll_to_body_end(PRESENTATION_TECHNICAL_EXPANDED, max_swipes=8)
            )
            with self.assertRaises(SampleError) as empty:
                sampler.scroll_to_body_end("", max_swipes=8)
        self.assertEqual("the accessibility dump failed after the swipe", str(raised.exception))
        self.assertEqual(SCROLL_END_TIMEOUT_S, 6)
        self.assertEqual([6], sampler.timeouts)
        self.assertIn("empty body marker", str(empty.exception))

    def test_apply_step_dispatches_the_body_end_scroll_and_keeps_the_old_scroll_path(self):
        class _DispatchSampler(Sampler):
            def __init__(self, evidence: Path) -> None:
                super().__init__(
                    adb_serial=None, evidence=evidence, font_scale=1.3, avd_name="ul-presentation"
                )
                self.calls: list[tuple[object, ...]] = []

            def scroll_to(self, label: str, max_swipes: int = 6, fully: bool = False) -> str:
                # The pre-body signature: a non-body ScrollStep must still dispatch here unchanged.
                self.calls.append(("scroll", label, max_swipes, fully))
                return "tree"

            def scroll_to_body_end(self, marker: str, max_swipes: int = 8) -> str:
                self.calls.append(("body-end", marker, max_swipes))
                return "tree"

        with tempfile.TemporaryDirectory() as tmp:
            sampler = _DispatchSampler(Path(tmp))
            self.assertEqual("tree", sampler.apply_step(scroll_until("继续"), "tree"))
            self.assertEqual(
                "tree",
                sampler.apply_step(
                    scroll_until_body_end(PRESENTATION_TECHNICAL_EXPANDED, 5), "tree"
                ),
            )
        self.assertEqual(
            [("scroll", "继续", 6, False), ("body-end", PRESENTATION_TECHNICAL_EXPANDED, 5)],
            sampler.calls,
        )


def _expanded_dump(
    body_bounds: str | None,
    body_text: str = "",
    toggle_bounds: str = "[84,1891][996,2017]",
    decoy_bounds: str | None = None,
) -> str:
    """An expanded 技术信息 frame in the cloud frames' shape.

    The announcement node sits inside the toggle row; the body is the row's immediate next sibling
    under the card column, and the enclosing ScrollView is the viewport. `decoy_bounds` adds a taller
    empty node on the same row edge in ANOTHER parent: it must never be mistaken for the body. The
    body text is the product's `label：value` line; production clears it, so the gate reads the rect.
    """
    description = (
        PRESENTATION_TECHNICAL_EXPANDED
        + "账本 ID ledger-local-test；交易 ID p369-multi-category；"
        + "当前版本 ID p369-multi-category-version；"
        + "分录 ID p369-multi-category-food-breakfast；分录 ID p369-multi-category-food-lunch；"
        + "分录 ID p369-multi-category-transport-breakfast；"
        + "分录 ID p369-multi-category-daily-snack；分录 ID p369-multi-category-payment"
    )
    body = (
        '<node index="6" class="android.view.View" text="'
        + body_text
        + '" content-desc="" bounds="'
        + body_bounds
        + '"/>'
        if body_bounds
        else ""
    )
    decoy = (
        '<node index="8" class="android.view.View" bounds="[42,2017][1038,2640]">'
        '<node index="9" class="android.view.View" text="" content-desc="" bounds="'
        + decoy_bounds
        + '"/></node>'
        if decoy_bounds
        else ""
    )
    return (
        '<hierarchy rotation="0">'
        '<node index="0" class="android.widget.FrameLayout" bounds="[0,0][1080,2400]">'
        '<node index="1" class="android.widget.ScrollView" bounds="[42,170][1038,2358]">'
        '<node index="2" class="android.view.View" bounds="[42,871][1038,2358]">'
        '<node index="3" class="android.view.View" bounds="'
        + toggle_bounds
        + '">'
        '<node index="4" class="android.view.View" text="" content-desc="'
        + description
        + '" bounds="'
        + toggle_bounds
        + '"/>'
        '<node index="5" class="android.widget.TextView" text="'
        + PRESENTATION_TECHNICAL_HEADER
        + '" bounds="[84,1931][984,1977]"/>'
        "</node>"
        + body
        + "</node>"
        + decoy
        + "</node></node></hierarchy>"
    )


class _ScrollEndSampler(Sampler):
    """A scripted device: each dump returns the next frame; selected swipes end in a static timeout."""

    def __init__(self, evidence: Path, frames: list[str], *, static_swipes: set[int]) -> None:
        super().__init__(
            adb_serial=None, evidence=evidence, font_scale=1.3, avd_name="ul-presentation"
        )
        self.frames = list(frames)
        self.static_swipes = set(static_swipes)
        self.reads = 0
        self.swipes = 0
        self.dumps: list[str] = []
        self.timeouts: list[int] = []

    def dump(self, stem: str) -> str:
        self.dumps.append(stem)
        frame = self.frames[min(self.reads, len(self.frames) - 1)]
        self.reads += 1
        return frame

    def wait_for_change(self, previous: str, timeout_s: int = 60, target: str = "") -> str:
        self.timeouts.append(timeout_s)
        if self.swipes in self.static_swipes:
            raise SampleError(f"the screen did not change within {timeout_s}s after the step")
        return self.dump("wait")

    def adb(self, *args: str, **kwargs: object) -> str:
        if args[:2] == ("shell", "input"):
            self.swipes += 1
        return ""

    def handle_notification_permission_dialog(self) -> bool:
        return False


class VisibleAbsentTests(unittest.TestCase):
    def test_visible_absent_ignores_content_description(self):
        # The empty calendar cell renders its date only while its accessibility sentence keeps
        # spelling the zero values; `visible_absent` must classify that frame as correct.
        tree = (
            '<hierarchy><node text="该月暂无收支。" content-desc="" bounds="[0,0][100,100]"/>'
            '<node text="16" content-desc="2020-01-16，CNY 支出 0.00、收入 0.00；共 0 笔" '
            'bounds="[0,100][100,200]"/></hierarchy>'
        )
        self.assertEqual([], visible_absent_problems(tree, ("0.00", "共 0 笔")))
        # `absent` keeps its own text-and-description meaning and WOULD red this correct frame.
        self.assertTrue(marker_problems(tree, PRESENTATION_CALENDAR_EMPTY_MARKER, ("0.00",)))
        # The same criterion must still catch a zero printed as visible text.
        bad = '<hierarchy><node text="0.00 CNY" content-desc="" bounds="[0,0][100,100]"/></hierarchy>'
        self.assertEqual(["visible text '0.00' is still shown"], visible_absent_problems(bad, ("0.00",)))
        # A needle in a readable text node is reported even when another node only carries it in
        # its content description.
        mixed = (
            '<hierarchy><node text="共 0 笔" content-desc="" bounds="[0,0][100,100]"/>'
            '<node text="17" content-desc="0.00" bounds="[0,100][100,200]"/></hierarchy>'
        )
        self.assertEqual(
            ["visible text '共 0 笔' is still shown"],
            visible_absent_problems(mixed, ("0.00", "共 0 笔")),
        )

    def test_screen_problems_is_the_shared_driver_and_gate_criterion(self):
        # Both the driver and the gate call this one function, so a screen's whole verdict — marker,
        # previous-screen absence, required values, visible-only absence and viewport — cannot drift
        # between the live capture and the replay from disk.
        screen = next(s for s in PRESENTATION_SCREENS if s.stem == "presentation-calendar-empty")
        correct = (
            "<hierarchy>"
            f'<node text="{screen.marker}" content-desc="" bounds="[0,0][100,100]"/>'
            f'<node text="{PRESENTATION_CALENDAR_EMPTY_TITLE}" content-desc="" bounds="[0,100][100,200]"/>'
            '<node text="16" content-desc="2020-01-16，CNY 支出 0.00、收入 0.00；共 0 笔" '
            'bounds="[0,200][100,300]"/>'
            "</hierarchy>"
        )
        self.assertEqual([], screen_problems(correct, screen))
        wrong = correct.replace('<node text="16"', '<node text="0.00"')
        self.assertEqual(["visible text '0.00' is still shown"], screen_problems(wrong, screen))
        missing_marker = correct.replace(screen.marker, "x")
        self.assertTrue(any("marker" in problem for problem in screen_problems(missing_marker, screen)))
        missing_title = correct.replace(PRESENTATION_CALENDAR_EMPTY_TITLE, "x")
        self.assertTrue(
            any("required string" in problem for problem in screen_problems(missing_title, screen))
        )


class TraceAttemptTests(unittest.TestCase):
    """D4's trace limb: every failure is a recorded reason, never an escaping exception."""

    @staticmethod
    def _sampler(evidence: Path) -> Sampler:
        return Sampler(adb_serial=None, evidence=evidence, font_scale=1.3, avd_name="ul-presentation")

    def test_a_hung_adb_timeout_is_recorded_not_raised(self):
        # subprocess.TimeoutExpired is not a SampleError, so the old version escaped main()'s
        # handler and aborted the whole combination; D4 forbids that.
        with tempfile.TemporaryDirectory() as tmp:
            sampler = self._sampler(Path(tmp))
            with mock.patch.object(Sampler, "adb", side_effect=subprocess.TimeoutExpired("adb", 30)):
                status, reason = sampler.attempt_trace()
            self.assertEqual("", status)
            self.assertIn("TimeoutExpired", reason)
            self.assertFalse((Path(tmp) / "trace.txt").exists())

    def test_a_real_trace_is_kept_as_the_raw_artifact(self):
        with tempfile.TemporaryDirectory() as tmp:
            sampler = self._sampler(Path(tmp))
            with mock.patch.object(Sampler, "adb", return_value="# tracer: gfx view\nTRACE:\n"):
                status, reason = sampler.attempt_trace()
            self.assertEqual(("available", ""), (status, reason))
            self.assertEqual("# tracer: gfx view\nTRACE:\n", (Path(tmp) / "trace.txt").read_text(encoding="utf-8"))

    def test_an_empty_or_erroring_trace_is_unavailable(self):
        with tempfile.TemporaryDirectory() as tmp:
            sampler = self._sampler(Path(tmp))
            with mock.patch.object(Sampler, "adb", return_value=""):
                self.assertEqual("", sampler.attempt_trace()[0])
            with mock.patch.object(Sampler, "adb", return_value="error opening /sys/kernel/tracing: Permission denied\n"):
                status, reason = sampler.attempt_trace()
            self.assertEqual("", status)
            self.assertIn("Permission denied", reason)


# ---------------------------------------------------------------------------------------------------
# D-369 E2f: TalkBack fragment provenance and the per-transient reissue (run 46074246784, candidate
# cc76a0c9). Every log row below is VERBATIM from that run's sweep4 artifacts; only the probe's
# node-dump rows (the `pass …/node text=…` block between focus-result and the end stage) are elided,
# and the elision cannot create or remove an utterance.
#
# What these tests pin, in one place: the three "green" middle captures (light-1.3, dark-1.0,
# dark-1.3) each carry a GENUINE `Speaking fragment text="日用品"` inside the accepted window, and the
# `TTS is not ready … fragments:[{text:日用品,…}]` row is a dropped utterance the parser never
# counts. So narrowing the fragment source does NOT turn those three captures red — they really
# spoke the group row. light-1.0 is the one that is red, and it is red for a different reason: its
# home command never began a window (the lost-command shape) and its middle window completed
# accepted with no utterance (the accepted-but-silent shape).
# ---------------------------------------------------------------------------------------------------
_RUN = "46074246784"
_DARK_MIDDLE = "local/artifacts/sweep4/dark-1.0/talkback-presentation-catalog-categories-middle.txt"
_LIGHT_MIDDLE = "local/artifacts/sweep4/light-1.0/talkback-presentation-catalog-categories-middle.txt"

# `light-1.3/talkback-presentation-catalog-categories-middle.txt`: the engine dropped the utterance.
_TTS_NOT_READY_DAILY = (
    'E/talkback: SpeechControllerImpl(15700): TTS is not ready. Attempted to speak before TTS was '
    'initialized. Item: {utteranceId:"", fragments:[{text:日用品, earcons:[2132017155], '
    "haptics:[2130903141], speechParams:Bundle[{pitch=1.0}]nonSpeechParams:Bundle[{}]"
    "fragmentStartIndex:0}], uninterruptible:false, isGloballyUninterruptible:false, "
    "mCanIgnoreInterrupts:false, flushGlobalTtsQueue:true, flags:2156, "
    "creationTime:1795819396264}"
)
# The same file one announcement later: the engine actually spoke the group row.
_SPEAKING_DAILY = (
    'V/talkback: SpeechControllerImpl(15700): Speaking fragment text="日用品", '
    "utteranceId=talkback_2, TtsSpan=null, locale=en_US, "
    "event=type:EVENT_TYPE_ACCESSIBILITY subtype:TYPE_VIEW_ACCESSIBILITY_FOCUSED displayId:0 "
    "time:1871860"
)
_SPEAKING_STARTUP = (
    'V/talkback: SpeechControllerImpl(28258): Speaking fragment text="TalkBack on", '
    "utteranceId=talkback_0, TtsSpan=null, locale=null, event=null"
)
# Verbatim, all seven lines of local/artifacts/sweep4/light-1.0/talkback-presentation-home.txt
# (run 46074246784): the host headers and no probe row at all, which is the lost-command shape. The
# `# service-info:` line quotes a real `I/ULA11Y  ( 4733): service-info …` row inside a comment, so
# the fixture also pins that a ULA11Y string embedded in a header is not a command stage.
_LOST_COMMAND_ARTIFACT = (
    "# stem: presentation-home",
    "# enable: success components=['com.unifiedledger.android.test/"
    "com.unifiedledger.android.A11yFocusProbeService', "
    "'com.google.android.marvin.talkback/.TalkBackService'] bound=True",
    "# ready: waited=1.1s polls=2 fragments=1",
    "# notification-prompt: clears=1 quiet_after_round=3",
    "# service-info: I/ULA11Y  ( 4733): service-info eventTypes=0x8820 flags=0x2",
    "# target: 对账样本转账",
    "# command: 1",
)
# `dark-1.0/talkback-presentation-catalog-categories-middle.txt` (cmd 16): the green window. The
# group name is a non-focusable Text whose action buttons are siblings, so the probe logs
# `target=none` for EVERY group row — and still answers accepted from the action it sends to the
# visible Text itself, which is enough for TalkBack to announce it.
_DARK_MIDDLE_WINDOW = (
    'I/ULA11Y  (24830): command action=focus id=16 needle64=5pel55So5ZOB target="日用品"',
    "I/ULA11Y  (24830): target id=16 found=true visible=true bounds=[42,1853][172,1916] "
    'text="日用品" desc="" text64="5pel55So5ZOB" desc64="" actions=0x20340 clickable=false '
    "scrollable=false",
    'I/ULA11Y  (24830): focus-before id=16 found=true bounds=[42,296][519,330] '
    'text64="6Leo5pel55WM5qC35pys6LSm5oi377yI6LWE5Lqn77yJ" desc64=""',
    "I/ULA11Y  (24830): focus-target id=16 target=none reason=no-focusable-ancestor "
    "focusNodeBounds=[42,1853][172,1916]",
    "I/ULA11Y  (24830): speech-window-begin id=16",
    "I/ULA11Y  (24830): focus-result id=16 found=true accepted=true source=action",
    'V/talkback: SpeechControllerImpl(28258): Speaking fragment text="UnifiedLedger", '
    "utteranceId=talkback_1, TtsSpan=null, locale=null, "
    "event=type:EVENT_TYPE_ACCESSIBILITY subtype:TYPE_WINDOWS_CHANGED displayId:0 time:2766931",
    'V/talkback: SpeechControllerImpl(28258): Speaking fragment text="日用品", '
    "utteranceId=talkback_2, TtsSpan=null, locale=en_US, "
    "event=type:EVENT_TYPE_ACCESSIBILITY subtype:TYPE_VIEW_ACCESSIBILITY_FOCUSED displayId:0 "
    "time:2767859",
    "I/ULA11Y  (24830): speech-window-end id=16",
)
# `light-1.0/talkback-presentation-catalog-categories-middle.txt` (cmd 17): completed, accepted, and
# no utterance at all. The one fragment before the command line belongs to the PREVIOUS command's
# window and must not count; the `TTS is not ready` rows sit even earlier, in cmd 16's window.
_LIGHT_SILENT_WINDOW = (
    'V/talkback: SpeechControllerImpl(13148): Speaking fragment text="UnifiedLedger", '
    "utteranceId=talkback_1, TtsSpan=null, locale=null, "
    "event=type:EVENT_TYPE_ACCESSIBILITY subtype:TYPE_WINDOWS_CHANGED displayId:0 time:871788",
    'I/ULA11Y  ( 4733): command action=focus id=17 needle64=5pel55So5ZOB target="日用品"',
    "I/ULA11Y  ( 4733): target id=17 found=true visible=true bounds=[42,1857][172,1920] "
    'text="日用品" desc="" text64="5pel55So5ZOB" desc64="" actions=0x20380 clickable=false '
    "scrollable=false",
    'I/ULA11Y  ( 4733): focus-before id=17 found=true bounds=[42,1857][172,1920] '
    'text64="5pel55So5ZOB" desc64=""',
    "I/ULA11Y  ( 4733): focus-clear id=17 answered=true",
    "I/ULA11Y  ( 4733): focus-target id=17 target=none reason=no-focusable-ancestor "
    "focusNodeBounds=[42,1857][172,1920]",
    "I/ULA11Y  ( 4733): speech-window-begin id=17",
    "I/ULA11Y  ( 4733): focus-result id=17 found=true accepted=true source=action",
    "I/ULA11Y  ( 4733): speech-window-end id=17",
)


# `light-1.3/talkback-presentation-catalog-categories-middle.txt` (command 15, run 46088630336):
# VERBATIM lines 8, 212, 235, 236, 237, 239 and 446 — the command, its found target, the begin and
# accepted focus stages, then TalkBack's own startup announcement, with no `speech-window-end`. The
# probe's second `command … id=15` row (a mid-window rebind re-runs the same value, artifact lines
# 187/188) is elided: it is the same defect the reissue targets, but this fixture pins the pure
# opened-never-closed shape that stage rows alone define.
_SWEEP5_NEVER_ENDED = (
    'I/ULA11Y  ( 5639): command action=focus id=15 needle64=5pel55So5ZOB target="日用品"',
    'I/ULA11Y  ( 5639): target id=15 found=true visible=true bounds=[42,1724][206,1804] '
    'text="日用品" desc="" text64="5pel55So5ZOB" desc64="" actions=0x20340 clickable=false '
    "scrollable=false",
    "I/ULA11Y  ( 5639): focus-before id=15 found=false reason=focus-none",
    "I/ULA11Y  ( 5639): focus-target id=15 target=none reason=no-focusable-ancestor "
    "focusNodeBounds=[42,1724][206,1804]",
    "I/ULA11Y  ( 5639): speech-window-begin id=15",
    "I/ULA11Y  ( 5639): focus-result id=15 found=true accepted=true source=action",
    'V/talkback: SpeechControllerImpl( 9852): Speaking fragment text="TalkBack on", '
    "utteranceId=talkback_0, TtsSpan=null, locale=null, event=null",
)


def _artifact(*rows: str) -> str:
    """One recorded talkback artifact body: the rows in order, newline-terminated."""
    return "\n".join(rows) + "\n"


def _spoken(fragment: str, *, utterance_id: str = "talkback_2") -> str:
    """A `Speaking fragment` row in the real brief shape (PID inside the controller columns)."""
    return (
        f'V/talkback: SpeechControllerImpl(28258): Speaking fragment text="{fragment}", '
        f"utteranceId={utterance_id}, TtsSpan=null, locale=en_US, "
        "event=type:EVENT_TYPE_ACCESSIBILITY subtype:TYPE_VIEW_ACCESSIBILITY_FOCUSED displayId:0 "
        "time:1"
    )


def _probe_window(
    *,
    command_id: int,
    target: str,
    fragments: tuple[str, ...] = (),
    pre_begin: tuple[str, ...] = (),
    accepted: bool = True,
    stopped: str = "end",
    problem: str | None = None,
) -> dict[str, object]:
    """A command window in the probe's own shape, for driving `p806_talkback_screen`.

    `stopped` names how far the probe's own stage rows got: `"end"` is a complete window,
    `"focus-result"` is a window that began and never ended, and `"nothing"` is a lost command (no
    probe row at all). `began` is DERIVED from those rows with the production
    `talkback_window_began`, and an incomplete shape carries the production
    `isolate_talkback_window` message unless `problem` overrides it for a deliberately corrupted
    fixture. A fixture therefore cannot claim a stage its own rows do not show.
    """
    if stopped not in ("end", "focus-result", "nothing"):
        raise AssertionError(f"unknown stop {stopped!r}")
    encoded = base64.b64encode(target.encode("utf-8")).decode("ascii")
    command_row = (
        f'I/ULA11Y  ( 4733): command action=focus id={command_id} needle64={encoded} '
        f'target="{target}"'
    )
    target_row = (
        f"I/ULA11Y  ( 4733): target id={command_id} found=true visible=true "
        f'bounds=[42,1857][172,1920] text="{target}" desc="" text64="{encoded}" desc64="" '
        "actions=0x20380 clickable=false scrollable=false"
    )
    begin_row = f"I/ULA11Y  ( 4733): speech-window-begin id={command_id}"
    focus_row = (
        f"I/ULA11Y  ( 4733): focus-result id={command_id} found=true "
        f"accepted={'true' if accepted else 'false'} source=action"
    )
    end_row = f"I/ULA11Y  ( 4733): speech-window-end id={command_id}"
    completed = stopped == "end"
    if stopped == "nothing":
        lines: list[str] = []
        problem = (
            f"command id={command_id} never began a speech window" if problem is None else problem
        )
    elif stopped == "focus-result":
        lines = [command_row, target_row, begin_row, focus_row]
        problem = (
            f"command id={command_id}'s speech window never ended" if problem is None else problem
        )
    else:
        lines = [
            command_row,
            target_row,
            *pre_begin,
            begin_row,
            focus_row,
            *(_spoken(fragment) for fragment in fragments),
            end_row,
        ]
        problem = "" if problem is None else problem
    return {
        "id": command_id,
        "target": target,
        "began": talkback_window_began(lines, command_id),
        "completed": completed,
        "accepted": accepted and completed,
        "problem": problem,
        "lines": lines,
    }


class TalkbackFragmentProvenance(unittest.TestCase):
    """D-369 E2f: a speech check is satisfied only by a fragment TalkBack actually spoke."""

    def test_the_dropped_utterance_payload_is_not_a_fragment(self) -> None:
        # The row quotes the intended word inside its own payload. It is the engine REFUSING the
        # utterance, so a required value can never be satisfied by it.
        self.assertIn("日用品", _TTS_NOT_READY_DAILY)
        self.assertEqual([], speech_fragments(_TTS_NOT_READY_DAILY))
        # The real spoken row of the same file is the one that counts, and only that one.
        self.assertEqual(["日用品"], speech_fragments(_SPEAKING_DAILY))
        self.assertEqual(
            ["日用品"], speech_fragments(_TTS_NOT_READY_DAILY + "\n" + _SPEAKING_DAILY + "\n")
        )

    def test_a_silent_accepted_window_stays_red_despite_a_fragment_before_the_command(self) -> None:
        status, fragments, missing, reason = talkback_check_verdict(
            _artifact(*_LIGHT_SILENT_WINDOW), 17, "日用品", ("日用品",)
        )
        self.assertEqual("fragments-missing", status)
        self.assertEqual([], fragments)
        self.assertEqual(["日用品"], missing)
        self.assertEqual("the accepted window produced no TalkBack fragment", reason)

    def test_the_green_middle_capture_derived_its_word_from_a_real_utterance(self) -> None:
        # This refutes "the gate counted the error payload": the dark-1.0 capture passes on its own
        # `Speaking fragment text="日用品"` row, which sits INSIDE the accepted window. Swapping that
        # row for the dropped-utterance row carrying the same word must turn the very same window red
        # — proving the green never came from the payload.
        text = _artifact(*_DARK_MIDDLE_WINDOW)
        status, fragments, missing, reason = talkback_check_verdict(
            text, 16, "日用品", ("日用品",)
        )
        self.assertEqual("success", status)
        self.assertEqual([], missing)
        self.assertEqual("", reason)
        self.assertIn("日用品", fragments)
        dropped = _artifact(
            *_DARK_MIDDLE_WINDOW[:6],
            _TTS_NOT_READY_DAILY,
            _DARK_MIDDLE_WINDOW[8],
        )
        self.assertEqual(
            "fragments-missing", talkback_check_verdict(dropped, 16, "日用品", ("日用品",))[0]
        )

    def test_the_two_window_shapes_are_pinned_to_their_own_artifacts(self) -> None:
        # A future edit that "fixes" the three green captures by excluding them would have to
        # contradict the windows themselves, so the two shapes are asserted against their sources.
        self.assertEqual(9, len(_DARK_MIDDLE_WINDOW))
        self.assertEqual(9, len(_LIGHT_SILENT_WINDOW))
        self.assertNotIn(_TTS_NOT_READY_DAILY, _DARK_MIDDLE_WINDOW)
        self.assertNotIn(_TTS_NOT_READY_DAILY, _LIGHT_SILENT_WINDOW)
        self.assertTrue(
            any(
                row.endswith("focus-result id=17 found=true accepted=true source=action")
                for row in _LIGHT_SILENT_WINDOW
            )
        )
        self.assertEqual(_RUN, "46074246784")
        self.assertEqual(
            "local/artifacts/sweep4/dark-1.0/talkback-presentation-catalog-categories-middle.txt",
            _DARK_MIDDLE,
        )
        self.assertEqual(
            "local/artifacts/sweep4/light-1.0/talkback-presentation-catalog-categories-middle.txt",
            _LIGHT_MIDDLE,
        )


class TalkbackReadinessHasSpoken(unittest.TestCase):
    """D-369 E2f: readiness is "TalkBack has spoken at all"; a dropped LAST row does not revoke it.

    Five of run 46074246784's readiness windows end their speech with a dropped utterance while the
    artifact header already says `# readiness: ready`. Requiring the last speech event to be a
    spoken fragment would stall each of them at the 90 s bound and red five green screens before any
    command was driven. The dropped utterance is the command window's own fact and is judged on that
    window's final fragments, so readiness stays "any real fragment".
    """

    # (artifact reference, the header's recorded fragments, the dropped row that ends the window).
    # The dropped rows are VERBATIM at the cited line; the fragment rows are rebuilt with `_spoken`
    # from each artifact's own `# fragment:` values, because the truncated `# log tail:` no longer
    # carries the earlier spoken rows.
    DROPPED_LAST = (
        (
            "dark-1.0/talkback-readiness-presentation-reconciliation.txt:48",
            ("TalkBack on", "TalkBack off"),
            'E/talkback: SpeechControllerImpl(28258): TTS is not ready. Attempted to speak before '
            'TTS was initialized. Item: {utteranceId:"", fragments:[{text:账户对账, '
            "earcons:[2132017175], haptics:[2130903141], speechParams:Bundle[{pitch=1.0}]"
            "nonSpeechParams:Bundle[{}]fragmentStartIndex:0}], uninterruptible:false, "
            "isGloballyUninterruptible:false, mCanIgnoreInterrupts:false, "
            "flushGlobalTtsQueue:false, flags:2148, creationTime:1795820079462}",
        ),
        (
            "dark-1.3/talkback-readiness-presentation-catalog-categories-lower.txt:54",
            ("TalkBack off",),
            "E/talkback: SpeechControllerImpl( 3464): TTS is not ready. Attempted to speak before "
            'TTS was initialized. Item: {utteranceId:"", fragments:[{text:追加二级, '
            "earcons:[2132017155], haptics:[2130903137], speechParams:Bundle[{pitch=1.0}]"
            "nonSpeechParams:Bundle[{}]fragmentStartIndex:0}, {text:Button, earcons:[], haptics:[], "
            "speechParams:Bundle[{}]nonSpeechParams:Bundle[{}]fragmentStartIndex:0}], "
            "uninterruptible:false, isGloballyUninterruptible:false, mCanIgnoreInterrupts:false, "
            "flushGlobalTtsQueue:false, flags:2148, creationTime:1795821301487}",
        ),
        (
            "dark-1.3/talkback-readiness-presentation-catalog-categories-upper.txt:51",
            ("TalkBack on", "TalkBack off"),
            "E/talkback: SpeechControllerImpl( 3464): TTS is not ready. Attempted to speak before "
            'TTS was initialized. Item: {utteranceId:"", fragments:[{text:跨日界样本账户（资产）, '
            "earcons:[2132017155], haptics:[2130903141], speechParams:Bundle[{pitch=1.0}]"
            "nonSpeechParams:Bundle[{}]fragmentStartIndex:0}], uninterruptible:false, "
            "isGloballyUninterruptible:false, mCanIgnoreInterrupts:false, "
            "flushGlobalTtsQueue:false, flags:2148, creationTime:1795821225938}",
        ),
        (
            "light-1.3/talkback-readiness-presentation-asset.txt:66",
            ("TalkBack on", "TalkBack off"),
            "E/talkback: SpeechControllerImpl(15700): TTS is not ready. Attempted to speak before "
            'TTS was initialized. Item: {utteranceId:"", fragments:[{text:账户, '
            "earcons:[2132017155], haptics:[2130903141], speechParams:Bundle[{pitch=1.0}]"
            "nonSpeechParams:Bundle[{}]fragmentStartIndex:0}], uninterruptible:false, "
            "isGloballyUninterruptible:false, mCanIgnoreInterrupts:false, "
            "flushGlobalTtsQueue:false, flags:2148, creationTime:1795819080232}",
        ),
        (
            "light-1.3/talkback-readiness-presentation-catalog-management.txt:14",
            ("TalkBack on", "TalkBack off"),
            "E/talkback: SpeechControllerImpl(15700): TTS is not ready. Attempted to speak before "
            'TTS was initialized. Item: {utteranceId:"", fragments:[{text:账户与分类管理, '
            "earcons:[2132017155], haptics:[2130903141], speechParams:Bundle[{pitch=1.0}]"
            "nonSpeechParams:Bundle[{}]fragmentStartIndex:0}], uninterruptible:false, "
            "isGloballyUninterruptible:false, mCanIgnoreInterrupts:false, "
            "flushGlobalTtsQueue:false, flags:2148, creationTime:1795819307924}",
        ),
    )

    def test_a_plain_spoken_window_is_ready(self) -> None:
        # The locale-independent limb itself is unchanged: one real fragment is readiness, whatever
        # language the startup announcement is spoken in.
        self.assertEqual(
            (True, ["TalkBack on"]), talkback_readiness(_artifact(_SPEAKING_STARTUP))
        )

    def test_a_dropped_utterance_after_a_spoken_fragment_is_still_ready(self) -> None:
        for where, fragments, dropped in self.DROPPED_LAST:
            spoken_rows = [_spoken(fragment) for fragment in fragments]
            log = _artifact(*spoken_rows, dropped)
            self.assertEqual((True, list(fragments)), talkback_readiness(log), where)
            # The dropped row really is the LAST speech event of the window, so the case the old
            # rule reded is the case under test.
            self.assertIn("TTS is not ready", dropped, where)
            self.assertGreater(log.rindex(dropped), log.rindex(spoken_rows[-1]), where)

    def test_a_window_that_never_spoke_is_not_ready(self) -> None:
        for where, _fragments, dropped in self.DROPPED_LAST:
            self.assertEqual((False, []), talkback_readiness(_artifact(dropped)), where)

    def _sampler(self, evidence: Path, logs: list[str]) -> Sampler:
        class _EngineWaitSampler(Sampler):
            def __init__(self, path: Path, texts: list[str]) -> None:
                super().__init__(
                    adb_serial=None, evidence=path, font_scale=1.3, avd_name="ul-presentation"
                )
                self.texts = list(texts)

            def logcat_tail(self, line_count: int = 4000) -> str:
                return self.texts.pop(0) if len(self.texts) > 1 else self.texts[0]

        return _EngineWaitSampler(evidence, logs)

    def test_the_readiness_gate_accepts_a_dropped_last_row_without_waiting(self) -> None:
        # The generate side of the same rule: the first command is driven immediately, and the
        # artifact records `ready` instead of stalling to the 90 s bound.
        where, fragments, dropped = self.DROPPED_LAST[0]
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = self._sampler(
                evidence, [_artifact(*(_spoken(fragment) for fragment in fragments), dropped)]
            )
            with mock.patch("android_fontscale.sampler.TALKBACK_READY_TIMEOUT_S", 0.01), mock.patch(
                "android_fontscale.sampler.TALKBACK_READY_POLL_INTERVAL_S", 0.0
            ):
                record = sampler.wait_talkback_ready("reconciliation")
            artifact = (evidence / "talkback-readiness-reconciliation.txt").read_text(encoding="utf-8")
        self.assertEqual("ready", record["status"], where)
        self.assertEqual(len(fragments), record["fragments"], where)
        self.assertEqual("# readiness: ready", artifact.splitlines()[0])
        for fragment in fragments:
            self.assertIn(f"# fragment: {fragment}", artifact)
        self.assertNotIn("dropped utterance", artifact)


class TalkbackSilentWindowRetry(unittest.TestCase):
    """D-369 E2f: each transient owns one reissue, and the total stays bounded by the command cap."""

    TARGET = "日用品"

    class _RetrySampler(Sampler):
        def __init__(self, evidence: Path, windows: list[dict[str, object]]) -> None:
            super().__init__(
                adb_serial=None, evidence=evidence, font_scale=1.3, avd_name="ul-presentation"
            )
            self.windows = list(windows)
            self.focus_ids: list[int] = []

        def enable_talkback(self, stem: str) -> dict[str, object]:
            return {
                "status": "success",
                "enabled_components": ["component"],
                "enabled_services_file": f"talkback-enabled-{stem}.txt",
                "talkback_bound": True,
                "reason": "",
            }

        def wait_talkback_ready(self, stem: str) -> dict[str, object]:
            # Two polls is the real "only finished starting inside this pass" transient the middle
            # screen's first command hit (light-1.0: `# ready: waited=1.1s polls=2 fragments=1`).
            return {"status": "ready", "waited_s": 1.1, "polls": 2, "fragments": 1}

        def settle_notification_permission_dialog(self, stem: str) -> dict[str, object]:
            return {"clears": 0, "quiet_reads": 2, "quiet_after_round": 2, "rounds": 2}

        def handle_notification_permission_dialog(self) -> bool:
            return False

        def talkback_focus(self, target: str, command_id: int) -> dict[str, object]:
            self.focus_ids.append(command_id)
            window = dict(self.windows.pop(0))
            window["id"] = command_id
            window["target"] = target
            return window

        def disable_talkback_accessibility(self) -> None:
            pass

        def wait_accessibility_disabled(self) -> bool:
            return True

    def _screen(self) -> Screen:
        return Screen(
            "presentation-catalog-categories-middle",
            (),
            PRESENTATION_CATEGORY_DAILY,
            speech=(SpeechCheck(self.TARGET, (self.TARGET,)),),
        )

    def _drive(
        self,
        windows: list[dict[str, object]],
        *,
        start_sequence: int = 0,
    ) -> tuple[dict[str, object], list[int], str]:
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = self._RetrySampler(evidence, windows)
            sampler.talkback_sequence = start_sequence
            record = sampler.p806_talkback_screen(self._screen(), target_screenshots=False)
            artifact = (evidence / "talkback-presentation-catalog-categories-middle.txt").read_text(
                encoding="utf-8"
            )
        return record, sampler.focus_ids, artifact

    def test_the_refusal_then_silent_shape_gets_its_own_reissue(self) -> None:
        # The exact middle shape of run 46074246784: cmd 16 refused ("TalkBack only finished
        # starting inside this pass") -> cmd 17 accepted but silent -> the silent transient must
        # still own a reissue, so cmd 18 speaks and the screen succeeds. A shared command counter
        # would spend the one reissue on the refusal and leave the silent window red.
        windows = [
            _probe_window(command_id=1, target=self.TARGET, accepted=False),
            _probe_window(command_id=2, target=self.TARGET),
            _probe_window(command_id=3, target=self.TARGET, fragments=(self.TARGET,)),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual([1, 2, 3], focus_ids)
        self.assertEqual(1, TALKBACK_FOCUS_RETRY_BUDGET)
        self.assertEqual(1, TALKBACK_SILENT_RETRY_BUDGET)
        self.assertEqual(1, TALKBACK_LOST_COMMAND_RETRY_BUDGET)
        self.assertEqual(1, TALKBACK_NEVER_ENDED_RETRY_BUDGET)
        self.assertEqual(5, TALKBACK_COMMAND_ATTEMPTS)
        self.assertEqual(1, artifact.count("# retry=1"))
        self.assertEqual(1, artifact.count("# retry=2"))
        self.assertIn("# retry=1 previous-command: 1 reason: TalkBack only finished starting", artifact)
        self.assertIn("# retry=2 previous-command: 2", artifact)
        self.assertIn("produced no utterance", artifact)
        self.assertEqual("success", record["status"])
        self.assertEqual(3, record["checks"][0]["command_id"])
        # The verdict is re-derived from the window that decided, never from the first attempt.
        self.assertEqual(
            "success", talkback_check_verdict(artifact, 3, self.TARGET, (self.TARGET,))[0]
        )

    def test_all_three_transients_can_fire_in_one_check(self) -> None:
        # Lost -> refused -> silent -> spoken uses one reissue per transient and proves the total cap
        # admits all three while still deriving the verdict from the last window.
        windows = [
            _probe_window(command_id=1, target=self.TARGET, stopped="nothing"),
            _probe_window(command_id=2, target=self.TARGET, accepted=False),
            _probe_window(command_id=3, target=self.TARGET),
            _probe_window(command_id=4, target=self.TARGET, fragments=(self.TARGET,)),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual([1, 2, 3, 4], focus_ids)
        self.assertEqual(3, artifact.count("# retry="))
        self.assertIn("never reached the probe", artifact)
        self.assertIn("TalkBack only finished starting", artifact)
        self.assertIn("produced no utterance", artifact)
        self.assertEqual("success", record["status"])
        self.assertEqual(4, record["checks"][0]["command_id"])

    def test_an_exhausted_silent_budget_keeps_the_final_silent_window_red(self) -> None:
        # Refused -> silent -> silent exhausts the silent budget, and the FINAL window is silent, so
        # the check stays red even though the first window carried speech.
        windows = [
            _probe_window(command_id=1, target=self.TARGET, accepted=False, fragments=(self.TARGET,)),
            _probe_window(command_id=2, target=self.TARGET),
            _probe_window(command_id=3, target=self.TARGET),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual([1, 2, 3], focus_ids)
        self.assertEqual("fragments-missing", record["status"])
        self.assertEqual(3, record["checks"][0]["command_id"])
        self.assertEqual(2, artifact.count("# retry="))
        # The earlier window DID carry an utterance; it is not allowed to turn the final silence
        # green. This is the "never loosen fragments-missing" pin.
        self.assertEqual(
            [self.TARGET],
            talkback_check_verdict(artifact, 1, self.TARGET, (self.TARGET,))[1],
        )
        self.assertEqual(
            "fragments-missing", talkback_check_verdict(artifact, 3, self.TARGET, (self.TARGET,))[0]
        )

    def test_a_silent_window_is_reissued_once(self) -> None:
        windows = [
            _probe_window(command_id=1, target=self.TARGET),
            _probe_window(command_id=2, target=self.TARGET, fragments=(self.TARGET,)),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual([1, 2], focus_ids)
        self.assertIn("# retry=1 previous-command: 1", artifact)
        self.assertIn("produced no utterance", artifact)
        self.assertEqual("success", record["status"])
        self.assertEqual(2, record["checks"][0]["command_id"])

    def test_two_silent_windows_fail_at_the_silent_budget(self) -> None:
        windows = [
            _probe_window(command_id=1, target=self.TARGET),
            _probe_window(command_id=2, target=self.TARGET),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual(1 + TALKBACK_SILENT_RETRY_BUDGET, len(focus_ids))
        self.assertEqual([1, 2], focus_ids)
        self.assertEqual("fragments-missing", record["status"])
        self.assertEqual(2, record["checks"][0]["command_id"])
        self.assertEqual(1, artifact.count("# retry="))

    def test_a_lost_command_is_reissued_under_a_fresh_id(self) -> None:
        # light-1.0's home shape: no probe rows at all, so the workspace's `# command: 1` window
        # never began. The same command id completed and succeeded on the other three combinations,
        # so the delivery was lost and a fresh id is the natural remedy.
        windows = [
            _probe_window(command_id=1, target=self.TARGET, stopped="nothing"),
            _probe_window(command_id=2, target=self.TARGET, fragments=(self.TARGET,)),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual([1, 2], focus_ids)
        self.assertIn("# retry=1 previous-command: 1", artifact)
        self.assertIn("never reached the probe", artifact)
        self.assertEqual("success", record["status"])
        self.assertEqual(2, record["checks"][0]["command_id"])
        self.assertEqual(
            "success", talkback_check_verdict(artifact, 2, self.TARGET, (self.TARGET,))[0]
        )

    def test_a_second_lost_command_is_not_reissued(self) -> None:
        windows = [
            _probe_window(command_id=1, target=self.TARGET, stopped="nothing"),
            _probe_window(command_id=2, target=self.TARGET, stopped="nothing"),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual(1 + TALKBACK_LOST_COMMAND_RETRY_BUDGET, len(focus_ids))
        self.assertEqual([1, 2], focus_ids)
        self.assertEqual(1, artifact.count("# retry="))
        self.assertEqual("not-obtained", record["status"])
        self.assertEqual(2, record["checks"][0]["command_id"])

    def test_all_four_transients_can_fire_in_one_check(self) -> None:
        # Lost -> refused -> silent -> opened-but-never-closed -> spoken: one reissue per named
        # transient, and the cap admits all four while the verdict still comes from the last window.
        windows = [
            _probe_window(command_id=1, target=self.TARGET, stopped="nothing"),
            _probe_window(command_id=2, target=self.TARGET, accepted=False),
            _probe_window(command_id=3, target=self.TARGET),
            _probe_window(command_id=4, target=self.TARGET, stopped="focus-result"),
            _probe_window(command_id=5, target=self.TARGET, fragments=(self.TARGET,)),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual([1, 2, 3, 4, 5], focus_ids)
        self.assertEqual(4, artifact.count("# retry="))
        self.assertIn("never reached the probe", artifact)
        self.assertIn("TalkBack only finished starting", artifact)
        self.assertIn("produced no utterance", artifact)
        self.assertIn("began but never ended", artifact)
        self.assertEqual("success", record["status"])
        self.assertEqual(5, record["checks"][0]["command_id"])

    def test_a_window_that_began_but_never_ended_is_reissued_once(self) -> None:
        # D-369 E2g supersedes E2f's "never ended is deterministic" ruling: run 46088630336's
        # light-1.3 windows opened, carried only TalkBack's startup announcement and never closed,
        # while the last dark-1.3 combination (device long since booted) spoke the same targets.
        # Nothing here relies on the removed speech warm-up. One whole reissue under a
        # fresh id is allowed; the second window speaks and decides the check.
        windows = [
            _probe_window(command_id=1, target=self.TARGET, stopped="focus-result"),
            _probe_window(command_id=2, target=self.TARGET, fragments=(self.TARGET,)),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual([1, 2], focus_ids)
        self.assertIn("# retry=1 previous-command: 1", artifact)
        self.assertIn("began but never ended", artifact)
        self.assertEqual("success", record["status"])
        self.assertEqual(2, record["checks"][0]["command_id"])
        self.assertEqual(
            "success", talkback_check_verdict(artifact, 2, self.TARGET, (self.TARGET,))[0]
        )

    def test_a_second_never_ended_window_still_fails_red(self) -> None:
        windows = [
            _probe_window(command_id=1, target=self.TARGET, stopped="focus-result"),
            _probe_window(command_id=2, target=self.TARGET, stopped="focus-result"),
        ]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual([1, 2], focus_ids)
        self.assertEqual(1, artifact.count("# retry="))
        self.assertEqual("not-obtained", record["status"])
        self.assertEqual(2, record["checks"][0]["command_id"])
        self.assertEqual(
            "not-obtained", talkback_check_verdict(artifact, 2, self.TARGET, (self.TARGET,))[0]
        )

    def test_the_real_sweep5_never_ended_window_is_reissued_and_its_successor_decides(self) -> None:
        # The command-15 fixture is VERBATIM from run 46088630336's light-1.3 middle artifact: the
        # window opened and only TalkBack's own "TalkBack on" was spoken inside it. The reissue under
        # id 16 speaks the target, and both the host record and the artifact derive that successor.
        windows = [
            {
                "id": 15,
                "target": self.TARGET,
                "began": True,
                "completed": False,
                "accepted": True,
                "problem": "command id=15's speech window never ended",
                "lines": list(_SWEEP5_NEVER_ENDED),
            },
            _probe_window(command_id=16, target=self.TARGET, fragments=(self.TARGET,)),
        ]
        record, focus_ids, artifact = self._drive(windows, start_sequence=14)
        self.assertEqual([15, 16], focus_ids)
        self.assertIn("# retry=1 previous-command: 15", artifact)
        self.assertIn("began but never ended", artifact)
        self.assertEqual("success", record["status"])
        self.assertEqual(16, record["checks"][0]["command_id"])
        self.assertEqual(
            "success", talkback_check_verdict(artifact, 16, self.TARGET, (self.TARGET,))[0]
        )
        # The first window itself is still red in isolation: the reissue earns a new window, it
        # never relabels the old one.
        self.assertEqual(
            "not-obtained", talkback_check_verdict(artifact, 15, self.TARGET, (self.TARGET,))[0]
        )

    def test_a_structurally_broken_window_is_reported_red(self) -> None:
        # The artifact itself carries a duplicated begin stage, so the window is structurally
        # broken rather than lost or silent; it is reported red without a reissue.
        window = _probe_window(command_id=1, target=self.TARGET)
        lines = list(window["lines"])
        lines.insert(3, lines[2])
        window = dict(
            window,
            lines=lines,
            problem="command id=1 records begin more than once",
        )
        record, focus_ids, artifact = self._drive([window])
        self.assertEqual([1], focus_ids)
        self.assertNotIn("# retry=", artifact)
        self.assertEqual("not-obtained", record["status"])

    def test_a_spoken_window_is_not_retried(self) -> None:
        windows = [_probe_window(command_id=1, target=self.TARGET, fragments=(self.TARGET,))]
        record, focus_ids, artifact = self._drive(windows)
        self.assertEqual([1], focus_ids)
        self.assertNotIn("# retry=", artifact)
        self.assertEqual("success", record["status"])


class TalkbackFailureStage(unittest.TestCase):
    """The `# <stage> failed:` line names the gate that actually failed.

    An enable failure keeps the old `# enable failed:` label, while the readiness wait, the prompt
    settle and the speech pass each name their own stage: a failure AFTER a successful enable is
    never recorded as an enable failure.
    """

    TARGET = "日用品"

    class _StageSampler(TalkbackSilentWindowRetry._RetrySampler):
        def __init__(
            self,
            evidence: Path,
            *,
            enable: dict[str, object] | None = None,
            ready_error: str = "",
            settle: dict[str, object] | None = None,
            windows: list[dict[str, object]] | None = None,
            screenshot_error: str = "",
        ) -> None:
            super().__init__(evidence, windows or [])
            self.enable = (
                dict(enable)
                if enable is not None
                else {
                    "status": "success",
                    "enabled_components": ["component"],
                    "enabled_services_file": "talkback-enabled-presentation-home.txt",
                    "talkback_bound": True,
                    "reason": "",
                }
            )
            self.ready_error = ready_error
            self.settle = (
                dict(settle)
                if settle is not None
                else {"clears": 0, "quiet_after_round": 2}
            )
            self.screenshot_error = screenshot_error

        def enable_talkback(self, stem: str) -> dict[str, object]:
            return dict(self.enable)

        def wait_talkback_ready(self, stem: str) -> dict[str, object]:
            if self.ready_error:
                raise SampleError(self.ready_error)
            return {"status": "ready", "waited_s": 0.0, "polls": 1, "fragments": 1}

        def settle_notification_permission_dialog(self, stem: str) -> dict[str, object]:
            return dict(self.settle)

        def screenshot(self, stem: str) -> Path:
            raise SampleError(self.screenshot_error)

    def _drive(
        self,
        *,
        enable: dict[str, object] | None = None,
        ready_error: str = "",
        settle: dict[str, object] | None = None,
        windows: list[dict[str, object]] | None = None,
        screenshot_error: str = "",
        target_screenshots: bool = False,
    ) -> str:
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = self._StageSampler(
                evidence,
                enable=enable,
                ready_error=ready_error,
                settle=settle,
                windows=windows,
                screenshot_error=screenshot_error,
            )
            sampler.p806_talkback_screen(
                Screen(
                    "presentation-home",
                    (),
                    PRESENTATION_CATEGORY_DAILY,
                    speech=(SpeechCheck(self.TARGET, (self.TARGET,)),),
                ),
                target_screenshots=target_screenshots,
            )
            return (evidence / "talkback-presentation-home.txt").read_text(encoding="utf-8")

    def test_a_failed_enable_keeps_the_enable_label(self) -> None:
        artifact = self._drive(
            enable={
                "status": "not-obtained",
                "enabled_components": [],
                "enabled_services_file": "talkback-enabled-presentation-home.txt",
                "talkback_bound": False,
                "reason": "the device ships no TalkBack service",
            }
        )
        self.assertIn("# enable failed: the device ships no TalkBack service", artifact)
        self.assertNotIn("# readiness failed:", artifact)
        self.assertNotIn("# speech failed:", artifact)

    def test_a_readiness_timeout_is_a_readiness_failure_not_an_enable_failure(self) -> None:
        artifact = self._drive(ready_error="TalkBack never spoke inside 90s")
        self.assertIn("# enable: success", artifact)
        self.assertIn("# readiness failed: TalkBack never spoke inside 90s", artifact)
        self.assertNotIn("# enable failed:", artifact)
        self.assertNotIn("# speech failed:", artifact)

    def test_a_prompt_that_outlives_the_settle_names_its_own_gate(self) -> None:
        artifact = self._drive(
            settle={
                "clears": 0,
                "quiet_after_round": None,
                "reason": "the last round still rendered the prompt",
                "artifact": "notification-dialog-presentation-home.txt",
            }
        )
        self.assertIn("# enable: success", artifact)
        # The bound no longer claims the prompt was still there: a last round that was quiet once
        # still ends red, so the red is "no two consecutive quiet reads within the bound".
        self.assertIn(
            "# notification-prompt failed: the Accessibility Suite notification prompt did not "
            "reach 2 consecutive quiet reads within",
            artifact,
        )
        self.assertIn("the last round still rendered the prompt", artifact)
        self.assertNotIn("# enable failed:", artifact)
        self.assertNotIn("# speech failed:", artifact)

    def test_a_prompt_closed_in_every_round_but_returning_is_not_a_missed_close(self) -> None:
        # The real shape that froze `presentation-home`: every round closed the prompt, no round
        # stayed quiet, and no round raised its own reason. Calling that "the last round did not
        # close it" is false; the note must report the terminal round's clears and observed returns.
        artifact = self._drive(
            settle={
                "clears": 4,
                "quiet_after_round": None,
                "reason": "",
                "last_state": "true",
                "observed_returns": 3,
                "artifact": "notification-dialog-presentation-home.txt",
            }
        )
        self.assertIn("# notification-prompt failed:", artifact)
        self.assertIn("closed 4 times", artifact)
        self.assertIn("3 of the following observations", artifact)
        self.assertNotIn("the last round did not close it", artifact)
        self.assertNotIn("# command:", artifact)

    def test_a_screenshot_failure_in_the_speech_pass_names_the_speech_gate(self) -> None:
        # The only SampleError the speech pass itself raises is a blank/missing screenshot, after
        # the target's window decided; it must not be blamed on an earlier gate.
        artifact = self._drive(
            windows=[_probe_window(command_id=1, target=self.TARGET, fragments=(self.TARGET,))],
            screenshot_error="screenshot talkback-presentation-home-cmd-1 is missing or blank",
            target_screenshots=True,
        )
        self.assertIn("# enable: success", artifact)
        self.assertIn(
            "# speech failed: screenshot talkback-presentation-home-cmd-1 is missing or blank",
            artifact,
        )
        self.assertNotIn("# enable failed:", artifact)
        self.assertNotIn("# notification-prompt failed:", artifact)


class PresentationSettleGate(unittest.TestCase):
    """`presentation-home`'s zero-command failure: the settle gate decides before any speech.

    A prompt-free settle passes on two consecutive quiet reads and the target's own command goes
    out. A prompt that survives the bounded rounds keeps the command gate shut, so no speech can be
    driven into the window it owns.
    """

    TARGET = "日用品"

    class _RealSettleSampler(TalkbackSilentWindowRetry._RetrySampler):
        """The production settle over a scripted guard: `True` closed, `False` quiet, `"fail"` raised."""

        def __init__(
            self, evidence: Path, windows: list[dict[str, object]], answers: list[object]
        ) -> None:
            super().__init__(evidence, windows)
            self.answers = list(answers)

        def settle_notification_permission_dialog(self, stem: str) -> dict[str, object]:
            return Sampler.settle_notification_permission_dialog(self, stem)

        def handle_notification_permission_dialog(self) -> bool:
            if not self.answers:
                raise AssertionError("the settle read past the scripted answers")
            answer = self.answers.pop(0)
            if answer == "fail":
                raise SampleError(
                    "the Accessibility Suite notification prompt did not close after "
                    "3 gestures (double, single, double)"
                )
            return bool(answer)

        def handle_system_anr_dialog(self, context: str, tree: str | None = None) -> bool:
            # These rounds' scripted answers are the prompt's; every window here is the app's own.
            return False

    def _drive(
        self,
        answers: list[object],
        windows: list[dict[str, object]],
    ) -> tuple[dict[str, object], list[int], str, str]:
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = self._RealSettleSampler(evidence, windows, answers)
            with mock.patch("android_fontscale.sampler.time.sleep"):
                record = sampler.p806_talkback_screen(
                    Screen(
                        "presentation-home",
                        (),
                        PRESENTATION_CATEGORY_DAILY,
                        speech=(SpeechCheck(self.TARGET, (self.TARGET,)),),
                    ),
                    target_screenshots=False,
                )
            artifact = (evidence / "talkback-presentation-home.txt").read_text(encoding="utf-8")
            settle = (evidence / "notification-dialog-presentation-home.txt").read_text(
                encoding="utf-8"
            )
        return record, sampler.focus_ids, artifact, settle

    def test_no_prompt_passes_after_two_quiet_reads_and_drives_the_command(self) -> None:
        windows = [_probe_window(command_id=1, target=self.TARGET, fragments=(self.TARGET,))]
        record, focus_ids, artifact, settle = self._drive([False, False], windows)
        self.assertEqual("success", record["status"])
        self.assertEqual([1], focus_ids)
        self.assertIn("# notification-prompt: clears=0 quiet_after_round=2", artifact)
        self.assertIn("round=1 prompt=false", settle)
        self.assertIn("round=2 prompt=false", settle)
        self.assertNotIn("round=3", settle)
        self.assertNotIn("# notification-prompt failed:", artifact)

    def test_a_prompt_that_never_settles_keeps_the_command_gate_shut(self) -> None:
        record, focus_ids, artifact, settle = self._drive(
            ["fail"] * NOTIFICATION_DIALOG_SETTLE_ROUNDS, []
        )
        self.assertEqual("not-obtained", record["status"])
        self.assertEqual([], focus_ids)
        self.assertIn("quiet_after_round=still-present", settle)
        self.assertIn(
            "did not reach 2 consecutive quiet reads within "
            f"{NOTIFICATION_DIALOG_SETTLE_ROUNDS} rounds",
            artifact,
        )
        # The terminal round raised its own reason; it is quoted, not replaced by a bound claim.
        self.assertIn("did not close after 3 gestures", artifact)
        self.assertIn("# notification-prompt failed:", artifact)
        self.assertNotIn("# command:", artifact)

    def test_a_prompt_closed_every_round_without_a_quiet_read_keeps_the_gate_shut(self) -> None:
        # The real production wiring, not a stub: the settle itself returns clears=6,
        # observed_returns=5 (no baseline on round 1), last_state=true and no quiet round.
        record, focus_ids, artifact, settle = self._drive(
            [True] * NOTIFICATION_DIALOG_SETTLE_ROUNDS, []
        )
        self.assertEqual("not-obtained", record["status"])
        self.assertEqual([], focus_ids)
        rounds = NOTIFICATION_DIALOG_SETTLE_ROUNDS
        self.assertIn("quiet_after_round=still-present", settle)
        self.assertIn(f"clears={rounds}", settle)
        # The talkback header must repeat the same label, so the helper is proven at its call site
        # rather than only in the settle artifact's own text.
        self.assertIn(
            f"# notification-prompt: clears={rounds} quiet_after_round=still-present", artifact
        )
        self.assertIn(f"closed {rounds} times", artifact)
        self.assertIn(f"{rounds - 1} of the following observations", artifact)
        self.assertIn(
            "did not reach 2 consecutive quiet reads within "
            f"{rounds} rounds",
            artifact,
        )
        self.assertNotIn("# command:", artifact)

    def test_a_last_round_quiet_once_reports_insufficient_quiet_and_keeps_the_gate_shut(
        self,
    ) -> None:
        # Five closes then one quiet read: the bound ended one quiet read short, so the artifact
        # must not say the prompt was still present, and no command may be driven.
        rounds = NOTIFICATION_DIALOG_SETTLE_ROUNDS
        record, focus_ids, artifact, settle = self._drive(
            [True] * (rounds - 1) + [False], []
        )
        self.assertEqual("not-obtained", record["status"])
        self.assertEqual([], focus_ids)
        self.assertIn("quiet_after_round=insufficient-quiet", settle)
        self.assertIn(f"round={rounds} prompt=false", settle)
        self.assertIn(f"clears={rounds - 1}", settle)
        self.assertIn(
            f"# notification-prompt: clears={rounds - 1} quiet_after_round=insufficient-quiet",
            artifact,
        )
        self.assertIn("never reached 2 consecutive quiet reads", artifact)
        self.assertIn(
            "did not reach 2 consecutive quiet reads within " f"{rounds} rounds",
            artifact,
        )
        self.assertNotIn("present again", artifact)
        self.assertNotIn("# command:", artifact)


class TalkbackRetryPredicates(unittest.TestCase):
    """The retry predicates are decisions about the artifact, not about elapsed time.

    Five shapes, five outcomes:
    - focus-refused + a named transient -> reissue (`focus_retry_reason`);
    - completed, accepted, no utterance -> reissue (`talkback_silent_retry_reason`);
    - no probe `command` stage at all -> reissue (`talkback_lost_command_retry_reason`);
    - opened and never ended -> reissue (`talkback_never_ended_retry_reason`, D-369 E2g);
    - an inconsistent stage sequence inside a COMPLETED window -> red as it stands.
    """

    TARGET = "日用品"

    def _window(self, **kwargs: object) -> dict[str, object]:
        return _probe_window(command_id=1, target=self.TARGET, **kwargs)

    def test_only_a_completed_accepted_window_without_its_own_utterance_is_silent(self) -> None:
        self.assertIn("no utterance", talkback_silent_retry_reason(self._window()))
        self.assertEqual(
            "", talkback_silent_retry_reason(self._window(fragments=(self.TARGET,)))
        )
        # A fragment before the begin stage belongs to another command's window.
        self.assertIn(
            "no utterance",
            talkback_silent_retry_reason(
                self._window(pre_begin=(_spoken(self.TARGET, utterance_id="prior"),))
            ),
        )
        # A refused focus has its own named transient (`focus_retry_reason`), not this one.
        self.assertEqual(
            "", talkback_silent_retry_reason(self._window(accepted=False))
        )
        # A broken completed window is not re-rolled either.
        self.assertEqual(
            "",
            talkback_silent_retry_reason(self._window(problem="command id=1 began more than one window")),
        )
        # A window that began but never ended owns its own transient (D-369 E2g), not this one.
        self.assertEqual(
            "",
            talkback_silent_retry_reason(self._window(stopped="focus-result")),
        )

    def test_only_a_window_without_the_probe_command_stage_is_lost(self) -> None:
        self.assertIn(
            "never reached the probe",
            talkback_lost_command_retry_reason(self._window(stopped="nothing")),
        )
        self.assertEqual(
            "",
            talkback_lost_command_retry_reason(self._window()),
        )
        # Began but never ended: its own transient (D-369 E2g), not a lost delivery.
        self.assertEqual(
            "",
            talkback_lost_command_retry_reason(self._window(stopped="focus-result")),
        )
        # A completed window with an inconsistent stage sequence is deterministic too.
        self.assertEqual(
            "",
            talkback_lost_command_retry_reason(
                self._window(problem="command id=1 began more than one window")
            ),
        )


class TalkbackNeverEndedRetry(unittest.TestCase):
    """D-369 E2g: an opened-but-never-closed window is its own transient, derived from the rows.

    The predicate reads the probe's own `speech-window-begin`/`speech-window-end` stages for the
    command id (the same scan the isolator uses), so a target-not-found window that never opened a
    speech window stays outside it, and a completed window can never trip it.
    """

    def test_the_sweep5_window_is_an_opened_never_closed_transient(self):
        window, problem = isolate_talkback_window(_artifact(*_SWEEP5_NEVER_ENDED), 15)
        self.assertEqual(list(_SWEEP5_NEVER_ENDED), window)
        self.assertEqual("command id=15's speech window never ended", problem)
        self.assertTrue(talkback_window_began(window, 15))
        fixture = {
            "id": 15,
            "began": True,
            "completed": False,
            "accepted": True,
            "problem": problem,
            "lines": window,
        }
        self.assertTrue(talkback_window_never_ended(fixture))
        self.assertIn("began but never ended", talkback_never_ended_retry_reason(fixture))

    def test_a_completed_window_is_not_this_transient(self):
        fixture = _probe_window(command_id=1, target="日用品")
        self.assertFalse(talkback_window_never_ended(fixture))
        self.assertEqual("", talkback_never_ended_retry_reason(fixture))

    def test_a_target_not_found_window_never_opened_its_speech_window(self):
        # No begin stage: the probe stopped at `target ... found=false`. The reissue is for an
        # OPENED window only; this stays a red target rather than a cold-start transient.
        encoded = base64.b64encode("日用品".encode("utf-8")).decode("ascii")
        rows = (
            f'I/ULA11Y  ( 4733): command action=focus id=9 needle64={encoded} target="日用品"',
            "I/ULA11Y  ( 4733): target id=9 found=false root=null",
        )
        window, problem = isolate_talkback_window(_artifact(*rows), 9)
        self.assertEqual("command id=9 carries no begin stage", problem)
        fixture = {
            "id": 9,
            "began": True,
            "completed": False,
            "accepted": False,
            "problem": problem,
            "lines": window,
        }
        self.assertFalse(talkback_window_never_ended(fixture))
        self.assertEqual("", talkback_never_ended_retry_reason(fixture))

    def test_the_never_ended_budget_bounds_the_command_cap(self):
        self.assertEqual(1, TALKBACK_NEVER_ENDED_RETRY_BUDGET)
        self.assertEqual(5, TALKBACK_COMMAND_ATTEMPTS)


class TalkbackWindowBegan(unittest.TestCase):
    """The probe's stage-1 fact is DERIVED from the window rows, never supplied by the caller.

    Both real and fixture windows are checked here: the seven-line lost artifact has no probe row at
    all, while a window that logs its `command …` row and then never ends still began. This is the
    fact `talkback_lost_command_retry_reason` discriminates on, so a future change that assumes the
    fact (or drops its derivation) reds here and on the reissue tests.
    """

    def test_the_real_lost_command_artifact_has_no_command_stage(self) -> None:
        self.assertEqual(7, len(_LOST_COMMAND_ARTIFACT))
        self.assertEqual("# command: 1", _LOST_COMMAND_ARTIFACT[-1])
        self.assertFalse(
            any(
                line.startswith(("V/", "D/", "I/", "E/", "W/", "F/"))
                for line in _LOST_COMMAND_ARTIFACT
            )
        )
        self.assertFalse(talkback_window_began(list(_LOST_COMMAND_ARTIFACT), 1))
        window, problem = isolate_talkback_window(_artifact(*_LOST_COMMAND_ARTIFACT), 1)
        self.assertEqual([], window)
        self.assertEqual("command id=1 never began a speech window", problem)

    def test_a_command_stage_without_a_window_end_still_began(self) -> None:
        fixture = _probe_window(command_id=7, target="日用品", stopped="focus-result")
        self.assertTrue(talkback_window_began(fixture["lines"], 7))
        self.assertEqual("command id=7's speech window never ended", fixture["problem"])
        self.assertEqual("", talkback_lost_command_retry_reason(fixture))

    def test_a_command_stage_for_another_id_is_not_this_window(self) -> None:
        fixture = _probe_window(command_id=2, target="日用品", stopped="focus-result")
        self.assertFalse(talkback_window_began(fixture["lines"], 3))

    def test_the_lost_reissue_depends_on_the_derived_began_fact(self) -> None:
        lost = _probe_window(command_id=1, target="日用品", stopped="nothing")
        self.assertFalse(lost["began"])
        self.assertIn("never reached the probe", talkback_lost_command_retry_reason(lost))
        # Force the fact and the lost transient disappears: this is what a "began is always true"
        # change does to the reissue test below.
        self.assertEqual(
            "", talkback_lost_command_retry_reason(dict(lost, began=True))
        )

    def test_the_fixture_shape_matches_the_production_isolator(self) -> None:
        # The fixtures must carry production's own window slice and problem text; a fixture with an
        # empty problem is what let a `problem`-based regression pass unnoticed.
        never_ended = _probe_window(command_id=1, target="日用品", stopped="focus-result")
        window, problem = isolate_talkback_window(
            _artifact(*never_ended["lines"]), 1
        )
        self.assertEqual(never_ended["lines"], window)
        self.assertEqual(never_ended["problem"], problem)
        lost = _probe_window(command_id=1, target="日用品", stopped="nothing")
        lost_window, lost_problem = isolate_talkback_window(_artifact(*lost["lines"]), 1)
        self.assertEqual([], lost_window)
        self.assertEqual(lost["problem"], lost_problem)


class HostProvenanceChannel(unittest.TestCase):
    """E2: the on-host diagnostic channel, and the provenance a gate reads back.

    Five decision branches: (a) the hosted runner records `cloud`, (b) both local factors admit
    `local-diagnostic`, (c) one factor alone keeps today's refusal word for word, (d) GitHub
    Actions never relabels its own output, (e) the gate fails closed on a `local-diagnostic`
    artifact and on any provenance value it does not accept, before any per-screen criterion runs.
    The remaining tests carry those decisions into the CLI and the `host.json` stamp.
    """

    SHA = "a" * 40
    # Every environment key the decision reads; "" is the absent state, which is also what CI must
    # never leak into these cases (the whole point is that the decision reads only these keys).
    ENVIRONMENT_KEYS = (
        "GITHUB_ACTIONS",
        "RUNNER_ENVIRONMENT",
        "RUNNER_OS",
        sampler_module.LOCAL_DIAGNOSTIC_ENV,
    )
    HOSTED_LINUX = {
        "GITHUB_ACTIONS": "true",
        "RUNNER_ENVIRONMENT": "github-hosted",
        "RUNNER_OS": "Linux",
    }

    def environment(self, **overrides: str) -> object:
        return mock.patch.dict(
            os.environ, {**{key: "" for key in self.ENVIRONMENT_KEYS}, **overrides}
        )

    def gate(
        self, evidence: Path, provenance: object, *, null_value: bool = False
    ) -> tuple[int, str, mock.Mock, mock.Mock]:
        """Write one host.json and run the real gate entry; the criteria are stubbed out."""
        evidence.mkdir(parents=True, exist_ok=True)
        host: dict[str, object] = {"sha": self.SHA, "profile": "presentation"}
        if provenance is not None:
            host["provenance"] = provenance
        elif null_value:
            host["provenance"] = None
        (evidence / "host.json").write_text(json.dumps(host), encoding="utf-8")
        criteria = mock.Mock(return_value=[])
        plan = mock.Mock(return_value=[])
        stderr = io.StringIO()
        with (
            mock.patch.object(sampler_module, "gate_profile_problems", criteria),
            mock.patch.object(sampler_module, "gate_evidence_plan_problems", plan),
            contextlib.redirect_stderr(stderr),
        ):
            code = sampler_module.main(
                [
                    "gate",
                    "--evidence",
                    str(evidence),
                    "--sha",
                    self.SHA,
                    "--profile",
                    PRESENTATION_PROFILE_NAME,
                ]
            )
        return code, stderr.getvalue(), criteria, plan

    def test_a_hosted_linux_runner_records_cloud(self) -> None:
        with self.environment(**self.HOSTED_LINUX):
            self.assertEqual("cloud", sampler_module.resolve_provenance("cloud", False))

    def test_a_development_host_refuses_the_cloud_provenance(self) -> None:
        # Reached through the decision, not through `require_cloud_runner` directly: the refusal a
        # host without the runner triple gets is the cloud branch's own guard, so a device run can
        # never stamp the one class `gate` accepts.
        with self.environment():
            with self.assertRaises(SampleError) as refused:
                sampler_module.resolve_provenance("cloud", False)
        self.assertIn(
            "this rig only runs on a GitHub-hosted Linux runner",
            str(refused.exception),
        )

    def test_both_factors_admit_a_local_diagnostic(self) -> None:
        with self.environment(**{sampler_module.LOCAL_DIAGNOSTIC_ENV: "1"}):
            self.assertEqual(
                "local-diagnostic", sampler_module.resolve_provenance("local-diagnostic", True)
            )

    def test_one_factor_alone_keeps_todays_refusal_word_for_word(self) -> None:
        with self.environment():
            with self.assertRaises(SampleError) as cloud_guard:
                sampler_module.require_cloud_runner()
            for flag, variable in ((True, False), (False, True)):
                with self.subTest(flag=flag, variable=variable):
                    with self.environment(
                        **({sampler_module.LOCAL_DIAGNOSTIC_ENV: "1"} if variable else {})
                    ):
                        with self.assertRaises(SampleError) as refused:
                            sampler_module.resolve_provenance("local-diagnostic", flag)
                    # The same guard, so the text cannot drift from the default path's.
                    self.assertEqual(str(cloud_guard.exception), str(refused.exception))
                    self.assertIn(
                        "this rig only runs on a GitHub-hosted Linux runner",
                        str(refused.exception),
                    )

    def test_github_actions_refuses_to_relabel_its_own_output(self) -> None:
        with self.environment(
            **self.HOSTED_LINUX, **{sampler_module.LOCAL_DIAGNOSTIC_ENV: "1"}
        ):
            with self.assertRaises(SampleError) as refused:
                sampler_module.resolve_provenance("local-diagnostic", True)
        message = str(refused.exception)
        self.assertIn("GitHub Actions", message)
        self.assertIn("diagnostic", message)
        # Not the runner-triple refusal: the run is on a hosted runner and still says no.
        self.assertNotIn("only runs on a GitHub-hosted Linux runner", message)

    def test_the_gate_fails_closed_on_a_local_diagnostic_artifact(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            code, stderr, criteria, plan = self.gate(Path(temp), "local-diagnostic")
        self.assertEqual(1, code)
        self.assertIn("local diagnostic", stderr)
        self.assertIn("not device evidence", stderr)
        # No criterion ran, so a later per-screen problem cannot make it look judged.
        criteria.assert_not_called()
        plan.assert_not_called()
        self.assertNotIn("screenshot missing", stderr)

    def test_the_gate_fails_closed_on_an_unknown_provenance(self) -> None:
        # `cloud` is the one class a device run may claim, and a keyless artifact is the pre-key
        # window. A typo, a hand-edit or a future class is neither, so it must not reach the
        # criteria that could assemble a pass out of it — and it must not read as the local channel.
        with tempfile.TemporaryDirectory() as temp:
            code, stderr, criteria, plan = self.gate(Path(temp), "local")
        self.assertEqual(1, code)
        self.assertIn("'local'", stderr)
        self.assertIn("unknown provenance", stderr)
        self.assertNotIn("local diagnostic", stderr)
        criteria.assert_not_called()
        plan.assert_not_called()

    def test_a_cloud_artifact_reaches_the_criteria(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            code, stderr, criteria, plan = self.gate(Path(temp), "cloud")
        # Not a pass: the two stubbed criterion functions return no problems, but the host.json
        # lacks font_scale and ui_mode and the directory has no screenshots, so the unstubbed
        # checks still fail it. What this case proves is that the provenance branch did not fire.
        self.assertEqual(1, code)
        self.assertNotIn("local diagnostic", stderr)
        criteria.assert_called_once()
        plan.assert_called_once()

    def test_an_artifact_without_the_key_keeps_todays_judging(self) -> None:
        # Deliberate: the provenance rule judges a keyless artifact as `cloud`, so evidence
        # captured before the key existed is judged exactly as before. Recorded as a residual.
        with tempfile.TemporaryDirectory() as temp:
            _code, stderr, criteria, plan = self.gate(Path(temp), None)
        self.assertNotIn("local diagnostic", stderr)
        criteria.assert_called_once()
        plan.assert_called_once()

    def test_an_explicit_null_provenance_is_judged_like_a_missing_key(self) -> None:
        # The compatibility window covers both shapes of "the key carries nothing": a replayed
        # artifact is not refused over a key whose value it never filled in.
        with tempfile.TemporaryDirectory() as temp:
            _code, _stderr, criteria, plan = self.gate(Path(temp), None, null_value=True)
        criteria.assert_called_once()
        plan.assert_called_once()

    def test_the_cli_carries_both_factors_into_the_run_decision(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            with mock.patch.object(sampler_module, "run", return_value=0) as run:
                self.assertEqual(
                    0,
                    sampler_module.main(
                        [
                            "run",
                            "--evidence",
                            temp,
                            "--sha",
                            self.SHA,
                            "--provenance",
                            "local-diagnostic",
                            "--diagnostic-opt-in",
                        ]
                    ),
                )
        args = run.call_args[0][0]
        self.assertEqual("local-diagnostic", args.provenance)
        self.assertTrue(args.diagnostic_opt_in)

    def test_the_cli_defaults_to_the_cloud_provenance_without_the_flag(self) -> None:
        with tempfile.TemporaryDirectory() as temp:
            with mock.patch.object(sampler_module, "run", return_value=0) as run:
                sampler_module.main(["run", "--evidence", temp, "--sha", self.SHA])
        args = run.call_args[0][0]
        self.assertEqual("cloud", args.provenance)
        self.assertFalse(args.diagnostic_opt_in)

    def test_run_stamps_the_decided_provenance_at_the_top_level_of_host_json(self) -> None:
        # The stamp sits inside run(), which needs a device: this guard is the one that goes red if
        # the key is dropped, or wired to anything but the decision's own return value.
        source = (
            Path(__file__).resolve().parents[2]
            / "tools"
            / "python"
            / "android_fontscale"
            / "sampler.py"
        ).read_text(encoding="utf-8")
        body = source[source.index("def run(") : source.index("def gate_seed_problems(")]
        self.assertIn(
            "provenance = resolve_provenance(args.provenance, args.diagnostic_opt_in)", body
        )
        self.assertIn('"provenance": provenance', body)


class UiModeApplyWiring(unittest.TestCase):
    """`Sampler.apply_ui_mode` must DELEGATE the bounded retry, not read back once itself.

    The `ui_mode_apply_and_readback` tests drive the retry through injected callbacks, so they stay
    green if this method inlines a single write/read and stops calling the helper. This test drives
    the method on a sampler whose `adb` answers the readback, and pins the write, the app restart
    and the readback per attempt plus the unchanged final message.
    """

    class _ReadbackSampler(Sampler):
        def __init__(self, evidence: Path, readbacks: list[str]) -> None:
            super().__init__(
                adb_serial=None,
                evidence=evidence,
                font_scale=1.3,
                avd_name="ul-presentation",
                ui_mode="light",
            )
            self.readbacks = list(readbacks)
            self.calls: list[tuple[str, ...]] = []

        def adb(self, *args: str, timeout: int = 60, best_effort: bool = False) -> str:
            self.calls.append(args)
            if args[:4] == ("shell", "cmd", "uimode", "night"):
                return self.readbacks.pop(0) if len(args) == 4 else ""
            return ""

    def _drive(
        self, readbacks: list[str]
    ) -> tuple[str, SampleError | None, list[tuple[str, ...]]]:
        with tempfile.TemporaryDirectory() as tmp:
            sampler = self._ReadbackSampler(Path(tmp), readbacks)
            try:
                with mock.patch("android_fontscale.sampler.time.sleep"):
                    mode = sampler.apply_ui_mode()
            except SampleError as caught:
                return "", caught, sampler.calls
        return mode, None, sampler.calls

    @staticmethod
    def _shape(calls: list[tuple[str, ...]]) -> list[str]:
        shape: list[str] = []
        for call in calls:
            if call == ("shell", "cmd", "uimode", "night", "no"):
                shape.append("write")
            elif call[:4] == ("shell", "am", "force-stop", APP_PACKAGE):
                shape.append("restart")
            elif call == ("shell", "cmd", "uimode", "night"):
                shape.append("read")
            else:
                shape.append("other")
        return shape

    def test_three_bad_readbacks_reissue_the_write_and_readback_three_times(self) -> None:
        _, error, calls = self._drive(["", "Unknown command: uimode", "Night mode: yes\n"])
        self.assertIsInstance(error, SampleError)
        # Each attempt repeats the WHOLE sequence — write, restart, read — so dropping the
        # delegation and reading back once leaves one `write` here.
        self.assertEqual(3, UI_MODE_READBACK_ATTEMPTS)
        self.assertEqual(
            ["write", "restart", "read"] * UI_MODE_READBACK_ATTEMPTS, self._shape(calls)
        )
        self.assertEqual(
            "ui_mode 'light' did not take effect: "
            + ui_mode_readback_problem("Night mode: yes\n", "light"),
            str(error),
        )

    def test_a_good_readback_writes_and_reads_once(self) -> None:
        mode, error, calls = self._drive(["Night mode: no\n"])
        self.assertIsNone(error)
        self.assertEqual("light", mode)
        self.assertEqual(["write", "restart", "read"], self._shape(calls))


# The system "application not responding" dialog of run 46182410748, rebuilt from the ids and titles
# in that run's `raw/light-1.0/wait.xml`, `scroll-probe.xml` and `raw/light-1.3/talkback-prefs-before.xml`:
# package `android`, the platform's own `aerr_close` / `aerr_wait` buttons and an `alertTitle`.
ANR_DIALOG_TITLE = "Android Accessibility Suite isn't responding"
ANR_WAIT_TAP = ("shell", "input", "tap", "540", "1387")
# "Close app" sits above "Wait" in the same dialog; no press may ever land on it.
ANR_CLOSE_TAP = ("shell", "input", "tap", "540", "1261")


def _anr_dialog(label: str = ANR_DIALOG_TITLE, *, package: str = "android") -> str:
    """The dialog tree in the cloud frame's shape, with every node's owning package set."""
    return (
        '<hierarchy rotation="0">'
        f'<node index="0" class="android.widget.FrameLayout" package="{package}" '
        'resource-id="" bounds="[28,952][1052,1513]">'
        f'<node index="0" class="android.widget.TextView" package="{package}" '
        f'resource-id="android:id/alertTitle" text="{label}" bounds="[133,1041][947,1159]"/>'
        f'<node index="1" class="android.widget.Button" package="{package}" '
        'resource-id="android:id/aerr_close" text="Close app" bounds="[70,1198][1010,1324]"/>'
        f'<node index="2" class="android.widget.Button" package="{package}" '
        'resource-id="android:id/aerr_wait" text="Wait" bounds="[70,1324][1010,1450]"/>'
        "</node></hierarchy>"
    )


ANR_DIALOG = _anr_dialog()


def _app_frame(text: str) -> str:
    return (
        '<hierarchy rotation="0"><node package="com.unifiedledger.android" resource-id="" '
        f'text="{text}" bounds="[0,0][1080,2400]"/></hierarchy>'
    )


_SCROLL_ABSENT = _app_frame("首页")
_SCROLL_PRESENT = (
    '<hierarchy rotation="0"><node package="com.unifiedledger.android" resource-id="" '
    'text="" bounds="[0,0][1080,2400]"/>'
    '<node package="com.unifiedledger.android" resource-id="" text="继续" '
    'bounds="[0,900][400,1000]"/></hierarchy>'
)


def _prefs_summary_frame(level: str) -> str:
    """The developer preferences screen with its Log output level row rendering `level`."""
    return (
        '<hierarchy rotation="0"><node package="com.google.android.marvin.talkback" '
        'resource-id="" bounds="[0,0][1080,2400]">'
        '<node package="com.google.android.marvin.talkback" resource-id="android:id/summary" '
        f'text="{level}" bounds="[84,600][996,700]"/>'
        "</node></hierarchy>"
    )


def _level_list_frame() -> str:
    """The single-choice level list the row's tap opens, with the literal VERBOSE entry."""
    return (
        '<hierarchy rotation="0"><node package="com.google.android.marvin.talkback" '
        'resource-id="" bounds="[0,0][1080,2400]">'
        '<node package="com.google.android.marvin.talkback" resource-id="" text="NONE" '
        'bounds="[84,200][996,300]"/>'
        '<node package="com.google.android.marvin.talkback" resource-id="" '
        f'text="{P806_TALKBACK_LEVEL}" bounds="[84,900][996,1000]"/>'
        "</node></hierarchy>"
    )


def _level_confirm_frame() -> str:
    """The framework confirmation dialog raised by the level change (`android:id/button1`)."""
    return (
        '<hierarchy rotation="0"><node package="android" resource-id="" bounds="[0,0][1080,2400]">'
        '<node package="android" resource-id="android:id/button1" text="OK" '
        'bounds="[600,1200][1000,1300]"/>'
        "</node></hierarchy>"
    )


class _DialogFrameSampler(Sampler):
    """A scripted device: per-stem frame queues and recorded commands, with no device behind them.

    A queue of one frame repeats it, so "the dialog never closes" and "the app frame stays put" are
    both expressible; a stem with no queue raises, which pins the guard's own dumps instead of
    letting an unscripted read look like an absent dialog.
    """

    def __init__(self, evidence: Path, frames: dict[str, list[str]] | None = None) -> None:
        super().__init__(
            adb_serial=None, evidence=evidence, font_scale=1.3, avd_name="ul-presentation"
        )
        self.frames = {stem: list(queue) for stem, queue in (frames or {}).items()}
        self.stems: list[str] = []
        self.commands: list[tuple[str, ...]] = []

    def dump(self, stem: str) -> str:
        self.stems.append(stem)
        queue = self.frames.get(stem)
        if not queue:
            raise AssertionError(f"the guard read {stem!r} with no frame scripted for it")
        return queue.pop(0) if len(queue) > 1 else queue[0]

    def adb(self, *args: str, **kwargs: object) -> str:
        self.commands.append(args)
        return ""


class SystemAnrDialogIdentityTests(unittest.TestCase):
    """D-369: the system not-responding dialog is recognised by structure, never by wording."""

    def test_the_dialog_is_read_by_its_own_ids_and_package(self) -> None:
        self.assertEqual(ANR_DIALOG_TITLE, system_anr_dialog_identity(ANR_DIALOG))
        # Each limb is required on its own: the owning package, both platform buttons and the title.
        self.assertIsNone(system_anr_dialog_identity(_anr_dialog(package="com.example.other")))
        self.assertIsNone(
            system_anr_dialog_identity(
                ANR_DIALOG.replace(f'resource-id="{SYSTEM_ANR_WAIT_ID}"', 'resource-id=""')
            )
        )
        self.assertIsNone(
            system_anr_dialog_identity(
                ANR_DIALOG.replace(f'resource-id="{SYSTEM_ANR_CLOSE_ID}"', 'resource-id=""')
            )
        )
        self.assertIsNone(
            system_anr_dialog_identity(
                ANR_DIALOG.replace('resource-id="android:id/alertTitle"', 'resource-id=""')
            )
        )

    def test_the_notification_prompt_and_an_app_frame_are_not_this_dialog(self) -> None:
        prompt = (
            '<hierarchy rotation="0"><node package="com.google.android.permissioncontroller" '
            'resource-id="com.android.permissioncontroller:id/grant_dialog" bounds="[0,0][1080,2400]">'
            '<node package="com.google.android.permissioncontroller" '
            'resource-id="com.android.permissioncontroller:id/permission_message" '
            'text="Allow Android Accessibility Suite to send you notifications?" '
            'bounds="[0,100][1080,200]"/>'
            '<node package="com.google.android.permissioncontroller" '
            'resource-id="com.android.permissioncontroller:id/permission_deny_button" '
            'text="Don\'t allow" bounds="[0,300][1080,400]"/></node></hierarchy>'
        )
        self.assertIsNone(system_anr_dialog_identity(prompt))
        self.assertIsNone(system_anr_dialog_identity(_app_frame(PRESENTATION_HOME_COUNT)))
        # The dialog's own words on an app frame are not an identity: the platform ids decide.
        decoy = (
            '<hierarchy rotation="0">'
            '<node package="com.unifiedledger.android" text="Close app" bounds="[0,0][10,10]"/>'
            '<node package="com.unifiedledger.android" text="Wait" bounds="[0,10][10,20]"/>'
            '<node package="com.unifiedledger.android" resource-id="android:id/alertTitle" '
            'text="Wait" bounds="[0,20][10,30]"/></hierarchy>'
        )
        self.assertIsNone(system_anr_dialog_identity(decoy))


class SystemAnrDialogDismissalTests(unittest.TestCase):
    """D-369: a foreign app's dialog is waited out; this product's own is never dismissed."""

    def test_dismissal_presses_wait_and_appends_one_line_per_dialog(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _DialogFrameSampler(evidence, {"system-anr-after": [_app_frame("首页")]})
            with mock.patch("android_fontscale.sampler.time.sleep"):
                self.assertTrue(
                    sampler.handle_system_anr_dialog("the scroll to 技术信息", tree=ANR_DIALOG)
                )
                self.assertTrue(
                    sampler.handle_system_anr_dialog("the scroll to 技术信息", tree=ANR_DIALOG)
                )
                # An ordinary app frame is not the dialog and costs no press.
                self.assertFalse(
                    sampler.handle_system_anr_dialog(
                        "the scroll to 技术信息", tree=_app_frame(PRESENTATION_HOME_COUNT)
                    )
                )
            lines = (evidence / SYSTEM_ANR_ARTIFACT).read_text(encoding="utf-8").splitlines()
        self.assertEqual(2, len(lines))
        self.assertIn(ANR_WAIT_TAP, sampler.commands)
        self.assertNotIn(ANR_CLOSE_TAP, sampler.commands)
        self.assertEqual(2, len(sampler.commands))
        self.assertIn("context=the scroll to 技术信息", lines[0])
        self.assertIn(f"label={ANR_DIALOG_TITLE!r}", lines[0])
        self.assertIn(f"press={SYSTEM_ANR_WAIT_ID}@540,1387 attempt=1 closed=true", lines[0])

    def test_an_unresponsive_product_app_raises_and_presses_nothing(self) -> None:
        for name in (PRODUCT_APP_LABEL, APP_PACKAGE):
            label = f"{name} isn't responding"
            with tempfile.TemporaryDirectory() as tmp:
                evidence = Path(tmp)
                sampler = _DialogFrameSampler(evidence)
                with self.assertRaises(SampleError) as raised:
                    sampler.handle_system_anr_dialog(
                        "screen 'presentation-home' marker '流水 · 共 6 笔'", tree=_anr_dialog(label)
                    )
                self.assertIn("names this product", str(raised.exception))
                self.assertIn(label, str(raised.exception))
                self.assertEqual([], sampler.commands)
                self.assertFalse((evidence / SYSTEM_ANR_ARTIFACT).exists())
        # A foreign app is the case the guard exists for, so it must not read as this product.
        self.assertFalse(system_anr_dialog_names_product(ANR_DIALOG_TITLE))

    def test_a_supplied_frame_that_fails_is_persisted_under_the_named_artifact(self) -> None:
        # Both fail-closed messages of this branch name `system-anr.xml`, and a polling caller's
        # frame was only on disk as `wait.xml`/`scroll-probe.xml`: a red run must not point at a
        # file it never wrote.
        own = _anr_dialog(f"{PRODUCT_APP_LABEL} isn't responding")
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _DialogFrameSampler(evidence)
            with self.assertRaises(SampleError) as raised:
                sampler.handle_system_anr_dialog("the scroll to 技术信息", tree=own)
            self.assertIn("see system-anr.xml", str(raised.exception))
            persisted = (evidence / "system-anr.xml").read_text(encoding="utf-8")
        self.assertEqual(own, persisted)
        # The supplied frame is persisted, not re-read: the guard spends no dump of its own.
        self.assertEqual([], sampler.stems)

    def test_a_dialog_that_will_not_close_raises_with_its_artifact(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _DialogFrameSampler(evidence, {"system-anr-after": [ANR_DIALOG]})
            with mock.patch("android_fontscale.sampler.time.sleep"):
                with self.assertRaises(SampleError) as raised:
                    sampler.handle_system_anr_dialog("the launch frame", tree=ANR_DIALOG)
            lines = (evidence / SYSTEM_ANR_ARTIFACT).read_text(encoding="utf-8").splitlines()
        message = str(raised.exception)
        self.assertIn(SYSTEM_ANR_ARTIFACT, message)
        self.assertIn(
            f"did not close after {SYSTEM_ANR_DISMISSAL_BUDGET} Wait presses", message
        )
        self.assertEqual(SYSTEM_ANR_DISMISSAL_BUDGET, len(lines))
        self.assertTrue(all("closed=false" in line for line in lines), lines)
        self.assertNotIn(ANR_CLOSE_TAP, sampler.commands)
        self.assertEqual(SYSTEM_ANR_DISMISSAL_BUDGET, len(sampler.commands))


class SystemAnrDialogPollingTests(unittest.TestCase):
    """D-369: a polled frame that IS the dialog is cleared, never taken as the app's frame."""

    def test_wait_for_change_keeps_the_original_baseline_across_the_dialog(self) -> None:
        previous = _app_frame("流水 · 共 5 笔")
        following = _app_frame(PRESENTATION_HOME_COUNT)
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _DialogFrameSampler(
                evidence,
                {
                    # The dialog, then the unchanged frame, then the step's own result. Adopting the
                    # dialog as the new baseline would return the unchanged frame as the answer.
                    "wait": [ANR_DIALOG, previous, following],
                    "system-anr-after": [previous],
                },
            )
            with mock.patch("android_fontscale.sampler.time.sleep"):
                frame = sampler.wait_for_change(previous, timeout_s=60)
            lines = (evidence / SYSTEM_ANR_ARTIFACT).read_text(encoding="utf-8").splitlines()
        self.assertEqual(following, frame)
        self.assertEqual(1, len(lines))
        self.assertIn("context=a frame awaited after a step", lines[0])
        # Two polls for the unchanged frame, and the dialog's own dismissal between them.
        self.assertEqual(["wait", "system-anr-after", "wait", "wait"], sampler.stems)

    def test_wait_for_polls_past_the_dialog_and_returns_the_app_frame(self) -> None:
        app = _app_frame(PRESENTATION_HOME_COUNT)
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _DialogFrameSampler(
                Path(tmp), {"wait": [ANR_DIALOG, app], "system-anr-after": [app]}
            )
            with mock.patch("android_fontscale.sampler.time.sleep"):
                frame = sampler.wait_for(PRESENTATION_HOME_COUNT, timeout_s=60)
        self.assertEqual(app, frame)
        # The dialog frame was never read as the app's own: it was dismissed, then polled past.
        self.assertEqual(["wait", "system-anr-after", "wait"], sampler.stems)


class _ScrollEndDialogSampler(_DialogFrameSampler):
    """The body-end end-of-scroll signal, without spending six real seconds to prove it.

    Production reads the same thing as `wait_for_change`'s own timeout: a swipe that leaves the
    frame unchanged is the end of the content. Here the unchanged frame raises it at once.
    """

    def wait_for_change(self, previous: str, timeout_s: int = 60, target: str = "") -> str:
        frame = self.dump("wait")
        if frame == previous:
            raise SampleError(f"the screen did not change within {timeout_s}s after the step")
        return frame


class SystemAnrDialogScrollTests(unittest.TestCase):
    """D-369: the dialog is cleared before a swipe, so it cannot swallow one and freeze the frame."""

    def _assert_cleared_before_first_swipe(
        self, sampler: _DialogFrameSampler, *, swipes: int
    ) -> None:
        """The Wait press is dispatched before the first swipe, and the swipe count is the bound."""
        kinds = [command[:3] for command in sampler.commands]
        taps = [index for index, kind in enumerate(kinds) if kind == ("shell", "input", "tap")]
        swipes_at = [
            index for index, kind in enumerate(kinds) if kind == ("shell", "input", "swipe")
        ]
        self.assertTrue(taps and swipes_at, sampler.commands)
        self.assertLess(taps[0], swipes_at[0])
        self.assertEqual(swipes, len(swipes_at))

    def test_scroll_to_clears_the_dialog_before_the_first_swipe(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _DialogFrameSampler(
                Path(tmp),
                {
                    "scroll-probe": [ANR_DIALOG, _SCROLL_ABSENT, _SCROLL_ABSENT],
                    "system-anr-after": [_SCROLL_ABSENT],
                    "wait": [_SCROLL_PRESENT],
                },
            )
            with mock.patch("android_fontscale.sampler.time.sleep"):
                tree = sampler.scroll_to("继续", max_swipes=3)
        self.assertEqual(_SCROLL_PRESENT, tree)
        self._assert_cleared_before_first_swipe(sampler, swipes=1)
        self.assertEqual(ANR_WAIT_TAP, sampler.commands[0])
        self.assertNotIn(ANR_CLOSE_TAP, sampler.commands)
        # The dialog's own frame was re-read as `scroll-probe` before the swipe was dispatched.
        self.assertEqual(
            ["scroll-probe", "system-anr-after", "scroll-probe", "wait"], sampler.stems
        )

    def test_scroll_to_body_end_clears_the_dialog_before_the_first_swipe(self) -> None:
        clipped = _expanded_dump("[84,2349][996,2358]", toggle_bounds="[84,2223][996,2349]")
        complete = _expanded_dump("[84,2017][812,2357]")
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _ScrollEndDialogSampler(
                Path(tmp),
                {
                    "scroll-probe": [ANR_DIALOG, clipped, clipped],
                    "system-anr-after": [clipped],
                    # The first swipe moves the content; the second one leaves it still, which is
                    # the end-of-scroll signal whose frame is the complete body.
                    "wait": [complete, complete],
                    "scroll-end": [complete],
                },
            )
            tree = sampler.scroll_to_body_end(PRESENTATION_TECHNICAL_EXPANDED, max_swipes=3)
        self.assertEqual(complete, tree)
        self._assert_cleared_before_first_swipe(sampler, swipes=2)
        self.assertEqual(ANR_WAIT_TAP, sampler.commands[0])
        self.assertNotIn(ANR_CLOSE_TAP, sampler.commands)
        self.assertEqual(
            ["scroll-probe", "system-anr-after", "scroll-probe", "wait", "wait", "scroll-end"],
            sampler.stems,
        )

    def _assert_swiped_from_the_app_window(
        self, sampler: _DialogFrameSampler, *, swipes: int
    ) -> None:
        """Every swipe comes from the app's 1080×2400 rect, never from the dialog's [28,952][1052,1513]."""
        self._assert_cleared_before_first_swipe(sampler, swipes=swipes)
        self.assertEqual(
            [("shell", "input", "swipe", "540", "1600", "540", "800", "400")] * swipes,
            [command for command in sampler.commands if command[:3] == ("shell", "input", "swipe")],
        )
        # Two presses in the first frame path, one more when the re-read was the dialog again.
        self.assertEqual(
            3,
            len([command for command in sampler.commands if command[:3] == ("shell", "input", "tap")]),
            sampler.commands,
        )

    def test_scroll_to_never_swipes_from_a_dialog_it_re_read(self) -> None:
        # The guard re-reads once after a dismissal, and that re-read can land on a dialog that has
        # just come back. A bare dump would make it both the swipe's geometry source and the
        # change baseline, so the swipe would be derived from the dialog's own rect.
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _DialogFrameSampler(
                Path(tmp),
                {
                    "scroll-probe": [ANR_DIALOG, ANR_DIALOG, ANR_DIALOG, _SCROLL_ABSENT],
                    "system-anr-after": [_SCROLL_ABSENT],
                    "wait": [_SCROLL_PRESENT],
                },
            )
            with mock.patch("android_fontscale.sampler.time.sleep"):
                tree = sampler.scroll_to("继续", max_swipes=3)
        self.assertEqual(_SCROLL_PRESENT, tree)
        self._assert_swiped_from_the_app_window(sampler, swipes=1)

    def test_the_body_end_scroll_never_swipes_from_a_dialog_it_re_read(self) -> None:
        clipped = _expanded_dump("[84,2349][996,2358]", toggle_bounds="[84,2223][996,2349]")
        complete = _expanded_dump("[84,2017][812,2357]")
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _ScrollEndDialogSampler(
                Path(tmp),
                {
                    "scroll-probe": [ANR_DIALOG, ANR_DIALOG, ANR_DIALOG, clipped],
                    "system-anr-after": [clipped],
                    "wait": [complete],
                    "scroll-end": [complete],
                },
            )
            tree = sampler.scroll_to_body_end(PRESENTATION_TECHNICAL_EXPANDED, max_swipes=3)
        self.assertEqual(complete, tree)
        self._assert_swiped_from_the_app_window(sampler, swipes=2)


class SystemAnrDialogPrefsRetryTests(unittest.TestCase):
    """D-369: a preferences read that lands on the dialog is retried, not reported as a missing row."""

    def test_talkback_log_level_setup_reads_past_the_dialog(self) -> None:
        prefs = _prefs_summary_frame(P806_TALKBACK_LEVEL)
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _DialogFrameSampler(
                evidence,
                {
                    # The level route's first read is the dialog, which is exactly the light-1.3
                    # shape: dismissing it proves the level was already VERBOSE instead of reporting
                    # "the developer preferences screen exposed no Log output level summary".
                    "talkback-prefs-before": [ANR_DIALOG, prefs],
                    "system-anr-after": [prefs],
                },
            )
            with mock.patch("android_fontscale.sampler.time.sleep"):
                record = sampler.talkback_log_level_setup()
            lines = (evidence / SYSTEM_ANR_ARTIFACT).read_text(encoding="utf-8").splitlines()
        self.assertEqual("success", record["status"])
        self.assertEqual(P806_TALKBACK_LEVEL, record["value"])
        self.assertEqual("already selected", record["reason"])
        self.assertNotIn("no Log output level summary", str(record["reason"]))
        self.assertIn(ANR_WAIT_TAP, sampler.commands)
        self.assertIn("context=the TalkBack developer preferences frame", lines[0])

    def test_a_dialog_on_the_level_list_read_is_cleared_and_the_attempt_continues(self) -> None:
        # This attempt got past the preferences frame, so a dialog on the LEVEL LIST read now used to
        # read as "list-not-opened" — a TalkBack fault the route never had. It is cleared and re-read
        # instead, and the attempt runs on to the level change.
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _DialogFrameSampler(
                evidence,
                {
                    "talkback-prefs-before": [_prefs_summary_frame("ERROR")],
                    "talkback-prefs-dialog": [ANR_DIALOG, _level_list_frame()],
                    "system-anr-after": [_level_list_frame()],
                    "talkback-prefs-confirm": [_level_confirm_frame()],
                    "talkback-prefs-after": [_prefs_summary_frame(P806_TALKBACK_LEVEL)],
                },
            )
            with mock.patch("android_fontscale.sampler.time.sleep"), mock.patch(
                "android_fontscale.sampler.TALKBACK_LEVEL_ENTRY_TIMEOUT_S", 1
            ):
                record = sampler.talkback_log_level_setup()
            artifact = evidence / SYSTEM_ANR_ARTIFACT
            self.assertTrue(
                artifact.exists(),
                "the dialog on the level-list read was never cleared: no system-anr.txt",
            )
            lines = artifact.read_text(encoding="utf-8").splitlines()
        self.assertEqual("success", record["status"])
        self.assertEqual(P806_TALKBACK_LEVEL, record["value"])
        self.assertEqual("success", record["attempts"][0]["outcome"])
        self.assertNotIn("list-not-opened", str(record["attempts"]))
        self.assertIn("context=the level list read for attempt 1", lines[0])
        self.assertIn(ANR_WAIT_TAP, sampler.commands)


class _ScriptedClock:
    """A monotonic clock that hands out one scripted value per read, repeating the last.

    The waits are deadline loops over the real clock, so a wall-clock test of the extension would
    either sleep the whole timeout or never reach it. Every read steps to the next value and the
    last value repeats, so a wait that must expire ends on a read past its deadline.
    """

    def __init__(self, *values: float) -> None:
        self.values = list(values)
        self.reads = 0

    def __call__(self) -> float:
        value = self.values[min(self.reads, len(self.values) - 1)]
        self.reads += 1
        return value


class SystemAnrWaitBudgetTests(unittest.TestCase):
    """D-369 (run 46202357780): a wait's budget excludes the time it spent clearing dialogs."""

    def test_a_wait_that_spent_its_deadline_clearing_still_observes_the_change(self) -> None:
        previous = _app_frame("流水 · 共 5 笔")
        following = _app_frame(PRESENTATION_HOME_COUNT)
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _DialogFrameSampler(
                Path(tmp),
                {"wait": [ANR_DIALOG, previous, following], "system-anr-after": [previous]},
            )
            # 20 s of the 30 s wait go to one dismissal, so the next poll reads at t=35 — past the
            # original deadline, inside the extended one — and that is where the change arrives.
            clock = _ScriptedClock(0, 0, 0, 20, 35)
            with mock.patch("android_fontscale.sampler.time.sleep"), mock.patch(
                "android_fontscale.sampler.time.monotonic", clock
            ):
                frame = sampler.wait_for_change(previous, timeout_s=30, target="back")
        self.assertEqual(following, frame)

    def test_wait_for_also_excludes_the_dismissal_time(self) -> None:
        app = _app_frame(PRESENTATION_HOME_COUNT)
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _DialogFrameSampler(
                Path(tmp), {"wait": [ANR_DIALOG, app], "system-anr-after": [app]}
            )
            clock = _ScriptedClock(0, 0, 0, 45, 50)
            with mock.patch("android_fontscale.sampler.time.sleep"), mock.patch(
                "android_fontscale.sampler.time.monotonic", clock
            ):
                frame = sampler.wait_for(PRESENTATION_HOME_COUNT, timeout_s=30)
        self.assertEqual(app, frame)

    def test_the_extension_cap_fails_closed_and_names_the_storm(self) -> None:
        previous = _app_frame("首页")
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _DialogFrameSampler(
                Path(tmp), {"wait": [ANR_DIALOG], "system-anr-after": [previous]}
            )
            # Two dismissals at 40 s each pass the 60 s per-wait cap; the next read never happens.
            clock = _ScriptedClock(0, 0, 0, 40, 40, 40, 80)
            with mock.patch("android_fontscale.sampler.time.sleep"), mock.patch(
                "android_fontscale.sampler.time.monotonic", clock
            ):
                with self.assertRaises(SystemDialogWaitTimeout) as raised:
                    sampler.wait_for_change(previous, timeout_s=180, target="back")
        message = str(raised.exception)
        self.assertTrue(raised.exception.capped)
        self.assertEqual(2, raised.exception.cleared)
        self.assertIn("cap", message)
        self.assertIn(f"({SYSTEM_ANR_WAIT_EXTENSION_S:g}s)", message)
        self.assertIn("2 system not-responding dialog(s)", message)
        self.assertIn("for back", message)
        self.assertIn(SYSTEM_ANR_ARTIFACT, message)

    def test_a_wait_that_cleared_nothing_keeps_the_plain_timeout(self) -> None:
        app = _app_frame(PRESENTATION_HOME_COUNT)
        with tempfile.TemporaryDirectory() as tmp:
            sampler = _DialogFrameSampler(Path(tmp), {"wait": [app]})
            clock = _ScriptedClock(0, 0, 0, 0, 100)
            with mock.patch("android_fontscale.sampler.time.sleep"), mock.patch(
                "android_fontscale.sampler.time.monotonic", clock
            ):
                with self.assertRaises(SampleError) as raised:
                    sampler.wait_for_change(app, timeout_s=30, target="back")
        self.assertNotIsInstance(raised.exception, SystemDialogWaitTimeout)
        self.assertEqual(
            "the screen did not change within 30s after the step; see wait.xml",
            str(raised.exception),
        )


class SystemStepReissueTests(unittest.TestCase):
    """D-369 (run 46202357780): a step whose input a cleared dialog swallowed is re-issued once."""

    def test_a_back_swallowed_by_a_cleared_dialog_is_reissued_once(self) -> None:
        previous = _app_frame("流水 · 共 5 笔")
        following = _app_frame(PRESENTATION_HOME_COUNT)
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _DialogFrameSampler(
                evidence,
                {
                    # Attempt 1: the dialog, then the unchanged frame until its wait expires.
                    # Attempt 2: the re-issued BACK lands and the frame changes.
                    "wait": [ANR_DIALOG, previous, previous, following],
                    "system-anr-after": [previous],
                },
            )
            clock = _ScriptedClock(0, 0, 0, 1, 1, 1, 1, 1, 200)
            with mock.patch("android_fontscale.sampler.time.sleep"), mock.patch(
                "android_fontscale.sampler.time.monotonic", clock
            ):
                frame = sampler.apply_step(BACK, previous)
            lines = (evidence / SYSTEM_ANR_ARTIFACT).read_text(encoding="utf-8").splitlines()
        self.assertEqual(following, frame)
        presses = [
            command for command in sampler.commands if command[:3] == ("shell", "input", "keyevent")
        ]
        self.assertEqual(1 + SYSTEM_STEP_REISSUE_BUDGET, len(presses))
        # The dismissal and the re-issue share one artifact; only the dismissal is a press record.
        self.assertEqual(1, len([line for line in lines if not line.startswith("#")]))
        reissues = [line for line in lines if line.startswith("# reissue=")]
        self.assertEqual(1, len(reissues))
        self.assertIn("target='back'", reissues[0])
        self.assertIn("cleared=1", reissues[0])

    def test_a_second_swallow_fails_with_the_same_precise_storm_error(self) -> None:
        previous = _app_frame("流水 · 共 5 笔")
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _DialogFrameSampler(
                evidence,
                {
                    # Both attempts meet a dialog inside the wait and then leave the frame alone.
                    "wait": [ANR_DIALOG, previous, previous, ANR_DIALOG, previous, previous],
                    "system-anr-after": [previous, previous],
                },
            )
            clock = _ScriptedClock(0, 0, 0, 1, 1, 1, 1, 1, 200, 200, 200, 200, 201, 300)
            with mock.patch("android_fontscale.sampler.time.sleep"), mock.patch(
                "android_fontscale.sampler.time.monotonic", clock
            ):
                with self.assertRaises(SystemDialogWaitTimeout) as raised:
                    sampler.apply_step(BACK, previous)
            lines = (evidence / SYSTEM_ANR_ARTIFACT).read_text(encoding="utf-8").splitlines()
        message = str(raised.exception)
        self.assertIn("re-issued once", message)
        self.assertIn("swallowed again", message)
        self.assertIn("1 system not-responding dialog(s)", message)
        self.assertIn("for back", message)
        self.assertIn(SYSTEM_ANR_ARTIFACT, message)
        self.assertEqual(1, len([line for line in lines if line.startswith("# reissue=")]))
        self.assertEqual(2, len([line for line in lines if not line.startswith("#")]))
        self.assertNotIn(ANR_CLOSE_TAP, sampler.commands)

    def test_a_swallowed_scroll_is_reissued_with_the_same_bounded_rule(self) -> None:
        class _ScrollSwallow(_DialogFrameSampler):
            """The first scroll lands on a swallowed swipe; the re-issue returns a changed frame."""

            def __init__(self, evidence: Path) -> None:
                super().__init__(evidence)
                self.calls = 0

            def scroll_to(self, label: str, max_swipes: int = 6, fully: bool = False) -> str:
                self.calls += 1
                if self.calls == 1:
                    raise SystemDialogWaitTimeout(
                        "the screen did not change within 30s after the step",
                        cleared=9,
                        capped=False,
                    )
                return "changed"

        with tempfile.TemporaryDirectory() as tmp:
            sampler = _ScrollSwallow(Path(tmp))
            with mock.patch("android_fontscale.sampler.time.sleep"):
                frame = sampler.apply_step(scroll_until("继续"), "tree")
            lines = (Path(tmp) / SYSTEM_ANR_ARTIFACT).read_text(encoding="utf-8").splitlines()
        self.assertEqual("changed", frame)
        self.assertEqual(1 + SYSTEM_STEP_REISSUE_BUDGET, sampler.calls)
        self.assertIn("# reissue=1", lines[0])
        self.assertIn("cleared=9", lines[0])
        self.assertIn("scroll to '继续'", lines[0])

    def test_typing_and_the_ime_dismissal_are_never_reissued(self) -> None:
        class _SwallowedSteps(_DialogFrameSampler):
            """The typed and IME steps raise the same shape a landing step would be retried on."""

            def __init__(self, evidence: Path) -> None:
                super().__init__(evidence)
                self.typed = 0
                self.dismissed = 0

            def type_into_field(self, field_label: str, text: str) -> str:
                self.typed += 1
                raise SystemDialogWaitTimeout("the wait cleared a dialog", cleared=1, capped=False)

            def hide_ime(self) -> str:
                self.dismissed += 1
                raise SystemDialogWaitTimeout("the wait cleared a dialog", cleared=1, capped=False)

        with tempfile.TemporaryDirectory() as tmp:
            sampler = _SwallowedSteps(Path(tmp))
            with mock.patch("android_fontscale.sampler.time.sleep"):
                for step in (input_text("退款金额", "3.00"), dismiss_ime()):
                    with self.assertRaises(SystemDialogWaitTimeout):
                        sampler.apply_step(step, "tree")
        self.assertEqual(1, sampler.typed)
        self.assertEqual(1, sampler.dismissed)

    def test_a_swallowed_body_end_swipe_is_not_a_scroll_end_and_is_reissued(self) -> None:
        # `scroll_to_body_end` reads its native end signal from the same `wait_for_change` timeout,
        # so the one branch that must not take it is the wait that cleared a dialog: the swipe was
        # swallowed, and only the step-level re-issue may answer that. This pins the branch the
        # cloud run needs and keeps the normal static-swipe end path untouched.
        clipped = _expanded_dump("[84,2349][996,2358]", toggle_bounds="[84,2223][996,2349]")

        class _SwallowedSwipe(_DialogFrameSampler):
            """Every body-end swipe's wait is a dialog-clearing timeout, never a change."""

            def __init__(self, evidence: Path, frame: str) -> None:
                super().__init__(evidence, {"scroll-probe": [frame]})
                self.body_end_calls = 0

            def scroll_to_body_end(self, marker: str, max_swipes: int = 8) -> str:
                self.body_end_calls += 1
                return super().scroll_to_body_end(marker, max_swipes=max_swipes)

            def wait_for_change(
                self, previous: str, timeout_s: int = 60, target: str = ""
            ) -> str:
                raise SystemDialogWaitTimeout(
                    f"the screen did not change within {timeout_s}s after the step",
                    cleared=1,
                    capped=False,
                )

        with tempfile.TemporaryDirectory() as tmp:
            direct = _SwallowedSwipe(Path(tmp), clipped)
            with self.assertRaises(SystemDialogWaitTimeout):
                direct.scroll_to_body_end(PRESENTATION_TECHNICAL_EXPANDED, max_swipes=2)
            # It reached the wait after one swipe and never read the end frame.
            self.assertEqual(1, direct.body_end_calls)
            self.assertEqual(
                1,
                len([c for c in direct.commands if c[:3] == ("shell", "input", "swipe")]),
            )
            self.assertNotIn("scroll-end", direct.stems)
        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _SwallowedSwipe(evidence, clipped)
            with self.assertRaises(SampleError) as raised:
                sampler.apply_step(scroll_until_body_end(PRESENTATION_TECHNICAL_EXPANDED, 2), "tree")
            lines = (evidence / SYSTEM_ANR_ARTIFACT).read_text(encoding="utf-8").splitlines()
        # The step was dispatched twice — the first swallow, then the one re-issue — and the second
        # swallow is red through the same precise error.
        self.assertEqual(1 + SYSTEM_STEP_REISSUE_BUDGET, sampler.body_end_calls)
        self.assertIn("swallowed again", str(raised.exception))
        self.assertIn("1 system not-responding dialog(s)", str(raised.exception))
        self.assertEqual(1, len([line for line in lines if line.startswith("# reissue=")]))

    def test_a_capped_wait_is_not_reissued_and_surfaces_capped(self) -> None:
        # Reaching the per-wait extension cap says the storm outgrew the wait, not that this step's
        # input was swallowed: spending the input a second time would be an unobserved re-press, and
        # the capped observation must reach the caller intact.
        class _CappedWait(_DialogFrameSampler):
            def __init__(self, evidence: Path) -> None:
                super().__init__(evidence)
                self.waits = 0

            def wait_for_change(
                self, previous: str, timeout_s: int = 60, target: str = ""
            ) -> str:
                self.waits += 1
                raise SystemDialogWaitTimeout(
                    "the system-dialog wait extension cap (60s) was reached",
                    cleared=2,
                    capped=True,
                )

        with tempfile.TemporaryDirectory() as tmp:
            evidence = Path(tmp)
            sampler = _CappedWait(evidence)
            with mock.patch("android_fontscale.sampler.time.sleep"):
                with self.assertRaises(SystemDialogWaitTimeout) as raised:
                    sampler.apply_step(BACK, "tree")
            # No re-issue line: the capped shape never enters the swallow path.
            self.assertFalse((evidence / SYSTEM_ANR_ARTIFACT).exists())
        self.assertTrue(raised.exception.capped)
        self.assertEqual(2, raised.exception.cleared)
        self.assertEqual(1, sampler.waits)
        presses = [
            command for command in sampler.commands if command[:3] == ("shell", "input", "keyevent")
        ]
        self.assertEqual(1, len(presses))


class ProductLabelIdentityTests(unittest.TestCase):
    """Q2: the guard's product label IS the manifest's `android:label`, not a copy of it.

    The fail-closed branch — a dialog titled with this product's name is never dismissed — hangs on
    `PRODUCT_APP_LABEL` matching what the platform renders. If the manifest label moves and the
    constant does not, that branch goes silently dead and only a device would ever show it.
    """

    def test_the_guard_label_is_the_manifest_label(self) -> None:
        manifest = ET.parse(
            Path(__file__).resolve().parents[2]
            / "android-app"
            / "src"
            / "main"
            / "AndroidManifest.xml"
        )
        application = manifest.getroot().find("application")
        self.assertIsNotNone(application, "the manifest declares no <application> element")
        self.assertEqual(
            PRODUCT_APP_LABEL,
            application.get("{http://schemas.android.com/apk/res/android}label"),
        )


class SystemAnrCoverageDocumentation(unittest.TestCase):
    """B1: the rig documentation names the sites the ANR guard actually covers.

    The sentence sits beside the notification prompt's own call-site list, one of whose sites — the
    enable-binding clear inside `enable_talkback` — clears only that prompt (and absorbs its failure
    into `bind_failures`). Naming the ANR sites explicitly keeps the document from promising a
    coverage the guard does not have.
    """

    def test_the_anr_sentence_names_its_own_sites_and_excludes_the_bind_clear(self) -> None:
        contributing = (
            Path(__file__).resolve().parents[2] / "docs" / "CONTRIBUTING.md"
        ).read_text(encoding="utf-8")
        sentences = [line for line in contributing.splitlines() if "aerr_wait" in line]
        # A reflowed or renamed paragraph must fail with this message, not with StopIteration.
        self.assertTrue(
            sentences, "docs/CONTRIBUTING.md has no sentence naming android:id/aerr_wait"
        )
        sentence = sentences[0]
        self.assertTrue(sentence.strip(), "the ANR sentence is empty")
        # The sites it covers, stated by the document itself.
        for phrase in (
            "启动帧",
            "每步",
            "每屏标记",
            "每次滑动前",
            "`wait_for`/`wait_for_change`",
            "TalkBack 偏好页的每次读取",
            # N-1: the settle clears the system dialog before its own per-round read.
            "settle 的每轮读面板之前",
        ):
            self.assertIn(phrase, sentence)
        # The bind-time clear is excluded here, because it clears only the notification prompt.
        self.assertIn("启用绑定期那一次不在其列", sentence)
        # Q3: no profile switch, and the same `run()` closure serves every profile.
        self.assertIn("没有档位开关", sentence)
        for profile in ("`empty`", "`seeded`", "`refund`", "`p806`"):
            self.assertIn(profile, sentence)
        self.assertNotIn("同一批调用位置", sentence)


if __name__ == "__main__":
    unittest.main()
