package io.github.notifilter.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/*
 * The guided tour new users get the first time they open the app (and again from the Tutorial button): a
 * bouncing blue arrow and a speech bubble that point at the real buttons, one at a time, and move on
 * when the user taps them, like a game's tutorial level. Everything outside the highlighted spot is
 * dimmed and ignores taps, so the next step is always obvious; Skip leaves the tour at any point.
 */

/** Things on screen the tour can point at. Screens mark them with [tourTarget]. */
enum class TourTarget { GrantAccess, RulesTab, RecentTab, FilteredTab, List, FirstRow, NewRule, AddRule, SaveRule, Tutorial }

/** Where each marked element currently is, in the root's coordinates. */
class TourTargets {
    internal val bounds = mutableStateMapOf<TourTarget, Rect>()
    operator fun get(target: TourTarget): Rect? = bounds[target]
}

val LocalTourTargets = staticCompositionLocalOf<TourTargets?> { null }

@Composable
fun ProvideTourTargets(targets: TourTargets, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalTourTargets provides targets, content = content)

/** Lets the tour find this element. Costs nothing when no tour is running. */
fun Modifier.tourTarget(target: TourTarget): Modifier = composed {
    val targets = LocalTourTargets.current ?: return@composed Modifier
    DisposableEffect(targets, target) { onDispose { targets.bounds.remove(target) } }
    Modifier.onGloballyPositioned { targets.bounds[target] = it.boundsInRoot() }
}

/**
 * One step of the tour. [spotlight] is the part of the screen left bright and tappable, and the arrow
 * points at [pointAt] (by default the spotlight itself). Without a spotlight nothing is dimmed or
 * blocked. [action] adds a button for steps that only explain something.
 */
data class TourStep(
    val text: String,
    val spotlight: TourTarget? = null,
    val pointAt: TourTarget? = spotlight,
    val action: String? = null,
    /** The final step has nothing left to skip. */
    val last: Boolean = false,
)

/** The tour's blue, the same in light and dark themes so the arrow always stands out like a game's. */
private val TourBlue = Color(0xFF1A73E8)

@Composable
fun TourOverlay(step: TourStep, targets: TourTargets, onAction: () -> Unit, onSkip: () -> Unit) {
    val density = LocalDensity.current
    val pad = with(density) { 6.dp.toPx() }
    val hole = step.spotlight?.let { targets[it] }?.inflate(pad)
    val point = step.pointAt?.let { targets[it] }
    // A target that hasn't been laid out yet (e.g. mid-navigation) shows the bubble alone for a frame.
    val waiting = step.spotlight != null && hole == null

    val transition = rememberInfiniteTransition(label = "tour")
    val bounce by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bounce",
    )
    val pulse by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1400)), label = "pulse")
    // The spotlight glides from one target to the next, but appears in place the first time.
    val glide = remember { Animatable(hole ?: Rect.Zero, RectConverter) }
    LaunchedEffect(hole) {
        when {
            hole == null -> Unit
            glide.value == Rect.Zero -> glide.snapTo(hole)
            else -> glide.animateTo(hole, spring(stiffness = Spring.StiffnessMediumLow))
        }
    }
    val animatedHole = glide.value.takeIf { it != Rect.Zero } ?: hole ?: Rect.Zero

    Box(Modifier.fillMaxSize()) {
        if (hole != null) {
            // The scrim, with the spotlight cut out of it and a ring pulsing around the hole.
            Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                val corner = CornerRadius(12.dp.toPx())
                drawRect(Color.Black.copy(alpha = 0.6f))
                drawRoundRect(Color.Black, animatedHole.topLeft, animatedHole.size, corner, blendMode = BlendMode.Clear)
                val grow = 10.dp.toPx() * pulse
                drawRoundRect(
                    TourBlue.copy(alpha = 1f - pulse),
                    animatedHole.topLeft - Offset(grow, grow),
                    Size(animatedHole.width + grow * 2, animatedHole.height + grow * 2),
                    CornerRadius(corner.x + grow),
                    style = Stroke(3.dp.toPx()),
                )
                drawRoundRect(TourBlue, animatedHole.topLeft, animatedHole.size, corner, style = Stroke(3.dp.toPx()))
            }
            TapBlockers(hole)
        } else if (waiting) {
            TapBlockers(null)
        }
        BubbleAndArrow(step, hole, point, bounce, onAction, onSkip)
    }
}

/** Swallows taps everywhere except [hole], so only the highlighted element can be used. */
@Composable
private fun TapBlockers(hole: Rect?) {
    val block = Modifier.pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
    }
    Layout(
        content = { repeat(4) { Box(block) } },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val r = hole ?: Rect(0f, h.toFloat(), 0f, h.toFloat())
        val top = r.top.roundToInt().coerceIn(0, h)
        val bottom = r.bottom.roundToInt().coerceIn(top, h)
        val left = r.left.roundToInt().coerceIn(0, w)
        val right = r.right.roundToInt().coerceIn(left, w)
        // Above, below, left of and right of the hole.
        val rects = listOf(
            IntRectSpec(0, 0, w, top),
            IntRectSpec(0, bottom, w, h - bottom),
            IntRectSpec(0, top, left, bottom - top),
            IntRectSpec(right, top, w - right, bottom - top),
        )
        val placeables = measurables.zip(rects).map { (m, s) -> m.measure(Constraints.fixed(s.w, s.h)) to s }
        layout(w, h) { placeables.forEach { (p, s) -> p.place(s.x, s.y) } }
    }
}

