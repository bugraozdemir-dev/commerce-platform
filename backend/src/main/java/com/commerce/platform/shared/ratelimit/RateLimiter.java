package com.commerce.platform.shared.ratelimit;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** Anahtar başına sabit pencere sayacı (bellekte). Saf ve test edilebilir: saat dışarıdan verilir. */
public final class RateLimiter {

    public record Decision(boolean allowed, long retryAfterSeconds) {}

    private static final class Window {
        volatile long start;
        volatile long lengthMs;
        volatile int count;

        Window(long start, long lengthMs) {
            this.start = start;
            this.lengthMs = lengthMs;
        }
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final LongSupplier nowMillis;
    private final int maxEntries;

    public RateLimiter(LongSupplier nowMillis, int maxEntries) {
        this.nowMillis = nowMillis;
        this.maxEntries = maxEntries;
    }

    public Decision tryAcquire(String key, int limit, long windowSeconds) {
        long now = nowMillis.getAsLong();
        long lengthMs = windowSeconds * 1000;
        if (windows.size() >= maxEntries && !windows.containsKey(key)) {
            sweep();
            if (windows.size() >= maxEntries) {
                return new Decision(true, 0); // tablo dolu: hizmeti kapatmamak için izin ver (fail-open)
            }
        }
        Decision[] out = new Decision[1];
        windows.compute(key, (k, w) -> {
            Window window = w;
            if (window == null || now - window.start >= window.lengthMs) {
                window = new Window(now, lengthMs);
            }
            if (window.count < limit) {
                window.count++;
                out[0] = new Decision(true, 0);
            } else {
                out[0] = new Decision(false, Math.max(1, (window.start + window.lengthMs - now + 999) / 1000));
            }
            return window;
        });
        return out[0];
    }

    /** Süresi geçen pencereleri siler. */
    public void sweep() {
        long now = nowMillis.getAsLong();
        windows.entrySet().removeIf(e -> now - e.getValue().start >= e.getValue().lengthMs);
    }

    public int size() {
        return windows.size();
    }
}
