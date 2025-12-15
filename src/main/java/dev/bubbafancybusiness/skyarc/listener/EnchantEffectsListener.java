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
 * Arcane Harvest effects using SkyArcFarming integration.
 *
 * Ensures:
 *  - Drops given to players are exact copies of SAF drops (no visible changes).
 *  - Items that could be used for replanting are marked via PDC only (no lore edits).
 *  - Neighbor crop blocks are removed after giving drops to prevent duplication.
 *  - Replanting occurs only when SAF provides a seed (seedFor != null && seed != AIR).
 *  - Seed item -> block mapping is applied so replanting places the correct crop block.
 */
public class EnchantEffectsListener implements Listener {

    private final SkyArcEnchants plugin;
    private final EnchantManager enchantManager;
    private final NamespacedKey unplantableKey;
    // materials that are sensibly used to replant; we will mark only these with PDC to prevent replanting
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

    public EnchantEffectsListener(SkyArcEnchants plugin) {
        this.plugin = plugin;
        this.enchantManager = plugin.getEnchantManager();
        this.unplantableKey = new NamespacedKey(plugin, "skyarc_unplantable");
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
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
                    List<Block> neighbors = collectSameLevelNeighbors(broken, mat, radius);
                    handleHarvestNeighbors(player, hand, neighbors, mat);
                    return;
                }

