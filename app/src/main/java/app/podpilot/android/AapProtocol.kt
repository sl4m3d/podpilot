package app.podpilot.android

/**
 * Small, deliberately narrow Apple Accessory Protocol codec.
 *
 * Values and packet framing are based on community reverse-engineering documented by
 * the MIT-licensed GreenPods project (see THIRD_PARTY_NOTICES.md). This is not an
 * Apple-published protocol specification.
 */
internal object AapProtocol {
    const val PSM = 0x1001
    const val SERVICE_UUID = "74ec2172-0bad-4d01-8f77-997b2be0722a"

    val handshake = byteArrayOf(
        0x00, 0x00, 0x04, 0x00, 0x01, 0x00, 0x02, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    )

    val notificationFrames = listOf(
        byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x0F, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xEF.toByte(), 0xFF.toByte()),
        byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x0F, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()),
    )

    // Extended initialization packet used by recent H2+ AirPods models.
    val initExtended = byteArrayOf(
        0x04, 0x00, 0x04, 0x00, 0x4D, 0x00, 0xD7.toByte(),
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    )

    /** Listening-mode values: 1 off, 2 ANC, 3 transparency, 4 adaptive. */
    fun listeningMode(mode: Int): ByteArray = control(commandId = 0x0D, data1 = mode)

    /** Conversational Awareness: 1 enabled, 2 disabled. */
    fun conversationalAwareness(enabled: Boolean): ByteArray =
        control(commandId = 0x28, data1 = if (enabled) 1 else 2)

    /** In-ear detection: 1 enabled, 2 disabled. */
    fun earDetection(enabled: Boolean): ByteArray =
        control(commandId = 0x0A, data1 = if (enabled) 1 else 2)

    /** Adaptive Audio noise strength, 0..100. */
    fun adaptiveNoiseStrength(percent: Int): ByteArray =
        control(commandId = 0x2E, data1 = 100 - percent.coerceIn(0, 100))

    /** Cycle ANC, Transparency and Adaptive on stem press-and-hold. */
    fun listeningModeCycle(): ByteArray = control(commandId = 0x1A, data1 = 0x0E)

    fun control(commandId: Int, data1: Int, data2: Int = 0): ByteArray = byteArrayOf(
        0x04, 0x00, 0x04, 0x00, 0x09, 0x00,
        commandId.toByte(), data1.toByte(), data2.toByte(), 0x00, 0x00,
    )

    /** Returns the confirmed mode from an AAP Control response, otherwise null. */
    fun confirmedListeningMode(frame: ByteArray, length: Int = frame.size): Int? {
        if (length < 8) return null
        if (frame[0] != 0x04.toByte() || frame[1] != 0x00.toByte() ||
            frame[2] != 0x04.toByte() || frame[3] != 0x00.toByte()
        ) return null
        val opcode = (frame[4].toInt() and 0xFF) or ((frame[5].toInt() and 0xFF) shl 8)
        if (opcode != 0x0009 || (frame[6].toInt() and 0xFF) != 0x0D) return null
        return (frame[7].toInt() and 0xFF).takeIf { it in 1..4 }
    }
}
