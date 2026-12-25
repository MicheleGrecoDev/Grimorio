package com.grimorio.app.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext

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
                    stiffness = Spring.StiffnessMediumLow,
                    visibilityThreshold = Rect.VisibilityThreshold,
                )
            }
        }
    }
}