                if (isVerticalPlant(mat)) {
                    List<Block> neighborPieces = collectVerticalNeighborPieces(broken, mat, radius);
                    handleHarvestNeighbors(player, hand, neighborPieces, mat);
                    return;
                }
            });
        });
    }

    private List<Block> collectSameLevelNeighbors(Block origin, Material mat, int radius) {
        List<Block> out = new ArrayList<>();
        int bx = origin.getX();
        int by = origin.getY();
        int bz = origin.getZ();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx == 0 && dz == 0) continue;
                Block b = origin.getWorld().getBlockAt(bx + dx, by, bz + dz);
                if (b.getType() != mat) continue;
                if (!isFullyGrown(b)) continue;
                out.add(b);
            }
        }
        return out;
    }

    private List<Block> collectVerticalNeighborPieces(Block origin, Material mat, int radius) {
        Set<Block> out = new HashSet<>();
        int bx = origin.getX();
        int by = origin.getY();
        int bz = origin.getZ();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx == 0 && dz == 0) continue;
                int colX = bx + dx;
                int colZ = bz + dz;
                Block sample = origin.getWorld().getBlockAt(colX, by, colZ);
                if (sample.getType() != mat) continue;
                Block walker = sample;
                while (walker.getY() > 0 && walker.getWorld().getBlockAt(walker.getX(), walker.getY() - 1, walker.getZ()).getType() == mat) {
                    walker = walker.getWorld().getBlockAt(walker.getX(), walker.getY() - 1, walker.getZ());
                }
                int baseY = walker.getY();
                for (int y = baseY + 1; y < origin.getWorld().getMaxHeight(); y++) {
                    Block b = origin.getWorld().getBlockAt(colX, y, colZ);
                    if (b.getType() == mat) out.add(b);
                    else break;
                }
            }
        }
        return new ArrayList<>(out);
    }

    private void handleHarvestNeighbors(Player player, ItemStack hand, Collection<Block> blocks, Material cropMaterial) {
        SkyArcFarmingHook saf = plugin.getSafHook();
        boolean safAvailable = saf != null && saf.isAvailable();

        for (Block nb : blocks) {
            try {
                if (safAvailable) {
                    // 1) request exact SAF drops
                    List<ItemStack> drops = saf.computeDropsForHarvest(cropMaterial, 1);

                    // 2) give each drop to the player — preserve display/lore exactly.
                    //    Only set invisible PDC on plantable materials (no visible changes).
                    Location at = nb.getLocation().add(0.5, 0.5, 0.5);
                    for (ItemStack d : drops) {
                        if (d == null) continue;
                        ItemStack toGive = d.clone(); // clone to avoid mutating SAF's own object
                        if (toGive.hasItemMeta() && PLANTABLE_MATERIALS.contains(toGive.getType())) {
                            var meta = toGive.getItemMeta();
                            if (meta != null) {
                                meta.getPersistentDataContainer().set(unplantableKey, PersistentDataType.STRING, "true");
                                toGive.setItemMeta(meta);
                            }
                        }
                        Map<Integer, ItemStack> left = player.getInventory().addItem(toGive);
                        if (!left.isEmpty()) left.values().forEach(stack -> nb.getWorld().dropItemNaturally(at, stack));
                    }

                    // 3) replant only if SAF provides a seed for this crop; otherwise remove the block.
                    ItemStack seed = saf.seedFor(cropMaterial);
                    if (seed != null && seed.getType() != Material.AIR) {
                        attemptReplant(nb, cropMaterial, seed);
                    } else {
                        // remove block without vanilla drops (we already gave SAF drops)
                        try { nb.setType(Material.AIR, false); } catch (Throwable ignored) { nb.setType(Material.AIR); }
                    }
                } else {
                    // fallback: vanilla breaking (drops naturally, block removed)
                    nb.breakNaturally(hand);
                }
            } catch (Throwable t) {
                try { nb.breakNaturally(hand); } catch (Throwable ignored) {}
                plugin.getLogger().warning("Arcane Harvest: failed processing neighbor block: " + t.getMessage());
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
                // If SAF returns a block material already (rare), try to use it if it matches cropMaterial
                if (seedItem == cropMaterial) return cropMaterial;
                return null;
        }
    }

    private void attemptReplant(Block b, Material cropMaterial, ItemStack seed) {
        try {
            if (seed == null || seed.getType() == Material.AIR) {
                b.setType(Material.AIR, false);
                return;
            }

            Material seedMat = seed.getType();
            Material blockToPlace = seedItemToBlock(seedMat, cropMaterial);

            if (blockToPlace == null) {
                // fallback: remove the block (we can't determine appropriate block to plant)
                b.setType(Material.AIR, false);
                return;
            }

            if (isAgeableCrop(cropMaterial) && blockToPlace == Material.WHEAT) {
                // Wheat: set wheat block and age 0
                b.setType(blockToPlace, false);
                if (b.getBlockData() instanceof Ageable) {
                    Ageable a = (Ageable) b.getBlockData();
                    a.setAge(0);
                    b.setBlockData(a, false);
                }
                return;
            }

            // For ageable crops other than wheat, set block and age 0
            if (isAgeableCrop(cropMaterial)) {
                b.setType(blockToPlace, false);
                if (b.getBlockData() instanceof Ageable) {
                    Ageable a = (Ageable) b.getBlockData();
                    a.setAge(0);
                    b.setBlockData(a, false);
                }
                return;
            }

            // Nether wart
            if (cropMaterial == Material.NETHER_WART && blockToPlace == Material.NETHER_WART) {
                Block below = b.getWorld().getBlockAt(b.getX(), b.getY() - 1, b.getZ());
                if (below.getType() == Material.SOUL_SAND) {
                    b.setType(Material.NETHER_WART, false);
                } else {
                    b.setType(Material.AIR, false);
                }
                return;
            }

            // Sugar cane / bamboo
            if ((cropMaterial == Material.SUGAR_CANE && blockToPlace == Material.SUGAR_CANE)
                    || (cropMaterial == Material.BAMBOO && blockToPlace == Material.BAMBOO)) {
                Block below = b.getWorld().getBlockAt(b.getX(), b.getY() - 1, b.getZ());
                if (below.getType().isSolid()) {
                    b.setType(blockToPlace, false);
                } else {
                    b.setType(Material.AIR, false);
                }
                return;
            }

            // default
            b.setType(Material.AIR, false);
        } catch (Throwable ignored) {
            try { b.setType(Material.AIR); } catch (Throwable ignored2) {}
        }
    }

    private boolean isAgeableCrop(Material m) {
        return m == Material.WHEAT ||
               m == Material.CARROTS ||
               m == Material.POTATOES ||
               m == Material.BEETROOTS ||
               m == Material.NETHER_WART;
    }

    private boolean isVerticalPlant(Material m) {
        return m == Material.SUGAR_CANE || m == Material.BAMBOO;
    }

    private boolean isFullyGrown(Block b) {
        if (b == null) return false;
        Material t = b.getType();
        if (isVerticalPlant(t)) return true;
        if (b.getBlockData() instanceof Ageable) {
            Ageable a = (Ageable) b.getBlockData();
            return a.getAge() >= a.getMaximumAge();
        }
        return false;
    }
}