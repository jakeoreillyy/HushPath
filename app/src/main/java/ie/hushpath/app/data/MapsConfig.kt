package ie.hushpath.app.data

import ie.hushpath.app.BuildConfig

/** True when a real Maps API key was configured in local.properties. Otherwise use mock routing. */
val hasMapsKey: Boolean get() = BuildConfig.MAPS_API_KEY.isNotEmpty()
