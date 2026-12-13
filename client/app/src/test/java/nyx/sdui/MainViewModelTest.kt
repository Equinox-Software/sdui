package nyx.sdui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import nyx.sdui.model.UserLogin
import nyx.sdui.network.AuthResult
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

    @Test
    fun `starts on sign in without saved credentials`() = runTest(dispatcher) {
        val viewModel = MainViewModel(FakeSduiRepository())

        assertEquals(UiState.SignIn(), viewModel.uiState.value)
    }

    @Test
    fun `auto logs in with saved credentials`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply { savedLogin = UserLogin("abc", "123") }

        val viewModel = MainViewModel(repository)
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

        val viewModel = MainViewModel(repository)
        viewModel.signIn("abc", "123")
        testScheduler.advanceUntilIdle()

        assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("token", repository.savedToken)
    }

    @Test
    fun `sign in error flags the matching fields`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply { authResult = rejected(WRONG_MAIL) }
        val viewModel = MainViewModel(repository)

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
        val viewModel = MainViewModel(repository)

        viewModel.signIn("abc", "123")
        testScheduler.advanceUntilIdle()

        val state = assertIs<UiState.Error>(viewModel.uiState.value)
        assertEquals("backend down", state.message)
    }

    @Test
    fun `navigate loads the route and keeps a back stack`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply { savedLogin = UserLogin("abc", "123") }
        val viewModel = MainViewModel(repository)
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
    fun `page data is filtered by the keys of the navigation action`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply { savedLogin = UserLogin("abc", "123") }
        val viewModel = MainViewModel(repository)
        testScheduler.advanceUntilIdle()

        viewModel.onPageDataChanged("kept", "one")
        viewModel.onPageDataChanged("dropped", "two")
        viewModel.navigate("e", keys = listOf("kept"))
        testScheduler.advanceUntilIdle()

        assertEquals(mapOf("kept" to "one"), repository.contentRequests.last().second)
    }

    @Test
    fun `capability results are stored and emitted`() = runTest(dispatcher) {
        val engine = object : nyx.sdui.hardware.CapabilityEngine {
            override val capability = nyx.sdui.hardware.Capability.NFC
            override fun isAvailable() = true
            override suspend fun execute(request: nyx.sdui.hardware.CapabilityRequest) =
                nyx.sdui.hardware.CapabilityResult.Success("tag-1")
        }
        val viewModel = MainViewModel(FakeSduiRepository(), nyx.sdui.hardware.CapabilityManager(listOf(engine)))
        val received = mutableListOf<UiEvent>()
        val collector = launch { viewModel.events.collect { received += it } }

        viewModel.executeCapability(
            nyx.sdui.hardware.CapabilityRequest("scan", nyx.sdui.hardware.Capability.NFC, resultKey = "nfc"),
        )
        testScheduler.advanceUntilIdle()
        collector.cancel()

        assertEquals("tag-1", viewModel.pageData["nfc"])
        val event = assertIs<UiEvent.CapabilityFinished>(received.single())
        assertEquals(nyx.sdui.hardware.CapabilityResult.Success("tag-1"), event.result)
    }

    @Test
    fun `content failure is exposed and retry reloads`() = runTest(dispatcher) {
        val repository = FakeSduiRepository().apply { savedLogin = UserLogin("abc", "123") }
        val viewModel = MainViewModel(repository)
        testScheduler.advanceUntilIdle()

        repository.contentResults["b"] = Result.failure(IOException("page broke"))
        viewModel.navigate("b")
        testScheduler.advanceUntilIdle()

        val failed = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals("page broke", failed.error)

        repository.contentResults.remove("b")
        viewModel.retry()
        testScheduler.advanceUntilIdle()

        val recovered = assertIs<UiState.Content>(viewModel.uiState.value)
        assertEquals(null, recovered.error)
        assertEquals("b", recovered.page?.id)
    }
}
