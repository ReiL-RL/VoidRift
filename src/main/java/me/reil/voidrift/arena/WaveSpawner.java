package me.reil.voidrift.arena;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.event.EventType;
import me.reil.voidrift.modifier.EventModifier;

import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.metadata.FixedMetadataValue;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Spawns event mobs on arenas.
 *
 * <p>Arena model: - one event points to one arena id; - arena has mob-specific spawn points under
 * spawns.by-mob; - every spawned entity gets metadata for reliable objective tracking.
 */
public final class WaveSpawner {

    private final VoidRiftPlugin plugin;
    private final ArenaManager arenaManager;
    private final Random random = new Random();
    private final SpawnSequence spawnSequence = new SpawnSequence();
    private final Map<String, List<Entity>> spawnedEntities =
            new LinkedHashMap<String, List<Entity>>();
    private final Map<String, Integer> tickCounters = new LinkedHashMap<String, Integer>();
    private final Map<String, java.util.Set<String>> spawnedBossKeys =
            new LinkedHashMap<String, java.util.Set<String>>();
    private final Map<String, Integer> spawnedRegularMobsInWave =
            new LinkedHashMap<String, Integer>();

    public WaveSpawner(VoidRiftPlugin plugin, ArenaManager arenaManager) {
        this.plugin = plugin;
        this.arenaManager = arenaManager;
    }

    private static final class SpawnOrder {
        final ArenaDefinition.MobPool pool;
        int remaining;
        final int count;
        boolean failed, untilSeen;
        final boolean refill;
        final String until, key = java.util.UUID.randomUUID().toString();
        final java.util.UUID actor;

        SpawnOrder(
                ArenaDefinition.MobPool pool,
                int count,
                String until,
                boolean refill,
                java.util.UUID actor) {
            this.pool = pool;
            remaining = count;
            this.count = count;
            this.until = until;
            this.refill = refill;
            this.actor = actor;
        }
    }

    private final Map<String, List<SpawnOrder>> orders = new LinkedHashMap<>();

    public boolean explicitSpawns(ActiveEvent event) {
        if (event.getDefinition().getGraph() == null) return false;
        for (me.reil.voidrift.graph.ScenarioGraph.Node node :
                event.getDefinition().getGraph().nodes.values())
            if (node.type.equals("SPAWN_MOBS")) return true;
        return false;
    }

    public void queueGroup(
            ActiveEvent event,
            String group,
            int count,
            String until,
            boolean refill,
            java.util.UUID actor) {
        if (event == null || event.isFinished() || count < 1 || count > 512)
            throw new IllegalArgumentException("Неверное количество мобов");
        ArenaDefinition arena = arenaManager.getArena(event.getDefinition().getArenaId());
        if (arena == null) throw new IllegalStateException("Арена появления не найдена");
        ArenaDefinition.MobPool selected = null;
        for (ArenaDefinition.MobPool pool : arena.getMobPools())
            if (pool.getSpawnKey().equalsIgnoreCase(group)) selected = pool;
        if (selected == null || groupPoints(arena, selected).isEmpty())
            throw new IllegalStateException("Не настроены точки группы: " + group);
        List<SpawnOrder> pending =
                orders.computeIfAbsent(event.getDefinition().getId(), k -> new ArrayList<>());
        if (pending.size() >= 128)
            throw new IllegalStateException("Слишком много ожидающих групп мобов");
        pending.add(new SpawnOrder(selected, count, until, refill, actor));
        plugin.getServer()
                .getScheduler()
                .runTask(
                        plugin,
                        () -> {
                            if (!event.isFinished()) processOrders(event, arena);
                        });
    }

    private void processOrders(ActiveEvent event, ArenaDefinition arena) {
        List<SpawnOrder> pending = orders.get(event.getDefinition().getId());
        boolean waves = event.getDefinition().getMobMechanic() == EventType.WAVE_SURVIVAL;
        if (pending == null && !waves) return;
        String eventId = event.getDefinition().getId();
        List<Entity> entities = getTrackedEntities(eventId);
        cleanupDead(entities, eventId);
        if (waves) {
            if (event.getCurrentWave() == 0 && pending != null) {
                event.nextWave();
                plugin.getObjectiveTracker().onWaveStarted(eventId, event.getCurrentWave());
            } else if (pending == null
                    && countAliveRegularMobs(entities) == 0
                    && countAliveBosses(entities) == 0
                    && spawnedRegularMobsInWave.getOrDefault(eventId, 0) > 0) {
                int cleared = event.getCurrentWave();
                spawnedRegularMobsInWave.put(eventId, 0);
                plugin.getObjectiveTracker().onWaveReached(eventId, cleared);
                for (java.util.UUID playerId : event.getParticipants()) {
                    org.bukkit.entity.Player player = org.bukkit.Bukkit.getPlayer(playerId);
                    if (player != null) fireFlexEvent(player, "VOIDRIFT_WAVE_CLEAR", eventId);
                }
                if (!event.isFinished()) {
                    event.nextWave();
                    plugin.getObjectiveTracker().onWaveStarted(eventId, event.getCurrentWave());
                }
            }
        }
        if (event.isFinished()) return;
        pending = orders.get(eventId);
        if (pending == null) return;
        Iterator<SpawnOrder> iterator = pending.iterator();
        while (iterator.hasNext()) {
            SpawnOrder order = iterator.next();
            if (order.refill) {
                boolean active =
                        plugin.getObjectiveTracker()
                                .isScenarioNodeActive(event, order.actor, order.until);
                if (active) order.untilSeen = true;
                if ((!active && order.untilSeen)
                        || (!event.getDefinition().isSharedQuest()
                                && !event.isParticipant(order.actor))) {
                    iterator.remove();
                    continue;
                }
                int alive = 0;
                for (Entity entity : entities)
                    if (entity.isValid()
                            && !entity.isDead()
                            && entity.hasMetadata("voidrift.spawn.order")
                            && order.key.equals(
                                    entity.getMetadata("voidrift.spawn.order").get(0).asString()))
                        alive++;
                order.remaining = Math.max(0, order.count - alive);
            }
            List<ArenaDefinition.SpawnPoint> points = groupPoints(arena, order.pool);
            while (order.remaining > 0
                    && explicitCapacity(event, arena, order.pool, entities) > 0) {
                int at =
                        spawnSequence.next(
                                event.getDefinition().getId(),
                                order.pool.getSpawnKey(),
                                order.pool.getSpawnMode(),
                                points.size(),
                                random);
                Entity entity =
                        spawnFromPool(
                                event.getDefinition().getId(),
                                arena,
                                order.pool,
                                normalizeSpawnLocation(arena, points.get(at).getLocation()));
                if (entity == null) {
                    order.failed = true;
                    plugin.getLogger()
                            .warning(
                                    "Не удалось создать группу "
                                            + order.pool.getSpawnKey()
                                            + "; автоматического повтора не будет.");
                    break;
                }
                entity.setMetadata(
                        "voidrift.spawn.order", new FixedMetadataValue(plugin, order.key));
                entities.add(entity);
                order.remaining--;
                if (waves) markRegularMobSpawned(eventId);
            }
            if (order.failed || order.remaining == 0 && !order.refill) iterator.remove();
        }
        if (pending.isEmpty()) orders.remove(event.getDefinition().getId());
    }

