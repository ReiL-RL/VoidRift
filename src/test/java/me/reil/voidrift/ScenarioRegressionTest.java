package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.arena.*;
import me.reil.voidrift.config.*;
import me.reil.voidrift.event.*;
import me.reil.voidrift.objective.*;
import me.reil.voidrift.portal.PortalManager;
import me.reil.voidrift.reward.RewardManager;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Logger;

public class ScenarioRegressionTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private VoidRiftPlugin plugin;
    private ObjectiveTracker tracker;
    private MockedStatic<Bukkit> bukkit;
    private ActiveEvent event;
    private Player first, second;
    private final List<World> testWorlds = new ArrayList<>();

    @Before
    public void setup() {
        plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("VoidRift-test"));
        first = player();
        second = player();
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getPlayer(first.getUniqueId())).thenReturn(first);
        bukkit.when(() -> Bukkit.getPlayer(second.getUniqueId())).thenReturn(second);
        tracker = new ObjectiveTracker(plugin);
        when(plugin.getObjectiveTracker()).thenReturn(tracker);
    }

    @After
    public void close() {
        bukkit.close();
    }

    private Player player() {
        Player p = mock(Player.class);
        when(p.getUniqueId()).thenReturn(UUID.randomUUID());
        when(p.isOnline()).thenReturn(true);
        World world = mock(World.class);
        testWorlds.add(world); // Bukkit Location keeps only a weak reference to its world.
        when(p.getLocation()).thenReturn(new Location(world, 0, 100, 0));
        return p;
    }

    private EventDefinition definition(Objective... goals) {
        return new EventDefinition(
                "probe",
                "Probe",
                "",
                EventType.CUSTOM,
                "arena",
                300,
                1800,
                1,
                10,
                Collections.emptyList(),
                0,
                0,
                Arrays.asList(goals),
                true,
                null);
    }

    private Objective goal(ObjectiveType type, int amount) {
        return new Objective(type, amount, null);
    }

    private void start(EventDefinition def) {
        event = new ActiveEvent(def);
        when(plugin.getEventManager().getActiveEvent("probe")).thenReturn(event);
        event.addParticipant(first.getUniqueId());
        event.addParticipant(second.getUniqueId());
        tracker.onEventStart("probe");
        tracker.onPlayerJoin("probe", first.getUniqueId());
        tracker.onPlayerJoin("probe", second.getUniqueId());
    }

    private boolean done(Player p) {
        return tracker.hasCompleted("probe", p.getUniqueId());
    }

    @Test
    public void taskCueSkipsJoinAndCounterUpdatesAndNotifiesTheWholeTeamOnce() {
        org.bukkit.configuration.file.YamlConfiguration config = new org.bukkit.configuration.file.YamlConfiguration();
        when(plugin.getConfig()).thenReturn(config);
        for (boolean graph : new boolean[]{false,true}) {
            clearInvocations(first,second);
            EventDefinition def=definition();def.setSharedQuest(true);def.setStageNotification("SOUND");
            def.setQuestChain(Arrays.asList(
                new QuestStage(Collections.singletonList(new Objective(ObjectiveType.CUSTOM,2,"one")),"Найдите два ключа"),
                new QuestStage(Collections.singletonList(new Objective(ObjectiveType.CUSTOM,1,"two")),"Откройте ворота")));
            if(graph) {
                List<Map<String,Object>> chain=Arrays.asList(
                    ScenarioGraphTest.map("graph-id","first","objectives",Collections.singletonList(ScenarioGraphTest.map("type","CUSTOM"))),
                    ScenarioGraphTest.map("graph-id","second","objectives",Collections.singletonList(ScenarioGraphTest.map("type","CUSTOM"))));
                def.setGraph(new me.reil.voidrift.graph.ScenarioGraph(
                    ScenarioGraphTest.map("nodes",Arrays.asList(ScenarioGraphTest.node("start","START"),
                        ScenarioGraphTest.map("id","first","type","GOAL","stage","first"),
                        ScenarioGraphTest.map("id","second","type","GOAL","stage","second"),ScenarioGraphTest.node("win","SUCCESS")),
                        "edges",Arrays.asList(ScenarioGraphTest.link("start","first"),ScenarioGraphTest.link("first","second"),ScenarioGraphTest.link("second","win"))),chain));
            }
            start(def);
            tracker.getCurrentObjectives(event,first.getUniqueId());
            tracker.onCustom("probe",first.getUniqueId(),"one");
            verify(first,never()).playSound(any(Location.class),any(Sound.class),anyFloat(),anyFloat());
            tracker.onCustom("probe",second.getUniqueId(),"one");
            verify(first,times(1)).playSound(any(Location.class),eq(Sound.BLOCK_NOTE_BLOCK_CHIME),anyFloat(),anyFloat());
            verify(second,times(1)).playSound(any(Location.class),eq(Sound.BLOCK_NOTE_BLOCK_CHIME),anyFloat(),anyFloat());
            tracker.tick(event);
            verify(first,times(1)).playSound(any(Location.class),eq(Sound.BLOCK_NOTE_BLOCK_CHIME),anyFloat(),anyFloat());
        }
    }

    @Test
    public void optionalTaskActivatedFirstDoesNotReorderPrimaryTextOrProgress() {
        EventDefinition def=definition();def.setSharedQuest(false);
        def.setQuestChain(Arrays.asList(
            new QuestStage(Collections.singletonList(new Objective(ObjectiveType.CUSTOM,2,"main")),"Основная задача"),
            new QuestStage(Collections.singletonList(new Objective(ObjectiveType.CUSTOM,1,"secret")),"Необязательная задача")));
        List<Map<String,Object>> chain=Arrays.asList(
            ScenarioGraphTest.map("graph-id","main","objectives",Collections.singletonList(ScenarioGraphTest.map("type","CUSTOM"))),
            ScenarioGraphTest.map("graph-id","secret","objectives",Collections.singletonList(ScenarioGraphTest.map("type","CUSTOM"))));
        def.setGraph(new me.reil.voidrift.graph.ScenarioGraph(
            ScenarioGraphTest.map("nodes",Arrays.asList(ScenarioGraphTest.node("start","START"),
                ScenarioGraphTest.map("id","main","type","GOAL","stage","main"),
                ScenarioGraphTest.map("id","secret","type","GOAL","stage","secret"),ScenarioGraphTest.node("win","SUCCESS")),
                "edges",Arrays.asList(ScenarioGraphTest.link("start","secret"),ScenarioGraphTest.link("start","main"),
                    ScenarioGraphTest.link("secret","win"),ScenarioGraphTest.link("main","win"))),chain));
        start(def);
        assertEquals(Arrays.asList("Основная задача","Необязательная задача"),tracker.getCurrentScenarioMessages(event,first.getUniqueId()));
        tracker.onCustom("probe",first.getUniqueId(),"main");
        assertEquals("main",tracker.getCurrentObjectives(event,first.getUniqueId()).get(0).getTarget());
        assertEquals(1,tracker.getObjectiveProgress(event,first.getUniqueId(),0));
        assertEquals(0,tracker.getObjectiveProgress(event,first.getUniqueId(),1));
    }

    @Test
    public void persistentPanelFollowsEachPlayersStageWithoutFutureTextOrChat() {
        EventDefinition def=definition();def.setSharedQuest(false);def.setScenarioDisplay("PANEL");
        def.setQuestChain(Arrays.asList(
                new QuestStage(Collections.singletonList(new Objective(ObjectiveType.CUSTOM,1,"one")),"Идите к маяку"),
                new QuestStage(Collections.singletonList(new Objective(ObjectiveType.CUSTOM,1,"two")),"Откройте тайник")));
        start(def);
        assertEquals(Collections.singletonList("Идите к маяку"),tracker.getCurrentScenarioMessages(event,first.getUniqueId()));
        tracker.showScenarioHint(event,first,"Ищи слева от входа");
        assertTrue(tracker.getCurrentScenarioMessages(event,first.getUniqueId()).contains("Ищи слева от входа"));
        assertFalse(tracker.getCurrentScenarioMessages(event,second.getUniqueId()).contains("Ищи слева от входа"));
        tracker.onCustom("probe",first.getUniqueId(),"one");
        assertEquals(Collections.singletonList("Откройте тайник"),tracker.getCurrentScenarioMessages(event,first.getUniqueId()));
        assertEquals(Collections.singletonList("Идите к маяку"),tracker.getCurrentScenarioMessages(event,second.getUniqueId()));
        verify(first,never()).sendMessage(anyString());
    }

    @Test
    public void graphPanelOnlyUsesActiveNodesNotCompletedOrFutureMessages() {
        EventDefinition def=definition();def.setSharedQuest(true);def.setScenarioDisplay("PANEL");
        def.setQuestChain(Arrays.asList(
                new QuestStage(Collections.singletonList(new Objective(ObjectiveType.CUSTOM,1,"one")),"Первый этап"),
                new QuestStage(Collections.singletonList(new Objective(ObjectiveType.CUSTOM,1,"two")),"Следующий этап")));
        List<Map<String,Object>> chain=Arrays.asList(
                ScenarioGraphTest.map("graph-id","first","objectives",Collections.singletonList(ScenarioGraphTest.map("type","CUSTOM"))),
                ScenarioGraphTest.map("graph-id","second","objectives",Collections.singletonList(ScenarioGraphTest.map("type","CUSTOM"))));
        def.setGraph(new me.reil.voidrift.graph.ScenarioGraph(
                ScenarioGraphTest.map("nodes",Arrays.asList(
                        ScenarioGraphTest.node("start","START"),
                        ScenarioGraphTest.map("id","clue","type","MESSAGE","message","Запомните номер 1739"),
                        ScenarioGraphTest.map("id","first","type","GOAL","stage","first"),
                        ScenarioGraphTest.map("id","second","type","GOAL","stage","second"),
                        ScenarioGraphTest.node("win","SUCCESS")),
                        "edges",Arrays.asList(ScenarioGraphTest.link("start","clue"),ScenarioGraphTest.link("clue","first"),ScenarioGraphTest.link("first","second"),ScenarioGraphTest.link("second","win"))),chain));
        start(def);
        assertTrue(tracker.getCurrentScenarioMessages(event,first.getUniqueId()).contains("Первый этап"));
        assertTrue(tracker.getCurrentScenarioMessages(event,second.getUniqueId()).contains("Запомните номер 1739"));
        assertFalse(tracker.getCurrentScenarioMessages(event,first.getUniqueId()).contains("Следующий этап"));
        tracker.onCustom("probe",first.getUniqueId(),"one");
        assertEquals(Collections.singletonList("Следующий этап"),tracker.getCurrentScenarioMessages(event,first.getUniqueId()));
        verify(first,never()).sendMessage(anyString());
    }

    @Test
    public void craftingBatchAddsItemsRatherThanOneClickAndIgnoresZero() {
        start(definition(new Objective(ObjectiveType.CRAFT_ITEM, 3, "REDSTONE_TORCH")));
        tracker.onCraftItem("probe", first.getUniqueId(), "REDSTONE_TORCH", 0);
        assertFalse(done(first));
        tracker.onCraftItem("probe", first.getUniqueId(), "REDSTONE_TORCH", 3);
        assertTrue(done(first));
    }

    @Test
    public void actualCraftClickDeliversConfirmedBatchToTheGoal() {
        start(definition(new Objective(ObjectiveType.CRAFT_ITEM, 3, "REDSTONE_TORCH")));
        when(plugin.getEventManager().getActiveEvents()).thenReturn(Collections.singletonList(event));
        when(plugin.getArenaManager().getArena("arena").isInside(any(Location.class))).thenReturn(true);
        org.bukkit.scheduler.BukkitScheduler scheduler = mock(org.bukkit.scheduler.BukkitScheduler.class);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        List<Runnable> tasks = new ArrayList<>();
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(call -> {
            tasks.add(call.getArgument(1));return mock(org.bukkit.scheduler.BukkitTask.class);
        });
        org.bukkit.inventory.CraftingInventory inventory = mock(org.bukkit.inventory.CraftingInventory.class);
        java.util.concurrent.atomic.AtomicReference<org.bukkit.inventory.ItemStack[]> matrix =
                new java.util.concurrent.atomic.AtomicReference<>(new org.bukkit.inventory.ItemStack[]{
                    new org.bukkit.inventory.ItemStack(Material.REDSTONE,3),
                    new org.bukkit.inventory.ItemStack(Material.STICK,3)});
        when(inventory.getMatrix()).thenAnswer(call -> matrix.get());
        when(inventory.getResult()).thenReturn(new org.bukkit.inventory.ItemStack(Material.REDSTONE_TORCH));
        org.bukkit.event.inventory.CraftItemEvent click = mock(org.bukkit.event.inventory.CraftItemEvent.class);
        when(click.getWhoClicked()).thenReturn(first);
        when(click.getInventory()).thenReturn(inventory);
        when(click.getAction()).thenReturn(org.bukkit.event.inventory.InventoryAction.MOVE_TO_OTHER_INVENTORY);
        when(click.isShiftClick()).thenReturn(true);
        new me.reil.voidrift.listener.EventListener(plugin,plugin.getEventManager()).onCraft(click);
        assertFalse(done(first));
        matrix.set(new org.bukkit.inventory.ItemStack[2]);
        tasks.forEach(Runnable::run);
        assertTrue(done(first));
    }

    @Test
    public void cleanupStageWaitsForLivingEnemiesAndDeferredSpawnOrders() {
        start(definition(goal(ObjectiveType.ALL_MOBS_DEAD, 1)));
        when(plugin.getWaveSpawner().hasLivingOrQueuedMobs(event)).thenReturn(true);
        tracker.tick(event);
        assertFalse(done(first));
        when(plugin.getWaveSpawner().hasLivingOrQueuedMobs(event)).thenReturn(false);
        tracker.tick(event);
        assertTrue(done(first));
    }

    @Test
    public void dungeonSpawnsOnlyRemainingKillQuotaAndStopsOutsideCombatStages() throws Exception {
        EventDefinition def = definition();
        def.setMechanics(EventMechanics.load(StrictYaml.parse("mob-spawning: DUNGEON_RUN\n")));
        def.setSharedQuest(true);
        def.setQuestChain(
                Arrays.asList(
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.KILL_MOBS, 2, "ZOMBIE")),
                                "Guards"),
                        new QuestStage(
                                Collections.singletonList(goal(ObjectiveType.SURVIVE_TIME, 20)),
                                "Defend"),
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.KILL_BOSS, 1, "RAVAGER")),
                                "Boss")));
        start(def);
        SpawnGroupsTest fixture = new SpawnGroupsTest();
        fixture.setup();
        when(fixture.plugin.getObjectiveTracker()).thenReturn(tracker);
        ArenaDefinition arena = fixture.arena("ALL", false);
        java.lang.reflect.Method spawn =
                WaveSpawner.class.getDeclaredMethod(
                        "spawnRegularBatch",
                        ActiveEvent.class,
                        ArenaDefinition.class,
                        List.class,
                        int.class);
        spawn.setAccessible(true);
        List<org.bukkit.entity.Entity> mobs = new ArrayList<>();
        assertEquals(0, tracker.remainingDungeonMobs(event, "HUSK", false));
        spawn.invoke(fixture.spawner, event, arena, mobs, 10);
        assertEquals(2, mobs.size());
        spawn.invoke(fixture.spawner, event, arena, mobs, 10);
        assertEquals(2, mobs.size());
        when(mobs.get(0).isDead()).thenReturn(true);
        tracker.onMobKill("probe", first.getUniqueId(), "ZOMBIE", null, false);
        assertEquals(1, tracker.remainingDungeonMobs(event, "ZOMBIE", false));
        spawn.invoke(fixture.spawner, event, arena, mobs, 10);
        assertEquals(2, mobs.size());
        when(mobs.get(1).isDead()).thenReturn(true);
        tracker.onMobKill("probe", second.getUniqueId(), "ZOMBIE", null, false);
        assertEquals(Integer.MAX_VALUE, tracker.remainingDungeonMobs(event, "ZOMBIE", false));
        event.advanceQuestStage(); // The timed defence has ended; only the boss remains.
        assertEquals(0, tracker.remainingDungeonMobs(event, "ZOMBIE", false));
        spawn.invoke(fixture.spawner, event, arena, mobs, 10);
        assertEquals(2, mobs.size());
    }

    @Test
    public void graphBossGoalIsUnavailableUntilItsStageAndKillThenCompletesIt() throws Exception {
        EventDefinition def = definition();
        def.setSharedQuest(true);
        def.setQuestChain(
                Arrays.asList(
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.COLLECT_ITEM, 1, "DIAMOND")),
                                "Key"),
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.KILL_BOSS, 1, "RAVAGER")),
                                "Boss")));
        List<Map<String, Object>> chain =
                Arrays.asList(
                        ScenarioGraphTest.map(
                                "graph-id",
                                "key",
                                "objectives",
                                Collections.singletonList(
                                        ScenarioGraphTest.map("type", "COLLECT_ITEM"))),
                        ScenarioGraphTest.map(
                                "graph-id",
                                "boss",
                                "objectives",
                                Collections.singletonList(
                                        ScenarioGraphTest.map("type", "KILL_BOSS"))));
        def.setGraph(
                new me.reil.voidrift.graph.ScenarioGraph(
                        ScenarioGraphTest.map(
                                "nodes",
                                Arrays.asList(
                                        ScenarioGraphTest.node("start", "START"),
                                        ScenarioGraphTest.map(
                                                "id", "key", "type", "GOAL", "stage", "key"),
                                        ScenarioGraphTest.map(
                                                "id", "boss", "type", "GOAL", "stage", "boss"),
                                        ScenarioGraphTest.node("win", "SUCCESS")),
                                "edges",
                                Arrays.asList(
                                        ScenarioGraphTest.link("start", "key"),
                                        ScenarioGraphTest.link("key", "boss"),
                                        ScenarioGraphTest.link("boss", "win"))),
                        chain));
        ActiveEvent empty = new ActiveEvent(def);
        assertTrue(tracker.getCurrentObjectives(empty).isEmpty());
        SpawnGroupsTest fixture = new SpawnGroupsTest();
        fixture.setup();
        when(fixture.plugin.getObjectiveTracker()).thenReturn(tracker);
        ArenaDefinition arena = fixture.arena("RANDOM", true);
        java.lang.reflect.Method spawn =
                WaveSpawner.class.getDeclaredMethod(
                        "spawnConfiguredBosses",
                        ActiveEvent.class,
                        ArenaDefinition.class,
                        List.class);
        spawn.setAccessible(true);
        List<org.bukkit.entity.Entity> mobs = new ArrayList<>();
        assertEquals(0, spawn.invoke(fixture.spawner, empty, arena, mobs));
        start(def);
        assertEquals(
                ObjectiveType.COLLECT_ITEM, tracker.getCurrentObjectives(event).get(0).getType());
        assertEquals(0, spawn.invoke(fixture.spawner, event, arena, mobs));
        tracker.onMobKill("probe", first.getUniqueId(), "RAVAGER", "RAVAGER", false);
        assertFalse(done(first));
        tracker.onItemCollect("probe", first.getUniqueId(), "DIAMOND");
        assertEquals(ObjectiveType.KILL_BOSS, tracker.getCurrentObjectives(event).get(0).getType());
        assertEquals(1, spawn.invoke(fixture.spawner, event, arena, mobs));
        tracker.onMobKill("probe", first.getUniqueId(), "RAVAGER", "RAVAGER", false);
        assertTrue(done(first));
    }

    @Test
    public void graphDoesNotCarryFractionalDamageIntoAnInactiveGoal() {
        EventDefinition def = definition();
        def.setSharedQuest(false);
        def.setQuestChain(
                Arrays.asList(
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.COLLECT_ITEM, 1, "DIAMOND")),
                                "Collect"),
                        new QuestStage(
                                Collections.singletonList(goal(ObjectiveType.DEAL_DAMAGE, 1)),
                                "Damage")));
        List<Map<String, Object>> chain =
                Arrays.asList(
                        ScenarioGraphTest.map(
                                "graph-id",
                                "a",
                                "objectives",
                                Collections.singletonList(
                                        ScenarioGraphTest.map("type", "COLLECT_ITEM"))),
                        ScenarioGraphTest.map(
                                "graph-id",
                                "b",
                                "objectives",
                                Collections.singletonList(
                                        ScenarioGraphTest.map("type", "DEAL_DAMAGE"))));
        def.setGraph(
                new me.reil.voidrift.graph.ScenarioGraph(
                        ScenarioGraphTest.map(
                                "nodes",
                                Arrays.asList(
                                        ScenarioGraphTest.node("start", "START"),
                                        ScenarioGraphTest.map(
                                                "id", "a", "type", "GOAL", "stage", "a"),
                                        ScenarioGraphTest.map(
                                                "id", "b", "type", "GOAL", "stage", "b"),
                                        ScenarioGraphTest.node("win", "SUCCESS")),
                                "edges",
                                Arrays.asList(
                                        ScenarioGraphTest.link("start", "a"),
                                        ScenarioGraphTest.link("a", "b"),
                                        ScenarioGraphTest.link("b", "win"))),
                        chain));
        start(def);
        tracker.onDamageDealt("probe", first.getUniqueId(), .75);
        tracker.onItemCollect("probe", first.getUniqueId(), "DIAMOND");
        tracker.onDamageDealt("probe", first.getUniqueId(), .5);
        assertFalse(done(first));
        tracker.onDamageDealt("probe", first.getUniqueId(), .5);
        assertTrue(done(first));
    }

    @Test
    public void unloadingAnArenaWorldStopsOnlyItsEventsBeforeEntitiesAreDiscarded() {
        start(definition(goal(ObjectiveType.KILL_MOBS, 1)));
        org.bukkit.World world = mock(org.bukkit.World.class);
        when(world.getName()).thenReturn("arena_world");
        when(plugin.getArenaManager().getArena("arena").getWorld()).thenReturn("arena_world");
        when(plugin.getEventManager().getActiveEvents())
                .thenReturn(Collections.singletonList(event));
        new me.reil.voidrift.listener.EventListener(plugin, plugin.getEventManager())
                .onArenaWorldUnload(new org.bukkit.event.world.WorldUnloadEvent(world));
        verify(plugin.getEventManager()).stopEvent("probe");
    }

    @Test
    public void graphTracksParallelGoalsButCannotPreCompleteAnInactiveStage() {
        EventDefinition def = definition();
        def.setSharedQuest(false);
        def.setQuestChain(
                Arrays.asList(
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.MINE_BLOCK, 2, "STONE")),
                                "Mine"),
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.COLLECT_ITEM, 1, "DIAMOND")),
                                "Collect"),
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.COLLECT_ITEM, 1, "BREAD")),
                                "Then eat")));
        List<Map<String, Object>> chain = new ArrayList<>(ScenarioGraphTest.chain());
        chain.add(
                ScenarioGraphTest.map(
                        "graph-id",
                        "stage_b",
                        "objectives",
                        Collections.singletonList(ScenarioGraphTest.map("type", "COLLECT_ITEM"))));
        chain.add(
                ScenarioGraphTest.map(
                        "graph-id",
                        "stage_c",
                        "objectives",
                        Collections.singletonList(ScenarioGraphTest.map("type", "COLLECT_ITEM"))));
        List<Map<String, Object>> nodes =
                Arrays.asList(
                        ScenarioGraphTest.node("start", "START"),
                        ScenarioGraphTest.node("split", "PARALLEL"),
                        ScenarioGraphTest.map("id", "mine", "type", "GOAL", "stage", "stage_a"),
                        ScenarioGraphTest.map("id", "collect", "type", "GOAL", "stage", "stage_b"),
                        ScenarioGraphTest.node("merge", "MERGE"),
                        ScenarioGraphTest.map("id", "last", "type", "GOAL", "stage", "stage_c"),
                        ScenarioGraphTest.node("win", "SUCCESS"));
        List<Map<String, Object>> edges =
                Arrays.asList(
                        ScenarioGraphTest.link("start", "split"),
                        ScenarioGraphTest.link("split", "mine"),
                        ScenarioGraphTest.link("split", "collect"),
                        ScenarioGraphTest.link("mine", "merge"),
                        ScenarioGraphTest.link("collect", "merge"),
                        ScenarioGraphTest.link("merge", "last"),
                        ScenarioGraphTest.link("last", "win"));
        def.setGraph(
                new me.reil.voidrift.graph.ScenarioGraph(
                        ScenarioGraphTest.map("nodes", nodes, "edges", edges), chain));
        start(def);
        tracker.onItemCollect("probe", first.getUniqueId(), "BREAD");
        tracker.onBlockBreak("probe", first.getUniqueId(), "STONE");
        tracker.onItemCollect("probe", first.getUniqueId(), "DIAMOND");
        assertFalse(done(first));
        tracker.onBlockBreak("probe", first.getUniqueId(), "STONE");
        assertFalse(done(first));
        assertEquals(1, tracker.getCurrentObjectives(event, first.getUniqueId()).size());
        tracker.onItemCollect("probe", first.getUniqueId(), "BREAD");
        assertTrue(done(first));
        assertFalse(done(second));
        tracker.onItemCollect("probe", first.getUniqueId(), "BREAD");
        verify(plugin.getRewardManager(), times(1)).giveRewards(first, event);
        tracker.onEventEnd("probe");
        tracker.onEventStart("probe");
        assertFalse(done(first));
    }

    @Test
    public void sharedGraphCannotApplyOneWaveSignalToTwoSequentialNodes() {
        EventDefinition def = definition();
        def.setSharedQuest(true);
        def.setQuestChain(
                Arrays.asList(
                        new QuestStage(
                                Collections.singletonList(goal(ObjectiveType.CLEAR_WAVES, 1)),
                                "First"),
                        new QuestStage(
                                Collections.singletonList(goal(ObjectiveType.CLEAR_WAVES, 1)),
                                "Second")));
        List<Map<String, Object>> chain =
                Arrays.asList(
                        ScenarioGraphTest.map(
                                "graph-id",
                                "a",
                                "objectives",
                                Collections.singletonList(
                                        ScenarioGraphTest.map("type", "CLEAR_WAVES"))),
                        ScenarioGraphTest.map(
                                "graph-id",
                                "b",
                                "objectives",
                                Collections.singletonList(
                                        ScenarioGraphTest.map("type", "CLEAR_WAVES"))));
        def.setGraph(
                new me.reil.voidrift.graph.ScenarioGraph(
                        ScenarioGraphTest.map(
                                "nodes",
                                Arrays.asList(
                                        ScenarioGraphTest.node("start", "START"),
                                        ScenarioGraphTest.map(
                                                "id", "a", "type", "GOAL", "stage", "a"),
                                        ScenarioGraphTest.map(
                                                "id", "b", "type", "GOAL", "stage", "b"),
                                        ScenarioGraphTest.node("win", "SUCCESS")),
                                "edges",
                                Arrays.asList(
                                        ScenarioGraphTest.link("start", "a"),
                                        ScenarioGraphTest.link("a", "b"),
                                        ScenarioGraphTest.link("b", "win"))),
                        chain));
        start(def);
        tracker.onWaveReached("probe", 1);
        assertFalse(done(first));
        assertFalse(done(second));
        tracker.onWaveReached("probe", 2);
        assertTrue(done(first));
        assertTrue(done(second));
        tracker.onWaveReached("probe", 3);
        verify(plugin.getRewardManager(), times(1)).giveRewards(first, event);
        verify(plugin.getRewardManager(), times(1)).giveRewards(second, event);
    }

    @Test
    public void fractionalDamageAccumulatesInsteadOfDisappearing() {
        start(definition(goal(ObjectiveType.DEAL_DAMAGE, 2)));
        for (int i = 0; i < 8; i++) tracker.onDamageDealt("probe", first.getUniqueId(), 0.25);
        assertTrue(done(first));
        assertFalse(done(second));
    }

    @Test
    public void miningNeedsTheConfiguredBlockToolAndEnchantment() {
        Objective objective =
                EventSchema.objective(
                        StrictYaml.parse(
                                        "type: MINE_BLOCK\n"
                                                + "amount: 2\n"
                                                + "target: DIAMOND_ORE\n"
                                                + "item-condition:\n"
                                                + "  material: IRON_PICKAXE\n"
                                                + "  enchantments:\n"
                                                + "    - id: minecraft:fortune\n"
                                                + "      level: 3\n")
                                .getValues(false));
        start(definition(objective));
        ItemSnapshot right =
                new ItemSnapshot("IRON_PICKAXE", Collections.singletonMap("fortune", 3));
        tracker.onBlockBreak("probe", first.getUniqueId(), "STONE", right);
        tracker.onBlockBreak(
                "probe",
                first.getUniqueId(),
                "DIAMOND_ORE",
                new ItemSnapshot("DIAMOND_PICKAXE", Collections.singletonMap("fortune", 3)));
        tracker.onBlockBreak(
                "probe",
                first.getUniqueId(),
                "DIAMOND_ORE",
                new ItemSnapshot("IRON_PICKAXE", Collections.singletonMap("fortune", 2)));
        tracker.onBlockBreak("probe", first.getUniqueId(), "DIAMOND_ORE");
        tracker.onBlockBreak("probe", first.getUniqueId(), "DIAMOND_ORE", right);
        assertFalse(done(first));
        tracker.onBlockBreak("probe", first.getUniqueId(), "DIAMOND_ORE", right);
        assertTrue(done(first));
    }

    @Test
    public void bowRequirementsUseTheShotItemEvenAfterChangingHands() throws Exception {
        checkBowSnapshot(3, true);
    }

    @Test
    public void switchingToAnEnchantedBowAfterAnUnenchantedShotCannotFakeTheRequirement()
            throws Exception {
        checkBowSnapshot(0, false);
    }

    private void checkBowSnapshot(int shotLevel, boolean expected) throws Exception {
        Objective objective =
                EventSchema.objective(
                        StrictYaml.parse(
                                        "type: KILL_MOBS\n"
                                                + "amount: 1\n"
                                                + "target: ZOMBIE\n"
                                                + "item-condition:\n"
                                                + "  material: BOW\n"
                                                + "  enchantments:\n"
                                                + "    - id: minecraft:power\n"
                                                + "      level: 3\n")
                                .getValues(false));
        EventManager manager = manager();
        start(definition(objective));
        installActive(manager);
        when(plugin.getArenaManager().getArena("arena").isInside(any(Location.class)))
                .thenReturn(true);
        org.bukkit.inventory.PlayerInventory inventory =
                mock(org.bukkit.inventory.PlayerInventory.class);
        when(first.getInventory()).thenReturn(inventory);
        org.bukkit.enchantments.Enchantment power = mock(org.bukkit.enchantments.Enchantment.class);
        when(power.getKey()).thenReturn(new NamespacedKey("minecraft", "power"));
        org.bukkit.inventory.ItemStack bow = mock(org.bukkit.inventory.ItemStack.class);
        when(bow.getType()).thenReturn(Material.BOW);
        when(bow.getEnchantments())
                .thenReturn(
                        shotLevel > 0
                                ? Collections.singletonMap(power, shotLevel)
                                : Collections.emptyMap());
        org.bukkit.entity.Arrow arrow = mock(org.bukkit.entity.Arrow.class);
        org.bukkit.entity.LivingEntity mob = mock(org.bukkit.entity.LivingEntity.class);
        Map<String, org.bukkit.metadata.MetadataValue> arrowMetadata = entityMetadata(arrow),
                mobMetadata = entityMetadata(mob);
        when(arrow.getShooter()).thenReturn(first);
        when(mob.getKiller()).thenReturn(first);
        when(mob.getType()).thenReturn(org.bukkit.entity.EntityType.ZOMBIE);
        Location mobLocation = first.getLocation();
        when(mob.getLocation()).thenReturn(mobLocation);
        mobMetadata.put(
                "voidrift.event", new org.bukkit.metadata.FixedMetadataValue(plugin, "probe"));
        me.reil.voidrift.listener.EventListener listener =
                new me.reil.voidrift.listener.EventListener(plugin, manager);
        org.bukkit.event.entity.EntityShootBowEvent shot =
                mock(org.bukkit.event.entity.EntityShootBowEvent.class);
        when(shot.getEntity()).thenReturn(first);
        when(shot.getBow()).thenReturn(bow);
        when(shot.getProjectile()).thenReturn(arrow);
        listener.onBowShot(shot);
        org.bukkit.inventory.ItemStack afterShot = shotLevel > 0 ? null : enchantedBow(power);
        when(inventory.getItemInMainHand()).thenReturn(afterShot);
        org.bukkit.event.entity.ProjectileLaunchEvent launch =
                mock(org.bukkit.event.entity.ProjectileLaunchEvent.class);
        when(launch.getEntity()).thenReturn(arrow);
        listener.onProjectileLaunch(launch);
        org.bukkit.event.entity.EntityDamageByEntityEvent damage =
                mock(org.bukkit.event.entity.EntityDamageByEntityEvent.class);
        when(damage.getDamager()).thenReturn(arrow);
        when(damage.getEntity()).thenReturn(mob);
        when(damage.getFinalDamage()).thenReturn(5.0);
        listener.onDamage(damage);
        org.bukkit.event.entity.EntityDeathEvent death =
                mock(org.bukkit.event.entity.EntityDeathEvent.class);
        when(death.getEntity()).thenReturn(mob);
        when(death.getDrops()).thenReturn(new ArrayList<>());
        listener.onEntityDeath(death);
        assertEquals(expected, done(first));
    }

    private org.bukkit.inventory.ItemStack enchantedBow(
            org.bukkit.enchantments.Enchantment enchantment) {
        org.bukkit.inventory.ItemStack item = mock(org.bukkit.inventory.ItemStack.class);
        when(item.getType()).thenReturn(Material.BOW);
        when(item.getEnchantments()).thenReturn(Collections.singletonMap(enchantment, 3));
        return item;
    }

    private Map<String, org.bukkit.metadata.MetadataValue> entityMetadata(
            org.bukkit.entity.Entity entity) {
        Map<String, org.bukkit.metadata.MetadataValue> values = new HashMap<>();
        when(entity.hasMetadata(anyString()))
                .thenAnswer(call -> values.containsKey(call.getArgument(0)));
        when(entity.getMetadata(anyString()))
                .thenAnswer(
                        call ->
                                values.containsKey(call.getArgument(0))
                                        ? Collections.singletonList(values.get(call.getArgument(0)))
                                        : Collections.emptyList());
        doAnswer(
                        call -> {
                            values.put(call.getArgument(0), call.getArgument(1));
                            return null;
                        })
                .when(entity)
                .setMetadata(anyString(), any(org.bukkit.metadata.MetadataValue.class));
        return values;
    }

    @Test
    public void pvpStreakCountsPlayersAndResetsOnDeathWithoutCountingThemAsMobs() {
        EventDefinition def =
                definition(goal(ObjectiveType.KILL_STREAK, 2), goal(ObjectiveType.KILL_MOBS, 1));
        start(def);
        tracker.onPlayerKill("probe", first.getUniqueId());
        tracker.onPlayerDeath("probe", first.getUniqueId());
        tracker.onPlayerKill("probe", first.getUniqueId());
        assertEquals(1, tracker.getPlayerProgress("probe", first.getUniqueId()).getProgress(0));
        tracker.onPlayerKill("probe", first.getUniqueId());
        assertFalse(done(first));
        tracker.onMobKill("probe", first.getUniqueId(), "ZOMBIE", null, false);
        assertTrue(done(first));
    }

    @Test
    public void resourceScoringModuleWorksInACustomTemplate() {
        EventDefinition def = definition(goal(ObjectiveType.SCORE_POINTS, 1));
        def.setMechanics(
                EventMechanics.load(
                        StrictYaml.parse("m:\n  resources: true\n").getConfigurationSection("m")));
        start(def);
        when(plugin.getEventManager().getActiveEvents()).thenReturn(Collections.singleton(event));
        when(plugin.getArenaManager().getArena("arena").isInside(any(Location.class)))
                .thenReturn(true);
        org.bukkit.event.block.BlockBreakEvent block =
                mock(org.bukkit.event.block.BlockBreakEvent.class, RETURNS_DEEP_STUBS);
        when(block.getPlayer()).thenReturn(first);
        when(block.getBlock().getType()).thenReturn(Material.STONE);
        new me.reil.voidrift.listener.EventListener(plugin, plugin.getEventManager())
                .onBlockBreak(block);
        assertEquals(1, event.getScore(first.getUniqueId()));
        assertTrue(done(first));
    }

    @Test
    public void aCustomTemplateCountsConfirmedLootFromItsRegisteredChest() {
        start(definition(new Objective(ObjectiveType.COLLECT_FROM_CHEST, 3, "BREAD")));
        when(plugin.getEventManager().getActiveEvents()).thenReturn(Collections.singleton(event));
        when(plugin.getArenaManager().getArena("arena").isInside(any(Location.class)))
                .thenReturn(true);
        when(plugin.getLootChestManager().isActiveLootChest(eq("probe"), any())).thenReturn(true);
        org.bukkit.scheduler.BukkitScheduler scheduler =
                mock(org.bukkit.scheduler.BukkitScheduler.class);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        List<Runnable> nextTick = new ArrayList<>();
        when(scheduler.runTask(eq(plugin), any(Runnable.class)))
                .thenAnswer(
                        call -> {
                            nextTick.add(call.getArgument(1));
                            return null;
                        });
        org.bukkit.inventory.Inventory inventory = mock(org.bukkit.inventory.Inventory.class);
        when(inventory.getType()).thenReturn(org.bukkit.event.inventory.InventoryType.CHEST);
        org.bukkit.inventory.ItemStack item = mock(org.bukkit.inventory.ItemStack.class);
        when(item.clone()).thenReturn(item);
        when(item.getType()).thenReturn(Material.BREAD);
        when(item.getAmount()).thenReturn(3);
        when(inventory.getItem(0)).thenReturn(item, null);
        org.bukkit.event.inventory.InventoryClickEvent click =
                mock(org.bukkit.event.inventory.InventoryClickEvent.class, RETURNS_DEEP_STUBS);
        when(click.getWhoClicked()).thenReturn(first);
        when(click.getClickedInventory()).thenReturn(inventory);
        when(click.getView().getTopInventory()).thenReturn(inventory);
        when(click.getAction()).thenReturn(org.bukkit.event.inventory.InventoryAction.PICKUP_ALL);
        new me.reil.voidrift.listener.EventListener(plugin, plugin.getEventManager())
                .onInventoryClick(click);
        assertFalse(done(first));
        assertEquals(1, nextTick.size());
        nextTick.forEach(Runnable::run);
        assertTrue(done(first));
    }

    @Test
    public void globalProgressRequiresSurvivalAndAnAllowedWorld() {
        World world = mock(World.class);
        when(world.getName()).thenReturn("islands");
        when(first.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        EventDefinition def = definition(new Objective(ObjectiveType.MINE_BLOCK, 2, "STONE"));
        def.setGlobal(true);
        def.setWorlds(Collections.singletonList("islands"));
        start(def);
        when(first.getGameMode()).thenReturn(GameMode.CREATIVE);
        tracker.onBlockBreak("probe", first.getUniqueId(), "STONE");
        when(first.getGameMode()).thenReturn(GameMode.SURVIVAL);
        def.setWorlds(Collections.singletonList("other"));
        tracker.onBlockBreak("probe", first.getUniqueId(), "STONE");
        def.setWorlds(Collections.singletonList("islands"));
        tracker.onBlockBreak("probe", first.getUniqueId(), "STONE");
        assertFalse(done(first));
        tracker.onBlockBreak("probe", first.getUniqueId(), "STONE");
        assertTrue(done(first));
    }

    @Test
    public void globalSchemaRejectsSpatialGoalsAndMalformedWorldNames() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        EventSchema.validate(
                                StrictYaml.parse(
                                                "events:\n"
                                                        + "  probe:\n"
                                                        + "    scope: GLOBAL\n"
                                                        + "    type: CUSTOM\n"
                                                        + "    objectives:\n"
                                                        + "      - type: KILL_BOSS\n"
                                                        + "        amount: 1\n")
                                        .getConfigurationSection("events")));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        EventSchema.validate(
                                StrictYaml.parse(
                                                "events:\n"
                                                        + "  probe:\n"
                                                        + "    scope: GLOBAL\n"
                                                        + "    type: CUSTOM\n"
                                                        + "    worlds: [42]\n"
                                                        + "    objectives:\n"
                                                        + "      - type: MINE_BLOCK\n"
                                                        + "        amount: 1\n")
                                        .getConfigurationSection("events")));
    }

    @Test
    public void globalOptOutIsRememberedUntilExplicitRejoin() {
        ActiveEvent active = new ActiveEvent(definition(goal(ObjectiveType.MINE_BLOCK, 3)));
        active.addParticipant(first.getUniqueId());
        active.optOut(first.getUniqueId());
        active.removeParticipant(first.getUniqueId());
        assertTrue(active.hasOptedOut(first.getUniqueId()));
        active.optIn(first.getUniqueId());
        assertFalse(active.hasOptedOut(first.getUniqueId()));
    }

    @Test
    public void fractionalWalkingAccumulates() {
        start(definition(goal(ObjectiveType.TRAVEL_DISTANCE, 2)));
        for (int i = 0; i < 10; i++) tracker.onDistanceTraveled("probe", first.getUniqueId(), 0.25);
        assertTrue(done(first));
    }

    @Test
    public void outsidersAndFinishedSessionsCannotReceiveCustomProgress() {
        start(definition(new Objective(ObjectiveType.CUSTOM, 1, "switch")));
        UUID outsider = UUID.randomUUID();
        tracker.onCustom("probe", outsider, "switch");
        assertNull(tracker.getPlayerProgress("probe", outsider));
        event.finish();
        tracker.onCustom("probe", first.getUniqueId(), "switch");
        assertFalse(done(first));
    }

    @Test
    public void customTargetAndAmountAreRespectedAndRewardedOnce() {
        start(definition(new Objective(ObjectiveType.CUSTOM, 3, "switch")));
        tracker.onCustom("probe", first.getUniqueId(), "wrong", 20);
        assertFalse(done(first));
        tracker.onCustom("probe", first.getUniqueId(), "switch", 3);
        assertTrue(done(first));
        tracker.onCustom("probe", first.getUniqueId(), "switch", 3);
        verify(plugin.getRewardManager(), times(1)).giveRewards(first, event);
        assertThrows(
                IllegalArgumentException.class,
                () -> tracker.onCustom("probe", first.getUniqueId(), "switch", -1));
    }

    @Test
    public void anyModeDoesNotWinJustByBeingAlive() {
        EventDefinition def =
                definition(goal(ObjectiveType.KILL_MOBS, 3), goal(ObjectiveType.NO_DEATH, 1));
        def =
                new EventDefinition(
                        "probe",
                        "Probe",
                        "",
                        EventType.CUSTOM,
                        "arena",
                        300,
                        1800,
                        1,
                        10,
                        Collections.emptyList(),
                        0,
                        0,
                        def.getObjectives(),
                        false,
                        null);
        start(def);
        tracker.tick(event);
        assertFalse(done(first));
        tracker.onMobKill("probe", first.getUniqueId(), "ZOMBIE", null, false);
        tracker.onMobKill("probe", first.getUniqueId(), "ZOMBIE", null, false);
        tracker.onMobKill("probe", first.getUniqueId(), "ZOMBIE", null, false);
        assertTrue(done(first));
    }

    @Test
    public void lateJoinDoesNotInheritSessionSurvivalTime() {
        start(definition(goal(ObjectiveType.SURVIVE_TIME, 60)));
        tracker.tick(event);
        assertFalse(done(first));
        assertEquals(0, tracker.getPlayerProgress("probe", first.getUniqueId()).getProgress(0));
    }

    private EventDefinition chain(boolean shared) {
        EventDefinition def = definition();
        def.setQuestChain(
                Arrays.asList(
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.CUSTOM, 2, "switch")),
                                "one"),
                        new QuestStage(
                                Collections.singletonList(
                                        new Objective(ObjectiveType.CUSTOM, 1, "finish")),
                                "two")));
        def.setSharedQuest(shared);
        return def;
    }

    @Test
    public void sharedStagesCombineContributionsAndRewardTheTeam() {
        start(chain(true));
        tracker.onCustom("probe", first.getUniqueId(), "switch");
        assertEquals(0, event.getCurrentQuestStage());
        tracker.onCustom("probe", second.getUniqueId(), "switch");
        assertEquals(1, event.getCurrentQuestStage());
        tracker.onCustom("probe", first.getUniqueId(), "finish");
        assertTrue(done(first));
        assertTrue(done(second));
        verify(plugin.getRewardManager()).giveRewards(first, event);
        verify(plugin.getRewardManager()).giveRewards(second, event);
    }

    @Test
    public void personalStagesDoNotSkipAnotherPlayersStage() {
        start(chain(false));
        tracker.onCustom("probe", first.getUniqueId(), "switch", 2);
        assertEquals(
                "finish",
                tracker.getCurrentObjectives(event, first.getUniqueId()).get(0).getTarget());
        assertEquals(
                "switch",
                tracker.getCurrentObjectives(event, second.getUniqueId()).get(0).getTarget());
        tracker.onCustom("probe", first.getUniqueId(), "finish");
        assertTrue(done(first));
        assertFalse(done(second));
    }

    @Test
    public void portalAliasCountsOnlyOneUse() {
        start(definition(new Objective(ObjectiveType.USE_PORTAL, 2, "exit")));
        tracker.onPortalUse("probe", first.getUniqueId(), "actual_exit_id", "exit");
        assertEquals(1, tracker.getPlayerProgress("probe", first.getUniqueId()).getProgress(0));
        assertFalse(done(first));
    }

    @Test
    public void enchantAndPlayerCountObjectivesHaveReporters() {
        start(
                definition(
                        goal(ObjectiveType.ENCHANT_ITEM, 1),
                        goal(ObjectiveType.PLAYERS_IN_EVENT, 2)));
        tracker.onEnchant("probe", first.getUniqueId(), "IRON_SWORD");
        tracker.tick(event);
        assertTrue(done(first));
    }

    @Test
    public void topRankIsResolvedOnlyAtEventEnd() {
        EventDefinition def = definition(goal(ObjectiveType.SCORE_TOP, 1));
        def.setFinishMode("TIMER");
        start(def);
        event.addScore(first.getUniqueId(), 10);
        event.addScore(second.getUniqueId(), 5);
        tracker.tick(event);
        assertFalse(done(first));
        tracker.onEventEnding(event);
        assertTrue(done(first));
        assertFalse(done(second));
    }

    @Test
    public void fastBossKillChecksRealAge() {
        start(definition(goal(ObjectiveType.SPEED_KILL, 5)));
        tracker.onBossKilledWithin("probe", first.getUniqueId(), "boss", 6000);
        assertFalse(done(first));
        tracker.onBossKilledWithin("probe", first.getUniqueId(), "boss", 4000);
        assertTrue(done(first));
    }

    @Test
    public void countersSaturateInsteadOfOverflowing() {
        PlayerProgress p = new PlayerProgress(UUID.randomUUID());
        p.addProgress(0, Integer.MAX_VALUE);
        p.addProgress(0, 100);
        assertEquals(Integer.MAX_VALUE, p.getProgress(0));
        start(definition(goal(ObjectiveType.SCORE_POINTS, 100)));
        event.addScore(first.getUniqueId(), Integer.MAX_VALUE);
        event.addScore(first.getUniqueId(), 100);
        assertEquals(Integer.MAX_VALUE, event.getScore(first.getUniqueId()));
    }

    @Test
    public void malformedObjectivesNeverBecomeKillGoals() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("type", "MY_TYPO");
        assertThrows(IllegalArgumentException.class, () -> EventSchema.objective(raw));
        raw.put("type", "CUSTOM");
        raw.put("amount", -1);
        assertThrows(IllegalArgumentException.class, () -> EventSchema.objective(raw));
    }

    @Test
    public void duplicateKeysAndWrongYamlAreRejected() {
        assertThrows(
                IllegalArgumentException.class, () -> StrictYaml.parse("events: {}\nevents: {}\n"));
        assertThrows(IllegalArgumentException.class, () -> StrictYaml.parse("events: [\n"));
    }

    @Test
    public void locationTargetsValidateWorldAndRadius() {
        World w = mock(World.class);
        when(w.getName()).thenReturn("arena");
        LocationTarget target = LocationTarget.parse("arena,0,100,0,2");
        assertTrue(target.contains(new Location(w, 1, 100, 0)));
        assertFalse(target.contains(new Location(w, 3, 100, 0)));
        assertThrows(IllegalArgumentException.class, () -> LocationTarget.parse("arena,NaN,0,0,2"));
    }

    @Test
    public void reloadFailureRetainsWorkingDefinitions() throws Exception {
        Path file = temp.getRoot().toPath().resolve("events.yml");
        Files.write(
                file,
                ("events:\n"
                                + "  probe:\n"
                                + "    type: CUSTOM\n"
                                + "    objectives:\n"
                                + "      - type: CUSTOM\n"
                                + "        target: switch\n")
                        .getBytes(StandardCharsets.UTF_8));
        EventManager manager =
                new EventManager(
                        plugin,
                        mock(EventsConfig.class),
                        mock(ArenaManager.class),
                        mock(WaveSpawner.class),
                        mock(PortalManager.class),
                        mock(RewardManager.class));
        EventDefinition before = manager.getDefinition("probe");
        Files.write(file, "events: [\n".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, manager::reloadEvents);
        assertSame(before, manager.getDefinition("probe"));
    }

    @Test
    public void allFourteenTypesHaveValidatedExamples() throws Exception {
        String text;
        try (InputStream in =
                getClass().getClassLoader().getResourceAsStream("examples/scenarios.yml")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) bytes.write(buffer, 0, n);
            text = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
        org.bukkit.configuration.ConfigurationSection examples =
                StrictYaml.parse(text).getConfigurationSection("events");
        EventSchema.validate(examples);
        Set<EventType> types = EnumSet.noneOf(EventType.class);
        for (String id : examples.getKeys(false))
            types.add(EventType.valueOf(examples.getString(id + ".type")));
        assertEquals(EnumSet.allOf(EventType.class), types);
    }

    @Test
    public void sharedWavesAreNotMultipliedByTheNumberOfPlayers() {
        EventDefinition def = definition();
        def.setQuestChain(
                Collections.singletonList(
                        new QuestStage(
                                Collections.singletonList(goal(ObjectiveType.CLEAR_WAVES, 2)),
                                "waves")));
        start(def);
        tracker.onWaveReached("probe", 1);
        assertFalse(done(first));
        assertEquals(1, tracker.getObjectiveProgress(event, first.getUniqueId(), 0));
        tracker.onWaveReached("probe", 2);
        assertTrue(done(first));
        assertTrue(done(second));
    }

    @Test
    public void stageAnyAcceptsEitherAction() {
        EventDefinition def = definition();
        def.setQuestChain(
                Collections.singletonList(
                        new QuestStage(
                                Arrays.asList(
                                        new Objective(ObjectiveType.CUSTOM, 1, "left"),
                                        new Objective(ObjectiveType.CUSTOM, 1, "right")),
                                "choose",
                                false)));
        start(def);
        tracker.onCustom("probe", first.getUniqueId(), "right");
        assertTrue(done(first));
    }

    @Test
    public void startingWaveDoesNotCountAsClearingIt() {
        start(definition(goal(ObjectiveType.REACH_WAVE, 2), goal(ObjectiveType.CLEAR_WAVES, 2)));
        tracker.onWaveStarted("probe", 2);
        PlayerProgress p = tracker.getPlayerProgress("probe", first.getUniqueId());
        assertEquals(2, p.getProgress(0));
        assertEquals(0, p.getProgress(1));
        assertFalse(done(first));
    }

    @Test
    public void pickedUpStackCountsItemsRatherThanOneEntity() {
        start(definition(new Objective(ObjectiveType.COLLECT_ITEM, 16, "DIAMOND")));
        tracker.onItemCollect("probe", first.getUniqueId(), "DIAMOND", 16);
        assertTrue(done(first));
    }

    private EventManager manager() throws Exception {
        Files.write(
                temp.getRoot().toPath().resolve("events.yml"),
                "events:\n  probe:\n    type: CUSTOM\n    objectives:\n      - type: CUSTOM\n        target: switch\n"
                        .getBytes(StandardCharsets.UTF_8));
        return new EventManager(
                plugin,
                mock(EventsConfig.class),
                mock(ArenaManager.class),
                mock(WaveSpawner.class),
                mock(PortalManager.class),
                plugin.getRewardManager());
    }

    @Test
    public void personalGlobalCompletionDoesNotCloseTheEventForOtherPlayers() throws Exception {
        EventManager manager = manager();
        EventDefinition def = definition(goal(ObjectiveType.MINE_BLOCK, 1));
        def.setGlobal(true);
        def.setSharedQuest(false);
        start(def);
        installActive(manager);
        manager.scheduleCompletionStop(event);
        assertFalse(event.isFinished());
        assertSame(event, manager.getActiveEvent("probe"));
    }

    @Test
    public void globalKillsInCreativeCannotEarnScoreOrKillStats() throws Exception {
        EventManager manager = manager();
        EventDefinition def = definition(goal(ObjectiveType.KILL_MOBS, 2));
        def.setGlobal(true);
        start(def);
        installActive(manager);
        when(first.getGameMode()).thenReturn(GameMode.CREATIVE);
        manager.onMobKillDetailed(first.getUniqueId(), "probe", "ZOMBIE", null, false);
        assertEquals(0, event.getScore(first.getUniqueId()));
        when(first.getGameMode()).thenReturn(GameMode.SURVIVAL);
        manager.onMobKillDetailed(first.getUniqueId(), "probe", "ZOMBIE", null, false);
        assertEquals(1, event.getScore(first.getUniqueId()));
        verify(plugin.getStatsManager(), times(1)).addKill(first.getUniqueId(), "probe");
    }

    @SuppressWarnings("unchecked")
    private void installActive(EventManager manager) throws Exception {
        java.lang.reflect.Field field = EventManager.class.getDeclaredField("activeEvents");
        field.setAccessible(true);
        ((Map<String, ActiveEvent>) field.get(manager)).put("probe", event);
    }

    @Test
    public void expiryStillEndsTheEventAfterALagSpike() throws Exception {
        EventManager manager = manager();
        start(definition(new Objective(ObjectiveType.CUSTOM, 1, "switch")));
        installActive(manager);
        java.lang.reflect.Field endsAt = ActiveEvent.class.getDeclaredField("endsAt");
        endsAt.setAccessible(true);
        endsAt.set(event, System.currentTimeMillis() - 5000);
        org.bukkit.scheduler.BukkitScheduler scheduler =
                mock(org.bukkit.scheduler.BukkitScheduler.class);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.emptyList());
        manager.tick();
        assertTrue(event.isFinished());
        manager.tick();
        verify(scheduler, times(1)).runTaskLater(eq(plugin), any(Runnable.class), eq(200L));
    }

    @Test
    public void manualStopIsQueuedOnceAndNeverStopsAReplacementEvent() throws Exception {
        EventManager manager = manager();
        start(definition(new Objective(ObjectiveType.CUSTOM, 1, "switch")));
        installActive(manager);
        org.bukkit.scheduler.BukkitScheduler scheduler =
                mock(org.bukkit.scheduler.BukkitScheduler.class);
        List<Runnable> tasks = new ArrayList<>();
        doAnswer(
                        call -> {
                            tasks.add(call.getArgument(1));
                            return null;
                        })
                .when(scheduler)
                .runTaskLater(eq(plugin), any(Runnable.class), eq(200L));
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.emptyList());
        assertTrue(manager.requestStop("probe"));
        assertFalse(manager.requestStop("probe"));
        assertFalse(manager.requestStop("missing"));
        assertEquals(1, tasks.size());
        start(definition(new Objective(ObjectiveType.CUSTOM, 1, "replacement")));
        installActive(manager);
        tasks.get(0).run();
        assertSame(event, manager.getActiveEvent("probe"));
        assertFalse(event.isFinished());
    }

    @Test
    public void previewCannotBeQueuedTwiceAndCanBeCancelled() throws Exception {
        EventManager manager = manager();
        org.bukkit.scheduler.BukkitScheduler scheduler =
                mock(org.bukkit.scheduler.BukkitScheduler.class);
        List<Runnable> tasks = new ArrayList<>();
        doAnswer(
                        call -> {
                            tasks.add(call.getArgument(1));
                            return null;
                        })
                .when(scheduler)
                .runTaskLater(eq(plugin), any(Runnable.class), anyLong());
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        assertTrue(manager.previewAndStart("probe"));
        assertTrue(manager.isStartPending("probe"));
        int count = tasks.size();
        assertTrue(count > 0);
        assertFalse(manager.previewAndStart("probe"));
        assertEquals(count, tasks.size());
        assertTrue(manager.stopEvent("probe"));
        assertFalse(manager.isStartPending("probe"));
        for (Runnable task : tasks) task.run();
        assertNull(manager.getActiveEvent("probe"));
    }

    @Test
    public void timerCompletersReceiveTheirRewardOnlyOnce() throws Exception {
        EventManager manager = manager();
        EventDefinition def = definition(new Objective(ObjectiveType.CUSTOM, 1, "switch"));
        def.setFinishMode("TIMER");
        start(def);
        tracker.onCustom("probe", first.getUniqueId(), "switch");
        verify(plugin.getRewardManager(), never()).giveRewards(any(), any());
        installActive(manager);
        when(plugin.getEventManager()).thenReturn(manager);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.emptyList());
        assertTrue(manager.stopEvent("probe"));
        assertFalse(manager.stopEvent("probe"));
        verify(plugin.getRewardManager(), times(1)).giveRewards(first, event);
    }

    @Test
    public void aNewStageDoesNotInheritThePreviousStagesTime() throws Exception {
        for (boolean shared : new boolean[] {true, false}) {
            EventDefinition def = definition();
            def.setSharedQuest(shared);
            def.setQuestChain(
                    Arrays.asList(
                            new QuestStage(
                                    Collections.singletonList(
                                            new Objective(ObjectiveType.CUSTOM, 1, "go")),
                                    "go"),
                            new QuestStage(
                                    Collections.singletonList(goal(ObjectiveType.SURVIVE_TIME, 60)),
                                    "wait")));
            start(def);
            PlayerProgress progress = tracker.getPlayerProgress("probe", first.getUniqueId());
            java.lang.reflect.Field joined = PlayerProgress.class.getDeclaredField("joinedAt");
            joined.setAccessible(true);
            joined.set(progress, System.currentTimeMillis() - 120000);
            tracker.onCustom("probe", first.getUniqueId(), "go");
            tracker.tick(event);
            assertFalse(done(first));
            assertEquals(0, progress.getProgress(1));
        }
    }

    @Test
    public void invalidEditorSavePreservesTheExistingFile() throws Exception {
        Path file = temp.getRoot().toPath().resolve("events.yml");
        String old = "events: {}\n";
        Files.write(file, old.getBytes(StandardCharsets.UTF_8));
        org.bukkit.configuration.file.YamlConfiguration invalid =
                StrictYaml.parse("events:\n  bad:\n    type: CUSTOM\n");
        assertThrows(IllegalArgumentException.class, () -> YamlFiles.save(file.toFile(), invalid));
        assertEquals(old, new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    }

    @Test
    public void successfulCompletionIsRecordedOnlyOnce() throws Exception {
        EventManager manager = manager();
        start(definition(goal(ObjectiveType.KILL_MOBS, 1)));
        manager.recordCompletion(event, first.getUniqueId());
        manager.recordCompletion(event, first.getUniqueId());
        verify(plugin.getStatsManager(), times(1))
                .addCompletion(eq(first.getUniqueId()), eq("probe"), eq(0), anyInt());
        assertTrue(event.isCompletionRecorded(first.getUniqueId()));
    }

    @Test
    public void requiredMiningIsAllowedOnlyInsideTheParticipantsArena() {
        start(definition(new Objective(ObjectiveType.MINE_BLOCK, 64, "STONE")));
        when(plugin.getEventManager().getActiveEvents())
                .thenReturn(Collections.singletonList(event));
        when(plugin.getConfig().getBoolean(anyString(), anyBoolean()))
                .thenAnswer(call -> call.getArgument(1));
        ArenaDefinition arena = mock(ArenaDefinition.class);
        when(plugin.getArenaManager().getArena("arena")).thenReturn(arena);
        when(arena.isInside(any(Location.class))).thenReturn(true);
        org.bukkit.event.block.BlockBreakEvent click =
                mock(org.bukkit.event.block.BlockBreakEvent.class, RETURNS_DEEP_STUBS);
        when(click.getPlayer()).thenReturn(first);
        Location blockLocation = first.getLocation();
        when(click.getBlock().getLocation()).thenReturn(blockLocation);
        when(click.getBlock().getType()).thenReturn(Material.STONE);
        me.reil.voidrift.listener.EventListener listener =
                new me.reil.voidrift.listener.EventListener(plugin, plugin.getEventManager());
        listener.onArenaBlockBreak(click);
        verify(click, never()).setCancelled(true);
        when(arena.isInside(any(Location.class))).thenReturn(false);
        listener.onArenaBlockBreak(click);
        verify(click).setCancelled(true);
    }

    @Test
    public void oldZoneEventsGetExplicitSafeRulesInMemory() {
        org.bukkit.configuration.file.YamlConfiguration old =
                StrictYaml.parse(
                        "events:\n"
                                + "  waves:\n"
                                + "    type: WAVE_SURVIVAL\n"
                                + "    zone: legacy\n"
                                + "  race:\n"
                                + "    type: RESOURCE_RACE\n"
                                + "    zone: mining\n");
        EventSchema.validate(old.getConfigurationSection("events"));
        assertEquals("legacy", old.getString("events.waves.arena"));
        assertEquals("CLEAR_WAVES", old.getMapList("events.waves.objectives").get(0).get("type"));
        assertEquals("TOP_SCORE", old.getString("events.race.winner-mode"));
        assertEquals("TIMER", old.getString("events.race.finish-mode"));
    }

    @Test
    public void legacyArenaBoundsSpawnsAndBossAreReadWithoutChangingFiles() throws Exception {
        Path dir = temp.getRoot().toPath();
        String old =
                "zones:\n"
                        + "  legacy:\n"
                        + "    world: world\n"
                        + "    pos1: {x: 0, y: 60, z: 0}\n"
                        + "    pos2: {x: 10, y: 80, z: 10}\n"
                        + "    max-mobs: 1\n"
                        + "    spawn-points:\n"
                        + "      center: {x: 5, y: 64, z: 5}\n"
                        + "    mob-pools:\n"
                        + "      - mob-id: ZOMBIE\n"
                        + "        mob-type: VANILLA\n";
        Files.write(dir.resolve("arenas.yml"), "arenas: {}\n".getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve("zones.yml"), old.getBytes(StandardCharsets.UTF_8));
        Files.write(
                dir.resolve("events.yml"),
                "events:\n  boss:\n    type: BOSS_FIGHT\n    zone: legacy\n"
                        .getBytes(StandardCharsets.UTF_8));
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
        ArenaManager manager = new ArenaManager(plugin, mock(EventsConfig.class));
        ArenaDefinition arena = manager.getArena("legacy");
        assertNotNull(arena);
        assertNotNull(arena.getPos1());
        assertEquals(1, arena.getSpawnPoints().size());
        assertTrue(arena.getMobPools().get(0).isBoss());
        assertEquals(
                old,
                new String(Files.readAllBytes(dir.resolve("zones.yml")), StandardCharsets.UTF_8));
        assertEquals(
                "arenas: {}\n",
                new String(Files.readAllBytes(dir.resolve("arenas.yml")), StandardCharsets.UTF_8));
    }
}
