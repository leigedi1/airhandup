package app.airhand.android.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BarKeysTest {
    @Test fun defaultsAndPointerAreIndependentOfCursorDrawing() {
        val settings = Settings.parse(JSONObject().put("localCursor", false))
        assertFalse(settings.hideSystemPointer)
        assertEquals(BarKeys.defaults, settings.barKeys)
        assertEquals(BarKeys.PANEL, settings.barKeys.last())
        assertEquals(BarKeys.available.size, BarKeys.available.distinct().size)
    }

    @Test fun hiddenAndReorderedKeysPersist() {
        val keys = listOf("Escape", "ControlLeft", "Delete", "Shortcuts")
        val edited = BarKeys.move(keys, 3, 0)
        assertEquals(listOf("Shortcuts", "Escape", "ControlLeft", "Delete"), edited)
        assertEquals(keys, BarKeys.move(edited, 0, 3))
        assertEquals(keys, BarKeys.move(keys, 0, -1))
        val prefs = Settings.parse(Settings(barKeys = edited, hideSystemPointer = true).toJson())
        assertEquals(edited, prefs.barKeys)
        assertTrue(prefs.hideSystemPointer)
        assertTrue(prefs.localCursor)
    }

    @Test fun filterUnknownAndDuplicateButtonsButKeepExplicitEmptySelection() {
        assertEquals(listOf("F12"), BarKeys.parse(JSONArray(listOf("F12", "bogus", "F12"))))
        assertTrue(Settings.parse(Settings(barKeys = emptyList()).toJson()).barKeys.isEmpty())
    }
}
