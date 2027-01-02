package eu.kanade.presentation.theme

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.RuntimeShader
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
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

private const val MAX_EFFECT_ID = 12

private val LocalAmbientClock = staticCompositionLocalOf<State<Float>?> { null }

@Composable
internal fun WithEffects(content: @Composable () -> Unit) {
    val prefs = remember { Injekt.get<UiPreferences>() }
    val effect by prefs.ambientEffect.collectAsState()
    val intensity by prefs.ambientIntensity.collectAsState()
    val saving = powerSaving()
    val active = effect in 1..MAX_EFFECT_ID && !saving
    val clock = if (active) effectClock(saving = saving) else null
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalScreenBackdrop provides null,
            LocalAmbientClock provides clock,
            content = content,
        )
        if (active && clock != null) {
            Particles(
                effect = effect,
                level = intensity,
                clock = clock,
                preview = false,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(),
            )
        }
    }
}

private object PowerSaveMonitor {
    @Volatile
    private var receiverRegistered = false
    private val state = kotlinx.coroutines.flow.MutableStateFlow(false)

    fun observe(context: Context): kotlinx.coroutines.flow.StateFlow<Boolean> {
        if (!receiverRegistered) {
            synchronized(this) {
                if (!receiverRegistered) {
                    val appContext = context.applicationContext
                    val power = appContext.getSystemService(PowerManager::class.java)
                    state.value = power?.isPowerSaveMode == true
                    val receiver = object : BroadcastReceiver() {
                        override fun onReceive(ctx: Context, intent: Intent) {
                            state.value = power?.isPowerSaveMode == true
                        }
                    }
                    runCatching {
                        appContext.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
                        receiverRegistered = true
                    }
                }
            }
        }
        return state
    }
}

@Composable
internal fun powerSaving(): Boolean {
    val context = LocalContext.current
    val flow = remember(context) { PowerSaveMonitor.observe(context) }
    val saving by flow.collectAsState()
    return saving
}

@Composable
internal fun effectClock(saving: Boolean = powerSaving()): State<Float> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(lifecycle, saving) {
        if (!saving) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var last = 0L
                while (isActive && ValueAnimator.areAnimatorsEnabled()) {
                    val now = withFrameNanos { it }
                    if (last != 0L) {
                        seconds.floatValue += (now - last).coerceAtMost(50_000_000L) / 1e9f
                    }
                    last = now
                    // ~45-60 FPS fluid ambient motion without spinning unbounded on high-refresh displays.
                    delay(16)
                }
            }
        }
    }
    return seconds
}

private fun previewBackdrop(effect: Int, baseBackground: Color, isDark: Boolean): Brush {
    if (!isDark) {
        return Brush.verticalGradient(listOf(baseBackground, baseBackground))
    }
    val top = when (effect) {
        1 -> Color(0xFF0A111D) // Snow
        2 -> Color(0xFF140D13) // Sakura
        3 -> Color(0xFF071217) // Aurora
        4 -> Color(0xFF0A100B) // Fireflies
        5 -> Color(0xFF09101A) // Rain
        6 -> Color(0xFF080A14) // Meteors
        7 -> Color(0xFF110A08) // Embers
        8 -> Color(0xFF0C1016) // Mist
        9 -> Color(0xFF0E0918) // Nebula
        10 -> Color(0xFF0F0D0B) // Dust
        11 -> Color(0xFF090F17) // Waves
        12 -> Color(0xFF0D0B14) // Bokeh
        else -> baseBackground
    }
    val bottom = when (effect) {
        7 -> Color(0xFF1A0D09)
        3 -> Color(0xFF05090D)
        8 -> Color(0xFF080B10)
        9 -> Color(0xFF06050B)
        else -> baseBackground
    }
    return Brush.verticalGradient(listOf(top, bottom))
}

