package com.example.powerschedule.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.powerschedule.data.ChangelogEntry
import com.example.powerschedule.data.DaySchedule
import com.example.powerschedule.data.HourCell
import com.example.powerschedule.data.HourCellStatus
import com.example.powerschedule.data.IntervalType
import com.example.powerschedule.data.LiveNotice
import com.example.powerschedule.data.ScheduleDay
import com.example.powerschedule.data.ScheduleFilter
import com.example.powerschedule.data.ScheduleUiState
import com.example.powerschedule.data.SyncState
import com.example.powerschedule.data.TelegramScheduleParser
import com.example.powerschedule.data.TimeInterval
import com.example.powerschedule.ui.icons.AppIcons
import com.example.powerschedule.ui.theme.AppTheme
import com.example.powerschedule.ui.theme.BodyMd
import com.example.powerschedule.ui.theme.BodySm
import com.example.powerschedule.ui.theme.DisplayLgMobile
import com.example.powerschedule.ui.theme.HeadlineMd
import com.example.powerschedule.ui.theme.LabelLg
import com.example.powerschedule.ui.theme.LabelSm
import com.example.powerschedule.ui.theme.MonoMd
import com.example.powerschedule.ui.theme.MonoSm
import com.example.powerschedule.ui.theme.PowerScheduleTheme
import com.example.powerschedule.ui.theme.TitleMd
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.sin

private val HOUR_LABELS = Array(24) { "%02d".format(Locale.ROOT, it) }

// Hoisted shapes to prevent per-recomposition allocations
private val HeroCardShape = RoundedCornerShape(26.dp)
private val SectionCardShape = RoundedCornerShape(18.dp)
private val NoticeCardShape = RoundedCornerShape(14.dp)
private val IntervalRowShape = RoundedCornerShape(12.dp)
private val ChangelogRowShape = RoundedCornerShape(10.dp)
private val LegendDotShape = RoundedCornerShape(4.dp)

private val CardSwipeSpring = spring<Float>(
    dampingRatio = 0.88f,
    stiffness = 750f
)

private val ContentSizeSpring = spring<IntSize>(
    dampingRatio = 0.86f,
    stiffness = Spring.StiffnessMediumLow
)

/**
 * Self-contained spinning icon that only allocates an infinite transition while [isSpinning] is true
 * and reads the angle strictly in the graphicsLayer draw phase (zero parent recompositions).
 */
@Composable
private fun SpinningIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    tint: Color,
    isSpinning: Boolean,
    modifier: Modifier = Modifier
) {
    val rotationModifier = if (isSpinning) {
        val transition = rememberInfiniteTransition(label = "syncSpin")
        val angleState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 720, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "syncAngle"
        )
        Modifier.graphicsLayer { rotationZ = angleState.value }
    } else {
        Modifier
    }

    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.then(rotationModifier)
    )
}

/**
 * Pulsing live status dot driven by the shared ambient clock (zero extra coroutines or
 * InfiniteTransition overhead on cold start, and zero recompositions of ParserStatusSection).
 */
@Composable
private fun PulsingStatusDot(
    color: Color,
    shouldPulse: Boolean,
    clockSecondsState: State<Float>,
    modifier: Modifier = Modifier
) {
    val pulseModifier = if (shouldPulse) {
        Modifier.graphicsLayer {
            val sec = clockSecondsState.value
            val t = ((sin(sec * (PI.toFloat() / 1.35f)) + 1f) * 0.5f)
            alpha = lerp(1f, 0.36f, t)
            val s = lerp(1f, 0.84f, t)
            scaleX = s
            scaleY = s
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(pulseModifier)
            .clip(CircleShape)
            .background(color)
    )
}

/**
 * Continuous finger-tracking pager indicator dots rendered in an isolated graphicsLayer Canvas
 * (zero recompositions on drag AND zero invalidation of parent Column).
 */
@Composable
private fun PagerIndicatorDots(
    pagerState: PagerState,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .width(34.dp)
            .height(8.dp)
            // CRITICAL: Own RenderNode so finger-tracking drag frames never dirty parent Column
            .graphicsLayer()
    ) {
        val progress = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
        val dotHeight = 7.dp.toPx()
        val gap = 6.dp.toPx()
        val minW = 7.dp.toPx()
        val maxW = 19.dp.toPx()
        val corner = CornerRadius(dotHeight * 0.5f, dotHeight * 0.5f)
        val topY = (size.height - dotHeight) * 0.5f

        val w0 = lerp(maxW, minW, progress)
        val w1 = lerp(minW, maxW, progress)
        val c0 = lerp(activeColor, inactiveColor, progress)
        val c1 = lerp(inactiveColor, activeColor, progress)

        drawRoundRect(
            color = c0,
            topLeft = Offset(0f, topY),
            size = Size(w0, dotHeight),
            cornerRadius = corner
        )
        drawRoundRect(
            color = c1,
            topLeft = Offset(w0 + gap, topY),
            size = Size(w1, dotHeight),
            cornerRadius = corner
        )
    }
}

