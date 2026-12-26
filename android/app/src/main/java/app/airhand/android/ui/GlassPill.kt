package app.airhand.android.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.airhand.android.R

/** Shared tinted glass for search and navigation. No blur on the text or icons. */
@Composable
internal fun Modifier.glassPill(): Modifier {
    val scheme = MaterialTheme.colorScheme
    val light = scheme.surface.luminance() > .5f
    val shape = RoundedCornerShape(50)
    val glint = Color.White.copy(alpha = if (light) .95f else .23f)
    val rim = Brush.verticalGradient(listOf(glint, scheme.outlineVariant.copy(alpha = .24f), glint.copy(alpha = .52f)))
    return shadow(9.dp, shape, ambientColor = scheme.primary.copy(alpha = .26f),
        spotColor = Color.Black.copy(alpha = .22f))
        .clip(shape)
        .drawWithCache {
            val tint = Brush.verticalGradient(listOf(
                if (light) Color.White.copy(.88f) else scheme.surfaceContainerHighest.copy(.90f),
                scheme.surfaceContainerLow.copy(.83f),
                scheme.surfaceContainerHigh.copy(.78f),
            ))
            val glow = Brush.radialGradient(listOf(scheme.primary.copy(.17f), Color.Transparent),
                center = Offset(size.height * .48f, size.height * 1.14f), radius = size.height * 1.1f)
            onDrawBehind { drawRect(tint); drawRect(glow) }
        }
        .border(1.dp, rim, shape)
}

@Composable
internal fun FloatingNavigation(tab: Int, sharing: Boolean, onTab: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tabs = listOf(
        R.string.tab_connect to Icons.Outlined.Devices,
        R.string.tab_share to Icons.AutoMirrored.Outlined.ScreenShare,
        R.string.tab_settings to Icons.Outlined.Settings,
    )
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 484.dp).fillMaxWidth().glassPill().selectableGroup().padding(5.dp)) {
            tabs.forEachIndexed { index, (label, icon) ->
                val selected = tab == index
                val tint by animateColorAsState(if (selected) colors.primary else colors.onSurfaceVariant, label = "tab tint")
                val fill by animateColorAsState(if (selected) colors.primary.copy(.14f) else Color.Transparent, label = "tab fill")
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(50)).background(fill)
                        .selectable(selected, role = Role.Tab, onClick = { onTab(index) })
                        .heightIn(min = 52.dp).padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    BadgedBox(badge = { if (index == MainActivity.TAB_SHARE && sharing) Badge() }) {
                        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                    }
                    Text(stringResource(label), color = tint, style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
