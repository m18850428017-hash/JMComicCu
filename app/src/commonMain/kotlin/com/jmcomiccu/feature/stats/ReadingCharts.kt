package com.jmcomiccu.feature.stats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmcomiccu.data.stats.HeatCell
import com.jmcomiccu.data.stats.StatsBar
import com.zeroui.kit.components.Text
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.ZeroTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

/** Fast start, long soft landing. */
internal val EmphasizedEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/** Ease-out with a small overshoot past 1. */
internal fun backOut(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val t = x - 1f
    return 1f + c3 * t * t * t + c1 * t * t
}

private fun cubicOut(x: Float): Float = 1f - (1f - x).pow(3)

/** Progress 0-1 that replays from 0 whenever [key] changes; stays at 1 with reduced motion. */
@Composable
internal fun rememberEntrance(key: Any?, durationMillis: Int, delayMillis: Int = 0): State<Float> {
    val reduced = LocalReducedMotion.current
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key, reduced) {
        if (reduced) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        if (delayMillis > 0) delay(delayMillis.toLong())
        progress.animateTo(1f, tween(durationMillis, easing = LinearEasing))
    }
    return progress.asState()
}

/** Number that counts from 0 to [target] on first show and glides to each new target. */
@Composable
internal fun rememberCountUp(target: Float, durationMillis: Int = 1100, delayMillis: Int = 0): State<Float> {
    val reduced = LocalReducedMotion.current
    val value = remember { Animatable(if (reduced) target else 0f) }
    LaunchedEffect(target, reduced) {
        if (reduced) {
            value.snapTo(target)
        } else {
            if (value.value == 0f && delayMillis > 0) delay(delayMillis.toLong())
            value.animateTo(target, tween(durationMillis, easing = EmphasizedEasing))
        }
    }
    return value.asState()
}

/**
 * Ring of today's goal: a gradient arc with a round head and a darker second lap past 100 %.
 */
