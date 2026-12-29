package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class InvitationController {

    private static final String ROOT = "/owner/shops/{shop}/invitations";
    private final InvitationService invitations;

    InvitationController(InvitationService invitations) {
        this.invitations = invitations;
    }

    @GetMapping(ROOT)
    List<Responses.Invitation> list(@PathVariable long shop) {
        return invitations.list(shop).stream().map(Responses.Invitation::from).toList();
    }

    @PostMapping(ROOT)
    @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String,Object> send(@PathVariable long shop, @RequestBody @Valid InvitationService.Invite p) {
        return queued(invitations.send(shop, p.email(), null, null, p.name()));
    }

    @PostMapping(ROOT + "/{id}/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String,Object> resend(@PathVariable long shop, @PathVariable UUID id, @RequestParam long version) {
        return queued(invitations.send(shop, null, id, version));
    }

    @PostMapping(ROOT + "/{id}/reissue")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String,Object> reissue(@PathVariable long shop, @PathVariable UUID id, @RequestParam long version) {
        return queued(invitations.reissue(shop,id,version));
    }

    @PostMapping(ROOT + "/{id}/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable long shop, @PathVariable UUID id, @RequestParam long version) {
        invitations.revoke(shop, id, version);
    }

    @GetMapping("/staff/invitations")
    List<Map<String, Object>> inbox() {
        return invitations.inbox();
    }

    @PostMapping("/staff/invitations/{id}/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String,Object> resendOwn(@PathVariable UUID id) {
        return queued(invitations.resendOwn(id));
    }

    private static Map<String,Object> queued(UUID id) {
        return Map.of("id",id,"deliveryStatus","QUEUED");
    }

    @PostMapping("/staff/invitations/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void accept(@RequestBody @Valid InvitationService.Answer p) {
        invitations.answer(p, true);
    }

    @PostMapping("/staff/invitations/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decline(@RequestBody @Valid InvitationService.Answer p) {
        invitations.answer(p, false);
    }
}
