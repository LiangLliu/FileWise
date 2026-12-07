package com.lianglliu.filewise

import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.feature.recent.RecentScreen
import com.lianglliu.filewise.feature.recent.RecentViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainHomeScreen(
    recentViewModel: RecentViewModel,
    limits: Limits,
    onOpenSettings: () -> Unit,
    onOpenUri: (Uri) -> Unit,
    onOpenSample: (name: String, content: String, isJson: Boolean) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val recentFiles by recentViewModel.recentFiles.collectAsStateWithLifecycle(emptyList())
    val isRecentLoading by recentViewModel.isLoading.collectAsStateWithLifecycle(true)
    val clipboardEmptyToast = stringResource(R.string.toast_clipboard_empty)
    val clipboardTitle = stringResource(R.string.clipboard_title)

    val openDocContract = remember { ActivityResultContracts.OpenDocument() }
    val openFileLauncher = rememberLauncherForActivityResult(
        contract = openDocContract
    ) { uri: Uri? ->
        if (uri != null) onOpenUri(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.action_settings))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = runCatching { clipboard.primaryClip }.getOrNull()
                        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.toString() else null
                        if (text.isNullOrBlank()) {
                            Toast.makeText(context, clipboardEmptyToast, Toast.LENGTH_SHORT).show()
                        } else {
                            val isJson = SamplePayloadHolder.isJsonLike(text)
                            val cap = if (isJson) limits.jsonTreeMax else limits.textFullLoadMax
                            if (text.length.toLong() * 2L > cap) {
                                val msg = resources.getString(R.string.toast_clipboard_too_large, formatBytes(cap))
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            } else {
                                onOpenSample(clipboardTitle, text, isJson)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(FwIcons.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.home_paste_clipboard),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = { openFileLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(FwIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.home_open_file),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val sampleLogContent = stringResource(R.string.sample_log_content)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SuggestionChip(
                    onClick = {
                        onOpenSample("sample.json", SAMPLE_JSON, true)
                    },
                    label = { Text(stringResource(R.string.sample_json_title)) }
                )
                SuggestionChip(
                    onClick = {
                        onOpenSample("sample.log", sampleLogContent, false)
                    },
                    label = { Text(stringResource(R.string.sample_log_title)) }
                )
            }

            var guideDismissed by rememberSaveable { mutableStateOf(false) }
            if (!guideDismissed) {
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = stringResource(R.string.guide_set_default_title),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { guideDismissed = true }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.action_dismiss),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.guide_set_default_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            Text(
                text = stringResource(R.string.recent_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            RecentScreen(
                recentFiles = recentFiles,
                isLoading = isRecentLoading,
                onOpenFile = { item -> onOpenUri(item.uriString.toUri()) },
                onRemoveFile = { item ->
                    releasePersistableUriPermissionBestEffort(context.contentResolver, item.uriString.toUri())
                    recentViewModel.removeRecent(item.uriString)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private const val SAMPLE_JSON = """{
  "appName": "FileWise",
  "version": "1.0.0",
  "offline": true,
  "features": ["JSON Tree", "Fast Startup", "Zero Permissions"]
}"""
