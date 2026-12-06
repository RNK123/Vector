package org.matrix.vector.ui.logs

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LogsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        source: LogSource,
        store: ViewModelStore = ViewModelStore(),
        ioDispatcher: CoroutineDispatcher = testDispatcher,
    ): LogsViewModel {
        val factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    LogsViewModel(source, ioDispatcher) as T
            }
        return ViewModelProvider(store, factory)[LogsViewModel::class.java]
    }

    @Test
    fun cancellingScan_doesNotEmitReadFailed() = runTest(testDispatcher) {
        val firstScanEntered = CompletableDeferred<Unit>()
        var scanCalls = 0
        val content =
            FakeLogContent(
                lineCount = 3,
                onScan = { _, query, _ ->
                    scanCalls++
                    if (scanCalls == 1) {
                        firstScanEntered.complete(Unit)
                        awaitCancellation()
                    }
                    LogScanResult(matches = intArrayOf(0), facets = LogFacets())
                },
            )
        val source = FakeLogSource(openProvider = { Result.success(content) })
        val vm = createViewModel(source)

        val statuses = mutableListOf<LogStatus>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.state(LogTab.MODULES).collect { statuses += it.status }
        }

        vm.open(LogTab.MODULES)
        advanceUntilIdle()
        assertEquals(LogStatus.Ready, vm.state(LogTab.MODULES).value.status)

        vm.toggleLevel(LogTab.MODULES, LogLevel.ERROR)
        runCurrent()
        assertTrue(firstScanEntered.isCompleted)

        // Immediately supersede with another filter change, cancelling the in-flight scanJob.
        vm.toggleLevel(LogTab.MODULES, LogLevel.WARN)
        advanceUntilIdle()

        assertFalse(
            "Cancellation must never surface as ReadFailed, got $statuses",
            statuses.any { it is LogStatus.ReadFailed },
        )
        assertEquals(LogStatus.Ready, vm.state(LogTab.MODULES).value.status)
    }

    @Test
    fun cancellingIndexOnRefresh_closesFirstContentAndDoesNotEmitReadFailed() =
        runTest(testDispatcher) {
            val firstIndexEntered = CompletableDeferred<Unit>()
            val firstContent =
                FakeLogContent(
                    lineCount = 2,
                    onIndex = {
                        firstIndexEntered.complete(Unit)
                        awaitCancellation()
                    },
                )
            val secondContent = FakeLogContent(lineCount = 2)
            var opens = 0
            val source =
                FakeLogSource(
                    openProvider = {
                        opens++
                        Result.success(if (opens == 1) firstContent else secondContent)
                    }
                )
            val vm = createViewModel(source)

            val statuses = mutableListOf<LogStatus>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.state(LogTab.MODULES).collect { statuses += it.status }
            }

            vm.open(LogTab.MODULES)
            runCurrent()
            assertTrue(firstIndexEntered.isCompleted)

            vm.refresh(LogTab.MODULES)
            advanceUntilIdle()

            assertTrue("Cancelled first content must be closed", firstContent.closed)
            assertFalse(secondContent.closed)
            assertFalse(
                "Cancellation must never surface as ReadFailed, got $statuses",
                statuses.any { it is LogStatus.ReadFailed },
            )
            assertEquals(LogStatus.Ready, vm.state(LogTab.MODULES).value.status)
        }

    @Test
    fun cancellingReadRowsOnJump_doesNotEmitReadFailed() = runTest(testDispatcher) {
        val jumpReadEntered = CompletableDeferred<Unit>()
        var readCalls = 0
        val content =
            FakeLogContent(
                lineCount = 5,
                onReadRows = { _, lines ->
                    readCalls++
                    if (readCalls == 2) {
                        jumpReadEntered.complete(Unit)
                        awaitCancellation()
                    }
                    lines.map { line -> FakeLogContent.sampleEntry(line) }
                },
            )
        val source = FakeLogSource(openProvider = { Result.success(content) })
        val vm = createViewModel(source)

        val statuses = mutableListOf<LogStatus>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.state(LogTab.MODULES).collect { statuses += it.status }
        }

        vm.open(LogTab.MODULES)
        advanceUntilIdle()

        vm.jumpToOldest(LogTab.MODULES)
        runCurrent()
        assertTrue(jumpReadEntered.isCompleted)

        vm.jumpToNewest(LogTab.MODULES)
        advanceUntilIdle()

        assertFalse(
            "Cancellation must never surface as ReadFailed, got $statuses",
            statuses.any { it is LogStatus.ReadFailed },
        )
        assertEquals(LogStatus.Ready, vm.state(LogTab.MODULES).value.status)
    }

    @Test
    fun runScan_capsNamedWritersAtMaxNamedWriters() = runTest(testDispatcher) {
        val totalWriters = LogsViewModel.MAX_NAMED_WRITERS + 25
        val writers = (1..totalWriters).map { uid -> LogWriter(uid = uid, count = totalWriters - uid + 1) }
        val resolvedUids = mutableListOf<Int>()
        val content =
            FakeLogContent(
                lineCount = 10,
                onScan = { _, _, _ ->
                    LogScanResult(matches = null, facets = LogFacets(writers = writers))
                },
            )
        val source =
            FakeLogSource(
                openProvider = { Result.success(content) },
                onWriterLabel = { uid ->
                    resolvedUids += uid
                    "pkg.$uid"
                },
            )
        val vm = createViewModel(source)

        vm.open(LogTab.MODULES)
        advanceUntilIdle()

        vm.loadFacets(LogTab.MODULES)
        advanceUntilIdle()

        assertEquals(LogsViewModel.MAX_NAMED_WRITERS, resolvedUids.size)
        assertEquals((1..LogsViewModel.MAX_NAMED_WRITERS).toList(), resolvedUids)
        val writerNames = vm.state(LogTab.MODULES).value.writerNames
        assertEquals(LogsViewModel.MAX_NAMED_WRITERS, writerNames.size)
        assertFalse(writerNames.containsKey(LogsViewModel.MAX_NAMED_WRITERS + 1))
    }

    @Test
    fun onCleared_waitsForPaneMutexBeforeClosingContent() = runTest(testDispatcher) {
        val enteredScan = CompletableDeferred<Unit>()
        val allowExit = CompletableDeferred<Unit>()
        lateinit var content: FakeLogContent
        content =
            FakeLogContent(
                lineCount = 3,
                onScan = { _, _, _ ->
                    content.inFlight = true
                    enteredScan.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        withContext(NonCancellable) { allowExit.await() }
                        content.inFlight = false
                    }
                },
            )
        val source = FakeLogSource(openProvider = { Result.success(content) })
        val store = ViewModelStore()
        val vm = createViewModel(source, store = store)

        vm.open(LogTab.MODULES)
        advanceUntilIdle()

        vm.toggleLevel(LogTab.MODULES, LogLevel.ERROR)
        runCurrent()
        assertTrue(enteredScan.isCompleted)
        assertTrue(content.inFlight)

        // Trigger ViewModel.onCleared() while scan holds pane.mutex.
        store.clear()
        runCurrent()

        assertFalse("content must not be closed while mutex is held", content.closed)

        // Release the unwinding scan so pane.mutex is unlocked and close can proceed.
        allowExit.complete(Unit)
        advanceUntilIdle()

        assertTrue("content must be closed once mutex is released", content.closed)
        assertFalse("close() raced an in-flight read/scan", content.closedWhileInFlight)
    }

    private class FakeLogContent(
        private val lineCount: Int,
        private val onIndex: (suspend () -> LogIndex)? = null,
        private val onReadRows: (suspend (LogIndex, IntArray) -> List<LogRow>)? = null,
        private val onScan: (suspend (LogIndex, LogQuery, (Float) -> Unit) -> LogScanResult)? = null,
    ) : LogContent {
        var inFlight = false
        var closed = false
        var closedWhileInFlight = false

        override suspend fun index(): LogIndex =
            onIndex?.invoke() ?: LogIndex(LongArray(lineCount + 1) { it.toLong() }, droppedLeading = 0)

        override suspend fun readRows(index: LogIndex, lines: IntArray): List<LogRow> =
            onReadRows?.invoke(index, lines) ?: lines.map { sampleEntry(it) }

        override fun entryStart(index: LogIndex, line: Int): Int = line

        override suspend fun scan(
            index: LogIndex,
            query: LogQuery,
            onProgress: (Float) -> Unit,
        ): LogScanResult =
            onScan?.invoke(index, query, onProgress) ?: LogScanResult(matches = null, facets = LogFacets())

        override fun close() {
            if (inFlight) closedWhileInFlight = true
            closed = true
        }

        companion object {
            fun sampleEntry(line: Int): LogRow.Entry =
                LogRow.Entry(
                    index = line,
                    date = "2026-01-01",
                    time = "00:00:00.000",
                    uid = 1000,
                    pid = 1,
                    tid = 1,
                    level = LogLevel.INFO,
                    tag = "VectorTest",
                    message = "line $line",
                )
        }
    }

    private class FakeLogSource(
        private val openProvider: suspend (Boolean) -> Result<LogContent?>,
        private val onWriterLabel: (Int) -> String? = { null },
    ) : LogSource {
        override suspend fun parts(verbose: Boolean): List<String> = listOf("live")

        override fun writerLabel(uid: Int): String? = onWriterLabel(uid)

        override suspend fun open(verbose: Boolean, part: String?): Result<LogContent?> =
            openProvider(verbose)

        override val canConfigureVerbose: Boolean = false

        override suspend fun isVerboseEnabled(): Boolean = false

        override suspend fun setVerboseEnabled(enabled: Boolean): Boolean = enabled

        override val canSaveArchive: Boolean = false
        override val archiveMimeType: String = "application/zip"

        override fun archiveName(): String = "logs.zip"

        override suspend fun saveArchive(uri: Uri, verbose: Boolean): Result<Unit> =
            Result.success(Unit)

        override val resetKind: LogResetKind? = null

        override suspend fun reset(verbose: Boolean): Boolean = true

        override val wordWrap: StateFlow<Boolean> = MutableStateFlow(false)
        override val tracesInline: StateFlow<Boolean> = MutableStateFlow(true)

        override fun setWordWrap(enabled: Boolean) = Unit

        override fun setTracesInline(inline: Boolean) = Unit
    }
}
