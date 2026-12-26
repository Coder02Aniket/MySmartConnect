package com.mysmartconnect.app.alerts

import com.mysmartconnect.app.alerts.domain.AlertKind
import com.mysmartconnect.app.alerts.domain.AlertNotificationInput
import com.mysmartconnect.app.alerts.domain.AlertParser
import com.mysmartconnect.app.alerts.domain.AlertSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertParserTest {

    private val allEnabled = AlertSettings(
        callsEnabled = true,
        smsEnabled = true,
        whatsappEnabled = true,
    )

    private fun callInput(
        key: String = "call-1",
        packageName: String = "com.google.android.dialer",
        category: String? = "call",
        title: String? = "Mom",
        text: String? = "Incoming call",
    ) = AlertNotificationInput(
        key = key,
        packageName = packageName,
        category = category,
        title = title,
        text = text,
        postedAtMs = 1234L,
    )

    private fun smsInput(
        key: String = "sms-1",
        packageName: String = "com.google.android.apps.messaging",
        title: String? = "Alice",
        text: String? = "Meet at 6",
        bigText: String? = null,
        isOngoing: Boolean = false,
        isGroupSummary: Boolean = false,
    ) = AlertNotificationInput(
        key = key,
        packageName = packageName,
        category = "msg",
        title = title,
        text = text,
        bigText = bigText,
        isOngoing = isOngoing,
        isGroupSummary = isGroupSummary,
        postedAtMs = 2000L,
    )

    private fun whatsappInput(
        key: String = "wa-1",
        packageName: String = "com.whatsapp",
        title: String? = "Rahul",
        text: String? = "Ping me",
        isOngoing: Boolean = false,
        isGroupSummary: Boolean = false,
    ) = AlertNotificationInput(
        key = key,
        packageName = packageName,
        category = "msg",
        title = title,
        text = text,
        isOngoing = isOngoing,
        isGroupSummary = isGroupSummary,
        postedAtMs = 3000L,
    )

    @Test
    fun callAlertUsesCallerNameAndRespectsEnabled() {
        val event = AlertParser.parse(callInput(), allEnabled)
        assertNotNull(event)
        event!!
        assertEquals(AlertKind.CALL, event.kind)
        assertEquals("Call", event.sourceLabel)
        assertEquals("Mom", event.title)
        assertEquals("MOM", event.callerText)
        assertEquals("CALL MOM", event.bannerText)
        assertEquals("Incoming call from Mom", event.spokenText)
        assertEquals("call-1", event.key)
        assertEquals(1234L, event.postedAtMs)

        assertNull(AlertParser.parse(callInput(), AlertSettings()))
        assertNull(AlertParser.parse(callInput(), AlertSettings(smsEnabled = true, whatsappEnabled = true)))
    }

    @Test
    fun callAlertDetectedByCategoryOrDialerPackage() {
        val byCategory = AlertParser.parse(
            callInput(packageName = "com.example.voip", category = "CALL"),
            allEnabled,
        )
        assertNotNull(byCategory)
        assertEquals(AlertKind.CALL, byCategory!!.kind)

        val byPackage = AlertParser.parse(
            callInput(packageName = "com.android.dialer", category = null),
            allEnabled,
        )
        assertNotNull(byPackage)

        val navigation = AlertNotificationInput(
            key = "nav-1",
            packageName = "com.google.android.apps.maps",
            category = "navigation",
            title = "Turn left",
            text = "In 200 m",
            isOngoing = true,
        )
        assertNull(AlertParser.parse(navigation, allEnabled))
        assertNull(AlertParser.parse(AlertNotificationInput(key = "x", packageName = "com.example"), allEnabled))
    }

    @Test
    fun callWithBlankTitleFallsBackToBodyAndBlankEverythingIsIgnored() {
        val event = AlertParser.parse(callInput(title = "   ", text = "Dad"), allEnabled)
        assertNotNull(event)
        assertEquals("Dad", event!!.title)
        assertEquals("DAD", event.callerText)

        assertNull(AlertParser.parse(callInput(title = "  ", text = null), allEnabled))
    }

    @Test
    fun callTruncatesCallerToSeventeenAsciiChars() {
        val event = AlertParser.parse(
            callInput(title = "Maximiliano Rodriguez", text = null),
            allEnabled,
        )
        assertNotNull(event)
        assertEquals("MAXIMILIANO RODRI", event!!.callerText)
        assertEquals(17, event.callerText!!.length)
        assertTrue(event.bannerText.length <= 17)
        assertTrue(event.bannerText.startsWith("CALL "))
    }

    @Test
    fun smsAlertForGoogleMessagesAndSamsung() {
        val google = AlertParser.parse(smsInput(), allEnabled)
        assertNotNull(google)
        google!!
        assertEquals(AlertKind.SMS, google.kind)
        assertEquals("SMS", google.sourceLabel)
        assertEquals("Alice", google.title)
        assertEquals("Meet at 6", google.body)
        assertEquals("SMS ALICE", google.bannerText)
        assertNull(google.callerText)
        assertEquals("SMS from Alice: Meet at 6", google.spokenText)

        val samsung = AlertParser.parse(
            smsInput(packageName = "com.samsung.android.messaging", title = "Bob", text = "Hi"),
            allEnabled,
        )
        assertNotNull(samsung)
        assertEquals(AlertKind.SMS, samsung!!.kind)
    }

    @Test
    fun smsDisabledAndWhatsappDisabledReturnNull() {
        assertNull(AlertParser.parse(smsInput(), AlertSettings(callsEnabled = true, whatsappEnabled = true)))
        assertNull(
            AlertParser.parse(
                whatsappInput(),
                AlertSettings(callsEnabled = true, smsEnabled = true),
            ),
        )
    }

    @Test
    fun whatsappAlertAndBusinessPackage() {
        val event = AlertParser.parse(whatsappInput(), allEnabled)
        assertNotNull(event)
        event!!
        assertEquals(AlertKind.WHATSAPP, event.kind)
        assertEquals("WhatsApp", event.sourceLabel)
        assertEquals("Rahul", event.title)
        assertEquals("Ping me", event.body)
        assertEquals("WA RAHUL", event.bannerText)
        assertEquals("WhatsApp message from Rahul: Ping me", event.spokenText)
        assertNull(event.callerText)

        val business = AlertParser.parse(
            whatsappInput(packageName = "com.whatsapp.w4b", title = "Support", text = "Hello"),
            allEnabled,
        )
        assertNotNull(business)
        assertEquals(AlertKind.WHATSAPP, business!!.kind)
    }

    @Test
    fun groupSummaryAndOngoingMessagesAreIgnored() {
        assertNull(AlertParser.parse(smsInput(isGroupSummary = true), allEnabled))
        assertNull(AlertParser.parse(smsInput(isOngoing = true), allEnabled))
        assertNull(AlertParser.parse(whatsappInput(isGroupSummary = true), allEnabled))
        assertNull(AlertParser.parse(whatsappInput(isOngoing = true), allEnabled))

        val ongoingCall = AlertParser.parse(
            callInput().copy(isOngoing = true),
            allEnabled,
        )
        assertNotNull(ongoingCall)
    }

    @Test
    fun blankMessageIsIgnoredAndBlankTitleUsesFallbackSender() {
        assertNull(AlertParser.parse(smsInput(title = " ", text = " "), allEnabled))
        assertNull(AlertParser.parse(whatsappInput(title = null, text = ""), allEnabled))

        val sms = AlertParser.parse(smsInput(title = " ", text = "Only body"), allEnabled)
        assertNotNull(sms)
        assertEquals("SMS", sms!!.title)
        assertEquals("SMS SMS", sms.bannerText)
        assertEquals("SMS from SMS: Only body", sms.spokenText)
    }

    @Test
    fun prefersBigTextAndSanitizesLongStrings() {
        val longBody = "word ".repeat(80)
        val event = AlertParser.parse(
            smsInput(title = "A".repeat(100), text = "short", bigText = longBody),
            allEnabled,
        )
        assertNotNull(event)
        event!!
        assertEquals(60, event.title.length)
        assertTrue(event.body.length in 190..200)
        assertTrue(event.body.startsWith("word word word"))
        assertTrue(event.bannerText.length <= 17)
        assertTrue(event.spokenText.length < 300)
    }

    @Test
    fun bannerTruncatesAndUppercasesAscii() {
        val event = AlertParser.parse(
            smsInput(title = "Christopher Johnson", text = "Hey"),
            allEnabled,
        )
        assertNotNull(event)
        assertEquals("SMS CHRISTOPHER J", event!!.bannerText)
        assertEquals(17, event.bannerText.length)
    }

    @Test
    fun vipFilterByNameAndListSeparators() {
        assertTrue(AlertParser.isVip("Rahul Sharma", "Hi", "rahul"))
        assertTrue(AlertParser.isVip("Rahul Sharma", "Hi", "Dad; rahul\nWork"))
        assertTrue(AlertParser.isVip("Rahul Sharma", "Hi", "Dad, RAHUL,Work"))
        assertFalse(AlertParser.isVip("Rahul Sharma", "Hi", "Dad, Work"))
        assertFalse(AlertParser.isVip("Rahul Sharma", "Hi", ""))
        assertFalse(AlertParser.isVip("Rahul Sharma", "Hi", "   "))
    }

    @Test
    fun vipFilterIgnoresSingleCharTokens() {
        assertFalse(AlertParser.isVip("A", "A", "a"))
        assertTrue(AlertParser.isVip("Amit", "Hi", "am"))
    }

    @Test
    fun vipFilterMatchesPhoneNumbersByLastTenDigits() {
        assertTrue(AlertParser.isVip("Unknown", "Call from +91 98765 43210", "9876543210"))
        assertTrue(AlertParser.isVip("Mother", "+919876543210", "98765 43210"))
        assertTrue(AlertParser.isVip("Unknown", "9876543210", "+91 98765 43210"))
        assertFalse(AlertParser.isVip("Unknown", "+91 98765 43210", "9876543211"))
        assertFalse(AlertParser.isVip("Unknown", "123", "1234"))
        assertTrue(AlertParser.isVip("Unknown", "Phone 9876543210", "43210"))
    }

    @Test
    fun vipOnlyFiltersCallsSmsAndWhatsapp() {
        val settings = AlertSettings(
            callsEnabled = true,
            smsEnabled = true,
            whatsappEnabled = true,
            vipOnly = true,
            vipContacts = "Mom; 9876543210",
        )

        assertNotNull(AlertParser.parse(callInput(title = "Mom"), settings))
        assertNull(AlertParser.parse(callInput(title = "Spam", text = "Incoming call"), settings))

        assertNull(AlertParser.parse(smsInput(title = "Unknown", text = "Hi"), settings))

        val fromNumber = AlertParser.parse(
            smsInput(title = "+91 98765 43210", text = "Ping"),
            settings,
        )
        assertNotNull(fromNumber)

        assertNull(AlertParser.parse(whatsappInput(title = "Random", text = "Ping"), settings))
        assertNotNull(AlertParser.parse(whatsappInput(title = "Mom", text = "Ping"), settings))
    }

    @Test
    fun emptyVipListWithVipOnlyBlocksEverything() {
        val settings = AlertSettings(
            callsEnabled = true,
            smsEnabled = true,
            whatsappEnabled = true,
            vipOnly = true,
            vipContacts = "",
        )
        assertNull(AlertParser.parse(callInput(title = "Mom"), settings))
        assertNull(AlertParser.parse(smsInput(), settings))
        assertNull(AlertParser.parse(whatsappInput(), settings))
    }

    @Test
    fun dedupKeyStableAndChangesWithNewMessage() {
        val a = AlertParser.parse(smsInput(key = "sms-1", text = "Hello"), allEnabled)
        val b = AlertParser.parse(smsInput(key = "sms-1", text = "Hello"), allEnabled)
        val c = AlertParser.parse(smsInput(key = "sms-1", text = "Hello again"), allEnabled)
        val d = AlertParser.parse(smsInput(key = "sms-2", text = "Hello"), allEnabled)
        assertNotNull(a)
        assertEquals(a!!.dedupKey, b!!.dedupKey)
        assertNotEquals(a.dedupKey, c!!.dedupKey)
        assertNotEquals(a.dedupKey, d!!.dedupKey)
        assertTrue(a.dedupKey.startsWith("SMS:"))
    }

    @Test
    fun truncateLcdCollapsesWhitespaceAndKeepsAsciiUpper() {
        assertEquals("HELLO WORLD", AlertParser.truncateLcd("  hello   world  "))
        assertEquals("HELLO WORLD AGAIN", AlertParser.truncateLcd("hello world again"))
        assertEquals(17, AlertParser.truncateLcd("abcdefghijklmnopqrstuvwxyz").length)
        assertEquals("ABCDEFGHIJKLMNOPQ", AlertParser.truncateLcd("abcdefghijklmnopqrstuvwxyz"))
        assertEquals("JOS", AlertParser.truncateLcd("José"))
        assertEquals("ABC DEF", AlertParser.truncateLcd("abc\tdef"))
        assertEquals("", AlertParser.truncateLcd(""))
        assertEquals("AB", AlertParser.truncateLcd("abcdef", 2))
    }

    @Test
    fun formatBannerHandlesBlankNameAndTruncation() {
        assertEquals("SMS ALICE", AlertParser.formatBanner("SMS", "Alice"))
        assertEquals("WA", AlertParser.formatBanner("WA", "   "))
        assertEquals("SMS", AlertParser.formatBanner("sms", ""))
        assertEquals("SMS CHRISTOPHER J", AlertParser.formatBanner("SMS", "Christopher Johnson"))
        assertEquals(17, AlertParser.formatBanner("SMS", "Christopher Johnson").length)
        assertEquals("LONG PREFIX XY", AlertParser.formatBanner("long prefix", "xyz", 14))
        assertEquals("AB", AlertParser.formatBanner("AB", "CD", 2))
    }

    @Test
    fun normalizeForMatchLowercasesAndKeepsLettersDigits() {
        assertEquals("rahulsharma91", AlertParser.normalizeForMatch("Rahul Sharma +91"))
        assertEquals("919876543210", AlertParser.normalizeForMatch("+91 98765-43210"))
        assertEquals("", AlertParser.normalizeForMatch("  --  "))
    }
}
