package me.reil.voidrift.portal;

import me.reil.voidrift.config.StrictYaml;
import me.reil.voidrift.config.YamlFiles;

import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Persist the return before attempting it; offline/dead players are retried on login/respawn. */
public final class EventReturnQueue implements Listener, AutoCloseable {
    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, Map<String, Object>> pending = new LinkedHashMap<>();
    private final BukkitTask task;
    private boolean closed;

    public EventReturnQueue(JavaPlugin plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "pending-returns.yml");
        if (file.isFile()) {
            ConfigurationSection players = StrictYaml.load(file).getConfigurationSection("players");
            if (players != null)
                for (String key : players.getKeys(false)) {
                    ConfigurationSection point = players.getConfigurationSection(key);
                    if (point != null)
                        pending.put(
                                UUID.fromString(key), new LinkedHashMap<>(point.getValues(false)));
                }
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        task =
                Bukkit.getScheduler()
                        .runTaskTimer(
                                plugin,
                                () -> {
                                    for (UUID id : new ArrayList<>(pending.keySet())) {
                                        Player player = Bukkit.getPlayer(id);
                                        if (player != null) attempt(player);
                                    }
                                },
                                20L,
                                20L);
    }

    public void enqueue(UUID id, Location location) {
        enqueueAll(Collections.singletonMap(id, location));
    }

    public void enqueueAll(Map<UUID, Location> locations) {
        if (locations.isEmpty()) return;
        for (Map.Entry<UUID, Location> row : locations.entrySet()) {
            Location location = row.getValue();
            if (location == null || location.getWorld() == null) continue;
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("world", location.getWorld().getName());
            data.put("x", location.getX());
            data.put("y", location.getY());
            data.put("z", location.getZ());
            data.put("yaw", (double) location.getYaw());
            data.put("pitch", (double) location.getPitch());
            pending.put(row.getKey(), data);
        }
        save(); // Persist the whole evacuation before moving the first player.
        boolean changed = false;
        for (UUID id : locations.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) changed = tryReturn(player) || changed;
        }
        if (changed) save();
    }

    public Location destination(UUID id) {
        Map<String, Object> point = pending.get(id);
        if (point == null) return null;
        World world = Bukkit.getWorld(String.valueOf(point.get("world")));
        if (world == null) return null;
        return new Location(
                world,
                number(point, "x"),
                number(point, "y"),
                number(point, "z"),
                (float) number(point, "yaw"),
                (float) number(point, "pitch"));
    }

    public boolean hasPending(UUID id) {
        return pending.containsKey(id);
    }

    public void attempt(Player player) {
        if (tryReturn(player)) save();
    }

    private boolean tryReturn(Player player) {
        if (!player.isOnline() || player.isDead()) return false;
        Location target = destination(player.getUniqueId());
        if (target == null || !player.teleport(target)) return false;
        pending.remove(player.getUniqueId());
        if (plugin instanceof me.reil.voidrift.VoidRiftPlugin)
            player.sendMessage(
                    ((me.reil.voidrift.VoidRiftPlugin) plugin)
                            .getLang()
                            .msg("messages.portal.event-ended-return"));
        return true;
    }

    @EventHandler
    public void join(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> attempt(event.getPlayer()), 20L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void respawn(PlayerRespawnEvent event) {
        Location target = destination(event.getPlayer().getUniqueId());
        if (target != null) event.setRespawnLocation(target);
        Bukkit.getScheduler().runTaskLater(plugin, () -> attempt(event.getPlayer()), 1L);
    }

    private static double number(Map<String, Object> data, String key) {
        Object value = data.get(key);
        return value instanceof Number ? ((Number) value).doubleValue() : 0;
    }

    private void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.createSection("players");
        for (Map.Entry<UUID, Map<String, Object>> row : pending.entrySet())
            cfg.createSection("players." + row.getKey(), row.getValue());
        try {
            YamlFiles.save(file, cfg);
        } catch (IOException failure) {
            plugin.getLogger().severe("Cannot persist event returns: " + failure.getMessage());
        }
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        task.cancel();
        save();
    }
}
