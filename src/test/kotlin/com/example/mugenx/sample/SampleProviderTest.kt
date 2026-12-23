package com.example.mugenx.sample

import com.rix.mugenx.core.model.CatalogNode
import com.rix.mugenx.core.model.MediaItem
import com.rix.mugenx.core.model.MediaType
import com.rix.mugenx.core.model.SearchQuery
import com.rix.mugenx.core.providerapi.PROVIDER_API_VERSION
import com.rix.mugenx.core.providerapi.PlaybackSource
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The provider driven the way MugenX drives it (constructor → attach → calls), without the network:
 * the HTTP client answers with the catalog.json of this repository.
 */
class SampleProviderTest {

    private val catalogText = File("catalog.json").readText()

    private fun provider(settings: Map<String, String> = emptyMap(), requests: MutableList<String>? = null) =
        SampleProvider().apply {
            attach(FakeProviderContext(FakeProviderContext.offlineClient(catalogText, requests = requests), settings))
        }

    private fun item(id: String, type: MediaType = MediaType.MOVIE) =
        MediaItem(id = id, sourceProviderId = SampleProvider.PROVIDER_ID, type = type, title = id, posterUrl = null, backdropUrl = null, year = null)

    @Test
    fun `metadata is built for the API version in libs`() {
        val metadata = SampleProvider().metadata
        assertEquals(PROVIDER_API_VERSION, metadata.apiVersion)
        assertEquals("sample.openmovies", metadata.id)
    }

    @Test
    fun `catalog is consistent`() {
        val catalog = CatalogRepository.json.decodeFromString(Catalog.serializer(), catalogText)
        assertEquals(catalog.titles.size, catalog.titles.map { it.id }.toSet().size, "duplicate title ids")
        catalog.sections.forEach { section ->
            section.titles.forEach { assertNotNull(catalog.title(it), "section ${section.id}: unknown title $it") }
        }
        catalog.titles.forEach { title ->
            assertTrue('/' !in title.id, "${title.id}: '/' is reserved for episode ids")
            when (title.type) {
                TitleType.MOVIE -> assertTrue(title.sources.isNotEmpty(), "${title.id} has no sources")
                TitleType.SERIES -> title.episodes.forEach { assertTrue(it.sources.isNotEmpty(), "${title.id} ep ${it.number}") }
            }
        }
    }

    @Test
    fun `every item belongs to this provider`() = runBlocking {
        val p = provider()
        val items = p.search(SearchQuery("")).items + p.loadDetails(item("caminandes", MediaType.TV_SHOW)).seasons.flatMap { s -> s.episodes.map { it.item } }
        assertTrue(items.isNotEmpty())
        items.forEach { assertEquals(SampleProvider.PROVIDER_ID, it.sourceProviderId, it.id) }
    }

    @Test
    fun `search by text and filters`() = runBlocking {
        val p = provider()
        assertEquals(listOf("sintel"), p.search(SearchQuery("SINTEL")).items.map { it.id })
        assertEquals(
            listOf("caminandes"),
            p.search(SearchQuery("", filters = mapOf(SampleProvider.FILTER_TYPE to setOf(SampleProvider.TYPE_SERIES)))).items.map { it.id },
        )
        val sciFi = p.search(SearchQuery("", filters = mapOf(SampleProvider.FILTER_GENRE to setOf("Sci-Fi")))).items.map { it.id }
        assertEquals(setOf("elephants-dream", "tears-of-steel"), sciFi.toSet())
        val noughties = p.search(SearchQuery("", filters = mapOf(SampleProvider.FILTER_DECADE to setOf("2000")))).items.map { it.id }
        assertEquals(setOf("big-buck-bunny", "elephants-dream"), noughties.toSet())
    }

    @Test
    fun `filters list the catalog genres once it is loaded`() = runBlocking {
        val p = provider()
        p.search(SearchQuery(""))
        val genre = p.searchFilters().first { it.id == SampleProvider.FILTER_GENRE }
        assertTrue(genre.options.any { it.id == "Animation" })
    }

    @Test
    fun `every category lists titles`() = runBlocking {
        val p = provider()
        val catalog = p.catalog()
        assertEquals(listOf("movies", "series", "decades"), catalog.nodes.map { it.id })
        assertTrue(catalog.browseAll && p.search(SearchQuery("")).items.isNotEmpty())

        // Like the app: an empty search with the filters of the category and of those above it.
        suspend fun visit(node: CatalogNode, inherited: Map<String, Set<String>>) {
            val filters = inherited + node.filters
            assertTrue(p.search(SearchQuery("", filters = filters)).items.isNotEmpty(), "${node.id} is empty")
            assertEquals(node.children.size, node.children.map { it.id }.toSet().size, "${node.id}: duplicate ids")
            node.children.forEach { visit(it, filters) }
        }
        catalog.nodes.forEach { visit(it, emptyMap()) }

        val comedies = catalog.nodes.first().let { it.filters + it.children.first { c -> c.id == "Comedy" }.filters }
        assertTrue(p.search(SearchQuery("", filters = comedies)).items.all { it.type == MediaType.MOVIE })
    }

