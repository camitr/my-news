package io.github.camitr.mynews

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

internal const val HOUR = 3_600_000L

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class NewsTest {
    @get:Rule val compose = createComposeRule()
    private val now = System.currentTimeMillis()

    private fun article(title: String, source: String = "A", hours: Int = 1) =
        Article(title, "https://example.com/${title.hashCode()}/$source", source, now - hours * HOUR)

    @Test fun readsRss() {
        val rss = """<?xml version="1.0"?><rss xmlns:media="http://search.yahoo.com/mrss/"><channel><title>Channel</title>
            <item><title><![CDATA[Q&amp;A: <b>Moon</b> rocks]]></title><media:title>wrong</media:title>
            <link>https://example.com/1</link><description>&lt;p&gt;First&lt;/p&gt; &lt;a href="x"&gt;Continue reading...&lt;/a&gt;</description>
            <pubDate><![CDATA[Wed, 30 Dec 2026 22:21:21 +0530]]></pubDate>
            <media:content width="140" url="https://e.com/s.jpg"/><media:content width="460" url="http://e.com/m.jpg"/><media:content width="1400" url="https://e.com/l.jpg"/></item>
            <item><title>Bad link</title><link>javascript:alert(1)</link></item></channel></rss>"""
        val a = parseFeed(rss.byteInputStream(), "S").single()
        assertEquals(Article("Q&A: Moon rocks", "https://example.com/1", "S", 1798649481000L, "First", "https://e.com/m.jpg"), a)
    }

    @Test fun readsAtom() {
        val atom = """<feed xmlns="http://www.w3.org/2005/Atom"><title>Site</title><entry><author><name>N</name></author>
            <title type="html"><![CDATA[Hello]]></title><link rel="alternate" href="https://example.com/a"/><link rel="self" href="https://example.com/b"/>
            <updated>2026-12-30T12:00:00Z</updated><published>2026-12-30T10:00:00-05:00</published>
            <content type="html"><![CDATA[<img alt="x" src="https://e.com/i.jpg?a=1&amp;b=2">]]></content></entry></feed>"""
        val a = parseFeed(atom.byteInputStream(), "S").single()
        assertEquals("https://example.com/a", a.link)
        assertEquals("https://e.com/i.jpg?a=1&b=2", a.image)
        assertEquals(parseDate("Wed, 30 Dec 2026 15:00:00 GMT"), a.time)
    }

    @Test fun datesWithZoneNamesAndBadDates() {
        assertEquals(parseDate("Wed, 30 Dec 2026 14:13:57 GMT"), parseDate("Wed, 30 Dec 2026 09:13:57 EST"))
        assertEquals(0L, parseDate("yesterday"))
    }

    @Test fun ranksSharedStoriesFirstWithoutRepeats() {
        val ranked = rank(listOf(
            listOf(article("Garden show opens"), article("Parliament passes data privacy bill")),
            listOf(article("Football club signs striker", "B"), article("Data privacy bill passed by Parliament", "B")),
        ), now)
        assertEquals(3, ranked.size)
        assertTrue(ranked[0].title.contains("privacy"))
    }

    @Test fun ranksFreshStoriesFirstAndMixesSources() {
        val names = listOf("alpha", "bravo", "charlie", "delta", "echo", "foxtrot")
        assertEquals("fresh", rank(listOf(listOf(article("stale", hours = 72)), listOf(article("fresh", "B"))), now)[0].title)
        val mixed = rank(listOf(names.map { article(it) }, names.map { article("$it two", "B", 6) }), now, 6)
        assertTrue(mixed.count { it.source == "B" } >= 2)
    }

    @Test fun summariesRevealRewordedRepeats() {
        val a = article("Google says AI code stolen in Christmas hack").copy(summary = "The tech giant said Gemini source files were taken and the FBI is investigating")
        val b = article("Google's Gemini code breach probed", "B").copy(summary = "The FBI is investigating after hackers took source files from the tech giant")
        assertTrue(sameStory(a, b))
        assertFalse(sameStory(a, article("Google opens Pune office", "B").copy(summary = "The tech giant will hire engineers")))
    }

    @Test fun homeShowsAStoryOnce() {
        val shared = article("India launches lunar sample mission")
        val home = homeSections(mapOf(
            Category.TECH to Edition(List(12) { article("t$it") } , now),
            Category.INDIA to Edition(listOf(shared), now),
            Category.SCIENCE to Edition(listOf(shared, article("Whale song decoded")), now)))
        assertEquals(10, home[Category.TECH]!!.size)
        assertEquals(listOf("Whale song decoded"), home[Category.SCIENCE]!!.map { it.title })
    }

    @Test fun savesOfflineCopy() {
        val store = NewsStore(RuntimeEnvironment.getApplication().filesDir)
        val edition = Edition(listOf(article("One").copy(image = "https://e.com/i.jpg"), article("Two")), now)
        assertNull(store.load(Category.TECH))
        store.save(Category.TECH, edition)
        assertEquals(edition, store.load(Category.TECH))
    }

    @Test fun choosingACategoryLoadsItAndOpensStories() {
        val asked = mutableListOf<List<Category>>()
        var opened: Article? = null
        val state = Category.entries.associateWith { c -> Section(Edition(listOf(article("${c.label} headline")), now)) }
        compose.setContent { NewsTheme(false) { NewsScreen(state, { c, _ -> asked += c }, { opened = it }) } }
        compose.onNodeWithText("Top 10 in Tech").assertIsDisplayed()
        compose.onNodeWithText("Business").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(listOf(Category.BUSINESS) in asked)
        compose.onNodeWithText("Business headline").performClick()
        assertEquals("Business headline", opened?.title)
    }

    @Test fun readsHackerNews() {
        val rss = """<rss><channel><item><title>Show HN: Thing</title><link>https://thing.dev/</link><pubDate>Wed, 30 Dec 2026 15:00:00 +0000</pubDate>
            <comments>https://news.ycombinator.com/item?id=1</comments><description><![CDATA[<a href="https://news.ycombinator.com/item?id=1">Comments</a>]]></description></item></channel></rss>"""
        val a = parseFeed(rss.byteInputStream(), "Hacker News").single()
        assertEquals("https://news.ycombinator.com/item?id=1", a.comments)
        assertEquals("", a.summary)
        val store = NewsStore(RuntimeEnvironment.getApplication().filesDir)
        store.save(Category.HACKER_NEWS, Edition(listOf(a), now))
        assertEquals(a, store.load(Category.HACKER_NEWS)!!.articles[0])
    }

    @Test fun switchesTechToHackerNews() {
        var on by mutableStateOf(false)
        val opened = mutableListOf<String>()
        val state = Category.entries.associateWith { c -> Section(Edition(listOf(article("${c.label} headline")), now)) } +
            (Category.HACKER_NEWS to Section(Edition(listOf(article("Show HN thing").copy(comments = "https://news.ycombinator.com/item?id=1")), now)))
        compose.setContent { NewsTheme(false) { NewsScreen(state, { _, _ -> }, { opened += it.link }, on, { on = it }) } }
        compose.onNodeWithText("Tech").performClick()
        compose.onNodeWithText("Tech headline").assertIsDisplayed()
        compose.onNodeWithText("Hacker News").performClick()
        compose.onNodeWithText("Tech headline").assertDoesNotExist()
        compose.onNodeWithText("Comments").performClick()
        compose.onNodeWithText("Show HN thing").performClick()
        assertEquals(2, opened.size)
        assertEquals("https://news.ycombinator.com/item?id=1", opened[0])
        assertTrue(opened[1].startsWith("https://example.com/"))
        compose.onNodeWithText("Top stories").performClick()
        compose.onNodeWithText("Top 10 on Hacker News").assertIsDisplayed()
    }

    @Test fun showsVersion() {
        val state = Category.home(false).associateWith { c -> Section(Edition(listOf(article("${c.label} headline")), now)) }
        compose.setContent { NewsTheme(false) { NewsScreen(state, { _, _ -> }, {}) } }
        compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText("Anews ${BuildConfig.VERSION_NAME}"))
        assertTrue(BuildConfig.VERSION_NAME.matches(Regex("\\d+\\.\\d+\\.\\d+")))
    }

    @Test fun offlineShowsRetry() {
        var retried = false
        compose.setContent { NewsTheme(false) { NewsScreen(Category.home(false).associateWith { Section(failed = true) }, { _, force -> retried = force }, {}) } }
        compose.onNodeWithText("Try again").performClick()
        assertTrue(retried)
    }
}
