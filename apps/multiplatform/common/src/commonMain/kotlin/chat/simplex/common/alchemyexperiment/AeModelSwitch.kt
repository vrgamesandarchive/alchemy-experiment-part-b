package chat.simplex.common.alchemyexperiment

import androidx.compose.foundation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import chat.simplex.common.platform.settings

/**
 * The in-chat modelSwitch list (M8, built-in list in M9). Only chat words are sent; nothing here runs modelSwitch itself.
 * The model list is built in: the pop-up opens straight to the buttons and nothing is sent first.
 */
object AeModelSwitch {
  /** Model names used only to show the modelSwitch name on the cards (see [displayName]). Not the pop-up list. */
  val MODELS: List<String> = listOf("qwen4-1", "qwen4-3", "inkling")

  /** The chat text sent for a pop-up choice ("hswap status", "hswap qwen4-1"). */
  fun command(word: String): String = "hswap $word"

  /**
   * M9: other names an agent may report for each modelSwitch name, used only to show the modelSwitch name on the cards.
   * ASSUMPTION (not verified against real replies): the model name the agent reports in /new and /context
   * contains the modelSwitch name or one of these. A name with no match is shown unchanged.
   */
  val ALIASES: Map<String, List<String>> = mapOf(
    "qwen4-1" to listOf("qwen4-strata-1"),
    "qwen4-3" to listOf("qwen4-strata-3"),
    "inkling" to emptyList(),
  )

  /** The modelSwitch name for a model name an agent reported, or [raw] unchanged when nothing matches. Null stays null. */
  fun displayName(raw: String?): String? {
    if (raw == null) return null
    val low = raw.lowercase()
    for (name in MODELS) {
      val keys = listOf(name) + (ALIASES[name] ?: emptyList())
      // a key matches as a whole token: qwen4-1 must not match qwen4-13 or xqwen4-1
      if (keys.any { k -> Regex("(?<![a-z0-9])" + Regex.escape(k) + "(?![0-9])").containsMatchIn(low) }) return name
    }
    return raw
  }
}


/**
 * Pre-alpha 417: the commands in the modelSwitch pop-up, saved on the phone. The user can add and remove commands.
 * Starting list: modelSwitch status plus every current modelSwitch seat (user decision 2026-12-30).
 * Any command in the list can be sent; there is no fixed allowlist any more.
 */
object ModelSwitchCommands {
  private const val KEY = "AlchemyExperimentModelSwitchCommands"
  private const val SEP = "\n"
  val version = mutableStateOf(0)

  val DEFAULT: List<String> = listOf(
    "hswap status",
    "hswap qwen4-1", "hswap qwen4-1-u", "hswap qwen4-1-v", "hswap qwen4-2", "hswap qwen4-2-u", "hswap qwen4-3", "hswap qwen4-3-u",
    "hswap glim1", "hswap glim1-v", "hswap glim1-t", "hswap glim2", "hswap chonk2", "hswap inklingv2-m", "hswap inklingv2-l",
  )

  /** Saved list text to commands. Null (never saved) gives the starting list. An empty saved list stays empty. */
  fun decode(saved: String?): List<String> =
    if (saved == null) DEFAULT else saved.split(SEP).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

  fun encode(list: List<String>): String = list.joinToString(SEP)

  /**
   * What the user typed, as a command: one line, "hswap " added in front if missing, lower case.
   * Null when it is empty or has characters an modelSwitch word cannot have.
   */
  fun normalize(input: String): String? {
    var t = input.trim().replace(Regex("\\s+"), " ").lowercase()
    if (t.isEmpty()) return null
    if (t != "hswap" && !t.startsWith("hswap ")) t = "hswap $t"
    if (t == "hswap") return null
    if (!Regex("^hswap [a-z0-9_ -]+$").matches(t)) return null
    return t
  }

  /** Adds [input]. Returns the new list, or null when the input is not a command or is already in the list. */
  fun add(list: List<String>, input: String): List<String>? {
    val c = normalize(input) ?: return null
    if (c in list) return null
    return list + c
  }

  fun remove(list: List<String>, command: String): List<String> = list.filter { it != command }

