package de.maass.zeiterfassung.notebook

import de.maass.zeiterfassung.domain.NotebookEvent
import de.maass.zeiterfassung.domain.at
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NtfyParserTest {

    // Format as returned by GET https://ntfy.sh/<topic>/json?poll=1
    private val response = """
        {"id":"hwQ2YpKdmg","time":1797403392,"expires":1797446592,"event":"open","topic":"zeit-test"}
        {"id":"sPs71M8A2T","time":1797403392,"expires":1797446592,"event":"message","topic":"zeit-test","message":"{\"v\":1,\"state\":\"unlocked\",\"time\":\"2026-12-16T08:03:12+01:00\"}"}
        {"id":"Xk3kEdL0zC","time":1797417600,"expires":1797460800,"event":"message","topic":"zeit-test","message":"{\"v\":1,\"state\":\"locked\",\"time\":\"2026-12-16T12:00:00+01:00\"}"}
        {"id":"keepalive1","time":1797417700,"event":"keepalive","topic":"zeit-test"}
        kaputt
    """.trimIndent()

    @Test
    fun parsesOnlyMessages() {
        val messages = parseNtfyLines(response)
        assertEquals(listOf("sPs71M8A2T", "Xk3kEdL0zC"), messages.map { it.id })
    }

    @Test
    fun parsesNotebookBody() {
        val events = parseNtfyLines(response).map { parseNotebookBody(it.body) }
        assertEquals(
            listOf(NotebookEvent(at("2026-12-16", "08:03:12"), true), NotebookEvent(at("2026-12-16", "12:00"), false)),
            events,
        )
    }

    @Test
    fun foreignBodiesAreIgnored() {
        assertNull(parseNotebookBody("Hallo"))
        assertNull(parseNotebookBody("""{"v":1,"state":"asleep","time":"2026-12-16T08:00:00+01:00"}"""))
        assertNull(parseNotebookBody("""{"v":1,"state":"locked","time":"gestern"}"""))
    }

    @Test
    fun topics() {
        assertTrue(isValidTopic(randomTopic()))
        assertEquals(29, randomTopic().length)
        assertFalse(isValidTopic("mit leerzeichen"))
        assertFalse(isValidTopic(""))
    }

    @Test
    fun nextSinceOverlapsByAMinute() {
        val messages = parseNtfyLines(response)
        assertEquals("1797417540", nextSince(messages, "1797400000"))
        assertEquals("1797400000", nextSince(emptyList(), "1797400000"))
    }
}
