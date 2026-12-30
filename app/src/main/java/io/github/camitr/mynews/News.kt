package io.github.camitr.mynews

import android.text.Html
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.util.Locale
import kotlin.math.pow

data class Source(val name: String, val url: String)

/** To add or change news sources, edit the feeds here. [homeCount] is how many stories "Top stories" shows. */
enum class Category(val label: String, val homeCount: Int, val sources: List<Source>) {
    TECH("Tech", 10, listOf(
        Source("The Verge", "https://www.theverge.com/rss/index.xml"),
        Source("TechCrunch", "https://techcrunch.com/feed/"),
        Source("Ars Technica", "https://feeds.arstechnica.com/arstechnica/index"),
        Source("BBC", "https://feeds.bbci.co.uk/news/technology/rss.xml"),
        Source("The Hindu", "https://www.thehindu.com/sci-tech/technology/feeder/default.rss"),
    )),
    INDIA("India", 5, listOf(
        Source("The Hindu", "https://www.thehindu.com/news/national/feeder/default.rss"),
        Source("NDTV", "https://feeds.feedburner.com/ndtvnews-india-news"),
        Source("Times of India", "https://timesofindia.indiatimes.com/rssfeeds/-2128936835.cms"),
    )),
    WORLD("World", 5, listOf(
        Source("BBC", "https://feeds.bbci.co.uk/news/world/rss.xml"),
        Source("Al Jazeera", "https://www.aljazeera.com/xml/rss/all.xml"),
        Source("The Guardian", "https://www.theguardian.com/world/rss"),
    )),
    SCIENCE("Science", 5, listOf(
        Source("ScienceDaily", "https://www.sciencedaily.com/rss/top/science.xml"),
        Source("BBC", "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml"),
        Source("The Guardian", "https://www.theguardian.com/science/rss"),
    )),
    BUSINESS("Business", 0, listOf(
        Source("The Hindu", "https://www.thehindu.com/business/feeder/default.rss"),
        Source("BBC", "https://feeds.bbci.co.uk/news/business/rss.xml"),
        Source("The Guardian", "https://www.theguardian.com/uk/business/rss"),
    )),
    SPORT("Sport", 0, listOf(
        Source("ESPNcricinfo", "https://www.espncricinfo.com/rss/content/story/feeds/0.xml"),
        Source("The Hindu", "https://www.thehindu.com/sport/feeder/default.rss"),
        Source("BBC", "https://feeds.bbci.co.uk/sport/rss.xml"),
    )),
    HEALTH("Health", 0, listOf(
        Source("The Hindu", "https://www.thehindu.com/sci-tech/health/feeder/default.rss"),
        Source("BBC", "https://feeds.bbci.co.uk/news/health/rss.xml"),
    )),
    ENTERTAINMENT("Entertainment", 0, listOf(
        Source("The Hindu", "https://www.thehindu.com/entertainment/feeder/default.rss"),
        Source("BBC", "https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml"),
        Source("The Guardian", "https://www.theguardian.com/culture/rss"),
    )),
    /** Not a tab of its own: takes the place of [TECH] when the reader chooses it. */
    HACKER_NEWS("Hacker News", 10, listOf(Source("Hacker News", "https://news.ycombinator.com/rss")));

    companion object {
        val tabs = entries - HACKER_NEWS
        fun home(hackerNews: Boolean) = listOf(if (hackerNews) HACKER_NEWS else TECH, INDIA, WORLD, SCIENCE)
    }
}

data class Article(
    val title: String,
    val link: String,
    val source: String,
    val time: Long, // 0 when the feed gives no usable date
    val summary: String = "",
    val image: String? = null,
    val comments: String? = null, // Hacker News discussion
)

data class Edition(val articles: List<Article>, val fetchedAt: Long, val unreachable: List<String> = emptyList())

// ---- Reading feeds (RSS and Atom) ----

