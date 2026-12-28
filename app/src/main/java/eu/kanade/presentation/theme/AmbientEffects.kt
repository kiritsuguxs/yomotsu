package eu.kanade.presentation.theme

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import tachiyomi.presentation.core.components.material.LocalScreenBackdrop
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.math.*
import kotlin.random.Random

@Composable
internal fun WithEffects(content: @Composable () -> Unit) {
    val prefs = remember { Injekt.get<UiPreferences>() }
    val effect by prefs.ambientEffect.collectAsState()
    val layer: (@Composable () -> Unit)? = if (effect in 1..8) {
        val intensity by prefs.ambientIntensity.collectAsState()
        val clock = effectClock()
        val draw: @Composable () -> Unit = remember(effect, intensity, clock) {
            { Particles(effect, intensity, clock) }
        }
        draw
    } else null
    CompositionLocalProvider(LocalScreenBackdrop provides layer, content = content)
}

@Composable
internal fun powerSaving(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saving = power?.isPowerSaveMode == true
            }
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    return saving
}

@Composable
internal fun effectClock(saving: Boolean = powerSaving()): State<Float> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(lifecycle, saving) {
        if (!saving) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (isActive && ValueAnimator.areAnimatorsEnabled()) {
                val now = withFrameNanos { it }
                if (last != 0L) seconds.floatValue += (now - last).coerceAtMost(50_000_000L) / 1e9f
                last = now
                delay(16)
            }
        }
    }
    return seconds
}

