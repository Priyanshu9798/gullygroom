package com.gullygroom.operations;

import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@Order(0)
@RestControllerAdvice(basePackageClasses = SalonAccess.class)
class OperationsErrors {

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail conflict() {
        var problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.CONFLICT,
            "A duplicate, overlapping interval or invalid salon relationship prevented the change."
        );
        problem.setProperty("code", "CONFLICT");
        return problem;
    }
}
