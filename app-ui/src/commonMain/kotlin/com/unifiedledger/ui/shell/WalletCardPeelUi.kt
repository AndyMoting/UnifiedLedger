package com.unifiedledger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

private const val CARD_PEEL_CURL_SEGMENTS: Int = 8

/**
 * Owner-level peel lifecycle: losing window focus (desktop) or app foreground (Android lifecycle
 * observed through the existing tilt provider) aborts any in-flight drag or settling spring
 * immediately with zero persistence and zero feedback. Leaving composition (tab/screen exit) does
 * the same. Desktop contributes real window focus via [LocalWindowInfo.isWindowFocused]; Android
 * contributes Activity foreground through [LocalCardTiltProvider].
 */
@Composable
internal fun CardPeelHostLifecycle(controller: CardPeelController) {
    val windowInfo = LocalWindowInfo.current
    val windowFocused = windowInfo.isWindowFocused
    val tiltProvider = LocalCardTiltProvider.current
    var providerForeground by remember(tiltProvider) { mutableStateOf(tiltProvider.foreground) }
    val hostActive = windowFocused && providerForeground
    DisposableEffect(controller, windowInfo, tiltProvider) {
        val previousGuard = controller.isHostActive
        controller.isHostActive = { windowInfo.isWindowFocused && tiltProvider.foreground }
        controller.onForegroundChanged(windowInfo.isWindowFocused && tiltProvider.foreground)
        onDispose {
            controller.abort()
            controller.isHostActive = previousGuard
        }
    }
    DisposableEffect(tiltProvider, controller, windowInfo) {
        providerForeground = tiltProvider.foreground
        val registration =
            tiltProvider.observeForeground { alsoForeground ->
                providerForeground = alsoForeground
                controller.onForegroundChanged(alsoForeground && windowInfo.isWindowFocused)
            }
        onDispose { registration.unregister() }
    }
    LaunchedEffect(controller, windowInfo, tiltProvider) {
        snapshotFlow { windowInfo.isWindowFocused }.collect { focused ->
            controller.onForegroundChanged(focused && tiltProvider.foreground)
        }
    }
    SideEffect {
        if (!hostActive) controller.abort()
    }
}

/**
 * Drives an in-flight settling spring one frame at a time. The live host-active guard is checked
 * right before every frame advance, so losing foreground/focus during the final settling frame
 * cancels the peel with zero commit, persistence or feedback.
 */
@Composable
internal fun CardPeelSettlingDriver(controller: CardPeelController) {
    val phase = controller.state.phase
    LaunchedEffect(controller, phase) {
        if (phase != CardPeelPhase.Settling) return@LaunchedEffect
        val focusGeneration = controller.focusLossGeneration
        var lastNanos = 0L
        while (controller.state.phase == CardPeelPhase.Settling) {
            withFrameNanos { now ->
                if (!controller.isHostActive() || controller.focusLossGeneration != focusGeneration) {
                    controller.cancelSettling()
                } else if (lastNanos != 0L) {
                    controller.advance((now - lastNanos) / 1_000_000_000.0)
                }
                lastNanos = now
            }
        }
    }
}

/**
 * Bottom-right peel handle: a 44dp hit target matching the wallet deck's reserved handle region.
 * It accepts horizontal pointer drags, a single tap, accessibility OnClick and keyboard
 * Enter/Space so screen-reader, desktop mouse/keyboard and reduced-motion users can toggle
 * reveal/cover without dragging.
 */
