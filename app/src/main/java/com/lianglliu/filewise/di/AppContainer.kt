package com.lianglliu.filewise.di

import android.content.Context
import com.lianglliu.filewise.core.common.DefaultDispatcherProvider
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.data.file.ContentResolverFileDataSource
import com.lianglliu.filewise.core.data.file.DefaultFileRepository
import com.lianglliu.filewise.core.data.file.FileDataSource
import com.lianglliu.filewise.core.data.file.FileRepository
import com.lianglliu.filewise.core.data.recent.RecentFilesRepository
import com.lianglliu.filewise.core.data.recent.createRecentFilesRepository
import com.lianglliu.filewise.core.data.settings.UserPreferencesRepository
import com.lianglliu.filewise.core.data.settings.createUserPreferencesRepository
import com.lianglliu.filewise.core.domain.charset.CharsetDetector
import com.lianglliu.filewise.core.domain.charset.HeuristicCharsetDetector
import com.lianglliu.filewise.core.domain.filetype.FileTypeResolver
import com.lianglliu.filewise.core.model.Limits

interface AppContainer {
    val dispatchers: DispatcherProvider
    val limits: Limits
    val fileDataSource: FileDataSource
    val fileRepository: FileRepository
    val fileTypeResolver: FileTypeResolver
    val charsetDetector: CharsetDetector
    val recentFilesRepository: RecentFilesRepository
    val userPreferencesRepository: UserPreferencesRepository
}

class DefaultAppContainer(
    private val appContext: Context,
    override val limits: Limits = Limits.DEFAULT
) : AppContainer {

    override val dispatchers: DispatcherProvider by lazy { DefaultDispatcherProvider() }

    override val fileDataSource: FileDataSource by lazy {
        ContentResolverFileDataSource(
            contentResolver = appContext.contentResolver,
            appDataDir = appContext.dataDir
        )
    }

    override val fileTypeResolver: FileTypeResolver by lazy { FileTypeResolver() }
    override val charsetDetector: CharsetDetector by lazy { HeuristicCharsetDetector() }

    override val fileRepository: FileRepository by lazy {
        DefaultFileRepository(
            dataSource = fileDataSource,
            fileTypeResolver = fileTypeResolver,
            dispatchers = dispatchers
        )
    }

    override val recentFilesRepository: RecentFilesRepository by lazy {
        createRecentFilesRepository(appContext, dispatchers)
    }

    override val userPreferencesRepository: UserPreferencesRepository by lazy {
        createUserPreferencesRepository(appContext, dispatchers)
    }
}
