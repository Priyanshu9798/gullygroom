package com.gullygroom.shop;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gullygroom.common.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;

class ShopLifecyclePolicyTest {

    @Test
    void allowsOwnerSubmissionAndPauseResumeFlow() {
        assertDoesNotThrow(
                () -> ShopLifecyclePolicy.assertOwnerTransition(ShopStatus.DRAFT, ShopStatus.PENDING));
        assertDoesNotThrow(
                () -> ShopLifecyclePolicy.assertOwnerTransition(ShopStatus.ACTIVE, ShopStatus.PAUSED));
        assertDoesNotThrow(
                () -> ShopLifecyclePolicy.assertOwnerTransition(ShopStatus.PAUSED, ShopStatus.ACTIVE));
    }

    @Test
    void preventsOwnerFromAdminOnlyTransitions() {
        assertThrows(BusinessRuleException.class,
                () -> ShopLifecyclePolicy.assertOwnerTransition(ShopStatus.PENDING, ShopStatus.ACTIVE));
        assertThrows(BusinessRuleException.class,
                () -> ShopLifecyclePolicy.assertOwnerTransition(ShopStatus.SUSPENDED, ShopStatus.ACTIVE));
    }

    @Test
    void allowsAdminApprovalRejectionAndSuspensionRestoration() {
        assertDoesNotThrow(
                () -> ShopLifecyclePolicy.assertAdminTransition(ShopStatus.PENDING, ShopStatus.ACTIVE));
        assertDoesNotThrow(
                () -> ShopLifecyclePolicy.assertAdminTransition(ShopStatus.PENDING, ShopStatus.REJECTED));
        assertDoesNotThrow(
                () -> ShopLifecyclePolicy.assertAdminTransition(ShopStatus.ACTIVE, ShopStatus.SUSPENDED));
        assertDoesNotThrow(
                () -> ShopLifecyclePolicy.assertAdminTransition(ShopStatus.SUSPENDED, ShopStatus.ACTIVE));
    }

    @Test
    void rejectsContradictoryLifecycleTransitions() {
        assertThrows(BusinessRuleException.class,
                () -> ShopLifecyclePolicy.assertAdminTransition(ShopStatus.DRAFT, ShopStatus.ACTIVE));
        assertThrows(BusinessRuleException.class,
                () -> ShopLifecyclePolicy.assertAdminTransition(ShopStatus.REJECTED, ShopStatus.ACTIVE));
        assertThrows(BusinessRuleException.class,
                () -> ShopLifecyclePolicy.assertOwnerTransition(ShopStatus.ARCHIVED, ShopStatus.ACTIVE));
    }
}
