package de.luca.dungeon_master_manager.i18n

import de.luca.dungeon_master_manager.data.compendium.AbilityScaling
import de.luca.dungeon_master_manager.data.compendium.DamageType
import de.luca.dungeon_master_manager.data.compendium.ItemCategory
import de.luca.dungeon_master_manager.data.compendium.ItemCurrency
import de.luca.dungeon_master_manager.data.compendium.ItemRarity
import de.luca.dungeon_master_manager.data.compendium.SpellSchool
import java.util.Locale

/** A name with an explanation, for example of a command or a file type. */
data class LabeledText(val title: String, val description: String)

/**
 * All texts of the app. Each language implements this completely, so a missing translation does not compile.
 * Names of folders and values stored in files or the database are not texts and must not come from here.
 */
interface Strings {
    val locale: Locale
    /** Patterns for java.time and SimpleDateFormat. */
    val datePattern: String
    val dateTimePattern: String

    val common: CommonStrings
    val errors: ErrorStrings
    val settings: SettingsStrings
    val shortcuts: ShortcutStrings
    val launcher: LauncherStrings
    val decor: DecorStrings
    val files: FileStrings
    val editor: EditorStrings
    val entities: EntityStrings
    val map: MapStrings
    val finder: SearchStrings
    val fight: FightStrings
    val pdf: PdfStrings
    val damage: DamageStrings
    val compendium: CompendiumStrings
    val spells: SpellStrings
    val items: ItemStrings
    val world: WorldStrings
}

interface WorldStrings {
    val buttonLabel: String
    val dialogTitle: String
    val preset: String
    val saveAsPreset: String
    val tabGeneral: String
    val tabCurrencies: String
    val tabDamageTypes: String
    val tabSpells: String
    val tabItems: String
    val tabEntities: String
    val accentColor: String
    val resetAccent: String
    val customAccentPicker: String
    val units: String
    val weightUnit: String
    val distanceUnit: String
    val enabledGlobalPacks: String
    val addNameHint: String
    val spellMenuLabel: String
    val currencies: String
    val currencyPresets: String
    val currencyName: String
    val currencyShort: String
    val currencyBase: String
    val currencyDefault: String
    val currencyAllowDecimals: String
    val currencyModeRelative: String
    val currencyModeDirect: String
    val currencyFactor: String
    val addCurrency: String
    val conversionChain: String
    val conversionCalculator: String
    val autoNormalizeCosts: String
    val autoNormalizeCostsHint: String
    val itemCategories: String
    val itemRarities: String
    val weaponProperties: String
    val zeroLevelLabel: String
    val defaultClasses: String
    val hasWeaponStats: String
    val hasArmorStats: String
}

interface CommonStrings {
    val cancel: String
    val close: String
    val delete: String
    val edit: String
    val save: String
    val create: String
    val open: String
    val rename: String
    val move: String
    val clear: String
    val retry: String
    val done: String
    val search: String
    val searchHint: String
    val settings: String
    val name: String
    val project: String
    val global: String
    val marker: String
    val projectRoot: String
    val openAsWindow: String
    val collapse: String
    val expand: String
    val loading: String
    val loadingPortrait: String
    val noPortrait: String
    fun notesFile(fileName: String): String
    val clickToOpen: String
    fun andMore(count: Int): String
    val openDropdown: String
    val noElements: String
    val noSearchMatches: String
    val colorPicker: String
    val clickColorToChange: String
    val hexColor: String
    val copy: String
    val cut: String
    val paste: String
    val selectAll: String
}

interface ErrorStrings {
    val accessDenied: String
    val notFound: String
    val fileNotFound: String
    val notSupportedBySystem: String
    val programNotStarted: String
    val programMissing: String
    val programCannotOpenFiles: String
    fun couldNotOpen(fileName: String): String
    fun checkProgram(problem: String): String
    fun couldNotSave(fileName: String, reason: String): String
    fun lastChangesNotSaved(reason: String): String
    val unsavedChangesNotWritten: String
    val settingsNotSaved: String
    fun settingsNotRead(backupName: String): String
    val exitTitle: String
    val exitText: String
    val exitAnyway: String
}

interface SettingsStrings {
    val language: String
    val languageHint: String
    val followSystem: String
    val batterySaver: String
    val batterySaverHint: String
    val smoothScrolling: String
    val smoothScrollingHint: String
    val fontSize: String
    val fontSizeHint: String
    val shortcuts: String
    val shortcutsHint: String
    fun shortcutsOfScope(scope: String): String
    val pressKeys: String
    val change: String
    val clearShortcut: String
    val reset: String
    val unbound: String
    val conflictTitle: String
    fun conflictText(shortcut: String, scope: String, action: String): String
    fun conflictQuestion(action: String): String
    val reassign: String
}

interface ShortcutStrings {
    fun keyName(key: String): String
    val globalScope: LabeledText
    val editorScope: LabeledText
    val explorerScope: LabeledText
    val mapScope: LabeledText
    val searchFiles: LabeledText
    val toggleExplorer: LabeledText
    val closeTab: LabeledText
    val nextTab: LabeledText
    val prevTab: LabeledText
    val openSettings: LabeledText
    val openEntities: LabeledText
    val openSpells: LabeledText
    val openItems: LabeledText
    val newFile: LabeledText
    val saveFile: LabeledText
    val formatBold: LabeledText
    val formatItalic: LabeledText
    val toggleFog: LabeledText
    val fogReveal: LabeledText
    val fogHide: LabeledText
    val fogSwitchShape: LabeledText
    val fogUndo: LabeledText
    val fogRedo: LabeledText
    val playerPreview: LabeledText
}

interface LauncherStrings {
    val selectCampaign: String
    val newCampaign: String
    val campaignName: String
    fun recordedOn(date: String): String
    val noCampaigns: String
    val noCampaignsHint: String
    val deleteCampaign: String
    fun deleteQuestion(name: String): String
    val dismiss: String
    val nameEmpty: String
    val nameInvalidChars: String
    val nameStartsWithDot: String
    fun alreadyExists(name: String): String
    fun notFullyDeleted(name: String): String
    fun couldNotRead(name: String): String
    val starterChapter: String
}

interface DecorStrings {
    val warTable: String
    val quill: String
    val dice: String
    val coins: String
    val ancientCoins: String
    val waxSeal: String
    val compass: String
    val furPelt: String
}

interface FileStrings {
    val explorerTitle: String
    val showExplorer: String
    val hideExplorer: String
    val backToCampaigns: String
    val closeTab: String
    val searchFiles: String
    val dropInProjectRoot: String
    val noTabOpen: String
    val noTabOpenHint: String
    val openFromSidebar: String
    fun couldNotRead(fileName: String, reason: String): String
    fun format(details: String): String
    val notEditable: String
    val openInDefaultApp: String
    val showFolder: String
    val newFileMenu: String
    val newFolderMenu: String
    val newFile: String
    val newFolder: String
    val file: String
    val folder: String
    val fileName: String
    val folderName: String
    val fileType: String
    val destinationFolder: String
    val createInFolder: String
    val exampleMarkdown: String
    val exampleMap: String
    val exampleText: String
    val exampleJson: String
    val exampleOther: String
    val exampleFolders: String
    val folderNamePlaceholder: String
    val willCreate: String
    val createFile: String
    val createFolder: String
    val renameFile: String
    val renameFolder: String
    fun newName(name: String): String
    val moveFile: String
    val moveFolder: String
    fun moveTo(name: String): String
    val deleteFile: String
    fun deleteQuestion(name: String): String
    val conflictTitle: String
    fun conflictText(folder: String, fileName: String): String
    val conflictQuestion: String
    fun applyToRemaining(count: Int): String
    val overwrite: String
    val skip: String
    fun closedBecauseMissing(names: String): String
    fun fileExists(name: String): String
    fun folderExists(name: String): String
    fun nameTaken(name: String): String
    fun fileCreated(name: String): String
    fun folderCreated(name: String): String
    val fileNotCreated: String
    val folderNotCreated: String
    fun couldNotCreateFolder(name: String): String
    fun notFullyDeleted(name: String): String
    val deleteFailed: String
    fun couldNotRename(name: String): String
    val renameFailed: String
    val moveFailed: String
    val cannotMoveFolderIntoSelf: String
    val folderIconNotSaved: String
    fun defaultIconsApplied(count: Int): String
    val defaultIconsNoneNeeded: String
    val changeFolderIcon: String
    val chooseFolderIconTitle: String
    val emojiTab: String
    val iconsTab: String
    val customIconLabel: String
    val customIconHint: String
    val resetDefaultIcon: String
    val applyDndDefaults: String
    val applyDndDefaultsWarning: String
    val foldersNotImported: String
    val hiddenFilesNotImported: String
    val nothingToImport: String
    fun importFailed(names: String): String
    fun imported(count: Int): String
    fun skippedOnImport(folders: Int, systemFiles: Int): String
    val markdownType: LabeledText
    val mapType: LabeledText
    val textType: LabeledText
    val jsonType: LabeledText
}

