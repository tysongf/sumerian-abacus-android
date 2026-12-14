package ca.bitbot.abacus.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import ca.bitbot.abacus.core.AbacusState
import ca.bitbot.abacus.core.NUM_PLACES
import ca.bitbot.abacus.core.NUM_SUBCOLS
import ca.bitbot.abacus.core.superscript
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** Callbacks return true when the board changed, which triggers a haptic tick. */
interface BeadFrameActions {
    fun stepRod(s: Int, delta: Int): Boolean
    fun borrow(s: Int): Boolean
    fun exchange(s: Int): Boolean
    fun setRadix(fracPlaces: Int): Boolean
}

private fun rgba(r: Int, g: Int, b: Int, a: Int = 255) = Color(r, g, b, a)

@Composable
fun BeadFrame(
    state: AbacusState,
    arc: ArcEvent?,
    actions: BeadFrameActions,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 64)

    // One animated "active count" per rod; bead b is raised by clamp(anim - b, 0, 1).
    val beadAnims: List<State<Float>> = List(NUM_SUBCOLS) { s ->
        animateFloatAsState(
            targetValue = state.counts[s].coerceIn(0, AbacusState.beadCapacity(s)).toFloat(),
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 900f),
            label = "beads$s",
        )
    }
    // Radix pillar position in "integer bays" (0..6). Follows the finger while dragging,
    // then springs to the snapped divider.
    val radixTarget = (NUM_PLACES - state.fracPlaces).toFloat()
    val radixPos = remember { Animatable(radixTarget) }
    var draggingRadix by remember { mutableStateOf(false) }
    LaunchedEffect(radixTarget, draggingRadix) {
        if (!draggingRadix) radixPos.animateTo(radixTarget, spring(stiffness = Spring.StiffnessMediumLow))
    }
    val scope = rememberCoroutineScope()
    val pulse = if (state.anyOverflow()) {
        val t = rememberInfiniteTransition(label = "pulse")
        t.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
            label = "pulsePhase",
        ).value.let { 0.5f + 0.5f * sin(it) }
    } else {
        0.5f
    }
    val arcProgress = remember { Animatable(1f) }
    LaunchedEffect(arc?.id) {
        if (arc != null) {
            arcProgress.snapTo(0f)
            arcProgress.animateTo(1f, tween(480, easing = LinearEasing))
        }
    }

    val currentState by rememberUpdatedState(state)
    val currentActions by rememberUpdatedState(actions)

    fun tick(changed: Boolean, type: HapticFeedbackType = HapticFeedbackType.TextHandleMove) {
        if (changed) haptics.performHapticFeedback(type)
    }

    val description = "Abacus: ${state.formatSexagesimal()} in base 60, ${state.formatDecimal()} in decimal"

    Canvas(
        modifier
            .semantics {
                contentDescription = description
                customActions = listOf(
                    CustomAccessibilityAction("Move radix marker left") {
                        currentActions.setRadix(currentState.fracPlaces + 1)
                    },
                    CustomAccessibilityAction("Move radix marker right") {
                        currentActions.setRadix(currentState.fracPlaces - 1)
                    },
                )
            }
            .pointerInput(Unit) {
                // Horizontal drag that starts on (or near) the radix pillar moves it.
                detectHorizontalDragGestures(
                    onDragStart = { pos ->
                        val g = BeadFrameGeometry(size.width.toFloat(), size.height.toFloat(), density)
                        val px = g.radixX(radixPos.value)
                        draggingRadix = abs(pos.x - px) < 28f * density && pos.y <= g.frameBot
                    },
                    onDragEnd = { draggingRadix = false },
                    onDragCancel = { draggingRadix = false },
                    onHorizontalDrag = { change, _ ->
                        if (draggingRadix) {
                            change.consume()
                            val g = BeadFrameGeometry(size.width.toFloat(), size.height.toFloat(), density)
                            val bays = g.intBaysAt(change.position.x)
                            scope.launch { radixPos.snapTo(bays) }
                            val snapped = NUM_PLACES - bays.roundToInt()
                            if (snapped != currentState.fracPlaces) tick(currentActions.setRadix(snapped))
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { pos ->
                        val g = BeadFrameGeometry(size.width.toFloat(), size.height.toFloat(), density)
                        val st = currentState
                        when (val hit = g.hitTest(pos.x, pos.y)) {
                            is BeadFrameGeometry.Hit.Radix -> tick(currentActions.setRadix(hit.fracPlaces))
                            is BeadFrameGeometry.Hit.Header ->
                                if (st.isOverflowing(hit.subcol)) tick(currentActions.exchange(hit.subcol))
                            // One bead per tap: below the bar raises one, above it lowers one.
                            is BeadFrameGeometry.Hit.Rod ->
                                tick(currentActions.stepRod(hit.subcol, if (pos.y > g.barY) 1 else -1))
                            null -> Unit
                        }
                    },
                    onLongPress = { pos ->
                        val g = BeadFrameGeometry(size.width.toFloat(), size.height.toFloat(), density)
                        val hit = g.hitTest(pos.x, pos.y)
                        val s = when (hit) {
                            is BeadFrameGeometry.Hit.Rod -> hit.subcol
                            is BeadFrameGeometry.Hit.Header -> hit.subcol
                            else -> -1
                        }
                        if (s >= 0) tick(currentActions.borrow(s), HapticFeedbackType.LongPress)
                    },
                )
            }
            .pointerInput(Unit) {
                var rod = -1
                var acc = 0f
                val stepPx = 22f * density
                detectVerticalDragGestures(
                    onDragStart = { pos ->
                        val g = BeadFrameGeometry(size.width.toFloat(), size.height.toFloat(), density)
                        rod = when (val hit = g.hitTest(pos.x, pos.y)) {
                            is BeadFrameGeometry.Hit.Rod -> hit.subcol
                            else -> -1
                        }
                        acc = 0f
                    },
                    onDragEnd = { rod = -1 },
                    onDragCancel = { rod = -1 },
                    onVerticalDrag = { change, dy ->
                        if (rod >= 0) {
                            change.consume()
                            acc += dy
                            while (abs(acc) >= stepPx) {
                                val delta = if (acc < 0) 1 else -1 // swipe up adds a bead
                                acc += delta * stepPx
                                tick(currentActions.stepRod(rod, delta))
                            }
                        }
                    },
                )
            },
    ) {
        val g = BeadFrameGeometry(size.width, size.height, density)
        drawTabletStrip(g, state, textMeasurer)
        drawFrame(g, state, beadAnims, pulse, textMeasurer)
        drawRadix(g, radixPos.value, draggingRadix, textMeasurer)
        if (arc != null && arcProgress.value < 1f) drawArc(g, arc, arcProgress.value)
    }
}

// ---------------------------------------------------------------------------------------
// Drawing
// ---------------------------------------------------------------------------------------

private fun DrawScope.labelStyle(g: BeadFrameGeometry, scale: Float = 1f, weight: FontWeight? = null): TextStyle {
    val sizeSp = (g.bayW / g.dp / 5.2f).coerceIn(8f, 13f) * scale
    return TextStyle(fontSize = sizeSp.sp, fontWeight = weight)
}

/** Scale (<= 1) that makes [text] fit in [maxW]. */
private fun fitScale(tm: TextMeasurer, text: String, style: TextStyle, maxW: Float): Float {
    val w = tm.measure(text, style).size.width.toFloat()
    return if (w > maxW && w > 0f) maxW / w else 1f
}

/**
 * Draws [text] horizontally centered on [cx], shrunk if wider than [maxW]. Pass
 * [fixedScale] to share one shrink factor between neighbouring labels.
 */
private fun DrawScope.drawCentered(
    tm: TextMeasurer,
    text: String,
    style: TextStyle,
    color: Color,
    cx: Float,
    top: Float,
    maxW: Float,
    fixedScale: Float? = null,
) {
    val layout = tm.measure(text, style)
    val w = layout.size.width.toFloat()
    val topLeft = Offset(cx - w / 2f, top)
    val f = fixedScale ?: if (w > maxW && w > 0f) maxW / w else 1f
    if (f < 1f) {
        scale(f, f, pivot = Offset(cx, top)) { drawText(layout, color, topLeft) }
    } else {
        drawText(layout, color, topLeft)
    }
}

private fun DrawScope.drawPoly(color: Color, pts: List<Offset>) {
    val p = Path()
    p.moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) p.lineTo(pts[i].x, pts[i].y)
    p.close()
    drawPath(p, color)
}

