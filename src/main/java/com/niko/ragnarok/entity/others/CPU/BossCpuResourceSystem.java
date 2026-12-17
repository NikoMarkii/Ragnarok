package com.niko.ragnarok.entity.others.CPU;

import java.util.EnumMap;
import java.util.Map;

/** Generic stamina, mana, boost and action-cooldown storage for boss adapters. */
public final class BossCpuResourceSystem {
    public enum Cooldown { ATTACK, EVADE, BACKSTEP, RANGED, SPECIAL }

    private final int capacity;
    private int current;
    private boolean recoveryRequired;
    private final Map<Cooldown, Integer> cooldowns = new EnumMap<>(Cooldown.class);

    public BossCpuResourceSystem(int capacity) {
        this.capacity = Math.max(1, capacity);
        this.current = this.capacity;
        for (Cooldown cooldown : Cooldown.values()) cooldowns.put(cooldown, 0);
    }

    public int current() { return current; }
    public int capacity() { return capacity; }
    public double fraction() { return current / (double) capacity; }
    public boolean recoveryRequired() { return recoveryRequired; }

    public boolean spend(int amount) {
        int cost = Math.max(0, amount);
        if (current < cost) return false;
        current -= cost;
        if (current == 0) recoveryRequired = true;
        return true;
    }

    public void restore(int amount) {
        current = Math.min(capacity, current + Math.max(0, amount));
    }

    public void regenerate(int amount) {
        if (!recoveryRequired) restore(amount);
    }

    public void beginRecovery() { recoveryRequired = true; }

    public void refill() {
        current = capacity;
        recoveryRequired = false;
    }

    public void setCurrent(int value, boolean requiresRecovery) {
        current = Math.max(0, Math.min(capacity, value));
        recoveryRequired = requiresRecovery || current == 0;
    }

    public void tickCooldowns() {
        cooldowns.replaceAll((key, value) -> Math.max(0, value - 1));
    }

    public int cooldown(Cooldown cooldown) { return cooldowns.get(cooldown); }
    public boolean ready(Cooldown cooldown) { return cooldown(cooldown) <= 0; }
    public void setCooldown(Cooldown cooldown, int ticks) {
        cooldowns.put(cooldown, Math.max(0, ticks));
    }
}
