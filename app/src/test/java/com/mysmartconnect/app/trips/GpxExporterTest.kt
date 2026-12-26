package com.mysmartconnect.app.trips

import com.mysmartconnect.app.trips.domain.GpxExporter
import com.mysmartconnect.app.trips.domain.GpxPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.StringReader
import java.time.Instant
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

class GpxExporterTest {

    private val gpxNs = "http://www.topografix.com/GPX/1/1"

    private fun parse(xml: String): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        return factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
    }

    @Test
    fun buildsValidGpxWithPointsTimeElevationAndExtensions() {
        val t0 = 1_700_000_000_000L
        val t1 = t0 + 10_000L
        val xml = GpxExporter.buildGpx(
            trackName = "Morning ride",
            points = listOf(
                GpxPoint(t0, 12.9715987, 77.5945627, accuracyM = 4.2, altitudeM = 920.46, speedKph = 42.4),
                GpxPoint(t1, -33.8688197, 151.2092955, accuracyM = 6.0),
            ),
            description = "Commute",
        )
        assertTrue(xml.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"))
        assertTrue(xml.contains("<gpx version=\"1.1\" creator=\"MySmartConnect\""))
        assertTrue(xml.contains("xmlns=\"$gpxNs\""))
        assertTrue(xml.contains("xmlns:msc=\"https://mysmartconnect.app/gpx/1\""))
        assertTrue(xml.contains("<metadata>"))
        assertTrue(xml.contains("<name>Morning ride</name>"))
        assertTrue(xml.contains("<desc>Commute</desc>"))
        assertTrue(xml.contains("<type>motorcycle</type>"))
        assertTrue(xml.contains("<trkpt lat=\"12.9715987\" lon=\"77.5945627\">"))
        assertTrue(xml.contains("<trkpt lat=\"-33.8688197\" lon=\"151.2092955\">"))
        assertTrue(xml.contains("<time>${Instant.ofEpochMilli(t0)}</time>"))
        assertTrue(xml.contains("<time>2023-11-14T22:13:20Z</time>"))
        assertTrue(xml.contains("<ele>920.5</ele>"))
        assertTrue(xml.contains("<msc:speedKph>42.4</msc:speedKph>"))
        assertTrue(xml.contains("<msc:accuracyM>4.2</msc:accuracyM>"))
        assertTrue(xml.contains("<msc:accuracyM>6.0</msc:accuracyM>"))

        val doc = parse(xml)
        assertEquals("gpx", doc.documentElement.localName)
        assertEquals(gpxNs, doc.documentElement.namespaceURI)
        val trkpts = doc.getElementsByTagNameNS(gpxNs, "trkpt")
        assertEquals(2, trkpts.length)
        val first = trkpts.item(0) as Element
        assertEquals("12.9715987", first.getAttribute("lat"))
        assertEquals("77.5945627", first.getAttribute("lon"))
    }

    @Test
    fun escapesXmlSpecialCharacters() {
        val name = "A & B <fast> \"quoted\" 'single'"
        val description = "Line <1> & \"2\" '3'"
        val xml = GpxExporter.buildGpx(
            name,
            listOf(GpxPoint(1_000L, 10.0, 20.0)),
            description,
        )
        assertTrue(
            xml.contains("<name>A &amp; B &lt;fast&gt; &quot;quoted&quot; &apos;single&apos;</name>"),
        )
        assertTrue(
            xml.contains("<desc>Line &lt;1&gt; &amp; &quot;2&quot; &apos;3&apos;</desc>"),
        )
        assertFalse(xml.contains("<fast>"))

        val doc = parse(xml)
        val parsedName = doc.getElementsByTagNameNS(gpxNs, "name").item(0) as Element
        val parsedDesc = doc.getElementsByTagNameNS(gpxNs, "desc").item(0) as Element
        assertEquals(name, parsedName.textContent)
        assertEquals(description, parsedDesc.textContent)
    }

    @Test
    fun filtersInvalidPointsAndKeepsCoordinateBoundaries() {
        val points = listOf(
            GpxPoint(500L, Double.NaN, 20.0),
            GpxPoint(600L, 10.0, Double.POSITIVE_INFINITY),
            GpxPoint(700L, 90.001, 20.0),
            GpxPoint(800L, 10.0, -180.001),
            GpxPoint(1_000L, 10.0, 20.0),
            GpxPoint(2_000L, 11.0, 21.0),
            GpxPoint(3_000L, -90.0, 180.0),
        )
        val xml = GpxExporter.buildGpx("Filtered", points)
        val doc = parse(xml)
        val trkpts = doc.getElementsByTagNameNS(gpxNs, "trkpt")
        assertEquals(3, trkpts.length)
        assertFalse(xml.contains("NaN"))
        assertFalse(xml.contains("Infinity"))
        assertTrue(xml.contains("<trkpt lat=\"-90.0000000\" lon=\"180.0000000\">"))
    }

    @Test
    fun sortsPointsByTimestampThenInputOrder() {
        val points = listOf(
            GpxPoint(3_000L, 30.0, 30.0),
            GpxPoint(1_000L, 10.0, 10.0),
            GpxPoint(2_000L, 20.0, 20.0),
            GpxPoint(1_000L, 11.0, 11.0),
        )
        val xml = GpxExporter.buildGpx("Sorted", points)
        val lat10 = xml.indexOf("lat=\"10.0000000\"")
        val lat11 = xml.indexOf("lat=\"11.0000000\"")
        val lat20 = xml.indexOf("lat=\"20.0000000\"")
        val lat30 = xml.indexOf("lat=\"30.0000000\"")
        assertTrue(lat10 >= 0 && lat10 < lat11)
        assertTrue(lat11 < lat20)
        assertTrue(lat20 < lat30)
        parse(xml)
    }

    @Test
    fun reportsWhetherTrackHasAtLeastTwoValidPoints() {
        val p1 = GpxPoint(1_000L, 10.0, 20.0)
        val p2 = GpxPoint(2_000L, 11.0, 21.0)
        assertFalse(GpxExporter.hasExportableTrack(emptyList()))
        assertFalse(GpxExporter.hasExportableTrack(listOf(p1)))
        assertTrue(GpxExporter.hasExportableTrack(listOf(p1, p2)))
        assertFalse(
            GpxExporter.hasExportableTrack(listOf(p1, GpxPoint(2_000L, Double.NaN, 21.0))),
        )
        assertFalse(
            GpxExporter.hasExportableTrack(
                listOf(GpxPoint(1L, 95.0, 0.0), GpxPoint(2L, 0.0, 200.0)),
            ),
        )
    }

    @Test
    fun emptyTrackStillProducesValidGpx() {
        val xml = GpxExporter.buildGpx("Empty", emptyList())
        assertTrue(xml.contains("<trkseg/>"))
        assertTrue(xml.contains("<name>Empty</name>"))
        val doc = parse(xml)
        assertEquals(0, doc.getElementsByTagNameNS(gpxNs, "trkpt").length)

        val invalidOnly = GpxExporter.buildGpx(" ", listOf(GpxPoint(1L, Double.NaN, 0.0)), null)
        assertFalse(invalidOnly.contains("<metadata>"))
        assertTrue(invalidOnly.contains("<trkseg/>"))
        assertTrue(invalidOnly.contains("<name>Trip</name>"))
        parse(invalidOnly)
    }

    @Test
    fun skipsNonFiniteOptionalFieldsAndIsDeterministic() {
        val points = listOf(
            GpxPoint(
                wallMs = 1_000L,
                lat = 12.5,
                lon = 77.5,
                accuracyM = Double.NaN,
                altitudeM = Double.POSITIVE_INFINITY,
                speedKph = Double.NEGATIVE_INFINITY,
            ),
        )
        val xml = GpxExporter.buildGpx("Non-finite", points)
        assertTrue(xml.contains("<trkpt lat=\"12.5000000\" lon=\"77.5000000\">"))
        assertFalse(xml.contains("<ele>"))
        assertFalse(xml.contains("<extensions>"))
        assertFalse(xml.contains("NaN"))
        assertFalse(xml.contains("Infinity"))
        assertEquals(xml, GpxExporter.buildGpx("Non-finite", points))
        parse(xml)
    }
}
