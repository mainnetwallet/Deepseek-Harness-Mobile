package com.dshmobile.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlPolicyTest {
    @Test fun allowsLocalDsh() {
        assertTrue(UrlPolicy.isAllowedNavigation("http://127.0.0.1:3080/"))
        assertTrue(UrlPolicy.isAllowedNavigation("http://127.0.0.1:3080/chat?id=1#x"))
        assertTrue(UrlPolicy.isAllowedNavigation("about:blank"))
        assertTrue(UrlPolicy.isAllowedNavigation("blob:http://127.0.0.1:3080/abc-123"))
    }

    @Test fun blocksExternalHostsAndOtherPorts() {
        assertFalse(UrlPolicy.isAllowedNavigation("https://example.com/"))
        assertFalse(UrlPolicy.isAllowedNavigation("http://127.0.0.1:8080/"))
        assertFalse(UrlPolicy.isAllowedNavigation("http://localhost:3080/"))
        assertFalse(UrlPolicy.isAllowedNavigation("http://0.0.0.0:3080/"))
        assertFalse(UrlPolicy.isAllowedNavigation("https://127.0.0.1:3080/"))
    }

    @Test fun blocksUserInfoAndLookalikeTricks() {
        assertFalse(UrlPolicy.isAllowedNavigation("http://127.0.0.1:3080@evil.com/"))
        assertFalse(UrlPolicy.isAllowedNavigation("http://127.0.0.1.evil.com:3080/"))
        assertFalse(UrlPolicy.isAllowedNavigation("http://evil.com/?u=http://127.0.0.1:3080/"))
    }

    @Test fun blocksOtherSchemesAndGarbage() {
        assertFalse(UrlPolicy.isAllowedNavigation("file:///sdcard/x.html"))
        assertFalse(UrlPolicy.isAllowedNavigation("javascript:alert(1)"))
        assertFalse(UrlPolicy.isAllowedNavigation("intent://x#Intent;end"))
        assertFalse(UrlPolicy.isAllowedNavigation("data:text/html,hi"))
        assertFalse(UrlPolicy.isAllowedNavigation("blob:https://evil.com/x"))
        assertFalse(UrlPolicy.isAllowedNavigation(null))
        assertFalse(UrlPolicy.isAllowedNavigation(""))
        assertFalse(UrlPolicy.isAllowedNavigation("http://exa mple.com"))
    }

    @Test fun resourcesMayBeInlineData() {
        assertTrue(UrlPolicy.isAllowedResource("data:image/png;base64,AAAA"))
        assertFalse(UrlPolicy.isAllowedResource("https://cdn.example.com/a.js"))
    }

    @Test
    fun parseAuthUrl_acceptsOnlyLocalTokenUrl() {
        val ok = "http://127.0.0.1:3080/?token=NE5XF-6KblN0RsUHs1DOvb3uSu5FRdtrZsBA8zjg02E"
        assertEquals(ok, UrlPolicy.parseAuthUrl("\n$ok\n"))
        assertNull(UrlPolicy.parseAuthUrl(""))
        assertNull(UrlPolicy.parseAuthUrl("http://evil.example:3080/?token=abc"))
        assertNull(UrlPolicy.parseAuthUrl("http://127.0.0.1:3080/?token=abc&x=1"))
    }
}
