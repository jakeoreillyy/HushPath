package ie.hushpath.app.data.routing

import ie.hushpath.app.ui.plan.RoutePoint

/** Decodes Google's encoded polyline format (precision 5) into a list of points. */
object PolylineDecoder {

    fun decode(encoded: String): List<RoutePoint> {
        var index = 0

        // Each value is 5-bit chunks, lowest first, with 0x20 set on every chunk except the last.
        fun nextValue(): Int {
            var result = 0
            var shift = 0
            var chunk: Int
            do {
                require(index < encoded.length) { "Polyline ends in the middle of a value" }
                chunk = encoded[index++].code - 63
                result = result or ((chunk and 0x1f) shl shift)
                shift += 5
            } while (chunk >= 0x20)
            // The lowest bit is the sign.
            return if (result and 1 != 0) (result shr 1).inv() else result shr 1
        }

        val points = mutableListOf<RoutePoint>()
        var lat = 0
        var lng = 0
        while (index < encoded.length) {
            lat += nextValue()
            lng += nextValue()
            points += RoutePoint(lat / 1e5, lng / 1e5)
        }
        return points
    }
}
