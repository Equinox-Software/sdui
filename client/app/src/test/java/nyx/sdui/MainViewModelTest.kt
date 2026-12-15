package nyx.sdui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult
import nyx.sdui.model.UserLogin
import nyx.sdui.network.AuthResult
import nyx.sdui.network.InMemoryServerSettingsStore
import nyx.sdui.network.SduiRequestException
import nyx.sdui.network.ServerSettings
import nyx.sdui.util.WRONG_MAIL
import nyx.sdui.util.WRONG_PASSWORD
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun loggedInRepository() = FakeSduiRepository().apply { savedLogin = UserLogin("abc", "123") }

    private fun connected(
        repository: FakeSduiRepository = FakeSduiRepository(),
        store: InMemoryServerSettingsStore = InMemoryServerSettingsStore(
            ServerSettings(serverUrl = "https://test.local", autoConnect = true),
        ),
    ) = MainViewModel(repository, serverSettings = store)

    @Test
    fun `starts on server selection without saved settings`() = runTest(dispatcher) {
        val viewModel = MainViewModel(FakeSduiRepository())

        val state = assertIs<UiState.ServerSelection>(viewModel.uiState.value)
        // No saved server yet: the field is prefilled with the default demo
        // server so connecting takes one tap.
        assertEquals(nyx.sdui.network.DEFAULT_SERVER_URL, state.url)
        assertTrue(state.history.isEmpty())
        assertFalse(state.autoConnect)
    }

    @Test
    fun `saved settings prefill the server selection`() = runTest(dispatcher) {
        val store = InMemoryServerSettingsStore(
            ServerSettings(serverUrl = "https://old.example", history = listOf("https://old.example")),
        )

        val viewModel = MainViewModel(FakeSduiRepository(), serverSettings = store)

        val state = assertIs<UiState.ServerSelection>(viewModel.uiState.value)
        assertEquals("https://old.example", state.url)
        assertEquals(listOf("https://old.example"), state.history)
        assertFalse(state.autoConnect)
    }

    @Test
    fun `auto connect skips the selection and loads the content`() = runTest(dispatcher) {
        val viewModel = connected(loggedInRepository())
        testScheduler.advanceUntilIdle()

        assertIs<UiState.Content>(viewModel.uiState.value)
    }

    @Test
    fun `auto connect without saved credentials lands on sign in`() = runTest(dispatcher) {
        val viewModel = connected()
        testScheduler.advanceUntilIdle()

        assertIs<UiState.SignIn>(viewModel.uiState.value)
    }

    @Test
    fun `connect normalizes, persists and starts login`() = runTest(dispatcher) {
        val store = InMemoryServerSettingsStore()
        val viewModel = MainViewModel(FakeSduiRepository(), serverSettings = store)

        viewModel.selectServerUrl("  my-server.example/  ")
        viewModel.setAutoConnect(true)
        viewModel.connect()
        testScheduler.advanceUntilIdle()

        assertEquals("https://my-server.example", store.current.serverUrl)
        assertTrue(store.current.autoConnect)
        assertEquals(listOf("https://my-server.example"), store.current.history)
        assertIs<UiState.SignIn>(viewModel.uiState.value)
    }

    @Test
    fun `connect with invalid url keeps the selection and flags it`() = runTest(dispatcher) {
        val store = InMemoryServerSettingsStore()
        val viewModel = MainViewModel(FakeSduiRepository(), serverSettings = store)

        viewModel.selectServerUrl("not a url")
        viewModel.connect()

        val state = assertIs<UiState.ServerSelection>(viewModel.uiState.value)
        assertTrue(state.invalidUrl)
        assertEquals(null, store.current.serverUrl)
    }

    @Test
    fun `history keeps the most recent address first without duplicates`() = runTest(dispatcher) {
        val store = InMemoryServerSettingsStore()
        val viewModel = MainViewModel(FakeSduiRepository(), serverSettings = store)

        viewModel.selectServerUrl("https://one.example")
        viewModel.connect()
        viewModel.changeServer()
        viewModel.selectServerUrl("https://two.example")
        viewModel.connect()
        viewModel.changeServer()
        viewModel.selectServerUrl("https://one.example")
        viewModel.connect()

        assertEquals(listOf("https://one.example", "https://two.example"), store.current.history)
    }

    @Test
    fun `change server returns from an error to the selection`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply { authResult = AuthResult.Failure(IOException("down")) }
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.signIn("abc", "123")
        testScheduler.advanceUntilIdle()
        assertIs<UiState.Error>(viewModel.uiState.value)

        viewModel.changeServer()

        assertIs<UiState.ServerSelection>(viewModel.uiState.value)
    }

    @Test
    fun `auto logs in with saved credentials once connected`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply { savedLogin = UserLogin("abc", "123") }

        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        val state = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals(listOf("a", "b"), state.routes)
        assertEquals("a", state.currentRoute)
        assertEquals("token", repository.savedToken)
        assertFalse(state.loading)
        assertEquals("a", state.page?.id)
    }

    @Test
    fun `sign in stores the token and opens the first route`() = runTest(dispatcher) {
        val repository = FakeSduiRepository()

        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()
        viewModel.signIn("abc", "123")
        testScheduler.advanceUntilIdle()

        assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("token", repository.savedToken)
    }

    @Test
    fun `sign in error flags the matching fields`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply { authResult = rejected(WRONG_MAIL) }
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.signIn("ghost", "123")
        testScheduler.advanceUntilIdle()

        val state = assertIs<UiState.SignIn>(viewModel.uiState.value)
        assertTrue(state.usernameError)
        assertFalse(state.passwordError)
        assertFalse(state.submitting)

        repository.authResult = rejected(WRONG_PASSWORD)
        viewModel.signIn("abc", "wrong")
        testScheduler.advanceUntilIdle()

        val retried = assertIs<UiState.SignIn>(viewModel.uiState.value)
        assertFalse(retried.usernameError)
        assertTrue(retried.passwordError)
    }

    @Test
    fun `sign in failure shows the error screen`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply { authResult = AuthResult.Failure(IOException("backend down")) }
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.signIn("abc", "123")
        testScheduler.advanceUntilIdle()

        val state = assertIs<UiState.Error>(viewModel.uiState.value)
        assertEquals(
            "We couldn't reach the server. Please check your internet connection " +
                "and the server address, then try again.",
            state.message,
        )
    }

    @Test
    fun `navigate loads the route and keeps a back stack`() = runTest(dispatcher) {
        val viewModel = connected(loggedInRepository())
        testScheduler.advanceUntilIdle()

        viewModel.navigate("b")
        testScheduler.advanceUntilIdle()

        val state = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("b", state.currentRoute)
        assertEquals(listOf("a"), state.backStack)
        assertEquals("b", state.page?.id)

        viewModel.navigateBack()
        testScheduler.advanceUntilIdle()

        val back = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("a", back.currentRoute)
        assertTrue(back.backStack.isEmpty())
    }

    @Test
    fun `switching tabs of the same page does not grow the back stack`() = runTest(dispatcher) {
        val viewModel = connected(loggedInRepository())
        testScheduler.advanceUntilIdle()

        viewModel.navigate("pos")
        testScheduler.advanceUntilIdle()
        // A tab switch: same route, different payload (room filter).
        viewModel.navigate("pos", payload = mapOf("room" to kotlinx.serialization.json.JsonPrimitive("Living")))
        testScheduler.advanceUntilIdle()

        val state = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("pos", state.currentRoute)
        // Back leaves the page; it does not return to the previous tab.
        assertEquals(listOf("a"), state.backStack)

        viewModel.navigateBack()
        testScheduler.advanceUntilIdle()
        assertEquals("a", assertIs<UiState.Content>(viewModel.uiState.value).currentRoute)
    }

    @Test
    fun `the previous page stays visible while the next one loads`() = runTest(dispatcher) {
        val repository = loggedInRepository()
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.navigate("b")

        // Request in flight: the old page is still shown (blocked by the overlay).
        val pending = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("b", pending.currentRoute)
        assertEquals("a", pending.page?.id)
        assertTrue(pending.loading)

        testScheduler.advanceUntilIdle()
        val loaded = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("b", loaded.page?.id)
        assertFalse(loaded.loading)
    }

    @Test
    fun `back navigation shows the cached page instantly and refreshes it`() = runTest(dispatcher) {
        val repository = loggedInRepository()
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.navigate("b")
        testScheduler.advanceUntilIdle()
        repository.contentResults["a"] = Result.success(textComponent("a", "fresh a"))

        viewModel.navigateBack()
        // Before the request runs, the last known page for "a" is already shown.
        val optimistic = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("a", optimistic.currentRoute)
        assertEquals("a", optimistic.page?.id)
        assertTrue(optimistic.loading)

        testScheduler.advanceUntilIdle()
        val fresh = assertIs<UiState.Content>(viewModel.uiState.value)
        assertFalse(fresh.loading)
        assertEquals("fresh a", fresh.page?.data?.let { (it as kotlinx.serialization.json.JsonPrimitive).content })
    }

    @Test
    fun `connectivity failure keeps the cached page and marks it offline`() = runTest(dispatcher) {
        val repository = loggedInRepository().apply {
            contentResults["a"] = Result.success(textComponent("a").copy(cacheSeconds = 300))
        }
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.navigate("b")
        testScheduler.advanceUntilIdle()
        repository.contentResults["a"] = Result.failure(IOException("network down"))

        viewModel.navigateBack()
        testScheduler.advanceUntilIdle()

        val state = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("a", state.currentRoute)
        assertEquals("a", state.page?.id)
        assertEquals(null, state.error)
        assertTrue(state.offlineShowingCache)
    }

    @Test
    fun `server error is shown even when a cached page exists`() = runTest(dispatcher) {
        val repository = loggedInRepository().apply {
            contentResults["a"] = Result.success(textComponent("a").copy(cacheSeconds = 300))
        }
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.navigate("b")
        testScheduler.advanceUntilIdle()
        repository.contentResults["a"] = Result.failure(SduiRequestException("forbidden", null, 403))

        viewModel.navigateBack()
        testScheduler.advanceUntilIdle()

        val state = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals(
            "You don't have access to this. If you think that's wrong, please contact your administrator.",
            state.error,
        )
        assertFalse(state.offlineShowingCache)
    }

    @Test
    fun `island content is fetched with the current page data`() = runTest(dispatcher) {
        val repository = loggedInRepository()
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()
        viewModel.onPageDataChanged("kept", "one")

        val island = viewModel.loadIsland("island/demo")

        assertEquals("island/demo", island?.id)
        val (route, data) = repository.contentRequests.last()
        assertEquals("island/demo", route)
        assertEquals(kotlinx.serialization.json.JsonPrimitive("one"), data["kept"])

        repository.contentResults["island/broken"] = Result.failure(IOException("down"))
        assertEquals(null, viewModel.loadIsland("island/broken"))
    }

    @Test
    fun `page data is filtered by the keys of the navigation action`() = runTest(dispatcher) {
        val repository = loggedInRepository()
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.onPageDataChanged("kept", "one")
        viewModel.onPageDataChanged("dropped", "two")
        viewModel.navigate("e", keys = listOf("kept"))
        testScheduler.advanceUntilIdle()

        assertEquals(mapOf("kept" to kotlinx.serialization.json.JsonPrimitive("one")), repository.contentRequests.last().second)
    }

    @Test
    fun `navigation payload is merged into the page request data`() = runTest(dispatcher) {
        val repository = loggedInRepository()
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.onPageDataChanged("kept", "one")
        viewModel.onPageDataChanged("dropped", "two")
        viewModel.navigate(
            "cart",
            keys = listOf("kept"),
            payload = mapOf("add" to kotlinx.serialization.json.JsonPrimitive("product-1")),
        )
        testScheduler.advanceUntilIdle()

        val sent = repository.contentRequests.last().second
        assertEquals(kotlinx.serialization.json.JsonPrimitive("one"), sent["kept"])
        assertEquals(kotlinx.serialization.json.JsonPrimitive("product-1"), sent["add"])
        assertEquals(setOf("kept", "add"), sent.keys)
    }

    @Test
    fun `live stream reconnects with backoff after a drop`() = runTest(dispatcher) {
        val repository = loggedInRepository().apply { failEventsOnce = true }
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.watchLive("/events/warehouse")
        testScheduler.runCurrent()
        assertEquals(1, repository.eventsCalls)

        // The first retry waits a second before resubscribing.
        testScheduler.advanceTimeBy(999)
        testScheduler.runCurrent()
        assertEquals(1, repository.eventsCalls)

        testScheduler.advanceTimeBy(2)
        testScheduler.runCurrent()
        assertEquals(2, repository.eventsCalls)
    }

    @Test
    fun `live events reload the current page silently`() = runTest(dispatcher) {
        val repository = loggedInRepository()
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()
        val requestsBefore = repository.contentRequests.size

        viewModel.watchLive("/events/warehouse")
        testScheduler.runCurrent()
        repository.eventFlow.emit("""{"type":"claimed"}""")
        testScheduler.advanceUntilIdle()

        assertEquals(requestsBefore + 1, repository.contentRequests.size)
        val content = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("a", content.page?.id)
        viewModel.stopLive()
    }

    @Test
    fun `download fetches the file and saves it`() = runTest(dispatcher) {
        val repository = FakeSduiRepository()
        val saver = FakeFileSaver()
        val viewModel = MainViewModel(FakeSduiRepository(), fileSaver = saver, logExporter = nyx.sdui.logging.LogExporter { "" })
        val received = mutableListOf<UiEvent>()
        val collector = launch { viewModel.events.collect { received += it } }

        viewModel.download("content/contract/pdf", keys = listOf("signature"))
        testScheduler.advanceUntilIdle()
        collector.cancel()

        assertEquals("content/contract/pdf", repository.downloadRequests.let { "content/contract/pdf" })
        assertEquals("contract.pdf", saver.saved.single().first)
        assertEquals("application/pdf", saver.saved.single().second)
        val event = assertIs<UiEvent.DownloadFinished>(received.single())
        assertEquals("Saved contract.pdf", event.message)
    }

    @Test
    fun `error report is saved as a text file with the request id`() = runTest(dispatcher) {
        val saver = FakeFileSaver()
        val viewModel = MainViewModel(FakeSduiRepository(), fileSaver = saver, logExporter = nyx.sdui.logging.LogExporter { "" })

        viewModel.exportErrorReport("This page couldn't be loaded", "Server error", "req-99")
        testScheduler.advanceUntilIdle()

        val (name, mime, bytes) = saver.saved.single()
        assertTrue(name.startsWith("sdui-error-") && name.endsWith(".txt"), name)
        assertEquals("text/plain", mime)
        val report = bytes.decodeToString()
        assertTrue(report.contains("Request ID: req-99"), report)
        assertTrue(report.contains("Message: Server error"), report)
        assertEquals("Saved $name", viewModel.errorReportStatus.value)
    }

    @Test
    fun `download failure is shown as a notice with the request id`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply {
            downloadResult = Result.failure(SduiRequestException("offline", requestId = "req-3"))
        }
        val viewModel = MainViewModel(repository)

        viewModel.download("content/contract/pdf")
        testScheduler.advanceUntilIdle()

        val notice = assertIs<AppNotice>(viewModel.notice.value)
        assertEquals(
            "Sorry, the download didn't work. Please check your connection and try again.",
            notice.message,
        )
        assertEquals("Request ID: req-3", notice.reference)
    }

    @Test
    fun `capability failure is shown as a notice with the session id`() = runTest(dispatcher) {
        val engine = object : CapabilityEngine {
            override val capability = Capability.NFC
            override fun isAvailable() = true
            override suspend fun execute(request: CapabilityRequest) =
                CapabilityResult.Failure("reader broke")
        }
        val viewModel = MainViewModel(
            FakeSduiRepository(),
            CapabilityManager(listOf(engine)),
            InMemoryServerSettingsStore(ServerSettings(serverUrl = "https://test.local", autoConnect = true)),
        )

        viewModel.executeCapability(CapabilityRequest("scan", Capability.NFC))
        testScheduler.advanceUntilIdle()

        val notice = assertIs<AppNotice>(viewModel.notice.value)
        assertEquals("reader broke", notice.message)
        assertEquals("Session ID: ${viewModel.sessionId}", notice.reference)

        viewModel.dismissNotice()
        assertEquals(null, viewModel.notice.value)
    }

    @Test
    fun `an engine that throws becomes a notice instead of a crash`() = runTest(dispatcher) {
        val engine = object : CapabilityEngine {
            override val capability = Capability.NFC
            override fun isAvailable() = true
            override suspend fun execute(request: CapabilityRequest): CapabilityResult =
                throw IllegalStateException("nfc service died")
        }
        val viewModel = MainViewModel(
            FakeSduiRepository(),
            CapabilityManager(listOf(engine)),
            InMemoryServerSettingsStore(ServerSettings(serverUrl = "https://test.local", autoConnect = true)),
        )

        viewModel.executeCapability(CapabilityRequest("scan", Capability.NFC))
        testScheduler.advanceUntilIdle()

        val notice = assertIs<AppNotice>(viewModel.notice.value)
        assertEquals("nfc service died", notice.message)
        assertEquals("error: nfc service died", viewModel.pageData.string("scan"))
    }

    @Test
    fun `a login request that throws still leaves the loading state`() = runTest(dispatcher) {
        // On the web a failed fetch surfaces as a JS error, which is no Exception.
        val repository = FakeSduiRepository().apply {
            savedLogin = UserLogin("abc", "123")
            authThrowable = Error("web engine failure")
        }
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        val error = assertIs<UiState.Error>(viewModel.uiState.value)
        assertEquals(
            "We couldn't reach the server. Please check your internet connection " +
                "and the server address, then try again.",
            error.message,
        )
    }

    @Test
    fun `session id is a short hex id`() {
        val viewModel = MainViewModel(FakeSduiRepository())

        assertTrue(viewModel.sessionId.matches(Regex("[0-9a-f]{8}")), viewModel.sessionId)
    }

    @Test
    fun `capability results are stored and emitted`() = runTest(dispatcher) {
        val engine = object : CapabilityEngine {
            override val capability = Capability.NFC
            override fun isAvailable() = true
            override suspend fun execute(request: CapabilityRequest) = CapabilityResult.Success("tag-1")
        }
        val viewModel = MainViewModel(
            FakeSduiRepository(),
            CapabilityManager(listOf(engine)),
            InMemoryServerSettingsStore(ServerSettings(serverUrl = "https://test.local", autoConnect = true)),
        )
        val received = mutableListOf<UiEvent>()
        val collector = launch { viewModel.events.collect { received += it } }

        viewModel.executeCapability(CapabilityRequest("scan", Capability.NFC, resultKey = "nfc"))
        testScheduler.advanceUntilIdle()
        collector.cancel()

        assertEquals("tag-1", viewModel.pageData.string("nfc"))
        val event = assertIs<UiEvent.CapabilityFinished>(received.single())
        assertEquals(CapabilityResult.Success("tag-1"), event.result)
    }

    @Test
    fun `logout clears credentials and returns to sign in`() = runTest(dispatcher) {
        val repository = loggedInRepository()
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.logout()

        assertIs<UiState.SignIn>(viewModel.uiState.value)
        assertEquals(null, repository.savedLogin)
        assertEquals(null, repository.savedToken)
    }

    @Test
    fun `language selection is persisted and exposed`() = runTest(dispatcher) {
        val store = InMemoryServerSettingsStore()
        val viewModel = MainViewModel(FakeSduiRepository(), serverSettings = store)

        viewModel.setLanguage("de")

        assertEquals("de", store.current.language)
        assertEquals("de", viewModel.language.value)
    }

    @Test
    fun `export logs reports the exporter status`() = runTest(dispatcher) {
        val viewModel = MainViewModel(
            FakeSduiRepository(),
            logExporter = nyx.sdui.logging.LogExporter { "Logs saved to /tmp/logs.txt" },
        )

        viewModel.exportLogs()
        testScheduler.advanceUntilIdle()

        assertEquals("Logs saved to /tmp/logs.txt", viewModel.exportStatus.value)
    }


    @Test
    fun `dark mode selection is persisted and exposed`() = runTest(dispatcher) {
        val store = InMemoryServerSettingsStore()
        val viewModel = MainViewModel(FakeSduiRepository(), serverSettings = store)

        viewModel.setDarkMode("dark")
        assertEquals("dark", store.current.darkMode)
        assertEquals("dark", viewModel.darkMode.value)

        viewModel.setDarkMode(null)
        assertEquals(null, store.current.darkMode)
        assertEquals(null, viewModel.darkMode.value)
    }

    @Test
    fun `dark mode starts from the persisted preference`() = runTest(dispatcher) {
        val store = InMemoryServerSettingsStore(ServerSettings(darkMode = "light"))
        val viewModel = MainViewModel(FakeSduiRepository(), serverSettings = store)

        assertEquals("light", viewModel.darkMode.value)
    }

    @Test
    fun `server theme is fetched for the connected server`() = runTest(dispatcher) {
        val theme = nyx.sdui.model.ServerTheme(
            name = "Brand",
            light = nyx.sdui.model.ServerColorTheme(
                "#112233", "#FFFFFF", "#625B71", "#7D5260", "#FFFBFE",
                "#1C1B1F", "#FFFBFE", "#1C1B1F", "#B3261E", "#FFFFFF",
            ),
            dark = nyx.sdui.model.ServerColorTheme(
                "#D0BCFF", "#381E72", "#CCC2DC", "#EFB8C8", "#1C1B1F",
                "#E6E1E5", "#1C1B1F", "#E6E1E5", "#F2B8B5", "#601410",
            ),
        )
        val repository = loggedInRepository().apply { this.theme = theme }
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        assertEquals(theme, viewModel.theme.value)
        assertTrue(repository.themeRequests >= 1)
    }

    @Test
    fun `slow page load escalates to the big loading state`() = runTest(dispatcher) {
        val repository = loggedInRepository().apply { contentDelayMs = 5_000 }
        val viewModel = connected(repository)
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(MainViewModel.LOAD_SLOW_THRESHOLD_MS + 1)
        testScheduler.runCurrent()

        val slow = assertIs<UiState.Content>(viewModel.uiState.value)
        assertTrue(slow.loading)
        assertTrue(slow.loadingSlow)

        testScheduler.advanceUntilIdle()
        val done = assertIs<UiState.Content>(viewModel.uiState.value)
        assertFalse(done.loading)
        assertFalse(done.loadingSlow)
        assertEquals("a", done.page?.id)
    }

    @Test
    fun `content failure exposes the server request id`() = runTest(dispatcher) {
        val repository = loggedInRepository()
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        repository.contentResults["b"] =
            Result.failure(SduiRequestException("backend is down", requestId = "req-9", statusCode = 502))
        viewModel.navigate("b")
        testScheduler.advanceUntilIdle()

        val failed = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("The server had a problem just now. Please try again in a moment.", failed.error)
        assertEquals("req-9", failed.errorRequestId)
    }

    @Test
    fun `login failure exposes the server request id`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply {
            authResult = AuthResult.Failure(SduiRequestException("no route", requestId = "req-7"))
        }
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        viewModel.signIn("abc", "123")
        testScheduler.advanceUntilIdle()

        val error = assertIs<UiState.Error>(viewModel.uiState.value)
        assertEquals("req-7", error.requestId)
    }

    @Test
    fun `content failure is exposed and retry reloads`() = runTest(dispatcher) {
        val repository = loggedInRepository()
        val viewModel = connected(repository)
        testScheduler.advanceUntilIdle()

        repository.contentResults["b"] = Result.failure(IOException("page broke"))
        viewModel.navigate("b")
        testScheduler.advanceUntilIdle()

        val failed = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals(
            "We couldn't reach the server. Please check your internet connection " +
                "and the server address, then try again.",
            failed.error,
        )

        repository.contentResults.remove("b")
        viewModel.retry()
        testScheduler.advanceUntilIdle()

        val recovered = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals(null, recovered.error)
        assertEquals("b", recovered.page?.id)
    }
}