@Composable
internal fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 14.dp,
    celebrate: Int = 0,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val reduced = LocalReducedMotion.current
    val accent = ZeroTheme.colors.accent
    val track = ZeroTheme.colors.outline.copy(alpha = 0.22f)
    val soft = lerp(accent, Color.White, 0.42f)
    val deep = lerp(accent, Color.Black, 0.3f)
    val animated = rememberCountUp(progress.coerceIn(0f, 2f), durationMillis = 1500, delayMillis = 120)
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(celebrate) {
        if (celebrate == 0 || reduced) return@LaunchedEffect
        bounce.snapTo(0.9f)
        bounce.animateTo(1f, spring(dampingRatio = 0.32f, stiffness = Spring.StiffnessLow))
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = bounce.value
                    scaleY = bounce.value
                },
        ) {
            val stroke = strokeWidth.toPx()
            val radius = size.minDimension / 2f - stroke * 0.6f
            val arcTopLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            val p = animated.value
            drawCircle(track, radius, center, style = Stroke(stroke))
            val first = p.coerceIn(0f, 1f)
            if (first > 0.002f) {
                val sweep = 360f * first
                rotate(-90f, center) {
                    drawArc(
                        brush = Brush.sweepGradient(0f to soft, first to accent, 1f to accent, center = center),
                        startAngle = 0f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                    drawCircle(soft, stroke / 2f, Offset(center.x + radius, center.y))
                }
                val second = (p - 1f).coerceIn(0f, 1f)
                if (second > 0.002f) {
                    rotate(-90f, center) {
                        drawArc(deep, 0f, 360f * second, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                }
                val headAngle = (-90f + 360f * (if (second > 0f) second else first)) * (PI / 180f).toFloat()
                val head = Offset(center.x + radius * cos(headAngle), center.y + radius * sin(headAngle))
                val headColor = if (second > 0f) deep else accent
                drawCircle(headColor, stroke / 2f, head)
                drawCircle(Color.White.copy(alpha = 0.92f), stroke * 0.16f, head)
            }
        }
        CelebrationBurst(trigger = celebrate, modifier = Modifier.matchParentSize())
        content()
    }
}

private class Particle(
    val angle: Float,
    val speed: Float,
    val size: Float,
    val spin: Float,
    val shape: Int,
    val tint: Int,
)

/** One-shot burst of confetti and a shock wave around the ring; replays when [trigger] grows. */
@Composable
internal fun CelebrationBurst(trigger: Int, modifier: Modifier = Modifier) {
    if (trigger == 0 || LocalReducedMotion.current) return
    val accent = ZeroTheme.colors.accent
    val tints = listOf(accent, lerp(accent, Color.White, 0.5f), lerp(accent, Color.Black, 0.25f), ZeroTheme.colors.content.copy(alpha = 0.7f))
    val progress = remember(trigger) { Animatable(0f) }
    LaunchedEffect(trigger) { progress.animateTo(1f, tween(1700, easing = LinearEasing)) }
    val particles = remember(trigger) {
        val random = Random(trigger * 7919)
        List(42) {
            Particle(
                angle = random.nextFloat() * 2f * PI.toFloat(),
                speed = 0.45f + random.nextFloat() * 0.75f,
                size = 0.6f + random.nextFloat() * 0.9f,
                spin = (random.nextFloat() - 0.5f) * 4f,
                shape = random.nextInt(3),
                tint = random.nextInt(4),
            )
        }
    }
    Canvas(modifier) {
        val t = progress.value
        if (t >= 1f) return@Canvas
        val base = size.minDimension / 2f * 0.8f
        val wave = cubicOut((t / 0.55f).coerceAtMost(1f))
        if (wave < 1f) {
            drawCircle(
                color = accent.copy(alpha = 0.55f * (1f - wave)),
                radius = base * (1f + 0.55f * wave),
                center = center,
                style = Stroke(width = 8.dp.toPx() * (1f - wave) + 1f),
            )
        }
        val unit = 4.dp.toPx()
        val fall = 46.dp.toPx() * t * t
        val travel = cubicOut(t)
        val fade = (1f - t).pow(1.4f)
        particles.forEach { particle ->
            val distance = base * (0.92f + particle.speed * 0.85f * travel)
            val position = Offset(
                center.x + cos(particle.angle) * distance,
                center.y + sin(particle.angle) * distance + fall * particle.speed,
            )
            val color = tints[particle.tint].copy(alpha = tints[particle.tint].alpha * fade)
            val s = unit * particle.size
            rotate(particle.spin * 360f * t + particle.angle * 57f, position) {
                when (particle.shape) {
                    0 -> drawCircle(color, s * 0.55f, position)
                    1 -> drawRoundRect(color, Offset(position.x - s, position.y - s * 0.32f), Size(s * 2f, s * 0.64f), CornerRadius(s * 0.3f))
                    else -> drawRect(color, Offset(position.x - s * 0.45f, position.y - s * 0.45f), Size(s * 0.9f, s * 0.9f))
                }
            }
        }
    }
}

/**
 * Bar chart with staggered spring growth, an optional dashed goal line, a highlighted last bar and
 * a value bubble on tap.
 */
@Composable
internal fun TrendBars(
    bars: List<StatsBar>,
    labels: List<String?>,
    valueTexts: List<String>,
    goalMillis: Long?,
    goalLabel: String,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 176.dp,
) {
    val colors = ZeroTheme.colors
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = colors.contentMuted, textAlign = TextAlign.Center)
    val bubbleStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.card)
    val measuredLabels = remember(labels, labelStyle) { labels.map { it?.let { text -> measurer.measure(text, labelStyle) } } }
    val goalText = remember(goalLabel, labelStyle) { measurer.measure(goalLabel, labelStyle) }
    var selected by remember(bars.size, bars.firstOrNull()?.start) { mutableStateOf<Int?>(null) }
    val stagger = if (bars.size > 12) 22 else 55
    val growMillis = 620
    val entrance = rememberEntrance(bars.size to bars.firstOrNull()?.start, growMillis + stagger * (bars.size - 1).coerceAtLeast(0))
    val pop = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected != null) {
            pop.snapTo(0.6f)
            pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val selectedText = selected?.let { valueTexts.getOrNull(it) }
    val bubble = remember(selectedText, bubbleStyle) { selectedText?.let { measurer.measure(it, bubbleStyle) } }
    val maxValue = max(bars.maxOfOrNull { it.millis } ?: 0L, goalMillis ?: 0L).coerceAtLeast(60_000L) * 1.12f
    Canvas(
        modifier
            .fillMaxWidth()
            .height(chartHeight)
            .pointerInput(bars.size) {
                detectTapGestures { offset ->
                    if (bars.isEmpty()) return@detectTapGestures
                    val index = (offset.x / (size.width.toFloat() / bars.size)).toInt().coerceIn(0, bars.lastIndex)
                    selected = if (selected == index) null else index
                }
            },
    ) {
        if (bars.isEmpty()) return@Canvas
        val top = 30.dp.toPx()
        val bottom = 20.dp.toPx()
        val area = size.height - top - bottom
        val slot = size.width / bars.size
        val barWidth = min(slot * if (bars.size <= 12) 0.5f else 0.62f, 26.dp.toPx())
        val elapsed = entrance.value * (growMillis + stagger * (bars.size - 1))
        val active = selected ?: bars.lastIndex
        val baseline = top + area
        drawLine(colors.outline.copy(alpha = 0.35f), Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
        bars.forEachIndexed { index, bar ->
            val local = ((elapsed - index * stagger) / growMillis).coerceIn(0f, 1f)
            val grow = if (local >= 1f) 1f else backOut(local)
            val x = slot * index + (slot - barWidth) / 2f
            val full = area * (bar.millis / maxValue)
            val height = if (bar.millis > 0L) max(full * grow, barWidth * 0.5f * local) else 3.dp.toPx() * local
            val color = when {
                bar.millis <= 0L -> colors.outline.copy(alpha = 0.4f)
                index == active -> colors.accent
                selected != null -> colors.accent.copy(alpha = 0.22f)
                else -> colors.accent.copy(alpha = 0.34f)
            }
            drawRoundRect(color, Offset(x, baseline - height), Size(barWidth, height), CornerRadius(min(barWidth / 2f, height / 2f)))
            measuredLabels.getOrNull(index)?.let { label ->
                drawText(
                    textLayoutResult = label,
                    color = if (index == active) colors.accent else colors.contentMuted,
                    topLeft = Offset(slot * index + (slot - label.size.width) / 2f, baseline + 5.dp.toPx()),
                )
            }
        }
        if (goalMillis != null && goalMillis > 0L) {
            val y = baseline - area * (goalMillis / maxValue)
            drawLine(
                color = colors.content.copy(alpha = 0.35f * entrance.value),
                start = Offset(0f, y),
                end = Offset(size.width - goalText.size.width - 6.dp.toPx(), y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
            )
            drawText(goalText, color = colors.contentMuted.copy(alpha = entrance.value), topLeft = Offset(size.width - goalText.size.width, y - goalText.size.height / 2f))
        }
        val index = selected
        if (index != null && bubble != null) {
            val bar = bars[index]
            val height = if (bar.millis > 0L) max(area * (bar.millis / maxValue), barWidth * 0.5f) else 3.dp.toPx()
            val padX = 8.dp.toPx()
            val padY = 4.dp.toPx()
            val w = bubble.size.width + padX * 2f
            val h = bubble.size.height + padY * 2f
            val cx = (slot * index + slot / 2f).coerceIn(w / 2f, size.width - w / 2f)
            val bottomY = baseline - height - 6.dp.toPx()
            val scale = pop.value
            val sw = w * scale
            val sh = h * scale
            drawRoundRect(colors.content, Offset(cx - sw / 2f, bottomY - sh), Size(sw, sh), CornerRadius(sh / 2f))
            if (scale > 0.85f) {
                drawText(bubble, color = colors.card, topLeft = Offset(cx - bubble.size.width / 2f, bottomY - sh + (sh - bubble.size.height) / 2f))
            }
        }
    }
}

/** Color of a calendar cell level 0-4. */
@Composable
private fun heatColors(): List<Color> {
    val accent = ZeroTheme.colors.accent
    return listOf(ZeroTheme.colors.outline.copy(alpha = 0.22f), accent.copy(alpha = 0.3f), accent.copy(alpha = 0.55f), accent.copy(alpha = 0.82f), accent)
}

/** Legend squares of the calendar levels. */
@Composable
internal fun HeatLegend(less: String, more: String, modifier: Modifier = Modifier) {
    val levels = heatColors()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(text = less, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted)
        levels.forEach { color ->
            Box(
                Modifier
                    .padding(start = 4.dp)
                    .width(11.dp)
                    .height(11.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color),
            )
        }
        Text(text = more, style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted, modifier = Modifier.padding(start = 4.dp))
    }
}

/**
 * Check-in calendar: Monday-first week columns revealed in a diagonal wave, check-in dots,
 * an outline on today and a tap to pick a day.
 */
@Composable
internal fun CheckInHeatmap(
    columns: List<List<HeatCell>>,
    monthLabels: List<String?>,
    today: Long,
    selected: Long?,
    onSelect: (HeatCell) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ZeroTheme.colors
    val levels = heatColors()
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = colors.contentMuted)
    val measured = remember(monthLabels, labelStyle) { monthLabels.map { it?.let { text -> measurer.measure(text, labelStyle) } } }
    val waveStep = 26
    val cellMillis = 460
    val entrance = rememberEntrance(columns.size, cellMillis + waveStep * (columns.size + 6), delayMillis = 100)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = 4.dp
        val cell = (maxWidth - gap * (columns.size - 1)) / columns.size.coerceAtLeast(1)
        val labelHeight = 16.dp
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(labelHeight + cell * 7 + gap * 6)
                .pointerInput(columns) {
                    detectTapGestures { offset ->
                        val step = (cell + gap).toPx()
                        val column = (offset.x / step).toInt()
                        val row = ((offset.y - labelHeight.toPx()) / step).toInt()
                        columns.getOrNull(column)?.getOrNull(row)?.takeIf { !it.future }?.let(onSelect)
                    }
                },
        ) {
            val size = cell.toPx()
            val step = (cell + gap).toPx()
            val top = labelHeight.toPx()
            val elapsed = entrance.value * (cellMillis + waveStep * (columns.size + 6))
            measured.forEachIndexed { index, label ->
                if (label != null) drawText(label, topLeft = Offset(index * step, 0f))
            }
            columns.forEachIndexed { column, days ->
                days.forEachIndexed { row, day ->
                    if (day.future) return@forEachIndexed
                    val local = ((elapsed - (column + row) * waveStep) / cellMillis).coerceIn(0f, 1f)
                    if (local <= 0f) return@forEachIndexed
                    val scale = if (local >= 1f) 1f else backOut(local).coerceAtLeast(0f)
                    val s = size * scale
                    val x = column * step + (size - s) / 2f
                    val y = top + row * step + (size - s) / 2f
                    val corner = CornerRadius(s * 0.26f)
                    drawRoundRect(levels[day.level].copy(alpha = levels[day.level].alpha * local), Offset(x, y), Size(s, s), corner)
                    if (day.checkedIn) {
                        drawCircle(colors.onAccent.copy(alpha = 0.92f * local), s * 0.13f, Offset(x + s / 2f, y + s / 2f))
                    }
                    if (day.day == today) {
                        val inset = -2.dp.toPx()
                        drawRoundRect(
                            color = colors.accent,
                            topLeft = Offset(x + inset, y + inset),
                            size = Size(s - inset * 2f, s - inset * 2f),
                            cornerRadius = CornerRadius(s * 0.34f),
                            style = Stroke(1.5.dp.toPx()),
                        )
                    }
                    if (day.day == selected) {
                        drawRoundRect(colors.content, Offset(x, y), Size(s, s), corner, style = Stroke(2.dp.toPx()))
                    }
                }
            }
        }
    }
}

