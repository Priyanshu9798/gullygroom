package com.gullygroom.operations;

import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/finance")
@PreAuthorize("hasRole('ADMIN')")
class ProviderActionController {
    private final ProviderActionService actions;
    ProviderActionController(ProviderActionService actions) { this.actions=actions; }

    @GetMapping("/provider-actions/status")
    Map<String,Boolean> status() { return actions.flags(); }

    @GetMapping("/route-accounts")
    List<Map<String,Object>> linkedAccounts() { return actions.linkedAccounts(); }

    record LinkedAccountRequest(String accountId) {}
    @PutMapping("/route-accounts/{shop}")
    Map<String,Object> setLinkedAccount(@PathVariable long shop,@RequestBody LinkedAccountRequest request,@AuthenticationPrincipal Jwt jwt) {
        return actions.setLinkedAccount(shop,request.accountId(),Long.parseLong(jwt.getSubject()));
    }

    @PostMapping("/route-accounts/{shop}/verify")
    Map<String,Object> verifyLinkedAccount(@PathVariable long shop) { return actions.verifyLinkedAccount(shop); }

    @GetMapping("/settlements/{visit}/preview")
    Map<String,Object> preview(@PathVariable UUID visit) { return actions.transferPreview(visit); }

    @PostMapping("/settlements/{visit}/execute")
    Map<String,Object> execute(@PathVariable UUID visit) { return actions.executeTransfer(visit); }

    @PostMapping("/settlements/{visit}/reconcile-provider")
    Map<String,Object> reconcile(@PathVariable UUID visit) { return actions.reconcileTransfer(visit); }

    record ContestRequest(String summary,List<String> billingProof) {}
    @PostMapping("/disputes/{providerId}/contest-provider")
    Map<String,Object> contest(@PathVariable String providerId,@RequestBody ContestRequest request,@AuthenticationPrincipal Jwt jwt) {
        return actions.contest(providerId,request.summary(),request.billingProof(),Long.parseLong(jwt.getSubject()));
    }

    record AcceptRequest(boolean confirmed) {}
    @PostMapping("/disputes/{providerId}/accept-provider")
    Map<String,Object> accept(@PathVariable String providerId,@RequestBody AcceptRequest request,@AuthenticationPrincipal Jwt jwt) {
        return actions.accept(providerId,request.confirmed(),Long.parseLong(jwt.getSubject()));
    }
}
