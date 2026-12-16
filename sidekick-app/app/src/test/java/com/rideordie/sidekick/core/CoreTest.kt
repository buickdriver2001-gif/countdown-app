package com.rideordie.sidekick.core

import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs every core check (the same ones run on the development machine). */
class CoreTest {
    @Test
    fun coreChecks() {
        val failures = CoreChecks.runAll()
        assertTrue("Failed: " + failures.joinToString("; "), failures.isEmpty())
    }
}
