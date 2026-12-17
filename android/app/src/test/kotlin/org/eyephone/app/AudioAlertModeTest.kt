package org.eyephone.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioAlertModeTest {
    @Test
    fun `audio alert mode cycles through all options cleanly`() {
        val start = AudioAlertMode.EARCONS_HAPTICS_SPEECH
        val second = start.next()
        val third = second.next()
        val wrapped = third.next()

        assertEquals(AudioAlertMode.EARCONS_AND_HAPTICS, second)
        assertEquals(AudioAlertMode.HAPTICS_ONLY, third)
        assertEquals(start, wrapped)
    }
}
