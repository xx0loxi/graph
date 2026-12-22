package com.example.powerschedule.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Shared decorative animation clock in seconds.
 *
 * Performance design:
 * - Defers startup on cold launch so Frame 1-20, cache hydration, and ART JIT get 100% CPU/GPU.
 * - Suspends completely (zero Choreographer callbacks, zero RenderNode invalidations) while
 *   [isPaused] is true (e.g. during active card swipe or vertical scroll) and while backgrounded.
 * - Resumes smoothly from the exact elapsed time with zero visual jump.
 */
@Composable
fun rememberAmbientClockSeconds(
    isPaused: () -> Boolean,
    coldStartDelayMs: Long = 380L
): State<Float> {
    val elapsedState = remember { mutableFloatStateOf(0f) }
    val currentIsPaused by rememberUpdatedState(isPaused)
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner) {
        if (coldStartDelayMs > 0L) {
            delay(coldStartDelayMs)
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastFrameNanos = 0L
            while (true) {
                if (currentIsPaused()) {
                    lastFrameNanos = 0L
                    snapshotFlow { currentIsPaused() }.first { !it }
                    continue
                }
                withFrameNanos { frameNanos ->
                    if (!currentIsPaused()) {
                        if (lastFrameNanos != 0L) {
                            val dtSec = ((frameNanos - lastFrameNanos) * 1e-9f)
                                .coerceIn(0f, 0.05f)
                            elapsedState.floatValue += dtSec
                        }
                        lastFrameNanos = frameNanos
                    } else {
                        lastFrameNanos = 0L
                    }
                }
            }
        }
    }

    return elapsedState
}

private data class SnowflakeSpec(
    val xFraction: Float,
    val yOffset: Float,
    val speed: Float,
    val scale: Float,
    val swayAmplitudeDp: Float,
    val swayFreq: Float,
    val swayPhase: Float,
    val rotationSpeed: Float,
    val initialRotation: Float,
    val alpha: Float,
    val isBokehDot: Boolean,
    val detailed: Boolean
)

private class WinterBackdropSprites(
    val detailedSnow: ImageBitmap,
    val simpleSnow: ImageBitmap,
    val glow1: ImageBitmap,
    val glow2: ImageBitmap,
    val spriteHalfPx: Float
)

/**
 * Ultra-lightweight animated winter gradient background with pre-baked aurora glow textures
 * and pre-baked crystalline snowflake sprites.
 *
 * Performance design:
 * - Isolated in its own graphicsLayer (RenderNode) so background ticks NEVER invalidate
 *   or re-record the foreground UI tree.
 * - All snowflake and radial glow sprites are baked asynchronously on Dispatchers.Default
 *   (zero main-thread bitmap baking on cold start).
 * - Zero per-frame radial gradient shaders (64x64 bilinear-filtered glow textures instead of
 *   screen-spanning procedural radial gradients).
 * - Driven by shared [clockSecondsState], which suspends during card swipes/scrolls and cold start.
 */