    private int explicitCapacity(
            ActiveEvent event,
            ArenaDefinition arena,
            ArenaDefinition.MobPool pool,
            List<Entity> entities) {
        if (!pool.isBoss())
            return Math.max(0, effectiveMaxMobs(arena) - countAliveRegularMobs(entities));
        int limit = arena.getSpawnSettings().getBossCount();
        if (limit <= 0) limit = Math.max(1, countConfiguredBosses(arena, event.getCurrentWave()));
        if (event.getDefinition().getMobMechanic() == EventType.BOSS_RUSH) limit = 1;
        return Math.max(0, limit - countAliveBosses(entities));
    }

    public boolean hasLivingOrQueuedMobs(ActiveEvent event) {
        List<Entity> entities = spawnedEntities.get(event.getDefinition().getId());
        if (entities != null)
            for (Entity entity : entities)
                if (entity != null && entity.isValid() && !entity.isDead()) return true;
        List<SpawnOrder> pending = orders.get(event.getDefinition().getId());
        if (pending != null)
            for (SpawnOrder order : pending)
                if (!order.failed
                        && (order.refill
                                ? plugin.getObjectiveTracker()
                                        .isScenarioNodeActive(event, order.actor, order.until)
                                : order.remaining > 0)) return true;
        return false;
    }

    public void tick(ActiveEvent event) {
        if (event == null || event.isFinished()) return;
        if (!usesMobSpawns(event) && !explicitSpawns(event)) return;

        String eventId = event.getDefinition().getId();
        ArenaDefinition arena = arenaManager.getArena(event.getDefinition().getArenaId());
        if (arena == null) return;
        int tick = getTickCounter(eventId) + 1;
        tickCounters.put(eventId, tick);

        int intervalSeconds = arena.getSpawnSettings().getIntervalSeconds();
        if (tick > 1 && tick % intervalSeconds != 0) return;
        if (explicitSpawns(event)) processOrders(event, arena);
        else fillArena(event, false);
    }

    public void spawnNow(ActiveEvent event) {
        if (!explicitSpawns(event)) fillArena(event, true);
    }

    public void onBossKilled(ActiveEvent event) {
        if (event == null || event.isFinished()) return;
        if (event.getDefinition().getMobMechanic() != EventType.BOSS_RUSH) return;
        fillArena(event, true);
    }

    public void cleanup(ActiveEvent event) {
        if (event == null) return;
        String eventId = event.getDefinition().getId();
        List<Entity> entities = spawnedEntities.remove(eventId);
        tickCounters.remove(eventId);
        orders.remove(eventId);
        spawnSequence.clear(eventId);
        spawnedBossKeys.remove(eventId);
        spawnedRegularMobsInWave.remove(eventId);
        if (entities != null) {
            for (Entity entity : entities) {
                removeEventMob(entity);
            }
        }
    }

    public void shutdown() {
        for (List<Entity> entities : spawnedEntities.values()) {
            for (Entity entity : entities) {
                removeEventMob(entity);
            }
        }
        spawnedEntities.clear();
        tickCounters.clear();
        orders.clear();
        spawnedBossKeys.clear();
        spawnedRegularMobsInWave.clear();
    }

    private void removeEventMob(Entity entity) {
        if (entity == null || entity.isDead()) return;
        if (plugin.getEliteMobsHook() != null && plugin.getEliteMobsHook().isEliteMob(entity))
            plugin.getEliteMobsHook().removeBoss(entity);
        else entity.remove();
    }

