package com.course_aura_hub.order.payment.sandbox;

import com.course_aura_hub.order.config.PaymentProperties;
import com.course_aura_hub.order.model.Order;
import com.course_aura_hub.order.payment.PaymentEvent;
import com.course_aura_hub.order.payment.PaymentGateway;
import com.course_aura_hub.order.payment.PaymentSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * A payment provider that behaves like a real one but moves no money (PAYMENT_PROVIDER=sandbox). Checkout sends the
 * buyer to a hosted page ({@link SandboxProperties#pageUrl()}); the buyer picks the outcome there, and the result
 * arrives later as a signed webhook on /api/v1/payments/webhooks/sandbox, like any provider's. Development and demo
 * servers only: the production check refuses it.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.payment", name = "provider", havingValue = SandboxPaymentGateway.NAME)
public class SandboxPaymentGateway implements PaymentGateway {

    public static final String NAME = "sandbox";
    static final String REFERENCE_PREFIX = "sbx_";

    private final byte[] webhookSecret;
    private final SandboxProperties properties;
    private final SandboxPayments payments;

    public SandboxPaymentGateway(PaymentProperties paymentProperties, SandboxProperties properties, SandboxPayments payments) {
        if (!StringUtils.hasText(paymentProperties.webhookSecret())) {
            throw new IllegalStateException("app.payment.webhook-secret is required for the sandbox payment provider");
        }
        this.webhookSecret = paymentProperties.webhookSecret().getBytes(StandardCharsets.UTF_8);
        this.properties = properties;
        this.payments = payments;
        log.warn("Sandbox payment provider is active: checkout uses test payments and no real money moves");
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public PaymentSession createPayment(Order order) {
        return session(order.getOrderNumber(), order.getAmount(), order.getCurrency());
    }

    @Override
    public PaymentSession createGroupPayment(String groupNumber, BigDecimal amount, String currency) {
        return session(groupNumber, amount, currency);
    }

    @Override
    public PaymentEvent parseWebhook(String signature, String payload) {
        return SandboxSignature.verify(webhookSecret, signature, payload);
    }

    @Override
    public void refund(Order order) {
        payments.markRefunded(order.getOrderNumber());
        log.info("Sandbox refund for order={}", order.getOrderNumber());
    }

    /** Signs a webhook payload the way the sandbox "provider" does. */
    public String sign(String payload) {
        return SandboxSignature.sign(webhookSecret, payload);
    }

    private PaymentSession session(String number, BigDecimal amount, String currency) {
        UUID id = payments.open(number, amount, currency);
        return new PaymentSession(REFERENCE_PREFIX + id, properties.pageUrl() + "/" + id);
    }
}
