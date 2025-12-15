package dev.bubbafancybusiness.skyarc.util;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.manager.EnchantManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

/**
 * Helper to resolve tinkerer placeholders into dust / failed-dust.
 *
 * Dust rates are discrete integer percentages (1%, 2%, 3%) — no decimals.
 */
public final class TinkererUtils {

    private TinkererUtils() {}

    /**
     * Resolve a placeholder tier into dust or failed dust for the given player.
     * Returns true if resolved successfully (dust or failed-dust given).
     */
    public static boolean resolvePlaceholder(SkyArcEnchants plugin, Player player, String tier) {
        if (plugin == null || player == null) return false;
        EnchantManager em = plugin.getEnchantManager();
        if (em == null) return false;

        double successChance = plugin.getGuiConfig().getDouble("settings.tinkerer.result-success-chance", 0.80);
        double minRate = plugin.getGuiConfig().getDouble("settings.tinkerer.min-rate", 0.01);
        double maxRate = plugin.getGuiConfig().getDouble("settings.tinkerer.max-rate", 0.03);

        // Convert configured min/max to integer percent range and clamp to 1..3
        int minPct = Math.max(1, (int) Math.ceil(minRate * 100.0));
        int maxPct = Math.min(3, (int) Math.floor(maxRate * 100.0));
        if (minPct > maxPct) minPct = maxPct = Math.max(1, Math.min(3, minPct));

        // Choose integer percent rate (1,2,or3) uniformly in range
        int chosenPct;
        if (minPct == maxPct) chosenPct = minPct;
        else chosenPct = minPct + (int) (Math.random() * (maxPct - minPct + 1));

        boolean success = Math.random() < successChance;
        if (success) {
            double rate = ((double) chosenPct) / 100.0; // e.g., 0.01, 0.02, 0.03
            ItemStack dust = em.createDustItem((tier == null || tier.isBlank()) ? "stone" : tier, rate, 1);
            if (dust != null) {
                Map<Integer, ItemStack> left = player.getInventory().addItem(dust);
                if (!left.isEmpty()) left.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
                player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("tinkerer.success", "&aTinkering succeeded! You received dust.")));
                return true;
            } else {
                player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("tinkerer.error", "&cCould not create dust item.")));
                return false;
            }
        } else {
            Material failMat = Material.matchMaterial(plugin.getGuiConfig().getString("settings.tinkerer.failed-material", "RED_STAINED_GLASS_PANE"));
            String failName = plugin.getGuiConfig().getString("settings.tinkerer.failed-name", "&cFailed Dust");
            ItemStack fail = new ItemStack(failMat == null ? Material.RED_STAINED_GLASS_PANE : failMat);
            var fm = fail.getItemMeta();
            if (fm != null) fm.setDisplayName(ColorUtil.color(failName));
            fail.setItemMeta(fm);
            Map<Integer, ItemStack> left = player.getInventory().addItem(fail);
            if (!left.isEmpty()) left.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
            player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("tinkerer.failed", "&cTinkering failed; you received a failed dust.")));
            return true;
        }
    }
}