package com.group4.blecount.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketFormatTest {

    private val token = byteArrayOf(0x12, 0x34, 0x56, 0x78)

    @Test
    fun encodeThenDecodeGivesSameValues() {
        val bytes = PacketFormat.encode(Role.B, token, AdvMode.LOW_POWER, TxPower.MEDIUM)
        assertEquals(PacketFormat.PAYLOAD_SIZE, bytes.size)
        val p = PacketFormat.decode(bytes)!!
        assertEquals(Role.B, p.role)
        assertEquals("12345678", p.tokenHex)
        assertEquals(AdvMode.LOW_POWER, p.advMode)
        assertEquals(TxPower.MEDIUM, p.txPower)
    }

    @Test
    fun packetFitsInLegacyAdvertisement() {
        // 2 header bytes + 16-byte UUID + payload must fit in 31 bytes (even with 3 bytes of flags).
        val size = 2 + 16 + PacketFormat.PAYLOAD_SIZE
        assertTrue("advertisement is $size bytes", size + 3 <= 31)
    }

    @Test
    fun rejectsInvalidPackets() {
        assertNull(PacketFormat.decode(null))
        assertNull(PacketFormat.decode(byteArrayOf(1, 'A'.code.toByte(), 0x02, 1))) // too short
        val wrongVersion = PacketFormat.encode(Role.A, token, AdvMode.BALANCED, TxPower.LOW).also { it[0] = 9 }
        assertNull(PacketFormat.decode(wrongVersion))
        val unknownRole = PacketFormat.encode(Role.A, token, AdvMode.BALANCED, TxPower.LOW).also { it[1] = 'Z'.code.toByte() }
        assertNull(PacketFormat.decode(unknownRole))
    }

    @Test
    fun testPacketsAreNotCountable() {
        val p = PacketFormat.decode(PacketFormat.encode(Role.TEST, token, AdvMode.BALANCED, TxPower.MEDIUM))!!
        assertFalse(p.role.isCountable)
        assertTrue(Role.A.isCountable && Role.B.isCountable)
    }

    @Test
    fun hashIsStableForSameTokenAndDifferentForDifferentTokens() {
        val salt = byteArrayOf(9, 9, 9)
        val h1 = TokenHasher.hash(token, salt)
        assertEquals(h1, TokenHasher.hash(token.copyOf(), salt))
        assertNotEquals(h1, TokenHasher.hash(byteArrayOf(0x12, 0x34, 0x56, 0x79), salt))
        assertNotEquals("salt changes the hash", h1, TokenHasher.hash(token, byteArrayOf(1)))
        assertEquals(TokenHasher.HASH_HEX_LENGTH, h1.length)
        assertFalse("raw token must not appear in the hash", h1.contains("12345678"))
    }

    @Test
    fun checkCodeIsFourCharacters() {
        assertEquals(4, TokenHasher.checkCode(token).length)
        assertEquals(TokenHasher.checkCode(token), TokenHasher.checkCode(token.copyOf()))
    }
}