interface EditorStrings {
    val headingButton: String
    val entityButton: String
    val imageButton: String
    val timeline: String
    val timelineTitle: String
    val toggleTimeline: String
    val showTimeline: String
    val hideTimeline: String
    val noHeadings: String
    val noHeadingsHint: String
    val bold: String
    val italic: String
    val underline: String
    val insertImage: String
    fun openEntity(name: String): String
    fun imageNotFound(path: String): String
    val clickOrCtrlClick: String
    val ctrlClick: String
    fun textSize(lines: Int, chars: Int): String
    val copyAll: String
    val copied: String
    val linkImage: String
    val filterImages: String
    val importButton: String
    val noImagesInProject: String
    val importExternalImage: String
    fun noMatchingImages(query: String): String
    val linkTitle: String
    val linkTitleHint: String
    val insert: String
    val selectImage: String
    fun imageMissing(path: String): String
    fun imageNotLoaded(fileName: String): String
    fun optimizing(percent: Int): String
    val fit: String
    val center: String
}

interface EntityStrings {
    fun typeName(type: String): String
    val entity: String
    val unknownEntity: String
    val entities: String
    val dialogTitle: String
    val listView: String
    val galleryView: String
    val projectEntities: String
    val globalEntities: String
    val globalEntity: String
    val none: String
    val searchHint: String
    val noMatchingEntities: String
    val createEntity: String
    val deleteEntity: String
    fun deleteQuestion(name: String): String
    val copyToCampaign: String
    val copyToGlobal: String
    val noteBadge: String
    fun editorTitle(isNew: Boolean, isGlobal: Boolean): String
    val type: String
    val color: String
    val portrait: String
    val imagePreview: String
    val noImage: String
    val selectImage: String
    val changeImage: String
    val removeImage: String
    val selectImageTitle: String
    val notes: String
    val noFileSelected: String
    val browse: String
    val selectNotesFile: String
    fun createTemplateIn(folder: String): String
    val importMarkdown: String
    val selectMarkdownTitle: String
    val noMarkdownFiles: String
    val unnamed: String
    fun notFound(name: String): String
    val notesTab: String
    val portraitTab: String
    fun notesNotRead(reason: String): String
    val noNotes: String
    val createNotes: String
    val linkNotes: String
    val noPortraitSet: String
    val addImage: String
    fun windowTitle(name: String, campaign: String): String
    fun onTurn(title: String): String
    fun notesTemplate(name: String): String
    val imageNotImported: String
    val notesNotCreated: String
    fun fileNotImported(name: String): String
    fun notCreated(name: String): String
    fun changesNotSaved(name: String): String
    val notFullyDeleted: String
    fun markersNotRemoved(maps: String): String
    val pdfNotUnlinked: String
    fun notCopied(name: String): String
    fun copiedToGlobal(name: String): String
    fun copiedToCampaign(name: String): String
    val backlinksTab: String
    fun backlinksTabCount(count: Int): String
    val noBacklinks: String
    val noBacklinksHint: String
    val backlinksNotesGroup: String
    val backlinksMapsGroup: String
    val backlinksPdfsGroup: String
    fun backlinkPinLocation(page: Int): String
    val refreshBacklinks: String
}

