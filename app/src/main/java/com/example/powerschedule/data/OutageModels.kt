package com.example.powerschedule.data

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class IntervalType {
    ON,
    OUTAGE
}

@Immutable
data class TimeInterval(
    val startMinutes: Int, // 0..1440
    val endMinutes: Int,   // 0..1440 (1440 == 24:00)
    val type: IntervalType
) {
    val durationMinutes: Int get() = (endMinutes - startMinutes).coerceAtLeast(0)

    fun formatStart(): String = formatMinutes(startMinutes)
    fun formatEnd(): String = formatMinutes(endMinutes)
    fun formatRange(): String = "${formatStart()} – ${formatEnd()}"

    fun containsMinute(minuteOfDay: Int): Boolean =
        minuteOfDay >= startMinutes && minuteOfDay < endMinutes

    companion object {
        fun formatMinutes(totalMinutes: Int): String {
            val clamped = totalMinutes.coerceIn(0, 1440)
            if (clamped == 1440) return "24:00"
            val h = clamped / 60
            val m = clamped % 60
            return "%02d:%02d".format(Locale.ROOT, h, m)
        }

        fun formatDurationShort(minutes: Int): String {
            val safe = minutes.coerceAtLeast(0)
            val h = safe / 60
            val m = safe % 60
            return when {
                h > 0 && m > 0 -> "$h год $m хв"
                h > 0 -> "$h год"
                else -> "$m хв"
            }
        }

        fun formatDurationCompact(minutes: Int): String {
            val safe = minutes.coerceAtLeast(0)
            val h = safe / 60
            val m = safe % 60
            return when {
                h > 0 && m > 0 -> "$h год $m хв"
                h > 0 -> "$h год"
                else -> "$m хв"
            }
        }
    }
}

enum class HourCellStatus {
    ON,
    PARTIAL_OUTAGE,
    OUTAGE,
    UNKNOWN
}

@Immutable
data class HourCell(
    val hour: Int, // 0..23
    val status: HourCellStatus,
    val outageMinutes: Int
)

@Immutable
data class DaySchedule(
    val settlement: String,
    val street: String,
    val queueLabel: String,
    val dateLabel: String,
    val intervals: List<TimeInterval>,
    val sourceUrl: String,
    val fetchedAtMillis: Long,
    val isFromCache: Boolean = false,
    val isPartialForecast: Boolean = false
) {
    val outageIntervals: List<TimeInterval> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        intervals.filter { it.type == IntervalType.OUTAGE }
    }

    val totalOutageMinutes: Int by lazy(LazyThreadSafetyMode.PUBLICATION) {
        outageIntervals.sumOf { it.durationMinutes }
    }

    private val cachedHourlyCells: List<HourCell> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        computeHourlyCells()
    }

    fun hasSameContentAs(other: DaySchedule?): Boolean {
        if (other == null) return false
        return settlement == other.settlement &&
            street == other.street &&
            queueLabel == other.queueLabel &&
            dateLabel == other.dateLabel &&
            isPartialForecast == other.isPartialForecast &&
            intervals == other.intervals
    }

    fun buildHourlyCells(): List<HourCell> = cachedHourlyCells

    private fun computeHourlyCells(): List<HourCell> {
        if (isPartialForecast && outageIntervals.isEmpty()) {
            return (0..23).map { hour ->
                HourCell(hour = hour, status = HourCellStatus.UNKNOWN, outageMinutes = 0)
            }
        }
        val lastOutageEndHour = if (isPartialForecast && outageIntervals.isNotEmpty()) {
            val maxEndMinutes = outageIntervals.maxOf { it.endMinutes }
            // e.g. 12:30 -> 750 -> ceil(750 / 60) = 13, so hours 13..23 are UNKNOWN
            (maxEndMinutes + 59) / 60
        } else {
            24
        }

        return (0..23).map { hour ->
            if (isPartialForecast && hour >= lastOutageEndHour) {
                return@map HourCell(hour = hour, status = HourCellStatus.UNKNOWN, outageMinutes = 0)
            }
            val hourStart = hour * 60
            val hourEnd = hourStart + 60
            val outageMins = outageIntervals.sumOf { interval ->
                val overlapStart = maxOf(hourStart, interval.startMinutes)
                val overlapEnd = minOf(hourEnd, interval.endMinutes)
                (overlapEnd - overlapStart).coerceAtLeast(0)
            }
            val status = when {
                outageMins <= 0 -> HourCellStatus.ON
                outageMins >= 60 -> HourCellStatus.OUTAGE
                else -> HourCellStatus.PARTIAL_OUTAGE
            }
            HourCell(hour = hour, status = status, outageMinutes = outageMins)
        }
    }

    fun activeIntervalAt(minuteOfDay: Int): TimeInterval? {
        return intervals.firstOrNull { it.containsMinute(minuteOfDay) }
    }

    fun nextOppositeIntervalAfter(current: TimeInterval?): TimeInterval? {
        if (current == null) return null
        return intervals.firstOrNull { it.startMinutes >= current.endMinutes && it.type != current.type }
    }

    fun upcomingAndCurrentIntervals(minuteOfDay: Int): List<TimeInterval> {
        val relevant = intervals.filter { it.endMinutes > minuteOfDay }
        // Display in descending chronological order like the design HTML:
        // furthest future interval at top, currently active interval highlighted at bottom.
        return relevant.sortedByDescending { it.startMinutes }
    }

    companion object {
        private val UK_LOCALE: Locale by lazy(LazyThreadSafetyMode.PUBLICATION) {
            Locale.forLanguageTag("uk")
        }
        private val DATE_FORMATTER: DateTimeFormatter by lazy(LazyThreadSafetyMode.PUBLICATION) {
            DateTimeFormatter.ofPattern("EEE, d MMM", UK_LOCALE)
        }

        fun formatTodayLabel(date: LocalDate = LocalDate.now()): String {
            return date.format(DATE_FORMATTER)
                .replace(".", "")
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(UK_LOCALE) else it.toString() }
        }

        fun formatCurrentTime(time: LocalTime = LocalTime.now()): String {
            return "%02d:%02d".format(Locale.ROOT, time.hour, time.minute)
        }

        fun emptyTomorrowPlaceholder(sourceUrl: String): DaySchedule {
            val tomorrowDate = LocalDate.now().plusDays(1)
            return DaySchedule(
                settlement = "смт. Краснокутськ",
                street = "",
                queueLabel = "4 черга · 2 підгрупа",
                dateLabel = formatTodayLabel(tomorrowDate),
                intervals = emptyList(),
                sourceUrl = sourceUrl,
                fetchedAtMillis = 0L,
                isFromCache = false,
                isPartialForecast = true
            )
        }

        private val DEFAULT_FALLBACK_INTERVALS = listOf(
            TimeInterval(0, 7 * 60, IntervalType.ON),
            TimeInterval(7 * 60, 7 * 60 + 30, IntervalType.OUTAGE),
            TimeInterval(7 * 60 + 30, 12 * 60 + 30, IntervalType.ON),
            TimeInterval(12 * 60 + 30, 13 * 60 + 30, IntervalType.OUTAGE),
            TimeInterval(13 * 60 + 30, 18 * 60 + 30, IntervalType.ON),
            TimeInterval(18 * 60 + 30, 21 * 60 + 30, IntervalType.OUTAGE),
            TimeInterval(21 * 60 + 30, 1440, IntervalType.ON),
        )

        fun defaultFallback(sourceUrl: String): DaySchedule {
            // Avoid touching EnergyUaParser on cold-start Frame 0 (zero Regex compilation on Main Thread)
            return DaySchedule(
                settlement = "смт. Краснокутськ",
                street = "вул. Базарна",
                queueLabel = "4 черга · 2 підгрупа",
                dateLabel = formatTodayLabel(),
                intervals = DEFAULT_FALLBACK_INTERVALS,
                sourceUrl = sourceUrl,
                fetchedAtMillis = 0L,
                isFromCache = true
            )
        }
    }
}

