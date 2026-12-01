package ie.hushpath.app.ui.walk

import ie.hushpath.app.core.RouteComparison
import ie.hushpath.app.core.SensoryOption
import ie.hushpath.app.data.location.WalkResult
import ie.hushpath.app.data.location.estimateSteps
import ie.hushpath.app.ui.plan.TripChoices
import kotlin.math.roundToInt

// What a finished or shared walk records. It starts as the route the user chose, and [withWalked] replaces
// the distance, time and steps with what was measured.
data class WalkSummary(
    val distanceKm: Float,
    val durationMinutes: Int,
    val score: Int?,
    val sensoryTags: String,
    val steps: Int
)

fun buildWalkSummary(choices: TripChoices, comparison: RouteComparison): WalkSummary {
    val route = comparison.route(choices.route)
    return WalkSummary(
        distanceKm = route.distanceKm,
        durationMinutes = route.minutes,
        score = route.score,
        sensoryTags = encodeSensoryTags(choices.sensoryOptions),
        steps = estimateSteps(route.distanceKm * 1000.0)
    )
}

/**
 * Replaces the plan with what was measured. Without a single location fix there is no distance or time
 * to trust, so those stay as planned and only the step count, if the phone counted any, is taken.
 * The quietness score stays the route's: nothing on the phone can score the path actually walked.
 */
fun WalkSummary.withWalked(walked: WalkResult): WalkSummary {
    if (!walked.hadFix) return copy(steps = walked.steps ?: steps)
    return copy(
        distanceKm = (walked.distanceMeters / 1000.0).toFloat(),
        // At least a minute, like a route's own time, so a short walk isn't saved as taking none.
        durationMinutes = (walked.durationMillis / 60_000.0).roundToInt().coerceAtLeast(1),
        steps = walked.steps ?: estimateSteps(walked.distanceMeters)
    )
}

// Tags are saved and shared as option names, not display text, so each reader sees them in their own language.
fun encodeSensoryTags(options: Set<SensoryOption>): String = options.sorted().joinToString(",") { it.name }

// Null when the text isn't in that form, such as walks shared as plain text by older app versions.
fun decodeSensoryTags(tags: String): List<SensoryOption>? =
    tags.split(",").map { name -> SensoryOption.entries.find { it.name == name } ?: return null }