@Composable
fun ScheduleScreen(
    uiState: ScheduleUiState,
    onRefreshClick: () -> Unit,
    onFilterSelected: (ScheduleFilter) -> Unit,
    onDaySelected: (ScheduleDay) -> Unit = {},
    onToggleChangelog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSyncing = uiState.syncState == SyncState.SYNCING
    val tomorrowSchedule = remember(uiState.tomorrowSchedule, uiState.schedule.sourceUrl) {
        uiState.tomorrowSchedule ?: DaySchedule.emptyTomorrowPlaceholder(uiState.schedule.sourceUrl)
    }
    val hasPublishedTomorrow = uiState.tomorrowSchedule != null
    val pagerState = rememberPagerState(
        initialPage = if (uiState.selectedDay == ScheduleDay.TOMORROW) 1 else 0,
        pageCount = { 2 }
    )
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    // Single shared decorative clock: deferred on cold start & paused while swiping/scrolling
    // so 100% of CPU/GPU bandwidth goes to touch responsiveness and 120fps card swipe.
    val ambientClockSeconds = rememberAmbientClockSeconds(
        isPaused = { pagerState.isScrollInProgress || scrollState.isScrollInProgress }
    )

    val onSwipeToTomorrow = remember(pagerState, coroutineScope) {
        {
            coroutineScope.launch {
                pagerState.animateScrollToPage(page = 1, animationSpec = CardSwipeSpring)
            }
            Unit
        }
    }
    val onSwipeToToday = remember(pagerState, coroutineScope) {
        {
            coroutineScope.launch {
                pagerState.animateScrollToPage(page = 0, animationSpec = CardSwipeSpring)
            }
            Unit
        }
    }

    Box(
        modifier = modifier.fillMaxSize()
    ) {
        // Animated winter background isolated in its own RenderNode
        WinterBackdrop(
            clockSecondsState = ambientClockSeconds,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .verticalScroll(scrollState)
                .padding(bottom = 16.dp)
                .windowInsetsPadding(WindowInsets.navigationBars),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FestiveGarland(
                clockSecondsState = ambientClockSeconds,
                modifier = Modifier.fillMaxWidth()
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Isolated header scope — only updates dateLabel after swipe settles
                DayHeaderBridge(
                    pagerState = pagerState,
                    todaySchedule = uiState.schedule,
                    tomorrowSchedule = tomorrowSchedule,
                    isSyncing = isSyncing,
                    onRefreshClick = onRefreshClick
                )

                // Continuous finger-tracking sliding pill bar + indicator dots (zero parent recompositions)
                DaySwitcherBar(
                    pagerState = pagerState,
                    tomorrowLabel = if (hasPublishedTomorrow) {
                        "Завтра · ${tomorrowSchedule.dateLabel}"
                    } else {
                        "Завтра"
                    },
                    onSelectToday = onSwipeToToday,
                    onSelectTomorrow = onSwipeToTomorrow
                )

                // Isolated GPU-only 2D card pager — zero recompositions during drag, fling, or settle
                HeroCardPager(
                    pagerState = pagerState,
                    todaySchedule = uiState.schedule,
                    tomorrowSchedule = tomorrowSchedule,
                    liveNotice = uiState.activeLiveNotice,
                    currentMinuteOfDay = uiState.currentMinuteOfDay,
                    currentTimeLabel = uiState.currentTimeLabel,
                    onSwipeToTomorrow = onSwipeToTomorrow,
                    onSwipeToToday = onSwipeToToday
                )

                // Isolated details scope — switches strictly on settledPage AFTER swipe finishes,
                // eliminating mid-swipe recomposition & layout stalls completely!
                DayScheduleDetails(
                    pagerState = pagerState,
                    todaySchedule = uiState.schedule,
                    tomorrowSchedule = tomorrowSchedule,
                    currentMinuteOfDay = uiState.currentMinuteOfDay,
                    filter = uiState.filter,
                    isCacheLoaded = uiState.isCacheLoaded,
                    onFilterSelected = onFilterSelected
                )

                // Settlement never changes on Today <-> Tomorrow swipe -> zero recompositions on swipe!
                ParserStatusSection(
                    settlement = uiState.schedule.settlement,
                    syncState = uiState.syncState,
                    syncHeadline = uiState.syncHeadline,
                    syncStatusText = uiState.syncStatusText,
                    changelog = uiState.changelog,
                    isExpanded = uiState.isChangelogExpanded,
                    isSyncing = isSyncing,
                    clockSecondsState = ambientClockSeconds,
                    onSyncClick = onRefreshClick,
                    onToggleExpanded = onToggleChangelog
                )

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun DayHeaderBridge(
    pagerState: PagerState,
    todaySchedule: DaySchedule,
    tomorrowSchedule: DaySchedule,
    isSyncing: Boolean,
    onRefreshClick: () -> Unit
) {
    val isViewingTomorrow by remember(pagerState) {
        derivedStateOf { pagerState.settledPage == 1 }
    }
    HeaderSection(
        schedule = if (isViewingTomorrow) tomorrowSchedule else todaySchedule,
        isSyncing = isSyncing,
        onRefreshClick = onRefreshClick
    )
}

@Composable
private fun DaySwitcherBar(
    pagerState: PagerState,
    tomorrowLabel: String,
    onSelectToday: () -> Unit,
    onSelectTomorrow: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val ext = AppTheme.extendedColors

    var todayLeft by remember { mutableFloatStateOf(0f) }
    var todayWidth by remember { mutableFloatStateOf(0f) }
    var tomorrowLeft by remember { mutableFloatStateOf(0f) }
    var tomorrowWidth by remember { mutableFloatStateOf(0f) }

    // Tiny isolated scope: only flips the 2 tab text colors when crossing 50% drag
    val isTomorrowSelected by remember(pagerState) {
        derivedStateOf { pagerState.currentPage == 1 }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(ext.surfaceContainerLowest.copy(alpha = 0.96f))
                .border(
                    BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
                    CircleShape
                )
                .padding(4.dp)
        ) {
            Row(
                modifier = Modifier
                    // Own RenderNode for the sliding active capsule (no padding here so
                    // child positionInParent().x matches drawBehind coordinates 1:1)
                    .graphicsLayer()
                    .drawBehind {
                        val progress = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                            .coerceIn(0f, 1f)
                        val w0 = todayWidth
                        val w1 = tomorrowWidth
                        if (w0 > 0f && w1 > 0f) {
                            val pillLeft = lerp(todayLeft, tomorrowLeft, progress)
                            val pillW = lerp(w0, w1, progress)
                            val radius = size.height * 0.5f
                            drawRoundRect(
                                color = colors.primary,
                                topLeft = Offset(pillLeft, 0f),
                                size = Size(pillW, size.height),
                                cornerRadius = CornerRadius(radius, radius)
                            )
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DayTabLabel(
                    text = "Сьогодні",
                    selected = !isTomorrowSelected,
                    onClick = onSelectToday,
                    modifier = Modifier.onPlaced { coords ->
                        todayLeft = coords.positionInParent().x
                        todayWidth = coords.size.width.toFloat()
                    }
                )
                DayTabLabel(
                    text = tomorrowLabel,
                    selected = isTomorrowSelected,
                    onClick = onSelectTomorrow,
                    modifier = Modifier.onPlaced { coords ->
                        tomorrowLeft = coords.positionInParent().x
                        tomorrowWidth = coords.size.width.toFloat()
                    }
                )
            }
        }

        PagerIndicatorDots(
            pagerState = pagerState,
            activeColor = colors.primary,
            inactiveColor = colors.outlineVariant,
            modifier = Modifier.padding(end = 4.dp)
        )
    }
}

@Composable
private fun DayTabLabel(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = LabelSm,
            color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun HeroCardPager(
    pagerState: PagerState,
    todaySchedule: DaySchedule,
    tomorrowSchedule: DaySchedule,
    liveNotice: LiveNotice?,
    currentMinuteOfDay: Int,
    currentTimeLabel: String,
    onSwipeToTomorrow: () -> Unit,
    onSwipeToToday: () -> Unit
) {
    val pagerFlingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        snapAnimationSpec = CardSwipeSpring
    )

    HorizontalPager(
        state = pagerState,
        userScrollEnabled = true,
        beyondViewportPageCount = 1,
        flingBehavior = pagerFlingBehavior,
        contentPadding = PaddingValues(horizontal = 0.dp),
        pageSpacing = 14.dp,
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth()
    ) { page ->
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 248.dp)
                .graphicsLayer {
                    // ModulateAlpha prevents HWUI from allocating/destroying an offscreen FBO
                    // texture on the first drag pixel (eliminating the classic drag-start stutter!)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    val absOffset = pageOffset.absoluteValue.coerceIn(0f, 1f)
                    val scale = lerp(1f, 0.94f, absOffset)
                    scaleX = scale
                    scaleY = scale
                    alpha = lerp(1f, 0.80f, absOffset)
                    translationY = lerp(0f, 8.dp.toPx(), absOffset)
                }
        ) {
            if (page == 0) {
                HeroStatusCard(
                    schedule = todaySchedule,
                    liveNotice = liveNotice,
                    currentMinuteOfDay = currentMinuteOfDay,
                    currentTimeLabel = currentTimeLabel,
                    showSwipeHint = true,
                    onSwipeHintClick = onSwipeToTomorrow
                )
            } else {
                TomorrowSummaryCard(
                    schedule = tomorrowSchedule,
                    onBackToTodayClick = onSwipeToToday
                )
            }
        }
    }
}

@Composable
private fun DayScheduleDetails(
    pagerState: PagerState,
    todaySchedule: DaySchedule,
    tomorrowSchedule: DaySchedule,
    currentMinuteOfDay: Int,
    filter: ScheduleFilter,
    isCacheLoaded: Boolean,
    onFilterSelected: (ScheduleFilter) -> Unit
) {
    // Switch heavy below-the-fold sections strictly on settledPage so the swipe animation
    // NEVER competes with recomposition, cell transitions, or layout measurement!
    val isViewingTomorrow by remember(pagerState) {
        derivedStateOf { pagerState.settledPage == 1 }
    }
    val displayedSchedule = if (isViewingTomorrow) tomorrowSchedule else todaySchedule

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HourlyGridCard(
            schedule = displayedSchedule,
            currentHour = if (isViewingTomorrow) -1 else currentMinuteOfDay / 60,
            animateChanges = isCacheLoaded
        )

        ScheduleListSection(
            schedule = displayedSchedule,
            currentMinuteOfDay = if (isViewingTomorrow) -1 else currentMinuteOfDay,
            title = if (isViewingTomorrow) "Графік на завтра" else "Графік на сьогодні",
            filter = filter,
            onFilterSelected = onFilterSelected
        )
    }
}

@Composable
private fun HeaderSection(
    schedule: DaySchedule,
    isSyncing: Boolean,
    onRefreshClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val ext = AppTheme.extendedColors

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = AppIcons.LocationOn,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = schedule.settlement,
                    style = TitleMd,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(ext.primaryTint.copy(alpha = 0.90f))
                        .border(
                            BorderStroke(1.dp, colors.primary.copy(alpha = 0.14f)),
                            CircleShape
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = schedule.queueLabel,
                        style = LabelSm,
                        color = ext.onPrimaryTint
                    )
                }
                Text(
                    text = schedule.dateLabel,
                    style = LabelSm,
                    color = colors.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            onClick = onRefreshClick,
            enabled = !isSyncing,
            shape = CircleShape,
            color = ext.surfaceContainerLowest,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                SpinningIcon(
                    imageVector = AppIcons.Refresh,
                    contentDescription = "Оновити графік",
                    tint = colors.onSurface,
                    isSpinning = isSyncing,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun HeroStatusCard(
    schedule: DaySchedule,
    liveNotice: LiveNotice?,
    currentMinuteOfDay: Int,
    currentTimeLabel: String,
    showSwipeHint: Boolean,
    onSwipeHintClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    val activeInterval = remember(schedule, currentMinuteOfDay) {
        schedule.activeIntervalAt(currentMinuteOfDay)
    }
    val isPowerOn = activeInterval?.type != IntervalType.OUTAGE
    val nextOpposite = remember(schedule, activeInterval) {
        schedule.nextOppositeIntervalAfter(activeInterval)
    }

    val gradStartState = animateColorAsState(
        targetValue = if (isPowerOn) colors.primary else colors.secondary,
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "heroGradStart"
    )
    val gradEndState = animateColorAsState(
        targetValue = if (isPowerOn) colors.primaryContainer else colors.secondaryContainer,
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "heroGradEnd"
    )
    val contentColor = if (isPowerOn) colors.onPrimary else colors.onSecondary
    val trackColor = contentColor.copy(alpha = 0.24f)

    val remainingMinutes = ((activeInterval?.endMinutes ?: 1440) - currentMinuteOfDay).coerceAtLeast(0)
    val rawProgress = if (activeInterval != null && activeInterval.durationMinutes > 0) {
        ((currentMinuteOfDay - activeInterval.startMinutes).toFloat() / activeInterval.durationMinutes.toFloat())
            .coerceIn(0f, 1f)
    } else {
        0f
    }
    // Keep as State<Float> (NOT `by`) so progress updates strictly in graphicsLayer with 0 recompositions
    val animatedProgressState = animateFloatAsState(
        targetValue = rawProgress.coerceAtLeast(0.03f),
        animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
        label = "heroProgress"
    )

    val headlineText = if (isPowerOn) {
        if (nextOpposite != null) {
            "До відключення ${TimeInterval.formatDurationShort(remainingMinutes)}"
        } else {
            "Відключень не очікується"
        }
    } else {
        "До увімкнення ${TimeInterval.formatDurationShort(remainingMinutes)}"
    }

    val descriptionText = if (isPowerOn) {
        if (nextOpposite != null) {
            "Наступне планове відключення почнеться о ${nextOpposite.formatStart()} і триватиме до ${nextOpposite.formatEnd()}."
        } else {
            "До кінця доби (${activeInterval?.formatEnd() ?: "24:00"}) подача електроенергії не переривається."
        }
    } else {
        if (nextOpposite != null) {
            "Увімкнення очікується о ${nextOpposite.formatStart()}, далі світло буде до ${nextOpposite.formatEnd()}."
        } else {
            "Поточне планове відключення триватиме до ${activeInterval?.formatEnd() ?: "24:00"}."
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 248.dp)
            .clip(HeroCardShape)
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(gradStartState.value, gradEndState.value)
                    )
                )
            }
            .border(
                BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                HeroCardShape
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 248.dp)
                .padding(22.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f))
                            .border(
                                BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                CircleShape
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isPowerOn) AppIcons.Bolt else AppIcons.PowerOff,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isPowerOn) "Світло є · Зараз" else "Світла немає · Зараз",
                            style = LabelSm,
                            color = contentColor
                        )
                    }

                    Text(
                        text = activeInterval?.formatRange() ?: "00:00 – 24:00",
                        style = MonoSm,
                        color = contentColor
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = headlineText,
                        style = DisplayLgMobile,
                        color = contentColor
                    )
                    Text(
                        text = descriptionText,
                        style = BodyMd,
                        color = contentColor.copy(alpha = 0.92f)
                    )
                }

                AnimatedVisibility(
                    visible = liveNotice != null,
                    enter = expandVertically(ContentSizeSpring) + fadeIn(tween(240)),
                    exit = shrinkVertically(ContentSizeSpring) + fadeOut(tween(180))
                ) {
                    if (liveNotice != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(NoticeCardShape)
                                .background(Color.White.copy(alpha = 0.16f))
                                .border(
                                    BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                                    NoticeCardShape
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (liveNotice.isPowerReturning) AppIcons.Lightbulb else AppIcons.Bolt,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = liveNotice.text,
                                style = BodySm,
                                color = contentColor,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = liveNotice.timeLabel,
                                style = MonoSm,
                                color = contentColor.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(trackColor)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = animatedProgressState.value
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .clip(CircleShape)
                                .background(contentColor)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeInterval?.formatStart() ?: "00:00",
                            style = MonoSm,
                            color = contentColor
                        )
                        Text(
                            text = "$currentTimeLabel зараз",
                            style = LabelSm,
                            color = contentColor
                        )
                        Text(
                            text = activeInterval?.formatEnd() ?: "24:00",
                            style = MonoSm,
                            color = contentColor
                        )
                    }
                }

                if (showSwipeHint) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(onClick = onSwipeHintClick)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Свайп вліво — графік на завтра →",
                            style = LabelSm,
                            color = contentColor.copy(alpha = 0.92f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TomorrowSummaryCard(
    schedule: DaySchedule,
    onBackToTodayClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val outages = schedule.outageIntervals
    val totalMinutes = schedule.totalOutageMinutes
    val containerBrush = remember(colors.primaryContainer, colors.primary) {
        Brush.linearGradient(colors = listOf(colors.primaryContainer, colors.primary))
    }
    val contentColor = colors.onPrimary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 248.dp)
            .clip(HeroCardShape)
            .background(containerBrush)
            .border(
                BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                HeroCardShape
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 248.dp)
                .padding(22.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f))
                            .border(
                                BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                CircleShape
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Bolt,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Графік на завтра",
                            style = LabelSm,
                            color = contentColor
                        )
                    }

                    Text(
                        text = schedule.dateLabel,
                        style = MonoSm,
                        color = contentColor
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (schedule.intervals.isEmpty()) {
                            "Очікування графіка"
                        } else if (outages.isEmpty()) {
                            "Без відключень"
                        } else {
                            "Без світла ${TimeInterval.formatDurationShort(totalMinutes)}"
                        },
                        style = DisplayLgMobile,
                        color = contentColor
                    )
                    Text(
                        text = if (schedule.intervals.isEmpty()) {
                            "Графік на завтра ще не опубліковано в каналі. Щойно зʼявиться — він оновиться сам."
                        } else if (outages.isEmpty()) {
                            "На завтра планові відключення не вказані."
                        } else {
                            "Заплановано відключень: ${outages.size}. Перший слот: ${outages.first().formatRange()}."
                        },
                        style = BodyMd,
                        color = contentColor.copy(alpha = 0.92f)
                    )
                }

                if (outages.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        outages.forEach { slot ->
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.18f))
                                    .border(
                                        BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
                                        CircleShape
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = slot.formatRange(),
                                    style = MonoSm,
                                    color = contentColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(onClick = onBackToTodayClick)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "← Свайп вправо — повернутися на сьогодні",
                        style = LabelSm,
                        color = contentColor.copy(alpha = 0.92f)
                    )
                }
            }
        }
    }
}

