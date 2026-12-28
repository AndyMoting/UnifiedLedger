package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.AMBIENT_DECORATIVE_NOTE
import com.unifiedledger.ui.AmbientMode
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerColors
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.TimeZone
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Clock
import kotlin.time.Instant

internal const val CALENDAR_AMBIENT_APPEARANCE_TITLE: String = "日历外观与离线氛围"
internal const val CALENDAR_AMBIENT_APPEARANCE_ENTRY_TEXT: String = "外观"
internal const val CALENDAR_AMBIENT_APPEARANCE_CLOSE: String = "返回日历"
internal const val CALENDAR_AMBIENT_MANUAL_GROUP_NOTE: String = "手选装饰氛围（离线模拟，非实时天气）"
internal const val CALENDAR_AMBIENT_FILE_OFF_SUBTITLE: String = "不绘制任何离线氛围（默认）"
internal const val CALENDAR_AMBIENT_FOLLOW_SUBTITLE: String = "按设备本地时间切换白天/夜晚，与账本统计日隔离"
internal const val CALENDAR_AMBIENT_MANUAL_SUBTITLE: String = "离线装饰预览，不代表真实天气"

/**
 * Mutable drawing state for one Calendar ambient layer. It is plain snapshot state, not a
 * coroutine or timer: only the single [CalendarAmbientBackdrop] frame loop advances it while
 * effects are running, and the ripple is derived from the same loop, so switching tabs ten
 * times can never accumulate more than the one effect owned by the current visible Calendar.
 */
internal class CalendarAmbientMotion {
    var frameNanos by mutableStateOf(0L)
    var rippleActive by mutableStateOf(false)
    var rippleStartNanos by mutableStateOf(0L)
    var rippleCenter by mutableStateOf(Offset.Zero)

    fun startRipple(center: Offset) {
        rippleCenter = center
        rippleStartNanos = 0L
        rippleActive = true
    }

    fun clearRipple() {
        rippleActive = false
        rippleStartNanos = 0L
    }
}

/**
 * Observable device clock/zone snapshot for the Calendar ambient layer. A resume, timezone or
 * system-clock change calls [refresh] so the resolved scene is recomputed immediately from the new
 * device timezone, and the boundary effect reschedules its next 06:00/18:00 wake-up from the
 * refreshed instant. Providers are injectable so timezone transitions are unit-testable without
 * touching the JVM default zone.
 */
internal class CalendarAmbientClock(
    private val nowProvider: () -> Instant = { Clock.System.now() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    var now by mutableStateOf(nowProvider())
        private set
    var timeZone by mutableStateOf(timeZoneProvider())
        private set
    var boundaryTick by mutableStateOf(0)
        private set

    fun refresh() {
        now = nowProvider()
        timeZone = timeZoneProvider()
    }

    fun advanceBoundary() {
        refresh()
        boundaryTick += 1
    }

    fun scene(
        mode: AmbientMode,
        active: Boolean,
    ): CalendarAmbientScene? = if (active) calendarAmbientResolvedScene(mode, now, timeZone) else null
}

private fun Offset.travelDistance(origin: Offset): Float {
    val dx = x - origin.x
    val dy = y - origin.y
    return sqrt((dx * dx + dy * dy).toDouble()).toFloat()
}

/**
 * B10-T15 (B10-15-02): observes COMPLETED taps only at [PointerEventPass.Final]. It never
 * consumes a change and never intercepts date selection, month paging or scrolling: a drag that
 * passes the platform touch slop (or a cancelled gesture) produces no ripple, and a completed tap
 * lets the child clickable select exactly once. The callback only records a background ripple;
 * it performs zero detail fetches.
 */
@Composable
internal fun Modifier.calendarAmbientTapObserver(
    active: Boolean,
    onCompletedTap: (Offset) -> Unit,
): Modifier {
    val latestOnCompletedTap = rememberUpdatedState(onCompletedTap)
    if (!active) return this
    return pointerInput(Unit) {
        val touchSlop = viewConfiguration.touchSlop
        awaitPointerEventScope {
            var trackedId: PointerId? = null
            var downPosition = Offset.Zero
            var maxTravel = 0f
            val activePointers = mutableSetOf<PointerId>()
            var multiPointerGesture = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                for (change in event.changes) {
                    if (change.pressed) {
                        activePointers += change.id
                    } else {
                        activePointers -= change.id
                    }
                }
                if (activePointers.size > 1) {
                    multiPointerGesture = true
                    trackedId = null
                    maxTravel = 0f
                }
                when (event.type) {
                    PointerEventType.Press -> {
                        if (!multiPointerGesture && trackedId == null && activePointers.size == 1) {
                            val down =
                                event.changes.firstOrNull { change ->
                                    change.id in activePointers && !change.previousPressed && change.pressed
                                }
                            if (down != null) {
                                trackedId = down.id
                                downPosition = down.position
                                maxTravel = 0f
                            }
                        }
                    }
                    PointerEventType.Move -> {
                        val id = trackedId
                        if (id != null && !multiPointerGesture && activePointers.size == 1) {
                            val change = event.changes.firstOrNull { current -> current.id == id }
                            if (change != null && change.pressed) {
                                maxTravel = maxOf(maxTravel, change.position.travelDistance(downPosition))
                            }
                        }
                    }
                    PointerEventType.Release -> {
                        val id = trackedId
                        val change =
                            id?.let { pointerId ->
                                event.changes.firstOrNull { current ->
                                    current.id == pointerId && current.previousPressed && !current.pressed
                                }
                            }
                        if (change != null && !multiPointerGesture) {
                            val travel = maxOf(maxTravel, change.position.travelDistance(downPosition))
                            if (travel <= touchSlop) {
                                latestOnCompletedTap.value(change.position)
                            }
                        }
                        trackedId = null
                        maxTravel = 0f
                        if (activePointers.isEmpty()) multiPointerGesture = false
                    }
                    else -> {
                        if (activePointers.isEmpty()) {
                            trackedId = null
                            maxTravel = 0f
                            multiPointerGesture = false
                        }
                    }
                }
            }
        }
    }
}

