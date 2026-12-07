package com.lianglliu.filewise

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.theme.FileWiseTheme
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import com.lianglliu.filewise.feature.viewer.json.JsonViewerViewModel
import com.lianglliu.filewise.feature.viewer.text.TextViewerViewModel
import kotlinx.coroutines.launch

data class ViewerSession(
    val id: Int,
    val uri: Uri?,
    val payload: SamplePayloadHolder.SamplePayload?
)

class ViewerSessionViewModel : ViewModel() {
    var initialized: Boolean = false
    var session: ViewerSession = ViewerSession(id = 1, uri = null, payload = null)
}

class ViewerActivity : AppCompatActivity() {

    private var activeSession by mutableStateOf(ViewerSession(id = 1, uri = null, payload = null))
    private var nextSessionId = 2

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setOnExitAnimationListener { it.remove() }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sessionVm = ViewModelProvider(this)[ViewerSessionViewModel::class.java]
        if (!sessionVm.initialized) {
            val resolved = resolveSessionFromIntent(intent, sessionId = 1)
            sessionVm.session = resolved
            sessionVm.initialized = true
        }
        activeSession = sessionVm.session
        nextSessionId = maxOf(nextSessionId, activeSession.id + 1)

        val app = application as FileWiseApplication
        val container = app.container

