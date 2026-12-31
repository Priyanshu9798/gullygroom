package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class RefundQueueModeTest {
    @Test
    void testRefundFlagCannotEnableLiveRefundDispatch() {
        var gateway = mock(RazorpayGateway.class);
        var queue = new RefundQueue(mock(SalonAccess.class), gateway,
            mock(FinancialLedger.class), mock(PlatformTransactionManager.class));
        gateway.mode = "test";
        queue.enabled = true;
        assertTrue(queue.dispatchEnabled());

        gateway.mode = "live";
        assertFalse(queue.dispatchEnabled());
        queue.liveRefundsEnabled = true;
        assertTrue(queue.dispatchEnabled());
        queue.enabled = false;
        assertTrue(queue.dispatchEnabled());

        gateway.mode = "unexpected";
        assertFalse(queue.dispatchEnabled());
    }
}
