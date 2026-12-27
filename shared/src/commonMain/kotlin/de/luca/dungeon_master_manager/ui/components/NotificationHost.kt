package de.luca.dungeon_master_manager.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import de.luca.dungeon_master_manager.data.AppNotification
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.NotificationLevel
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import kotlinx.coroutines.delay

/** One entry per open window, the one that was focused last at the end. */
private val hosts = mutableStateListOf<Any>()

/**
 * Shows the notifications in the bottom right corner of the surrounding layout.
 * Every window has a host, but only the one that was focused last shows them.
 */
@Composable
fun NotificationHost(displayMsOf: (NotificationLevel) -> Long? = { it.displayMs }) {
    val host = remember { Any() }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    DisposableEffect(host) {
        hosts.add(host)
        onDispose { hosts.remove(host) }
    }
    LaunchedEffect(isWindowFocused) {
        if (isWindowFocused && hosts.lastOrNull() !== host) {
            hosts.remove(host)
            hosts.add(host)
        }
    }

    val notifications by NotificationCenter.notifications.collectAsState()
    if (hosts.lastOrNull() !== host || notifications.isEmpty()) return

    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val opacities = notifications.map { notification ->
        key(notification.id) {
            // Leaves time to read and to reach the buttons
            LaunchedEffect(isHovered) {
                val displayMs = displayMsOf(notification.level)
                if (displayMs != null && !isHovered) {
                    delay(displayMs)
                    NotificationCenter.dismiss(notification.id)
                }
            }
            remember { Animatable(0f) }.also { opacity ->
                LaunchedEffect(Unit) { opacity.animateTo(1f, tween(160)) }
            }
        }
    }

    val margin = with(LocalDensity.current) { 18.dp.roundToPx() }
    // A new popup for each new notification, because it has to be above dialogs that were opened meanwhile
    key(notifications.last().id) {
        Popup(alignment = Alignment.BottomEnd, offset = IntOffset(-margin, -margin)) {
            GrimoireTheme {
                Column(
                    modifier = Modifier.width(350.dp).hoverable(interactionSource),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    notifications.forEachIndexed { index, notification ->
                        key(notification.id) {
                            NotificationCard(notification, Modifier.graphicsLayer { alpha = opacities[index].value })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(notification: AppNotification, modifier: Modifier = Modifier) {
    val (icon, accent) = notification.level.appearance()
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(GrimoireColors.SurfaceCard)
            .border(1.dp, accent.copy(alpha = 0.7f), shape)
            .padding(start = 12.dp, top = 8.dp, end = 6.dp, bottom = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.padding(top = 3.dp).size(18.dp))
        Column(Modifier.weight(1f).padding(vertical = 3.dp)) {
            Text(
                notification.message,
                style = MaterialTheme.typography.bodySmall,
                color = GrimoireColors.ParchmentLight,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis
            )
            notification.action?.let { action ->
                TextButton(
                    onClick = {
                        NotificationCenter.dismiss(notification.id)
                        action.onClick()
                    },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.padding(top = 4.dp).height(26.dp)
                ) {
                    Text(
                        action.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = GrimoireColors.GoldPrimary
                    )
                }
            }
        }
        IconButton(onClick = { NotificationCenter.dismiss(notification.id) }, modifier = Modifier.size(24.dp)) {
            Icon(
                Icons.Default.Close,
                contentDescription = strings.common.close,
                tint = GrimoireColors.ParchmentMuted,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

private fun NotificationLevel.appearance(): Pair<ImageVector, Color> = when (this) {
    NotificationLevel.INFO -> Icons.Default.Info to GrimoireColors.ParchmentMuted
    NotificationLevel.SUCCESS -> Icons.Default.CheckCircle to GrimoireColors.EmeraldSuccess
    NotificationLevel.WARNING -> Icons.Default.Warning to GrimoireColors.GoldBright
    NotificationLevel.ERROR -> Icons.Default.Error to GrimoireColors.CrimsonError
}
