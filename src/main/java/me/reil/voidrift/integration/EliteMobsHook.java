package me.reil.voidrift.integration;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Required EliteMobs integration. Spawns EliteMobs custom bosses in event arenas via reflection.
 *
 * <p>Supports: - Spawning bosses by config file name - Tracking spawned bosses per event - Removing
 * bosses on event end - Boss death detection (for score tracking)
 */
public final class EliteMobsHook {

    private final JavaPlugin plugin;
    private boolean available;
    private Class<?> customBossClass;
    private Method createMethod;
    private Method spawnMethod;
    private Method getLivingEntityMethod;
    private Method removeMethod;
    private java.lang.reflect.Constructor<?> eliteConstructor;
    private Method eliteLiving;

    public EliteMobsHook(JavaPlugin plugin) {
        this.plugin = plugin;
        this.available = Bukkit.getPluginManager().isPluginEnabled("EliteMobs");
        if (available) {
            try {
                customBossClass =
                        Class.forName(
                                "com.magmaguy.elitemobs.mobconstructor.custombosses.CustomBossEntity");
                createMethod = customBossClass.getMethod("createCustomBossEntity", String.class);
                spawnMethod = customBossClass.getMethod("spawn", Location.class, boolean.class);
                getLivingEntityMethod = customBossClass.getMethod("getLivingEntity");
                // remove() is optional — may not exist in all versions
                try {
                    removeMethod = customBossClass.getMethod("remove");
                } catch (NoSuchMethodException ignored) {
                }
                plugin.getLogger().info("EliteMobs detected - boss spawning enabled.");
            } catch (Exception e) {
                plugin.getLogger()
                        .warning("EliteMobs found but API not compatible: " + e.getMessage());
                available = false;
            }
        }
    }

    public boolean isAvailable() {
        return available;
    }

    public boolean canCreateMob(String type, int level) {
        if (!available || level < 1 || level > 1000) return false;
        try {
            org.bukkit.entity.EntityType entityType =
                    org.bukkit.entity.EntityType.valueOf(type.toUpperCase(java.util.Locale.ROOT));
            if (!entityType.isAlive() || !entityType.isSpawnable()) return false;
            Class<?> elite = Class.forName("com.magmaguy.elitemobs.mobconstructor.EliteEntity");
            eliteConstructor =
                    elite.getConstructor(
                            LivingEntity.class,
                            int.class,
                            org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.class);
            eliteLiving = elite.getMethod("getLivingEntity");
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    public Entity spawnMob(String type, int level, Location location) {
        if (location == null || location.getWorld() == null || !canCreateMob(type, level))
            return null;
        Entity entity = null;
        try {
            entity =
                    location.getWorld()
                            .spawnEntity(
                                    location,
                                    org.bukkit.entity.EntityType.valueOf(
                                            type.toUpperCase(java.util.Locale.ROOT)));
            if (!(entity instanceof LivingEntity))
                throw new IllegalStateException("Not a living mob");
            Object elite =
                    eliteConstructor.newInstance(
                            entity,
                            level,
                            org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM);
            if (!(eliteLiving.invoke(elite) instanceof LivingEntity) || !isEliteMob(entity))
                throw new IllegalStateException("EliteMobs rejected this mob or location");
            return entity;
        } catch (Exception ex) {
            if (entity != null) removeBoss(entity);
            plugin.getLogger()
                    .warning("Failed to spawn EliteMobs mob '" + type + "': " + ex.getMessage());
            return null;
        }
    }

    /**
     * Validate that an EliteMobs custom boss config can be resolved by the API. This creates the
     * CustomBossEntity wrapper but does not spawn it.
     */
    public boolean canCreateBoss(String bossFileName) {
        if (!available || bossFileName == null || bossFileName.trim().isEmpty()) return false;
        try {
            Object bossEntity = createMethod.invoke(null, bossFileName.trim());
            return bossEntity != null;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Spawn an EliteMobs boss at a location.
     *
     * @param bossFileName the boss config file name (e.g., "skybound_void_reaver.yml")
     * @param location spawn location
     * @return the spawned entity, or null if failed
     */
    public Entity spawnBoss(String bossFileName, Location location) {
        if (!available) return null;
        try {
            Object bossEntity = createMethod.invoke(null, bossFileName);
            if (bossEntity == null) {
                plugin.getLogger().warning("EliteMobs returned null for boss: " + bossFileName);
                return null;
            }
            spawnMethod.invoke(bossEntity, location, false);
            Object living = getLivingEntityMethod.invoke(bossEntity);
            if (living instanceof Entity) {
                return (Entity) living;
            }
        } catch (Exception e) {
            plugin.getLogger()
                    .warning(
                            "Failed to spawn EliteMobs boss '"
                                    + bossFileName
                                    + "': "
                                    + e.getMessage());
        }
        return null;
    }

    /**
     * Remove an EliteMobs boss entity cleanly (despawn + cleanup). Falls back to regular entity
     * removal if EM API fails.
     */
    public void removeBoss(Entity entity) {
        if (!available || entity == null) return;
        try {
            Class<?> tracker = Class.forName("com.magmaguy.elitemobs.entitytracker.EntityTracker");
            Object elite =
                    tracker.getMethod("getEliteMobEntity", Entity.class).invoke(null, entity);
            if (elite != null) {
                Class<?> reason =
                        Class.forName("com.magmaguy.elitemobs.api.internal.RemovalReason");
                Object reset = reason.getField("ARENA_RESET").get(null);
                elite.getClass().getMethod("remove", reason).invoke(elite, reset);
                return;
            }
        } catch (Exception ignored) {
        }
        try {
            // Try to find the CustomBossEntity for this living entity and remove it properly
            Class<?> managerClass =
                    Class.forName(
                            "com.magmaguy.elitemobs.mobconstructor.custombosses.CustomBossEntity");
            Method getCustomBoss = managerClass.getMethod("getCustomBossEntity", UUID.class);
            Object boss = getCustomBoss.invoke(null, entity.getUniqueId());
            if (boss != null) {
                removeMethod.invoke(boss);
                return;
            }
        } catch (Exception ignored) {
        }
        // Fallback
        if (!entity.isDead()) entity.remove();
    }

    /** Check if an entity is an EliteMobs boss. */
    public boolean isEliteMob(Entity entity) {
        if (!available || entity == null) return false;
        try {
            Class<?> tracker = Class.forName("com.magmaguy.elitemobs.entitytracker.EntityTracker");
            return Boolean.TRUE.equals(
                    tracker.getMethod("isEliteMob", Entity.class).invoke(null, entity));
        } catch (Exception ignored) {
        }
        try {
            Class<?> managerClass =
                    Class.forName(
                            "com.magmaguy.elitemobs.mobconstructor.custombosses.CustomBossEntity");
            Method getCustomBoss = managerClass.getMethod("getCustomBossEntity", UUID.class);
            Object boss = getCustomBoss.invoke(null, entity.getUniqueId());
            return boss != null;
        } catch (Exception e) {
            return false;
        }
    }
}
