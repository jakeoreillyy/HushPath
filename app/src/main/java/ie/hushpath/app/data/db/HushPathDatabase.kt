package ie.hushpath.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Adds the route score to saved walks without wiping the user's existing data.
private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE walk_history ADD COLUMN score INTEGER")
    }
}

@Database(
    entities = [
        UserEntity::class,
        WalkHistoryEntity::class,
        SavedPlaceEntity::class,
        UserPreferencesEntity::class,
        FriendEntity::class,
        SharedWalkEntity::class
    ],
    version = 4,
    exportSchema = false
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
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    HushPathDatabase::class.java,
                    "hushpath_database"
                ).addMigrations(MIGRATION_2_3).fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
