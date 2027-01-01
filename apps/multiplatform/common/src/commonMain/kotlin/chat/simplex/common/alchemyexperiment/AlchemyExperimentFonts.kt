package chat.simplex.common.alchemyexperiment

import androidx.compose.ui.text.font.FontFamily

/**
 * ALCHEMY EXPERIMENT fonts, used only on ALCHEMY EXPERIMENT's own screens.
 * DejaVu Serif (Bold = the logo lettering, Regular for body) and DejaVu Sans Mono for data lines.
 * DejaVu fonts 2.37, Bitstream Vera / DejaVu license: common/src/commonMain/resources/assets/licenses/DejaVu-fonts-LICENSE.txt (in the APK: assets/licenses/)
 */
expect val AeSerif: FontFamily
expect val AeMono: FontFamily

/** Turns the "Protect app screen" window flag on or off right away (Android only). */
@androidx.compose.runtime.Composable
expect fun rememberProtectScreenSetter(): (Boolean) -> Unit
