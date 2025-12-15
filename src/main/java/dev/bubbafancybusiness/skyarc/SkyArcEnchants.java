package dev.bubbafancybusiness.skyarc;

import dev.bubbafancybusiness.skyarc.hook.SkyArcFarmingHook;
import dev.bubbafancybusiness.skyarc.command.EnchantCommand;
import dev.bubbafancybusiness.skyarc.command.ForgeCommand;
import dev.bubbafancybusiness.skyarc.command.SkyArcDebugCommand;
import dev.bubbafancybusiness.skyarc.command.TinkererCommand;
import dev.bubbafancybusiness.skyarc.listener.BreakListener;
import dev.bubbafancybusiness.skyarc.listener.EnchantEffectsListener;
import dev.bubbafancybusiness.skyarc.listener.PreventPlantListener;
import dev.bubbafancybusiness.skyarc.listener.TinkererResolveListener;
import dev.bubbafancybusiness.skyarc.manager.EnchantManager;
import dev.bubbafancybusiness.skyarc.manager.GUIManager;
import org.bukkit.command.Command;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.logging.Level;

/**
 * Main plugin class. Loads config resources, constructs managers and registers commands/listeners.
 * Also manages a central SkyArcFarmingHook that will be initialized when the SkyArcFarming plugin is present.
 */
public class SkyArcEnchants extends JavaPlugin {

    private FileConfiguration guiConfig;
    private FileConfiguration enchantConfig;
    private FileConfiguration messagesConfig;

    private EnchantManager enchantManager;
    private GUIManager guiManager;

    // central SkyArcFarming hook (may be null until SAF is present)
    private SkyArcFarmingHook safHook;

    @Override
    public void onEnable() {
        // Save default resources if missing
        saveResourceIfMissing("guis.yml");
        saveResourceIfMissing("enchants.yml");
        saveResourceIfMissing("messages.yml");
        saveResourceIfMissing("plugin.yml");

        loadConfigs();

        // Construct managers BEFORE registering commands/listeners
        this.enchantManager = new EnchantManager(this);
        this.guiManager = new GUIManager(this);

        // Register listeners
        getServer().getPluginManager().registerEvents(guiManager, this);
        getServer().getPluginManager().registerEvents(new EnchantEffectsListener(this), this);
        getServer().getPluginManager().registerEvents(new BreakListener(this), this);
        getServer().getPluginManager().registerEvents(new TinkererResolveListener(this), this);

        // Register PreventPlantListener to block planting of Arcane Harvest drops
        getServer().getPluginManager().registerEvents(new PreventPlantListener(this), this);

        // Register commands (will warn if missing from plugin.yml)
        registerCommand("tinkerer", new TinkererCommand(this, guiManager));
        registerCommand("forge", new ForgeCommand(this, guiManager));
        registerCommand("enchant", new EnchantCommand(this));
        registerCommand("skyarc", new SkyArcDebugCommand(this));

        // Try to initialize SAF hook now (may be present already)
        initSafHook();

        // Also listen for PluginEnable so we pick up SkyArcFarming if it.enable()'d after us
        getServer().getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onPluginEnable(PluginEnableEvent ev) {
                if ("SkyArcFarming".equalsIgnoreCase(ev.getPlugin().getName())) {
                    initSafHook();
                }
            }
        }, this);

        // Log registered commands (for debugging)
        getLogger().info("Registered commands according to plugin.yml:");
        if (getDescription().getCommands() != null) {
            for (String name : getDescription().getCommands().keySet()) {
                Command cmd = getCommand(name);
                getLogger().info(" - " + name + " -> " + (cmd == null ? "NOT-FOUND" : "registered"));
            }
        } else {
            getLogger().info(" - (no commands declared in plugin.yml)");
        }

        getLogger().info("SkyArcEnchants enabled.");
    }

    private void initSafHook() {
        try {
            SkyArcFarmingHook hook = SkyArcFarmingHook.createIfPresent();
            if (hook != null && hook.isAvailable()) {
                this.safHook = hook;
                getLogger().info("SkyArcFarming detected — integration enabled.");
            } else {
                getLogger().info("SkyArcFarming not detected (integration disabled).");
            }
        } catch (Throwable t) {
            getLogger().warning("Failed to initialize SkyArcFarming hook: " + t.getMessage());
        }
    }

    public SkyArcFarmingHook getSafHook() { return safHook; }

    @Override
    public void onDisable() {
        getLogger().info("SkyArcEnchants disabled.");
    }

    private void saveResourceIfMissing(String resourcePath) {
        File f = new File(getDataFolder(), resourcePath);
        if (!f.exists()) {
            try {
                saveResource(resourcePath, false);
            } catch (IllegalArgumentException ex) {
                // resource not bundled; ignore
            }
        }
    }

    private void loadConfigs() {
        try {
            File guiFile = new File(getDataFolder(), "guis.yml");
            guiConfig = YamlConfiguration.loadConfiguration(guiFile);

            File enchFile = new File(getDataFolder(), "enchants.yml");
            enchantConfig = YamlConfiguration.loadConfiguration(enchFile);

            File msgFile = new File(getDataFolder(), "messages.yml");
            messagesConfig = YamlConfiguration.loadConfiguration(msgFile);
        } catch (Exception ex) {
            getLogger().log(Level.SEVERE, "Failed loading configs", ex);
        }
    }

    private void registerCommand(String name, org.bukkit.command.CommandExecutor executor) {
        if (name == null || name.isBlank()) return;
        if (getCommand(name) == null) {
            getLogger().warning("Command '" + name + "' is not defined in plugin.yml — it will not be available. Add it to plugin.yml or correct the name.");
            return;
        }
        getCommand(name).setExecutor(executor);
        getLogger().info("Registered command: " + name);
    }

    public FileConfiguration getGuiConfig() { return guiConfig; }
    public FileConfiguration getEnchantConfig() { return enchantConfig; }
    public FileConfiguration getMessagesConfig() { return messagesConfig; }

    public EnchantManager getEnchantManager() { return enchantManager; }
    public GUIManager getGuiManager() { return guiManager; }
}