/**
 * The Calendar background ambient layer. It is painted as the first child of the Calendar Box
 * (strictly behind the LazyColumn cards/controls) and receives NO financial input at all, so
 * ambient texture can never be driven by ledger amounts or by LocalAmountMask state.
 *
 * When [active] is false (OFF, reduced motion, background, covered by a modal sheet or leaving
 * the tab) it paints nothing and owns no frame loop: the screen rests on the clean base backdrop.
 */
@Composable
internal fun CalendarAmbientBackdrop(
    active: Boolean,
    scene: CalendarAmbientScene?,
    motion: CalendarAmbientMotion,
    modifier: Modifier = Modifier,
) {
    if (!active || scene == null) return
    val colors = DarkLedgerTheme.colors
    LaunchedEffect(scene) {
        while (true) {
            withFrameNanos { frame ->
                motion.frameNanos = frame
                if (motion.rippleActive) {
                    if (motion.rippleStartNanos == 0L) motion.rippleStartNanos = frame
                    if (frame - motion.rippleStartNanos >= CALENDAR_AMBIENT_RIPPLE_DURATION_NANOS) {
                        motion.rippleActive = false
                        motion.rippleStartNanos = 0L
                    }
                }
            }
        }
    }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .drawBehind {
                    val phase = ((motion.frameNanos % 1_000_000_000L).toFloat() / 1_000_000_000f)
                    drawCalendarAmbientScene(
                        scene = scene,
                        phase = phase,
                        colors = colors,
                    )
                    drawCalendarAmbientRipple(motion = motion, colors = colors)
                },
    )
}

