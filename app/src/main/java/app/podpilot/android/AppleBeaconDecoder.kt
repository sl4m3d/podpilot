package app.podpilot.android

/** Decoded fields from Apple's BLE Continuity/proximity-pairing advertisement. */
data class AirPodsSnapshot(
    val modelId: Int,
    val leftPercent: Int?,
    val rightPercent: Int?,
    val casePercent: Int?,
    val leftCharging: Boolean,
    val rightCharging: Boolean,
    val caseCharging: Boolean,
    val leftWearState: WearState,
    val rightWearState: WearState,
    val caseLidState: Int,
)

enum class WearState { IN_EAR, OUT_OF_EAR, IN_CASE, UNKNOWN }

/**
 * Parser for Apple's manufacturer-data Continuity messages.
 *
 * The raw advertisement is a sequence of [type, length, payload] records. The AirPods
 * proximity-pairing record is type 0x07, payload length 25, prefix 0x01. Public battery
 * values use 10% nibbles; 0xF means the value is currently unavailable.
 */
internal object AppleBeaconDecoder {
    const val APPLE_COMPANY_ID = 0x004C
    const val AIRPODS_5_MODEL_ID = 0x3620
    private const val MESSAGE_TYPE = 0x07
    private const val PAIRING_PAYLOAD_SIZE = 25
    private const val PAIRING_PREFIX = 0x01

    fun decode(manufacturerData: ByteArray): AirPodsSnapshot? {
        var offset = 0
        while (offset + 2 <= manufacturerData.size) {
            val type = manufacturerData[offset].toInt() and 0xFF
            val length = manufacturerData[offset + 1].toInt() and 0xFF
            val start = offset + 2
            val end = start + length
            if (length <= 0 || end > manufacturerData.size) return null

            if (type == MESSAGE_TYPE && length == PAIRING_PAYLOAD_SIZE) {
                val data = manufacturerData.copyOfRange(start, end)
                if ((data[0].toInt() and 0xFF) == PAIRING_PREFIX) {
                    return decodePairingPayload(data)
                }
            }
            offset = end
        }
        return null
    }

    private fun decodePairingPayload(data: ByteArray): AirPodsSnapshot {
        // Payload layout: prefix, model high/low, status, pod batteries, case flags/battery,
        // case-lid counter/state, colour and suffix.
        val modelId = ((data[1].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF)
        val status = data[3].toInt() and 0xFF
        val batteryByte = data[4].toInt() and 0xFF
        val caseByte = data[5].toInt() and 0xFF

        val primaryIsLeft = status and 0x20 != 0
        val areValuesFlipped = !primaryIsLeft
        val primaryBattery = (batteryByte ushr 4) and 0x0F
        val secondaryBattery = batteryByte and 0x0F
        // The public payload swaps the bud nibbles according to which bud is the primary mic.
        val leftNibble = if (areValuesFlipped) primaryBattery else secondaryBattery
        val rightNibble = if (areValuesFlipped) secondaryBattery else primaryBattery

        val flags = caseByte ushr 4
        val leftCharging = if (areValuesFlipped) flags and 0x02 != 0 else flags and 0x01 != 0
        val rightCharging = if (areValuesFlipped) flags and 0x01 != 0 else flags and 0x02 != 0
        val caseCharging = flags and 0x04 != 0

        val thisPodInCase = status and 0x40 != 0
        val onePodInCase = status and 0x10 != 0
        val bothPodsInCase = status and 0x04 != 0
        val wearBitsFlipped = areValuesFlipped xor thisPodInCase
        val leftInEar = if (wearBitsFlipped) status and 0x08 != 0 else status and 0x02 != 0
        val rightInEar = if (wearBitsFlipped) status and 0x02 != 0 else status and 0x08 != 0

        val leftWear = when {
            bothPodsInCase -> WearState.IN_CASE
            leftInEar -> WearState.IN_EAR
            onePodInCase || thisPodInCase -> WearState.UNKNOWN
            else -> WearState.OUT_OF_EAR
        }
        val rightWear = when {
            bothPodsInCase -> WearState.IN_CASE
            rightInEar -> WearState.IN_EAR
            onePodInCase || thisPodInCase -> WearState.UNKNOWN
            else -> WearState.OUT_OF_EAR
        }

        return AirPodsSnapshot(
            modelId = modelId,
            leftPercent = nibblePercent(leftNibble),
            rightPercent = nibblePercent(rightNibble),
            casePercent = nibblePercent(caseByte and 0x0F),
            leftCharging = leftCharging,
            rightCharging = rightCharging,
            caseCharging = caseCharging,
            leftWearState = leftWear,
            rightWearState = rightWear,
            caseLidState = data[6].toInt() and 0xFF,
        )
    }

    private fun nibblePercent(nibble: Int): Int? = when (nibble) {
        0x0F -> null
        else -> nibble.coerceAtMost(10) * 10
    }
}
