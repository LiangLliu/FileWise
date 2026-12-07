package com.lianglliu.filewise.feature.viewer.text

import android.net.Uri
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.data.file.FileRepository
import com.lianglliu.filewise.core.domain.charset.HeuristicCharsetDetector
import com.lianglliu.filewise.core.model.FileDescriptor
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.core.model.ViewerType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import android.net.TestUri
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.Charset

@OptIn(ExperimentalCoroutinesApi::class)
class TextViewerViewModelTest {

    private val mainDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testDispatchers(scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        object : DispatcherProvider {
            private val unconfined = UnconfinedTestDispatcher(scheduler)
            override val default = unconfined
            override val io = unconfined
            override val main = unconfined
        }

    private class FakeTextRepository(var content: String = "line1\nline2\nline3") : FileRepository {
        var saveResult: FwResult<Unit> = FwResult.Success(Unit)
        var lastSavedUri: Uri? = null

        override suspend fun getDescriptor(uri: Uri): FileDescriptor =
            FileDescriptor(uri.toString(), "saved_file.txt", content.toByteArray().size.toLong(), "text/plain")

        override suspend fun resolveViewerType(uri: Uri): ViewerType = ViewerType.TEXT
        override suspend fun scanSecurity(uri: Uri): com.lianglliu.filewise.core.domain.security.SecurityScanResult =
            com.lianglliu.filewise.core.domain.security.SecurityScanResult.Safe
        override suspend fun openStream(uri: Uri): FwResult<InputStream> =
            FwResult.Success(ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)))

        override suspend fun readHeader(uri: Uri, maxBytes: Int): FwResult<ByteArray> =
            FwResult.Success(content.toByteArray(Charsets.UTF_8).take(maxBytes).toByteArray())

        override suspend fun readFullText(uri: Uri, maxBytes: Long, charset: Charset): FwResult<String> =
            FwResult.Success(content)