@Immutable
data class ChangelogEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val timeLabel: String,
    val timestampMillis: Long
)

enum class ScheduleFilter {
    ALL,
    OUTAGES_ONLY
}

enum class SyncState {
    IDLE,
    SYNCING,
    SUCCESS,
    ERROR
}

enum class ScheduleDay {
    TODAY,
    TOMORROW
}

@Immutable
data class LiveNotice(
    val text: String,
    val timeLabel: String,
    val isPowerReturning: Boolean,
    val timestampMillis: Long
) {
    fun isFresh(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val ageMillis = nowMillis - timestampMillis
        return ageMillis in 0..LIVE_NOTICE_TTL_MILLIS
    }

    companion object {
        const val LIVE_NOTICE_TTL_MILLIS = 30 * 60 * 1000L // 30 minutes
    }
}

@Immutable
data class ScheduleUiState(
    val schedule: DaySchedule,
    val tomorrowSchedule: DaySchedule? = null,
    val liveNotice: LiveNotice? = null,
    val selectedDay: ScheduleDay = ScheduleDay.TODAY,
    val filter: ScheduleFilter = ScheduleFilter.ALL,
    val syncState: SyncState = SyncState.IDLE,
    val syncStatusText: String = "Очікування синхронізації",
    val syncHeadline: String = "Джерело підключено",
    val changelog: List<ChangelogEntry> = emptyList(),
    val isChangelogExpanded: Boolean = false,
    val currentMinuteOfDay: Int = LocalTime.now().let { it.hour * 60 + it.minute },
    val currentSecondOfMinute: Int = LocalTime.now().second,
    val currentTimeLabel: String = DaySchedule.formatCurrentTime(),
    val nowMillis: Long = System.currentTimeMillis(),
    val isCacheLoaded: Boolean = false
) {
    val activeSchedule: DaySchedule
        get() = if (selectedDay == ScheduleDay.TOMORROW && tomorrowSchedule != null) {
            tomorrowSchedule
        } else {
            schedule
        }

    val activeLiveNotice: LiveNotice?
        get() = liveNotice?.takeIf { it.isFresh(nowMillis) }
}
