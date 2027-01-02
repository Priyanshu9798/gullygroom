package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SupportTicketStatusTest {
    @Test void permitsOnlyExplicitSupportTransitions() {
        assertThat(SupportTickets.Status.OPEN.canTransitionTo(SupportTickets.Status.IN_PROGRESS)).isTrue();
        assertThat(SupportTickets.Status.IN_PROGRESS.canTransitionTo(SupportTickets.Status.WAITING_CUSTOMER)).isTrue();
        assertThat(SupportTickets.Status.WAITING_CUSTOMER.canTransitionTo(SupportTickets.Status.IN_PROGRESS)).isTrue();
        assertThat(SupportTickets.Status.RESOLVED.canTransitionTo(SupportTickets.Status.CLOSED)).isTrue();
        assertThat(SupportTickets.Status.CLOSED.canTransitionTo(SupportTickets.Status.OPEN)).isFalse();
        assertThat(SupportTickets.Status.OPEN.canTransitionTo(SupportTickets.Status.CLOSED)).isFalse();
    }
}
