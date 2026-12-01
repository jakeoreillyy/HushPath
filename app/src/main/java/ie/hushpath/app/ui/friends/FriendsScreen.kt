package ie.hushpath.app.ui.friends

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ie.hushpath.app.R
import ie.hushpath.app.data.api.ClientFriendDto
import ie.hushpath.app.ui.theme.HushPathTheme

@Composable
fun FriendsScreen(
    onNavigateToLogin: () -> Unit,
    viewModel: FriendsViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    FriendsContent(
        state = state,
        message = message,
        onMessageShown = viewModel::messageShown,
        onSendRequest = viewModel::sendRequest,
        onAcceptRequest = viewModel::acceptRequest,
        onRemoveFriend = viewModel::removeFriend,
        onRetry = viewModel::loadFriends,
        onNavigateToLogin = onNavigateToLogin
    )
}

@Composable
fun FriendsContent(
    state: FriendsUiState = SampleFriendsState,
    message: FriendsMessage? = null,
    onMessageShown: () -> Unit,
    onSendRequest: (String) -> Unit,
    onAcceptRequest: (String) -> Unit,
    onRemoveFriend: (String) -> Unit,
    onRetry: () -> Unit,
    onNavigateToLogin: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    // The friend the user is being asked to confirm unfriending.
    var friendToRemove by remember { mutableStateOf<ClientFriendDto?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val sentText = stringResource(R.string.friend_request_sent)
    val acceptedText = stringResource(R.string.friend_request_accepted)
    val removedText = stringResource(R.string.friend_removed)
    val resources = LocalResources.current
    LaunchedEffect(message) {
        val text = when (message) {
            null -> return@LaunchedEffect
            FriendsMessage.RequestSent -> sentText
            FriendsMessage.RequestAccepted -> acceptedText
            FriendsMessage.FriendRemoved -> removedText
            is FriendsMessage.Failed -> resources.getString(message.messageRes ?: R.string.friend_action_failed)
        }
        // Clear after showing: clearing first would restart this effect and cancel the snackbar.
        snackbarHostState.showSnackbar(text)
        onMessageShown()
    }

    friendToRemove?.let { friend ->
        AlertDialog(
            onDismissRequest = { friendToRemove = null },
            title = { Text(stringResource(R.string.unfriend_title, friend.username)) },
            text = { Text(stringResource(R.string.unfriend_message)) },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveFriend(friend.id)
                    friendToRemove = null
                }) { Text(stringResource(R.string.unfriend_button)) }
            },
            dismissButton = {
                TextButton(onClick = { friendToRemove = null }) { Text(stringResource(R.string.cancel_button)) }
            }
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(24.dp)
            ) {
                Text(
                    text = stringResource(R.string.friends_title),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(16.dp))

                when (state) {
                    is FriendsUiState.Guest -> GuestGuardCard(R.string.guest_community_guard, onNavigateToLogin)
                    is FriendsUiState.SessionExpired -> GuestGuardCard(R.string.error_session_expired, onNavigateToLogin)
                    is FriendsUiState.Loading -> Box(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                    is FriendsUiState.Empty -> Column(
                        modifier = Modifier.fillMaxSize().weight(1f)
                    ) {
                        AddFriendHeader(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            onSend = {
                                if (searchQuery.isNotBlank()) {
                                    onSendRequest(searchQuery.trim())
                                    searchQuery = ""
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(32.dp))
                        Box(
                            modifier = Modifier.fillMaxSize().weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.no_friends_yet),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is FriendsUiState.Success -> LazyColumn(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            AddFriendHeader(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                onSend = {
                                    if (searchQuery.isNotBlank()) {
                                        onSendRequest(searchQuery.trim())
                                        searchQuery = ""
                                    }
                                }
                            )
                        }

                        if (state.pendingRequests.isNotEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.pending_requests_label),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(state.pendingRequests) { request ->
                                PendingRequestCard(
                                    friend = request,
                                    onAccept = { onAcceptRequest(request.id) },
                                    onRemove = { onRemoveFriend(request.id) }
                                )
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.my_friends_label),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (state.acceptedFriends.isEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.no_friends_yet),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(state.acceptedFriends) { friend ->
                                FriendCard(friend = friend, onUnfriend = { friendToRemove = friend })
                            }
                        }
                    }
                    is FriendsUiState.Error -> Column(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.friends_load_error),
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = onRetry, shape = RoundedCornerShape(12.dp)) {
                            Text(stringResource(R.string.retry_button))
                        }
                    }
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding()
            )
        }
    }
}

@Composable
private fun AddFriendHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    onSend: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.add_friend_placeholder)) },
                singleLine = true
            )
            Button(onClick = onSend, shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(R.string.add_friend_button))
            }
        }
    }
}

// onRemove rejects an incoming request, or cancels one the user sent.
@Composable
private fun PendingRequestCard(friend: ClientFriendDto, onAccept: () -> Unit, onRemove: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(text = friend.username, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                // Shown on incoming requests so the user can check who is asking.
                if (!friend.outgoing) {
                    Text(text = friend.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (friend.outgoing) {
                    Text(
                        text = stringResource(R.string.requested_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.cancel_button))
                    }
                } else {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.reject_button))
                    }
                    Button(onClick = onAccept, shape = RoundedCornerShape(8.dp)) {
                        Text(stringResource(R.string.accept_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendCard(friend: ClientFriendDto, onUnfriend: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = friend.username.take(1).uppercase(),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = friend.username, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                Text(text = friend.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onUnfriend) {
                Text(stringResource(R.string.unfriend_button), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun GuestGuardCard(@StringRes messageRes: Int, onNavigateToLogin: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onNavigateToLogin, shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(R.string.sign_in_button))
            }
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun FriendsScreenPreview() {
    HushPathTheme {
        FriendsContent(
            onMessageShown = {},
            onSendRequest = {},
            onAcceptRequest = {},
            onRemoveFriend = {},
            onRetry = {},
            onNavigateToLogin = {}
        )
    }
}

@Preview(name = "Guest Guard", showBackground = true)
@Composable
fun FriendsScreenGuestPreview() {
    HushPathTheme {
        FriendsContent(
            state = FriendsUiState.Guest,
            onMessageShown = {},
            onSendRequest = {},
            onAcceptRequest = {},
            onRemoveFriend = {},
            onRetry = {},
            onNavigateToLogin = {}
        )
    }
}
