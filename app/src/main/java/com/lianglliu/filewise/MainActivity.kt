package com.lianglliu.filewise

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lianglliu.filewise.core.designsystem.theme.FileWiseTheme
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import com.lianglliu.filewise.feature.recent.RecentViewModel
import com.lianglliu.filewise.feature.settings.SettingsScreen
import com.lianglliu.filewise.feature.settings.SettingsViewModel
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
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.provideFactory(
                    container.userPreferencesRepository,
                    container.recentFilesRepository
                )
            )
            val userPrefs by settingsViewModel.userPreferences.collectAsStateWithLifecycle(UserPreferences())

            val isDarkTheme = when (userPrefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            FileWiseTheme(darkTheme = isDarkTheme) {
                var currentRoute by rememberSaveable { mutableStateOf(Route.HOME) }

                val recentViewModel: RecentViewModel = viewModel(
                    factory = RecentViewModel.provideFactory(container.recentFilesRepository)
                )

                if (currentRoute == Route.SETTINGS) {
                    BackHandler { currentRoute = Route.HOME }
                    SettingsScreen(
                        userPreferences = userPrefs,
                        onSetThemeMode = settingsViewModel::setThemeMode,
                        onSetLanguage = settingsViewModel::setLanguage,
                        onSetWrapLines = settingsViewModel::setWrapLines,
                        onSetTabSize = settingsViewModel::setTabSize,
                        onSetShowLineNumbers = settingsViewModel::setShowLineNumbers,
                        onClearRecentFiles = settingsViewModel::clearRecentFiles,
                        onBack = { currentRoute = Route.HOME },
                        onSetFormattingPreferences = settingsViewModel::setFormattingPreferences
                    )
                } else {
                    MainHomeScreen(
                        recentViewModel = recentViewModel,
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
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {
                // 非 persistable 授权（外部 VIEW 传入的 URI）忽略即可
            }
            startActivity(viewerIntent(uri))
        }
    }

    private fun openSample(name: String, content: String, isJson: Boolean) {
        // 大文本禁止走 Intent extra（Binder ~1MB 限制），改进程内桥
        SamplePayloadHolder.publish(SamplePayloadHolder.SamplePayload(name, content, isJson))
        startActivity(viewerIntent(uri = null))
    }

    private fun viewerIntent(uri: Uri?): Intent =
        Intent(this, ViewerActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = uri
        }

    private object Route {
        const val HOME = "home"
        const val SETTINGS = "settings"
    }
}
