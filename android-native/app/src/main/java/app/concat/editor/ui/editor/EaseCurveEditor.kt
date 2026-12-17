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
    Box(
        Modifier
            .fillMaxWidth()
            .height(160.dp)
            .background(Color(0xFF1C1C1E))
            .pointerInput(Unit) {
                var dragMode = 0 // 0 none, 1 control point, 2 playhead scrub
                var dragIdx = -1

                detectTapGestures { pos ->
                    val w = size.width.toFloat()
                    if (w > 0f) onScrub((pos.x / w).toDouble().coerceIn(0.0, 1.0))
                }
            }
            .pointerInput(Unit) {
                var dragMode = 0
                var dragIdx = -1
                detectDragGestures(
                    onDragStart = { start ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        // Check playhead line first (within 28px)
                        if (playhead != null) {
                            val px = playhead.toFloat() * w
                            if (kotlin.math.abs(px - start.x) < 28f) {
                                dragMode = 2
                                return@detectDragGestures
                            }
                        }
                        // Otherwise: nearest control point
                        var best = -1
                        var bestD = Float.MAX_VALUE
                        points.forEachIndexed { i, p ->
                            val cx = p.first.toFloat() * w
                            val cy = (1.0 - p.second).toFloat() * h
                            val d = hypot(cx - start.x, cy - start.y)
                            if (d < bestD) { bestD = d; best = i }
                        }
                        dragMode = if (bestD < 48f) 1 else 0
                        dragIdx = best
                    },
                    onDragEnd = { dragMode = 0; dragIdx = -1 },
                    onDragCancel = { dragMode = 0; dragIdx = -1 },
                    onDrag = { change, _ ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        when (dragMode) {
                            2 -> {
                                change.consume()
                                onScrub((change.position.x / w).toDouble().coerceIn(0.0, 1.0))
                            }
                            1 -> {
                                if (dragIdx in points.indices) {
                                    change.consume()
                                    val nx = (change.position.x / w).toDouble().coerceIn(0.0, 1.0)
                                    val ny = (1.0 - change.position.y / h).toDouble().coerceIn(0.0, 1.0)
                                    onChange(dragIdx, nx to ny)
                                }
                            }
                        }
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxWidth().height(160.dp)) {
            val w = size.width
            val h = size.height
            // grid
            for (i in 1..3) {
                drawLine(grid, Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), 1f)
                drawLine(grid, Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1f)
            }
            // diagonal reference (linear)
            drawLine(Color(0x33FFFFFF), Offset(0f, h), Offset(w, 0f), 1.5f)

            // control point lines
            val p0 = points[0]
            val p1 = points[1]
            val c1x = p0.first.toFloat() * w
            val c1y = (1.0 - p0.second).toFloat() * h
            val c2x = p1.first.toFloat() * w
            val c2y = (1.0 - p1.second).toFloat() * h
            drawLine(Color(0x66FFFFFF), Offset(0f, h), Offset(c1x, c1y), 1.5f)
            drawLine(Color(0x66FFFFFF), Offset(w, 0f), Offset(c2x, c2y), 1.5f)

            // bezier curve
            val path = Path()
            path.moveTo(0f, h)
            path.cubicTo(c1x, c1y, c2x, c2y, w, 0f)
            drawPath(path, line, style = Stroke(width = 3f))

            // control points
            drawCircle(Color.White, 10f, Offset(c1x, c1y))
            drawCircle(line, 6f, Offset(c1x, c1y))
            drawCircle(Color.White, 10f, Offset(c2x, c2y))
            drawCircle(line, 6f, Offset(c2x, c2y))

            // playhead vertical line
            if (playhead != null) {
                val px = playhead.toFloat().coerceIn(0f, 1f) * w
                drawLine(Color.White, Offset(px, 0f), Offset(px, h), 4f)
                drawCircle(Color.White, 12f, Offset(px, h * 0.5f))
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
