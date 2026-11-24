package ie.hushpath.app.data.repository

import android.content.Context
import ie.hushpath.app.data.db.*
import kotlinx.coroutines.flow.Flow

class HushPathRepository(private val database: HushPathDatabase) {

    companion object {
        @Volatile
        private var INSTANCE: HushPathRepository? = null

        fun getInstance(context: Context): HushPathRepository {
            return INSTANCE ?: synchronized(this) {
                val db = HushPathDatabase.getDatabase(context)
                val instance = HushPathRepository(db)
                INSTANCE = instance
                instance
            }
        }
    }

    fun getWalkHistory(userId: String): Flow<List<WalkHistoryEntity>> =
        database.walkHistoryDao().getWalkHistory(userId)

    suspend fun insertWalk(walk: WalkHistoryEntity) =
        database.walkHistoryDao().insertWalk(walk)

    fun getSavedPlaces(userId: String): Flow<List<SavedPlaceEntity>> =
        database.savedPlaceDao().getSavedPlaces(userId)

    suspend fun insertSavedPlace(place: SavedPlaceEntity) =
        database.savedPlaceDao().insertSavedPlace(place)

    fun getPreferences(userId: String): Flow<UserPreferencesEntity?> =
        database.userPreferencesDao().getPreferences(userId)

    suspend fun savePreferences(preferences: UserPreferencesEntity) =
        database.userPreferencesDao().insertOrUpdatePreferences(preferences)

    fun getUser(userId: String): Flow<UserEntity?> =
        database.userDao().getUser(userId)

    suspend fun saveUser(user: UserEntity) =
        database.userDao().insertUser(user)
}
