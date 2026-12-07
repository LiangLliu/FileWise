package com.lianglliu.filewise

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lianglliu.filewise.core.data.recent.RecentFilesRepository
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.components.FwBasicTextField
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.core.model.RecentFileItem
import com.lianglliu.filewise.core.model.ViewerType
import com.lianglliu.filewise.feature.recent.RecentScreen
import com.lianglliu.filewise.feature.recent.RecentViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainHomeScreen(
    recentViewModel: RecentViewModel,
    recentFilesRepository: RecentFilesRepository,
    limits: Limits,
    homeGuideDismissed: Boolean,
    onDismissHomeGuide: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUri: (Uri) -> Unit,
    onOpenSample: (name: String, content: String, isJson: Boolean) -> Unit
) {
    val context = LocalContext.current
    val appContentResolver = remember(context) { context.applicationContext.contentResolver }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val recentFilesState by recentViewModel.recentFilesState.collectAsStateWithLifecycle()
    val isRecentLoading = recentFilesState == null
    val recentFiles = recentFilesState.orEmpty()
    val pendingUndoUris = remember { mutableSetOf<String>() }

    val clipboardEmptyMsg = stringResource(R.string.toast_clipboard_empty)
    val clipboardTitle = stringResource(R.string.clipboard_title)
    val sampleLogContent = stringResource(R.string.sample_log_content)
    val undoLabel = stringResource(R.string.action_undo)

    var searchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilterName by rememberSaveable { mutableStateOf<String?>(null) }

    val selectedFilter = selectedFilterName?.let { runCatching { ViewerType.valueOf(it) }.getOrNull() }
    val availableTypes = remember(recentFiles) { recentFiles.map { it.viewerType }.distinct() }
    val effectiveFilter = if (selectedFilter != null && selectedFilter in availableTypes) selectedFilter else null

    val filteredFiles = remember(recentFiles, effectiveFilter, searchQuery) {
        recentFiles.filter { item ->
            val typeOk = effectiveFilter == null || item.viewerType == effectiveFilter
            val queryOk = searchQuery.isBlank() || item.displayName.contains(searchQuery.trim(), ignoreCase = true)
            typeOk && queryOk
        }
    }

    val listState = rememberLazyListState()
    val fabExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 36 }
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    LaunchedEffect(recentFiles.isEmpty()) {
        if (recentFiles.isEmpty() && searchActive) {
            searchActive = false
            searchQuery = ""
        }
    }

    LaunchedEffect(searchActive) {
        if (!searchActive) {
            scrollBehavior.state.heightOffset = 0f
        }
    }

    BackHandler(enabled = searchActive) {
        searchActive = false
        searchQuery = ""
    }

    val openDocContract = remember { ActivityResultContracts.OpenDocument() }
    val openFileLauncher = rememberLauncherForActivityResult(
        contract = openDocContract
    ) { uri: Uri? ->
        if (uri != null) onOpenUri(uri)
    }

    val handlePasteClipboard: () -> Unit = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = runCatching {
            val clip = clipboard?.primaryClip
            if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.toString() else null
        }.getOrNull()
        if (text.isNullOrBlank()) {
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(clipboardEmptyMsg)
            }
        } else {
            val hardMax = maxOf(limits.jsonTreeMax, limits.textFullLoadMax)
            val approxBytes = text.length.toLong() * 2L
            if (approxBytes > hardMax) {
                val msg = resources.getString(R.string.toast_clipboard_too_large, formatBytes(hardMax))
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(msg)
                }
            } else {
                val isJson = SamplePayloadHolder.isJsonLike(text)
                val cap = if (isJson) limits.jsonTreeMax else limits.textFullLoadMax
                if (approxBytes > cap) {
                    val msg = resources.getString(R.string.toast_clipboard_too_large, formatBytes(cap))
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(msg)
                    }
                } else {
                    onOpenSample(clipboardTitle, text, isJson)
                }
            }
        }
    }

    val handleRemoveWithUndo: (RecentFileItem) -> Unit = { item ->
        if (pendingUndoUris.add(item.uriString)) {
            val removeJob = recentViewModel.removeRecent(item.uriString)
            scope.launch {
                var undone = false
                try {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.snackbar_recent_removed, item.displayName.bidiIsolate()),
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        undone = true
                        recentViewModel.restoreRecent(item)
                    }
                } finally {
                    pendingUndoUris.remove(item.uriString)
                    if (!undone) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            try {
                                removeJob.join()
                            } catch (_: Throwable) {
                            }
                            val stillPresent = runCatching {
                                recentFilesRepository.recentFiles.first().any { it.uriString == item.uriString }
                            }.getOrDefault(true)
                            if (!stillPresent && item.uriString !in pendingUndoUris) {
                                releasePersistableUriPermissionBestEffort(appContentResolver, item.uriString.toUri())
                            }
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = if (searchActive) Modifier else Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (searchActive) {
                HomeSearchTopBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onClose = {
                        searchActive = false
                        searchQuery = ""
                    }
                )
            } else {
                MediumTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        if (recentFiles.isNotEmpty()) {
                            IconButton(onClick = { searchActive = true }) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = stringResource(R.string.home_search_recent)
                                )
                            }
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = stringResource(R.string.action_settings)
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { openFileLauncher.launch(arrayOf("*/*")) },
                expanded = fabExpanded,
                icon = { Icon(FwIcons.FolderOpen, contentDescription = null) },
                text = { Text(stringResource(R.string.home_open_file)) }
            )
        }
    ) { innerPadding ->
        RecentScreen(
            recentFiles = filteredFiles,
            hasAnyFiles = recentFiles.isNotEmpty(),
            isLoading = isRecentLoading,
            listState = listState,
            showDefaultOpenerGuide = !homeGuideDismissed,
            onDismissGuide = onDismissHomeGuide,
            onOpenSampleJson = { onOpenSample("sample.json", SAMPLE_JSON, true) },
            onOpenSampleLog = { onOpenSample("sample.log", sampleLogContent, false) },
            onOpenFile = { item -> onOpenUri(item.uriString.toUri()) },
            onRemoveFile = handleRemoveWithUndo,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            headerContent = {
                item(key = "clipboard_quick_bar") {
                    ClipboardQuickBar(onClick = handlePasteClipboard)
                }

                if (recentFiles.isNotEmpty() && availableTypes.size > 1) {
                    item(key = "recent_filter_chips") {
                        RecentTypeFilterRow(
                            availableTypes = availableTypes,
                            selectedType = effectiveFilter,
                            onSelectType = { selectedFilterName = it?.name }
                        )
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeSearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_close_search)
                )
            }
        },
        title = {
            FwBasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                placeholder = stringResource(R.string.home_search_recent),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        },
        actions = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_clear_search)
                    )
                }
            }
        }
    )
}

@Composable
private fun ClipboardQuickBar(onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = FwIcons.ContentPaste,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_paste_clipboard),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.home_paste_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun RecentTypeFilterRow(
    availableTypes: List<ViewerType>,
    selectedType: ViewerType?,
    onSelectType: (ViewerType?) -> Unit
) {
    val orderedTypes = remember(availableTypes) {
        listOf(ViewerType.JSON, ViewerType.TEXT, ViewerType.IMAGE, ViewerType.HEX).filter { it in availableTypes }
    }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        item(key = "filter_all") {
            FilterChip(
                selected = selectedType == null,
                onClick = { onSelectType(null) },
                label = { Text(stringResource(R.string.recent_filter_all)) }
            )
        }
        items(orderedTypes, key = { it.name }) { type ->
            val labelRes = when (type) {
                ViewerType.JSON -> R.string.recent_filter_json
                ViewerType.TEXT -> R.string.recent_filter_text
                ViewerType.IMAGE -> R.string.recent_filter_image
                ViewerType.HEX -> R.string.recent_filter_hex
            }
            FilterChip(
                selected = selectedType == type,
                onClick = { onSelectType(if (selectedType == type) null else type) },
                label = { Text(stringResource(labelRes)) }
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
