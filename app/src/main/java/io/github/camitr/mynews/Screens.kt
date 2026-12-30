package io.github.camitr.mynews

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val Light = lightColorScheme(
    primary = Color(0xFF0B4F6C), onPrimary = Color.White,
    background = Color.White, onBackground = Color(0xFF14191D),
    surface = Color.White, onSurface = Color(0xFF14191D),
    surfaceVariant = Color(0xFFE9EEF1), onSurfaceVariant = Color(0xFF56626B),
    secondaryContainer = Color(0xFFD3E6EE), onSecondaryContainer = Color(0xFF0B3A50),
    outlineVariant = Color(0xFFDCE3E7), error = Color(0xFFA8321F),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7CC4E0), onPrimary = Color(0xFF06303F),
    background = Color(0xFF101418), onBackground = Color(0xFFE8ECEF),
    surface = Color(0xFF101418), onSurface = Color(0xFFE8ECEF),
    surfaceVariant = Color(0xFF20272D), onSurfaceVariant = Color(0xFF9DAAB3),
    secondaryContainer = Color(0xFF1D4456), onSecondaryContainer = Color(0xFFD3E6EE),
    outlineVariant = Color(0xFF2A333A), error = Color(0xFFF2A08F),
)

private val Headline = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold)
private val LeadTitle = Headline.copy(fontSize = 24.sp, lineHeight = 30.sp)
private val RowTitle = Headline.copy(fontSize = 17.sp, lineHeight = 23.sp)
private val SectionTitle = Headline.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
private val Small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)

/** When the page was last fetched, so that photos that failed offline are tried again. */
private val LocalFetchedAt = compositionLocalOf { 0L }

@Composable
fun NewsTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)

