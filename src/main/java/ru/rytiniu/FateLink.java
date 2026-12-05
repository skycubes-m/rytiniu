package ru.rytiniu;

import java.util.UUID;

/** Одна активная связь «Нить Судьбы» между двумя игроками. */
public final class FateLink {
    public final UUID a;
    public final UUID b;
    public final long expiresAt; // System.currentTimeMillis
    public final String world;   // мир, в котором установлена связь (для визуала)
    public final UUID leader;
    public final boolean lasso;

    public FateLink(UUID a, UUID b, long expiresAt, String world) {
        this(a, b, expiresAt, world, null, false);
    }

    public FateLink(UUID a, UUID b, long expiresAt, String world, UUID leader, boolean lasso) {
        // канонический порядок, чтобы equals/поиск был стабильным
        if (a.compareTo(b) <= 0) {
            this.a = a;
            this.b = b;
        } else {
            this.a = b;
            this.b = a;
        }
        this.leader = leader;
        this.lasso = lasso;
        this.expiresAt = expiresAt;
        this.world = world;
    }

    public boolean isExpired() {
        return System.currentTimeMillis() >= expiresAt;
    }

    public UUID other(UUID self) {
        if (self.equals(a)) return b;
        if (self.equals(b)) return a;
        return null;
    }
}