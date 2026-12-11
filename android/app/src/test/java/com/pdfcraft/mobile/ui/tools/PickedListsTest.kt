package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PickedListsTest {
    // Imagen a PDF: the user removed "b"; the scaffold input list must follow, so "+" does not bring it back.
    @Test fun removedItemDoesNotReappearAfterAdding() {
        val entries = listOf("a", "c")                // after removing b
        val inputsSeenByScaffold = entries            // currentInputs()
        val inputs = appendNew(inputsSeenByScaffold, listOf("d")) { it }
        assertEquals(listOf("a", "c", "d"), syncEntries(entries, inputs) { it })
    }

    @Test fun syncKeepsOrderOfExistingAndDropsMissing() {
        assertEquals(listOf("c", "a", "d"), syncEntries(listOf("c", "a", "b"), listOf("a", "b2", "c", "d").filter { it != "b2" }) { it })
    }

    @Test fun syncFromEmptyTakesInputs() {
        assertEquals(listOf("x", "y"), syncEntries(emptyList(), listOf("x", "y")) { it })
    }

    @Test fun removingEverythingThenAddingGivesOnlyNew() {
        assertEquals(listOf("n"), syncEntries(emptyList(), appendNew(emptyList(), listOf("n")) { it }) { it })
    }

    @Test fun mapOrCleanupReturnsAllOnSuccess() {
        val deleted = ArrayList<Int>()
        assertEquals(listOf(2, 4, 6), mapOrCleanup(listOf(1, 2, 3), { it * 2 }) { deleted += it })
        assertTrue(deleted.isEmpty())
    }

    @Test fun mapOrCleanupDeletesAlreadyMadeCopiesOnFailure() {
        val deleted = ArrayList<Int>()
        val r = runCatching { mapOrCleanup(listOf(1, 2, 3), { if (it == 3) error("boom") else it * 10 }) { deleted += it } }
        assertEquals("boom", r.exceptionOrNull()?.message)
        assertEquals(listOf(10, 20), deleted)
    }

    @Test fun publishAllReturnsEntriesInOrder() {
        val rolled = ArrayList<String>()
        assertEquals(listOf("A", "B"), publishAllOrRollback(listOf("a", "b"), { it.uppercase() }) { rolled += it })
        assertTrue(rolled.isEmpty())
    }

    @Test fun publishAllRollsBackPublishedOnFailure() {
        val rolled = ArrayList<String>()
        val r = runCatching {
            publishAllOrRollback(listOf("a", "b", "c"), { if (it == "c") error("disk full") else it.uppercase() }) { rolled += it }
        }
        assertEquals("disk full", r.exceptionOrNull()?.message)
        assertEquals(listOf("A", "B"), rolled)
    }
}
