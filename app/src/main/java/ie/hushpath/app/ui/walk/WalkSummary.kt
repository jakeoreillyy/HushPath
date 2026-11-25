package ie.hushpath.app.ui.walk

import ie.hushpath.app.ui.plan.RouteComparison
import ie.hushpath.app.ui.plan.RouteType
import ie.hushpath.app.ui.plan.SensoryOption
import ie.hushpath.app.ui.plan.TripChoices

// What a finished or shared walk records, taken from the route the user actually chose.
data class WalkSummary(
    val distanceKm: Float,
    val durationMinutes: Int,
    val score: Int,
    val sensoryTags: String
)

fun buildWalkSummary(choices: TripChoices, comparison: RouteComparison): WalkSummary {
    val route = when (choices.route) {
        RouteType.QUIET -> comparison.quiet
        RouteType.SHORTEST -> comparison.shortest
    }
    return WalkSummary(
        distanceKm = route.distanceKm,
        durationMinutes = route.minutes,
        score = route.score,
        sensoryTags = encodeSensoryTags(choices.sensoryOptions)
    )
}

// Tags are saved and shared as option names, not display text, so each reader sees them in their own language.
fun encodeSensoryTags(options: Set<SensoryOption>): String = options.sorted().joinToString(",") { it.name }

// Null when the text isn't in that form, such as walks shared as plain text by older app versions.
fun decodeSensoryTags(tags: String): List<SensoryOption>? =
    tags.split(",").map { name -> SensoryOption.entries.find { it.name == name } ?: return null }
