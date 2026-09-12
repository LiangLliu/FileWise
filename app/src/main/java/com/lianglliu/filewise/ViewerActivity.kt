package com.lianglliu.filewise

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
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
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.theme.FileWiseTheme
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import com.lianglliu.filewise.feature.viewer.json.JsonViewerViewModel
import com.lianglliu.filewise.feature.viewer.text.TextViewerViewModel

class SamplePayloadViewModel : androidx.lifecycle.ViewModel() {
    var payload: SamplePayloadHolder.SamplePayload? = null
}

class ViewerActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val payloadVm = androidx.lifecycle.ViewModelProvider(this)[SamplePayloadViewModel::class.java]
        if (payloadVm.payload == null) {
            payloadVm.payload = SamplePayloadHolder.consume()
        }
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

            FileWiseTheme(darkTheme = isDarkTheme) {
                val payload = payloadVm.payload
                val targetUri = remember { extractTargetUri(intent) }
                // “无文件”态的操作出路：就地重新选取文件
                val reopenPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { picked: Uri? ->
                    if (picked != null) {
                        try {
                            contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        } catch (_: Throwable) {}
                        startActivity(
                            Intent(this@ViewerActivity, ViewerActivity::class.java).apply {
                                action = Intent.ACTION_VIEW
                                data = picked
                            }
                        )
                    }
                }
                when {
                    payload != null && payload.isJson -> {
                        val vm: JsonViewerViewModel = viewModel(
                            factory = JsonViewerViewModel.provideFactory(
                                uri = null,
                                initialRawJson = payload.content,
                                fileRepository = container.fileRepository,
                                dispatchers = container.dispatchers,
                                initialTitle = payload.title
                            )
                        )
                        RenderJsonViewerState(
                            uiState = vm.uiState.collectAsStateWithLifecycle().value,
                            vm = vm,
                            tabSize = userPrefs.tabSize,
                            onBack = { finish() },
                            formatting = userPrefs.formatting
                        )
                    }
                    payload != null -> {
                        val vm: TextViewerViewModel = viewModel(
                            factory = TextViewerViewModel.provideFactory(
                                uri = null,
                                initialText = payload.content,
                                initialTitle = payload.title,
                                fileRepository = container.fileRepository,
                                dispatchers = container.dispatchers,
                                limits = container.limits,
                                charsetDetector = container.charsetDetector
                            )
                        )
                        RenderTextViewerState(
                            uiState = vm.uiState.collectAsStateWithLifecycle().value,
                            vm = vm,
                            wrapLines = userPrefs.wrapLines,
                            showLineNumbers = userPrefs.showLineNumbers,
                            onBack = { finish() },
                            formatting = userPrefs.formatting
                        )
                    }
                    targetUri != null -> {
                        ViewerUriHost(
                            uri = targetUri,
                            wrapLines = userPrefs.wrapLines,
                            showLineNumbers = userPrefs.showLineNumbers,
                            tabSize = userPrefs.tabSize,
                            onBack = { finish() },
                            formatting = userPrefs.formatting
                        )
                    }
                    else -> {
                        // 进程死亡丢失示例载荷等场景：给出明确出路而非死胡同
                        Column(
                            modifier = Modifier.fillMaxSize(),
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

    private fun extractTargetUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> intent.data
        }
    }
}
