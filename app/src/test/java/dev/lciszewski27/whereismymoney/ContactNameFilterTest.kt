package dev.lciszewski27.whereismymoney

import dev.lciszewski27.whereismymoney.domain.util.ContactNameFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactNameFilterTest {

    @Test
    fun emptyPick_createsNobody() {
        val result = ContactNameFilter.select(emptyList(), emptyList())
        assertTrue(result.toCreate.isEmpty())
        assertEquals(0, result.skipped)
    }

    @Test
    fun newNames_areAllCreated() {
        val result = ContactNameFilter.select(listOf("Alice", "Bob"), emptyList())
        assertEquals(listOf("Alice", "Bob"), result.toCreate)
        assertEquals(0, result.skipped)
    }

    @Test
    fun existingNames_areSkippedCaseInsensitively() {
        val result = ContactNameFilter.select(
            listOf("alice", "Bob"),
            listOf("Alice")
        )
        assertEquals(listOf("Bob"), result.toCreate)
        assertEquals(1, result.skipped)
    }

    @Test
    fun trimming_isAppliedBeforeMatching() {
        val result = ContactNameFilter.select(
            listOf("  Alice  "),
            listOf(" Alice ")
        )
        assertTrue(result.toCreate.isEmpty())
        assertEquals(1, result.skipped)
    }

    @Test
    fun blankNames_areSkipped() {
        val result = ContactNameFilter.select(listOf("", "   ", "Cara"), emptyList())
        assertEquals(listOf("Cara"), result.toCreate)
        assertEquals(2, result.skipped)
    }

    @Test
    fun duplicatesWithinOnePick_createOnePerson() {
        val result = ContactNameFilter.select(
            listOf("Alice", "alice", "ALICE"),
            emptyList()
        )
        assertEquals(listOf("Alice"), result.toCreate)
        assertEquals(2, result.skipped)
    }

    @Test
    fun importIsIdempotent() {
        val first = ContactNameFilter.select(listOf("Alice", "Bob"), emptyList())
        val second = ContactNameFilter.select(
            listOf("Alice", "Bob"),
            first.toCreate
        )
        assertTrue(second.toCreate.isEmpty())
        assertEquals(2, second.skipped)
    }
}