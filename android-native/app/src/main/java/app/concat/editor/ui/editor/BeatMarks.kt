// SPDX-License-Identifier: AGPL-3.0-or-later

package app.concat.editor.ui.editor

import androidx.compose.runtime.mutableStateListOf
import java.io.File
import kotlin.math.abs

/** Beat marks tapped in while music plays, kept per project in beats.txt. */
object BeatMarks {
    val times = mutableStateListOf<Double>()
    private var file: File? = null

    fun load(projectPath: String) {
        val f = File(projectPath, "beats.txt")
        if (file?.absolutePath == f.absolutePath) return
        file = f
        times.clear()
        try {
            if (f.isFile) {
                times.addAll(f.readLines().mapNotNull { it.trim().toDoubleOrNull() }.sorted())
            }
        } catch (_: Exception) {
        }
    }

    fun add(at: Double) {
        if (file == null) return
        if (times.any { abs(it - at) < 0.05 }) return
        times.add(at)
        times.sort()
        save()
    }

    fun hasNear(at: Double, tol: Double = 0.1) = times.any { abs(it - at) <= tol }

    fun removeNear(at: Double, tol: Double = 0.1) {
        val hit = times.minByOrNull { abs(it - at) } ?: return
        if (abs(hit - at) <= tol) {
            times.remove(hit)
            save()
        }
    }

    fun clear() {
        times.clear()
        save()
    }

    private fun save() {
        try {
            file?.writeText(times.joinToString("\n"))
        } catch (_: Exception) {
        }
    }
}
