package me.reil.voidrift.integration;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;

/**
 * Optional SopCustomBlocks integration. Allows placing/removing custom blocks in event arenas
 * (decorations, objectives, etc.) and generating custom block items for loot.
 */
public final class SopCustomBlocksHook {

    private final JavaPlugin plugin;
    private boolean available;
    private Object blockManager;
    private Method getBlockMethod;
    private Method addBlockMethod;
    private Method breakBlockMethod;
    private Method generateItemMethod;
    private Class<?> modelApi;

    public SopCustomBlocksHook(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        available = false;
        blockManager = null;
        modelApi = null;
        Plugin customBlocksPlugin = Bukkit.getPluginManager().getPlugin("SopCustomBlocks");
        if (customBlocksPlugin == null || !customBlocksPlugin.isEnabled()) return;

        try {
            try {
                Class<?> api =
                        Class.forName(
                                "net.enelson.sopli.customblocks.SopCustomBlocksAPI",
                                true,
                                customBlocksPlugin.getClass().getClassLoader());
                getBlockMethod = api.getMethod("getBlock", Location.class);
                addBlockMethod =
                        api.getMethod(
                                "placeBlock",
                                String.class,
                                Location.class,
                                float.class,
                                float.class);
                breakBlockMethod = api.getMethod("removeBlock", Location.class);
                generateItemMethod = api.getMethod("getBlockItem", String.class);
                modelApi = api;
                available = true;
                plugin.getLogger().info("SopCustomBlocks public API connected.");
                return;
            } catch (ClassNotFoundException | NoSuchMethodException legacy) {
                modelApi = null;
            }
            Method getBlockManager = customBlocksPlugin.getClass().getMethod("getBlockManager");
            blockManager = getBlockManager.invoke(customBlocksPlugin);
            getBlockMethod = blockManager.getClass().getMethod("getBlock", Location.class);
            addBlockMethod =
                    blockManager
                            .getClass()
                            .getMethod(
                                    "addBlock",
                                    String.class,
                                    Location.class,
                                    float.class,
                                    float.class);
            Class<?> customBlockClass =
                    Class.forName("net.enelson.sopcustomblocks.managers.blocks.CustomBlock");
            breakBlockMethod =
                    blockManager
                            .getClass()
                            .getMethod(
                                    "breakBlock", customBlockClass, org.bukkit.entity.Player.class);
            Class<?> utilsClass = Class.forName("net.enelson.sopcustomblocks.utils.Utils");
            generateItemMethod = utilsClass.getMethod("generateItem", String.class);
            available = true;
            plugin.getLogger().info("SopCustomBlocks detected - custom blocks enabled.");
        } catch (Exception e) {
            plugin.getLogger()
                    .warning("SopCustomBlocks found but API not compatible: " + e.getMessage());
        }
    }

    public java.util.Set<String> ids() {
        Plugin owner = Bukkit.getPluginManager().getPlugin("SopCustomBlocks");
        if (owner == null || !available) return java.util.Collections.emptySet();
        java.io.File file = new java.io.File(owner.getDataFolder(), "blocks.yml");
        if (!file.isFile()) return java.util.Collections.emptySet();
        return new java.util.LinkedHashSet<>(
                me.reil.voidrift.config.StrictYaml.load(file).getKeys(false));
    }

    public boolean isAvailable() {
        return available;
    }

    /** Place a custom block at a location. */
    public boolean placeBlock(String blockId, Location location) {
        if (!available || blockId == null || location == null) return false;
        try {
            if (isCustomBlock(location) || getItem(blockId) == null) return false;
            addBlockMethod.invoke(
                    modelApi == null ? blockManager : null, blockId, location, 0.0f, 0.0f);
            return isCustomBlock(location);
        } catch (Exception e) {
            plugin.getLogger()
                    .warning("Failed to place custom block '" + blockId + "': " + e.getMessage());
            return false;
        }
    }

    /** Remove a custom block at a location. */
    public boolean removeBlock(Location location) {
        if (!available || location == null) return false;
        try {
            Object customBlock =
                    getBlockMethod.invoke(modelApi == null ? blockManager : null, location);
            if (customBlock == null) return false;
            if (modelApi != null) {
                removing = location.clone();
                try {
                    return Boolean.TRUE.equals(breakBlockMethod.invoke(null, location));
                } finally {
                    removing = null;
                }
            }
            breakBlockMethod.invoke(blockManager, customBlock, null);
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to remove custom block: " + e.getMessage());
            return false;
        }
    }

