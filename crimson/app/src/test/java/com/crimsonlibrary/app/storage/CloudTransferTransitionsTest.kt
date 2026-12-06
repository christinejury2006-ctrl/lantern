package com.crimsonlibrary.app.storage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudTransferTransitionsTest {
    @Test fun queuedAndRetryableTransfersCanStart() {
        assertTrue(CloudTransferTransitions.canMove(CloudTransferStatus.QUEUED, CloudTransferStatus.RUNNING))
        assertTrue(CloudTransferTransitions.canMove(CloudTransferStatus.RETRYABLE_FAILURE, CloudTransferStatus.RUNNING))
        assertTrue(CloudTransferTransitions.canMove(CloudTransferStatus.WAITING_FOR_NETWORK, CloudTransferStatus.RUNNING))
        assertTrue(CloudTransferTransitions.canMove(CloudTransferStatus.WAITING_FOR_AUTH, CloudTransferStatus.RUNNING))
    }

    @Test fun completedAndCancelledTransfersCannotBeRevived() {
        assertFalse(CloudTransferTransitions.canMove(CloudTransferStatus.SUCCEEDED, CloudTransferStatus.RUNNING))
        assertFalse(CloudTransferTransitions.canMove(CloudTransferStatus.CANCELLED, CloudTransferStatus.QUEUED))
        assertFalse(CloudTransferTransitions.canMove(CloudTransferStatus.WAITING_FOR_AUTH, CloudTransferStatus.SUCCEEDED))
        assertFalse(CloudTransferTransitions.canMove(CloudTransferStatus.QUEUED, CloudTransferStatus.SUCCEEDED))
    }

    @Test fun permanentFailureRequiresExplicitRequeue() {
        assertFalse(CloudTransferTransitions.canMove(CloudTransferStatus.PERMANENT_FAILURE, CloudTransferStatus.RUNNING))
        assertTrue(CloudTransferTransitions.canMove(CloudTransferStatus.PERMANENT_FAILURE, CloudTransferStatus.QUEUED))
    }

    @Test fun retryClassificationMatchesTransientHttpFailures() {
        assertTrue(CloudTransferTransitions.isRetryableHttpStatus(408))
        assertTrue(CloudTransferTransitions.isRetryableHttpStatus(429))
        assertTrue(CloudTransferTransitions.isRetryableHttpStatus(503))
        assertFalse(CloudTransferTransitions.isRetryableHttpStatus(401))
        assertFalse(CloudTransferTransitions.isRetryableHttpStatus(404))
    }
}
