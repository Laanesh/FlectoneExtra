package io.github.laanesh.flectoneaddons.service;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class Cooldowns {
    private final ConcurrentHashMap<UUID, Long> next = new ConcurrentHashMap<>();
    public long remaining(UUID id, long ticks, long now) {
        if (ticks <= 0) return 0;
        long duration = Math.min(ticks, 72_000L) * 50_000_000L;
        AtomicLong remaining = new AtomicLong();
        next.compute(id, (key, end) -> {
            if (end != null && end - now > 0) {
                remaining.set((end - now + 999_999_999L) / 1_000_000_000L);
                return end;
            }
            return now + duration;
        });
        return remaining.get();
    }
    public void forget(UUID id) { next.remove(id); }
    public void clear() { next.clear(); }
}
