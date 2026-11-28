package ie.hushpath.app.data.location

import ie.hushpath.app.ui.plan.DublinCityCentre
import ie.hushpath.app.ui.plan.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private val Fix = RoutePoint(53.3331, -6.2489)

class OriginTest {

    @Test
    fun usesTheFixWhenThereIsOne() {
        val origin = chooseOrigin(permissionGranted = true, locationOn = true, fix = Fix)

        assertEquals(Fix, origin.point)
        assertNull(origin.fallbackReason)
    }

    @Test
    fun deniedPermissionFallsBackToCityCentre() {
        val origin = chooseOrigin(permissionGranted = false, locationOn = true, fix = Fix)

        assertEquals(DublinCityCentre, origin.point)
        assertEquals(FallbackReason.PERMISSION_DENIED, origin.fallbackReason)
    }

    @Test
    fun locationOffFallsBackToCityCentre() {
        val origin = chooseOrigin(permissionGranted = true, locationOn = false, fix = null)

        assertEquals(DublinCityCentre, origin.point)
        assertEquals(FallbackReason.LOCATION_OFF, origin.fallbackReason)
    }

    @Test
    fun noFixFallsBackToCityCentre() {
        val origin = chooseOrigin(permissionGranted = true, locationOn = true, fix = null)

        assertEquals(DublinCityCentre, origin.point)
        assertEquals(FallbackReason.UNAVAILABLE, origin.fallbackReason)
    }

    @Test
    fun permissionIsReportedBeforeLocationBeingOff() {
        val origin = chooseOrigin(permissionGranted = false, locationOn = false, fix = null)

        assertEquals(FallbackReason.PERMISSION_DENIED, origin.fallbackReason)
    }
}
