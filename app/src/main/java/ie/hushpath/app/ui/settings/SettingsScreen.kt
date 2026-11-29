package ie.hushpath.app.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ie.hushpath.app.R
import ie.hushpath.app.ui.plan.SavedPlace
import ie.hushpath.app.ui.theme.HushPathTheme

@Composable
fun SettingsScreen(
    onSignIn: () -> Unit,
    onLogOut: () -> Unit,
    viewModel: SettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SettingsContent(
        uiState = uiState,
        onSignIn = onSignIn,
        onLogOut = {
            viewModel.logout()
            onLogOut()
        },
        onToggleAvoidSteps = viewModel::toggleAvoidSteps,
        onTogglePreferLitStreets = viewModel::togglePreferLitStreets,
        onTogglePreferParks = viewModel::togglePreferParks,
        onThemeChange = viewModel::setThemeOption,
        onLanguageChange = viewModel::setLanguage
    )
}

@Composable
internal fun SettingsContent(
    uiState: SettingsUiState,
    onSignIn: () -> Unit,
    onLogOut: () -> Unit,
    onToggleAvoidSteps: (Boolean) -> Unit,
    onTogglePreferLitStreets: (Boolean) -> Unit,
    onTogglePreferParks: (Boolean) -> Unit,
    onThemeChange: (ThemeOption) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        when (val state = uiState) {
            is SettingsUiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is SettingsUiState.Error -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.settings_error))
                }
            }
            is SettingsUiState.Success -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding(),
                    contentPadding = PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 64.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // Header
                    item {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Account Section
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.account_section),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = state.userEmail ?: stringResource(R.string.guest_user),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val signedIn = state.userEmail != null
                                    TextButton(onClick = {
                                        if (signedIn) {
                                            onLogOut()
                                        } else {
                                            onSignIn()
                                        }
                                    }) {
                                        Text(
                                            text = stringResource(if (signedIn) R.string.logout else R.string.login),
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Sensory Profile Toggles
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.sensory_profile_section),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                SettingsSwitchRow(
                                    label = stringResource(R.string.avoid_steps),
                                    checked = state.avoidSteps,
                                    onCheckedChange = onToggleAvoidSteps
                                )
                                SettingsSwitchRow(
                                    label = stringResource(R.string.prefer_lit_streets),
                                    checked = state.preferLitStreets,
                                    onCheckedChange = onTogglePreferLitStreets
                                )
                                SettingsSwitchRow(
                                    label = stringResource(R.string.prefer_parks),
                                    checked = state.preferParks,
                                    onCheckedChange = onTogglePreferParks
                                )
                            }
                        }
                    }

                    // Appearance & Language Section
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.appearance_language_section),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(12.dp))

                                // Dark Theme Selection
                                Text(
                                    text = stringResource(R.string.dark_theme_option),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Column(modifier = Modifier.selectableGroup()) {
                                    ThemeOption.entries.forEach { option ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 44.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .selectable(
                                                    selected = option == state.darkThemeOption,
                                                    role = Role.RadioButton,
                                                    onClick = { onThemeChange(option) }
                                                ),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(selected = option == state.darkThemeOption, onClick = null)
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(stringResource(option.labelRes()), style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                // Language Selection with Flags
                                Text(
                                    text = stringResource(R.string.language_option),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                val shown = LocalConfiguration.current.locales[0].language
                                val selected = AppLanguage.entries.firstOrNull { it.tag == shown } ?: AppLanguage.ENGLISH
                                Column(modifier = Modifier.selectableGroup()) {
                                    AppLanguage.entries.forEach { option ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 44.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .selectable(
                                                    selected = option == selected,
                                                    role = Role.RadioButton,
                                                    onClick = { if (option != selected) onLanguageChange(option) }
                                                ),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(selected = option == selected, onClick = null)
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text("${option.flag}  " + stringResource(option.labelRes()), style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Saved Places Section
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.saved_places_section),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                state.savedPlaces.forEach { place ->
                                    Text(
                                        text = "• " + stringResource(place.label),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(vertical = 4.dp),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    // Extra bottom spacing to ensure the final item scrolls fully into view clear of insets/navigation bars.
                    item {
                        Spacer(modifier = Modifier.height(32.dp))
                    }
                }
            }
        }
    }
}

// The whole row is one toggleable node so TalkBack reads "<label>, switch, on/off" and the
// label is tappable too. The Switch itself is display-only (onCheckedChange = null).
@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        )
    }
}

private fun ThemeOption.labelRes(): Int = when (this) {
    ThemeOption.FOLLOW_SYSTEM -> R.string.theme_follow_system
    ThemeOption.LIGHT -> R.string.theme_light
    ThemeOption.DARK -> R.string.theme_dark
}

private fun AppLanguage.labelRes(): Int = when (this) {
    AppLanguage.ENGLISH -> R.string.language_english
    AppLanguage.IRISH -> R.string.language_irish
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun SettingsScreenPreview() {
    HushPathTheme {
        SettingsContent(
            uiState = SettingsUiState.Success(
                avoidSteps = true,
                preferLitStreets = false,
                preferParks = true,
                darkThemeOption = ThemeOption.FOLLOW_SYSTEM,
                savedPlaces = SavedPlace.entries,
                userEmail = "walker@example.com"
            ),
            onSignIn = {},
            onLogOut = {},
            onToggleAvoidSteps = {},
            onTogglePreferLitStreets = {},
            onTogglePreferParks = {},
            onThemeChange = {},
            onLanguageChange = {}
        )
    }
}
