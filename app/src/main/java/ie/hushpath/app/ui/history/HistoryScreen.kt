package ie.hushpath.app.ui.history

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ie.hushpath.app.R
import ie.hushpath.app.ui.theme.HushPathTheme
import java.text.NumberFormat

// Day name and route title are resolved in the composable so they follow the app language.
data class WalkItem(
    @StringRes val dayLabelRes: Int,
    val startLocation: String,
    val destination: String,
    val score: Int?,
    val distanceKm: Float,
    val minutes: Int,
    /** Null for walks saved before steps were recorded. */
    val steps: Int?
)

data class WalkStats(val walks: Int, val distanceKm: Float, val minutes: Int, val steps: Long)

sealed interface HistoryUiState {
    data object Empty : HistoryUiState
    data class Success(
        val stats: WalkStats,
        val weeklyScores: List<Pair<Int, Int>>,
        val walks: List<WalkItem>
    ) : HistoryUiState
}

private val SampleHistory = HistoryUiState.Success(
    stats = WalkStats(walks = 3, distanceKm = 4.2f, minutes = 55, steps = 4000),
    weeklyScores = listOf(
        Pair(R.string.day_mon, 80),
        Pair(R.string.day_tue, 65),
        Pair(R.string.day_wed, 90),
        Pair(R.string.day_thu, 75),
        Pair(R.string.day_fri, 85),
        Pair(R.string.day_sat, 95),
        Pair(R.string.day_sun, 70)
    ),
    walks = listOf(
        WalkItem(R.string.day_mon, "Home", "Work", 84, 1.4f, 18, 1900),
        WalkItem(R.string.day_sat, "Park", "Park", 91, 1.6f, 21, 2100),
        WalkItem(R.string.day_wed, "College", "Library", 78, 1.2f, 16, null)
    )
)

@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HistoryContent(state = state)
}

@Composable
fun HistoryContent(state: HistoryUiState = SampleHistory) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Keeps the title and list clear of the system bars and any display cutout.
                .safeDrawingPadding()
                .padding(24.dp)
        ) {
            Text(
                text = stringResource(R.string.walk_history_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(24.dp))

            when (state) {
                HistoryUiState.Empty -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.no_walks_yet),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                }

                is HistoryUiState.Success -> LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item { StatsCard(state.stats) }

                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.this_week_label),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    state.weeklyScores.forEach { (dayResId, score) ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                        ) {
                                            Text(
                                                text = "$score",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            // Bar track: takes the remaining height, bar grows from the bottom
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth(),
                                                contentAlignment = Alignment.BottomCenter
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(20.dp)
                                                        .fillMaxHeight(score / 100f)
                                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                                        .background(MaterialTheme.colorScheme.primary)
                                                )
                                            }
                                            Text(
                                                text = stringResource(dayResId),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.recent_walks_label),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    items(state.walks) { walk ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(walk.dayLabelRes),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(R.string.walk_route_format, walk.startLocation, walk.destination),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = walk.steps?.let {
                                            stringResource(
                                                R.string.walk_item_details_steps,
                                                walk.distanceKm,
                                                walk.minutes,
                                                NumberFormat.getIntegerInstance().format(it)
                                            )
                                        } ?: stringResource(R.string.feed_distance_duration, walk.distanceKm, walk.minutes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                // Walks saved before scores were recorded have none to show.
                                if (walk.score != null) Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = stringResource(R.string.score_format, walk.score),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsCard(stats: WalkStats) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.stats_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatValue(R.string.stats_walks_label, "${stats.walks}", Modifier.weight(1f))
                StatValue(
                    R.string.stats_distance_label,
                    stringResource(R.string.route_compare_distance, stats.distanceKm),
                    Modifier.weight(1f)
                )
                StatValue(
                    R.string.stats_time_label,
                    stringResource(R.string.home_estimate, stats.minutes),
                    Modifier.weight(1f)
                )
                StatValue(
                    R.string.steps_card_label,
                    NumberFormat.getIntegerInstance().format(stats.steps),
                    Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatValue(@StringRes label: Int, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun HistoryScreenPreview() = HistoryStatePreview(SampleHistory)

@Preview(name = "Empty - Light", showBackground = true)
@Preview(name = "Empty - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HistoryScreenEmptyPreview() = HistoryStatePreview(HistoryUiState.Empty)

@Composable
private fun HistoryStatePreview(state: HistoryUiState) {
    HushPathTheme {
        HistoryContent(state)
    }
}
