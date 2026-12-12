// SPDX-License-Identifier: AGPL-3.0-or-later

package app.concat.editor.ui.editor

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.concat.editor.api.Clip
import app.concat.editor.ui.components.ToolPanel
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

private const val MIN_S = 1.0 / 16
private const val MAX_S = 25.0
private const val PAD_L = 24f
private const val LABEL_W = 120f

private val GRID = listOf(0.1, 0.25, 0.5, 1.0, 2.0, 5.0, 10.0, 25.0)
private val GRID_LABELS = listOf("0.1x", "0.25x", "0.5x", "1x", "2x", "5x", "10x", "25x")

private val PRESETS: List<Pair<String, List<Pair<Double, Double>>>> = listOf(
    "Ramp up" to listOf(0.0 to 1.0, 1.0 to 10.0),
    "Ramp down" to listOf(0.0 to 10.0, 1.0 to 1.0),
    "Pulse" to listOf(0.0 to 1.0, 0.5 to 10.0, 1.0 to 1.0),
    "Slow dip" to listOf(0.0 to 1.0, 0.5 to 0.2, 1.0 to 1.0),
    "Hit" to listOf(0.0 to 5.0, 0.4 to 5.0, 0.5 to 0.25, 0.6 to 5.0, 1.0 to 5.0),
    "Wave" to listOf(0.0 to 1.0, 0.25 to 5.0, 0.5 to 1.0, 0.75 to 5.0, 1.0 to 1.0),
)

private object SpeedCurveClipboard {
    var points: List<Pair<Double, Double>>? = null
}

private fun lg2(v: Double): Double = ln(v) / ln(2.0)
private val LOG_LO = lg2(MIN_S)
private val LOG_HI = lg2(MAX_S)

private fun speedToY(speed: Double, h: Float): Float =
    ((LOG_HI - lg2(speed.coerceIn(MIN_S, MAX_S))) / (LOG_HI - LOG_LO)).toFloat() * h

private fun yToSpeed(y: Float, h: Float): Double {
    val t = 1f - (y / h).coerceIn(0f, 1f)
    return 2.0.pow(LOG_LO + t.toDouble() * (LOG_HI - LOG_LO))
}

private fun fmt(s: Double): String = if (s < 1.0) "%.2fx".format(s) else "%.1fx".format(s)

@Composable
private fun MiniChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF2C2C2E))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

