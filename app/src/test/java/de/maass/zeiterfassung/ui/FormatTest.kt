package de.maass.zeiterfassung.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class FormatTest {

    @Test
    fun parseTimeDigits() {
        assertEquals(LocalTime.of(13, 25), parseTimeDigits("1325"))
        assertEquals(LocalTime.of(8, 25), parseTimeDigits("825"))
        assertEquals(LocalTime.of(8, 25), parseTimeDigits("0825"))
        assertEquals(LocalTime.of(8, 0), parseTimeDigits("8"))
        assertEquals(LocalTime.of(13, 0), parseTimeDigits("13"))
        assertEquals(LocalTime.of(0, 0), parseTimeDigits("0000"))
        assertNull(parseTimeDigits(""))
        assertNull(parseTimeDigits("2400"))
        assertNull(parseTimeDigits("1360"))
        assertNull(parseTimeDigits("12345"))
        assertNull(parseTimeDigits("12:3"))
    }

    @Test
    fun formatBalanceAndDays() {
        assertEquals("+1:30", formatBalance(90))
        assertEquals("−0:45", formatBalance(-45))
        assertEquals("±0:00", formatBalance(0))
        assertEquals("2,5", formatDays(2.5))
        assertEquals("30", formatDays(30.0))
    }

    @Test
    fun parseDuration() {
        assertEquals(480, parseDuration("8"))
        assertEquals(450, parseDuration("7,5"))
        assertEquals(450, parseDuration("7.5"))
        assertEquals(450, parseDuration("7:30"))
        assertEquals(0, parseDuration(""))
        assertEquals(0, parseDuration("0"))
        assertNull(parseDuration("7:5"))
        assertNull(parseDuration("7:60"))
        assertNull(parseDuration("-1"))
        assertNull(parseDuration("abc"))
    }

    @Test
    fun parseBalance() {
        assertEquals(150, parseBalance("2:30"))
        assertEquals(150, parseBalance("+2:30"))
        assertEquals(-90, parseBalance("-1,5"))
        assertEquals(-75, parseBalance("−1:15"))
        assertEquals(0, parseBalance(""))
        assertNull(parseBalance("-"))
        assertNull(parseBalance("--1"))
    }
}
