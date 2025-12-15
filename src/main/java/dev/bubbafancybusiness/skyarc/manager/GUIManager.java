package dev.bubbafancybusiness.skyarc.manager;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.manager.EnchantManager.ExaminedInfo;
import dev.bubbafancybusiness.skyarc.util.ColorUtil;
import dev.bubbafancybusiness.skyarc.util.TinkererUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * GUIManager — config-driven GUI slots with validation and robust behavior.
 *
 * Fixed: global top-inventory guard now allows picking up items from the interactive/result slots
 * for each GUI (apply, boost, remove, tinkerer, examine) while still cancelling picks for decorative slots.
 */
public class GUIManager implements Listener {

    private final SkyArcEnchants plugin;
    private final EnchantManager enchantManager;
    private final NamespacedKey guiKey;
    private final NamespacedKey tinkererKey;

    // Defaults
    private static final List<Integer> DEFAULT_EXAMINE_INPUT = List.of(10, 11, 12, 13, 14, 15, 16);
    private static final int DEFAULT_EXAMINE_CONFIRM = 22;
    private static final int DEFAULT_EXAMINE_BOOK = 49;
    private static final int DEFAULT_BACK_SLOT = 26;

    private static final int DEFAULT_APPLY_GEM = 0;
    private static final int DEFAULT_APPLY_GEAR = 8;
    private static final int DEFAULT_APPLY_RESULT = 13;
    private static final int DEFAULT_APPLY_CONFIRM = 22;
    private static final int DEFAULT_APPLY_BOOK = 18;

    private static final int DEFAULT_BOOST_GEM = 4;
    private static final List<Integer> DEFAULT_BOOST_DUST = List.of(11, 12, 13, 14, 15);
    private static final int DEFAULT_BOOST_CONFIRM = 22;
    private static final int DEFAULT_BOOST_BOOK = 18;

    private static final int DEFAULT_REMOVE_GEAR = 4;
    private static final int DEFAULT_REMOVE_RESULT = 13;
    private static final int DEFAULT_REMOVE_CONFIRM = 22;
    private static final int DEFAULT_REMOVE_BOOK = 18;

    private static final int DEFAULT_TINKER_CONFIRM = 0;
    private static final List<Integer> DEFAULT_TINKER_INPUTS = List.of(9, 18, 27, 36, 45);
    private static final List<Integer> DEFAULT_TINKER_OUTPUTS = List.of(8, 17, 26, 35, 44, 53);
    private static final int DEFAULT_TINKER_BOOK = 49;

    public GUIManager(SkyArcEnchants plugin) {
        this.plugin = plugin;
        this.enchantManager = plugin.getEnchantManager();
        this.guiKey = new NamespacedKey(plugin, "skyarc_gui");
        this.tinkererKey = new NamespacedKey(plugin, "skyarc_tinkerer_tier");
    }

    // --- helpers for config/sanitization
    private int clampSlotInt(int configured, int size, int fallback, String desc) {
        if (configured < 0 || configured >= size) {
            plugin.getLogger().warning("SkyArcEnchants: configured slot " + configured + " for " + desc + " is out of bounds for inventory size " + size + ". Using fallback " + Math.max(0, Math.min(size - 1, fallback)));
            return Math.max(0, Math.min(size - 1, fallback));
        }
        return configured;
    }

    private List<Integer> sanitizeSlotList(List<Integer> configured, int size, List<Integer> fallback, String desc) {
        if (configured == null || configured.isEmpty()) configured = fallback;
        List<Integer> valid = configured.stream().filter(Objects::nonNull).filter(i -> i >= 0 && i < size).collect(Collectors.toList());
        if (valid.size() != configured.size()) {
            plugin.getLogger().warning("SkyArcEnchants: one or more configured slots for " + desc + " are out of range for inventory size " + size + " and were ignored.");
        }
        if (valid.isEmpty()) {
            plugin.getLogger().warning("SkyArcEnchants: all configured slots for " + desc + " were invalid; using fallback defaults.");
            return fallback.stream().filter(i -> i >= 0 && i < size).collect(Collectors.toList());
        }
        return valid;
    }

    private int getIntOrDefault(String path, int def) {
        FileConfiguration cfg = plugin.getGuiConfig();
        if (cfg == null) return def;
        return cfg.getInt(path, def);
    }

    private List<Integer> getIntListOrDefault(String path, List<Integer> def) {
        FileConfiguration cfg = plugin.getGuiConfig();
        if (cfg == null) return def;
        List<Integer> list = cfg.getIntegerList(path);
        return (list == null || list.isEmpty()) ? def : list;
    }

    private String getStringOrDefault(String path, String def) {
        FileConfiguration cfg = plugin.getGuiConfig();
        if (cfg == null) return def;
        return cfg.getString(path, def);
    }

    private List<String> getStringListOrDefault(String path, List<String> def) {
        FileConfiguration cfg = plugin.getGuiConfig();
        if (cfg == null) return def;
        List<String> list = cfg.getStringList(path);
        return (list == null || list.isEmpty()) ? def : list;
    }

    // --- GUI builders
    public Inventory createMainGUI() {
        String title = getStringOrDefault("settings.main-gui.title", "&6SkyArc Forge");
        int size = getIntOrDefault("settings.main-gui.size", 27);
        Inventory inv = Bukkit.createInventory(null, size, ColorUtil.color(title));
        ItemStack filler = makeGUIItem(Material.GRAY_STAINED_GLASS_PANE, " ");
        IntStream.range(0, size).forEach(i -> inv.setItem(i, filler));
        setGuiItem(inv, "gui-items.enchantment-table");
        setGuiItem(inv, "gui-items.glowstone");
        setGuiItem(inv, "gui-items.cauldron");
        setGuiItem(inv, "gui-items.anvil");
        setGuiItem(inv, "gui-items.book");
        return inv;
    }

    public Inventory createExamineGUI() {
        String title = getStringOrDefault("settings.examine-gui.title", "&aExamine Enchantment");
        int size = getIntOrDefault("settings.examine-gui.size", 27);
        Inventory inv = Bukkit.createInventory(null, size, ColorUtil.color(title));
        ItemStack filler = makeGUIItem(Material.GRAY_STAINED_GLASS_PANE, " ");
        IntStream.range(0, size).forEach(i -> inv.setItem(i, filler));
        List<Integer> inputs = sanitizeSlotList(getIntListOrDefault("settings.examine-gui.input-slots", DEFAULT_EXAMINE_INPUT), size, DEFAULT_EXAMINE_INPUT, "examine-gui.input-slots");
        for (int s : inputs) inv.setItem(s, null);
        int confirm = clampSlotInt(getIntOrDefault("settings.examine-gui.confirm-slot", DEFAULT_EXAMINE_CONFIRM), size, DEFAULT_EXAMINE_CONFIRM, "examine-gui.confirm-slot");
        inv.setItem(confirm, makeGUIItem(Material.GREEN_STAINED_GLASS_PANE, ColorUtil.color("&aExamine")));
        int bookSlot = clampSlotInt(getIntOrDefault("settings.examine-gui.book-slot", DEFAULT_EXAMINE_BOOK), size, DEFAULT_EXAMINE_BOOK, "examine-gui.book-slot");
        ItemStack book = makeGUIItem(Material.WRITTEN_BOOK, ColorUtil.color("&fExamine Guide"));
        ItemMeta bm = book.getItemMeta();
        List<String> desc = getStringListOrDefault("settings.examine-gui.book-description", List.of("&7Place unexamined gems in the input slots and click Examine."));
        bm.setLore(ColorUtil.colorList(desc));
        book.setItemMeta(bm);
        inv.setItem(bookSlot, book);
        int back = clampSlotInt(getIntOrDefault("settings.examine-gui.back-slot", DEFAULT_BACK_SLOT), size, DEFAULT_BACK_SLOT, "examine-gui.back-slot");
        inv.setItem(back, makeGUIItem(Material.ARROW, ColorUtil.color("&eBack")));
        return inv;
    }

