package com.kerymov.data_rooms.utils

import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject

class PasswordHasher @Inject constructor() {

    private val secureRandom = SecureRandom()

    fun hashPassword(password: String): String {
        val salt = ByteArray(SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val hash = sha256(salt + password.toByteArray(Charsets.UTF_8))
        return "${salt.toHexString()}:${hash.toHexString()}"
    }

    fun verifyPassword(password: String, storedHash: String): Boolean {
        val parts = storedHash.split(":")
        if (parts.size != 2) return false

        val salt = parts[0].hexToByteArrayOrNull() ?: return false
        val expectedHash = parts[1].hexToByteArrayOrNull() ?: return false
        val actualHash = sha256(salt + password.toByteArray(Charsets.UTF_8))

        return MessageDigest.isEqual(expectedHash, actualHash)
    }

    fun hashRoomName(name: String): String {
        val normalized = name.trim().lowercase()
        return sha256(normalized.toByteArray(Charsets.UTF_8)).toHexString()
    }

    private fun sha256(input: ByteArray): ByteArray {
        return MessageDigest.getInstance(HASH_ALGORITHM).digest(input)
    }

    private fun ByteArray.toHexString(): String {
        return joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    private fun String.hexToByteArrayOrNull(): ByteArray? {
        if (length % 2 != 0 || isEmpty()) return null
        return try {
            ByteArray(length / 2) { index ->
                substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    private companion object {
        const val HASH_ALGORITHM = "SHA-256"
        const val SALT_LENGTH_BYTES = 16
    }
}
