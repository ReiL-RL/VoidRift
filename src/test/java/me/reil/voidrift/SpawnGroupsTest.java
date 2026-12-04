package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.arena.*;
import me.reil.voidrift.event.*;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.metadata.*;
import org.junit.*;

import java.util.*;
import java.util.logging.Logger;

public class SpawnGroupsTest {
    @Test
    public void explicitWaveClearsOnlyAfterTheFiniteRequestAndLivingMobsAreGone() throws Exception {
        ArenaDefinition arena = arena("ROUND_ROBIN", false);
        ArenaManager manager = mock(ArenaManager.class);
        when(manager.getArena(any())).thenReturn(arena);
        spawner = new WaveSpawner(plugin, manager);
        when(event.getDefinition().getMobMechanic()).thenReturn(EventType.WAVE_SURVIVAL);
        java.util.concurrent.atomic.AtomicInteger wave =
                new java.util.concurrent.atomic.AtomicInteger();
        when(event.getCurrentWave()).thenAnswer(call -> wave.get());
        doAnswer(
                        call -> {
                            wave.incrementAndGet();
                            return null;
                        })
                .when(event)
                .nextWave();
        spawner.queueGroup(event, "gate", 2, "", false, UUID.randomUUID());
        processOrders(arena);
        assertEquals(1, wave.get());
        assertEquals(2, created.size());
        processOrders(arena);
        verify(plugin.getObjectiveTracker(), never()).onWaveReached(anyString(), anyInt());
        for (Entity entity : created) when(entity.isDead()).thenReturn(true);
        processOrders(arena);
        assertEquals(2, wave.get());
        processOrders(arena);
        verify(plugin.getObjectiveTracker(), times(1)).onWaveReached("run", 1);
    }

    @Test
    public void explicitBossRushStillWaitsForThePreviousBoss() throws Exception {
        ArenaDefinition arena = arena("ALL", true);
        ArenaManager manager = mock(ArenaManager.class);
        when(manager.getArena(any())).thenReturn(arena);
        spawner = new WaveSpawner(plugin, manager);
        when(event.getDefinition().getMobMechanic()).thenReturn(EventType.BOSS_RUSH);
        spawner.queueGroup(event, "gate", 3, "", false, UUID.randomUUID());
        processOrders(arena);
        assertEquals(1, created.size());
        processOrders(arena);
        assertEquals(1, created.size());
        when(created.get(0).isDead()).thenReturn(true);
        processOrders(arena);
        assertEquals(2, created.size());
    }

    @Test
    public void explicitFiniteOrdersRespectCapacityAndNeverRefillAfterKills() throws Exception {
        ArenaDefinition arena = arena("ALL", false);
        ArenaManager manager = mock(ArenaManager.class);
        when(manager.getArena(any())).thenReturn(arena);
        spawner = new WaveSpawner(plugin, manager);
        spawner.queueGroup(event, "gate", 12, "", false, UUID.randomUUID());
        assertTrue(spawner.hasLivingOrQueuedMobs(event));
        processOrders(arena);
        assertEquals(10, created.size());
        processOrders(arena);
        assertEquals(10, created.size());
        for (Entity entity : new ArrayList<>(created)) when(entity.isDead()).thenReturn(true);
        processOrders(arena);
        assertEquals(12, created.size());
        for (Entity entity : created) when(entity.isDead()).thenReturn(true);
        processOrders(arena);
        assertEquals(12, created.size());
        assertFalse(spawner.hasLivingOrQueuedMobs(event));
    }

    @Test
    public void refillStopsAfterItsGoalAndCleanupCancelsPendingOrders() throws Exception {
        ArenaDefinition arena = arena("RANDOM", false);
        ArenaManager manager = mock(ArenaManager.class);
        when(manager.getArena(any())).thenReturn(arena);
        spawner = new WaveSpawner(plugin, manager);
        UUID actor = UUID.randomUUID();
        when(event.isParticipant(actor)).thenReturn(true);
        when(plugin.getObjectiveTracker().isScenarioNodeActive(event, actor, "guard"))
                .thenReturn(true);
        spawner.queueGroup(event, "gate", 2, "guard", true, actor);
        processOrders(arena);
        assertEquals(2, created.size());
        when(created.get(0).isDead()).thenReturn(true);
        processOrders(arena);
        assertEquals(3, created.size());
        when(plugin.getObjectiveTracker().isScenarioNodeActive(event, actor, "guard"))
                .thenReturn(false);
        for (Entity entity : created) when(entity.isDead()).thenReturn(true);
        processOrders(arena);
        assertEquals(3, created.size());
        spawner.queueGroup(event, "gate", 12, "", false, actor);
        spawner.cleanup(event);
        processOrders(arena);
        assertEquals(3, created.size());
    }

