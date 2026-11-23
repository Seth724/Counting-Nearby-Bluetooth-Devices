package com.group4.blecount.core

import java.security.MessageDigest

/**
 * Privacy: the raw 4-byte token is never written to disk or CSV.
 *
 * [hash] is what goes into observations.csv. It mixes in a secret random "salt" that is
 * created once per scanner installation and never exported. Without the salt, someone
 * could try all 4 billion possible tokens and reverse the hash; with it they cannot.
 *
 * [checkCode] is a short code shown on BOTH the advertiser and the scanner screen so the
 * operator can see that the "A" the scanner hears is the A they are holding. It is
 * only displayed, never saved.
 */
object TokenHasher {
    const val HASH_HEX_LENGTH = 16

    fun hash(token: ByteArray, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        digest.update(token)
        return digest.digest().toHex().take(HASH_HEX_LENGTH)
    }

    fun checkCode(token: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("cs4473-check".toByteArray(Charsets.US_ASCII))
        digest.update(token)
        return digest.digest().toHex().take(4).uppercase()
    }
}
