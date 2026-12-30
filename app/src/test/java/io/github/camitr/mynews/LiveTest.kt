package io.github.camitr.mynews

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.decode.BitmapFactoryDecoder
import coil3.request.allowHardware
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Checks the real feeds and saves screenshots. Skipped unless asked for:
 * LIVE_SHOTS=/some/folder ./gradlew testDebugUnitTest --rerun
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class LiveTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun everySourceAnswers() {
        val dir = System.getenv("LIVE_SHOTS")
        assumeTrue(dir != null)
        val now = System.currentTimeMillis()
        val store = NewsStore(compose.activity.filesDir)
        val editions = runBlocking { Category.entries.map { async { it to store.refresh(it) } }.awaitAll().toMap() }
        File(dir, "live.txt").writeText(editions.entries.joinToString("\n\n") { (c, e) ->
            "${c.label}, unreachable ${e.unreachable}\n" + e.articles.take(10).joinToString("\n") {
                "  ${it.source} | ${(now - it.time) / HOUR}h | ${it.title}" } })

        // The simulated phone lacks Android's ImageDecoder, so use the older one here.
        SingletonImageLoader.setSafe { ImageLoader.Builder(it).allowHardware(false).components { add(BitmapFactoryDecoder.Factory()) }.build() }
        var dark by mutableStateOf(false)
        var hackerNews by mutableStateOf(false)
        compose.setContent { NewsTheme(dark) { NewsScreen(editions.mapValues { Section(it.value) }, { _, _ -> }, {}, hackerNews) } }
        fun shot(name: String) {
            repeat(12) { Thread.sleep(250); compose.waitForIdle() }
            compose.runOnUiThread {
                val view = compose.activity.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        shot("home")
        compose.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(12)
        shot("home-lower")
        hackerNews = true
        compose.onNodeWithText("Tech").performClick()
        shot("hacker-news")
        dark = true
        compose.onNodeWithText("Sport").performScrollTo().performClick()
        shot("sport-dark")
        editions.forEach { (c, e) -> assertEquals("${c.label} sources", emptyList<String>(), e.unreachable) }
    }
}
