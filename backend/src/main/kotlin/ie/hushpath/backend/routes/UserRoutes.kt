package ie.hushpath.backend.routes

import ie.hushpath.backend.db.DatabaseFactory.dbQuery
import ie.hushpath.backend.db.UserPreferencesTable
import ie.hushpath.backend.models.ApiResponse
import ie.hushpath.backend.models.UserPreferencesDto
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.upsert

// The range the app's detour slider offers.
private const val MIN_DETOUR = 1f
private const val MAX_DETOUR = 2f

fun Route.userRoutes() {
    authenticate("auth-jwt") {
        route("/user") {
            get("/preferences") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asString()
                    ?: return@get call.respond(HttpStatusCode.Unauthorized)

                val prefs = dbQuery {
                    UserPreferencesTable.selectAll().where { UserPreferencesTable.userId eq userId }
                        .singleOrNull()?.let { row ->
                            UserPreferencesDto(
                                avoidSteps = row[UserPreferencesTable.avoidSteps],
                                litStreets = row[UserPreferencesTable.litStreets],
                                preferParks = row[UserPreferencesTable.preferParks],
                                avoidBusy = row[UserPreferencesTable.avoidBusy],
                                defaultDetour = row[UserPreferencesTable.defaultDetour]
                            )
                        } ?: UserPreferencesDto()
                }
                call.respond(HttpStatusCode.OK, ApiResponse(true, data = prefs))
            }

            put("/preferences") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asString()
                    ?: return@put call.respond(HttpStatusCode.Unauthorized)

                val dto = runCatching { call.receive<UserPreferencesDto>() }.getOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ApiResponse<UserPreferencesDto>(false, error = "Invalid payload"))
                // Ktor's default JSON accepts NaN and Infinity; `in` is false for both, as well as for out-of-range values.
                if (dto.defaultDetour !in MIN_DETOUR..MAX_DETOUR) {
                    return@put call.respond(
                        HttpStatusCode.BadRequest,
                        ApiResponse<UserPreferencesDto>(false, error = "Detour must be between $MIN_DETOUR and $MAX_DETOUR", code = "INVALID_DETOUR")
                    )
                }

                dbQuery {
                    UserPreferencesTable.upsert {
                        it[UserPreferencesTable.userId] = userId
                        it[avoidSteps] = dto.avoidSteps
                        it[litStreets] = dto.litStreets
                        it[preferParks] = dto.preferParks
                        it[avoidBusy] = dto.avoidBusy
                        it[defaultDetour] = dto.defaultDetour
                    }
                }
                call.respond(HttpStatusCode.OK, ApiResponse(true, data = dto))
            }
        }
    }
}