    private void fillArena(ActiveEvent event, boolean immediate) {
        if (event != null && explicitSpawns(event)) return;
        if (event == null || event.isFinished()) return;
        if (!usesMobSpawns(event) && !explicitSpawns(event)) return;

        ArenaDefinition arena = arenaManager.getArena(event.getDefinition().getArenaId());
        if (arena == null) {
            plugin.getLogger()
                    .warning(
                            "WaveSpawner: arena '"
                                    + event.getDefinition().getArenaId()
                                    + "' not found for event "
                                    + event.getDefinition().getId());
            return;
        }
        if (arena.getSpawnPoints().isEmpty()) {
            plugin.getLogger()
                    .warning("WaveSpawner: arena '" + arena.getId() + "' has no spawn points.");
            return;
        }
        if (arena.getMobPools().isEmpty()) {
            plugin.getLogger().warning("WaveSpawner: arena '" + arena.getId() + "' has no mobs.");
            return;
        }

        String eventId = event.getDefinition().getId();
        List<Entity> entities = getTrackedEntities(eventId);
        cleanupDead(entities, eventId);

        int maxRegular = effectiveMaxMobs(arena);
        int aliveRegular = countAliveRegularMobs(entities);

        if (event.getDefinition().getMobMechanic() == EventType.WAVE_SURVIVAL) {
            if (event.getCurrentWave() <= 0) {
                event.nextWave();
                plugin.getObjectiveTracker().onWaveStarted(eventId, event.getCurrentWave());
                if (event.isFinished()) return;
                spawnedRegularMobsInWave.put(eventId, 0);
                plugin.getLogger()
                        .info(
                                "WaveSpawner: event "
                                        + eventId
                                        + " started wave "
                                        + event.getCurrentWave()
                                        + ".");
            } else if (!immediate
                    && aliveRegular == 0
                    && countAliveBosses(entities) == 0
                    && getTickCounter(eventId) > 1
                    && spawnedRegularMobsInWave.getOrDefault(eventId, 0) > 0) {
                int clearedWave = event.getCurrentWave();
                plugin.getObjectiveTracker().onWaveReached(eventId, clearedWave);
                for (java.util.UUID playerId : event.getParticipants()) {
                    org.bukkit.entity.Player player = org.bukkit.Bukkit.getPlayer(playerId);
                    if (player != null) fireFlexEvent(player, "VOIDRIFT_WAVE_CLEAR", eventId);
                }
                if (event.isFinished()) {
                    return;
                }
                event.nextWave();
                plugin.getObjectiveTracker().onWaveStarted(eventId, event.getCurrentWave());
                if (event.isFinished()) return;
                spawnedRegularMobsInWave.put(eventId, 0);
                plugin.getLogger()
                        .info(
                                "WaveSpawner: event "
                                        + eventId
                                        + " started wave "
                                        + event.getCurrentWave()
                                        + " after clearing wave "
                                        + clearedWave
                                        + ".");
            }
        }

        if (aliveRegular >= maxRegular) {
            if (immediate) {
                plugin.getLogger()
                        .info(
                                "WaveSpawner: spawn skipped for event "
                                        + eventId
                                        + " because arena '"
                                        + arena.getId()
                                        + "' has regular mob limit reached (alive="
                                        + aliveRegular
                                        + ", max="
                                        + maxRegular
                                        + "). Boss mobs are checked separately.");
            }
        }

        if (event.getDefinition().getMobMechanic() == EventType.BOSS_FIGHT
                || event.getDefinition().getMobMechanic() == EventType.BOSS_RUSH) {
            fillBossFightArena(event, arena, entities, aliveRegular, maxRegular, immediate);
            return;
        }

        int bossesSpawned = spawnConfiguredBosses(event, arena, entities);
        if (event.getDefinition().getMobMechanic() == EventType.WAVE_SURVIVAL && bossesSpawned > 0)
            spawnedRegularMobsInWave.put(
                    eventId, spawnedRegularMobsInWave.getOrDefault(eventId, 0) + bossesSpawned);
        if (aliveRegular >= maxRegular) return;

        if (!hasEligiblePool(arena.getMobPools(), event.getCurrentWave(), Boolean.FALSE)) return;

        int capacity = maxRegular - aliveRegular;
        int toSpawn = Math.min(randomRegularSpawnCount(arena, immediate), capacity);
        toSpawn = applyExtraMobsModifier(event, toSpawn, capacity);
        toSpawn = applyPlayerScaling(event, arena, toSpawn, capacity);

        if (toSpawn <= 0) return;

        plugin.getLogger()
                .info(
                        "WaveSpawner: spawning "
                                + toSpawn
                                + " mob(s) for event "
                                + eventId
                                + " on arena "
                                + arena.getId()
                                + " (spawns="
                                + arena.getSpawnPoints().size()
                                + ", pools="
                                + arena.getMobPools().size()
                                + ")");

        spawnRegularBatch(event, arena, entities, toSpawn);

        plugin.getLogger()
                .info(
                        "WaveSpawner: event "
                                + eventId
                                + " now tracks "
                                + entities.size()
                                + " alive mob(s).");
    }

    private void fillBossFightArena(
            ActiveEvent event,
            ArenaDefinition arena,
            List<Entity> entities,
            int aliveRegular,
            int maxRegular,
            boolean immediate) {
        String eventId = event.getDefinition().getId();
        int spawned = spawnConfiguredBosses(event, arena, entities);

        int capacity = maxRegular - aliveRegular;
        if (capacity <= 0) return;

        if (!hasEligiblePool(arena.getMobPools(), event.getCurrentWave(), Boolean.FALSE)) {
            if (immediate && spawned == 0) {
                plugin.getLogger()
                        .info(
                                "WaveSpawner: boss fight "
                                        + eventId
                                        + " has no regular minion pools; only boss mobs can"
                                        + " spawn.");
            }
            return;
        }

        int min =
                immediate
                        ? arena.getSpawnSettings().getBossInitialMinionsMin()
                        : arena.getSpawnSettings().getBossMinionsPerCycleMin();
        int max =
                immediate
                        ? arena.getSpawnSettings().getBossInitialMinionsMax()
                        : arena.getSpawnSettings().getBossMinionsPerCycleMax();
        int toSpawn = Math.min(randomBetween(Math.max(0, min), Math.max(min, max)), capacity);
        toSpawn = applyExtraMobsModifier(event, toSpawn, capacity);
        toSpawn = applyPlayerScaling(event, arena, toSpawn, capacity);

        if (toSpawn <= 0) return;

        plugin.getLogger()
                .info(
                        "WaveSpawner: spawning "
                                + toSpawn
                                + " boss-fight minion(s) for event "
                                + eventId
                                + " on arena "
                                + arena.getId()
                                + " (regular-alive="
                                + aliveRegular
                                + ", max-regular="
                                + maxRegular
                                + ", bosses-spawned-this-cycle="
                                + spawned
                                + ").");

        spawnRegularBatch(event, arena, entities, toSpawn);
    }

