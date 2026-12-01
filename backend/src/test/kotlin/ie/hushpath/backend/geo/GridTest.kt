package ie.hushpath.backend.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GridTest {

    @Test
    fun `cells are about 25 m across and a cell's centre falls in that cell`() {
        val key = Grid.cellOf(53.3331, -6.2602)
        val east = Grid.key(Grid.rowOf(key), Grid.colOf(key) + 1)
        val north = Grid.cellOf(Grid.centreLat(key) + 25.0 / 111_195, Grid.centreLng(key))

        assertEquals(key, Grid.cellOf(Grid.centreLat(key), Grid.centreLng(key)))
        assertEquals(25.0, metersBetween(Grid.centreLat(key), Grid.centreLng(key), Grid.centreLat(east), Grid.centreLng(east)), 0.5)
        assertEquals(Grid.rowOf(key) + 1, Grid.rowOf(north))
    }

    @Test
    fun `cells within a radius are all within it`() {
        val cells = Grid.cellsWithin(53.3331, -6.2602, 100.0)

        assertTrue(cells.size in 45..55) // π × 100² ÷ 25² ≈ 50
        cells.forEach { assertTrue(metersBetween(53.3331, -6.2602, Grid.centreLat(it), Grid.centreLng(it)) <= 100.0) }
    }

    @Test
    fun `a line covers every cell it passes through`() {
        val cells = Grid.cellsAlong(listOf(53.3300 to -6.2600, 53.3400 to -6.2600))

        // 1.1 km north is about 44 rows of cells.
        assertTrue(cells.size in 44..47)
        assertEquals(cells.size, cells.map { Grid.rowOf(it) }.toSet().size)
    }

    @Test
    fun `a polygon covers the cells whose centres are inside it, and only within the clip`() {
        // A square about 100 m on each side.
        val square = listOf(53.3300 to -6.2600, 53.3309 to -6.2600, 53.3309 to -6.2585, 53.3300 to -6.2585, 53.3300 to -6.2600)
        val everything = Area(53.0, -7.0, 54.0, -6.0)
        val cells = Grid.cellsInside(square, everything)

        assertTrue(cells.size in 12..20) // 100 m × 100 m ÷ 25² = 16
        assertTrue(Grid.cellOf(53.33045, -6.25925) in cells)
        assertFalse(Grid.cellOf(53.3320, -6.2592) in cells)
        assertTrue(Grid.cellsInside(square, Area(53.40, -6.0, 53.50, -5.9)).isEmpty())
    }

    @Test
    fun `an area splits into tiles that cover it`() {
        val area = Area(53.30, -6.30, 53.36, -6.20)
        val tiles = area.tiles(2_000.0)

        assertEquals(area.south, tiles.minOf { it.south }, 1e-9)
        assertEquals(area.north, tiles.maxOf { it.north }, 1e-9)
        assertEquals(area.east, tiles.maxOf { it.east }, 1e-9)
        assertTrue(tiles.size in 12..24)
    }

    @Test
    fun `the service area setting reads south, west, north, east`() {
        assertEquals(Area(53.2, -6.5, 53.5, -6.0), Area.parse("53.2, -6.5, 53.5, -6.0"))
    }
}
