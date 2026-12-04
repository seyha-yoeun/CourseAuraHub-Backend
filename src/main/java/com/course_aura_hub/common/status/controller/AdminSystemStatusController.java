package com.course_aura_hub.common.status.controller;

import com.course_aura_hub.common.dto.ApiResponse;
import com.course_aura_hub.common.status.dto.SystemStatusDtos;
import com.course_aura_hub.common.status.service.SystemStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(name = "Admin: system status", description = "Dependencies, circuit breakers, the email outbox and scheduled jobs")
public class AdminSystemStatusController {

    private final SystemStatusService systemStatusService;

    @GetMapping("/api/v1/admin/system-status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "System status", description = "Admin-only. Database, storage and mail (up, degraded, down or "
            + "disabled), each outside service's circuit breaker, email outbox counts and the last start of each "
            + "scheduled job. overall is ok, degraded or down. Prometheus and Grafana hold the history.")
    public ResponseEntity<ApiResponse<SystemStatusDtos.SystemStatus>> status() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(systemStatusService.check()));
    }
}