interface MapStrings {
    val damaged: String
    fun imageNotFound(path: String): String
    val selectOtherImage: String
    val selectMapImage: String
    val noImages: String
    val imageLoadFailed: String
    fun optimizing(percent: Int): String
    val openMarkerList: String
    fun markers(count: Int): String
    val exitPreview: String
    val clickMapToPlace: String
    val addPin: String
    val addPinHere: String
    val planFightHere: String
    val fogOn: String
    val fogOff: String
    val previewAsPlayer: String
    val hiddenBadge: String
    val clickToEdit: String
    val newMarker: String
    val editMarker: String
    val saveMarker: String
    val linkToEntity: String
    val plannedFight: String
    val hidden: String
    val searchEntity: String
    val searchFight: String
    val markerTitle: String
    val notesOptional: String
    val markerColor: String
    val markerIcon: String
    val selectMarkerIcon: String
    val addIcon: String
    val openIconFolder: String
    val reloadIcons: String
    val openEntity: String
    val showNotes: String
    val hideNotes: String
    val notesNotRead: String
    val filterAll: String
    val pins: String
    val fights: String
    val notOnThisMap: String
    val place: String
    val planFight: String
    val sortVisibleFirst: String
    val sortNameAscending: String
    val sortNameDescending: String
    val sortVisibleShort: String
    val sortOrder: String
    val customPin: String
    val mapMarkers: String
    val showAllMarkers: String
    val hideAllMarkers: String
    val closeSidebar: String
    val searchMarkers: String
    val noMarkers: String
    val noMatchingMarkers: String
    fun showAllIn(category: String): String
    fun hideAllIn(category: String): String
    val showOnMap: String
    val hideOnMap: String
    val openPopout: String
    val reveal: String
    val hide: String
    val undoFog: String
    val redoFog: String
    val revealAll: String
    val coverAll: String
    val brushSize: String
    val brush: String
    val rectangle: String
    val coverQuestion: String
    val revealQuestion: String
    val fillWarning: String
    val notesButton: String
    val playerNotesButton: String
    val notesToolSelect: String
    val notesToolPen: String
    val notesToolHighlighter: String
    val notesToolArrow: String
    val notesToolShape: String
    val notesToolText: String
    val notesToolEraser: String
    val notesShapeCircle: String
    val notesShapeRectangle: String
    val notesDashed: String
    val notesShow: String
    val notesHide: String
    val notesUndo: String
    val notesRedo: String
    val notesClearAll: String
    val notesClearQuestion: String
    val notesClearWarning: String
    val notesExtendedCanvas: String
    val notesChangeColor: String
    val notesTextPlaceholder: String
    val notesPlayerTextPlaceholder: String
    val notesPromoteToDm: String
    fun notesPromotedSuccess(count: Int): String
    val notesAlreadyPromoted: String
    val notesThicknessThin: String
    val notesThicknessMedium: String
    val notesThicknessThick: String
    val notesThicknessBold: String
    val notesSizeSmall: String
    val notesSizeMedium: String
    val notesSizeLarge: String
    val pingTool: String
    val pingHint: String
    val rulerTool: String
    val calibrateScale: String
    val calibratingPrompt: String
    val clearScale: String
    val scaleDialogTitle: String
    val scaleDistanceLabel: String
    val scaleUnitLabel: String
    val scaleSquaresShort: String
    fun scaleUncalibratedPercent(pct: Int): String
    val scaleSaved: String
    val rulerHint: String
    fun clearRulers(count: Int): String
    val exportPng: String
    val exportPlayerView: String
    val exportDmView: String
    val exportDialogTitle: String
    fun exportSuccess(fileName: String): String
    val exportFailed: String
}

