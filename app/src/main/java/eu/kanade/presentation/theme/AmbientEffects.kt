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
        1 -> Color(0xFF0A1424) // Snow
        2 -> Color(0xFF1A0D18) // Sakura
        3 -> Color(0xFF06151C) // Aurora
        4 -> Color(0xFF0B140C) // Fireflies
        5 -> Color(0xFF09121E) // Rain
        6 -> Color(0xFF080A1A) // Meteors
        7 -> Color(0xFF120805) // Embers
        8 -> Color(0xFF090918) // Fireworks
        9 -> Color(0xFF100720) // Nebula
        10 -> Color(0xFF190E08) // Autumn
        11 -> Color(0xFF080F19) // Storm
        12 -> Color(0xFF100C1A) // Bokeh
        else -> baseBackground
    }
    val bottom = when (effect) {
        7 -> Color(0xFF220E06)
        3 -> Color(0xFF04090E)
        9 -> Color(0xFF06040E)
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
    float t = uTime * 0.14;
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

private fun DrawScope.drawAutumnLeaf(
    path: Path,
    center: Offset,
    radius: Float,
    angleDeg: Float,
    color: Color,
    veinColor: Color,
    alpha: Float,
    flipScale: Float,
) {
    val safe = alpha.coerceIn(0f, 1f)
    if (safe <= 0.01f) return
    val w = radius * 1.15f * flipScale.coerceAtLeast(0.28f)
    val h = radius * 2.1f
    path.reset()
    path.moveTo(center.x, center.y - h * 0.56f)
    path.cubicTo(
        center.x + w * 1.1f, center.y - h * 0.2f,
        center.x + w * 1.0f, center.y + h * 0.35f,
        center.x, center.y + h * 0.52f,
    )
    path.cubicTo(
        center.x - w * 1.0f, center.y + h * 0.35f,
        center.x - w * 1.1f, center.y - h * 0.2f,
        center.x, center.y - h * 0.56f,
    )
    path.close()
    rotate(angleDeg, center) {
        drawPath(path, color = color, alpha = safe)
        drawLine(
            color = veinColor,
            start = Offset(center.x, center.y - h * 0.40f),
            end = Offset(center.x, center.y + h * 0.68f),
            strokeWidth = (radius * 0.12f).coerceAtLeast(0.7f),
            cap = StrokeCap.Round,
            alpha = safe * 0.55f,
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
            0.65f to color.copy(alpha = safe * 0.48f),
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

private val FireworkPalettes = listOf(
    Color(0xFFFFD166) to Color(0xFFFF5D73), // Dourado / Rosa coral
    Color(0xFF5EEAD4) to Color(0xFF60A5FA), // Turquesa / Azul celeste
    Color(0xFFFFA94D) to Color(0xFFFFE066), // Âmbar / Ouro
    Color(0xFFE0AAFF) to Color(0xFF7B61FF), // Lavanda / Violeta
)

private val AutumnColors = listOf(
    Color(0xFFE85D04),
    Color(0xFFF48C06),
    Color(0xFFDC2F02),
    Color(0xFFFFBA08),
)

private val BokehColors = listOf(
    Color(0xFFB388FF),
    Color(0xFF64DFDF),
    Color(0xFFFF9EC4),
    Color(0xFFFFD166),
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
        makeGlowBrush(ink.copy(alpha = 0.72f), ink.copy(alpha = 0.30f), ink.copy(alpha = 0.08f))
    }
    val fireflyGlowBrush = remember {
        makeGlowBrush(Color(0xFFFFF8C4), Color(0xFFFFD166).copy(alpha = 0.55f), Color(0xFF8BE28B).copy(alpha = 0.16f))
    }
    val emberGlowBrush = remember {
        makeGlowBrush(Color(0xFFFFF3B0), Color(0xFFFF7B29).copy(alpha = 0.62f), Color(0xFFD62828).copy(alpha = 0.18f))
    }
    val meteorGlowBrush = remember(accent, isDark) {
        val tint = if (isDark) Color(0xFFA8D5FF) else accent
        makeGlowBrush(Color.White, tint.copy(alpha = 0.62f), tint.copy(alpha = 0.12f))
    }
    val auroraBrushes = remember(accent) {
        listOf(
            makeGlowBrush(Color(0xFF2AF5D0).copy(alpha = 0.48f), Color(0xFF1BB8B0).copy(alpha = 0.24f), Color(0xFF0A3A4A).copy(alpha = 0.06f)),
            makeGlowBrush(accent.copy(alpha = 0.46f), Color(0xFF7B61FF).copy(alpha = 0.22f), Color(0xFF2E1A5E).copy(alpha = 0.05f)),
            makeGlowBrush(Color(0xFF60A5FA).copy(alpha = 0.36f), Color(0xFF8B5CF6).copy(alpha = 0.16f), Color(0xFF1E1B4B).copy(alpha = 0.04f)),
        )
    }
    val nebulaBrushes = remember(accent) {
        listOf(
            makeGlowBrush(Color(0xFF9333EA).copy(alpha = 0.42f), Color(0xFF5B21B6).copy(alpha = 0.20f), Color(0xFF1E1B4B).copy(alpha = 0.04f)),
            makeGlowBrush(Color(0xFF06B6D4).copy(alpha = 0.34f), Color(0xFF2563EB).copy(alpha = 0.16f), Color(0xFF0F172A).copy(alpha = 0.04f)),
            makeGlowBrush(Color(0xFFEC4899).copy(alpha = 0.28f), accent.copy(alpha = 0.14f), Color(0xFF1E1032).copy(alpha = 0.03f)),
        )
    }
    val bokehBrushes = remember(accent) {
        (listOf(accent) + BokehColors).map { c ->
            makeGlowBrush(c.copy(alpha = 0.22f), c.copy(alpha = 0.34f), c.copy(alpha = 0.10f))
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
        val opacity = if (preview) 0.94f else (0.20f + 0.10f * intensity)
        val unit = if (preview) 0.85.dp.toPx() else 1.dp.toPx()

        when (effect) {
            // 1. Neve: 3 camadas de profundidade + cristais hexagonais + bokeh suave
            1 -> {
                val count = if (preview) 26 else 22 + 16 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val layer = when {
                        c > 0.78f -> 2 // near crystal / large soft flake
                        c > 0.42f -> 1 // mid
                        else -> 0 // far mist
                    }
                    val speed = when (layer) {
                        2 -> 0.068f + c * 0.042f
                        1 -> 0.038f + c * 0.025f
                        else -> 0.020f + c * 0.014f
                    }
                    val yNorm = (b + t * speed) % 1f
                    val swayAmp = when (layer) { 2 -> 18f; 1 -> 12f; else -> 6f }
                    val x = (w * a + sin(t * (0.55f + layer * 0.25f) + phase) * unit * swayAmp + w) % w
                    val y = h * yNorm
                    val baseR = when (layer) {
                        2 -> (2.4f + c * 1.4f) * unit
                        1 -> (1.3f + c * 0.85f) * unit
                        else -> (0.7f + c * 0.45f) * unit
                    }
                    val alpha = opacity * verticalEdgeFade(yNorm) * when (layer) {
                        2 -> 0.90f; 1 -> 0.65f; else -> 0.36f
                    }
                    val center = Offset(x, y)
                    if (layer == 2 && i % 3 == 0) {
                        drawGlowOrb(snowGlowBrush, center, baseR * 2.1f, alpha * 0.35f, lightBlend)
                        drawSnowflakeCrystal(
                            center = center,
                            radius = baseR * 1.55f,
                            angleDeg = phase * 57.3f + t * 22f,
                            color = ink,
                            alpha = alpha,
                            strokeWidth = 0.85f * unit,
                        )
                    } else if (layer == 2) {
                        drawGlowOrb(snowGlowBrush, center, baseR * 2.2f, alpha * 0.85f, lightBlend)
                    } else {
                        drawGlowOrb(snowGlowBrush, center, baseR * 1.6f, alpha, lightBlend)
                    }
                }
            }

            // 2. Sakura: pétalas sombreadas com recorte, rotação 3D e rajadas de vento
            2 -> {
                val count = if (preview) 16 else 12 + 9 * intensity
                val pinkLight = Color(0xFFFFD0E3)
                val pinkMid = Color(0xFFFF96C2)
                val pinkDeep = Color(0xFFEC5B98)
                val gust = sin(t * 0.35f) * 0.03f
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val layerScale = 0.55f + 0.65f * c
                    val yNorm = (b + t * (0.036f + c * 0.052f)) % 1f
                    val xNorm = (a + yNorm * 0.22f + gust + sin(t * (0.7f + c * 0.4f) + phase) * 0.065f + 2f) % 1f
                    val r = (2.1f + c * 2.4f) * unit
                    val alpha = opacity * verticalEdgeFade(yNorm) * (0.42f + 0.58f * c)
                    val flip = 0.30f + 0.70f * abs(cos(t * (1.25f + c * 0.9f) + phase))
                    val baseCol = when (i % 3) {
                        0 -> pinkLight
                        1 -> pinkMid
                        else -> pinkDeep
                    }
                    val tipCol = if (i % 3 == 0) Color.White else pinkLight
                    drawSakuraPetal(
                        path = reusablePath,
                        center = Offset(w * xNorm, h * yNorm),
                        radius = r * layerScale.coerceAtMost(1.1f),
                        angleDeg = phase * 57.3f + t * (28f + c * 34f) + sin(t * 1.1f + phase) * 18f,
                        baseColor = baseCol,
                        tipColor = tipCol,
                        alpha = alpha,
                        flipScale = flip,
                    )
                }
            }

            // 3. Aurora boreal: cortinas AGSL FBM reais (API 33+) + fallback de mesh aditivo + estrelas 4 pontas
            3 -> {
                val starCount = if (preview) 14 else 26
                repeat(starCount) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1] * 0.68f
                    val c = seed[i * 4 + 2]
                    val twinkle = 0.30f + 0.70f * (0.5f + 0.5f * sin(t * (1.4f + c * 1.4f) + seed[i * 4 + 3] * 6.28f))
                    val sr = (0.55f + c * 1.1f) * unit
                    if (c > 0.76f) {
                        drawFourPointStar(reusablePath, Offset(sx, sy), sr * 2.4f, ink, opacity * 0.58f * twinkle)
                    } else {
                        drawCircle(ink, sr, Offset(sx, sy), opacity * 0.46f * twinkle)
                    }
                }
                val auroraAlpha = if (preview) 0.95f else if (isDark) (0.26f + 0.10f * intensity) else (0.14f + 0.05f * intensity)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && auroraShader != null && auroraShaderBrush != null) {
                    auroraShader.setFloatUniform("uRes", w, h)
                    auroraShader.setFloatUniform("uTime", t)
                    auroraShader.setFloatUniform("uAlpha", auroraAlpha)
                    auroraShader.setFloatUniform("uSpeed", 0.9f + 0.18f * intensity)
                    auroraShader.setColorUniform("uCol1", Color(0xFF2AF5D0).toArgb())
                    auroraShader.setColorUniform("uCol2", accent.toArgb())
                    auroraShader.setColorUniform("uCol3", Color(0xFF5B8DEF).toArgb())
                    drawRect(brush = auroraShaderBrush, size = size, blendMode = lightBlend)
                } else {
                    repeat(3) { idx ->
                        val phase = idx * 2.05f
                        val cx = w * (0.5f + 0.34f * sin(t * (0.24f + idx * 0.05f) + phase))
                        val cy = h * (0.24f + idx * 0.13f + 0.06f * cos(t * 0.2f + idx))
                        withTransform({
                            translate(cx, cy)
                            scale(w * (0.85f + idx * 0.12f), h * (0.26f + idx * 0.05f), Offset.Zero)
                        }) {
                            drawCircle(auroraBrushes[idx], radius = 1f, center = Offset.Zero, alpha = auroraAlpha * 0.72f, blendMode = lightBlend)
                        }
                    }
                }
            }

            // 4. Vagalumes: halo radial aditivo suave + pulso orgânico + pequeno rastro curvo
            4 -> {
                val count = if (preview) 14 else 12 + 10 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val fx = 0.42f + c * 0.36f
                    val fy = 0.34f + c * 0.28f
                    val x = w * a + sin(t * fx + phase) * unit * 22f
                    val y = h * b + cos(t * fy + phase * 1.3f) * unit * 16f
                    val prevX = w * a + sin((t - 0.18f) * fx + phase) * unit * 22f
                    val prevY = h * b + cos((t - 0.18f) * fy + phase * 1.3f) * unit * 16f
                    val rawWave = 0.5f + 0.5f * sin(phase + t * (1.2f + c * 1.0f))
                    val pulse = 0.12f + 0.88f * rawWave.pow(2.4f)
                    val alpha = opacity * pulse
                    val r = (1.1f + c * 1.4f) * unit
                    drawGradientStreak(
                        color = Color(0xFFFFE58F),
                        start = Offset(prevX, prevY),
                        end = Offset(x, y),
                        strokeWidth = r * 0.65f,
                        alpha = alpha * 0.38f,
                        blendMode = lightBlend,
                    )
                    drawGlowOrb(fireflyGlowBrush, Offset(x, y), r * 7.2f, alpha * 0.92f, lightBlend)
                    drawCircle(Color(0xFFFFFBE0), r * 0.95f, Offset(x, y), alpha.coerceIn(0f, 1f))
                }
            }

            // 5. Chuva: 3 planos com paralaxe, rastro gradiente suave e ondulações na base
            5 -> {
                val count = if (preview) 28 else 26 + 20 * intensity
                val dropBase = if (isDark) Color(0xFFBEDCFF) else Color(0xFF476FA3)
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val depth = 0.32f + 0.68f * c
                    val speed = 0.45f + 0.68f * c
                    val yNorm = (b + t * speed) % 1f
                    val xHead = (a * w - yNorm * w * 0.12f + w) % w
                    val yHead = yNorm * h
                    val len = (14f + c * 28f) * unit
                    val dx = len * 0.16f
                    val tail = Offset(xHead + dx, yHead - len)
                    val head = Offset(xHead, yHead)
                    val alpha = opacity * verticalEdgeFade(yNorm) * depth
                    drawGradientStreak(
                        color = dropBase,
                        start = tail,
                        end = head,
                        strokeWidth = (0.75f + c * 1.15f) * unit,
                        alpha = alpha,
                        blendMode = lightBlend,
                    )
                }
                if (!preview) {
                    repeat(8) { i ->
                        val f = (t * (1.2f + seed[i * 4 + 3] * 0.6f) + seed[i * 4 + 2] * 3f) % 1f
                        if (f < 0.48f) {
                            val p = f / 0.48f
                            val rx = w * seed[i * 4]
                            val ry = h * (0.91f + seed[i * 4 + 1] * 0.07f)
                            val rw = (5f + p * 18f) * unit
                            val rh = rw * 0.28f
                            drawOval(
                                color = dropBase.copy(alpha = opacity * (1f - p) * 0.46f),
                                topLeft = Offset(rx - rw * 0.5f, ry - rh * 0.5f),
                                size = Size(rw, rh),
                                style = Stroke(width = 0.85f * unit),
                            )
                        }
                    }
                }
            }

            // 6. Estrelas cadentes: céu cintilante 4 pontas + poeira cósmica + rastro aditivo luminoso
            6 -> {
                val starCount = if (preview) 20 else 36
                repeat(starCount) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val twinkle = 0.28f + 0.72f * (0.5f + 0.5f * sin(t * (1.3f + c * 1.8f) + phase))
                    val r = (0.45f + c * 0.95f) * unit
                    if (c > 0.78f) {
                        drawFourPointStar(reusablePath, Offset(sx, sy), r * 2.5f, ink, opacity * 0.68f * twinkle)
                    } else {
                        drawCircle(ink, r, Offset(sx, sy), opacity * 0.52f * twinkle)
                    }
                }
                val meteorCount = if (preview) 2 else (intensity + 1).coerceAtMost(4)
                val meteorTint = if (isDark) Color(0xFFCDE6FF) else accent
                repeat(meteorCount) { i ->
                    val p = if (preview) {
                        if (i == 0) 0.46f else 0.72f
                    } else {
                        val cycle = (t * (0.24f + i * 0.045f) + i * 0.31f + seed[i * 4 + 2]) % 1f
                        if (cycle > 0.34f) return@repeat
                        cycle / 0.34f
                    }
                    val startX = w * (if (preview) (0.90f - i * 0.26f) else (0.30f + seed[i * 4] * 0.72f))
                    val startY = h * (if (preview) (0.14f + i * 0.34f) else (0.04f + seed[i * 4 + 1] * 0.40f))
                    val travel = size.minDimension * (if (preview) 0.66f else 0.85f)
                    val head = Offset(startX - p * travel * 0.80f, startY + p * travel * 0.52f)
                    val tailLen = size.minDimension * (if (preview) 0.48f else 0.42f)
                    val tail = Offset(head.x + tailLen * 0.80f, head.y - tailLen * 0.52f)
                    val fade = if (preview) 1f else sin(p * PI.toFloat()).coerceIn(0f, 1f)
                    drawGradientStreak(meteorTint, tail, head, 4.2f * unit, opacity * fade * 0.32f, lightBlend)
                    drawGradientStreak(Color.White, tail, head, 1.8f * unit, opacity * fade * 0.96f, lightBlend)
                    drawGlowOrb(meteorGlowBrush, head, 9.5f * unit, opacity * fade, lightBlend)
                    // Micro sparks along the tail
                    repeat(3) { s ->
                        val frac = 0.16f + s * 0.18f
                        val sp = Offset(
                            head.x + (tail.x - head.x) * frac + sin(t * 14f + s * 2.1f + i) * 2.2f * unit,
                            head.y + (tail.y - head.y) * frac + cos(t * 12f + s * 1.7f + i) * 2.2f * unit,
                        )
                        drawCircle(meteorTint, 0.9f * unit, sp, (opacity * fade * (1f - frac)).coerceIn(0f, 1f), blendMode = lightBlend)
                    }
                }
            }

            // 7. Brasas: brilho de calor na base + faíscas aditivas com rastro quente
            7 -> {
                val baseGlowAlpha = if (preview) 0.40f else if (isDark) (0.14f + 0.05f * intensity) else 0.06f
                drawRect(
                    brush = Brush.verticalGradient(
                        0.68f to Color.Transparent,
                        1.0f to Color(0xFFFF4D1C).copy(alpha = baseGlowAlpha),
                    ),
                    size = size,
                    blendMode = lightBlend,
                )
                val count = if (preview) 22 else 18 + 14 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val speed = 0.075f + c * 0.11f
                    val life = (b + t * speed) % 1f
                    val prevLife = ((life - 0.032f) + 1f) % 1f
                    val swayFreq = 1.3f + c * 1.1f
                    val x = w * a + sin(t * swayFreq + phase) * unit * (10f + 12f * life)
                    val y = h * (1f - life)
                    val prevX = w * a + sin((t - 0.12f) * swayFreq + phase) * unit * (10f + 12f * prevLife)
                    val prevY = h * (1f - (life - 0.025f).coerceAtLeast(0f))
                    val r = (0.85f + c * 1.65f) * unit * (1f - life * 0.35f)
                    val alpha = opacity * sin(life * PI.toFloat()).coerceIn(0f, 1f) * (0.65f + 0.35f * c)
                    val sparkTint = if (life < 0.35f) Color(0xFFFFE599) else if (i % 3 == 0) Color(0xFFFF4D1C) else Color(0xFFFF8C42)
                    drawGradientStreak(sparkTint, Offset(prevX, prevY), Offset(x, y), r * 0.85f, alpha * 0.50f, lightBlend)
                    drawGlowOrb(emberGlowBrush, Offset(x, y), r * 6.2f, alpha * 0.92f, lightBlend)
                    drawCircle(Color(0xFFFFF5CC), r * 0.85f, Offset(x, y), alpha.coerceIn(0f, 1f))
                }
            }

            // 8. Fogos: subida luminosa + onda de choque + explosão parabólica + brilho aditivo + glitter
            8 -> {
                val burstCount = if (preview) 2 else (intensity + 1).coerceAtMost(4)
                repeat(burstCount) { i ->
                    val paletteIdx = (i + if (preview) 0 else (t * 0.25f).toInt()) % FireworkPalettes.size
                    val (primarySpark, secondarySpark) = FireworkPalettes[paletteIdx]
                    val originX = w * (if (preview) (if (i == 0) 0.36f else 0.72f) else (0.18f + seed[i * 4 + 1] * 0.64f))
                    val originY = h * (if (preview) (if (i == 0) 0.34f else 0.62f) else (0.15f + seed[i * 4 + 2] * 0.38f))
                    val progress = if (preview) {
                        if (i == 0) 0.42f else 0.24f
                    } else {
                        val cycle = (t * (0.34f + i * 0.055f) + seed[i * 4] * 1.4f) % 1f
                        if (cycle < 0.22f) {
                            val launch = cycle / 0.22f
                            val yCur = h * 0.96f + (originY - h * 0.96f) * (1f - (1f - launch).pow(2.2f))
                            val head = Offset(originX, yCur)
                            val tail = Offset(originX, (yCur + 32f * unit).coerceAtMost(h))
                            drawGradientStreak(primarySpark, tail, head, 2.2f * unit, opacity * 0.95f, lightBlend)
                            drawGlowOrb(emberGlowBrush, head, 7.5f * unit, opacity * 0.95f, lightBlend)
                            return@repeat
                        }
                        ((cycle - 0.22f) / 0.78f).coerceIn(0f, 1f)
                    }

                    val expand = 1f - (1f - progress).pow(2.5f)
                    val fade = (1f - progress).pow(1.3f)
                    val maxRadius = size.minDimension * (if (preview) (if (i == 0) 0.38f else 0.26f) else 0.30f)
                    val gravity = progress * progress * maxRadius * 0.42f
                    val center = Offset(originX, originY + gravity * 0.20f)

                    if (progress < 0.45f) {
                        val ringP = progress / 0.45f
                        drawCircle(
                            color = primarySpark.copy(alpha = (opacity * (1f - ringP) * 0.38f).coerceIn(0f, 1f)),
                            radius = maxRadius * 0.18f + maxRadius * 0.55f * ringP,
                            center = center,
                            style = Stroke(width = 1.2f * unit),
                            blendMode = lightBlend,
                        )
                        drawGlowOrb(emberGlowBrush, center, maxRadius * 0.48f, opacity * (1f - ringP) * 0.55f, lightBlend)
                    }

                    val rays = if (preview) 18 else 24
                    repeat(rays) { k ->
                        val angle = (k * (2f * PI.toFloat() / rays)) + seed[(k * 3 + i) % seed.size] * 0.22f
                        val lenScale = 0.68f + seed[(k * 5 + i + 7) % seed.size] * 0.45f
                        val rOuter = maxRadius * expand * lenScale
                        val rInner = (rOuter * 0.46f).coerceAtLeast(0f)
                        val drop = gravity * lenScale
                        val dx = cos(angle)
                        val dy = sin(angle)
                        val tailPt = Offset(originX + dx * rInner, originY + dy * rInner + drop * 0.48f)
                        val headPt = Offset(originX + dx * rOuter, originY + dy * rOuter + drop)
                        val sparkColor = if (k % 2 == 0) primarySpark else secondarySpark
                        drawGradientStreak(
                            color = sparkColor,
                            start = tailPt,
                            end = headPt,
                            strokeWidth = (1.8f + (k % 2) * 0.5f) * unit,
                            alpha = opacity * fade,
                            blendMode = lightBlend,
                        )
                        val twinkle = if (progress > 0.45f) (0.5f + 0.5f * sin(t * 28f + k * 2.7f)) else 1f
                        drawGlowOrb(meteorGlowBrush, headPt, 4.2f * unit, opacity * fade * twinkle, lightBlend)
                    }
                }
            }

            // 9. Nebulosa cósmica: shader AGSL FBM com domain warping (API 33+) + fallback de plasma aditivo + estrelas
            9 -> {
                val nebAlpha = if (preview) 0.96f else if (isDark) (0.28f + 0.08f * intensity) else (0.12f + 0.04f * intensity)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && nebulaShader != null && nebulaShaderBrush != null) {
                    nebulaShader.setFloatUniform("uRes", w, h)
                    nebulaShader.setFloatUniform("uTime", t)
                    nebulaShader.setFloatUniform("uAlpha", nebAlpha)
                    nebulaShader.setColorUniform("uCol1", Color(0xFF7C3AED).toArgb())
                    nebulaShader.setColorUniform("uCol2", Color(0xFF06B6D4).toArgb())
                    nebulaShader.setColorUniform("uCol3", accent.toArgb())
                    drawRect(brush = nebulaShaderBrush, size = size, blendMode = lightBlend)
                } else {
                    repeat(3) { idx ->
                        val angle = t * (0.12f + idx * 0.04f) + idx * 2.1f
                        val cx = w * (0.5f + 0.25f * cos(angle))
                        val cy = h * (0.48f + 0.24f * sin(angle * 0.9f))
                        val rad = size.maxDimension * (0.48f + idx * 0.12f)
                        drawGlowOrb(nebulaBrushes[idx], Offset(cx, cy), rad, nebAlpha * 0.85f, lightBlend)
                    }
                }
                val stars = if (preview) 20 else 28 + 8 * intensity
                repeat(stars) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val twinkle = 0.28f + 0.72f * (0.5f + 0.5f * sin(t * (1.2f + c * 1.5f) + seed[i * 4 + 3] * 6.28f))
                    val sr = (0.45f + c * 1.0f) * unit
                    if (c > 0.80f) {
                        drawFourPointStar(reusablePath, Offset(sx, sy), sr * 2.6f, ink, opacity * 0.70f * twinkle)
                    } else {
                        drawCircle(ink, sr, Offset(sx, sy), opacity * 0.55f * twinkle)
                    }
                }
            }

            // 10. Folhas de outono: tons quentes com nervura central e balanço de vento
            10 -> {
                val count = if (preview) 15 else 12 + 8 * intensity
                val gust = sin(t * 0.30f) * 0.04f
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val yNorm = (b + t * (0.042f + c * 0.048f)) % 1f
                    val xNorm = (a + yNorm * 0.16f + gust + sin(t * (0.8f + c * 0.5f) + phase) * 0.07f + 2f) % 1f
                    val r = (2.4f + c * 2.4f) * unit
                    val alpha = opacity * verticalEdgeFade(yNorm) * (0.48f + 0.52f * c)
                    val flip = 0.32f + 0.68f * abs(cos(t * (1.15f + c * 0.75f) + phase))
                    val leafCol = AutumnColors[i % AutumnColors.size]
                    drawAutumnLeaf(
                        path = reusablePath,
                        center = Offset(w * xNorm, h * yNorm),
                        radius = r,
                        angleDeg = phase * 57.3f + t * (26f + c * 36f),
                        color = leafCol,
                        veinColor = Color(0xFFFFE5B4),
                        alpha = alpha,
                        flipScale = flip,
                    )
                }
            }

            // 11. Tempestade: chuva intensa com vento + clarão sutil e raio ramificado ocasional
            11 -> {
                val dropCount = if (preview) 30 else 30 + 22 * intensity
                val rainCol = if (isDark) Color(0xFFB7D5F6) else Color(0xFF3E6391)
                repeat(dropCount) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val speed = 0.68f + 0.72f * c
                    val yNorm = (b + t * speed) % 1f
                    val xHead = (a * w - yNorm * w * 0.20f + w) % w
                    val yHead = yNorm * h
                    val len = (18f + c * 30f) * unit
                    val tail = Offset(xHead + len * 0.24f, yHead - len)
                    drawGradientStreak(
                        color = rainCol,
                        start = tail,
                        end = Offset(xHead, yHead),
                        strokeWidth = (0.85f + c * 1.15f) * unit,
                        alpha = opacity * verticalEdgeFade(yNorm) * (0.45f + 0.55f * c),
                        blendMode = lightBlend,
                    )
                }
                val flashStrength = if (preview) {
                    0.85f
                } else {
                    val slot = (t * 0.22f) % 1f
                    if (slot < 0.08f) {
                        val f = slot / 0.08f
                        (sin(f * PI.toFloat()).pow(2)) * if (f < 0.45f) 1f else 0.55f
                    } else 0f
                }
                if (flashStrength > 0.01f) {
                    val skyAlpha = if (preview) 0.16f else (0.10f * flashStrength)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color(0xFFD6E9FF).copy(alpha = skyAlpha),
                            0.6f to Color.Transparent,
                        ),
                        size = size,
                        blendMode = lightBlend,
                    )
                    val boltIdx = if (preview) 0 else (t * 0.22f).toInt()
                    val bx = w * (if (preview) 0.52f else (0.20f + seed[boltIdx % seed.size] * 0.60f))
                    reusablePath.reset()
                    var cx = bx
                    var cy = 0f
                    reusablePath.moveTo(cx, cy)
                    val segs = 6
                    val segH = h * (if (preview) 0.72f else 0.56f) / segs
                    repeat(segs) { s ->
                        val jitter = (seed[(boltIdx * 7 + s * 3) % seed.size] - 0.5f) * w * 0.16f
                        cx = (cx + jitter).coerceIn(w * 0.08f, w * 0.92f)
                        cy += segH
                        reusablePath.lineTo(cx, cy)
                        if (s == 2) {
                            val dir = if (seed[(boltIdx + 5) % seed.size] > 0.5f) 1f else -1f
                            reusablePath.lineTo(cx + dir * w * 0.08f, cy + segH * 0.95f)
                            reusablePath.moveTo(cx, cy)
                        }
                    }
                    val boltAlpha = (if (preview) 0.90f else opacity * flashStrength * 1.4f).coerceIn(0f, 1f)
                    drawPath(reusablePath, Color(0xFF9AC9FF), alpha = boltAlpha * 0.45f, style = Stroke(width = 4.6f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = lightBlend)
                    drawPath(reusablePath, Color.White, alpha = boltAlpha, style = Stroke(width = 1.6f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = lightBlend)
                }
            }

            // 12. Bokeh: esferas suaves fora de foco com anel luminoso e respiração lenta
            12 -> {
                val count = if (preview) 8 else 7 + 4 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val x = w * a + sin(t * (0.18f + c * 0.14f) + phase) * unit * 24f
                    val y = h * ((b - t * (0.015f + c * 0.018f) + 2f) % 1f)
                    val rad = (14f + c * 28f) * unit * (if (preview) 0.72f else 1f)
                    val breathe = 0.65f + 0.35f * sin(t * (0.6f + c * 0.5f) + phase)
                    val alpha = opacity * verticalEdgeFade(y / h) * breathe * (if (preview) 0.85f else 0.62f)
                    val colorIdx = i % bokehBrushes.size
                    val brush = bokehBrushes[colorIdx]
                    val ringCol = if (colorIdx == 0) accent else BokehColors[colorIdx - 1]
                    drawGlowOrb(brush, Offset(x, y), rad, alpha, lightBlend)
                    drawCircle(
                        color = ringCol.copy(alpha = (alpha * 0.32f).coerceIn(0f, 1f)),
                        radius = rad * 0.72f,
                        center = Offset(x, y),
                        style = Stroke(width = 1.1f * unit),
                        blendMode = lightBlend,
                    )
                }
            }
        }
    }
}
