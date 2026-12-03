package me.reil.voidrift.arena;

import me.reil.voidrift.config.EventsConfig;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ArenaManager {

    private final JavaPlugin plugin;
    private final EventsConfig config;
    private final Map<String, ArenaDefinition> arenas =
            new LinkedHashMap<String, ArenaDefinition>();

    public ArenaManager(JavaPlugin plugin, EventsConfig config) {
        this.plugin = plugin;
        this.config = config;
        loadArenas();
    }

    public ArenaDefinition getArena(String arenaId) {
        return arenas.get(arenaId);
    }

    public Collection<ArenaDefinition> getArenas() {
        return Collections.unmodifiableCollection(arenas.values());
    }

    public void reloadArenas() {
        loadArenas();
    }

    private void loadArenas() {
        File file = new File(plugin.getDataFolder(), "arenas.yml");
        if (!file.exists()) {
            plugin.saveResource("arenas.yml", false);
        }

        FileConfiguration cfg = me.reil.voidrift.config.StrictYaml.load(file);
        ConfigurationSection section = cfg.getConfigurationSection("arenas");
        boolean legacy = false;
        File oldFile = new File(plugin.getDataFolder(), "zones.yml");
        if (oldFile.exists()) {
            ConfigurationSection old =
                    me.reil.voidrift.config.StrictYaml.load(oldFile)
                            .getConfigurationSection("zones");
            if (old != null) {
                if (section == null) section = cfg.createSection("arenas");
                for (String id : old.getKeys(false))
                    if (!section.contains(id))
                        section.createSection(
                                id,
                                me.reil.voidrift.draft.DraftSpec.map(
                                        old.getConfigurationSection(id).getValues(false)));
            }
        }
        Map<String, ArenaDefinition> next = new LinkedHashMap<>();
        if (section == null) {
            plugin.getLogger()
                    .warning(
                            "No rifts found. Create them with /riftadmin setup rift <id> or check"
                                + " plugins/VoidRift/arenas.yml.");
            return;
        }

        for (String id : section.getKeys(false)) {
            ConfigurationSection zs = section.getConfigurationSection(id);
            if (zs == null) continue;

            String world = zs.getString("settings.world", zs.getString("world", "world"));
            Location pos1 =
                    deserializeLoc(
                            world,
                            zs.getConfigurationSection(
                                    zs.contains("bounds.pos1") ? "bounds.pos1" : "pos1"));
            Location pos2 =
                    deserializeLoc(
                            world,
                            zs.getConfigurationSection(
                                    zs.contains("bounds.pos2") ? "bounds.pos2" : "pos2"));
            int maxMobs = zs.getInt("settings.max-mobs", zs.getInt("max-mobs", 20));
            int scaleMobsPerPlayer = Math.max(0, zs.getInt("settings.scale-mobs-per-player", 0));
            ArenaDefinition.SpawnSettings spawnSettings =
                    readSpawnSettings(zs.getConfigurationSection("settings.spawning"));

            List<ArenaDefinition.SpawnPoint> spawnPoints =
                    new ArrayList<ArenaDefinition.SpawnPoint>();
            Map<String, List<ArenaDefinition.SpawnPoint>> mobSpawnPoints =
                    new LinkedHashMap<String, List<ArenaDefinition.SpawnPoint>>();
            ConfigurationSection mobSpawnsSection = zs.getConfigurationSection("spawns.by-mob");
            if (mobSpawnsSection != null) {
                for (String mobId : mobSpawnsSection.getKeys(false)) {
                    ConfigurationSection mobSection =
                            mobSpawnsSection.getConfigurationSection(mobId);
                    if (mobSection == null) continue;
                    List<ArenaDefinition.SpawnPoint> points =
                            new ArrayList<ArenaDefinition.SpawnPoint>();
                    for (String spName : mobSection.getKeys(false)) {
                        Location loc =
                                deserializeLoc(world, mobSection.getConfigurationSection(spName));
                        if (loc != null) {
                            ArenaDefinition.SpawnPoint point =
                                    new ArenaDefinition.SpawnPoint(mobId + ":" + spName, loc);
                            points.add(point);
                            spawnPoints.add(point);
                        }
                    }
                    if (!points.isEmpty())
                        mobSpawnPoints.put(mobId.toLowerCase(java.util.Locale.ROOT), points);
                }
            }

            ConfigurationSection oldSpawns = zs.getConfigurationSection("spawn-points");
            if (spawnPoints.isEmpty() && oldSpawns != null)
                for (String name : oldSpawns.getKeys(false)) {
                    Location loc = deserializeLoc(world, oldSpawns.getConfigurationSection(name));
                    if (loc != null) spawnPoints.add(new ArenaDefinition.SpawnPoint(name, loc));
                }

            List<ArenaDefinition.SpawnPoint> lootChestPoints =
                    new ArrayList<ArenaDefinition.SpawnPoint>();
            ConfigurationSection lootChestPointsSection =
                    zs.getConfigurationSection("loot.random.static-points");
            if (lootChestPointsSection != null) {
                for (String pointName : lootChestPointsSection.getKeys(false)) {
                    Location loc =
                            deserializeLoc(
                                    world,
                                    lootChestPointsSection.getConfigurationSection(pointName));
                    if (loc != null)
                        lootChestPoints.add(new ArenaDefinition.SpawnPoint(pointName, loc));
                }
            }

            List<ArenaDefinition.ControlPoint> controlPoints =
                    new ArrayList<ArenaDefinition.ControlPoint>();
            ConfigurationSection controlPointsSection =
                    zs.getConfigurationSection("control.points");
            if (controlPointsSection != null) {
                for (String pointName : controlPointsSection.getKeys(false)) {
                    ConfigurationSection pointSection =
                            controlPointsSection.getConfigurationSection(pointName);
                    Location loc = deserializeLoc(world, pointSection);
                    if (loc != null) {
                        double radius =
                                pointSection == null
                                        ? 4.0D
                                        : pointSection.getDouble("radius", 4.0D);
                        controlPoints.add(new ArenaDefinition.ControlPoint(pointName, loc, radius));
                    }
                }
            }

            List<ArenaDefinition.MobPool> mobPools = new ArrayList<ArenaDefinition.MobPool>();
            List<Map<?, ?>> poolList =
                    zs.getMapList(zs.contains("mobs.list") ? "mobs.list" : "mob-pools");
            boolean legacyBoss = false;
            if ((legacy || zs.contains("mob-pools")) && poolList.size() == 1) {
                File eventsFile = new File(plugin.getDataFolder(), "events.yml");
                if (eventsFile.exists()) {
                    ConfigurationSection events =
                            me.reil.voidrift.config.StrictYaml.load(eventsFile)
                                    .getConfigurationSection("events");
                    if (events != null)
                        for (String eventId : events.getKeys(false))
                            if (id.equals(
                                            events.getString(
                                                    eventId + ".arena",
                                                    events.getString(eventId + ".zone", "")))
                                    && "BOSS_FIGHT"
                                            .equalsIgnoreCase(
                                                    events.getString(eventId + ".type", "")))
                                legacyBoss = true;
                }
            }
            for (Map<?, ?> poolMap : poolList) {
                String mobId = readString(poolMap, "mob-id", "ZOMBIE");
                String mobType = readString(poolMap, "mob-type", "VANILLA");
                String modelId = readNullableString(poolMap, "model-id");
                if (modelId == null) modelId = readNullableString(poolMap, "model");
                String displayName = readNullableString(poolMap, "name");
                int weight = readInt(poolMap, "weight", 1);
                int wave = readInt(poolMap, "wave", 0);
                boolean boss = readBoolean(poolMap, "boss", legacyBoss);
                mobPools.add(
                        new ArenaDefinition.MobPool(
                                mobId,
                                mobType,
                                modelId,
                                displayName,
                                weight,
                                wave,
                                boss,
                                readInt(poolMap, "elite-level", 0),
                                readNullableString(poolMap, "group-id"),
                                readString(poolMap, "spawn-mode", "RANDOM"),
                                readNullableString(poolMap, "group-name")));
            }

            next.put(
                    id,
                    new ArenaDefinition(
                            id,
                            world,
                            pos1,
                            pos2,
                            spawnPoints,
                            lootChestPoints,
                            controlPoints,
                            mobSpawnPoints,
                            mobPools,
                            maxMobs,
                            scaleMobsPerPlayer,
                            spawnSettings));
            plugin.getLogger()
                    .info(
                            "Rift '"
                                    + id
                                    + "' loaded: world="
                                    + world
                                    + ", max-mobs="
                                    + maxMobs
                                    + ", scale-mobs-per-player="
                                    + scaleMobsPerPlayer
                                    + ", spawn-interval="
                                    + spawnSettings.getIntervalSeconds()
                                    + ", spawns="
                                    + spawnPoints.size()
                                    + ", loot-chests="
                                    + lootChestPoints.size()
                                    + ", control-points="
                                    + controlPoints.size()
                                    + ", mobs="
                                    + mobPools.size()
                                    + ".");
        }

        arenas.clear();
        arenas.putAll(next);
        plugin.getLogger().info("Loaded " + arenas.size() + " rifts.");
    }

    private ArenaDefinition.SpawnSettings readSpawnSettings(ConfigurationSection section) {
        ArenaDefinition.SpawnSettings defaults = ArenaDefinition.SpawnSettings.defaults();
        if (section == null) return defaults;
        ConfigurationSection boss = section.getConfigurationSection("boss-fight");
        return new ArenaDefinition.SpawnSettings(
                section.getInt("interval-seconds", defaults.getIntervalSeconds()),
                section.getInt("initial-min", defaults.getInitialMin()),
                section.getInt("initial-max", defaults.getInitialMax()),
                section.getInt("per-cycle-min", defaults.getPerCycleMin()),
                section.getInt("per-cycle-max", defaults.getPerCycleMax()),
                boss == null
                        ? defaults.isBossSpawnOnStart()
                        : boss.getBoolean("spawn-boss-on-start", defaults.isBossSpawnOnStart()),
                boss == null
                        ? defaults.getBossCount()
                        : boss.getInt("boss-count", defaults.getBossCount()),
                boss == null
                        ? defaults.getBossInitialMinionsMin()
                        : boss.getInt("initial-minions-min", defaults.getBossInitialMinionsMin()),
                boss == null
                        ? defaults.getBossInitialMinionsMax()
                        : boss.getInt("initial-minions-max", defaults.getBossInitialMinionsMax()),
                boss == null
                        ? defaults.getBossMinionsPerCycleMin()
                        : boss.getInt(
                                "minions-per-cycle-min", defaults.getBossMinionsPerCycleMin()),
                boss == null
                        ? defaults.getBossMinionsPerCycleMax()
                        : boss.getInt(
                                "minions-per-cycle-max", defaults.getBossMinionsPerCycleMax()));
    }

    private String readString(Map<?, ?> map, String key, String def) {
        Object value = map.get(key);
        if (value == null) return def;
        String str = String.valueOf(value).trim();
        return str.isEmpty() || "null".equalsIgnoreCase(str) ? def : str;
    }

    private String readNullableString(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (value == null) return null;
        String str = String.valueOf(value).trim();
        return str.isEmpty() || "null".equalsIgnoreCase(str) ? null : str;
    }

    private int readInt(Map<?, ?> map, String key, int def) {
        Object value = map.get(key);
        if (value == null) return def;
        if (value instanceof Number) return ((Number) value).intValue();
        try {
            return (int) Double.parseDouble(String.valueOf(value).trim());
        } catch (Exception ignored) {
            return def;
        }
    }

    private boolean readBoolean(Map<?, ?> map, String key, boolean def) {
        Object value = map.get(key);
        if (value == null) return def;
        if (value instanceof Boolean) return ((Boolean) value).booleanValue();
        String str = String.valueOf(value).trim();
        if ("true".equalsIgnoreCase(str) || "yes".equalsIgnoreCase(str) || "1".equals(str))
            return true;
        if ("false".equalsIgnoreCase(str) || "no".equalsIgnoreCase(str) || "0".equals(str))
            return false;
        return def;
    }

    private Location deserializeLoc(String worldName, ConfigurationSection section) {
        if (section == null) return null;
        World world = Bukkit.getWorld(worldName);
        return new Location(
                world,
                section.getDouble("x"),
                section.getDouble("y"),
                section.getDouble("z"),
                (float) section.getDouble("yaw", 0),
                (float) section.getDouble("pitch", 0));
    }

    public ArenaDefinition getArenaAt(Location location) {
        for (ArenaDefinition arena : arenas.values()) {
            if (arena.isInside(location)) return arena;
        }
        return null;
    }
}
