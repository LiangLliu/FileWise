package com.lianglliu.filewise.feature.recent

import com.lianglliu.filewise.core.data.recent.RecentFilesRepository
import com.lianglliu.filewise.core.model.RecentFileItem
import com.lianglliu.filewise.core.model.ViewerType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class FakeRecentFilesRepository : RecentFilesRepository {
    private val _recent = MutableStateFlow<List<RecentFileItem>>(emptyList())
    override val recentFiles: Flow<List<RecentFileItem>> = _recent.asStateFlow()

    override suspend fun addRecent(item: RecentFileItem) {
        val list = _recent.value.toMutableList()
        list.add(0, item)
        _recent.value = list
    }

    override suspend fun removeRecent(uriString: String) {
        _recent.value = _recent.value.filterNot { it.uriString == uriString }
    }

    override suspend fun clearAll() {
        _recent.value = emptyList()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RecentViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun recentViewModel_removeAndClear() = runTest {
        val repo = FakeRecentFilesRepository()
        repo.addRecent(RecentFileItem("content://1", "1.txt", 100, ViewerType.TEXT, 1000L))
        repo.addRecent(RecentFileItem("content://2", "2.json", 200, ViewerType.JSON, 2000L))

        val vm = RecentViewModel(repo)
        backgroundScope.launch(testDispatcher) { vm.recentFiles.collect() }
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(2, vm.recentFiles.value.size)

        vm.removeRecent("content://1")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, vm.recentFiles.value.size)
        assertEquals("content://2", vm.recentFiles.value[0].uriString)

        vm.restoreRecent(RecentFileItem("content://1", "1.txt", 100, ViewerType.TEXT, 1000L))
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, vm.recentFiles.value.size)

        vm.clearAll()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(0, vm.recentFiles.value.size)
    }
}
