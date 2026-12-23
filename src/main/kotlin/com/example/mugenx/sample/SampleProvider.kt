package com.example.mugenx.sample

import com.rix.mugenx.core.model.CatalogNode
import com.rix.mugenx.core.model.HomeSectionDef
import com.rix.mugenx.core.model.MediaDetails
import com.rix.mugenx.core.model.MediaItem
import com.rix.mugenx.core.model.PagedResult
import com.rix.mugenx.core.model.ProviderCatalog
import com.rix.mugenx.core.model.ScheduledRelease
import com.rix.mugenx.core.model.SearchQuery
import com.rix.mugenx.core.providerapi.ContentProvider
import com.rix.mugenx.core.providerapi.FilterOption
import com.rix.mugenx.core.providerapi.PROVIDER_API_VERSION
import com.rix.mugenx.core.providerapi.PlaybackSource
import com.rix.mugenx.core.providerapi.ProviderCapability
import com.rix.mugenx.core.providerapi.ProviderContext
import com.rix.mugenx.core.providerapi.ProviderMetadata
import com.rix.mugenx.core.providerapi.ProviderSetting
import com.rix.mugenx.core.providerapi.SearchFilter
import java.io.File

/**
 * A complete MugenX provider: Blender open movies (Creative Commons) listed in catalog.json.
 * It uses every part of the provider API, so it can be read as a reference:
 *
 * | API                                  | Here                                              |
 * |--------------------------------------|---------------------------------------------------|
 * | metadata                             | id, name, capabilities, API version               |
 * | attach(ProviderContext)              | HTTP client, cache folder, storage, logger        |
 * | search + searchFilters               | text search, type / genre / decade filters, pages |
 * | catalog                              | categories to browse: movies by genre, series, decades |
 * | homeSections + loadHomeSection       | rows defined by the catalog                       |
 * | loadDetails                          | synopsis, genres, seasons and episodes, "more like this" |
 * | loadLinks                            | several sources with quality, HLS, subtitles      |
 * | settings + onSettingsChanged         | quality order, HLS toggle, badge, custom catalog  |
 * | releaseCalendar                      | a weekly schedule mapped onto the requested week  |
 *
 * How MugenX uses this class: it creates it with the no-argument constructor (so keep one), checks
 * metadata.apiVersion, then calls [attach] once. After that any method can be called, also
 * concurrently from several coroutines, so keep shared state thread safe.
 *
 * Errors: an exception thrown from a method is caught by the app and shown to the user, so throw
 * with a readable message. For "this title has no video" return PlaybackSource.Unplayable instead.
 */
class SampleProvider : ContentProvider {

    /*
     * Read by the app before attach(), so it must not depend on the context.
     *
     * apiVersion must be PROVIDER_API_VERSION: the constant is copied in at compile time, so it
     * records the API version of the jars in libs/. MugenX refuses plugins built for a version it
     * does not support.
     */
    override val metadata = ProviderMetadata(
        id = PROVIDER_ID,
        displayName = "Open Movies (Sample)",
        capabilities = setOf(
            ProviderCapability.METADATA_SEARCH,
            ProviderCapability.DETAILS,
            ProviderCapability.STREAMING_LINKS,
            ProviderCapability.HOME_SECTIONS,
            ProviderCapability.RELEASE_CALENDAR,
        ),
        apiVersion = PROVIDER_API_VERSION,
    )

    private lateinit var settings: SampleSettings
    private lateinit var repository: CatalogRepository

    override fun attach(context: ProviderContext) {
        settings = SampleSettings(context.storage)
        repository = CatalogRepository(
            http = context.httpClient,
            cacheDir = File(context.cacheDir, "catalog"),
            logger = context.logger,
            catalogUrl = { settings.catalogUrl },
        )
        context.logger.debug("Attached: plugin ${BuildInfo.VERSION}, MugenX ${context.appVersion}")
    }

    // ------------------------------------------------------------------ Search

