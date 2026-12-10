package com.crimsonlibrary.app.storage

/**
 * Device-resident library payload limits. These are product policy values,
 * not Android app-install-size limits.
 */
object StorageBudgetPolicy {
    const val DEFAULT_LOCAL_PAYLOAD_BUDGET_BYTES: Long = 200L * 1024L * 1024L
    const val PROTECTION_THRESHOLD_BYTES: Long = 1024L * 1024L * 1024L

    enum class Decision {
        ALLOW_WITHIN_BUDGET,
        REQUIRE_USER_CONFIRMATION,
        BLOCK_AUTOMATIC_DOWNLOAD
    }

    fun evaluate(currentPayloadBytes: Long, requestedAdditionalBytes: Long): Decision {
        val current = currentPayloadBytes.coerceAtLeast(0L)
        val requested = requestedAdditionalBytes.coerceAtLeast(0L)
        val projected = if (Long.MAX_VALUE - current < requested) {
            Long.MAX_VALUE
        } else {
            current + requested
        }

        return when {
            projected <= DEFAULT_LOCAL_PAYLOAD_BUDGET_BYTES -> Decision.ALLOW_WITHIN_BUDGET
            projected >= PROTECTION_THRESHOLD_BYTES -> Decision.BLOCK_AUTOMATIC_DOWNLOAD
            else -> Decision.REQUIRE_USER_CONFIRMATION
        }
    }

    fun remainingDefaultBudget(currentPayloadBytes: Long): Long =
        (DEFAULT_LOCAL_PAYLOAD_BUDGET_BYTES - currentPayloadBytes.coerceAtLeast(0L))
            .coerceAtLeast(0L)
}
