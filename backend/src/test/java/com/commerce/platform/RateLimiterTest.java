package com.commerce.platform;

import com.commerce.platform.shared.ratelimit.RateLimiter;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

    private final AtomicLong clock = new AtomicLong(1_000_000);
    private final RateLimiter limiter = new RateLimiter(clock::get, 1000);

    @Test
    void allowsUpToTheLimitThenBlocksWithARetryAfter() {
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("k", 3, 60).allowed()).isTrue();
        }
        RateLimiter.Decision blocked = limiter.tryAcquire("k", 3, 60);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfterSeconds()).isBetween(1L, 60L);
    }

    @Test
    void theWindowResetsAfterItsLength() {
        for (int i = 0; i < 3; i++) {
            limiter.tryAcquire("k", 3, 60);
        }
        assertThat(limiter.tryAcquire("k", 3, 60).allowed()).isFalse();
        clock.addAndGet(60_000);
        assertThat(limiter.tryAcquire("k", 3, 60).allowed()).isTrue();
    }

    @Test
    void keysAreIndependent() {
        for (int i = 0; i < 3; i++) {
            limiter.tryAcquire("a", 3, 60);
        }
        assertThat(limiter.tryAcquire("a", 3, 60).allowed()).isFalse();
        assertThat(limiter.tryAcquire("b", 3, 60).allowed()).isTrue();
    }

    @Test
    void expiredWindowsAreSweptAndAFullTableFailsOpen() {
        RateLimiter small = new RateLimiter(clock::get, 2);
        small.tryAcquire("a", 1, 60);
        small.tryAcquire("b", 1, 60);
        assertThat(small.tryAcquire("c", 1, 60).allowed()).isTrue();  // dolu ve süresi geçmiş kayıt yok: izin verilir
        assertThat(small.size()).isEqualTo(2);
        clock.addAndGet(61_000);
        small.sweep();
        assertThat(small.size()).isZero();
    }

    @Test
    void concurrentCallersNeverExceedTheLimit() throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        java.util.List<java.util.concurrent.Future<Boolean>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < 200; i++) {
            futures.add(pool.submit(() -> limiter.tryAcquire("shared", 50, 60).allowed()));
        }
        int allowed = 0;
        for (java.util.concurrent.Future<Boolean> f : futures) {
            allowed += f.get() ? 1 : 0;
        }
        pool.shutdown();
        assertThat(allowed).isEqualTo(50);
    }
}
