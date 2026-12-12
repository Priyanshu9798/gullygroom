package com.gullygroom.common.api;

import com.gullygroom.common.web.CorrelationIdFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Minimal versioned public API status endpoint.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "System", description = "Versioned API status and foundation diagnostics")
public class ApiStatusController {

    private final SystemStatusService systemStatusService;

    public ApiStatusController(SystemStatusService systemStatusService) {
        this.systemStatusService = systemStatusService;
    }

    @GetMapping("/status")
    @Operation(summary = "Get API status", description = "Returns non-sensitive API status and schema baseline.")
    public ApiStatusResponse status(HttpServletRequest request) {
        return systemStatusService.getStatus(CorrelationIdFilter.currentCorrelationId(request));
    }
}
