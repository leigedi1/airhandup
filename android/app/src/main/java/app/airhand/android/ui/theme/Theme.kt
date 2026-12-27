package app.airhand.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.airhand.android.AirhandApp

/** 品牌色：与桌面端 UU 远程风格一致 */
object Brand {
    val c1 = Color(0xFF1677FF)
    val c2 = Color(0xFF4096FF)
    val c3 = Color(0xFF12D3EE)
    val accent = Color(0xFF1677FF)
    val good = Color(0xFF22C55E)
    val warn = Color(0xFFF59E0B)
    val bad = Color(0xFFEF4444)
    val gradient = Brush.linearGradient(listOf(c1, c2, c3))
}

private val Dark = darkColorScheme(
    primary = Color(0xFF4096FF),
    onPrimary = Color(0xFF0B1220),
    primaryContainer = Color(0xFF1E3A5F),
    onPrimaryContainer = Color(0xFFD6E8FF),
    secondary = Brand.c3,
    onSecondary = Color(0xFF00363D),
    secondaryContainer = Color(0xFF173A45),
    onSecondaryContainer = Color(0xFFB8EEF7),
    background = Color(0xFF111418),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF111418),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF242A34),
    onSurfaceVariant = Color(0xFFA9B2C0),
    surfaceContainerLowest = Color(0xFF0D1014),
    surfaceContainerLow = Color(0xFF161A20),
    surfaceContainer = Color(0xFF1D222A),
    surfaceContainerHigh = Color(0xFF242A34),
    surfaceContainerHighest = Color(0xFF2D3542),
    outline = Color(0xFF3E4654),
    outlineVariant = Color(0xFF28303D),
    error = Brand.bad,
    onError = Color.White,
    errorContainer = Color(0xFF4A1A22),
    onErrorContainer = Color(0xFFFFDADC),
)

private val Light = lightColorScheme(
    primary = Color(0xFF1677FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6F0FF),
    onPrimaryContainer = Color(0xFF0958D9),
    secondary = Color(0xFF00838F),
    secondaryContainer = Color(0xFFCCF2F7),
    onSecondaryContainer = Color(0xFF002024),
    background = Color(0xFFF4F6F9),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFF4F6F9),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFEDF1F6),
    onSurfaceVariant = Color(0xFF4B5563),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F9FC),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEDF1F6),
    surfaceContainerHighest = Color(0xFFE5E9F0),
    outline = Color(0xFF9CA3AF),
    outlineVariant = Color(0xFFE5E9F0),
    error = Color(0xFFDC2626),
)

val Mono = FontFamily.Monospace

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AirhandTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = base.copy(
            headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        ),
    ) {
        // 触屏按钮不叠加默认按压遮罩。电视保留遥控器导航时的焦点提示。
        val context = LocalContext.current
        val isTv = remember(context) { AirhandApp.isTv(context) }
        val ripple = if (isTv) LocalRippleConfiguration.current else null
        CompositionLocalProvider(LocalRippleConfiguration provides ripple, content = content)
    }
}

/** 大号的控制码数字 */
val CodeStyle = TextStyle(fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, letterSpacing = 2.sp)
