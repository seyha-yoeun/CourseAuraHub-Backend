package com.course_aura_hub.order.payment.sandbox;

import com.course_aura_hub.order.payment.InvalidWebhookException;
import com.course_aura_hub.order.payment.PaymentEvent;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Sandbox webhooks are signed like a provider's: a forged or altered one is refused. */
class SandboxSignatureTest {

    private static final byte[] SECRET = "test-webhook-secret".getBytes(StandardCharsets.UTF_8);

    @Test
    void aSignedPayload_readsBackAsTheEvent() {
        String payload = SandboxSignature.payload("ORD-2026-0001", PaymentEvent.Outcome.PAID, new BigDecimal("19.90"), "USD");

        PaymentEvent event = SandboxSignature.verify(SECRET, SandboxSignature.sign(SECRET, payload), payload);

        assertThat(payload).isEqualTo("ORD-2026-0001:PAID:19.90:USD");
        assertThat(event.orderNumber()).isEqualTo("ORD-2026-0001");
        assertThat(event.outcome()).isEqualTo(PaymentEvent.Outcome.PAID);
        assertThat(event.amount()).isEqualByComparingTo("19.90");
        assertThat(event.currency()).isEqualTo("USD");
    }

    @Test
    void aWrongOrMissingSignature_isRefused() {
        String payload = SandboxSignature.payload("GRP-1", PaymentEvent.Outcome.FAILED, BigDecimal.TEN, "USD");
        String other = SandboxSignature.sign("another-secret".getBytes(StandardCharsets.UTF_8), payload);

        assertThatThrownBy(() -> SandboxSignature.verify(SECRET, other, payload)).isInstanceOf(InvalidWebhookException.class);
        assertThatThrownBy(() -> SandboxSignature.verify(SECRET, null, payload)).isInstanceOf(InvalidWebhookException.class);
        // An amount changed after signing
        assertThatThrownBy(() -> SandboxSignature.verify(SECRET, SandboxSignature.sign(SECRET, payload),
                payload.replace(":10:", ":1:"))).isInstanceOf(InvalidWebhookException.class);
    }

    @Test
    void aMalformedPayload_isRefusedEvenWhenSigned() {
        String payload = "ORD-1:REFUNDED:1:USD";

        assertThatThrownBy(() -> SandboxSignature.verify(SECRET, SandboxSignature.sign(SECRET, payload), payload))
                .isInstanceOf(InvalidWebhookException.class);
    }
}
