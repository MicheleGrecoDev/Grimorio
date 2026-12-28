package com.grimorio.app.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.grimorio.app.ui.theme.LocalReduceMotion
import com.grimorio.feature.details.DetailsRoute
import com.grimorio.feature.library.LibraryRoute
import com.grimorio.feature.onboarding.OnboardingRoute
import com.grimorio.feature.reader.ExternalReaderRoute
import com.grimorio.feature.reader.ReaderRoute
import com.grimorio.feature.settings.SettingsRoute
import kotlinx.serialization.Serializable

@Immutable
data class ExternalDocumentRequest(
    val requestId: Long,
    val uriString: String,
    val mimeType: String? = null,
)

@Serializable
data object OnboardingDestination

@Serializable
data object LibraryDestination

@Serializable
data class DetailsDestination(
    val itemId: Long,
    val origin: String = "grid",
)

@Serializable
data object SettingsDestination

@Serializable
data class ReaderDestination(
    val itemId: Long,
    val initialPage: Int = -1,
)

@Serializable
data class ExternalReaderDestination(
    val uriString: String,
    val mimeType: String? = null,
    val requestId: Long = 0L,
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun GrimorioNavHost(
    startOnLibrary: Boolean,
    pendingExternalDocument: ExternalDocumentRequest? = null,
    onConsumeExternalDocument: (Long) -> Unit = {},
    navController: NavHostController = rememberNavController(),
) {
    val startDestination: Any = if (startOnLibrary) {
        LibraryDestination
    } else {
        OnboardingDestination
    }

    LaunchedEffect(pendingExternalDocument?.requestId) {
        val request = pendingExternalDocument ?: return@LaunchedEffect
        onConsumeExternalDocument(request.requestId)
        navController.navigate(
            ExternalReaderDestination(
                uriString = request.uriString,
                mimeType = request.mimeType,
                requestId = request.requestId,
            ),
        ) {
            launchSingleTop = true
        }
    }

    val reduceMotion = LocalReduceMotion.current

    SharedTransitionLayout {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            enterTransition = {
                if (reduceMotion) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> fullWidth / 4 },
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    ) + fadeIn(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    )
                }
            },
            exitTransition = {
                if (reduceMotion) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> -fullWidth / 6 },
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                    ) + fadeOut(
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    )
                }
            },
            popEnterTransition = {
                if (reduceMotion) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> -fullWidth / 6 },
                        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                    ) + fadeIn(
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    )
                }
            },
            popExitTransition = {
                if (reduceMotion) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> fullWidth / 4 },
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                    ) + fadeOut(
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    )
                }
            },
        ) {
            composable<OnboardingDestination> {
                OnboardingRoute(
                    onOnboardingCompleted = {
                        navController.navigate(LibraryDestination) {
                            popUpTo(OnboardingDestination) { inclusive = true }
                        }
                    },
                )
            }

            composable<LibraryDestination> {
                LibraryRoute(
                    onOpenSettings = { navController.navigate(SettingsDestination) },
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable,
                    onOpenDetails = { itemId, origin ->
                        navController.navigate(DetailsDestination(itemId = itemId, origin = origin))
                    },
                )
            }

            composable<SettingsDestination> {
                SettingsRoute(
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable<DetailsDestination> { backStackEntry ->
                val route = backStackEntry.toRoute<DetailsDestination>()
                DetailsRoute(
                    itemId = route.itemId,
                    sharedOrigin = route.origin,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenReader = { itemId, initialPage ->
                        navController.navigate(
                            ReaderDestination(
                                itemId = itemId,
                                initialPage = initialPage ?: -1,
                            ),
                        )
                    },
                )
            }

            composable<ReaderDestination> { backStackEntry ->
                val route = backStackEntry.toRoute<ReaderDestination>()
                ReaderRoute(
                    itemId = route.itemId,
                    initialPage = route.initialPage.takeIf { it >= 0 },
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable<ExternalReaderDestination> { backStackEntry ->
                val route = backStackEntry.toRoute<ExternalReaderDestination>()
                ExternalReaderRoute(
                    uriString = route.uriString,
                    mimeType = route.mimeType,
                    requestId = route.requestId,
                    onNavigateBack = { navController.popBackStack() },
                )
            }
        }
    }
}
