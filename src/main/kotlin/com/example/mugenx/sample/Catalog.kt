package com.example.mugenx.sample

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * The format of catalog.json. This is the "site" of the sample: a real provider would parse
 * HTML or call a website's API here instead. Keeping the source separate from the MugenX models
 * (Mapping.kt converts between them) makes the provider easy to test and to adapt.
 */

@Serializable
data class Catalog(
    val schema: Int = 1,
    val sections: List<CatalogSection> = emptyList(),
    val titles: List<CatalogTitle> = emptyList(),
) {
    private val byId by lazy { titles.associateBy { it.id } }

    fun title(id: String): CatalogTitle? = byId[id]

    val genres: List<String> get() = titles.flatMap { it.genres }.distinct().sorted()
}

/** A row on the Home screen, listing title ids in order. */
@Serializable
data class CatalogSection(
    val id: String,
    val title: String,
    val titles: List<String> = emptyList(),
)

@Serializable
enum class TitleType {
    @SerialName("movie") MOVIE,
    @SerialName("series") SERIES,
}

@Serializable
data class CatalogTitle(
    val id: String,
    val type: TitleType,
    val title: String,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val synopsis: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val runtimeMinutes: Int? = null,
    val license: String? = null,
    val status: String? = null,
    /** Movies: the videos. Series keep them on each episode. */
    val sources: List<CatalogSource> = emptyList(),
    val subtitles: List<CatalogSubtitle> = emptyList(),
    val episodes: List<CatalogEpisode> = emptyList(),
    /** Series: a weekly slot, used by the release calendar demo. */
    val airsWeekly: WeeklySlot? = null,
)

@Serializable
data class CatalogEpisode(
    val number: Int,
    val title: String? = null,
    val year: Int? = null,
    val synopsis: String? = null,
    val thumbnail: String? = null,
    val runtimeMinutes: Int? = null,
    val sources: List<CatalogSource> = emptyList(),
    val subtitles: List<CatalogSubtitle> = emptyList(),
)

@Serializable
data class CatalogSource(
    val label: String,
    val url: String,
    /** Vertical resolution in pixels (for HLS, the highest rendition). */
    val quality: Int? = null,
    /** Optional: guessed from the URL when missing (Mapping.kt). */
    val mimeType: String? = null,
)

@Serializable
data class CatalogSubtitle(
    val language: String,
    val label: String? = null,
    val url: String,
)

/** [day] is a java.time.DayOfWeek name (FRIDAY), [time] is HH:mm in the device time zone. */
@Serializable
data class WeeklySlot(
    val day: String,
    val time: String,
)
