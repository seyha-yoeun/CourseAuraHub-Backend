package com.course_aura_hub.common.email.outbox.controller;

import com.course_aura_hub.common.dto.ApiResponse;
import com.course_aura_hub.common.email.outbox.dto.EmailOutboxDtos;
import com.course_aura_hub.common.email.outbox.service.EmailOutboxService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/emails")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin: email outbox", description = "Emails waiting, sent, failed or expired, and resending failed ones")
public class AdminEmailOutboxController {

    private final EmailOutboxService outbox;

    @GetMapping
    @Operation(summary = "Emails in the outbox", description = "Admin-only. status PENDING, SENT, FAILED, EXPIRED or all; "
            + "newest change first. Bodies are never returned, and lastError is only the kind of failure.")
    public ResponseEntity<ApiResponse<EmailOutboxDtos.Page>> list(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.success(outbox.list(status, page, size)));
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Send a failed email again", description = "Admin-only. Only a FAILED email that still has "
            + "its body and hasn't expired; it starts again from its first attempt and is sent right away.")
    public ResponseEntity<ApiResponse<EmailOutboxDtos.Entry>> retry(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Email queued", outbox.retry(id)));
    }
}
