package ie.hushpath.app.data.repository

import ie.hushpath.app.data.db.*
import kotlinx.coroutines.flow.Flow

class HushPathRepository(private val database: HushPathDatabase) {

    fun getWalkHistory(userId: String): Flow<List<WalkHistoryEntity>> =
        database.walkHistoryDao().getWalkHistory(userId)

    suspend fun insertWalk(walk: WalkHistoryEntity) =
        database.walkHistoryDao().insertWalk(walk)

    fun getSavedPlaces(userId: String): Flow<List<SavedPlaceEntity>> =
        database.savedPlaceDao().getSavedPlaces(userId)

    fun getPreferences(userId: String): Flow<UserPreferencesEntity?> =
        database.userPreferencesDao().getPreferences(userId)

    suspend fun savePreferences(preferences: UserPreferencesEntity) =
        database.userPreferencesDao().insertOrUpdatePreferences(preferences)
}
