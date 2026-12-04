package com.crimsonlibrary.app.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageBudgetPolicyTest {
    @Test
    fun allowsPayloadWithinDefaultBudget() {
        assertEquals(
            StorageBudgetPolicy.Decision.ALLOW_WITHIN_BUDGET,
            StorageBudgetPolicy.evaluate(100L * 1024L * 1024L, 50L * 1024L * 1024L)
        )
    }

    @Test
    fun asksBeforeCrossingDefaultBudget() {
        assertEquals(
            StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION,
            StorageBudgetPolicy.evaluate(190L * 1024L * 1024L, 20L * 1024L * 1024L)
        )
    }

    @Test
    fun blocksAutomaticDownloadAtProtectionThreshold() {
        assertEquals(
            StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD,
            StorageBudgetPolicy.evaluate(900L * 1024L * 1024L, 124L * 1024L * 1024L)
        )
    }

    @Test
    fun handlesOverflowAsProtectionThreshold() {
        assertEquals(
            StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD,
            StorageBudgetPolicy.evaluate(Long.MAX_VALUE - 4L, 10L)
        )
    }

    @Test
    fun clampsNegativeInputs() {
        assertEquals(
            StorageBudgetPolicy.Decision.ALLOW_WITHIN_BUDGET,
            StorageBudgetPolicy.evaluate(-1L, -1L)
        )
    }
}
