package app.airhand.android.ui.session

import kotlin.math.abs

/** 坐标和尺寸均为竖排四按钮所在区域内的像素。 */
internal data class SideBarPlacement(
    val buttonHeight: Int,
    val top: Int,
    val bottom: Int = 0,
    val splitAfter: Int = 0,
    val extraGap: Int = 0,
)

/** 保持横向贴边。若摄像头挡住按钮，选择上下移动总距离最小的排列。 */
internal fun placeSideButtons(
    height: Int,
    normal: Int,
    compact: Int,
    gap: Int,
    cutout: IntRange?,
): SideBarPlacement {
    val above = cutout?.let { (it.first - gap).coerceIn(0, height) } ?: height
    val below = cutout?.let { (it.last + 1 + gap).coerceIn(0, height) } ?: 0

    fun fit(button: Int): SideBarPlacement? {
        val step = button + gap
        val total = 4 * step - gap
        if (height < total) return null
        val center = (height - total) / 2
        if (cutout == null || center >= below || center + total <= above) {
            return SideBarPlacement(button, center)
        }
        // n 个按钮在摄像头上方，其余在下方。只有跨过摄像头的间隔可以变大。
        return (0..4).mapNotNull { n ->
            val top = if (n == 0) maxOf(center, below) else minOf(center, above - (n * step - gap))
            val extra = if (n in 1..3) maxOf(0, below - (top + n * step)) else 0
            if (top < 0 || top + total + extra > height) return@mapNotNull null
            SideBarPlacement(button, top, splitAfter = n, extraGap = extra)
        }.minByOrNull {
            abs(it.top - center) * it.splitAfter + abs(it.top + it.extraGap - center) * (4 - it.splitAfter)
        }
    }

    // 键盘展开后空间可能不足，在较长的连续区域内滚动，不让按钮滑到摄像头下。
    return fit(normal) ?: fit(compact) ?: if (above >= height - below) {
        SideBarPlacement(compact, top = 0, bottom = height - above)
    } else {
        SideBarPlacement(compact, top = below)
    }
}
