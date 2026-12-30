package io.github.camitr.mynews

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Section(val edition: Edition? = null, val loading: Boolean = false, val failed: Boolean = false)

private const val FRESH_MS = 15 * 60_000L

class NewsViewModel(app: Application) : AndroidViewModel(app) {
    private val store = NewsStore(app.filesDir)
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val sections = mutableStateMapOf<Category, Section>()
    var hackerNews by mutableStateOf(prefs.getBoolean("hackerNews", false))
        private set

    fun chooseHackerNews(on: Boolean) {
        hackerNews = on
        prefs.edit().putBoolean("hackerNews", on).apply()
        load(listOf(if (on) Category.HACKER_NEWS else Category.TECH))
    }

    /** Shows the saved copy at once, then fetches unless it is recent. */
    fun load(categories: List<Category>, force: Boolean = false) = categories.forEach { category ->
        val before = sections[category] ?: Section()
        if (before.loading) return@forEach
        sections[category] = before.copy(loading = true)
        viewModelScope.launch {
            val saved = before.edition ?: withContext(Dispatchers.IO) { store.load(category) }
            if (!force && saved != null && System.currentTimeMillis() - saved.fetchedAt in 0..FRESH_MS) {
                sections[category] = Section(saved)
                return@launch
            }
            sections[category] = Section(saved, loading = true)
            sections[category] = try {
                Section(store.refresh(category))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Section(saved, failed = true)
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val vm = viewModel<NewsViewModel>()
            LifecycleStartEffect(Unit) {
                vm.load((Category.home(vm.hackerNews) + vm.sections.keys).distinct())
                onStopOrDispose { }
            }
            NewsTheme { NewsScreen(vm.sections, vm::load, { openArticle(this, it.link) }, vm.hackerNews, vm::chooseHackerNews) }
        }
    }
}

private fun openArticle(context: Context, link: String) = try {
    CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, link.toUri())
} catch (e: ActivityNotFoundException) {
    Toast.makeText(context, "Install a web browser to read this story", Toast.LENGTH_LONG).show()
}
