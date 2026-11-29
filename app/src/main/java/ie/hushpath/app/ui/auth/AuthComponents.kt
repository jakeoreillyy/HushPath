package ie.hushpath.app.ui.auth

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ie.hushpath.app.R
import ie.hushpath.app.data.api.errorMessageRes

// App name shows on both login and create account
@Composable
fun AuthHeader(spaceBelow: Dp) {
    Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.login_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(spaceBelow))
}

@Composable
fun AuthTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        singleLine = true
    )
}

// Share password toggle
@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    showPassword: Boolean,
    onToggleShowPassword: () -> Unit,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = supportingText?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            // TextButton's own labelLarge style, the Material style for button text.
            TextButton(onClick = onToggleShowPassword) {
                Text(stringResource(if (showPassword) R.string.hide else R.string.show))
            }
        },
        singleLine = true
    )
}

// The text for an error, in the app language. A code the app doesn't know falls back to the server's own
// text, and then to a generic "server unreachable".
@Composable
internal fun authErrorText(error: AuthError): String = when (error) {
    AuthError.FillAllFields -> stringResource(R.string.error_fill_all_fields)
    AuthError.PasswordsMismatch -> stringResource(R.string.error_passwords_mismatch)
    is AuthError.Server -> errorMessageRes(error.code)?.let { stringResource(it) }
        ?: error.message
        ?: stringResource(R.string.error_server_unreachable)
}
