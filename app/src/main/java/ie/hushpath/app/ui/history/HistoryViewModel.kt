package ie.hushpath.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ie.hushpath.app.R
import ie.hushpath.app.data.repository.HushPathRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryViewModel(
    private val repository: HushPathRepository? = null,
    private val currentUserId: String = "local_user"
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
                        val dateFormat = SimpleDateFormat("EEE", Locale.getDefault())
                        val walks = entities.map { entity ->
                            val dayStr = dateFormat.format(Date(entity.timestamp))
                            WalkItem(
                                dayLabel = dayStr,
                                routeTitle = "${entity.startLocation} to ${entity.destination}",
                                score = 85
                            )
                        }

                        val days = listOf(
                            R.string.day_mon to 80,
                            R.string.day_tue to 65,
                            R.string.day_wed to 90,
                            R.string.day_thu to 75,
                            R.string.day_fri to 85,
                            R.string.day_sat to 95,
                            R.string.day_sun to 70
                        )

                        _uiState.value = HistoryUiState.Success(days, walks)
                    }
                }
            }
        }
    }
}