private class HourGridPaletteSnapshot(
    val bgColors: Array<Color>,
    val textColors: Array<Color>,
    val currentHour: Int,
    val currentHourIsOutage: Boolean
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HourlyGridCard(
    schedule: DaySchedule,
    currentHour: Int,
    animateChanges: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val ext = AppTheme.extendedColors
    val cells = remember(schedule) { schedule.buildHourlyCells() }
    val hasUnknown = remember(cells) { cells.any { it.status == HourCellStatus.UNKNOWN } }

    Surface(
        shape = SectionCardShape,
        color = ext.surfaceContainerLowest,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Доба по годинах",
                    style = TitleMd,
                    color = colors.onSurface
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(ext.surfaceContainerLow)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "Без світла: ${TimeInterval.formatDurationCompact(schedule.totalOutageMinutes)}",
                        style = LabelSm,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            // Single-Canvas 24-hour grid: replaces 24 Boxes + 24 Texts + 48 animateColorAsState coroutines
            // with 1 LayoutNode, 1 Animatable, and 0 recompositions per animation frame!
            HourlyGridCanvas(
                cells = cells,
                currentHour = currentHour,
                animateChanges = animateChanges
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LegendItem(color = ext.primaryTint, label = "Світло є")
                LegendItem(color = ext.secondaryTint, label = "Частково")
                LegendItem(color = colors.secondary, label = "Відключення")
                if (hasUnknown) {
                    LegendItem(color = ext.surfaceContainerHighest, label = "Невідомо")
                }
                if (currentHour >= 0) {
                    LegendItem(color = colors.primary, label = "Поточна година")
                }
            }
        }
    }
}