    private void spawnRegularBatch(
            ActiveEvent event, ArenaDefinition arena, List<Entity> entities, int budget) {
        int used = 0;
        while (used < budget) {
            List<ArenaDefinition.MobPool> candidates = new ArrayList<>();
            for (ArenaDefinition.MobPool candidate : arena.getMobPools())
                if (regularAllowance(event, candidate, entities) > 0) candidates.add(candidate);
            ArenaDefinition.MobPool pool =
                    pickMob(candidates, event.getCurrentWave(), Boolean.FALSE);
            if (pool == null) return;
            List<ArenaDefinition.SpawnPoint> points = groupPoints(arena, pool);
            if (points.isEmpty()) return;
            int burst =
                    "ALL".equals(pool.getSpawnMode()) ? Math.min(points.size(), budget - used) : 1;
            burst = Math.min(burst, regularAllowance(event, pool, entities));
            for (int i = 0; i < burst; i++) {
                used++;
                int at =
                        spawnSequence.next(
                                event.getDefinition().getId(),
                                pool.getSpawnKey(),
                                pool.getSpawnMode(),
                                points.size(),
                                random);
                ArenaDefinition.SpawnPoint point = points.get(at);
                if (point == null
                        || point.getLocation() == null
                        || point.getLocation().getWorld() == null) continue;
                Entity spawned =
                        spawnFromPool(
                                event.getDefinition().getId(),
                                arena,
                                pool,
                                normalizeSpawnLocation(arena, point.getLocation()));
                if (spawned != null) {
                    entities.add(spawned);
                    markRegularMobSpawned(event.getDefinition().getId());
                }
            }
        }
    }

    private int regularAllowance(
            ActiveEvent event, ArenaDefinition.MobPool pool, List<Entity> entities) {
        if (event.getDefinition().getMobMechanic() != EventType.DUNGEON_RUN
                || !event.getDefinition().hasQuestChain()) return Integer.MAX_VALUE;
        int remaining =
                plugin.getObjectiveTracker()
                        .remainingDungeonMobs(
                                event,
                                pool.getMobId(),
                                "ELITEMOBS".equalsIgnoreCase(pool.getMobType()));
        if (remaining == Integer.MAX_VALUE) return remaining;
        for (Entity entity : entities) {
            if (entity == null || entity.isDead() || !entity.isValid()) continue;
            if (entity.hasMetadata("voidrift.mob.boss")
                    && entity.getMetadata("voidrift.mob.boss").get(0).asBoolean()) continue;
            if (entity.hasMetadata("voidrift.mob.id")
                    && pool.getMobId()
                            .equalsIgnoreCase(
                                    entity.getMetadata("voidrift.mob.id").get(0).asString()))
                remaining--;
        }
        return Math.max(0, remaining);
    }

    private List<ArenaDefinition.SpawnPoint> groupPoints(
            ArenaDefinition arena, ArenaDefinition.MobPool pool) {
        List<ArenaDefinition.SpawnPoint> specific =
                arena.getMobSpawnPoints().get(pool.getSpawnKey());
        return specific != null && !specific.isEmpty()
                ? specific
                : arena.getMobSpawnPoints().isEmpty()
                        ? arena.getSpawnPoints()
                        : java.util.Collections.emptyList();
    }

    private int spawnConfiguredBosses(
            ActiveEvent event, ArenaDefinition arena, List<Entity> entities) {
        if (event.getDefinition().hasQuestChain()
                && (event.getDefinition().getMobMechanic() == EventType.DUNGEON_RUN
                        || event.getDefinition().getMobMechanic() == EventType.CUSTOM)) {
            boolean bossStage = false;
            for (me.reil.voidrift.objective.Objective goal :
                    plugin.getObjectiveTracker().getCurrentObjectives(event))
                if (goal.getType() == me.reil.voidrift.objective.ObjectiveType.KILL_BOSS
                        || goal.getType() == me.reil.voidrift.objective.ObjectiveType.LAST_HIT_BOSS
                        || goal.getType() == me.reil.voidrift.objective.ObjectiveType.SPEED_KILL)
                    bossStage = true;
            if (!bossStage) return 0;
        }
        if ((event.getDefinition().getMobMechanic() == EventType.BOSS_FIGHT
                        || event.getDefinition().getMobMechanic() == EventType.BOSS_RUSH)
                && !arena.getSpawnSettings().isBossSpawnOnStart()) {
            return 0;
        }

        String eventId = event.getDefinition().getId();
        java.util.Set<String> spawnedKeys = getSpawnedBossKeys(eventId);

        if (event.getDefinition().getMobMechanic() == EventType.BOSS_RUSH) {
            return spawnNextBossRushBoss(event, arena, entities, spawnedKeys);
        }

        int configuredBosses = countConfiguredBosses(arena, event.getCurrentWave());
        int configuredLimit = arena.getSpawnSettings().getBossCount();
        int bossLimit = configuredLimit > 0 ? configuredLimit : configuredBosses;
        if (bossLimit <= 0) {
            if ((event.getDefinition().getMobMechanic() == EventType.BOSS_FIGHT
                            || event.getDefinition().getMobMechanic() == EventType.BOSS_RUSH)
                    && getTickCounter(eventId) <= 1) {
                plugin.getLogger()
                        .warning(
                                "WaveSpawner: boss fight '"
                                        + eventId
                                        + "' has no eligible boss mobs. Add at least one mobs.list"
                                        + " item with boss: true in arena '"
                                        + arena.getId()
                                        + "'.");
            }
            return 0;
        }

        int aliveBosses = countAliveBosses(entities);
        int canSpawnBosses = bossLimit - aliveBosses;
        if (canSpawnBosses <= 0) return 0;

        int spawned = 0;
        List<ArenaDefinition.MobPool> pools = arena.getMobPools();
        for (int i = 0; i < pools.size() && spawned < canSpawnBosses; i++) {
            ArenaDefinition.MobPool pool = pools.get(i);
            if (!pool.isBoss()) continue;
            if (!(pool.getWave() == 0 || pool.getWave() == event.getCurrentWave())) continue;

            List<ArenaDefinition.SpawnPoint> points = groupPoints(arena, pool);
            int copies = "ALL".equals(pool.getSpawnMode()) ? points.size() : 1;
            for (int pointIndex = 0;
                    pointIndex < copies && spawned < canSpawnBosses;
                    pointIndex++) {
                String key = bossKey(i, pool) + (copies > 1 ? ":point:" + pointIndex : "");
                if (spawnedKeys.contains(key) || points.isEmpty()) continue;
                int at =
                        "ALL".equals(pool.getSpawnMode())
                                ? pointIndex
                                : spawnSequence.next(
                                        "ROUND_ROBIN".equals(pool.getSpawnMode())
                                                ? "boss:" + arena.getId()
                                                : eventId,
                                        pool.getSpawnKey(),
                                        pool.getSpawnMode(),
                                        points.size(),
                                        random);
                ArenaDefinition.SpawnPoint point = points.get(at);
                if (point == null
                        || point.getLocation() == null
                        || point.getLocation().getWorld() == null) continue;
                Entity boss =
                        spawnFromPool(
                                eventId,
                                arena,
                                pool,
                                normalizeSpawnLocation(arena, point.getLocation()));
                if (boss != null) {
                    spawnedKeys.add(key);
                    entities.add(boss);
                    spawned++;
                }
            }
        }
        return spawned;
    }