@Composable
internal fun EffectPicker(prefs: UiPreferences) {
    val selected by prefs.ambientEffect.collectAsState()
    val strength by prefs.ambientIntensity.collectAsState()
    val names = stringArrayResource(R.array.ambient_names)
    val levels = stringArrayResource(R.array.ambient_levels)
    val still = remember { mutableFloatStateOf(2.4f) }
    val clock = if (selected != 0) effectClock() else still
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(vertical = 12.dp)) {
        Text(stringResource(R.string.ambient_title), Modifier.padding(horizontal = 16.dp), color = colors.primary)
        LazyRow(
            modifier = Modifier.selectableGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(names.size) { i ->
                val active = selected == i
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier
                        .width(96.dp)
                        .clip(shape)
                        .selectable(active, role = Role.RadioButton) { prefs.ambientEffect.set(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(116.dp)
                            .clip(shape)
                            .background(colors.background)
                            .border(
                                if (active) 2.dp else 1.dp,
                                if (active) colors.primary else colors.outlineVariant.copy(alpha = 0.7f),
                                shape,
                            ),
                    ) {
                        if (i != 0) {
                            Particles(i, strength, if (active) clock else still, preview = true)
                        }
                    }
                    Text(
                        text = names[i],
                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) colors.primary else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (selected != 0) {
            Text(stringResource(R.string.ambient_strength), Modifier.padding(horizontal = 16.dp))
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                levels.forEachIndexed { index, label ->
                    FilterChip(strength == index + 1, { prefs.ambientIntensity.set(index + 1) }, { Text(label) })
                }
            }
        }
    }
}

private fun verticalEdgeFade(yNorm: Float): Float {
    val topFade = (yNorm / 0.12f).coerceIn(0f, 1f)
    val bottomFade = ((1f - yNorm) / 0.12f).coerceIn(0f, 1f)
    return topFade * bottomFade
}

private fun DrawScope.drawSakuraPetal(
    center: Offset,
    radius: Float,
    angleDeg: Float,
    color: Color,
    alpha: Float,
    flipScale: Float,
) {
    rotate(angleDeg, center) {
        val w = radius * 1.15f * flipScale.coerceAtLeast(0.32f)
        val h = radius * 1.85f
        val path = Path().apply {
            moveTo(center.x, center.y + h * 0.55f)
            cubicTo(
                center.x - w * 1.3f, center.y + h * 0.1f,
                center.x - w * 1.1f, center.y - h * 0.72f,
                center.x - w * 0.18f, center.y - h * 0.48f,
            )
            lineTo(center.x, center.y - h * 0.25f)
            lineTo(center.x + w * 0.18f, center.y - h * 0.48f)
            cubicTo(
                center.x + w * 1.1f, center.y - h * 0.72f,
                center.x + w * 1.3f, center.y + h * 0.1f,
                center.x, center.y + h * 0.55f,
            )
            close()
        }
        drawPath(path, color = color, alpha = alpha)
    }
}

private val FireworkPalettes = listOf(
    Color(0xFFFFD166) to Color(0xFFFF6B6B), // Dourado / Coral
    Color(0xFF64DFDF) to Color(0xFF5390D9), // Ciano / Azul
    Color(0xFFFF9F1C) to Color(0xFFFFBF69), // Âmbar quente
    Color(0xFFE0AAFF) to Color(0xFFC77DFF), // Lavanda festival
)

@Composable
private fun Particles(effect: Int, level: Int, clock: State<Float>, preview: Boolean = false) {
    val seed = remember { Random(2027).let { r -> FloatArray(320) { r.nextFloat() } } }
    val colors = MaterialTheme.colorScheme
    val ink = colors.onBackground
    val accent = colors.primary
    val isDark = ink.luminance() > 0.5f

    Canvas(Modifier.fillMaxSize()) {
        if (size.minDimension <= 0f) return@Canvas
        val t = clock.value
        val w = size.width
        val h = size.height
        val intensity = level.coerceIn(1, 3)
        val opacity = if (preview) 0.90f else (0.20f + 0.10f * intensity)
        val unit = if (preview) 0.85.dp.toPx() else 1.dp.toPx()

        when (effect) {
            // 1. Neve em duas profundidades com fade nas bordas
            1 -> {
                val count = if (preview) 26 else 18 + 16 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val isNear = c > 0.58f
                    val speed = if (isNear) 0.055f + c * 0.045f else 0.025f + c * 0.025f
                    val yNorm = (b + t * speed) % 1f
                    val x = w * a + sin(t * (if (isNear) 0.9f else 0.55f) + phase) * unit * (if (isNear) 14f else 8f)
                    val y = h * yNorm
                    val r = (if (isNear) 1.5f + c * 1.4f else 0.7f + c * 0.8f) * unit
                    val alpha = opacity * verticalEdgeFade(yNorm) * (if (isNear) 0.85f else 0.45f)
                    if (isNear) {
                        drawCircle(ink, r * 2.1f, Offset(x, y), alpha * 0.18f)
                    }
                    drawCircle(ink, r, Offset(x, y), alpha)
                }
            }

            // 2. Sakura com pétalas reais em Path e dois tons
            2 -> {
                val count = if (preview) 16 else 10 + 10 * intensity
                val pinkLight = Color(0xFFFFB7D5)
                val pinkDeep = Color(0xFFF06CA5)
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val yNorm = (b + t * (0.042f + c * 0.048f)) % 1f
                    val xNorm = (a + yNorm * 0.18f + sin(t * 0.85f + phase) * 0.06f + 1f) % 1f
                    val r = (1.6f + c * 1.7f) * unit
                    val alpha = opacity * verticalEdgeFade(yNorm) * (0.55f + 0.45f * c)
                    val flip = 0.55f + 0.45f * abs(cos(t * 1.5f + phase))
                    val color = if (i % 2 == 0) pinkLight else pinkDeep
                    drawSakuraPetal(
                        center = Offset(w * xNorm, h * yNorm),
                        radius = r,
                        angleDeg = phase * 57.3f + t * (34f + c * 28f),
                        color = color,
                        alpha = alpha,
                        flipScale = flip,
                    )
                }
            }

            // 3. Aurora boreal em ondas luminosas + estrelas sutis
            3 -> {
                val starCount = if (preview) 12 else 22
                repeat(starCount) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1] * 0.72f
                    val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 1.8f + seed[i * 4 + 3] * 6.28f))
                    drawCircle(ink, (0.5f + seed[i * 4 + 2] * 0.6f) * unit, Offset(sx, sy), opacity * 0.42f * twinkle)
                }
                val ribbons = listOf(
                    Triple(accent, 0.24f, 0.0f),
                    Triple(Color(0xFF21C9B0), 0.38f, 2.1f),
                    Triple(Color(0xFF7B61FF), 0.52f, 4.2f),
                )
                ribbons.forEachIndexed { idx, (color, baseY, phase) ->
                    val cx = w * (0.5f + 0.36f * sin(t * 0.28f + phase))
                    val cy = h * (baseY + 0.06f * cos(t * 0.22f + idx))
                    val rad = w * (0.72f + idx * 0.12f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                color.copy(alpha = opacity * (if (preview) 0.55f else 0.38f)),
                                color.copy(alpha = opacity * 0.12f),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = rad,
                        ),
                        radius = rad,
                        center = Offset(cx, cy),
                    )
                }
            }

            // 4. Vagalumes com núcleo dourado + duplo halo orgânico
            4 -> {
                val count = if (preview) 14 else 12 + 10 * intensity
                val goldCore = Color(0xFFFFF3B0)
                val goldHalo = Color(0xFFE9C46A)
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val x = w * a + sin(t * (0.45f + c * 0.35f) + phase) * unit * 16f
                    val y = h * b + cos(t * (0.38f + c * 0.25f) + phase * 1.3f) * unit * 12f
                    val r = (0.9f + c * 1.15f) * unit
                    val pulse = 0.25f + 0.75f * (0.5f + 0.5f * sin(phase + t * (1.3f + c * 1.1f)))
                    val alpha = opacity * pulse
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(goldHalo.copy(alpha = alpha * 0.52f), Color.Transparent),
                            center = Offset(x, y),
                            radius = r * 5.2f,
                        ),
                        radius = r * 5.2f,
                        center = Offset(x, y),
                    )
                    drawCircle(goldCore, r * 1.25f, Offset(x, y), alpha.coerceIn(0f, 1f))
                }
            }

            // 5. Chuva com comprimentos variados, gradiente diagonal e respingos suaves na base
            5 -> {
                val count = if (preview) 24 else 22 + 18 * intensity
                val dropBase = if (isDark) Color(0xFFC8E0FF) else Color(0xFF4F76A8)
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val depth = 0.4f + 0.6f * c
                    val speed = 0.48f + 0.52f * c
                    val yNorm = (b + t * speed) % 1f
                    val xTop = a * w - yNorm * w * 0.08f
                    val yTop = yNorm * h
                    val len = (10f + c * 18f) * unit
                    val dx = -len * 0.14f
                    val alpha = opacity * verticalEdgeFade(yNorm) * depth
                    val start = Offset(xTop, yTop)
                    val end = Offset(xTop + dx, yTop + len)
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, dropBase.copy(alpha = alpha * 0.95f)),
                            start = start,
                            end = end,
                        ),
                        start = start,
                        end = end,
                        strokeWidth = (0.7f + c * 0.95f) * unit,
                        cap = StrokeCap.Round,
                    )
                }
                if (!preview) {
                    repeat(6) { i ->
                        val f = (t * 1.4f + seed[i * 4 + 2] * 3f) % 1f
                        if (f < 0.45f) {
                            val p = f / 0.45f
                            val rx = w * seed[i * 4]
                            val ry = h * (0.90f + seed[i * 4 + 1] * 0.08f)
                            drawCircle(
                                color = dropBase.copy(alpha = opacity * (1f - p) * 0.45f),
                                radius = (2f + p * 10f) * unit,
                                center = Offset(rx, ry),
                                style = Stroke(width = 0.8f * unit),
                            )
                        }
                    }
                }
            }

            // 6. Estrelas cadentes com céu cintilante + cauda luminosa em gradiente (visível no preview!)
            6 -> {
                val starCount = if (preview) 18 else 32
                repeat(starCount) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * (1.4f + c * 1.6f) + phase))
                    val r = (0.45f + c * 0.85f) * unit
                    drawCircle(ink, r, Offset(sx, sy), opacity * 0.55f * twinkle)
                }
                val meteorCount = if (preview) 2 else intensity.coerceAtMost(3)
                repeat(meteorCount) { i ->
                    val p = if (preview) {
                        if (i == 0) 0.42f else 0.70f
                    } else {
                        val cycle = (t * (0.24f + i * 0.05f) + i * 0.37f) % 1f
                        if (cycle > 0.36f) return@repeat
                        cycle / 0.36f
                    }
                    val startX = w * (if (preview) (0.88f - i * 0.24f) else (0.25f + seed[i * 4] * 0.75f))
                    val startY = h * (if (preview) (0.14f + i * 0.34f) else (0.04f + seed[i * 4 + 1] * 0.42f))
                    val travel = size.minDimension * (if (preview) 0.62f else 0.78f)
                    val head = Offset(startX - p * travel * 0.82f, startY + p * travel * 0.48f)
                    val tailLen = size.minDimension * (if (preview) 0.44f else 0.38f)
                    val tail = Offset(head.x + tailLen * 0.82f, head.y - tailLen * 0.48f)
                    val fade = if (preview) 1f else sin(p * PI.toFloat()).coerceIn(0f, 1f)
                    val meteorColor = if (isDark) Color(0xFFE6F1FF) else accent
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, meteorColor.copy(alpha = opacity * fade * 0.95f)),
                            start = tail,
                            end = head,
                        ),
                        start = tail,
                        end = head,
                        strokeWidth = 2.0f * unit,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = opacity * fade), meteorColor.copy(alpha = opacity * fade * 0.35f), Color.Transparent),
                            center = head,
                            radius = 6f * unit,
                        ),
                        radius = 6f * unit,
                        center = head,
                    )
                    drawCircle(Color.White, 1.5f * unit, head, alpha = (opacity * fade).coerceIn(0f, 1f))
                }
            }

            // 7. Brasas incandescentes subindo com halo quente e núcleo amarelo-branco
            7 -> {
                val count = if (preview) 20 else 16 + 14 * intensity
                val coreColor = Color(0xFFFFF0A6)
                val emberColor = Color(0xFFFF6D2E)
                val deepColor = Color(0xFFD9381E)
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val life = (b + t * (0.065f + c * 0.085f)) % 1f
                    val y = h * (1f - life)
                    val x = w * a + sin(t * (1.2f + c) + phase) * unit * (10f + 8f * life)
                    val r = (0.75f + c * 1.35f) * unit * (1f - life * 0.35f)
                    val alpha = opacity * sin(life * PI.toFloat()).coerceIn(0f, 1f) * (0.65f + 0.35f * c)
                    val glowTint = if (i % 3 == 0) deepColor else emberColor
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glowTint.copy(alpha = alpha * 0.58f), Color.Transparent),
                            center = Offset(x, y),
                            radius = r * 4.6f,
                        ),
                        radius = r * 4.6f,
                        center = Offset(x, y),
                    )
                    drawCircle(coreColor, r, Offset(x, y), alpha.coerceIn(0f, 1f))
                }
            }

            // 8. Fogos de artifício reais: subida -> explosão radial com raios variados, gravidade e glow central
            8 -> {
                val burstCount = if (preview) 2 else (intensity + 1).coerceAtMost(4)
                repeat(burstCount) { i ->
                    val (primarySpark, secondarySpark) = FireworkPalettes[(i + if (preview) 0 else (t * 0.25f).toInt()) % FireworkPalettes.size]
                    val originX = w * (if (preview) (if (i == 0) 0.36f else 0.72f) else (0.18f + seed[i * 4 + 1] * 0.64f))
                    val originY = h * (if (preview) (if (i == 0) 0.34f else 0.66f) else (0.16f + seed[i * 4 + 2] * 0.42f))
                    val progress = if (preview) {
                        if (i == 0) 0.44f else 0.28f
                    } else {
                        val cycle = (t * (0.36f + i * 0.06f) + seed[i * 4] * 1.4f) % 1f
                        if (cycle < 0.24f) {
                            // Rastro de subida do foguete
                            val launch = cycle / 0.24f
                            val yCur = h * 0.96f + (originY - h * 0.96f) * (1f - (1f - launch).pow(2))
                            val head = Offset(originX, yCur)
                            val tail = Offset(originX, (yCur + 22f * unit).coerceAtMost(h))
                            drawLine(
                                brush = Brush.linearGradient(
                                    colors = listOf(Color.Transparent, primarySpark.copy(alpha = opacity * 0.9f)),
                                    start = tail,
                                    end = head,
                                ),
                                start = tail,
                                end = head,
                                strokeWidth = 1.6f * unit,
                                cap = StrokeCap.Round,
                            )
                            drawCircle(Color.White, 1.8f * unit, head, alpha = opacity)
                            return@repeat
                        }
                        ((cycle - 0.24f) / 0.76f).coerceIn(0f, 1f)
                    }

                    val expand = 1f - (1f - progress).pow(2.4f)
                    val fade = (1f - progress).pow(1.25f)
                    val maxRadius = size.minDimension * (if (preview) (if (i == 0) 0.36f else 0.25f) else 0.28f)
                    val gravity = progress * progress * maxRadius * 0.36f
                    val center = Offset(originX, originY + gravity * 0.25f)

                    // Flash central luminoso no início da explosão
                    if (progress < 0.55f) {
                        val flashAlpha = opacity * (1f - progress / 0.55f) * 0.65f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White.copy(alpha = flashAlpha), primarySpark.copy(alpha = flashAlpha * 0.4f), Color.Transparent),
                                center = center,
                                radius = maxRadius * 0.55f,
                            ),
                            radius = maxRadius * 0.55f,
                            center = center,
                        )
                    }

                    // Anel externo + anel interno com comprimentos e pontas brilhantes variados
                    val rays = if (preview) 18 else 22
                    repeat(rays) { k ->
                        val angle = (k * (2f * PI.toFloat() / rays)) + seed[(k * 3 + i) % seed.size] * 0.22f
                        val lenScale = 0.72f + seed[(k * 5 + i + 7) % seed.size] * 0.42f
                        val rOuter = maxRadius * expand * lenScale
                        val rInner = (rOuter * 0.58f).coerceAtLeast(0f)
                        val drop = gravity * lenScale
                        val dir = Offset(cos(angle), sin(angle))
                        val tailPt = Offset(originX + dir.x * rInner, originY + dir.y * rInner + drop * 0.55f)
                        val headPt = Offset(originX + dir.x * rOuter, originY + dir.y * rOuter + drop)
                        val sparkColor = if (k % 2 == 0) primarySpark else secondarySpark
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(Color.Transparent, sparkColor.copy(alpha = opacity * fade)),
                                start = tailPt,
                                end = headPt,
                            ),
                            start = tailPt,
                            end = headPt,
                            strokeWidth = (1.5f + (k % 2) * 0.45f) * unit,
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 1.15f * unit,
                            center = headPt,
                            alpha = (opacity * fade * 0.95f).coerceIn(0f, 1f),
                        )
                    }
                }
            }
        }
    }
}
