package dev.bubbafancybusiness.skyarc.manager;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.util.ColorUtil;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.util.Locale;
import java.util.Collections;

/**
 * Manages enchant definitions, gem creation/examination, dust creation and application,
 * applying/removing enchants from items, and helpers used by GUIs.
 *
 * NOTE: chance values displayed are whole integers (percent). Internally we store
 * chance as a double derived from an integer percent (e.g. 15 -> 0.15).
 */
public class EnchantManager {

    private final SkyArcEnchants plugin;
    private final NamespacedKey gemKey;
    private final NamespacedKey examinedKey;
    private final NamespacedKey dustTierKey;
    private final NamespacedKey dustRateKey;
    private final Map<String, EnchantDefinition> enchants = new LinkedHashMap<>();

    public EnchantManager(SkyArcEnchants plugin) {
        this.plugin = plugin;
        this.gemKey = new NamespacedKey(plugin, "skyarc_gem_unexamined");
        this.examinedKey = new NamespacedKey(plugin, "skyarc_gem_examined");
        this.dustTierKey = new NamespacedKey(plugin, "skyarc_dust_tier");
        this.dustRateKey = new NamespacedKey(plugin, "skyarc_dust_rate");
        loadEnchants();
    }

    private void loadEnchants() {
        FileConfiguration cfg = plugin.getEnchantConfig();
        if (cfg == null) return;
        ConfigurationSection section = cfg.getConfigurationSection("enchants");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            ConfigurationSection e = section.getConfigurationSection(key);
            if (e == null) continue;
            String id = e.getString("id", key);
            String displayRaw = e.getString("display-name", key);
            String display = ColorUtil.color(displayRaw);
            int maxLevel = e.getInt("max-level", 1);
            Material mat = Material.matchMaterial(e.getString("item.material", "BLAZE_POWDER"));
            Map<Integer, Double> chance = new HashMap<>();
            ConfigurationSection chanceSec = e.getConfigurationSection("chance");
            if (chanceSec != null) {
                for (String lvl : chanceSec.getKeys(false)) {
                    try {
                        // config likely uses decimal (0.15) or percent (15). Read as double and store as fraction.
                        double raw = chanceSec.getDouble(lvl);
                        // if accidentally configured as >1 (e.g., 15), treat as percent
                        if (raw > 1.0) raw = raw / 100.0;
                        // Round to nearest integer percent to enforce whole percentages
                        int pct = (int) Math.round(raw * 100.0);
                        double finalFrac = ((double) pct) / 100.0;
                        chance.put(Integer.parseInt(lvl), finalFrac);
                    } catch (NumberFormatException ex) {
                        plugin.getLogger().log(Level.WARNING, "Invalid chance level: " + lvl);
                    }
                }
            }
            int radius = e.getInt("radius", 3);
            List<String> examinedLoreRaw = e.getStringList("examined-lore");
            List<String> examinedLore = ColorUtil.colorList(examinedLoreRaw);

            List<String> allowedApply = e.getStringList("allowed-apply");
            List<String> normAllowed = new ArrayList<>();
            if (allowedApply != null) {
                for (String s : allowedApply) if (s != null) normAllowed.add(s.trim().toLowerCase(Locale.ROOT));
            }

            String appliedFormatRaw = e.getString("applied-format", "&7{name} {level}");
            String appliedFormat = ColorUtil.color(appliedFormatRaw);

            EnchantDefinition def = new EnchantDefinition(id, display, maxLevel, mat, chance, radius, examinedLore, normAllowed, appliedFormat);
            enchants.put(id, def);
        }
    }

    public Optional<EnchantDefinition> getEnchant(String id) {
        return Optional.ofNullable(enchants.get(id));
    }

    public Collection<EnchantDefinition> getAll() {
        return enchants.values();
    }

    public ItemStack createUnexaminedGem(String tierName) {
        Material mat = Material.BLAZE_POWDER;
        if (!enchants.isEmpty()) {
            mat = enchants.values().iterator().next().getMaterial();
        }
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();

        FileConfiguration cfg = plugin.getEnchantConfig();
        String globalNameTemplate = null;
        List<String> globalLoreTemplate = null;
        if (cfg != null) {
            globalNameTemplate = cfg.getString("unexamined.name", null);
            globalLoreTemplate = cfg.getStringList("unexamined.lore");
        }

        String tierCap = capitalizeTier(tierName);
        String displayFallback = "";

        String displayName;
        if (globalNameTemplate != null && !globalNameTemplate.isBlank()) {
            displayName = globalNameTemplate.replace("{tier}", tierCap).replace("{display}", displayFallback);
            displayName = ColorUtil.color(displayName);
        } else {
            displayName = ColorUtil.color(tierCap + " Unexamined Enchant");
        }
        meta.setDisplayName(displayName);

        List<String> lore = new ArrayList<>();
        if (globalLoreTemplate != null && !globalLoreTemplate.isEmpty()) {
            for (String line : globalLoreTemplate) {
                if (line == null) continue;
                String replaced = line.replace("{tier}", tierCap).replace("{display}", displayFallback);
                lore.add(ColorUtil.color(replaced));
            }
        } else {
            lore.add(ColorUtil.color("&7Unexamined enchant"));
            lore.add(ColorUtil.color("&7Tier: " + tierCap));
            lore.add(ColorUtil.color("&7Examine to reveal a random enchant"));
        }
        meta.setLore(lore);

        meta.getPersistentDataContainer().set(gemKey, PersistentDataType.STRING, "unexamined:" + (tierName == null ? "" : tierName.toLowerCase(Locale.ROOT)));
        item.setItemMeta(meta);
        return item;
    }

    private String capitalizeTier(String tier) {
        if (tier == null) return "";
        if (tier.isBlank()) return tier;
        return tier.substring(0, 1).toUpperCase(Locale.ROOT) + tier.substring(1);
    }

    public ItemStack createDustItem(String tier, double rate, int amount) {
        if (tier == null) return null;
        tier = tier.toLowerCase(Locale.ROOT);
        FileConfiguration cfg = plugin.getEnchantConfig();
        if (cfg == null) return null;
        ConfigurationSection sec = cfg.getConfigurationSection("dust.tiers." + tier);

        Material mat = null;
        String configuredName = null;
        List<String> configuredLore = null;

        if (sec != null) {
            mat = Material.matchMaterial(sec.getString("material", ""));
            configuredName = sec.getString("name", null);
            configuredLore = sec.getStringList("lore");
        }

        if (mat == null) {
            switch (tier) {
                case "stone": mat = Material.GLOWSTONE_DUST; break;
                case "iron": mat = Material.IRON_NUGGET; break;
                case "diamond": mat = Material.DIAMOND; break;
                case "netherite": mat = Material.NETHERITE_SCRAP; break;
                default: return null;
            }
        }

        ItemStack dust = new ItemStack(mat, Math.max(1, amount));
        ItemMeta meta = dust.getItemMeta();

        String tierCapital = tier.substring(0, 1).toUpperCase(Locale.ROOT) + tier.substring(1);
        // Display rate as whole percent (no decimals)
        int percent = (int) Math.round(rate * 100.0);
        String ratePct = percent + "%";
        String amtStr = String.valueOf(Math.max(1, amount));

        String display;
        List<String> lore = new ArrayList<>();
        if (configuredName != null && !configuredName.isBlank()) {
            display = ColorUtil.color(configuredName.replace("{tier}", tierCapital).replace("{rate}", ratePct).replace("{amount}", amtStr));
        } else {
            display = ColorUtil.color(tierCapital + " Dust (+" + percent + "%)");
        }

        if (configuredLore != null && !configuredLore.isEmpty()) {
            for (String l : configuredLore) lore.add(ColorUtil.color(l.replace("{tier}", tierCapital).replace("{rate}", ratePct).replace("{amount}", amtStr)));
        } else {
            lore.add(ColorUtil.color("&7Tier: " + tierCapital));
            lore.add(ColorUtil.color("&7Rate: " + percent + "% per item"));
        }

        meta.setDisplayName(display);
        meta.setLore(lore);
        meta.getPersistentDataContainer().set(dustTierKey, PersistentDataType.STRING, tier);
        meta.getPersistentDataContainer().set(dustRateKey, PersistentDataType.DOUBLE, ((double) percent) / 100.0);
        dust.setItemMeta(meta);
        return dust;
    }

    public boolean isUnexamined(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(gemKey, PersistentDataType.STRING);
    }

    public boolean isExamined(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(examinedKey, PersistentDataType.STRING);
    }

    /**
     * Examine an unexamined gem: pick random enchant, generate level/chance and return an examined gem.
     *
     * This will round the generated chance to a whole percent (no decimals).
     */
    public ItemStack examine(ItemStack unexamined) {
        if (!isUnexamined(unexamined)) return unexamined;
        String data = unexamined.getItemMeta().getPersistentDataContainer().get(gemKey, PersistentDataType.STRING);
        if (data == null) return unexamined;
        String[] parts = data.split(":", 2);
        String tier = parts.length > 1 ? parts[1] : "";

        if (enchants.isEmpty()) return unexamined;
        List<EnchantDefinition> defs = new ArrayList<>(enchants.values());
        EnchantDefinition def = defs.get(ThreadLocalRandom.current().nextInt(defs.size()));

        int level = ThreadLocalRandom.current().nextInt(1, def.getMaxLevel() + 1);
        double baseChance = def.getChanceFor(level);

        // small variation allowed but we will round to nearest integer percent
        double variation = (ThreadLocalRandom.current().nextDouble() * 0.2) - 0.1;
        double rawFinal = Math.min(1.0, Math.max(0.0, baseChance + variation));
        int percent = (int) Math.round(rawFinal * 100.0);
        double finalChance = ((double) percent) / 100.0;

        ItemStack result = new ItemStack(def.getMaterial());
        ItemMeta meta = result.getItemMeta();
        meta.setDisplayName(ColorUtil.color(def.getDisplayName() + " (" + (tier.isBlank() ? "unknown" : tier) + ")"));

        List<String> lore = new ArrayList<>();
        for (String line : def.getExaminedLore()) {
            String replaced = line.replace("{name}", def.getDisplayName())
                    .replace("{level}", String.valueOf(level))
                    .replace("{chance}", String.valueOf(percent)); // config usually contains "%", so keep it integer
            lore.add(ColorUtil.color(replaced));
        }
        meta.setLore(lore);

        // store finalChance (rounded) as fractional value string in PDC
        meta.getPersistentDataContainer().set(examinedKey, PersistentDataType.STRING,
                def.getId() + ":" + (tier == null ? "" : tier) + ":" + level + ":" + finalChance);
        result.setItemMeta(meta);
        return result;
    }

    public Optional<ExaminedInfo> parseExamined(ItemStack item) {
        if (!isExamined(item)) return Optional.empty();
        String data = item.getItemMeta().getPersistentDataContainer().get(examinedKey, PersistentDataType.STRING);
        if (data == null) return Optional.empty();
        String[] p = data.split(":");
        if (p.length < 4) return Optional.empty();
        String id = p[0];
        String tier = p[1];
        int level = Integer.parseInt(p[2]);
        double chance = Double.parseDouble(p[3]); // will be whole-percent fraction (e.g. 0.15)
        return Optional.of(new ExaminedInfo(id, tier, level, chance));
    }

    public boolean canApplyEnchant(ItemStack gear, String enchantId, String gemTier) {
        if (gear == null || enchantId == null) return false;
        EnchantDefinition def = enchants.get(enchantId);
        if (def == null) return false;

        if (gemTier != null && !gemTier.isBlank()) {
            if (!materialMatchesTier(gear.getType(), gemTier)) return false;
        }

        List<String> allowed = def.getAllowedApply();
        if (allowed == null || allowed.isEmpty()) return true;

        String matName = gear.getType().name().toLowerCase(Locale.ROOT);

        for (String a : allowed) {
            if (a == null) continue;
            switch (a) {
                case "any": return true;
                case "helmet":
                    if (matName.endsWith("_helmet")) return true;
                    break;
                case "chestplate":
                    if (matName.endsWith("_chestplate")) return true;
                    break;
                case "leggings":
                    if (matName.endsWith("_leggings")) return true;
                    break;
                case "boots":
                    if (matName.endsWith("_boots")) return true;
                    break;
                case "armor":
                    if (matName.endsWith("_helmet") || matName.endsWith("_chestplate") || matName.endsWith("_leggings") || matName.endsWith("_boots")) return true;
                    break;
                case "hoe":
                    if (matName.endsWith("_hoe")) return true;
                    break;
                case "pickaxe":
                    if (matName.endsWith("_pickaxe")) return true;
                    break;
                case "axe":
                    if (matName.endsWith("_axe")) return true;
                    break;
                case "sword":
                    if (matName.endsWith("_sword")) return true;
                    break;
                case "fishing_rod":
                case "fishingrod":
                case "fishing-rod":
                    if (gear.getType() == Material.FISHING_ROD) return true;
                    break;
                case "tool":
                    if (matName.endsWith("_hoe") || matName.endsWith("_pickaxe") || matName.endsWith("_axe") || matName.endsWith("_shovel") || matName.endsWith("_sword")) return true;
                    break;
                default:
                    Material m = Material.matchMaterial(a.toUpperCase(Locale.ROOT));
                    if (m != null && m == gear.getType()) return true;
                    break;
            }
        }

        return false;
    }

    public boolean canApplyEnchant(ItemStack gear, String enchantId) {
        return canApplyEnchant(gear, enchantId, null);
    }

    private boolean materialMatchesTier(Material mat, String tier) {
        if (mat == null || tier == null) return false;
        String n = mat.name().toUpperCase(Locale.ROOT);
        switch (tier.toLowerCase(Locale.ROOT)) {
            case "stone":
                if (n.startsWith("STONE_")) return true;
                if (n.startsWith("CHAINMAIL_")) return true;
                return false;
            case "iron":
                return n.startsWith("IRON_");
            case "diamond":
                return n.startsWith("DIAMOND_");
            case "netherite":
                return n.startsWith("NETHERITE_");
            default:
                return false;
        }
    }

    public ItemStack boostExaminedGemWithDustList(ItemStack examined, List<ItemStack> dustStacks) {
        if (examined == null || dustStacks == null) return null;
        Optional<ExaminedInfo> infoOpt = parseExamined(examined);
        if (infoOpt.isEmpty()) return null;
        ExaminedInfo info = infoOpt.get();
        EnchantDefinition def = enchants.get(info.enchantId);
        if (def == null) return null;

        String gemTier = info.tier == null ? "" : info.tier.toLowerCase(Locale.ROOT);
        double totalBoost = 0.0;
        boolean anyDust = false;

        for (ItemStack dust : dustStacks) {
            if (dust == null) continue;
            if (dust.getAmount() != 1) return null;

            String dustTier = null;
            Double dustRate = null;
            if (dust.hasItemMeta()) {
                ItemMeta dmeta = dust.getItemMeta();
                if (dmeta.getPersistentDataContainer().has(dustTierKey, PersistentDataType.STRING)) {
                    dustTier = dmeta.getPersistentDataContainer().get(dustTierKey, PersistentDataType.STRING);
                }
                if (dmeta.getPersistentDataContainer().has(dustRateKey, PersistentDataType.DOUBLE)) {
                    dustRate = dmeta.getPersistentDataContainer().get(dustRateKey, PersistentDataType.DOUBLE);
                }
            }

            String effectiveDustTier;
            double perItemBoost;
            if (dustTier != null && dustRate != null) {
                effectiveDustTier = dustTier.toLowerCase(Locale.ROOT);
                perItemBoost = dustRate;
            } else {
                FileConfiguration cfg = plugin.getEnchantConfig();
                if (cfg == null) return null;
                ConfigurationSection sec = cfg.getConfigurationSection("dust.tiers." + gemTier);
                if (sec == null) return null;
                Material expected = Material.matchMaterial(sec.getString("material", ""));
                if (expected != null && dust.getType() != expected) return null;
                effectiveDustTier = gemTier;
                perItemBoost = sec.getDouble("boost-per-item", 0.0);
            }

            if (!effectiveDustTier.equalsIgnoreCase(gemTier)) return null;
            if (perItemBoost <= 0) return null;

            totalBoost += perItemBoost;
            anyDust = true;
        }

        if (!anyDust) return null;

        double newChance = Math.min(1.0, info.chance + totalBoost);

        // Round to whole percent
        int percent = (int) Math.round(newChance * 100.0);
        double roundedFraction = ((double) percent) / 100.0;

        ItemStack cloned = examined.clone();
        ItemMeta meta = cloned.getItemMeta();
        List<String> newLore = new ArrayList<>();
        for (String line : def.getExaminedLore()) {
            String replaced = line.replace("{name}", def.getDisplayName())
                    .replace("{level}", String.valueOf(info.level))
                    .replace("{chance}", String.valueOf(percent)); // integer percent
            newLore.add(ColorUtil.color(replaced));
        }
        meta.setLore(newLore);
        meta.getPersistentDataContainer().set(examinedKey, PersistentDataType.STRING,
                info.enchantId + ":" + info.tier + ":" + info.level + ":" + roundedFraction);
        cloned.setItemMeta(meta);
        return cloned;
    }

    public ItemStack applyEnchantToItem(ItemStack item, String enchantId, int level) {
        if (item == null) return null;
        EnchantDefinition def = enchants.get(enchantId);
        if (def == null) return null;

        ItemMeta meta = item.getItemMeta();
        NamespacedKey key = new NamespacedKey(plugin, "skyarc_enchant_" + enchantId);
        meta.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, level);

        String appliedLine = def.getAppliedFormat().replace("{name}", def.getDisplayName()).replace("{level}", String.valueOf(level));
        appliedLine = ColorUtil.color(appliedLine);

        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.removeIf(l -> l != null && l.contains(def.getDisplayName()));
        lore.add(appliedLine);
        meta.setLore(lore);

        item.setItemMeta(meta);
        return item;
    }

    public Optional<Integer> getEnchantLevelFromItem(ItemStack item, String enchantId) {
        if (item == null || !item.hasItemMeta()) return Optional.empty();
        NamespacedKey key = new NamespacedKey(plugin, "skyarc_enchant_" + enchantId);
        if (!item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.INTEGER)) return Optional.empty();
        return Optional.of(item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.INTEGER));
    }

    public void removeEnchantFromItem(ItemStack item, String enchantId) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        NamespacedKey key = new NamespacedKey(plugin, "skyarc_enchant_" + enchantId);
        meta.getPersistentDataContainer().remove(key);
        EnchantDefinition def = enchants.get(enchantId);
        if (def != null && meta.hasLore()) {
            List<String> lore = new ArrayList<>(meta.getLore());
            lore.removeIf(l -> l != null && l.contains(def.getDisplayName()));
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
    }

    public ItemStack createExaminedGem(String enchantId, String tier, int level, double chance) {
        EnchantDefinition def = enchants.get(enchantId);
        if (def == null) return null;
        ItemStack item = new ItemStack(def.getMaterial());
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ColorUtil.color(def.getDisplayName() + " (" + tier + ")"));

        // ensure chance is represented as whole percent
        int percent = (int) Math.round(chance * 100.0);
        double stored = ((double) percent) / 100.0;

        List<String> lore = new ArrayList<>();
        for (String line : def.getExaminedLore()) {
            String replaced = line.replace("{name}", def.getDisplayName())
                    .replace("{level}", String.valueOf(level))
                    .replace("{chance}", String.valueOf(percent));
            lore.add(ColorUtil.color(replaced));
        }
        meta.setLore(lore);
        meta.getPersistentDataContainer().set(examinedKey, PersistentDataType.STRING, enchantId + ":" + tier + ":" + level + ":" + stored);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack removeRandomEnchantAndCreateGem(ItemStack gear, double gemChance) {
        if (gear == null || !gear.hasItemMeta()) return null;

        List<String> present = new ArrayList<>();
        Map<String, Integer> levels = new HashMap<>();
        for (String id : enchants.keySet()) {
            Optional<Integer> lvl = getEnchantLevelFromItem(gear, id);
            if (lvl.isPresent()) {
                present.add(id);
                levels.put(id, lvl.get());
            }
        }

        if (present.isEmpty()) return null;

        String chosen = present.get(ThreadLocalRandom.current().nextInt(present.size()));
        int lvl = levels.getOrDefault(chosen, 1);

        removeEnchantFromItem(gear, chosen);

        String tier = inferTierFromMaterial(gear.getType());
        ItemStack gem = createExaminedGem(chosen, tier, lvl, gemChance);
        return gem;
    }

    public String inferTierFromMaterial(Material mat) {
        if (mat == null) return "stone";
        String n = mat.name().toUpperCase(Locale.ROOT);
        if (n.contains("NETHERITE")) return "netherite";
        if (n.contains("DIAMOND")) return "diamond";
        if (n.contains("IRON")) return "iron";
        if (n.contains("CHAINMAIL")) return "stone";
        return "stone";
    }

    // DTOs
    public static class EnchantDefinition {
        private final String id;
        private final String displayName;
        private final int maxLevel;
        private final Material material;
        private final Map<Integer, Double> chanceByLevel;
        private final int radius;
        private final List<String> examinedLore;
        private final List<String> allowedApply;
        private final String appliedFormat;

        public EnchantDefinition(String id, String displayName, int maxLevel, Material material, Map<Integer, Double> chanceByLevel, int radius, List<String> examinedLore, List<String> allowedApply, String appliedFormat) {
            this.id = id;
            this.displayName = displayName;
            this.maxLevel = maxLevel;
            this.material = material == null ? Material.BLAZE_POWDER : material;
            this.chanceByLevel = chanceByLevel;
            this.radius = radius;
            this.examinedLore = examinedLore == null ? Collections.emptyList() : examinedLore;
            this.allowedApply = allowedApply == null ? Collections.emptyList() : allowedApply;
            this.appliedFormat = appliedFormat == null ? "&7{name} {level}" : appliedFormat;
        }

        public String getId() { return id; }
        public String getDisplayName() { return displayName; }
        public int getMaxLevel() { return maxLevel; }
        public Material getMaterial() { return material; }
        public double getChanceFor(int level) { return chanceByLevel.getOrDefault(level, 0.0); }
        public int getRadius() { return radius; }
        public List<String> getExaminedLore() { return examinedLore; }
        public String getAppliedFormat() { return appliedFormat; }
        public List<String> getAllowedApply() { return allowedApply; }
    }

    public static class ExaminedInfo {
        public final String enchantId;
        public final String tier;
        public final int level;
        public final double chance;

        public ExaminedInfo(String enchantId, String tier, int level, double chance) {
            this.enchantId = enchantId;
            this.tier = tier;
            this.level = level;
            this.chance = chance;
        }
    }
}