    private int spawnNextBossRushBoss(
            ActiveEvent event,
            ArenaDefinition arena,
            List<Entity> entities,
            java.util.Set<String> spawnedKeys) {
        String eventId = event.getDefinition().getId();
        if (countAliveBosses(entities) > 0) return 0;

        List<ArenaDefinition.MobPool> pools = arena.getMobPools();
        int configuredBosses = countConfiguredBosses(arena, event.getCurrentWave());
        if (configuredBosses <= 0) {
            if (getTickCounter(eventId) <= 1) {
                plugin.getLogger()
                        .warning(
                                "WaveSpawner: boss rush '"
                                        + eventId
                                        + "' has no eligible boss mobs. Add mobs.list entries with"
                                        + " boss: true in arena '"
                                        + arena.getId()
                                        + "'.");
            }
            return 0;
        }

        for (int i = 0; i < pools.size(); i++) {
            ArenaDefinition.MobPool pool = pools.get(i);
            if (!pool.isBoss()) continue;
            if (!(pool.getWave() == 0 || pool.getWave() == event.getCurrentWave())) continue;

            List<ArenaDefinition.SpawnPoint> points = groupPoints(arena, pool);
            int copies = "ALL".equals(pool.getSpawnMode()) ? points.size() : 1;
            for (int pointIndex = 0; pointIndex < copies; pointIndex++) {
                String key = bossKey(i, pool) + (copies > 1 ? ":point:" + pointIndex : "");
                if (spawnedKeys.contains(key) || points.isEmpty()) continue;
                int at =
                        "ALL".equals(pool.getSpawnMode())
                                ? pointIndex
                                : spawnSequence.next(
                                        "ROUND_ROBIN".equals(pool.getSpawnMode())
                                                ? "boss:" + arena.getId()
                                                : eventId,
                                        pool.getSpawnKey(),
                                        pool.getSpawnMode(),
                                        points.size(),
                                        random);
                ArenaDefinition.SpawnPoint point = points.get(at);
                if (point == null
                        || point.getLocation() == null
                        || point.getLocation().getWorld() == null) continue;
                Entity boss =
                        spawnFromPool(
                                eventId,
                                arena,
                                pool,
                                normalizeSpawnLocation(arena, point.getLocation()));
                if (boss != null) {
                    spawnedKeys.add(key);
                    entities.add(boss);
                    return 1;
                }
            }
        }

        if (!event.isFinished()) {
            plugin.getLogger()
                    .info(
                            "WaveSpawner: boss rush '"
                                    + eventId
                                    + "' has no more bosses to spawn (spawned="
                                    + spawnedKeys.size()
                                    + ", configured="
                                    + configuredBosses
                                    + ").");
        }
        return 0;
    }

    private int randomRegularSpawnCount(ArenaDefinition arena, boolean immediate) {
        if (immediate) {
            int min = arena.getSpawnSettings().getInitialMin();
            int max = arena.getSpawnSettings().getInitialMax();
            return randomBetween(min, max);
        }

        int min = arena.getSpawnSettings().getPerCycleMin();
        int max = arena.getSpawnSettings().getPerCycleMax();
        return randomBetween(min, max);
    }

    private int applyExtraMobsModifier(ActiveEvent event, int count, int capacity) {
        if (count <= 0 || capacity <= 0) return 0;
        if (plugin.getModifierManager() == null
                || !plugin.getModifierManager().hasModifier(event, EventModifier.EXTRA_MOBS)) {
            return Math.min(count, capacity);
        }
        double multiplier = 1.5;
        return Math.min(capacity, Math.max(1, (int) Math.ceil(count * multiplier)));
    }

    private int applyPlayerScaling(
            ActiveEvent event, ArenaDefinition arena, int count, int capacity) {
        if (count <= 0 || capacity <= 0 || event == null || event.getDefinition() == null) {
            return 0;
        }
        int extraPerPlayer = arena == null ? 0 : Math.max(0, arena.getScaleMobsPerPlayer());
        if (extraPerPlayer <= 0) {
            return Math.min(count, capacity);
        }
        int participants = Math.max(1, event.getParticipants().size());
        if (participants <= 1) {
            return Math.min(count, capacity);
        }
        return Math.min(capacity, count + ((participants - 1) * extraPerPlayer));
    }

    private Entity spawnMob(String eventId, ArenaDefinition arena, int wave) {
        return spawnMob(eventId, arena, wave, null);
    }

    private Entity spawnMob(String eventId, ArenaDefinition arena, int wave, Boolean bossOnly) {
        ArenaDefinition.MobPool pool = pickMob(arena.getMobPools(), wave, bossOnly);
        if (pool == null) {
            plugin.getLogger()
                    .warning(
                            "WaveSpawner: no eligible mobs.list for arena '"
                                    + arena.getId()
                                    + "' at wave "
                                    + wave
                                    + (bossOnly == null
                                            ? ""
                                            : bossOnly.booleanValue()
                                                    ? " (boss only)."
                                                    : " (regular only)."));
            return null;
        }

        ArenaDefinition.SpawnPoint point = pickSpawnPoint(arena, pool);
        if (point == null
                || point.getLocation() == null
                || point.getLocation().getWorld() == null) {
            plugin.getLogger()
                    .warning(
                            "WaveSpawner: no valid spawn point for mob '"
                                    + pool.getMobId()
                                    + "' in arena '"
                                    + arena.getId()
                                    + "'.");
            return null;
        }

        return spawnFromPool(
                eventId, arena, pool, normalizeSpawnLocation(arena, point.getLocation()));
    }

