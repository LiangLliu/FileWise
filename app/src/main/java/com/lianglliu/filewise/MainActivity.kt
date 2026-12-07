package com.lianglliu.filewise

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lianglliu.filewise.core.designsystem.theme.FileWiseTheme
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import com.lianglliu.filewise.feature.recent.RecentViewModel
import com.lianglliu.filewise.feature.settings.SettingsScreen
import com.lianglliu.filewise.feature.settings.SettingsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 主入口：最近文件 / 剪贴板解析 / SAF 选件。仅作组合根，不含业务逻辑。 */
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setOnExitAnimationListener { it.remove() }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as FileWiseApplication).container

        setContent {
            val settingsFactory = remember(container) {
                SettingsViewModel.provideFactory(
                    container.userPreferencesRepository,
                    container.recentFilesRepository
                )
            }
            val recentFactory = remember(container) {
                RecentViewModel.provideFactory(container.recentFilesRepository)
            }
            val settingsViewModel: SettingsViewModel = viewModel(factory = settingsFactory)
            val recentViewModel: RecentViewModel = viewModel(factory = recentFactory)

            // 每次回到前台同步 Android 13+ 系统设置中的每应用语言
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, settingsViewModel) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        settingsViewModel.syncSystemLanguage()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val userPrefs by settingsViewModel.userPreferences.collectAsStateWithLifecycle(UserPreferences())

            val isDarkTheme = when (userPrefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            LaunchedEffect(isDarkTheme) { applyThemedSystemBars(isDarkTheme) }

            FileWiseTheme(darkTheme = isDarkTheme) {
                var currentRoute by rememberSaveable { mutableStateOf(Route.HOME) }

                if (currentRoute == Route.SETTINGS) {
                    BackHandler { currentRoute = Route.HOME }
                    SettingsScreen(
                        userPreferences = userPrefs,
                        onSetThemeMode = settingsViewModel::setThemeMode,
                        onSetLanguage = settingsViewModel::setLanguage,
                        onSetWrapLines = settingsViewModel::setWrapLines,
                        onSetTabSize = settingsViewModel::setTabSize,
                        onSetShowLineNumbers = settingsViewModel::setShowLineNumbers,
                        onClearRecentFiles = { onComplete ->
                            lifecycleScope.launch {
                                val currentItems = runCatching {
                                    container.recentFilesRepository.recentFiles.first()
                                }.getOrDefault(emptyList())
                                currentItems.forEach { item ->
                                    releasePersistableUriPermissionBestEffort(
                                        contentResolver,
                                        item.uriString.toUri()
                                    )
                                }
                                settingsViewModel.clearRecentFiles(onComplete)
                            }
                        },
                        onBack = { currentRoute = Route.HOME },
                        onSetFormattingPreferences = settingsViewModel::setFormattingPreferences
                    )
                } else {
                    MainHomeScreen(
                        recentViewModel = recentViewModel,
                        limits = container.limits,
                        onOpenSettings = { currentRoute = Route.SETTINGS },
                        onOpenUri = { uri -> openViewer(uri) },
                        onOpenSample = { name, content, isJson ->
                            openSample(name, content, isJson)
                        }
                    )
                }
            }
        }
    }

    /** SAF 选取 / 最近列表点击 → 直达 ViewerActivity。最近列表由 ViewerActivity 统一记录。 */
    private fun openViewer(uri: Uri) {
        lifecycleScope.launch {
            takePersistableUriPermissionBestEffort(contentResolver, uri)
            startActivity(viewerIntent(uri))
        }
    }

    private fun openSample(name: String, content: String, isJson: Boolean) {
        SamplePayloadHolder.publish(SamplePayloadHolder.SamplePayload(name, content, isJson))
        startActivity(viewerIntent(uri = null))
    }

    private fun viewerIntent(uri: Uri?): Intent =
        Intent(this, ViewerActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = uri
            if (uri != null) {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

    private object Route {
        const val HOME = "home"
        const val SETTINGS = "settings"
    }
}
