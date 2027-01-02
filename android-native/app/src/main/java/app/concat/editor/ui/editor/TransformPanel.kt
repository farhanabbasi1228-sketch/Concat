// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer Abdullah

package app.concat.editor.ui.editor

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.concat.editor.api.Clip
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import app.concat.editor.ui.theme.ConcatColors
import app.concat.editor.ui.theme.ConcatType
import app.concat.editor.ui.components.ChoiceChip
import app.concat.editor.ui.components.ToolPanel

private enum class EditTarget { None, X, Y, Scale, Rotation, Opacity }

private fun niceStep(span: Float): Float {
    if (span <= 0f) return 1f
    val raw = span / 6f
    val mag = 10f.pow(floor(log10(raw)))
    val n = raw / mag
    val nice = when {
        n <= 1f -> 1f
        n <= 2f -> 2f
        n <= 5f -> 5f
        else -> 10f
    }
    return nice * mag
}

private fun valueAt(x: Float, width: Int, range: ClosedFloatingPointRange<Float>): Float {
    val f = (x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
    return range.start + f * (range.endInclusive - range.start)
}

/** Precise transform of the selected layer: position, scale, rotation, opacity. */
@Composable
fun TransformPanel(
    clip: Clip,
    model: EditorViewModel,
    frameWidth: Int,
    frameHeight: Int,
    onClose: () -> Unit,
) {
    val w = frameWidth.coerceAtLeast(1).toFloat()
    val h = frameHeight.coerceAtLeast(1).toFloat()
    var scalePct by remember(clip.id) { mutableFloatStateOf((clip.scale * 100.0).toFloat()) }
    var posX by remember(clip.id) { mutableFloatStateOf((clip.offsetX * w).toFloat()) }
    var posY by remember(clip.id) { mutableFloatStateOf((clip.offsetY * h).toFloat()) }
    var rotation by remember(clip.id) { mutableFloatStateOf(clip.rotation.toFloat()) }
    var opacityPct by remember(clip.id) { mutableFloatStateOf((clip.opacity * 100.0).toFloat()) }
    var edit by remember { mutableStateOf(EditTarget.None) }

    fun commitTransform() {
        model.setTransform(
            clip.id,
            (scalePct / 100f).toDouble(),
            (posX / w).toDouble(),
            (posY / h).toDouble(),
            rotation.toDouble(),
        )
    }

    ToolPanel("Transform", onClose = onClose) {
        TransformCard(
            label = "Position",
            accentLabel = true,
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PositionBox(posX.roundToInt().toString(), "X") { edit = EditTarget.X }
                    PositionBox(posY.roundToInt().toString(), "Y") { edit = EditTarget.Y }
                }
            },
        ) {
            Ruler(
                value = posX,
                range = -w..w,
                step = niceStep(w * 2f / 6f),
                describe = { it.roundToInt().toString() },
                onChange = { posX = it },
                onDone = { commitTransform() },
                onBubble = { edit = EditTarget.X },
            )
        }
        Spacer(Modifier.height(8.dp))
        TransformCard(label = "Scale (%)") {
            Ruler(
                value = scalePct,
                range = 10f..400f,
                step = 50f,
                describe = { it.roundToInt().toString() },
                onChange = { scalePct = it },
                onDone = { commitTransform() },
                onBubble = { edit = EditTarget.Scale },
            )
        }
        Spacer(Modifier.height(8.dp))
        TransformCard(label = "Rotation") {
            Ruler(
                value = rotation,
                range = -180f..180f,
                step = 30f,
                describe = { "${it.roundToInt()}°" },
                onChange = { rotation = it },
                onDone = { commitTransform() },
                onBubble = { edit = EditTarget.Rotation },
            )
        }
        Spacer(Modifier.height(8.dp))
        TransformCard(label = "Opacity (%)") {
            Ruler(
                value = opacityPct,
                range = 0f..100f,
                step = 10f,
                describe = { it.roundToInt().toString() },
                onChange = { opacityPct = it },
                onDone = { model.setOpacity((opacityPct / 100f).toDouble().coerceIn(0.0, 1.0)) },
                onBubble = { edit = EditTarget.Opacity },
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    when (edit) {
        EditTarget.None -> {}
        EditTarget.X -> NumberDialog("Position X (px)", posX.roundToInt().toString(),
            onDismiss = { edit = EditTarget.None }) { s ->
            s.trim().toFloatOrNull()?.let { posX = it; commitTransform() }
        }
        EditTarget.Y -> NumberDialog("Position Y (px)", posY.roundToInt().toString(),
            onDismiss = { edit = EditTarget.None }) { s ->
            s.trim().toFloatOrNull()?.let { posY = it; commitTransform() }
        }
        EditTarget.Scale -> NumberDialog("Scale (%)", scalePct.roundToInt().toString(),
            onDismiss = { edit = EditTarget.None }) { s ->
            s.trim().toFloatOrNull()?.let { if (it > 0f) { scalePct = it; commitTransform() } }
        }
        EditTarget.Rotation -> NumberDialog("Rotation (°)", rotation.roundToInt().toString(),
            onDismiss = { edit = EditTarget.None }) { s ->
            s.trim().toFloatOrNull()?.let { rotation = it; commitTransform() }
        }
        EditTarget.Opacity -> NumberDialog("Opacity (%)", opacityPct.roundToInt().toString(),
            onDismiss = { edit = EditTarget.None }) { s ->
            s.trim().toFloatOrNull()?.let {
                opacityPct = it.coerceIn(0f, 100f)
                model.setOpacity((opacityPct / 100f).toDouble())
            }
        }
    }
}

@Composable
private fun TransformCard(
    label: String,
    accentLabel: Boolean = false,
    trailing: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ConcatColors.launchPanel)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                color = if (accentLabel) ConcatColors.accent else ConcatColors.fg,
                style = ConcatType.heading,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            trailing()
        }
        Spacer(Modifier.height(4.dp))
        content()
    }
}