  /** True for commands that only report, so they are sent without asking: modelSwitch status (and its aliases model, which). */
  fun isStatusCommand(command: String): Boolean = command.trim().lowercase() in setOf("hswap status", "hswap model", "hswap which")

  fun list(): List<String> = decode(if (settings.hasKey(KEY)) settings.getString(KEY, "") else null)

  private fun save(list: List<String>) {
    settings.putString(KEY, encode(list))
    version.value++
  }

  /** Returns true when added. */
  fun addSaved(input: String): Boolean {
    val n = add(list(), input) ?: return false
    save(n)
    return true
  }

  fun removeSaved(command: String) = save(remove(list(), command))
}

/**
 * The modelSwitch pop-up. Commands other than status ask first, because a switch swaps the GPU model and stalls other agents.
 * Pre-alpha 417: the list is the saved [ModelSwitchCommands] list; + adds a command, REMOVE takes one out.
 */
@Composable
fun AeModelSwitchMenu(
  commands: List<String>,
  confirming: String?,
  onPick: (String) -> Unit,
  onConfirm: (String) -> Unit,
  onCancelConfirm: () -> Unit,
  onClose: () -> Unit,
  onAdd: (String) -> Boolean = { false },
  onRemove: (String) -> Unit = {},
  startAdding: Boolean = false,
  startRemoving: Boolean = false,
) {
  val adding = remember { mutableStateOf(startAdding) }
  val removing = remember { mutableStateOf(startRemoving) }
  val input = remember { mutableStateOf("") }
  val addError = remember { mutableStateOf<String?>(null) }
  AeOverlay(onClose) {
    if (confirming != null) {
      Text("SWITCH MODEL?", color = Ae.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
      Spacer(Modifier.height(12.dp))
      Text("Send \"$confirming\" to this agent? Switching swaps the model on the GPU and can stall the other agents while it loads.", color = Ae.Text, fontSize = 14.sp)
      Spacer(Modifier.height(14.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AeButton("SEND") { onConfirm(confirming) }
        AeButton("CANCEL", onCancelConfirm)
      }
    } else {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("MODEL SWITCH", Modifier.weight(1f), color = Ae.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        AeButton("+") { adding.value = !adding.value; addError.value = null }
        Spacer(Modifier.width(6.dp))
        AeButton(if (removing.value) "DONE" else "REMOVE") { removing.value = !removing.value }
      }
      if (adding.value) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.weight(1f).border(1.dp, Ae.Line, RoundedCornerShape(2.dp)).padding(horizontal = 10.dp, vertical = 10.dp)) {
            if (input.value.isEmpty()) Text("glim1  or  hswap glim1", color = Ae.Faint, fontSize = 13.sp, fontFamily = AeMono)
            BasicTextField(input.value, { input.value = it.take(60); addError.value = null }, Modifier.fillMaxWidth(), singleLine = true,
              textStyle = TextStyle(color = Ae.Text, fontSize = 13.sp, fontFamily = AeMono), cursorBrush = SolidColor(Ae.Text))
          }
          Spacer(Modifier.width(6.dp))
          AeButton("ADD") {
            if (onAdd(input.value)) { input.value = ""; adding.value = false; addError.value = null }
            else addError.value = "Not added. Use letters, digits, - or _, and no duplicates."
          }
        }
        addError.value?.let { Text(it, Modifier.padding(top = 6.dp), color = Ae.Dim, fontSize = 12.sp) }
      }
      Spacer(Modifier.height(12.dp))
      Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
        if (commands.isEmpty()) Text("No commands. Tap + to add one.", color = Ae.Dim, fontSize = 13.sp)
        commands.forEach { c ->
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(c, Modifier.weight(1f).clickable(enabled = !removing.value) { onPick(c) }.padding(vertical = 10.dp), color = Ae.Text, fontSize = 14.sp, fontFamily = AeMono)
            if (removing.value) {
              Text("REMOVE", Modifier.clickable { onRemove(c) }.padding(horizontal = 8.dp, vertical = 10.dp), color = Ae.Dim, fontSize = 11.sp, fontFamily = AeMono, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
      Spacer(Modifier.height(12.dp))
      AeButton("CLOSE", onClose)
    }
  }
}