fun parseFeed(input: InputStream, source: String): List<Article> {
    val xml = Xml.newPullParser().apply { setInput(input, null) }
    val out = mutableListOf<Article>()
    var inItem = false
    var title = ""; var link = ""; var date = ""; var summary = ""; var body = ""; var comments = ""
    var images = mutableListOf<Pair<Int, String>>()
    while (xml.next() != XmlPullParser.END_DOCUMENT) {
        val name = xml.name
        if (xml.eventType == XmlPullParser.START_TAG) {
            if (name == "item" || name == "entry") {
                inItem = true
                title = ""; link = ""; date = ""; summary = ""; body = ""; comments = ""; images = mutableListOf()
            } else if (inItem && xml.prefix == "media" && (name == "content" || name == "thumbnail") ||
                inItem && name == "enclosure" && xml.attr("type").orEmpty().startsWith("image")) {
                val medium = xml.attr("medium") ?: xml.attr("type") ?: "image"
                xml.attr("url")?.takeIf { medium.startsWith("image") }
                    ?.let { images += (xml.attr("width")?.toIntOrNull() ?: 0) to it }
            } else if (inItem && xml.prefix == null) when (name) {
                "title" -> title = plain(xml.nextText())
                "link" -> {
                    val href = xml.attr("href")
                    if (href == null) link = xml.nextText().trim()
                    else if ((xml.attr("rel") ?: "alternate") == "alternate") link = href
                }
                "description", "summary" -> summary = xml.nextText()
                "comments" -> comments = xml.nextText().trim()
                "content" -> body = xml.nextText()
                "pubDate", "published" -> date = xml.nextText()
                "updated" -> xml.nextText().let { if (date.isEmpty()) date = it }
            }
        } else if (xml.eventType == XmlPullParser.END_TAG && (name == "item" || name == "entry")) {
            inItem = false
            if (title.isNotEmpty() && link.startsWith("http")) {
                val image = bestImage(images) ?: IMG.find(body)?.groupValues?.get(1)?.replace("&amp;", "&")
                val discussion = comments.takeIf { it.startsWith("https://news.ycombinator.com/") }
                // Hacker News has no summaries, only a link to the comments.
                val text = if (discussion == null) plain(summary).take(300) else ""
                out += Article(title, link, source, parseDate(date), text, image?.let(::imageUrl), discussion)
            }
        }
    }
    return out
}

private val IMG = Regex("<img[^>]+src=\"(https?://[^\"]+)\"")
private fun XmlPullParser.attr(name: String): String? = getAttributeValue(null, name)

/** The smallest image that is still sharp on a phone, to save mobile data. */
private fun bestImage(images: List<Pair<Int, String>>): String? =
    (images.filter { it.first >= 460 }.minByOrNull { it.first } ?: images.maxByOrNull { it.first })?.second

private fun imageUrl(url: String) = url.replaceFirst("http://", "https://")
    .replace("ichef.bbci.co.uk/ace/standard/240/", "ichef.bbci.co.uk/ace/standard/640/")

private fun plain(html: String): String = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString()
    .replace("\uFFFC", "").replace(Regex("\\s+"), " ").removeSuffix("Continue reading...").trim()

fun parseDate(text: String): Long {
    val t = text.trim()
    runCatching { return OffsetDateTime.parse(t).toInstant().toEpochMilli() }
    runCatching { return SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).parse(t)!!.time }
    return 0
}

// ---- Choosing the top stories ----

private val STOP = ("the a an and or of to in on for with at by from as is are was were be been it its this that after " +
    "over into not no new says said say will can could has have had his her their how why what who when you your").split(" ").toSet()

/** Word beginnings, so that "milk" matches "milked" and "Cuban" matches "Cuba's". */
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

private fun words(text: String): Set<String> = text.lowercase()
    .split(NOT_WORD).filter { it.length > 2 && it !in STOP }.map { it.take(4) }.toSet()

private class Topic(a: Article) {
    val title = words(a.title)
    val all = title + words(a.summary)
}

/** Same story if the headlines mostly agree, or partly agree and the summaries back it up. */
private fun sameStory(a: Topic, b: Topic): Boolean {
    val shared = a.title.count { it in b.title }
    return shared >= 3 && shared * 2 >= minOf(a.title.size, b.title.size) ||
        shared >= 2 && a.all.count { it in b.all } >= 6
}

fun sameStory(a: Article, b: Article) = a.link == b.link || sameStory(Topic(a), Topic(b))

private val SHOPPING = Regex("\\bdeals?\\b.*\\b(best|off|save|sale)\\b|\\b(best|off|save|sale)\\b.*\\bdeals?\\b|[%\\d] off\\b|\\bpromo code|\\bcoupon", RegexOption.IGNORE_CASE)

/**
 * Orders stories by freshness, place in the publisher's own feed, and how many
 * other publishers carry the same story, while keeping one source from taking over.
 */
