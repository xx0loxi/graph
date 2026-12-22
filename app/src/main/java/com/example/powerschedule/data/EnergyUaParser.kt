package com.example.powerschedule.data

import java.time.LocalDate
import java.util.Locale

object EnergyUaParser {

    const val DEFAULT_URL =
        "https://kharkiv.energy-ua.info/grafik/%D1%81%D0%BC%D1%82.+%D0%9A%D1%80%D0%B0%D1%81%D0%BD%D0%BE%D0%BA%D1%83%D1%82%D1%81%D1%8C%D0%BA/%D0%91%D0%B0%D0%B7%D0%B0%D1%80%D0%BD%D0%B0"

    private val SCRIPT_STYLE_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "<(script|style|noscript|svg)[^>]*>[\\s\\S]*?</\\1>",
            options = setOf(RegexOption.IGNORE_CASE)
        )
    }
    private val TAG_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("<[^>]+>") }
    private val WHITESPACE_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) { Regex("\\s+") }

    // Matches time ranges like "07:00 - 09:30", "18:30 – 21:30", "з 12:30 до 13:30"
    private val TIME_RANGE_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "(?:з|с|від|от)?\\s*(\\d{1,2})[:.](\\d{2})\\s*(?:[-–—−]|до|по|to)\\s*(\\d{1,2})[:.](\\d{2})",
            option = RegexOption.IGNORE_CASE
        )
    }

    // Matches blocks commonly used on energy-ua.info HTML pages
    private val PERIOD_ITEM_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "<(div|li|tr|p|section)[^>]*class\\s*=\\s*[\"'][^\"']*(periods_item|period_item|grafik_item|schedule_item|outage|off|disable|no-light|blackout)[^\"']*[\"'][^>]*>([\\s\\S]*?)</\\1>",
            options = setOf(RegexOption.IGNORE_CASE)
        )
    }

    private val TODAY_SECTION_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "<(div|section)[^>]*class\\s*=\\s*[\"'][^\"']*(periods_items|current_periods|grafik-today|today|scale_info|scale_info_products)[^\"']*[\"'][^>]*>([\\s\\S]*?)</\\1>",
            options = setOf(RegexOption.IGNORE_CASE)
        )
    }

    // Matches queue patterns like "4 черга 2 підгрупа", "Черга 4.2", "4.2 черга", "група 4/2"
    private val QUEUE_SPLIT_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "(\\d+)\\s*(?:черга|черги|група|группа)\\s*[·.,/\\-]?\\s*(\\d+)\\s*(?:підгрупа|підгрупи|подгруппа|підчерга)?",
            option = RegexOption.IGNORE_CASE
        )
    }
    private val QUEUE_DOT_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "(?:черга|черги|група|группа|queue)\\s*[:№#-]?\\s*(\\d+)\\s*[.,/]\\s*(\\d+)",
            option = RegexOption.IGNORE_CASE
        )
    }
    private val QUEUE_SIMPLE_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "(?:черга|черги|група|группа)\\s*[:№#-]?\\s*(\\d+)",
            option = RegexOption.IGNORE_CASE
        )
    }

    // Matches Ukrainian / Russian date like "21 грудня", "21 декабря", "21.12"
    private val TEXT_DATE_REGEX by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Regex(
            pattern = "(\\d{1,2})\\s+(січня|лютого|березня|квітня|травня|червня|липня|серпня|вересня|жовтня|листопада|грудня|января|февраля|марта|апреля|мая|июня|июля|августа|сентября|октября|ноября|декабря)",
            option = RegexOption.IGNORE_CASE
        )
    }

    // Words indicating a "power ON" range rather than an outage
    private val POWER_ON_KEYWORDS = listOf(
        "світло є", "є світло", "свет есть", "есть свет",
        "можливе відключення", "возможны", "ввімкн", "включ",
        "зелен", "green", "power_on", "light_on"
    )

    // Words indicating an outage range
    private val OUTAGE_KEYWORDS = listOf(
        "відключ", "отключ", "немає світла", "нет света",
        "без світла", "без света", "змінено", "вимкн",
        "off", "disable", "outage", "blackout", "no_light"
    )

    fun parse(
        html: String,
        sourceUrl: String = DEFAULT_URL,
        nowMillis: Long = System.currentTimeMillis(),
        today: LocalDate = LocalDate.now()
    ): Result<DaySchedule> {
        if (html.isBlank()) {
            return Result.failure(IllegalArgumentException("Порожня відповідь від сервера"))
        }

        val cleanedHtml = SCRIPT_STYLE_REGEX.replace(html, " ")
        val plainText = cleanHtmlText(cleanedHtml)

        if (isChallengePage(plainText)) {
            return Result.failure(
                IllegalStateException("Сайт запросив перевірку браузера (HTTP-захист)")
            )
        }

        val queueLabel = extractQueueLabel(plainText) ?: "4 черга · 2 підгрупа"
        val dateLabel = extractDateLabel(plainText) ?: DaySchedule.formatTodayLabel(today)
        val outages = extractOutages(cleanedHtml, plainText)

        if (outages.isEmpty() && !mentionsNoOutages(plainText)) {
            return Result.failure(
                IllegalStateException("Не вдалося розпізнати інтервали відключень в HTML")
            )
        }

        val fullIntervals = buildFullDayIntervals(outages)
        return Result.success(
            DaySchedule(
                settlement = "смт. Краснокутськ",
                street = "вул. Базарна",
                queueLabel = queueLabel,
                dateLabel = dateLabel,
                intervals = fullIntervals,
                sourceUrl = sourceUrl,
                fetchedAtMillis = nowMillis,
                isFromCache = false
            )
        )
    }

    internal fun isChallengePage(plainText: String): Boolean {
        val lower = plainText.lowercase(Locale.ROOT)
        return lower.contains("cf-browser-verification") ||
            lower.contains("just a moment...") ||
            lower.contains("checking your browser") ||
            lower.contains("attention required! | cloudflare")
    }

    internal fun mentionsNoOutages(plainText: String): Boolean {
        val lower = plainText.lowercase(Locale.ROOT)
        return lower.contains("відключень не заплановано") ||
            lower.contains("відключення не плануються") ||
            lower.contains("отключений нет") ||
            lower.contains("відключень немає") ||
            lower.contains("графік не застосовується")
    }

    internal fun extractQueueLabel(plainText: String): String? {
        QUEUE_SPLIT_REGEX.find(plainText)?.let { match ->
            val group = match.groupValues[1]
            val sub = match.groupValues[2]
            return "$group черга · $sub підгрупа"
        }
        QUEUE_DOT_REGEX.find(plainText)?.let { match ->
            val group = match.groupValues[1]
            val sub = match.groupValues[2]
            return "$group черга · $sub підгрупа"
        }
        QUEUE_SIMPLE_REGEX.find(plainText)?.let { match ->
            val group = match.groupValues[1]
            return "$group черга"
        }
        return null
    }

    internal fun extractDateLabel(plainText: String): String? {
        val match = TEXT_DATE_REGEX.find(plainText) ?: return null
        val day = match.groupValues[1]
        val monthRaw = match.groupValues[2].lowercase(Locale.ROOT)
        val monthUk = when (monthRaw) {
            "січня", "января" -> "січ"
            "лютого", "февраля" -> "лют"
            "березня", "марта" -> "бер"
            "квітня", "апреля" -> "квіт"
            "травня", "мая" -> "трав"
            "червня", "июня" -> "черв"
            "липня", "июля" -> "лип"
            "серпня", "августа" -> "серп"
            "вересня", "сентября" -> "вер"
            "жовтня", "октября" -> "жовт"
            "листопада", "ноября" -> "лист"
            "грудня", "декабря" -> "груд"
            else -> monthRaw
        }
        return "$day $monthUk"
    }

    internal fun extractOutages(cleanedHtml: String, plainText: String): List<TimeInterval> {
        val candidates = mutableListOf<TimeInterval>()

        // 1. Try targeted period item elements first (most accurate for energy-ua.info)
        PERIOD_ITEM_REGEX.findAll(cleanedHtml).forEach { match ->
            val tagAttrs = match.value.substringBefore('>')
            val innerText = cleanHtmlText(match.groupValues[3])
            val contextLower = "$tagAttrs $innerText".lowercase(Locale.ROOT)

            val explicitlyOn = POWER_ON_KEYWORDS.any { contextLower.contains(it) } &&
                OUTAGE_KEYWORDS.none { contextLower.contains(it) }
            if (!explicitlyOn) {
                extractRangesFromText(innerText).forEach { candidates.add(it) }
            }
        }

        if (candidates.isNotEmpty()) {
            return mergeIntervals(candidates)
        }

        // 2. Try today's schedule container section
        val sectionText = TODAY_SECTION_REGEX.find(cleanedHtml)
            ?.let { cleanHtmlText(it.groupValues[3]) }
        if (!sectionText.isNullOrBlank()) {
            extractRangesFromSection(sectionText).forEach { candidates.add(it) }
            if (candidates.isNotEmpty()) {
                return mergeIntervals(candidates)
            }
        }

        // 3. Fallback: scan sentences / lines in plain text mentioning outages
        extractRangesFromSection(plainText).forEach { candidates.add(it) }
        return mergeIntervals(candidates)
    }

    private fun extractRangesFromSection(text: String): List<TimeInterval> {
        val result = mutableListOf<TimeInterval>()
        // Split by common separators to keep keyword context close to each time range
        val segments = text.split(Regex("[\\n\\r;|•]+"))
        var inOutageBlock = false

        for (segment in segments) {
            val lower = segment.lowercase(Locale.ROOT)
            val hasOutageWord = OUTAGE_KEYWORDS.any { lower.contains(it) }
            val hasOnWord = POWER_ON_KEYWORDS.any { lower.contains(it) }

            if (hasOutageWord) inOutageBlock = true
            else if (hasOnWord) inOutageBlock = false

            val ranges = extractRangesFromText(segment)
            if (ranges.isNotEmpty() && (hasOutageWord || inOutageBlock || !hasOnWord)) {
                result.addAll(ranges)
            }
        }
        return result
    }

    internal fun extractRangesFromText(text: String): List<TimeInterval> {
        val result = mutableListOf<TimeInterval>()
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

            result.add(TimeInterval(start, end, IntervalType.OUTAGE))
        }
        return result
    }

    internal fun mergeIntervals(intervals: List<TimeInterval>): List<TimeInterval> {
        if (intervals.isEmpty()) return emptyList()
        val sorted = intervals
            .map { it.copy(startMinutes = it.startMinutes.coerceIn(0, 1440), endMinutes = it.endMinutes.coerceIn(0, 1440)) }
            .filter { it.endMinutes > it.startMinutes }
            .sortedBy { it.startMinutes }

        if (sorted.isEmpty()) return emptyList()

        val merged = mutableListOf<TimeInterval>()
        var current = sorted.first()
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next.startMinutes <= current.endMinutes) {
                current = current.copy(endMinutes = maxOf(current.endMinutes, next.endMinutes))
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)
        return merged
    }

    fun buildFullDayIntervals(outages: List<TimeInterval>): List<TimeInterval> {
        val mergedOutages = mergeIntervals(outages.filter { it.type == IntervalType.OUTAGE })
        if (mergedOutages.isEmpty()) {
            return listOf(TimeInterval(0, 1440, IntervalType.ON))
        }

        val full = mutableListOf<TimeInterval>()
        var cursor = 0
        for (outage in mergedOutages) {
            if (outage.startMinutes > cursor) {
                full.add(TimeInterval(cursor, outage.startMinutes, IntervalType.ON))
            }
            full.add(outage)
            cursor = outage.endMinutes
        }
        if (cursor < 1440) {
            full.add(TimeInterval(cursor, 1440, IntervalType.ON))
        }
        return full
    }

    private fun cleanHtmlText(raw: String): String {
        val withLineBreaks = raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</(p|div|li|tr|h[1-6])>", RegexOption.IGNORE_CASE), "\n")
        val noTags = TAG_REGEX.replace(withLineBreaks, " ")
        val decoded = decodeHtmlEntities(noTags)
        return decoded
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
            .replace("&middot;", "·")
    }
}
