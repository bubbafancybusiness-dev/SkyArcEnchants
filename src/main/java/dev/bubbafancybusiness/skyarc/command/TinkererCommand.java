package dev.bubbafancybusiness.skyarc.command;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.manager.GUIManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Simple command executor that opens the Tinkerer GUI for players.
 * Schedules the openInventory call on the main server thread next tick to avoid
 * client/server race conditions.
 */
public class TinkererCommand implements CommandExecutor {

    private final SkyArcEnchants plugin;
    private final GUIManager guiManager;

    public TinkererCommand(SkyArcEnchants plugin, GUIManager guiManager) {
        this.plugin = plugin;
        this.guiManager = guiManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }

        Player player = (Player) sender;

        // Schedule openInventory on next tick to avoid race issues when run during certain events
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                player.openInventory(guiManager.createTinkererGUI());
            } catch (Throwable t) {
                // Fallback: send message if something goes wrong
                player.sendMessage("Failed to open the Tinkerer GUI. Check server logs.");
                plugin.getLogger().warning("Failed to open Tinkerer GUI for " + player.getName() + ": " + t.getMessage());
            }
        });

        return true;
    }
}