@Composable
fun WinterBackdrop(
    clockSecondsState: State<Float>,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val density = LocalDensity.current

    val flakes = remember(isDark) {
        val rng = Random(20261222)
        // 18 layered flakes: 6 distant soft bokeh dots + 12 crisp crystalline sprites
        List(18) { index ->
            val isBokeh = index < 6
            val isDetailed = !isBokeh && rng.nextFloat() < 0.6f
            SnowflakeSpec(
                xFraction = rng.nextFloat(),
                yOffset = rng.nextFloat(),
                speed = if (isBokeh) 0.035f + rng.nextFloat() * 0.035f else 0.055f + rng.nextFloat() * 0.065f,
                scale = when {
                    isBokeh -> 0.45f + rng.nextFloat() * 0.45f
                    isDetailed -> 0.72f + rng.nextFloat() * 0.42f
                    else -> 0.50f + rng.nextFloat() * 0.30f
                },
                swayAmplitudeDp = if (isBokeh) 4f + rng.nextFloat() * 6f else 7f + rng.nextFloat() * 11f,
                swayFreq = 0.8f + rng.nextFloat() * 1.3f,
                swayPhase = rng.nextFloat() * (2f * PI.toFloat()),
                rotationSpeed = (if (rng.nextBoolean()) 1f else -1f) * (14f + rng.nextFloat() * 22f),
                initialRotation = rng.nextFloat() * 360f,
                alpha = when {
                    isBokeh -> if (isDark) 0.24f + rng.nextFloat() * 0.22f else 0.36f + rng.nextFloat() * 0.26f
                    isDark -> 0.38f + rng.nextFloat() * 0.36f
                    else -> 0.48f + rng.nextFloat() * 0.36f
                },
                isBokehDot = isBokeh,
                detailed = isDetailed
            )
        }
    }

    val topColor = if (isDark) Color(0xFF0C1A18) else Color(0xFFD5E9E5)
    val midColor = if (isDark) Color(0xFF101718) else Color(0xFFECF4F2)
    val bottomColor = if (isDark) Color(0xFF13191E) else Color(0xFFE1EDF2)
    val accentGlow = if (isDark) Color(0xFF23524A) else Color(0xFFBBDCD9)
    val iceGlow = if (isDark) Color(0xFF1B3A4E) else Color(0xFFC8E2F0)
    val flakeColor = if (isDark) Color(0xFFEAF7FF) else Color(0xFFFFFFFF)

    // Bake sprites completely off the Main Thread so cold start Frame 1 is instantaneous
    val sprites by produceState<WinterBackdropSprites?>(
        initialValue = null,
        key1 = isDark,
        key2 = density.density
    ) {
        value = withContext(Dispatchers.Default) {
            val spriteSizePx = (18f * density.density).roundToInt().coerceIn(28, 96)
            val detailedSprite = bakeSnowflakeSprite(
                sizePx = spriteSizePx,
                color = flakeColor,
                strokeWidth = 1.15f * density.density,
                detailed = true,
                density = density
            )
            val simpleSprite = bakeSnowflakeSprite(
                sizePx = spriteSizePx,
                color = flakeColor,
                strokeWidth = 1.0f * density.density,
                detailed = false,
                density = density
            )
            val glow1 = bakeRadialGlowSprite(
                sizePx = 64,
                color = accentGlow,
                peakAlpha = if (isDark) 0.30f else 0.38f,
                midAlpha = if (isDark) 0.12f else 0.16f,
                density = density
            )
            val glow2 = bakeRadialGlowSprite(
                sizePx = 64,
                color = iceGlow,
                peakAlpha = if (isDark) 0.28f else 0.35f,
                midAlpha = if (isDark) 0.10f else 0.14f,
                density = density
            )
            WinterBackdropSprites(
                detailedSnow = detailedSprite,
                simpleSnow = simpleSprite,
                glow1 = glow1,
                glow2 = glow2,
                spriteHalfPx = spriteSizePx * 0.5f
            )
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            // CRITICAL: Own RenderNode so background animation frames never invalidate foreground UI
            .graphicsLayer()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val baseGradient = Brush.verticalGradient(
                    colors = listOf(topColor, midColor, bottomColor),
                    startY = 0f,
                    endY = h
                )

                val glow1Radius = (w * 0.62f).coerceAtLeast(1f)
                val glow2Radius = (w * 0.65f).coerceAtLeast(1f)
                val glow1Diameter = (glow1Radius * 2f).roundToInt().coerceAtLeast(1)
                val glow2Diameter = (glow2Radius * 2f).roundToInt().coerceAtLeast(1)
                val glow1DstSize = IntSize(glow1Diameter, glow1Diameter)
                val glow2DstSize = IntSize(glow2Diameter, glow2Diameter)

                val bokehBaseRadius = 2.6.dp.toPx()
                val swayPx = FloatArray(flakes.size) { i -> flakes[i].swayAmplitudeDp.dp.toPx() }
                val twoPi = (2.0 * PI).toFloat()
                val currentSprites = sprites
                val spriteTopLeft = if (currentSprites != null) {
                    Offset(-currentSprites.spriteHalfPx, -currentSprites.spriteHalfPx)
                } else {
                    Offset.Zero
                }

                onDrawBehind {
                    drawRect(brush = baseGradient)

                    val baked = currentSprites ?: return@onDrawBehind

                    val elapsedSec = clockSecondsState.value
                    // Match original cadence: 100 units per 120s -> 100/120 units/sec
                    val timePhase = (elapsedSec * (100f / 120f)) % 100f
                    // Smooth reverse-ping-pong shimmer over 11s half-period
                    val shimmerPhase = (elapsedSec / 11f) % 2f
                    val shimmer = if (shimmerPhase <= 1f) shimmerPhase else 2f - shimmerPhase
                    // Gentle 0.35s fade-in once animations start after cold-launch settle
                    val entranceAlpha = (elapsedSec * 2.8f + 0.35f).coerceIn(0.35f, 1f)

                    // Soft drifting frost/aurora glow via tiny pre-baked texture (zero radial shader cost)
                    val g1x = (w * (0.20f + 0.52f * shimmer) - glow1Radius).roundToInt()
                    val g1y = (h * (0.14f + 0.06f * sin(shimmer * PI.toFloat())) - glow1Radius).roundToInt()
                    drawImage(
                        image = baked.glow1,
                        dstOffset = IntOffset(g1x, g1y),
                        dstSize = glow1DstSize,
                        alpha = entranceAlpha,
                        filterQuality = FilterQuality.Low
                    )

                    val g2x = (w * (0.82f - 0.48f * shimmer) - glow2Radius).roundToInt()
                    val g2y = (h * (0.62f + 0.08f * cos(shimmer * PI.toFloat())) - glow2Radius).roundToInt()
                    drawImage(
                        image = baked.glow2,
                        dstOffset = IntOffset(g2x, g2y),
                        dstSize = glow2DstSize,
                        alpha = entranceAlpha,
                        filterQuality = FilterQuality.Low
                    )

                    for (i in flakes.indices) {
                        val flake = flakes[i]
                        val progressY = (flake.yOffset + timePhase * flake.speed * 1.35f) % 1.08f - 0.04f
                        val swayX = sin(timePhase * flake.swayFreq * twoPi * 0.08f + flake.swayPhase) * swayPx[i]
                        val cx = flake.xFraction * w + swayX
                        val cy = progressY * h
                        val finalAlpha = flake.alpha * entranceAlpha

                        if (flake.isBokehDot) {
                            drawCircle(
                                color = flakeColor.copy(alpha = finalAlpha),
                                radius = bokehBaseRadius * flake.scale,
                                center = Offset(cx, cy)
                            )
                        } else {
                            val angle = (flake.initialRotation + timePhase * flake.rotationSpeed) % 360f
                            val sprite = if (flake.detailed) baked.detailedSnow else baked.simpleSnow
                            withTransform({
                                translate(left = cx, top = cy)
                                rotate(degrees = angle, pivot = Offset.Zero)
                                scale(scaleX = flake.scale, scaleY = flake.scale, pivot = Offset.Zero)
                            }) {
                                drawImage(
                                    image = sprite,
                                    topLeft = spriteTopLeft,
                                    alpha = finalAlpha
                                )
                            }
                        }
                    }
                }
            }
    )
}

