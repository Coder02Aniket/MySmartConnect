package com.mysmartconnect.app.alerts

import com.mysmartconnect.app.alerts.domain.HandlebarAction
import com.mysmartconnect.app.alerts.domain.HandlebarMapper
import com.mysmartconnect.app.alerts.domain.HandlebarPress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandlebarMapperTest {

    @Test
    fun detectPressOnZeroToNonZero() {
        assertEquals(1, HandlebarMapper.detectPress(null, 1))
        assertEquals(1, HandlebarMapper.detectPress(0, 1))
        assertEquals(8, HandlebarMapper.detectPress(0, 8))
        assertNull(HandlebarMapper.detectPress(null, 0))
        assertNull(HandlebarMapper.detectPress(0, 0))
    }

    @Test
    fun repeatedNonZeroDoesNotRetrigger() {
        assertNull(HandlebarMapper.detectPress(1, 1))
        assertNull(HandlebarMapper.detectPress(8, 8))
    }

    @Test
    fun transitionToDifferentNonZeroTriggers() {
        assertEquals(2, HandlebarMapper.detectPress(1, 2))
        assertEquals(4, HandlebarMapper.detectPress(8, 4))
    }

    @Test
    fun releaseAndNullDoNotTrigger() {
        assertNull(HandlebarMapper.detectPress(1, 0))
        assertNull(HandlebarMapper.detectPress(1, null))
        assertNull(HandlebarMapper.detectPress(null, null))
        assertEquals(1, HandlebarMapper.detectPress(0, 1))
    }

    @Test
    fun resolveRequiresEnabledMappingAndCode() {
        val mapping = mapOf(1 to HandlebarAction.ASSISTANT, 2 to HandlebarAction.MEDIA_NEXT)
        assertEquals(
            HandlebarPress(1, HandlebarAction.ASSISTANT),
            HandlebarMapper.resolve(enabled = true, mapping = mapping, pressCode = 1),
        )
        assertNull(HandlebarMapper.resolve(enabled = false, mapping = mapping, pressCode = 1))
        assertNull(HandlebarMapper.resolve(enabled = true, mapping = mapping, pressCode = 3))
        assertNull(HandlebarMapper.resolve(enabled = true, mapping = mapping, pressCode = null))
        assertNull(HandlebarMapper.resolve(enabled = true, mapping = emptyMap(), pressCode = 1))
    }

    @Test
    fun encodeMapSortsByCodeAndDecodeRoundTrips() {
        val mapping = mapOf(
            4 to HandlebarAction.READ_LATEST_ALERT,
            1 to HandlebarAction.ASSISTANT,
            2 to HandlebarAction.MEDIA_PLAY_PAUSE,
        )
        val encoded = HandlebarMapper.encodeMap(mapping)
        assertEquals("1:ASSISTANT,2:MEDIA_PLAY_PAUSE,4:READ_LATEST_ALERT", encoded)
        assertEquals(mapping, HandlebarMapper.decodeMap(encoded))
    }

    @Test
    fun decodeMapToleratesWhitespaceAndInvalidTokens() {
        val encoded = " 1 : ASSISTANT , ,bad, 0:MEDIA_NEXT, 256:MEDIA_NEXT, 3:NOT_REAL, x:MEDIA_NEXT, 2:MEDIA_NEXT:EXTRA,2:MEDIA_NEXT, 255:READ_NAV "
        val decoded = HandlebarMapper.decodeMap(encoded)
        assertEquals(
            mapOf(
                1 to HandlebarAction.ASSISTANT,
                2 to HandlebarAction.MEDIA_NEXT,
                255 to HandlebarAction.READ_NAV,
            ),
            decoded,
        )
        assertTrue(HandlebarMapper.decodeMap(null).isEmpty())
        assertTrue(HandlebarMapper.decodeMap("").isEmpty())
        assertTrue(HandlebarMapper.decodeMap("   ").isEmpty())
    }

    @Test
    fun encodeMapSkipsInvalidCodes() {
        val encoded = HandlebarMapper.encodeMap(
            mapOf(
                0 to HandlebarAction.ASSISTANT,
                1 to HandlebarAction.MEDIA_NEXT,
                300 to HandlebarAction.MEDIA_PREVIOUS,
            ),
        )
        assertEquals("1:MEDIA_NEXT", encoded)
    }

    @Test
    fun assignMovesActionToNewCode() {
        val initial = mapOf(
            1 to HandlebarAction.ASSISTANT,
            2 to HandlebarAction.MEDIA_NEXT,
        )
        val updated = HandlebarMapper.assign(initial, HandlebarAction.ASSISTANT, 5)
        assertEquals(
            mapOf(
                2 to HandlebarAction.MEDIA_NEXT,
                5 to HandlebarAction.ASSISTANT,
            ),
            updated,
        )
        assertFalse(updated.containsKey(1))
    }

    @Test
    fun assignReplacesActionAlreadyOnTargetCode() {
        val initial = mapOf(
            1 to HandlebarAction.ASSISTANT,
            2 to HandlebarAction.MEDIA_NEXT,
        )
        val updated = HandlebarMapper.assign(initial, HandlebarAction.MEDIA_PREVIOUS, 2)
        assertEquals(
            mapOf(
                1 to HandlebarAction.ASSISTANT,
                2 to HandlebarAction.MEDIA_PREVIOUS,
            ),
            updated,
        )
        assertFalse(updated.containsValue(HandlebarAction.MEDIA_NEXT))
    }

    @Test
    fun assignKeepsOneActionPerCodeAndOneCodePerAction() {
        var mapping: Map<Int, HandlebarAction> = emptyMap()
        mapping = HandlebarMapper.assign(mapping, HandlebarAction.READ_NAV, 3)
        mapping = HandlebarMapper.assign(mapping, HandlebarAction.MEDIA_NEXT, 3)
        assertEquals(mapOf(3 to HandlebarAction.MEDIA_NEXT), mapping)

        mapping = HandlebarMapper.assign(mapping, HandlebarAction.READ_NAV, 7)
        assertEquals(
            mapOf(3 to HandlebarAction.MEDIA_NEXT, 7 to HandlebarAction.READ_NAV),
            mapping,
        )
    }

    @Test
    fun removeActionRemovesOnlyThatAction() {
        val mapping = mapOf(
            1 to HandlebarAction.ASSISTANT,
            2 to HandlebarAction.MEDIA_NEXT,
        )
        assertEquals(
            mapOf(1 to HandlebarAction.ASSISTANT),
            HandlebarMapper.removeAction(mapping, HandlebarAction.MEDIA_NEXT),
        )
        assertEquals(mapping, HandlebarMapper.removeAction(mapping, HandlebarAction.READ_NAV))
        assertTrue(HandlebarMapper.removeAction(mapOf(1 to HandlebarAction.ASSISTANT), HandlebarAction.ASSISTANT).isEmpty())
    }

    @Test
    fun codeLabelUsesTwoDigitHex() {
        assertEquals("0x01", HandlebarMapper.codeLabel(1))
        assertEquals("0x0A", HandlebarMapper.codeLabel(10))
        assertEquals("0xFF", HandlebarMapper.codeLabel(255))
        assertEquals("0x00", HandlebarMapper.codeLabel(0))
    }

    @Test
    fun actionStorageKeyRoundTrips() {
        for (action in HandlebarAction.entries) {
            assertEquals(action, HandlebarAction.fromStorageKey(action.storageKey))
        }
        assertEquals(HandlebarAction.MEDIA_PLAY_PAUSE, HandlebarAction.fromStorageKey(" media_play_pause "))
        assertNull(HandlebarAction.fromStorageKey("UNKNOWN"))
        assertNull(HandlebarAction.fromStorageKey(""))
        assertNotNull(HandlebarAction.READ_LATEST_ALERT.label)
    }
}
