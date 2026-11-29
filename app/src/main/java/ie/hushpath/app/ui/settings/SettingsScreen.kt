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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import ie.hushpath.app.R
import ie.hushpath.app.ui.theme.HushPathTheme

@Composable
fun SettingsScreen(
    onSignIn: () -> Unit = {},
    onLogOut: () -> Unit = {},
    viewModel: SettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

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
                            fontSize = 28.sp,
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
                                    fontSize = 16.sp,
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
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val signedIn = state.userEmail != null
                                    TextButton(onClick = {
                                        if (signedIn) {
                                            viewModel.logout()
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
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                SettingsSwitchRow(
                                    label = stringResource(R.string.avoid_steps),
                                    checked = state.avoidSteps,
                                    onCheckedChange = { viewModel.toggleAvoidSteps(it) }
                                )
                                SettingsSwitchRow(
                                    label = stringResource(R.string.prefer_lit_streets),
                                    checked = state.preferLitStreets,
                                    onCheckedChange = { viewModel.togglePreferLitStreets(it) }
                                )
                                SettingsSwitchRow(
                                    label = stringResource(R.string.prefer_parks),
                                    checked = state.preferParks,
                                    onCheckedChange = { viewModel.togglePreferParks(it) }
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
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(12.dp))

                                // Dark Theme Selection
                                Text(
                                    text = stringResource(R.string.dark_theme_option),
                                    fontSize = 14.sp,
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
                                                    onClick = { viewModel.setThemeOption(option) }
                                                ),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(selected = option == state.darkThemeOption, onClick = null)
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(stringResource(option.labelRes()), fontSize = 14.sp)
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                // Language Selection with Flags
                                Text(
                                    text = stringResource(R.string.language_option),
                                    fontSize = 14.sp,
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
                                                    onClick = { if (option != selected) viewModel.setLanguage(option) }
                                                ),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(selected = option == selected, onClick = null)
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text("${option.flag}  " + stringResource(option.labelRes()), fontSize = 14.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Saved Places Section
                    item {
                        var showAddDialog by remember { mutableStateOf(false) }
                        val isGuest = state.userEmail == null

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.saved_places_section),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (!isGuest) {
                                        TextButton(onClick = { showAddDialog = true }) {
                                            Text(stringResource(R.string.add_saved_place), fontSize = 14.sp)
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))

                                if (isGuest) {
                                    Text(
                                        text = stringResource(R.string.guest_saved_places_guard),
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = onSignIn,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(stringResource(R.string.sign_in_button))
                                    }
                                } else if (state.savedPlaces.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.no_saved_places_yet),
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    state.savedPlaces.forEach { place ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    painter = androidx.compose.ui.res.painterResource(place.iconResId),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column {
                                                    Text(
                                                        text = place.name,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    if (place.address.isNotBlank() && place.address != place.name) {
                                                        Text(
                                                            text = place.address,
                                                            fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                            IconButton(onClick = { viewModel.deleteSavedPlace(place.id) }) {
                                                Icon(
                                                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_close),
                                                    contentDescription = stringResource(R.string.delete_saved_place),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (showAddDialog) {
                            AddSavedPlaceDialog(
                                onDismiss = { showAddDialog = false },
                                onAdd = { name, address, lat, lng ->
                                    viewModel.addSavedPlace(name, address, lat, lng)
                                    showAddDialog = false
                                }
                            )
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
        Text(text = label, fontSize = 14.sp, modifier = Modifier.weight(1f))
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

@Composable
private fun AddSavedPlaceDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, address: String, lat: Double, lng: Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var latText by remember { mutableStateOf("53.3498") }
    var lngText by remember { mutableStateOf("-6.2603") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_place_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.place_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(stringResource(R.string.place_address_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it },
                        label = { Text(stringResource(R.string.latitude_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lngText,
                        onValueChange = { lngText = it },
                        label = { Text(stringResource(R.string.longitude_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        val lat = latText.toDoubleOrNull() ?: 53.3498
                        val lng = lngText.toDoubleOrNull() ?: -6.2603
                        onAdd(name.trim(), address.trim(), lat, lng)
                    }
                },
                enabled = name.isNotBlank()
            ) {
                Text(stringResource(R.string.save_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel_button))
            }
        }
    )
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun SettingsScreenPreview() {
    HushPathTheme {
        SettingsScreen()
    }
}
