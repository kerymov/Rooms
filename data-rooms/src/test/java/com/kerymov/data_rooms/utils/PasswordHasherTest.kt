package com.kerymov.data_rooms.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PasswordHasherTest {

    private lateinit var passwordHasher: PasswordHasher

    @Before
    fun setUp() {
        passwordHasher = PasswordHasher()
    }

    @Test
    fun `hashPassword produces different salted hashes for identical passwords`() {
        val hash1 = passwordHasher.hashPassword("secret123")
        val hash2 = passwordHasher.hashPassword("secret123")

        assertNotEquals(hash1, hash2)
        assertTrue(hash1.contains(":"))
        assertTrue(hash2.contains(":"))
    }

    @Test
    fun `verifyPassword returns true for matching password and false for wrong password`() {
        val storedHash = passwordHasher.hashPassword("my-room-pass")

        assertTrue(passwordHasher.verifyPassword("my-room-pass", storedHash))
        assertFalse(passwordHasher.verifyPassword("wrong-pass", storedHash))
        assertFalse(passwordHasher.verifyPassword("", storedHash))
    }

    @Test
    fun `verifyPassword returns false for malformed stored hash`() {
        assertFalse(passwordHasher.verifyPassword("pass", ""))
        assertFalse(passwordHasher.verifyPassword("pass", "no-colon-separator"))
        assertFalse(passwordHasher.verifyPassword("pass", "nothex:also-not-hex"))
        assertFalse(passwordHasher.verifyPassword("pass", "a:b:c"))
    }

    @Test
    fun `hashRoomName normalizes case and surrounding whitespace`() {
        val hash1 = passwordHasher.hashRoomName("  3x3 Chill Room  ")
        val hash2 = passwordHasher.hashRoomName("3x3 chill room")
        val hash3 = passwordHasher.hashRoomName("4x4 Chill Room")

        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hash3)
        assertEquals(64, hash1.length)
    }
}
