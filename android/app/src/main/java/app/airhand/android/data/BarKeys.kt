package app.airhand.android.data

import org.json.JSONArray

/** Stable IDs are independent of the keyboard language and of the connected OS. */
object BarKeys {
    const val PANEL = "Shortcuts"
    val defaults = listOf("Escape", "Tab", "ControlLeft", "AltLeft", "ShiftLeft", "MetaLeft",
        "ArrowLeft", "ArrowUp", "ArrowDown", "ArrowRight", "Delete", "Home", "End", "PageUp", "PageDown") +
        (1..12).map { "F$it" } + PANEL
    val available = defaults + listOf("Backspace", "Enter", "Space", "Insert", "CapsLock", "PrintScreen")

    fun parse(array: JSONArray?): List<String> {
        if (array == null) return defaults
        return (0 until array.length()).map { array.optString(it) }.filter { it in available }.distinct()
    }

    fun move(keys: List<String>, from: Int, to: Int): List<String> {
        if (from !in keys.indices || to !in keys.indices) return keys
        return keys.toMutableList().apply { add(to, removeAt(from)) }
    }
}
