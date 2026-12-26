package com.mysmartconnect.app.ui

import androidx.annotation.DrawableRes
import com.mysmartconnect.app.R
import com.mysmartconnect.app.vehicle.VehicleCatalog
import com.mysmartconnect.app.vehicle.VehicleProfile

/**
 * Maps each catalog profile to its bundled offline drawable using static references so
 * release resource shrinking keeps every vehicle image.
 */
@DrawableRes
fun vehicleImageRes(profile: VehicleProfile): Int = when (profile.key) {
    VehicleCatalog.KEY_TVS_RONIN -> R.drawable.ronin_hero
    VehicleCatalog.KEY_TVS_APACHE -> R.drawable.vehicle_tvs_apache
    VehicleCatalog.KEY_TVS_RAIDER -> R.drawable.vehicle_tvs_raider
    VehicleCatalog.KEY_TVS_NTORQ -> R.drawable.vehicle_tvs_ntorq
    VehicleCatalog.KEY_TVS_JUPITER -> R.drawable.vehicle_tvs_jupiter
    VehicleCatalog.KEY_TVS_RADEON -> R.drawable.vehicle_tvs_radeon
    VehicleCatalog.KEY_TVS_DEFAULT -> R.drawable.ronin_hero
    else -> R.drawable.vehicle_generic
}

/** True for the transparent custom illustration, which is fitted instead of cropped. */
fun vehicleImageIsIllustration(profile: VehicleProfile): Boolean =
    vehicleImageRes(profile) == R.drawable.ronin_hero