    /** Not suspending: built from the catalog already at hand (memory, disk or bundled copy). */
    override fun searchFilters(): List<SearchFilter> {
        val current = if (::repository.isInitialized) repository.peek() else Catalog()
        val decades = current.titles.mapNotNull { it.year?.let { y -> y / 10 * 10 } }.distinct().sortedDescending()
        return listOf(
            SearchFilter(
                id = FILTER_TYPE,
                label = "Type",
                options = listOf(FilterOption(TYPE_MOVIE, "Movies"), FilterOption(TYPE_SERIES, "Series")),
                multiSelect = false,
            ),
            SearchFilter(
                id = FILTER_GENRE,
                label = "Genre",
                options = current.genres.map { FilterOption(it, it) },
            ),
            SearchFilter(
                id = FILTER_DECADE,
                label = "Decade",
                options = decades.map { FilterOption(it.toString(), "${it}s") },
                multiSelect = false,
            ),
        )
    }

    /**
     * [SearchQuery.filters] maps a filter id to the chosen option ids; a missing or empty entry
     * means "any". [SearchQuery.page] starts at 1; return hasMore = true to get the next page.
     */
    override suspend fun search(query: SearchQuery): PagedResult<MediaItem> {
        val text = query.text.trim()
        val type = query.filters[FILTER_TYPE]?.firstOrNull()
        val genres = query.filters[FILTER_GENRE].orEmpty()
        val decade = query.filters[FILTER_DECADE]?.firstOrNull()?.toIntOrNull()

        val matches = repository.get().titles.filter { title ->
            (text.isEmpty() || title.title.contains(text, ignoreCase = true) ||
                title.genres.any { it.equals(text, ignoreCase = true) }) &&
                (type == null || (type == TYPE_SERIES) == (title.type == TitleType.SERIES)) &&
                (genres.isEmpty() || title.genres.any { it in genres }) &&
                (decade == null || title.year?.let { it / 10 * 10 } == decade)
        }
        return matches.toPage(query.page)
    }

    // ------------------------------------------------------------------ Catalog

    /**
     * Categories the user browses without typing. Opening one calls [search] with an empty text and
     * the filters of the category plus those of its parents, so "Movies › Comedy" arrives as
     * type=movie and genre=Comedy. A node without filters only groups its children.
     */
    override suspend fun catalog(): ProviderCatalog {
        val titles = repository.get().titles
        val movies = titles.filter { it.type == TitleType.MOVIE }
        val decades = titles.mapNotNull { it.year?.let { y -> y / 10 * 10 } }.distinct().sortedDescending()
        return ProviderCatalog(
            nodes = listOf(
                CatalogNode(
                    id = "movies",
                    label = "Movies",
                    filters = mapOf(FILTER_TYPE to setOf(TYPE_MOVIE)),
                    children = movies.flatMap { it.genres }.distinct().sorted().map { genre ->
                        CatalogNode(id = genre, label = genre, filters = mapOf(FILTER_GENRE to setOf(genre)))
                    },
                ),
                CatalogNode(id = "series", label = "Series", filters = mapOf(FILTER_TYPE to setOf(TYPE_SERIES))),
                CatalogNode(
                    id = "decades",
                    label = "Decades",
                    children = decades.map {
                        CatalogNode(id = "$it", label = "${it}s", filters = mapOf(FILTER_DECADE to setOf("$it")))
                    },
                ),
            ),
            browseAll = true, // search with no text and no filters lists everything
        )
    }

    // ------------------------------------------------------------------ Home

    /** Rows this provider adds to Home. The ids come back in [loadHomeSection]. */
    override suspend fun homeSections(): List<HomeSectionDef> =
        repository.get().sections.map { HomeSectionDef(id = it.id, title = it.title) }

    override suspend fun loadHomeSection(sectionId: String, page: Int): PagedResult<MediaItem> {
        val current = repository.get()
        val section = current.sections.firstOrNull { it.id == sectionId }
            ?: return PagedResult(emptyList(), page, hasMore = false)
        return section.titles.mapNotNull(current::title).toPage(page)
    }

    // ------------------------------------------------------------------ Details

