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

private const val AGSL_NOISE_LIB = """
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
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = p * float2(2.03, 1.99) + float2(1.7, 9.2);
        a *= 0.5;
    }
    return v;
}

half4 finishPremul(half3 acc, float uAlpha, float2 fragCoord, float uTime) {
    float grain = (hash21(fragCoord + fract(uTime) * 37.0) - 0.5) * 0.012;
    half alpha = half(uAlpha);
    half3 scaled = max(acc * alpha + half3(half(grain) * alpha), half3(0.0));
    half a = clamp(max(scaled.r, max(scaled.g, scaled.b)), half(0.0), alpha);
    half3 rgb = clamp(scaled, half3(0.0), half3(a));
    return half4(rgb, a);
}
"""

private const val AURORA_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float uAlpha;
uniform float uSpeed;
layout(color) uniform half4 uCol1;
layout(color) uniform half4 uCol2;
layout(color) uniform half4 uCol3;
""" + AGSL_NOISE_LIB + """
half3 curtain(float2 uv, float t, float fi, half3 lowCol, half3 highCol) {
    float warp = fbm(float2(uv.x * 1.6 + t * (0.06 + fi * 0.015) + fi * 3.7, t * 0.04));
    float edgeY = 0.28 + fi * 0.14 + (warp - 0.5) * 0.30;
    float d = edgeY - uv.y;
    float fall = d >= 0.0 ? exp(-d * 3.8) : exp(d * 18.0);
    float band = smoothstep(0.18, 0.80, fbm(float2(uv.x * 1.35 - t * 0.045 + fi * 5.3, warp * 1.1 + fi * 2.1)));
    float rays = 0.38 + 0.62 * noise(float2(uv.x * 24.0 + t * 0.14 + fi * 4.0 + warp * 2.2, uv.y * 2.2 - t * 0.09));
    float edgeFade = smoothstep(0.0, 0.08, uv.y) * (1.0 - smoothstep(0.56, 0.98, uv.y));
    half hMix = half(clamp(d * 2.4, 0.0, 1.0));
    half3 col = mix(lowCol, highCol, hMix);
    return col * half(fall * band * rays * edgeFade);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0, 1.0));
    float t = uTime * uSpeed;
    half3 acc = curtain(uv, t, 0.0, uCol1.rgb, uCol3.rgb)
              + curtain(uv, t, 1.0, uCol2.rgb, uCol3.rgb) * half(0.85)
              + curtain(uv, t, 2.0, uCol1.rgb, uCol2.rgb) * half(0.70);
    return finishPremul(acc, uAlpha, fragCoord, uTime);
}
"""

private const val NEBULA_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float uAlpha;
layout(color) uniform half4 uCol1;
layout(color) uniform half4 uCol2;
layout(color) uniform half4 uCol3;
""" + AGSL_NOISE_LIB + """
half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0, 1.0));
    float t = uTime * 0.09;
    float2 p = (uv - 0.5) * float2(2.1, 2.8);
    float2 q = float2(
        fbm(p + float2(t * 0.45, 0.0)),
        fbm(p + float2(5.2, 1.3 - t * 0.35))
    );
    float2 r = float2(
        fbm(p + 1.9 * q + float2(1.7, 9.2) + float2(t * 0.22, -t * 0.16)),
        fbm(p + 1.7 * q + float2(8.3, 2.8) + float2(-t * 0.18, t * 0.20))
    );
    float n1 = fbm(p + 1.6 * r);
    float n2 = fbm(p * 1.35 - 1.3 * q + float2(-t * 0.24, t * 0.18));
    float m1 = smoothstep(0.30, 0.84, n1);
    float m2 = smoothstep(0.36, 0.86, n2);
    float ridge = pow(max(1.0 - abs(n1 * 2.0 - 1.0), 0.0001), 3.0) * smoothstep(0.25, 0.75, n2);
    float core = pow(max(m1 * m2 * 1.35, 0.0001), 1.5);
    float vignette = 1.0 - smoothstep(0.30, 1.15, length((uv - 0.5) * float2(1.15, 1.0)));
    half3 acc = (uCol1.rgb * half(m1) + uCol2.rgb * half(m2) + uCol3.rgb * half(core * 0.9 + ridge * 0.75)) * half(0.38 + 0.62 * vignette);
    return finishPremul(acc, uAlpha, fragCoord, uTime);
}
"""