    private Entity spawnFromPool(
            String eventId,
            ArenaDefinition arena,
            ArenaDefinition.MobPool pool,
            Location location) {
        Entity entity;
        try {
            if ("ELITEMOBS".equalsIgnoreCase(pool.getMobType())) {
                if (plugin.getEliteMobsHook().isAvailable()) {
                    entity =
                            pool.getEliteLevel() > 0
                                    ? plugin.getEliteMobsHook()
                                            .spawnMob(
                                                    pool.getMobId(), pool.getEliteLevel(), location)
                                    : plugin.getEliteMobsHook()
                                            .spawnBoss(pool.getMobId(), location);
                } else {
                    plugin.getLogger()
                            .warning(
                                    "WaveSpawner: EliteMobs is unavailable, spawning fallback"
                                            + " ZOMBIE for '"
                                            + pool.getMobId()
                                            + "'.");
                    entity = location.getWorld().spawnEntity(location, EntityType.ZOMBIE);
                }
            } else if ("MYTHICMOBS".equalsIgnoreCase(pool.getMobType())) {
                if (plugin.getMythicMobsHook() != null
                        && plugin.getMythicMobsHook().isAvailable()) {
                    entity = plugin.getMythicMobsHook().spawnMob(pool.getMobId(), location);
                } else {
                    plugin.getLogger()
                            .warning(
                                    "WaveSpawner: MythicMobs is unavailable, spawning fallback"
                                            + " ZOMBIE for '"
                                            + pool.getMobId()
                                            + "'.");
                    entity = location.getWorld().spawnEntity(location, EntityType.ZOMBIE);
                }
            } else {
                EntityType type = parseEntityType(pool.getMobId());
                if (type == null) {
                    plugin.getLogger()
                            .warning(
                                    "WaveSpawner: unknown vanilla EntityType '"
                                            + pool.getMobId()
                                            + "', spawning ZOMBIE instead.");
                    type = EntityType.ZOMBIE;
                }
                entity = location.getWorld().spawnEntity(location, type);
                if (pool.getModelId() != null
                        && !pool.getModelId().isEmpty()
                        && plugin.getFmmHook().isAvailable()) {
                    plugin.getFmmHook().applyModel(entity, pool.getModelId());
                }
            }
        } catch (Exception ex) {
            plugin.getLogger()
                    .warning(
                            "WaveSpawner: failed to spawn '"
                                    + pool.getMobId()
                                    + "' ("
                                    + pool.getMobType()
                                    + ") at "
                                    + location.getWorld().getName()
                                    + " "
                                    + location.getBlockX()
                                    + ","
                                    + location.getBlockY()
                                    + ","
                                    + location.getBlockZ()
                                    + ": "
                                    + ex.getMessage());
            return null;
        }

        if (entity == null) {
            plugin.getLogger()
                    .warning(
                            "WaveSpawner: hook returned null for '"
                                    + pool.getMobId()
                                    + "' ("
                                    + pool.getMobType()
                                    + ").");
            return null;
        }
        tagEntity(entity, eventId, pool);
        configureEventMob(entity, arena, pool);
        plugin.getLogger()
                .info(
                        "WaveSpawner: spawned "
                                + pool.getMobType()
                                + " mob '"
                                + pool.getMobId()
                                + (pool.isBoss() ? "' as boss" : "'")
                                + " for event "
                                + eventId
                                + " at "
                                + location.getWorld().getName()
                                + " "
                                + location.getBlockX()
                                + ","
                                + location.getBlockY()
                                + ","
                                + location.getBlockZ()
                                + ".");
        return entity;
    }

    private ArenaDefinition.SpawnPoint pickSpawnPoint(
            ArenaDefinition arena, ArenaDefinition.MobPool pool) {
        if (pool.getMobId() != null) {
            List<ArenaDefinition.SpawnPoint> specific =
                    arena.getMobSpawnPoints().get(pool.getSpawnKey());
            if (specific != null && !specific.isEmpty())
                return specific.get(random.nextInt(specific.size()));
        }
        if (arena.getSpawnPoints().isEmpty()) return null;
        return arena.getSpawnPoints().get(random.nextInt(arena.getSpawnPoints().size()));
    }

    private ArenaDefinition.SpawnPoint pickBossSpawnPoint(
            ArenaDefinition arena, ArenaDefinition.MobPool pool, int bossIndex) {
        if (pool.getMobId() != null) {
            List<ArenaDefinition.SpawnPoint> specific =
                    arena.getMobSpawnPoints().get(pool.getSpawnKey());
            if (specific != null && !specific.isEmpty()) {
                if (specific.size() == 1) return specific.get(0);
                return specific.get(random.nextInt(specific.size()));
            }
        }
        return pickSpawnPoint(arena, pool);
    }

    private ArenaDefinition.MobPool pickMob(List<ArenaDefinition.MobPool> pools, int wave) {
        return pickMob(pools, wave, null);
    }

    private ArenaDefinition.MobPool pickMob(
            List<ArenaDefinition.MobPool> pools, int wave, Boolean bossOnly) {
        List<ArenaDefinition.MobPool> eligible = new ArrayList<ArenaDefinition.MobPool>();
        int totalWeight = 0;
        for (ArenaDefinition.MobPool pool : pools) {
            if (bossOnly != null && pool.isBoss() != bossOnly.booleanValue()) continue;
            if (pool.getWave() == 0 || pool.getWave() == wave) {
                eligible.add(pool);
                totalWeight += Math.max(0, pool.getWeight());
            }
        }
        if (eligible.isEmpty() || totalWeight <= 0) return null;

        int roll = random.nextInt(totalWeight);
        int current = 0;
        for (ArenaDefinition.MobPool pool : eligible) {
            current += Math.max(0, pool.getWeight());
            if (roll < current) return pool;
        }
        return eligible.get(0);
    }

