package de.luca.dungeon_master_manager.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.luca.dungeon_master_manager.data.AppSettingsRepository

/**
 * Renders a modal scrim + centered content strictly inside the current content area
 * (below the window titlebar) so the topbar remains draggable and clickable at all times.
 *
 * When rendered standalone (e.g. inside tests or popout windows), it fills the available Box.
 */
@Composable
fun GrimoireModalOverlay(
    onDismissRequest: () -> Unit,
    dismissOnClickOutside: Boolean = true,
    scrimAlpha: Float = 0.44f,
    contentAlignment: Alignment = Alignment.Center,
    zIndex: Float = 10f,
    content: @Composable BoxScope.() -> Unit,
) {
    val appSettings by AppSettingsRepository.settings.collectAsState()
    val focusRequester = remember { FocusRequester() }
    val entranceProgress = remember { Animatable(if (appSettings.isBatterySaverMode) 1f else 0f) }

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: IllegalStateException) {
            // Focus target may not be attached yet in headless test hosts.
        }
        if (!appSettings.isBatterySaverMode) {
            entranceProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
            )
        }
    }

    val progress = entranceProgress.value
    val contentScale = 0.985f + 0.015f * progress

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(zIndex)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onDismissRequest()
                    true
                } else {
                    false
                }
            },
        contentAlignment = contentAlignment,
    ) {
        // Scrim sits behind the dialog content so scroll/click events outside are consumed
        // without blocking scroll or clicks inside the dialog itself.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha * progress))
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.any { it.scrollDelta != Offset.Zero }) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    if (dismissOnClickOutside) onDismissRequest()
                },
        )
        Box(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .graphicsLayer {
                    alpha = progress
                    scaleX = contentScale
                    scaleY = contentScale
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            content = content,
        )
    }
}