private const val MESH_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float uAlpha;
layout(color) uniform half4 uCol1;
layout(color) uniform half4 uCol2;
layout(color) uniform half4 uCol3;
""" + AGSL_NOISE_LIB + """
half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0, 1.0));
    float t = uTime * 0.18;
    float2 warp = float2(
        fbm(uv * 2.2 + float2(t * 0.35, 0.0)) - 0.5,
        fbm(uv * 2.2 + float2(3.7, -t * 0.28)) - 0.5
    );
    float2 p = uv + warp * 0.24;
    float2 c1 = float2(0.25 + 0.22 * sin(t * 0.70), 0.22 + 0.16 * cos(t * 0.55));
    float2 c2 = float2(0.76 + 0.20 * cos(t * 0.62 + 1.4), 0.48 + 0.20 * sin(t * 0.48));
    float2 c3 = float2(0.38 + 0.26 * sin(t * 0.52 + 2.8), 0.80 + 0.14 * cos(t * 0.66));
    float d1 = exp(-dot(p - c1, p - c1) * 4.2);
    float d2 = exp(-dot(p - c2, p - c2) * 3.8);
    float d3 = exp(-dot(p - c3, p - c3) * 4.0);
    float silk = 0.65 + 0.35 * sin((p.x * 3.2 - p.y * 2.4 + warp.x * 3.0 + t * 0.6) * 2.2);
    half3 acc = (uCol1.rgb * half(d1) + uCol2.rgb * half(d2) + uCol3.rgb * half(d3)) * half(silk);
    return finishPremul(acc, uAlpha, fragCoord, uTime);
}
"""

private const val LIGHT_RAYS_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float uAlpha;
layout(color) uniform half4 uCol1;
layout(color) uniform half4 uCol2;
""" + AGSL_NOISE_LIB + """
half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0, 1.0));
    float t = uTime * 0.22;
    float2 origin = float2(-0.18, -0.14);
    float2 dir = uv - origin;
    float dist = length(dir);
    float angle = atan(dir.y, dir.x);
    float r1 = fbm(float2(angle * 4.2 + t * 0.16, dist * 1.1 - t * 0.08));
    float r2 = noise(float2(angle * 11.0 - t * 0.24, 1.7 + dist * 0.5));
    float beams = pow(max(r1 * 0.72 + r2 * 0.28, 0.0001), 2.2);
    float spread = smoothstep(0.0, 0.52, angle) * (1.0 - smoothstep(1.05, 1.55, angle));
    float atten = exp(-dist * 1.18) * smoothstep(0.0, 0.28, dist);
    float softHaze = exp(-dist * 2.1) * 0.32;
    float val = beams * spread * atten * 2.2 + softHaze;
    half3 col = mix(uCol1.rgb, uCol2.rgb, half(clamp(dist * 0.85, 0.0, 1.0)));
    return finishPremul(col * half(val), uAlpha, fragCoord, uTime);
}
"""

private const val WAVES_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float uAlpha;
uniform float uCenterY;
layout(color) uniform half4 uCol1;
layout(color) uniform half4 uCol2;
layout(color) uniform half4 uCol3;
""" + AGSL_NOISE_LIB + """
half3 silkSheet(float2 uv, float t, float fi, float baseY, half3 col) {
    float n = fbm(float2(uv.x * 1.8 + t * (0.14 + fi * 0.03) + fi * 2.7, fi * 1.9 + t * 0.06));
    float wave = baseY
        + sin(uv.x * (3.1 + fi * 0.65) + t * (0.42 + fi * 0.10) + fi * 1.7) * 0.055
        + cos(uv.x * (5.2 - fi * 0.45) - t * (0.28 + fi * 0.07) + fi * 0.9) * 0.025
        + (n - 0.5) * 0.08;
    float dy = uv.y - wave;
    float crest = exp(-abs(dy) * 34.0);
    float glow = exp(-abs(dy) * 9.5) * 0.42;
    float sheet = dy >= 0.0 ? exp(-dy * 4.6) * 0.34 : 0.0;
    float edgeX = smoothstep(0.0, 0.12, uv.x) * (1.0 - smoothstep(0.88, 1.0, uv.x));
    return col * half((crest * 0.95 + glow + sheet) * (0.45 + 0.55 * edgeX));
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0, 1.0));
    float t = uTime * 0.85;
    half3 acc = silkSheet(uv, t, 0.0, uCenterY - 0.10, uCol1.rgb)
              + silkSheet(uv, t, 1.0, uCenterY - 0.02, uCol2.rgb)
              + silkSheet(uv, t, 2.0, uCenterY + 0.06, uCol3.rgb)
              + silkSheet(uv, t, 3.0, uCenterY + 0.14, uCol1.rgb) * half(0.75);
    return finishPremul(acc, uAlpha, fragCoord, uTime);
}
"""

private const val EMBER_HAZE_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float uAlpha;
layout(color) uniform half4 uCol1;
layout(color) uniform half4 uCol2;
""" + AGSL_NOISE_LIB + """
half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0, 1.0));
    float t = uTime * 0.42;
    float rise = 1.0 - uv.y;
    float plume = fbm(float2(uv.x * 3.8 + sin(t * 0.7) * 0.35, uv.y * 2.4 + t * 0.9));
    float heat = exp(-rise * 2.8) * (0.48 + 0.82 * plume);
    half3 col = mix(uCol2.rgb, uCol1.rgb, half(clamp(heat * 0.95, 0.0, 1.0)));
    return finishPremul(col * half(heat), uAlpha, fragCoord, uTime);
}
"""

