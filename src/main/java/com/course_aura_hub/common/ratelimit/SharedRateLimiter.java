package com.course_aura_hub.common.ratelimit;

import com.course_aura_hub.auth.config.RateLimitProperties;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.micrometer.core.instrument.Metrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Token buckets shared by every app instance: each bucket is a row in {@code rate_limit_buckets}, refilled and
 * spent in one atomic statement, so ten servers allow what one would. Keys are stored as SHA-256 hashes, never as
 * raw addresses or user ids.
 *
 * <p>When the database can't be reached the request is still limited, by buckets in this instance's memory
 * (bounded by {@code app.rate-limit.max-tracked-clients}), so an outage never turns the limits off. With
 * {@code app.rate-limit.store=memory} only those local buckets are used.</p>
 *
 * <p>Callers decide whether limiting is on ({@link RateLimitProperties#enabled()}); this class always counts.</p>
 */
@Slf4j
@Component
public class SharedRateLimiter {

    /** Whether a request may go ahead, and if not, how long until it may. */
    public record Decision(boolean allowed, Duration retryAfter) {

        static Decision allow() {
            return new Decision(true, Duration.ZERO);
        }
    }

    // One statement: refill by the time since the last request (capped at capacity), then take a token if there is one
    private static final String REFILLED = "least(cast(:capacity as double precision), "
            + "b.tokens + extract(epoch from (now() - b.refilled_at)) * :perSecond)";
    private static final String CONSUME_SQL = """
            insert into rate_limit_buckets as b (bucket_key, tokens, refilled_at, allowed)
            values (:key, :capacity - 1, now(), true)
            on conflict (bucket_key) do update set
                tokens = case when %1$s >= 1 then %1$s - 1 else %1$s end,
                refilled_at = now(),
                allowed = %1$s >= 1
            returning tokens, allowed
            """.formatted(REFILLED);
    private static final Duration FALLBACK_WARNING_EVERY = Duration.ofMinutes(1);

    private final NamedParameterJdbcTemplate jdbc;
    private final boolean useDatabase;
    private final Map<String, Bucket> localBuckets;
    private final AtomicLong lastFallbackWarning = new AtomicLong();

    @Autowired
    public SharedRateLimiter(RateLimitProperties properties, NamedParameterJdbcTemplate jdbc) {
        this(properties.maxTrackedClients(), properties.store() == RateLimitProperties.Store.DATABASE ? jdbc : null);
    }

    private SharedRateLimiter(int maxTracked, NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.useDatabase = jdbc != null;
        this.localBuckets = new LinkedHashMap<>(1024, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
                return size() > maxTracked;
            }
        };
    }

    /** Buckets in this instance's memory only, for unit tests and {@code app.rate-limit.store=memory}. */
    public static SharedRateLimiter inMemory(int maxTracked) {
        return new SharedRateLimiter(maxTracked, null);
    }

    /**
     * Takes one request from the bucket named {@code key}, which holds {@code capacity} requests and refills all of
     * them over {@code period}.
     */
    public Decision tryConsume(String key, int capacity, Duration period) {
        if (capacity < 1 || period == null || period.isZero() || period.isNegative()) {
            throw new IllegalArgumentException("A rate limit needs a positive capacity and period");
        }
        String hashed = sha256(key);
        if (useDatabase) {
            try {
                return consumeShared(hashed, capacity, period);
            } catch (DataAccessException ex) {
                // rate_limit_fallbacks_total in Prometheus: limits counted per instance while the database is out
                Metrics.counter("rate.limit.fallbacks").increment();
                warnFallback(ex);
            }
        }
        return consumeLocal(hashed, capacity, period);
    }

    /** Deletes buckets nobody used for {@code idle}; a bucket idle longer than its period is full, as a new one is. */
    public int purgeIdle(Duration idle) {
        if (!useDatabase) {
            return 0;
        }
        return jdbc.update("delete from rate_limit_buckets where refilled_at < :before",
                new MapSqlParameterSource("before", Timestamp.from(Instant.now().minus(idle))));
    }

    /** How many buckets this instance holds in memory; for tests and diagnostics. */
    public int localBucketCount() {
        synchronized (localBuckets) {
            return localBuckets.size();
        }
    }

    private Decision consumeShared(String key, int capacity, Duration period) {
        double perSecond = capacity / (period.toNanos() / 1_000_000_000.0);
        return jdbc.queryForObject(CONSUME_SQL, new MapSqlParameterSource("key", key)
                .addValue("capacity", capacity)
                .addValue("perSecond", perSecond), (rs, row) -> {
            if (rs.getBoolean("allowed")) {
                return Decision.allow();
            }
            double missing = Math.max(0, 1 - rs.getDouble("tokens"));
            long waitMillis = (long) Math.ceil(missing / perSecond * 1000);
            return new Decision(false, Duration.ofMillis(Math.max(1, waitMillis)));
        });
    }

    private Decision consumeLocal(String key, int capacity, Duration period) {
        Bucket bucket;
        synchronized (localBuckets) {
            bucket = localBuckets.computeIfAbsent(key, ignored -> Bucket.builder()
                    .addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, period).build())
                    .build());
        }
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return Decision.allow();
        }
        return new Decision(false, Duration.ofNanos(Math.max(TimeUnit.MILLISECONDS.toNanos(1), probe.getNanosToWaitForRefill())));
    }

    private void warnFallback(DataAccessException ex) {
        long now = System.currentTimeMillis();
        long last = lastFallbackWarning.get();
        if (now - last > FALLBACK_WARNING_EVERY.toMillis() && lastFallbackWarning.compareAndSet(last, now)) {
            log.warn("Shared rate limits unavailable, limiting in memory on this instance cause={}", ex.getClass().getSimpleName());
        }
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
