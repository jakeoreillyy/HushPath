package ie.hushpath.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.R
import ie.hushpath.app.data.api.HushPathApiClient
import ie.hushpath.app.data.db.WalkHistoryEntity
import ie.hushpath.app.data.repository.HushPathRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.roundToInt

private val WEEK_DAY_LABELS = listOf(
    R.string.day_mon, R.string.day_tue, R.string.day_wed, R.string.day_thu,
    R.string.day_fri, R.string.day_sat, R.string.day_sun
)

// Monday = 0 ... Sunday = 6, matching WEEK_DAY_LABELS.
private fun dayIndex(millis: Long): Int =
    (Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.DAY_OF_WEEK) + 5) % 7

// Average quietness score per day (Monday to Sunday) for the week containing nowMillis.
// Walks with no recorded score are left out; days with no scored walks are 0.
internal fun weeklyScores(walks: List<WalkHistoryEntity>, nowMillis: Long): List<Pair<Int, Int>> {
    val monday = Calendar.getInstance().apply {
        firstDayOfWeek = Calendar.MONDAY
        timeInMillis = nowMillis
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val weekStart = monday.timeInMillis
    // Calendar arithmetic, not a fixed 168 hours: a week with a clock change is an hour longer or shorter.
    val weekEnd = monday.apply { add(Calendar.DAY_OF_MONTH, 7) }.timeInMillis

    val scoresByDay = walks
        .filter { it.timestamp in weekStart until weekEnd }
        .mapNotNull { walk -> walk.score?.let { dayIndex(walk.timestamp) to it } }
        .groupBy({ it.first }, { it.second })

    return WEEK_DAY_LABELS.mapIndexed { index, label ->
        label to (scoresByDay[index]?.average()?.roundToInt() ?: 0)
    }
}

/** Totals over every saved walk. Walks saved before steps were counted add to the others but not to steps. */
internal fun walkStats(walks: List<WalkHistoryEntity>) = WalkStats(
    walks = walks.size,
    distanceKm = walks.sumOf { it.distanceKm.toDouble() }.toFloat(),
    minutes = walks.sumOf { it.durationMinutes },
    steps = walks.sumOf { (it.steps ?: 0).toLong() }
)

class HistoryViewModel(
    private val repository: HushPathRepository? = null,
    private val currentUserId: String = HushPathApiClient.instance.localUserId
) : ViewModel() {

    private val _uiState = MutableStateFlow<HistoryUiState>(HistoryUiState.Empty)
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        loadHistory()
    }

    fun loadHistory() {
        repository?.let { repo ->
            viewModelScope.launch {
                repo.getWalkHistory(currentUserId).collect { entities ->
                    if (entities.isEmpty()) {
                        _uiState.value = HistoryUiState.Empty
                    } else {
                        val walks = entities.map { entity ->
                            WalkItem(
                                dayLabelRes = WEEK_DAY_LABELS[dayIndex(entity.timestamp)],
                                startLocation = entity.startLocation,
                                destination = entity.destination,
                                score = entity.score,
                                distanceKm = entity.distanceKm,
                                minutes = entity.durationMinutes,
                                steps = entity.steps
                            )
                        }

                        _uiState.value = HistoryUiState.Success(
                            stats = walkStats(entities),
                            weeklyScores = weeklyScores(entities, System.currentTimeMillis()),
                            walks = walks
                        )
                    }
                }
            }
        }
    }
}
