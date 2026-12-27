package app.airhand.android.ui.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SideBarPlacementTest {
    private fun place(height: Int, camera: IntRange? = null) =
        placeSideButtons(height, normal = 50, compact = 40, gap = 4, cutout = camera)

    private fun SideBarPlacement.buttons() = (0..3).map { index ->
        val y = top + index * (buttonHeight + 4) + if (index >= splitAfter) extraGap else 0
        y until y + buttonHeight
    }

    @Test
    fun centeredCameraSplitsButtonsAndRotatingAwayRestoresTheOriginalPositions() {
        val centered = place(360)
        assertEquals(listOf(74, 128, 182, 236), centered.buttons().map { it.first })
        val atCamera = place(360, 168 until 192)
        assertEquals(2, atCamera.splitAfter)
        assertEquals(listOf(60, 114, 196, 250), atCamera.buttons().map { it.first })
        assertEquals(centered, place(360))
        assertEquals(centered, place(360, 8 until 34))
    }

    @Test
    fun offCenterCutoutsNeverCoverAButton() {
        for (top in 0..332) {
            val p = place(360, top until top + 28)
            assertEquals(50, p.buttonHeight)
            val buttons = p.buttons()
            assertTrue(buttons.first().first >= 0 && buttons.last().last < 360)
            assertTrue(buttons.all { it.last < top - 4 || it.first >= top + 32 })
            assertTrue(buttons.zipWithNext().all { (a, b) -> b.first > a.last + 4 })
        }
    }

    @Test
    fun shortViewportUsesCompactButtonsAndScrollsOnTheLongerSideOfTheCamera() {
        val compact = place(226, 100 until 126)
        assertEquals(40, compact.buttonHeight)
        assertEquals(2, compact.splitAfter)
        assertTrue(compact.buttons().last().last < 226)
        assertEquals(SideBarPlacement(40, top = 0), place(120))
        assertEquals(SideBarPlacement(40, top = 42), place(120, 12 until 38))
        assertEquals(SideBarPlacement(40, top = 0, bottom = 42), place(120, 82 until 108))
    }
}
