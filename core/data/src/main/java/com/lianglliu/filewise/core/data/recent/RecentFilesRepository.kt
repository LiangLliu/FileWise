package com.lianglliu.filewise.core.data.recent

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.lianglliu.filewise.core.common.DefaultDispatcherProvider
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.core.model.RecentFileItem
import com.lianglliu.filewise.core.model.ViewerType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

interface RecentFilesRepository {
    val recentFiles: Flow<List<RecentFileItem>>
    suspend fun addRecent(item: RecentFileItem)
    suspend fun restoreRecent(item: RecentFileItem) = addRecent(item)
    suspend fun removeRecent(uriString: String)
    suspend fun clearAll()
}

class DefaultRecentFilesRepository(
    private val dataStore: DataStore<Preferences>,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider()
) : RecentFilesRepository {

    override val recentFiles: Flow<List<RecentFileItem>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val raw = preferences[KEY_RECENT_DATA] ?: return@map emptyList()
            parseRecentItems(raw)
        }
        .flowOn(dispatchers.io)

    override suspend fun addRecent(item: RecentFileItem): Unit = withContext(dispatchers.io) {
        try {
            dataStore.edit { preferences ->
                val current = parseRecentItems(preferences[KEY_RECENT_DATA] ?: "")
                val updated = current.filterNot { it.uriString == item.uriString }.toMutableList()
                updated.add(0, item)
                val trimmed = if (updated.size > Limits.RECENT_MAX) updated.subList(0, Limits.RECENT_MAX) else updated
                preferences[KEY_RECENT_DATA] = serializeRecentItems(trimmed)
            }
        } catch (_: IOException) {
            // 磁盘满等瞬态 IO 异常不令主流程崩溃
        }
    }

    override suspend fun restoreRecent(item: RecentFileItem): Unit = withContext(dispatchers.io) {
        try {
            dataStore.edit { preferences ->
                val current = parseRecentItems(preferences[KEY_RECENT_DATA] ?: "")
                val updated = current.filterNot { it.uriString == item.uriString }.toMutableList()
                val insertIndex = updated.indexOfFirst { it.timestamp < item.timestamp }
                    .let { if (it == -1) updated.size else it }
                updated.add(insertIndex, item)
                val trimmed = if (updated.size > Limits.RECENT_MAX) updated.subList(0, Limits.RECENT_MAX) else updated
                preferences[KEY_RECENT_DATA] = serializeRecentItems(trimmed)
            }
        } catch (_: IOException) {
        }
    }

    override suspend fun removeRecent(uriString: String): Unit = withContext(dispatchers.io) {
        try {
            dataStore.edit { preferences ->
                val current = parseRecentItems(preferences[KEY_RECENT_DATA] ?: "")
                val updated = current.filterNot { it.uriString == uriString }
                preferences[KEY_RECENT_DATA] = serializeRecentItems(updated)
            }
        } catch (_: IOException) {
        }
    }

    override suspend fun clearAll(): Unit = withContext(dispatchers.io) {
        try {
            dataStore.edit { preferences ->
                preferences.remove(KEY_RECENT_DATA)
            }
        } catch (_: IOException) {
        }
    }

    private fun parseRecentItems(raw: String): List<RecentFileItem> {
        if (raw.isBlank()) return emptyList()
        val list = mutableListOf<RecentFileItem>()
        for (line in raw.split("\n")) {
            if (line.isBlank()) continue
            val parts = line.split("\t")
            if (parts.size >= 5) {
                val uri = unescapeField(parts[0])
                if (uri.isEmpty()) continue
                val name = unescapeField(parts[1])
                val size = parts[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val type = try { ViewerType.valueOf(parts[3]) } catch (_: IllegalArgumentException) { ViewerType.TEXT }
                val time = parts[4].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                list.add(RecentFileItem(uri, name, size, type, time))
            }
        }
        return list
    }

    private fun serializeRecentItems(list: List<RecentFileItem>): String {
        val sb = StringBuilder()
        for (item in list) {
            sb.append(escapeField(item.uriString)).append("\t")
            sb.append(escapeField(item.displayName)).append("\t")
            sb.append(item.sizeBytes).append("\t")
            sb.append(item.viewerType.name).append("\t")
            sb.append(item.timestamp).append("\n")
        }
        return sb.toString()
    }

    /** 无损转义 `\`, `\t`, `\r`, `\n`，避免破坏 URI 导致去重失效。 */
    private fun escapeField(value: String): String {
        val sb = StringBuilder(value.length)
        for (c in value) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '\t' -> sb.append("\\t")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun unescapeField(value: String): String {
        if (!value.contains('\\')) return value
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> sb.append('\\')
                    't' -> sb.append('\t')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    else -> { sb.append('\\').append(value[i + 1]) }
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    companion object {
        private val KEY_RECENT_DATA = stringPreferencesKey("recent_items_tsv")
    }
}

fun createRecentFilesRepository(
    context: android.content.Context,
    dispatchers: DispatcherProvider = DefaultDispatcherProvider()
): RecentFilesRepository = DefaultRecentFilesRepository(context.fileWiseDataStore, dispatchers)
