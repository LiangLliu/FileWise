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
        dataStore.edit { preferences ->
            val current = parseRecentItems(preferences[KEY_RECENT_DATA] ?: "")
            val updated = current.filterNot { it.uriString == item.uriString }.toMutableList()
            updated.add(0, item)
            val trimmed = if (updated.size > Limits.RECENT_MAX) updated.subList(0, Limits.RECENT_MAX) else updated
            preferences[KEY_RECENT_DATA] = serializeRecentItems(trimmed)
        }
    }

    override suspend fun removeRecent(uriString: String): Unit = withContext(dispatchers.io) {
        dataStore.edit { preferences ->
            val current = parseRecentItems(preferences[KEY_RECENT_DATA] ?: "")
            val updated = current.filterNot { it.uriString == uriString }
            preferences[KEY_RECENT_DATA] = serializeRecentItems(updated)
        }
    }

    override suspend fun clearAll(): Unit = withContext(dispatchers.io) {
        dataStore.edit { preferences ->
            preferences.remove(KEY_RECENT_DATA)
        }
    }

    private fun parseRecentItems(raw: String): List<RecentFileItem> {
        if (raw.isBlank()) return emptyList()
        val list = mutableListOf<RecentFileItem>()
        for (line in raw.split("\n")) {
            if (line.isBlank()) continue
            val parts = line.split("\t")
            if (parts.size >= 5) {
                val uri = parts[0]
                val name = parts[1]
                val size = parts[2].toLongOrNull() ?: 0L
                val type = try { ViewerType.valueOf(parts[3]) } catch (_: Throwable) { ViewerType.TEXT }
                val time = parts[4].toLongOrNull() ?: 0L
                list.add(RecentFileItem(uri, name, size, type, time))
            }
        }
        return list
    }

    private fun serializeRecentItems(list: List<RecentFileItem>): String {
        val sb = StringBuilder()
        for (item in list) {
            sb.append(item.uriString.replace("\t", " ").replace("\n", " ")).append("\t")
            sb.append(item.displayName.replace("\t", " ").replace("\n", " ")).append("\t")
            sb.append(item.sizeBytes).append("\t")
            sb.append(item.viewerType.name).append("\t")
            sb.append(item.timestamp).append("\n")
        }
        return sb.toString()
    }

    companion object {
        private val KEY_RECENT_DATA = stringPreferencesKey("recent_items_tsv")
    }
}


fun createRecentFilesRepository(
    context: android.content.Context,
    dispatchers: com.lianglliu.filewise.core.common.DispatcherProvider = com.lianglliu.filewise.core.common.DefaultDispatcherProvider()
): RecentFilesRepository = DefaultRecentFilesRepository(context.fileWiseDataStore, dispatchers)
