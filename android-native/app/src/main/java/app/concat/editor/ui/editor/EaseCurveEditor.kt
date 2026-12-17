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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.concat.editor.ui.components.ToolPanel
import kotlin.math.abs
import kotlin.math.hypot

// Two control points (x1,y1) and (x2,y2), each in 0..1 (CSS cubic-bezier style).
private val EASE_PRESETS: List<Pair<String, List<Pair<Double, Double>>>> = listOf(
    "Linear" to listOf(0.0 to 0.0, 1.0 to 1.0),
    "Ease in" to listOf(0.42 to 0.0, 1.0 to 1.0),
    "Ease out" to listOf(0.0 to 0.0, 0.58 to 1.0),
    "Ease in-out" to listOf(0.42 to 0.0, 0.58 to 1.0),
)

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
                var dragIdx = -1
                detectDragGestures(
                    onDragStart = { start ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        var best = -1
                        var bestD = Float.MAX_VALUE
                        points.forEachIndexed { i, p ->
                            val cx = p.first.toFloat() * w
                            val cy = (1.0 - p.second).toFloat() * h
                            val d = hypot(cx - start.x, cy - start.y)
                            if (d < bestD) { bestD = d; best = i }
                        }
                        dragIdx = if (bestD < 48f) best else -1
                    },
                    onDragEnd = { dragIdx = -1 },
                    onDragCancel = { dragIdx = -1 },
                    onDrag = { change, _ ->
                        if (dragIdx in points.indices) {
                            change.consume()
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val nx = (change.position.x / w).toDouble().coerceIn(0.0, 1.0)
                            val ny = (1.0 - change.position.y / h).toDouble().coerceIn(0.0, 1.0)
                            onChange(dragIdx, nx to ny)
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

            // handle lines from (0,0)/(1,1) corners to control points
            val p0 = points[0]
            val p1 = points[1]
            drawLine(
                Color(0x66FFFFFF),
                Offset(0f, h),
                Offset(p0.first.toFloat() * w, (1.0 - p0.second).toFloat() * h),
                1.5f,
            )
            drawLine(
                Color(0x66FFFFFF),
                Offset(w, 0f),
                Offset(p1.first.toFloat() * w, (1.0 - p1.second).toFloat() * h),
                1.5f,
            )

            // bezier curve (cubic from (0,1) to (1,0) in this coordinate system)
            val path = Path()
            val c1x = p0.first.toFloat() * w
            val c1y = (1.0 - p0.second).toFloat() * h
            val c2x = p1.first.toFloat() * w
            val c2y = (1.0 - p1.second).toFloat() * h
            path.moveTo(0f, h)
            path.cubicTo(c1x, c1y, c2x, c2y, w, 0f)
            drawPath(path, line, style = Stroke(width = 3f))

            // control point handles
            drawCircle(Color.White, 10f, Offset(c1x, c1y))
            drawCircle(line, 6f, Offset(c1x, c1y))
            drawCircle(Color.White, 10f, Offset(c2x, c2y))
            drawCircle(line, 6f, Offset(c2x, c2y))
        }
    }
}

/**
 * Bottom-panel ease editor: cubic-bezier graph (two draggable control points)
 * with preset chips. Applies [x1, y1, x2, y2] on confirm.
 */
@Composable
fun EaseCurveEditor(
    initial: List<Double>? = null,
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
        EaseCurveGraph(points) { idx, p -> points[idx] = p }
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
            EaseChip("Reset") {
                points[0] = 0.42 to 0.0
                points[1] = 0.58 to 1.0
            }
        }
    }
}