interface SearchStrings {
    val hint: String
    val all: String
    val noResults: String
    val createNote: String
    val openEntity: String
    val openSpell: String
    val openItem: String
    val execute: String
    val zoomToMarker: String
    val jumpToHeading: String
    val openAtPlace: String
    val openInTab: String
    val popout: String
    val fileManager: String
    val copyPath: String
    val insertLink: String
    val defaultApp: String
    val noPreview: String
    val sectionPreview: String
    val preview: String
    fun entityType(type: String): String
    val unknownType: String
    fun linkedNote(path: String): String
    val noLinkedNote: String
    fun headingLevel(level: Int, hashes: String, fileName: String): String
    val enterOpensHeading: String
    val mapInfo: String
    val mapMarker: String
    val enterOpensMarker: String
    val mapNote: String
    val mapNoteBadge: String
    val zoomToNote: String
    val enterOpensMapNote: String
    val pathNotCopied: String
    fun pathCopied(path: String): String
    val linkNotCopied: String
    fun linkCopied(link: String): String
    fun page(number: Int): String
    fun mapFile(fileName: String): String
    fun activeTab(scope: String): String
    fun createNoteNamed(fileName: String): String
    val createNoteHint: String
    val commandNewNote: LabeledText
    val commandNewMap: LabeledText
    val commandStartFight: LabeledText
    val commandFileManager: LabeledText
    val commandSettings: LabeledText
    val commandBatterySaver: LabeledText
    val commandOpenSpells: LabeledText
    val commandOpenItems: LabeledText
    val commandOpenWorldSettings: LabeledText
}

interface FightStrings {
    val start: String
    val dialogTitle: String
    val name: String
    val search: String
    val global: String
    val noEntities: String
    val noMatches: String
    val fewer: String
    val more: String
    fun selected(count: Int): String
    val sent: String
    val notSent: String
    val waiting: String
    val maxHp: String
    val armorClass: String
    fun stats(maxHp: Long?, armorClass: Long?): String
    val notes: String
    val prepared: String
    val load: String
    val deleteQuestion: String
    val overwriteQuestion: String
    val discardQuestion: String
    val saveEncounter: String
    val encountersNotSaved: String
    fun encounterSaved(name: String): String
    fun missing(names: String): String
    fun encountersNotRead(backup: String): String
    val currentHp: String
    val dead: String
    val fallen: String
    val participants: String
    val logNotes: String
    val resultNotSaved: String
    val updateNeeded: String
    fun hpNow(hp: Long, maxHp: Long?): String
    fun rounds(count: Int): String
    fun logWritten(name: String, path: String): String
    fun resultSaved(name: String): String
    fun outcomesMissing(names: String): String
    fun campaignMissing(name: String): String
    fun startedDead(names: String): String
    val encounterGone: String
    val rename: String
    val open: String
    val saveAndPlace: String
    fun foughtOn(date: String): String
    val again: String
    val markPlanned: String
    val finishedNotSaved: String
    val characterTeam: String
    val enemyTeam: String
    fun teamName(number: Int): String
    val addTeam: String
    val teamNameLabel: String
    val teamColor: String
    val deleteTeam: String
    val fightersTab: String
    val preparedTab: String
    fun inTeams(count: Int): String
    val emptyTeam: String
    fun moveTo(team: String): String
    fun moveOneTo(team: String): String
    val remove: String
    val teamsTab: String
    val saveTeam: String
    val addSavedTeam: String
    val noSavedTeams: String
    val teamsNotSaved: String
    fun teamsNotRead(backup: String): String
    val whatHappened: String
    fun roundNumber(round: Int): String
    fun damageTaken(amount: Int): String
    fun healed(amount: Int): String
    fun conditionAdded(name: String, turns: Int?): String
    fun conditionRemoved(name: String): String
    fun joined(name: String): String
    fun left(name: String): String
    val summary: String
    fun fellInRound(rounds: String): String
    fun hits(count: Int): String
    fun damageDealt(amount: Int, hits: Int, maxHit: Int): String
    fun defeatedCount(count: Int): String
    fun healingGiven(amount: Int): String
    fun tempHp(amount: Int): String
    val tempHpCleared: String
    fun absorbedByTempHp(amount: Int): String
    fun overkill(amount: Int): String
    fun revived(amount: Int?, cause: String?): String
    fun revivedInRound(rounds: String): String
    fun deathSave(isSuccess: Boolean, count: Int): String
    fun deathSavesSummary(successes: Int, failures: Int, isStable: Boolean, isDead: Boolean): String
    fun statChanged(stat: String, old: Int?, new: Int?): String
    fun conditionExpired(name: String): String
    fun conditionsSummary(names: String): String
    fun inGameDuration(rounds: Int): String
    fun totalDamage(amount: Int): String
    fun totalHealing(amount: Int): String
    fun biggestHit(amount: Int, actor: String): String
    fun teamTotals(dealt: Int, taken: Int): String
    val reinforcementsTitle: String
    val campaign: String
    val group: String
    val automaticGroup: String
    val addFighters: String
    val reinforcementsSent: String
    val reinforcementsNotSent: String
    val reinforcementsWaiting: String
    val preparedFightsTitle: String
    val present: String
    val noPrepared: String
    val joinsLater: String
    fun selectedAndWaiting(count: Int, waiting: Int): String
}

