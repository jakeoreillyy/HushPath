package ie.hushpath.backend.scoring

/**
 * The settings of the scoring model, in one place. These are choices about how to turn measurements into a
 * penalty, not data: every measurement itself comes from a feed.
 */
internal object ScoringSettings {
    // Route shape: a sample every 25 m, and a route score of 70% the average and 30% the worst 200 m.
    const val SAMPLE_SPACING_M = 25.0
    const val WORST_STRETCH_M = 200.0
    const val AVERAGE_SHARE = 0.7

    /** A value that is only typical for this hour of the week counts this much towards confidence. */
    const val TYPICAL_CONFIDENCE = 0.5

    /** Weight multiplier for the groups a user's "prefer parks" or "avoid busy" preference points at. */
    const val PREFERENCE_BOOST = 2.0

    // Noise: sound levels from no penalty to the full one.
    const val QUIET_DB = 45.0
    const val LOUD_DB = 75.0

    // Typical daytime traffic noise (dB) 10 m from a road of each OpenStreetMap class. Paths for walkers and
    // cyclists carry no traffic, so they are not noise sources.
    val roadLevelDbByClass = mapOf(
        "motorway" to 78.0, "motorway_link" to 72.0, "trunk" to 76.0, "trunk_link" to 70.0,
        "primary" to 73.0, "primary_link" to 68.0, "secondary" to 70.0, "secondary_link" to 66.0, "busway" to 66.0,
        "tertiary" to 66.0, "tertiary_link" to 62.0, "unclassified" to 60.0, "residential" to 56.0, "service" to 52.0,
        "living_street" to 50.0, "pedestrian" to 50.0, "track" to 45.0
    )
    const val ROAD_REFERENCE_M = 10.0
    /** Traffic noise grows with speed: dB per km/h over [ROAD_TYPICAL_KMH], where a limit is mapped. */
    const val ROAD_DB_PER_KMH = 0.1
    const val ROAD_TYPICAL_KMH = 50.0
    /** Doubling the traffic adds 3 dB; lanes beyond this many are taken as that much more traffic. */
    const val ROAD_TYPICAL_LANES = 2.0
    /** A road this loud 10 m away counts as busy for air. (Most of central Dublin's main streets are "secondary".) */
    const val BUSY_ROAD_DB = 70.0
    const val BUSY_TRANSIT_TRIPS_PER_HOUR = 30.0

    // Activity: the levels that count as fully busy.
    const val HEAVY_TRAFFIC_VEHICLES_PER_HOUR = 2_500.0
    const val CROWDED_PEOPLE_PER_HOUR = 4_000.0
    const val EVENT_REACH_M = 500.0
    const val BIG_VENUE_CAPACITY = 10_000.0
    /** An event at a venue whose capacity isn't mapped counts as this share of a big one. */
    const val UNKNOWN_EVENT_SIZE = 0.5
    const val WORKS_REACH_M = 100.0
    const val NIGHTLIFE_FALLOFF_M = 50.0
    const val BUSY_NIGHTLIFE_VENUES = 4.0

    // Air: the EU annual limit values for PM2.5 and NO2 (µg/m³) count as the full penalty.
    const val PM25_LIMIT = 25.0
    const val NO2_LIMIT = 40.0
    const val AIR_ROAD_REACH_M = 100.0
    /** How much of the air penalty comes from being close to a busy road rather than from the measured air. */
    const val AIR_ROAD_SHARE = 0.3

    // Industry and weather.
    const val INDUSTRY_REACH_M = 500.0
    const val HEAVY_RAIN_MM_PER_HOUR = 4.0
    const val CALM_WIND_KMH = 20.0
    const val STRONG_WIND_KMH = 60.0

    // How far each kind of data reaches from where it was measured or mapped.
    const val ROAD_NOISE_REACH_M = 100.0
    /** A counter or traffic detector speaks for the street it is on, so only for spots this close. */
    const val SITE_REACH_M = 150.0
    const val NIGHTLIFE_REACH_M = 150.0
    /**
     * Spots this close to either end of a route (but never more than a third of it) are not held to "Lit streets".
     * The walker can't avoid where they start and finish, and a destination deep in a park sits on paths that are
     * mapped unlit. St Stephen's Green's paths run about 350 m in.
     */
    const val ENDPOINT_EXEMPT_M = 400.0
    /** A route point takes the street details (lighting, steps, green space) of the nearest street this close. */
    const val STREET_SNAP_M = 25.0
    /** Green share is measured over a circle this wide around a street. */
    const val GREEN_RADIUS_M = 50.0
}