    public Inventory createApplyGUI() {
        String title = getStringOrDefault("settings.apply-gui.title", "&bApply Enchantment");
        int size = getIntOrDefault("settings.apply-gui.size", 27);
        Inventory inv = Bukkit.createInventory(null, size, ColorUtil.color(title));
        ItemStack filler = makeGUIItem(Material.GRAY_STAINED_GLASS_PANE, " ");
        IntStream.range(0, size).forEach(i -> inv.setItem(i, filler));
        int gemSlot = clampSlotInt(getIntOrDefault("settings.apply-gui.gem-slot", DEFAULT_APPLY_GEM), size, DEFAULT_APPLY_GEM, "apply-gui.gem-slot");
        int gearSlot = clampSlotInt(getIntOrDefault("settings.apply-gui.gear-slot", DEFAULT_APPLY_GEAR), size, DEFAULT_APPLY_GEAR, "apply-gui.gear-slot");
        int resultSlot = clampSlotInt(getIntOrDefault("settings.apply-gui.result-slot", DEFAULT_APPLY_RESULT), size, DEFAULT_APPLY_RESULT, "apply-gui.result-slot");
        int confirm = clampSlotInt(getIntOrDefault("settings.apply-gui.confirm-slot", DEFAULT_APPLY_CONFIRM), size, DEFAULT_APPLY_CONFIRM, "apply-gui.confirm-slot");
        int bookSlot = clampSlotInt(getIntOrDefault("settings.apply-gui.book-slot", DEFAULT_APPLY_BOOK), size, DEFAULT_APPLY_BOOK, "apply-gui.book-slot");
        int back = clampSlotInt(getIntOrDefault("settings.apply-gui.back-slot", DEFAULT_BACK_SLOT), size, DEFAULT_BACK_SLOT, "apply-gui.back-slot");
        inv.setItem(gemSlot, null);
        inv.setItem(gearSlot, null);
        inv.setItem(resultSlot, null);
        inv.setItem(confirm, makeGUIItem(Material.GREEN_STAINED_GLASS_PANE, ColorUtil.color("&aApply Enchant")));
        ItemStack book = makeGUIItem(Material.WRITTEN_BOOK, ColorUtil.color("&fApply Guide"));
        ItemMeta bm = book.getItemMeta();
        List<String> desc = getStringListOrDefault("settings.apply-gui.book-description", List.of("&7Place an examined gem (left) and gear (right), then click the green pane."));
        bm.setLore(ColorUtil.colorList(desc));
        book.setItemMeta(bm);
        inv.setItem(bookSlot, book);
        inv.setItem(back, makeGUIItem(Material.ARROW, ColorUtil.color("&eBack")));
        return inv;
    }

    public Inventory createBoostGUI() {
        String title = getStringOrDefault("settings.boost-gui.title", "&eBoost Enchantment");
        int size = getIntOrDefault("settings.boost-gui.size", 27);
        Inventory inv = Bukkit.createInventory(null, size, ColorUtil.color(title));
        ItemStack filler = makeGUIItem(Material.GRAY_STAINED_GLASS_PANE, " ");
        IntStream.range(0, size).forEach(i -> inv.setItem(i, filler));
        int gemSlot = clampSlotInt(getIntOrDefault("settings.boost-gui.gem-slot", DEFAULT_BOOST_GEM), size, DEFAULT_BOOST_GEM, "boost-gui.gem-slot");
        List<Integer> dustSlots = sanitizeSlotList(getIntListOrDefault("settings.boost-gui.dust-slots", DEFAULT_BOOST_DUST), size, DEFAULT_BOOST_DUST, "boost-gui.dust-slots");
        int confirm = clampSlotInt(getIntOrDefault("settings.boost-gui.confirm-slot", DEFAULT_BOOST_CONFIRM), size, DEFAULT_BOOST_CONFIRM, "boost-gui.confirm-slot");
        int bookSlot = clampSlotInt(getIntOrDefault("settings.boost-gui.book-slot", DEFAULT_BOOST_BOOK), size, DEFAULT_BOOST_BOOK, "boost-gui.book-slot");
        int back = clampSlotInt(getIntOrDefault("settings.boost-gui.back-slot", DEFAULT_BACK_SLOT), size, DEFAULT_BACK_SLOT, "boost-gui.back-slot");
        inv.setItem(gemSlot, null);
        for (int s : dustSlots) inv.setItem(s, null);
        inv.setItem(confirm, makeGUIItem(Material.GREEN_STAINED_GLASS_PANE, ColorUtil.color("&aApply Dust")));
        ItemStack book = makeGUIItem(Material.WRITTEN_BOOK, ColorUtil.color("&fBoost Guide"));
        ItemMeta bm = book.getItemMeta();
        List<String> desc = getStringListOrDefault("settings.boost-gui.book-description", List.of("&7Place the examined gem in the top-middle and dust in the middle row. Click the green pane to apply the dust."));
        bm.setLore(ColorUtil.colorList(desc));
        book.setItemMeta(bm);
        inv.setItem(bookSlot, book);
        inv.setItem(back, makeGUIItem(Material.ARROW, ColorUtil.color("&eBack")));
        return inv;
    }

    public Inventory createRemoveGUI() {
        String title = getStringOrDefault("settings.remove-gui.title", "&cRemove Enchantment");
        int size = getIntOrDefault("settings.remove-gui.size", 27);
        Inventory inv = Bukkit.createInventory(null, size, ColorUtil.color(title));
        ItemStack filler = makeGUIItem(Material.GRAY_STAINED_GLASS_PANE, " ");
        IntStream.range(0, size).forEach(i -> inv.setItem(i, filler));
        int gearSlot = clampSlotInt(getIntOrDefault("settings.remove-gui.gear-slot", DEFAULT_REMOVE_GEAR), size, DEFAULT_REMOVE_GEAR, "remove-gui.gear-slot");
        int resultSlot = clampSlotInt(getIntOrDefault("settings.remove-gui.result-slot", DEFAULT_REMOVE_RESULT), size, DEFAULT_REMOVE_RESULT, "remove-gui.result-slot");
        int confirm = clampSlotInt(getIntOrDefault("settings.remove-gui.confirm-slot", DEFAULT_REMOVE_CONFIRM), size, DEFAULT_REMOVE_CONFIRM, "remove-gui.confirm-slot");
        int bookSlot = clampSlotInt(getIntOrDefault("settings.remove-gui.book-slot", DEFAULT_REMOVE_BOOK), size, DEFAULT_REMOVE_BOOK, "remove-gui.book-slot");
        int back = clampSlotInt(getIntOrDefault("settings.remove-gui.back-slot", DEFAULT_BACK_SLOT), size, DEFAULT_BACK_SLOT, "remove-gui.back-slot");
        inv.setItem(gearSlot, null);
        inv.setItem(resultSlot, null);
        inv.setItem(confirm, makeGUIItem(Material.GREEN_STAINED_GLASS_PANE, ColorUtil.color("&aRemove Enchant")));
        ItemStack book = makeGUIItem(Material.WRITTEN_BOOK, ColorUtil.color("&fRemove Guide"));
        ItemMeta bm = book.getItemMeta();
        List<String> desc = getStringListOrDefault("settings.remove-gui.book-description", List.of("&7Place gear in the top-middle and click the green pane to remove a random SkyArc enchant."));
        bm.setLore(ColorUtil.colorList(desc));
        book.setItemMeta(bm);
        inv.setItem(bookSlot, book);
        inv.setItem(back, makeGUIItem(Material.ARROW, ColorUtil.color("&eBack")));
        return inv;
    }

