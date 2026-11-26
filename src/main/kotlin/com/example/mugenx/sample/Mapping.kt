package com.example.mugenx.sample

import com.rix.mugenx.core.model.Episode
import com.rix.mugenx.core.model.MediaItem
import com.rix.mugenx.core.model.MediaType
import com.rix.mugenx.core.model.Season
import com.rix.mugenx.core.providerapi.PlaybackSource
import com.rix.mugenx.core.providerapi.SubtitleTrack

/*
 * From catalog entries to MugenX models.
 *
 * MediaItem is how the app refers to a title: it stores it in history, favourites and Continue
 * watching, and hands it back to loadDetails/loadLinks. Two rules:
 * - sourceProviderId must be this provider's metadata.id, or the app asks another provider;
 * - id must be enough to find the title again later (even after an app restart), so it is
 *   usually a stable key or the page URL, never a list index.
 */

/** Ids of the items this provider creates: "sintel" for a title, "caminandes/2" for an episode. */
internal object ItemIds {
    fun episode(titleId: String, number: Int) = "$titleId/$number"

    /** (title id, episode number or null). */
    fun parse(id: String): Pair<String, Int?> {
        val slash = id.lastIndexOf('/')
        if (slash < 0) return id to null
        return id.substring(0, slash) to id.substring(slash + 1).toIntOrNull()
    }
}

internal fun CatalogTitle.toMediaItem(providerId: String, licenseBadge: Boolean) = MediaItem(
    id = id,
    sourceProviderId = providerId,
    type = if (type == TitleType.SERIES) MediaType.TV_SHOW else MediaType.MOVIE,
    title = title,
    posterUrl = poster,
    backdropUrl = backdrop,
    year = year,
    // Short labels drawn on the poster.
    badges = listOfNotNull(
        license?.substringBefore(" ·")?.takeIf { licenseBadge },
        if (type == TitleType.SERIES) "${episodes.size} EP" else null,
    ),
)

internal fun CatalogTitle.toSeasons(providerId: String): List<Season> {
    if (type != TitleType.SERIES || episodes.isEmpty()) return emptyList()
    val episodes = episodes.sortedBy { it.number }.map { e ->
        Episode(
            // The item passed to loadLinks when the user plays this episode.
            item = MediaItem(
                id = ItemIds.episode(id, e.number),
                sourceProviderId = providerId,
                type = MediaType.EPISODE,
                title = listOfNotNull(title, e.title).joinToString(" · "),
                posterUrl = e.thumbnail ?: poster,
                backdropUrl = backdrop,
                year = e.year ?: year,
            ),
            seasonNumber = 1,
            episodeNumber = e.number,
            title = e.title,
            thumbnailUrl = e.thumbnail,
            synopsis = e.synopsis,
            runtimeMinutes = e.runtimeMinutes,
        )
    }
    return listOf(Season(number = 1, episodes = episodes))
}

/**
 * Sources for the player. Media3Playable is played inside MugenX (MP4, HLS, DASH…); headers
 * are sent with every request (Referer, User-Agent… when a site needs them).
 */
internal fun playbackSources(
    sources: List<CatalogSource>,
    subtitles: List<CatalogSubtitle>,
    settings: SampleSettings,
): List<PlaybackSource> {
    val tracks = subtitles.map {
        SubtitleTrack(uri = it.url, mimeType = subtitleMimeType(it.url), language = it.language, label = it.label)
    }
    val usable = sources.filter { settings.offerHls || !it.isHls }
    if (usable.isEmpty()) return listOf(PlaybackSource.Unplayable("No video available for this title"))
    val ordered = if (settings.preferDataSaver) {
        usable.sortedBy { it.quality ?: Int.MAX_VALUE }
    } else {
        usable.sortedByDescending { it.quality ?: 0 }
    }
    return ordered.map {
        PlaybackSource.Media3Playable(
            uri = it.url,
            mimeType = it.mimeType ?: videoMimeType(it.url),
            subtitles = tracks,
            label = it.label,
            quality = it.quality,
        )
    }
}

private val CatalogSource.isHls get() = (mimeType ?: videoMimeType(url)) == MIME_HLS

private const val MIME_HLS = "application/x-mpegURL"

/** null lets the player detect the format from the content. */
internal fun videoMimeType(url: String): String? {
    val path = url.substringBefore('?').lowercase()
    return when {
        path.endsWith(".m3u8") -> MIME_HLS
        path.endsWith(".mpd") -> "application/dash+xml"
        path.endsWith(".mp4") || path.endsWith(".m4v") -> "video/mp4"
        path.endsWith(".webm") -> "video/webm"
        else -> null
    }
}

internal fun subtitleMimeType(url: String): String =
    if (url.substringBefore('?').lowercase().endsWith(".vtt")) "text/vtt" else "application/x-subrip"
