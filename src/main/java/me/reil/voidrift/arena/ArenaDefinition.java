package me.reil.voidrift.arena;

import org.bukkit.Location;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Arena definition loaded from arenas.yml. */
public final class ArenaDefinition {

    private final String id;
    private final String world;
    private final Location pos1;
    private final Location pos2;
    private final List<SpawnPoint> spawnPoints;
    private final List<SpawnPoint> lootChestPoints;
    private final List<ControlPoint> controlPoints;
    private final Map<String, List<SpawnPoint>> mobSpawnPoints;
    private final List<MobPool> mobPools;
    private final int maxMobs;
    private final int scaleMobsPerPlayer;
    private final SpawnSettings spawnSettings;

    public ArenaDefinition(
            String id,
            String world,
            Location pos1,
            Location pos2,
            List<SpawnPoint> spawnPoints,
            List<SpawnPoint> lootChestPoints,
            List<ControlPoint> controlPoints,
            Map<String, List<SpawnPoint>> mobSpawnPoints,
            List<MobPool> mobPools,
            int maxMobs,
            int scaleMobsPerPlayer,
            SpawnSettings spawnSettings) {
        this.id = id;
        this.world = world;
        this.pos1 = pos1;
        this.pos2 = pos2;
        this.spawnPoints = spawnPoints != null ? spawnPoints : Collections.<SpawnPoint>emptyList();
        this.lootChestPoints =
                lootChestPoints != null ? lootChestPoints : Collections.<SpawnPoint>emptyList();
        this.controlPoints =
                controlPoints != null ? controlPoints : Collections.<ControlPoint>emptyList();
        this.mobSpawnPoints =
                mobSpawnPoints != null
                        ? mobSpawnPoints
                        : Collections.<String, List<SpawnPoint>>emptyMap();
        this.mobPools = mobPools != null ? mobPools : Collections.<MobPool>emptyList();
        this.maxMobs = maxMobs;
        this.scaleMobsPerPlayer = Math.max(0, scaleMobsPerPlayer);
        this.spawnSettings = spawnSettings != null ? spawnSettings : SpawnSettings.defaults();
    }

    public String getId() {
        return id;
    }

    public String getWorld() {
        return world;
    }

    public Location getPos1() {
        return pos1;
    }

    public Location getPos2() {
        return pos2;
    }

    public List<SpawnPoint> getSpawnPoints() {
        return spawnPoints;
    }

    public List<SpawnPoint> getLootChestPoints() {
        return lootChestPoints;
    }

    public List<ControlPoint> getControlPoints() {
        return controlPoints;
    }

    public Map<String, List<SpawnPoint>> getMobSpawnPoints() {
        return mobSpawnPoints;
    }

    public List<MobPool> getMobPools() {
        return mobPools;
    }

    public int getMaxMobs() {
        return maxMobs;
    }

    public int getScaleMobsPerPlayer() {
        return scaleMobsPerPlayer;
    }

    public SpawnSettings getSpawnSettings() {
        return spawnSettings;
    }

    public boolean isInside(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equals(world)) return false;
        if (pos1 == null || pos2 == null) return false;

        double x = loc.getX();
        double y = loc.getY();
        double z = loc.getZ();
        double minX = Math.min(pos1.getX(), pos2.getX());
        double maxX = Math.max(pos1.getX(), pos2.getX());
        double minY = Math.min(pos1.getY(), pos2.getY());
        double maxY = Math.max(pos1.getY(), pos2.getY());
        double minZ = Math.min(pos1.getZ(), pos2.getZ());
        double maxZ = Math.max(pos1.getZ(), pos2.getZ());

        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public Location getCenter() {
        if (pos1 == null || pos2 == null) return null;
        double cx = (pos1.getX() + pos2.getX()) / 2;
        double cy = (pos1.getY() + pos2.getY()) / 2;
        double cz = (pos1.getZ() + pos2.getZ()) / 2;
        return new Location(pos1.getWorld(), cx, cy, cz);
    }

    public static final class SpawnPoint {
        private final String name;
        private final Location location;

        public SpawnPoint(String name, Location location) {
            this.name = name;
            this.location = location;
        }

        public String getName() {
            return name;
        }

        public Location getLocation() {
            return location;
        }
    }

    public static final class ControlPoint {
        private final String name;
        private final Location location;
        private final double radius;

        public ControlPoint(String name, Location location, double radius) {
            this.name = name;
            this.location = location;
            this.radius = Math.max(1.0D, radius);
        }

        public String getName() {
            return name;
        }

        public Location getLocation() {
            return location;
        }

        public double getRadius() {
            return radius;
        }

        public boolean isInside(Location loc) {
            if (loc == null
                    || loc.getWorld() == null
                    || location == null
                    || location.getWorld() == null) return false;
            if (!loc.getWorld().equals(location.getWorld())) return false;
            return loc.distanceSquared(location) <= radius * radius;
        }
    }

    public static final class MobPool {
        private final String mobId;
        private final String mobType;
        private final String modelId;
        private final String displayName;
        private final int weight;
        private final int wave;
        private final boolean boss;
        private final int eliteLevel;
        private final String spawnKey, spawnMode, groupName;

