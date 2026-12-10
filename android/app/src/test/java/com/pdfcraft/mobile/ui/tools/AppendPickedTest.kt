package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class AppendPickedTest {
    @Test fun appendsKeepingExistingOrder() {
        assertEquals(listOf("a", "b", "c", "d"), appendNew(listOf("a", "b"), listOf("c", "d")) { it })
    }

    @Test fun skipsDuplicatesAlreadyPresentOrRepeated() {
        assertEquals(listOf("a", "b", "c"), appendNew(listOf("a", "b"), listOf("b", "c", "c", "a")) { it })
    }

    @Test fun emptyAdditionKeepsList() {
        assertEquals(listOf("a"), appendNew(listOf("a"), emptyList<String>()) { it })
    }
}
