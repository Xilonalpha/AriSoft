package com.arisoft.companion.engines

import org.junit.Assert.*
import org.junit.Test

class InternationalVoiceCommandsTest {
    @Test fun timeAcrossLanguages() {
        for (phrase in listOf("What time is it?", "Che ore sono?", "Qué hora es?", "几点了？", "今何時")) {
            assertEquals(InternationalVoiceCommands.Action.TIME, InternationalVoiceCommands.parse(phrase))
        }
    }
    @Test fun settingsAreExplicit() {
        assertEquals(InternationalVoiceCommands.Action.WIFI, InternationalVoiceCommands.parse("Open wifi settings"))
        assertEquals(InternationalVoiceCommands.Action.BLUETOOTH, InternationalVoiceCommands.parse("Apri impostazioni bluetooth"))
        assertNull(InternationalVoiceCommands.parse("Do not open wifi settings"))
        assertNull(InternationalVoiceCommands.parse("Explain open wifi settings"))
    }
    @Test fun localizedBatteryAndFailure() {
        assertEquals("Batteria: 42%", InternationalVoiceCommands.reply(InternationalVoiceCommands.Action.BATTERY, "it-IT", "42"))
        assertEquals("Operazione non riuscita.", InternationalVoiceCommands.reply(InternationalVoiceCommands.Action.SETTINGS, "it-IT", "error"))
    }
    @Test fun acknowledgementFallback() {
        assertEquals("it-IT" to "Sì, ti ascolto!", VoiceAcknowledgement.resolve("it-IT"))
        assertEquals("en-US" to "Yes, I’m listening.", VoiceAcknowledgement.resolve("xx"))
    }
}