interface PdfStrings {
    val noFields: String
    val encrypted: String
    val signed: String
    val xfaForm: String
    val tooLarge: String
    val writeProtected: String
    val passwordProtected: String
    fun fieldMissing(name: String): String
    fun fileNotFound(path: String): String
    fun notRead(reason: String): String
    val pageWidth: String
    val wholePage: String
    val openExternally: String
    val more: String
    val openWith: String
    val takeOverCopyMenu: String
    val versionsMenu: String
    fun fieldOutdated(name: String): String
    fun fieldCalculated(name: String): String
    fun fieldNotEditable(name: String): String
    fun fieldMultiline(name: String): String
    val hintOutdated: String
    val hintCalculated: String
    val hintEdit: String
    val emptyOption: String
    fun unsupportedChars(chars: String): String
    fun tooLong(maxLength: Int): String
    val selectPdf: String
    fun notAPdf(fileName: String): String
    fun notLinked(reason: String): String
    val linkOther: String
    val unlink: String
    val noneLinked: String
    val link: String
    val enlarge: String
    fun charactersSaved(count: Int): String
    val discardChanges: String
    val openWithHint: String
    val systemDefault: String
    val otherProgram: String
    val selectProgram: String
    fun copyNotRead(reason: String): String
    val takeOverCopy: String
    val searchingDownloads: String
    fun noCopyFound(fileName: String): String
    val copyHasNoFields: String
    fun copyLacksFields(missing: Int, total: Int): String
    val now: String
    val copy: String
    val version: String
    val chooseFile: String
    val chooseOtherFile: String
    val takeOver: String
    val labelBeforeCopy: String
    val copyTakenOver: String
    val versions: String
    val versionsHint: String
    val saved: String
    val savedAutomatically: String
    val versionNameHint: String
    val saveVersion: String
    val noVersions: String
    val compare: String
    val restore: String
    val labelBeforeRestoring: String
    fun versionRestored(date: String): String
    val deleteQuestion: String
    val noDifferences: String
    fun differences(before: String, after: String): String
    val emptyValue: String
    fun moreDifferences(fields: Int, calculated: Int): String
    fun notReplaced(reason: String): String
    val versionFolderNotCreated: String
    val spellSlots: String
    fun hitPoints(value: String): String
    fun armorClass(value: Int): String
    fun temporary(value: Int): String
    fun slotLevel(level: Int): String
    fun useSlot(level: Int): String
    fun regainSlot(level: Int): String
    val linksSidebarTitle: String
    fun linksButton(count: Int): String
    val noLinks: String
    val noLinksHint: String
    val autoHighlightEntities: String
    val autoHighlightHint: String
    val autoDetectedSection: String
    val formLinksSection: String
    val deletedEntity: String
    val removeLinkKeepText: String
    val createAndLinkEntity: String
    fun createEntityNamed(name: String): String
    val updateRenamedLinks: String
    fun linkHoverHint(name: String, type: String): String
    fun deletedLinkHoverHint(label: String): String
    val recreateEntity: String
    val linkEntityToolbar: String
    val addPin: String
    val addPinHere: String
    val pinPlaceHint: String
    val showPins: String
    val hidePins: String
    val pinsSection: String
    val newPinTitle: String
    val editPinTitle: String
    val pinNoteLabel: String
    val pinTitleLabel: String
    val editPin: String
    val deletePin: String
    val pinNotSaved: String
    val pinNoLink: String
}

