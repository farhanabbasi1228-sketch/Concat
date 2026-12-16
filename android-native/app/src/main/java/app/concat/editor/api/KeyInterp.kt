// SPDX-License-Identifier: AGPL-3.0-or-later

package app.concat.editor.api

/** A cubic Bezier timing curve (CSS style): progress t in 0..1 in, eased progress out. */
fun easeValue(ease: List<Double>, t: Double): Double {
    if (ease.size < 4) return t
    val x1 = ease[0]
    val y1 = ease[1]
    val x2 = ease[2]
    val y2 = ease[3]
    fun bez(a: Double, b: Double, s: Double): Double {
        val u = 1.0 - s
        return 3 * u * u * s * a + 3 * u * s * s * b + s * s * s
    }
    var lo = 0.0
    var hi = 1.0
    repeat(24) {
        val mid = (lo + hi) / 2
        if (bez(x1, x2, mid) < t) lo = mid else hi = mid
    }
    return bez(y1, y2, (lo + hi) / 2)
}

/** The value of [property] at [fraction] (0..1) of the clip, from its keys; [base] when it has none. */
fun keyedValue(clip: Clip, property: String, base: Double, fraction: Double): Double {
    val keys = clip.keyFrames[property] ?: return base
    if (keys.isEmpty()) return base
    if (fraction <= keys.first().at) return keys.first().value
    if (fraction >= keys.last().at) return keys.last().value
    for (i in 0 until keys.size - 1) {
        val a = keys[i]
        val b = keys[i + 1]
        if (fraction >= a.at && fraction <= b.at) {
            val t = (fraction - a.at) / (b.at - a.at).coerceAtLeast(1e-9)
            return a.value + (b.value - a.value) * easeValue(a.ease, t)
        }
    }
    return base
}
