package dev.bubbafancybusiness.skyarc.command;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.manager.EnchantManager;
import dev.bubbafancybusiness.skyarc.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;
import java.util.Optional;

/**
 * Admin command for giving enchant-related items and listing enchants.
 *
 * New /enchant give examined signature:
 *   /enchant give [player] examined <tier> <id> <level> [amount] [success-rate]
 *
 * - player is optional; if omitted and sender is a player, target = sender.
 * - success-rate accepts "15" (percent) or "0.15" (fraction). Values >1 are treated as percent.
 * - success-rate will be rounded to a whole percent (no decimals) per project policy.
 */
public class EnchantCommand implements CommandExecutor {

    private final SkyArcEnchants plugin;
    private final EnchantManager manager;

    public EnchantCommand(SkyArcEnchants plugin) {
        this.plugin = plugin;
        this.manager = plugin.getEnchantManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("skyarc.admin")) {
            sender.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("no-permission", "&cYou don't have permission to do that.")));
            return true;
        }

        if (args == null || args.length == 0) {
            sender.sendMessage(ColorUtil.color("&eUsage: /enchant list | /enchant give [player] <type> <args>"));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        try {
            if (sub.equals("list")) {
                sender.sendMessage(ColorUtil.color("&6Available SkyArc enchants:"));
                for (EnchantManager.EnchantDefinition d : manager.getAll()) {
                    sender.sendMessage(ColorUtil.color(" - &e" + d.getId() + " &7(" + d.getDisplayName() + ")"));
                }
                return true;
            }

            if (sub.equals("give")) {
                if (args.length < 2) {
                    sender.sendMessage(ColorUtil.color("&cUsage: /enchant give [player] <type> <args>"));
                    return true;
                }

                // Determine whether args[1] is a player name.
                Player target = null;
                int typeIndex = 1;
                if (args.length >= 2) {
                    Player maybe = Bukkit.getPlayerExact(args[1]);
                    if (maybe != null) {
                        target = maybe;
                        typeIndex = 2;
                    }
                }

                // If no explicit target and sender is player, target = sender
                if (target == null && sender instanceof Player) target = (Player) sender;

                if (typeIndex >= args.length) {
                    sender.sendMessage(ColorUtil.color("&cUsage: /enchant give [player] <type> <args>"));
                    return true;
                }

                String type = args[typeIndex].toLowerCase(Locale.ROOT);
                String[] rest = slice(args, typeIndex + 1);
                return handleGive(sender, target, type, rest);
            }

            // legacy direct subcommands support (optional)
            sender.sendMessage(ColorUtil.color("&cUnknown subcommand. Usage: /enchant list | /enchant give [player] <type> <args>"));
            return true;
        } catch (NumberFormatException ex) {
            sender.sendMessage(ColorUtil.color("&cInvalid number format."));
            return true;
        } catch (Exception ex) {
            sender.sendMessage(ColorUtil.color("&cAn error occurred. Check server logs."));
            plugin.getLogger().warning("EnchantCommand error: " + ex.getMessage());
            return true;
        }
    }

    /**
     * Handle 'give' types.
     * Supported 'examined' signature implemented below.
     */
    private boolean handleGive(CommandSender sender, Player target, String type, String[] rest) {
        if (target == null) {
            sender.sendMessage(ColorUtil.color("&cYou must specify a player when running this command from console."));
            return true;
        }

        switch (type) {
            case "unexamined": {
                if (rest.length < 1) { sender.sendMessage(ColorUtil.color("&cUsage: /enchant give [player] unexamined <tier> [amount]")); return true; }
                String tier = rest[0];
                int amt = rest.length >= 2 ? Math.max(1, Integer.parseInt(rest[1])) : 1;
                ItemStack stack = manager.createUnexaminedGem(tier);
                if (stack == null) { sender.sendMessage(ColorUtil.color("&cFailed to create unexamined gem for tier: " + tier)); return true; }
                stack.setAmount(amt);
                target.getInventory().addItem(stack);
                String msg = plugin.getMessagesConfig().getString("given-gem", "&aGave {amount}x unexamined {tier} gem to {player}.");
                msg = msg.replace("{amount}", String.valueOf(amt)).replace("{tier}", tier).replace("{player}", target.getName());
                sender.sendMessage(ColorUtil.color(msg));
                return true;
            }

            case "examined": {
                // New requested signature:
                // /enchant give [player] examined <tier> <id> <level> [amount] [success-rate]
                if (rest.length < 3) {
                    sender.sendMessage(ColorUtil.color("&cUsage: /enchant give [player] examined <tier> <id> <level> [amount] [success-rate]"));
                    return true;
                }

                String tier = rest[0];
                String id = rest[1];
                int level = Integer.parseInt(rest[2]);

                int amount = 1;
                if (rest.length >= 4) {
                    amount = Math.max(1, Integer.parseInt(rest[3]));
                }

                double chance;
                if (rest.length >= 5) {
                    double raw = Double.parseDouble(rest[4]);
                    if (raw > 1.0) raw = raw / 100.0;
                    int pct = (int) Math.round(raw * 100.0);         // enforce whole-percent policy
                    pct = Math.max(0, Math.min(100, pct));
                    chance = ((double) pct) / 100.0;
                } else {
                    // fallback to definition default (rounded to whole percent)
                    Optional<EnchantManager.EnchantDefinition> defOpt = manager.getEnchant(id);
                    if (defOpt.isPresent()) {
                        double base = defOpt.get().getChanceFor(Math.max(1, Math.min(defOpt.get().getMaxLevel(), level)));
                        int pct = (int) Math.round(base * 100.0);
                        chance = ((double) pct) / 100.0;
                    } else {
                        chance = 0.0;
                    }
                }

                if (manager.getEnchant(id).isEmpty()) {
                    sender.sendMessage(ColorUtil.color("&cEnchant id not found: " + id));
                    return true;
                }

                for (int i = 0; i < amount; i++) {
                    ItemStack gem = manager.createExaminedGem(id, tier, level, chance);
                    if (gem == null) {
                        sender.sendMessage(ColorUtil.color("&cFailed to create examined gem for " + id));
                        return true;
                    }
                    target.getInventory().addItem(gem);
                }

                sender.sendMessage(ColorUtil.color("&aGave " + amount + "x examined gem for " + id + " to " + target.getName() + "."));
                return true;
            }

            case "dust": {
                if (rest.length < 1) { sender.sendMessage(ColorUtil.color("&cUsage: /enchant give [player] dust <tier> [amount]")); return true; }
                String tier = rest[0];
                int amt = rest.length >= 2 ? Math.max(1, Integer.parseInt(rest[1])) : 1;
                double rate = 0.01;
                try {
                    var cfg = plugin.getEnchantConfig();
                    if (cfg != null && cfg.isConfigurationSection("dust.tiers." + tier)) {
                        double raw = cfg.getDouble("dust.tiers." + tier + ".boost-per-item", rate);
                        if (raw > 1.0) raw = raw / 100.0;
                        int pct = (int) Math.round(raw * 100.0);
                        pct = Math.max(1, Math.min(3, pct)); // clamp to 1-3%
                        rate = ((double) pct) / 100.0;
                    }
                } catch (Throwable ignored) {}
                ItemStack dust = manager.createDustItem(tier, rate, amt);
                if (dust == null) { sender.sendMessage(ColorUtil.color("&cFailed to create dust for tier: " + tier)); return true; }
                target.getInventory().addItem(dust);
                String msg = plugin.getMessagesConfig().getString("given-dust", "&aGave {amount}x {tier} dust (+{rate}% per item) to {player}.");
                msg = msg.replace("{amount}", String.valueOf(amt)).replace("{tier}", tier).replace("{rate}", String.valueOf((int)Math.round(rate*100.0))).replace("{player}", target.getName());
                sender.sendMessage(ColorUtil.color(msg));
                return true;
            }

            default:
                sender.sendMessage(ColorUtil.color("&cUnknown give type: " + type + ". Supported: unexamined, examined, dust"));
                return true;
        }
    }

    // small helper to slice an array
    private static String[] slice(String[] arr, int start) {
        if (arr == null) return new String[0];
        if (start >= arr.length) return new String[0];
        String[] out = new String[arr.length - start];
        System.arraycopy(arr, start, out, 0, out.length);
        return out;
    }
}