package com.example

import com.example.model.AppCandidate
import com.example.model.ClockFormatMode
import com.example.model.ContactCandidate
import com.example.model.VoiceCommand
import com.example.nlp.AmharicFuzzyContactMatcher
import com.example.nlp.AmharicIntentParser
import com.example.util.AmharicDateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AmharicVoiceLogicTest {

    private val parser = AmharicIntentParser()
    private val matcher = AmharicFuzzyContactMatcher()

    @Test
    fun `parses call, sms, app, wifi, flashlight and developer commands`() {
        assertEquals(VoiceCommand.CallContact("አበበ"), parser.parse("ለአበበ ደውል"))
        assertEquals(
            VoiceCommand.SendSms("ሳራ", "ሰላም ነሽ"),
            parser.parse("ለሳራ \"ሰላም ነሽ\" ብለህ ላክላት")
        )
        assertEquals(VoiceCommand.OpenApp("ዩቲዩብ"), parser.parse("ዩቲዩብ ክፈት"))
        assertEquals(VoiceCommand.OpenWifiSettings, parser.parse("ዋይፋይ ክፈት"))
        assertEquals(VoiceCommand.TellWifiStatus, parser.parse("ዋይፋይ ሁኔታ"))
        assertEquals(VoiceCommand.ToggleFlashlightOn, parser.parse("ፍላሽ አብራ"))
        assertEquals(VoiceCommand.ToggleFlashlightOff, parser.parse("ፍላሽ አጥፋ"))
        assertEquals(VoiceCommand.ReadLatestSms, parser.parse("የገባ መልዕክት አንብብ"))
        assertEquals(VoiceCommand.TellDeveloperAndSupport, parser.parse("ይህን አፕ የሰራው ማን ነው?"))
    }

    @Test
    fun `parses confirmation yes and no when awaiting confirmation`() {
        assertEquals(VoiceCommand.ConfirmYes, parser.parse("አዎ ላክ", isAwaitingConfirmation = true))
        assertEquals(VoiceCommand.ConfirmNo, parser.parse("አይ ሰርዝ", isAwaitingConfirmation = true))
    }

    @Test
    fun `parses app and contact disambiguation selections`() {
        val apps = listOf(
            AppCandidate("YouTube", "com.google.android.youtube"),
            AppCandidate("Telegram", "org.telegram.messenger")
        )
        assertEquals(0, parser.parseAppSelectionIndex("አንድ", apps))
        assertEquals(1, parser.parseAppSelectionIndex("telegram", apps))
    }

    @Test
    fun `fuzzy matcher normalizes geez homophones`() {
        val contacts = listOf(
            ContactCandidate("ሠላም ታደሰ", "0911000001"),
            ContactCandidate("ኃይሌ ገብረ", "0911000002"),
            ContactCandidate("ዳዊት አለሙ", "0911000003")
        )

        val selamMatches = matcher.rankAndFilter("ሰላም", contacts)
        assertTrue(selamMatches.isNotEmpty())
        assertEquals("ሠላም ታደሰ", selamMatches.first().displayName)

        val haileMatches = matcher.rankAndFilter("ሃይሌ", contacts)
        assertTrue(haileMatches.isNotEmpty())
        assertEquals("ኃይሌ ገብረ", haileMatches.first().displayName)
    }

    @Test
    fun `formats ethiopian 12h and standard 24h times properly`() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 30)
        }
        val eth = AmharicDateTimeFormatter.formatNaturalTime(cal, ClockFormatMode.ETHIOPIAN_12H)
        assertEquals("አሁን ሰዓቱ 2 ሰዓት ተኩል ጠዋት ነው።", eth)

        val std = AmharicDateTimeFormatter.formatNaturalTime(cal, ClockFormatMode.STANDARD_24H)
        assertEquals("አሁን ሰዓቱ 08 ከ30 ነው።", std)
    }
}
