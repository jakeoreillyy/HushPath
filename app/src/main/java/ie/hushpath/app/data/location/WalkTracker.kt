package ie.hushpath.app.data.location

import android.os.SystemClock
import ie.hushpath.app.core.RoutePoint
import ie.hushpath.app.data.routing.metersBetween
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What has been measured since the walk began. */
data class TrackedWalk(
    /** Where the user last was, null until the first usable fix. */
    val lastFix: RoutePoint? = null,
    val distanceMeters: Double = 0.0,
    /** Steps counted by the phone's step sensor since the walk began, null if it hasn't reported. */
    val steps: Int? = null
)

/** The finished measurements of a walk, used to save it. */
data class WalkResult(
    val hadFix: Boolean,
    val distanceMeters: Double,
    val durationMillis: Long,
    val steps: Int?
)

// A fix less accurate than this could put the walker on the wrong street.
private const val MAX_ACCURACY_METERS = 30f

// Moves smaller than this, or than the fix's own accuracy, may be the fix wandering. Counted, they would add
// distance to a user standing still. Nothing walked is lost: the move counts once it is clearly bigger.
private const val MIN_MOVE_METERS = 3.0

// Faster than any walk (about 29 km/h), so the fix is a jump and not a move.
private const val MAX_SPEED_METERS_PER_SECOND = 8.0

// Average stride, to estimate steps when the phone can't count them.
private const val STRIDE_METERS = 0.75

fun estimateSteps(distanceMeters: Double): Int = (distanceMeters / STRIDE_METERS).roundToInt()

/**
 * Measures the walk in progress from the fixes and step counts the [WalkTrackingService] reports.
 * One lives for the whole app, so the service and the screen share it. [elapsedMillis] is time since boot.
 */
class WalkTracker(private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime) {

    private val _state = MutableStateFlow(TrackedWalk())
    val state: StateFlow<TrackedWalk> = _state.asStateFlow()

    private var startedAt = elapsedMillis()
    private var lastFixAt = 0L

    // The sensor counts since the phone started, so the first reading is where this walk's count starts.
    private var stepBaseline: Long? = null

    /** Forgets the last walk and starts measuring a new one. */
    @Synchronized
    fun begin() {
        startedAt = elapsedMillis()
        stepBaseline = null
        _state.value = TrackedWalk()
    }

    /** [accuracyMeters] is null when the provider didn't say. */
    @Synchronized
    fun onFix(point: RoutePoint, accuracyMeters: Float?) {
        if (accuracyMeters != null && accuracyMeters > MAX_ACCURACY_METERS) return
        val now = elapsedMillis()
        val walk = _state.value
        val last = walk.lastFix
        if (last == null) {
            lastFixAt = now
            _state.value = walk.copy(lastFix = point)
            return
        }
        val moved = metersBetween(last, point)
        if (moved < max(MIN_MOVE_METERS, accuracyMeters?.toDouble() ?: 0.0)) return
        val seconds = (now - lastFixAt) / 1000.0
        lastFixAt = now
        val jumped = seconds > 0 && moved / seconds > MAX_SPEED_METERS_PER_SECOND
        _state.value = walk.copy(
            lastFix = point,
            distanceMeters = if (jumped) walk.distanceMeters else walk.distanceMeters + moved
        )
    }

    /** [total] is the step sensor's count since the phone started. */
    @Synchronized
    fun onStepCounter(total: Long) {
        // A count lower than the start means the phone restarted mid-walk, so counting starts again.
        val baseline = stepBaseline?.takeIf { total >= it } ?: total.also { stepBaseline = it }
        _state.update { it.copy(steps = (total - baseline).toInt()) }
    }

    /** What has been measured so far. */
    @Synchronized
    fun result(): WalkResult {
        val walk = _state.value
        return WalkResult(
            hadFix = walk.lastFix != null,
            distanceMeters = walk.distanceMeters,
            durationMillis = elapsedMillis() - startedAt,
            steps = walk.steps
        )
    }

    companion object {
        // Made on first use, as it reads the Android clock.
        val shared: WalkTracker by lazy { WalkTracker() }
    }
}
