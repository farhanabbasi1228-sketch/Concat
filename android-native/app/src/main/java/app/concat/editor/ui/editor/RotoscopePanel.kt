// SPDX-License-Identifier: AGPL-3.0-or-later
package app.concat.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.concat.editor.ui.components.ToolPanel
import org.json.JSONArray
import org.json.JSONObject

/** One SlimSAM smart-brush stroke: interior points of the polygon (prompts). */
internal fun buildSmartStroke(pts: List<Pair<Float, Float>>): JSONArray {
    val arr = JSONArray()
    if (pts.size < 3) return arr
    val minX = pts.minOf { it.first }; val maxX = pts.maxOf { it.first }
    val minY = pts.minOf { it.second }; val maxY = pts.maxOf { it.second }
    val inside = ArrayList<Pair<Float, Float>>()
    val n = 5
    for (iy in 0 until n) for (ix in 0 until n) {
        val x = minX + (ix + 0.5f) / n * (maxX - minX)
        val y = minY + (iy + 0.5f) / n * (maxY - minY)
        var c = false
        var j = pts.size - 1
        for (i in pts.indices) {
            val xi = pts[i].first; val yi = pts[i].second
            val xj = pts[j].first; val yj = pts[j].second
            if (((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / (yj - yi) + xi)) c = !c
            j = i
        }
        if (c) inside.add(x to y)
    }
    val cx = pts.map { it.first }.average().toFloat()
    val cy = pts.map { it.second }.average().toFloat()
    if (inside.isEmpty()) inside.add(cx to cy)
    // Prefer the grid points nearest the centroid — those are surely on the subject,
    // not on the background corners of a rough polygon.
    val sorted = inside.sortedBy { p -> (p.first - cx) * (p.first - cx) + (p.second - cy) * (p.second - cy) }
    val chosen = sorted.take(16)
    val pj = JSONArray()
    chosen.forEach { (x, y) -> pj.put(JSONArray().put(x.toDouble()).put(y.toDouble())) }
    arr.put(JSONObject().put("tool", "smartBrush").put("size", 0.01).put("at", 0).put("points", pj))
    return arr
}

internal fun buildStrokes(pts: List<Pair<Float, Float>>, at: Long? = null): JSONArray {
    val arr = JSONArray()
    if (pts.size < 3) return arr
    arr.put(
        JSONObject()
            .put("tool", "brush").apply { if (at != null) put("at", at) }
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
            val x0 = xs[i]; val x1 = xs[i + 1]
            if (x1 - x0 > 0.002f) {
                val steps = ((x1 - x0) / 0.008f).toInt().coerceAtLeast(1)
                val scanPts = JSONArray()
                for (s in 0..steps) {
                    val xx = x0 + (x1 - x0) * s / steps
                    scanPts.put(JSONArray().put(xx.toDouble()).put(y.toDouble()))
                }
                arr.put(
                    JSONObject()
                        .put("tool", "brush").apply { if (at != null) put("at", at) }
                        .put("size", 0.05)
                        .put("points", scanPts)
                )
            }
            i += 2
        }
    }
    return arr
}

@Composable
fun RotoscopePanel(
    model: EditorViewModel,
    onApply: (JSONArray) -> Unit,
    onTrack: () -> Unit,
    onClose: () -> Unit,
) {
    var sensitivity by remember { mutableStateOf(0.5f) }
    val points = model.rotoscopePoints
    val selected = model.rotoscopeSelected

    ToolPanel(
        title = "Rotoscope",
        onClose = onClose,
        onConfirm = {
            onApply(buildSmartStroke(model.rotoscopePoints))
            onClose()
        },
        scroll = false,
    ) {
        // Sensitivity
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Sensitivity", color = Color.White, fontSize = 13.sp)
            Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Slider(value = sensitivity, onValueChange = { sensitivity = it }, valueRange = 0.1f..1.0f)
            }
            Text("%.1f×".format(sensitivity), color = Color.White, fontSize = 12.sp)
        }

        // Buttons — placed above the trackpad so they can never be clipped
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (model.rotoscopeTracking) {
                Text("Tracking…", color = Color(0xFFFFC740), fontSize = 13.sp)
            } else {
                RotChip("Track") { onTrack() }
            }
            RotChip("Undo") { model.undoRotoscopePoint() }
            RotChip("- Point") {
                val pts = model.rotoscopePoints
                val sel = model.rotoscopeSelected
                if (sel in pts.indices) {
                    model.setRotoscope(pts.toMutableList().also { it.removeAt(sel) }, -1)
                } else if (pts.isNotEmpty()) {
                    model.setRotoscope(pts.dropLast(1), -1)
                }
            }
            RotChip("Reset") {
                model.setRotoscope(emptyList(), -1)
                model.moveRotoscopeCursor(0.5f to 0.5f)
            }
        }

        // Trackpad (grid only — no crosshair here) + point chips
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .weight(1f)
                    .height(140.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF161616))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            if (w > 0f && h > 0f) {
                                val sel = model.rotoscopeSelected
                                if (sel in model.rotoscopePoints.indices) {
                                    val p = model.rotoscopePoints[sel]
                                    val nx = (p.first + dragAmount.x * sensitivity / w).coerceIn(0f, 1f)
                                    val ny = (p.second + dragAmount.y * sensitivity / h).coerceIn(0f, 1f)
                                    val list = model.rotoscopePoints.toMutableList()
                                    list[sel] = nx to ny
                                    model.setRotoscope(list, sel)
                                } else {
                                    val c = model.rotoscopeCursor
                                    val nx = (c.first + dragAmount.x * sensitivity / w).coerceIn(0f, 1f)
                                    val ny = (c.second + dragAmount.y * sensitivity / h).coerceIn(0f, 1f)
                                    model.moveRotoscopeCursor(nx to ny)
                                }
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures {
                            if (model.rotoscopeSelected in model.rotoscopePoints.indices) {
                                model.setRotoscope(model.rotoscopePoints, -1)
                            } else {
                                model.placeRotoscopePoint()
                            }
                        }
                    },
            ) {
                Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                    val w = size.width
                    val h = size.height
                    for (i in 1..3) {
                        drawLine(Color(0xFF2A2A2A), Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), 1f)
                        drawLine(Color(0xFF2A2A2A), Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1f)
                    }
                }
            }
            Column(
                Modifier.width(58.dp).height(140.dp).padding(start = 6.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                points.forEachIndexed { i, _ ->
                    RotChip(if (i == selected) "● ${i + 1}" else "${i + 1}") {
                        model.setRotoscope(model.rotoscopePoints, if (i == selected) -1 else i)
                    }
                }
            }
        }
    }
}

@Composable
private fun RotChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF2C2C2E))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}
