package de.luca.dungeon_master_manager.ui.components

import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.v2.ScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent

@Composable
fun grimoireScrollbarStyle(): ScrollbarStyle {
    val accent = LocalCampaignAccent.current
    return ScrollbarStyle(
        minimalHeight = 28.dp,
        thickness = 8.dp,
        shape = RoundedCornerShape(4.dp),
        hoverDurationMillis = 180,
        unhoverColor = GrimoireColors.BorderBronze.copy(alpha = 0.72f),
        hoverColor = accent.muted,
    )
}

@Composable
fun GrimoireVerticalScrollbar(
    adapter: ScrollbarAdapter,
    modifier: Modifier = Modifier,
) {
    VerticalScrollbar(
        adapter = adapter,
        style = grimoireScrollbarStyle(),
        modifier = modifier,
    )
}

@Composable
fun rememberSmoothScrollEnabled(): Boolean {
    val settings by AppSettingsRepository.settings.collectAsState()
    return settings.isSmoothScrollingEnabled && !settings.isBatterySaverMode
}
