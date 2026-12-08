package ru.rytiniu;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.UUID;
import org.bukkit.Bukkit;

/**
 * VaultUnlocked (net.milkbowl.vault2.economy.Economy) через рефлексию —
 * чтобы не падать, если API другой или плагина нет.
 * Валюта: chaily_coins.
 */
public final class EconomyHook {
    private static final String CURRENCY = "chaily_coins";
    private final Object economy;
    private final Method balanceMethod;
    private final Method balanceFormattedMethod;

    public EconomyHook() {
        Object provider = null;
        Method balance = null;
        Method formatted = null;
        try {
            Class<?> economyClass = Class.forName("net.milkbowl.vault2.economy.Economy");
            var registration = Bukkit.getServicesManager().getRegistration(economyClass);
            if (registration != null) {
                provider = registration.getProvider();
                for (Method m : economyClass.getMethods()) {
                    if (m.getName().equals("balance") && m.getParameterCount() == 2
                            && m.getParameterTypes()[0] == String.class
                            && m.getParameterTypes()[1] == UUID.class) {
                        balance = m;
                    }
                    if (m.getName().equals("balanceFormatted") && m.getParameterCount() == 2
                            && m.getParameterTypes()[0] == String.class
                            && m.getParameterTypes()[1] == UUID.class) {
                        formatted = m;
                    }
                }
            }
        } catch (Throwable ignored) {}
        this.economy = provider;
        this.balanceMethod = balance;
        this.balanceFormattedMethod = formatted;
    }

    public boolean isAvailable() { return economy != null && balanceMethod != null; }

    public String balanceString(UUID playerId, boolean formatted) {
        if (!isAvailable()) return "0";
        try {
            Method m = formatted && balanceFormattedMethod != null ? balanceFormattedMethod : balanceMethod;
            Object result = m.invoke(economy, CURRENCY, playerId);
            return result == null ? "0" : result.toString();
        } catch (Throwable t) {
            return "0";
        }
    }

    public BigDecimal balance(UUID playerId) {
        if (!isAvailable()) return BigDecimal.ZERO;
        try {
            Object result = balanceMethod.invoke(economy, CURRENCY, playerId);
            return result instanceof BigDecimal bd ? bd : new BigDecimal(result == null ? "0" : result.toString());
        } catch (Throwable t) {
            return BigDecimal.ZERO;
        }
    }
}