package com.gullygroom.operations;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class VisitPageLimitTest {
    @Test void rejectsHugeOffsetBeforeAnyDatabaseWork() {
        SalonAccess access = mock(SalonAccess.class);
        Visits visits = new Visits(access, mock(Allocation.class), mock(VisitActions.class),
                mock(PricingService.class), mock(OfferCampaigns.class), mock(SalonOffers.class));
        assertThrows(ResponseStatusException.class,
                () -> visits.list(false, false, null, 1001, "", "", null));
        verifyNoInteractions(access);
    }
}
