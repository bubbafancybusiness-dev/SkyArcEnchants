package dev.bubbafancybusiness.skyarc.command;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.manager.GUIManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /forge — opens the main SkyArc Forge GUI for players.
 */
public class ForgeCommand implements CommandExecutor {

    private final SkyArcEnchants plugin;
    private final GUIManager guiManager;

    public ForgeCommand(SkyArcEnchants plugin, GUIManager guiManager) {
        this.plugin = plugin;
        this.guiManager = guiManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }
        Player p = (Player) sender;
        // schedule next tick for safety
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                p.openInventory(guiManager.createMainGUI());
            } catch (Throwable t) {
                p.sendMessage("Failed to open Forge GUI. See server logs.");
                plugin.getLogger().warning("Failed to open Main GUI for " + p.getName() + ": " + t.getMessage());
            }
        });
        return true;
    }
}