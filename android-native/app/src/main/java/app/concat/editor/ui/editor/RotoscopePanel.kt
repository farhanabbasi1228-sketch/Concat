// SPDX-License-Identifier: AGPL-3.0-or-later
package app.concat.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.LaunchedEffect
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

/** Builds strokes from a polygon: outline + horizontal scanline fill. */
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
                        .put("size", (rowH * 2.0).toDouble())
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
    model: EditorViewModel,
    onApply: (JSONArray) -> Unit,
    onClose: () -> Unit,
) {
    var sensitivity by remember { mutableStateOf(0.5f) }

    // First cursor point appears in the middle of the preview as soon as the panel opens.
    LaunchedEffect(Unit) {
        if (model.rotoscopePoints.isEmpty()) {
            model.setRotoscope(listOf(0.5f to 0.5f), 0)
        }
    }

    val points = model.rotoscopePoints
    val selected = model.rotoscopeSelected

    ToolPanel(
        title = "Rotoscope",
        onClose = onClose,
        onConfirm = {
            onApply(buildStrokes(model.rotoscopePoints))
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

        // Trackpad + point chips
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .weight(1f)
                    .height(150.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF161616))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val pts = model.rotoscopePoints
                            val sel = model.rotoscopeSelected
                            if (sel in pts.indices) {
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                if (w > 0f && h > 0f) {
                                    val dx = dragAmount.x * sensitivity / w
                                    val dy = dragAmount.y * sensitivity / h
                                    val p = pts[sel]
                                    val newList = pts.toMutableList()
                                    newList[sel] = ((p.first + dx).coerceIn(0f, 1f)) to ((p.second + dy).coerceIn(0f, 1f))
                                    model.setRotoscope(newList, sel)
                                }
                            }
                        }
                    },
            ) {
                Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                    val w = size.width
                    val h = size.height
                    for (i in 1..3) {
                        drawLine(Color(0xFF2A2A2A), Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), 1f)
                        drawLine(Color(0xFF2A2A2A), Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1f)
                    }
                    drawLine(Color(0x33FFFFFF), Offset(w / 2, 0f), Offset(w / 2, h), 1.5f)
                    drawLine(Color(0x33FFFFFF), Offset(0f, h / 2), Offset(w, h / 2), 1.5f)
                    if (selected in points.indices) {
                        val p = points[selected]
                        val c = Offset(p.first * w, p.second * h)
                        drawCircle(Color(0xFFFFC740), 12f, c)
                        drawCircle(Color.Black, 5f, c)
                    }
                }
            }
            Column(
                Modifier.width(64.dp).height(150.dp).padding(start = 6.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                points.forEachIndexed { i, _ ->
                    RotChip(if (i == selected) "● ${i + 1}" else "${i + 1}") {
                        model.setRotoscope(model.rotoscopePoints, i)
                    }
                }
            }
        }

        // Add / remove / reset
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RotChip("+ Point") {
                val newList = model.rotoscopePoints + (0.5f to 0.5f)
                model.setRotoscope(newList, newList.lastIndex)
            }
            RotChip("- Point") {
                val pts = model.rotoscopePoints
                val sel = model.rotoscopeSelected
                if (sel in pts.indices) {
                    val newList = pts.toMutableList().also { it.removeAt(sel) }
                    model.setRotoscope(newList, newList.lastIndex)
                }
            }
            RotChip("Reset") {
                model.setRotoscope(listOf(0.5f to 0.5f), 0)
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
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}
