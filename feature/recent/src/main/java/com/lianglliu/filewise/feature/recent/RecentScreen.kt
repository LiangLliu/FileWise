package com.lianglliu.filewise.feature.recent

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.components.FwCardDivider
import com.lianglliu.filewise.core.designsystem.components.FwFileTypeBadge
import com.lianglliu.filewise.core.designsystem.components.FwGroupedCard
import com.lianglliu.filewise.core.designsystem.components.resolveFileBadgeCategory
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import com.lianglliu.filewise.core.model.RecentFileItem
import com.lianglliu.filewise.core.model.ViewerType
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class TimeBucket {
    TODAY,
    YESTERDAY,
    EARLIER
}

/**
 * 最近文件列表视图：
 * - 单一可滚动 LazyColumn，承载顶部头部插槽（剪贴板入口、筛选芯片）与时间分组卡片；
 * - 按「今天 / 昨天 / 更早」分组，每行提供语义化角标、类型/大小/相对时间、左滑移除与溢出菜单；
 * - 首次空态展示示例文件芯片与可持久化关闭的默认打开方式指引。
 */
@Composable
fun RecentScreen(
    recentFiles: List<RecentFileItem>,
    onOpenFile: (RecentFileItem) -> Unit,
    onRemoveFile: (RecentFileItem) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    hasAnyFiles: Boolean = recentFiles.isNotEmpty(),
    listState: LazyListState = rememberLazyListState(),
    showDefaultOpenerGuide: Boolean = false,
    onDismissGuide: () -> Unit = {},
    onOpenSampleJson: () -> Unit = {},
    onOpenSampleLog: () -> Unit = {},
    headerContent: LazyListScope.() -> Unit = {}
) {
    val nowMillis = remember(recentFiles) { System.currentTimeMillis() }
    val todayStart = remember(nowMillis) { startOfDayMillis(nowMillis, daysAgo = 0) }
    val grouped = remember(recentFiles, nowMillis) {
        groupRecentByTime(recentFiles, nowMillis)
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
        ) {
            headerContent()

            when {
                isLoading -> {
                    item(key = "loading_spacer") {
                        Spacer(Modifier.height(120.dp))
                    }
                }
                !hasAnyFiles -> {
                    item(key = "empty_workbench") {
                        RecentEmptyWorkbench(
                            showDefaultOpenerGuide = showDefaultOpenerGuide,
                            onDismissGuide = onDismissGuide,
                            onOpenSampleJson = onOpenSampleJson,
                            onOpenSampleLog = onOpenSampleLog
                        )
                    }
                }
                recentFiles.isEmpty() -> {
                    item(key = "filter_empty") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.recent_search_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                else -> {
                    grouped.forEach { (bucket, itemsInBucket) ->
                        item(key = "bucket_header_${bucket.name}") {
                            val titleRes = when (bucket) {
                                TimeBucket.TODAY -> R.string.recent_bucket_today
                                TimeBucket.YESTERDAY -> R.string.recent_bucket_yesterday
                                TimeBucket.EARLIER -> R.string.recent_bucket_earlier
                            }
                            Text(
                                text = stringResource(titleRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(start = 4.dp, top = 4.dp)
                                    .semantics { heading() }
                            )
                        }
                        item(key = "bucket_card_${bucket.name}") {
                            FwGroupedCard {
                                itemsInBucket.forEachIndexed { index, item ->
                                    key(item.uriString) {
                                        if (index > 0) {
                                            FwCardDivider(insetStart = true)
                                        }
                                        SwipeableRecentFileRow(
                                            item = item,
                                            nowMillis = nowMillis,
                                            todayStart = todayStart,
                                            onClick = { onOpenFile(item) },
                                            onRemove = { onRemoveFile(item) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentEmptyWorkbench(
    showDefaultOpenerGuide: Boolean,
    onDismissGuide: () -> Unit,
    onOpenSampleJson: () -> Unit,
    onOpenSampleLog: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = FwIcons.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.recent_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.recent_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.home_samples_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SuggestionChip(
                    onClick = onOpenSampleJson,
                    icon = {
                        Icon(
                            imageVector = FwIcons.DataObject,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.sample_json_title)) }
                )
                SuggestionChip(
                    onClick = onOpenSampleLog,
                    icon = {
                        Icon(
                            imageVector = FwIcons.Description,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.sample_log_title)) }
                )
            }
        }

        if (showDefaultOpenerGuide) {
            Spacer(Modifier.height(4.dp))
            FwGroupedCard {
                Column(
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 6.dp, bottom = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = FwIcons.HelpOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.guide_set_default_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissGuide) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.action_dismiss),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.guide_set_default_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 10.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableRecentFileRow(
    item: RecentFileItem,
    nowMillis: Long,
    todayStart: Long,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val positionalThreshold = SwipeToDismissBoxDefaults.positionalThreshold
    val dismissState = remember(item.uriString) {
        SwipeToDismissBoxState(
            initialValue = SwipeToDismissBoxValue.Settled,
            positionalThreshold = positionalThreshold
        )
    }
    var dismissed by remember(item.uriString) { mutableStateOf(false) }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        onDismiss = { direction ->
            if (!dismissed && direction == SwipeToDismissBoxValue.EndToStart) {
                dismissed = true
                onRemove()
            }
        },
        backgroundContent = {
            val bgColor by animateColorAsState(
                targetValue = if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    Color.Transparent
                },
                label = "SwipeDeleteBg"
            )
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgColor)
                    .padding(end = 20.dp)
            ) {
                if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                    Icon(
                        imageVector = FwIcons.DeleteOutline,
                        contentDescription = stringResource(R.string.action_remove, item.displayName.bidiIsolate()),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    ) {
        RecentFileRowContent(
            item = item,
            nowMillis = nowMillis,
            todayStart = todayStart,
            onClick = onClick,
            onRemove = onRemove
        )
    }
}

@Composable
private fun RecentFileRowContent(
    item: RecentFileItem,
    nowMillis: Long,
    todayStart: Long,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val category = remember(item.displayName, item.viewerType) {
        resolveFileBadgeCategory(
            displayName = item.displayName,
            isJson = item.viewerType == ViewerType.JSON,
            isImage = item.viewerType == ViewerType.IMAGE,
            isHex = item.viewerType == ViewerType.HEX
        )
    }
    val typeBadgeLabel = remember(item.displayName, item.viewerType) {
        val ext = item.displayName.substringAfterLast('.', "")
            .takeIf { it.isNotBlank() && it.length <= 6 && item.displayName.contains('.') }
            ?.uppercase(Locale.ROOT)
        ext ?: item.viewerType.name
    }
    val relativeTime = formatRelativeTimestamp(item.timestamp, nowMillis, todayStart)
    val metaLine = remember(typeBadgeLabel, item.sizeBytes, relativeTime) {
        buildList {
            add(typeBadgeLabel)
            if (item.sizeBytes > 0L) add(formatBytes(item.sizeBytes))
            if (relativeTime.isNotEmpty()) add(relativeTime)
        }.joinToString(" · ")
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
        ) {
            FwFileTypeBadge(category = category)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName.bidiIsolate(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.action_more),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_open)) },
                        leadingIcon = { Icon(FwIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuExpanded = false
                            onClick()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.action_remove_short),
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = FwIcons.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        }
                    )
                }
            }
        }
    }
}

private fun groupRecentByTime(
    items: List<RecentFileItem>,
    nowMillis: Long
): List<Pair<TimeBucket, List<RecentFileItem>>> {
    val todayStart = startOfDayMillis(nowMillis, daysAgo = 0)
    val yesterdayStart = startOfDayMillis(nowMillis, daysAgo = 1)

    val today = mutableListOf<RecentFileItem>()
    val yesterday = mutableListOf<RecentFileItem>()
    val earlier = mutableListOf<RecentFileItem>()

    for (item in items) {
        when {
            item.timestamp >= todayStart -> today.add(item)
            item.timestamp >= yesterdayStart -> yesterday.add(item)
            else -> earlier.add(item)
        }
    }

    return buildList {
        if (today.isNotEmpty()) add(TimeBucket.TODAY to today)
        if (yesterday.isNotEmpty()) add(TimeBucket.YESTERDAY to yesterday)
        if (earlier.isNotEmpty()) add(TimeBucket.EARLIER to earlier)
    }
}

private fun startOfDayMillis(nowMillis: Long, daysAgo: Int): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (daysAgo > 0) add(Calendar.DAY_OF_YEAR, -daysAgo)
    }
    return cal.timeInMillis
}

@Composable
private fun formatRelativeTimestamp(timestamp: Long, nowMillis: Long, todayStart: Long): String {
    if (timestamp <= 0L) return ""
    val diffMs = (nowMillis - timestamp).coerceAtLeast(0L)
    val minutes = (diffMs / 60_000L).toInt()
    val hours = (diffMs / 3_600_000L).toInt()

    return when {
        minutes < 1 -> stringResource(R.string.recent_time_just_now)
        minutes < 60 -> pluralStringResource(R.plurals.recent_time_minutes_ago, minutes, minutes)
        timestamp >= todayStart -> pluralStringResource(R.plurals.recent_time_hours_ago, hours.coerceAtLeast(1), hours.coerceAtLeast(1))
        else -> remember(timestamp) {
            DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(timestamp))
        }
    }
}
