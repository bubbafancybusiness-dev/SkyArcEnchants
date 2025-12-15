package dev.bubbafancybusiness.skyarc.listener;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.util.TinkererUtils;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Resolves tinkerer placeholders when a player right-clicks them in-hand (outside GUI).
 */
public class TinkererResolveListener implements Listener {

    private final SkyArcEnchants plugin;
    private final org.bukkit.NamespacedKey tinkererTierKey;

    public TinkererResolveListener(SkyArcEnchants plugin) {
        this.plugin = plugin;
        this.tinkererTierKey = new org.bukkit.NamespacedKey(plugin, "skyarc_tinkerer_tier");
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent e) {
        // We only care about right-click with main hand
        if (e.getHand() != EquipmentSlot.HAND) return;
        switch (e.getAction()) {
            case RIGHT_CLICK_AIR:
            case RIGHT_CLICK_BLOCK:
                break;
            default:
                return;
        }

        ItemStack hand = e.getPlayer().getInventory().getItemInMainHand();
        if (hand == null || !hand.hasItemMeta()) return;
        var meta = hand.getItemMeta();
        if (meta == null) return;
        var pdc = meta.getPersistentDataContainer();
        if (!pdc.has(tinkererTierKey, org.bukkit.persistence.PersistentDataType.STRING)) return;

        String tier = pdc.get(tinkererTierKey, org.bukkit.persistence.PersistentDataType.STRING);
        // consume one placeholder
        int amount = hand.getAmount();
        if (amount <= 1) e.getPlayer().getInventory().setItemInMainHand(null);
        else {
            ItemStack copy = hand.clone();
            copy.setAmount(amount - 1);
            e.getPlayer().getInventory().setItemInMainHand(copy);
        }
        // resolve
        TinkererUtils.resolvePlaceholder(plugin, e.getPlayer(), tier);
        e.setCancelled(true);
    }
}