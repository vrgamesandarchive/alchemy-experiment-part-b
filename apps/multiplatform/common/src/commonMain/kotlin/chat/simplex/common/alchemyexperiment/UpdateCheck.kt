package chat.simplex.common.alchemyexperiment

import chat.simplex.common.BuildConfigCommon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Result of "Check for updates". */
sealed class UpdateResult {
  object UpToDate : UpdateResult()
  data class Newer(val versionCode: Int?, val pageUrl: String, val apkUrl: String?) : UpdateResult()
  data class Failed(val reason: String) : UpdateResult()
}

/**
 * Pre-alpha 416: checks the releases of the Alchemy Experiment GitHub repository through the public GitHub API.
 * Reads only; sends nothing but the request. The build number of a release is read from a "versionCode N" line in its
 * notes, else from an asset name ending in "-N.apk". The first pre-alpha release (v0.1.0-prealpha) carries build 415.
 */
object UpdateCheck {
  const val REPO = "OWNER/REPO"
  const val RELEASES_PAGE = "https://github.com/$REPO/releases"
  private const val API = "https://api.github.com/repos/$REPO/releases?per_page=20"
  val installedVersionCode: Int get() = BuildConfigCommon.ANDROID_VERSION_CODE

  data class ReleaseInfo(val tag: String, val body: String, val pageUrl: String, val assets: List<Pair<String, String>>, val draft: Boolean)

  private val codeInBody = Regex("""(?i)versionCode\s*[:=]?\s*(\d+)""")
  private val codeInAsset = Regex("""-(\d+)\.apk$""")

  fun versionCodeOf(r: ReleaseInfo): Int? {
    codeInBody.find(r.body)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
    r.assets.firstNotNullOfOrNull { codeInAsset.find(it.first)?.groupValues?.get(1)?.toIntOrNull() }?.let { return it }
    if (r.tag == "v0.1.0-prealpha") return 415
    return null
  }

  /** Minimal JSON reading of the releases list: objects with tag_name, body, html_url, draft and assets (name, browser_download_url). */
  fun parseReleases(json: String): List<ReleaseInfo> {
    val root = MiniJson.parse(json) as? List<*> ?: return emptyList()
    return root.mapNotNull { o ->
      val m = o as? Map<*, *> ?: return@mapNotNull null
      val assets = (m["assets"] as? List<*>)?.mapNotNull { a ->
        val am = a as? Map<*, *> ?: return@mapNotNull null
        (am["name"] as? String ?: return@mapNotNull null) to (am["browser_download_url"] as? String ?: "")
      } ?: emptyList()
      ReleaseInfo(
        tag = m["tag_name"] as? String ?: "",
        body = m["body"] as? String ?: "",
        pageUrl = m["html_url"] as? String ?: RELEASES_PAGE,
        assets = assets,
        draft = m["draft"] as? Boolean ?: false,
      )
    }
  }

  fun decide(releases: List<ReleaseInfo>, installed: Int): UpdateResult {
    val best = releases.filter { !it.draft }.mapNotNull { r -> versionCodeOf(r)?.let { it to r } }.maxByOrNull { it.first }
      ?: return UpdateResult.Failed("No release with a build number was found.")
    if (best.first <= installed) return UpdateResult.UpToDate
    val apk = best.second.assets.firstOrNull { it.first.endsWith(".apk") }?.second?.takeIf { it.isNotEmpty() }
    return UpdateResult.Newer(best.first, best.second.pageUrl, apk)
  }

  suspend fun check(): UpdateResult = withContext(Dispatchers.IO) {
    try {
      val c = URL(API).openConnection() as HttpURLConnection
      c.connectTimeout = 15000
      c.readTimeout = 20000
      c.setRequestProperty("Accept", "application/vnd.github+json")
      c.setRequestProperty("User-Agent", "AlchemyExperiment")
      val code = c.responseCode
      if (code == 404) return@withContext UpdateResult.Failed("The releases page could not be read from this phone (not found or not public).")
      if (code !in 200..299) return@withContext UpdateResult.Failed("GitHub answered with code $code.")
      val text = c.inputStream.bufferedReader().use { it.readText() }
      decide(parseReleases(text), installedVersionCode)
    } catch (e: Throwable) {
      UpdateResult.Failed("Could not reach GitHub. Check the internet connection.")
    }
  }
}

/** Tiny JSON parser, enough for the GitHub releases list. No new dependency. */
object MiniJson {
  fun parse(s: String): Any? {
    val p = P(s)
    p.ws()
    val v = p.value()
    return v
  }

  private class P(val s: String) {
    var i = 0
    fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
    fun value(): Any? {
      ws()
      if (i >= s.length) return null
      return when (s[i]) {
        '{' -> obj()
        '[' -> arr()
        '"' -> str()
        't' -> { i += 4; true }
        'f' -> { i += 5; false }
        'n' -> { i += 4; null }
        else -> num()
      }
    }
    fun obj(): Map<String, Any?> {
      val m = LinkedHashMap<String, Any?>()
      i++
      ws()
      if (i < s.length && s[i] == '}') { i++; return m }
      while (i < s.length) {
        ws()
        val k = str()
        ws()
        if (i < s.length && s[i] == ':') i++
        m[k] = value()
        ws()
        if (i < s.length && s[i] == ',') { i++; continue }
        if (i < s.length && s[i] == '}') { i++; break }
        break
      }
      return m
    }
    fun arr(): List<Any?> {
      val l = ArrayList<Any?>()
      i++
      ws()
      if (i < s.length && s[i] == ']') { i++; return l }
      while (i < s.length) {
        l.add(value())
        ws()
        if (i < s.length && s[i] == ',') { i++; continue }
        if (i < s.length && s[i] == ']') { i++; break }
        break
      }
      return l
    }
    fun str(): String {
      val sb = StringBuilder()
      if (i < s.length && s[i] == '"') i++
      while (i < s.length && s[i] != '"') {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length) {
          val n = s[i + 1]
          when (n) {
            'n' -> sb.append('\n')
            't' -> sb.append('\t')
            'r' -> sb.append('\r')
            'b' -> sb.append('\b')
            'f' -> sb.append('\u000C')
            'u' -> { sb.append(s.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
            else -> sb.append(n)
          }
          i += 2
        } else { sb.append(c); i++ }
      }
      i++
      return sb.toString()
    }
    fun num(): Any? {
      val st = i
      while (i < s.length && (s[i].isDigit() || s[i] in "-+.eE")) i++
      val t = s.substring(st, i)
      return t.toLongOrNull() ?: t.toDoubleOrNull()
    }
  }
}
