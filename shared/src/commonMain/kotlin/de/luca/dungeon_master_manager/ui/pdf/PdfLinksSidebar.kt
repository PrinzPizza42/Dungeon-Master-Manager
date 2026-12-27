package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.PdfFieldEntityLink
import de.luca.dungeon_master_manager.data.PdfLayout
import de.luca.dungeon_master_manager.data.PdfPageEntityHit
import de.luca.dungeon_master_manager.data.PdfPin
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity

internal data class PdfSidebarLinkEntry(
    val pageIndex: Int,
    val fieldName: String,
    val link: PdfFieldEntityLink,
    val entity: Entity?
)

@Composable
internal fun PdfLinksSidebar(
    layout: PdfLayout,
    entities: List<Entity>,
    staticHits: List<PdfPageEntityHit>,
    autoHighlightEntities: Boolean,
    onJumpToField: (pageIndex: Int, fieldName: String) -> Unit,
    onOpenEntity: (Entity) -> Unit,
    onRemoveLink: (fieldName: String, link: PdfFieldEntityLink) -> Unit,
    onRecreateDeletedLink: (fieldName: String, link: PdfFieldEntityLink) -> Unit,
    onUpdateRenamedLinks: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    pins: List<PdfPin> = emptyList(),
    onJumpToPin: (PdfPin) -> Unit = {},
    onEditPin: (PdfPin) -> Unit = {},
    onDeletePin: (PdfPin) -> Unit = {}
) {
    val entitiesById = remember(entities) { entities.associateBy { it.id } }

    val entries = remember(layout, entitiesById) {
        val fieldToPage = HashMap<String, Int>()
        layout.pages.forEachIndexed { pageIndex, page ->
            for (widget in page.widgets) {
                fieldToPage.putIfAbsent(widget.fieldName, pageIndex)
            }
        }
        layout.entityLinks.entries.flatMap { (fieldName, links) ->
            val pageIndex = fieldToPage[fieldName] ?: 0
            links.map { link ->
                PdfSidebarLinkEntry(
                    pageIndex = pageIndex,
                    fieldName = fieldName,
                    link = link,
                    entity = entitiesById[link.entityId]
                )
            }
        }.sortedWith(compareBy({ it.pageIndex }, { it.fieldName }, { it.link.start }))
    }

    val hasRenamedLinks = remember(entries) {
        entries.any { it.entity != null && it.entity.name != it.link.label }
    }

    Column(
        modifier = modifier
            .width(250.dp)
            .fillMaxHeight()
            .background(GrimoireColors.Surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.pdf.linksSidebarTitle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = GrimoireColors.GoldPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = strings.common.close,
                    tint = GrimoireColors.ParchmentMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        GrimoireDivider()

        if (hasRenamedLinks) {
            OutlinedButton(
                onClick = onUpdateRenamedLinks,
                border = BorderStroke(1.dp, GrimoireColors.GoldPrimary),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = GrimoireColors.GoldPrimary.copy(alpha = 0.14f),
                    contentColor = GrimoireColors.GoldPrimary,
                    disabledContentColor = GrimoireColors.ParchmentDim
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(strings.pdf.updateRenamedLinks, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        if (entries.isEmpty() && pins.isEmpty() && (!autoHighlightEntities || staticHits.isEmpty())) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(strings.pdf.noLinks, fontSize = 12.sp, color = GrimoireColors.ParchmentLight)
                Text(strings.pdf.noLinksHint, fontSize = 11.sp, color = GrimoireColors.ParchmentMuted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                if (entries.isNotEmpty()) {
                    item(key = "section-form-links") {
                        SectionHeader(strings.pdf.formLinksSection)
                    }
                    items(
                        items = entries,
                        key = { "${it.pageIndex}::${it.fieldName}::${it.link.start}::${it.link.entityId}" }
                    ) { entry ->
                        val isDeleted = entry.entity == null
                        val dotColor = if (entry.entity != null) parseEntityColor(entry.entity.color) else GrimoireColors.CrimsonError
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToField(entry.pageIndex, entry.fieldName) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = entry.entity?.name ?: entry.link.label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isDeleted) GrimoireColors.CrimsonError else GrimoireColors.ParchmentLight,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isDeleted) {
                                        Text(
                                            text = strings.pdf.deletedEntity,
                                            fontSize = 9.sp,
                                            color = GrimoireColors.CrimsonError,
                                            modifier = Modifier
                                                .border(0.5.dp, GrimoireColors.CrimsonError, RoundedCornerShape(3.dp))
                                                .padding(horizontal = 3.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "S. ${entry.pageIndex + 1} · ${entry.fieldName}",
                                    fontSize = 10.sp,
                                    color = GrimoireColors.ParchmentMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (entry.entity != null) {
                                IconButton(
                                    onClick = { onOpenEntity(entry.entity) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInNew,
                                        contentDescription = entry.entity.name,
                                        tint = GrimoireColors.GoldPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = { onRemoveLink(entry.fieldName, entry.link) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = strings.pdf.removeLinkKeepText,
                                        tint = GrimoireColors.CrimsonError,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (pins.isNotEmpty()) {
                    item(key = "section-pins") {
                        SectionHeader(strings.pdf.pinsSection)
                    }
                    items(
                        items = pins.sortedWith(compareBy({ it.pageIndex }, { it.y })),
                        key = { "pin::${it.id}" }
                    ) { pin ->
                        val ent = pin.entityId?.let { entitiesById[it] }
                        val isDeleted = pin.entityId != null && ent == null
                        val dotColor = when {
                            isDeleted -> GrimoireColors.CrimsonError
                            ent != null -> parseEntityColor(ent.color)
                            pin.colorULong != null -> parseEntityColor(pin.colorULong)
                            else -> GrimoireColors.GoldPrimary
                        }
                        val displayTitle = pin.title.ifBlank { ent?.name ?: pin.note.ifBlank { strings.pdf.pinsSection } }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToPin(pin) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayTitle,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isDeleted) GrimoireColors.CrimsonError else GrimoireColors.ParchmentLight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "S. ${pin.pageIndex + 1}" + if (pin.note.isNotBlank()) " · ${pin.note.take(28)}" else "",
                                    fontSize = 10.sp,
                                    color = GrimoireColors.ParchmentMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (ent != null) {
                                IconButton(onClick = { onOpenEntity(ent) }, modifier = Modifier.size(24.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInNew,
                                        contentDescription = ent.name,
                                        tint = GrimoireColors.GoldPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            IconButton(onClick = { onDeletePin(pin) }, modifier = Modifier.size(24.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = strings.pdf.deletePin,
                                    tint = GrimoireColors.CrimsonError,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                if (autoHighlightEntities && staticHits.isNotEmpty()) {
                    item(key = "section-auto-detected") {
                        SectionHeader(strings.pdf.autoDetectedSection)
                    }
                    items(
                        items = staticHits,
                        key = { "auto::${it.pageIndex}::${it.start}::${it.entityId}" }
                    ) { hit ->
                        val ent = entitiesById[hit.entityId]
                        val dotColor = if (ent != null) parseEntityColor(ent.color) else GrimoireColors.ParchmentMuted
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToField(hit.pageIndex, "") }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ent?.name ?: hit.label,
                                    fontSize = 12.sp,
                                    color = GrimoireColors.ParchmentLight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "S. ${hit.pageIndex + 1}",
                                    fontSize = 10.sp,
                                    color = GrimoireColors.ParchmentMuted
                                )
                            }
                            if (ent != null) {
                                IconButton(onClick = { onOpenEntity(ent) }, modifier = Modifier.size(24.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInNew,
                                        contentDescription = ent.name,
                                        tint = GrimoireColors.GoldPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        color = GrimoireColors.ParchmentDim,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)
    )
}
