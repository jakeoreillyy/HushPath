package ie.hushpath.app.ui.auth

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.hushpath.app.R
import ie.hushpath.app.data.api.ClientAuthRequest
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.api.errorMessageRes
import ie.hushpath.app.ui.theme.HushPathTheme
import kotlinx.coroutines.launch

@Composable
fun CreateAccountScreen(
    onNavigateToLogin: () -> Unit,
    onContinueAsGuest: () -> Unit,
    onCreateAccount: () -> Unit
) {
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val fillFieldsError = stringResource(R.string.error_fill_all_fields)
    val passwordMismatchError = stringResource(R.string.error_passwords_mismatch)
    val unreachableError = stringResource(R.string.error_server_unreachable)

    // safeDrawingPadding keeps content above the keyboard; the Column scrolls when it doesn't fit.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AuthHeader(spaceBelow = 32.dp)

            AuthTextField(
                value = firstName,
                onValueChange = {
                    firstName = it
                    errorMessage = null
                },
                label = stringResource(R.string.first_name_label)
            )

            Spacer(modifier = Modifier.height(16.dp))

            AuthTextField(
                value = lastName,
                onValueChange = {
                    lastName = it
                    errorMessage = null
                },
                label = stringResource(R.string.last_name_label)
            )

            Spacer(modifier = Modifier.height(16.dp))

            AuthTextField(
                value = email,
                onValueChange = {
                    email = it
                    errorMessage = null
                },
                label = stringResource(R.string.email_label)
            )

            Spacer(modifier = Modifier.height(16.dp))

            PasswordField(
                value = password,
                onValueChange = {
                    password = it
                    errorMessage = null
                },
                label = stringResource(R.string.password_label),
                showPassword = showPassword,
                onToggleShowPassword = { showPassword = !showPassword },
                supportingText = stringResource(R.string.password_requirements)
            )

            Spacer(modifier = Modifier.height(8.dp))

            PasswordField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    errorMessage = null
                },
                label = stringResource(R.string.confirm_password_label),
                showPassword = showPassword,
                onToggleShowPassword = { showPassword = !showPassword }
            )

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage.orEmpty(),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    if (firstName.isBlank() || email.isBlank() || password.isBlank() || confirmPassword.isBlank()) {
                        errorMessage = fillFieldsError
                        return@Button
                    }
                    if (password != confirmPassword) {
                        errorMessage = passwordMismatchError
                        return@Button
                    }
                    isLoading = true
                    errorMessage = null
                    scope.launch {
                        val response = HushPathApiClient.instance.register(
                            ClientAuthRequest(email = email.trim(), password = password, username = "${firstName.trim()} ${lastName.trim()}".trim())
                        )
                        isLoading = false
                        if (response.success && response.data != null) {
                            onCreateAccount()
                        } else {
                            errorMessage = errorMessageRes(response.code)?.let { resources.getString(it) }
                                ?: response.error
                                ?: unreachableError
                        }
                    }
                },
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Text(
                        text = stringResource(R.string.create_account),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Login prompt
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.already_have_account),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp
                )
                TextButton(onClick = onNavigateToLogin) {
                    Text(
                        text = stringResource(R.string.login),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Guest prompt
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.look_around_prompt),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp
                )
                TextButton(
                    onClick = {
                        HushPathApiClient.instance.continueAsGuest()
                        onContinueAsGuest()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.continue_as_guest),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun CreateAccountScreenPreview() {
    HushPathTheme {
        CreateAccountScreen(onNavigateToLogin = {}, onContinueAsGuest = {}, onCreateAccount = {})
    }
}
