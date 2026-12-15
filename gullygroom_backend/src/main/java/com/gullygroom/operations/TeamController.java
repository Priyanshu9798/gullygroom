package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class TeamController {
    private static final String ROOT="/owner/shops/{shop}/staff";
    private final TeamService team;
    TeamController(TeamService team){this.team=team;}
    @GetMapping(ROOT) List<Map<String,Object>> list(@PathVariable long shop){return team.team(shop);}
    @GetMapping(ROOT+"/{id}") Map<String,Object> detail(@PathVariable long shop,@PathVariable long id){return team.detail(shop,id);}
    @PostMapping(ROOT) @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> add(@PathVariable long shop,@RequestBody @Valid TeamService.Profile p){return team.save(shop,null,p);}
    @PatchMapping(ROOT+"/{id}")
    Map<String,Object> edit(@PathVariable long shop,@PathVariable long id,@RequestBody @Valid TeamService.Profile p){return team.save(shop,id,p);}
    @PatchMapping(ROOT+"/{id}/status") @ResponseStatus(HttpStatus.NO_CONTENT)
    void status(@PathVariable long shop,@PathVariable long id,@RequestBody @Valid TeamService.Status p){team.status(shop,id,p);}
    @DeleteMapping(ROOT+"/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@PathVariable long shop,@PathVariable long id,@RequestParam long version){team.status(shop,id,new TeamService.Status("ARCHIVED",version));}
    @GetMapping("/staff/memberships") List<Map<String,Object>> mine(){return team.mine();}
}
