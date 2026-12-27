package de.luca.dungeon_master_manager.ui.map

import androidx.compose.ui.geometry.Offset
import de.luca.dungeon_master_manager.data.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class RawStrokeSample(
    val x: Float,
    val y: Float,
    val timeMs: Long
)

/**
 * Smooths raw pointer samples into variable-width [StrokePoint]s using EMA position streamlining,
 * isotropic velocity-to-width mapping, start/end tapering, and gentle collinear decimation.
 *
 * Measuring speed in isotropic `(x * mapAspect, y)` space ensures horizontal and vertical sweeps
 * of the same screen speed produce identical thickness on non-square maps.
 */
fun smoothAndWeightStroke(
    samples: List<RawStrokeSample>,
    mapAspect: Float = 1f,
    streamline: Float = 0.5f,
    minFactor: Float = 0.35f,
    maxFactor: Float = 1.2f,
    taperStartFrac: Float = 0.14f,
    taperEndFrac: Float = 0.08f,
    isHighlighter: Boolean = false
): List<StrokePoint> {
    if (samples.isEmpty()) return emptyList()
    if (samples.size == 1) {
        return listOf(StrokePoint(samples[0].x, samples[0].y, 1f))
    }

    val aspect = if (mapAspect.isFinite() && mapAspect > 0f) mapAspect else 1f
    val effMin = if (isHighlighter) 0.90f else minFactor
    val effMax = if (isHighlighter) 1.05f else maxFactor
    val effTaperStart = if (isHighlighter) 0.04f else taperStartFrac.coerceIn(0f, 0.5f)
    val effTaperEnd = if (isHighlighter) 0.04f else taperEndFrac.coerceIn(0f, 0.5f)
    val alpha = (1f - streamline).coerceIn(0.05f, 1f)

    // 1. EMA position streamline
    val n = samples.size
    val sx = FloatArray(n)
    val sy = FloatArray(n)
    sx[0] = samples[0].x
    sy[0] = samples[0].y
    for (i in 1 until n) {
        sx[i] = sx[i - 1] + (samples[i].x - sx[i - 1]) * alpha
        sy[i] = sy[i - 1] + (samples[i].y - sy[i - 1]) * alpha
    }

    // 2. Isotropic arc length and EMA velocity-to-width mapping
    val cumLen = FloatArray(n)
    val rawFactors = FloatArray(n)
    var emaSpeed = 0f
    var hasSpeed = false

    for (i in 1 until n) {
        val dxIso = (sx[i] - sx[i - 1]) * aspect
        val dyIso = sy[i] - sy[i - 1]
        val distIso = hypot(dxIso, dyIso)
        cumLen[i] = cumLen[i - 1] + distIso

        val dtSec = (samples[i].timeMs - samples[i - 1].timeMs).coerceAtLeast(1L) / 1000f
        val speed = distIso / dtSec
        emaSpeed = if (!hasSpeed) {
            hasSpeed = true
            speed
        } else {
            emaSpeed * 0.65f + speed * 0.35f
        }

        // Smooth monotonic curve: faster sweeps shrink toward effMin, slower strokes widen toward effMax
        val fastness = (emaSpeed / (emaSpeed + 0.45f)).coerceIn(0f, 1f)
        rawFactors[i] = effMax - fastness * (effMax - effMin)
    }
    rawFactors[0] = rawFactors[1]

    // 3. Apply start/end tapering by isotropic arc length
    val totalLen = cumLen[n - 1]
    val weighted = ArrayList<StrokePoint>(n)
    if (totalLen <= 1e-6f) {
        return listOf(StrokePoint(sx[0], sy[0], 1f))
    }

    val startTaperLen = totalLen * effTaperStart
    val endTaperLen = totalLen * effTaperEnd
    val minTaperStart = if (isHighlighter) 0.70f else 0.25f
    val minTaperEnd = if (isHighlighter) 0.65f else 0.20f

    for (i in 0 until n) {
        val s = cumLen[i]
        val rem = totalLen - s
        val startMult = if (startTaperLen > 0f && s < startTaperLen) {
            lerpFloat(minTaperStart, 1f, s / startTaperLen)
        } else {
            1f
        }
        val endMult = if (endTaperLen > 0f && rem < endTaperLen) {
            lerpFloat(minTaperEnd, 1f, rem / endTaperLen)
        } else {
            1f
        }
        val factor = (rawFactors[i] * minOf(startMult, endMult)).coerceAtLeast(0.15f)
        weighted.add(StrokePoint(sx[i], sy[i], factor))
    }

    // 4. Gently decimate nearly collinear interior points with matching width
    return decimateCollinear(weighted, aspect)
}

/**
 * Converts [points] into a closed polygon outline in pixel coordinates with rounded start/end caps,
 * ready for filled `Canvas.drawPath`. Single-point taps produce a circular polygon.
 */