/**
 * Round 24-hour dial: one radial bar per hour grown in clockwise order, the peak hour in full accent,
 * hour labels and a dot at the current time.
 */
@Composable
internal fun HourDial(
    hours: List<Long>,
    peak: Int?,
    nowHour: Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val colors = ZeroTheme.colors
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = colors.contentMuted)
    val labels = remember(labelStyle) { listOf(0, 6, 12, 18).associateWith { measurer.measure(it.toString(), labelStyle) } }
    val entrance = rememberEntrance(hours, 1500, delayMillis = 150)
    val maxValue = (hours.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val outer = size.minDimension / 2f
            val inner = outer * 0.38f
            val reach = outer * 0.44f
            val toRadians = (PI / 180.0).toFloat()
            val step = 2f * PI.toFloat() * inner / 24f
            val thickness = step * 0.5f
            drawCircle(colors.outline.copy(alpha = 0.3f), inner - thickness, center, style = Stroke(1.dp.toPx()))
            val sweep = entrance.value * 30f
            for (hour in 0 until 24) {
                val angle = (-90f + (hour + 0.5f) * 15f) * toRadians
                val direction = Offset(cos(angle), sin(angle))
                val local = cubicOut(((sweep - hour) / 6f).coerceIn(0f, 1f))
                val norm = hours.getOrElse(hour) { 0L } / maxValue
                val start = center + direction * inner
                if (norm <= 0f) {
                    drawCircle(colors.outline.copy(alpha = 0.45f * local), thickness * 0.3f, start)
                    continue
                }
                val length = max(reach * norm, thickness * 0.2f) * local
                val color = if (hour == peak) colors.accent else colors.accent.copy(alpha = 0.22f + 0.5f * norm)
                drawLine(color, start, start + direction * length, thickness, StrokeCap.Round)
            }
            labels.forEach { (hour, label) ->
                val angle = (-90f + hour * 15f) * toRadians
                val position = center + Offset(cos(angle), sin(angle)) * (outer - label.size.height * 0.6f)
                drawText(label, topLeft = Offset(position.x - label.size.width / 2f, position.y - label.size.height / 2f))
            }
            val nowAngle = (-90f + nowHour * 15f) * toRadians
            val dot = center + Offset(cos(nowAngle), sin(nowAngle)) * (inner - thickness)
            drawCircle(colors.accent, 3.5.dp.toPx(), dot)
        }
        content()
    }
}

