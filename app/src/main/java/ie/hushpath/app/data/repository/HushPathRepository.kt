package ie.hushpath.app.data.repository

import android.content.Context
import ie.hushpath.app.data.db.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** The part of the repository that records finished walks, so a ViewModel can be tested without a database. */
interface WalkHistoryWriter {
    suspend fun insertWalk(walk: WalkHistoryEntity)
}

open class HushPathRepository(private val database: HushPathDatabase? = null) : WalkHistoryWriter {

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

    open fun getWalkHistory(userId: String): Flow<List<WalkHistoryEntity>> =
        database?.walkHistoryDao()?.getWalkHistory(userId) ?: flowOf(emptyList())

    override suspend fun insertWalk(walk: WalkHistoryEntity) {
        database?.walkHistoryDao()?.insertWalk(walk)
    }

    open fun getSavedPlaces(userId: String): Flow<List<SavedPlaceEntity>> =
        database?.savedPlaceDao()?.getSavedPlaces(userId) ?: flowOf(emptyList())

    open suspend fun insertSavedPlace(place: SavedPlaceEntity) {
        database?.savedPlaceDao()?.insertSavedPlace(place)
    }

    open suspend fun deleteSavedPlace(placeId: Long) {
        database?.savedPlaceDao()?.deleteSavedPlace(placeId)
    }

    open fun getPreferences(userId: String): Flow<UserPreferencesEntity?> =
        database?.userPreferencesDao()?.getPreferences(userId) ?: flowOf(null)

    open suspend fun savePreferences(preferences: UserPreferencesEntity) {
        database?.userPreferencesDao()?.insertOrUpdatePreferences(preferences)
    }

    open fun getUser(userId: String): Flow<UserEntity?> =
        database?.userDao()?.getUser(userId) ?: flowOf(null)

    open suspend fun saveUser(user: UserEntity) {
        database?.userDao()?.insertUser(user)
    }
}
