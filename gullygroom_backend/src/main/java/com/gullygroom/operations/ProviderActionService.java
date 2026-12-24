package com.gullygroom.operations;

import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Provider mutations are off by default. In-flight transfers are reconciled, never blindly retried. */
@Service
class ProviderActionService {
    private final JdbcTemplate db;
    private final RazorpayGateway gateway;
    private final FinancialLedger ledger;
    @Value("${RAZORPAY_ROUTE_EXECUTION_ENABLED:false}") boolean routeExecutionEnabled;
    @Value("${RAZORPAY_DISPUTE_ACTIONS_ENABLED:false}") boolean disputeActionsEnabled;

    ProviderActionService(JdbcTemplate db,RazorpayGateway gateway) { this.db=db; this.gateway=gateway; this.ledger=new FinancialLedger(db); }

    Map<String,Boolean> flags() { return Map.of("routeExecutionEnabled",routeExecutionEnabled,"disputeActionsEnabled",disputeActionsEnabled); }

    List<Map<String,Object>> linkedAccounts() {
        return db.queryForList("select shop,provider_account_id,verified,updated_at from salon_route_accounts order by shop");
    }

    Map<String,Object> setLinkedAccount(long shop,String account,long actor) {
        if(account==null || !account.matches("acc_[A-Za-z0-9]{10,30}")) throw new IllegalArgumentException("Invalid Route linked account ID.");
        db.update("""
            insert into salon_route_accounts(shop,provider_account_id,verified,updated_by) values(?,?,false,?)
            on conflict(shop) do update set provider_account_id=excluded.provider_account_id,verified=false,updated_by=excluded.updated_by,updated_at=now()
            """,shop,account,actor);
        return Map.of("shop",shop,"providerAccountId",account,"verified",false);
    }

