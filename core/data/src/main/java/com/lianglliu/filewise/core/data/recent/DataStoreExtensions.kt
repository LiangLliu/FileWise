package com.lianglliu.filewise.core.data.recent

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore

val Context.fileWiseDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "filewise_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)
