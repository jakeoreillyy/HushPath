package ie.hushpath.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class WalkHistoryDaoTest {
    private lateinit var db: HushPathDatabase
    private lateinit var dao: WalkHistoryDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, HushPathDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.walkHistoryDao()
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        db.close()
    }

    @Test
    fun writeAndReadWalkHistory() = runBlocking {
        val walk = WalkHistoryEntity(
            userId = "user_123",
            startLocation = "Home",
            destination = "Work",
            distanceKm = 1.2f,
            durationMinutes = 15,
            sensoryTags = "Avoid Steps",
            timestamp = System.currentTimeMillis()
        )
        dao.insertWalk(walk)

        val walks = dao.getWalkHistory("user_123").first()
        assertEquals(1, walks.size)
        assertEquals("Work", walks[0].destination)
    }
}
