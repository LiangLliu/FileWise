package com.lianglliu.filewise.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.data.recent.DefaultRecentFilesRepository
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.core.model.RecentFileItem
import com.lianglliu.filewise.core.model.ViewerType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class RecentFilesRepositoryTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    private fun createRepo(scope: TestScope, dispatcher: CoroutineDispatcher): DefaultRecentFilesRepository {
        val file = tmpFolder.newFile("recent_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        val dispatchers = object : DispatcherProvider {
            override val default = dispatcher
            override val io = dispatcher
            override val main = dispatcher
        }
        return DefaultRecentFilesRepository(dataStore, dispatchers)
    }

    @Test
    fun specialCharactersInUriAndName_roundTripLosslesslyAndDeduplicate() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepo(this, dispatcher)

        val trickyUri = "content://provider/doc/a\tb\\c\nd\re"
        val trickyName = "report\t2026\\v1\nfinal.json"
        val item1 = RecentFileItem(trickyUri, trickyName, 128L, ViewerType.JSON, 1000L)
        repo.addRecent(item1)

        val loaded = repo.recentFiles.first()
        assertEquals(1, loaded.size)
        assertEquals(trickyUri, loaded[0].uriString)
        assertEquals(trickyName, loaded[0].displayName)
        assertEquals(ViewerType.JSON, loaded[0].viewerType)

        // Re-adding the exact same URI must deduplicate and update timestamp
        val item2 = item1.copy(timestamp = 2000L, sizeBytes = 256L)
        repo.addRecent(item2)
        val deduplicated = repo.recentFiles.first()
        assertEquals(1, deduplicated.size)
        assertEquals(2000L, deduplicated[0].timestamp)
        assertEquals(256L, deduplicated[0].sizeBytes)

        // Remove by exact tricky URI works cleanly
        repo.removeRecent(trickyUri)
        assertTrue(repo.recentFiles.first().isEmpty())
    }

    @Test
    fun recentFiles_cappedAtRecentMaxAndClearAllEmptiesStore() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepo(this, dispatcher)

        for (i in 1..(Limits.RECENT_MAX + 15)) {
            repo.addRecent(
                RecentFileItem(
                    uriString = "content://doc/$i",
                    displayName = "file_$i.txt",
                    sizeBytes = i.toLong(),
                    viewerType = ViewerType.TEXT,
                    timestamp = i.toLong()
                )
            )
        }

        val items = repo.recentFiles.first()
        assertEquals(Limits.RECENT_MAX, items.size)
        assertEquals("content://doc/${Limits.RECENT_MAX + 15}", items.first().uriString)

        repo.clearAll()
        assertTrue(repo.recentFiles.first().isEmpty())
    }

    @Test
    fun restoreRecent_preservesChronologicalOrder() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepo(this, dispatcher)

        val oldest = RecentFileItem("content://doc/1", "old.txt", 10L, ViewerType.TEXT, 1000L)
        val middle = RecentFileItem("content://doc/2", "mid.txt", 20L, ViewerType.TEXT, 2000L)
        val newest = RecentFileItem("content://doc/3", "new.txt", 30L, ViewerType.TEXT, 3000L)
        repo.addRecent(oldest)
        repo.addRecent(middle)
        repo.addRecent(newest)

        repo.removeRecent(middle.uriString)
        repo.restoreRecent(middle)

        val restored = repo.recentFiles.first()
        assertEquals(listOf(newest.uriString, middle.uriString, oldest.uriString), restored.map { it.uriString })
    }
}
