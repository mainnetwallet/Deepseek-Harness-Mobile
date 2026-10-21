package com.dshmobile.app

/**
 * Bounded recovery: at most [maxAttempts] restart attempts, spaced by [cooldownChecks]
 * health checks, then give up until the server answers again or the user retries.
 */
class RecoveryPolicy(
    private val maxAttempts: Int = 3,
    private val cooldownChecks: Int = 2,
) {
    enum class Decision { WAIT, RECOVER, GIVE_UP }

    var attempts: Int = 0
        private set
    private var checksSinceAttempt = cooldownChecks

    fun onServerUp() = reset()

    fun reset() {
        attempts = 0
        checksSinceAttempt = cooldownChecks
    }

    fun onServerDown(): Decision {
        if (checksSinceAttempt < cooldownChecks) {
            checksSinceAttempt++
            return Decision.WAIT
        }
        if (attempts >= maxAttempts) return Decision.GIVE_UP
        attempts++
        checksSinceAttempt = 0
        return Decision.RECOVER
    }
}
