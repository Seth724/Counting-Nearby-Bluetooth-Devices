package com.group4.blecount.core

import java.util.UUID

/**
 * The shared packet format. Advertisers build packets with [encode]; the scanner reads
 * them with [decode]. Both sides use this one file, so they always agree.
 *
 * A BLE advertisement can carry "service data": a UUID followed by a few bytes.
 * We use our own 128-bit project UUID and 7 bytes of data:
 *
 *   byte 0     format version (currently 1)
 *   byte 1     role: 'A' or 'B' ('T' = device-check test packet, never counted)
 *   byte 2     advertiser settings: high 4 bits = advertise mode, low 4 bits = TX power
 *   bytes 3-6  token: 4 random bytes chosen when Start is pressed (stable until Stop)
 *
 * Size check (legacy advertisements are at most 31 bytes):
 *   2 bytes header + 16 bytes UUID + 7 bytes data = 25 bytes. No device name is sent.
 */
object PacketFormat {
    const val PROJECT_UUID_STRING = "4473b1e0-0004-4c0d-9e5a-2f6b8d3c1a74"
    val PROJECT_UUID: UUID = UUID.fromString(PROJECT_UUID_STRING)

    const val VERSION: Byte = 1
    const val TOKEN_SIZE = 4
    const val PAYLOAD_SIZE = 3 + TOKEN_SIZE

    fun encode(role: Role, token: ByteArray, advMode: AdvMode, txPower: TxPower): ByteArray {
        require(token.size == TOKEN_SIZE) { "token must be $TOKEN_SIZE bytes" }
        val settings = ((advMode.code and 0x0F) shl 4) or (txPower.code and 0x0F)
        return byteArrayOf(VERSION, role.code, settings.toByte()) + token
    }

    /**
     * Returns null for anything that is not a valid project packet (wrong version,
     * too short, unknown role). Null input (no service data) also returns null.
     */
    fun decode(payload: ByteArray?): DecodedPacket? {
        if (payload == null || payload.size < PAYLOAD_SIZE) return null
        if (payload[0] != VERSION) return null
        val role = Role.fromCode(payload[1]) ?: return null
        val settings = payload[2].toInt() and 0xFF
        val token = payload.copyOfRange(3, 3 + TOKEN_SIZE)
        return DecodedPacket(
            role = role,
            tokenHex = token.toHex(),
            token = token,
            advMode = AdvMode.fromCode(settings shr 4),
            txPower = TxPower.fromCode(settings and 0x0F),
        )
    }
}

/** A decoded packet. [tokenHex] is used for equality; [token] is kept only in memory. */
class DecodedPacket(
    val role: Role,
    val tokenHex: String,
    val token: ByteArray,
    val advMode: AdvMode?,
    val txPower: TxPower?,
)

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }
