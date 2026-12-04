package me.reil.voidrift.loot;

import me.reil.voidrift.VoidRiftPlugin;

import net.enelson.sopli.lib.models.AnimatedModel;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * Optional catalog models overlay real authoritative chests; declined packs retain vanilla chests.
 */
public final class SopChestVisuals implements Listener, AutoCloseable {
    private final VoidRiftPlugin plugin;
    private final LootChestManager loot;
    private final FantasyBossChests packs;
    private final Map<Location, Visual> models = new LinkedHashMap<>();
    private final BukkitTask syncTask;

    private static final class Visual {
        Location at;
        AnimatedModel model;
        Entity original;
        Set<UUID> viewers = new HashSet<>();
    }

    public SopChestVisuals(VoidRiftPlugin plugin, LootChestManager loot, FantasyBossChests packs) {
        this.plugin = plugin;
        this.loot = loot;
        this.packs = packs;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        syncTask =
                Bukkit.getScheduler()
                        .runTaskTimer(
                                plugin,
                                () -> {
                                    for (Visual model : new ArrayList<>(models.values())) {
                                        if (model.model.isClosed()) remove(model.at);
                                        else
                                            for (Player p : Bukkit.getOnlinePlayers())
                                                sync(p, model);
                                    }
                                },
                                20L,
                                20L);
    }

    public void add(Location at, String id) {
        add(at, id, null);
    }

    public void addCustomBlock(Location at, String blockId) {
        String id = plugin.getModelManager().animationForBlock(blockId);
        if (id == null) return;
        Entity original = plugin.getSopCustomBlocksHook().visualEntity(at);
        if (original == null) return;
        Location oriented = at.clone();
        oriented.setYaw(plugin.getSopCustomBlocksHook().rotationYaw(at));
        add(oriented, id, original);
    }

    private void add(Location at, String id, Entity original) {
        Location key = at.getBlock().getLocation();
        remove(key);
        try {
            Visual visual = new Visual();
            visual.at = key;
            Location pose = key.clone();
            pose.setYaw(at.getYaw());
            visual.model = plugin.getModelManager().spawn(id, pose, plugin);
            visual.original = original;
            models.put(key, visual);
            for (Player player : Bukkit.getOnlinePlayers()) sync(player, visual);
        } catch (RuntimeException ex) {
            plugin.getLogger()
                    .warning("Using a normal chest; catalog model unavailable: " + ex.getMessage());
        }
    }

    private void sync(Player p, Visual visual) {
        boolean accepted = packs.hasAcceptedPack(p);
        try {
            java.lang.reflect.Method method =
                    Player.class.getMethod(
                            accepted ? "showEntity" : "hideEntity",
                            org.bukkit.plugin.Plugin.class,
                            Entity.class);
            for (Entity entity : visual.model.entities()) method.invoke(p, plugin, entity);
            if (visual.original != null && visual.original.isValid())
                Player.class
                        .getMethod(
                                accepted ? "hideEntity" : "showEntity",
                                org.bukkit.plugin.Plugin.class,
                                Entity.class)
                        .invoke(p, plugin, visual.original);
            if (p.getWorld().equals(visual.at.getWorld())
                    && p.getLocation().distanceSquared(visual.at) < 4096)
                p.sendBlockChange(
                        visual.at,
                        accepted
                                ? Material.BARRIER.createBlockData()
                                : visual.at.getBlock().getBlockData());
        } catch (Exception ex) {
            plugin.getLogger().fine("Model visibility: " + ex.getMessage());
        }
    }

    private Visual visual(Inventory inventory) {
        Location at = loot.inventoryLocation(inventory);
        return at == null ? null : models.get(at.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void open(InventoryOpenEvent event) {
        Visual visual = visual(event.getInventory());
        if (visual != null && visual.viewers.add(event.getPlayer().getUniqueId()))
            visual.model.setOpen(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void close(InventoryCloseEvent event) {
        Visual visual = visual(event.getInventory());
        if (visual != null
                && visual.viewers.remove(event.getPlayer().getUniqueId())
                && visual.viewers.isEmpty()) visual.model.setOpen(false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void pack(PlayerResourcePackStatusEvent event) {
        Bukkit.getScheduler()
                .runTask(
                        plugin,
                        () -> {
                            for (Visual visual : models.values()) sync(event.getPlayer(), visual);
                        });
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        for (Visual visual : models.values())
            if (visual.viewers.remove(event.getPlayer().getUniqueId()) && visual.viewers.isEmpty())
                visual.model.setOpen(false);
    }

    public void remove(Location at) {
        Visual visual = models.remove(at.getBlock().getLocation());
        if (visual == null) return;
        try {
            visual.model.close();
        } catch (RuntimeException ex) {
            plugin.getLogger().warning(ex.getMessage());
        }
        if (visual.original != null && visual.original.isValid())
            for (Player player : Bukkit.getOnlinePlayers()) {
                try {
                    Player.class
                            .getMethod("showEntity", org.bukkit.plugin.Plugin.class, Entity.class)
                            .invoke(player, plugin, visual.original);
                } catch (ReflectiveOperationException ex) {
                    plugin.getLogger().fine("Restore custom chest visibility: " + ex.getMessage());
                }
            }
        for (Player player : Bukkit.getOnlinePlayers())
            if (player.getWorld().equals(at.getWorld())
                    && player.getLocation().distanceSquared(at) < 4096)
                player.sendBlockChange(at, at.getBlock().getBlockData());
    }

    @Override
    public void close() {
        if (syncTask != null) syncTask.cancel();
        for (Location at : new ArrayList<>(models.keySet())) remove(at);
        HandlerList.unregisterAll(this);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unload(org.bukkit.event.world.WorldUnloadEvent event) {
        for (Location at : new ArrayList<>(models.keySet()))
            if (event.getWorld().equals(at.getWorld())) remove(at);
    }
}