private fun DrawScope.drawRivet(c: Offset, r: Float) {
    drawCircle(rgba(20, 12, 8, 180), r, c + Offset(1f, 1f))
    drawCircle(rgba(182, 134, 60), r, c)
    drawCircle(rgba(236, 198, 120, 220), r * 0.45f, c - Offset(r * 0.25f, r * 0.25f))
    drawCircle(rgba(95, 65, 25), r, c, style = Stroke(1f * density))
}

private fun DrawScope.drawFrame(
    g: BeadFrameGeometry,
    state: AbacusState,
    beadAnims: List<State<Float>>,
    pulse: Float,
    tm: TextMeasurer,
) {
    val dp = g.dp
    val outerR = CornerRadius(12f * dp)

    // Cedar frame and dark walnut interior
    drawRoundRect(rgba(0, 0, 0, 110), Offset(g.frameLeft + 4 * dp, g.frameTop + 5 * dp),
        Size(g.frameRight - g.frameLeft, g.frameBot - g.frameTop), outerR)
    drawRoundRect(rgba(94, 56, 32), Offset(g.frameLeft, g.frameTop),
        Size(g.frameRight - g.frameLeft, g.frameBot - g.frameTop), outerR)
    drawRoundRect(rgba(158, 106, 60, 200), Offset(g.frameLeft, g.frameTop),
        Size(g.frameRight - g.frameLeft, g.frameBot - g.frameTop), outerR, style = Stroke(2f * dp))
    val innerSize = Size(g.innerRight - g.innerLeft, g.innerBot - g.innerTop)
    drawRoundRect(rgba(28, 22, 18), Offset(g.innerLeft, g.innerTop), innerSize, CornerRadius(8f * dp))
    drawRoundRect(rgba(58, 38, 24), Offset(g.innerLeft, g.innerTop), innerSize, CornerRadius(8f * dp), style = Stroke(2f * dp))

    val rv = 3.5f * dp
    drawRivet(Offset(g.frameLeft + 5 * dp, g.frameTop + 5 * dp), rv)
    drawRivet(Offset(g.frameRight - 5 * dp, g.frameTop + 5 * dp), rv)
    drawRivet(Offset(g.frameLeft + 5 * dp, g.frameBot - 5 * dp), rv)
    drawRivet(Offset(g.frameRight - 5 * dp, g.frameBot - 5 * dp), rv)

    val small = labelStyle(g, 0.9f)

    // Bays, place labels, dividers
    for (idx in 0 until NUM_PLACES) {
        val p = NUM_PLACES - 1 - idx
        val bx = g.bayX(idx)
        val isFrac = p < state.fracPlaces
        drawRoundRect(
            if (isFrac) rgba(24, 30, 40, 145) else rgba(38, 30, 24, 150),
            Offset(bx, g.innerTop + 3 * dp), Size(g.bayW, g.innerBot - g.innerTop - 6 * dp), CornerRadius(5f * dp),
        )
        val exp = p - state.fracPlaces
        val label = "60${superscript(exp)} (${state.placeValue(p).toString().padStart(2, '0')})"
        drawCentered(tm, label, small, if (isFrac) rgba(138, 178, 224, 220) else rgba(214, 184, 140, 220),
            bx + g.bayW / 2, g.innerBot - 16 * dp, g.bayW * 0.96f)
        if (idx > 0) {
            val dx = bx - g.bayGap * 0.5f
            drawRoundRect(rgba(82, 49, 28), Offset(dx - 2.5f * dp, g.innerTop + 4 * dp),
                Size(5f * dp, g.innerBot - g.innerTop - 8 * dp), CornerRadius(2f * dp))
        }
    }

    // Reckoning bar
    drawRoundRect(rgba(104, 64, 36), Offset(g.innerLeft + 2 * dp, g.barY - 5 * dp),
        Size(g.innerRight - g.innerLeft - 4 * dp, 10 * dp), CornerRadius(3f * dp))
    drawLine(rgba(204, 152, 74, 210), Offset(g.innerLeft + 2 * dp, g.barY - 4 * dp),
        Offset(g.innerRight - 2 * dp, g.barY - 4 * dp), 1.5f * dp)
    drawLine(rgba(18, 12, 8, 230), Offset(g.innerLeft + 2 * dp, g.barY + 5 * dp),
        Offset(g.innerRight - 2 * dp, g.barY + 5 * dp), 1.5f * dp)

    val nameStyle = labelStyle(g, 1f, FontWeight.Medium)
    val weightStyle = labelStyle(g, 0.85f)
    val countStyle = labelStyle(g, 0.9f, FontWeight.Medium)
    val maxTextW = g.bayW * 0.42f // rods in a bay are 0.46 bay apart

    // One shrink factor per bay and row, so a bay's two labels always match in size.
    val nameScale = FloatArray(NUM_PLACES)
    val weightScale = FloatArray(NUM_PLACES)
    for (p in 0 until NUM_PLACES) {
        val tens = state.subcolInfo(p * 2 + 1)
        val ones = state.subcolInfo(p * 2)
        nameScale[p] = minOf(fitScale(tm, tens.sumerianName, nameStyle, maxTextW), fitScale(tm, ones.sumerianName, nameStyle, maxTextW))
        weightScale[p] = minOf(fitScale(tm, tens.weightLabel, weightStyle, maxTextW), fitScale(tm, ones.weightLabel, weightStyle, maxTextW))
    }

    for (s in 0 until NUM_SUBCOLS) {
        val info = state.subcolInfo(s)
        val cx = g.subcolCenterX(s)
        val lw = g.laneW
        val cap = AbacusState.beadCapacity(s)
        val activeCount = state.counts[s].coerceIn(0, cap)
        val overflowing = state.isOverflowing(s)

        // Header: Sumerian name, weight, count or bundle badge
        drawCentered(tm, info.sumerianName, nameStyle,
            if (info.isTens) rgba(158, 198, 240, 240) else rgba(236, 204, 160, 240),
            cx, g.innerTop + 3 * dp, maxTextW, nameScale[info.place])
        drawCentered(tm, info.weightLabel, weightStyle, rgba(178, 152, 122, 200),
            cx, g.innerTop + 18 * dp, maxTextW, weightScale[info.place])
        if (overflowing) {
            val bw = maxTextW * 0.94f
            val bh = 15f * dp
            val top = g.innerTop + 32 * dp
            drawRoundRect(
                Color(0.76f, 0.50f, 0.12f, 0.75f + 0.25f * pulse),
                Offset(cx - bw / 2, top), Size(bw, bh), CornerRadius(4f * dp),
            )
            drawCentered(tm, "${info.radix}→1", countStyle, rgba(255, 244, 220), cx, top + 0.5f * dp, bw * 0.92f)
        } else {
            drawCentered(tm, "${state.counts[s]}/${info.radix}", countStyle,
                if (state.counts[s] > 0) rgba(236, 212, 168, 230) else rgba(130, 114, 96, 175),
                cx, g.innerTop + 33 * dp, maxTextW)
        }

        // Rod shaft
        drawLine(rgba(12, 8, 5, 190), Offset(cx + 1 * dp, g.rodTop), Offset(cx + 1 * dp, g.rodBot), 4f * dp)
        drawLine(rgba(174, 138, 76, 220), Offset(cx, g.rodTop), Offset(cx, g.rodBot), 3f * dp)

        val beadH = g.beadH(s)
        val beadW = minOf(lw * 0.9f, beadH * 2.15f)
        val anim = beadAnims[s].value
        for (b in 0 until cap) {
            // Beads 0..count-1 (the upper ones) are raised; the lowest raised bead sits on
            // the bar, so a newly raised bead joins at the bar and the stack moves up.
            val t = (anim - b).coerceIn(0f, 1f)
            val raisedY = g.raisedY(s, maxOf(0f, anim - 1f - b))
            val cy = g.restY(s, b) + (raisedY - g.restY(s, b)) * t
            val isActive = b < activeCount
            val isOverflowBead = b == cap - 1

            val body: Color
            val hi: Color
            val rim: Color
            when {
                isOverflowBead && isActive -> {
                    body = rgba(218, 152, 42); hi = rgba(255, 224, 132); rim = rgba(128, 76, 12)
                }
                info.isTens -> {
                    body = if (isActive) rgba(46, 102, 168) else rgba(34, 62, 98, 235)
                    hi = if (isActive) rgba(138, 188, 240, 220) else rgba(84, 120, 162, 170)
                    rim = rgba(18, 36, 62)
                }
                else -> {
                    body = if (isActive) rgba(186, 84, 48) else rgba(118, 60, 40, 235)
                    hi = if (isActive) rgba(242, 156, 114, 220) else rgba(162, 96, 72, 170)
                    rim = rgba(68, 28, 16)
                }
            }

            val r = CornerRadius(beadH * 0.48f)
            val tl = Offset(cx - beadW / 2, cy - beadH / 2)
            val sz = Size(beadW, beadH)
            if (isOverflowBead && overflowing) {
                drawRoundRect(rgba(248, 192, 64, (70 + 80 * pulse).toInt()),
                    tl - Offset(3 * dp, 3 * dp), Size(beadW + 6 * dp, beadH + 6 * dp), CornerRadius(beadH * 0.6f))
            }
            drawRoundRect(rgba(0, 0, 0, 110), tl + Offset(1.5f * dp, 2f * dp), sz, r)
            drawRoundRect(body, tl, sz, r)
            drawRoundRect(hi, Offset(tl.x + beadW * 0.16f, tl.y + beadH * 0.16f),
                Size(beadW * 0.68f, beadH * 0.26f), CornerRadius(beadH * 0.25f))
            drawRoundRect(rim, tl, sz, r, style = Stroke(1.1f * dp))
        }
    }
}

