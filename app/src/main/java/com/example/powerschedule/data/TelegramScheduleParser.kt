package com.example.powerschedule.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TelegramPost(
    val id: String,
    val publishedAt: Instant,
    val text: String
)

data class TelegramParseResult(
    val todaySchedule: DaySchedule?,
    val tomorrowSchedule: DaySchedule?,
    val latestSchedule: DaySchedule?,
    val liveNotice: LiveNotice?,
    val changelog: List<ChangelogEntry>,
    val matchedPostsCount: Int
)

object TelegramScheduleParser {

    const val DEFAULT_CHANNEL_URL = "https://t.me/s/krasnokutsk_news"

    private val KYIV_ZONE by lazy(LazyThreadSafetyMode.PUBLICATION) { ZoneId.of("Europe/Kyiv") }
    private val UK_LOCALE by lazy(LazyThreadSafetyMode.PUBLICATION) { Locale.forLanguageTag("uk") }
    private val DATE_FORMATTER by lazy(LazyThreadSafetyMode.PUBLICATION) {
        DateTimeFormatter.ofPattern("EEE, d MMM", UK_LOCALE)
    }
    private val TIME_FORMATTER by lazy(LazyThreadSafetyMode.PUBLICATION) {
        DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    }

    private const val MESSAGE_WRAP_MARKER = "<div class=\"tgme_widget_message_wrap"
    private const val POST_ID_MARKER = "data-post=\""
    private const val DATETIME_MARKER = "<time datetime=\""
    private const val MESSAGE_TEXT_MARKER = "tgme_widget_message_text"

