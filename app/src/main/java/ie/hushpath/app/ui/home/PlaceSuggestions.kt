package ie.hushpath.app.ui.home

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ie.hushpath.app.R
import ie.hushpath.app.data.places.PlaceSuggestion
import ie.hushpath.app.ui.plan.SearchFailure
import ie.hushpath.app.ui.plan.SuggestionsUiState
import ie.hushpath.app.ui.theme.HushPathTheme

@StringRes
private fun SearchFailure.message() = when (this) {
    SearchFailure.NETWORK -> R.string.route_error_network
    SearchFailure.QUOTA -> R.string.route_error_quota
    SearchFailure.BAD_KEY -> R.string.place_search_error_bad_key
    SearchFailure.OTHER -> R.string.place_search_error
}

/** What address search found under a search box: the suggestions, or why there are none. Nothing when idle. */
@Composable
fun PlaceSuggestions(
    state: SuggestionsUiState,
    onPick: (PlaceSuggestion) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        SuggestionsUiState.Idle -> Unit
        SuggestionsUiState.Loading -> Row(
            modifier = modifier.heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                text = stringResource(R.string.place_search_searching),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        is SuggestionsUiState.Results -> if (state.suggestions.isEmpty()) {
            Text(
                text = stringResource(R.string.place_search_no_results),
                // Centred in the row's height, like the other states.
                modifier = modifier
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(modifier = modifier) {
                state.suggestions.forEachIndexed { index, suggestion ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SuggestionRow(suggestion = suggestion, onClick = { onPick(suggestion) })
                }
            }
        }
        // Nothing asks again by itself when the connection comes back, so the user can.
        is SuggestionsUiState.Error -> Row(
            // Keeps its height without the retry button, which a rejected key doesn't get.
            modifier = modifier.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(state.failure.message()),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
            if (state.failure != SearchFailure.BAD_KEY) {
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.route_compare_retry))
                }
            }
        }
    }
}

@Composable
private fun SuggestionRow(suggestion: PlaceSuggestion, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_location_on),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = suggestion.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge
            )
            suggestion.subtitle?.let {
                Text(
                    text = it,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PlaceSuggestionsPreview() {
    HushPathTheme {
        PlaceSuggestions(
            state = SuggestionsUiState.Results(
                listOf(
                    PlaceSuggestion("1", "Pearse Station", "Westland Row, Dublin 2"),
                    PlaceSuggestion("2", "Pearse Street", "Dublin 2")
                )
            ),
            onPick = {},
            onRetry = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}
