package com.course_aura_hub.support;

import org.springframework.test.context.TestPropertySource;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The fake payment provider and the money settings payment tests pin. Every class using it shares one Spring
 * context (identical properties), instead of each starting its own; add settings here rather than per class.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@TestPropertySource(properties = {
        "app.payment.provider=fake",
        "app.payment.webhook-secret=test-webhook-secret",
        "app.payouts.instructor-share-percent=70",
        "app.payouts.minimum-amount=10.00",
        "app.referrals.reward-amount=5.00",
        "app.subscriptions.grace-days=3",
        // 32 zero bytes: lets admins reveal the gift and access codes they issued
        "app.access-codes.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
public @interface FakePayments {
}