@Composable
private fun PositionBox(value: String, axis: String, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ConcatColors.fieldActive)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = ConcatColors.accent, style = ConcatType.title, fontWeight = FontWeight.SemiBold)
        Text(axis, color = ConcatColors.accent, style = ConcatType.label)
    }
}

@Composable
private fun Ruler(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    describe: (Float) -> String,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    onBubble: () -> Unit,
) {
    val accent = ConcatColors.accent
    val muted = ConcatColors.fgMuted
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(78.dp)
            .pointerInput(range) {
                detectDragGestures(
                    onDragStart = { p -> onChange(valueAt(p.x, size.width, range)) },
                    onDrag = { change, _ ->
                        change.consume()
                        onChange(valueAt(change.position.x, size.width, range))
                    },
                    onDragEnd = { onDone() },
                    onDragCancel = { onDone() },
                )
            }
            .pointerInput(range) {
                detectTapGestures { p ->
                    if (p.y < size.height * 0.42f) onBubble() else {
                        onChange(valueAt(p.x, size.width, range))
                        onDone()
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        val span = (range.endInclusive - range.start).coerceAtLeast(1e-3f)
        val frac = ((value - range.start) / span).coerceIn(0f, 1f)
        val thumbX = frac * w
        val tickBase = h - 20.dp.toPx()
        val bubbleH = 24.dp.toPx()
        val bubbleY = 2.dp.toPx()

        val labelPaint = Paint().apply {
            isAntiAlias = true
            color = muted.toArgb()
            textSize = 9.sp.toPx()
            textAlign = Paint.Align.CENTER
        }

        val minor = step / 5f
        if (minor > 0f) {
            var m = ceil(range.start / minor) * minor
            var guard = 0
            while (m <= range.endInclusive + 1e-4f && guard < 500) {
                val x = ((m - range.start) / span) * w
                drawLine(
                    color = muted.copy(alpha = 0.45f),
                    start = Offset(x, tickBase),
                    end = Offset(x, tickBase - 5.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
                m += minor
                guard++
            }
        }
        var t = ceil(range.start / step) * step
        var guard2 = 0
        while (t <= range.endInclusive + 1e-4f && guard2 < 200) {
            val x = ((t - range.start) / span) * w
            drawLine(
                color = muted,
                start = Offset(x, tickBase),
                end = Offset(x, tickBase - 10.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )
            drawContext.canvas.nativeCanvas.drawText(
                describe(t), x, tickBase - 13.dp.toPx(), labelPaint
            )
            t += step
            guard2++
        }

        drawLine(
            color = accent,
            start = Offset(thumbX, bubbleY + bubbleH + 2.dp.toPx()),
            end = Offset(thumbX, h - 2.dp.toPx()),
            strokeWidth = 2.5.dp.toPx(),
        )

        val text = describe(value)
        val bubblePaint = Paint().apply {
            isAntiAlias = true
            textSize = 13.sp.toPx()
        }
        val textW = bubblePaint.measureText(text)
        val bubbleW = (textW + 20.dp.toPx()).coerceAtLeast(36.dp.toPx())
        val bubbleX = (thumbX - bubbleW / 2f).coerceIn(0f, (w - bubbleW).coerceAtLeast(0f))
        drawRoundRect(
            color = accent,
            topLeft = Offset(bubbleX, bubbleY),
            size = Size(bubbleW, bubbleH),
            cornerRadius = CornerRadius(bubbleH / 2f),
        )
        bubblePaint.color = ConcatColors.onAccent.toArgb()
        bubblePaint.textAlign = Paint.Align.CENTER
        val baseline = bubbleY + bubbleH / 2f - (bubblePaint.descent() + bubblePaint.ascent()) / 2f
        drawContext.canvas.nativeCanvas.drawText(text, bubbleX + bubbleW / 2f, baseline, bubblePaint)
    }
}

@Composable
private fun NumberDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ConcatColors.launchPanel)
                .padding(16.dp)
        ) {
            Text(title, color = ConcatColors.fg, style = ConcatType.heading)
            Spacer(Modifier.height(10.dp))
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = ConcatType.title.copy(color = ConcatColors.fg),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ConcatColors.fieldActive)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                ChoiceChip("Cancel", false, onClick = onDismiss)
                ChoiceChip("OK", true, onClick = { onConfirm(text); onDismiss() })
            }
        }
    }
}
