package de.luca.dungeon_master_manager.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.BacklinkSourceKind
import de.luca.dungeon_master_manager.data.EntityBacklink
import de.luca.dungeon_master_manager.data.EntityBacklinkScanner
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeonmastermanager.database.Entity

@Composable
fun EntityBacklinksTab(
    entity: Entity,
    isGlobal: Boolean,
    projectPath: String,
    entities: List<Entity>,
    onNavigate: (EntityBacklink) -> Unit,
    onCountLoaded: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var refreshKey by remember { mutableStateOf(0) }
    var isLoading by remember(entity.id) { mutableStateOf(true) }
    var backlinks by remember(entity.id) { mutableStateOf<List<EntityBacklink>>(emptyList()) }
    val entityNamesById = remember(entities) { entities.associate { it.id to it.name } }

    LaunchedEffect(entity.id, isGlobal, projectPath, refreshKey) {
        isLoading = true
        val found = EntityBacklinkScanner.findBacklinks(
            entityId = entity.id,
            projectPath = projectPath,
            isGlobal = isGlobal,
            entityNamesById = entityNamesById
        )
        backlinks = found
        onCountLoaded(found.size)
        isLoading = false
    }

    val noteLinks = remember(backlinks) { backlinks.filter { it.kind == BacklinkSourceKind.MARKDOWN } }
    val mapLinks = remember(backlinks) { backlinks.filter { it.kind == BacklinkSourceKind.MAP_MARKER || it.kind == BacklinkSourceKind.MAP_NOTE } }
    val pdfLinks = remember(backlinks) { backlinks.filter { it.kind == BacklinkSourceKind.PDF_FIELD || it.kind == BacklinkSourceKind.PDF_PIN } }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (isLoading) strings.entities.backlinksTab else strings.entities.backlinksTabCount(backlinks.size),
                style = MaterialTheme.typography.titleSmall,
                color = GrimoireColors.GoldPrimary
            )
            OutlinedButton(
                onClick = { refreshKey++ },
                border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = GrimoireColors.GoldPrimary,
                    disabledContentColor = GrimoireColors.ParchmentDim
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(strings.entities.refreshBacklinks, fontSize = 12.sp)
            }
        }

        when {
            isLoading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = GrimoireColors.GoldPrimary)
            }
            backlinks.isEmpty() -> Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
            ) {
                Text(strings.entities.noBacklinks, color = GrimoireColors.ParchmentLight, style = MaterialTheme.typography.bodyLarge)
                Text(strings.entities.noBacklinksHint, color = GrimoireColors.ParchmentMuted, fontSize = 12.sp)
            }
            else -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (noteLinks.isNotEmpty()) {
                    item(key = "hdr-notes") { BacklinkGroupHeader(strings.entities.backlinksNotesGroup) }
                    items(noteLinks, key = { it.id }) { item ->
                        BacklinkRow(item = item, onClick = { onNavigate(item) })
                    }
                }
                if (mapLinks.isNotEmpty()) {
                    item(key = "hdr-maps") { BacklinkGroupHeader(strings.entities.backlinksMapsGroup) }
                    items(mapLinks, key = { it.id }) { item ->
                        BacklinkRow(item = item, onClick = { onNavigate(item) })
                    }
                }
                if (pdfLinks.isNotEmpty()) {
                    item(key = "hdr-pdfs") { BacklinkGroupHeader(strings.entities.backlinksPdfsGroup) }
                    items(pdfLinks, key = { it.id }) { item ->
                        BacklinkRow(item = item, onClick = { onNavigate(item) })
                    }
                }
            }
        }
    }
}

@Composable
private fun BacklinkGroupHeader(title: String) {
    Text(
        text = title.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        color = GrimoireColors.GoldPrimary,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun BacklinkRow(item: EntityBacklink, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = GrimoireColors.SurfaceCard,
        border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.fileName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GrimoireColors.ParchmentLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = item.locationLabel,
                    fontSize = 11.sp,
                    color = GrimoireColors.GoldPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!item.snippet.isNullOrBlank()) {
                Text(
                    text = item.snippet,
                    fontSize = 12.sp,
                    color = GrimoireColors.ParchmentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
