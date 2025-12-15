package dev.bubbafancybusiness.skyarc.command;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.manager.EnchantManager;
import dev.bubbafancybusiness.skyarc.util.ColorUtil;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Set;

/**
 * Small debug command: /skyarc inspect | /skyarc give <id>
 */
public class SkyArcDebugCommand implements CommandExecutor {

    private final SkyArcEnchants plugin;
    private final EnchantManager enchantManager;

    public SkyArcDebugCommand(SkyArcEnchants plugin) {
        this.plugin = plugin;
        this.enchantManager = plugin.getEnchantManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }
        Player p = (Player) sender;

        if (args.length == 0) {
            p.sendMessage(ColorUtil.color("&eUsage: /skyarc inspect | /skyarc give <id>"));
            return true;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("inspect")) {
            ItemStack held = p.getInventory().getItemInMainHand();
            if (held == null || !held.hasItemMeta()) {
                p.sendMessage(ColorUtil.color("&cHold an item to inspect."));
                return true;
            }
            ItemMeta meta = held.getItemMeta();
            p.sendMessage(ColorUtil.color("&6Inspecting held item..."));
            if (meta.hasLore()) {
                p.sendMessage(ColorUtil.color("&eLore:"));
                for (String l : meta.getLore()) p.sendMessage(ColorUtil.color("  &7" + l));
            } else {
                p.sendMessage(ColorUtil.color("&7No lore."));
            }
            // print any skyarc_enchant_<id> keys
            boolean found = false;
            Set<NamespacedKey> keys = meta.getPersistentDataContainer().getKeys();
            for (NamespacedKey nk : keys) {
                String rawKey = nk.getKey();
                if (rawKey != null && rawKey.startsWith("skyarc_enchant_")) {
                    Integer level = meta.getPersistentDataContainer().get(nk, PersistentDataType.INTEGER);
                    p.sendMessage(ColorUtil.color("&aPDC: " + rawKey + " = " + (level == null ? "?" : level)));
                    found = true;
                }
            }
            if (!found) p.sendMessage(ColorUtil.color("&cNo SkyArc enchant PDC keys found on this item."));
            return true;
        }

        if (sub.equals("give") && args.length >= 2) {
            String id = args[1];
            if (enchantManager.getEnchant(id).isEmpty()) {
                p.sendMessage(ColorUtil.color("&cEnchant id '" + id + "' not found in enchants.yml"));
                return true;
            }
            ItemStack gem = enchantManager.createExaminedGem(id, "stone", 1, 0.5);
            if (gem == null) {
                p.sendMessage(ColorUtil.color("&cFailed to create examined gem for " + id));
                return true;
            }
            p.getInventory().addItem(gem);
            p.sendMessage(ColorUtil.color("&aGave examined gem for " + id));
            return true;
        }

        p.sendMessage(ColorUtil.color("&cUnknown subcommand. Usage: /skyarc inspect | /skyarc give <id>"));
        return true;
    }
}