package ie.hushpath.app.ui.feed

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ie.hushpath.app.R
import ie.hushpath.app.data.api.ClientSharedWalkDto
import ie.hushpath.app.ui.theme.HushPathTheme
import ie.hushpath.app.ui.walk.decodeSensoryTags

sealed interface FeedUiState {
    data object Guest : FeedUiState
    // The login expired, so the user has to log in again before anything loads.
    data object SessionExpired : FeedUiState
    data object Loading : FeedUiState
    data object Empty : FeedUiState
    data class Success(val walks: List<ClientSharedWalkDto>) : FeedUiState
    data object Error : FeedUiState
}

private val SampleFeed = FeedUiState.Success(
    walks = listOf(
        ClientSharedWalkDto(1, "1", "Bob", "Grand Canal Dock", 2.1f, 25, "AVOID_STEPS", System.currentTimeMillis() - 3600000),
        ClientSharedWalkDto(2, "2", "Sarah", "Phoenix Park Loop", 4.5f, 52, "LIT_STREETS,PREFER_PARKS", System.currentTimeMillis() - 86400000)
    )
)

@Composable
fun FeedScreen(
    onNavigateToLogin: () -> Unit,
    viewModel: FeedViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    FeedContent(
        state = state,
        message = message,
        currentUserId = viewModel.currentUserId,
        onMessageShown = viewModel::messageShown,
        onDeleteWalk = viewModel::deleteWalk,
        onRejectWalk = viewModel::rejectWalk,
        onNavigateToLogin = onNavigateToLogin,
        onRetry = viewModel::loadFeed
    )
}

@Composable
fun FeedContent(
    state: FeedUiState = SampleFeed,
    message: FeedMessage? = null,
    currentUserId: String? = null,
    onMessageShown: () -> Unit = {},
    onDeleteWalk: (Long) -> Unit = {},
    onRejectWalk: (Long) -> Unit = {},
    onNavigateToLogin: () -> Unit,
    onRetry: () -> Unit
) {
    // The walk the user is being asked to confirm deleting (their own) or rejecting (a friend's).
    var walkToConfirm by remember { mutableStateOf<ClientSharedWalkDto?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val deletedText = stringResource(R.string.walk_deleted)
    val rejectedText = stringResource(R.string.walk_rejected)
    val resources = LocalResources.current
    LaunchedEffect(message) {
        val text = when (message) {
            null -> return@LaunchedEffect
            FeedMessage.WalkDeleted -> deletedText
            FeedMessage.WalkRejected -> rejectedText
            is FeedMessage.Failed -> resources.getString(message.messageRes ?: R.string.walk_action_failed)
        }
        // Clear after showing: clearing first would restart this effect and cancel the snackbar.
        snackbarHostState.showSnackbar(text)
        onMessageShown()
    }

    walkToConfirm?.let { walk ->
        val isMine = walk.senderId == currentUserId
        AlertDialog(
            onDismissRequest = { walkToConfirm = null },
            title = { Text(stringResource(if (isMine) R.string.delete_walk_title else R.string.reject_walk_title)) },
            text = { Text(stringResource(if (isMine) R.string.delete_walk_message else R.string.reject_walk_message)) },
            confirmButton = {
                TextButton(onClick = {
                    if (isMine) onDeleteWalk(walk.id) else onRejectWalk(walk.id)
                    walkToConfirm = null
                }) { Text(stringResource(if (isMine) R.string.delete_button else R.string.yes_button)) }
            },
            dismissButton = {
                TextButton(onClick = { walkToConfirm = null }) { Text(stringResource(R.string.cancel_button)) }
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
                    text = stringResource(R.string.feed_title),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(16.dp))

                when (state) {
                    is FeedUiState.Guest -> GuestFeedCard(R.string.guest_community_guard, onNavigateToLogin)
                    is FeedUiState.SessionExpired -> GuestFeedCard(R.string.error_session_expired, onNavigateToLogin)
                    is FeedUiState.Loading -> Box(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                    is FeedUiState.Empty -> Box(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.no_feed_items),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is FeedUiState.Success -> LazyColumn(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(state.walks) { walk ->
                            SharedWalkCard(
                                walk = walk,
                                isMine = walk.senderId == currentUserId,
                                onRemove = { walkToConfirm = walk }
                            )
                        }
                    }
                    is FeedUiState.Error -> Column(
                        modifier = Modifier.fillMaxSize().weight(1f),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.feed_load_error),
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
private fun SharedWalkCard(walk: ClientSharedWalkDto, isMine: Boolean, onRemove: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = walk.senderName,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.feed_distance_duration, walk.distanceKm, walk.durationMinutes),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.feed_walked_to, walk.destination),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            if (walk.sensoryTags.isNotBlank()) {
                val tags = decodeSensoryTags(walk.sensoryTags)?.map { stringResource(it.label) }?.joinToString(", ")
                    ?: walk.sensoryTags
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.feed_preferences, tags),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // Your own walk is deleted for everyone; a friend's is only removed from your feed.
            TextButton(onClick = onRemove, modifier = Modifier.align(Alignment.End)) {
                if (isMine) {
                    Text(stringResource(R.string.delete_button), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(R.string.reject_button))
                }
            }
        }
    }
}

@Composable
private fun GuestFeedCard(@StringRes messageRes: Int, onNavigateToLogin: () -> Unit) {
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
fun FeedScreenPreview() {
    HushPathTheme {
        FeedContent(onNavigateToLogin = {}, onRetry = {})
    }
}
