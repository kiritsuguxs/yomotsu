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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.presentation.core.components.material.LocalScreenBackdrop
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
                if (last != 0L) seconds.floatValue += (now - last).coerceAtMost(100_000_000L) / 1e9f
                last = now
                delay(40)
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
    val still = remember { mutableFloatStateOf(1.3f) }
    val clock = if (selected != 0) effectClock() else still
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(vertical = 12.dp)) {
        Text(stringResource(R.string.ambient_title), Modifier.padding(horizontal = 16.dp), color = colors.primary)
        LazyRow(
            modifier = Modifier.selectableGroup(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(names.size) { i ->
                val active = selected == i
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier.width(94.dp).clip(shape)
                        .selectable(active, role = Role.RadioButton) { prefs.ambientEffect.set(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().height(112.dp).clip(shape).background(colors.background)
                        .border(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outlineVariant, shape)) {
                        if (i != 0) Particles(i, strength, if (active) clock else still, true)
                    }
                    Text(names[i], Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.labelMedium,
                        color = if (active) colors.primary else colors.onSurface)
                }
            }
        }
        if (selected != 0) {
            Text(stringResource(R.string.ambient_strength), Modifier.padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                levels.forEachIndexed { index, label ->
                    FilterChip(strength == index + 1, { prefs.ambientIntensity.set(index + 1) }, { Text(label) })
                }
            }
        }
    }
}

@Composable
private fun Particles(effect: Int, level: Int, clock: State<Float>, preview: Boolean = false) {
    val seed = remember { Random(2027).let { r -> FloatArray(240) { r.nextFloat() } } }
    val colors = MaterialTheme.colorScheme
    val ink = colors.onBackground
    val accent = colors.primary
    Canvas(Modifier.fillMaxSize()) {
        if (size.minDimension <= 0f) return@Canvas
        val t = clock.value
        val w = size.width
        val h = size.height
        val intensity = level.coerceIn(1, 3)
        val opacity = if (preview) .82f else .16f + .09f * intensity
        val unit = if (preview) .7.dp.toPx() else 1.dp.toPx()
        if (effect == 3) {
            repeat(3) { i ->
                val center = Offset(w * (.5f + .42f * sin(t * .24f + i * 2f)), h * (.2f + .23f * i))
                val color = if (i == 1) Color(0xFF21C9B0) else accent
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = opacity * .48f),
                    color.copy(alpha = 0f)), center, w * .82f), w * .82f, center)
            }
            return@Canvas
        }
        val count = if (preview) 20 else 12 + 14 * intensity
        repeat(count) { i ->
            val a = seed[i * 4]
            val b = seed[i * 4 + 1]
            val c = seed[i * 4 + 2]
            val phase = seed[i * 4 + 3] * 6.28f
            val r = (.65f + c * 1.35f) * unit
            val alpha = opacity * (.4f + .6f * c)
            val x = w * a + sin(t * .7f + phase) * unit * 12f
            val y = h * ((b + t * (.038f + c * .06f)) % 1f)
            when (effect) {
                1 -> drawCircle(ink, r, Offset(x, y), alpha)
                2 -> rotate(phase * 60f + t * 48f, Offset(x, y)) {
                    drawOval(Color(0xFFEF88B5), Offset(x - r, y - 2*r), Size(2*r, 4*r), alpha)
                }
                4 -> {
                    val p = Offset(x, h * b + sin(t + phase) * 10 * unit)
                    val glow = alpha * (.55f + .45f * sin(phase + t * 1.6f))
                    drawCircle(Color(0xFFE9CF52), 3*r, p, glow * .2f)
                    drawCircle(Color(0xFFE9CF52), r, p, glow)
                }
                5 -> {
                    val top = h * ((b + t * (.33f + c * .25f)) % 1f)
                    val left = a * w - top * .08f
                    drawLine(ink, Offset(left, top), Offset(left - unit, top + 12*unit), unit, alpha = alpha)
                }
                6 -> {
                    drawCircle(ink, r * .6f, Offset(a*w, b*h), alpha)
                    if (i < 2) {
                        val f = (t * .21f + i * .5f) % 1f
                        if (f < .22f) {
                            val head = Offset(w * (1f - f * 5f), h * (b * .6f + f))
                            drawLine(ink, head, head + Offset(22*unit, -12*unit), unit, alpha = opacity)
                        }
                    }
                }
                7 -> drawCircle(Color(0xFFFF8643), r, Offset(x, h - y), alpha * y / h.coerceAtLeast(1f))
                8 -> {
                    val f = (t * .42f + a) % 1f
                    if (i < intensity + 1 && f < .7f) {
                        val radius = size.minDimension * .26f * sqrt(f)
                        repeat(16) { k ->
                            val angle = k * .392699f + phase
                            val origin = Offset(w * (.15f + .7f*b), h * (.12f + .65f*c + .13f*f*f))
                            val ray = Offset(cos(angle), sin(angle)) * radius
                            drawLine(if (i % 2 == 0) accent else Color(0xFFFFBB55),
                                origin + ray * .78f, origin + ray, 1.4f * unit, alpha = opacity * (1f - f/.7f))
                        }
                    }
                }
            }
        }
    }
}
