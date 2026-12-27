package app.airhand.android.ui

import android.graphics.BlendMode
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ScreenShare
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.airhand.android.R
import app.airhand.android.data.GlassStyle

// 只记录页面内容。搜索框和导航是同级浮层，不能再录进自己的背景。
internal class GlassBackdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
    val canRefract = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}

internal val LocalGlassStyle = staticCompositionLocalOf<MutableState<GlassStyle>> { error("Missing glass style") }
internal val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }
internal val LocalNavigationHeight = compositionLocalOf { 0.dp }

@Composable
internal fun rememberGlassBackdrop(): GlassBackdrop? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !LocalView.current.isHardwareAccelerated) return null
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

@Composable
internal fun Modifier.glassSource(): Modifier {
    val source = LocalGlassBackdrop.current ?: return this
    return onGloballyPositioned { source.origin = it.positionInRoot() }
        .drawWithContent {
            source.layer.record { this@drawWithContent.drawContent() }
            drawLayer(source.layer)
        }
}

private val PillShape = RoundedCornerShape(50)

// 坐标使用半分辨率采样层的像素。沿胶囊轮廓的法线偏移采样点，
// 使两端的弧面与上下直边连续。清晰的折射层向内渐隐，中心保留毛玻璃模糊。
@RequiresApi(33)
private class GlassLens {
    private val shader = RuntimeShader("""
        uniform shader content;
        uniform float2 center;
        uniform float radius;
        uniform float band;
        uniform float strength;

        half4 main(float2 p) {
            float2 delta = p - center;
            float extent = max(center.x - center.y, 0.0);
            delta.x -= clamp(delta.x, -extent, extent);
            float distanceToAxis = length(delta);
            float depth = radius - distanceToAxis;
            if (depth >= band) return half4(0.0);
            float2 normal = delta / max(distanceToAxis, 0.001);
            // Keep both boundaries fixed so a glyph never appears twice across the rim.
            float t = clamp(depth / band, 0.0, 1.0);
            float bend = 2.5 * strength * t * (1.0 - t) * (1.0 - t);
            float edge = 1.0 - smoothstep(0.12, 1.0, t);
            return content.eval(p - normal * (band * bend)) * half(edge * sqrt(strength));
        }
    """.trimIndent())

    fun effect(size: Size, margin: Int, blur: Float, strength: Float): androidx.compose.ui.graphics.RenderEffect {
        val radius = size.minDimension / 4f
        shader.setFloatUniform("center", size.width / 4f + margin, size.height / 4f + margin)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("band", minOf(radius * .6f, blur))
        shader.setFloatUniform("strength", strength)
        val frost = RenderEffect.createBlurEffect(blur, blur, android.graphics.Shader.TileMode.CLAMP)
        val edge = RenderEffect.createRuntimeShaderEffect(shader, "content")
        return RenderEffect.createBlendModeEffect(frost, edge, BlendMode.SRC_OVER).asComposeRenderEffect()
    }
}