private data class GarlandBulbMeta(
    val u: Float,
    val sagFactor: Float,
    val tiltDegrees: Float,
    val colorIndex: Int,
    val cordExtraFactor: Float
)

private class GarlandAssets(
    val staticStrip: ImageBitmap,
    val litBulbSprites: List<ImageBitmap>,
    val bulbCenterOffset: Float,
    val litSpriteHalfPx: Float,
    val bulbPivotX: FloatArray,
    val bulbPivotY: FloatArray,
    val bulbTopY: FloatArray,
    val bulbGlowCenterX: FloatArray,
    val bulbGlowCenterY: FloatArray
)

/**
 * Detailed, cozy animated festive garland draped along a 3-swag catenary wire.
 *
 * Performance design:
 * - Isolated in its own graphicsLayer (RenderNode) so twinkling NEVER invalidates
 *   or re-records the scrollable Column!
 * - Entire static geometry (3-layer Bezier wire, 13 cords, 13 sockets, 13 collars,
 *   13 unlit teardrop glass bulbs) is pre-baked ONCE on Dispatchers.Default into a
 *   single ImageBitmap -> 1 drawImage call per frame instead of 68 Bezier/path draws!
 * - All 5 colored lit-bulb + radial halo + filament core + glint sprites are pre-baked
 *   ONCE on Dispatchers.Default -> 13 tiny texture blits per frame instead of 26 radial
 *   gradient shaders + 26 cubic Bezier paths!
 * - Driven by shared [clockSecondsState] which pauses during swipes/scrolls and cold start.
 */