    private val TAG_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("<[^>]+>") }
    private val WHITESPACE_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("\\s+") }
    private val BR_TAG_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    }
    private val BLOCK_END_TAG_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex("</(p|div|li)>", RegexOption.IGNORE_CASE)
    }
    private val LEADING_SYMBOL_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex("^[!‼❗💡\\s]+")
    }

    // Keywords indicating a post IS about electricity/power outages
    private val POWER_INCLUDE_KEYWORDS = listOf(
        "без світла", "без света",
        "відключення", "отключение",
        "відключення світла", "отключение света",
        "електропостачан", "электроснабж",
        "повернення світла", "повернення електропостач",
        "відновлення електро", "подачу електро",
        "світло буде", "свет будет",
        "з'явиться світло", "зʼявиться світло",
        "очікується включ", "увімкнення",
        "графік", "график",
        "💡"
    )

    // Keywords indicating unrelated news/ads even if they mention general words
    private val NOISE_EXCLUDE_KEYWORDS = listOf(
        "парфумер", "знижк", "оптов", "флакон",
        "бпла", "вибух", "реактивн", "шахед",
        "вічна пам", "герою"
    )

    // Matches explicit Ukrainian/Russian date like "22 грудня", "19 декабря"
    private val EXPLICIT_DATE_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "(\\d{1,2})\\s+(січня|лютого|березня|квітня|травня|червня|липня|серпня|вересня|жовтня|листопада|грудня|января|февраля|марта|апреля|мая|июня|июля|августа|сентября|октября|ноября|декабря)",
            option = RegexOption.IGNORE_CASE
        )
    }

    private val SINGLE_TIME_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex("(\\d{1,2})[:.](\\d{2})")
    }

    // Matches ranges like "07:00-14:00", "17:30 – 21:00", "з 08:00 до 12:30"
    private val TIME_RANGE_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "(?:з|с|від|от)?\\s*(\\d{1,2})[:.](\\d{2})\\s*(?:[-–—−]|до|по)\\s*(\\d{1,2})[:.](\\d{2})",
            option = RegexOption.IGNORE_CASE
        )
    }

    private val NO_OUTAGE_KEYWORDS = listOf(
        "відключень не заплановано",
        "відключення не плануються",
        "відключень не буде",
        "отключений не запланировано",
        "отключений нет",
        "без відключень"
    )

    fun parseChannelHtml(
        html: String,
        sourceUrl: String = DEFAULT_CHANNEL_URL,
        nowMillis: Long = System.currentTimeMillis(),
        today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(KYIV_ZONE).toLocalDate()
    ): Result<TelegramParseResult> {
        if (html.isBlank()) {
            return Result.failure(IllegalArgumentException("Порожня відповідь від Telegram"))
        }

        val posts = extractPosts(html)
        if (posts.isEmpty()) {
            return Result.failure(IllegalStateException("Пости в каналі не знайдені"))
        }

        val powerPosts = posts.filter { isPowerRelatedPost(it.text) }
        if (powerPosts.isEmpty()) {
            return Result.failure(IllegalStateException("Немає постів про відключення світла"))
        }

        val schedulesByDate = linkedMapOf<LocalDate, DaySchedule>()
        val changelog = mutableListOf<ChangelogEntry>()
        var latestLiveNotice: LiveNotice? = null

        // Iterate oldest -> newest so newer posts override older ones for the same date
        for (post in powerPosts.sortedBy { it.publishedAt }) {
            val postZdt = post.publishedAt.atZone(KYIV_ZONE)
            val postDate = postZdt.toLocalDate()
            val cleanSummary = stripChannelFooter(post.text)
            val timeLabel = postZdt.toLocalTime().format(TIME_FORMATTER)

            val ranges = extractRanges(cleanSummary)
            val mentionsNoOutages = NO_OUTAGE_KEYWORDS.any { cleanSummary.lowercase(Locale.ROOT).contains(it) }

            if (ranges.isNotEmpty() || mentionsNoOutages) {
                val targetDate = resolveTargetDate(cleanSummary, postDate)
                val fullIntervals = EnergyUaParser.buildFullDayIntervals(ranges)
                val schedule = DaySchedule(
                    settlement = "смт. Краснокутськ",
                    street = "",
                    queueLabel = "4 черга · 2 підгрупа",
                    dateLabel = formatDateLabel(targetDate),
                    intervals = fullIntervals,
                    sourceUrl = sourceUrl,
                    fetchedAtMillis = nowMillis,
                    isFromCache = false,
                    isPartialForecast = targetDate.isAfter(today)
                )
                schedulesByDate[targetDate] = schedule

                changelog.add(
                    0,
                    ChangelogEntry(
                        id = post.id,
                        title = firstMeaningfulLine(cleanSummary),
                        subtitle = if (ranges.isNotEmpty()) {
                            "На ${formatDateLabel(targetDate)} · відключень: ${ranges.size}"
                        } else {
                            "На ${formatDateLabel(targetDate)} · без відключень"
                        },
                        timeLabel = timeLabel,
                        timestampMillis = post.publishedAt.toEpochMilli()
                    )
                )
            } else {
                // Live status update like "Очікуємо на повернення світла приблизно о 15:30."
                val headline = firstMeaningfulLine(cleanSummary)
                val lower = headline.lowercase(Locale.ROOT)
                val isReturning = lower.contains("повернення") ||
                    lower.contains("відновлен") ||
                    lower.contains("увімкн") ||
                    lower.contains("ввімкн") ||
                    lower.contains("включ") ||
                    lower.contains("з'явиться") ||
                    lower.contains("зʼявиться") ||
                    lower.contains("скоро буде")
                val noticeEpoch = post.publishedAt.toEpochMilli()
                val ageMillis = nowMillis - noticeEpoch
                if (postDate == today && ageMillis in 0..LiveNotice.LIVE_NOTICE_TTL_MILLIS) {
                    val approxTime = SINGLE_TIME_REGEX.find(headline)?.let { m ->
                        val hh = m.groupValues[1].padStart(2, '0')
                        val mm = m.groupValues[2]
                        "$hh:$mm"
                    }
                    val displayText = when {
                        isReturning && approxTime != null -> "Можливе увімкнення світла ~$approxTime"
                        !isReturning && approxTime != null -> "Очікується відключення світла ~$approxTime"
                        else -> headline
                    }
                    latestLiveNotice = LiveNotice(
                        text = displayText,
                        timeLabel = timeLabel,
                        isPowerReturning = isReturning,
                        timestampMillis = noticeEpoch
                    )
                }
                changelog.add(
                    0,
                    ChangelogEntry(
                        id = post.id,
                        title = headline,
                        subtitle = "Оперативне повідомлення · ${formatDateLabel(postDate)}",
                        timeLabel = timeLabel,
                        timestampMillis = post.publishedAt.toEpochMilli()
                    )
                )
            }
        }

        val todaySchedule = schedulesByDate[today]
        val tomorrowSchedule = schedulesByDate[today.plusDays(1)]
        val latestSchedule = schedulesByDate.entries
            .maxByOrNull { it.key }
            ?.value

        return Result.success(
            TelegramParseResult(
                todaySchedule = todaySchedule,
                tomorrowSchedule = tomorrowSchedule,
                latestSchedule = latestSchedule,
                liveNotice = latestLiveNotice,
                changelog = changelog.take(10),
                matchedPostsCount = powerPosts.size
            )
        )
    }

    internal fun extractPosts(html: String): List<TelegramPost> {
        val result = mutableListOf<TelegramPost>()
        var chunkStart = html.indexOf(MESSAGE_WRAP_MARKER)
        if (chunkStart < 0) return emptyList()

        val len = html.length
        while (chunkStart >= 0 && chunkStart < len) {
            val nextChunk = html.indexOf(MESSAGE_WRAP_MARKER, chunkStart + MESSAGE_WRAP_MARKER.length)
            val chunkEnd = if (nextChunk >= 0) nextChunk else len

            val id = extractQuotedAttr(html, POST_ID_MARKER, chunkStart, chunkEnd)
            val dtRaw = if (id != null) extractQuotedAttr(html, DATETIME_MARKER, chunkStart, chunkEnd) else null
            val textHtml = if (dtRaw != null) extractMessageTextHtml(html, chunkStart, chunkEnd) else null

            if (id != null && dtRaw != null && textHtml != null) {
                val instant = runCatching { Instant.parse(dtRaw) }.getOrNull()
                if (instant != null) {
                    val text = cleanHtml(textHtml)
                    if (text.isNotBlank()) {
                        result.add(TelegramPost(id = id, publishedAt = instant, text = text))
                    }
                }
            }

            chunkStart = nextChunk
        }
        return result
    }

    private fun extractQuotedAttr(source: String, marker: String, from: Int, limit: Int): String? {
        val idx = source.indexOf(marker, from)
        if (idx < 0 || idx >= limit) return null
        val valueStart = idx + marker.length
        val valueEnd = source.indexOf('"', valueStart)
        if (valueEnd <= valueStart || valueEnd > limit) return null
        return source.substring(valueStart, valueEnd)
    }

    private fun extractMessageTextHtml(source: String, from: Int, limit: Int): String? {
        val markerIdx = source.indexOf(MESSAGE_TEXT_MARKER, from, ignoreCase = true)
        if (markerIdx < 0 || markerIdx >= limit) return null
        val tagEnd = source.indexOf('>', markerIdx + MESSAGE_TEXT_MARKER.length)
        if (tagEnd < 0 || tagEnd >= limit) return null
        val contentStart = tagEnd + 1
        val closeIdx = source.indexOf("</div>", contentStart, ignoreCase = true)
        if (closeIdx < 0 || closeIdx > limit) return null
        return source.substring(contentStart, closeIdx)
    }

    internal fun isPowerRelatedPost(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        if (NOISE_EXCLUDE_KEYWORDS.any { lower.contains(it) }) {
            return false
        }
        return POWER_INCLUDE_KEYWORDS.any { lower.contains(it) }
    }

    internal fun resolveTargetDate(text: String, postDate: LocalDate): LocalDate {
        val lower = text.lowercase(Locale.ROOT)

        val dateMatch = EXPLICIT_DATE_REGEX.find(lower)
        if (dateMatch != null) {
            val day = dateMatch.groupValues[1].toIntOrNull()
            val month = parseMonth(dateMatch.groupValues[2])
            if (day != null && month != null) {
                val candidate = runCatching {
                    LocalDate.of(postDate.year, month, day)
                }.getOrNull()
                if (candidate != null) {
                    // Handle Dec 31 -> Jan 1 rollover
                    return if (candidate.isBefore(postDate.minusMonths(6))) {
                        candidate.plusYears(1)
                    } else {
                        candidate
                    }
                }
            }
        }

        return when {
            lower.contains("завтра") -> postDate.plusDays(1)
            lower.contains("сьогодні") || lower.contains("сегодня") -> postDate
            else -> postDate
        }
    }

    internal fun extractRanges(text: String): List<TimeInterval> {
        val found = mutableListOf<TimeInterval>()
        TIME_RANGE_REGEX.findAll(text).forEach { match ->
            val sh = match.groupValues[1].toIntOrNull() ?: return@forEach
            val sm = match.groupValues[2].toIntOrNull() ?: return@forEach
            val eh = match.groupValues[3].toIntOrNull() ?: return@forEach
            val em = match.groupValues[4].toIntOrNull() ?: return@forEach

            if (sh !in 0..24 || sm !in 0..59 || eh !in 0..24 || em !in 0..59) return@forEach
            val start = sh * 60 + sm
            var end = eh * 60 + em
            if (end == 0 && start > 0) end = 1440
            if (start == 0 && end == 0) return@forEach
            if (start >= end || start >= 1440 || end > 1440) return@forEach

            found.add(TimeInterval(start, end, IntervalType.OUTAGE))
        }
        return EnergyUaParser.mergeIntervals(found)
    }

    private fun parseMonth(raw: String): Int? = when (raw.lowercase(Locale.ROOT)) {
        "січня", "января" -> 1
        "лютого", "февраля" -> 2
        "березня", "марта" -> 3
        "квітня", "апреля" -> 4
        "травня", "мая" -> 5
        "червня", "июня" -> 6
        "липня", "июля" -> 7
        "серпня", "августа" -> 8
        "вересня", "сентября" -> 9
        "жовтня", "октября" -> 10
        "листопада", "ноября" -> 11
        "грудня", "декабря" -> 12
        else -> null
    }

    private fun formatDateLabel(date: LocalDate): String {
        return date.format(DATE_FORMATTER)
            .replace(".", "")
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(UK_LOCALE) else it.toString() }
    }

    private fun stripChannelFooter(text: String): String {
        return text.lines()
            .filterNot { line ->
                val l = line.lowercase(Locale.ROOT)
                l.contains("@krasnokutsk_news") ||
                    l.contains("поділись зі знайомими") ||
                    l.contains("підписатися")
            }
            .joinToString("\n")
            .trim()
    }

    private fun firstMeaningfulLine(text: String): String {
        val raw = text.lines()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: text.trim()
        return LEADING_SYMBOL_REGEX.replace(raw, "").trim()
    }

    private fun cleanHtml(raw: String): String {
        val withBreaks = BLOCK_END_TAG_REGEX.replace(
            BR_TAG_REGEX.replace(raw, "\n"),
            "\n"
        )
        val noTags = TAG_REGEX.replace(withBreaks, "")
        return decodeHtmlEntities(noTags)
            .lines()
            .map { WHITESPACE_REGEX.replace(it, " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
            .replace("&minus;", "−")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#036;", "$")
            .replace("&#33;", "!")
    }
}
