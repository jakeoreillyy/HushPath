package ie.hushpath.app.data.repository

import ie.hushpath.app.data.db.*
import kotlinx.coroutines.flow.Flow

class HushPathRepository(private val database: HushPathDatabase) {
    val userDao = database.userDao()
    val walkHistoryDao = database.walkHistoryDao()
    val savedPlaceDao = database.savedPlaceDao()
    val userPreferencesDao = database.userPreferencesDao()

    fun getWalkHistory(userId: String): Flow<List<WalkHistoryEntity>> =
        walkHistoryDao.getWalkHistory(userId)

    suspend fun insertWalk(walk: WalkHistoryEntity) =
        walkHistoryDao.insertWalk(walk)

    fun getSavedPlaces(userId: String): Flow<List<SavedPlaceEntity>> =
        savedPlaceDao.getSavedPlaces(userId)

    fun getPreferences(userId: String): Flow<UserPreferencesEntity?> =
        userPreferencesDao.getPreferences(userId)

    suspend fun savePreferences(preferences: UserPreferencesEntity) =
        userPreferencesDao.insertOrUpdatePreferences(preferences)
}
