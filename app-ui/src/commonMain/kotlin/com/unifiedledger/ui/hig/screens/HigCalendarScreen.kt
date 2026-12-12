package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import com.unifiedledger.ui.components.hig.HigCalendarGrid
import com.unifiedledger.ui.components.hig.HigPeriodSwitch
import com.unifiedledger.ui.components.hig.higCalendarWeeks
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixCardNote
import com.unifiedledger.ui.miuix.MiuixSheetHeader
import com.unifiedledger.ui.p806CalendarFace
import com.unifiedledger.ui.p806CalendarFailureText
import com.unifiedledger.ui.p806CalendarMonthLabel
import com.unifiedledger.ui.p806CalendarOldContextText
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-3-2: 文案不新造). */
internal const val HIG_CALENDAR_TITLE: String = "收支日历"

/**
 * The §10.7 HIG face of the read-only monthly calendar: the §9.10 period switch keeps the page's OWN
 * month cursor and its ‹ / › steps, and the §9.22 grid renders the accepted month through the new
 * [HigCalendarGrid].
 *
 * D-375 批 2 步骤 3：这一面改成 Sheet 内容。Sheet 没有顶栏，所以标题与「关闭」并成一行
 * （[MiuixSheetHeader]）；月份行直接复用首页那一条 [HigPeriodSwitch]（箭头加大加亮，不另画）；状态句用
 * Sheet 的组头与卡片说明，网格文字改用 `MiuixTheme` 的字号与颜色。空月、未加载、读取中与失败的判定
 * 仍是 P8 面自己的纯投影，没有第二个决定。
 *
 * Every face decision, sentence and day cell comes from the SAME pure projections the P8 body reads
 * ([p806CalendarFace], [p806CalendarMonthLabel], [p806CalendarOldContextText],
 * [p806CalendarFailureText] and [higCalendarWeeks]) — 文案除 D-375 第 13 条要求去掉的操作说明外一条不改.
 * The month grid keeps its complete weeks — a zero-contribution day states its date alone and never a
 * fabricated amount (G4) — and every amount plus its announced sentence passes the display mask
 * (D-S4-3-5).
 *
 * Zero write entries: the only interactions are 关闭, the month steps, retry/read and a day cell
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
    Column(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surfaceContainer)) {
        MiuixSheetHeader(title = HIG_CALENDAR_TITLE, onClose = onClose)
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
                    .padding(horizontal = MIUIX_SECTION_INSET)
                    .padding(vertical = 8.dp),
        ) {
            when (p806CalendarFace(state)) {
                P806CalendarFace.UNWIRED -> HigCalendarStatus(P806_CALENDAR_UNWIRED_TEXT)
                P806CalendarFace.NOT_LOADED -> {
                    HigCalendarStatus(P806_CALENDAR_NOT_LOADED_TEXT)
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = P806_CALENDAR_LOAD_ACTION_TEXT, style = MiuixTheme.textStyles.button)
                    }
                }
                P806CalendarFace.LOADING -> {
                    HigCalendarStatus(P806_CALENDAR_LOADING_TEXT)
                    p806CalendarOldContextText(state, profile)?.let { oldContext ->
                        HigCalendarStatus(oldContext)
                    }
                    Spacer(Modifier.height(8.dp))
                    HigCalendarGridBody(state = state, masked = masked, profile = profile, openDay = onOpenDay, sampleScroll = sampleScroll)
                }
                P806CalendarFace.FAILED -> {
                    HigCalendarFailure(p806CalendarFailureText(state.failure ?: P806SnapshotFailure.Unavailable))
                    p806CalendarOldContextText(state, profile)?.let { oldContext ->
                        HigCalendarStatus(oldContext)
                    }
                    Spacer(Modifier.height(8.dp))
                    HigCalendarGridBody(state = state, masked = masked, profile = profile, openDay = onOpenDay, sampleScroll = sampleScroll)
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = HIG_FLOW_RETRY, style = MiuixTheme.textStyles.button)
                    }
                }
                P806CalendarFace.READY_EMPTY -> {
                    HigCalendarGridBody(state = state, masked = masked, profile = profile, openDay = onOpenDay, sampleScroll = sampleScroll)
                    Spacer(Modifier.height(8.dp))
                    MiuixCardGroup { MiuixCardNote(P806_CALENDAR_EMPTY_TEXT) }
                }
                P806CalendarFace.READY_NON_EMPTY ->
                    HigCalendarGridBody(state = state, masked = masked, profile = profile, openDay = onOpenDay, sampleScroll = sampleScroll)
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

/** One state sentence in the sheet body type: the face's own words, never a new one. */
@Composable
private fun HigCalendarStatus(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

/** The typed failure copy in the theme's error ink (the P8 body's `colorScheme.error`). */
@Composable
private fun HigCalendarFailure(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.error,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}
