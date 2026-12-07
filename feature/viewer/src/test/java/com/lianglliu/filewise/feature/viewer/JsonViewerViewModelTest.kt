package com.lianglliu.filewise.feature.viewer

import android.net.Uri
import android.net.TestUri
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.data.file.FileRepository
import com.lianglliu.filewise.core.model.FileDescriptor
import com.lianglliu.filewise.core.model.ViewerType
import com.lianglliu.filewise.feature.viewer.json.JsonViewerUiState
import com.lianglliu.filewise.feature.viewer.json.JsonViewerViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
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
import java.io.ByteArrayInputStream
import java.io.InputStream

class FakeViewerFileRepository : FileRepository {
    var rawText: String = "{}"
    var saveResult: FwResult<Unit> = FwResult.Success(Unit)
    var lastSavedUri: Uri? = null

    override suspend fun getDescriptor(uri: Uri): FileDescriptor =
        FileDescriptor(uri.toString(), "saved_target.json", 100, "application/json")
    override suspend fun resolveViewerType(uri: Uri): ViewerType = ViewerType.JSON
    override suspend fun openStream(uri: Uri): FwResult<InputStream> =
        FwResult.Success(ByteArrayInputStream(rawText.toByteArray()))
    override suspend fun scanSecurity(uri: Uri): com.lianglliu.filewise.core.domain.security.SecurityScanResult =
        com.lianglliu.filewise.core.domain.security.SecurityScanResult.Safe
    override suspend fun readHeader(uri: Uri, maxBytes: Int): FwResult<ByteArray> =
        FwResult.Success(ByteArray(0))
    override suspend fun readFullText(uri: Uri, maxBytes: Long, charset: java.nio.charset.Charset): FwResult<String> =
        FwResult.Success(rawText)
    override suspend fun saveText(uri: Uri, content: String, charset: java.nio.charset.Charset): FwResult<Unit> {
        lastSavedUri = uri
        val res = saveResult
        if (res is FwResult.Success) {
            rawText = content
        }
        return res
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class JsonViewerViewModelTest {

    private val mainDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun dispatchers(scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        object : DispatcherProvider {
            private val unconfined = UnconfinedTestDispatcher(scheduler)
            override val default = unconfined
            override val io = unconfined
            override val main = unconfined
        }

    @Test
    fun loadInitialJson_success() = runTest {
        val repo = FakeViewerFileRepository()
        val sampleJson = """{
  "status": "ok",
  "code": 200
}"""
        val vm = JsonViewerViewModel(
            uri = null,
            initialRawJson = sampleJson,
            initialTitle = "sample.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state is JsonViewerUiState.Tree)
        val treeState = state as JsonViewerUiState.Tree
        assertEquals("sample.json", treeState.title)
        assertTrue(treeState.rows.isNotEmpty())
    }

    @Test
    fun formatAndMinifyJson_works() = runTest {
        val repo = FakeViewerFileRepository()
        val sampleJson = "{\"status\":\"ok\",\"code\":200}"
        val vm = JsonViewerViewModel(
            uri = null,
            initialRawJson = sampleJson,
            initialTitle = "sample.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        vm.formatJson()
        advanceUntilIdle()
        val formattedState = vm.uiState.value as JsonViewerUiState.Tree
        assertTrue(formattedState.rawJson.contains("\n"))

        vm.minifyJson()
        advanceUntilIdle()
        val minifiedState = vm.uiState.value as JsonViewerUiState.Tree
        assertTrue(!minifiedState.rawJson.contains("\n"))
    }

    @Test
    fun trailingContent_rejected_surfacesError() = runTest {
        val repo = FakeViewerFileRepository()
        val vm = JsonViewerViewModel(
            uri = null,
            initialRawJson = "{\"a\":1} {\"b\":2}",
            initialTitle = "bad.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        assertTrue(vm.uiState.value is JsonViewerUiState.Error)
    }

    @Test
    fun setDisplayMode_togglesBetweenTreeAndText() = runTest {
        val repo = FakeViewerFileRepository()
        val vm = JsonViewerViewModel(
            uri = null,
            initialRawJson = "{\"status\":\"ok\"}",
            initialTitle = "sample.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        var state = vm.uiState.value as JsonViewerUiState.Tree
        assertTrue(state.isTreeMode)

        vm.setDisplayMode(false)
        state = vm.uiState.value as JsonViewerUiState.Tree
        assertTrue(!state.isTreeMode)

        vm.setDisplayMode(true)
        state = vm.uiState.value as JsonViewerUiState.Tree
        assertTrue(state.isTreeMode)
    }

    @Test
    fun formatJson_preservesTextMode() = runTest {
        val repo = FakeViewerFileRepository()
        val compactJson = "{\"status\":\"ok\",\"code\":200}"
        val vm = JsonViewerViewModel(
            uri = null,
            initialRawJson = compactJson,
            initialTitle = "sample.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        // 切换到文本模式 (Text Mode)
        vm.setDisplayMode(false)
        var state = vm.uiState.value as JsonViewerUiState.Tree
        assertTrue(!state.isTreeMode)
        assertTrue(!state.rawJson.contains("\n"))

        // 在文本模式下点击格式化
        vm.formatJson()
        advanceUntilIdle()

        state = vm.uiState.value as JsonViewerUiState.Tree
        // 必须严格保留在文本模式，让用户直观看到压缩的 JSON 在文本模式下被排版换行！
        assertTrue(!state.isTreeMode)
        assertTrue(state.rawJson.contains("\n"))
    }

    @Test
    fun saveContent_withoutFileUri_triggersNeedSaveAs() = runTest {
        val repo = FakeViewerFileRepository()
        val vm = JsonViewerViewModel(
            uri = null,
            initialRawJson = "{\"status\":\"ok\"}",
            initialTitle = "sample.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        assertFalse(vm.hasFileUri())
        assertEquals("sample.json", vm.getSuggestedFileName())

        var needSaveAsCalled = false
        var failureError: FwError? = null
        vm.saveContent(
            onSuccess = {},
            onFailure = { failureError = it },
            onNeedSaveAs = { needSaveAsCalled = true }
        )
        advanceUntilIdle()

        // 绝不报错 "No file"，而是正确回调 onNeedSaveAs 触发 SAF 另存为
        assertTrue(needSaveAsCalled)
        assertEquals(null, failureError)
    }

    @Test
    fun saveToUri_writesContentAndUpdatesActiveUriAndTitle() = runTest {
        val repo = FakeViewerFileRepository()
        val vm = JsonViewerViewModel(
            uri = null,
            initialRawJson = "{\"status\":\"ok\"}",
            initialTitle = "剪贴板内容",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        assertEquals("剪贴板内容.json", vm.getSuggestedFileName())

        val destUri = TestUri("content://dummy/saved_dest.json")
        var savedSuccess = false
        vm.saveToUri(
            newUri = destUri,
            onSuccess = { savedSuccess = true }
        )
        advanceUntilIdle()

        assertTrue(savedSuccess)
        assertTrue(vm.hasFileUri())
        assertEquals(destUri, vm.activeUri)
        assertEquals("saved_target.json", (vm.uiState.value as JsonViewerUiState.Tree).title)
        assertEquals("{\"status\":\"ok\"}", repo.rawText)
        assertEquals(destUri, repo.lastSavedUri)
    }

    @Test
    fun saveContent_withActiveUri_savesDirectly() = runTest {
        val repo = FakeViewerFileRepository()
        val fileUri = TestUri("content://dummy/existing.json")
        val vm = JsonViewerViewModel(
            uri = fileUri,
            initialRawJson = "{\"status\":\"ok\"}",
            initialTitle = "existing.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        assertTrue(vm.hasFileUri())
        vm.updateRawText("{\"status\":\"modified\"}")

        var savedSuccess = false
        vm.saveContent(
            onSuccess = { savedSuccess = true },
            onFailure = {},
            onNeedSaveAs = {}
        )
        advanceUntilIdle()

        assertTrue(savedSuccess)
        assertEquals("{\"status\":\"modified\"}", repo.rawText)
        assertEquals(fileUri, repo.lastSavedUri)
    }

    @Test
    fun saveContent_permissionDenied_triggersNeedSaveAs() = runTest {
        val repo = FakeViewerFileRepository()
        val fileUri = TestUri("content://dummy/readonly.json")
        repo.saveResult = FwResult.Failure(FwError.PermissionDenied("Read only"))

        val vm = JsonViewerViewModel(
            uri = fileUri,
            initialRawJson = "{\"status\":\"ok\"}",
            initialTitle = "readonly.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        var needSaveAsCalled = false
        var failureCalled = false
        vm.saveContent(
            onSuccess = {},
            onFailure = { failureCalled = true },
            onNeedSaveAs = { needSaveAsCalled = true }
        )
        advanceUntilIdle()

        // 只读文件保存受阻时，优雅回退到另存为，保障用户修改不丢失
        assertTrue(needSaveAsCalled)
        assertFalse(failureCalled)
    }

    @Test
    fun editInvalidJson_preservesEditorWithInlineErrorAndDiscardRestoresCleanContent() = runTest {
        val repo = FakeViewerFileRepository()
        val vm = JsonViewerViewModel(
            uri = null,
            initialRawJson = """{"ok":true}""",
            initialTitle = "config.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        vm.toggleEditMode(true)
        vm.updateRawText("""{"ok":}""") // syntax error

        // Attempting to exit edit mode or format must keep the editor open and report inline editError
        vm.toggleEditMode(false)
        advanceUntilIdle()
        val stateAfterExit = vm.uiState.value as JsonViewerUiState.Tree
        assertTrue("Editor must remain open so user edits are not lost", stateAfterExit.isEditing)
        assertTrue("Inline syntax error should be populated", stateAfterExit.editError is FwError.JsonSyntax)
        assertEquals("""{"ok":}""", stateAfterExit.rawJson)
        assertTrue(stateAfterExit.isDirty)

        // Discarding restores the last saved valid JSON and closes the editor
        vm.discardEdit()
        advanceUntilIdle()
        val restored = vm.uiState.value as JsonViewerUiState.Tree
        assertFalse(restored.isEditing)
        assertFalse(restored.isDirty)
        assertEquals(null, restored.editError)
        assertEquals("""{"ok":true}""", restored.rawJson)
    }

    @Test
    fun saveContent_withFormatOnSave_formatsBeforeWriting() = runTest {
        val repo = FakeViewerFileRepository()
        val fileUri = TestUri("content://dummy/compact.json")
        val vm = JsonViewerViewModel(
            uri = fileUri,
            initialRawJson = """{"b":2,"a":1}""",
            initialTitle = "compact.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        var saved = false
        vm.saveContent(
            formatting = com.lianglliu.filewise.core.model.FormattingPreferences(
                formatOnSave = true,
                sortJsonKeys = true,
                tabSize = 2
            ),
            onSuccess = { saved = true }
        )
        advanceUntilIdle()

        assertTrue(saved)
        assertTrue("Saved content must be formatted with newlines:\n${repo.rawText}", repo.rawText.contains("\n"))
        assertTrue(repo.rawText.indexOf("\"a\"") < repo.rawText.indexOf("\"b\""))
    }

    @Test
    fun searchAndInspectNode_autoExpandsAncestorsAndComputesJsonPath() = runTest {
        val repo = FakeViewerFileRepository()
        val nested = """{"users":[{"profile":{"email":"alice@example.com"}},{"profile":{"email":"bob@example.com"}}]}"""
        val vm = JsonViewerViewModel(
            uri = null,
            initialRawJson = nested,
            initialTitle = "users.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        vm.collapseAll()
        advanceUntilIdle()
        assertEquals(1, (vm.uiState.value as JsonViewerUiState.Tree).rows.size)

        vm.search("bob@example.com")
        advanceUntilIdle()
        val afterSearch = vm.uiState.value as JsonViewerUiState.Tree
        assertEquals(1, afterSearch.matchNodeIds.size)
        assertEquals(0, afterSearch.currentMatchIndex)
        val matchedId = afterSearch.matchNodeIds.first()
        assertTrue(
            "Matched deeply nested node must become visible after ancestor expansion",
            afterSearch.rows.any { it.nodeId == matchedId }
        )

        vm.inspectNode(matchedId)
        advanceUntilIdle()
        val inspected = (vm.uiState.value as JsonViewerUiState.Tree).inspectedNode
        assertTrue(inspected != null)
        assertEquals("$.users[1].profile.email", inspected?.jsonPath)
        assertEquals("email", inspected?.key)
        assertEquals("\"bob@example.com\"", inspected?.fullValue)

        vm.dismissInspector()
        assertEquals(null, (vm.uiState.value as JsonViewerUiState.Tree).inspectedNode)
    }

    @Test
    fun saveInvalidJson_abortsWritePopulatesEditErrorAndDoesNotTrapEditor() = runTest {
        val repo = FakeViewerFileRepository().apply { rawText = """{"ok":true}""" }
        val fileUri = TestUri("content://dummy/valid.json")
        val vm = JsonViewerViewModel(
            uri = fileUri,
            initialRawJson = """{"ok":true}""",
            initialTitle = "valid.json",
            fileRepository = repo,
            dispatchers = dispatchers(testScheduler)
        )
        advanceUntilIdle()

        vm.toggleEditMode(true)
        vm.updateRawText("""{"ok":}""")

        var saved = false
        var failure: FwError? = null
        vm.saveContent(
            onSuccess = { saved = true },
            onFailure = { failure = it }
        )
        advanceUntilIdle()

        assertFalse("Invalid JSON must never be written to disk", saved)
        assertTrue(failure is FwError.JsonSyntax)
        assertEquals("""{"ok":true}""", repo.rawText)

        val state = vm.uiState.value as JsonViewerUiState.Tree
        assertTrue(state.isDirty)
        assertTrue(state.editError is FwError.JsonSyntax)

        // Discarding still cleanly exits Edit mode with the original valid JSON
        vm.discardEdit()
        advanceUntilIdle()
        val afterDiscard = vm.uiState.value as JsonViewerUiState.Tree
        assertFalse(afterDiscard.isEditing)
        assertEquals("""{"ok":true}""", afterDiscard.rawJson)
    }
}