    @Test
    fun `home rows come from the catalog`() = runBlocking {
        val p = provider()
        val sections = p.homeSections()
        assertEquals(listOf("featured", "series", "classics"), sections.map { it.id })
        val featured = p.loadHomeSection("featured", 1)
        assertEquals("sintel", featured.items.first().id)
        assertEquals(false, featured.hasMore)
        assertTrue(p.loadHomeSection("unknown", 1).items.isEmpty())
    }

    @Test
    fun `series details list episodes that can be played`() = runBlocking {
        val p = provider()
        val details = p.loadDetails(item("caminandes", MediaType.TV_SHOW))
        val episodes = details.seasons.single().episodes
        assertEquals(listOf(1, 2, 3), episodes.map { it.episodeNumber })
        assertTrue(episodes.all { it.item.type == MediaType.EPISODE })
        assertNotNull(details.nextEpisodeAtEpochMillis)

        val links = p.loadLinks(episodes[1].item)
        val source = assertIs<PlaybackSource.Media3Playable>(links.single())
        assertTrue(source.uri.contains("gran_dillama"))
        assertEquals(1080, source.quality)
    }

    @Test
    fun `movie links follow the quality setting and carry subtitles`() = runBlocking {
        val best = provider().loadLinks(item("sintel")).map { it as PlaybackSource.Media3Playable }
        assertEquals(listOf(872, 240), best.map { it.quality })
        assertEquals(listOf("en", "it"), best.first().subtitles.map { it.language })
        assertEquals("video/mp4", best.first().mimeType)

        val saver = provider(mapOf(SampleSettings.KEY_QUALITY to SampleSettings.QUALITY_SAVER)).loadLinks(item("sintel"))
        assertEquals(240, (saver.first() as PlaybackSource.Media3Playable).quality)
    }

    @Test
    fun `HLS can be turned off`() = runBlocking {
        val withHls = provider().loadLinks(item("big-buck-bunny")).map { (it as PlaybackSource.Media3Playable).mimeType }
        assertTrue("application/x-mpegURL" in withHls)
        val withoutHls = provider(mapOf(SampleSettings.KEY_HLS to "false")).loadLinks(item("big-buck-bunny"))
            .map { (it as PlaybackSource.Media3Playable).mimeType }
        assertEquals(listOf("video/mp4"), withoutHls)
    }

    @Test
    fun `unknown title is unplayable, not a crash`() = runBlocking {
        assertIs<PlaybackSource.Unplayable>(provider().loadLinks(item("gone")).single())
    }

    @Test
    fun `custom catalog URL from settings is used`() = runBlocking {
        val requests = mutableListOf<String>()
        provider(mapOf(SampleSettings.KEY_CATALOG_URL to "https://example.com/my.json"), requests).homeSections()
        assertEquals(listOf("https://example.com/my.json"), requests)
    }

    @Test
    fun `falls back to the bundled catalog when offline`() = runBlocking {
        val context = FakeProviderContext(FakeProviderContext.offlineClient(code = 503))
        val p = SampleProvider().apply { attach(context) }
        assertTrue(p.search(SearchQuery("sintel")).items.isNotEmpty())
        assertTrue(context.logLines.any { it.startsWith("W Catalog download failed") })
    }

    @Test
    fun `calendar puts one episode on each Friday of the window`() {
        val zone = ZoneId.of("Europe/Rome")
        val monday = LocalDate.of(2026, 11, 23)
        val from = monday.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = monday.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
        val catalog = CatalogRepository.json.decodeFromString(Catalog.serializer(), catalogText)

        val slots = ReleaseSchedule.slots(catalog.titles, from, to, zone)
        val slot = slots.single()
        val at = java.time.Instant.ofEpochMilli(slot.atEpochMillis).atZone(zone)
        assertEquals(DayOfWeek.FRIDAY, at.dayOfWeek)
        assertEquals(18, at.hour)
        // The following week airs the next episode.
        val next = ReleaseSchedule.slots(catalog.titles, to, to + 7 * 86_400_000L, zone).single()
        assertEquals(slot.episode.number % 3 + 1, next.episode.number)
    }

    @Test
    fun `episode ids round trip`() {
        assertEquals("caminandes" to 2, ItemIds.parse(ItemIds.episode("caminandes", 2)))
        assertEquals("sintel" to null, ItemIds.parse("sintel"))
    }
}
