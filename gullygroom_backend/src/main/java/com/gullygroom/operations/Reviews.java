package com.gullygroom.operations;

import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/reviews")
class Reviews {
    private final ReviewService service;

    Reviews(ReviewService service) {
        this.service = service;
    }

    @GetMapping("/visits/{visit}")
    Object status(@PathVariable UUID visit) {
        return service.status(visit);
    }

    @PutMapping("/visits/{visit}/confirm/{kind}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void confirm(@PathVariable UUID visit, @PathVariable ReviewService.Confirmation kind) {
        service.confirm(visit, kind);
    }

    @PostMapping("/visits/{visit}/{subject}")
    UUID create(@PathVariable UUID visit, @PathVariable ReviewService.Subject subject, @RequestBody JsonNode input) {
        return service.publish(visit, subject, input);
    }

    @PutMapping("/{id}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void edit(@PathVariable UUID id, @RequestParam long revision, @RequestBody JsonNode input) {
        service.edit(id,revision,input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id, @RequestParam long revision) {
        service.delete(id,revision);
    }
}
