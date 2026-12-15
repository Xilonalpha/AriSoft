package com.arisoft.companion

import org.junit.Assert.*
import org.junit.Test

class WakePhraseInternationalTest {
    @Test fun defaultAliasesPreserveCommand() {
        for (prefix in listOf("Hei", "Hey", "Hi", "Ciao", "Hola", "Salut", "Hallo")) {
            assertEquals("test", WakePhrase.commandAfter("$prefix AriSoft, test", WakePhrase.DEFAULT))
        }
        assertEquals("", WakePhrase.commandAfter("AriSoft", WakePhrase.DEFAULT))
    }

    @Test fun rejectsPrefixCollision() {
        assertNull(WakePhrase.commandAfter("AriSoftware test", WakePhrase.DEFAULT))
        assertNull(WakePhrase.commandAfter("Hey AriSoftware test", WakePhrase.DEFAULT))
    }

    @Test fun customPhraseRemainsExclusive() {
        assertNull(WakePhrase.commandAfter("Hey AriSoft test", "Hello Nova"))
        assertEquals("test", WakePhrase.commandAfter("Hello Nova test", "Hello Nova"))
    }
}
