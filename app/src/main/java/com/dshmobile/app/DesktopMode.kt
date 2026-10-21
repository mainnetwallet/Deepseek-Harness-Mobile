package com.dshmobile.app

/** Pure helpers for the "Desktop view" option (desktop user agent + fixed-width viewport). */
object DesktopMode {
    const val VIEWPORT_WIDTH = 1024

    private val CHROME_VERSION = Regex("Chrome/([0-9.]+)")

    /** Desktop Chrome user agent that reuses the WebView's own Chrome version. */
    fun userAgent(defaultUserAgent: String): String {
        val version = CHROME_VERSION.find(defaultUserAgent)?.groupValues?.get(1) ?: "120.0.0.0"
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/$version Safari/537.36"
    }

    /** Forces a wide layout viewport so responsive pages pick their desktop layout. */
    val FORCE_VIEWPORT_JS: String =
        "(function(){var m=document.querySelector('meta[name=viewport]');" +
            "if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}" +
            "m.setAttribute('content','width=$VIEWPORT_WIDTH, user-scalable=yes');})();"
}
