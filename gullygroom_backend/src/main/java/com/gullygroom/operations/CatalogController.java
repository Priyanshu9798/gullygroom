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
@RequestMapping("/api/v1/owner/shops/{shop}/services")
class CatalogController {
    private final CatalogService service;
    CatalogController(CatalogService service){this.service=service;}
    @GetMapping List<Map<String,Object>> list(@PathVariable long shop){return service.items(shop);}
    @GetMapping("/{id}") Map<String,Object> detail(@PathVariable long shop,@PathVariable long id){return service.detail(shop,id);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> add(@PathVariable long shop,@RequestBody @Valid CatalogService.Item p){return service.save(shop,null,p);}
    @PatchMapping("/{id}")
    Map<String,Object> edit(@PathVariable long shop,@PathVariable long id,@RequestBody @Valid CatalogService.Item p){return service.save(shop,id,p);}
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@PathVariable long shop,@PathVariable long id,@RequestParam long version){service.archive(shop,id,version);}

    @PutMapping(value="/{id}/image",consumes="multipart/form-data") @ResponseStatus(HttpStatus.NO_CONTENT)
    void image(@PathVariable long shop,@PathVariable long id,@RequestParam long version,
               @RequestParam org.springframework.web.multipart.MultipartFile file) throws java.io.IOException {
        service.upload(shop,id,version,file.getBytes());
    }
}