@Composable
fun NewsScreen(
    sections: Map<Category, Section>,
    load: (List<Category>, Boolean) -> Unit,
    onOpen: (Article) -> Unit,
    hackerNews: Boolean = false,
    onHackerNews: (Boolean) -> Unit = {},
) {
    val home = Category.home(hackerNews)
    fun categoryAt(page: Int) = Category.tabs[page - 1].let { if (it == Category.TECH) home[0] else it }
    val pager = rememberPagerState { Category.tabs.size + 1 }
    val scope = rememberCoroutineScope()
    fun goTo(page: Int) { scope.launch { pager.animateScrollToPage(page) } }
    LaunchedEffect(pager.settledPage) {
        if (pager.settledPage > 0) load(listOf(categoryAt(pager.settledPage)), false)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
                Text("Anews", Modifier.alignByBaseline().weight(1f), style = SectionTitle)
                Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM")), Modifier.alignByBaseline(),
                    style = Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PrimaryScrollableTabRow(pager.currentPage, edgePadding = 4.dp, containerColor = Color.Transparent) {
                (listOf("Top stories") + Category.tabs.map { it.label }).forEachIndexed { i, label ->
                    Tab(pager.currentPage == i, onClick = { goTo(i) },
                        text = { Text(label, fontSize = 15.sp, maxLines = 1) },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalPager(pager, Modifier.weight(1f), key = { it }) { page ->
                val shown = if (page == 0) home else listOf(categoryAt(page))
                val states = shown.map { sections[it] ?: Section(loading = true) }
                val editions = home.mapNotNull { c -> sections[c]?.edition?.let { c to it } }.toMap()
                // Only when stories change, not each time a section starts or stops loading.
                val top = remember(page == 0, hackerNews, editions) {
                    if (page == 0) homeSections(editions, hackerNews) else emptyMap()
                }
                PullToRefreshBox(
                    isRefreshing = states.any { it.loading } && states.any { it.edition != null },
                    onRefresh = { load(shown, true) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    CompositionLocalProvider(LocalFetchedAt provides states.maxOf { it.edition?.fetchedAt ?: 0L }) {
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom + 24.dp)) {
                            if (Category.tabs.getOrNull(page - 1) == Category.TECH) item(key = "source") { TechSource(hackerNews, onHackerNews) }
                            if (page == 0) home(top, sections, hackerNews, { goTo(if (it == home[0]) 1 else Category.tabs.indexOf(it) + 1) }, { load(it, true) }, onOpen)
                            else category(shown[0], states[0], { load(shown, true) }, onOpen)
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.home(
    top: Map<Category, List<Article>>, sections: Map<Category, Section>, hackerNews: Boolean, seeAll: (Category) -> Unit, retry: (List<Category>) -> Unit, onOpen: (Article) -> Unit,
) {
    val shown = Category.home(hackerNews)
    val failed = shown.filter { sections[it]?.failed == true }
    if (failed.size == shown.size && failed.all { sections[it]?.edition == null }) {
        item { Failure(null) { retry(failed) } }
        return
    }
    val saved = failed.mapNotNull { sections[it]?.edition?.fetchedAt }.minOrNull()
    if (saved != null) item { Failure(saved) { retry(failed) } }
    top.forEach { (category, articles) ->
        item(key = category.name) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 20.dp)) {
                Text("Top ${category.homeCount} ${if (category == Category.HACKER_NEWS) "on" else "in"} ${category.label}",
                    Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = SectionTitle)
                TextButton({ seeAll(category) }, Modifier.alignByBaseline()) { Text(if (category == Category.HACKER_NEWS) "More" else "More ${category.label}") }
            }
        }
        if (articles.isEmpty()) item {
            if (sections[category]?.failed == true) Failure(null) { retry(listOf(category)) } else Loading()
        }
        stories(category, articles, onOpen)
    }
    item(key = "version") {
        Text("Anews ${BuildConfig.VERSION_NAME}", Modifier.fillMaxWidth().padding(top = 24.dp), style = Small,
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun LazyListScope.category(category: Category, state: Section, retry: () -> Unit, onOpen: (Article) -> Unit) {
    val edition = state.edition
    if (state.failed) item { Failure(edition?.fetchedAt, retry) }
    if (edition == null) {
        if (!state.failed) item { Loading() }
        return
    }
    item { Spacer(Modifier.height(16.dp)) }
    stories(category, edition.articles.take(20), onOpen)
    item {
        val missing = if (edition.unreachable.isEmpty()) "" else "\nCould not reach ${edition.unreachable.joinToString()}."
        Text("From ${category.sources.joinToString { it.name }}.$missing", Modifier.padding(16.dp),
            style = Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun LazyListScope.stories(category: Category, articles: List<Article>, onOpen: (Article) -> Unit) =
    itemsIndexed(articles, key = { _, a -> category.name + a.link }) { i, article ->
        if (i == 0) LeadStory(article, onOpen) else StoryRow(i + 1, article, onOpen)
        if (i < articles.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }

@Composable
private fun TechSource(hackerNews: Boolean, choose: (Boolean) -> Unit) {
    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), Arrangement.spacedBy(8.dp)) {
        FilterChip(!hackerNews, { choose(false) }, { Text("All publishers") })
        FilterChip(hackerNews, { choose(true) }, { Text("Hacker News") })
    }
}

@Composable
private fun LeadStory(article: Article, onOpen: (Article) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { onOpen(article) }.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Photo(article.image, Modifier.padding(bottom = 12.dp).fillMaxWidth().aspectRatio(16 / 9f))
        Text(article.title, style = LeadTitle)
        if (article.summary.isNotEmpty()) {
            Text(article.summary, Modifier.padding(top = 6.dp), fontSize = 15.sp, lineHeight = 22.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Byline(article, onOpen)
    }
}

@Composable
private fun StoryRow(number: Int, article: Article, onOpen: (Article) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onOpen(article) }.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text("$number", Modifier.widthIn(min = 30.dp).padding(end = 6.dp), style = RowTitle, color = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(article.title, style = RowTitle, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Byline(article, onOpen)
        }
        Photo(article.image, Modifier.padding(start = 14.dp).size(92.dp, 72.dp))
    }
}

@Composable
private fun Byline(article: Article, onOpen: (Article) -> Unit) {
    val age = if (article.time == 0L) "" else " · " + DateUtils.getRelativeTimeSpanString(
        minOf(article.time, System.currentTimeMillis()), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    if (article.comments == null) {
        Text(article.source + age, Modifier.padding(top = 6.dp), style = Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else Row(verticalAlignment = Alignment.CenterVertically) {
        val site = article.link.toUri().host?.removePrefix("www.") ?: article.source
        Text(site + age, Modifier.weight(1f), style = Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (article.comments != article.link) TextButton({ onOpen(article.copy(link = article.comments)) }) { Text("Comments") }
    }
}

/** Takes no space when the story has no picture or it cannot be loaded. */
@Composable
private fun Photo(url: String?, modifier: Modifier) {
    var broken by remember(url, LocalFetchedAt.current) { mutableStateOf(false) }
    if (url == null || broken) return
    Surface(modifier.clip(RoundedCornerShape(6.dp)), color = MaterialTheme.colorScheme.surfaceVariant) {
        AsyncImage(url, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { broken = true })
    }
}

@Composable
private fun Loading() = Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }

@Composable
private fun Failure(savedAt: Long?, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (savedAt == null) "Could not load the news. Check your internet connection."
            else "Could not refresh. Showing stories saved " + DateUtils.getRelativeTimeSpanString(savedAt) + ".",
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error,
        )
        TextButton(retry) { Text("Try again") }
    }
}
