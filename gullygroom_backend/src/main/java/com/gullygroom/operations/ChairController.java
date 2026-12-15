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
@RequestMapping("/api/v1/owner/shops/{shop}/chairs")
class ChairController {
    private final ChairService service;
    ChairController(ChairService service){this.service=service;}
    @GetMapping List<Map<String,Object>> list(@PathVariable long shop){return service.chairs(shop);}
    @GetMapping("/{id}") Map<String,Object> detail(@PathVariable long shop,@PathVariable long id){return service.detail(shop,id);}
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> add(@PathVariable long shop,@RequestBody @Valid ChairService.Chair p){return service.save(shop,null,p);}
    @PatchMapping("/{id}")
    Map<String,Object> edit(@PathVariable long shop,@PathVariable long id,@RequestBody @Valid ChairService.Chair p){return service.save(shop,id,p);}
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void archive(@PathVariable long shop,@PathVariable long id,@RequestParam long version){service.archive(shop,id,version);}

    @GetMapping("/{id}/unavailability")
    List<Map<String,Object>> blocks(@PathVariable long shop,@PathVariable long id){return service.blocks(shop,id);}
    @PostMapping("/{id}/unavailability") @ResponseStatus(HttpStatus.NO_CONTENT)
    void block(@PathVariable long shop,@PathVariable long id,@RequestBody @Valid ChairService.Period p){service.block(shop,id,p);}
    @DeleteMapping("/{id}/unavailability/{block}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable long shop,@PathVariable long id,@PathVariable long block,@RequestParam long version){service.cancel(shop,id,block,version);}
}
