package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class TeamController {

    private static final String ROOT = "/owner/shops/{shop}/staff";
    private final TeamService team;

    TeamController(TeamService team) {
        this.team = team;
    }

    @GetMapping(ROOT)
    List<Responses.Member> list(@PathVariable long shop) {
        return team.team(shop).stream().map(Responses.Member::from).toList();
    }

    @GetMapping(ROOT + "/{id}")
    Responses.Member detail(@PathVariable long shop, @PathVariable long id) {
        return Responses.Member.from(team.detail(shop, id));
    }

    @PostMapping(ROOT)
    @ResponseStatus(HttpStatus.CREATED)
    Responses.Member add(@PathVariable long shop, @RequestBody @Valid TeamService.Profile p) {
        return Responses.Member.from(team.save(shop, null, p));
    }

    @PatchMapping(ROOT + "/{id}")
    Responses.Member edit(
        @PathVariable long shop,
        @PathVariable long id,
        @RequestBody @Valid TeamService.Profile p
    ) {
        return Responses.Member.from(team.save(shop, id, p));
    }

    @PatchMapping(ROOT + "/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void status(@PathVariable long shop, @PathVariable long id, @RequestBody @Valid TeamService.Status p) {
        team.status(shop, id, p);
    }

    @DeleteMapping(ROOT + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@PathVariable long shop, @PathVariable long id, @RequestParam long version) {
        team.status(shop, id, new TeamService.Status("ARCHIVED", version));
    }

    @GetMapping("/staff/memberships")
    List<Responses.Member> mine() {
        return team.mine().stream().map(Responses.Member::from).toList();
    }
}