    /** Check if a location has a custom block. */
    public boolean isCustomBlock(Location location) {
        if (!available || location == null) return false;
        try {
            Object customBlock =
                    getBlockMethod.invoke(modelApi == null ? blockManager : null, location);
            return customBlock != null;
        } catch (Exception e) {
            return false;
        }
    }

    private Location removing;

    @SuppressWarnings({"unchecked", "rawtypes"})
    public void protectBlocks(java.util.function.Predicate<Location> protectedAt) {
        if (!available) return;
        try {
            Plugin owner = Bukkit.getPluginManager().getPlugin("SopCustomBlocks");
            Class<? extends org.bukkit.event.Event> type =
                    (Class)
                            Class.forName(
                                    "net.enelson.sopcustomblocks.api.event.SopCustomBlockBreakEvent",
                                    true,
                                    owner.getClass().getClassLoader());
            Bukkit.getPluginManager()
                    .registerEvent(
                            type,
                            new org.bukkit.event.Listener() {},
                            org.bukkit.event.EventPriority.HIGHEST,
                            (listener, event) -> {
                                try {
                                    Object block =
                                            event.getClass()
                                                    .getMethod("getCustomBlock")
                                                    .invoke(event);
                                    Location at =
                                            (Location)
                                                    block.getClass()
                                                            .getMethod("getLocation")
                                                            .invoke(block);
                                    if (removing != null
                                            && removing.getWorld().equals(at.getWorld())
                                            && removing.getBlockX() == at.getBlockX()
                                            && removing.getBlockY() == at.getBlockY()
                                            && removing.getBlockZ() == at.getBlockZ()) return;
                                    if (protectedAt.test(at))
                                        ((org.bukkit.event.Cancellable) event).setCancelled(true);
                                } catch (ReflectiveOperationException error) {
                                    throw new org.bukkit.event.EventException(error);
                                }
                            },
                            plugin,
                            false);
        } catch (ReflectiveOperationException error) {
            plugin.getLogger()
                    .warning("Защита событий SopCustomBlocks недоступна: " + error.getMessage());
        }
    }

    public String getBlockId(Location location) {
        if (!available || location == null) return null;
        try {
            Object block = getBlockMethod.invoke(modelApi == null ? blockManager : null, location);
            return block == null
                    ? null
                    : String.valueOf(block.getClass().getMethod("getId").invoke(block));
        } catch (ReflectiveOperationException error) {
            return null;
        }
    }

    public boolean isVisualEntity(Location location, org.bukkit.entity.Entity entity) {
        if (!available || location == null || entity == null) return false;
        try {
            Object block = getBlockMethod.invoke(modelApi == null ? blockManager : null, location);
            if (block == null) return false;
            Object visual = block.getClass().getMethod("getEntity").invoke(block);
            return visual instanceof org.bukkit.entity.Entity
                    && ((org.bukkit.entity.Entity) visual)
                            .getUniqueId()
                            .equals(entity.getUniqueId());
        } catch (ReflectiveOperationException error) {
            return false;
        }
    }

    /** The original visual remains owned by SopCustomBlocks, even while animated. */
    public org.bukkit.entity.Entity visualEntity(Location location) {
        if (!available || location == null) return null;
        try {
            Object block = getBlockMethod.invoke(modelApi == null ? blockManager : null, location);
            Object visual =
                    block == null ? null : block.getClass().getMethod("getEntity").invoke(block);
            return visual instanceof org.bukkit.entity.Entity
                    ? (org.bukkit.entity.Entity) visual
                    : null;
        } catch (ReflectiveOperationException error) {
            return null;
        }
    }

    public float rotationYaw(Location location) {
        if (!available || location == null) return 0;
        try {
            Object block = getBlockMethod.invoke(modelApi == null ? blockManager : null, location);
            return block == null
                    ? 0
                    : ((Number) block.getClass().getMethod("getRotationYaw").invoke(block))
                            .floatValue();
        } catch (ReflectiveOperationException error) {
            return 0;
        }
    }

    /** Generate a custom block item (for loot/rewards). */
    public ItemStack getItem(String blockId) {
        if (!available || generateItemMethod == null || blockId == null) return null;
        try {
            Object item = generateItemMethod.invoke(null, blockId);
            return item instanceof ItemStack ? ((ItemStack) item).clone() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
