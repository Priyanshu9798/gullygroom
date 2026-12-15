package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/owner/shops/{shop}/services")
class CatalogController {

    private final CatalogService service;

    CatalogController(CatalogService service) {
        this.service = service;
    }

    @GetMapping
    List<Responses.ServiceItem> list(@PathVariable long shop) {
        return service.items(shop).stream().map(Responses.ServiceItem::from).toList();
    }

    @GetMapping("/{id}")
    Responses.ServiceItem detail(@PathVariable long shop, @PathVariable long id) {
        return Responses.ServiceItem.from(service.detail(shop, id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Responses.ServiceItem add(@PathVariable long shop, @RequestBody @Valid CatalogService.Item p) {
        return Responses.ServiceItem.from(service.save(shop, null, p));
    }

    @PatchMapping("/{id}")
    Responses.ServiceItem edit(
        @PathVariable long shop,
        @PathVariable long id,
        @RequestBody @Valid CatalogService.Item p
    ) {
        return Responses.ServiceItem.from(service.save(shop, id, p));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@PathVariable long shop, @PathVariable long id, @RequestParam long version) {
        service.archive(shop, id, version);
    }

    @PutMapping(value = "/{id}/image", consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void image(
        @PathVariable long shop,
        @PathVariable long id,
        @RequestParam long version,
        @RequestParam org.springframework.web.multipart.MultipartFile file
    ) throws java.io.IOException {
        service.upload(shop, id, version, file.getBytes());
    }
}
