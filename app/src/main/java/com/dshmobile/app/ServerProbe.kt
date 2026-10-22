package com.dshmobile.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Checks whether something answers HTTP on 127.0.0.1:3080. Response bodies are never read or logged. */
object ServerProbe {
    fun isUp(): Boolean = try {
        val c = URL(DshConfig.URL).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 1_500
            c.readTimeout = 2_500
            c.instanceFollowRedirects = false
            c.requestMethod = "GET"
            c.responseCode in 100..599
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        false
    }

    suspend fun isUpAsync(): Boolean = withContext(Dispatchers.IO) { isUp() }

    /**
     * A busy or just-woken phone can miss a single probe. Only report "down" after every attempt failed, so a
     * healthy server is never restarted (and its session lost) because of one slow answer.
     */
    suspend fun isUpConfirmedAsync(attempts: Int = 3, gapMs: Long = 1_500L): Boolean {
        repeat(attempts) { i ->
            if (isUpAsync()) return true
            if (i < attempts - 1) delay(gapMs)
        }
        return false
    }
}
