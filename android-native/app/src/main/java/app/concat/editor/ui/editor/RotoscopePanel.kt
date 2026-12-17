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
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.concat.editor.ui.components.ToolPanel
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot

/** Builds the stroke list from the polygon: outline + horizontal scanline fill. */
private fun buildStrokes(pts: List<Pair<Float, Float>>): JSONArray {
    val arr = JSONArray()
    if (pts.size < 3) return arr

    arr.put(
        JSONObject()
            .put("tool", "brush")
            .put("size", 0.008)
            .put("points", JSONArray().apply {
                pts.forEach { (x, y) -> put(JSONArray().put(x.toDouble()).put(y.toDouble())) }
                put(JSONArray().put(pts[0].first.toDouble()).put(pts[0].second.toDouble()))
            })
    )

    val ys = pts.map { it.second }
    val minY = ys.minOrNull() ?: return arr
    val maxY = ys.maxOrNull() ?: return arr
    val rows = 24
    val rowH = (maxY - minY) / rows
    if (rowH <= 0f) return arr
    for (r in 0 until rows) {
        val y = minY + (r + 0.5f) * rowH
        val xs = ArrayList<Float>()
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            if ((a.second <= y && b.second > y) || (b.second <= y && a.second > y)) {
                val t = (y - a.second) / (b.second - a.second)
                xs.add(a.first + t * (b.first - a.first))
            }
        }
        xs.sort()
        var i = 0
        while (i + 1 < xs.size) {
            val x0 = xs[i]
            val x1 = xs[i + 1]
            if (x1 - x0 > 0.002f) {
                arr.put(
                    JSONObject()
                        .put("tool", "brush")
                        .put("size", rowH.toDouble())
                        .put("points", JSONArray()
                            .put(JSONArray().put(x0.toDouble()).put(y.toDouble()))
                            .put(JSONArray().put(x1.toDouble()).put(y.toDouble())))
                )
            }
            i += 2
        }
    }
    return arr
}

@Composable
fun RotoscopePanel(
    onApply: (JSONArray) -> Unit,
    onClose: () -> Unit,
) {
    val points = remember { mutableStateListOf<Pair<Float, Float>>() }
    var selected by remember { mutableStateOf(-1) }
    var sensitivity by remember { mutableStateOf(0.5f) }

    ToolPanel(
        title = "Rotoscope",
        onClose = onClose,
        onConfirm = {
            onApply(buildStrokes(points.toList()))
            onClose()
        },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Sensitivity", color = Color.White, fontSize = 13.sp)
            Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Slider(
                    value = sensitivity,
                    onValueChange = { sensitivity = it },
                    valueRange = 0.1f..1.0f,
                )
            }
            Text("%.1f×".format(sensitivity), color = Color.White, fontSize = 12.sp)
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF161616))
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val nx = (pos.x / w).coerceIn(0f, 1f)
                        val ny = (pos.y / h).coerceIn(0f, 1f)
                        var best = -1
                        var bestD = Float.MAX_VALUE
                        points.forEachIndexed { i, p ->
                            val d = hypot((p.first - nx) * w, (p.second - ny) * h)
                            if (d < bestD) { bestD = d; best = i }
                        }
                        if (best >= 0 && bestD < 40f) {
                            selected = best
                        } else {
                            points.add(nx to ny)
                            selected = points.size - 1
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            var best = -1
                            var bestD = Float.MAX_VALUE
                            points.forEachIndexed { i, p ->
                                val d = hypot(p.first * w - start.x, p.second * h - start.y)
                                if (d < bestD) { bestD = d; best = i }
                            }
                            if (best >= 0 && bestD < 60f) selected = best
                        },
                        onDrag = { change, dragAmount ->
                            if (selected in points.indices) {
                                change.consume()
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val dx = dragAmount.x * sensitivity / w
                                val dy = dragAmount.y * sensitivity / h
                                val p = points[selected]
                                points[selected] = ((p.first + dx).coerceIn(0f, 1f)) to ((p.second + dy).coerceIn(0f, 1f))
                            }
                        },
                    )
                },
        ) {
            Canvas(Modifier.fillMaxWidth().height(220.dp)) {
                val w = size.width
                val h = size.height
                drawRect(Color(0xFF2A2A2A), size = Size(w, h), style = Stroke(2f))
                if (points.size >= 2) {
                    val path = Path()
                    path.moveTo(points[0].first * w, points[0].second * h)
                    for (i in 1 until points.size) {
                        path.lineTo(points[i].first * w, points[i].second * h)
                    }
                    drawPath(path, Color(0xFFFFC740), style = Stroke(3f))
                    if (points.size >= 3) {
                        drawLine(
                            Color(0x66FFC740),
                            Offset(points.last().first * w, points.last().second * h),
                            Offset(points.first().first * w, points.first().second * h),
                            2f,
                        )
                    }
                }
                points.forEachIndexed { i, p ->
                    val c = Offset(p.first * w, p.second * h)
                    drawCircle(if (i == selected) Color(0xFFFFC740) else Color.White, 10f, c)
                    drawCircle(Color.Black, 4f, c)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RotButton("+ Point") {
                if (points.isEmpty()) points.add(0.5f to 0.5f)
                else {
                    val last = points.last()
                    points.add(((last.first + 0.03f) % 1f) to last.second)
                }
                selected = points.size - 1
            }
            RotButton("- Point") {
                if (selected in points.indices) {
                    points.removeAt(selected)
                    selected = points.size - 1
                }
            }
            RotButton("Reset") {
                points.clear(); selected = -1
            }
        }

        if (points.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                points.forEachIndexed { i, _ ->
                    RotButton(if (i == selected) "● ${i + 1}" else "${i + 1}") { selected = i }
                }
            }
        }
    }
}

@Composable
private fun RotButton(label: String, onClick: () -> Unit) {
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