private fun DrawScope.drawCalendarAmbientScene(
    scene: CalendarAmbientScene,
    phase: Float,
    colors: DarkLedgerColors,
) {
    val opacity = calendarAmbientSceneOpacity(scene)
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f) return
    val drift = sin(phase * 2f * PI.toFloat())
    when (scene) {
        CalendarAmbientScene.ClearDay -> {
            drawRect(
                brush =
                    Brush.verticalGradient(
                        listOf(
                            colors.accent.copy(alpha = opacity.wash * 0.5f),
                            Color.Transparent,
                        ),
                    ),
            )
            val glowCenter = Offset(width * (0.78f + 0.015f * drift), height * 0.16f)
            val glowRadius = width * 0.52f
            drawRect(
                brush =
                    Brush.radialGradient(
                        colors = listOf(colors.accent.copy(alpha = opacity.glow), Color.Transparent),
                        center = glowCenter,
                        radius = glowRadius,
                    ),
            )
            val cloudX = width * (0.12f + 0.04f * drift)
            drawOval(
                color = colors.ink2.copy(alpha = opacity.detail * 0.55f),
                topLeft = Offset(cloudX, height * 0.30f),
                size = Size(width * 0.34f, height * 0.07f),
            )
            drawOval(
                color = colors.ink2.copy(alpha = opacity.detail * 0.45f),
                topLeft = Offset(width * 0.56f - 0.03f * width * drift, height * 0.58f),
                size = Size(width * 0.30f, height * 0.06f),
            )
        }
        CalendarAmbientScene.ClearNight -> {
            drawRect(
                brush =
                    Brush.verticalGradient(
                        listOf(
                            colors.bgDeep.copy(alpha = opacity.wash),
                            colors.transfer.copy(alpha = opacity.wash * 0.4f),
                            Color.Transparent,
                        ),
                    ),
            )
            val moonCenter = Offset(width * 0.82f, height * 0.18f)
            drawCircle(
                brush =
                    Brush.radialGradient(
                        colors = listOf(colors.ink.copy(alpha = opacity.glow), Color.Transparent),
                        center = moonCenter,
                        radius = width * 0.26f,
                    ),
                radius = width * 0.26f,
                center = moonCenter,
            )
            val stars =
                listOf(
                    Offset(0.16f, 0.14f),
                    Offset(0.32f, 0.28f),
                    Offset(0.52f, 0.10f),
                    Offset(0.68f, 0.34f),
                    Offset(0.88f, 0.48f),
                    Offset(0.24f, 0.52f),
                )
            stars.forEachIndexed { index, star ->
                val twinkle = if (index % 2 == 0) 0.7f + 0.3f * drift else 1f
                drawCircle(
                    color = colors.ink.copy(alpha = opacity.detail * twinkle),
                    radius = 1.4.dp.toPx(),
                    center = Offset(width * star.x, height * star.y),
                )
            }
        }
        CalendarAmbientScene.Cloudy -> {
            drawRect(
                brush =
                    Brush.verticalGradient(
                        listOf(
                            colors.transfer.copy(alpha = opacity.wash * 0.7f),
                            Color.Transparent,
                        ),
                    ),
            )
            val clouds =
                listOf(
                    Triple(0.12f, 0.20f, 0.42f),
                    Triple(0.48f, 0.42f, 0.38f),
                    Triple(0.10f, 0.66f, 0.36f),
                )
            clouds.forEachIndexed { index, (xFactor, yFactor, wFactor) ->
                val shift = drift * 0.025f * if (index % 2 == 0) 1f else -1f
                drawOval(
                    color = colors.ink2.copy(alpha = opacity.detail),
                    topLeft = Offset(width * (xFactor + shift), height * yFactor),
                    size = Size(width * wFactor, height * 0.09f),
                )
            }
        }
        CalendarAmbientScene.Rain -> {
            drawRect(
                brush =
                    Brush.verticalGradient(
                        listOf(
                            colors.transfer.copy(alpha = opacity.wash),
                            colors.bgDeep.copy(alpha = opacity.wash * 0.35f),
                            Color.Transparent,
                        ),
                    ),
            )
            val streakAlpha = opacity.detail
            val columns = 9
            for (column in 0 until columns) {
                val baseX = width * (column + 0.5f) / columns
                val fall = ((phase + column * 0.13f) % 1f)
                val y = height * (0.08f + fall * 0.86f)
                drawLine(
                    color = colors.transfer.copy(alpha = streakAlpha),
                    start = Offset(baseX + height * 0.04f, y),
                    end = Offset(baseX, y + height * 0.06f),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun DrawScope.drawCalendarAmbientRipple(
    motion: CalendarAmbientMotion,
    colors: DarkLedgerColors,
) {
    if (!motion.rippleActive) return
    val elapsed = (motion.frameNanos - motion.rippleStartNanos).coerceAtLeast(0L)
    val progress = (elapsed.toFloat() / CALENDAR_AMBIENT_RIPPLE_DURATION_NANOS.toFloat()).coerceIn(0f, 1f)
    if (progress >= 1f) return
    val maxRadius = maxOf(size.width, size.height) * 0.12f
    val radius = (maxRadius * 0.25f) + maxRadius * 0.75f * progress
    val alpha = (1f - progress) * CALENDAR_AMBIENT_MAX_ALPHA
    drawCircle(
        color = colors.accent.copy(alpha = alpha),
        radius = radius,
        center = motion.rippleCenter,
        style = Stroke(width = 1.5.dp.toPx()),
    )
}

/** Static preview swatch used by the Calendar appearance sheet; never animates. */
@Composable
internal fun CalendarAmbientPreview(
    scene: CalendarAmbientScene?,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface2)
                .drawBehind {
                    if (scene != null) {
                        drawCalendarAmbientScene(
                            scene = scene,
                            phase = 0f,
                            colors = colors,
                        )
                    }
                },
    )
}

@Composable
internal fun CalendarAmbientModeOptionRow(
    mode: AmbientMode,
    subtitle: String,
    selected: Boolean,
    onSelect: (AmbientMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val description =
        when {
            mode == AmbientMode.Off -> "关闭离线氛围"
            mode == AmbientMode.FollowLocalDayNight -> "随本地昼夜，按设备本地时间切换"
            else -> "${mode.label}，离线装饰氛围，非实时天气"
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface2)
                .border(
                    width = if (selected) 1.dp else 0.dp,
                    color = if (selected) colors.accentText else Color.Transparent,
                    shape = shape,
                ).selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = { if (!selected) onSelect(mode) },
                ).semantics { contentDescription = description }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (selected) colors.accentText else colors.surface3)
                    .border(1.dp, if (selected) colors.accentText else colors.line2, CircleShape),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = mode.label,
                color = if (selected) colors.accentText else colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
internal fun CalendarAmbientModeOptions(
    mode: AmbientMode,
    onSelect: (AmbientMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CalendarAmbientModeOptionRow(
            mode = AmbientMode.Off,
            subtitle = CALENDAR_AMBIENT_FILE_OFF_SUBTITLE,
            selected = mode == AmbientMode.Off,
            onSelect = onSelect,
        )
        CalendarAmbientModeOptionRow(
            mode = AmbientMode.FollowLocalDayNight,
            subtitle = CALENDAR_AMBIENT_FOLLOW_SUBTITLE,
            selected = mode == AmbientMode.FollowLocalDayNight,
            onSelect = onSelect,
        )
        Text(
            text = CALENDAR_AMBIENT_MANUAL_GROUP_NOTE,
            color = colors.muted,
            fontSize = 12.sp,
        )
        AmbientMode.entries.filter { option -> option.isManualDecorative }.forEach { option ->
            CalendarAmbientModeOptionRow(
                mode = option,
                subtitle = CALENDAR_AMBIENT_MANUAL_SUBTITLE,
                selected = mode == option,
                onSelect = onSelect,
            )
        }
    }
}

/** Full-screen appearance sheet opened from the Calendar header; OFF is always one tap away. */
@Composable
internal fun CalendarAmbientAppearanceOverlay(
    mode: AmbientMode,
    now: Instant,
    timeZone: TimeZone,
    onSelect: (AmbientMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg.copy(alpha = 0.78f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        contentAlignment = Alignment.Center,
    ) {
        val scene = calendarAmbientResolvedScene(mode, now, timeZone)
        QuietTonalCard(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            color = colors.surface,
            contentPadding =
                androidx.compose.foundation.layout
                    .PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = CALENDAR_AMBIENT_APPEARANCE_TITLE,
                    color = colors.ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier =
                        Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = CALENDAR_AMBIENT_APPEARANCE_CLOSE,
                        color = colors.accentText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Text(
                text = AMBIENT_DECORATIVE_NOTE,
                color = colors.muted,
                fontSize = 12.sp,
            )
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CalendarAmbientModeOptions(
                    mode = mode,
                    onSelect = onSelect,
                )
                Text(
                    text = calendarAmbientPreviewCaption(mode, scene),
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                CalendarAmbientPreview(
                    scene = scene,
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                )
            }
        }
    }
}

/** Compact selector embedded in the shared appearance settings; keeps the one-tap OFF row. */
@Composable
internal fun CalendarAmbientSettingsSection(
    modifier: Modifier = Modifier,
    preferences: AppearancePreferences = LocalAppearancePreferences.current,
) {
    val colors = DarkLedgerTheme.colors
    val mode = preferences.ambientMode()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "日历离线氛围",
            color = colors.muted,
            style = DarkLedgerTheme.textStyles.titleSmall,
        )
        Text(
            text = AMBIENT_DECORATIVE_NOTE,
            color = colors.muted,
            fontSize = 11.sp,
        )
        CalendarAmbientModeOptions(
            mode = mode,
            onSelect = { selected -> preferences.setAmbientMode(selected) },
        )
    }
}
