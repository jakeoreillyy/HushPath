package ie.hushpath.app.ui.routecompare

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ie.hushpath.app.R
import ie.hushpath.app.core.DataFreshness
import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.RouteReason
import ie.hushpath.app.core.RouteResult
import ie.hushpath.app.core.RouteType
import ie.hushpath.app.core.SampleRouteComparison
import ie.hushpath.app.ui.plan.PlanViewModel
import ie.hushpath.app.ui.plan.RouteCompareUiState
import ie.hushpath.app.ui.plan.RouteFailure
import ie.hushpath.app.ui.theme.HushPathTheme

@Composable
fun RouteCompareScreen(
    viewModel: PlanViewModel,
    onBack: () -> Unit,
    onStartWalk: () -> Unit
) {
    val choices by viewModel.choices.collectAsStateWithLifecycle()
    val compareState by viewModel.compareState.collectAsStateWithLifecycle()

    // After the app is killed it can reopen here, where Home never ran to find the user.
    LaunchedEffect(Unit) { viewModel.lookUpOriginIfMissing() }

    RouteCompareScreenContent(
        destination = choices.destination?.name,
        state = compareState,
        selectedRoute = choices.route,
        onBack = onBack,
        onSelectRoute = viewModel::selectRoute,
        onRetry = viewModel::retryCompare,
        onStartWalk = onStartWalk
    )
}

@Composable
private fun RouteCompareScreenContent(
    destination: String?,
    state: RouteCompareUiState,
    selectedRoute: RouteType,
    onBack: () -> Unit,
    onSelectRoute: (RouteType) -> Unit,
    onRetry: () -> Unit,
    onStartWalk: () -> Unit
) {
    // Surface sets the content colour, so untinted icons and text stay visible in dark mode.
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.systemBarsPadding()) {
            RouteCompareTopBar(destination = destination, onBack = onBack)

            when (state) {
                is RouteCompareUiState.Success -> RouteCompareContent(
                    comparison = state.comparison,
                    selectedRoute = selectedRoute,
                    onSelectRoute = onSelectRoute,
                    onStartWalk = onStartWalk,
                    modifier = Modifier.weight(1f)
                )
                RouteCompareUiState.Loading -> StateMessage(
                    text = stringResource(R.string.route_compare_loading),
                    modifier = Modifier.weight(1f),
                    action = { CircularProgressIndicator() }
                )
                RouteCompareUiState.Empty -> StateMessage(
                    text = stringResource(R.string.route_compare_empty),
                    modifier = Modifier.weight(1f)
                )
                is RouteCompareUiState.Error -> StateMessage(
                    text = stringResource(state.reason.message),
                    modifier = Modifier.weight(1f),
                    action = if (state.reason.canRetry) {
                        {
                            Button(onClick = onRetry) {
                                Text(stringResource(R.string.route_compare_retry))
                            }
                        }
                    } else {
                        null
                    }
                )
            }
        }
    }
}