    Map<String,Object> verifyLinkedAccount(long shop) {
        String account=db.queryForObject("select provider_account_id from salon_route_accounts where shop=?",String.class,shop);
        if(account==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Linked account not configured.");
        var remote=gateway.linkedAccount(account);
        boolean verified=account.equals(remote.get("id")) && "route".equals(remote.get("type")) && "activated".equals(remote.get("status"));
        db.update("update salon_route_accounts set verified=?,updated_at=now() where shop=? and provider_account_id=?",verified,shop,account);
        return Map.of("shop",shop,"providerAccountId",account,"verified",verified);
    }

    Map<String,Object> transferPreview(UUID visit) {
        var rows=db.queryForList("""
            select s.visit,s.payment,s.amount_paise,s.status,v.shop,a.provider_account_id,a.verified
            from settlement_items s join gg_visits v on v.id=s.visit
            left join salon_route_accounts a on a.shop=v.shop where s.visit=?
            """,visit);
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Settlement not found.");
        var row=rows.getFirst();
        return Map.of("visit",visit,"payment",row.get("payment"),"amountPaise",row.get("amount_paise"),
            "status",row.get("status"),"linkedAccountConfigured",row.get("provider_account_id")!=null,
            "linkedAccountVerified",Boolean.TRUE.equals(row.get("verified")),"providerExecutionEnabled",routeExecutionEnabled);
    }

    Map<String,Object> executeTransfer(UUID visit) {
        if(!routeExecutionEnabled || !Boolean.TRUE.equals(db.queryForObject(
            "select route_eligible and payouts_enabled from settlement_policy where singleton=true",Boolean.class)))
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Route execution is disabled.");
        var rows=db.queryForList("""
            select s.visit,s.payment,s.amount_paise,s.status,a.provider_account_id
            from settlement_items s join gg_visits v on v.id=s.visit
            join salon_route_accounts a on a.shop=v.shop and a.verified
            where s.visit=? and v.state='DONE' and v.payment_mode='FULL_ONLINE'
              and exists(select 1 from visit_attempts a where a.visit=v.id and a.payment=s.payment and a.status='CAPTURED')
              and not exists(select 1 from visit_refunds r where r.visit=v.id and r.status in ('QUEUED','PENDING','REVIEW'))
              and not exists(select 1 from payment_disputes d where d.visit=v.id and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED'))
            """,visit);
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Settlement is not eligible or linked account is unverified.");
        var row=rows.getFirst();
        long amount=((Number)row.get("amount_paise")).longValue();
        if(amount<100 || amount>Integer.MAX_VALUE) throw new ResponseStatusException(HttpStatus.CONFLICT,"Transfer amount is outside provider limits.");
        if(!"ELIGIBLE".equals(row.get("status"))) throw new ResponseStatusException(HttpStatus.CONFLICT,"Settlement is already claimed; reconcile it before any further action.");
        if(db.update("update settlement_items set status='PROCESSING',updated=now() where visit=? and status='ELIGIBLE'",visit)!=1)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Settlement was claimed concurrently.");
        String payment=(String)row.get("payment"),account=(String)row.get("provider_account_id");
        // Fetch first. The create-from-payment endpoint has no documented idempotency header.
        var existing=gateway.transfers(payment);
        Map<?,?> transfer=findTransfer(existing,account,amount);
        if(transfer==null) {
            if(!existing.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Unmatched provider transfer needs operator review.");
            Object result=gateway.transferFromPayment(payment,account,(int)amount);
            transfer=findTransfer(items(result),account,amount);
            if(transfer==null) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Provider transfer response needs reconciliation.");
        }
        return recordTransfer(visit,transfer);
    }

    Map<String,Object> reconcileTransfer(UUID visit) {
        var row=db.queryForMap("""
            select s.payment,s.amount_paise,a.provider_account_id from settlement_items s
            join gg_visits v on v.id=s.visit join salon_route_accounts a on a.shop=v.shop
            where s.visit=? and s.status='PROCESSING'
            """,visit);
        var transfer=findTransfer(gateway.transfers((String)row.get("payment")),(String)row.get("provider_account_id"),
            ((Number)row.get("amount_paise")).longValue());
        return transfer==null?Map.of("status","PROCESSING","requiresOperatorReview",true):recordTransfer(visit,transfer);
    }

    private Map<String,Object> recordTransfer(UUID visit,Map<?,?> transfer) {
        String id=String.valueOf(transfer.get("id"));
        if(!id.matches("trf_[A-Za-z0-9]{8,30}")) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Invalid provider transfer ID.");
        String state=String.valueOf(transfer.get("status"));
        String settlement=String.valueOf(transfer.get("settlement_status"));
        String local="settled".equals(settlement)?"SETTLED":("failed".equals(state)?"FAILED":"PROCESSING");
        db.update("update settlement_items set status=?,transfer_id=?,failure_code=?,updated=now() where visit=? and status='PROCESSING'",
            local,id,"FAILED".equals(local)?"PROVIDER_FAILED":null,visit);
        db.update("insert into settlement_events(visit,event_id,event_type,transfer_id,detail) values(?,?,?,?,?) on conflict(event_id) do nothing",
            visit,"provider-transfer:"+id+":"+state+":"+settlement,local,id,"Fetched from Razorpay Route");
        if("SETTLED".equals(local)) ledger.settleSalon(visit,id);
        return Map.of("visit",visit,"transferId",id,"status",local);
    }

    private static List<?> items(Object response) {
        if(response instanceof List<?> list) return list;
        if(response instanceof Map<?,?> map) {
            if(map.get("items") instanceof List<?> list) return list;
            if(map.get("id")!=null) return List.of(map);
        }
        return List.of();
    }
    private static Map<?,?> findTransfer(List<?> transfers,String account,long amount) {
        for(Object item:transfers) if(item instanceof Map<?,?> row && account.equals(row.get("recipient")) &&
            row.get("amount") instanceof Number value && value.longValue()==amount) return row;
        return null;
    }

    Map<String,Object> contest(String id,String summary,List<String> billingProof,long actor) {
        if(!disputeActionsEnabled) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Provider dispute actions are disabled.");
        if(summary==null || summary.isBlank() || summary.length()>1000 || billingProof==null || billingProof.isEmpty() ||
            billingProof.stream().anyMatch(doc->doc==null || !doc.matches("doc_[A-Za-z0-9]{8,30}")))
            throw new IllegalArgumentException("Summary and provider evidence document IDs are required.");
        var local=db.queryForMap("select payment,status,respond_by from payment_disputes where provider_id=?",id);
        if(!Set.of("OPEN","UNDER_REVIEW","ACTION_REQUIRED").contains(local.get("status")) || local.get("respond_by") instanceof java.sql.Timestamp deadline &&
            !deadline.toInstant().isAfter(Instant.now())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Dispute is not open for response.");
        var remote=gateway.dispute(id);
        if(!id.equals(remote.get("id")) || !local.get("payment").equals(remote.get("payment_id")) || !"open".equals(remote.get("status")))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Provider dispute state differs from local state.");
        claimDispute(id,"CONTEST",actor);
        var result=gateway.contestDispute(id,Map.of("action","submit","summary",summary.strip(),"billing_proof",billingProof));
        if(!id.equals(result.get("id")) || !"under_review".equals(result.get("status")))
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Provider dispute response needs reconciliation.");
        db.update("update payment_disputes set status='UNDER_REVIEW',updated=now() where provider_id=?",id);
        db.update("update provider_dispute_action_claims set status='CONFIRMED',updated_at=now() where provider_id=?",id);
        db.update("insert into payment_dispute_events(provider_id,event_id,status,actor_user_id,detail) values(?,?,?,?,?)",
            id,"admin-submit:"+UUID.randomUUID(),"UNDER_REVIEW",actor,"Evidence submitted to provider");
        return Map.of("providerId",id,"status","UNDER_REVIEW");
    }

    Map<String,Object> accept(String id,boolean confirmed,long actor) {
        if(!disputeActionsEnabled) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Provider dispute actions are disabled.");
        if(!confirmed) throw new IllegalArgumentException("Explicit acceptance confirmation is required.");
        var local=db.queryForMap("select payment,status,respond_by from payment_disputes where provider_id=?",id);
        if(!Set.of("OPEN","UNDER_REVIEW","ACTION_REQUIRED").contains(local.get("status")) || local.get("respond_by") instanceof java.sql.Timestamp deadline &&
            !deadline.toInstant().isAfter(Instant.now())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Dispute is not open for response.");
        var remote=gateway.dispute(id);
        if(!id.equals(remote.get("id")) || !local.get("payment").equals(remote.get("payment_id")) || !"open".equals(remote.get("status")))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Provider dispute state differs from local state.");
        claimDispute(id,"ACCEPT",actor);
        var result=gateway.acceptDispute(id);
        if(!id.equals(result.get("id")) || !"lost".equals(result.get("status")))
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Provider acceptance needs reconciliation.");
        db.update("update payment_disputes set status='LOST',updated=now() where provider_id=?",id);
        db.update("update provider_dispute_action_claims set status='CONFIRMED',updated_at=now() where provider_id=?",id);
        db.update("insert into payment_dispute_events(provider_id,event_id,status,actor_user_id,detail) values(?,?,?,?,?)",
            id,"admin-accept:"+UUID.randomUUID(),"LOST",actor,"Operator accepted provider dispute");
        return Map.of("providerId",id,"status","LOST");
    }

    private void claimDispute(String id,String action,long actor) {
        int inserted=db.update("insert into provider_dispute_action_claims(provider_id,action,status,actor_user_id) values(?,?,'CLAIMED',?) on conflict(provider_id) do nothing",id,action,actor);
        if(inserted!=1) throw new ResponseStatusException(HttpStatus.CONFLICT,"Provider dispute action is already claimed; reconcile before retry.");
    }
}
