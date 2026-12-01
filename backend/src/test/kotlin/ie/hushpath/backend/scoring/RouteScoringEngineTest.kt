package ie.hushpath.backend.scoring

import ie.hushpath.backend.geo.metersBetween
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteScoringEngineTest {

    private val now = ZonedDateTime.of(2026, 12, 1, 14, 0, 0, 0, ZoneId.of("Europe/Dublin"))

    // Made-up streets for the tests: what each one is like is set by its longitude.
    private val mainRoad = PointInputs(
        roads = listOf(NearbyRoad("primary", 5.0)), ldenDb = 72.0, lit = true, steps = false, greenShare = 0.0,
        worksDistanceM = Double.POSITIVE_INFINITY, openVenueDistancesM = emptyList(), industrialDistanceM = Double.POSITIVE_INFINITY,
        vehiclesPerHour = Reading(2_000.0), peoplePerHour = Reading(2_500.0)
    )
    private val sideStreet = mainRoad.copy(roads = listOf(NearbyRoad("residential", 5.0)), ldenDb = 58.0, greenShare = 0.2, vehiclesPerHour = Reading(300.0), peoplePerHour = Reading(400.0))
    private val canalPath = mainRoad.copy(roads = listOf(NearbyRoad("residential", 60.0)), ldenDb = 48.0, greenShare = 0.8, vehiclesPerHour = null, peoplePerHour = Reading(150.0))

    private fun source(byLng: (Double) -> PointInputs) = object : SignalSource {
        override val hasData = true
        override fun at(point: PointDto, time: ZonedDateTime) = byLng(point.lng)
    }

    private val streets = source { lng ->
        when {
            lng > -6.265 -> mainRoad
            lng > -6.275 -> sideStreet
            else -> canalPath
        }
    }

    // A straight route north along one longitude.
    private fun route(id: String, lng: Double, meters: Double, minutes: Double) = CandidateRouteInput(
        id = id,
        path = listOf(PointDto(53.330, lng), PointDto(53.330 + meters / 111_320, lng)),
        distanceMeters = meters,
        durationSeconds = minutes * 60
    )

    private fun compare(vararg routes: CandidateRouteInput, prefs: RoutePreferences = RoutePreferences(2.0), source: SignalSource = streets) =
        RouteScoringEngine.compare(routes.toList(), prefs, source, now)

    @Test
    fun `samples are spread every 25 m along a leg, not piled on its end`() {
        val samples = RouteScoringEngine.samplePath(listOf(PointDto(53.33, -6.26), PointDto(53.34, -6.26)))

        assertEquals(46, samples.size)
        assertEquals(samples.size, samples.toSet().size)
        samples.zipWithNext().dropLast(1).forEach { (a, b) -> assertEquals(25.0, metersBetween(a, b), 0.01) }
    }

    @Test
    fun `at 2x a 30 minute route is rejected even when it is the quietest, and a 19 minute one is allowed`() {
        val result = compare(
            route("shortest", -6.260, 800.0, 10.0),
            route("19min", -6.270, 1_500.0, 19.0),
            route("30min", -6.280, 2_400.0, 30.0)
        )!!

        assertEquals(listOf("19min", "shortest"), result.routes.map { it.id })
        assertTrue(result.routes.first().isRecommended)
        assertNull(result.notice)
    }

    @Test
    fun `the cap applies to time as well as length`() {
        // Short enough, but too slow: 25 minutes against a 10 minute shortest route.
        val result = compare(route("shortest", -6.260, 800.0, 10.0), route("slow", -6.280, 900.0, 25.0))!!

        assertEquals(listOf("shortest"), result.routes.map { it.id })
        assertEquals(RouteNotice.NO_QUIETER_ROUTE_WITHIN_CAP, result.notice)
    }

    @Test
    fun `at 1x only the shortest route is returned, even next to an identical alternative`() {
        val result = compare(
            route("shortest", -6.260, 800.0, 10.0),
            route("twin", -6.280, 800.0, 10.0),
            prefs = RoutePreferences(detourCap = 1.0)
        )!!

        assertEquals(listOf("shortest"), result.routes.map { it.id })
        assertTrue(result.routes.single().isShortest)
    }

    @Test
    fun `with only lit streets on an unlit route is never returned`() {
        val unlitCanal = source { lng -> if (lng > -6.265) mainRoad else canalPath.copy(lit = false) }
        val result = compare(
            route("road", -6.260, 800.0, 10.0),
            route("canal", -6.280, 900.0, 11.0),
            prefs = RoutePreferences(2.0, onlyLit = true),
            source = unlitCanal
        )!!

        assertEquals(listOf("road"), result.routes.map { it.id })
    }

    // A route north along one longitude whose spots further north than [unknownFromLat] have no lighting data.
    private fun lightingUnknownFrom(unknownFromLat: Double, unlit: ClosedFloatingPointRange<Double>? = null) = object : SignalSource {
        override val hasData = true
        override fun at(point: PointDto, time: ZonedDateTime) = when {
            unlit != null && point.lat in unlit -> mainRoad.copy(lit = false)
            point.lat > unknownFromLat -> mainRoad.copy(lit = null)
            else -> mainRoad
        }
    }

    @Test
    fun `a spot with no lighting data does not block a route, but lowers its confidence`() {
        val route = route("road", -6.260, 800.0, 10.0)
        val prefs = RoutePreferences(2.0, onlyLit = true)
        // The last half of the route has no lighting data.
        val partly = compare(route, prefs = prefs, source = lightingUnknownFrom(53.3336))!!.routes.single()
        val fullyKnown = compare(route, prefs = prefs, source = lightingUnknownFrom(Double.MAX_VALUE))!!.routes.single()

        assertTrue(partly.confidence < fullyKnown.confidence)
        assertTrue(partly.confidence > 0)
    }

    @Test
    fun `unlit spots near either end of the route are not held against it`() {
        // On this 800 m route a third is exempt at each end: 53.3366 and above is near the end, 53.3306 and below near the start.
        val route = route("road", -6.260, 800.0, 10.0)
        val prefs = RoutePreferences(2.0, onlyLit = true)

        assertEquals(1, compare(route, prefs = prefs, source = lightingUnknownFrom(Double.MAX_VALUE, unlit = 53.3366..53.34))!!.routes.size)
        assertEquals(1, compare(route, prefs = prefs, source = lightingUnknownFrom(Double.MAX_VALUE, unlit = 53.329..53.3306))!!.routes.size)
        // But unlit spots a little further in still block it.
        assertEquals(RouteNotice.NO_LIT_ROUTE_WITHIN_CAP, compare(route, prefs = prefs, source = lightingUnknownFrom(Double.MAX_VALUE, unlit = 53.3345..53.34))!!.notice)
    }

    @Test
    fun `lighting data only counts towards confidence when the lit filter is on`() {
        val route = route("road", -6.260, 800.0, 10.0)
        val unknown = compare(route, prefs = RoutePreferences(2.0), source = lightingUnknownFrom(53.3336))!!.routes.single()
        val known = compare(route, prefs = RoutePreferences(2.0), source = lightingUnknownFrom(Double.MAX_VALUE))!!.routes.single()

        assertEquals(known.confidence, unknown.confidence)
    }

    // When a filter leaves nothing, the shortest route is shown alone, with its real scores.
    private fun assertOnlyShortestShown(result: RouteComparisonDto) {
        val shown = result.routes.single()
        assertTrue(shown.isShortest && shown.isRecommended)
        assertNotNull(shown.quietScore)
        assertTrue(shown.confidence > 0)
    }

    @Test
    fun `one spot tagged unlit in the middle fails the lit filter, and the notice names the lit filter`() {
        // The 800 m route runs from latitude 53.330 to about 53.3372; this is a short unlit stretch about 400 m along.
        val result = compare(route("road", -6.260, 800.0, 10.0), prefs = RoutePreferences(2.0, onlyLit = true), source = lightingUnknownFrom(Double.MAX_VALUE, unlit = 53.3335..53.3337))!!

        assertOnlyShortestShown(result)
        assertEquals(RouteNotice.NO_LIT_ROUTE_WITHIN_CAP, result.notice)
        assertTrue(result.onlyLit)
        assertEquals(2.0, result.detourCap, 0.0)
    }

    @Test
    fun `avoid steps leaves out routes with steps and says so when none is left`() {
        val stepsEverywhere = source { mainRoad.copy(steps = true) }
        val result = compare(route("road", -6.260, 800.0, 10.0), prefs = RoutePreferences(2.0, avoidSteps = true), source = stepsEverywhere)!!

        assertOnlyShortestShown(result)
        assertEquals(RouteNotice.NO_STEP_FREE_ROUTE_WITHIN_CAP, result.notice)
    }

    @Test
    fun `when each filter alone leaves a route but together they leave none, the notice says both`() {
        val split = source { lng -> if (lng > -6.265) mainRoad.copy(lit = false) else canalPath.copy(steps = true) }
        val result = compare(
            route("road", -6.260, 800.0, 10.0),
            route("canal", -6.280, 900.0, 11.0),
            prefs = RoutePreferences(2.0, onlyLit = true, avoidSteps = true),
            source = split
        )!!

        assertEquals(RouteNotice.NO_LIT_STEP_FREE_ROUTE_WITHIN_CAP, result.notice)
        assertOnlyShortestShown(result)
    }

    @Test
    fun `the canal path scores clearly higher than the main road for the same trip`() {
        val result = compare(route("road", -6.260, 800.0, 10.0), route("canal", -6.280, 900.0, 11.0))!!
        val road = result.routes.single { it.id == "road" }.quietScore!!
        val canal = result.routes.single { it.id == "canal" }.quietScore!!

        assertTrue("canal $canal vs road $road", canal - road >= 30)
        assertEquals("canal", result.routes.first().id)
    }

    @Test
    fun `a feed with no data lowers confidence and is never counted as quiet`() {
        val busy = PointInputs(roads = listOf(NearbyRoad("primary", 5.0)), ldenDb = 70.0, greenShare = 0.1)
        val footfallMissing = busy
        val footfallZero = busy.copy(peoplePerHour = Reading(0.0))
        val footfallHigh = busy.copy(peoplePerHour = Reading(4_000.0))
        val weights = SampleScoring.weights(preferParks = false, avoidBusy = false)

        val missing = SampleScoring.score(footfallMissing, weights)
        val zero = SampleScoring.score(footfallZero, weights)
        val high = SampleScoring.score(footfallHigh, weights)

        assertTrue(missing.coverage < zero.coverage)
        assertTrue("missing ${missing.score} must be below quiet ${zero.score}", missing.score!! < zero.score!!)
        assertTrue(high.score!! < missing.score)
    }

    @Test
    fun `typical values count half towards confidence`() {
        val weights = SampleScoring.weights(preferParks = false, avoidBusy = false)
        val live = SampleScoring.score(PointInputs(vehiclesPerHour = Reading(500.0)), weights)
        val typical = SampleScoring.score(PointInputs(vehiclesPerHour = Reading(500.0, typical = true)), weights)

        assertEquals(15.0 / 100, live.coverage, 1e-9)
        assertEquals(7.5 / 100, typical.coverage, 1e-9)
        assertEquals(live.score!!, typical.score!!, 1e-9)
    }

    @Test
    fun `confidence and scores come back for every returned route`() {
        val result = compare(route("road", -6.260, 800.0, 10.0), route("side", -6.270, 1_000.0, 12.0))!!

        result.routes.forEach { route ->
            assertNotNull(route.quietScore)
            assertTrue(route.confidence in 1..100)
        }
        val side = result.routes.single { it.id == "side" }
        assertEquals(80, side.shortScore)
        assertEquals(2, side.extraMinutes)
        assertFalse(side.isShortest)
    }

    @Test
    fun `prefer parks widens the gap between a green route and a grey one`() {
        val plain = compare(route("road", -6.260, 800.0, 10.0), route("canal", -6.280, 900.0, 11.0))!!
        val parks = compare(route("road", -6.260, 800.0, 10.0), route("canal", -6.280, 900.0, 11.0), prefs = RoutePreferences(2.0, preferParks = true))!!

        fun gap(r: RouteComparisonDto) = r.routes.single { it.id == "canal" }.quietScore!! - r.routes.single { it.id == "road" }.quietScore!!
        assertTrue(gap(parks) > gap(plain))
    }

    @Test
    fun `with no data along any route there is no answer rather than a guess`() {
        val empty = source { PointInputs() }

        assertNull(compare(route("road", -6.260, 800.0, 10.0), source = empty))
    }

    @Test
    fun `the worst 200 m pulls down a route with one loud stretch`() {
        val quietAllTheWay = List(40) { 90.0 }
        val loudStretch = List(16) { 90.0 } + List(9) { 30.0 } + List(15) { 90.0 }

        assertEquals(90.0, RouteScoringEngine.routeScore(quietAllTheWay)!!, 1e-9)
        assertTrue(RouteScoringEngine.routeScore(loudStretch)!! < 70.0)
        assertNull(RouteScoringEngine.routeScore(emptyList()))
    }
}
