package com.course_aura_hub.common.idempotency;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a write endpoint whose repeat must not run twice (money actions). A request carrying an
 * {@code Idempotency-Key} header runs once per signed-in user and key; repeating it with the same body returns the
 * first response (with {@code Idempotent-Replayed: true}), 409 while the first is still running, 422 when the key
 * was used for a different request. Without the header the endpoint behaves as before.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Idempotent {
}
