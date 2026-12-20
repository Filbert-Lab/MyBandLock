package app.mybandlock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Maps RSSI (dBm) to 1..4 visual signal bars. */
internal fun rssiBars(rssi: Int): Int = when {
    rssi >= -58 -> 4
    rssi >= -68 -> 3
    rssi >= -77 -> 2
    else -> 1
}

/** Crisp 4-bar RF signal strength meter. */
@Composable
internal fun SignalBars(
    rssi: Int,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier.size(width = 22.dp, height = 16.dp)
) {
    val filled = rssiBars(rssi)
    Canvas(modifier) {
        val count = 4
        val gap = size.width * 0.11f
        val barWidth = (size.width - gap * (count - 1)) / count
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        for (i in 0 until count) {
            val fraction = (i + 1) / count.toFloat()
            val h = size.height * (0.28f + 0.72f * fraction)
            val x = i * (barWidth + gap)
            val y = size.height - h
            drawRoundRect(
                color = if (i < filled) activeColor else inactiveColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = radius
            )
        }
    }
}

@Composable
internal fun LockGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = this.size.width
        val h = this.size.height
        // Shackle
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.31f, h * 0.14f),
            size = Size(w * 0.38f, h * 0.36f),
            style = stroke
        )
        drawLine(color, Offset(w * 0.31f, h * 0.32f), Offset(w * 0.31f, h * 0.45f), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(w * 0.69f, h * 0.32f), Offset(w * 0.69f, h * 0.45f), stroke.width, StrokeCap.Round)
        // Wide crisp lock body + keyhole dot
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.17f, h * 0.45f),
            size = Size(w * 0.66f, h * 0.42f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = stroke
        )
        drawCircle(color = color, radius = w * 0.055f, center = Offset(w * 0.50f, h * 0.66f))
    }
}

@Composable
internal fun WifiGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.095f, cap = StrokeCap.Round)
        val w = this.size.width
        val h = this.size.height
        drawArc(
            color = color,
            startAngle = 225f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(w * 0.08f, h * 0.20f),
            size = Size(w * 0.84f, h * 0.84f),
            style = stroke
        )
        drawArc(
            color = color,
            startAngle = 225f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(w * 0.24f, h * 0.38f),
            size = Size(w * 0.52f, h * 0.52f),
            style = stroke
        )
        drawCircle(color = color, radius = w * 0.075f, center = Offset(w * 0.5f, h * 0.78f))
    }
}

@Composable
internal fun CheckGlyph(color: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.52f)
            lineTo(w * 0.41f, h * 0.74f)
            lineTo(w * 0.82f, h * 0.28f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = this.size.minDimension * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
internal fun ChevronDownGlyph(color: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.38f)
            lineTo(w * 0.50f, h * 0.66f)
            lineTo(w * 0.78f, h * 0.38f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = this.size.minDimension * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
internal fun AlertGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.095f, cap = StrokeCap.Round)
        val w = this.size.width
        val h = this.size.height
        drawCircle(color = color, radius = w * 0.42f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
        drawLine(color, Offset(w * 0.5f, h * 0.30f), Offset(w * 0.5f, h * 0.55f), stroke.width, StrokeCap.Round)
        drawCircle(color = color, radius = w * 0.055f, center = Offset(w * 0.5f, h * 0.70f))
    }
}

@Composable
internal fun SettingsGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.095f, cap = StrokeCap.Round)
        val w = this.size.width
        val h = this.size.height
        // Three crisp slider tracks (universal precision settings glyph)
        val ys = listOf(h * 0.26f, h * 0.50f, h * 0.74f)
        val knobs = listOf(w * 0.36f, w * 0.66f, w * 0.44f)
        ys.forEachIndexed { idx, y ->
            drawLine(color, Offset(w * 0.14f, y), Offset(w * 0.86f, y), stroke.width, StrokeCap.Round)
            drawCircle(color = color, radius = w * 0.095f, center = Offset(knobs[idx], y))
        }
    }
}

@Composable
internal fun RefreshGlyph(color: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.105f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = this.size.width
        val h = this.size.height
        drawArc(
            color = color,
            startAngle = -50f,
            sweepAngle = 285f,
            useCenter = false,
            topLeft = Offset(w * 0.16f, h * 0.16f),
            size = Size(w * 0.68f, h * 0.68f),
            style = stroke
        )
        val arrow = Path().apply {
            moveTo(w * 0.65f, h * 0.15f)
            lineTo(w * 0.82f, h * 0.26f)
            lineTo(w * 0.69f, h * 0.40f)
        }
        drawPath(arrow, color = color, style = stroke)
    }
}
