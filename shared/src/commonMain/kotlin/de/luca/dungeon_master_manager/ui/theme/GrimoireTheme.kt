package de.luca.dungeon_master_manager.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLocalization
import androidx.compose.ui.platform.PlatformLocalization
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.toHsv

data class CampaignAccentPalette(
    val primary: Color,
    val onPrimary: Color,
    val bright: Color,
    val muted: Color,
    val container: Color,
    val onContainer: Color,
    val border: Color,
) {
    companion object {
        val DefaultGold = CampaignAccentPalette(
            primary = GrimoireColors.GoldPrimary,
            onPrimary = GrimoireColors.Background,
            bright = GrimoireColors.GoldBright,
            muted = GrimoireColors.GoldMuted,
            container = GrimoireColors.GoldContainer,
            onContainer = GrimoireColors.OnGoldContainer,
            border = GrimoireColors.BorderBronze,
        )

        /**
         * Derives a dark-theme-safe accent palette from any user-chosen color by clamping
         * HSV value/saturation so text and borders always remain readable on dark backgrounds.
         */
        fun fromColor(base: Color): CampaignAccentPalette {
            val hsv = base.toHsv()
            val hue = hsv[0]
            val saturation = hsv[1]
            val value = hsv[2]
            val primaryVal = value.coerceIn(0.45f, 0.88f)
            val primarySat = saturation.coerceIn(0f, 0.85f)
            val primary = Color.hsv(hue, primarySat, primaryVal)
            val lPrimary = primary.luminance()
            val darkOnPrimary = GrimoireColors.Background
            val lDark = darkOnPrimary.luminance()
            val contrastDark = (maxOf(lPrimary, lDark) + 0.05f) / (minOf(lPrimary, lDark) + 0.05f)
            val contrastLight = (1.05f) / (lPrimary + 0.05f)
            val onPrimary = if (contrastDark >= contrastLight) darkOnPrimary else Color.White
            val bright = Color.hsv(hue, (primarySat * 0.85f).coerceIn(0f, 1f), (primaryVal + 0.14f).coerceIn(0.6f, 0.96f))
            val muted = Color.hsv(hue, (primarySat * 0.72f).coerceIn(0f, 1f), (primaryVal * 0.78f).coerceIn(0.38f, 0.72f))
            val container = Color.hsv(hue, (primarySat * 0.55f).coerceIn(0f, 1f), 0.22f)
            val onContainer = if (container.luminance() < 0.35f) bright else GrimoireColors.Background
            val border = Color.hsv(hue, (primarySat * 0.5f).coerceIn(0f, 1f), 0.42f)
            return CampaignAccentPalette(
                primary = primary,
                onPrimary = onPrimary,
                bright = bright,
                muted = muted,
                container = container,
                onContainer = onContainer,
                border = border,
            )
        }
    }
}

val LocalCampaignAccent = staticCompositionLocalOf { CampaignAccentPalette.DefaultGold }

val LocalFantasyFontFamily = staticCompositionLocalOf<FontFamily> {
    FontFamily.Serif
}

val GrimoireShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

/** Texts of the context menu that Compose adds to text fields. */
private object ContextMenuTexts : PlatformLocalization {
    override val copy get() = strings.common.copy
    override val cut get() = strings.common.cut
    override val paste get() = strings.common.paste
    override val selectAll get() = strings.common.selectAll
}

@Composable
fun GrimoireTheme(
    accentColor: Color? = null,
    content: @Composable () -> Unit
) {
    val fantasyFamily = getFantasyFontFamily()
    val typography = grimoireTypography()
    val accentPalette = accentColor?.let { CampaignAccentPalette.fromColor(it) } ?: CampaignAccentPalette.DefaultGold
    val colorScheme = if (accentColor != null) {
        GrimoireColorScheme.copy(
            primary = accentPalette.primary,
            onPrimary = accentPalette.onPrimary,
            primaryContainer = accentPalette.container,
            onPrimaryContainer = accentPalette.onContainer,
        )
    } else {
        GrimoireColorScheme
    }

    CompositionLocalProvider(
        LocalFantasyFontFamily provides fantasyFamily,
        LocalCampaignAccent provides accentPalette,
        LocalLocalization provides ContextMenuTexts
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = GrimoireShapes,
            content = content
        )
    }
}
