package com.dshmobile.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsModelTest {
    @Test fun ubuntuIsTheDefaultMode() {
        assertEquals(DshMode.UBUNTU, DshSettings().mode)
        assertEquals(DshMode.UBUNTU, DshMode.fromId(null))
        assertEquals(DshMode.UBUNTU, DshMode.fromId("garbage"))
    }

    @Test fun modesParseById() {
        assertEquals(DshMode.TERMUX, DshMode.fromId("termux"))
        assertEquals(DshMode.UBUNTU, DshMode.fromId("ubuntu"))
    }

    @Test fun defaultsAreSafe() {
        val s = DshSettings()
        assertFalse(s.onboarded)
        assertFalse(s.userStopped)
        assertTrue(s.keepAlive)
        assertFalse(s.desktopView)
    }

    @Test fun desktopUserAgentIsDesktopChrome() {
        val mobile = "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.6367.82 Mobile Safari/537.36"
        val ua = DesktopMode.userAgent(mobile)
        assertTrue(ua.contains("X11; Linux x86_64"))
        assertTrue(ua.contains("Chrome/124.0.6367.82"))
        assertFalse(ua.contains("Android"))
        assertFalse(ua.contains("Mobile"))
        assertTrue(DesktopMode.userAgent("").contains("Chrome/"))
    }

    @Test fun serverIsLoopbackOnly() {
        assertEquals("127.0.0.1", DshConfig.HOST)
        assertEquals(3080, DshConfig.PORT)
        assertEquals("http://127.0.0.1:3080/", DshConfig.URL)
        assertEquals(90_000L, DshConfig.LOAD_TIMEOUT_MS)
        assertEquals(15_000L, DshConfig.SERVICE_CHECK_INTERVAL_MS)
    }

    @Test fun externalAppsCommandIsExact() {
        assertEquals(
            "mkdir -p ~/.termux && touch ~/.termux/termux.properties && " +
                "{ grep -qxF 'allow-external-apps=true' ~/.termux/termux.properties || " +
                "echo 'allow-external-apps=true' >> ~/.termux/termux.properties; }",
            DshConfig.EXTERNAL_APPS_COMMAND,
        )
    }
}
