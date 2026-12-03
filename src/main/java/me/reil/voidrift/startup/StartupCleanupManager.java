package me.reil.voidrift.startup;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.arena.ArenaDefinition;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

public final class StartupCleanupManager {

    private static final String MOB_TAG = "voidrift_mob";

    private final VoidRiftPlugin plugin;

    public StartupCleanupManager(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    public void run() {
        if (plugin.getConfig().getBoolean("startup-cleanup.restore-rollback-journals", true)) {
            plugin.getArenaRollbackManager().restorePendingJournals();
        }
        if (plugin.getConfig().getBoolean("startup-cleanup.remove-old-mobs", true)) {
            removeOldMobs();
        }
        if (plugin.getConfig().getBoolean("startup-cleanup.teleport-players-from-arenas", true)) {
            teleportPlayersFromArenas();
        }
    }

    private void removeOldMobs() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity == null || entity.isDead()) continue;
                if (entity.getScoreboardTags().contains(MOB_TAG) || hasVoidRiftEventTag(entity)) {
                    entity.remove();
                    removed++;
                }
            }
        }
        if (removed > 0 || plugin.getConfig().getBoolean("startup-cleanup.log", true)) {
            plugin.getLogger().info("Startup cleanup removed " + removed + " old VoidRift mob(s).");
        }
    }

    private boolean hasVoidRiftEventTag(Entity entity) {
        for (String tag : entity.getScoreboardTags()) {
            if (tag != null && tag.startsWith("voidrift_event_")) return true;
        }
        return false;
    }

    private void teleportPlayersFromArenas() {
        Location safe = safeLocation();
        if (safe == null) return;

        int teleported = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player == null || player.hasPermission("voidrift.admin")) continue;
            if (!isInsideAnyArena(player.getLocation())) continue;
            player.teleport(safe);
            teleported++;
        }

        if (teleported > 0 || plugin.getConfig().getBoolean("startup-cleanup.log", true)) {
            plugin.getLogger().info("Startup cleanup teleported " + teleported + " player(s) out of VoidRift arenas.");
        }
    }

    private boolean isInsideAnyArena(Location location) {
        if (location == null) return false;
        for (ArenaDefinition arena : plugin.getArenaManager().getArenas()) {
            if (arena != null && arena.isInside(location)) return true;
        }
        return false;
    }

    private Location safeLocation() {
        String worldName = plugin.getConfig().getString("startup-cleanup.teleport-world", "");
        World world = null;
        if (worldName != null && !worldName.trim().isEmpty()) {
            world = Bukkit.getWorld(worldName.trim());
        }
        if (world == null && !Bukkit.getWorlds().isEmpty()) {
            world = Bukkit.getWorlds().get(0);
        }
        return world == null ? null : world.getSpawnLocation();
    }
}
