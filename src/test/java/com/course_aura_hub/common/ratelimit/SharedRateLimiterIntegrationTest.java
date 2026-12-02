package com.course_aura_hub.common.ratelimit;

import com.course_aura_hub.auth.IntegrationTestBase;
import com.course_aura_hub.auth.config.RateLimitProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The database store: one count across instances, refilling over time, hashed keys and idle cleanup. */
class SharedRateLimiterIntegrationTest extends IntegrationTestBase {

    @Autowired
    private SharedRateLimiter limiter;
    @Autowired
    private RateLimitProperties properties;
    @Autowired
    private NamedParameterJdbcTemplate jdbc;

    @Test
    void twoInstances_shareOneCount() {
        // A second limiter with its own memory, as another server would have
        SharedRateLimiter otherInstance = new SharedRateLimiter(properties, jdbc);
        String key = "test|" + UUID.randomUUID();

        assertThat(limiter.tryConsume(key, 3, Duration.ofMinutes(1)).allowed()).isTrue();
        assertThat(otherInstance.tryConsume(key, 3, Duration.ofMinutes(1)).allowed()).isTrue();
        assertThat(limiter.tryConsume(key, 3, Duration.ofMinutes(1)).allowed()).isTrue();

        SharedRateLimiter.Decision refused = otherInstance.tryConsume(key, 3, Duration.ofMinutes(1));
        assertThat(refused.allowed()).isFalse();
        assertThat(refused.retryAfter()).isPositive().isLessThanOrEqualTo(Duration.ofSeconds(21));
        assertThat(limiter.tryConsume(key, 3, Duration.ofMinutes(1)).allowed()).isFalse();
        // Neither instance counted in memory
        assertThat(otherInstance.localBucketCount()).isZero();
    }

    @Test
    void buckets_refillOverTime() throws InterruptedException {
        String key = "test|" + UUID.randomUUID();
        Duration period = Duration.ofMillis(400);
        assertThat(limiter.tryConsume(key, 2, period).allowed()).isTrue();
        assertThat(limiter.tryConsume(key, 2, period).allowed()).isTrue();
        assertThat(limiter.tryConsume(key, 2, period).allowed()).isFalse();

        Thread.sleep(450);
        assertThat(limiter.tryConsume(key, 2, period).allowed()).isTrue();
    }

    @Test
    void keys_areStoredHashed() {
        limiter.tryConsume("auth|203.0.113.77|/api/v1/auth/login", 10, Duration.ofMinutes(1));

        assertThat(jdbc.queryForObject("select count(*) from rate_limit_buckets where bucket_key like '%203.0.113.77%'",
                new MapSqlParameterSource(), Long.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from rate_limit_buckets where length(bucket_key) = 64",
                new MapSqlParameterSource(), Long.class)).isPositive();
    }

    @Test
    void idleBuckets_arePurged() {
        String key = "test|" + UUID.randomUUID();
        limiter.tryConsume(key, 5, Duration.ofMinutes(1));
        jdbc.update("update rate_limit_buckets set refilled_at = now() - interval '2 hours' where refilled_at > now() - interval '1 minute'",
                new MapSqlParameterSource());

        assertThat(limiter.purgeIdle(Duration.ofHours(1))).isPositive();
        // A purged bucket starts full again
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryConsume(key, 5, Duration.ofMinutes(1)).allowed()).isTrue();
        }
    }
}