    public Inventory createTinkererGUI() {
        String title = getStringOrDefault("settings.tinkerer.title", "&6Tinkerer");
        int size = getIntOrDefault("settings.tinkerer.size", 54);
        Inventory inv = Bukkit.createInventory(null, size, ColorUtil.color(title));
        ItemStack filler = makeGUIItem(Material.GRAY_STAINED_GLASS_PANE, " ");
        IntStream.range(0, size).forEach(i -> inv.setItem(i, filler));
        int confirm = clampSlotInt(getIntOrDefault("settings.tinkerer.confirm-slot", DEFAULT_TINKER_CONFIRM), size, DEFAULT_TINKER_CONFIRM, "tinkerer.confirm-slot");
        List<Integer> inputs = sanitizeSlotList(getIntListOrDefault("settings.tinkerer.input-slots", DEFAULT_TINKER_INPUTS), size, DEFAULT_TINKER_INPUTS, "tinkerer.input-slots");
        List<Integer> outputs = sanitizeSlotList(getIntListOrDefault("settings.tinkerer.output-slots", DEFAULT_TINKER_OUTPUTS), size, DEFAULT_TINKER_OUTPUTS, "tinkerer.output-slots");
        int bookSlot = clampSlotInt(getIntOrDefault("settings.tinkerer.book-slot", DEFAULT_TINKER_BOOK), size, DEFAULT_TINKER_BOOK, "tinkerer.book-slot");
        int back = clampSlotInt(getIntOrDefault("settings.tinkerer.back-slot", DEFAULT_BACK_SLOT), size, DEFAULT_BACK_SLOT, "tinkerer.back-slot");
        Material confirmMat = Material.matchMaterial(getStringOrDefault("settings.tinkerer.confirm-material", "GREEN_STAINED_GLASS_PANE"));
        String confirmName = getStringOrDefault("settings.tinkerer.confirm-name", "&aTinker");
        inv.setItem(confirm, makeGUIItem(confirmMat == null ? Material.GREEN_STAINED_GLASS_PANE : confirmMat, ColorUtil.color(confirmName)));
        for (int s : inputs) inv.setItem(s, null);
        for (int s : outputs) inv.setItem(s, makeGUIItem(Material.GRAY_STAINED_GLASS_PANE, " "));
        ItemStack book = makeGUIItem(Material.WRITTEN_BOOK, ColorUtil.color("&fTinker Guide"));
        ItemMeta bm2 = book.getItemMeta();
        List<String> desc = getStringListOrDefault("settings.tinkerer.book-description", List.of("&7Place examined gems on the left; click Tinker to produce results on the right."));
        bm2.setLore(ColorUtil.colorList(desc));
        book.setItemMeta(bm2);
        inv.setItem(bookSlot, book);
        inv.setItem(back, makeGUIItem(Material.ARROW, ColorUtil.color("&eBack")));
        return inv;
    }