@Composable
internal fun EffectPicker(prefs: UiPreferences) {
    val selected by prefs.ambientEffect.collectAsState()
    val strength by prefs.ambientIntensity.collectAsState()
    val names = stringArrayResource(R.array.ambient_names)
    val levels = stringArrayResource(R.array.ambient_levels)
    val still = remember { mutableFloatStateOf(3.2f) }
    val sharedClock = LocalAmbientClock.current
    val clock = when {
        selected == 0 -> still
        sharedClock != null -> sharedClock
        else -> effectClock()
    }
    val colors = MaterialTheme.colorScheme
    val isDark = colors.onBackground.luminance() > 0.5f
    Column(Modifier.padding(vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.ambient_title),
            modifier = Modifier.padding(horizontal = 16.dp),
            color = colors.primary,
            style = MaterialTheme.typography.titleSmall,
        )
        LazyRow(
            modifier = Modifier.selectableGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(names.size) { i ->
                val active = selected == i
                val shape = RoundedCornerShape(18.dp)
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
                            .height(118.dp)
                            .clip(shape)
                            .background(remember(i, colors.background, isDark) { previewBackdrop(i, colors.background, isDark) })
                            .border(
                                width = if (active) 2.dp else 1.dp,
                                color = if (active) colors.primary else colors.outlineVariant.copy(alpha = 0.55f),
                                shape = shape,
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
            Text(
                text = stringResource(R.string.ambient_strength),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.labelLarge,
            )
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

// ---------- AGSL Shaders (API 33+) ----------

private const val AURORA_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float uAlpha;
uniform float uSpeed;
layout(color) uniform half4 uCol1;
layout(color) uniform half4 uCol2;
layout(color) uniform half4 uCol3;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * noise(p);
        p = p * float2(2.03, 2.01) + float2(1.7, 9.2);
        a *= 0.5;
    }
    return v;
}

half3 curtain(float2 uv, float t, float fi, half3 col) {
    float edgeY = 0.30 + fi * 0.14 + (fbm(float2(uv.x * 2.1 + t * (0.09 + fi * 0.022) + fi * 3.1, t * 0.05)) - 0.5) * 0.28;
    float d = edgeY - uv.y;
    float fall = d >= 0.0 ? exp(-d * 4.0) : exp(d * 20.0);
    float band = smoothstep(0.20, 0.78, fbm(float2(uv.x * 1.45 - t * 0.055 + fi * 5.7, fi * 2.3)));
    float rays = 0.42 + 0.58 * noise(float2(uv.x * 22.0 + t * 0.18 + fi * 4.0, uv.y * 2.0 - t * 0.10));
    float edgeFade = smoothstep(0.0, 0.10, uv.y) * (1.0 - smoothstep(0.58, 1.0, uv.y));
    return col * (fall * band * rays * edgeFade);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0, 1.0));
    float t = uTime * uSpeed;
    half3 acc = curtain(uv, t, 0.0, uCol1.rgb)
              + curtain(uv, t, 1.0, uCol2.rgb)
              + curtain(uv, t, 2.0, uCol3.rgb);
    half alpha = half(uAlpha);
    half3 scaled = acc * alpha;
    half a = clamp(max(scaled.r, max(scaled.g, scaled.b)), half(0.0), alpha);
    half3 rgb = clamp(scaled, half3(0.0), half3(a));
    return half4(rgb, a);
}
"""

private const val NEBULA_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float uAlpha;
layout(color) uniform half4 uCol1;
layout(color) uniform half4 uCol2;
layout(color) uniform half4 uCol3;

float hash21(float2 p) {
    p = fract(p * float2(234.34, 435.345));
    p += dot(p, p + 34.23);
    return fract(p.x * p.y);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * noise(p);
        p = p * float2(2.04, 1.97) + float2(3.1, 1.9);
        a *= 0.5;
    }
    return v;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0, 1.0));
    float t = uTime * 0.08;
    float2 p = (uv - 0.5) * float2(2.2, 3.0);
    float2 q = float2(
        fbm(p + float2(t * 0.5, 0.0)),
        fbm(p + float2(5.2, 1.3 - t * 0.4))
    );
    float n1 = fbm(p + 1.8 * q + float2(t * 0.25, -t * 0.2));
    float n2 = fbm(p * 1.4 - 1.3 * q + float2(-t * 0.3, t * 0.22));
    float m1 = smoothstep(0.32, 0.85, n1);
    float m2 = smoothstep(0.38, 0.88, n2);
    float core = pow(clamp(m1 * m2 * 1.4, 0.0, 1.0), 1.4);
    float vignette = 1.0 - smoothstep(0.35, 1.15, length((uv - 0.5) * float2(1.2, 1.0)));
    half3 acc = (uCol1.rgb * m1 + uCol2.rgb * m2 + uCol3.rgb * core) * half(0.45 + 0.55 * vignette);
    half alpha = half(uAlpha);
    half3 scaled = acc * alpha;
    half a = clamp(max(scaled.r, max(scaled.g, scaled.b)), half(0.0), alpha);
    half3 rgb = clamp(scaled, half3(0.0), half3(a));
    return half4(rgb, a);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun compileShader(source: String): RuntimeShader? = runCatching { RuntimeShader(source) }.getOrNull()

// ---------- Helpers & cached gradients ----------

private fun verticalEdgeFade(yNorm: Float): Float {
    val topFade = (yNorm / 0.10f).coerceIn(0f, 1f)
    val bottomFade = ((1f - yNorm) / 0.10f).coerceIn(0f, 1f)
    return topFade * bottomFade
}

private fun makeGlowBrush(core: Color, mid: Color, outer: Color): Brush = Brush.radialGradient(
    0.0f to core,
    0.26f to mid,
    0.58f to outer,
    1.0f to outer.copy(alpha = 0f),
    center = Offset.Zero,
    radius = 1f,
)

private fun DrawScope.drawGlowOrb(
    brush: Brush,
    center: Offset,
    radius: Float,
    alpha: Float,
    blendMode: BlendMode,
) {
    val safeAlpha = alpha.coerceIn(0f, 1f)
    if (safeAlpha <= 0.005f || radius <= 0.1f) return
    withTransform({
        translate(center.x, center.y)
        scale(radius, radius, Offset.Zero)
    }) {
        drawCircle(brush = brush, radius = 1f, center = Offset.Zero, alpha = safeAlpha, blendMode = blendMode)
    }
}

private fun DrawScope.drawFourPointStar(
    path: Path,
    center: Offset,
    radius: Float,
    color: Color,
    alpha: Float,
) {
    val safe = alpha.coerceIn(0f, 1f)
    if (safe <= 0.01f) return
    val inner = radius * 0.24f
    path.reset()
    path.moveTo(center.x, center.y - radius)
    path.quadraticTo(center.x + inner * 0.45f, center.y - inner * 0.45f, center.x + radius, center.y)
    path.quadraticTo(center.x + inner * 0.45f, center.y + inner * 0.45f, center.x, center.y + radius)
    path.quadraticTo(center.x - inner * 0.45f, center.y + inner * 0.45f, center.x - radius, center.y)
    path.quadraticTo(center.x - inner * 0.45f, center.y - inner * 0.45f, center.x, center.y - radius)
    path.close()
    drawPath(path, color = color, alpha = safe)
}

private fun DrawScope.drawSnowflakeCrystal(
    center: Offset,
    radius: Float,
    angleDeg: Float,
    color: Color,
    alpha: Float,
    strokeWidth: Float,
) {
    val safe = alpha.coerceIn(0f, 1f)
    rotate(angleDeg, center) {
        repeat(6) { k ->
            val rad = k * (PI.toFloat() / 3f)
            val dx = cos(rad)
            val dy = sin(rad)
            val tip = Offset(center.x + dx * radius, center.y + dy * radius)
            drawLine(color, center, tip, strokeWidth = strokeWidth, cap = StrokeCap.Round, alpha = safe)
            val branchStart = Offset(center.x + dx * radius * 0.58f, center.y + dy * radius * 0.58f)
            val bLen = radius * 0.34f
            val a1 = rad + 0.65f
            val a2 = rad - 0.65f
            drawLine(
                color,
                branchStart,
                Offset(branchStart.x + cos(a1) * bLen, branchStart.y + sin(a1) * bLen),
                strokeWidth = strokeWidth * 0.72f,
                cap = StrokeCap.Round,
                alpha = safe * 0.85f,
            )
            drawLine(
                color,
                branchStart,
                Offset(branchStart.x + cos(a2) * bLen, branchStart.y + sin(a2) * bLen),
                strokeWidth = strokeWidth * 0.72f,
                cap = StrokeCap.Round,
                alpha = safe * 0.85f,
            )
        }
    }
}

private fun DrawScope.drawSakuraPetal(
    path: Path,
    center: Offset,
    radius: Float,
    angleDeg: Float,
    baseColor: Color,
    tipColor: Color,
    alpha: Float,
    flipScale: Float,
) {
    val safe = alpha.coerceIn(0f, 1f)
    if (safe <= 0.01f) return
    val w = radius * 1.25f * flipScale.coerceAtLeast(0.26f)
    val h = radius * 2.0f
    path.reset()
    path.moveTo(center.x, center.y + h * 0.52f)
    path.cubicTo(
        center.x - w * 1.35f, center.y + h * 0.14f,
        center.x - w * 1.12f, center.y - h * 0.72f,
        center.x - w * 0.22f, center.y - h * 0.50f,
    )
    path.lineTo(center.x, center.y - h * 0.24f)
    path.lineTo(center.x + w * 0.22f, center.y - h * 0.50f)
    path.cubicTo(
        center.x + w * 1.12f, center.y - h * 0.72f,
        center.x + w * 1.35f, center.y + h * 0.14f,
        center.x, center.y + h * 0.52f,
    )
    path.close()
    rotate(angleDeg, center) {
        drawPath(path, color = baseColor, alpha = safe)
        drawCircle(
            color = tipColor,
            radius = radius * 0.65f,
            center = Offset(center.x, center.y + h * 0.16f),
            alpha = safe * 0.38f,
        )
    }
}

private fun DrawScope.drawGradientStreak(
    color: Color,
    start: Offset,
    end: Offset,
    strokeWidth: Float,
    alpha: Float,
    blendMode: BlendMode = BlendMode.SrcOver,
) {
    val safe = alpha.coerceIn(0f, 1f)
    if (safe <= 0.005f) return
    drawLine(
        brush = Brush.linearGradient(
            0.0f to color.copy(alpha = 0f),
            0.65f to color.copy(alpha = safe * 0.45f),
            1.0f to color.copy(alpha = safe),
            start = start,
            end = end,
        ),
        start = start,
        end = end,
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round,
        blendMode = blendMode,
    )
}

private val BokehColors = listOf(
    Color(0xFFA799E6),
    Color(0xFF7BC4CC),
    Color(0xFFD9A6BA),
    Color(0xFFDCC498),
)

@Composable
private fun Particles(
    effect: Int,
    level: Int,
    clock: State<Float>,
    preview: Boolean = false,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val seed = remember { Random(2027).let { r -> FloatArray(512) { r.nextFloat() } } }
    val reusablePath = remember { Path() }
    val colors = MaterialTheme.colorScheme
    val ink = colors.onBackground
    val accent = colors.primary
    val isDark = ink.luminance() > 0.5f
    val lightBlend = if (isDark) BlendMode.Plus else BlendMode.SrcOver

    // Cached radial gradient brushes (zero allocation per frame)
    val snowGlowBrush = remember(ink) {
        makeGlowBrush(ink.copy(alpha = 0.58f), ink.copy(alpha = 0.22f), ink.copy(alpha = 0.05f))
    }
    val fireflyGlowBrush = remember {
        makeGlowBrush(Color(0xFFFFF6C7), Color(0xFFE8C87A).copy(alpha = 0.42f), Color(0xFF9AC99B).copy(alpha = 0.10f))
    }
    val emberGlowBrush = remember {
        makeGlowBrush(Color(0xFFFFEAB8), Color(0xFFE6834D).copy(alpha = 0.45f), Color(0xFFB54231).copy(alpha = 0.12f))
    }
    val dustGlowBrush = remember(isDark, ink) {
        val core = if (isDark) Color(0xFFFFF7E6) else ink
        makeGlowBrush(core.copy(alpha = 0.56f), core.copy(alpha = 0.20f), core.copy(alpha = 0.04f))
    }
    val meteorGlowBrush = remember(accent, isDark) {
        val tint = if (isDark) Color(0xFFBBD7F2) else accent
        makeGlowBrush(Color.White, tint.copy(alpha = 0.48f), tint.copy(alpha = 0.08f))
    }
    val auroraBrushes = remember(accent) {
        listOf(
            makeGlowBrush(Color(0xFF39C8B6).copy(alpha = 0.34f), Color(0xFF1F8F8B).copy(alpha = 0.16f), Color(0xFF0A303D).copy(alpha = 0.03f)),
            makeGlowBrush(accent.copy(alpha = 0.32f), Color(0xFF6A5AC9).copy(alpha = 0.15f), Color(0xFF231848).copy(alpha = 0.03f)),
            makeGlowBrush(Color(0xFF5D7CC4).copy(alpha = 0.26f), Color(0xFF6D5AA8).copy(alpha = 0.12f), Color(0xFF1A183B).copy(alpha = 0.02f)),
        )
    }
    val mistBrushes = remember(accent, ink) {
        listOf(
            makeGlowBrush(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.15f), accent.copy(alpha = 0.03f)),
            makeGlowBrush(Color(0xFF6482A8).copy(alpha = 0.26f), Color(0xFF4B6487).copy(alpha = 0.12f), Color(0xFF253244).copy(alpha = 0.02f)),
            makeGlowBrush(ink.copy(alpha = 0.16f), ink.copy(alpha = 0.07f), ink.copy(alpha = 0.01f)),
        )
    }
    val nebulaBrushes = remember(accent) {
        listOf(
            makeGlowBrush(Color(0xFF6D4AFF).copy(alpha = 0.30f), Color(0xFF4B3099).copy(alpha = 0.14f), Color(0xFF191638).copy(alpha = 0.03f)),
            makeGlowBrush(Color(0xFF38BDF8).copy(alpha = 0.24f), Color(0xFF2C5A8A).copy(alpha = 0.11f), Color(0xFF0F172A).copy(alpha = 0.02f)),
            makeGlowBrush(accent.copy(alpha = 0.24f), Color(0xFF9F6BA0).copy(alpha = 0.10f), Color(0xFF1B1228).copy(alpha = 0.02f)),
        )
    }
    val bokehBrushes = remember(accent) {
        (listOf(accent) + BokehColors).map { c ->
            makeGlowBrush(c.copy(alpha = 0.18f), c.copy(alpha = 0.16f), c.copy(alpha = 0.05f))
        }
    }

    val auroraShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) compileShader(AURORA_AGSL) else null
    }
    val nebulaShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) compileShader(NEBULA_AGSL) else null
    }
    val auroraShaderBrush = remember(auroraShader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && auroraShader != null) {
            ShaderBrush(auroraShader)
        } else null
    }
    val nebulaShaderBrush = remember(nebulaShader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && nebulaShader != null) {
            ShaderBrush(nebulaShader)
        } else null
    }

    Canvas(modifier) {
        if (size.minDimension <= 0f) return@Canvas
        val t = clock.value
        val w = size.width
        val h = size.height
        val intensity = level.coerceIn(1, 3)
        val opacity = if (preview) {
            0.78f
        } else {
            when (intensity) {
                1 -> 0.12f
                2 -> 0.19f
                else -> 0.27f
            }
        }
        val unit = if (preview) 0.85.dp.toPx() else 1.dp.toPx()

        when (effect) {
            // 1. Neve: leve, esparsa e calma em 3 profundidades
            1 -> {
                val count = if (preview) 18 else 10 + 9 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val layer = when {
                        c > 0.82f -> 2
                        c > 0.46f -> 1
                        else -> 0
                    }
                    val speed = when (layer) {
                        2 -> 0.044f + c * 0.028f
                        1 -> 0.027f + c * 0.017f
                        else -> 0.015f + c * 0.010f
                    }
                    val yNorm = (b + t * speed) % 1f
                    val swayAmp = when (layer) { 2 -> 13f; 1 -> 9f; else -> 5f }
                    val x = (w * a + sin(t * (0.40f + layer * 0.16f) + phase) * unit * swayAmp + w) % w
                    val y = h * yNorm
                    val baseR = when (layer) {
                        2 -> (1.6f + c * 1.1f) * unit
                        1 -> (0.95f + c * 0.65f) * unit
                        else -> (0.55f + c * 0.35f) * unit
                    }
                    val alpha = opacity * verticalEdgeFade(yNorm) * when (layer) {
                        2 -> 0.86f; 1 -> 0.62f; else -> 0.36f
                    }
                    val center = Offset(x, y)
                    if (layer == 2 && i % 4 == 0) {
                        drawGlowOrb(snowGlowBrush, center, baseR * 1.8f, alpha * 0.28f, lightBlend)
                        drawSnowflakeCrystal(
                            center = center,
                            radius = baseR * 1.45f,
                            angleDeg = phase * 57.3f + t * 14f,
                            color = ink,
                            alpha = alpha * 0.9f,
                            strokeWidth = 0.72f * unit,
                        )
                    } else {
                        drawGlowOrb(snowGlowBrush, center, baseR * 1.75f, alpha, lightBlend)
                    }
                }
            }

            // 2. Sakura: poucas pétalas em tons rosados suaves com queda calma
            2 -> {
                val count = if (preview) 10 else 5 + 4 * intensity
                val pinkLight = Color(0xFFF2D5E1)
                val pinkMid = Color(0xFFE8B4CB)
                val pinkDeep = Color(0xFFD995B5)
                val gust = sin(t * 0.24f) * 0.022f
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val layerScale = 0.55f + 0.50f * c
                    val yNorm = (b + t * (0.026f + c * 0.032f)) % 1f
                    val xNorm = (a + yNorm * 0.16f + gust + sin(t * (0.50f + c * 0.28f) + phase) * 0.055f + 2f) % 1f
                    val r = (1.8f + c * 1.8f) * unit
                    val alpha = opacity * verticalEdgeFade(yNorm) * (0.45f + 0.50f * c)
                    val flip = 0.34f + 0.66f * abs(cos(t * (0.95f + c * 0.55f) + phase))
                    val baseCol = when (i % 3) {
                        0 -> pinkLight
                        1 -> pinkMid
                        else -> pinkDeep
                    }
                    val tipCol = if (i % 3 == 0) Color.White else pinkLight
                    drawSakuraPetal(
                        path = reusablePath,
                        center = Offset(w * xNorm, h * yNorm),
                        radius = r * layerScale.coerceAtMost(1.05f),
                        angleDeg = phase * 57.3f + t * (18f + c * 22f) + sin(t * 0.8f + phase) * 14f,
                        baseColor = baseCol,
                        tipColor = tipCol,
                        alpha = alpha,
                        flipScale = flip,
                    )
                }
            }

            // 3. Aurora boreal: cortinas AGSL FBM suaves e lentas (API 33+) + fallback aditivo + estrelas discretas
            3 -> {
                val starCount = if (preview) 10 else 16
                repeat(starCount) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1] * 0.62f
                    val c = seed[i * 4 + 2]
                    val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * (0.9f + c * 0.9f) + seed[i * 4 + 3] * 6.28f))
                    val sr = (0.45f + c * 0.75f) * unit
                    if (c > 0.84f) {
                        drawFourPointStar(reusablePath, Offset(sx, sy), sr * 2.2f, ink, opacity * 0.52f * twinkle)
                    } else {
                        drawCircle(ink, sr, Offset(sx, sy), opacity * 0.38f * twinkle)
                    }
                }
                val auroraAlpha = if (preview) {
                    0.78f
                } else if (isDark) {
                    when (intensity) { 1 -> 0.14f; 2 -> 0.21f; else -> 0.29f }
                } else {
                    when (intensity) { 1 -> 0.08f; 2 -> 0.12f; else -> 0.16f }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && auroraShader != null && auroraShaderBrush != null) {
                    auroraShader.setFloatUniform("uRes", w, h)
                    auroraShader.setFloatUniform("uTime", t)
                    auroraShader.setFloatUniform("uAlpha", auroraAlpha)
                    auroraShader.setFloatUniform("uSpeed", 0.52f + 0.10f * intensity)
                    auroraShader.setColorUniform("uCol1", Color(0xFF39C8B6).toArgb())
                    auroraShader.setColorUniform("uCol2", accent.toArgb())
                    auroraShader.setColorUniform("uCol3", Color(0xFF5D7CC4).toArgb())
                    drawRect(brush = auroraShaderBrush, size = size, blendMode = lightBlend)
                } else {
                    repeat(3) { idx ->
                        val phase = idx * 2.05f
                        val cx = w * (0.5f + 0.32f * sin(t * (0.15f + idx * 0.03f) + phase))
                        val cy = h * (0.24f + idx * 0.13f + 0.05f * cos(t * 0.13f + idx))
                        withTransform({
                            translate(cx, cy)
                            scale(w * (0.85f + idx * 0.12f), h * (0.25f + idx * 0.05f), Offset.Zero)
                        }) {
                            drawCircle(auroraBrushes[idx], radius = 1f, center = Offset.Zero, alpha = auroraAlpha * 0.85f, blendMode = lightBlend)
                        }
                    }
                }
            }

            // 4. Vagalumes: poucos pontos quentes com respiração calma e sem rastro
            4 -> {
                val count = if (preview) 9 else 5 + 5 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val x = w * a + sin(t * (0.28f + c * 0.22f) + phase) * unit * 18f
                    val y = h * b + cos(t * (0.22f + c * 0.18f) + phase * 1.3f) * unit * 12f
                    val rawWave = 0.5f + 0.5f * sin(phase + t * (0.75f + c * 0.65f))
                    val pulse = 0.10f + 0.90f * rawWave.pow(2.4f)
                    val alpha = opacity * pulse
                    val r = (0.75f + c * 0.85f) * unit
                    drawGlowOrb(fireflyGlowBrush, Offset(x, y), r * 4.8f, alpha * 0.85f, lightBlend)
                    drawCircle(Color(0xFFFFF8DE), r * 0.80f, Offset(x, y), (alpha * 0.9f).coerceIn(0f, 1f))
                }
            }

            // 5. Chuva: fios finos, esparsos e serenos com ondulações sutis
            5 -> {
                val count = if (preview) 18 else 14 + 10 * intensity
                val dropBase = if (isDark) Color(0xFFB5CCE6) else Color(0xFF567499)
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val depth = 0.34f + 0.66f * c
                    val speed = 0.36f + 0.42f * c
                    val yNorm = (b + t * speed) % 1f
                    val xHead = (a * w - yNorm * w * 0.08f + w) % w
                    val yHead = yNorm * h
                    val len = (12f + c * 22f) * unit
                    val tail = Offset(xHead + len * 0.10f, yHead - len)
                    val alpha = opacity * verticalEdgeFade(yNorm) * depth
                    drawGradientStreak(
                        color = dropBase,
                        start = tail,
                        end = Offset(xHead, yHead),
                        strokeWidth = (0.55f + c * 0.55f) * unit,
                        alpha = alpha,
                        blendMode = lightBlend,
                    )
                }
                if (!preview) {
                    repeat(4) { i ->
                        val f = (t * (0.75f + seed[i * 4 + 3] * 0.4f) + seed[i * 4 + 2] * 3f) % 1f
                        if (f < 0.46f) {
                            val p = f / 0.46f
                            val rx = w * seed[i * 4]
                            val ry = h * (0.92f + seed[i * 4 + 1] * 0.05f)
                            val rw = (4f + p * 15f) * unit
                            val rh = rw * 0.25f
                            drawOval(
                                color = dropBase.copy(alpha = opacity * (1f - p) * 0.36f),
                                topLeft = Offset(rx - rw * 0.5f, ry - rh * 0.5f),
                                size = Size(rw, rh),
                                style = Stroke(width = 0.7f * unit),
                            )
                        }
                    }
                }
            }

            // 6. Estrelas cadentes: céu tranquilo com meteoros raros e delicados
            6 -> {
                val starCount = if (preview) 14 else 22
                repeat(starCount) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val twinkle = 0.30f + 0.70f * (0.5f + 0.5f * sin(t * (0.85f + c * 1.1f) + phase))
                    val r = (0.40f + c * 0.70f) * unit
                    if (c > 0.84f) {
                        drawFourPointStar(reusablePath, Offset(sx, sy), r * 2.2f, ink, opacity * 0.58f * twinkle)
                    } else {
                        drawCircle(ink, r, Offset(sx, sy), opacity * 0.44f * twinkle)
                    }
                }
                val meteorCount = if (preview) 1 else if (intensity >= 3) 2 else 1
                val meteorTint = if (isDark) Color(0xFFC8DFF5) else accent
                repeat(meteorCount) { i ->
                    val p = if (preview) {
                        0.52f
                    } else {
                        val cycle = (t * (0.14f + i * 0.03f) + i * 0.47f + seed[i * 4 + 2]) % 1f
                        if (cycle > 0.24f) return@repeat
                        cycle / 0.24f
                    }
                    val startX = w * (if (preview) 0.86f else (0.35f + seed[i * 4] * 0.62f))
                    val startY = h * (if (preview) 0.18f else (0.06f + seed[i * 4 + 1] * 0.36f))
                    val travel = size.minDimension * (if (preview) 0.62f else 0.78f)
                    val head = Offset(startX - p * travel * 0.80f, startY + p * travel * 0.52f)
                    val tailLen = size.minDimension * (if (preview) 0.44f else 0.36f)
                    val tail = Offset(head.x + tailLen * 0.80f, head.y - tailLen * 0.52f)
                    val fade = if (preview) 1f else sin(p * PI.toFloat()).coerceIn(0f, 1f)
                    drawGradientStreak(meteorTint, tail, head, 2.8f * unit, opacity * fade * 0.24f, lightBlend)
                    drawGradientStreak(Color.White, tail, head, 1.2f * unit, opacity * fade * 0.85f, lightBlend)
                    drawGlowOrb(meteorGlowBrush, head, 6.2f * unit, opacity * fade * 0.85f, lightBlend)
                }
            }

            // 7. Brasas: calor sutil na base e poucas faíscas calmas subindo
            7 -> {
                val baseGlowAlpha = if (preview) 0.26f else if (isDark) (0.04f + 0.025f * intensity) else 0.03f
                drawRect(
                    brush = Brush.verticalGradient(
                        0.72f to Color.Transparent,
                        1.0f to Color(0xFFD96438).copy(alpha = baseGlowAlpha),
                    ),
                    size = size,
                    blendMode = lightBlend,
                )
                val count = if (preview) 12 else 8 + 6 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val speed = 0.045f + c * 0.065f
                    val life = (b + t * speed) % 1f
                    val x = w * a + sin(t * (0.85f + c * 0.7f) + phase) * unit * (7f + 9f * life)
                    val y = h * (1f - life)
                    val r = (0.70f + c * 1.1f) * unit * (1f - life * 0.3f)
                    val alpha = opacity * sin(life * PI.toFloat()).coerceIn(0f, 1f) * (0.60f + 0.40f * c)
                    drawGlowOrb(emberGlowBrush, Offset(x, y), r * 4.4f, alpha * 0.85f, lightBlend)
                    drawCircle(Color(0xFFFFF0C7), r * 0.72f, Offset(x, y), (alpha * 0.85f).coerceIn(0f, 1f))
                }
            }

            // 8. Névoa (minimalista): halos suaves respirando devagar na cor do tema
            8 -> {
                val mistAlpha = if (preview) {
                    0.72f
                } else if (isDark) {
                    when (intensity) { 1 -> 0.11f; 2 -> 0.17f; else -> 0.24f }
                } else {
                    when (intensity) { 1 -> 0.06f; 2 -> 0.09f; else -> 0.13f }
                }
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to accent.copy(alpha = mistAlpha * 0.35f),
                        0.45f to Color.Transparent,
                        1.0f to accent.copy(alpha = mistAlpha * 0.28f),
                    ),
                    size = size,
                    blendMode = lightBlend,
                )
                repeat(3) { idx ->
                    val phase = idx * 2.1f
                    val cx = w * (0.5f + 0.26f * sin(t * (0.10f + idx * 0.025f) + phase))
                    val cy = h * (0.28f + idx * 0.24f + 0.08f * cos(t * (0.09f + idx * 0.02f) + phase))
                    val breathe = 0.78f + 0.22f * sin(t * (0.22f + idx * 0.06f) + phase)
                    val rad = size.maxDimension * (0.48f + idx * 0.10f)
                    drawGlowOrb(mistBrushes[idx], Offset(cx, cy), rad, mistAlpha * breathe, lightBlend)
                }
            }

            // 9. Nebulosa: shader AGSL FBM suave e dessaturado (API 33+) + fallback + estrelas discretas
            9 -> {
                val nebAlpha = if (preview) {
                    0.76f
                } else if (isDark) {
                    when (intensity) { 1 -> 0.12f; 2 -> 0.19f; else -> 0.27f }
                } else {
                    when (intensity) { 1 -> 0.07f; 2 -> 0.11f; else -> 0.15f }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && nebulaShader != null && nebulaShaderBrush != null) {
                    nebulaShader.setFloatUniform("uRes", w, h)
                    nebulaShader.setFloatUniform("uTime", t)
                    nebulaShader.setFloatUniform("uAlpha", nebAlpha)
                    nebulaShader.setColorUniform("uCol1", Color(0xFF6D4AFF).toArgb())
                    nebulaShader.setColorUniform("uCol2", Color(0xFF38BDF8).toArgb())
                    nebulaShader.setColorUniform("uCol3", accent.toArgb())
                    drawRect(brush = nebulaShaderBrush, size = size, blendMode = lightBlend)
                } else {
                    repeat(3) { idx ->
                        val angle = t * (0.07f + idx * 0.025f) + idx * 2.1f
                        val cx = w * (0.5f + 0.24f * cos(angle))
                        val cy = h * (0.48f + 0.22f * sin(angle * 0.85f))
                        val rad = size.maxDimension * (0.46f + idx * 0.12f)
                        drawGlowOrb(nebulaBrushes[idx], Offset(cx, cy), rad, nebAlpha * 0.90f, lightBlend)
                    }
                }
                val stars = if (preview) 14 else 18 + 4 * intensity
                repeat(stars) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val twinkle = 0.30f + 0.70f * (0.5f + 0.5f * sin(t * (0.85f + c * 1.0f) + seed[i * 4 + 3] * 6.28f))
                    val sr = (0.40f + c * 0.75f) * unit
                    if (c > 0.86f) {
                        drawFourPointStar(reusablePath, Offset(sx, sy), sr * 2.2f, ink, opacity * 0.55f * twinkle)
                    } else {
                        drawCircle(ink, sr, Offset(sx, sy), opacity * 0.42f * twinkle)
                    }
                }
            }

            // 10. Poeira (minimalista): partículas finas flutuando muito devagar no espaço
            10 -> {
                val count = if (preview) 20 else 14 + 10 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val speed = 0.008f + c * 0.016f
                    val yNorm = (b - t * speed + 2f) % 1f
                    val x = (w * a + sin(t * (0.20f + c * 0.18f) + phase) * unit * (6f + c * 12f) + w) % w
                    val y = h * yNorm
                    val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * (0.55f + c * 0.75f) + phase))
                    val r = (0.45f + c * 0.90f) * unit
                    val alpha = opacity * verticalEdgeFade(yNorm) * twinkle * (0.45f + 0.55f * c)
                    drawGlowOrb(dustGlowBrush, Offset(x, y), r * 3.0f, alpha * 0.85f, lightBlend)
                    drawCircle(ink, r * 0.65f, Offset(x, y), (alpha * 0.55f).coerceIn(0f, 1f))
                }
            }

            // 11. Ondas (minimalista): linhas finas e sedosas deslizando horizontalmente
            11 -> {
                val waveCount = if (preview) 3 else 2 + intensity.coerceAtMost(2)
                val baseCenterY = if (preview) 0.54f else 0.70f
                val stepCount = 28
                repeat(waveCount) { k ->
                    val phase = k * 1.45f
                    val waveColor = if (k % 2 == 0) accent else ink
                    val lineAlpha = opacity * (if (k % 2 == 0) 0.78f else 0.42f)
                    val amp = h * (if (preview) (0.07f + k * 0.02f) else (0.026f + k * 0.008f))
                    val yMid = h * (baseCenterY + (k - (waveCount - 1) * 0.5f) * (if (preview) 0.11f else 0.048f))
                    val freq = 2.0f + k * 0.55f
                    val speed = 0.24f + k * 0.055f
                    reusablePath.reset()
                    for (s in 0..stepCount) {
                        val u = s.toFloat() / stepCount
                        val x = w * u
                        val y = yMid + sin(u * freq * PI.toFloat() + t * speed + phase) * amp
                        if (s == 0) reusablePath.moveTo(x, y) else reusablePath.lineTo(x, y)
                    }
                    val brush = Brush.horizontalGradient(
                        0.0f to Color.Transparent,
                        0.16f to waveColor.copy(alpha = lineAlpha),
                        0.84f to waveColor.copy(alpha = lineAlpha),
                        1.0f to Color.Transparent,
                    )
                    drawPath(
                        path = reusablePath,
                        brush = brush,
                        style = Stroke(width = (if (preview) 1.25f else 1.0f) * unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        blendMode = lightBlend,
                    )
                }
            }

            // 12. Bokeh (minimalista): poucos círculos bem suaves fora de foco, sem borda rígida
            12 -> {
                val count = if (preview) 5 else 4 + 2 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val x = w * a + sin(t * (0.12f + c * 0.09f) + phase) * unit * 18f
                    val y = h * ((b - t * (0.009f + c * 0.011f) + 2f) % 1f)
                    val rad = (18f + c * 28f) * unit * (if (preview) 0.72f else 1f)
                    val breathe = 0.72f + 0.28f * sin(t * (0.38f + c * 0.28f) + phase)
                    val alpha = opacity * verticalEdgeFade(y / h) * breathe * (if (preview) 0.85f else 0.72f)
                    val brush = bokehBrushes[i % bokehBrushes.size]
                    drawGlowOrb(brush, Offset(x, y), rad, alpha, lightBlend)
                }
            }
        }
    }
}