@Composable
internal fun CardPeelHandle(
    controller: CardPeelController,
    view: CardPeelPresentation,
    modifier: Modifier = Modifier,
    onCoordinatesChanged: (LayoutCoordinates?) -> Unit = {},
) {
    val label = view.handleLabel
    val shape = RoundedCornerShape(16.dp)
    val measure = remember { CardPeelHandleMeasure() }
    val latestOnCoordinatesChanged = rememberUpdatedState(onCoordinatesChanged)
    val activateLabel = {
        controller.toggle()
        Unit
    }
    SideEffect {
        measure.bounds?.let { controller.handleBounds = it }
        latestOnCoordinatesChanged.value(measure.coordinates)
    }
    DisposableEffect(controller) {
        onDispose {
            val last = measure.bounds
            if (last != null && controller.handleBounds == last) controller.handleBounds = null
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            measure.bounds = null
            measure.coordinates = null
            latestOnCoordinatesChanged.value(null)
        }
    }
    Box(
        modifier =
            modifier
                .size(WALLET_DECK_PEEL_FILM_HANDLE_DP.dp)
                .onGloballyPositioned { coordinates ->
                    val bounds =
                        CardPeelRect(
                            left = 0f,
                            top = 0f,
                            right = coordinates.size.width.toFloat(),
                            bottom = coordinates.size.height.toFloat(),
                        )
                    measure.bounds = bounds
                    measure.coordinates = coordinates
                    controller.handleBounds = bounds
                    onCoordinatesChanged(coordinates)
                }.semantics {
                    role = Role.Button
                    contentDescription = label
                    onClick(label = label) {
                        activateLabel()
                        true
                    }
                }.focusable()
                .onPreviewKeyEvent { event ->
                    val activate =
                        event.type == KeyEventType.KeyDown &&
                            (event.key == Key.Enter || event.key == Key.Spacebar)
                    if (activate) {
                        activateLabel()
                        true
                    } else {
                        false
                    }
                }.then(rememberCardPeelHandleModifier(controller)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(34.dp)
                    .clip(shape)
                    .background(Color.Black.copy(alpha = 0.32f))
                    .border(1.dp, Color.White.copy(alpha = 0.34f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (view.revealsBalanceSemantics) "贴回\n保护膜" else "滑动\n揭膜",
                color = Color.White,
                fontSize = 8.sp,
                lineHeight = 9.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

private class CardPeelHandleMeasure {
    var bounds: CardPeelRect? = null
    var coordinates: LayoutCoordinates? = null
}

/**
 * 2D protective-film overlay for the card's balance band. The film covers `[0, edge]` and the
 * peeled curl + refraction sheen follow strictly bounded geometry inside the card rounded
 * rectangle; the parent card clips the layer to its rounded shape and draws nothing while covered
 * by the global mask or fully revealed.
 */
@Composable
internal fun CardPeelFilmLayer(
    view: CardPeelPresentation,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (!view.showFilm) return@Canvas
        val bandTop = size.height * CARD_PEEL_FILM_TOP_FRACTION
        val bandHeight = (size.height - bandTop).coerceAtLeast(0f)
        if (bandHeight <= 0f) return@Canvas
        val filmWidth = (size.width * view.edgeFraction).coerceIn(0f, size.width)
        if (filmWidth <= 0f) return@Canvas
        val edgeX = filmWidth
        drawRect(
            brush =
                Brush.horizontalGradient(
                    colors =
                        listOf(
                            Color.White.copy(alpha = 0.10f),
                            Color.White.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.08f),
                        ),
                    startX = 0f,
                    endX = filmWidth,
                ),
            topLeft = Offset(0f, bandTop),
            size = Size(filmWidth, bandHeight),
        )
        val streakCount = 6
        for (index in 1..streakCount) {
            val x = filmWidth * (index.toFloat() / (streakCount + 1))
            drawLine(
                color = Color.White.copy(alpha = 0.05f),
                start = Offset(x, bandTop),
                end = Offset(x, size.height),
                strokeWidth = 1f,
            )
        }
        if (view.sheenAlpha > 0f) {
            clipRect(left = 0f, top = bandTop, right = filmWidth, bottom = size.height) {
                drawRect(
                    brush =
                        Brush.linearGradient(
                            colors =
                                listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = view.sheenAlpha),
                                    Color.Transparent,
                                ),
                            start = Offset(filmWidth * 0.15f, bandTop),
                            end = Offset(filmWidth * 0.85f, size.height),
                        ),
                    topLeft = Offset(0f, bandTop),
                    size = Size(filmWidth, bandHeight),
                )
            }
        }
        val curlWidth = (size.width * view.curlWidthFraction).coerceIn(0f, minOf(edgeX, size.width * CARD_PEEL_CURL_MAX_FRACTION))
        val maxBow = size.width * CARD_PEEL_CURL_MAX_FRACTION
        val bow = maxBow * view.curlBowFraction.coerceIn(-1f, 1f)
        val edgePoints =
            List(CARD_PEEL_CURL_SEGMENTS + 1) { index ->
                val t = index.toFloat() / CARD_PEEL_CURL_SEGMENTS
                val y = bandTop + bandHeight * t
                val shape = sin(PI * t).toFloat()
                Offset((edgeX + bow * shape).coerceIn(0f, size.width), y)
            }
        val edgePath =
            Path().apply {
                val first = edgePoints.first()
                moveTo(first.x, first.y)
                edgePoints.drop(1).forEach { point -> lineTo(point.x, point.y) }
            }
        if (curlWidth > 0f) {
            val flapPath =
                Path().apply {
                    val first = edgePoints.first()
                    moveTo(first.x, first.y)
                    edgePoints.drop(1).forEach { point -> lineTo(point.x, point.y) }
                    edgePoints.asReversed().forEach { point ->
                        lineTo((point.x - curlWidth).coerceAtLeast(0f), point.y)
                    }
                    close()
                }
            drawPath(
                path = flapPath,
                brush =
                    Brush.horizontalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.04f), Color.White.copy(alpha = 0.24f)),
                        startX = (edgeX - curlWidth).coerceAtLeast(0f),
                        endX = edgeX,
                    ),
            )
            drawLine(
                color = Color.Black.copy(alpha = 0.16f),
                start = Offset((edgeX - curlWidth - 1f).coerceAtLeast(0f), bandTop),
                end = Offset((edgeX - curlWidth - 1f).coerceAtLeast(0f), size.height),
                strokeWidth = 2f,
            )
        }
        drawPath(
            path = edgePath,
            color = Color.White.copy(alpha = 0.34f),
            style = Stroke(width = 1.4f),
        )
        drawLine(
            color = Color.White.copy(alpha = 0.14f),
            start = Offset(0f, bandTop),
            end = Offset(filmWidth, bandTop),
            strokeWidth = 1f,
        )
    }
}
