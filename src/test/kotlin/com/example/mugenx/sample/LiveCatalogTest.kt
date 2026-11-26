package com.example.mugenx.sample

import com.rix.mugenx.core.model.SearchQuery
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * With the real network: walks the provider like the app does and checks that every video and
 * subtitle URL in catalog.json still answers. Skipped unless LIVE_CHECK=1:
 *
 *   LIVE_CHECK=1 ./gradlew test --tests '*LiveCatalogTest*'
 */
class LiveCatalogTest {

    private val live = System.getenv("LIVE_CHECK") == "1"
    private val http = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()

    @Test
    fun `tour of the provider`() = runBlocking {
        if (!live) return@runBlocking println("LIVE_CHECK not set: skipped")
        // Real network and the published catalog (or the bundled copy if it is not published yet).
        val p = SampleProvider().apply { attach(FakeProviderContext(http)) }
        p.homeSections().forEach { section ->
            println("Home · ${section.title}: " + p.loadHomeSection(section.id, 1).items.joinToString { it.title })
        }
        val sintel = p.search(SearchQuery("sintel")).items.single()
        println("Details: " + p.loadDetails(sintel).synopsis?.lines()?.first())
        p.loadLinks(sintel).forEach { println("Source: $it") }
    }

    @Test
    fun `every URL in the catalog answers`() {
        if (!live) return println("LIVE_CHECK not set: skipped")
        val catalog = CatalogRepository.json.decodeFromString(Catalog.serializer(), File("catalog.json").readText())
        val urls = catalog.titles.flatMap { t ->
            listOfNotNull(t.poster) + t.sources.map { it.url } + t.subtitles.map { it.url } +
                t.episodes.flatMap { e -> listOfNotNull(e.thumbnail) + e.sources.map { it.url } + e.subtitles.map { it.url } }
        }.distinct()

        val broken = urls.mapNotNull { url ->
            // A ranged GET: some hosts refuse HEAD, and nobody wants to download a whole film.
            val request = Request.Builder().url(url).header("Range", "bytes=0-1023").build()
            val code = runCatching { http.newCall(request).execute().use { it.code } }.getOrElse { -1 }
            println("$code $url")
            if (code in 200..299) null else "$code $url"
        }
        assertTrue(broken.isEmpty(), "Broken URLs:\n" + broken.joinToString("\n"))
    }
}