/** Speed curve graph: height is speed (1/16x to 25x, log scale), across is the clip. */
@Composable
fun SpeedCurveEditor(
    clip: Clip,
    onApply: (List<Pair<Double, Double>>) -> Unit,
    playhead: Double? = null,
    onScrub: (Double) -> Unit = {},
    onClose: () -> Unit,
) {
    val ph by rememberUpdatedState(playhead)
    val scrub by rememberUpdatedState(onScrub)
    var scrubbing by remember { mutableStateOf(false) }
    val points = remember(clip.id, clip.speedCurve) {
        mutableStateListOf<Pair<Double, Double>>().also { l ->
            if (clip.speedCurve.size >= 2) l.addAll(clip.speedCurve)
            else {
                l.add(Pair(0.0, clip.speed))
                l.add(Pair(1.0, clip.speed))
            }
        }
    }
    var dragIdx by remember { mutableStateOf(-1) }
    fun setAll(list: List<Pair<Double, Double>>) {
        points.clear()
        points.addAll(list.sortedBy { it.first })
    }

    ToolPanel("Speed curve", onClose = onClose, onConfirm = {
        onApply(points.toList())
        onClose()
    }) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(Color(0xFF1C1C1E))
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val pw = w - PAD_L - LABEL_W
                        if (tap.x <= PAD_L + pw + 20f) {
                            val hit = points.indexOfFirst { p ->
                                hypot(PAD_L + p.first.toFloat() * pw - tap.x, speedToY(p.second, h) - tap.y) < 44f
                            }
                            if (hit >= 0) {
                                if (hit != 0 && hit != points.lastIndex && points.size > 2) points.removeAt(hit)
                            } else {
                                val at = ((tap.x - PAD_L) / pw).toDouble().coerceIn(0.02, 0.98)
                                points.add(Pair(at, yToSpeed(tap.y, h)))
                                points.sortBy { it.first }
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val pw = w - PAD_L - LABEL_W
                            dragIdx = points.indexOfFirst { p ->
                                hypot(PAD_L + p.first.toFloat() * pw - start.x, speedToY(p.second, h) - start.y) < 64f
                            }
                            val phx = ph?.let { PAD_L + it.toFloat().coerceIn(0f, 1f) * pw }
                            scrubbing = dragIdx < 0 && phx != null && kotlin.math.abs(start.x - phx) < 70f
                        },
                        onDragEnd = { dragIdx = -1; scrubbing = false },
                        onDragCancel = { dragIdx = -1; scrubbing = false },
                        onDrag = { change, _ ->
                            if (scrubbing) {
                                change.consume()
                                val pw2 = size.width.toFloat() - PAD_L - LABEL_W
                                scrub(((change.position.x - PAD_L) / pw2).toDouble().coerceIn(0.0, 1.0))
                            }
                            val i = dragIdx
                            if (i >= 0 && i < points.size) {
                                change.consume()
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val pw = w - PAD_L - LABEL_W
                                val x = if (i == 0 || i == points.lastIndex) {
                                    points[i].first
                                } else {
                                    ((change.position.x - PAD_L) / pw).toDouble()
                                        .coerceIn(points[i - 1].first + 0.01, points[i + 1].first - 0.01)
                                }
                                points[i] = Pair(x, yToSpeed(change.position.y, h))
                            }
                        },
                    )
                },
        ) {
            val w = size.width
            val h = size.height
            val pw = w - PAD_L - LABEL_W
            val labelPaint = Paint().apply {
                isAntiAlias = true
                textSize = 28f
                color = android.graphics.Color.argb(210, 200, 200, 200)
            }
            for (q in 1..3) {
                val x = PAD_L + pw * q / 4f
                drawLine(Color(0x22FFFFFF), Offset(x, 0f), Offset(x, h), 1.5f)
            }
            GRID.forEachIndexed { i, v ->
                val y = speedToY(v, h)
                drawLine(
                    if (v == 1.0) Color(0x99FFFFFF) else Color(0x33FFFFFF),
                    Offset(PAD_L, y), Offset(PAD_L + pw, y),
                    if (v == 1.0) 3f else 1.5f,
                )
                drawContext.canvas.nativeCanvas.drawText(GRID_LABELS[i], PAD_L + pw + 12f, y + 11f, labelPaint)
            }
            if (playhead != null) {
                val x = PAD_L + playhead.toFloat().coerceIn(0f, 1f) * pw
                drawLine(Color.White, Offset(x, 0f), Offset(x, h), 4f)
                drawCircle(Color.White, 14f, Offset(x, 14f))
            }
            val path = Path()
            var first = true
            for (i in 0 until points.size - 1) {
                val a = points[i]
                val b = points[i + 1]
                for (k in 0..24) {
                    val t = k / 24.0
                    val u = t * t * (3.0 - 2.0 * t)
                    val s = a.second + (b.second - a.second) * u
                    val x = PAD_L + (a.first + (b.first - a.first) * t).toFloat() * pw
                    val y = speedToY(s, h)
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                }
            }
            drawPath(path, Color(0xFFCCF740), style = Stroke(width = 6f))
            points.forEachIndexed { i, p ->
                val cx = PAD_L + p.first.toFloat() * pw
                val cy = speedToY(p.second, h)
                drawCircle(
                    if (i == dragIdx) Color(0xFFCCF740) else Color.White,
                    if (i == dragIdx) 20f else 14f,
                    Offset(cx, cy),
                )
            }
            if (dragIdx >= 0 && dragIdx < points.size) {
                val p = points[dragIdx]
                val cx = PAD_L + p.first.toFloat() * pw
                val cy = speedToY(p.second, h)
                val text = fmt(p.second) + "  |  " + (p.first * 100).toInt() + "%"
                val tp = Paint().apply {
                    isAntiAlias = true
                    textSize = 38f
                    color = android.graphics.Color.WHITE
                }
                val bw = tp.measureText(text) + 40f
                val bh = 64f
                val above = cy > 200f
                val bx = if (above) {
                    (cx - bw / 2f).coerceIn(0f, w - bw)
                } else {
                    (if (cx > w / 2f) cx - bw - 90f else cx + 90f).coerceIn(0f, w - bw)
                }
                val by = if (above) cy - 150f else 8f
                drawRoundRect(
                    Color(0xE6000000),
                    topLeft = Offset(bx, by),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(20f, 20f),
                )
                drawContext.canvas.nativeCanvas.drawText(text, bx + 20f, by + 44f, tp)
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PRESETS.forEach { (name, pts) -> MiniChip(name) { setAll(pts) } }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MiniChip("Copy") { SpeedCurveClipboard.points = points.toList() }
            MiniChip("Paste") { SpeedCurveClipboard.points?.let { setAll(it) } }
            MiniChip("Invert") {
                setAll(points.map { Pair(it.first, (1.0 / it.second).coerceIn(MIN_S, MAX_S)) })
            }
            MiniChip("Flip") { setAll(points.map { Pair(1.0 - it.first, it.second) }) }
            MiniChip("Reset") { setAll(listOf(Pair(0.0, 1.0), Pair(1.0, 1.0))) }
        }
    }
}
