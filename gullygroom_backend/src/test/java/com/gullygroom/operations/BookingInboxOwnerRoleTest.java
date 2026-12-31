package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

class BookingInboxOwnerRoleTest {
    private static SalonAccess access(boolean activeOwner) {
        return new SalonAccess(null) {
            @Override long actor() { return 42L; }
            @Override boolean exists(String sql, Object... args) {
                assertThat(sql).contains("role='OWNER'", "account_status='ACTIVE'");
                assertThat(args).containsExactly(42L);
                return activeOwner;
            }
        };
    }

    @Test
    void settlementDigestReadDeniesCustomerOrStaffBeforeQuery() {
        var controller = new BookingInbox(access(false), null);
        assertThatThrownBy(() -> controller.settlementDigests(0))
            .isInstanceOf(AccessDeniedException.class)
            .hasMessageContaining("owner");
    }

    @Test
    void activeOwnerIdentityIsAcceptedForFurtherRowScopedRead() {
        assertThat(access(true).ownerActor()).isEqualTo(42L);
    }
}
