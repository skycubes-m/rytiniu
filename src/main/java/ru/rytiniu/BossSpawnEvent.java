package ru.rytiniu;

import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public final class BossSpawnEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final LivingEntity boss;
    private final String bossName;
    private final String biome;
    private final SpawnReason reason;
    private final int respawnSeconds;
    private final boolean bossBarEnabled;
    private boolean cancelled;

    public BossSpawnEvent(LivingEntity boss, String bossName, String biome,
                          SpawnReason reason, int respawnSeconds, boolean bossBarEnabled) {
        this.boss = boss;
        this.bossName = bossName;
        this.biome = biome;
        this.reason = reason;
        this.respawnSeconds = respawnSeconds;
        this.bossBarEnabled = bossBarEnabled;
    }

    public LivingEntity getBoss() {
        return boss;
    }

    public String getBossName() {
        return bossName;
    }

    public String getBiome() {
        return biome;
    }

    public SpawnReason getReason() {
        return reason;
    }

    public int getRespawnSeconds() {
        return respawnSeconds;
    }

    public boolean isBossBarEnabled() {
        return bossBarEnabled;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }

    public enum SpawnReason {
        NATURAL,
        MANUAL
    }
}