@Composable
private fun HourlyGridCanvas(
    cells: List<HourCell>,
    currentHour: Int,
    animateChanges: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val ext = AppTheme.extendedColors
    val textMeasurer = rememberTextMeasurer()

    // Pre-measure "00".."23" ONCE (cached across all recompositions & day switches)
    val measuredLabels = remember(textMeasurer) {
        Array(24) { h ->
            textMeasurer.measure(
                text = HOUR_LABELS[h],
                style = MonoSm,
                maxLines = 1
            )
        }
    }

    val targetSnapshot = remember(cells, currentHour, colors, ext) {
        val bg = Array(24) { Color.Transparent }
        val fg = Array(24) { Color.Transparent }
        var currentIsOutage = false
        for (i in 0 until minOf(24, cells.size)) {
            val cell = cells[i]
            val isCurrent = cell.hour == currentHour
            if (isCurrent) {
                currentIsOutage = cell.status == HourCellStatus.OUTAGE
            }
            when {
                isCurrent && cell.status == HourCellStatus.OUTAGE -> {
                    bg[i] = colors.secondary
                    fg[i] = colors.onSecondary
                }
                isCurrent -> {
                    bg[i] = colors.primary
                    fg[i] = colors.onPrimary
                }
                cell.status == HourCellStatus.OUTAGE -> {
                    bg[i] = colors.secondary
                    fg[i] = colors.onSecondary
                }
                cell.status == HourCellStatus.PARTIAL_OUTAGE -> {
                    bg[i] = ext.secondaryTint
                    fg[i] = ext.onSecondaryTint
                }
                cell.status == HourCellStatus.UNKNOWN -> {
                    bg[i] = ext.surfaceContainerHighest
                    fg[i] = colors.onSurfaceVariant
                }
                else -> {
                    bg[i] = ext.primaryTint
                    fg[i] = ext.onPrimaryTint
                }
            }
        }
        HourGridPaletteSnapshot(
            bgColors = bg,
            textColors = fg,
            currentHour = currentHour,
            currentHourIsOutage = currentIsOutage
        )
    }

    var previousSnapshot by remember { mutableStateOf(targetSnapshot) }
    var activeTarget by remember { mutableStateOf(targetSnapshot) }
    val transitionProgress = remember { Animatable(1f) }
    var hasCommittedInitial by remember { mutableStateOf(false) }

    LaunchedEffect(targetSnapshot) {
        if (!hasCommittedInitial || !animateChanges) {
            previousSnapshot = targetSnapshot
            activeTarget = targetSnapshot
            transitionProgress.snapTo(1f)
            if (animateChanges) {
                hasCommittedInitial = true
            }
        } else if (activeTarget !== targetSnapshot) {
            previousSnapshot = activeTarget
            activeTarget = targetSnapshot
            transitionProgress.snapTo(0f)
            transitionProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
            )
            previousSnapshot = targetSnapshot
        }
    }

    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp) // 2 rows * 32.dp + 4.dp gap
            // Own RenderNode so color crossfade never invalidates surrounding cards
            .graphicsLayer()
            .drawWithCache {
                val gapPx = 4.dp.toPx()
                val cellHeightPx = 32.dp.toPx()
                val cellWidthPx = ((size.width - gapPx * 11f) / 12f).coerceAtLeast(1f)
                val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                val cellSize = Size(cellWidthPx, cellHeightPx)
                val ringStrokePx = 2.dp.toPx()
                val ringStroke = Stroke(width = ringStrokePx)
                val ringInset = ringStrokePx * 0.5f
                val ringSize = Size(
                    (cellWidthPx - ringStrokePx).coerceAtLeast(1f),
                    (cellHeightPx - ringStrokePx).coerceAtLeast(1f)
                )

                onDrawBehind {
                    val t = transitionProgress.value
                    val prev = previousSnapshot
                    val next = activeTarget

                    for (h in 0 until 24) {
                        val row = h / 12
                        val col = h % 12
                        val left = col * (cellWidthPx + gapPx)
                        val top = row * (cellHeightPx + gapPx)

                        val bg = if (t >= 0.999f) {
                            next.bgColors[h]
                        } else {
                            lerp(prev.bgColors[h], next.bgColors[h], t)
                        }
                        val fg = if (t >= 0.999f) {
                            next.textColors[h]
                        } else {
                            lerp(prev.textColors[h], next.textColors[h], t)
                        }

                        drawRoundRect(
                            color = bg,
                            topLeft = Offset(left, top),
                            size = cellSize,
                            cornerRadius = corner
                        )

                        if (h == next.currentHour) {
                            drawRoundRect(
                                color = if (next.currentHourIsOutage) colors.secondary else colors.primary,
                                topLeft = Offset(left + ringInset, top + ringInset),
                                size = ringSize,
                                cornerRadius = corner,
                                style = ringStroke
                            )
                        }

                        val layoutResult = measuredLabels[h]
                        val textLeft = left + (cellWidthPx - layoutResult.size.width) * 0.5f
                        val textTop = top + (cellHeightPx - layoutResult.size.height) * 0.5f
                        drawText(
                            textLayoutResult = layoutResult,
                            color = fg,
                            topLeft = Offset(textLeft, textTop)
                        )
                    }
                }
            }
    )
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(LegendDotShape)
                .background(color)
        )
        Text(
            text = label,
            style = LabelSm,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ScheduleListSection(
    schedule: DaySchedule,
    currentMinuteOfDay: Int,
    title: String,
    filter: ScheduleFilter,
    onFilterSelected: (ScheduleFilter) -> Unit,
    cardModifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val ext = AppTheme.extendedColors

    val visibleIntervals = remember(schedule, currentMinuteOfDay, filter) {
        val allUpcoming = if (currentMinuteOfDay < 0) {
            schedule.intervals
        } else {
            schedule.upcomingAndCurrentIntervals(currentMinuteOfDay)
        }
        when (filter) {
            ScheduleFilter.ALL -> allUpcoming
            ScheduleFilter.OUTAGES_ONLY -> allUpcoming.filter { it.type == IntervalType.OUTAGE }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = HeadlineMd,
                color = colors.onSurface
            )

            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(ext.surfaceContainerLowest.copy(alpha = 0.88f))
                    .border(
                        BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
                        CircleShape
                    )
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                FilterChipButton(
                    text = "Всі",
                    selected = filter == ScheduleFilter.ALL,
                    onClick = { onFilterSelected(ScheduleFilter.ALL) }
                )
                FilterChipButton(
                    text = "Відключення",
                    selected = filter == ScheduleFilter.OUTAGES_ONLY,
                    onClick = { onFilterSelected(ScheduleFilter.OUTAGES_ONLY) }
                )
            }
        }

        Surface(
            shape = SectionCardShape,
            color = ext.surfaceContainerLowest,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
            modifier = cardModifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp)
            ) {
                if (visibleIntervals.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (filter == ScheduleFilter.OUTAGES_ONLY) {
                                "Відключень немає"
                            } else {
                                "Немає даних за інтервалами"
                            },
                            style = BodySm,
                            color = colors.onSurfaceVariant
                        )
                    }
                } else {
                    visibleIntervals.forEachIndexed { index, interval ->
                        val isCurrent = currentMinuteOfDay >= 0 && interval.containsMinute(currentMinuteOfDay)
                        ScheduleIntervalRow(interval = interval, isCurrent = isCurrent)
                        if (index < visibleIntervals.lastIndex) {
                            HorizontalDivider(
                                color = colors.outlineVariant.copy(alpha = 0.45f),
                                thickness = 1.dp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "chipScale"
    )

    Box(
        modifier = Modifier
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(if (selected) colors.primary else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            style = LabelSm,
            color = if (selected) colors.onPrimary else colors.onSurfaceVariant
        )
    }
}

@Composable
private fun ScheduleIntervalRow(
    interval: TimeInterval,
    isCurrent: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val ext = AppTheme.extendedColors
    val isOutage = interval.type == IntervalType.OUTAGE

    val rowBg = when {
        isCurrent && isOutage -> ext.secondaryTint
        isCurrent -> ext.primaryTint
        else -> Color.Transparent
    }
    val rowPaddingVertical = if (isCurrent) 12.dp else 10.dp
    val rowPaddingHorizontal = if (isCurrent) 8.dp else 4.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(IntervalRowShape)
            .background(rowBg)
            .padding(horizontal = rowPaddingHorizontal, vertical = rowPaddingVertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = when {
                    isOutage -> AppIcons.PowerOff
                    isCurrent -> AppIcons.Bolt
                    else -> AppIcons.Lightbulb
                },
                contentDescription = null,
                tint = when {
                    isCurrent && isOutage -> ext.onSecondaryTint
                    isCurrent -> ext.onPrimaryTint
                    isOutage -> colors.secondary
                    else -> colors.primary
                },
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = interval.formatRange(),
                style = MonoMd,
                color = when {
                    isCurrent && isOutage -> ext.onSecondaryTint
                    isCurrent -> ext.onPrimaryTint
                    else -> colors.onSurface
                }
            )
        }

        when {
            isCurrent -> {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(ext.surfaceContainerLowest.copy(alpha = 0.92f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Зараз",
                        style = LabelSm,
                        color = if (isOutage) ext.onSecondaryTint else ext.onPrimaryTint
                    )
                }
            }
            isOutage -> {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(ext.secondaryTint)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${TimeInterval.formatDurationCompact(interval.durationMinutes)} · Відключення",
                        style = LabelSm,
                        color = ext.onSecondaryTint
                    )
                }
            }
            else -> {
                Text(
                    text = "Світло буде",
                    style = LabelSm,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ParserStatusSection(
    settlement: String,
    syncState: SyncState,
    syncHeadline: String,
    syncStatusText: String,
    changelog: List<ChangelogEntry>,
    isExpanded: Boolean,
    isSyncing: Boolean,
    clockSecondsState: State<Float>,
    onSyncClick: () -> Unit,
    onToggleExpanded: () -> Unit,
    cardModifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val ext = AppTheme.extendedColors
    val dotColor = when (syncState) {
        SyncState.ERROR -> colors.error
        SyncState.SYNCING -> colors.secondary
        else -> colors.primary
    }
    // Keep as State<Float> (NOT `by`) so chevron rotation runs strictly in graphicsLayer
    val chevronRotationState = animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
        label = "chevronRotation"
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Парсер і оновлення",
            style = HeadlineMd,
            color = colors.onSurface
        )

        Surface(
            shape = SectionCardShape,
            color = ext.surfaceContainerLowest,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
            modifier = cardModifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PulsingStatusDot(
                            color = dotColor,
                            shouldPulse = syncState != SyncState.ERROR,
                            clockSecondsState = clockSecondsState,
                            modifier = Modifier.size(10.dp)
                        )
                        Text(
                            text = syncHeadline,
                            style = TitleMd,
                            color = colors.onSurface
                        )
                    }
                    Text(
                        text = settlement,
                        style = MonoSm,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(NoticeCardShape)
                        .background(ext.surfaceContainerLow)
                        .border(
                            BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.3f)),
                            NoticeCardShape
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = syncStatusText,
                        style = BodySm,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        onClick = onSyncClick,
                        enabled = !isSyncing,
                        shape = CircleShape,
                        color = ext.primaryTint
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SpinningIcon(
                                imageVector = AppIcons.Sync,
                                contentDescription = null,
                                tint = ext.onPrimaryTint,
                                isSpinning = isSyncing,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Оновити",
                                style = LabelSm,
                                color = ext.onPrimaryTint
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ChangelogRowShape)
                            .clickable(onClick = onToggleExpanded)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Стрічка оновлень",
                                style = LabelLg,
                                color = colors.onSurface
                            )
                            Box(
                                modifier = Modifier
                                    .widthIn(min = 20.dp)
                                    .height(20.dp)
                                    .clip(CircleShape)
                                    .background(colors.primary)
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = changelog.size.toString(),
                                    style = LabelSm,
                                    color = colors.onPrimary
                                )
                            }
                        }

                        Icon(
                            imageVector = AppIcons.ExpandMore,
                            contentDescription = if (isExpanded) "Згорнути" else "Розгорнути",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { rotationZ = chevronRotationState.value }
                        )
                    }

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically(ContentSizeSpring) + fadeIn(tween(240)),
                        exit = shrinkVertically(ContentSizeSpring) + fadeOut(tween(180))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
                            changelog.forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = entry.title,
                                            style = BodySm,
                                            color = colors.onSurface
                                        )
                                        Text(
                                            text = entry.subtitle,
                                            style = LabelSm,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = entry.timeLabel,
                                        style = MonoSm,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ScheduleScreenPreview() {
    PowerScheduleTheme(darkTheme = false) {
        ScheduleScreen(
            uiState = ScheduleUiState(
                schedule = DaySchedule.defaultFallback(TelegramScheduleParser.DEFAULT_CHANNEL_URL),
                liveNotice = LiveNotice(
                    text = "Найближчим часом очікуємо на повернення електропостачання.",
                    timeLabel = "14:10",
                    isPowerReturning = true,
                    timestampMillis = 0L
                ),
                syncHeadline = "Джерело синхронізовано",
                syncStatusText = "Перевірено 13:54 · є графік на завтра",
                currentMinuteOfDay = 13 * 60 + 56,
                currentTimeLabel = "13:56",
                isCacheLoaded = true,
                changelog = listOf(
                    ChangelogEntry(
                        id = "1",
                        title = "Завтра, 22 грудня будемо без світла з 08:00-12:30.",
                        subtitle = "На Вт, 22 груд · відключень: 1",
                        timeLabel = "20:20",
                        timestampMillis = 0L
                    )
                )
            ),
            onRefreshClick = {},
            onFilterSelected = {},
            onToggleChangelog = {}
        )
    }
}
