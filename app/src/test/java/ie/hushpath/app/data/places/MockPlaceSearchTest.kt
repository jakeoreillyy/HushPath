package ie.hushpath.app.data.places

import ie.hushpath.app.ui.plan.Place
import ie.hushpath.app.ui.plan.RoutePoint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val Trinity = Place("Trinity College", RoutePoint(53.3438, -6.2546))
private val Tara = Place("Tara Street Station", RoutePoint(53.3463, -6.2542))
private val Phoenix = Place("Phoenix Park", RoutePoint(53.3559, -6.3298))

class MockPlaceSearchTest {

    private val search = MockPlaceSearch(listOf(Trinity, Tara, Phoenix))

    @Test
    fun suggestsPlacesContainingTheTypedText() = runBlocking {
        val suggestions = search.suggest("tr", near = null)

        assertEquals(listOf("Trinity College", "Tara Street Station"), suggestions.map { it.title })
    }

    @Test
    fun matchingIgnoresCaseAndSurroundingSpaces() = runBlocking {
        val suggestions = search.suggest("  PHOENIX ", near = null)

        assertEquals(listOf("Phoenix Park"), suggestions.map { it.title })
    }

    @Test
    fun nothingTypedSuggestsNothing() = runBlocking {
        assertTrue(search.suggest("", near = null).isEmpty())
        assertTrue(search.suggest("   ", near = null).isEmpty())
    }

    @Test
    fun noMatchSuggestsNothing() = runBlocking {
        assertTrue(search.suggest("zzz", near = null).isEmpty())
    }

    @Test
    fun resolvingASuggestionGivesThePlaceWithItsLocation() = runBlocking {
        val suggestion = search.suggest("trinity", near = null).single()

        assertEquals(Trinity, search.resolve(suggestion))
    }

    @Test(expected = PlaceSearchException.NotFound::class)
    fun resolvingAnUnknownSuggestionFails() {
        runBlocking { search.resolve(PlaceSuggestion(id = "gone", title = "Gone")) }
    }
}
