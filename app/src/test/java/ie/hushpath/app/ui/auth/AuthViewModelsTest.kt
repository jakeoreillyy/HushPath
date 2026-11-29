package ie.hushpath.app.ui.auth

import ie.hushpath.app.data.api.HushPathApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private const val OkBody =
    """{"success":true,"data":{"token":"t","user":{"id":"u1","username":"Ann Lee","email":"a@b.ie"}}}"""

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelsTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    // The mock engine answers on its own thread, so wait for the request to finish.
    private fun LoginViewModel.awaitDone() = runBlocking { withTimeout(5_000) { uiState.first { !it.isLoading } } }

    private fun CreateAccountViewModel.awaitDone() = runBlocking { withTimeout(5_000) { uiState.first { !it.isLoading } } }

    private fun client(status: HttpStatusCode = HttpStatusCode.OK, body: String = OkBody) =
        HushPathApiClient("http://test", MockEngine { respond(body, status, jsonHeaders) })

    @Test
    fun loginWithBlankFieldsAsksForThemWithoutARequest() {
        var requests = 0
        val vm = LoginViewModel(
            HushPathApiClient("http://test", MockEngine { requests++; respond(OkBody, HttpStatusCode.OK, jsonHeaders) })
        )
        vm.onEmailChange("a@b.ie")

        vm.login()

        assertEquals(AuthError.FillAllFields, vm.uiState.value.error)
        assertEquals(0, requests)
    }

    @Test
    fun loginSignsInAndClientHoldsTheToken() {
        val api = client()
        val vm = LoginViewModel(api)
        vm.onEmailChange(" a@b.ie ")
        vm.onPasswordChange("secret")

        vm.login()
        vm.awaitDone()

        assertTrue(vm.uiState.value.signedIn)
        assertFalse(vm.uiState.value.isLoading)
        assertEquals("t", api.authToken)
    }

    @Test
    fun loginFailureKeepsTheServerCodeAndMessage() {
        val vm = LoginViewModel(
            client(
                HttpStatusCode.Unauthorized,
                """{"success":false,"error":"Invalid email or password","code":"INVALID_CREDENTIALS"}"""
            )
        )
        vm.onEmailChange("a@b.ie")
        vm.onPasswordChange("wrong")

        vm.login()
        vm.awaitDone()

        assertEquals(AuthError.Server("INVALID_CREDENTIALS", "Invalid email or password"), vm.uiState.value.error)
        assertFalse(vm.uiState.value.signedIn)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun typingClearsTheError() {
        val vm = LoginViewModel(client())
        vm.login()
        assertNotNull(vm.uiState.value.error)

        vm.onEmailChange("a")

        assertNull(vm.uiState.value.error)
    }

    @Test
    fun aSecondLoginWhileOneIsRunningIsIgnored() {
        val gate = CompletableDeferred<Unit>()
        var requests = 0
        val vm = LoginViewModel(
            HushPathApiClient(
                "http://test",
                MockEngine { requests++; gate.await(); respond(OkBody, HttpStatusCode.OK, jsonHeaders) }
            )
        )
        vm.onEmailChange("a@b.ie")
        vm.onPasswordChange("secret")

        vm.login()
        assertTrue(vm.uiState.value.isLoading)
        vm.login()
        gate.complete(Unit)
        vm.awaitDone()

        assertEquals(1, requests)
    }

    @Test
    fun continueAsGuestMarksTheClientAsGuest() {
        val api = client().apply { authToken = "old" }

        LoginViewModel(api).continueAsGuest()

        assertTrue(api.isGuest)
        assertNull(api.authToken)
    }

    @Test
    fun registerChecksFieldsThenPasswordMatch() {
        val vm = CreateAccountViewModel(client())
        vm.onFirstNameChange("Ann")

        vm.createAccount()
        assertEquals(AuthError.FillAllFields, vm.uiState.value.error)

        vm.onEmailChange("a@b.ie")
        vm.onPasswordChange("password123")
        vm.onConfirmPasswordChange("different")
        vm.createAccount()
        assertEquals(AuthError.PasswordsMismatch, vm.uiState.value.error)
    }

    @Test
    fun registerSignsInAfterSuccess() {
        val api = client()
        val vm = CreateAccountViewModel(api)
        vm.onFirstNameChange(" Ann ")
        vm.onLastNameChange("Lee")
        vm.onEmailChange("a@b.ie")
        vm.onPasswordChange("password123")
        vm.onConfirmPasswordChange("password123")

        vm.createAccount()
        vm.awaitDone()

        assertTrue(vm.uiState.value.signedIn)
        assertEquals("t", api.authToken)
    }

    @Test
    fun registerFailureShowsTheServerError() {
        val vm = CreateAccountViewModel(
            client(HttpStatusCode.Conflict, """{"success":false,"error":"taken","code":"EMAIL_TAKEN"}""")
        )
        vm.onFirstNameChange("Ann")
        vm.onEmailChange("a@b.ie")
        vm.onPasswordChange("password123")
        vm.onConfirmPasswordChange("password123")

        vm.createAccount()
        vm.awaitDone()

        assertEquals(AuthError.Server("EMAIL_TAKEN", "taken"), vm.uiState.value.error)
        assertFalse(vm.uiState.value.signedIn)
    }
}