private fun DrawScope.drawRadix(g: BeadFrameGeometry, intBays: Float, dragging: Boolean, tm: TextMeasurer) {
    val dp = g.dp
    val rx = g.radixX(intBays)
    val top = g.innerTop + 2 * dp
    val bot = g.innerBot - 2 * dp
    drawLine(rgba(236, 178, 66, 85), Offset(rx, top - 2 * dp), Offset(rx, bot + 2 * dp), 9f * dp)
    drawLine(rgba(232, 182, 74, 245), Offset(rx, top - 2 * dp), Offset(rx, bot + 2 * dp), 3.2f * dp)
    drawLine(rgba(255, 232, 168, 245), Offset(rx - 0.8f * dp, top), Offset(rx - 0.8f * dp, bot), 1f * dp)

    // Semicolon badge above the frame
    val badge = Offset(rx, g.frameTop - 2 * dp)
    val br = (if (dragging) 14f else 11.5f) * dp
    drawCircle(rgba(42, 28, 16, 245), br, badge)
    drawCircle(rgba(232, 182, 74, 245), br, badge, style = Stroke(2f * dp))
    val layout = tm.measure(";", TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
    drawText(layout, rgba(255, 232, 168),
        Offset(badge.x - layout.size.width / 2f, badge.y - layout.size.height / 2f))
}

private fun DrawScope.drawArc(g: BeadFrameGeometry, arc: ArcEvent, progress: Float) {
    val dp = g.dp
    val alpha = if (progress < 0.7f) 1f else 1f - (progress - 0.7f) / 0.3f
    val y = g.innerTop + 26 * dp
    val x0 = g.subcolCenterX(arc.from)
    val x1 = g.subcolCenterX(arc.to)
    val mx = (x0 + x1) / 2
    val h = 26f * dp + abs(x1 - x0) * 0.14f
    val p0 = Offset(x0, y)
    val pc = Offset(mx, y - h)
    val p1 = Offset(x1, y)
    val col = if (arc.isBorrow) Color(230, 124, 72).copy(alpha = alpha * 0.94f)
    else Color(244, 196, 78).copy(alpha = alpha * 0.96f)

    val path = Path().apply {
        moveTo(p0.x, p0.y)
        quadraticTo(pc.x, pc.y, p1.x, p1.y)
    }
    drawPath(path, col, style = Stroke(3f * dp))
    val t = progress
    val u = 1 - t
    val spark = Offset(u * u * p0.x + 2 * u * t * pc.x + t * t * p1.x, u * u * p0.y + 2 * u * t * pc.y + t * t * p1.y)
    drawCircle(col, 5.5f * dp, spark)
    drawCircle(Color(255, 248, 220).copy(alpha = alpha), 2.5f * dp, spark)
}

// ---------------------------------------------------------------------------------------
// Cuneiform tablet strip (procedural pressed-clay wedges)
// ---------------------------------------------------------------------------------------

private val WEDGE_FILL = rgba(88, 57, 34, 245)
private val WEDGE_SHADOW = rgba(48, 28, 15)
private val WEDGE_HI = rgba(236, 206, 162, 170)

private fun DrawScope.drawTabletStrip(g: BeadFrameGeometry, state: AbacusState, tm: TextMeasurer) {
    val dp = g.dp
    val pos = Offset(g.stripLeft, g.stripTop)
    val size = Size(g.stripRight - g.stripLeft, g.stripH)
    val r = CornerRadius(10f * dp)
    drawRoundRect(rgba(0, 0, 0, 95), pos + Offset(2 * dp, 3 * dp), size, r)
    drawRoundRect(rgba(194, 158, 114), pos, size, r)
    drawRoundRect(rgba(209, 175, 130), pos + Offset(5 * dp, 4 * dp), Size(size.width - 10 * dp, size.height - 8 * dp), CornerRadius(7f * dp))
    drawRoundRect(rgba(92, 66, 44), pos, size, r, style = Stroke(2f * dp))

    val label = tm.measure("CLAY TABLET", TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp))
    drawText(label, rgba(90, 58, 32, 170), pos + Offset(10 * dp, 4 * dp))

    var highestNz = -1
    for (p in NUM_PLACES - 1 downTo 0) {
        if (state.counts[p * 2] != 0 || state.counts[p * 2 + 1] != 0) {
            highestNz = p
            break
        }
    }

    val glyphY = pos.y + 14f * dp
    val glyphH = maxOf(20f * dp, size.height - 20f * dp)
    for (idx in 0 until NUM_PLACES) {
        val p = NUM_PLACES - 1 - idx
        val bx = g.bayX(idx)
        if (idx > 0) {
            val dx = bx - g.bayGap * 0.5f
            drawLine(rgba(142, 108, 72, 180), Offset(dx, pos.y + 8 * dp), Offset(dx, pos.y + size.height - 8 * dp), 1f * dp)
        }
        val tens = state.counts[p * 2 + 1]
        val ones = state.counts[p * 2]
        var showZero = (highestNz > p && p >= state.fracPlaces) ||
            (highestNz < state.fracPlaces && p == state.fracPlaces)
        if (highestNz == -1 && p == state.fracPlaces) showZero = true
        drawCuneiformDigit(Offset(bx, glyphY), g.bayW, glyphH, tens, ones, showZero)
    }

    if (state.fracPlaces in 1..NUM_PLACES) {
        val rx = g.radixXForFrac(state.fracPlaces)
        drawLine(rgba(180, 118, 28, 220), Offset(rx, pos.y + 4 * dp), Offset(rx, pos.y + size.height - 4 * dp), 2.5f * dp)
        drawCircle(rgba(180, 118, 28, 240), 3f * dp, Offset(rx, pos.y + size.height - 10 * dp))
    }
}

