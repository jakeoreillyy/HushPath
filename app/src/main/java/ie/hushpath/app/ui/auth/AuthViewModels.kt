package ie.hushpath.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.data.api.ClientApiResponse
import ie.hushpath.app.data.api.ClientAuthRequest
import ie.hushpath.app.data.api.ClientAuthResponse
import ie.hushpath.app.data.api.HushPathApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Why a sign-in or sign-up didn't go through. The screen turns it into text with string resources,
// so the ViewModels hold no Android resources and can be tested on the JVM.
sealed interface AuthError {
    data object FillAllFields : AuthError
    data object PasswordsMismatch : AuthError
    /** The server said no. [code] is its stable identifier and [message] its English text, either may be missing. */
    data class Server(val code: String?, val message: String?) : AuthError
}

private fun ClientApiResponse<ClientAuthResponse>.toError() = AuthError.Server(code, error)

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val showPassword: Boolean = false,
    val isLoading: Boolean = false,
    val error: AuthError? = null,
    /**
     * True once the user is signed in. The screen navigates on it, and never needs to reset it:
     * that navigation removes the screen and this ViewModel with it.
     */
    val signedIn: Boolean = false
)

// The request runs in viewModelScope, so rotating the phone doesn't cancel it.
class LoginViewModel(
    private val apiClient: HushPathApiClient = HushPathApiClient.instance
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onEmailChange(value: String) = _uiState.update { it.copy(email = value, error = null) }

    fun onPasswordChange(value: String) = _uiState.update { it.copy(password = value, error = null) }

    fun toggleShowPassword() = _uiState.update { it.copy(showPassword = !it.showPassword) }

    fun login() {
        val state = _uiState.value
        if (state.isLoading) return
        if (state.email.isBlank() || state.password.isBlank()) {
            _uiState.update { it.copy(error = AuthError.FillAllFields) }
            return
        }
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val response = apiClient.login(ClientAuthRequest(state.email.trim(), state.password))
            _uiState.update {
                if (response.success && response.data != null) it.copy(isLoading = false, signedIn = true)
                else it.copy(isLoading = false, error = response.toError())
            }
        }
    }

    fun continueAsGuest() = apiClient.continueAsGuest()
}

data class CreateAccountUiState(
    val firstName: String = "",
    val lastName: String = "",
    val email: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val showPassword: Boolean = false,
    val isLoading: Boolean = false,
    val error: AuthError? = null,
    /** True once the account exists and the user is signed in. See [LoginUiState.signedIn]. */
    val signedIn: Boolean = false
)

class CreateAccountViewModel(
    private val apiClient: HushPathApiClient = HushPathApiClient.instance
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateAccountUiState())
    val uiState: StateFlow<CreateAccountUiState> = _uiState.asStateFlow()

    fun onFirstNameChange(value: String) = _uiState.update { it.copy(firstName = value, error = null) }

    fun onLastNameChange(value: String) = _uiState.update { it.copy(lastName = value, error = null) }

    fun onEmailChange(value: String) = _uiState.update { it.copy(email = value, error = null) }

    fun onPasswordChange(value: String) = _uiState.update { it.copy(password = value, error = null) }

    fun onConfirmPasswordChange(value: String) = _uiState.update { it.copy(confirmPassword = value, error = null) }

    fun toggleShowPassword() = _uiState.update { it.copy(showPassword = !it.showPassword) }

    fun createAccount() {
        val state = _uiState.value
        if (state.isLoading) return
        if (state.firstName.isBlank() || state.email.isBlank() || state.password.isBlank() || state.confirmPassword.isBlank()) {
            _uiState.update { it.copy(error = AuthError.FillAllFields) }
            return
        }
        if (state.password != state.confirmPassword) {
            _uiState.update { it.copy(error = AuthError.PasswordsMismatch) }
            return
        }
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val response = apiClient.register(
                ClientAuthRequest(
                    email = state.email.trim(),
                    password = state.password,
                    username = "${state.firstName.trim()} ${state.lastName.trim()}".trim()
                )
            )
            _uiState.update {
                if (response.success && response.data != null) it.copy(isLoading = false, signedIn = true)
                else it.copy(isLoading = false, error = response.toError())
            }
        }
    }

    fun continueAsGuest() = apiClient.continueAsGuest()
}
