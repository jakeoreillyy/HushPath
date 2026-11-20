package ie.hushpath.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WalkHistoryDao {
    @Query("SELECT * FROM walk_history WHERE userId = :userId ORDER BY timestamp DESC")
    fun getWalkHistory(userId: String): Flow<List<WalkHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWalk(walk: WalkHistoryEntity)

    @Query("DELETE FROM walk_history WHERE walkId = :walkId")
    suspend fun deleteWalk(walkId: Long)
}
