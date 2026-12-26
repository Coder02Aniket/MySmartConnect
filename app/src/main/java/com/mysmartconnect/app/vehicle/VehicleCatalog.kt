package com.mysmartconnect.app.vehicle

import java.util.Locale

/**
 * A selectable vehicle identity used for the Home hero image and label.
 *
 * Pure JVM model (no Android imports) so detection and resolution stay unit-testable.
 */
data class VehicleProfile(
    val key: String,
    val displayName: String,
    val brand: String,
    val model: String,
    val subtitle: String,
    val isTvs: Boolean,
)

/**
 * Offline catalog of bundled vehicle profiles. Device/advertised names are matched on
 * case-insensitive keywords; anything unrecognised is resolved by the caller to [generic].
 */
object VehicleCatalog {

    const val KEY_TVS_RONIN = "tvs_ronin"
    const val KEY_TVS_APACHE = "tvs_apache"
    const val KEY_TVS_RAIDER = "tvs_raider"
    const val KEY_TVS_NTORQ = "tvs_ntorq"
    const val KEY_TVS_JUPITER = "tvs_jupiter"
    const val KEY_TVS_RADEON = "tvs_radeon"
    const val KEY_TVS_DEFAULT = "tvs_smartxonnect"
    const val KEY_GENERIC = "generic"

    val ronin = VehicleProfile(
        key = KEY_TVS_RONIN,
        displayName = "TVS Ronin",
        brand = "TVS",
        model = "Ronin",
        subtitle = "2026 TVS Ronin Mid · U368",
        isTvs = true,
    )

    val apache = VehicleProfile(
        key = KEY_TVS_APACHE,
        displayName = "TVS Apache",
        brand = "TVS",
        model = "Apache",
        subtitle = "TVS Apache RTR",
        isTvs = true,
    )

    val raider = VehicleProfile(
        key = KEY_TVS_RAIDER,
        displayName = "TVS Raider",
        brand = "TVS",
        model = "Raider",
        subtitle = "TVS Raider 125",
        isTvs = true,
    )

    val ntorq = VehicleProfile(
        key = KEY_TVS_NTORQ,
        displayName = "TVS NTORQ",
        brand = "TVS",
        model = "NTORQ",
        subtitle = "TVS NTORQ 125",
        isTvs = true,
    )

    val jupiter = VehicleProfile(
        key = KEY_TVS_JUPITER,
        displayName = "TVS Jupiter",
        brand = "TVS",
        model = "Jupiter",
        subtitle = "TVS Jupiter",
        isTvs = true,
    )

    val radeon = VehicleProfile(
        key = KEY_TVS_RADEON,
        displayName = "TVS Radeon",
        brand = "TVS",
        model = "Radeon",
        subtitle = "TVS Radeon",
        isTvs = true,
    )

    /**
     * Brand-level TVS fallback for advertised names that say TVS/SmartXonnect but do not
     * reveal a model. It does not claim to be the verified Ronin U368 cluster.
     */
    val defaultTvs = VehicleProfile(
        key = KEY_TVS_DEFAULT,
        displayName = "TVS SmartXonnect",
        brand = "TVS",
        model = "TVS",
        subtitle = "TVS SmartXonnect cluster",
        isTvs = true,
    )

    /** Model profiles shown in the manual vehicle picker (Auto and generic are added by the UI). */
    val profiles: List<VehicleProfile> = listOf(ronin, apache, raider, ntorq, jupiter, radeon)

    /** Fallback for non-TVS and unknown vehicles. */
    val generic = VehicleProfile(
        key = KEY_GENERIC,
        displayName = "Motorcycle",
        brand = "Other",
        model = "Motorcycle",
        subtitle = "Other motorcycle",
        isTvs = false,
    )

    /** Every profile a manual override may point at. */
    val all: List<VehicleProfile> = profiles + generic

    fun byKey(key: String?): VehicleProfile? {
        val clean = key?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return (profiles + defaultTvs + generic).firstOrNull { it.key.equals(clean, ignoreCase = true) }
    }

    /**
     * Resolves an advertised/connected Bluetooth device name to a catalog profile.
     * Returns `null` when the name is blank or does not look like a TVS bike; callers
     * then fall back to [generic].
     */
    fun fromDeviceName(name: String?): VehicleProfile? {
        val normalized = name?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            normalized.contains("ronin") -> ronin
            normalized.contains("apache") || normalized.contains("rtr") -> apache
            normalized.contains("raider") -> raider
            normalized.contains("ntorq") || normalized.contains("ntroq") -> ntorq
            normalized.contains("jupiter") -> jupiter
            normalized.contains("radeon") -> radeon
            normalized.contains("tvs") ||
                normalized.contains("smartxonnect") ||
                normalized.contains("smart connect") ||
                normalized.contains("smartconnect") -> defaultTvs
            else -> null
        }
    }

    /**
     * Resolves the profile shown on Home: manual override wins, then the last connected
     * vehicle, then the generic motorcycle.
     */
    fun resolve(overrideKey: String?, lastConnectedKey: String?): VehicleProfile =
        byKey(overrideKey) ?: byKey(lastConnectedKey) ?: generic
}
