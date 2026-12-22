package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/owner/shops/{shop}/chairs")
class ChairController {

    private final ChairService service;

    ChairController(ChairService service) {
        this.service = service;
    }

    @GetMapping
    List<Responses.Chair> list(@PathVariable long shop) {
        return service.chairs(shop).stream().map(Responses.Chair::from).toList();
    }

    @GetMapping("/{id}")
    Responses.Chair detail(@PathVariable long shop, @PathVariable long id) {
        return Responses.Chair.from(service.detail(shop, id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Responses.Chair add(@PathVariable long shop, @RequestBody @Valid ChairService.Chair p) {
        return Responses.Chair.from(service.save(shop, null, p));
    }

    @PatchMapping("/{id}")
    Responses.Chair edit(
        @PathVariable long shop,
        @PathVariable long id,
        @RequestBody @Valid ChairService.Chair p
    ) {
        return Responses.Chair.from(service.save(shop, id, p));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@PathVariable long shop, @PathVariable long id, @RequestParam long version) {
        service.archive(shop, id, version);
    }

    @GetMapping("/{id}/unavailability")
    List<Responses.Block> blocks(@PathVariable long shop, @PathVariable long id) {
        return service.blocks(shop, id).stream().map(Responses.Block::from).toList();
    }

    @PostMapping("/{id}/unavailability")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void block(@PathVariable long shop, @PathVariable long id, @RequestBody @Valid ChairService.Period p) {
        service.block(shop, id, p);
    }

    @DeleteMapping("/{id}/unavailability/{block}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(
        @PathVariable long shop,
        @PathVariable long id,
        @PathVariable long block,
        @RequestParam long version
    ) {
        service.cancel(shop, id, block, version);
    }
}
