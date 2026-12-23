package de.luca.dungeon_master_manager.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.SaveFailure
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.awt.Window
import java.io.File

private const val MAX_LISTED_FILES = 5

/** Closes the app only after all edits were saved. If that fails, the user decides in [ExitDialog]. */
class ExitGuard(private val scope: CoroutineScope, private val exit: () -> Unit) {
    /** Edits that prevented closing the app. */
    var unsaved by mutableStateOf<List<SaveFailure>>(emptyList())
        private set

    private var attempt: Job? = null

    fun requestExit() {
        if (attempt?.isActive == true) return
        attempt = scope.launch {
            unsaved = DocumentSaver.flushAll()
            if (unsaved.isEmpty()) exit()
        }
    }

    fun exitAnyway() = exit()

    fun stay() {
        unsaved = emptyList()
    }
}

/** Shown while [guard] keeps the app open. */
@Composable
fun ExitDialog(guard: ExitGuard, window: Window? = null) {
    if (guard.unsaved.isEmpty()) return

    // The app may have been closed from the taskbar while another window covers it
    LaunchedEffect(Unit) { window?.bringToFrontAndFocus() }

    GrimoireTheme {
        AlertDialog(
            onDismissRequest = { guard.stay() },
            title = {
                Text(strings.errors.exitTitle, style = MaterialTheme.typography.titleLarge, color = GrimoireColors.GoldPrimary)
            },
            containerColor = GrimoireColors.SurfaceCard,
            shape = RoundedCornerShape(8.dp),
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        strings.errors.exitText,
                        color = GrimoireColors.ParchmentLight,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    guard.unsaved.take(MAX_LISTED_FILES).forEach { failure ->
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(
                                File(failure.path).name,
                                color = GrimoireColors.ParchmentLight,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(failure.message, color = GrimoireColors.ParchmentMuted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    val hiddenCount = guard.unsaved.size - MAX_LISTED_FILES
                    if (hiddenCount > 0) {
                        Text(strings.common.andMore(hiddenCount), color = GrimoireColors.ParchmentMuted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { guard.requestExit() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GrimoireColors.GoldPrimary,
                            contentColor = GrimoireColors.Background
                        )
                    ) {
                        Text(strings.common.retry)
                    }
                    Button(
                        onClick = { guard.exitAnyway() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GrimoireColors.CrimsonError,
                            contentColor = Color.White
                        )
                    ) {
                        Text(strings.errors.exitAnyway)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { guard.stay() }) {
                    Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                }
            }
        )
    }
}
