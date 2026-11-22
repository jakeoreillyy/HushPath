package ie.hushpath.backend

import ie.hushpath.backend.db.DatabaseFactory
import ie.hushpath.backend.models.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.BeforeClass
import org.junit.Test

class BackendTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun setup() {
            DatabaseFactory.init()
        }
    }

    @Test
    fun databaseInitializationSucceeds() {
        assertNotNull(DatabaseFactory)
    }

    @Test
    fun modelsSerializationValidation() {
        val user = UserDto(id = "user_1", username = "testuser", email = "test@hushpath.ie")
        assertEquals("user_1", user.id)
        assertEquals("testuser", user.username)
        assertEquals("test@hushpath.ie", user.email)
    }
}
