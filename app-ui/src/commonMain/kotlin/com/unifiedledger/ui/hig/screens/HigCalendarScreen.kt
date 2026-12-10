package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P806CalendarFace
import com.unifiedledger.ui.P806_CALENDAR_EMPTY_TEXT
import com.unifiedledger.ui.P806_CALENDAR_LOADING_TEXT
import com.unifiedledger.ui.P806_CALENDAR_LOAD_ACTION_TEXT
import com.unifiedledger.ui.P806_CALENDAR_NOT_LOADED_TEXT
import com.unifiedledger.ui.P806_CALENDAR_UNWIRED_TEXT
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.components.hig.HIG_CALENDAR_WEEKDAY_LABELS
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigCalendarGrid
import com.unifiedledger.ui.components.hig.HigEmptyState
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.components.hig.HigPeriodSwitch
import com.unifiedledger.ui.components.hig.higCalendarWeeks
import com.unifiedledger.ui.p806CalendarFace
import com.unifiedledger.ui.p806CalendarFailureText
import com.unifiedledger.ui.p806CalendarMonthLabel
import com.unifiedledger.ui.p806CalendarOldContextText
import com.unifiedledger.ui.theme.LocalUiTokens

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-3-2: 文案不新造). */
internal const val HIG_CALENDAR_TITLE: String = "收支日历"

/**
 * The §10.7 HIG face of the read-only monthly calendar: the §9.10 period switch keeps the page's OWN
 * month cursor and its ‹ / › steps, and the §9.22 grid renders the accepted month through the new
 * [HigCalendarGrid].
 *
 * Every face decision, sentence and day cell comes from the SAME pure projections the P8 body reads
 * ([p806CalendarFace], [p806CalendarMonthLabel], [p806CalendarOldContextText],
 * [p806CalendarFailureText] and [higCalendarWeeks]); this face only swaps the containers and the grid
 * material (D-S4-3-2). The month grid keeps its complete weeks — a zero-contribution day states its
 * date alone and never a fabricated amount (G4) — and every amount plus its announced sentence passes
 * the display mask (D-S4-3-5).
 *
 * Zero write entries: the only interactions are 返回, the month steps, retry/read and a day cell
 * opening the shared detail page with that day's OWN window.
 */
@Composable
internal fun HigCalendarScreen(
    state: P503AppState.Calendar,
    onClose: () -> Unit,
    onShiftMonth: (Int) -> Unit,
    onRetry: () -> Unit,
    onOpenDay: ((P806CalendarDayView, ListScrollPosition?) -> Unit)?,
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    val scrollState = rememberScrollState()
    val sampleScroll: () -> ListScrollPosition =
        { ListScrollPosition(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = scrollState.value) }
    LaunchedEffect(restoreScrollTo) {
        val pendingRestore = restoreScrollTo
        if (pendingRestore != null) {
            runCatching { scrollState.scrollTo(pendingRestore.firstVisibleItemScrollOffset) }
            onScrollRestored()
        }
    }
    val openDay = onOpenDay
    Column(modifier = Modifier.fillMaxSize().background(tokens.grouped)) {
        Row(modifier = Modifier.fillMaxWidth().padding(end = tokens.spacing.s16), verticalAlignment = Alignment.CenterVertically) {
            HigLargeTitle(title = HIG_CALENDAR_TITLE, modifier = Modifier.weight(1f))
            HigButton(
                text = HIG_SMALL_PAGE_BACK,
                onClick = onClose,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
            )
        }
        HigPeriodSwitch(
            label = p806CalendarMonthLabel(state.month),
            onPrevious = { onShiftMonth(-1) },
            onNext = { onShiftMonth(1) },
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = tokens.spacing.s16)
                    .padding(vertical = tokens.spacing.s8),
        ) {
            when (p806CalendarFace(state)) {
                P806CalendarFace.UNWIRED -> HigCalendarStatus(P806_CALENDAR_UNWIRED_TEXT)
                P806CalendarFace.NOT_LOADED -> {
                    HigCalendarStatus(P806_CALENDAR_NOT_LOADED_TEXT)
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigButton(
                        text = P806_CALENDAR_LOAD_ACTION_TEXT,
                        onClick = onRetry,
                        variant = HigButtonVariant.Tinted,
                        size = HigButtonSize.Medium,
                    )
                }
                P806CalendarFace.LOADING -> {
                    HigLoading(style = HigLoadingStyle.Bars)
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigCalendarStatus(P806_CALENDAR_LOADING_TEXT)
                    p806CalendarOldContextText(state, profile)?.let { oldContext ->
                        HigCalendarStatus(oldContext)
                    }
                    HigCalendarGridBody(state = state, masked = masked, profile = profile, openDay = openDay, sampleScroll = sampleScroll)
                }
                P806CalendarFace.FAILED -> {
                    HigCalendarFailure(p806CalendarFailureText(state.failure ?: P806SnapshotFailure.Unavailable))
                    p806CalendarOldContextText(state, profile)?.let { oldContext ->
                        HigCalendarStatus(oldContext)
                    }
                    HigCalendarGridBody(state = state, masked = masked, profile = profile, openDay = openDay, sampleScroll = sampleScroll)
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigButton(
                        text = HIG_FLOW_RETRY,
                        onClick = onRetry,
                        variant = HigButtonVariant.Gray,
                        size = HigButtonSize.Medium,
                    )
                }
                P806CalendarFace.READY_EMPTY -> {
                    HigCalendarGridBody(state = state, masked = masked, profile = profile, openDay = openDay, sampleScroll = sampleScroll)
                    HigEmptyState(title = P806_CALENDAR_EMPTY_TEXT, body = "")
                }
                P806CalendarFace.READY_NON_EMPTY ->
                    HigCalendarGridBody(state = state, masked = masked, profile = profile, openDay = openDay, sampleScroll = sampleScroll)
            }
        }
    }
}

/** The accepted payload's complete grid, or nothing when no payload has landed yet. */
@Composable
private fun HigCalendarGridBody(
    state: P503AppState.Calendar,
    masked: Boolean,
    profile: UiPresentationProfile,
    openDay: ((P806CalendarDayView, ListScrollPosition?) -> Unit)?,
    sampleScroll: () -> ListScrollPosition,
) {
    val loaded = state.loaded ?: return
    HigCalendarGrid(
        weeks = higCalendarWeeks(loaded, profile, masked),
        weekdayLabels = HIG_CALENDAR_WEEKDAY_LABELS,
        onOpenDay =
            if (openDay != null) {
                { day -> openDay(day, sampleScroll()) }
            } else {
                null
            },
    )
}

/** One P8 sentence in the HIG body type: the face's own words, never a new one. */
@Composable
private fun HigCalendarStatus(text: String) {
    val tokens = LocalUiTokens.current
    Text(text = text, style = tokens.type.footnote, color = tokens.label2)
}

/** The typed failure copy in the §4.2 destructive ink (the P8 body's `colorScheme.error`). */
@Composable
private fun HigCalendarFailure(text: String) {
    val tokens = LocalUiTokens.current
    Text(text = text, style = tokens.type.footnote, color = tokens.negativeInk)
}
