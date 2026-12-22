package com.example.powerschedule.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.powerschedule.data.DaySchedule
import com.example.powerschedule.data.ScheduleDay
import com.example.powerschedule.data.ScheduleFilter
import com.example.powerschedule.data.ScheduleRepository
import com.example.powerschedule.data.ScheduleUiState
import com.example.powerschedule.data.SyncState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

class ScheduleViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ScheduleRepository(application.applicationContext)

    private val initialTime = LocalTime.now()

    private val _uiState = MutableStateFlow(
        ScheduleUiState(
            schedule = DaySchedule.defaultFallback(
                com.example.powerschedule.data.TelegramScheduleParser.DEFAULT_CHANNEL_URL
            ),
            tomorrowSchedule = null,
            changelog = emptyList(),
            syncHeadline = "Очікування синхронізації",
            syncStatusText = "Завантаження графіка...",
            currentMinuteOfDay = initialTime.hour * 60 + initialTime.minute,
            currentSecondOfMinute = initialTime.second,
            currentTimeLabel = DaySchedule.formatCurrentTime(initialTime)
        )
    )
    val uiState: StateFlow<ScheduleUiState> = _uiState.asStateFlow()

    init {
        startClockTicker()
        startCacheAndAutoSyncLoop()
    }

    private fun startCacheAndAutoSyncLoop() {
        viewModelScope.launch {
            // Load SharedPreferences + JSON completely off the Main Thread so frame 1 is instant
            val cached = repository.loadInitialCache()
            val hasCache = cached.schedule.fetchedAtMillis > 0L
            _uiState.update { state ->
                state.copy(
                    schedule = cached.schedule,
                    tomorrowSchedule = cached.tomorrowSchedule,
                    changelog = cached.changelog,
                    isCacheLoaded = true,
                    syncHeadline = if (hasCache) {
                        "Джерело синхронізовано"
                    } else {
                        "Очікування синхронізації"
                    },
                    syncStatusText = if (hasCache) {
                        "З кешу · ${formatMillisTime(cached.schedule.fetchedAtMillis)}"
                    } else {
                        "Завантаження графіка..."
                    }
                )
            }

            // Let initial frames, ART JIT, and user's first touches settle smoothly before
            // triggering network I/O + HTML parsing (fast if no cache yet, gentle if cached).
            delay(if (hasCache) 2_500L else 350L)
            while (true) {
                refresh()
                delay(AUTO_SYNC_INTERVAL_MS)
            }
        }
    }

    private fun startClockTicker() {
        viewModelScope.launch {
            while (true) {
                // Sleep until just past the next minute boundary so we don't wake up unnecessarily
                val now = LocalTime.now()
                val millisToNextMinute = ((60 - now.second) * 1000L - now.nano / 1_000_000L)
                    .coerceIn(1_000L, 60_000L)
                delay(millisToNextMinute)

                val updated = LocalTime.now()
                val newMinuteOfDay = updated.hour * 60 + updated.minute
                val nowMillis = System.currentTimeMillis()
                _uiState.update { state ->
                    val nextLiveNotice = state.liveNotice?.takeIf { it.isFresh(nowMillis) }
                    if (state.currentMinuteOfDay == newMinuteOfDay && state.liveNotice == nextLiveNotice) {
                        state
                    } else {
                        state.copy(
                            currentMinuteOfDay = newMinuteOfDay,
                            currentSecondOfMinute = updated.second,
                            currentTimeLabel = DaySchedule.formatCurrentTime(updated),
                            nowMillis = nowMillis,
                            liveNotice = nextLiveNotice
                        )
                    }
                }
            }
        }
    }

    fun setFilter(filter: ScheduleFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun setSelectedDay(day: ScheduleDay) {
        _uiState.update { it.copy(selectedDay = day) }
    }

    fun toggleChangelog() {
        _uiState.update { it.copy(isChangelogExpanded = !it.isChangelogExpanded) }
    }

    fun refresh() {
        if (_uiState.value.syncState == SyncState.SYNCING) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    syncState = SyncState.SYNCING,
                    syncStatusText = "Перевірка джерела..."
                )
            }
            val result = repository.fetchAndSync()
            _uiState.update { state ->
                // Preserve existing object references when visible schedule content hasn't changed,
                // preventing full-screen recompositions caused solely by updated fetchedAtMillis.
                val nextSchedule = if (state.schedule.hasSameContentAs(result.schedule)) {
                    state.schedule
                } else {
                    result.schedule
                }
                val nextTomorrow = when {
                    result.tomorrowSchedule == null -> null
                    state.tomorrowSchedule?.hasSameContentAs(result.tomorrowSchedule) == true -> state.tomorrowSchedule
                    else -> result.tomorrowSchedule
                }
                val nextChangelog = if (state.changelog == result.changelog) {
                    state.changelog
                } else {
                    result.changelog
                }
                val nextLiveNotice = if (state.liveNotice == result.liveNotice) {
                    state.liveNotice
                } else {
                    result.liveNotice
                }
                state.copy(
                    schedule = nextSchedule,
                    tomorrowSchedule = nextTomorrow,
                    liveNotice = nextLiveNotice,
                    nowMillis = System.currentTimeMillis(),
                    selectedDay = if (nextTomorrow == null) {
                        ScheduleDay.TODAY
                    } else {
                        state.selectedDay
                    },
                    changelog = nextChangelog,
                    syncState = if (result.isError) SyncState.ERROR else SyncState.SUCCESS,
                    syncHeadline = result.statusHeadline,
                    syncStatusText = result.statusText
                )
            }
        }
    }

    private fun formatMillisTime(millis: Long): String {
        val time = Instant.ofEpochMilli(millis)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
        return "%02d:%02d".format(Locale.ROOT, time.hour, time.minute)
    }

    companion object {
        private const val AUTO_SYNC_INTERVAL_MS = 3 * 60 * 1000L // every 3 minutes
    }
}
