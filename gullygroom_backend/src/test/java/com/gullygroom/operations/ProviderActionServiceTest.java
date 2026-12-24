package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class ProviderActionServiceTest {
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final RazorpayGateway gateway=mock(RazorpayGateway.class);
    private final ProviderActionService service=new ProviderActionService(db,gateway);

    @Test void providerMutationsAreDisabledByDefault() {
        assertThrows(ResponseStatusException.class,()->service.executeTransfer(UUID.randomUUID()));
        assertThrows(ResponseStatusException.class,()->service.contest("disp_1234567890","Evidence",List.of("doc_1234567890"),1));
        verifyNoInteractions(gateway);
    }

    @Test void linkedAccountVerificationRequiresActivatedRouteAccount() {
        when(db.queryForObject(contains("from salon_route_accounts"),eq(String.class),eq(7L))).thenReturn("acc_1234567890");
        doReturn(Map.of("id","acc_1234567890","type","route","status","verification_pending"))
            .when(gateway).linkedAccount("acc_1234567890");
        assertEquals(false,service.verifyLinkedAccount(7).get("verified"));
        doReturn(Map.of("id","acc_1234567890","type","route","status","activated"))
            .when(gateway).linkedAccount("acc_1234567890");
        assertEquals(true,service.verifyLinkedAccount(7).get("verified"));
    }

    @Test void existingTransferIsReusedWithoutSecondProviderCreate() {
        UUID visit=UUID.randomUUID();
        service.routeExecutionEnabled=true;
        when(db.queryForObject(contains("route_eligible and payouts_enabled"),eq(Boolean.class))).thenReturn(true);
        when(db.queryForList(contains("from settlement_items s join gg_visits"),eq(visit)))
            .thenReturn(List.of(Map.of("visit",visit,"payment","pay_1234567890","amount_paise",1200L,
                "status","ELIGIBLE","provider_account_id","acc_1234567890")));
        when(db.update(startsWith("update settlement_items set status='PROCESSING'"),eq(visit))).thenReturn(1);
        doReturn(List.of(Map.of("id","trf_1234567890",
            "recipient","acc_1234567890","amount",1200,"status","processed","settlement_status","settled")))
            .when(gateway).transfers("pay_1234567890");
        var result=service.executeTransfer(visit);
        assertEquals("SETTLED",result.get("status"));
        verify(gateway,never()).transferFromPayment(anyString(),anyString(),anyInt());
    }

    @Test void ambiguousProviderFailureLeavesClaimInProcessingForReconciliation() {
        UUID visit=UUID.randomUUID();
        service.routeExecutionEnabled=true;
        when(db.queryForObject(contains("route_eligible and payouts_enabled"),eq(Boolean.class))).thenReturn(true);
        when(db.queryForList(contains("from settlement_items s join gg_visits"),eq(visit)))
            .thenReturn(List.of(Map.of("visit",visit,"payment","pay_1234567890","amount_paise",1200L,
                "status","ELIGIBLE","provider_account_id","acc_1234567890")));
        when(db.update(startsWith("update settlement_items set status='PROCESSING'"),eq(visit))).thenReturn(1);
        doReturn(List.of()).when(gateway).transfers("pay_1234567890");
        doThrow(new RuntimeException("timeout")).when(gateway).transferFromPayment("pay_1234567890","acc_1234567890",1200);
        assertThrows(RuntimeException.class,()->service.executeTransfer(visit));
        verify(db).update(startsWith("update settlement_items set status='PROCESSING'"),eq(visit));
        verify(db,never()).update(startsWith("update settlement_items set status=?"),any(),any(),any(),any());
    }

    @Test void disputeSubmissionRequiresMatchingProviderStateAndEvidence() {
        service.disputeActionsEnabled=true;
        when(db.queryForMap(contains("from payment_disputes"),eq("disp_1234567890"))).thenReturn(Map.of(
            "payment","pay_1234567890","status","OPEN","respond_by",Timestamp.from(Instant.now().plusSeconds(3600))));
        doReturn(Map.of("id","disp_1234567890","payment_id","pay_1234567890","status","open"))
            .when(gateway).dispute("disp_1234567890");
        doReturn(Map.of("id","disp_1234567890","status","under_review"))
            .when(gateway).contestDispute(eq("disp_1234567890"),anyMap());
        when(db.update(startsWith("insert into provider_dispute_action_claims"),eq("disp_1234567890"),eq("CONTEST"),eq(3L))).thenReturn(1);
        var result=service.contest("disp_1234567890","Completed service",List.of("doc_1234567890"),3);
        assertEquals("UNDER_REVIEW",result.get("status"));
        verify(gateway).contestDispute(eq("disp_1234567890"),argThat(body->
            "submit".equals(body.get("action")) && List.of("doc_1234567890").equals(body.get("billing_proof"))));
    }

    @Test void acceptingDisputeRequiresExplicitConfirmationAndProviderLostState() {
        service.disputeActionsEnabled=true;
        assertThrows(IllegalArgumentException.class,()->service.accept("disp_1234567890",false,3));
        verifyNoInteractions(gateway);
        when(db.queryForMap(contains("from payment_disputes"),eq("disp_1234567890"))).thenReturn(Map.of(
            "payment","pay_1234567890","status","OPEN","respond_by",Timestamp.from(Instant.now().plusSeconds(3600))));
        doReturn(Map.of("id","disp_1234567890","payment_id","pay_1234567890","status","open"))
            .when(gateway).dispute("disp_1234567890");
        doReturn(Map.of("id","disp_1234567890","status","lost"))
            .when(gateway).acceptDispute("disp_1234567890");
        when(db.update(startsWith("insert into provider_dispute_action_claims"),eq("disp_1234567890"),eq("ACCEPT"),eq(3L))).thenReturn(1);
        assertEquals("LOST",service.accept("disp_1234567890",true,3).get("status"));
    }

    @Test void duplicateDisputeActionDoesNotCallProvider() {
        service.disputeActionsEnabled=true;
        when(db.queryForMap(contains("from payment_disputes"),eq("disp_1234567890"))).thenReturn(Map.of(
            "payment","pay_1234567890","status","OPEN","respond_by",Timestamp.from(Instant.now().plusSeconds(3600))));
        doReturn(Map.of("id","disp_1234567890","payment_id","pay_1234567890","status","open"))
            .when(gateway).dispute("disp_1234567890");
        assertThrows(ResponseStatusException.class,()->service.accept("disp_1234567890",true,3));
        verify(gateway,never()).acceptDispute(anyString());
    }
}