/** Winkelhaken (value 10): apex on the left, two wings opening to the right. */
private fun DrawScope.drawCornerWedge(tip: Offset, w: Float, h: Float) {
    val p0 = Offset(tip.x, tip.y + h * 0.5f)
    val p1 = Offset(tip.x + w, tip.y)
    val p2 = Offset(tip.x + w * 0.56f, tip.y + h * 0.5f)
    val p3 = Offset(tip.x + w, tip.y + h)
    drawPoly(WEDGE_SHADOW, listOf(p0, p1, p2))
    drawPoly(WEDGE_FILL, listOf(p0, p2, p3))
    drawLine(WEDGE_HI, p2, p3, 1.2f * density)
    drawLine(WEDGE_SHADOW, p0, p1, 1.2f * density)
}

/** Vertical wedge (value 1): triangular stylus head and tapered tail. */
private fun DrawScope.drawVerticalWedge(topCenter: Offset, headW: Float, height: Float) {
    val headH = height * 0.34f
    val tl = Offset(topCenter.x - headW * 0.5f, topCenter.y)
    val tr = Offset(topCenter.x + headW * 0.5f, topCenter.y)
    val midL = Offset(topCenter.x - headW * 0.14f, topCenter.y + headH)
    val midR = Offset(topCenter.x + headW * 0.14f, topCenter.y + headH)
    val tip = Offset(topCenter.x, topCenter.y + height)
    drawPoly(WEDGE_SHADOW, listOf(tl, tr, midR, midL))
    drawPoly(WEDGE_FILL, listOf(midL, midR, tip))
    drawLine(WEDGE_SHADOW, tl, tip, 1.1f * density)
    drawLine(WEDGE_HI, tr, midR, 1.1f * density)
}

