package ie.hushpath.app.ui.routecompare

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ie.hushpath.app.R
import ie.hushpath.app.ui.plan.RouteCompareUiState

/** Why there is no route yet, in one line, for screens that keep going without one. Shows nothing on success. */
@Composable
fun RouteStatus(state: RouteCompareUiState, onRetry: () -> Unit) {
    when (state) {
        RouteCompareUiState.Loading -> Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                text = stringResource(R.string.route_compare_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RouteCompareUiState.Empty -> Text(
            text = stringResource(R.string.route_compare_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // Nothing asks again by itself when the connection comes back, so the user can.
        is RouteCompareUiState.Error -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(state.reason.message),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
            if (state.reason.canRetry) {
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.route_compare_retry))
                }
            }
        }
        is RouteCompareUiState.Success -> Unit
    }
}
