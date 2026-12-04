package com.course_aura_hub.common.resilience;

import io.micrometer.core.instrument.Metrics;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Stops calling an outside service that keeps failing, so requests fail at once instead of each waiting out its
 * timeout and tying up a thread. CLOSED: calls go through; after {@code failureThreshold} outages in a row it OPENs.
 * OPEN: calls are refused for {@code openFor}. Then HALF_OPEN: one trial call; success closes it, an outage opens
 * it again. Only outages count (no connection, timeouts, 5xx, throttling), never answers like "not found".
 *
 * <p>Every caller of {@link #tryAcquire()} must report the call with {@link #recordSuccess()} (any answer that
 * isn't an outage) or {@link #recordFailure()}, or a half-open breaker waits for a trial that never reports.</p>
 */
@Slf4j
public final class CircuitBreaker {

    public enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final String name;
    private final int failureThreshold;
    private final Duration openFor;
    private final LongSupplier nanoClock;

    private State state = State.CLOSED;
    private int failures;
    private long openedAt;
    private boolean trialRunning;

    public CircuitBreaker(String name, int failureThreshold, Duration openFor) {
        this(name, failureThreshold, openFor, System::nanoTime);
    }

    CircuitBreaker(String name, int failureThreshold, Duration openFor, LongSupplier nanoClock) {
        if (failureThreshold < 1 || openFor == null || openFor.isNegative() || openFor.isZero()) {
            throw new IllegalArgumentException("A circuit breaker needs a positive failure threshold and open time");
        }
        this.name = name;
        this.failureThreshold = failureThreshold;
        this.openFor = openFor;
        this.nanoClock = nanoClock;
    }

    /** Whether a call may go out now. False while open, and while a half-open trial is still running. */
    public synchronized boolean tryAcquire() {
        if (state == State.OPEN) {
            if (nanoClock.getAsLong() - openedAt < openFor.toNanos()) {
                Metrics.counter("circuit.breaker.rejected", "name", name).increment();
                return false;
            }
            state = State.HALF_OPEN;
            trialRunning = false;
        }
        if (state == State.HALF_OPEN) {
            if (trialRunning) {
                Metrics.counter("circuit.breaker.rejected", "name", name).increment();
                return false;
            }
            trialRunning = true;
        }
        return true;
    }

    /** Open and still cooling down: callers can skip work (such as claiming a batch) without using up the trial. */
    public synchronized boolean isOpen() {
        return state == State.OPEN && nanoClock.getAsLong() - openedAt < openFor.toNanos();
    }

    /** The service answered (with anything that isn't an outage). */
    public synchronized void recordSuccess() {
        if (state != State.CLOSED) {
            log.info("Circuit {} closed: the service answers again", name);
        }
        state = State.CLOSED;
        failures = 0;
        trialRunning = false;
    }

    /** The service was out: no connection, a timeout, a 5xx or throttling. */
    public synchronized void recordFailure() {
        trialRunning = false;
        if (state == State.HALF_OPEN || ++failures >= failureThreshold) {
            state = State.OPEN;
            openedAt = nanoClock.getAsLong();
            failures = 0;
            log.warn("Circuit {} opened: calls fail fast for {}", name, openFor);
        }
    }

    /**
     * Runs the call through the breaker. {@code outage} says which exceptions count against the service; others
     * still rethrow, but count as an answer.
     *
     * @throws CircuitOpenException with {@code unavailableMessage} while the breaker is open
     */
    public <T> T call(Supplier<T> operation, Predicate<RuntimeException> outage, String unavailableMessage) {
        if (!tryAcquire()) {
            throw new CircuitOpenException(name, unavailableMessage);
        }
        try {
            T result = operation.get();
            recordSuccess();
            return result;
        } catch (RuntimeException ex) {
            if (outage.test(ex)) {
                recordFailure();
            } else {
                recordSuccess();
            }
            throw ex;
        }
    }

    public synchronized State state() {
        if (state == State.OPEN && !isOpen()) {
            return State.HALF_OPEN;
        }
        return state;
    }

    public String name() {
        return name;
    }

    public Duration openFor() {
        return openFor;
    }
}
