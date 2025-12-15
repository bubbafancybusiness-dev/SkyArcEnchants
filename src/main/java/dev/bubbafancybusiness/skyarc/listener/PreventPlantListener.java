package dev.bubbafancybusiness.skyarc.listener;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.util.ColorUtil;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * Prevent planting/placing of items marked as unplantable by SkyArcEnchants.
 */
public class PreventPlantListener implements Listener {

    private final SkyArcEnchants plugin;
    private final NamespacedKey unplantableKey;

    public PreventPlantListener(SkyArcEnchants plugin) {
        this.plugin = plugin;
        this.unplantableKey = new NamespacedKey(plugin, "skyarc_unplantable");
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent e) {
        // only care about main hand right-click block (seed planting)
        if (e.getHand() != EquipmentSlot.HAND) return;
        switch (e.getAction()) {
            case RIGHT_CLICK_BLOCK:
            case RIGHT_CLICK_AIR:
                break;
            default:
                return;
        }
        Player player = e.getPlayer();
        if (player == null) return;
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null || !hand.hasItemMeta()) return;
        var meta = hand.getItemMeta();
        if (meta == null) return;
        if (!meta.getPersistentDataContainer().has(unplantableKey, PersistentDataType.STRING)) return;

        // cancel planting/placement action
        e.setCancelled(true);
        player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("not-replantable", "&cThis item cannot be planted.")));
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        ItemStack item = e.getItemInHand();
        if (item == null || !item.hasItemMeta()) return;
        var meta = item.getItemMeta();
        if (meta == null) return;
        if (meta.getPersistentDataContainer().has(unplantableKey, PersistentDataType.STRING)) {
            e.setCancelled(true);
            Player p = e.getPlayer();
            p.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("not-replantable", "&cThis item cannot be planted.")));
        }
    }
}