package com.grimorio.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.grimorio.app.di.AppContainer
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.navigation.ExternalDocumentRequest
import com.grimorio.app.navigation.GrimorioNavHost
import com.grimorio.app.ui.theme.GrimorioExpressiveTheme
import com.grimorio.app.ui.theme.resolveDarkTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicLong

class MainActivity : ComponentActivity() {

    private val appContainer: AppContainer
        get() = (application as GrimorioApplication).container

    private val externalRequestCounter = AtomicLong(0L)
    private val pendingExternalDocument = MutableStateFlow<ExternalDocumentRequest?>(null)

    private val mainViewModel: MainViewModel by viewModels {
        viewModelFactory {
            initializer {
                MainViewModel(
                    preferencesRepository = appContainer.preferencesRepository,
                    syncScheduler = appContainer.syncScheduler,
                    userPreferencesRepository = appContainer.userPreferencesRepository,
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition {
            mainViewModel.startupState.value is AppStartupState.Loading
        }

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            handleIncomingViewIntent(intent)
        }

        setContent {
            val userPreferences by appContainer.userPreferencesRepository.preferences
                .collectAsStateWithLifecycle()
            val isDark = resolveDarkTheme(userPreferences.themeMode)
            val externalDocument by pendingExternalDocument.collectAsStateWithLifecycle()

            // Icone delle barre di sistema coerenti col tema scelto nell'app (non solo con quello di sistema).
            DisposableEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isDark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isDark },
                )
                onDispose { }
            }

            CompositionLocalProvider(LocalAppContainer provides appContainer) {
                GrimorioExpressiveTheme(preferences = userPreferences) {
                    val startupState by mainViewModel.startupState.collectAsStateWithLifecycle()
                    when (val state = startupState) {
                        AppStartupState.Loading -> Box(modifier = Modifier.fillMaxSize())
                        is AppStartupState.Ready -> {
                            GrimorioNavHost(
                                startOnLibrary = state.hasConfiguredLibrary,
                                pendingExternalDocument = externalDocument,
                                onConsumeExternalDocument = { requestId ->
                                    if (pendingExternalDocument.value?.requestId == requestId) {
                                        pendingExternalDocument.value = null
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingViewIntent(intent)
    }

    private fun handleIncomingViewIntent(incoming: Intent?) {
        if (incoming == null) return
        if ((incoming.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        if (incoming.action != Intent.ACTION_VIEW) return
        val uri = incoming.data ?: return

        val resolvedMimeType = incoming.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()
        pendingExternalDocument.value = ExternalDocumentRequest(
            requestId = externalRequestCounter.incrementAndGet(),
            uriString = uri.toString(),
            mimeType = resolvedMimeType,
        )
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (appContainer.volumeKeyController.dispatchKeyDown(keyCode)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
