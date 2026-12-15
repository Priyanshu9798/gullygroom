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
class AssignmentController {
    private final AssignmentService links;
    AssignmentController(AssignmentService links){this.links=links;}

    @GetMapping("/owner/shops/{shop}/assignments")
    List<Map<String,Object>> list(@PathVariable long shop){return links.links(shop);}
    @GetMapping("/staff/shops/{shop}/{staff}/services")
    List<AssignmentService.Offer> mine(@PathVariable long shop,@PathVariable long staff){return links.mine(shop,staff);}
    @PutMapping("/owner/shops/{shop}/staff/{staff}/services/{service}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void assign(@PathVariable long shop,@PathVariable long staff,@PathVariable long service,@RequestBody @Valid AssignmentService.Link p){
        links.assign(shop,staff,service,p);
    }
}
