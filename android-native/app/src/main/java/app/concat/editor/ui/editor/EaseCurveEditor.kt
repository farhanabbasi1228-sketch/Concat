// SPDX-License-Identifier: AGPL-3.0-or-later
package app.concat.editor.ui.editor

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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.concat.editor.ui.components.ToolPanel
import kotlin.math.hypot

private val EASE_PRESETS: List<Pair<String, List<Pair<Double, Double>>>> = listOf(
    "Linear" to listOf(0.0 to 0.0, 1.0 to 1.0),
    "Ease in" to listOf(0.42 to 0.0, 1.0 to 1.0),
    "Ease out" to listOf(0.0 to 0.0, 0.58 to 1.0),
    "Ease in-out" to listOf(0.42 to 0.0, 0.58 to 1.0),
)

private object EaseClipboard {
    var curve: List<Pair<Double, Double>>? = null
}

@Composable
private fun EaseChip(label: String, onClick: () -> Unit) {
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

@Composable
private fun EaseCurveGraph(
    points: List<Pair<Double, Double>>,
    playhead: Double?,
    onScrub: (Double) -> Unit,
    onChange: (Int, Pair<Double, Double>) -> Unit,
) {
    val grid = Color(0xFF2A2A2A)
    val line = Color(0xFFFFC740)
    val PAD = 28f
    Box(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .background(Color(0xFF1C1C1E))
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val w = size.width.toFloat()
                    val w2 = (w - 2 * PAD).coerceAtLeast(1f)
                    if (w2 > 0f) onScrub(((pos.x - PAD) / w2).toDouble().coerceIn(0.0, 1.0))
                }
            }
            .pointerInput(Unit) {
                var dragMode = 0
                var dragIdx = -1
                detectDragGestures(
                    onDragStart = { start ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val w2 = (w - 2 * PAD).coerceAtLeast(1f)
                        val h2 = (h - 2 * PAD).coerceAtLeast(1f)
                        if (playhead != null) {
                            val px = PAD + playhead.toFloat() * w2
                            if (kotlin.math.abs(px - start.x) < 28f) { dragMode = 2; return@detectDragGestures }
                        }
                        var best = -1
                        var bestD = Float.MAX_VALUE
                        points.forEachIndexed { i, p ->
                            val cx = PAD + p.first.toFloat() * w2
                            val cy = PAD + (1.0 - p.second).toFloat() * h2
                            val d = hypot(cx - start.x, cy - start.y)
                            if (d < bestD) { bestD = d; best = i }
                        }
                        dragMode = if (bestD < 60f) 1 else 0
                        dragIdx = best
                    },
                    onDragEnd = { dragMode = 0; dragIdx = -1 },
                    onDragCancel = { dragMode = 0; dragIdx = -1 },
                    onDrag = { change, _ ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val w2 = (w - 2 * PAD).coerceAtLeast(1f)
                        val h2 = (h - 2 * PAD).coerceAtLeast(1f)
                        when (dragMode) {
                            2 -> {
                                change.consume()
                                onScrub(((change.position.x - PAD) / w2).toDouble().coerceIn(0.0, 1.0))
                            }
                            1 -> {
                                if (dragIdx in points.indices) {
                                    change.consume()
                                    val nx = ((change.position.x - PAD) / w2).toDouble().coerceIn(0.0, 1.0)
                                    val ny = (1.0 - (change.position.y - PAD) / h2).toDouble().coerceIn(0.0, 1.0)
                                    onChange(dragIdx, nx to ny)
                                }
                            }
                        }
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxWidth().height(190.dp)) {
            val w = size.width
            val h = size.height
            val w2 = (w - 2 * PAD).coerceAtLeast(1f)
            val h2 = (h - 2 * PAD).coerceAtLeast(1f)

            for (i in 1..3) {
                drawLine(grid, Offset(PAD + w2 * i / 4f, PAD), Offset(PAD + w2 * i / 4f, PAD + h2), 1f)
                drawLine(grid, Offset(PAD, PAD + h2 * i / 4f), Offset(PAD + w2, PAD + h2 * i / 4f), 1f)
            }
            drawRect(Color(0xFF2A2A2A), Offset(PAD, PAD), androidx.compose.ui.geometry.Size(w2, h2), style = Stroke(2f))
            drawLine(Color(0x33FFFFFF), Offset(PAD, PAD + h2), Offset(PAD + w2, PAD), 1.5f)

            val p0 = points[0]
            val p1 = points[1]
            val c1x = PAD + p0.first.toFloat() * w2
            val c1y = PAD + (1.0 - p0.second).toFloat() * h2
            val c2x = PAD + p1.first.toFloat() * w2
            val c2y = PAD + (1.0 - p1.second).toFloat() * h2

            drawLine(Color(0x66FFFFFF), Offset(PAD, PAD + h2), Offset(c1x, c1y), 1.5f)
            drawLine(Color(0x66FFFFFF), Offset(PAD + w2, PAD), Offset(c2x, c2y), 1.5f)

            val path = Path()
            path.moveTo(PAD, PAD + h2)
            path.cubicTo(c1x, c1y, c2x, c2y, PAD + w2, PAD)
            drawPath(path, line, style = Stroke(width = 3f))

            drawCircle(Color.White, 12f, Offset(c1x, c1y))
            drawCircle(line, 7f, Offset(c1x, c1y))
            drawCircle(Color.White, 12f, Offset(c2x, c2y))
            drawCircle(line, 7f, Offset(c2x, c2y))

            if (playhead != null) {
                val px = PAD + playhead.toFloat().coerceIn(0f, 1f) * w2
                drawLine(Color.White, Offset(px, PAD), Offset(px, PAD + h2), 4f)
                drawCircle(Color.White, 12f, Offset(px, PAD + h2 * 0.5f))
            }
        }
    }
}

@Composable
fun EaseCurveEditor(
    initial: List<Double>? = null,
    playhead: Double? = null,
    onScrub: (Double) -> Unit = {},
    onApply: (List<Double>) -> Unit,
    onClose: () -> Unit,
) {
    val points = remember {
        mutableStateListOf<Pair<Double, Double>>().also { list ->
            if (initial != null && initial.size == 4) {
                list.add(initial[0] to initial[1])
                list.add(initial[2] to initial[3])
            } else {
                list.add(0.42 to 0.0)
                list.add(0.58 to 1.0)
            }
        }
    }

    ToolPanel(
        "Ease",
        onClose = onClose,
        onConfirm = {
            onApply(listOf(points[0].first, points[0].second, points[1].first, points[1].second))
            onClose()
        },
    ) {
        EaseCurveGraph(points, playhead, onScrub) { idx, p -> points[idx] = p }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EASE_PRESETS.forEach { (name, pts) ->
                EaseChip(name) {
                    points[0] = pts[0]
                    points[1] = pts[1]
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EaseChip("Copy") { EaseClipboard.curve = points.toList() }
            EaseChip("Paste") { EaseClipboard.curve?.let { c -> points[0] = c[0]; points[1] = c[1] } }
            EaseChip("Flip") {
                val p0 = points[0]; val p1 = points[1]
                points[0] = (1.0 - p0.first) to p0.second
                points[1] = (1.0 - p1.first) to p1.second
            }
            EaseChip("Invert") {
                val p0 = points[0]; val p1 = points[1]
                points[0] = p0.first to (1.0 - p0.second)
                points[1] = p1.first to (1.0 - p1.second)
            }
            EaseChip("Reset") {
                points[0] = 0.42 to 0.0
                points[1] = 0.58 to 1.0
            }
        }

    }
}
