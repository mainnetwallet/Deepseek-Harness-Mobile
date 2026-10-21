package com.dshmobile.app

import com.dshmobile.app.RecoveryPolicy.Decision
import org.junit.Assert.assertEquals
import org.junit.Test

class RecoveryPolicyTest {
    @Test fun firstFailureRecoversImmediately() {
        assertEquals(Decision.RECOVER, RecoveryPolicy().onServerDown())
    }

    @Test fun attemptsAreSpacedAndBounded() {
        val p = RecoveryPolicy(maxAttempts = 2, cooldownChecks = 2)
        val seen = List(8) { p.onServerDown() }
        assertEquals(
            listOf(
                Decision.RECOVER, Decision.WAIT, Decision.WAIT,
                Decision.RECOVER, Decision.WAIT, Decision.WAIT,
                Decision.GIVE_UP, Decision.GIVE_UP,
            ),
            seen,
        )
        assertEquals(2, p.attempts)
    }

    @Test fun neverMoreThanMaxAttempts() {
        val p = RecoveryPolicy(maxAttempts = 3, cooldownChecks = 1)
        val recoveries = List(50) { p.onServerDown() }.count { it == Decision.RECOVER }
        assertEquals(3, recoveries)
    }

    @Test fun serverUpResetsBudget() {
        val p = RecoveryPolicy(maxAttempts = 1, cooldownChecks = 1)
        p.onServerDown(); p.onServerDown(); p.onServerDown()
        p.onServerUp()
        assertEquals(0, p.attempts)
        assertEquals(Decision.RECOVER, p.onServerDown())
    }
}
