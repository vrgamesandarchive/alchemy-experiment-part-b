package chat.simplex.common.alchemyexperiment

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import chat.simplex.res.*

actual val AeSerif: FontFamily = FontFamily(
  Font(MR.fonts.dejavuserif_regular.fontResourceId),
  Font(MR.fonts.dejavuserif_bold.fontResourceId, FontWeight.Bold),
)
actual val AeMono: FontFamily = FontFamily(Font(MR.fonts.dejavusansmono_regular.fontResourceId))

@androidx.compose.runtime.Composable
actual fun rememberProtectScreenSetter(): (Boolean) -> Unit {
  val context = androidx.compose.ui.platform.LocalContext.current
  return { on ->
    val w = (context as? androidx.fragment.app.FragmentActivity)?.window
    if (on) w?.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
    else w?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
  }
}
