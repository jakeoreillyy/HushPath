package ie.hushpath.app.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import ie.hushpath.app.BuildConfig

@Database(
    entities = [
        UserEntity::class,
        WalkHistoryEntity::class,
        SavedPlaceEntity::class,
        UserPreferencesEntity::class,
        FriendEntity::class,
        SharedWalkEntity::class
    ],
    version = 7,
    exportSchema = true,
    // Version 7 only adds the nullable steps column, which Room can add itself, so walk history is kept.
    autoMigrations = [AutoMigration(from = 6, to = 7)]
)
abstract class HushPathDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun walkHistoryDao(): WalkHistoryDao
    abstract fun savedPlaceDao(): SavedPlaceDao
    abstract fun userPreferencesDao(): UserPreferencesDao
    abstract fun friendDao(): FriendDao

    companion object {
        @Volatile
        private var INSTANCE: HushPathDatabase? = null

        fun getDatabase(context: Context): HushPathDatabase {
            return INSTANCE ?: synchronized(this) {
                // Versions with no migration path: debug builds wipe local data on a version bump;
                // release builds have no fallback, so a missing migration fails loudly instead.
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    HushPathDatabase::class.java,
                    "hushpath_database"
                ).apply { if (BuildConfig.DEBUG) fallbackToDestructiveMigration(dropAllTables = true) }
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
