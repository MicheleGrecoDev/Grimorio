package com.grimorio.app.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavDestination.Companion.hasRoute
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
                        initialOffsetX = { fullWidth -> fullWidth / 7 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + fadeIn(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + scaleIn(
                        initialScale = 0.96f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            },
            exitTransition = {
                if (reduceMotion) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> -fullWidth / 9 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + fadeOut(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    ) + scaleOut(
                        targetScale = 0.98f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            },
            popEnterTransition = {
                if (reduceMotion) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> -fullWidth / 9 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + fadeIn(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + scaleIn(
                        initialScale = 0.98f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            },
            popExitTransition = {
                if (reduceMotion) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> fullWidth / 7 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + fadeOut(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    ) + scaleOut(
                        targetScale = 0.96f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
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

            composable<LibraryDestination>(
                exitTransition = {
                    if (targetState.destination.hasRoute<SettingsDestination>()) {
                        if (reduceMotion) {
                            ExitTransition.None
                        } else {
                            slideOutHorizontally(
                                targetOffsetX = { it / 5 },
                                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                            ) + fadeOut(
                                animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
                            )
                        }
                    } else {
                        null
                    }
                },
                popEnterTransition = {
                    if (initialState.destination.hasRoute<SettingsDestination>()) {
                        if (reduceMotion) {
                            EnterTransition.None
                        } else {
                            slideInHorizontally(
                                initialOffsetX = { it / 5 },
                                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                            ) + fadeIn(
                                animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
                            )
                        }
                    } else {
                        null
                    }
                },
            ) {
                LibraryRoute(
                    onOpenSettings = { navController.navigate(SettingsDestination) },
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable,
                    onOpenDetails = { itemId, origin ->
                        navController.navigate(DetailsDestination(itemId = itemId, origin = origin))
                    },
                    onOpenReaderDirect = { itemId ->
                        navController.navigate(ReaderDestination(itemId = itemId))
                    },
                )
            }

            composable<SettingsDestination>(
                enterTransition = {
                    if (reduceMotion) {
                        EnterTransition.None
                    } else {
                        // Transizione calma a tendina da sinistra verso destra (Home -> Impostazioni)
                        slideInHorizontally(
                            initialOffsetX = { -it / 3 },
                            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                        ) + fadeIn(
                            animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
                        )
                    }
                },
                popExitTransition = {
                    if (reduceMotion) {
                        ExitTransition.None
                    } else {
                        // Uscita speculare calma verso sinistra (Impostazioni -> Home)
                        slideOutHorizontally(
                            targetOffsetX = { -it / 3 },
                            animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
                        ) + fadeOut(
                            animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
                        )
                    }
                },
            ) {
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
                    onOpenNextVolume = { nextItemId ->
                        navController.navigate(
                            ReaderDestination(
                                itemId = nextItemId,
                                initialPage = 0,
                            ),
                        ) {
                            popUpTo(backStackEntry.destination.id) { inclusive = true }
                        }
                    },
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