fun rank(feeds: List<List<Article>>, now: Long, limit: Int = 25): List<Article> {
    class Candidate(val article: Article, val topic: Topic, var score: Double)
    val all = feeds.flatMap { feed ->
        feed.mapIndexed { place, a ->
            val hours = if (a.time == 0L) 24.0 else ((now - a.time) / 3_600_000.0).coerceAtLeast(0.0)
            val shopping = if (SHOPPING.containsMatchIn(a.title)) 0.2 else 1.0
            Candidate(a, Topic(a), shopping * (0.5.pow(hours / 12) + 1.0 / (1 + place * 0.2)))
        }
    }
    val boosts = all.map { c ->
        all.filter { it.article.source != c.article.source && sameStory(c.topic, it.topic) }
            .distinctBy { it.article.source }.size
    }
    all.forEachIndexed { i, c -> c.score *= 1 + 0.6 * boosts[i] }

    val left = all.toMutableList()
    val picked = mutableListOf<Candidate>()
    val perSource = mutableMapOf<String, Int>()
    while (picked.size < limit && left.isNotEmpty()) {
        val best = left.maxBy { it.score * 0.8.pow(perSource[it.article.source] ?: 0) }
        picked += best
        perSource.merge(best.article.source, 1, Int::plus)
        left.removeAll { it.article.link == best.article.link || sameStory(it.topic, best.topic) }
    }
    return picked.map { it.article }
}

/** Top stories for the home page; a story that fits two sections appears only in the first. */
fun homeSections(editions: Map<Category, Edition>, hackerNews: Boolean = false): Map<Category, List<Article>> {
    val shown = mutableListOf<Pair<Article, Topic>>()
    return Category.home(hackerNews).associateWith { category ->
        val picked = editions[category]?.articles.orEmpty().asSequence()
            .map { it to Topic(it) } // once per story: this is the slow part
            .filter { (a, topic) -> shown.none { (b, other) -> a.link == b.link || sameStory(topic, other) } }
            .take(category.homeCount).toList()
        shown += picked
        picked.map { it.first }
    }
}

// ---- Fetching and offline copy ----

private fun fetch(source: Source): List<Article> {
    val conn = URL(source.url).openConnection() as HttpURLConnection
    conn.connectTimeout = 10_000
    conn.readTimeout = 15_000
    conn.setRequestProperty("User-Agent", "Anews/${BuildConfig.VERSION_NAME} (Android)")
    try {
        if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
        return conn.inputStream.use { parseFeed(it, source.name) }
    } finally {
        conn.disconnect()
    }
}

class NewsStore(private val dir: File) {
    /** Throws only if every source fails. */
    suspend fun refresh(category: Category): Edition = withContext(Dispatchers.IO) {
        val results = coroutineScope {
            category.sources.map { s -> async { s to runCatching { fetch(s) }.getOrDefault(emptyList()) } }.awaitAll()
        }
        val (ok, failed) = results.partition { it.second.isNotEmpty() }
        if (ok.isEmpty()) throw IOException("No source could be reached")
        val now = System.currentTimeMillis()
        // A single source is already in its editors' or readers' order.
        val articles = if (category.sources.size == 1) ok[0].second.distinctBy { it.link }.take(25) else rank(ok.map { it.second }, now)
        Edition(articles, now, failed.map { it.first.name }).also { save(category, it) }
    }

    fun save(category: Category, edition: Edition) {
        val list = JSONArray()
        edition.articles.forEach {
            list.put(JSONObject().put("title", it.title).put("link", it.link).put("source", it.source)
                .put("time", it.time).put("summary", it.summary).putOpt("image", it.image).putOpt("comments", it.comments))
        }
        runCatching { // an unsaved offline copy must not hide fresh news
            val tmp = File(dir, "${category.name}.tmp")
            tmp.writeText(JSONObject().put("fetchedAt", edition.fetchedAt).put("articles", list).toString())
            tmp.renameTo(File(dir, "${category.name}.json"))
        }
    }

    fun load(category: Category): Edition? = runCatching {
        val json = JSONObject(File(dir, "${category.name}.json").readText())
        val list = json.getJSONArray("articles")
        Edition(List(list.length()) { i ->
            val a = list.getJSONObject(i)
            Article(a.getString("title"), a.getString("link"), a.getString("source"), a.getLong("time"),
                a.getString("summary"), a.optString("image").ifEmpty { null }, a.optString("comments").ifEmpty { null })
        }, json.getLong("fetchedAt"))
    }.getOrNull()
}
