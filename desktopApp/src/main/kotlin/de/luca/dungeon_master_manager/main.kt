package de.luca.dungeon_master_manager

import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import de.luca.dnd_exchange.FighterRequest
import de.luca.dnd_exchange.WindowKind
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.EntityInbox
import de.luca.dungeon_master_manager.data.EntityPopoutRequest
import de.luca.dungeon_master_manager.data.FollowWindowState
import de.luca.dungeon_master_manager.data.ComparisonPopoutRequest
import de.luca.dungeon_master_manager.data.ItemPopoutRequest
import de.luca.dungeon_master_manager.data.SpellPopoutRequest
import de.luca.dungeon_master_manager.data.sendReinforcements
import de.luca.dungeon_master_manager.data.startFight
import de.luca.dungeon_master_manager.data.withSheetValues
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.ExitDialog
import de.luca.dungeon_master_manager.ui.components.ExitGuard
import de.luca.dungeon_master_manager.ui.components.GrimoireWindowFrame
import de.luca.dungeon_master_manager.ui.fight.PreparedFightsScreen
import de.luca.dungeon_master_manager.ui.fight.ReinforcementsScreen
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import kotlinx.coroutines.launch
import java.io.File

private data class OpenEntityPopoutWindow(
    val request: EntityPopoutRequest,
    val focusTrigger: Int = 0
)

private data class OpenSpellPopoutWindow(
    val request: SpellPopoutRequest,
    val focusTrigger: Int = 0
)

private data class OpenItemPopoutWindow(
    val request: ItemPopoutRequest,
    val focusTrigger: Int = 0
)

private data class OpenComparisonPopoutWindow(
    val request: ComparisonPopoutRequest,
    val focusTrigger: Int = 0
)

