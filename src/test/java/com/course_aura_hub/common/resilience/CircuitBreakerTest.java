package com.course_aura_hub.common.resilience;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Opens after repeated outages, fails fast while open, lets one trial through after the wait. */
class CircuitBreakerTest {

    private final AtomicLong now = new AtomicLong();
    private final CircuitBreaker breaker = new CircuitBreaker("test", 3, Duration.ofSeconds(30), now::get);

    @Test
    void opensAfterTheThresholdOfOutagesInARow() {
        breaker.recordFailure();
        breaker.recordFailure();
        assertThat(breaker.tryAcquire()).isTrue();
        breaker.recordFailure();

        assertThat(breaker.isOpen()).isTrue();
        assertThat(breaker.tryAcquire()).isFalse();
        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.OPEN);
    }

    @Test
    void anAnswerInBetween_resetsTheCount() {
        breaker.recordFailure();
        breaker.recordFailure();
        breaker.recordSuccess();
        breaker.recordFailure();
        breaker.recordFailure();

        assertThat(breaker.isOpen()).isFalse();
    }

    @Test
    void afterTheWait_oneTrialGoesThrough_andItsSuccessCloses() {
        openIt();
        now.addAndGet(Duration.ofSeconds(30).toNanos());

        assertThat(breaker.isOpen()).isFalse();
        assertThat(breaker.tryAcquire()).isTrue();
        // Only one trial at a time
        assertThat(breaker.tryAcquire()).isFalse();
        breaker.recordSuccess();

        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(breaker.tryAcquire()).isTrue();
    }

    @Test
    void aFailedTrial_opensItAgainForAnotherWait() {
        openIt();
        now.addAndGet(Duration.ofSeconds(31).toNanos());
        assertThat(breaker.tryAcquire()).isTrue();
        breaker.recordFailure();

        assertThat(breaker.isOpen()).isTrue();
        now.addAndGet(Duration.ofSeconds(29).toNanos());
        assertThat(breaker.tryAcquire()).isFalse();
    }

    @Test
    void call_countsOnlyOutages_andRefusesWhileOpen() {
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> breaker.call(() -> {
                throw new IllegalArgumentException("not found");
            }, ex -> false, "busy")).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(breaker.isOpen()).isFalse();

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> breaker.call(() -> {
                throw new IllegalStateException("down");
            }, ex -> true, "busy")).isInstanceOf(IllegalStateException.class);
        }
        assertThatThrownBy(() -> breaker.call(() -> "never runs", ex -> true, "busy"))
                .isInstanceOf(CircuitOpenException.class)
                .hasMessage("busy");
    }

    private void openIt() {
        for (int i = 0; i < 3; i++) {
            breaker.recordFailure();
        }
        assertThat(breaker.isOpen()).isTrue();
    }
}
