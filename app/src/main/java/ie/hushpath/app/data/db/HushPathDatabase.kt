package ie.hushpath.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserEntity::class,
        WalkHistoryEntity::class,
        SavedPlaceEntity::class,
        UserPreferencesEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HushPathDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun walkHistoryDao(): WalkHistoryDao
    abstract fun savedPlaceDao(): SavedPlaceDao
    abstract fun userPreferencesDao(): UserPreferencesDao

    companion object {
        @Volatile
        private var INSTANCE: HushPathDatabase? = null

        fun getDatabase(context: Context): HushPathDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    HushPathDatabase::class.java,
                    "hushpath_database"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
