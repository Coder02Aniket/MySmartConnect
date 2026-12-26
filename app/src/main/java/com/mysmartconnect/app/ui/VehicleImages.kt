package com.mysmartconnect.app.ui

import androidx.annotation.DrawableRes
import com.mysmartconnect.app.R
import com.mysmartconnect.app.vehicle.VehicleCatalog
import com.mysmartconnect.app.vehicle.VehicleProfile

/**
 * Maps each catalog profile to its bundled offline transparent studio cutout using static
 * references so release resource shrinking keeps every vehicle image.
 */
@DrawableRes
fun vehicleImageRes(profile: VehicleProfile): Int = when (profile.key) {
    VehicleCatalog.KEY_TVS_RONIN -> R.drawable.vehicle_tvs_ronin
    VehicleCatalog.KEY_TVS_APACHE -> R.drawable.vehicle_tvs_apache
    VehicleCatalog.KEY_TVS_RAIDER -> R.drawable.vehicle_tvs_raider
    VehicleCatalog.KEY_TVS_NTORQ -> R.drawable.vehicle_tvs_ntorq
    VehicleCatalog.KEY_TVS_JUPITER -> R.drawable.vehicle_tvs_jupiter
    VehicleCatalog.KEY_TVS_RADEON -> R.drawable.vehicle_tvs_radeon
    VehicleCatalog.KEY_TVS_DEFAULT -> R.drawable.vehicle_tvs_ronin
    else -> R.drawable.vehicle_generic
}

/**
 * Every bundled vehicle asset is now a normalized 2:1 transparent studio cutout,
 * so it should always be fitted (never cropped) inside the hero card and Setup thumbnails.
 */
fun vehicleImageIsIllustration(profile: VehicleProfile): Boolean = true
