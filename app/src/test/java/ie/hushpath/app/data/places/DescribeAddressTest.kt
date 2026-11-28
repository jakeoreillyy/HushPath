package ie.hushpath.app.data.places

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DescribeAddressTest {

    @Test
    fun aStreetAddressHasTheHouseNumberFirst() {
        assertEquals("12 Pearse Street", describeAddress("12", "Pearse Street", "12", "Dublin"))
    }

    @Test
    fun aStreetWithNoHouseNumberIsJustTheStreet() {
        assertEquals("Pearse Street", describeAddress(null, "Pearse Street", "Pearse Street", "Dublin"))
    }

    @Test
    fun aBuildingWithNoStreetIsNamedByTheBuilding() {
        assertEquals("St Stephen's Green", describeAddress(null, null, "St Stephen's Green", "Dublin"))
    }

    @Test
    fun aFeatureNameThatIsOnlyANumberIsSkipped() {
        assertEquals("Dublin", describeAddress(null, null, "12", "Dublin"))
    }

    @Test
    fun blankPartsAreSkipped() {
        assertEquals("Dublin", describeAddress(" ", " ", " ", "Dublin"))
    }

    @Test
    fun nothingKnownGivesNull() {
        assertNull(describeAddress(null, null, null, null))
    }
}