fun buildStrokeOutline(
    points: List<StrokePoint>,
    baseRadiusPx: Float,
    mapWidthPx: Float,
    mapHeightPx: Float
): List<Offset> {
    if (points.isEmpty() || baseRadiusPx <= 0f || mapWidthPx <= 0f || mapHeightPx <= 0f) {
        return emptyList()
    }

    val pxPoints = ArrayList<Offset>(points.size)
    val radii = ArrayList<Float>(points.size)
    for (p in points) {
        val pos = Offset(p.x * mapWidthPx, p.y * mapHeightPx)
        val r = (baseRadiusPx * p.widthFactor).coerceAtLeast(0.5f)
        if (pxPoints.isEmpty()) {
            pxPoints.add(pos)
            radii.add(r)
        } else {
            val prev = pxPoints.last()
            val dist = hypot(pos.x - prev.x, pos.y - prev.y)
            if (dist >= 0.25f) {
                pxPoints.add(pos)
                radii.add(r)
            } else if (r > radii.last()) {
                radii[radii.lastIndex] = r
            }
        }
    }

    if (pxPoints.size == 1) {
        return buildCirclePolygon(pxPoints[0], radii[0], segments = 12)
    }

    val count = pxPoints.size
    val tangents = Array(count) { Offset.Zero }
    for (i in 0 until count) {
        val prev = pxPoints[(i - 1).coerceAtLeast(0)]
        val next = pxPoints[(i + 1).coerceAtMost(count - 1)]
        val dx = next.x - prev.x
        val dy = next.y - prev.y
        val len = hypot(dx, dy)
        tangents[i] = if (len > 1e-6f) {
            Offset(dx / len, dy / len)
        } else if (i > 0) {
            tangents[i - 1]
        } else {
            Offset(1f, 0f)
        }
    }

    val left = ArrayList<Offset>(count)
    val right = ArrayList<Offset>(count)
    for (i in 0 until count) {
        val t = tangents[i]
        val nx = -t.y
        val ny = t.x
        val r = radii[i]
        val p = pxPoints[i]
        left.add(Offset(p.x + nx * r, p.y + ny * r))
        right.add(Offset(p.x - nx * r, p.y - ny * r))
    }

    val capSteps = 6
    val outline = ArrayList<Offset>(count * 2 + capSteps * 2)
    outline.addAll(left)

    // Rounded end cap: from left[last] around +tangent to right[last]
    val endCenter = pxPoints[count - 1]
    val endRadius = radii[count - 1]
    val endStartAngle = atan2(left[count - 1].y - endCenter.y, left[count - 1].x - endCenter.x)
    for (step in 1 until capSteps) {
        val angle = endStartAngle - (PI.toFloat() * step / capSteps)
        outline.add(Offset(endCenter.x + cos(angle) * endRadius, endCenter.y + sin(angle) * endRadius))
    }

    for (i in count - 1 downTo 0) {
        outline.add(right[i])
    }

    // Rounded start cap: from right[0] around -tangent to left[0]
    val startCenter = pxPoints[0]
    val startRadius = radii[0]
    val startAngle = atan2(right[0].y - startCenter.y, right[0].x - startCenter.x)
    for (step in 1 until capSteps) {
        val angle = startAngle - (PI.toFloat() * step / capSteps)
        outline.add(Offset(startCenter.x + cos(angle) * startRadius, startCenter.y + sin(angle) * startRadius))
    }

    return outline
}

private fun buildCirclePolygon(center: Offset, radius: Float, segments: Int): List<Offset> {
    val result = ArrayList<Offset>(segments)
    val step = (2.0 * PI / segments).toFloat()
    for (i in 0 until segments) {
        val angle = i * step
        result.add(Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius))
    }
    return result
}

private fun decimateCollinear(points: List<StrokePoint>, aspect: Float): List<StrokePoint> {
    if (points.size <= 2) return points
    val kept = ArrayList<StrokePoint>(points.size)
    kept.add(points.first())
    for (i in 1 until points.lastIndex) {
        val prev = kept.last()
        val curr = points[i]
        val next = points[i + 1]
        val dist = pointToSegmentDistance(
            curr.x * aspect, curr.y,
            prev.x * aspect, prev.y,
            next.x * aspect, next.y
        )
        val widthDiff = abs(curr.widthFactor - prev.widthFactor)
        if (dist >= 0.0005f || widthDiff >= 0.04f) {
            kept.add(curr)
        }
    }
    kept.add(points.last())
    return kept
}

private fun pointToSegmentDistance(
    px: Float, py: Float,
    ax: Float, ay: Float,
    bx: Float, by: Float
): Float {
    val dx = bx - ax
    val dy = by - ay
    val lenSq = dx * dx + dy * dy
    if (lenSq <= 1e-12f) return hypot(px - ax, py - ay)
    val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
    return hypot(px - (ax + t * dx), py - (ay + t * dy))
}

private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)