private class IntRectSpec(val x: Int, val y: Int, val w: Int, val h: Int)

/**
 * The bubble goes on whichever side of the spotlight has more room, with the arrow between it and
 * the thing it points at, bobbing towards it. Without a spotlight the bubble sits at the bottom.
 */
@Composable
private fun BubbleAndArrow(
    step: TourStep,
    hole: Rect?,
    point: Rect?,
    bounce: Float,
    onAction: () -> Unit,
    onSkip: () -> Unit,
) {
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    val arrowSize = 44.dp
    val bounceRange = with(density) { 10.dp.toPx() }
    Layout(
        content = {
            Bubble(step, onAction, onSkip, Modifier.layoutId("bubble"))
            if (point != null) {
                Arrow(pointsDown = true, Modifier.layoutId("down").size(arrowSize))
                Arrow(pointsDown = false, Modifier.layoutId("up").size(arrowSize))
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val margin = 16.dp.roundToPx()
        val safeTop = insets.getTop(this) + margin
        val safeBottom = h - insets.getBottom(this) - margin
        val bubble = measurables.first { it.layoutId == "bubble" }
            .measure(Constraints(maxWidth = (w - margin * 2).coerceAtMost(480.dp.roundToPx())))
        val arrowPx = arrowSize.roundToPx()

        val area = hole ?: point
        // Which side of the highlighted area has more room for the bubble.
        val above = area != null && area.top - safeTop > safeBottom - area.bottom
        val anchorX = (point ?: area)?.center?.x ?: (w / 2f)
        val bubbleX = (anchorX - bubble.width / 2f).roundToInt().coerceIn(margin, (w - margin - bubble.width).coerceAtLeast(margin))
        val bob = (bounce * bounceRange).roundToInt()
        // Keeps the arrow's tip off the spotlight's ring.
        val gap = 6.dp.toPx()

        var arrow: Pair<Placeable, IntPair>? = null
        val bubbleY: Int
        if (area == null) {
            bubbleY = safeBottom - bubble.height
        } else if (above) {
            // Arrow tip just above what it points at; bubble on top of the arrow.
            val tipY = (point?.top?.minus(gap) ?: area.top).roundToInt()
            val arrowTop = tipY - arrowPx - bob
            if (point != null) {
                val p = measurables.first { it.layoutId == "down" }.measure(Constraints.fixed(arrowPx, arrowPx))
                arrow = p to IntPair((point.center.x - arrowPx / 2f).roundToInt(), arrowTop)
            }
            bubbleY = ((if (point != null) tipY - arrowPx - bounceRange.roundToInt() else area.top.roundToInt()) - bubble.height)
                .coerceAtLeast(safeTop)
        } else {
            val tipY = (point?.bottom?.plus(gap) ?: area.bottom).roundToInt()
            val arrowTop = tipY + bob
            if (point != null) {
                val p = measurables.first { it.layoutId == "up" }.measure(Constraints.fixed(arrowPx, arrowPx))
                arrow = p to IntPair((point.center.x - arrowPx / 2f).roundToInt(), arrowTop)
            }
            bubbleY = (if (point != null) tipY + arrowPx + bounceRange.roundToInt() else area.bottom.roundToInt())
                .coerceAtMost(safeBottom - bubble.height)
        }
        layout(w, h) {
            bubble.place(bubbleX, bubbleY)
            arrow?.let { (p, at) -> p.place(at.x, at.y) }
        }
    }
}

private class IntPair(val x: Int, val y: Int)

@Composable
private fun Bubble(step: TourStep, onAction: () -> Unit, onSkip: () -> Unit, modifier: Modifier) {
    Surface(
        modifier,
        shape = RoundedCornerShape(20.dp),
        color = TourBlue,
        contentColor = Color.White,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Text(
                step.text,
                Modifier.padding(end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge,
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                if (!step.last) {
                    TextButton(onClick = onSkip, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                        Text("Skip tutorial")
                    }
                }
                if (step.action != null) {
                    Spacer(Modifier.size(4.dp))
                    Button(
                        onClick = onAction,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = TourBlue),
                    ) { Text(step.action) }
                }
            }
        }
    }
}

/** A chunky arrow with a white outline, so it reads on both the scrim and the bright spotlight. */
@Composable
private fun Arrow(pointsDown: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            // Drawn pointing up, then flipped.
            moveTo(w / 2, 0f)
            lineTo(w, h * 0.5f)
            lineTo(w * 0.68f, h * 0.5f)
            lineTo(w * 0.68f, h)
            lineTo(w * 0.32f, h)
            lineTo(w * 0.32f, h * 0.5f)
            lineTo(0f, h * 0.5f)
            close()
        }
        val inset = 3.dp.toPx()
        val flip = if (pointsDown) -1f else 1f
        scale(0.86f, 0.86f * flip, Offset(w / 2, h / 2)) {
            drawPath(path, Color.White, style = Stroke(inset * 2, join = StrokeJoin.Round))
            drawPath(path, TourBlue)
        }
    }
}

private val RectConverter = TwoWayConverter<Rect, AnimationVector4D>(
    convertToVector = { AnimationVector4D(it.left, it.top, it.right, it.bottom) },
    convertFromVector = { Rect(it.v1, it.v2, it.v3, it.v4) },
)
