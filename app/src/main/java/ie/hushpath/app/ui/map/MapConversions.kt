package ie.hushpath.app.ui.map

import com.google.android.gms.maps.model.LatLng
import ie.hushpath.app.ui.plan.RoutePoint

// The only place the provider-neutral model meets the Google Maps type.
fun RoutePoint.toLatLng() = LatLng(lat, lng)

fun LatLng.toRoutePoint() = RoutePoint(latitude, longitude)
