package com.course_aura_hub.order.payment.sandbox;

import com.course_aura_hub.order.payment.InvalidWebhookException;
import com.course_aura_hub.order.payment.PaymentEvent;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * The sandbox webhook format, the same one the fake provider reads: {@code number:OUTCOME:amount:currency}, signed
 * with a hex HMAC-SHA256 of the webhook secret in the X-Payment-Signature header.
 */
public final class SandboxSignature {

    private static final String HMAC = "HmacSHA256";

    private SandboxSignature() {
    }

    public static String payload(String number, PaymentEvent.Outcome outcome, BigDecimal amount, String currency) {
        return number + ":" + outcome.name() + ":" + amount.toPlainString() + ":" + currency;
    }

    public static String sign(byte[] secret, String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(secret, HMAC));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC is not available", ex);
        }
    }

    /** Checks the signature in constant time, then reads the event. */
    public static PaymentEvent verify(byte[] secret, String signature, String payload) {
        byte[] expected = sign(secret, payload == null ? "" : payload).getBytes(StandardCharsets.UTF_8);
        byte[] actual = (signature == null ? "" : signature).getBytes(StandardCharsets.UTF_8);
        if (payload == null || !MessageDigest.isEqual(expected, actual)) {
            throw new InvalidWebhookException("Invalid webhook signature");
        }
        String[] parts = payload.split(":");
        if (parts.length != 4) {
            throw new InvalidWebhookException("Invalid webhook payload");
        }
        try {
            return new PaymentEvent(parts[0], PaymentEvent.Outcome.valueOf(parts[1]), new BigDecimal(parts[2]), parts[3]);
        } catch (IllegalArgumentException ex) {
            throw new InvalidWebhookException("Invalid webhook payload");
        }
    }
}