interface DamageStrings {
    val dieLetter: String
    fun typeName(type: DamageType): String
    fun scalingName(scaling: AbilityScaling): String
    val rollDamage: String
    val criticalHit: String
    val reroll: String
    val total: String
    fun minAvgMax(min: Int, avg: String, max: Int): String
    val addComponent: String
    val quickInputHint: String
    val applyQuickInput: String
    val invalidExpression: String
    val diceCount: String
    val dieSides: String
    val flatBonus: String
    val damageType: String
    val customTypeName: String
    val conditionOptional: String
    val conditionHint: String
    val abilityScaling: String
    val noDamageConfigured: String
    val removeComponent: String
}

interface CompendiumStrings {
    val all: String
    val campaign: String
    val global: String
    val splitView: String
    val listView: String
    val gridView: String
    val selectMode: String
    val doneSelecting: String
    fun exportSelected(count: Int): String
    val exportTitle: String
    val tabText: String
    val tabPdf: String
    val tabJson: String
    val formatDiscord: String
    val formatPlainText: String
    val formatMarkdown: String
    val copyToClipboard: String
    val copiedToClipboard: String
    val pdfLayoutHandout: String
    val pdfLayout2x2: String
    val pdfLayout3x3: String
    val printerFriendly: String
    val parchmentStyle: String
    val savePdf: String
    val saveJson: String
    fun exportedTo(fileName: String): String
    val resetFilters: String
    val favoritesOnly: String
    val favorite: String
    val duplicate: String
    val copyToCampaign: String
    val copyToGlobal: String
    val export: String
    val noMatches: String
    val sortLabel: String
    val importButton: String
    val importTitle: String
    val importPasteHint: String
    val importChooseFile: String
    val importConfirm: String
    val importStrategySkip: String
    val importStrategyOverwrite: String
    val importStrategyKeepBoth: String
    fun importPreviewSummary(valid: Int, duplicates: Int, errors: Int): String
    fun importDone(inserted: Int, updated: Int, skipped: Int): String
    val createAsEntity: String
    fun entityCreatedFromItem(name: String): String
    val includeSource: String
    val columnStats: String
    val columnFlags: String
    val copyForDiscord: String
    val copyAsMarkdown: String
    val compareToggle: String
    val compareAdd: String
    val compareRemove: String
    fun compareListCount(count: Int): String
    val clearCompareList: String
    val compareNow: String
    val compareAddMinHint: String
    val addEntryToCompare: String
    val similarSuggestions: String
    val onlyDifferences: String
    val baseline: String
    val evalBetterWorse: String
    val evalNeutral: String
    val jumpToSection: String
    val copyAsMarkdownTable: String
    val syncWithCompareList: String
    val dexModifier: String
    val openCompareAsWindow: String
    fun comparisonWindowTitle(kindLabel: String, campaign: String): String
    val exportPdf: String
    val filters: String
    val presets: String
    val savePreset: String
    val savePresetTitle: String
    val presetNameHint: String
    val noPresets: String
    val sources: String
    val noSource: String
    val damageTypes: String
    val damageRange: String
    val metricMin: String
    val metricAvg: String
    val metricMax: String
    val rangeFrom: String
    val rangeTo: String
    val priceRange: String
    val armorFilters: String
    val minAc: String
    val maxAc: String
    val maxStrength: String
    val weaponProperties: String
    val castingTimeFilter: String
    val levelRange: String
    val compareSelected: String
    val compareTitle: String
    val addCurrency: String
    val selectImage: String
    val pasteImage: String
    val removeImage: String
    val noClipboardImage: String
    val includeImages: String
    val unidentifiedMode: String
    val hidePrices: String
    val hidePotionEffects: String
    val unidentifiedCoverName: String
    val unidentifiedCoverNameHint: String
    val hasImageOnly: String
    val tabEncrypted: String
    val tabPlainJson: String
    val copyEncryptedCode: String
    val saveEncryptedFile: String
    val encryptedExportHint: String
    val embedThumbnails: String
    fun encryptedPackageSummary(count: Int): String
}