        public MobPool(
                String mobId,
                String mobType,
                String modelId,
                String displayName,
                int weight,
                int wave,
                boolean boss) {
            this(mobId, mobType, modelId, displayName, weight, wave, boss, 0);
        }

        public MobPool(
                String mobId,
                String mobType,
                String modelId,
                String displayName,
                int weight,
                int wave,
                boolean boss,
                int eliteLevel) {
            this(
                    mobId,
                    mobType,
                    modelId,
                    displayName,
                    weight,
                    wave,
                    boss,
                    eliteLevel,
                    null,
                    "RANDOM",
                    null);
        }

        public MobPool(
                String mobId,
                String mobType,
                String modelId,
                String displayName,
                int weight,
                int wave,
                boolean boss,
                int eliteLevel,
                String groupId,
                String spawnMode,
                String groupName) {
            this.spawnKey =
                    groupId == null || groupId.isEmpty()
                            ? (mobId == null
                                    ? "unknown"
                                    : mobId.replace('.', '_').toLowerCase(java.util.Locale.ROOT))
                            : groupId.toLowerCase(java.util.Locale.ROOT);
            this.spawnMode =
                    spawnMode == null ? "RANDOM" : spawnMode.toUpperCase(java.util.Locale.ROOT);
            if (!java.util.Arrays.asList("RANDOM", "ROUND_ROBIN", "ALL").contains(this.spawnMode))
                throw new IllegalArgumentException("Unknown spawn-mode: " + spawnMode);
            this.groupName = groupName == null ? mobId : groupName;
            this.mobId = mobId;
            this.mobType = mobType;
            this.modelId = modelId;
            this.displayName = displayName;
            this.weight = weight;
            this.wave = wave;
            this.boss = boss;
            this.eliteLevel = eliteLevel;
        }

        public String getSpawnKey() {
            return spawnKey;
        }

        public String getSpawnMode() {
            return spawnMode;
        }

        public String getGroupName() {
            return groupName;
        }

        public int getEliteLevel() {
            return eliteLevel;
        }

        public String getMobId() {
            return mobId;
        }

        public String getMobType() {
            return mobType;
        }

        public String getModelId() {
            return modelId;
        }

        public String getDisplayName() {
            return displayName;
        }

        public int getWeight() {
            return weight;
        }

        public int getWave() {
            return wave;
        }

        public boolean isBoss() {
            return boss;
        }
    }

    public static final class SpawnSettings {
        private final int intervalSeconds;
        private final int initialMin;
        private final int initialMax;
        private final int perCycleMin;
        private final int perCycleMax;
        private final boolean bossSpawnOnStart;
        private final int bossCount;
        private final int bossInitialMinionsMin;
        private final int bossInitialMinionsMax;
        private final int bossMinionsPerCycleMin;
        private final int bossMinionsPerCycleMax;

        public SpawnSettings(
                int intervalSeconds,
                int initialMin,
                int initialMax,
                int perCycleMin,
                int perCycleMax,
                boolean bossSpawnOnStart,
                int bossCount,
                int bossInitialMinionsMin,
                int bossInitialMinionsMax,
                int bossMinionsPerCycleMin,
                int bossMinionsPerCycleMax) {
            this.intervalSeconds = Math.max(1, intervalSeconds);
            this.initialMin = Math.max(0, initialMin);
            this.initialMax = Math.max(this.initialMin, initialMax);
            this.perCycleMin = Math.max(0, perCycleMin);
            this.perCycleMax = Math.max(this.perCycleMin, perCycleMax);
            this.bossSpawnOnStart = bossSpawnOnStart;
            this.bossCount = Math.max(0, bossCount);
            this.bossInitialMinionsMin = Math.max(0, bossInitialMinionsMin);
            this.bossInitialMinionsMax =
                    Math.max(this.bossInitialMinionsMin, bossInitialMinionsMax);
            this.bossMinionsPerCycleMin = Math.max(0, bossMinionsPerCycleMin);
            this.bossMinionsPerCycleMax =
                    Math.max(this.bossMinionsPerCycleMin, bossMinionsPerCycleMax);
        }

        public static SpawnSettings defaults() {
            return new SpawnSettings(2, 6, 14, 2, 7, true, 0, 5, 12, 1, 6);
        }

        public int getIntervalSeconds() {
            return intervalSeconds;
        }

        public int getInitialMin() {
            return initialMin;
        }

        public int getInitialMax() {
            return initialMax;
        }

        public int getPerCycleMin() {
            return perCycleMin;
        }

        public int getPerCycleMax() {
            return perCycleMax;
        }

        public boolean isBossSpawnOnStart() {
            return bossSpawnOnStart;
        }

        public int getBossCount() {
            return bossCount;
        }

        public int getBossInitialMinionsMin() {
            return bossInitialMinionsMin;
        }

        public int getBossInitialMinionsMax() {
            return bossInitialMinionsMax;
        }

        public int getBossMinionsPerCycleMin() {
            return bossMinionsPerCycleMin;
        }

        public int getBossMinionsPerCycleMax() {
            return bossMinionsPerCycleMax;
        }
    }
}