    // --- event handlers (complete)
    @EventHandler
    public void onInventoryDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null) return;
        String title = e.getView().getTitle();
        String examineTitle = getStringOrDefault("settings.examine-gui.title", "&aExamine Enchantment");
        String applyTitle = getStringOrDefault("settings.apply-gui.title", "&bApply Enchantment");
        String boostTitle = getStringOrDefault("settings.boost-gui.title", "&eBoost Enchantment");
        String removeTitle = getStringOrDefault("settings.remove-gui.title", "&cRemove Enchantment");
        String tinkTitle = getStringOrDefault("settings.tinkerer.title", "&6Tinkerer");

        for (int rawSlot : e.getRawSlots()) {
            if (title.equals(ColorUtil.color(examineTitle))) {
                List<Integer> in = sanitizeSlotList(getIntListOrDefault("settings.examine-gui.input-slots", DEFAULT_EXAMINE_INPUT), top.getSize(), DEFAULT_EXAMINE_INPUT, "examine-gui.input-slots");
                if (in.contains(rawSlot)) { e.setCancelled(true); return; }
            } else if (title.equals(ColorUtil.color(applyTitle))) {
                int gem = clampSlotInt(getIntOrDefault("settings.apply-gui.gem-slot", DEFAULT_APPLY_GEM), top.getSize(), DEFAULT_APPLY_GEM, "apply-gui.gem-slot");
                int gear = clampSlotInt(getIntOrDefault("settings.apply-gui.gear-slot", DEFAULT_APPLY_GEAR), top.getSize(), DEFAULT_APPLY_GEAR, "apply-gui.gear-slot");
                int result = clampSlotInt(getIntOrDefault("settings.apply-gui.result-slot", DEFAULT_APPLY_RESULT), top.getSize(), DEFAULT_APPLY_RESULT, "apply-gui.result-slot");
                int book = clampSlotInt(getIntOrDefault("settings.apply-gui.book-slot", DEFAULT_APPLY_BOOK), top.getSize(), DEFAULT_APPLY_BOOK, "apply-gui.book-slot");
                if (rawSlot == gem || rawSlot == gear) continue;
                if (rawSlot == result || rawSlot == book) { e.setCancelled(true); return; }
                if (rawSlot >= 0 && rawSlot < top.getSize()) { e.setCancelled(true); return; }
            } else if (title.equals(ColorUtil.color(boostTitle))) {
                int gem = clampSlotInt(getIntOrDefault("settings.boost-gui.gem-slot", DEFAULT_BOOST_GEM), top.getSize(), DEFAULT_BOOST_GEM, "boost-gui.gem-slot");
                List<Integer> dust = sanitizeSlotList(getIntListOrDefault("settings.boost-gui.dust-slots", DEFAULT_BOOST_DUST), top.getSize(), DEFAULT_BOOST_DUST, "boost-gui.dust-slots");
                int book = clampSlotInt(getIntOrDefault("settings.boost-gui.book-slot", DEFAULT_BOOST_BOOK), top.getSize(), DEFAULT_BOOST_BOOK, "boost-gui.book-slot");
                if (rawSlot == gem || dust.contains(rawSlot)) continue;
                if (rawSlot == book) { e.setCancelled(true); return; }
                if (rawSlot >= 0 && rawSlot < top.getSize()) { e.setCancelled(true); return; }
            } else if (title.equals(ColorUtil.color(removeTitle))) {
                int gear = clampSlotInt(getIntOrDefault("settings.remove-gui.gear-slot", DEFAULT_REMOVE_GEAR), top.getSize(), DEFAULT_REMOVE_GEAR, "remove-gui.gear-slot");
                int res = clampSlotInt(getIntOrDefault("settings.remove-gui.result-slot", DEFAULT_REMOVE_RESULT), top.getSize(), DEFAULT_REMOVE_RESULT, "remove-gui.result-slot");
                int book = clampSlotInt(getIntOrDefault("settings.remove-gui.book-slot", DEFAULT_REMOVE_BOOK), top.getSize(), DEFAULT_REMOVE_BOOK, "remove-gui.book-slot");
                if (rawSlot == gear) continue;
                if (rawSlot == res || rawSlot == book) { e.setCancelled(true); return; }
                if (rawSlot >= 0 && rawSlot < top.getSize()) { e.setCancelled(true); return; }
            } else if (title.equals(ColorUtil.color(tinkTitle))) {
                List<Integer> inputs = sanitizeSlotList(getIntListOrDefault("settings.tinkerer.input-slots", DEFAULT_TINKER_INPUTS), top.getSize(), DEFAULT_TINKER_INPUTS, "tinkerer.input-slots");
                List<Integer> outputs = sanitizeSlotList(getIntListOrDefault("settings.tinkerer.output-slots", DEFAULT_TINKER_OUTPUTS), top.getSize(), DEFAULT_TINKER_OUTPUTS, "tinkerer.output-slots");
                int confirm = clampSlotInt(getIntOrDefault("settings.tinkerer.confirm-slot", DEFAULT_TINKER_CONFIRM), top.getSize(), DEFAULT_TINKER_CONFIRM, "tinkerer.confirm-slot");
                int book = clampSlotInt(getIntOrDefault("settings.tinkerer.book-slot", DEFAULT_TINKER_BOOK), top.getSize(), DEFAULT_TINKER_BOOK, "tinkerer.book-slot");
                if (inputs.contains(rawSlot)) continue;
                if (outputs.contains(rawSlot) || rawSlot == confirm || rawSlot == book) { e.setCancelled(true); return; }
                if (rawSlot >= 0 && rawSlot < top.getSize()) { e.setCancelled(true); return; }
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        String mainTitle = getStringOrDefault("settings.main-gui.title", "&6SkyArc Forge");
        String examineTitle = getStringOrDefault("settings.examine-gui.title", "&aExamine Enchantment");
        String applyTitle = getStringOrDefault("settings.apply-gui.title", "&bApply Enchantment");
        String boostTitle = getStringOrDefault("settings.boost-gui.title", "&eBoost Enchantment");
        String removeTitle = getStringOrDefault("settings.remove-gui.title", "&cRemove Enchantment");
        String tinkTitle = getStringOrDefault("settings.tinkerer.title", "&6Tinkerer");

        String viewTitle = e.getView().getTitle();
        Inventory top = e.getView().getTopInventory();

        // Global guard: prevent taking items from top GUI inventory except:
        //  - SHIFT into GUI (MOVE_TO_OTHER_INVENTORY from player inv)
        //  - clicking allowed interactive/result slots for the current GUI (we compute allowedSlots)
        int raw = e.getRawSlot();
        if (top != null && raw >= 0 && raw < top.getSize()) {
            boolean allowed = false;

            // allow shift-from-player into GUI
            if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && e.getClickedInventory() instanceof PlayerInventory) {
                allowed = true;
            } else {
                // compute allowed pickup slots depending on which GUI is open
                List<Integer> allowedSlots = new ArrayList<>();

                if (viewTitle.equals(ColorUtil.color(examineTitle))) {
                    allowedSlots.addAll(sanitizeSlotList(getIntListOrDefault("settings.examine-gui.input-slots", DEFAULT_EXAMINE_INPUT), top.getSize(), DEFAULT_EXAMINE_INPUT, "examine-gui.input-slots"));
                    // confirm/book/back are decorative - not allowed to pick
                } else if (viewTitle.equals(ColorUtil.color(applyTitle))) {
                    allowedSlots.add(clampSlotInt(getIntOrDefault("settings.apply-gui.gem-slot", DEFAULT_APPLY_GEM), top.getSize(), DEFAULT_APPLY_GEM, "apply-gui.gem-slot"));
                    allowedSlots.add(clampSlotInt(getIntOrDefault("settings.apply-gui.gear-slot", DEFAULT_APPLY_GEAR), top.getSize(), DEFAULT_APPLY_GEAR, "apply-gui.gear-slot"));
                    allowedSlots.add(clampSlotInt(getIntOrDefault("settings.apply-gui.result-slot", DEFAULT_APPLY_RESULT), top.getSize(), DEFAULT_APPLY_RESULT, "apply-gui.result-slot"));
                } else if (viewTitle.equals(ColorUtil.color(boostTitle))) {
                    allowedSlots.add(clampSlotInt(getIntOrDefault("settings.boost-gui.gem-slot", DEFAULT_BOOST_GEM), top.getSize(), DEFAULT_BOOST_GEM, "boost-gui.gem-slot"));
                    allowedSlots.addAll(sanitizeSlotList(getIntListOrDefault("settings.boost-gui.dust-slots", DEFAULT_BOOST_DUST), top.getSize(), DEFAULT_BOOST_DUST, "boost-gui.dust-slots"));
                } else if (viewTitle.equals(ColorUtil.color(removeTitle))) {
                    allowedSlots.add(clampSlotInt(getIntOrDefault("settings.remove-gui.gear-slot", DEFAULT_REMOVE_GEAR), top.getSize(), DEFAULT_REMOVE_GEAR, "remove-gui.gear-slot"));
                    allowedSlots.add(clampSlotInt(getIntOrDefault("settings.remove-gui.result-slot", DEFAULT_REMOVE_RESULT), top.getSize(), DEFAULT_REMOVE_RESULT, "remove-gui.result-slot"));
                } else if (viewTitle.equals(ColorUtil.color(tinkTitle))) {
                    allowedSlots.addAll(sanitizeSlotList(getIntListOrDefault("settings.tinkerer.input-slots", DEFAULT_TINKER_INPUTS), top.getSize(), DEFAULT_TINKER_INPUTS, "tinkerer.input-slots"));
                    allowedSlots.addAll(sanitizeSlotList(getIntListOrDefault("settings.tinkerer.output-slots", DEFAULT_TINKER_OUTPUTS), top.getSize(), DEFAULT_TINKER_OUTPUTS, "tinkerer.output-slots"));
                }

                // If player clicked in top inventory and that slot is an allowed interactive slot, permit the click
                if (e.getClickedInventory() == top && allowedSlots.contains(raw)) allowed = true;
            }

            if (!allowed) {
                e.setCancelled(true);
            }
        }

        // MAIN GUI
        if (viewTitle.equals(ColorUtil.color(mainTitle))) {
            if (e.getClickedInventory() == null) return;
            ItemStack clicked = e.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta()) return;
            Material m = clicked.getType();
            if (m == Material.ENCHANTING_TABLE) {
                e.getWhoClicked().openInventory(createExamineGUI());
            } else if (m == Material.GLOWSTONE) {
                e.getWhoClicked().openInventory(createBoostGUI());
            } else if (m == Material.ANVIL) {
                e.getWhoClicked().openInventory(createApplyGUI());
            } else if (m == Material.CAULDRON) {
                e.getWhoClicked().openInventory(createRemoveGUI());
            }
            return;
        }

        // EXAMINE GUI
        if (viewTitle.equals(ColorUtil.color(examineTitle))) {
            int rawSlot = e.getRawSlot();
            Player p = (Player) e.getWhoClicked();

            List<Integer> inputs = sanitizeSlotList(getIntListOrDefault("settings.examine-gui.input-slots", DEFAULT_EXAMINE_INPUT), top.getSize(), DEFAULT_EXAMINE_INPUT, "examine-gui.input-slots");
            int confirm = clampSlotInt(getIntOrDefault("settings.examine-gui.confirm-slot", DEFAULT_EXAMINE_CONFIRM), top.getSize(), DEFAULT_EXAMINE_CONFIRM, "examine-gui.confirm-slot");
            int bookSlot = clampSlotInt(getIntOrDefault("settings.examine-gui.book-slot", DEFAULT_EXAMINE_BOOK), top.getSize(), DEFAULT_EXAMINE_BOOK, "examine-gui.book-slot");
            int back = clampSlotInt(getIntOrDefault("settings.examine-gui.back-slot", DEFAULT_BACK_SLOT), top.getSize(), DEFAULT_BACK_SLOT, "examine-gui.back-slot");

            if (rawSlot == back) {
                returnAllItemsToPlayer(top, p);
                Bukkit.getScheduler().runTask(plugin, () -> p.openInventory(createMainGUI()));
                return;
            }
            if (rawSlot == bookSlot) return;

            if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && e.getClickedInventory() instanceof PlayerInventory) {
                ItemStack moving = e.getCurrentItem();
                if (moving == null) return;
                if (!enchantManager.isUnexamined(moving)) { return; }
                List<Integer> empties = inputs.stream().filter(s -> top.getItem(s) == null).collect(Collectors.toList());
                if (empties.isEmpty()) { return; }
                int amount = moving.getAmount();
                int toPlace = Math.min(empties.size(), amount);
                for (int i = 0; i < toPlace; i++) {
                    ItemStack one = moving.clone();
                    one.setAmount(1);
                    top.setItem(empties.get(i), one);
                }
                int remaining = amount - toPlace;
                org.bukkit.inventory.Inventory clickedInv = e.getClickedInventory();
                if (remaining <= 0) { if (clickedInv != null) clickedInv.setItem(e.getSlot(), null); }
                else { ItemStack rem = moving.clone(); rem.setAmount(remaining); if (clickedInv != null) clickedInv.setItem(e.getSlot(), rem); }
                return;
            }

            if (rawSlot == confirm) {
                if (!(e.getWhoClicked() instanceof Player)) return;
                Player player = (Player) e.getWhoClicked();
                int cost = getCost("examine");
                if (!chargePlayerLevels(player, cost)) { sendNotEnoughLevels(player, cost); return; }
                boolean anyExamined = false;
                List<ItemStack> toGive = new ArrayList<>();
                for (int s : inputs) {
                    ItemStack in = top.getItem(s);
                    if (in == null || !enchantManager.isUnexamined(in)) continue;
                    int amt = in.getAmount();
                    for (int i = 0; i < amt; i++) {
                        ItemStack single = in.clone();
                        single.setAmount(1);
                        ItemStack examined = enchantManager.examine(single);
                        if (examined != null) toGive.add(examined);
                    }
                    top.setItem(s, null);
                    anyExamined = true;
                }
                if (!toGive.isEmpty()) {
                    Map<Integer, ItemStack> leftover = player.getInventory().addItem(toGive.toArray(new ItemStack[0]));
                    if (!leftover.isEmpty()) leftover.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
                }
                if (anyExamined) player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("examined-success", "&aGem(s) examined! Check your inventory.")));
                else player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("examine-empty", "&cNo unexamined gems in the input slots.")));
                return;
            }

            if (inputs.contains(rawSlot)) {
                ItemStack cursor = e.getCursor();
                if (cursor != null && cursor.getType() != Material.AIR) {
                    if (!enchantManager.isUnexamined(cursor) || cursor.getAmount() != 1) { return; }
                }
                return;
            }
            return;
        }

        // APPLY GUI
        if (viewTitle.equals(ColorUtil.color(applyTitle))) {
            int gemSlot = clampSlotInt(getIntOrDefault("settings.apply-gui.gem-slot", DEFAULT_APPLY_GEM), top.getSize(), DEFAULT_APPLY_GEM, "apply-gui.gem-slot");
            int gearSlot = clampSlotInt(getIntOrDefault("settings.apply-gui.gear-slot", DEFAULT_APPLY_GEAR), top.getSize(), DEFAULT_APPLY_GEAR, "apply-gui.gear-slot");
            int resultSlot = clampSlotInt(getIntOrDefault("settings.apply-gui.result-slot", DEFAULT_APPLY_RESULT), top.getSize(), DEFAULT_APPLY_RESULT, "apply-gui.result-slot");
            int confirm = clampSlotInt(getIntOrDefault("settings.apply-gui.confirm-slot", DEFAULT_APPLY_CONFIRM), top.getSize(), DEFAULT_APPLY_CONFIRM, "apply-gui.confirm-slot");
            int bookSlot = clampSlotInt(getIntOrDefault("settings.apply-gui.book-slot", DEFAULT_APPLY_BOOK), top.getSize(), DEFAULT_APPLY_BOOK, "apply-gui.book-slot");
            int back = clampSlotInt(getIntOrDefault("settings.apply-gui.back-slot", DEFAULT_BACK_SLOT), top.getSize(), DEFAULT_BACK_SLOT, "apply-gui.back-slot");

            Player p = (Player) e.getWhoClicked();
            int rawSlot = e.getRawSlot();

            if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && e.getClickedInventory() instanceof PlayerInventory) {
                ItemStack moving = e.getCurrentItem();
                if (moving == null) return;

                if (enchantManager.isExamined(moving)) {
                    ItemStack atGem = top.getItem(gemSlot);
                    if (atGem == null) {
                        ItemStack toPut = moving.clone(); toPut.setAmount(1);
                        top.setItem(gemSlot, toPut);
                        int remaining = moving.getAmount() - 1;
                        org.bukkit.inventory.Inventory clickedInv = e.getClickedInventory();
                        if (remaining <= 0) { if (clickedInv != null) clickedInv.setItem(e.getSlot(), null); }
                        else { ItemStack rem = moving.clone(); rem.setAmount(remaining); if (clickedInv != null) clickedInv.setItem(e.getSlot(), rem); }
                        return;
                    }
                }

                if (isGear(moving)) {
                    ItemStack atGear = top.getItem(gearSlot);
                    if (atGear == null) {
                        ItemStack toPut = moving.clone(); toPut.setAmount(1);
                        top.setItem(gearSlot, toPut);
                        int remaining = moving.getAmount() - 1;
                        org.bukkit.inventory.Inventory clickedInv = e.getClickedInventory();
                        if (remaining <= 0) { if (clickedInv != null) clickedInv.setItem(e.getSlot(), null); }
                        else { ItemStack rem = moving.clone(); rem.setAmount(remaining); if (clickedInv != null) clickedInv.setItem(e.getSlot(), rem); }
                        return;
                    }
                }
                return;
            }

            if (rawSlot == back) {
                returnAllItemsToPlayer(top, p);
                Bukkit.getScheduler().runTask(plugin, () -> p.openInventory(createMainGUI()));
                return;
            }

            if (rawSlot == bookSlot) return;

            if (rawSlot == resultSlot) {
                // allow player to pick result directly (guard permits this)
                ItemStack cursor = e.getCursor();
                if (cursor != null && cursor.getType() != Material.AIR) { return; }
                return;
            }

            if (rawSlot == confirm) {
                if (!(e.getWhoClicked() instanceof Player)) return;
                Player player = (Player) e.getWhoClicked();

                ItemStack gem = top.getItem(gemSlot);
                ItemStack gear = top.getItem(gearSlot);
                if (gem == null || gear == null) {
                    player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("apply-missing", "&cYou must place gear and an examined gem.")));
                    return;
                }

                Optional<ExaminedInfo> infoOpt = enchantManager.parseExamined(gem);
                if (infoOpt.isEmpty()) {
                    player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("apply-not-examined", "&cThat gem is not examined.")));
                    return;
                }
                ExaminedInfo info = infoOpt.get();

                if (!enchantManager.canApplyEnchant(gear, info.enchantId, info.tier)) {
                    player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("apply-wrong-item", "&cThis enchant cannot be applied to that item (type/tier mismatch).")));
                    return;
                }

                Optional<Integer> existing = enchantManager.getEnchantLevelFromItem(gear, info.enchantId);
                if (existing.isPresent() && existing.get() >= info.level) {
                    String msg = plugin.getMessagesConfig().getString("apply-needs-higher", "&cYou must use a higher-level gem than the one already applied (current: {current}).");
                    msg = msg.replace("{current}", String.valueOf(existing.get()));
                    player.sendMessage(ColorUtil.color(msg));
                    return;
                }

                int cost = getCost("apply");
                if (!chargePlayerLevels(player, cost)) { sendNotEnoughLevels(player, cost); return; }

                int gemAmt = gem.getAmount();
                if (gemAmt <= 1) top.setItem(gemSlot, null);
                else { ItemStack rem = gem.clone(); rem.setAmount(gemAmt - 1); top.setItem(gemSlot, rem); }

                double chance = info.chance;
                boolean success = Math.random() < chance;

                if (success) {
                    ItemStack result = gear.clone();
                    enchantManager.applyEnchantToItem(result, info.enchantId, info.level);
                    top.setItem(resultSlot, result);
                    top.setItem(gearSlot, null);
                    String soundName = plugin.getGuiConfig().getString("apply-gui.sounds.success", "");
                    if (!soundName.isBlank()) try { player.playSound(player.getLocation(), Sound.valueOf(soundName.toUpperCase(Locale.ROOT)), 1.0f, 1.0f); } catch (Throwable ignored) {}
                    player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("apply-success", "&aEnchantment applied successfully!")));
                } else {
                    top.setItem(resultSlot, gear.clone());
                    top.setItem(gearSlot, null);
                    String soundName = plugin.getGuiConfig().getString("apply-gui.sounds.fail", "");
                    if (!soundName.isBlank()) try { player.playSound(player.getLocation(), Sound.valueOf(soundName.toUpperCase(Locale.ROOT)), 1.0f, 1.0f); } catch (Throwable ignored) {}
                    player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("apply-fail", "&cEnchantment failed! Gem was consumed.")));
                }
                return;
            }

            if (rawSlot == gemSlot) {
                ItemStack cursor = e.getCursor();
                if (cursor != null && cursor.getType() != Material.AIR) {
                    if (!enchantManager.isExamined(cursor) || cursor.getAmount() != 1) { return; }
                }
                return;
            }
            if (rawSlot == gearSlot) {
                ItemStack cursor = e.getCursor();
                if (cursor != null && cursor.getType() != Material.AIR) {
                    if (!isGear(cursor) || cursor.getAmount() != 1) { return; }
                }
                return;
            }
            return;
        }

        // BOOST GUI
        if (viewTitle.equals(ColorUtil.color(boostTitle))) {
            int gemSlot = clampSlotInt(getIntOrDefault("settings.boost-gui.gem-slot", DEFAULT_BOOST_GEM), top.getSize(), DEFAULT_BOOST_GEM, "boost-gui.gem-slot");
            List<Integer> dustSlots = sanitizeSlotList(getIntListOrDefault("settings.boost-gui.dust-slots", DEFAULT_BOOST_DUST), top.getSize(), DEFAULT_BOOST_DUST, "boost-gui.dust-slots");
            int confirm = clampSlotInt(getIntOrDefault("settings.boost-gui.confirm-slot", DEFAULT_BOOST_CONFIRM), top.getSize(), DEFAULT_BOOST_CONFIRM, "boost-gui.confirm-slot");
            int bookSlot = clampSlotInt(getIntOrDefault("settings.boost-gui.book-slot", DEFAULT_BOOST_BOOK), top.getSize(), DEFAULT_BOOST_BOOK, "boost-gui.book-slot");
            int back = clampSlotInt(getIntOrDefault("settings.boost-gui.back-slot", DEFAULT_BACK_SLOT), top.getSize(), DEFAULT_BACK_SLOT, "boost-gui.back-slot");

            Player p = (Player) e.getWhoClicked();
            int rawSlot = e.getRawSlot();

            if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && e.getClickedInventory() instanceof PlayerInventory) {
                ItemStack moving = e.getCurrentItem();
                if (moving == null) return;
                if (enchantManager.isExamined(moving)) {
                    ItemStack at = top.getItem(gemSlot);
                    if (at == null) {
                        ItemStack one = moving.clone(); one.setAmount(1); top.setItem(gemSlot, one);
                        int remaining = moving.getAmount() - 1;
                        org.bukkit.inventory.Inventory clickedInv = e.getClickedInventory();
                        if (remaining <= 0) { if (clickedInv != null) clickedInv.setItem(e.getSlot(), null); }
                        else { ItemStack rem = moving.clone(); rem.setAmount(remaining); if (clickedInv != null) clickedInv.setItem(e.getSlot(), rem); }
                        return;
                    }
                }
                if (moving.getAmount() == 1) {
                    for (int s : dustSlots) {
                        ItemStack at = top.getItem(s);
                        if (at == null) {
                            top.setItem(s, moving.clone());
                            org.bukkit.inventory.Inventory clickedInv = e.getClickedInventory();
                            if (clickedInv != null) clickedInv.setItem(e.getSlot(), null);
                            return;
                        }
                    }
                }
                return;
            }

            if (rawSlot == back) {
                returnAllItemsToPlayer(top, p);
                Bukkit.getScheduler().runTask(plugin, () -> p.openInventory(createMainGUI()));
                return;
            }
            if (rawSlot == bookSlot) return;

            if (rawSlot == confirm) {
                // boost confirm action: collect gem + dust, validate, call EnchantManager.boostExaminedGemWithDustList
                ItemStack gem = top.getItem(gemSlot);
                if (gem == null || !enchantManager.isExamined(gem)) {
                    p.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("boost-no-gem", "&cPlace an examined gem in the top-middle slot first.")));
                    return;
                }

                List<ItemStack> dusts = new ArrayList<>();
                for (int s : dustSlots) {
                    ItemStack d = top.getItem(s);
                    if (d != null) dusts.add(d.clone());
                }

                if (dusts.isEmpty()) {
                    p.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("boost-no-dust", "&cPlace dust in the middle row to boost the gem.")));
                    return;
                }

                for (ItemStack d : dusts) {
                    if (d.getAmount() != 1) {
                        p.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("boost-invalid-stack", "&cDust slots only accept single items (no stacks).")));
                        return;
                    }
                }

                ItemStack boosted = enchantManager.boostExaminedGemWithDustList(gem, dusts);
                if (boosted == null) {
                    p.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("boost-wrong-tier", "&cThe dust must match the gem's tier; no boost applied.")));
                    return;
                }

                boosted.setAmount(1);
                top.setItem(gemSlot, boosted);

                for (int s : dustSlots) {
                    ItemStack d = top.getItem(s);
                    if (d != null) top.setItem(s, null);
                }

                p.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("boost-applied", "&aDust applied. New success chance shown on the gem.")));
                return;
            }

            if (rawSlot == gemSlot) {
                ItemStack cursor = e.getCursor();
                if (cursor != null && cursor.getType() != Material.AIR) {
                    if (!enchantManager.isExamined(cursor) || cursor.getAmount() != 1) { return; }
                }
                return;
            }

            if (dustSlots.contains(rawSlot)) {
                ItemStack cursor = e.getCursor();
                if (cursor != null && cursor.getType() != Material.AIR) {
                    if (cursor.getAmount() != 1) { return; }
                }
                return;
            }
            return;
        }

        // REMOVE GUI
        if (viewTitle.equals(ColorUtil.color(removeTitle))) {
            int gearSlot = clampSlotInt(getIntOrDefault("settings.remove-gui.gear-slot", DEFAULT_REMOVE_GEAR), top.getSize(), DEFAULT_REMOVE_GEAR, "remove-gui.gear-slot");
            int resultSlot = clampSlotInt(getIntOrDefault("settings.remove-gui.result-slot", DEFAULT_REMOVE_RESULT), top.getSize(), DEFAULT_REMOVE_RESULT, "remove-gui.result-slot");
            int confirm = clampSlotInt(getIntOrDefault("settings.remove-gui.confirm-slot", DEFAULT_REMOVE_CONFIRM), top.getSize(), DEFAULT_REMOVE_CONFIRM, "remove-gui.confirm-slot");
            int bookSlot = clampSlotInt(getIntOrDefault("settings.remove-gui.book-slot", DEFAULT_REMOVE_BOOK), top.getSize(), DEFAULT_REMOVE_BOOK, "remove-gui.book-slot");
            int back = clampSlotInt(getIntOrDefault("settings.remove-gui.back-slot", DEFAULT_BACK_SLOT), top.getSize(), DEFAULT_BACK_SLOT, "remove-gui.back-slot");

            Player p = (Player) e.getWhoClicked();
            int rawSlot = e.getRawSlot();

            if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && e.getClickedInventory() instanceof PlayerInventory) {
                ItemStack moving = e.getCurrentItem();
                if (moving == null) return;
                if (isGear(moving)) {
                    ItemStack at = top.getItem(gearSlot);
                    if (at == null) {
                        ItemStack one = moving.clone(); one.setAmount(1); top.setItem(gearSlot, one);
                        int remaining = moving.getAmount() - 1;
                        org.bukkit.inventory.Inventory clickedInv = e.getClickedInventory();
                        if (remaining <= 0) { if (clickedInv != null) clickedInv.setItem(e.getSlot(), null); }
                        else { ItemStack rem = moving.clone(); rem.setAmount(remaining); if (clickedInv != null) clickedInv.setItem(e.getSlot(), rem); }
                        return;
                    }
                }
                return;
            }

            if (rawSlot == back) {
                returnAllItemsToPlayer(top, p);
                Bukkit.getScheduler().runTask(plugin, () -> p.openInventory(createMainGUI()));
                return;
            }
            if (rawSlot == bookSlot) return;

            if (rawSlot == confirm) {
                if (!(e.getWhoClicked() instanceof Player)) return;
                Player player = (Player) e.getWhoClicked();

                ItemStack gear = top.getItem(gearSlot);
                if (gear == null) {
                    player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("remove-missing", "&cPlace gear to remove enchant.")));
                    return;
                }

                if (top.getItem(resultSlot) != null) {
                    player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("remove-result-occupied", "&cClear the result slot before removing an enchant.")));
                    return;
                }

                int cost = getCost("remove");
                if (!chargePlayerLevels(player, cost)) { sendNotEnoughLevels(player, cost); return; }

                double gemChance = plugin.getGuiConfig().getDouble("settings.remove-gui.gem-chance", 1.0);
                ItemStack gem = enchantManager.removeRandomEnchantAndCreateGem(gear, gemChance);
                if (gem == null) {
                    player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("remove-none", "&cNo SkyArc enchant found on that item.")));
                    return;
                }

                top.setItem(resultSlot, gem);
                top.setItem(gearSlot, gear);

                String soundName = plugin.getGuiConfig().getString("remove-gui.sounds.success", "");
                if (!soundName.isBlank()) {
                    try { player.playSound(player.getLocation(), Sound.valueOf(soundName.toUpperCase(Locale.ROOT)), 1.0f, 1.0f); } catch (Throwable ignored) {}
                }

                player.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("remove-success", "&aRemoved enchant and created an enchant gem.")));
                return;
            }

            if (rawSlot == resultSlot) {
                ItemStack cursor = e.getCursor();
                if (cursor != null && cursor.getType() != Material.AIR) { return; }
                return;
            }

            if (rawSlot == gearSlot) {
                ItemStack cursor = e.getCursor();
                if (cursor != null && cursor.getType() != Material.AIR) {
                    if (!isGear(cursor) || cursor.getAmount() != 1) { return; }
                }
                return;
            }
            return;
        }

        // TINKERER GUI
        if (viewTitle.equals(ColorUtil.color(tinkTitle))) {
            int confirm = clampSlotInt(getIntOrDefault("settings.tinkerer.confirm-slot", DEFAULT_TINKER_CONFIRM), top.getSize(), DEFAULT_TINKER_CONFIRM, "tinkerer.confirm-slot");
            List<Integer> inputs = sanitizeSlotList(getIntListOrDefault("settings.tinkerer.input-slots", DEFAULT_TINKER_INPUTS), top.getSize(), DEFAULT_TINKER_INPUTS, "tinkerer.input-slots");
            List<Integer> outputs = sanitizeSlotList(getIntListOrDefault("settings.tinkerer.output-slots", DEFAULT_TINKER_OUTPUTS), top.getSize(), DEFAULT_TINKER_OUTPUTS, "tinkerer.output-slots");
            int bookSlot = clampSlotInt(getIntOrDefault("settings.tinkerer.book-slot", DEFAULT_TINKER_BOOK), top.getSize(), DEFAULT_TINKER_BOOK, "tinkerer.book-slot");
            int back = clampSlotInt(getIntOrDefault("settings.tinkerer.back-slot", DEFAULT_BACK_SLOT), top.getSize(), DEFAULT_BACK_SLOT, "tinkerer.back-slot");

            Player p = (Player) e.getWhoClicked();
            int rawSlot = e.getRawSlot();

            if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && e.getClickedInventory() instanceof PlayerInventory) {
                ItemStack moving = e.getCurrentItem();
                if (moving == null) return;
                if (!enchantManager.isExamined(moving)) { return; }
                List<Integer> empties = inputs.stream().filter(s -> top.getItem(s) == null).collect(Collectors.toList());
                if (empties.isEmpty()) { return; }
                int slot = empties.get(0);
                ItemStack one = moving.clone(); one.setAmount(1); top.setItem(slot, one);
                int remaining = moving.getAmount() - 1;
                org.bukkit.inventory.Inventory clickedInv = e.getClickedInventory();
                if (remaining <= 0) { if (clickedInv != null) clickedInv.setItem(e.getSlot(), null); }
                else { ItemStack rem = moving.clone(); rem.setAmount(remaining); if (clickedInv != null) clickedInv.setItem(e.getSlot(), rem); }
                return;
            }

            if (rawSlot == back) {
                returnAllItemsToPlayer(top, p);
                Bukkit.getScheduler().runTask(plugin, () -> p.openInventory(createMainGUI()));
                return;
            }

            if (rawSlot == bookSlot) return;

            if (rawSlot == confirm) {
                List<Integer> emptyOutputs = outputs.stream().filter(s -> top.getItem(s) == null || isGuiDecor(top.getItem(s))).collect(Collectors.toList());
                boolean any = false;
                for (int s : inputs) {
                    ItemStack in = top.getItem(s);
                    if (in == null || !enchantManager.isExamined(in)) continue;
                    int amt = in.getAmount();
                    top.setItem(s, null);
                    for (int i = 0; i < amt; i++) {
                        Optional<ExaminedInfo> infoOpt = enchantManager.parseExamined(in);
                        String tier = infoOpt.map(info -> info.tier == null ? "" : info.tier).orElse("");
                        ItemStack placeholder = makeTinkererPlaceholderWithTier(tier);
                        if (!emptyOutputs.isEmpty()) {
                            int pick = new Random().nextInt(emptyOutputs.size());
                            int outSlot = emptyOutputs.remove(pick);
                            top.setItem(outSlot, placeholder);
                        } else {
                            Map<Integer, ItemStack> left = p.getInventory().addItem(placeholder);
                            if (!left.isEmpty()) left.values().forEach(stack -> p.getWorld().dropItemNaturally(p.getLocation(), stack));
                        }
                    }
                    any = true;
                }
                if (any) p.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("tinkerer.started", "&aTinkering started; check right-side results.")));
                else p.sendMessage(ColorUtil.color(plugin.getMessagesConfig().getString("tinkerer.no-input", "&cPlace examined gems on the left to tinker.")));
                return;
            }

            if (outputs.contains(rawSlot)) {
                ClickType click = e.getClick();
                if (click != ClickType.RIGHT && click != ClickType.SHIFT_RIGHT) return;
                ItemStack out = top.getItem(rawSlot);
                if (out == null) return;
                ItemMeta om = out.getItemMeta();
                if (om == null) return;
                if (!om.getPersistentDataContainer().has(tinkererKey, PersistentDataType.STRING)) return;
                String tier = om.getPersistentDataContainer().get(tinkererKey, PersistentDataType.STRING);
                top.setItem(rawSlot, null);
                TinkererUtils.resolvePlaceholder(plugin, p, tier);
                return;
            }

            if (inputs.contains(rawSlot)) {
                ItemStack cursor = e.getCursor();
                if (cursor != null && cursor.getType() != Material.AIR) {
                    if (!enchantManager.isExamined(cursor) || cursor.getAmount() != 1) { return; }
                }
                return;
            }
            return;
        }
    }

    private ItemStack makeTinkererPlaceholderWithTier(String tier) {
        String matName = getStringOrDefault("settings.tinkerer.result-item.material", "PAPER");
        Material mat = Material.matchMaterial(matName);
        if (mat == null) mat = Material.PAPER;
        ItemStack ph = new ItemStack(mat);
        ItemMeta m = ph.getItemMeta();
        String display = getStringOrDefault("settings.tinkerer.result-item.name", "&eTinkered Result");
        m.setDisplayName(ColorUtil.color(display));
        List<String> lore = getStringListOrDefault("settings.tinkerer.result-item.lore", List.of("&7Right-click to resolve into dust or failed dust.", "&7Tier: {tier}"));
        List<String> replaced = new ArrayList<>();
        for (String line : lore) replaced.add(ColorUtil.color(line.replace("{tier}", tier == null || tier.isBlank() ? "unknown" : tier)));
        m.setLore(replaced);
        m.getPersistentDataContainer().set(tinkererKey, PersistentDataType.STRING, tier == null ? "" : tier);
        ph.setItemMeta(m);
        return ph;
    }

    private void returnAllItemsToPlayer(Inventory top, Player player) {
        if (top == null || player == null) return;
        List<ItemStack> toReturn = new ArrayList<>();
        Predicate<ItemStack> isGuiDecor = is -> {
            if (is == null) return false;
            if (!is.hasItemMeta()) return false;
            ItemMeta im = is.getItemMeta();
            return im.getPersistentDataContainer().has(guiKey, PersistentDataType.STRING);
        };

        List<Integer> examineInputs = sanitizeSlotList(getIntListOrDefault("settings.examine-gui.input-slots", DEFAULT_EXAMINE_INPUT), top.getSize(), DEFAULT_EXAMINE_INPUT, "examine-gui.input-slots");
        for (int s : examineInputs) {
            ItemStack it = top.getItem(s);
            if (it != null && !isGuiDecor.test(it)) { toReturn.add(it); }
            top.setItem(s, null);
        }

        int applyGem = clampSlotInt(getIntOrDefault("settings.apply-gui.gem-slot", DEFAULT_APPLY_GEM), top.getSize(), DEFAULT_APPLY_GEM, "apply-gui.gem-slot");
        int applyGear = clampSlotInt(getIntOrDefault("settings.apply-gui.gear-slot", DEFAULT_APPLY_GEAR), top.getSize(), DEFAULT_APPLY_GEAR, "apply-gui.gear-slot");
        int applyResult = clampSlotInt(getIntOrDefault("settings.apply-gui.result-slot", DEFAULT_APPLY_RESULT), top.getSize(), DEFAULT_APPLY_RESULT, "apply-gui.result-slot");
        ItemStack gem = top.getItem(applyGem); if (gem != null && !isGuiDecor.test(gem)) { toReturn.add(gem); } top.setItem(applyGem, null);
        ItemStack gear = top.getItem(applyGear); if (gear != null && !isGuiDecor.test(gear)) { toReturn.add(gear); } top.setItem(applyGear, null);
        ItemStack result = top.getItem(applyResult); if (result != null && !isGuiDecor.test(result)) { toReturn.add(result); } top.setItem(applyResult, null);

        int boostGem = clampSlotInt(getIntOrDefault("settings.boost-gui.gem-slot", DEFAULT_BOOST_GEM), top.getSize(), DEFAULT_BOOST_GEM, "boost-gui.gem-slot");
        List<Integer> boostDust = sanitizeSlotList(getIntListOrDefault("settings.boost-gui.dust-slots", DEFAULT_BOOST_DUST), top.getSize(), DEFAULT_BOOST_DUST, "boost-gui.dust-slots");
        ItemStack bg = top.getItem(boostGem); if (bg != null && !isGuiDecor.test(bg)) { toReturn.add(bg); } top.setItem(boostGem, null);
        for (int s : boostDust) { ItemStack d = top.getItem(s); if (d != null && !isGuiDecor.test(d)) { toReturn.add(d); } top.setItem(s, null); }

        int remGear = clampSlotInt(getIntOrDefault("settings.remove-gui.gear-slot", DEFAULT_REMOVE_GEAR), top.getSize(), DEFAULT_REMOVE_GEAR, "remove-gui.gear-slot");
        int remResult = clampSlotInt(getIntOrDefault("settings.remove-gui.result-slot", DEFAULT_REMOVE_RESULT), top.getSize(), DEFAULT_REMOVE_RESULT, "remove-gui.result-slot");
        ItemStack rg = top.getItem(remGear); if (rg != null && !isGuiDecor.test(rg)) { toReturn.add(rg); } top.setItem(remGear, null);
        ItemStack rr = top.getItem(remResult); if (rr != null && !isGuiDecor.test(rr)) { toReturn.add(rr); } top.setItem(remResult, null);

        List<Integer> tinkInputs = sanitizeSlotList(getIntListOrDefault("settings.tinkerer.input-slots", DEFAULT_TINKER_INPUTS), top.getSize(), DEFAULT_TINKER_INPUTS, "tinkerer.input-slots");
        List<Integer> tinkOutputs = sanitizeSlotList(getIntListOrDefault("settings.tinkerer.output-slots", DEFAULT_TINKER_OUTPUTS), top.getSize(), DEFAULT_TINKER_OUTPUTS, "tinkerer.output-slots");
        for (int s : tinkInputs) { ItemStack it = top.getItem(s); if (it != null && !isGuiDecor.test(it)) { toReturn.add(it); } top.setItem(s, null); }
        for (int s : tinkOutputs) { ItemStack it = top.getItem(s); if (it != null && !isGuiDecor.test(it)) { toReturn.add(it); } top.setItem(s, null); }

        if (!toReturn.isEmpty()) {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(toReturn.toArray(new ItemStack[0]));
            if (!leftover.isEmpty()) leftover.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top == null) return;
        HumanEntity he = e.getPlayer();
        if (!(he instanceof Player)) return;
        Player p = (Player) he;

        String examineTitle = getStringOrDefault("settings.examine-gui.title", "&aExamine Enchantment");
        String applyTitle = getStringOrDefault("settings.apply-gui.title", "&bApply Enchantment");
        String boostTitle = getStringOrDefault("settings.boost-gui.title", "&eBoost Enchantment");
        String removeTitle = getStringOrDefault("settings.remove-gui.title", "&cRemove Enchantment");
        String tinkTitle = getStringOrDefault("settings.tinkerer.title", "&6Tinkerer");
        String title = e.getView().getTitle();

        if (title.equals(ColorUtil.color(examineTitle)) ||
            title.equals(ColorUtil.color(applyTitle)) ||
            title.equals(ColorUtil.color(boostTitle)) ||
            title.equals(ColorUtil.color(removeTitle)) ||
            title.equals(ColorUtil.color(tinkTitle))) {
            returnAllItemsToPlayer(top, p);
        }
    }

    // --- utilities
    private ItemStack makeGUIItem(Material material, String displayName) {
        if (material == null) material = Material.STONE;
        ItemStack item = new ItemStack(material);
        ItemMeta m = item.getItemMeta();
        if (m != null) {
            m.setDisplayName(displayName == null ? " " : displayName);
            m.getPersistentDataContainer().set(guiKey, PersistentDataType.STRING, "true");
            item.setItemMeta(m);
        }
        return item;
    }

    private void setGuiItem(Inventory inv, String path) {
        FileConfiguration cfg = plugin.getGuiConfig();
        if (cfg == null) return;
        if (!cfg.isConfigurationSection(path)) return;
        ConfigurationSection sec = cfg.getConfigurationSection(path);
        if (sec == null) return;
        Material mat = Material.matchMaterial(sec.getString("material", "STONE"));
        int slot = sec.getInt("slot", 13);
        String name = sec.getString("name", " ");
        List<String> lore = sec.getStringList("lore");
        ItemStack item = makeGUIItem(mat, ColorUtil.color(name));
        if (!lore.isEmpty()) {
            ItemMeta meta = item.getItemMeta();
            meta.setLore(ColorUtil.colorList(lore));
            item.setItemMeta(meta);
        }
        if (slot >= 0 && slot < inv.getSize()) inv.setItem(slot, item);
    }

    private int getCost(String key) { FileConfiguration cfg = plugin.getGuiConfig(); if (cfg == null) return 0; return cfg.getInt("settings.costs." + key, 0); }
    private boolean chargePlayerLevels(Player p, int cost) { if (cost <= 0) return true; if (p.getLevel() < cost) return false; p.giveExpLevels(-cost); return true; }
    private void sendNotEnoughLevels(Player p, int cost) { String msg = plugin.getMessagesConfig().getString("not-enough-levels", "&cYou need {amount} levels to perform this action."); msg = msg.replace("{amount}", String.valueOf(cost)); p.sendMessage(ColorUtil.color(msg)); }

    private boolean isGear(ItemStack item) {
        if (item == null) return false;
        Material mat = item.getType();
        String name = mat.name().toUpperCase(Locale.ROOT);
        if (name.endsWith("_SWORD") || name.endsWith("_AXE") || name.endsWith("_PICKAXE") ||
            name.endsWith("_HOE") || name.endsWith("_SHOVEL") ||
            name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") ||
            name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")) return true;
        return mat == Material.FISHING_ROD;
    }

    // The missing helper — checks whether an item is GUI decorative (stamped with guiKey)
    private boolean isGuiDecor(ItemStack is) {
        if (is == null) return false;
        if (!is.hasItemMeta()) return false;
        ItemMeta m = is.getItemMeta();
        return m.getPersistentDataContainer().has(guiKey, PersistentDataType.STRING);
    }
}