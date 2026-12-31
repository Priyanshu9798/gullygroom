package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class RazorpayModeTest {
    @Test
    void providerModeRequiresMatchingKeyFamilyAndSecret() {
        var gateway = new RazorpayGateway();
        gateway.key = "rzp_test_fixture";
        gateway.secret = "synthetic";
        assertTrue(gateway.configuredMode());
        assertNotNull(gateway.client());

        gateway.key = "rzp_live_fixture";
        assertFalse(gateway.configuredMode());
        assertThrows(ResponseStatusException.class, gateway::client);

        gateway.mode = "live";
        assertTrue(gateway.configuredMode());
        assertNotNull(gateway.client());
        assertNotNull(gateway.clientV2());

        gateway.key = "rzp_test_fixture";
        assertFalse(gateway.configuredMode());
        assertThrows(ResponseStatusException.class, gateway::clientV2);

        gateway.mode = "unexpected";
        assertFalse(gateway.configuredMode());
        gateway.secret = "";
        assertThrows(ResponseStatusException.class, gateway::client);
    }

    @Test
    void webhookRejectsMismatchedModeBeforeReadingPayload() {
        var gateway = new RazorpayGateway();
        gateway.mode = "test";
        gateway.key = "rzp_live_fixture";
        gateway.hook = "synthetic";
        var controller = new VisitPayments(null, gateway, null, null);
        var error = assertThrows(ResponseStatusException.class,
            () -> controller.webhook("{}".getBytes(), "0".repeat(64)));
        assertEquals(401, error.getStatusCode().value());
    }
}
