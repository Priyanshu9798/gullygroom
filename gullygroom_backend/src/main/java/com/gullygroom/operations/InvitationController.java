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
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void send(@PathVariable long shop, @RequestBody @Valid InvitationService.Invite p) {
        invitations.send(shop, p.email(), null, null, p.name());
    }

    @PostMapping(ROOT + "/{id}/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resend(@PathVariable long shop, @PathVariable UUID id, @RequestParam long version) {
        invitations.send(shop, null, id, version);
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
