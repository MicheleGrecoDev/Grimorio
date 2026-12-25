package com.grimorio.app

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.fragment.app.FragmentActivity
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
import com.grimorio.app.navigation.GrimorioNavHost
import com.grimorio.app.ui.theme.GrimorioExpressiveTheme
import com.grimorio.app.ui.theme.resolveDarkTheme

class MainActivity : FragmentActivity() {

    private val appContainer: AppContainer
        get() = (application as GrimorioApplication).container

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

        setContent {
            val userPreferences by appContainer.userPreferencesRepository.preferences
                .collectAsStateWithLifecycle()
            val isDark = resolveDarkTheme(userPreferences.themeMode)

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
                            GrimorioNavHost(startOnLibrary = state.hasConfiguredLibrary)
                        }
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (appContainer.volumeKeyController.dispatchKeyDown(keyCode)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
