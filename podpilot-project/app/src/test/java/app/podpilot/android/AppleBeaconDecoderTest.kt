package app.podpilot.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AppleBeaconDecoderTest {
    @Test fun identifiesAirPods5AndReadsBatteryNibbleOrder() {
        val payload = samplePayload()
        val decoded = AppleBeaconDecoder.decode(payload)
        assertNotNull(decoded)
        assertEquals(AppleBeaconDecoder.AIRPODS_5_MODEL_ID, decoded!!.modelId)
        assertEquals(60, decoded.leftPercent)
        assertEquals(100, decoded.rightPercent)
        assertEquals(100, decoded.casePercent)
        assertEquals(WearState.IN_EAR, decoded.leftWearState)
        assertEquals(WearState.OUT_OF_EAR, decoded.rightWearState)
        assertEquals(false, decoded.leftCharging)
        assertEquals(true, decoded.rightCharging)
        assertEquals(true, decoded.caseCharging)
    }

    @Test fun unknownBatteryNibbleIsNotInventedAsZero() {
        val payload = samplePayload().apply { this[6] = 0xFF.toByte() }
        val decoded = AppleBeaconDecoder.decode(payload)!!
        assertNull(decoded.leftPercent)
        assertNull(decoded.rightPercent)
    }

    @Test fun rejectsNonPairingOrWrongLengthPayload() {
        assertNull(AppleBeaconDecoder.decode(byteArrayOf(0x07)))
        assertNull(AppleBeaconDecoder.decode(samplePayload().apply { this[0] = 0x06 }))
    }

    private fun samplePayload(): ByteArray = ByteArray(27).apply {
        this[0] = 0x07 // Continuity message type
        this[1] = 0x19 // payload length 25
        this[2] = 0x01 // proximity-pairing payload prefix
        this[3] = 0x36
        this[4] = 0x20
        this[5] = 0x22 // primary is left + left bud is in-ear
        this[6] = 0xA6.toByte() // primary 100%, secondary 60%
        this[7] = 0x6A // case 100%, right bud and case charging
        this[8] = 0x01
    }
}
