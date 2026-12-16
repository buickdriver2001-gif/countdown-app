package com.rideordie.sidekick.core

import com.google.gson.JsonParser
import java.io.IOException
import java.net.URLEncoder

/** A wiki page, boiled down to the parts that matter for a question. */
data class WikiNotes(val title: String, val url: String, val text: String)

/**
 * Looks things up on the GTA Wiki (a free Fandom wiki, text under CC BY-SA). Google's free AI tier has no web
 * search, so this is how the sidekick learns game facts it doesn't know.
 */
class FandomWiki(
    private val http: Http,
    @Volatile var baseUrl: String = DEFAULT_BASE,
) {
    companion object {
        const val DEFAULT_BASE = "https://gta.fandom.com"
        private const val UA = "RideOrDie/1.0 (Android game companion app)"
        private val STOP = setOf(
            "the", "and", "for", "with", "what", "where", "when", "how", "who", "does", "can", "you", "are", "was",
            "this", "that", "from", "into", "about", "gta", "grand", "theft", "auto", "vi", "game", "find", "get",
        )

        /** Plain text from a page's HTML: no tables of links, reference marks, edit links or scripts. */
        fun htmlToText(html: String): String {
            var s = html
            // Drop whole blocks that are noise when read as text
            for (tag in listOf("script", "style", "noscript", "figure", "table", "nav")) {
                s = s.replace(Regex("<$tag\\b[^>]*>.*?</$tag>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
            }
            s = s.replace(Regex("""<sup\b[^>]*class="[^"]*reference[^"]*"[^>]*>.*?</sup>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            s = s.replace(Regex("""<span\b[^>]*class="[^"]*mw-editsection[^"]*"[^>]*>.*?</span>\s*</span>|<span\b[^>]*class="[^"]*mw-editsection[^"]*"[^>]*>.*?</span>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            s = s.replace(Regex("""<div\b[^>]*id="toc"[^>]*>.*?</ul>\s*</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
            // Line breaks where blocks end
            s = s.replace(Regex("""<(br|/p|/div|/li|/h[1-6]|/tr|/dd|/dt|/aside|/section|/ul|/ol)\b[^>]*>""", RegexOption.IGNORE_CASE), "\n")
            s = s.replace(Regex("""<li\b[^>]*>""", RegexOption.IGNORE_CASE), "\n- ")
            s = s.replace(Regex("""<h[1-6]\b[^>]*>""", RegexOption.IGNORE_CASE), "\n\n## ")
            s = s.replace(Regex("""<[^>]+>"""), "")
            s = decodeEntities(s)
            s = s.replace(Regex("""[ \t ]+"""), " ")
            s = s.lines().joinToString("\n") { it.trim() }
            s = s.replace(Regex("""\n{3,}"""), "\n\n")
            return s.trim()
        }

        fun decodeEntities(s: String): String {
            var t = s.replace(Regex("""&#(\d+);""")) { m ->
                m.groupValues[1].toIntOrNull()?.let { if (it in 1..0x10FFFF) String(Character.toChars(it)) else "" } ?: ""
            }
            t = t.replace(Regex("""&#[xX]([0-9a-fA-F]+);""")) { m ->
                m.groupValues[1].toIntOrNull(16)?.let { if (it in 1..0x10FFFF) String(Character.toChars(it)) else "" } ?: ""
            }
            return t.replace("&nbsp;", " ").replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&ndash;", "–").replace("&mdash;", "—")
                .replace("&amp;", "&")
        }

        /** The opening of the page plus the paragraphs that best match [query], in page order, within [maxChars]. */
        fun bestPassages(text: String, query: String, maxChars: Int = 3500): String {
            val paras = text.split(Regex("""\n\s*\n|\n(?=## )""")).map { it.trim() }.filter { it.length > 1 }
            if (paras.isEmpty()) return ""
            val terms = query.lowercase().split(Regex("""[^a-z0-9']+""")).filter { it.length > 2 && it !in STOP }.toSet()
            val scored = paras.mapIndexed { i, p ->
                val low = p.lowercase()
                var score = terms.sumOf { t -> Regex("""\b${Regex.escape(t)}""").findAll(low).count().coerceAtMost(4) }.toDouble()
                if (p.startsWith("## ") && terms.any { it in low.lineSequence().first() }) score += 3.0
                Triple(i, p, score)
            }
            val chosen = sortedSetOf<Int>()
            var used = 0
            // (the opening paragraph says what the page is about)
            val first = scored.firstOrNull { !it.second.startsWith("## ") && it.second.length > 40 } ?: scored.first()
            chosen.add(first.first)
            used += first.second.length
            for ((i, p, score) in scored.sortedByDescending { it.third }) {
                if (score <= 0.0) break
                if (i in chosen) continue
                if (used + p.length > maxChars) continue
                chosen.add(i)
                used += p.length
            }
            val out = chosen.joinToString("\n\n") { scored[it].second }
            return if (out.length > maxChars) out.substring(0, maxChars) else out
        }
    }

    /** Titles matching [query], best first. */
    fun search(query: String, limit: Int = 3): List<String> {
        val url = "$baseUrl/api.php?action=query&list=search&format=json&formatversion=2&srlimit=$limit&srsearch=" +
            URLEncoder.encode(query, "UTF-8")
        val resp = get(url)
        val root = JsonParser.parseString(resp).asJsonObject
        val arr = root.getAsJsonObject("query")?.getAsJsonArray("search") ?: return emptyList()
        return arr.mapNotNull { it.asJsonObject.str("title").ifBlank { null } }
    }

    /** The page [title] as plain text. */
    fun page(title: String): String {
        val url = "$baseUrl/api.php?action=parse&format=json&formatversion=2&prop=text&redirects=1&disablelimitreport=1&page=" +
            URLEncoder.encode(title, "UTF-8")
        val root = JsonParser.parseString(get(url)).asJsonObject
        val parse = root.getAsJsonObject("parse") ?: return ""
        val textEl = parse.get("text") ?: return ""
        val html = if (textEl.isJsonPrimitive) textEl.asString else textEl.asJsonObject.str("*")
        return htmlToText(html)
    }

    /** Looks up [query]: the best matching page, cut down to what's relevant. Null if nothing was found. */
    fun lookup(query: String, maxChars: Int = 3500): WikiNotes? {
        val titles = search(query)
        val title = titles.firstOrNull() ?: return null
        val text = page(title)
        if (text.isBlank()) return null
        val url = "$baseUrl/wiki/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("%2F", "/")
        return WikiNotes(title, url, bestPassages(text, query, maxChars))
    }

    private fun get(url: String): String {
        val resp = http.request("GET", url, mapOf("User-Agent" to UA, "Accept" to "application/json"), null, 20_000)
        if (resp.code != 200) throw IOException("The wiki answered ${resp.code}")
        return resp.text
    }
}