    private void processOrders(ArenaDefinition arena) throws Exception {
        java.lang.reflect.Method method =
                WaveSpawner.class.getDeclaredMethod(
                        "processOrders", ActiveEvent.class, ArenaDefinition.class);
        method.setAccessible(true);
        method.invoke(spawner, event, arena);
    }

    @Test
    public void bossRoundRobinMovesToNextPositionOnNextRun() throws Exception {
        ArenaDefinition arena = arena("ROUND_ROBIN", true);
        List<Entity> mobs = new ArrayList<>();
        java.lang.reflect.Method method =
                WaveSpawner.class.getDeclaredMethod(
                        "spawnConfiguredBosses",
                        ActiveEvent.class,
                        ArenaDefinition.class,
                        List.class);
        method.setAccessible(true);
        assertEquals(1, method.invoke(spawner, event, arena, mobs));
        spawner.cleanup(event);
        mobs.clear();
        assertEquals(1, method.invoke(spawner, event, arena, mobs));
        assertEquals(Arrays.asList(1, 2), positions);
    }

    VoidRiftPlugin plugin;
    World world;
    WaveSpawner spawner;
    ActiveEvent event;
    List<Integer> positions;
    List<Entity> created;

    @Before
    public void setup() {
        plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("spawn-groups"));
        when(plugin.getConfig().getBoolean(anyString(), anyBoolean())).thenReturn(false);
        world = mock(World.class);
        when(world.getName()).thenReturn("test");
        when(world.getDifficulty()).thenReturn(Difficulty.NORMAL);
        Chunk chunk = mock(Chunk.class);
        when(chunk.isLoaded()).thenReturn(true);
        when(world.getChunkAt(any(Location.class))).thenReturn(chunk);
        when(world.getChunkAt(anyInt(), anyInt())).thenReturn(chunk);
        positions = new ArrayList<>();
        created = new ArrayList<>();
        when(world.spawnEntity(any(Location.class), any(EntityType.class)))
                .thenAnswer(
                        call -> {
                            positions.add(((Location) call.getArgument(0)).getBlockX());
                            Entity entity = mock(Entity.class);
                            when(entity.getWorld()).thenReturn(world);
                            when(entity.getLocation()).thenReturn(call.getArgument(0));
                            when(entity.isValid()).thenReturn(true);
                            Map<String, MetadataValue> meta = new HashMap<>();
                            doAnswer(
                                            x -> {
                                                meta.put(x.getArgument(0), x.getArgument(1));
                                                return null;
                                            })
                                    .when(entity)
                                    .setMetadata(anyString(), any(MetadataValue.class));
                            when(entity.hasMetadata(anyString()))
                                    .thenAnswer(x -> meta.containsKey(x.getArgument(0)));
                            when(entity.getMetadata(anyString()))
                                    .thenAnswer(
                                            x ->
                                                    Collections.singletonList(
                                                            meta.get(x.getArgument(0))));
                            created.add(entity);
                            return entity;
                        });
        spawner = new WaveSpawner(plugin, mock(ArenaManager.class));
        event = mock(ActiveEvent.class);
        EventDefinition def = mock(EventDefinition.class);
        when(def.getId()).thenReturn("run");
        when(def.getMobMechanic()).thenReturn(EventType.CUSTOM);
        when(event.getDefinition()).thenReturn(def);
        when(event.getCurrentWave()).thenReturn(1);
    }

    ArenaDefinition arena(String mode, boolean boss) {
        ArenaDefinition.MobPool
                gate =
                        new ArenaDefinition.MobPool(
                                "ZOMBIE",
                                "VANILLA",
                                null,
                                null,
                                1,
                                0,
                                boss,
                                0,
                                "gate",
                                mode,
                                "Стража ворот"),
                hall =
                        new ArenaDefinition.MobPool(
                                "ZOMBIE", "VANILLA", null, null, 0, 0, false, 0, "hall", "RANDOM",
                                "Зал");
        List<ArenaDefinition.SpawnPoint> gatePoints = new ArrayList<>();
        for (int x = 1; x <= 3; x++)
            gatePoints.add(new ArenaDefinition.SpawnPoint("g" + x, new Location(world, x, 64, 0)));
        List<ArenaDefinition.SpawnPoint> hallPoints =
                Collections.singletonList(
                        new ArenaDefinition.SpawnPoint("hall", new Location(world, 50, 64, 0)));
        Map<String, List<ArenaDefinition.SpawnPoint>> points = new LinkedHashMap<>();
        points.put("gate", gatePoints);
        points.put("hall", hallPoints);
        return new ArenaDefinition(
                "arena",
                "test",
                null,
                null,
                gatePoints,
                null,
                null,
                points,
                Arrays.asList(gate, hall),
                10,
                0,
                null);
    }

    void regular(ArenaDefinition arena, int budget) throws Exception {
        java.lang.reflect.Method method =
                WaveSpawner.class.getDeclaredMethod(
                        "spawnRegularBatch",
                        ActiveEvent.class,
                        ArenaDefinition.class,
                        List.class,
                        int.class);
        method.setAccessible(true);
        List<Entity> mobs = new ArrayList<>();
        method.invoke(spawner, event, arena, mobs, budget);
        assertEquals(budget, mobs.size());
    }

    @Test
    public void roundRobinUsesOnlyOwnGroupAndResetsBetweenRuns() throws Exception {
        regular(arena("ROUND_ROBIN", false), 4);
        assertEquals(Arrays.asList(1, 2, 3, 1), positions);
        spawner.cleanup(event);
        positions.clear();
        regular(arena("ROUND_ROBIN", false), 1);
        assertEquals(Collections.singletonList(1), positions);
    }

    @Test
    public void allPointsDoesNotMultiplyBudgetAndContinuesAcrossCycles() throws Exception {
        regular(arena("ALL", false), 2);
        assertEquals(Arrays.asList(1, 2), positions);
        regular(arena("ALL", false), 2);
        assertEquals(Arrays.asList(1, 2, 3, 1), positions);
    }

    @Test
    public void randomUsesOnlyConfiguredPositionsOfItsGroup() throws Exception {
        regular(arena("RANDOM", false), 30);
        assertEquals(30, positions.size());
        assertTrue(positions.stream().allMatch(x -> x >= 1 && x <= 3));
    }

    @Test
    public void bossAllSpawnsOncePerOwnPointAndNeverRespawnsKilledBosses() throws Exception {
        ArenaDefinition arena = arena("ALL", true);
        List<Entity> mobs = new ArrayList<>();
        java.lang.reflect.Method method =
                WaveSpawner.class.getDeclaredMethod(
                        "spawnConfiguredBosses",
                        ActiveEvent.class,
                        ArenaDefinition.class,
                        List.class);
        method.setAccessible(true);
        assertEquals(3, method.invoke(spawner, event, arena, mobs));
        assertEquals(Arrays.asList(1, 2, 3), positions);
        mobs.clear();
        assertEquals(0, method.invoke(spawner, event, arena, mobs));
    }

    @Test
    public void bossRushKeepsAllPointsSequential() throws Exception {
        ArenaDefinition arena = arena("ALL", true);
        List<Entity> mobs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        java.lang.reflect.Method method =
                WaveSpawner.class.getDeclaredMethod(
                        "spawnNextBossRushBoss",
                        ActiveEvent.class,
                        ArenaDefinition.class,
                        List.class,
                        Set.class);
        method.setAccessible(true);
        for (int i = 0; i < 3; i++) {
            assertEquals(1, method.invoke(spawner, event, arena, mobs, seen));
            mobs.clear();
        }
        assertEquals(0, method.invoke(spawner, event, arena, mobs, seen));
        assertEquals(Arrays.asList(1, 2, 3), positions);
    }
}
