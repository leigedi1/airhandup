package app.airhand.android.controller

import app.airhand.android.data.Settings
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QuickAppsTest {
    @Test fun oldSettingsEnterDesktopByDefaultAndOptOutSurvivesRestart() {
        assertTrue(Settings.parse(JSONObject()).quickEnter)
        assertFalse(Settings.parse(Settings(quickEnter = false).toJson()).quickEnter)
    }

    @Test fun sameNameDoesNotMergeDifferentShortcuts() {
        val apps = listOf(QuickApp("a".repeat(64), "画图", ""), QuickApp("b".repeat(64), "画图", "YWJj"))
        val rows = JSONArray().apply { apps.forEach { put(it.json()) } }
        assertEquals(apps, QuickApp.parse(rows))
    }

    @Test fun invalidRowsAreRejected() {
        for (bad in listOf(QuickApp("path.exe", "bad", ""), QuickApp("b".repeat(64), "test", "X".repeat(6401)))) {
            assertThrows(IllegalArgumentException::class.java) { QuickApp.parse(JSONArray().put(bad.json())) }
        }
    }
}
