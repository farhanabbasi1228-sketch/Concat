// SPDX-License-Identifier: AGPL-3.0-or-later

package app.concat.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.concat.editor.api.Clip
import app.concat.editor.ui.components.ToolPanel
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

private const val LOG_MIN = -4f
private const val LOG_SPAN = 8f

private fun speedToY(speed: Double, h: Float): Float {
    val l = (ln(speed.coerceIn(1.0 / 16, 16.0)) / ln(2.0)).toFloat()
    return h * (1f - (l - LOG_MIN) / LOG_SPAN)
}

private fun yToSpeed(y: Float, h: Float): Double {
    val t = 1f - (y / h).coerceIn(0f, 1f)
    return 2.0.pow((t * LOG_SPAN + LOG_MIN).toDouble())
}

/** A speed curve graph: height is speed (1/16x to 16x), across is the clip. */
@Composable
fun SpeedCurveEditor(
    clip: Clip,
    onApply: (List<Pair<Double, Double>>) -> Unit,
    onClose: () -> Unit,
) {
    val points = remember(clip.id, clip.speedCurve) {
        mutableStateListOf<Pair<Double, Double>>().also { l ->
            if (clip.speedCurve.size >= 2) l.addAll(clip.speedCurve)
            else { l.add(Pair(0.0, clip.speed)); l.add(Pair(1.0, clip.speed)) }
        }
    }
    ToolPanel("Speed curve", onClose = onClose, onConfirm = {
        onApply(points.toList())
        onClose()
    }) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .background(Color(0xFF1C1C1E))
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val hit = points.indexOfFirst { p ->
                            hypot(p.first.toFloat() * w - tap.x, speedToY(p.second, h) - tap.y) < 40f
                        }
                        if (hit >= 0) {
                            if (hit != 0 && hit != points.lastIndex && points.size > 2) points.removeAt(hit)
                        } else {
                            val at = (tap.x / w).toDouble().coerceIn(0.02, 0.98)
                            points.add(Pair(at, yToSpeed(tap.y, h)))
                            points.sortBy { it.first }
                        }
                    }
                }
                .pointerInput(Unit) {
                    var active = -1
                    detectDragGestures(
                        onDragStart = { start ->
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            active = points.indexOfFirst { p ->
                                hypot(p.first.toFloat() * w - start.x, speedToY(p.second, h) - start.y) < 60f
                            }
                        },
                        onDragEnd = { active = -1 },
                        onDragCancel = { active = -1 },
                        onDrag = { change, _ ->
                            if (active >= 0) {
                                change.consume()
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val old = points[active]
                                val x = if (active == 0 || active == points.lastIndex) {
                                    old.first
                                } else {
                                    val lo = points[active - 1].first + 0.01
                                    val hi = points[active + 1].first - 0.01
                                    (change.position.x / w).toDouble().coerceIn(lo, hi)
                                }
                                points[active] = Pair(x, yToSpeed(change.position.y, h))
                            }
                        },
                    )
                },
        ) {
            val w = size.width
            val h = size.height
            drawLine(Color(0x55FFFFFF), Offset(0f, h / 2), Offset(w, h / 2), 2f)
            for (i in 0 until points.size - 1) {
                val a = points[i]
                val b = points[i + 1]
                drawLine(
                    Color(0xFFCCF740),
                    Offset(a.first.toFloat() * w, speedToY(a.second, h)),
                    Offset(b.first.toFloat() * w, speedToY(b.second, h)),
                    6f,
                )
            }
            points.forEach { p ->
                drawCircle(Color.White, 14f, Offset(p.first.toFloat() * w, speedToY(p.second, h)))
            }
        }
        Text("Tap: add point. Tap a point: remove it. Drag: move. Middle line is 1x.", color = Color(0xFFAAAAAA))
    }
}
