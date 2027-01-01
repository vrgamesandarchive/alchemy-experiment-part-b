package chat.simplex.common.alchemyexperiment

import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import chat.simplex.res.*

actual val AeSerif: FontFamily = FontFamily(
  Font(MR.fonts.dejavuserif_regular.file),
  Font(MR.fonts.dejavuserif_bold.file, FontWeight.Bold),
)
actual val AeMono: FontFamily = FontFamily(Font(MR.fonts.dejavusansmono_regular.file))

@androidx.compose.runtime.Composable
actual fun rememberProtectScreenSetter(): (Boolean) -> Unit = { _ -> }
