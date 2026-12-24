package com.shoutboxapp.shoutbox.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputRulesTest {

    @Test
    fun `indian mobile numbers`() {
        assertTrue(isValidIndianMobile("9876543210"))
        assertTrue(isValidIndianMobile("6000000000"))
        assertFalse("starts with 5", isValidIndianMobile("5876543210"))
        assertFalse("too short", isValidIndianMobile("987654321"))
        assertFalse("too long", isValidIndianMobile("98765432100"))
        assertFalse("not digits", isValidIndianMobile("98765 4321"))
    }

    @Test
    fun `phone field keeps the 10 digits of typed or pasted numbers`() {
        assertEquals("9876543210", phoneDigits("9876543210"))
        assertEquals("9876543210", phoneDigits("+91 98765 43210"))
        assertEquals("9876543210", phoneDigits("+91-98765-43210"))
        assertEquals("9876543210", phoneDigits("098765 43210"))
        assertEquals("98765", phoneDigits("98765"))
        assertEquals("a typed 11th digit is ignored", "9876543210", phoneDigits("98765432107"))
        assertEquals("91 at the start of a 10-digit number stays", "9198765432", phoneDigits("9198765432"))
    }

    @Test
    fun `code field keeps at most 6 digits`() {
        assertEquals("123456", digitsOnly("123 456", CODE_DIGITS))
        assertEquals("123456", digitsOnly("1234567", CODE_DIGITS))
        assertEquals("12", digitsOnly("1a2", CODE_DIGITS))
    }

    @Test
    fun `username rules from wire-format`() {
        assertTrue(isValidUsername("chaiwala42"))
        assertTrue(isValidUsername("Chai_Wala"))
        assertTrue(isValidUsername("abcd"))
        assertTrue(isValidUsername("a".repeat(20)))
        assertFalse("3 characters", isValidUsername("abc"))
        assertFalse("21 characters", isValidUsername("a".repeat(21)))
        assertFalse("space", isValidUsername("chai wala"))
        assertFalse("dash", isValidUsername("chai-wala"))
        assertFalse("non-ASCII letter", isValidUsername("chäiwala"))
    }

    @Test
    fun `channel name rules from wire-format`() {
        assertTrue(isValidChannelName("Cricket tonight"))
        assertTrue(isValidChannelName("Tom & Jerry's"))
        assertTrue(isValidChannelName("a.b-c_d"))
        assertTrue("spaces at the ends don't count", isValidChannelName("  Chai  "))
        assertTrue("30 characters", isValidChannelName("a".repeat(30)))
        assertFalse("too short after trimming", isValidChannelName("  ab  "))
        assertFalse("31 characters", isValidChannelName("a".repeat(31)))
        assertFalse("not English letters", isValidChannelName("चाय पानी"))
        assertFalse("other symbols", isValidChannelName("Chai!"))
        assertFalse("emoji", isValidChannelName("Chai ☕"))
    }
}
