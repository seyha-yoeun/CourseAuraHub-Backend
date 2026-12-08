package com.course_aura_hub.order.payment.sandbox;

import com.course_aura_hub.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The sandbox provider's hosted page and its webhook log. Exists only with PAYMENT_PROVIDER=sandbox. */
@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.payment", name = "provider", havingValue = SandboxPaymentGateway.NAME)
@Tag(name = "Payment sandbox", description = "Test payments that behave like a real provider and move no money")
public class SandboxPaymentController {

    private final SandboxCheckoutService sandbox;

    @GetMapping("/api/v1/payments/sandbox/{id}")
    @Operation(summary = "A test payment", description = "Signed-in users with the link (from checkout). What is being "
            + "paid for, the amount and its status; webhookDelivered says whether the app has the result yet.")
    public ResponseEntity<ApiResponse<SandboxDtos.Checkout>> payment(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(sandbox.view(id)));
    }

    @PostMapping("/api/v1/payments/sandbox/{id}/complete")
    @Operation(summary = "Finish a test payment", description = "outcome paid, declined, pending (decide later) or "
            + "expired. The result reaches the app as a signed webhook a few seconds later; sendTwice delivers it twice.")
    public ResponseEntity<ApiResponse<SandboxDtos.Checkout>> complete(@PathVariable UUID id,
                                                                      @Valid @RequestBody SandboxDtos.CompleteRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Test payment submitted", sandbox.complete(id, request)));
    }

    @GetMapping("/api/v1/admin/payments/sandbox/webhooks")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Sandbox webhooks", description = "Admin-only. Every webhook the sandbox sent or will send, newest first.")
    public ResponseEntity<ApiResponse<SandboxDtos.WebhookPage>> webhooks(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.success(sandbox.webhooks(page, size)));
    }

    @PostMapping("/api/v1/admin/payments/sandbox/webhooks/{id}/replay")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Send a webhook again", description = "Admin-only. The same payload and signature, right away, "
            + "to show a repeated webhook changes nothing.")
    public ResponseEntity<ApiResponse<SandboxDtos.Webhook>> replay(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Webhook queued", sandbox.replay(id)));
    }
}