    override suspend fun loadDetails(item: MediaItem): MediaDetails {
        val current = repository.get()
        val (titleId, _) = ItemIds.parse(item.id)
        val title = current.title(titleId) ?: throw NoSuchElementException("\"${item.title}\" is no longer in the catalog")

        val moreLikeThis = current.titles
            .filter { it.id != title.id && it.genres.any(title.genres::contains) }
            .sortedByDescending { other -> other.genres.count(title.genres::contains) }
            .take(6)

        return MediaDetails(
            item = title.toMediaItem(PROVIDER_ID, settings.licenseBadge),
            // Creative Commons BY asks to credit the authors: the license goes under the synopsis.
            synopsis = listOfNotNull(title.synopsis, title.license?.let { "License: $it" }).joinToString("\n\n"),
            genres = title.genres,
            cast = emptyList(),
            seasons = title.toSeasons(PROVIDER_ID),
            status = title.status,
            recommendations = moreLikeThis.map { it.toMediaItem(PROVIDER_ID, settings.licenseBadge) },
            nextEpisodeAtEpochMillis = ReleaseSchedule.next(title, System.currentTimeMillis()),
        )
    }

    // ------------------------------------------------------------------ Playback

    /**
     * Called with a movie, or with an episode item built in Mapping.kt (MediaType.EPISODE). A series
     * item can arrive too (e.g. "Play" from a card), so it plays the first episode.
     */
    override suspend fun loadLinks(item: MediaItem): List<PlaybackSource> {
        val (titleId, episodeNumber) = ItemIds.parse(item.id)
        val title = repository.get().title(titleId)
            ?: return listOf(PlaybackSource.Unplayable("This title is no longer in the catalog"))

        if (title.type == TitleType.MOVIE) {
            return playbackSources(title.sources, title.subtitles, settings)
        }
        val episode = title.episodes.firstOrNull { it.number == episodeNumber }
            ?: title.episodes.minByOrNull { it.number }
            ?: return listOf(PlaybackSource.Unplayable("No episodes yet"))
        return playbackSources(episode.sources, episode.subtitles.ifEmpty { title.subtitles }, settings)
    }

    // ------------------------------------------------------------------ Settings

    override fun settings(): List<ProviderSetting> = SampleSettings.definitions

    /** The catalog URL may have changed: load it again on the next request. */
    override fun onSettingsChanged() {
        if (::repository.isInitialized) repository.invalidate()
    }

    // ------------------------------------------------------------------ Release calendar

    /** Only called because metadata declares RELEASE_CALENDAR. Window: start included, end excluded. */
    override suspend fun releaseCalendar(fromEpochMillis: Long, toEpochMillis: Long): List<ScheduledRelease> =
        ReleaseSchedule.slots(repository.get().titles, fromEpochMillis, toEpochMillis).map { slot ->
            ScheduledRelease(
                item = slot.title.toMediaItem(PROVIDER_ID, settings.licenseBadge),
                airingAtEpochMillis = slot.atEpochMillis,
                hasTime = true,
                episodeNumber = slot.episode.number,
                totalEpisodes = slot.title.episodes.size,
                note = slot.episode.title,
            )
        }

    // ------------------------------------------------------------------

    private fun List<CatalogTitle>.toPage(page: Int): PagedResult<MediaItem> {
        val current = page.coerceAtLeast(1)
        val items = drop((current - 1) * PAGE_SIZE).take(PAGE_SIZE)
            .map { it.toMediaItem(PROVIDER_ID, settings.licenseBadge) }
        return PagedResult(items = items, page = current, hasMore = current * PAGE_SIZE < size)
    }

    companion object {
        /** Unique among all providers, and never changed: the app stores it with history and favourites. */
        const val PROVIDER_ID = "sample.openmovies"

        const val PAGE_SIZE = 20

        const val FILTER_TYPE = "type"
        const val FILTER_GENRE = "genre"
        const val FILTER_DECADE = "decade"
        const val TYPE_MOVIE = "movie"
        const val TYPE_SERIES = "series"
    }
}
