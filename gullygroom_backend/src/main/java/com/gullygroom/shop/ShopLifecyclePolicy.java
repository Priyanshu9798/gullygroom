package com.gullygroom.shop;

import com.gullygroom.common.exception.BusinessRuleException;
import java.util.Map;
import java.util.Set;

/**
 * Enforces the explicit salon lifecycle transition matrix for owners and administrators.
 */
public final class ShopLifecyclePolicy {

    private static final Map<ShopStatus, Set<ShopStatus>> OWNER_TRANSITIONS = Map.of(
            ShopStatus.DRAFT, Set.of(ShopStatus.PENDING, ShopStatus.ARCHIVED),
            ShopStatus.REJECTED, Set.of(ShopStatus.DRAFT, ShopStatus.PENDING, ShopStatus.ARCHIVED),
            ShopStatus.ACTIVE, Set.of(ShopStatus.PAUSED),
            ShopStatus.PAUSED, Set.of(ShopStatus.ACTIVE, ShopStatus.ARCHIVED)
    );

    private static final Map<ShopStatus, Set<ShopStatus>> ADMIN_TRANSITIONS = Map.of(
            ShopStatus.PENDING, Set.of(ShopStatus.ACTIVE, ShopStatus.REJECTED),
            ShopStatus.ACTIVE, Set.of(ShopStatus.SUSPENDED),
            ShopStatus.PAUSED, Set.of(ShopStatus.SUSPENDED),
            ShopStatus.SUSPENDED, Set.of(ShopStatus.ACTIVE, ShopStatus.PAUSED)
    );

    private ShopLifecyclePolicy() {
    }

    public static void assertOwnerTransition(ShopStatus current, ShopStatus target) {
        Set<ShopStatus> allowed = OWNER_TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new BusinessRuleException(
                    "Owner cannot transition salon from " + current + " to " + target + ".");
        }
    }

    public static void assertAdminTransition(ShopStatus current, ShopStatus target) {
        Set<ShopStatus> allowed = ADMIN_TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new BusinessRuleException(
                    "Administrator cannot transition salon from " + current + " to " + target + ".");
        }
    }
}
