package de.maass.zeiterfassung.ui

import de.maass.zeiterfassung.ui.entry.suggestDraft
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class SuggestDraftTest {

    private fun t(text: String) = LocalTime.parse(text)

    @Test
    fun forgottenMorningWithoutEntriesUsesNow() {
        val draft = suggestDraft(emptyList(), now = t("11:30"))
        assertEquals(t("08:00") to t("11:30"), draft.start to draft.end)
    }

    @Test
    fun forgottenMorningBeforeRunningTimer() {
        val draft = suggestDraft(listOf(t("11:00") to null), now = t("12:15"))
        assertEquals(t("08:00") to t("11:00"), draft.start to draft.end)
    }

    @Test
    fun afterLastFinishedEntry() {
        val draft = suggestDraft(listOf(t("08:00") to t("12:00")), now = null)
        assertEquals(t("12:00") to t("13:00"), draft.start to draft.end)
    }

    @Test
    fun otherDayWithoutEntries() {
        val draft = suggestDraft(emptyList(), now = null)
        assertEquals(t("08:00") to t("09:00"), draft.start to draft.end)
    }

    @Test
    fun earlyMorningBeforeEight() {
        val draft = suggestDraft(emptyList(), now = t("07:30"))
        assertEquals(t("08:00") to t("09:00"), draft.start to draft.end)
    }
}
