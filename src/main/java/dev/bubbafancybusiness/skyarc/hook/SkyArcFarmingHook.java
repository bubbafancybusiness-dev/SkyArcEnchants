package dev.bubbafancybusiness.skyarc.hook;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

/**
 * Reflection wrapper to access SkyArcFarming API (computeDropsForHarvest, seedFor) safely.
 * Returns empty lists / null if API unavailable.
 */
public final class SkyArcFarmingHook {

    private final Object apiInstance;
    private final Method computeDropsMethod;
    private final Method seedForMethod;

    private SkyArcFarmingHook(Object apiInstance, Method computeDropsMethod, Method seedForMethod) {
        this.apiInstance = apiInstance;
        this.computeDropsMethod = computeDropsMethod;
        this.seedForMethod = seedForMethod;
    }

    /**
     * Attempts to locate SkyArcFarming plugin and its API. Returns null if not found.
     */
    public static SkyArcFarmingHook createIfPresent() {
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("SkyArcFarming");
            if (p == null) return null;
            Method apiAccessor = null;
            for (String name : new String[] {"getApi", "getSkyArcFarmingAPI", "getAPI"}) {
                try {
                    apiAccessor = p.getClass().getMethod(name);
                    if (apiAccessor != null) break;
                } catch (NoSuchMethodException ignored) {}
            }
            if (apiAccessor == null) return null;
            Object api = apiAccessor.invoke(p);
            if (api == null) return null;
            Method compute = null;
            Method seed = null;
            for (Method m : api.getClass().getMethods()) {
                if (m.getName().equals("computeDropsForHarvest") &&
                    m.getParameterCount() == 2 &&
                    m.getParameterTypes()[0] == Material.class &&
                    m.getParameterTypes()[1] == int.class) {
                    compute = m;
                }
                if (m.getName().equals("seedFor") &&
                    m.getParameterCount() == 1 &&
                    m.getParameterTypes()[0] == Material.class) {
                    seed = m;
                }
            }
            if (compute == null) return null;
            return new SkyArcFarmingHook(api, compute, seed);
        } catch (Throwable t) {
            Bukkit.getLogger().warning("SkyArcEnchants: SkyArcFarmingHook init failed: " + t.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public List<ItemStack> computeDropsForHarvest(Material crop, int multiplier) {
        if (apiInstance == null || computeDropsMethod == null) return Collections.emptyList();
        try {
            Object res = computeDropsMethod.invoke(apiInstance, crop, multiplier);
            if (res instanceof List) return (List<ItemStack>) res;
        } catch (Throwable ignored) {}
        return Collections.emptyList();
    }

    public ItemStack seedFor(Material crop) {
        if (apiInstance == null || seedForMethod == null) return null;
        try {
            Object res = seedForMethod.invoke(apiInstance, crop);
            if (res instanceof ItemStack) return (ItemStack) res;
        } catch (Throwable ignored) {}
        return null;
    }

    public boolean isAvailable() { return apiInstance != null && computeDropsMethod != null; }
}