@Composable
private fun RouteCompareTopBar(destination: String?, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.route_compare_back)
            )
        }
        Column {
            Text(
                text = stringResource(R.string.route_compare_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = if (destination != null) {
                    stringResource(R.string.route_compare_destination, destination)
                } else {
                    stringResource(R.string.route_compare_no_destination)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StateMessage(
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        action?.invoke()
    }
}

@Composable
private fun RouteCompareContent(
    comparison: RouteComparison,
    selectedRoute: RouteType,
    onSelectRoute: (RouteType) -> Unit,
    onStartWalk: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        RouteMap(quiet = comparison.quiet, shortest = comparison.shortest)

        Row(
            modifier = Modifier
                .height(IntrinsicSize.Min)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RouteCard(
                label = stringResource(R.string.route_compare_quiet_label),
                route = comparison.quiet,
                recommended = true,
                selected = selectedRoute == RouteType.QUIET,
                onSelect = { onSelectRoute(RouteType.QUIET) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            RouteCard(
                label = stringResource(R.string.route_compare_shortest_label),
                route = comparison.shortest,
                recommended = false,
                selected = selectedRoute == RouteType.SHORTEST,
                onSelect = { onSelectRoute(RouteType.SHORTEST) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }

        if (comparison.constraintFailureReason != null) {
            val failureMsg = when (comparison.constraintFailureReason) {
                "NO_LIT_ROUTE_WITHIN_CAP" -> stringResource(R.string.constraint_failure_no_lit)
                else -> stringResource(R.string.constraint_failure_cap_exceeded)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = failureMsg,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Text(
            text = if (comparison.isSameRoute) {
                stringResource(R.string.route_compare_same_route)
            } else {
                stringResource(R.string.route_compare_difference, comparison.extraMinutes, comparison.extraKm)
            },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )

        // Shows nothing for the same route, which is no calmer than itself so has no reasons.
        WhyThisRoute(reasons = comparison.quiet.reasons)

        comparison.freshness?.let { freshness ->
            Text(
                text = freshnessText(freshness),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = onStartWalk,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(
                text = stringResource(R.string.start_walk_button),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun RouteCard(
    label: String,
    route: RouteResult,
    recommended: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val description = pluralStringResource(
        R.plurals.route_compare_card_description,
        route.minutes,
        label,
        route.score,
        route.minutes,
        route.distanceKm
    )
    // TalkBack reads only this description, so it must carry the Recommended tag too.
    val cardDescription = if (recommended) {
        "${stringResource(R.string.route_compare_recommended)}, $description"
    } else {
        description
    }

    // The selected card is marked by a thicker border and a tick as well as its colour.
    Card(
        modifier = modifier
            .clip(shape)
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .semantics { contentDescription = cardDescription },
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        }
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (recommended) {
                Text(
                    text = stringResource(R.string.route_compare_recommended),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Text(text = label, style = MaterialTheme.typography.titleSmall)
            }
            Text(
                text = stringResource(R.string.score_format, route.score),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.home_estimate, route.minutes),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = stringResource(R.string.route_compare_distance, route.distanceKm),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WhyThisRoute(reasons: List<RouteReason>) {
    if (reasons.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.route_compare_why_title),
            style = MaterialTheme.typography.titleMedium
        )
        reasons.forEach { reason ->
            Text(
                text = "• " + reasonText(reason),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun reasonText(reason: RouteReason): String = when (reason) {
    is RouteReason.AvoidsWorksZones -> stringResource(R.string.route_reason_avoids_works, reason.count)
    is RouteReason.QuieterThanShortest -> stringResource(R.string.route_reason_quieter, reason.percent)
    RouteReason.AwayFromMainRoads -> stringResource(R.string.route_reason_away_main_roads)
}

@Composable
private fun freshnessText(freshness: DataFreshness): String {
    val crowds = stringResource(R.string.route_compare_freshness_crowds, freshness.crowdsMeasuredMinutesAgo)
    val works = stringResource(
        if (freshness.worksEstimated) {
            R.string.route_compare_freshness_works_estimated
        } else {
            R.string.route_compare_freshness_works_confirmed
        }
    )
    return stringResource(R.string.route_compare_freshness, crowds, works)
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun RouteCompareScreenPreview() = StatePreview(RouteCompareUiState.Success(SampleRouteComparison))

@Preview(name = "Loading - Light", showBackground = true)
@Preview(name = "Loading - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RouteCompareLoadingPreview() = StatePreview(RouteCompareUiState.Loading)

@Preview(name = "Empty - Light", showBackground = true)
@Preview(name = "Empty - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RouteCompareEmptyPreview() = StatePreview(RouteCompareUiState.Empty)

@Preview(name = "Error - Light", showBackground = true)
@Preview(name = "Error - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RouteCompareErrorPreview() = StatePreview(RouteCompareUiState.Error(RouteFailure.NETWORK))

@Composable
private fun StatePreview(state: RouteCompareUiState) {
    var selectedRoute by remember { mutableStateOf(RouteType.QUIET) }

    HushPathTheme {
        RouteCompareScreenContent(
            destination = "Trinity College",
            state = state,
            selectedRoute = selectedRoute,
            onBack = {},
            onSelectRoute = { selectedRoute = it },
            onRetry = {},
            onStartWalk = {}
        )
    }
}
