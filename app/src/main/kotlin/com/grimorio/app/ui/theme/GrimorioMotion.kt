package com.grimorio.app.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** `true` quando le animazioni vanno ridotte (preferenza app OR impostazione di sistema). */
val LocalReduceMotion = compositionLocalOf { false }

/** Passaggio istantaneo: nessuna molla, nessuna transizione. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object ReducedMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

/** Rispetta `ANIMATOR_DURATION_SCALE = 0` ("Rimuovi animazioni" di Android). */
fun Context.areSystemAnimationsDisabled(): Boolean = runCatching {
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

@Composable
fun rememberSystemAnimationsDisabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.areSystemAnimationsDisabled() }
}

/** Con "Riduci animazioni" le shared element transition saltano direttamente alla posizione finale. */
@ExperimentalSharedTransitionApi
@Composable
fun rememberBoundsTransform(): BoundsTransform {
    val reduce = LocalReduceMotion.current
    return remember(reduce) {
        if (reduce) {
            BoundsTransform { _, _ -> snap() }
        } else {
            BoundsTransform { _, _ ->
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                    visibilityThreshold = Rect.VisibilityThreshold,
                )
            }
        }
    }
}

/**
 * Effetto pressione elastica (`scale -> 0.97f`) per card e pulsanti principali.
 * Disattivato istantaneamente quando [LocalReduceMotion] è attivo.
 */
fun Modifier.elasticPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f,
): Modifier = composed {
    val reduceMotion = LocalReduceMotion.current
    if (reduceMotion) return@composed this

    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "elastic_press_scale",
    )

    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Sottile bordo luminoso animato (gradiente lavanda / oro antico tenue a rotazione lenta)
 * in stile "grimorio incantato" per Hero Card e CTA principale.
 * Attivo esclusivamente con `AnimationStyle.FANTASY_FLUID` e disattivato istantaneamente con Riduci animazioni.
 */
fun Modifier.enchantedGrimorioBorder(
    shape: Shape,
    borderWidth: Dp = 1.4.dp,
): Modifier = composed {
    val reduceMotion = LocalReduceMotion.current
    val prefs = LocalUserPreferences.current
    if (reduceMotion || !prefs.isFantasyEffectsEnabled) return@composed this

    val transition = rememberInfiniteTransition(label = "grimorio_enchanted_border")
    val angleRad by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "enchanted_angle",
    )

    this.drawWithContent {
        drawContent()
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = maxOf(w, h) * 0.65f
        val dx = cos(angleRad) * radius
        val dy = sin(angleRad) * radius

        val brush = Brush.linearGradient(
            colors = EnchantedBorderPalette,
            start = Offset(cx - dx, cy - dy),
            end = Offset(cx + dx, cy + dy),
        )
        val outline = shape.createOutline(size, layoutDirection, this)
        drawOutline(
            outline = outline,
            brush = brush,
            style = Stroke(width = borderWidth.toPx()),
        )
    }
}

private val EnchantedBorderPalette = listOf(
    Color(0x88C5B0FA), // Lavanda luminosa
    Color(0xB3E8CB8E), // Oro pergamena tenue
    Color(0x779D78F5), // Ametista
    Color(0x88C5B0FA),
)

/**
 * Apparizione a cascata morbida (*staggered fade + slide*) per liste e sezioni di dettaglio.
 * Attiva solo in modalità `FANTASY_FLUID`; istantanea quando le animazioni sono essenziali o ridotte.
 */
fun Modifier.staggeredEntry(
    index: Int,
    slideDistance: Dp = 14.dp,
): Modifier = composed {
    val reduceMotion = LocalReduceMotion.current
    val prefs = LocalUserPreferences.current
    if (reduceMotion || !prefs.isFantasyEffectsEnabled) return@composed this

    val density = LocalDensity.current
    val startOffsetPx = with(density) { slideDistance.toPx() }
    val alphaAnim = remember { Animatable(0f) }
    val offsetAnim = remember { Animatable(startOffsetPx) }

    LaunchedEffect(Unit) {
        val delayMs = (index.coerceIn(0, 7) * 34L)
        if (delayMs > 0L) delay(delayMs)
        val spec = spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
        launch { alphaAnim.animateTo(1f, spec) }
        launch { offsetAnim.animateTo(0f, spec) }
    }

    this.graphicsLayer {
        alpha = alphaAnim.value
        translationY = offsetAnim.value
    }
}
