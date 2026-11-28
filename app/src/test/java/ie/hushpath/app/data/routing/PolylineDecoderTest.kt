package ie.hushpath.app.data.routing

import ie.hushpath.app.ui.plan.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PolylineDecoderTest {

    @Test
    fun decodesGoogleDocumentedExample() {
        val points = PolylineDecoder.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")

        assertEquals(
            listOf(
                RoutePoint(38.5, -120.2),
                RoutePoint(40.7, -120.95),
                RoutePoint(43.252, -126.453)
            ),
            points
        )
    }

    @Test
    fun emptyStringGivesNoPoints() {
        assertTrue(PolylineDecoder.decode("").isEmpty())
    }

    @Test
    fun singlePoint() {
        assertEquals(listOf(RoutePoint(38.5, -120.2)), PolylineDecoder.decode("_p~iF~ps|U"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun truncatedPolylineIsRejected() {
        PolylineDecoder.decode("_p~iF~ps")
    }
}
