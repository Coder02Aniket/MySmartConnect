package com.mysmartconnect.app.trips.domain

import java.time.Instant
import java.util.Locale

/** One recorded track point to be exported to GPX. */
data class GpxPoint(
    val wallMs: Long,
    val lat: Double,
    val lon: Double,
    val accuracyM: Double? = null,
    val altitudeM: Double? = null,
    val speedKph: Double? = null,
)

/**
 * Pure-JVM GPX 1.1 exporter. Output is deterministic and contains no Android dependencies.
 */
object GpxExporter {

    private const val GPX_NS = "http://www.topografix.com/GPX/1/1"
    private const val GPX_XSI_NS = "http://www.w3.org/2001/XMLSchema-instance"
    private const val MSC_NS = "https://mysmartconnect.app/gpx/1"
    private const val DEFAULT_TRACK_NAME = "Trip"

    /**
     * A track is exportable when it has at least two points with valid finite coordinates,
     * so the resulting GPX track segment contains at least one line between points.
     */
    fun hasExportableTrack(points: List<GpxPoint>): Boolean =
        points.count { isValidCoordinate(it.lat, it.lon) } >= 2

    /**
     * Builds a GPX 1.1 XML document. Points are sorted by wall time (input order breaks ties),
     * points with invalid coordinates are dropped, and non-finite optional values are omitted.
     */
    fun buildGpx(trackName: String, points: List<GpxPoint>, description: String? = null): String {
        val validPoints = points
            .withIndex()
            .filter { isValidCoordinate(it.value.lat, it.value.lon) }
            .sortedWith(compareBy<IndexedValue<GpxPoint>>({ it.value.wallMs }, { it.index }))
            .map { it.value }

        val name = trackName.trim()
        val desc = description?.trim().orEmpty()

        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append(
            "<gpx version=\"1.1\" creator=\"MySmartConnect\" xmlns=\"$GPX_NS\" " +
                "xmlns:xsi=\"$GPX_XSI_NS\" xsi:schemaLocation=\"$GPX_NS $GPX_NS/gpx.xsd\" " +
                "xmlns:msc=\"$MSC_NS\">\n",
        )

        if (name.isNotEmpty() || desc.isNotEmpty()) {
            sb.append("  <metadata>\n")
            if (name.isNotEmpty()) sb.append("    <name>${escapeXml(name)}</name>\n")
            if (desc.isNotEmpty()) sb.append("    <desc>${escapeXml(desc)}</desc>\n")
            sb.append("  </metadata>\n")
        }

        sb.append("  <trk>\n")
        sb.append("    <name>${escapeXml(name.ifEmpty { DEFAULT_TRACK_NAME })}</name>\n")
        sb.append("    <type>motorcycle</type>\n")

        if (validPoints.isEmpty()) {
            sb.append("    <trkseg/>\n")
        } else {
            sb.append("    <trkseg>\n")
            for (point in validPoints) {
                sb.append("      <trkpt lat=\"${formatFixed(point.lat, 7)}\" lon=\"${formatFixed(point.lon, 7)}\">\n")
                val altitude = point.altitudeM?.takeIf { it.isFinite() }
                if (altitude != null) {
                    sb.append("        <ele>${formatFixed(altitude, 1)}</ele>\n")
                }
                sb.append("        <time>${Instant.ofEpochMilli(point.wallMs)}</time>\n")
                val speed = point.speedKph?.takeIf { it.isFinite() }
                val accuracy = point.accuracyM?.takeIf { it.isFinite() }
                if (speed != null || accuracy != null) {
                    sb.append("        <extensions>\n")
                    if (speed != null) {
                        sb.append("          <msc:speedKph>${formatFixed(speed, 1)}</msc:speedKph>\n")
                    }
                    if (accuracy != null) {
                        sb.append("          <msc:accuracyM>${formatFixed(accuracy, 1)}</msc:accuracyM>\n")
                    }
                    sb.append("        </extensions>\n")
                }
                sb.append("      </trkpt>\n")
            }
            sb.append("    </trkseg>\n")
        }

        sb.append("  </trk>\n")
        sb.append("</gpx>\n")
        return sb.toString()
    }

    private fun isValidCoordinate(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() &&
            lat >= -90.0 && lat <= 90.0 &&
            lon >= -180.0 && lon <= 180.0

    private fun formatFixed(value: Double, decimals: Int): String {
        val normalized = if (value == 0.0) 0.0 else value
        return String.format(Locale.US, "%.${decimals}f", normalized)
    }

    private fun escapeXml(value: String): String {
        val sb = StringBuilder(value.length + 16)
        for (ch in value) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
