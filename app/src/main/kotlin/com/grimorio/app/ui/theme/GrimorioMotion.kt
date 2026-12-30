package com.grimorio.app.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
private fun Context.areSystemAnimationsDisabled(): Boolean = runCatching {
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
