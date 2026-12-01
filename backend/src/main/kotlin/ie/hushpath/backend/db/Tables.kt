package ie.hushpath.backend.db

import org.jetbrains.exposed.sql.Table

// Column sizes, shared with the routes so they can reject longer input with a 400 instead of a database error.
const val MAX_USERNAME_LENGTH = 128
const val MAX_EMAIL_LENGTH = 256
const val MAX_DESTINATION_LENGTH = 256
const val MAX_SENSORY_TAGS_LENGTH = 256

object UsersTable : Table("users") {
    val id = varchar("id", 128)
    val username = varchar("username", MAX_USERNAME_LENGTH)
    val email = varchar("email", MAX_EMAIL_LENGTH).uniqueIndex()
    val passwordHash = varchar("password_hash", 256)
    val createdAt = long("created_at")

    override val primaryKey = PrimaryKey(id)
}

object FriendsTable : Table("friends") {
    val id = long("id").autoIncrement()
    val userId = varchar("user_id", 128).references(UsersTable.id)
    val friendId = varchar("friend_id", 128).references(UsersTable.id)
    val status = varchar("status", 32) // PENDING, ACCEPTED
    val createdAt = long("created_at")

    override val primaryKey = PrimaryKey(id)
}

object WalksTable : Table("walks") {
    val id = long("id").autoIncrement()
    val userId = varchar("user_id", 128).references(UsersTable.id)
    val destination = varchar("destination", MAX_DESTINATION_LENGTH)
    val distanceKm = float("distance_km")
    val durationMinutes = integer("duration_minutes")
    val sensoryTags = varchar("sensory_tags", MAX_SENSORY_TAGS_LENGTH)
    val timestamp = long("timestamp")

    override val primaryKey = PrimaryKey(id)
}

object UserPreferencesTable : Table("user_preferences") {
    val userId = varchar("user_id", 128).references(UsersTable.id)
    val avoidSteps = bool("avoid_steps").default(false)
    val litStreets = bool("lit_streets").default(false)
    val preferParks = bool("prefer_parks").default(false)
    val avoidBusy = bool("avoid_busy").default(false)
    val defaultDetour = float("default_detour").default(1.5f)

    override val primaryKey = PrimaryKey(userId)
}

object HiddenWalksTable : Table("hidden_walks") {
    val userId = varchar("user_id", 128).references(UsersTable.id)
    val walkId = long("walk_id").references(WalksTable.id)

    override val primaryKey = PrimaryKey(userId, walkId)
}

// Route scoring data. Each feed replaces the rows of its own tables in one go, and feed_status records when it
// last managed to. Places are stored in the 25 m cells of geo.Grid, or as points.

/** When each data feed last fetched its data, so the scorer can ignore data that has gone stale. */
object FeedStatusTable : Table("feed_status") {
    val feed = varchar("feed", 64)
    val lastSuccessAt = long("last_success_at").nullable()
    val lastAttemptAt = long("last_attempt_at")
    val lastError = varchar("last_error", MAX_FEED_ERROR_LENGTH).nullable()
    val rowCount = integer("row_count").default(0)

    override val primaryKey = PrimaryKey(feed)
}

const val MAX_FEED_ERROR_LENGTH = 1000

/** Streets and their surroundings from OpenStreetMap, one row per cell with a street or a building site in it. */
object StreetCellsTable : Table("street_cells") {
    val cellRow = integer("cell_row")
    val cellCol = integer("cell_col")
    /** The loudest road in the cell, with its speed limit and lanes where mapped. Null when only paths are here. */
    val roadClass = varchar("road_class", 32).nullable()
    val maxSpeedKmh = integer("max_speed_kmh").nullable()
    val lanes = integer("lanes").nullable()
    /** Whether a walker here has a way to walk at all; the next three describe those ways. */
    val walkable = bool("walkable")
    /** True when a walkable way here is lit, false when they are all tagged unlit, null when none says. */
    val lit = bool("lit").nullable()
    /** True when every walkable way here is steps. */
    val steps = bool("steps")
    /** Share of the area within 50 m that is park, water or trees. */
    val greenShare = float("green_share").nullable()
    val construction = bool("construction")

    override val primaryKey = PrimaryKey(cellRow, cellCol)
}

/** Pubs, bars and nightclubs from OpenStreetMap, with their opening hours where mapped. */
object VenuesTable : Table("venues") {
    val osmId = varchar("osm_id", 32)
    val kind = varchar("kind", 32)
    val lat = double("lat")
    val lng = double("lng")
    val openingHours = varchar("opening_hours", 255).nullable()

    override val primaryKey = PrimaryKey(osmId)
}

// An hour-of-week profile is 168 whole numbers separated by commas, Monday 00:00 first, in Irish local time.
const val MAX_PROFILE_LENGTH = 1500

/** Buses, trams and trains passing each cell in each hour of a week, from the timetables. */
object TransitCellsTable : Table("transit_cells") {
    val cellRow = integer("cell_row")
    val cellCol = integer("cell_col")
    val tripsByHour = varchar("trips_by_hour", MAX_PROFILE_LENGTH)

    override val primaryKey = PrimaryKey(cellRow, cellCol)
}

/** Traffic signal junctions with detectors, and the vehicles through them in a typical hour of the week. */
object TrafficSitesTable : Table("traffic_sites") {
    val siteId = varchar("site_id", 32)
    val lat = double("lat")
    val lng = double("lng")
    val vehiclesByHour = varchar("vehicles_by_hour", MAX_PROFILE_LENGTH)

    override val primaryKey = PrimaryKey(siteId)
}

/** Pedestrian counters, and the people passing them in a typical hour of the week. */
object FootfallSitesTable : Table("footfall_sites") {
    val siteId = varchar("site_id", 128)
    val lat = double("lat")
    val lng = double("lng")
    val peopleByHour = varchar("people_by_hour", MAX_PROFILE_LENGTH)

    override val primaryKey = PrimaryKey(siteId)
}

/** Sonitus sound level and air quality monitors that report live readings. */
object MonitorsTable : Table("monitors") {
    val serial = varchar("serial", 64)
    /** "noise" or "air". */
    val kind = varchar("kind", 16)
    val label = varchar("label", 128)
    val location = varchar("location", 255)
    val lat = double("lat")
    val lng = double("lng")

    override val primaryKey = PrimaryKey(serial)
}

/** Right now's rain, wind and air quality across the area. Always one row. */
object ConditionsTable : Table("conditions") {
    val id = integer("id")
    val rainMmPerHour = double("rain_mm_per_hour").nullable()
    val windKmh = double("wind_kmh").nullable()
    val pm25 = double("pm25").nullable()
    val no2 = double("no2").nullable()

    override val primaryKey = PrimaryKey(id)
}

/** EPA-licensed industrial sites. */
object IndustrialSitesTable : Table("industrial_sites") {
    val licence = varchar("licence", 32)
    val name = varchar("name", 255)
    val lat = double("lat")
    val lng = double("lng")

    override val primaryKey = PrimaryKey(licence)
}