    private void markRegularMobSpawned(String eventId) {
        spawnedRegularMobsInWave.put(
                eventId, spawnedRegularMobsInWave.getOrDefault(eventId, 0) + 1);
    }

    private boolean hasEligiblePool(
            List<ArenaDefinition.MobPool> pools, int wave, Boolean bossOnly) {
        return pickMob(pools, wave, bossOnly) != null;
    }

    private int countAliveBosses(List<Entity> entities) {
        int count = 0;
        for (Entity entity : entities) {
            if (entity == null || entity.isDead() || !entity.isValid()) continue;
            if (entity.hasMetadata("voidrift.mob.boss")
                    && entity.getMetadata("voidrift.mob.boss").get(0).asBoolean()) {
                count++;
            }
        }
        return count;
    }

    private int countAliveRegularMobs(List<Entity> entities) {
        int count = 0;
        for (Entity entity : entities) {
            if (entity == null || entity.isDead() || !entity.isValid()) continue;
            if (entity.hasMetadata("voidrift.mob.boss")
                    && entity.getMetadata("voidrift.mob.boss").get(0).asBoolean()) {
                continue;
            }
            count++;
        }
        return count;
    }

    private int countConfiguredBosses(ArenaDefinition arena, int wave) {
        int count = 0;
        for (ArenaDefinition.MobPool pool : arena.getMobPools()) {
            if (!pool.isBoss()) continue;
            if (pool.getWave() == 0 || pool.getWave() == wave)
                count += "ALL".equals(pool.getSpawnMode()) ? groupPoints(arena, pool).size() : 1;
        }
        return count;
    }

    private java.util.Set<String> getSpawnedBossKeys(String eventId) {
        java.util.Set<String> keys = spawnedBossKeys.get(eventId);
        if (keys == null) {
            keys = new java.util.HashSet<String>();
            spawnedBossKeys.put(eventId, keys);
        }
        return keys;
    }

    private String bossKey(int index, ArenaDefinition.MobPool pool) {
        String mobId =
                pool.getMobId() != null
                        ? pool.getMobId().toLowerCase(java.util.Locale.ROOT)
                        : "unknown";
        return index + ":" + mobId;
    }

    private int effectiveMaxMobs(ArenaDefinition arena) {
        return Math.max(1, arena.getMaxMobs());
    }

    private int randomBetween(int min, int max) {
        if (max <= min) return min;
        return min + random.nextInt(max - min + 1);
    }

    private void tagEntity(Entity entity, String eventId, ArenaDefinition.MobPool pool) {
        if (entity == null) return;
        entity.setMetadata("voidrift.event", new FixedMetadataValue(plugin, eventId));
        entity.setMetadata(
                "voidrift.spawned-at", new FixedMetadataValue(plugin, System.currentTimeMillis()));
        entity.setMetadata(
                "voidrift.mob.group", new FixedMetadataValue(plugin, pool.getSpawnKey()));
        entity.setMetadata("voidrift.mob.id", new FixedMetadataValue(plugin, pool.getMobId()));
        entity.setMetadata("voidrift.mob.type", new FixedMetadataValue(plugin, pool.getMobType()));
        entity.setMetadata("voidrift.mob.boss", new FixedMetadataValue(plugin, pool.isBoss()));
        entity.addScoreboardTag("voidrift_mob");
        entity.addScoreboardTag("voidrift_event_" + safeTag(eventId));
        if (pool.isBoss()) {
            entity.setMetadata(
                    "voidrift.boss.file", new FixedMetadataValue(plugin, pool.getMobId()));
            entity.addScoreboardTag("voidrift_boss");
        }
    }

    private String safeTag(String value) {
        if (value == null || value.trim().isEmpty()) return "unknown";
        return value.replaceAll("[^a-zA-Z0-9_.-]", "_");
    }

    private boolean usesMobSpawns(ActiveEvent event) {
        EventType type = event.getDefinition().getMobMechanic();
        return type == EventType.WAVE_SURVIVAL
                || type == EventType.BOSS_FIGHT
                || type == EventType.BOSS_RUSH
                || type == EventType.DUNGEON_RUN;
    }

    private int getTickCounter(String eventId) {
        Integer value = tickCounters.get(eventId);
        return value == null ? 0 : value;
    }

    public List<Entity> navigationEntities(String eventId) {
        return new ArrayList<Entity>(getTrackedEntities(eventId));
    }

    private List<Entity> getTrackedEntities(String eventId) {
        List<Entity> entities = spawnedEntities.get(eventId);
        if (entities == null) {
            entities = new ArrayList<Entity>();
            spawnedEntities.put(eventId, entities);
        }
        return entities;
    }

    private void cleanupDead(List<Entity> entities, String eventId) {
        Iterator<Entity> iterator = entities.iterator();
        while (iterator.hasNext()) {
            Entity entity = iterator.next();
            if (entity == null) {
                plugin.getLogger()
                        .info("WaveSpawner: removed null tracked mob for event " + eventId + ".");
                iterator.remove();
                continue;
            }
            if (entity.isDead() || !entity.isValid()) {
                plugin.getLogger()
                        .info(
                                "WaveSpawner: tracked mob disappeared for event "
                                        + eventId
                                        + " (type="
                                        + entity.getType()
                                        + ", dead="
                                        + entity.isDead()
                                        + ", valid="
                                        + entity.isValid()
                                        + ", world="
                                        + (entity.getWorld() != null
                                                ? entity.getWorld().getName()
                                                : "null")
                                        + ", loc="
                                        + entity.getLocation().getBlockX()
                                        + ","
                                        + entity.getLocation().getBlockY()
                                        + ","
                                        + entity.getLocation().getBlockZ()
                                        + ").");
                iterator.remove();
            }
        }
    }