fun main() {
    if (System.getProperty("skiko.renderApi") == null) {
        System.setProperty("skiko.renderApi", "OPENGL")
    }

    I18n.use(AppSettingsRepository.settings.value.language)
    DocumentSaver.flushOnExit()

    application {
    val openEntityWindows = remember { mutableStateListOf<OpenEntityPopoutWindow>() }
    val openSpellWindows = remember { mutableStateListOf<OpenSpellPopoutWindow>() }
    val openItemWindows = remember { mutableStateListOf<OpenItemPopoutWindow>() }
    val openComparisonWindows = remember { mutableStateListOf<OpenComparisonPopoutWindow>() }
    var fighterRequest by remember { mutableStateOf<FighterRequest?>(null) }
    var fighterFocusTrigger by remember { mutableIntStateOf(0) }
    var preparedFightsRequest by remember { mutableStateOf<FighterRequest?>(null) }
    var preparedFightsFocusTrigger by remember { mutableIntStateOf(0) }
    val follow = remember { FollowWindowState() }
    var mainWindowTitle by remember { mutableStateOf("Dungeon Master Manager") }
    val mainWindowState = rememberWindowState(width = 1200.dp, height = 800.dp)

    val handleOpenEntityPopout: (EntityPopoutRequest) -> Unit = { request ->
        val existingIndex = openEntityWindows.indexOfFirst { it.request == request }
        if (existingIndex != -1) {
            val existing = openEntityWindows[existingIndex]
            openEntityWindows[existingIndex] = existing.copy(focusTrigger = existing.focusTrigger + 1)
        } else {
            openEntityWindows.add(OpenEntityPopoutWindow(request))
        }
    }

    val handleOpenSpellPopout: (SpellPopoutRequest) -> Unit = { request ->
        val existingIndex = openSpellWindows.indexOfFirst { it.request == request }
        if (existingIndex != -1) {
            val existing = openSpellWindows[existingIndex]
            openSpellWindows[existingIndex] = existing.copy(focusTrigger = existing.focusTrigger + 1)
        } else {
            openSpellWindows.add(OpenSpellPopoutWindow(request))
        }
    }

    val handleOpenItemPopout: (ItemPopoutRequest) -> Unit = { request ->
        val existingIndex = openItemWindows.indexOfFirst { it.request == request }
        if (existingIndex != -1) {
            val existing = openItemWindows[existingIndex]
            openItemWindows[existingIndex] = existing.copy(focusTrigger = existing.focusTrigger + 1)
        } else {
            openItemWindows.add(OpenItemPopoutWindow(request))
        }
    }

    val handleOpenComparisonPopout: (ComparisonPopoutRequest) -> Unit = { request ->
        val existingIndex = openComparisonWindows.indexOfFirst { it.request.windowId == request.windowId }
        if (existingIndex != -1) {
            val existing = openComparisonWindows[existingIndex]
            openComparisonWindows[existingIndex] = existing.copy(focusTrigger = existing.focusTrigger + 1)
        } else {
            openComparisonWindows.add(OpenComparisonPopoutWindow(request))
        }
    }

    LaunchedEffect(Unit) {
        EntityInbox(
            onRequestFighters = { request ->
                when (request.kind) {
                    WindowKind.REINFORCEMENTS -> {
                        fighterRequest = request
                        fighterFocusTrigger++
                    }
                    WindowKind.PREPARED_FIGHTS -> {
                        preparedFightsRequest = request
                        preparedFightsFocusTrigger++
                    }
                }
            },
            onFollow = follow::receive,
            onOpen = handleOpenEntityPopout
        ).run()
    }

    val appIcon = AppIconManager.rememberAppIconPainter()

    val exitScope = rememberCoroutineScope()
    val exitGuard = remember { ExitGuard(exitScope, ::exitApplication) }
    LaunchedEffect(exitGuard.unsaved) {
        // A minimized window does not draw, so its dialog would never appear
        if (exitGuard.unsaved.isNotEmpty()) mainWindowState.isMinimized = false
    }

    Window(
        onCloseRequest = exitGuard::requestExit,
        title = mainWindowTitle,
        state = mainWindowState,
        undecorated = true,
        icon = appIcon,
    ) {
        LaunchedEffect(window) {
            AppIconManager.applyToWindow(window)
        }

        GrimoireWindowFrame(
            window = window,
            windowState = mainWindowState,
            minWidth = 640.dp,
            minHeight = 480.dp
        ) {
            App(
                applicationScope = this@application,
                window = window,
                windowState = mainWindowState,
                onCloseRequest = exitGuard::requestExit,
                onTitleChange = { mainWindowTitle = it },
                onOpenEntityPopout = handleOpenEntityPopout,
                onOpenSpellPopout = handleOpenSpellPopout,
                onOpenItemPopout = handleOpenItemPopout,
                onOpenComparisonPopout = handleOpenComparisonPopout
            )
        }
        ExitDialog(exitGuard, window)
    }

    for (entry in openEntityWindows) {
        key(entry.request) {
            val entityState = rememberWindowState(width = 750.dp, height = 580.dp)
            val campaignName = if (entry.request.projectPath.isNotBlank()) {
                File(entry.request.projectPath).name
            } else strings.common.global
            val entityTitle = strings.entities.windowTitle(entry.request.entityName, campaignName)

            Window(
                onCloseRequest = { openEntityWindows.removeAll { it.request == entry.request } },
                title = entityTitle,
                state = entityState,
                undecorated = true,
                icon = appIcon,
            ) {
                LaunchedEffect(window) {
                    AppIconManager.applyToWindow(window)
                }

                GrimoireTheme {
                    GrimoireWindowFrame(
                        window = window,
                        windowState = entityState,
                        focusTrigger = entry.focusTrigger,
                        minWidth = 400.dp,
                        minHeight = 300.dp
                    ) {
                        de.luca.dungeon_master_manager.ui.EntityPopoutScreen(
                            request = entry.request,
                            window = window,
                            windowState = entityState,
                            title = entityTitle,
                            onClose = { openEntityWindows.removeAll { it.request == entry.request } },
                            onOpenEntityPopout = handleOpenEntityPopout,
                            onOpenFileInMain = { file ->
                                de.luca.dungeon_master_manager.data.GlobalFileOpener.openFile(file)
                                mainWindowState.isMinimized = false
                            }
                        )
                    }
                }
            }
        }
    }

    for (entry in openSpellWindows) {
        key(entry.request) {
            val spellState = rememberWindowState(width = 620.dp, height = 560.dp)
            val campaignName = if (entry.request.projectPath.isNotBlank()) {
                File(entry.request.projectPath).name
            } else strings.common.global
            val spellTitle = strings.spells.windowTitle(entry.request.spellName, campaignName)

            Window(
                onCloseRequest = { openSpellWindows.removeAll { it.request == entry.request } },
                title = spellTitle,
                state = spellState,
                undecorated = true,
                icon = appIcon,
            ) {
                LaunchedEffect(window) {
                    AppIconManager.applyToWindow(window)
                }

                GrimoireTheme {
                    GrimoireWindowFrame(
                        window = window,
                        windowState = spellState,
                        focusTrigger = entry.focusTrigger,
                        minWidth = 380.dp,
                        minHeight = 300.dp
                    ) {
                        de.luca.dungeon_master_manager.ui.compendium.SpellPopoutScreen(
                            request = entry.request,
                            window = window,
                            windowState = spellState,
                            title = spellTitle,
                            onClose = { openSpellWindows.removeAll { it.request == entry.request } },
                        )
                    }
                }
            }
        }
    }

    for (entry in openItemWindows) {
        key(entry.request) {
            val itemState = rememberWindowState(width = 620.dp, height = 560.dp)
            val campaignName = if (entry.request.projectPath.isNotBlank()) {
                File(entry.request.projectPath).name
            } else strings.common.global
            val itemTitle = strings.items.windowTitle(entry.request.itemName, campaignName)

            Window(
                onCloseRequest = { openItemWindows.removeAll { it.request == entry.request } },
                title = itemTitle,
                state = itemState,
                undecorated = true,
                icon = appIcon,
            ) {
                LaunchedEffect(window) {
                    AppIconManager.applyToWindow(window)
                }

                GrimoireTheme {
                    GrimoireWindowFrame(
                        window = window,
                        windowState = itemState,
                        focusTrigger = entry.focusTrigger,
                        minWidth = 380.dp,
                        minHeight = 300.dp
                    ) {
                        de.luca.dungeon_master_manager.ui.compendium.ItemPopoutScreen(
                            request = entry.request,
                            window = window,
                            windowState = itemState,
                            title = itemTitle,
                            onClose = { openItemWindows.removeAll { it.request == entry.request } },
                        )
                    }
                }
            }
        }
    }

    for (entry in openComparisonWindows) {
        key(entry.request.windowId) {
            val cmpState = rememberWindowState(width = 1080.dp, height = 760.dp)
            val campaignName = if (entry.request.projectPath.isNotBlank()) {
                File(entry.request.projectPath).name
            } else strings.common.global
            val kindLabel = when (entry.request.kind) {
                de.luca.dungeon_master_manager.data.compendium.CompendiumCompareKind.ITEM -> strings.items.items
                de.luca.dungeon_master_manager.data.compendium.CompendiumCompareKind.SPELL -> strings.spells.spells
            }
            val cmpTitle = strings.compendium.comparisonWindowTitle(kindLabel, campaignName)

            Window(
                onCloseRequest = { openComparisonWindows.removeAll { it.request.windowId == entry.request.windowId } },
                title = cmpTitle,
                state = cmpState,
                undecorated = true,
                icon = appIcon,
            ) {
                LaunchedEffect(window) {
                    AppIconManager.applyToWindow(window)
                }

                GrimoireTheme {
                    GrimoireWindowFrame(
                        window = window,
                        windowState = cmpState,
                        focusTrigger = entry.focusTrigger,
                        minWidth = 680.dp,
                        minHeight = 480.dp,
                    ) {
                        de.luca.dungeon_master_manager.ui.compendium.ComparisonPopoutScreen(
                            request = entry.request,
                            window = window,
                            windowState = cmpState,
                            title = cmpTitle,
                            onClose = { openComparisonWindows.removeAll { it.request.windowId == entry.request.windowId } },
                            onOpenItemPopout = handleOpenItemPopout,
                            onOpenSpellPopout = handleOpenSpellPopout,
                        )
                    }
                }
            }
        }
    }

    fighterRequest?.let { request ->
        val reinforcementsState = rememberWindowState(width = 620.dp, height = 640.dp)
        Window(
            onCloseRequest = { fighterRequest = null },
            title = strings.fight.reinforcementsTitle,
            state = reinforcementsState,
            undecorated = true,
            icon = appIcon,
        ) {
            LaunchedEffect(window) {
                AppIconManager.applyToWindow(window)
            }

            GrimoireTheme {
                GrimoireWindowFrame(
                    window = window,
                    windowState = reinforcementsState,
                    focusTrigger = fighterFocusTrigger,
                    minWidth = 420.dp,
                    minHeight = 400.dp
                ) {
                    ReinforcementsScreen(
                        request = request,
                        onClose = { fighterRequest = null },
                        onAdd = { fight, sheetOf ->
                            fighterRequest = null
                            exitScope.launch { sendReinforcements(fight.withSheetValues(sheetOf)) }
                        },
                        window = window,
                        windowState = reinforcementsState
                    )
                }
            }
        }
    }

    preparedFightsRequest?.let { request ->
        val preparedState = rememberWindowState(width = 620.dp, height = 640.dp)
        Window(
            onCloseRequest = { preparedFightsRequest = null },
            title = strings.fight.preparedFightsTitle,
            state = preparedState,
            undecorated = true,
            icon = appIcon,
        ) {
            LaunchedEffect(window) {
                AppIconManager.applyToWindow(window)
            }

            GrimoireTheme {
                GrimoireWindowFrame(
                    window = window,
                    windowState = preparedState,
                    focusTrigger = preparedFightsFocusTrigger,
                    minWidth = 420.dp,
                    minHeight = 400.dp
                ) {
                    PreparedFightsScreen(
                        request = request,
                        onClose = { preparedFightsRequest = null },
                        onStart = { fight, sheetOf ->
                            preparedFightsRequest = null
                            exitScope.launch { startFight(fight.withSheetValues(sheetOf)) }
                        },
                        window = window,
                        windowState = preparedState
                    )
                }
            }
        }
    }

    follow.request?.let { request ->
        val followState = rememberWindowState(width = 750.dp, height = 580.dp)
        val campaignName = if (request.projectPath.isNotBlank()) {
            File(request.projectPath).name
        } else strings.common.global
        val followTitle = strings.entities.onTurn(strings.entities.windowTitle(request.entityName, campaignName))

        Window(
            onCloseRequest = follow::close,
            title = followTitle,
            state = followState,
            undecorated = true,
            icon = appIcon,
        ) {
            LaunchedEffect(window) {
                AppIconManager.applyToWindow(window)
            }

            GrimoireTheme {
                GrimoireWindowFrame(
                    window = window,
                    windowState = followState,
                    focusTrigger = follow.focusTrigger,
                    minWidth = 400.dp,
                    minHeight = 300.dp
                ) {
                    key(request) {
                        de.luca.dungeon_master_manager.ui.EntityPopoutScreen(
                            request = request,
                            window = window,
                            windowState = followState,
                            title = followTitle,
                            initialTab = follow.tab,
                            onTabChange = { follow.tab = it },
                            onDialogChange = follow::onDialogChange,
                            onClose = follow::close,
                            onOpenEntityPopout = handleOpenEntityPopout,
                            onOpenFileInMain = { file ->
                                de.luca.dungeon_master_manager.data.GlobalFileOpener.openFile(file)
                                mainWindowState.isMinimized = false
                            }
                        )
                    }
                }
            }
        }
    }
}
}
