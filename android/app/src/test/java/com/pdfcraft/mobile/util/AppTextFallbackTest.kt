package com.pdfcraft.mobile.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Error paths must never crash because AppText was not attached yet (entry points before MainActivity.onCreate). */
class AppTextFallbackTest {
    @Before fun unattached() = AppText.detach()

    @After fun restore() = TestStrings.installEs()

    @Test fun friendlyMessageDoesNotThrowWhenUnattached() {
        val shown = friendlyMessage("Failed to compress PDF: boom")
        assertTrue(shown.isNotBlank())
        assertEquals(friendlyMessage(null), GENERIC_ERROR)
    }

    @Test fun friendlyErrorDoesNotThrowWhenUnattached() {
        assertTrue(friendlyError(RuntimeException("something odd")).isNotBlank())
        assertTrue(friendlyError(OutOfMemoryError("x")).isNotBlank())
        assertEquals("Mensaje propio", friendlyError(UserFacingException("Mensaje propio")))
    }

    @Test fun unattachedFallbackIsResourceFreeEnglish() {
        assertEquals("An unexpected error occurred while processing the file", GENERIC_ERROR)
        assertTrue(AppText.plural(com.pdfcraft.mobile.R.plurals.pages_count, 2, 2).isNotBlank())
        AppText.locale // must not throw
    }
}