        override suspend fun saveText(uri: Uri, content: String, charset: Charset): FwResult<Unit> {
            lastSavedUri = uri
            val res = saveResult
            if (res is FwResult.Success) {
                this.content = content
            }
            return res
        }
    }

    @Test
    fun memorySource_loadsImmediatelyIntoReadyState() = runTest {
        val memoryText = "Hello\nWorld"
        val repo = FakeTextRepository(memoryText)
        val vm = TextViewerViewModel(
            uri = null,
            initialText = memoryText,
            initialTitle = "Clipboard",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )

        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state is TextViewerUiState.Ready)
        val ready = state as TextViewerUiState.Ready
        assertEquals("Clipboard", ready.title)
        assertEquals(2, ready.totalLines)
        assertTrue(ready.canEdit)

        val lines = vm.pageLines(0)
        assertEquals(listOf("Hello", "World"), lines)
    }

    @Test
    fun uriSource_indexesAndLoadsPageLines() = runTest {
        val fileContent = "alpha\nbeta\ngamma"
        val repo = FakeTextRepository(fileContent)
        val dummyUri = TestUri("content://dummy/test.txt")
        val vm = TextViewerViewModel(
            uri = dummyUri,
            initialText = null,
            initialTitle = "test.txt",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )

        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue("State was $state", state is TextViewerUiState.Ready)
        val ready = state as TextViewerUiState.Ready
        assertEquals(3, ready.totalLines)

        val lines = vm.pageLines(0)
        assertEquals(listOf("alpha", "beta", "gamma"), lines)
    }

    @Test
    fun editWorkflow_formatAndSaveUpdatesRepository() = runTest {
        val repo = FakeTextRepository("{\"a\":1}")
        val dummyUri = TestUri("content://dummy/test.json")
        val vm = TextViewerViewModel(
            uri = dummyUri,
            initialText = null,
            initialTitle = "test.json",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )

        advanceUntilIdle()
        vm.startEdit()
        assertTrue(vm.uiState.value is TextViewerUiState.Editing)

        vm.formatEdit(tabSize = 2)
        advanceUntilIdle()

        var saved = false
        vm.saveEdit(onSuccess = { saved = true })
        advanceUntilIdle()

        assertTrue(saved)
        assertTrue(repo.content.contains("\n"))
    }

    @Test
    fun searchWorkflow_findsMatches() = runTest {
        val fruits = "apple\nbanana\npineapple\norange"
        val repo = FakeTextRepository(fruits)

        val vm = TextViewerViewModel(
            uri = null,
            initialText = fruits,
            initialTitle = "fruits.txt",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()
        vm.search("apple")
        advanceUntilIdle()

        val ready = vm.uiState.value as TextViewerUiState.Ready
        assertTrue("Search was ${ready.search}", ready.search is SearchState.Results)
        val results = ready.search as SearchState.Results
        assertEquals(2, results.totalMatches)
        assertEquals(listOf(0, 2), results.matchLines)
    }

    @Test
    fun specialMode_detectsMarkdownAndCsv() = runTest {
        val mdRepo = FakeTextRepository("# Title\nBody")
        val mdVm = TextViewerViewModel(
            uri = null,
            initialText = "# Title\nBody",
            initialTitle = "README.md",
            fileRepository = mdRepo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()
        val mdReady = mdVm.uiState.value as TextViewerUiState.Ready
        assertEquals(SpecialViewMode.MARKDOWN, mdReady.specialViewMode)
        assertTrue(mdReady.isSpecialModeActive)

        val csvRepo = FakeTextRepository("a,b\n1,2")
        val csvVm = TextViewerViewModel(
            uri = null,
            initialText = "a,b\n1,2",
            initialTitle = "data.csv",
            fileRepository = csvRepo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()
        val csvReady = csvVm.uiState.value as TextViewerUiState.Ready
        assertEquals(SpecialViewMode.CSV, csvReady.specialViewMode)
        assertTrue(csvReady.isSpecialModeActive)
    }

    @Test
    fun formatEdit_formatsCodeAndXml() = runTest {
        val repo = FakeTextRepository("fun test(){\nval x=1\n}")
        val dummyUri = TestUri("content://dummy/Test.kt")
        val vm = TextViewerViewModel(
            uri = dummyUri,
            initialText = null,
            initialTitle = "Test.kt",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()
        vm.startEdit()
        assertTrue(vm.uiState.value is TextViewerUiState.Editing)

        vm.formatEdit(tabSize = 4)
        advanceUntilIdle()

        val editing = vm.uiState.value as TextViewerUiState.Editing
        assertTrue(editing.text.contains("    val x=1"))
    }

    @Test
    fun memorySource_withEicarVirusSignature_emitsSecurityError() = runTest {
        val eicar = "X5O!P%@AP[4\\PZX54(P^)7CC)7}\$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!\$H+H*"
        val repo = FakeTextRepository("")
        val vm = TextViewerViewModel(
            uri = null,
            initialText = eicar,
            initialTitle = "eicar.txt",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()

        assertTrue(vm.uiState.value is TextViewerUiState.Error)
        val err = (vm.uiState.value as TextViewerUiState.Error).error
        assertTrue(err is FwError.SecurityThreat)
        assertEquals("EICAR-Standard-AV-Test", (err as FwError.SecurityThreat).threatName)
    }

    @Test
    fun fileSource_withElfBinaryHeader_emitsSecurityError() = runTest {
        val elfBytes = byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01, 0x01, 0x00)
        val repo = object : FileRepository {
            override suspend fun getDescriptor(uri: Uri): FileDescriptor =
                FileDescriptor(uri.toString(), "exploit.txt", 100, "text/plain")
            override suspend fun resolveViewerType(uri: Uri): ViewerType = ViewerType.TEXT
            override suspend fun scanSecurity(uri: Uri): com.lianglliu.filewise.core.domain.security.SecurityScanResult =
                com.lianglliu.filewise.core.domain.security.SecurityScanResult.Safe
            override suspend fun openStream(uri: Uri): FwResult<InputStream> =
                FwResult.Success(ByteArrayInputStream(elfBytes))
            override suspend fun readHeader(uri: Uri, maxBytes: Int): FwResult<ByteArray> =
                FwResult.Success(elfBytes)
            override suspend fun readFullText(uri: Uri, maxBytes: Long, charset: Charset): FwResult<String> =
                FwResult.Success("")
            override suspend fun saveText(uri: Uri, content: String, charset: Charset): FwResult<Unit> =
                FwResult.Success(Unit)
        }
        val vm = TextViewerViewModel(
            uri = TestUri("content://dummy/exploit.txt"),
            initialText = null,
            initialTitle = "exploit.txt",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()

        assertTrue(vm.uiState.value is TextViewerUiState.Error)
        val err = (vm.uiState.value as TextViewerUiState.Error).error
        assertTrue(err is FwError.SecurityThreat)
        assertTrue((err as FwError.SecurityThreat).isDisguisedBinary)
    }

    @Test
    fun saveEdit_withoutFileUri_triggersNeedSaveAs() = runTest {
        val repo = FakeTextRepository("initial log")
        val vm = TextViewerViewModel(
            uri = null,
            initialText = "initial log",
            initialTitle = "sample_log",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()

        assertFalse(vm.hasFileUri())
        assertEquals("sample_log.txt", vm.getSuggestedFileName())
        assertEquals("text/plain", vm.getMimeType())

        vm.startEdit()
        vm.updateEditText("modified log")

        var needSaveAsCalled = false
        var failureError: FwError? = null
        vm.saveEdit(
            onSuccess = {},
            onFailure = { failureError = it },
            onNeedSaveAs = { needSaveAsCalled = true }
        )
        advanceUntilIdle()

        // 内存文本保存时，绝不静默假装成功或报错，而是正确回调 onNeedSaveAs 触发系统 SAF 另存为
        assertTrue(needSaveAsCalled)
        assertEquals(null, failureError)
    }

    @Test
    fun saveToUri_writesContentAndSwitchesToDiskMode() = runTest {
        val repo = FakeTextRepository("initial log")
        val vm = TextViewerViewModel(
            uri = null,
            initialText = "initial log",
            initialTitle = "sample_log.txt",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()

        vm.startEdit()
        vm.updateEditText("saved content to disk")

        val destUri = TestUri("content://dummy/saved_log.txt")
        var savedSuccess = false
        vm.saveToUri(
            newUri = destUri,
            onSuccess = { savedSuccess = true }
        )
        advanceUntilIdle()

        assertTrue(savedSuccess)
        assertTrue(vm.hasFileUri())
        assertEquals(destUri, vm.activeUri)
        assertEquals("saved_file.txt", (vm.uiState.value as TextViewerUiState.Ready).title)
        assertEquals("saved content to disk", repo.content)
        assertEquals(destUri, repo.lastSavedUri)
    }

    @Test
    fun saveEdit_permissionDenied_triggersNeedSaveAs() = runTest {
        val repo = FakeTextRepository("readonly content")
        val fileUri = TestUri("content://dummy/readonly.txt")
        repo.saveResult = FwResult.Failure(FwError.PermissionDenied("Write permission denied"))

        val vm = TextViewerViewModel(
            uri = fileUri,
            initialText = null,
            initialTitle = "readonly.txt",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()

        vm.startEdit()
        vm.updateEditText("new edit")

        var needSaveAsCalled = false
        var failureCalled = false
        vm.saveEdit(
            onSuccess = {},
            onFailure = { failureCalled = true },
            onNeedSaveAs = { needSaveAsCalled = true }
        )
        advanceUntilIdle()

        // 权限不足只读文件保存时，优雅触发另存为
        assertTrue(needSaveAsCalled)
        assertFalse(failureCalled)
    }

    @Test
    fun specialModePreference_preservedAcrossSearchAndClearSearch() = runTest {
        val md = "# Heading\n\nSome content\n"
        val repo = FakeTextRepository(md)
        val vm = TextViewerViewModel(
            uri = null,
            initialText = md,
            initialTitle = "notes.md",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()

        // User explicitly switches from Markdown preview to raw text
        vm.setSpecialModeActive(false)
        assertFalse((vm.uiState.value as TextViewerUiState.Ready).isSpecialModeActive)

        vm.search("content")
        advanceUntilIdle()
        vm.clearSearch()
        advanceUntilIdle()

        assertFalse(
            "User's raw text mode preference must stay active after clearing search",
            (vm.uiState.value as TextViewerUiState.Ready).isSpecialModeActive
        )
    }

    @Test
    fun largeMarkdownPreview_fallsBackToTextAndSetsPreviewTooLargeFlag() = runTest {
        val repo = object : FileRepository {
            override suspend fun getDescriptor(uri: Uri) =
                FileDescriptor(uri.toString(), "huge.md", 10L * 1024 * 1024, "text/markdown")
            override suspend fun resolveViewerType(uri: Uri) = ViewerType.TEXT
            override suspend fun scanSecurity(uri: Uri) =
                com.lianglliu.filewise.core.domain.security.SecurityScanResult.Safe
            override suspend fun openStream(uri: Uri): FwResult<InputStream> =
                FwResult.Success(ByteArrayInputStream("# Big\nbody\n".toByteArray()))
            override suspend fun readHeader(uri: Uri, maxBytes: Int): FwResult<ByteArray> =
                FwResult.Success("# Big\nbody\n".toByteArray())
            override suspend fun readFullText(uri: Uri, maxBytes: Long, charset: Charset): FwResult<String> =
                FwResult.Failure(FwError.TooLarge(10L * 1024 * 1024, maxBytes))
            override suspend fun saveText(uri: Uri, content: String, charset: Charset) = FwResult.Success(Unit)
        }
        val vm = TextViewerViewModel(
            uri = TestUri("content://dummy/huge.md"),
            initialText = null,
            initialTitle = "huge.md",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()

        val ready = vm.uiState.value as TextViewerUiState.Ready
        assertEquals(SpecialViewMode.MARKDOWN, ready.specialViewMode)
        assertFalse(ready.isSpecialModeActive)
        assertTrue(ready.previewTooLarge)
    }

    @Test
    fun saveEdit_formatOnSaveAndFallbackToSaveToUri_doesNotDoubleFormat() = runTest {
        val repo = FakeTextRepository("{\"a\":1}")
        val readonlyUri = TestUri("content://dummy/ro.json")
        repo.saveResult = FwResult.Failure(FwError.PermissionDenied("readonly"))

        val vm = TextViewerViewModel(
            uri = readonlyUri,
            initialText = null,
            initialTitle = "ro.json",
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()
        vm.startEdit()

        val prefs = com.lianglliu.filewise.core.model.FormattingPreferences(formatOnSave = true, tabSize = 2)
        var needSaveAs = false
        vm.saveEdit(formatting = prefs, onNeedSaveAs = { needSaveAs = true })
        advanceUntilIdle()
        assertTrue(needSaveAs)

        val formattedOnce = (vm.uiState.value as TextViewerUiState.Editing).text
        assertTrue(formattedOnce.contains("\n"))

        // Now complete Save As to a writable URI
        repo.saveResult = FwResult.Success(Unit)
        val destUri = TestUri("content://dummy/rw.json")
        var saved = false
        vm.saveToUri(newUri = destUri, formatting = prefs, onSuccess = { saved = true })
        advanceUntilIdle()

        assertTrue(saved)
        assertEquals(formattedOnce, repo.content)
    }

    @Test
    fun cancelEdit_onMemoryMarkdownPreservesPreviewContentAndProtectsPythonFromMinify() = runTest {
        val md = "# Heading\n\nBody"
        val mdVm = TextViewerViewModel(
            uri = null,
            initialText = md,
            initialTitle = "doc.md",
            fileRepository = FakeTextRepository(md),
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()
        mdVm.startEdit()
        assertFalse((mdVm.uiState.value as TextViewerUiState.Editing).isFormattable)
        mdVm.cancelEdit()
        advanceUntilIdle()

        val ready = mdVm.uiState.value as TextViewerUiState.Ready
        assertTrue(ready.isSpecialModeActive)
        assertEquals(md, ready.previewContent)

        val py = "def foo():\n    return 1\n"
        val pyVm = TextViewerViewModel(
            uri = null,
            initialText = py,
            initialTitle = "app.py",
            fileRepository = FakeTextRepository(py),
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT,
            charsetDetector = HeuristicCharsetDetector()
        )
        advanceUntilIdle()
        pyVm.startEdit()
        pyVm.minifyEdit()
        advanceUntilIdle()
        assertEquals(py, (pyVm.uiState.value as TextViewerUiState.Editing).text)
    }
}
