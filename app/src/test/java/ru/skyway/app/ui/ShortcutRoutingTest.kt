package ru.skyway.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.skyway.app.ui.navigation.TopLevelDestination
import ru.skyway.app.ui.navigation.topLevelForDeepLink

class ShortcutRoutingTest {
    @Test
    fun shortcutsOpenTheirTabsAndTripLinksStayWithNavigation() {
        assertEquals(TopLevelDestination.TRIPS, topLevelForDeepLink("skyway://trips"))
        assertEquals(TopLevelDestination.SCANNER, topLevelForDeepLink("skyway://scanner/"))
        assertNull("trip/{id} is a NavHost deep link", topLevelForDeepLink("skyway://trip/12345678-1234-1234-1234-123456789abc"))
        assertNull(topLevelForDeepLink(null))
    }
}