/**
 * Capsule of options with an elastic indicator: the leading edge springs ahead and the trailing
 * edge catches up.
 */
@Composable
internal fun SlidingSegments(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    trackColor: Color = ZeroTheme.colors.outline.copy(alpha = 0.16f),
    indicatorColor: Color = ZeroTheme.colors.card,
    selectedTextColor: Color = ZeroTheme.colors.content,
    height: Dp = 40.dp,
) {
    var previous by remember { mutableIntStateOf(selected) }
    val forward = selected >= previous
    LaunchedEffect(selected) { previous = selected }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(trackColor),
    ) {
        val segment = maxWidth / options.size.coerceAtLeast(1)
        val fast = spring<Dp>(dampingRatio = 0.8f, stiffness = 700f)
        val slow = spring<Dp>(dampingRatio = 0.85f, stiffness = 260f)
        val left by animateDpAsState(segment * selected, if (forward) slow else fast, label = "left")
        val right by animateDpAsState(segment * (selected + 1), if (forward) fast else slow, label = "right")
        Box(
            Modifier
                .offset { IntOffset(left.roundToPx(), 0) }
                .width((right - left).coerceAtLeast(0.dp))
                .fillMaxHeight()
                .padding(3.dp)
                .clip(CircleShape)
                .background(indicatorColor),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            options.forEachIndexed { index, option ->
                val color by animateColorAsState(
                    if (index == selected) selectedTextColor else ZeroTheme.colors.contentMuted,
                    tween(220),
                    label = "segment",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(role = Role.Tab, onClick = { onSelect(index) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = option,
                        style = ZeroTheme.typography.label,
                        fontWeight = if (index == selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = color,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Thin capsule bar that fills to [fraction] after [delayMillis]. */
@Composable
internal fun FillBar(fraction: Float, modifier: Modifier = Modifier, delayMillis: Int = 0, color: Color = ZeroTheme.colors.accent) {
    val track = ZeroTheme.colors.outline.copy(alpha = 0.2f)
    val fill = rememberCountUp(fraction.coerceIn(0f, 1f), durationMillis = 1000, delayMillis = delayMillis)
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(track, cornerRadius = r)
        val width = size.width * fill.value
        if (width > 0f) {
            drawRoundRect(color, size = Size(max(width, size.height), size.height), cornerRadius = r)
        }
    }
}
