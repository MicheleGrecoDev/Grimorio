package com.grimorio.app.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.grimorio.app.ui.theme.LocalReduceMotion
import com.grimorio.feature.collections.CollectionsRoute
import com.grimorio.feature.details.DetailsRoute
import com.grimorio.feature.history.HistoryRoute
import com.grimorio.feature.orders.ReadingOrderDetailRoute
import com.grimorio.feature.orders.ReadingOrdersRoute
import com.grimorio.feature.protectedshelf.ProtectedShelfRoute
import com.grimorio.feature.library.LibraryRoute
import com.grimorio.feature.onboarding.OnboardingRoute
import com.grimorio.feature.reader.ReaderRoute
import com.grimorio.feature.settings.SettingsRoute
import com.grimorio.feature.wifidrop.WifiDropRoute
import kotlinx.serialization.Serializable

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
data object HistoryDestination

@Serializable
data object OrdersDestination

@Serializable
data class OrderDetailDestination(val orderId: Long)

@Serializable
data class CollectionsDestination(val initialTab: Int = 0)

@Serializable
data object ProtectedShelfDestination

@Serializable
data object WifiDropDestination

@Serializable
data object SettingsDestination

@Serializable
data class ReaderDestination(
    val itemId: Long,
    val initialPage: Int = -1,
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun GrimorioNavHost(
    startOnLibrary: Boolean,
    navController: NavHostController = rememberNavController(),
) {
    val startDestination: Any = if (startOnLibrary) {
        LibraryDestination
    } else {
        OnboardingDestination
    }

    val reduceMotion = LocalReduceMotion.current

    SharedTransitionLayout {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            enterTransition = { if (reduceMotion) EnterTransition.None else fadeIn() },
            exitTransition = { if (reduceMotion) ExitTransition.None else fadeOut() },
            popEnterTransition = { if (reduceMotion) EnterTransition.None else fadeIn() },
            popExitTransition = { if (reduceMotion) ExitTransition.None else fadeOut() },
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
                    onOpenHistory = { navController.navigate(HistoryDestination) },
                    onOpenOrders = { navController.navigate(OrdersDestination) },
                    onOpenCollections = { tab -> navController.navigate(CollectionsDestination(initialTab = tab)) },
                    onOpenWifiDrop = { navController.navigate(WifiDropDestination) },
                    onOpenProtectedShelf = { navController.navigate(ProtectedShelfDestination) },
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

            composable<HistoryDestination> {
                HistoryRoute(
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenDetails = { itemId ->
                        navController.navigate(DetailsDestination(itemId = itemId, origin = "history"))
                    },
                )
            }

            composable<OrdersDestination> {
                ReadingOrdersRoute(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenOrder = { navController.navigate(OrderDetailDestination(it)) },
                )
            }

            composable<OrderDetailDestination> { entry ->
                val route = entry.toRoute<OrderDetailDestination>()
                ReadingOrderDetailRoute(
                    orderId = route.orderId,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenDetails = { navController.navigate(DetailsDestination(itemId = it, origin = "order")) },
                )
            }

            composable<CollectionsDestination> { entry ->
                val route = entry.toRoute<CollectionsDestination>()
                CollectionsRoute(
                    initialTab = route.initialTab,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenDetails = { navController.navigate(DetailsDestination(itemId = it, origin = "scrapbook")) },
                    onOpenReaderAtPage = { itemId, pageIndex ->
                        navController.navigate(ReaderDestination(itemId = itemId, initialPage = pageIndex))
                    },
                )
            }

            composable<ProtectedShelfDestination> {
                ProtectedShelfRoute(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenDetails = { navController.navigate(DetailsDestination(itemId = it, origin = "protected")) },
                )
            }

            composable<WifiDropDestination> {
                WifiDropRoute(
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable<SettingsDestination> {
                SettingsRoute(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenProtectedShelf = { navController.navigate(ProtectedShelfDestination) },
                    onOpenWifiDrop = { navController.navigate(WifiDropDestination) },
                    onOpenHistory = { navController.navigate(HistoryDestination) },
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
                    onOpenScrapbook = {
                        navController.navigate(CollectionsDestination(initialTab = 0))
                    },
                )
            }

            composable<ReaderDestination> { backStackEntry ->
                val route = backStackEntry.toRoute<ReaderDestination>()
                ReaderRoute(
                    itemId = route.itemId,
                    initialPage = route.initialPage.takeIf { it >= 0 },
                    onNavigateBack = { navController.popBackStack() },
                    onOpenNextInOrder = { nextId ->
                        navController.navigate(ReaderDestination(itemId = nextId)) {
                            popUpTo<ReaderDestination> { inclusive = true }
                        }
                    },
                )
            }
        }
    }
}
