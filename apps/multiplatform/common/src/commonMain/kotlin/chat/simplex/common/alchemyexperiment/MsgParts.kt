package chat.simplex.common.alchemyexperiment

/**
 * ALCHEMY EXPERIMENT (M7b): splits one bubble's text into plain text, code blocks and prompt blocks,
 * so code and prompts can be drawn as their own blocks with a copy button. Pure functions, unit-tested.
 * - Code: a ``` fenced block (a language tag on the fence line is dropped), or a line that is only one `inline code` span.
 * - Prompt: consecutive lines starting with ">" (quote style); the "> " is removed.
 * - Plain: everything else; `inline code` inside a sentence stays in the sentence (drawn in mono, see [inlineCode]).
 * An unclosed ``` fence is left as plain text.
 */
sealed class MsgPart {
  abstract val text: String
  data class Plain(override val text: String) : MsgPart()
  data class Code(override val text: String) : MsgPart()
  data class Prompt(override val text: String) : MsgPart()
}

object MsgParts {
  fun split(raw: String): List<MsgPart> {
    val text = raw.replace("\r\n", "\n").replace('\r', '\n')
    val parts = ArrayList<MsgPart>()
    var rest = text
    while (true) {
      val start = rest.indexOf("```")
      if (start < 0) break
      val end = rest.indexOf("```", start + 3)
      if (end < 0) break
      splitPlain(rest.substring(0, start), parts)
      var code = rest.substring(start + 3, end)
      val nl = code.indexOf('\n')
      if (nl >= 0 && code.substring(0, nl).trim().let { it.isEmpty() || !it.contains(' ') }) code = code.substring(nl + 1)
      parts += MsgPart.Code(code.trim('\n').trimEnd())
      rest = rest.substring(end + 3)
    }
    splitPlain(rest, parts)
    if (parts.isEmpty()) parts += MsgPart.Plain(text)
    return parts
  }

  private val soloInline = Regex("""^`([^`\n]+)`$""")

  private fun splitPlain(text: String, out: MutableList<MsgPart>) {
    if (text.isBlank()) return
    val plain = ArrayList<String>()
    val prompt = ArrayList<String>()
    fun flushPlain() { if (plain.isNotEmpty()) { val t = plain.joinToString("\n").trim('\n'); if (t.isNotBlank()) out += MsgPart.Plain(t); plain.clear() } }
    fun flushPrompt() { if (prompt.isNotEmpty()) { out += MsgPart.Prompt(prompt.joinToString("\n").trim('\n')); prompt.clear() } }
    for (line in text.split('\n')) {
      val t = line.trim()
      val solo = soloInline.find(t)
      when {
        t.startsWith(">") -> { flushPlain(); prompt += t.removePrefix(">").removePrefix(" ") }
        solo != null -> { flushPlain(); flushPrompt(); out += MsgPart.Code(solo.groupValues[1]) }
        else -> { flushPrompt(); plain += line }
      }
    }
    flushPlain(); flushPrompt()
  }

  /** Inline `code` spans as ranges in the text with the backticks removed, plus that text. */
  fun inlineCode(text: String): Pair<String, List<IntRange>> {
    val sb = StringBuilder(); val ranges = ArrayList<IntRange>()
    var i = 0
    while (i < text.length) {
      val c = text[i]
      if (c == '`') {
        val close = text.indexOf('`', i + 1)
        if (close > i + 1 && !text.substring(i + 1, close).contains('\n')) {
          val s = sb.length
          sb.append(text, i + 1, close)
          ranges += s until sb.length
          i = close + 1
          continue
        }
      }
      sb.append(c); i++
    }
    return sb.toString() to ranges
  }
}
