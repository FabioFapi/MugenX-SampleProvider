package com.example.mugenx.sample

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * The release calendar demo: a series with a weekly slot "airs" one of its episodes on that
 * weekday every week, cycling through them. A real provider would read the site's schedule.
 *
 * This is the usual work for a site that only publishes a weekday per title: map the weekday onto
 * the dates of the window MugenX asks for, in the device time zone.
 */
internal object ReleaseSchedule {

    data class Slot(val title: CatalogTitle, val episode: CatalogEpisode, val atEpochMillis: Long)

    fun slots(
        titles: List<CatalogTitle>,
        fromEpochMillis: Long,
        toEpochMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Slot> {
        val from = Instant.ofEpochMilli(fromEpochMillis).atZone(zone)
        val to = Instant.ofEpochMilli(toEpochMillis).atZone(zone)
        return titles.flatMap { title -> slotsOf(title, from, to) }.sortedBy { it.atEpochMillis }
    }

    /** The next slot of [title] after [nowEpochMillis], for the countdown on the details screen. */
    fun next(title: CatalogTitle, nowEpochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val from = Instant.ofEpochMilli(nowEpochMillis).atZone(zone)
        return slotsOf(title, from, from.plusDays(8)).firstOrNull { it.atEpochMillis > nowEpochMillis }?.atEpochMillis
    }

    private fun slotsOf(title: CatalogTitle, from: ZonedDateTime, to: ZonedDateTime): List<Slot> {
        val weekly = title.airsWeekly ?: return emptyList()
        val episodes = title.episodes.sortedBy { it.number }.ifEmpty { return emptyList() }
        val day = runCatching { DayOfWeek.valueOf(weekly.day.uppercase()) }.getOrNull() ?: return emptyList()
        val time = runCatching { LocalTime.parse(weekly.time) }.getOrNull() ?: return emptyList()

        val slots = mutableListOf<Slot>()
        var date = from.toLocalDate()
        while (!date.isAfter(to.toLocalDate())) {
            if (date.dayOfWeek == day) {
                val at = date.atTime(time).atZone(from.zone)
                // Window: start included, end excluded.
                if (!at.isBefore(from) && at.isBefore(to)) {
                    // Same episode for the same week on every device: count weeks since the epoch.
                    val week = ChronoUnit.WEEKS.between(EPOCH_MONDAY, date)
                    val episode = episodes[Math.floorMod(week, episodes.size.toLong()).toInt()]
                    slots += Slot(title, episode, at.toInstant().toEpochMilli())
                }
            }
            date = date.plusDays(1)
        }
        return slots
    }

    private val EPOCH_MONDAY = java.time.LocalDate.of(1970, 1, 5)
}