@Composable
internal fun Modifier.glassPill(): Modifier {
    val source = LocalGlassBackdrop.current
    val sample = if (source != null) rememberGraphicsLayer() else null
    var origin by remember { mutableStateOf(Offset.Zero) }
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > .5f
    val base = if (light) Color.White else colors.surfaceContainerHigh
    val style = LocalGlassStyle.current
    // 每个胶囊各自缓存着色器，滚动时只更新采样内容。
    val lens = if (Build.VERSION.SDK_INT >= 33 && source != null) {
        remember { runCatching { GlassLens() }.getOrNull() }
    } else null
    val rim = Brush.verticalGradient(listOf(
        Color.White.copy(alpha = if (light) .94f else .38f),
        Color.White.copy(alpha = if (light) .35f else .09f),
        Color.White.copy(alpha = if (light) .68f else .18f),
    ))
    return onGloballyPositioned { origin = it.positionInRoot() }
        .shadow(3.dp, PillShape, clip = false,
            ambientColor = Color.Black.copy(.10f), spotColor = Color.Black.copy(.16f))
        .clip(PillShape)
        .drawWithCache {
            val (transparency, refraction) = style.value
            val opacity = 1f - transparency / 100f
            val frost = Brush.verticalGradient(listOf(
                base.copy(alpha = opacity + .4f * opacity * (1f - opacity)), base.copy(alpha = opacity),
            ))
            // 只模糊胶囊区域，按半分辨率采样。文字和图标由后续的内容层绘制。
            // 边缘也采样相邻内容，避免文字滑过边界时被拉成色带。
            val radius = 7.dp.toPx()
            val margin = 7.dp.roundToPx()
            val sampleSize = IntSize(
                (size.width.toInt() + 1) / 2 + 2 * margin,
                (size.height.toInt() + 1) / 2 + 2 * margin,
            )
            if (sample != null) {
                sample.clip = true
                sample.renderEffect = if (Build.VERSION.SDK_INT >= 33 && lens != null &&
                    refraction > 0 && transparency > 0 && size.minDimension > 0f
                ) {
                    lens.effect(size, margin, radius, refraction / 100f)
                } else {
                    BlurEffect(radius, radius, TileMode.Clamp)
                }
            }
            onDrawBehind {
                if (sample != null && source != null && transparency > 0) {
                    val offset = source.origin - origin
                    val inset = margin * 2f
                    sample.record(size = sampleSize) {
                        // 透明处补上页面本来的底色，防止下层清晰的文字穿透模糊层。
                        drawRect(colors.background)
                        scale(.5f, pivot = Offset.Zero) {
                            translate(offset.x + inset, offset.y + inset) { drawLayer(source.layer) }
                        }
                    }
                    translate(-inset, -inset) {
                        scale(2f, pivot = Offset.Zero) { drawLayer(sample) }
                    }
                }
                drawRect(frost)
            }
        }
        .border(1.dp, rim, PillShape)
}

/** 一行只采样一次背景。选中项仅在整条玻璃内移动，不单独加描边或阴影。 */
@Composable
internal fun GlassTabRow(
    labels: List<Int>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable ((Int, Color) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val highlight = colors.primary.copy(alpha = if (colors.surface.luminance() > .5f) .16f else .24f)
    val indicator by animateFloatAsState(selectedIndex.toFloat(), tween(190), label = "selected tab")
    Row(
        modifier.glassPill().selectableGroup().padding(4.dp)
            .drawBehind {
                val width = size.width / labels.size
                val start = if (layoutDirection == LayoutDirection.Ltr) indicator else labels.lastIndex - indicator
                drawRoundRect(
                    color = highlight,
                    topLeft = Offset(start * width, 0f),
                    size = Size(width, size.height),
                    cornerRadius = CornerRadius(size.height / 2),
                )
            },
    ) {
        labels.forEachIndexed { index, label ->
            val selected = selectedIndex == index
            val tint by animateColorAsState(
                if (selected) colors.onPrimaryContainer else colors.onSurface,
                label = "tab tint",
            )
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(selected, role = Role.Tab, onClick = { onSelect(index) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                icon?.invoke(index, tint)
                Text(
                    stringResource(label), color = tint, style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun FloatingNavigation(tab: Int, sharing: Boolean, onTab: (Int) -> Unit) {
    val tabs = listOf(
        R.string.tab_connect to Icons.Outlined.Devices,
        R.string.tab_share to Icons.AutoMirrored.Outlined.ScreenShare,
        R.string.tab_settings to Icons.Outlined.Settings,
    )
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center) {
        GlassTabRow(
            labels = tabs.map { it.first },
            selectedIndex = tab,
            onSelect = onTab,
            modifier = Modifier.widthIn(max = 484.dp).fillMaxWidth(),
        ) { index, tint ->
            BadgedBox(badge = { if (index == MainActivity.TAB_SHARE && sharing) Badge() }) {
                Icon(tabs[index].second, null, tint = tint, modifier = Modifier.size(22.dp))
            }
        }
    }
}
