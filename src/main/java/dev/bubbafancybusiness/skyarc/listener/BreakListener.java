package dev.bubbafancybusiness.skyarc.listener;

import dev.bubbafancybusiness.skyarc.SkyArcEnchants;
import dev.bubbafancybusiness.skyarc.hook.SkyArcFarmingHook;
import dev.bubbafancybusiness.skyarc.manager.EnchantManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/**
 * BreakListener using SAF: gives SAF drops to player and marks plantable drops with PDC only.
 *
 * Mirrors EnchantEffectsListener changes to ensure no visible differences from SAF drops.
 */
public class BreakListener implements Listener {

    private final SkyArcEnchants plugin;
    private final EnchantManager enchantManager;
    private final NamespacedKey unplantableKey;
    private final Set<Material> PLANTABLE_MATERIALS = Set.of(
            Material.POTATO,
            Material.CARROT,
            Material.BEETROOT,
            Material.WHEAT_SEEDS,
            Material.BEETROOT_SEEDS,
            Material.NETHER_WART,
            Material.SUGAR_CANE,
            Material.BAMBOO
    );

    public BreakListener(SkyArcEnchants plugin) {
        this.plugin = plugin;
        this.enchantManager = plugin.getEnchantManager();
        this.unplantableKey = new NamespacedKey(plugin, "skyarc_unplantable");
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (e.isCancelled()) return;
        Player player = e.getPlayer();
        if (player == null) return;
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null) return;

        Block broken = e.getBlock();
        Material mat = broken.getType();