private const val MILKY_WAY_AGSL = """
uniform float2 uRes;
uniform float uTime;
uniform float uAlpha;
layout(color) uniform half4 uCol1;
layout(color) uniform half4 uCol2;
""" + AGSL_NOISE_LIB + """
half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0, 1.0));
    float t = uTime * 0.05;
    float2 c = uv - 0.5;
    float2 rot = float2(c.x * 0.80 - c.y * 0.60, c.x * 0.60 + c.y * 0.80);
    float band = exp(-rot.y * rot.y * 12.0);
    float n = fbm(rot * float2(3.2, 4.6) + float2(t, -t * 0.6));
    float dust = smoothstep(0.28, 0.78, n);
    float core = exp(-dot(rot * float2(1.4, 2.2), rot * float2(1.4, 2.2)) * 2.6);
    half3 acc = uCol1.rgb * half(band * dust * 0.85) + uCol2.rgb * half(core * dust * 0.70);
    return finishPremul(acc, uAlpha, fragCoord, uTime);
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

private fun makeBokehDiscBrush(color: Color): Brush = Brush.radialGradient(
    0.00f to color.copy(alpha = 0.24f),
    0.52f to color.copy(alpha = 0.20f),
    0.78f to color.copy(alpha = 0.58f),
    0.90f to color.copy(alpha = 0.28f),
    1.00f to color.copy(alpha = 0.00f),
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
    val inner = radius * 0.22f
    path.reset()
    path.moveTo(center.x, center.y - radius)
    path.quadraticTo(center.x + inner * 0.42f, center.y - inner * 0.42f, center.x + radius, center.y)
    path.quadraticTo(center.x + inner * 0.42f, center.y + inner * 0.42f, center.x, center.y + radius)
    path.quadraticTo(center.x - inner * 0.42f, center.y + inner * 0.42f, center.x - radius, center.y)
    path.quadraticTo(center.x - inner * 0.42f, center.y - inner * 0.42f, center.x, center.y - radius)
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
    val w = radius * 1.25f * flipScale.coerceAtLeast(0.28f)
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
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                0.0f to tipColor.copy(alpha = safe),
                0.55f to baseColor.copy(alpha = safe * 0.92f),
                1.0f to baseColor.copy(alpha = safe * 0.45f),
                startY = center.y - h * 0.56f,
                endY = center.y + h * 0.56f,
            ),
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

private val BokehColors = listOf(
    Color(0xFFC084FC),
    Color(0xFF67E8F9),
    Color(0xFFF9A8D4),
    Color(0xFFFDE68A),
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
        makeGlowBrush(ink.copy(alpha = 0.72f), ink.copy(alpha = 0.28f), ink.copy(alpha = 0.07f))
    }
    val fireflyGlowBrush = remember {
        makeGlowBrush(Color(0xFFFFF8CE), Color(0xFFFFCF6E).copy(alpha = 0.58f), Color(0xFF7AD97B).copy(alpha = 0.16f))
    }
    val emberGlowBrush = remember {
        makeGlowBrush(Color(0xFFFFF2C2), Color(0xFFFF7A2E).copy(alpha = 0.62f), Color(0xFFD62828).copy(alpha = 0.18f))
    }
    val dustGlowBrush = remember(isDark, ink) {
        val core = if (isDark) Color(0xFFFFF3D1) else ink
        makeGlowBrush(core.copy(alpha = 0.76f), core.copy(alpha = 0.30f), core.copy(alpha = 0.07f))
    }
    val meteorGlowBrush = remember(accent, isDark) {
        val tint = if (isDark) Color(0xFFAED8FF) else accent
        makeGlowBrush(Color.White, tint.copy(alpha = 0.64f), tint.copy(alpha = 0.12f))
    }
    val starBlueGlow = remember {
        makeGlowBrush(Color.White, Color(0xFF93C5FD).copy(alpha = 0.52f), Color(0xFF3B82F6).copy(alpha = 0.08f))
    }
    val starWarmGlow = remember {
        makeGlowBrush(Color.White, Color(0xFFFDE68A).copy(alpha = 0.48f), Color(0xFFF59E0B).copy(alpha = 0.08f))
    }
    val sakuraBloomBrush = remember {
        makeGlowBrush(Color(0xFFFFB7D5).copy(alpha = 0.28f), Color(0xFFE879A9).copy(alpha = 0.12f), Color(0xFF4A1936).copy(alpha = 0.02f))
    }
    val rainDropletBrush = remember(isDark) {
        val c = if (isDark) Color(0xFFD8ECFF) else Color(0xFF6082AD)
        makeGlowBrush(Color.White.copy(alpha = 0.85f), c.copy(alpha = 0.42f), c.copy(alpha = 0.08f))
    }
    val auroraBrushes = remember(accent) {
        listOf(
            makeGlowBrush(Color(0xFF2AF5D0).copy(alpha = 0.48f), Color(0xFF1BB8B0).copy(alpha = 0.22f), Color(0xFF0A3A4A).copy(alpha = 0.05f)),
            makeGlowBrush(accent.copy(alpha = 0.46f), Color(0xFF7B61FF).copy(alpha = 0.22f), Color(0xFF2E1A5E).copy(alpha = 0.04f)),
            makeGlowBrush(Color(0xFF60A5FA).copy(alpha = 0.36f), Color(0xFF8B5CF6).copy(alpha = 0.16f), Color(0xFF1E1B4B).copy(alpha = 0.03f)),
        )
    }
    val meshBrushes = remember(accent) {
        listOf(
            makeGlowBrush(accent.copy(alpha = 0.46f), accent.copy(alpha = 0.22f), Color(0xFF1A1033).copy(alpha = 0.04f)),
            makeGlowBrush(Color(0xFF38BDF8).copy(alpha = 0.36f), Color(0xFF4F46E5).copy(alpha = 0.16f), Color(0xFF0F172A).copy(alpha = 0.03f)),
            makeGlowBrush(Color(0xFFE879F9).copy(alpha = 0.28f), accent.copy(alpha = 0.12f), Color(0xFF1E1032).copy(alpha = 0.02f)),
        )
    }
    val nebulaBrushes = remember(accent) {
        listOf(
            makeGlowBrush(Color(0xFF9333EA).copy(alpha = 0.42f), Color(0xFF5B21B6).copy(alpha = 0.20f), Color(0xFF1E1B4B).copy(alpha = 0.04f)),
            makeGlowBrush(Color(0xFF06B6D4).copy(alpha = 0.36f), Color(0xFF2563EB).copy(alpha = 0.16f), Color(0xFF0F172A).copy(alpha = 0.04f)),
            makeGlowBrush(accent.copy(alpha = 0.32f), Color(0xFFEC4899).copy(alpha = 0.14f), Color(0xFF1E1032).copy(alpha = 0.03f)),
        )
    }
    val bokehBrushes = remember(accent) {
        (listOf(accent) + BokehColors).map(::makeBokehDiscBrush)
    }

    // Lazily compile only the AGSL shader needed for the active effect (API 33+)
    val shader = remember(effect) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            null
        } else {
            when (effect) {
                3 -> compileShader(AURORA_AGSL)
                6 -> compileShader(MILKY_WAY_AGSL)
                7 -> compileShader(EMBER_HAZE_AGSL)
                8 -> compileShader(MESH_AGSL)
                9 -> compileShader(NEBULA_AGSL)
                10 -> compileShader(LIGHT_RAYS_AGSL)
                11 -> compileShader(WAVES_AGSL)
                else -> null
            }
        }
    }
    val shaderBrush = remember(shader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
            ShaderBrush(shader)
        } else null
    }

    Canvas(modifier) {
        if (size.minDimension <= 0f) return@Canvas
        val t = clock.value
        val w = size.width
        val h = size.height
        val intensity = level.coerceIn(1, 3)
        val opacity = if (preview) {
            0.94f
        } else {
            when (intensity) {
                1 -> 0.22f
                2 -> 0.36f
                else -> 0.50f
            }
        }
        val shaderAlpha = if (preview) {
            0.95f
        } else if (isDark) {
            when (intensity) {
                1 -> 0.22f
                2 -> 0.36f
                else -> 0.50f
            }
        } else {
            when (intensity) {
                1 -> 0.11f
                2 -> 0.17f
                else -> 0.24f
            }
        }
        val unit = if (preview) 0.85.dp.toPx() else 1.dp.toPx()

        when (effect) {
            // 1. Neve: névoa fria sutil + 3 camadas de profundidade + flocos bokeh e cristais raros
            1 -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to (if (isDark) Color(0xFF93C5FD) else accent).copy(alpha = shaderAlpha * 0.22f),
                        0.38f to Color.Transparent,
                    ),
                    size = size,
                    blendMode = lightBlend,
                )
                val count = if (preview) 24 else 16 + 12 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val layer = when {
                        c > 0.80f -> 2
                        c > 0.44f -> 1
                        else -> 0
                    }
                    val speed = when (layer) {
                        2 -> 0.056f + c * 0.032f
                        1 -> 0.032f + c * 0.020f
                        else -> 0.017f + c * 0.012f
                    }
                    val yNorm = (b + t * speed) % 1f
                    val swayAmp = when (layer) { 2 -> 16f; 1 -> 10f; else -> 5f }
                    val x = (w * a + sin(t * (0.48f + layer * 0.2f) + phase) * unit * swayAmp + w) % w
                    val y = h * yNorm
                    val baseR = when (layer) {
                        2 -> (2.2f + c * 1.4f) * unit
                        1 -> (1.15f + c * 0.75f) * unit
                        else -> (0.6f + c * 0.4f) * unit
                    }
                    val alpha = opacity * verticalEdgeFade(yNorm) * when (layer) {
                        2 -> 0.90f; 1 -> 0.66f; else -> 0.36f
                    }
                    val center = Offset(x, y)
                    if (layer == 2 && i % 3 == 0) {
                        drawGlowOrb(snowGlowBrush, center, baseR * 2.2f, alpha * 0.36f, lightBlend)
                        drawSnowflakeCrystal(
                            center = center,
                            radius = baseR * 1.5f,
                            angleDeg = phase * 57.3f + t * 18f,
                            color = ink,
                            alpha = alpha,
                            strokeWidth = 0.82f * unit,
                        )
                    } else if (layer == 2) {
                        drawGlowOrb(bokehBrushes[0], center, baseR * 2.6f, alpha * 0.55f, lightBlend)
                        drawGlowOrb(snowGlowBrush, center, baseR * 1.9f, alpha * 0.82f, lightBlend)
                    } else {
                        drawGlowOrb(snowGlowBrush, center, baseR * 1.75f, alpha, lightBlend)
                    }
                }
            }

            // 2. Sakura: atmosfera rosada suave + pétalas com gradiente orgânico e pólen luminoso
            2 -> {
                drawGlowOrb(sakuraBloomBrush, Offset(w * 0.82f, h * 0.14f), size.maxDimension * 0.58f, shaderAlpha * 0.75f, lightBlend)
                val count = if (preview) 13 else 8 + 6 * intensity
                val pinkLight = Color(0xFFFFD8E9)
                val pinkMid = Color(0xFFFF9FC8)
                val pinkDeep = Color(0xFFEC6B9E)
                val gust = sin(t * 0.28f) * 0.028f
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val layerScale = 0.6f + 0.55f * c
                    val yNorm = (b + t * (0.030f + c * 0.038f)) % 1f
                    val xNorm = (a + yNorm * 0.18f + gust + sin(t * (0.58f + c * 0.34f) + phase) * 0.06f + 2f) % 1f
                    val r = (2.1f + c * 2.2f) * unit
                    val alpha = opacity * verticalEdgeFade(yNorm) * (0.48f + 0.52f * c)
                    val flip = 0.34f + 0.66f * abs(cos(t * (1.05f + c * 0.65f) + phase))
                    val baseCol = when (i % 3) {
                        0 -> pinkLight
                        1 -> pinkMid
                        else -> pinkDeep
                    }
                    val tipCol = if (i % 3 == 0) Color.White else pinkLight
                    drawSakuraPetal(
                        path = reusablePath,
                        center = Offset(w * xNorm, h * yNorm),
                        radius = r * layerScale.coerceAtMost(1.08f),
                        angleDeg = phase * 57.3f + t * (22f + c * 26f) + sin(t * 0.9f + phase) * 16f,
                        baseColor = baseCol,
                        tipColor = tipCol,
                        alpha = alpha,
                        flipScale = flip,
                    )
                }
                val motes = if (preview) 8 else 10 + 4 * intensity
                repeat(motes) { i ->
                    val idx = i + 40
                    val x = w * seed[idx * 4] + sin(t * 0.35f + seed[idx * 4 + 3] * 6.28f) * 10f * unit
                    val y = h * ((seed[idx * 4 + 1] + t * 0.015f) % 1f)
                    val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 1.1f + i))
                    drawGlowOrb(sakuraBloomBrush, Offset(x, y), 4.2f * unit, opacity * tw * 0.8f, lightBlend)
                }
            }

            // 3. Aurora: shader AGSL FBM 4 oitavas com gradiente cromático de altitude + estrelas
            3 -> {
                val starCount = if (preview) 12 else 22
                repeat(starCount) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1] * 0.62f
                    val c = seed[i * 4 + 2]
                    val twinkle = 0.30f + 0.70f * (0.5f + 0.5f * sin(t * (1.0f + c * 1.1f) + seed[i * 4 + 3] * 6.28f))
                    val sr = (0.45f + c * 0.85f) * unit
                    if (c > 0.80f) {
                        drawFourPointStar(reusablePath, Offset(sx, sy), sr * 2.4f, ink, opacity * 0.65f * twinkle)
                    } else {
                        drawCircle(ink, sr, Offset(sx, sy), opacity * 0.45f * twinkle)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && shaderBrush != null) {
                    shader.setFloatUniform("uRes", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uAlpha", shaderAlpha)
                    shader.setFloatUniform("uSpeed", 0.72f + 0.14f * intensity)
                    shader.setColorUniform("uCol1", Color(0xFF2AF5C8).toArgb())
                    shader.setColorUniform("uCol2", accent.toArgb())
                    shader.setColorUniform("uCol3", Color(0xFF8B5CF6).toArgb())
                    drawRect(brush = shaderBrush, size = size, blendMode = lightBlend)
                } else {
                    repeat(3) { idx ->
                        val phase = idx * 2.05f
                        val cx = w * (0.5f + 0.32f * sin(t * (0.18f + idx * 0.04f) + phase))
                        val cy = h * (0.24f + idx * 0.13f + 0.05f * cos(t * 0.16f + idx))
                        withTransform({
                            translate(cx, cy)
                            scale(w * (0.85f + idx * 0.12f), h * (0.25f + idx * 0.05f), Offset.Zero)
                        }) {
                            drawCircle(auroraBrushes[idx], radius = 1f, center = Offset.Zero, alpha = shaderAlpha * 0.85f, blendMode = lightBlend)
                        }
                    }
                }
            }

            // 4. Vagalumes: profundidade de campo com halos quentes orgânicos e pulso assíncrono
            4 -> {
                drawGlowOrb(
                    meshBrushes[1],
                    Offset(w * 0.2f, h * 0.85f),
                    size.maxDimension * 0.52f,
                    shaderAlpha * 0.22f,
                    lightBlend,
                )
                val count = if (preview) 12 else 9 + 7 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val x = w * a + sin(t * (0.34f + c * 0.26f) + phase) * unit * 22f
                    val y = h * b + cos(t * (0.26f + c * 0.20f) + phase * 1.3f) * unit * 15f
                    val rawWave = 0.5f + 0.5f * sin(phase + t * (0.95f + c * 0.85f))
                    val pulse = 0.10f + 0.90f * rawWave.pow(2.2f)
                    val alpha = opacity * pulse
                    val r = (0.9f + c * 1.8f) * unit
                    val bloomMul = if (c > 0.78f) 8.5f else 5.8f
                    drawGlowOrb(fireflyGlowBrush, Offset(x, y), r * bloomMul, alpha * 0.92f, lightBlend)
                    drawCircle(Color(0xFFFFFBE0), r * (if (c > 0.78f) 0.55f else 0.85f), Offset(x, y), alpha.coerceIn(0f, 1f))
                }
            }

            // 5. Chuva no vidro: riscos com paralaxe + gotículas escorrendo com brilho + ondulações
            5 -> {
                val dropBase = if (isDark) Color(0xFFBBD7F6) else Color(0xFF476FA3)
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to dropBase.copy(alpha = shaderAlpha * 0.20f),
                        0.32f to Color.Transparent,
                    ),
                    size = size,
                    blendMode = lightBlend,
                )
                val count = if (preview) 22 else 20 + 14 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val depth = 0.34f + 0.66f * c
                    val speed = 0.42f + 0.58f * c
                    val yNorm = (b + t * speed) % 1f
                    val xHead = (a * w - yNorm * w * 0.10f + w) % w
                    val yHead = yNorm * h
                    val len = (14f + c * 28f) * unit
                    val tail = Offset(xHead + len * 0.14f, yHead - len)
                    val alpha = opacity * verticalEdgeFade(yNorm) * depth
                    drawGradientStreak(
                        color = dropBase,
                        start = tail,
                        end = Offset(xHead, yHead),
                        strokeWidth = (0.65f + c * 0.90f) * unit,
                        alpha = alpha,
                        blendMode = lightBlend,
                    )
                }
                // Condensation beads running slowly down the "glass"
                val beadCount = if (preview) 7 else 8 + 2 * intensity
                repeat(beadCount) { i ->
                    val idx = i + 80
                    val bx = w * seed[idx * 4]
                    val speed = 0.018f + seed[idx * 4 + 2] * 0.032f
                    val byNorm = (seed[idx * 4 + 1] + t * speed) % 1f
                    val by = byNorm * h
                    val wobble = sin(by * 0.05f + i) * 1.4f * unit
                    val pos = Offset(bx + wobble, by)
                    val br = (1.1f + seed[idx * 4 + 2] * 1.2f) * unit
                    val alpha = opacity * verticalEdgeFade(byNorm) * 0.85f
                    drawGradientStreak(dropBase, Offset(pos.x, (pos.y - 24f * unit).coerceAtLeast(0f)), pos, br * 0.55f, alpha * 0.32f, lightBlend)
                    drawGlowOrb(rainDropletBrush, pos, br * 2.2f, alpha, lightBlend)
                }
                if (!preview) {
                    repeat(5) { i ->
                        val f = (t * (0.9f + seed[i * 4 + 3] * 0.45f) + seed[i * 4 + 2] * 3f) % 1f
                        if (f < 0.46f) {
                            val p = f / 0.46f
                            val rx = w * seed[i * 4]
                            val ry = h * (0.91f + seed[i * 4 + 1] * 0.06f)
                            val rw = (5f + p * 18f) * unit
                            val rh = rw * 0.25f
                            drawOval(
                                color = dropBase.copy(alpha = opacity * (1f - p) * 0.42f),
                                topLeft = Offset(rx - rw * 0.5f, ry - rh * 0.5f),
                                size = Size(rw, rh),
                                style = Stroke(width = 0.8f * unit),
                            )
                        }
                    }
                }
            }

            // 6. Estrelas / Via Láctea: shader AGSL galáctico + estrelas com halo + meteoros finos
            6 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && shaderBrush != null) {
                    shader.setFloatUniform("uRes", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uAlpha", shaderAlpha * 0.72f)
                    shader.setColorUniform("uCol1", Color(0xFF4F46E5).toArgb())
                    shader.setColorUniform("uCol2", Color(0xFF7DD3FC).toArgb())
                    drawRect(brush = shaderBrush, size = size, blendMode = lightBlend)
                } else {
                    drawGlowOrb(nebulaBrushes[1], Offset(w * 0.5f, h * 0.45f), size.maxDimension * 0.62f, shaderAlpha * 0.45f, lightBlend)
                }
                val starCount = if (preview) 18 else 32
                repeat(starCount) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val twinkle = 0.30f + 0.70f * (0.5f + 0.5f * sin(t * (0.95f + c * 1.3f) + seed[i * 4 + 3] * 6.28f))
                    val r = (0.45f + c * 0.85f) * unit
                    if (c > 0.78f) {
                        val halo = if (i % 2 == 0) starBlueGlow else starWarmGlow
                        drawGlowOrb(halo, Offset(sx, sy), r * 6.2f, opacity * 0.65f * twinkle, lightBlend)
                        drawFourPointStar(reusablePath, Offset(sx, sy), r * 2.8f, Color.White, opacity * 0.85f * twinkle)
                    } else {
                        drawCircle(ink, r, Offset(sx, sy), opacity * 0.55f * twinkle)
                    }
                }
                val meteorCount = if (preview) 2 else intensity.coerceAtMost(3)
                val meteorTint = if (isDark) Color(0xFFCDE6FF) else accent
                repeat(meteorCount) { i ->
                    val p = if (preview) {
                        if (i == 0) 0.48f else 0.74f
                    } else {
                        val cycle = (t * (0.18f + i * 0.04f) + i * 0.39f + seed[i * 4 + 2]) % 1f
                        if (cycle > 0.28f) return@repeat
                        cycle / 0.28f
                    }
                    val startX = w * (if (preview) (0.92f - i * 0.28f) else (0.30f + seed[i * 4] * 0.68f))
                    val startY = h * (if (preview) (0.16f + i * 0.36f) else (0.05f + seed[i * 4 + 1] * 0.38f))
                    val travel = size.minDimension * (if (preview) 0.62f else 0.82f)
                    val head = Offset(startX - p * travel * 0.80f, startY + p * travel * 0.52f)
                    val tailLen = size.minDimension * (if (preview) 0.46f else 0.40f)
                    val tail = Offset(head.x + tailLen * 0.80f, head.y - tailLen * 0.52f)
                    val fade = if (preview) 1f else sin(p * PI.toFloat()).coerceIn(0f, 1f)
                    drawGradientStreak(meteorTint, tail, head, 3.6f * unit, opacity * fade * 0.28f, lightBlend)
                    drawGradientStreak(Color.White, tail, head, 1.5f * unit, opacity * fade * 0.94f, lightBlend)
                    drawGlowOrb(meteorGlowBrush, head, 8.2f * unit, opacity * fade, lightBlend)
                }
            }

            // 7. Brasas: pluma de calor AGSL viva na base + fagulhas em 2 planos com resfriamento
            7 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && shaderBrush != null) {
                    shader.setFloatUniform("uRes", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uAlpha", shaderAlpha * 0.72f)
                    shader.setColorUniform("uCol1", Color(0xFFFFA94D).toArgb())
                    shader.setColorUniform("uCol2", Color(0xFFC22D14).toArgb())
                    drawRect(brush = shaderBrush, size = size, blendMode = lightBlend)
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.65f to Color.Transparent,
                            1.0f to Color(0xFFFF4D1C).copy(alpha = shaderAlpha * 0.45f),
                        ),
                        size = size,
                        blendMode = lightBlend,
                    )
                }
                val count = if (preview) 18 else 14 + 10 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val speed = 0.06f + c * 0.09f
                    val life = (b + t * speed) % 1f
                    val x = w * a + sin(t * (1.1f + c * 0.9f) + phase) * unit * (9f + 13f * life)
                    val y = h * (1f - life)
                    val r = (0.85f + c * 1.65f) * unit * (1f - life * 0.30f)
                    val alpha = opacity * sin(life * PI.toFloat()).coerceIn(0f, 1f) * (0.65f + 0.35f * c)
                    drawGlowOrb(emberGlowBrush, Offset(x, y), r * (if (c > 0.8f) 7.5f else 5.2f), alpha * 0.94f, lightBlend)
                    val coreCol = if (life < 0.35f) Color(0xFFFFF7D6) else Color(0xFFFFB76B)
                    drawCircle(coreCol, r * 0.78f, Offset(x, y), alpha.coerceIn(0f, 1f))
                }
            }

            // 8. Névoa (Liquid Silk Mesh): shader AGSL orgânico estilo Apple/Stripe com cor do tema
            8 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && shaderBrush != null) {
                    shader.setFloatUniform("uRes", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uAlpha", shaderAlpha)
                    shader.setColorUniform("uCol1", accent.toArgb())
                    shader.setColorUniform("uCol2", Color(0xFF38BDF8).toArgb())
                    shader.setColorUniform("uCol3", Color(0xFFC084FC).toArgb())
                    drawRect(brush = shaderBrush, size = size, blendMode = lightBlend)
                } else {
                    repeat(3) { idx ->
                        val phase = idx * 2.1f
                        val cx = w * (0.5f + 0.26f * sin(t * (0.14f + idx * 0.03f) + phase))
                        val cy = h * (0.28f + idx * 0.24f + 0.08f * cos(t * 0.12f + phase))
                        drawGlowOrb(meshBrushes[idx], Offset(cx, cy), size.maxDimension * 0.56f, shaderAlpha * 0.85f, lightBlend)
                    }
                }
            }

            // 9. Nebulosa: shader AGSL FBM 4 oitavas com domain warping duplo + filamentos + estrelas
            9 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && shaderBrush != null) {
                    shader.setFloatUniform("uRes", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uAlpha", shaderAlpha)
                    shader.setColorUniform("uCol1", Color(0xFF7C3AED).toArgb())
                    shader.setColorUniform("uCol2", Color(0xFF06B6D4).toArgb())
                    shader.setColorUniform("uCol3", accent.toArgb())
                    drawRect(brush = shaderBrush, size = size, blendMode = lightBlend)
                } else {
                    repeat(3) { idx ->
                        val angle = t * (0.09f + idx * 0.03f) + idx * 2.1f
                        val cx = w * (0.5f + 0.24f * cos(angle))
                        val cy = h * (0.48f + 0.22f * sin(angle * 0.85f))
                        drawGlowOrb(nebulaBrushes[idx], Offset(cx, cy), size.maxDimension * (0.46f + idx * 0.12f), shaderAlpha * 0.88f, lightBlend)
                    }
                }
                val stars = if (preview) 18 else 26 + 6 * intensity
                repeat(stars) { i ->
                    val sx = w * seed[i * 4]
                    val sy = h * seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val twinkle = 0.28f + 0.72f * (0.5f + 0.5f * sin(t * (1.0f + c * 1.2f) + seed[i * 4 + 3] * 6.28f))
                    val sr = (0.45f + c * 0.90f) * unit
                    if (c > 0.82f) {
                        drawGlowOrb(starBlueGlow, Offset(sx, sy), sr * 5.0f, opacity * 0.55f * twinkle, lightBlend)
                        drawFourPointStar(reusablePath, Offset(sx, sy), sr * 2.6f, Color.White, opacity * 0.78f * twinkle)
                    } else {
                        drawCircle(ink, sr, Offset(sx, sy), opacity * 0.50f * twinkle)
                    }
                }
            }

            // 10. Poeira ao sol (Volumetric Light Shafts): feixes AGSL diagonais + partículas iluminadas
            10 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && shaderBrush != null) {
                    shader.setFloatUniform("uRes", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uAlpha", shaderAlpha * 0.82f)
                    shader.setColorUniform("uCol1", Color(0xFFFFF1CE).toArgb())
                    shader.setColorUniform("uCol2", accent.toArgb())
                    drawRect(brush = shaderBrush, size = size, blendMode = lightBlend)
                } else {
                    drawGlowOrb(dustGlowBrush, Offset(0f, 0f), size.maxDimension * 0.82f, shaderAlpha * 0.58f, lightBlend)
                }
                val count = if (preview) 24 else 18 + 12 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val speed = 0.012f + c * 0.020f
                    val yNorm = (b - t * speed + 2f) % 1f
                    val xNorm = (a + sin(t * (0.24f + c * 0.2f) + phase) * 0.045f + 2f) % 1f
                    val x = w * xNorm
                    val y = h * yNorm
                    // Brighter when drifting inside the diagonal sunbeam cone
                    val inBeam = (1f - abs(xNorm - yNorm * 0.78f) * 1.4f).coerceIn(0.28f, 1.0f)
                    val twinkle = 0.38f + 0.62f * (0.5f + 0.5f * sin(t * (0.85f + c * 0.9f) + phase))
                    val r = (0.7f + c * 1.3f) * unit
                    val alpha = opacity * verticalEdgeFade(yNorm) * twinkle * inBeam
                    drawGlowOrb(dustGlowBrush, Offset(x, y), r * 4.4f, alpha * 0.95f, lightBlend)
                    drawCircle(Color(0xFFFFF8E6), r * 0.68f, Offset(x, y), (alpha * 0.72f).coerceIn(0f, 1f))
                }
            }

            // 11. Ondas de seda (Silk Contour): shader AGSL em camadas translúcidas com crista luminosa
            11 -> {
                val centerY = if (preview) 0.54f else 0.72f
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && shaderBrush != null) {
                    shader.setFloatUniform("uRes", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uAlpha", shaderAlpha)
                    shader.setFloatUniform("uCenterY", centerY)
                    shader.setColorUniform("uCol1", accent.toArgb())
                    shader.setColorUniform("uCol2", Color(0xFF67E8F9).toArgb())
                    shader.setColorUniform("uCol3", Color(0xFFC084FC).toArgb())
                    drawRect(brush = shaderBrush, size = size, blendMode = lightBlend)
                } else {
                    repeat(3) { idx ->
                        val cx = w * (0.25f + idx * 0.26f + 0.10f * sin(t * 0.24f + idx))
                        val cy = h * (centerY + 0.06f * cos(t * 0.32f + idx * 1.6f))
                        drawGlowOrb(meshBrushes[idx], Offset(cx, cy), w * 0.62f, shaderAlpha * 0.8f, lightBlend)
                    }
                }
            }

            // 12. Bokeh óptico: discos de abertura fotográfica com borda luminosa suave e profundidade
            12 -> {
                drawGlowOrb(meshBrushes[0], Offset(w * 0.28f, h * 0.24f), size.maxDimension * 0.55f, shaderAlpha * 0.24f, lightBlend)
                drawGlowOrb(meshBrushes[1], Offset(w * 0.78f, h * 0.76f), size.maxDimension * 0.52f, shaderAlpha * 0.20f, lightBlend)
                val count = if (preview) 8 else 7 + 4 * intensity
                repeat(count) { i ->
                    val a = seed[i * 4]
                    val b = seed[i * 4 + 1]
                    val c = seed[i * 4 + 2]
                    val phase = seed[i * 4 + 3] * 6.283f
                    val x = w * a + sin(t * (0.16f + c * 0.14f) + phase) * unit * 24f
                    val y = h * ((b - t * (0.012f + c * 0.018f) + 2f) % 1f)
                    val rad = (14f + c * 32f) * unit * (if (preview) 0.76f else 1f)
                    val breathe = 0.68f + 0.32f * sin(t * (0.55f + c * 0.45f) + phase)
                    val alpha = opacity * verticalEdgeFade(y / h) * breathe * (if (preview) 0.96f else 0.86f)
                    val brush = bokehBrushes[i % bokehBrushes.size]
                    drawGlowOrb(brush, Offset(x, y), rad, alpha, lightBlend)
                    if (c > 0.72f) {
                        drawGlowOrb(snowGlowBrush, Offset(x, y), rad * 0.42f, alpha * 0.24f, lightBlend)
                    }
                }
            }
        }
    }
}
