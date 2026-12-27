"""Regression guards for the Batch B07 wallet-deck and stats UI fixes.

No Compose UI test target exists in this repository (commonTest only depends on
kotlin("test")), so these tests pin the composition structure that the reported
bugs turned on: the deck's vertical Column stack, the untranslated gesture
container, the absence of an unconditional focus request on composition, the
retry action on the stats presentation-null fallback, and the shadowed unused
coroutine import. Behavioural validation of the account pool lives in
DarkQuickEntryTest.
"""

from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SHELL = ROOT / "app-ui" / "src" / "commonMain" / "kotlin" / "com" / "unifiedledger" / "ui" / "shell"
WALLET_CARD_DECK = SHELL / "WalletCardDeck.kt"
WALLET_GESTURE_INPUT = SHELL / "WalletDeckGestureInput.kt"
DARK_ACCOUNT_STATS = SHELL / "DarkAccountStats.kt"


def code_only(path: Path) -> str:
    text = path.read_text(encoding="utf-8")
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.DOTALL)
    return "\n".join(re.sub(r"//.*$", "", line) for line in text.splitlines())


class WalletCardDeckCompositionRegressionTests(unittest.TestCase):
    def setUp(self) -> None:
        self.source = code_only(WALLET_CARD_DECK)
        self.on_size = self.source.index(".onSizeChanged { deckWidthPx = it.width.toFloat() }")

    def container_before(self, index: int) -> str:
        column = self.source.rfind("Column(", 0, index)
        box = self.source.rfind("Box(", 0, index)
        return "Column" if column > box else "Box"

    def test_main_card_and_headers_stack_inside_a_column_not_a_box(self):
        self.assertEqual("Column", self.container_before(self.on_size))

    def test_gesture_container_is_untranslated_and_only_inner_card_column_translates(self):
        gesture = self.source.index("rememberWalletDeckGestureModifier(")
        translate = self.source.index(".graphicsLayer { translationX = dragMotion.offset }")
        self.assertLess(self.on_size, gesture)
        self.assertLess(gesture, translate)
        self.assertEqual(1, self.source.count(".graphicsLayer { translationX = dragMotion.offset }"))
        self.assertNotIn(
            "graphicsLayer",
            self.source[self.on_size:gesture],
            "the drag offset must not be applied to the pointer-input container",
        )
        inner_column = self.source.rfind("Column(", gesture, translate)
        self.assertGreater(inner_column, gesture)
        main_card = self.source.index("WalletDeckMainCard(", translate)
        headers = self.source.index("layout.headers.forEach", translate)
        self.assertGreater(main_card, inner_column)
        self.assertLess(main_card, headers)

    def test_deck_does_not_steal_focus_on_composition(self):
        self.assertNotIn("requestFocus", self.source)
        self.assertNotIn("LaunchedEffect(Unit)", self.source)
        self.assertIn(".focusRequester(focusRequester)", self.source)
        self.assertIn(".focusable()", self.source)
        self.assertIn(".onPreviewKeyEvent", self.source)


class WalletDeckGestureInputImportRegressionTests(unittest.TestCase):
    def test_timeout_uses_the_pointer_scope_member_without_a_shadowed_import(self):
        source = code_only(WALLET_GESTURE_INPUT)
        self.assertNotIn("import kotlinx.coroutines.withTimeoutOrNull", source)
        self.assertIn("withTimeoutOrNull(remaining)", source)


class DarkAccountStatsRetryRegressionTests(unittest.TestCase):
    def setUp(self) -> None:
        self.source = code_only(DARK_ACCOUNT_STATS)
        self.section_start = self.source.index("internal fun DarkAccountStatsSection(")

    def test_presentation_null_fallback_renders_the_same_retry_action_as_failed(self):
        section = self.source[self.section_start:]
        self.assertRegex(
            section,
            r"is DarkAccountStatsState\.Failed\s*->\s*DarkAccountStatsFailure\("
            r"\s*message = state\.message,\s*onRetry = onRetry,?\s*\)",
        )
        fallback = re.search(
            r"if \(presentation == null\)\s*\{(?P<body>.*?)\}\s*else\s*\{",
            section,
            flags=re.DOTALL,
        )
        self.assertIsNotNone(fallback, "the presentation-null fallback branch must stay explicit")
        body = fallback.group("body")
        self.assertIn("DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE", body)
        self.assertIn("onRetry = onRetry", body)
        self.assertIn("DarkAccountStatsFailure(", body)
        helper = self.source[self.source.index("private fun DarkAccountStatsFailure("):]
        self.assertIn('text = "重试"', helper)
        self.assertIn("onClick = onRetry", helper)
        self.assertIn('onClickLabel = "重试读取账户统计"', helper)


if __name__ == "__main__":
    unittest.main()
