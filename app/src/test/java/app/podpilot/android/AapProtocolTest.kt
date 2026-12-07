package app.podpilot.android

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class AapProtocolTest {
    @Test fun ancCommandHasExpectedAapControlFrame() {
        assertArrayEquals(
            byteArrayOf(4, 0, 4, 0, 9, 0, 0x0D, 2, 0, 0, 0),
            AapProtocol.listeningMode(2),
        )
    }

    @Test fun adaptiveCommandIsClampedToProtocolRange() {
        assertEquals(0, AapProtocol.adaptiveNoiseStrength(140)[7].toInt() and 0xFF)
        assertEquals(100, AapProtocol.adaptiveNoiseStrength(-5)[7].toInt() and 0xFF)
    }

    @Test fun parserAcceptsMatchingListeningModeControlFrames() {
        val reply = byteArrayOf(4, 0, 4, 0, 9, 0, 0x0D, 3, 0, 0, 0)
        assertEquals(3, AapProtocol.confirmedListeningMode(reply))
        assertEquals(2, AapProtocol.confirmedListeningMode(AapProtocol.listeningMode(2)))
    }
}
