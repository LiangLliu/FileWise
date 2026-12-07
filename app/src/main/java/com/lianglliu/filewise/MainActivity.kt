package com.lianglliu.filewise

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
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
import com.lianglliu.filewise.feature.recent.RecentViewModel
import com.lianglliu.filewise.feature.settings.FormattingSettingsScreen
import com.lianglliu.filewise.feature.settings.SettingsScreen
import com.lianglliu.filewise.feature.settings.SettingsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 主入口：最近文件 / 剪贴板解析 / SAF 选件 + 2 层扁平设置导航（支持 Shared-Axis X 动效与 Android 14+ 预测性返回）。 */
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

            val userPrefs by settingsViewModel.userPreferences.collectAsStateWithLifecycle()

            val isDarkTheme = when (userPrefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            LaunchedEffect(isDarkTheme) { applyThemedSystemBars(isDarkTheme) }

            FileWiseTheme(
                darkTheme = isDarkTheme,
                dynamicColor = userPrefs.dynamicColor
            ) {
                var currentRouteName by rememberSaveable { mutableStateOf(AppRoute.HOME.name) }
                val currentRoute = remember(currentRouteName) {
                    runCatching { AppRoute.valueOf(currentRouteName) }.getOrDefault(AppRoute.HOME)
                }
                val backProgress = remember { Animatable(0f) }
                var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
                val shiftPx = with(LocalDensity.current) { 44.dp.toPx() }

                PredictiveBackHandler(enabled = currentRoute != AppRoute.HOME) { progressFlow ->
                    try {
                        progressFlow.collect { event ->
                            backSwipeEdge = event.swipeEdge
                            backProgress.snapTo(event.progress)
                        }
                        currentRouteName = when (currentRoute) {
                            AppRoute.FORMATTING -> AppRoute.SETTINGS.name
                            AppRoute.SETTINGS -> AppRoute.HOME.name
                            AppRoute.HOME -> AppRoute.HOME.name
                        }
                        backProgress.snapTo(0f)
                    } catch (e: CancellationException) {
                        withContext(NonCancellable) {
                            backProgress.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                        }
                        throw e
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = backProgress.value
                                if (p > 0f) {
                                    val scale = 1f - p * 0.05f
                                    scaleX = scale
                                    scaleY = scale
                                    val direction = if (backSwipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                                    translationX = direction * p * shiftPx
                                    alpha = 1f - p * 0.14f
                                }
                            }
                    ) {
                        AnimatedContent(
                            targetState = currentRoute,
                            transitionSpec = {
                                val forward = targetState.depth > initialState.depth
                                val enterOffset: (Int) -> Int = { width -> if (forward) width / 5 else -width / 5 }
                                val exitOffset: (Int) -> Int = { width -> if (forward) -width / 6 else width / 6 }
                                (slideInHorizontally(animationSpec = tween(260), initialOffsetX = enterOffset) +
                                    fadeIn(animationSpec = tween(220))) togetherWith
                                    (slideOutHorizontally(animationSpec = tween(220), targetOffsetX = exitOffset) +
                                        fadeOut(animationSpec = tween(180)))
                            },
                            label = "MainRouteTransition"
                        ) { route ->
                            when (route) {
                                AppRoute.HOME -> {
                                    MainHomeScreen(
                                        recentViewModel = recentViewModel,
                                        recentFilesRepository = container.recentFilesRepository,
                                        limits = container.limits,
                                        homeGuideDismissed = userPrefs.homeGuideDismissed,
                                        onDismissHomeGuide = { settingsViewModel.setHomeGuideDismissed(true) },
                                        onOpenSettings = { currentRouteName = AppRoute.SETTINGS.name },
                                        onOpenUri = { uri -> openViewer(uri) },
                                        onOpenSample = { name, content, isJson -> openSample(name, content, isJson) }
                                    )
                                }
                                AppRoute.SETTINGS -> {
                                    SettingsScreen(
                                        userPreferences = userPrefs,
                                        onSetThemeMode = settingsViewModel::setThemeMode,
                                        onSetDynamicColor = settingsViewModel::setDynamicColor,
                                        onSetLanguage = settingsViewModel::setLanguage,
                                        onSetEditorFontSizeSp = settingsViewModel::setEditorFontSizeSp,
                                        onSetWrapLines = settingsViewModel::setWrapLines,
                                        onSetShowLineNumbers = settingsViewModel::setShowLineNumbers,
                                        onOpenFormatting = { currentRouteName = AppRoute.FORMATTING.name },
                                        onClearRecentFiles = { onComplete ->
                                            val appResolver = applicationContext.contentResolver
                                            lifecycleScope.launch {
                                                withContext(Dispatchers.IO + NonCancellable) {
                                                    val currentItems = runCatching {
                                                        container.recentFilesRepository.recentFiles.first()
                                                    }.getOrDefault(emptyList())
                                                    container.recentFilesRepository.clearAll()
                                                    currentItems.forEach { item ->
                                                        releasePersistableUriPermissionBestEffort(
                                                            appResolver,
                                                            item.uriString.toUri()
                                                        )
                                                    }
                                                }
                                                onComplete()
                                            }
                                        },
                                        onBack = { currentRouteName = AppRoute.HOME.name }
                                    )
                                }
                                AppRoute.FORMATTING -> {
                                    FormattingSettingsScreen(
                                        formatting = userPrefs.formatting,
                                        editorFontSizeSp = userPrefs.editorFontSizeSp,
                                        onTransformFormatting = settingsViewModel::updateFormattingPreferences,
                                        onRestoreFormatting = settingsViewModel::setFormattingPreferences,
                                        onBack = { currentRouteName = AppRoute.SETTINGS.name }
                                    )
                                }
                            }
                        }
                    }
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

    private enum class AppRoute(val depth: Int) {
        HOME(0),
        SETTINGS(1),
        FORMATTING(2)
    }
}