    private Location normalizeSpawnLocation(ArenaDefinition arena, Location raw) {
        if (raw == null || raw.getWorld() == null) return raw;

        Location loc = raw.clone();
        if (plugin.getConfig().getBoolean("mob-spawning.defaults.center-on-block", true)) {
            loc.setX(loc.getBlockX() + 0.5);
            loc.setZ(loc.getBlockZ() + 0.5);
        }

        if (!loc.getChunk().isLoaded()) {
            loc.getChunk().load();
        }

        if (!plugin.getConfig().getBoolean("mob-spawning.defaults.safe-location", true)) {
            return loc;
        }

        Location safe = findSafeLocation(loc);
        if (safe != null) return safe;

        plugin.getLogger()
                .warning(
                        "WaveSpawner: spawn point may be unsafe at "
                                + loc.getWorld().getName()
                                + " "
                                + loc.getBlockX()
                                + ","
                                + loc.getBlockY()
                                + ","
                                + loc.getBlockZ()
                                + " (feet/head blocked). Using original point.");
        return loc;
    }

    private Location findSafeLocation(Location base) {
        int startY = base.getBlockY();
        for (int offset = 0; offset <= 6; offset++) {
            Location candidate = base.clone();
            candidate.setY(startY + offset);
            if (isSafeMobSpace(candidate)) return candidate;
        }
        for (int offset = 1; offset <= 3; offset++) {
            Location candidate = base.clone();
            candidate.setY(startY - offset);
            if (isSafeMobSpace(candidate)) return candidate;
        }
        return null;
    }

    private boolean isSafeMobSpace(Location loc) {
        Block feet = loc.getBlock();
        Block head = feet.getRelative(0, 1, 0);
        return feet.isPassable() && head.isPassable();
    }

    private void configureEventMob(
            Entity entity, ArenaDefinition arena, ArenaDefinition.MobPool pool) {
        if (entity == null) return;

        if (plugin.getConfig().getBoolean("mob-spawning.defaults.persistent", true)) {
            entity.setPersistent(true);
        }

        if (entity instanceof LivingEntity) {
            LivingEntity living = (LivingEntity) entity;
            if (plugin.getConfig()
                    .getBoolean("mob-spawning.defaults.prevent-natural-despawn", true)) {
                living.setRemoveWhenFarAway(false);
            }
            applyDisplayName(living, pool);
        }

        if (entity.getWorld().getDifficulty() == Difficulty.PEACEFUL && isHostileVanilla(pool)) {
            plugin.getLogger()
                    .warning(
                            "WaveSpawner: world '"
                                    + entity.getWorld().getName()
                                    + "' difficulty is PEACEFUL. Hostile vanilla mob '"
                                    + pool.getMobId()
                                    + "' can disappear instantly. Set difficulty to"
                                    + " EASY/NORMAL/HARD.");
        }
    }

    private boolean isHostileVanilla(ArenaDefinition.MobPool pool) {
        if (pool == null || !"VANILLA".equalsIgnoreCase(pool.getMobType())) return false;
        EntityType type = parseEntityType(pool.getMobId());
        if (type == null) return false;
        switch (type) {
            case ZOMBIE:
            case SKELETON:
            case CREEPER:
            case SPIDER:
            case CAVE_SPIDER:
            case ENDERMAN:
            case WITCH:
            case BLAZE:
            case SLIME:
            case MAGMA_CUBE:
            case DROWNED:
            case HUSK:
            case STRAY:
            case PILLAGER:
            case VINDICATOR:
            case EVOKER:
            case RAVAGER:
            case VEX:
            case PHANTOM:
            case WITHER_SKELETON:
            case ZOMBIFIED_PIGLIN:
            case PIGLIN:
            case PIGLIN_BRUTE:
            case HOGLIN:
            case ZOGLIN:
            case GHAST:
            case GUARDIAN:
            case ELDER_GUARDIAN:
            case SHULKER:
            case SILVERFISH:
            case ENDERMITE:
                return true;
            default:
                return false;
        }
    }

    private void applyDisplayName(LivingEntity entity, ArenaDefinition.MobPool pool) {
        if (entity == null || pool == null) return;
        if (!"VANILLA".equalsIgnoreCase(pool.getMobType())) return;

        String name = pool.getDisplayName();
        boolean showName = name != null && !name.trim().isEmpty();
        if (!showName
                && pool.isBoss()
                && plugin.getConfig()
                        .getBoolean("mob-spawning.defaults.name-vanilla-bosses", true)) {
            name =
                    plugin.getConfig()
                            .getString("mob-spawning.defaults.default-boss-name", "&c✦ {mob}")
                            .replace("{mob}", prettyMobName(pool.getMobId()));
            showName = true;
        }
        if (!showName) return;

        entity.setCustomName(plugin.getLang().color(name));
        entity.setCustomNameVisible(
                plugin.getConfig().getBoolean("mob-spawning.defaults.show-custom-names", true));
    }

    private String prettyMobName(String mobId) {
        if (mobId == null || mobId.trim().isEmpty()) return "Boss";
        String[] parts = mobId.toLowerCase(java.util.Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) sb.append(part.substring(1));
        }
        return sb.length() == 0 ? mobId : sb.toString();
    }

    private EntityType parseEntityType(String name) {
        try {
            return EntityType.valueOf(name.toUpperCase());
        } catch (Exception ignored) {
            return null;
        }
    }

    private void fireFlexEvent(org.bukkit.entity.Player player, String eventType, String eventId) {
        try {
            Class<?> pluginClass = Class.forName("ru.flexachievements.FlexAchievementsPlugin");
            Object instance = pluginClass.getMethod("getInstance").invoke(null);
            if (instance == null) return;
            java.lang.reflect.Method processMethod =
                    instance.getClass()
                            .getMethod(
                                    "process",
                                    org.bukkit.entity.Player.class,
                                    String.class,
                                    java.util.Map.class);
            java.util.Map<String, Object> context = new java.util.LinkedHashMap<String, Object>();
            context.put("event_id", eventId);
            processMethod.invoke(instance, player, eventType, context);
        } catch (Exception ignored) {
        }
    }
}
