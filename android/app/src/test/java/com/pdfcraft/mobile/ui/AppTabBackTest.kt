package com.pdfcraft.mobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppTabBackTest {
    @Test fun backFromOtherTabsGoesHome() {
        assertEquals(AppTab.HOME, tabAfterBack(AppTab.TOOLS))
        assertEquals(AppTab.HOME, tabAfterBack(AppTab.FILES))
        assertEquals(AppTab.HOME, tabAfterBack(AppTab.SETTINGS))
    }

    @Test fun backOnHomeExits() {
        assertNull(tabAfterBack(AppTab.HOME))
    }
}
