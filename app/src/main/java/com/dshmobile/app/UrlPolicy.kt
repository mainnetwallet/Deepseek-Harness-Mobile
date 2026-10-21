package com.dshmobile.app

import java.net.URI
import java.net.URISyntaxException

/** Keeps the WebView on the local DSH origin (http://127.0.0.1:3080) and nowhere else. */
object UrlPolicy {
    private fun isLocalOrigin(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (e: URISyntaxException) {
            return false
        }
        val port = if (uri.port == -1) 80 else uri.port
        return uri.scheme.equals("http", ignoreCase = true) &&
            uri.host == DshConfig.HOST &&
            port == DshConfig.PORT
    }

    fun isAllowedNavigation(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (url == "about:blank") return true
        if (url.startsWith("blob:", ignoreCase = true)) return isLocalOrigin(url.substring(5))
        return isLocalOrigin(url)
    }

    /** Sub-resources may additionally be inline data: URIs (they contact no host). */
    fun isAllowedResource(url: String?): Boolean =
        isAllowedNavigation(url) || (url != null && url.startsWith("data:", ignoreCase = true))

    private val AUTH_URL = Regex("^http://127\\.0\\.0\\.1:3080/\\?token=[A-Za-z0-9._~%-]+$")

    /** Accepts only the exact local tokenised URL printed by `dsh web`; anything else yields null. */
    fun parseAuthUrl(stdout: String): String? =
        stdout.lineSequence().map { it.trim() }.lastOrNull { AUTH_URL.matches(it) }
}