interface SpellStrings {
    val spells: String
    val globalSpells: String
    val dialogTitle: String
    val newSpell: String
    val editSpell: String
    val searchHint: String
    val cantrip: String
    fun levelLabel(level: Int): String
    fun levelShort(level: Int): String
    fun schoolName(school: SpellSchool): String
    val school: String
    val level: String
    val castingTime: String
    val range: String
    val components: String
    val componentV: String
    val componentS: String
    val componentM: String
    val materialDetails: String
    val duration: String
    val concentration: String
    val concentrationShort: String
    val ritual: String
    val ritualShort: String
    val noVerbal: String
    val classes: String
    val classesHint: String
    val tags: String
    val tagsHint: String
    val attackOrSave: String
    val damageEffect: String
    val description: String
    val higherLevels: String
    val source: String
    val saveTarget: String
    val sortLevel: String
    val sortName: String
    val sortSchool: String
    val sortRecent: String
    val deleteTitle: String
    fun deleteQuestion(name: String): String
    val noSpells: String
    fun windowTitle(name: String, campaign: String): String
}

interface ItemStrings {
    val items: String
    val globalItems: String
    val dialogTitle: String
    val newItem: String
    val editItem: String
    val searchHint: String
    fun categoryName(category: ItemCategory): String
    fun rarityName(rarity: ItemRarity): String
    fun currencyName(currency: ItemCurrency): String
    val category: String
    val subCategory: String
    val rarity: String
    val magical: String
    val attunement: String
    val attunementRequirement: String
    val cost: String
    val currency: String
    val weightLb: String
    val tags: String
    val tagsHint: String
    val description: String
    val dmNotes: String
    val dmNotesHint: String
    val consumableEffect: String
    val descriptionAppearanceHint: String
    val hiddenEffectDescription: String
    val hiddenEffectDescriptionHint: String
    val includeDmNotes: String
    val source: String
    val weaponStats: String
    val enableWeaponStats: String
    val damage: String
    val versatileDamage: String
    val attackBonus: String
    val normalRange: String
    val longRange: String
    val properties: String
    val armorStats: String
    val enableArmorStats: String
    val baseAc: String
    val isAcBonus: String
    val addsDex: String
    val maxDexBonus: String
    val magicAcBonus: String
    val minStrength: String
    val stealthDisadvantage: String
    val stealthOk: String
    val armorClass: String
    val dexShort: String
    val sortName: String
    val sortCategory: String
    val sortCostAsc: String
    val sortCostDesc: String
    val sortWeight: String
    val sortRarity: String
    val sortRecent: String
    val deleteTitle: String
    fun deleteQuestion(name: String): String
    val noItems: String
    fun windowTitle(name: String, campaign: String): String
}
