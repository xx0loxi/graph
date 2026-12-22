package com.example.powerschedule.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import java.util.zip.GZIPInputStream

data class RefreshResult(
    val schedule: DaySchedule,
    val tomorrowSchedule: DaySchedule?,
    val liveNotice: LiveNotice?,
    val changelog: List<ChangelogEntry>,
    val changed: Boolean,
    val statusHeadline: String,
    val statusText: String,
    val isError: Boolean
)

data class CachedScheduleSnapshot(
    val schedule: DaySchedule,
    val tomorrowSchedule: DaySchedule?,
    val changelog: List<ChangelogEntry>
)

class ScheduleRepository(
    context: Context,
    private val sourceUrl: String = TelegramScheduleParser.DEFAULT_CHANNEL_URL
) {
    private val appContext = context.applicationContext
    private val prefs by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var cachedToday: DaySchedule? = null
    @Volatile
    private var cachedTomorrow: DaySchedule? = null
    @Volatile
    private var cachedChangelog: List<ChangelogEntry>? = null

    suspend fun loadInitialCache(): CachedScheduleSnapshot = withContext(Dispatchers.IO) {
        val today = loadCachedSchedule()
        val tomorrow = loadCachedTomorrowSchedule()
        val log = loadChangelog()
        CachedScheduleSnapshot(
            schedule = today,
            tomorrowSchedule = tomorrow,
            changelog = log
        )
    }

    fun loadCachedSchedule(): DaySchedule {
        cachedToday?.let { return it }
        val loaded = loadScheduleByKey(KEY_SCHEDULE) ?: DaySchedule.defaultFallback(sourceUrl)
        cachedToday = loaded
        return loaded
    }

    fun loadCachedTomorrowSchedule(): DaySchedule? {
        cachedTomorrow?.let { return it }
        val loaded = loadScheduleByKey(KEY_TOMORROW_SCHEDULE)
        cachedTomorrow = loaded
        return loaded
    }

    private fun loadScheduleByKey(key: String): DaySchedule? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val intervalsArr = obj.getJSONArray("intervals")
            val intervals = buildList {
                for (i in 0 until intervalsArr.length()) {
                    val item = intervalsArr.getJSONObject(i)
                    add(
                        TimeInterval(
                            startMinutes = item.getInt("start"),
                            endMinutes = item.getInt("end"),
                            type = IntervalType.valueOf(item.getString("type"))
                        )
                    )
                }
            }
            DaySchedule(
                settlement = obj.optString("settlement", "смт. Краснокутськ"),
                street = obj.optString("street", ""),
                queueLabel = obj.optString("queueLabel", "4 черга · 2 підгрупа"),
                dateLabel = obj.optString("dateLabel", DaySchedule.formatTodayLabel()),
                intervals = intervals,
                sourceUrl = obj.optString("sourceUrl", sourceUrl),
                fetchedAtMillis = obj.optLong("fetchedAtMillis", 0L),
                isFromCache = true,
                isPartialForecast = obj.optBoolean("isPartialForecast", key == KEY_TOMORROW_SCHEDULE)
            )
        }.getOrNull()
    }

    fun loadChangelog(): List<ChangelogEntry> {
        cachedChangelog?.let { return it }
        val raw = prefs.getString(KEY_CHANGELOG, null)
        if (raw.isNullOrBlank()) {
            return defaultChangelog().also { cachedChangelog = it }
        }
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        ChangelogEntry(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            subtitle = obj.getString("subtitle"),
                            timeLabel = obj.getString("timeLabel"),
                            timestampMillis = obj.getLong("timestampMillis")
                        )
                    )
                }
            }
        }.getOrElse { defaultChangelog() }.also { cachedChangelog = it }
    }

    suspend fun fetchAndSync(): RefreshResult = withContext(Dispatchers.IO) {
        val previousToday = loadCachedSchedule()
        val previousTomorrow = loadCachedTomorrowSchedule()
        val previousLog = loadChangelog()
        val nowMillis = System.currentTimeMillis()
        val timeLabel = formatMillisTime(nowMillis)

        val htmlResult = fetchHtml(sourceUrl)
        val html = htmlResult.getOrElse { err ->
            val errMsg = err.message ?: "Помилка підключення"
            val entry = ChangelogEntry(
                id = UUID.randomUUID().toString(),
                title = "Помилка оновлення",
                subtitle = errMsg,
                timeLabel = timeLabel,
                timestampMillis = nowMillis
            )
            val updatedLog = (listOf(entry) + previousLog).take(MAX_CHANGELOG_ITEMS)
            saveChangelog(updatedLog)
            return@withContext RefreshResult(
                schedule = previousToday.copy(isFromCache = true),
                tomorrowSchedule = previousTomorrow?.copy(isFromCache = true),
                liveNotice = null,
                changelog = updatedLog,
                changed = false,
                statusHeadline = "Не вдалося оновити",
                statusText = "Перевірено $timeLabel · $errMsg",
                isError = true
            )
        }

        val parsedResult = TelegramScheduleParser.parseChannelHtml(
            html = html,
            sourceUrl = sourceUrl,
            nowMillis = nowMillis
        )
        val parsed = parsedResult.getOrElse { err ->
            val errMsg = err.message ?: "Помилка розбору повідомлень"
            val entry = ChangelogEntry(
                id = UUID.randomUUID().toString(),
                title = "Не вдалося розібрати графік",
                subtitle = errMsg,
                timeLabel = timeLabel,
                timestampMillis = nowMillis
            )
            val updatedLog = (listOf(entry) + previousLog).take(MAX_CHANGELOG_ITEMS)
            saveChangelog(updatedLog)
            return@withContext RefreshResult(
                schedule = previousToday.copy(isFromCache = true),
                tomorrowSchedule = previousTomorrow?.copy(isFromCache = true),
                liveNotice = null,
                changelog = updatedLog,
                changed = false,
                statusHeadline = "Помилка парсингу",
                statusText = "Перевірено $timeLabel · $errMsg",
                isError = true
            )
        }

        val nextToday = parsed.todaySchedule
            ?: parsed.latestSchedule
            ?: previousToday
        val nextTomorrow = parsed.tomorrowSchedule

        val changed = previousToday.outageIntervals != nextToday.outageIntervals ||
            previousTomorrow?.outageIntervals != nextTomorrow?.outageIntervals ||
            previousToday.fetchedAtMillis == 0L

        saveScheduleByKey(KEY_SCHEDULE, nextToday)
        cachedToday = nextToday
        if (nextTomorrow != null) {
            saveScheduleByKey(KEY_TOMORROW_SCHEDULE, nextTomorrow)
            cachedTomorrow = nextTomorrow
        }

        val updatedLog = if (parsed.changelog.isNotEmpty()) {
            parsed.changelog.take(MAX_CHANGELOG_ITEMS)
        } else {
            previousLog
        }
        saveChangelog(updatedLog)
        cachedChangelog = updatedLog

        val statusSuffix = buildString {
            if (nextTomorrow != null) {
                append("є графік на завтра")
            } else if (changed) {
                append("графік оновлено")
            } else {
                append("дані актуальні")
            }
        }

        RefreshResult(
            schedule = nextToday,
            tomorrowSchedule = nextTomorrow,
            liveNotice = parsed.liveNotice,
            changelog = updatedLog,
            changed = changed,
            statusHeadline = "Джерело синхронізовано",
            statusText = "Перевірено $timeLabel · $statusSuffix",
            isError = false
        )
    }

    private fun fetchHtml(urlString: String): Result<String> {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
                setRequestProperty(
                    "Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                )
                setRequestProperty("Accept-Language", "uk-UA,uk;q=0.9,ru;q=0.8,en;q=0.7")
                setRequestProperty("Accept-Encoding", "gzip")
                setRequestProperty("Cache-Control", "no-cache")
            }

            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                return Result.failure(IllegalStateException("HTTP $statusCode"))
            }

            val rawStream = connection.inputStream
            val stream = if ("gzip".equals(connection.contentEncoding, ignoreCase = true)) {
                GZIPInputStream(rawStream)
            } else {
                rawStream
            }

            val body = BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use {
                it.readText()
            }
            Result.success(body)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun saveScheduleByKey(key: String, schedule: DaySchedule) {
        val intervalsArr = JSONArray()
        schedule.intervals.forEach { interval ->
            intervalsArr.put(
                JSONObject().apply {
                    put("start", interval.startMinutes)
                    put("end", interval.endMinutes)
                    put("type", interval.type.name)
                }
            )
        }
        val obj = JSONObject().apply {
            put("settlement", schedule.settlement)
            put("street", schedule.street)
            put("queueLabel", schedule.queueLabel)
            put("dateLabel", schedule.dateLabel)
            put("sourceUrl", schedule.sourceUrl)
            put("fetchedAtMillis", schedule.fetchedAtMillis)
            put("isPartialForecast", schedule.isPartialForecast)
            put("intervals", intervalsArr)
        }
        prefs.edit().putString(key, obj.toString()).apply()
    }

    private fun saveChangelog(entries: List<ChangelogEntry>) {
        val arr = JSONArray()
        entries.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("title", entry.title)
                    put("subtitle", entry.subtitle)
                    put("timeLabel", entry.timeLabel)
                    put("timestampMillis", entry.timestampMillis)
                }
            )
        }
        prefs.edit().putString(KEY_CHANGELOG, arr.toString()).apply()
        cachedChangelog = entries
    }

    private fun defaultChangelog(): List<ChangelogEntry> {
        val now = System.currentTimeMillis()
        return listOf(
            ChangelogEntry(
                id = "init-1",
                title = "Очікування першого завантаження графіка",
                subtitle = "смт. Краснокутськ",
                timeLabel = formatMillisTime(now),
                timestampMillis = now
            )
        )
    }

    private fun formatMillisTime(millis: Long): String {
        val time: LocalTime = Instant.ofEpochMilli(millis)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
        return "%02d:%02d".format(Locale.ROOT, time.hour, time.minute)
    }

    companion object {
        private const val PREFS_NAME = "power_schedule_prefs"
        private const val KEY_SCHEDULE = "cached_schedule_v2"
        private const val KEY_TOMORROW_SCHEDULE = "cached_tomorrow_schedule_v2"
        private const val KEY_CHANGELOG = "changelog_v2"
        private const val MAX_CHANGELOG_ITEMS = 12
    }
}
