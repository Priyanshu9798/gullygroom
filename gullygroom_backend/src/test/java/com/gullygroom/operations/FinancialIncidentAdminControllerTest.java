package com.gullygroom.operations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.gullygroom.auth.mfa.AdminMfaService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

class FinancialIncidentAdminControllerTest {
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final AdminMfaService mfa = mock(AdminMfaService.class);
    private final SettlementAdminController controller = new SettlementAdminController(db,mfa);

    private static Jwt admin(long id) {
        return Jwt.withTokenValue("synthetic").header("alg","RS256")
            .subject(Long.toString(id)).build();
    }

    @Test void incidentPageIsBoundedAndUsesIdCursor() {
        assertThrows(IllegalArgumentException.class, () -> controller.incidents(0,0));
        assertThrows(IllegalArgumentException.class, () -> controller.incidents(101,0));
        assertThrows(IllegalArgumentException.class, () -> controller.incidents(50,-1));
        List<Map<String,Object>> rows=List.of(Map.of("id",49L,"status","OPEN"));
        when(db.queryForList(contains("financial_reconciliation_incidents"),eq(50L),eq(50L),eq(25)))
            .thenReturn(rows);
        assertEquals(49L,controller.incidents(25,50).getFirst().get("id"));
    }

    @Test void incidentResolutionRequiresFreshMfaAndAuthoritativeRow() {
        Jwt jwt=admin(17);
        when(db.update(contains("financial_reconciliation_incidents"),eq(17L),eq(12L)))
            .thenReturn(0,1);
        var conflict=assertThrows(ResponseStatusException.class,
            () -> controller.resolveIncident(jwt,12));
        assertEquals(HttpStatus.CONFLICT,conflict.getStatusCode());
        assertEquals(Map.of("id",12L,"status","RESOLVED"),controller.resolveIncident(jwt,12));
        verify(mfa,times(2)).requireFreshMfa(jwt);
        verify(db,times(2)).update(argThat(sql -> sql.contains("s.payment=i.payment")
            && sql.contains("resolved_by=?")),eq(17L),eq(12L));
    }

    @Test void incidentResolutionRejectsMissingMfaService() {
        var withoutMfa=new SettlementAdminController(db);
        assertThrows(IllegalStateException.class,() -> withoutMfa.resolveIncident(admin(17),12));
        verifyNoInteractions(db);
    }
}