@Composable
fun FestiveGarland(
    clockSecondsState: State<Float>,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val density = LocalDensity.current
    var measuredWidthPx by remember { mutableIntStateOf(0) }

    val bulbColors = remember {
        listOf(
            Color(0xFFFFD166), // Warm incandescent gold
            Color(0xFFFF5E62), // Cozy cranberry red
            Color(0xFF4EE6B8), // Emerald pine mint
            Color(0xFF6CC8FF), // Frosty sky blue
            Color(0xFFFFA94D)  // Warm amber peach
        )
    }

    val swagCount = 3
    val bulbCount = 13
    val bulbMeta = remember {
        List(bulbCount) { i ->
            val u = (i + 0.5f) / bulbCount
            val localT = (u * swagCount) % 1f
            val sagFactor = 2f * (1f - localT) * localT * 1.48f
            val slope = (1f - 2f * localT)
            val tiltDegrees = (slope * 11f).coerceIn(-12f, 12f)
            val cordExtra = if (i % 2 == 0) 1.0f else 1.22f
            GarlandBulbMeta(
                u = u,
                sagFactor = sagFactor,
                tiltDegrees = tiltDegrees,
                colorIndex = i % bulbColors.size,
                cordExtraFactor = cordExtra
            )
        }
    }

    val assets by produceState<GarlandAssets?>(
        initialValue = null,
        key1 = measuredWidthPx,
        key2 = isDark,
        key3 = density.density
    ) {
        if (measuredWidthPx <= 0) {
            value = null
            return@produceState
        }
        val heightPx = (48f * density.density).roundToInt().coerceAtLeast(1)
        value = withContext(Dispatchers.Default) {
            bakeGarlandAssets(
                widthPx = measuredWidthPx,
                heightPx = heightPx,
                isDark = isDark,
                density = density,
                swagCount = swagCount,
                bulbMeta = bulbMeta,
                bulbColors = bulbColors
            )
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .onSizeChanged { size ->
                if (size.width > 0 && size.width != measuredWidthPx) {
                    measuredWidthPx = size.width
                }
            }
            // CRITICAL: Own RenderNode so twinkling never invalidates the verticalScroll Column
            .graphicsLayer()
            .drawWithCache {
                val sparkleLen = 6.2.dp.toPx()
                val sparkleStroke = 0.95.dp.toPx()
                val currentAssets = assets

                onDrawBehind {
                    val baked = currentAssets ?: return@onDrawBehind

                    // 1. Single GPU blit for the entire static wire, cords, sockets, and dim bulbs
                    drawImage(image = baked.staticStrip, topLeft = Offset.Zero)

                    // 2. Smooth 96-second 4-mode twinkle with 2.5s crossfade
                    val cycleSec = clockSecondsState.value % 96f
                    val modeDuration = 24f
                    val modeIdx = ((cycleSec / modeDuration).toInt()).coerceIn(0, 3)
                    val nextModeIdx = (modeIdx + 1) % 4
                    val localSec = cycleSec % modeDuration
                    val blendWindow = 2.5f
                    val blendT = if (localSec > modeDuration - blendWindow) {
                        val raw = (localSec - (modeDuration - blendWindow)) / blendWindow
                        raw * raw * (3f - 2f * raw)
                    } else {
                        0f
                    }

                    val halfSprite = baked.litSpriteHalfPx
                    val spriteOffset = Offset(-halfSprite, -halfSprite)

                    for (i in 0 until bulbCount) {
                        val meta = bulbMeta[i]
                        val twinkleCurrent = evalGarlandMode(modeIdx, cycleSec, i)
                        val twinkle = if (blendT > 0.001f) {
                            val twinkleNext = evalGarlandMode(nextModeIdx, cycleSec, i)
                            twinkleCurrent + (twinkleNext - twinkleCurrent) * blendT
                        } else {
                            twinkleCurrent
                        }

                        // Single pre-baked lit-bulb + radial halo + filament + glint sprite blit
                        val gx = baked.bulbGlowCenterX[i]
                        val gy = baked.bulbGlowCenterY[i]
                        withTransform({
                            translate(left = gx, top = gy)
                            rotate(degrees = meta.tiltDegrees, pivot = Offset.Zero)
                        }) {
                            drawImage(
                                image = baked.litBulbSprites[meta.colorIndex],
                                topLeft = spriteOffset,
                                alpha = twinkle.coerceIn(0f, 1f)
                            )
                        }

                        // Delicate 4-point star sparkle flare on peak brightness
                        if (twinkle > 0.78f) {
                            val peakT = ((twinkle - 0.78f) / 0.22f).coerceIn(0f, 1f)
                            val starAlpha = peakT * 0.78f
                            val ray = sparkleLen * (0.55f + 0.45f * peakT)
                            val starColor = Color(0xFFFFFDF6).copy(alpha = starAlpha)
                            drawLine(
                                color = starColor,
                                start = Offset(gx - ray, gy),
                                end = Offset(gx + ray, gy),
                                strokeWidth = sparkleStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = starColor,
                                start = Offset(gx, gy - ray),
                                end = Offset(gx, gy + ray),
                                strokeWidth = sparkleStroke,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            }
    )
}

private fun bakeGarlandAssets(
    widthPx: Int,
    heightPx: Int,
    isDark: Boolean,
    density: Density,
    swagCount: Int,
    bulbMeta: List<GarlandBulbMeta>,
    bulbColors: List<Color>
): GarlandAssets {
    val d = density.density
    val w = widthPx.toFloat()
    val topY = 4.5f * d
    val sag = 13.5f * d
    val swagW = w / swagCount

    val wireColor = if (isDark) Color(0xFF3E5650) else Color(0xFF2F4B44)
    val wireHighlight = if (isDark) Color(0xFF64847C).copy(alpha = 0.45f) else Color(0xFF6B8E85).copy(alpha = 0.40f)
    val wireShadow = Color.Black.copy(alpha = if (isDark) 0.30f else 0.14f)
    val socketBodyColor = if (isDark) Color(0xFF212E2B) else Color(0xFF263B36)
    val socketCollarColor = if (isDark) Color(0xFF4B635C) else Color(0xFF47635B)

    val wirePath = Path().apply {
        moveTo(0f, topY)
        for (s in 0 until swagCount) {
            val x0 = s * swagW
            val x1 = x0 + swagW
            quadraticTo((x0 + x1) * 0.5f, topY + sag * 1.48f, x1, topY)
        }
    }

    val wireStroke = Stroke(width = 1.9f * d, cap = StrokeCap.Round)
    val wireShadowStroke = Stroke(width = 2.4f * d, cap = StrokeCap.Round)
    val wireHighlightStroke = Stroke(width = 0.7f * d, cap = StrokeCap.Round)
    val wireShadowOffsetY = 1.4f * d
    val wireHighlightOffsetY = -0.45f * d

    val baseCordLen = 3.2f * d
    val cordStroke = 1.35f * d
    val socketW = 4.2f * d
    val socketH = 3.8f * d
    val collarW = 5.0f * d
    val collarH = 1.3f * d
    val socketCorner = CornerRadius(1.2f * d, 1.2f * d)

    val bulbHalfW = 4.1f * d
    val bulbLen = 10.6f * d
    val bulbCenterYOffset = bulbLen * 0.54f

    val bulbPath = Path().apply {
        moveTo(-bulbHalfW * 0.44f, 0f)
        cubicTo(
            -bulbHalfW * 1.12f, bulbLen * 0.38f,
            -bulbHalfW * 0.96f, bulbLen * 0.96f,
            0f, bulbLen
        )
        cubicTo(
            bulbHalfW * 0.96f, bulbLen * 0.96f,
            bulbHalfW * 1.12f, bulbLen * 0.38f,
            bulbHalfW * 0.44f, 0f
        )
        close()
    }
    val bulbRimStroke = Stroke(width = 0.75f * d)

    val bulbCount = bulbMeta.size
    val bulbPivotX = FloatArray(bulbCount)
    val bulbPivotY = FloatArray(bulbCount)
    val bulbTopY = FloatArray(bulbCount)
    val bulbGlowCenterX = FloatArray(bulbCount)
    val bulbGlowCenterY = FloatArray(bulbCount)

    // 1. Bake static wire + cords + sockets + dim unlit bulbs into one bitmap
    val staticBitmap = ImageBitmap(widthPx, heightPx, ImageBitmapConfig.Argb8888)
    val staticCanvas = Canvas(staticBitmap)
    val staticDrawScope = CanvasDrawScope()
    staticDrawScope.draw(
        density = density,
        layoutDirection = LayoutDirection.Ltr,
        canvas = staticCanvas,
        size = Size(w, heightPx.toFloat())
    ) {
        translate(top = wireShadowOffsetY) {
            drawPath(path = wirePath, color = wireShadow, style = wireShadowStroke)
        }
        drawPath(path = wirePath, color = wireColor, style = wireStroke)
        translate(top = wireHighlightOffsetY) {
            drawPath(path = wirePath, color = wireHighlight, style = wireHighlightStroke)
        }

        for (i in 0 until bulbCount) {
            val meta = bulbMeta[i]
            val x = meta.u * w
            val wireY = topY + meta.sagFactor * sag
            val cordLen = baseCordLen * meta.cordExtraFactor
            val socketTop = cordLen
            val bTop = socketTop + socketH
            val color = bulbColors[meta.colorIndex]

            bulbPivotX[i] = x
            bulbPivotY[i] = wireY
            bulbTopY[i] = bTop

            // Exact world position of bulb glow center after tilt rotation around (x, wireY)
            val distToCenter = bTop + bulbCenterYOffset
            val rad = meta.tiltDegrees * (PI.toFloat() / 180f)
            bulbGlowCenterX[i] = x - sin(rad) * distToCenter
            bulbGlowCenterY[i] = wireY + cos(rad) * distToCenter

            withTransform({
                translate(left = x, top = wireY)
                rotate(degrees = meta.tiltDegrees, pivot = Offset.Zero)
            }) {
                drawLine(
                    color = socketBodyColor,
                    start = Offset.Zero,
                    end = Offset(0f, socketTop + 1f),
                    strokeWidth = cordStroke,
                    cap = StrokeCap.Round
                )
                drawRoundRect(
                    color = socketBodyColor,
                    topLeft = Offset(-socketW * 0.5f, socketTop),
                    size = Size(socketW, socketH),
                    cornerRadius = socketCorner
                )
                drawRoundRect(
                    color = socketCollarColor,
                    topLeft = Offset(-collarW * 0.5f, bTop - collarH * 0.85f),
                    size = Size(collarW, collarH),
                    cornerRadius = socketCorner
                )
                // Dim unlit tinted glass base + faint rim
                translate(top = bTop) {
                    drawPath(path = bulbPath, color = color.copy(alpha = 0.28f))
                    drawPath(
                        path = bulbPath,
                        color = Color.White.copy(alpha = 0.16f),
                        style = bulbRimStroke
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.28f),
                        radius = 1.15f * d,
                        center = Offset(-bulbHalfW * 0.36f, bulbLen * 0.34f)
                    )
                }
            }
        }
    }

    // 2. Bake 5 lit-bulb glow sprites (radial halo + bright glass + rim + filament + glint)
    val haloRadius = 20f * d
    val spriteSizePx = (haloRadius * 2.15f).roundToInt().coerceIn(48, 160)
    val halfSprite = spriteSizePx * 0.5f
    val innerCoreRadius = 4.6f * d
    val glowIntensity = if (isDark) 0.92f else 0.64f
    val glintRadius = 1.25f * d
    val glintOffset = Offset(-bulbHalfW * 0.36f, bulbLen * 0.34f - bulbCenterYOffset)

    val filamentCoreBrush = Brush.radialGradient(
        colorStops = arrayOf(
            0.0f to Color(0xFFFFFDF5).copy(alpha = 0.96f),
            0.45f to Color(0xFFFFF3C4).copy(alpha = 0.55f),
            1.0f to Color.Transparent
        ),
        center = Offset.Zero,
        radius = innerCoreRadius
    )

    val litSprites = bulbColors.map { c ->
        val bmp = ImageBitmap(spriteSizePx, spriteSizePx, ImageBitmapConfig.Argb8888)
        val canvas = Canvas(bmp)
        val scope = CanvasDrawScope()
        val haloBrush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to c.copy(alpha = 0.88f * glowIntensity),
                0.24f to c.copy(alpha = 0.46f * glowIntensity),
                0.56f to c.copy(alpha = 0.14f * glowIntensity),
                1.0f to Color.Transparent
            ),
            center = Offset.Zero,
            radius = haloRadius
        )
        scope.draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = canvas,
            size = Size(spriteSizePx.toFloat(), spriteSizePx.toFloat())
        ) {
            translate(left = halfSprite, top = halfSprite) {
                // Soft radial halo centered at filament center
                drawCircle(brush = haloBrush, radius = haloRadius, center = Offset.Zero)
                // Bright lit glass body + rim
                translate(top = -bulbCenterYOffset) {
                    drawPath(path = bulbPath, color = c.copy(alpha = 0.78f))
                    drawPath(
                        path = bulbPath,
                        color = Color.White.copy(alpha = 0.36f),
                        style = bulbRimStroke
                    )
                }
                // Warm incandescent filament core
                drawCircle(
                    brush = filamentCoreBrush,
                    radius = innerCoreRadius,
                    center = Offset.Zero
                )
                // Specular glass glint
                drawCircle(
                    color = Color.White.copy(alpha = 0.62f),
                    radius = glintRadius,
                    center = glintOffset
                )
            }
        }
        bmp
    }

    return GarlandAssets(
        staticStrip = staticBitmap,
        litBulbSprites = litSprites,
        bulbCenterOffset = bulbCenterYOffset,
        litSpriteHalfPx = halfSprite,
        bulbPivotX = bulbPivotX,
        bulbPivotY = bulbPivotY,
        bulbTopY = bulbTopY,
        bulbGlowCenterX = bulbGlowCenterX,
        bulbGlowCenterY = bulbGlowCenterY
    )
}

private fun evalGarlandMode(mode: Int, sec: Float, index: Int): Float {
    return when (mode) {
        // 0: Silky warm chasing wave
        0 -> 0.22f + 0.78f * ((sin(sec * 3.4f - index * 0.72f) + 1f) * 0.5f)
        // 1: Cozy organic breathing glow with gentle ripple
        1 -> 0.26f + 0.74f * ((sin(sec * 1.75f - index * 0.22f) + 1f) * 0.5f)
        // 2: Soft alternating twinkle (smooth cosine fade between odd/even)
        2 -> {
            val phase = sin(sec * 2.6f)
            val signed = if (index % 2 == 0) phase else -phase
            0.20f + 0.80f * ((signed + 1f) * 0.5f)
        }
        // 3: Starlight firefly shimmer
        else -> {
            val s1 = sin(sec * 4.8f + index * 2.15f)
            val s2 = cos(sec * 2.9f + index * 1.47f)
            (0.24f + 0.76f * ((s1 * s2 + 1f) * 0.5f)).coerceIn(0.18f, 1f)
        }
    }
}

private fun bakeRadialGlowSprite(
    sizePx: Int,
    color: Color,
    peakAlpha: Float,
    midAlpha: Float,
    density: Density
): ImageBitmap {
    val bitmap = ImageBitmap(sizePx, sizePx, ImageBitmapConfig.Argb8888)
    val canvas = Canvas(bitmap)
    val drawScope = CanvasDrawScope()
    val half = sizePx * 0.5f
    val brush = Brush.radialGradient(
        colorStops = arrayOf(
            0.0f to color.copy(alpha = peakAlpha),
            0.55f to color.copy(alpha = midAlpha),
            1.0f to Color.Transparent
        ),
        center = Offset(half, half),
        radius = half
    )
    drawScope.draw(
        density = density,
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = Size(sizePx.toFloat(), sizePx.toFloat())
    ) {
        drawCircle(brush = brush, radius = half, center = Offset(half, half))
    }
    return bitmap
}

// Precomputed 6-branch trig constants for sprite baking
private val BRANCH_COS = FloatArray(6) { i -> cos(i * (PI / 3.0)).toFloat() }
private val BRANCH_SIN = FloatArray(6) { i -> sin(i * (PI / 3.0)).toFloat() }
private val FORK_LEFT_COS = FloatArray(6) { i -> cos(i * (PI / 3.0) - PI / 4.2).toFloat() }
private val FORK_LEFT_SIN = FloatArray(6) { i -> sin(i * (PI / 3.0) - PI / 4.2).toFloat() }
private val FORK_RIGHT_COS = FloatArray(6) { i -> cos(i * (PI / 3.0) + PI / 4.2).toFloat() }
private val FORK_RIGHT_SIN = FloatArray(6) { i -> sin(i * (PI / 3.0) + PI / 4.2).toFloat() }

private fun bakeSnowflakeSprite(
    sizePx: Int,
    color: Color,
    strokeWidth: Float,
    detailed: Boolean,
    density: Density
): ImageBitmap {
    val bitmap = ImageBitmap(sizePx, sizePx, ImageBitmapConfig.Argb8888)
    val canvas = Canvas(bitmap)
    val drawScope = CanvasDrawScope()
    val size = Size(sizePx.toFloat(), sizePx.toFloat())
    val center = Offset(sizePx * 0.5f, sizePx * 0.5f)
    val radius = sizePx * 0.42f

    drawScope.draw(
        density = density,
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = size
    ) {
        drawSnowCrystal(
            center = center,
            radius = radius,
            color = color,
            strokeWidth = strokeWidth,
            detailed = detailed
        )
    }
    return bitmap
}

private fun DrawScope.drawSnowCrystal(
    center: Offset,
    radius: Float,
    color: Color,
    strokeWidth: Float,
    detailed: Boolean
) {
    val cx = center.x
    val cy = center.y
    val branchPoint = radius * 0.58f
    val forkLen = radius * 0.34f
    val forkStroke = strokeWidth * 0.78f

    for (i in 0 until 6) {
        val cosT = BRANCH_COS[i]
        val sinT = BRANCH_SIN[i]

        drawLine(
            color = color,
            start = center,
            end = Offset(cx + cosT * radius, cy + sinT * radius),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )

        if (detailed) {
            val bx = cx + cosT * branchPoint
            val by = cy + sinT * branchPoint
            val bOffset = Offset(bx, by)

            drawLine(
                color = color,
                start = bOffset,
                end = Offset(bx + FORK_LEFT_COS[i] * forkLen, by + FORK_LEFT_SIN[i] * forkLen),
                strokeWidth = forkStroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color,
                start = bOffset,
                end = Offset(bx + FORK_RIGHT_COS[i] * forkLen, by + FORK_RIGHT_SIN[i] * forkLen),
                strokeWidth = forkStroke,
                cap = StrokeCap.Round
            )
        }
    }
    // Delicate crystalline center glisten
    drawCircle(
        color = color,
        radius = strokeWidth * 0.85f,
        center = center
    )
}