/** Medial zero: two small slanted wedges. */
private fun DrawScope.drawZeroWedges(center: Offset, h: Float) {
    val len = h * 0.36f
    val hw = len * 0.28f
    for (i in 0..1) {
        val cy = center.y + if (i == 0) -h * 0.18f else h * 0.16f
        val cx = center.x + if (i == 0) -len * 0.12f else len * 0.12f
        drawPoly(
            if (i == 0) WEDGE_SHADOW else WEDGE_FILL,
            listOf(
                Offset(cx - len * 0.45f, cy - len * 0.35f),
                Offset(cx - len * 0.15f, cy - len * 0.55f),
                Offset(cx + len * 0.45f, cy + len * 0.45f),
                Offset(cx - hw * 0.5f, cy + hw * 0.25f),
            ),
        )
    }
}

private fun DrawScope.drawCuneiformDigit(origin: Offset, boxW: Float, boxH: Float, tens: Int, ones: Int, showZero: Boolean) {
    if (tens <= 0 && ones <= 0) {
        if (showZero) drawZeroWedges(Offset(origin.x + boxW * 0.5f, origin.y + boxH * 0.5f), boxH * 0.72f)
        return
    }
    val padX = boxW * 0.08f
    val padY = boxH * 0.12f
    val availW = maxOf(8f, boxW - 2 * padX)
    val availH = maxOf(8f, boxH - 2 * padY)
    val hasTens = tens > 0
    val hasOnes = ones > 0
    val tensW = if (hasTens) (if (hasOnes) availW * 0.46f else availW * 0.65f) else 0f
    val gap = if (hasTens && hasOnes) availW * 0.06f else 0f
    val onesW = if (hasOnes) (if (hasTens) availW * 0.48f else availW * 0.65f) else 0f
    val startX = origin.x + (boxW - (tensW + gap + onesW)) * 0.5f
    val startY = origin.y + padY

    if (hasTens) {
        val topRow = minOf(tens, 3)
        val botRow = maxOf(0, tens - 3)
        val rows = if (botRow > 0) 2 else 1
        val cols = maxOf(topRow, botRow)
        val cw = minOf(tensW / maxOf(1, cols) * 0.88f, availH * 0.42f)
        val ch = minOf(availH / rows * 0.82f, cw * 1.15f)
        val rowStep = ch * 1.08f
        val colStep = cw * 0.96f
        val blockH = rows * ch + (rows - 1) * (rowStep - ch)
        val y0 = startY + (availH - blockH) * 0.5f
        for (i in 0 until topRow) {
            drawCornerWedge(Offset(startX + (tensW - topRow * colStep) * 0.5f + i * colStep, y0), cw, ch)
        }
        for (i in 0 until botRow) {
            drawCornerWedge(Offset(startX + (tensW - botRow * colStep) * 0.5f + i * colStep, y0 + rowStep), cw, ch)
        }
    }

    if (hasOnes) {
        val ox0 = startX + tensW + gap
        val rows = ((ones + 2) / 3).coerceIn(1, 4)
        val maxPerRow = minOf(ones, 3)
        val headW = minOf(onesW / maxOf(1, maxPerRow) * 0.72f, availH * 0.26f)
        val rowH = availH / rows
        val wedgeH = rowH * 0.88f
        val colStep = maxOf(headW * 1.18f, onesW / maxOf(1, maxPerRow) * 0.85f)
        var remaining = ones
        var r = 0
        while (r < rows && remaining > 0) {
            val inRow = minOf(remaining, 3)
            val rowW = inRow * colStep
            val rx = ox0 + (onesW - rowW) * 0.5f + colStep * 0.5f
            val ry = startY + r * rowH + (rowH - wedgeH) * 0.5f
            for (c in 0 until inRow) drawVerticalWedge(Offset(rx + c * colStep, ry), headW, wedgeH)
            remaining -= inRow
            r++
        }
    }
}