        setContent {
            val userPrefs by container.userPreferencesRepository.userPreferences
                .collectAsStateWithLifecycle(UserPreferences())
            val isDarkTheme = when (userPrefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            var systemBarsDarkOverride by remember { mutableStateOf<Boolean?>(null) }

            LaunchedEffect(isDarkTheme, systemBarsDarkOverride) {
                applyThemedSystemBars(systemBarsDarkOverride ?: isDarkTheme)
            }

            val displayCallbacks = remember(container) {
                ViewerDisplayCallbacks(
                    onSetFontSizeSp = { size ->
                        lifecycleScope.launch { container.userPreferencesRepository.setEditorFontSizeSp(size) }
                    },
                    onSetWrapLines = { wrap ->
                        lifecycleScope.launch { container.userPreferencesRepository.setWrapLines(wrap) }
                    },
                    onSetShowLineNumbers = { show ->
                        lifecycleScope.launch { container.userPreferencesRepository.setShowLineNumbers(show) }
                    }
                )
            }

            FileWiseTheme(
                darkTheme = isDarkTheme,
                dynamicColor = userPrefs.dynamicColor
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    val session = activeSession
                    var forcePayloadText by rememberSaveable(session.id) { mutableStateOf(false) }
                    val openDocContract = remember { ActivityResultContracts.OpenDocument() }
                    val reopenPicker = rememberLauncherForActivityResult(
                        contract = openDocContract
                    ) { picked: Uri? ->
                        if (picked != null) {
                            takePersistableUriPermissionBestEffort(contentResolver, picked)
                            switchSession(ViewerSession(id = nextSessionId++, uri = picked, payload = null))
                        }
                    }

                    when {
                        session.payload != null && session.payload.isJson && !forcePayloadText -> {
                            LaunchedEffect(session.id) { systemBarsDarkOverride = null }
                            val factory = remember(session.id, container) {
                                JsonViewerViewModel.provideFactory(
                                    uri = null,
                                    initialRawJson = session.payload.content,
                                    fileRepository = container.fileRepository,
                                    dispatchers = container.dispatchers,
                                    initialTitle = session.payload.title,
                                    limits = container.limits
                                )
                            }
                            val vm: JsonViewerViewModel = viewModel(
                                key = "json_session_${session.id}",
                                factory = factory
                            )
                            RenderJsonViewerState(
                                uiState = vm.uiState.collectAsStateWithLifecycle().value,
                                vm = vm,
                                editorFontSizeSp = userPrefs.editorFontSizeSp,
                                wrapLines = userPrefs.wrapLines,
                                showLineNumbers = userPrefs.showLineNumbers,
                                displayCallbacks = displayCallbacks,
                                onBack = { finish() },
                                onViewAsText = { forcePayloadText = true },
                                formatting = userPrefs.formatting,
                                errorTitle = session.payload.title
                            )
                        }
                        session.payload != null -> {
                            LaunchedEffect(session.id) { systemBarsDarkOverride = null }
                            val factory = remember(session.id, container) {
                                TextViewerViewModel.provideFactory(
                                    uri = null,
                                    initialText = session.payload.content,
                                    initialTitle = session.payload.title,
                                    fileRepository = container.fileRepository,
                                    dispatchers = container.dispatchers,
                                    limits = container.limits,
                                    charsetDetector = container.charsetDetector
                                )
                            }
                            val vm: TextViewerViewModel = viewModel(
                                key = "text_session_${session.id}",
                                factory = factory
                            )
                            RenderTextViewerState(
                                uiState = vm.uiState.collectAsStateWithLifecycle().value,
                                vm = vm,
                                editorFontSizeSp = userPrefs.editorFontSizeSp,
                                wrapLines = userPrefs.wrapLines,
                                showLineNumbers = userPrefs.showLineNumbers,
                                displayCallbacks = displayCallbacks,
                                onBack = { finish() },
                                formatting = userPrefs.formatting,
                                errorTitle = session.payload.title
                            )
                        }
                        session.uri != null -> {
                            ViewerUriHost(
                                uri = session.uri,
                                sessionKey = "uri_session_${session.id}",
                                editorFontSizeSp = userPrefs.editorFontSizeSp,
                                wrapLines = userPrefs.wrapLines,
                                showLineNumbers = userPrefs.showLineNumbers,
                                displayCallbacks = displayCallbacks,
                                onBack = { finish() },
                                onSystemBarsDarkOverride = { systemBarsDarkOverride = it },
                                formatting = userPrefs.formatting
                            )
                        }
                        else -> {
                            LaunchedEffect(session.id) { systemBarsDarkOverride = null }
                            Column(
                                modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(stringResource(R.string.err_no_file_selected))
                                Spacer(Modifier.padding(8.dp))
                                Button(onClick = { reopenPicker.launch(arrayOf("*/*")) }) {
                                    Text(stringResource(R.string.home_open_file))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newSession = resolveSessionFromIntent(intent, sessionId = nextSessionId++)
        switchSession(newSession)
    }

    /**
     * 切换文档会话：先清空 ViewModelStore 立即释放旧文档 AST/Bitmap/文本内存，
     * 再写入新的会话并驱动 Compose 按新 key 创建全新 ViewModel。
     */
    private fun switchSession(newSession: ViewerSession) {
        viewModelStore.clear()
        val sessionVm = ViewModelProvider(this)[ViewerSessionViewModel::class.java]
        sessionVm.session = newSession
        sessionVm.initialized = true
        activeSession = newSession
    }

    private fun resolveSessionFromIntent(intent: Intent?, sessionId: Int): ViewerSession {
        val targetUri = extractTargetUri(intent)
        if (targetUri != null) {
            return ViewerSession(id = sessionId, uri = targetUri, payload = null)
        }
        val payload = sharedTextPayload(intent) ?: SamplePayloadHolder.consume()
        return ViewerSession(id = sessionId, uri = null, payload = payload)
    }

    private fun sharedTextPayload(intent: Intent?): SamplePayloadHolder.SamplePayload? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val hasStream = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Parcelable::class.java) != null
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<Parcelable>(Intent.EXTRA_STREAM) != null
        }
        if (hasStream) return null
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (text.isNullOrBlank()) return null
        val title = intent.getCharSequenceExtra(Intent.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }
            ?: intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.takeIf { it.isNotBlank() }
            ?: getString(R.string.shared_text_title)
        return SamplePayloadHolder.SamplePayload(title, text, SamplePayloadHolder.isJsonLike(text))
    }

    private fun extractTargetUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return runCatching {
            when (intent.action) {
                Intent.ACTION_SEND -> {
                    if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Parcelable>(Intent.EXTRA_STREAM) as? Uri
                    }
                }
                else -> intent.data
            }
        }.getOrNull()
    }
}