        enchantManager.getEnchant("arcane-harvest").ifPresent(def -> {
            enchantManager.getEnchantLevelFromItem(hand, def.getId()).ifPresent(level -> {
                int radius = Math.max(0, def.getRadius());
                if (isAgeableCrop(mat)) {
                    if (!isFullyGrown(broken)) return;
                    List<Block> neighbors = collectNeighbors(broken, mat, radius);
                    processNeighbors(neighbors, mat, hand, player);
                } else if (isVertical(mat)) {
                    List<Block> neighbors = collectVerticalNeighbors(broken, mat, radius);
                    processNeighbors(neighbors, mat, hand, player);
                }
            });
        });
    }

    private List<Block> collectNeighbors(Block origin, Material mat, int radius) {
        List<Block> out = new ArrayList<>();
        int bx = origin.getX();
        int by = origin.getY();
        int bz = origin.getZ();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx == 0 && dz == 0) continue;
                Block b = origin.getWorld().getBlockAt(bx + dx, by, bz + dz);
                if (b.getType() == mat && isFullyGrown(b)) out.add(b);
            }
        }
        return out;
    }

    private List<Block> collectVerticalNeighbors(Block origin, Material mat, int radius) {
        Set<Block> out = new HashSet<>();
        int bx = origin.getX();
        int by = origin.getY();
        int bz = origin.getZ();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx == 0 && dz == 0) continue;
                Block sample = origin.getWorld().getBlockAt(bx + dx, by, bz + dz);
                if (sample.getType() != mat) continue;
                Block walker = sample;
                while (walker.getY() > 0 && walker.getWorld().getBlockAt(walker.getX(), walker.getY()-1, walker.getZ()).getType() == mat) {
                    walker = walker.getWorld().getBlockAt(walker.getX(), walker.getY()-1, walker.getZ());
                }
                int baseY = walker.getY();
                for (int y = baseY+1; y < origin.getWorld().getMaxHeight(); y++) {
                    Block b = origin.getWorld().getBlockAt(sample.getX(), y, sample.getZ());
                    if (b.getType() == mat) out.add(b);
                    else break;
                }
            }
        }
        return new ArrayList<>(out);
    }

    private void processNeighbors(List<Block> blocks, Material mat, ItemStack hand, Player player) {
        SkyArcFarmingHook saf = plugin.getSafHook();
        boolean haveSaf = saf != null && saf.isAvailable();
        for (Block b : blocks) {
            try {
                if (haveSaf) {
                    List<ItemStack> drops = saf.computeDropsForHarvest(mat, 1);
                    Location at = b.getLocation().add(0.5,0.5,0.5);
                    for (ItemStack d : drops) {
                        if (d == null) continue;
                        ItemStack copy = d.clone();
                        if (copy.hasItemMeta() && PLANTABLE_MATERIALS.contains(copy.getType())) {
                            var meta = copy.getItemMeta();
                            if (meta != null) {
                                meta.getPersistentDataContainer().set(unplantableKey, PersistentDataType.STRING, "true");
                                copy.setItemMeta(meta);
                            }
                        }
                        Map<Integer, ItemStack> leftover = player.getInventory().addItem(copy);
                        if (!leftover.isEmpty()) leftover.values().forEach(stack -> b.getWorld().dropItemNaturally(at, stack));
                    }
                    ItemStack seed = saf.seedFor(mat);
                    if (seed != null && seed.getType() != Material.AIR) {
                        attemptReplant(b, mat, seed);
                    } else {
                        try { b.setType(Material.AIR, false); } catch (Throwable ignored) { b.setType(Material.AIR); }
                    }
                } else {
                    b.breakNaturally(hand);
                }
            } catch (Throwable t) {
                try { b.breakNaturally(hand); } catch (Throwable ignored) {}
                plugin.getLogger().warning("BreakListener failed processing neighbor: " + t.getMessage());
            }
        }
    }

    /**
     * Map seed item Material to the block Material that should be placed for replanting.
     * Returns null if no mapping is known.
     */
    private Material seedItemToBlock(Material seedItem, Material cropMaterial) {
        if (seedItem == null) return null;
        switch (seedItem) {
            case WHEAT_SEEDS: return Material.WHEAT;
            case POTATO: return Material.POTATOES;
            case CARROT: return Material.CARROTS;
            case BEETROOT_SEEDS: return Material.BEETROOTS;
            case BEETROOT: return Material.BEETROOTS;
            case NETHER_WART: return Material.NETHER_WART;
            case SUGAR_CANE: return Material.SUGAR_CANE;
            case BAMBOO: return Material.BAMBOO;
            default:
                if (seedItem == cropMaterial) return cropMaterial;
                return null;
        }
    }

    private void attemptReplant(Block b, Material mat, ItemStack seed) {
        try {
            if (seed == null || seed.getType() == Material.AIR) {
                b.setType(Material.AIR, false);
                return;
            }
            Material seedMat = seed.getType();
            Material blockToPlace = seedItemToBlock(seedMat, mat);

            if (blockToPlace == null) {
                b.setType(Material.AIR, false);
                return;
            }

            if (isAgeableCrop(mat) && blockToPlace == Material.WHEAT) {
                b.setType(blockToPlace, false);
                if (b.getBlockData() instanceof Ageable) {
                    Ageable a = (Ageable) b.getBlockData();
                    a.setAge(0);
                    b.setBlockData(a, false);
                }
                return;
            }

            if (isAgeableCrop(mat)) {
                b.setType(blockToPlace, false);
                if (b.getBlockData() instanceof Ageable) {
                    Ageable a = (Ageable) b.getBlockData();
                    a.setAge(0);
                    b.setBlockData(a, false);
                }
                return;
            }

            if (mat == Material.NETHER_WART && blockToPlace == Material.NETHER_WART) {
                Block below = b.getWorld().getBlockAt(b.getX(), b.getY()-1, b.getZ());
                if (below.getType() == Material.SOUL_SAND) b.setType(Material.NETHER_WART, false);
                else b.setType(Material.AIR, false);
                return;
            }

            if ((mat == Material.SUGAR_CANE && blockToPlace == Material.SUGAR_CANE)
                    || (mat == Material.BAMBOO && blockToPlace == Material.BAMBOO)) {
                Block below = b.getWorld().getBlockAt(b.getX(), b.getY()-1, b.getZ());
                if (below.getType().isSolid()) b.setType(blockToPlace, false);
                else b.setType(Material.AIR, false);
                return;
            }

            b.setType(Material.AIR, false);
        } catch (Throwable ignored) {
            try { b.setType(Material.AIR); } catch (Throwable ignored2) {}
        }
    }

    private boolean isAgeableCrop(Material m) {
        return m == Material.WHEAT || m == Material.CARROTS || m == Material.POTATOES || m == Material.BEETROOTS || m == Material.NETHER_WART;
    }

    private boolean isVertical(Material m) {
        return m == Material.SUGAR_CANE || m == Material.BAMBOO;
    }

    private boolean isFullyGrown(Block b) {
        if (b == null) return false;
        Material t = b.getType();
        if (isVertical(t)) return true;
        if (b.getBlockData() instanceof Ageable) {
            Ageable a = (Ageable) b.getBlockData();
            return a.getAge() >= a.getMaximumAge();
        }
        return false;
    }
}