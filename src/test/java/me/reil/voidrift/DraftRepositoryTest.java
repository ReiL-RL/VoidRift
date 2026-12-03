package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.config.*;
import me.reil.voidrift.draft.*;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Logger;

public class DraftRepositoryTest {
    @Test
    public void groupIdsCannotAliasAnotherGroupsExtraPoint() {
        Map<String, Object> spec = DraftSpec.map(bundle("ARENA").getMapList("drafts").get(0));
        spec.put(
                "mobs",
                Arrays.asList(
                        ScenarioGraphTest.map(
                                "id", "ZOMBIE", "group-id", "gate", "extra-spawns", 1),
                        ScenarioGraphTest.map("id", "ZOMBIE", "group-id", "gate_extra_1")));
        assertThrows(IllegalArgumentException.class, () -> new DraftSpec(spec));
    }

    @Test
    public void sameSpeciesGroupsPublishSeparatePositionsAndResumeOnlyMissingOnes()
            throws Exception {
        YamlConfiguration data = bundle("ARENA");
        data.set("version", 3);
        Map<String, Object> spec = DraftSpec.map(data.getMapList("drafts").get(0));
        Map<String, Object>
                gate =
                        ScenarioGraphTest.map(
                                "id",
                                "ZOMBIE",
                                "group-id",
                                "gate",
                                "group-name",
                                "Стража ворот",
                                "spawn-mode",
                                "ROUND_ROBIN",
                                "extra-spawns",
                                2,
                                "weight",
                                1),
                hall =
                        ScenarioGraphTest.map(
                                "id",
                                "ZOMBIE",
                                "group-id",
                                "hall",
                                "group-name",
                                "Страж зала",
                                "spawn-mode",
                                "ALL",
                                "extra-spawns",
                                1,
                                "boss",
                                true);
        spec.put("mobs", Arrays.asList(gate, hall));
        data.set("drafts", Collections.singletonList(spec));
        repo.importBundle(data, false);
        bindArena();
        for (String key : new ArrayList<>(repo.pending("demo")))
            repo.bindNext("demo", key, at(key.contains("hall") ? 7 : 4, 64, 5));
        assertTrue(repo.get("demo").points.get("mob_gate_extra_1").contains("точка 2 из 3"));
        repo.publish("demo", false);
        YamlConfiguration arenas = StrictYaml.load(new File(temp.getRoot(), "arenas.yml"));
        assertEquals(4, arenas.getInt("arenas.vr_demo.spawns.by-mob.gate.extra_1.x"));
        assertEquals(7, arenas.getInt("arenas.vr_demo.spawns.by-mob.hall.main.x"));
        assertEquals(
                "ROUND_ROBIN",
                arenas.getMapList("arenas.vr_demo.mobs.list").get(0).get("spawn-mode"));
        gate.put("extra-spawns", 3);
        data.set("drafts", Collections.singletonList(spec));
        repo.importBundle(data, true);
        assertEquals(Collections.singletonList("mob_gate_extra_3"), repo.pending("demo"));
        assertTrue(repo.position("demo", "mob_hall").contains("7"));
    }

    @Test
    public void filePickerPreviewsWithoutImportingAndIgnoresUnrelatedEntries() throws Exception {
        Path imports = temp.getRoot().toPath().resolve("imports");
        Files.createDirectories(imports);
        Files.copy(
                Paths.get("src/main/resources/examples/abyss_awakening.json"),
                imports.resolve("event.json"));
        Files.write(imports.resolve("notes.txt"), new byte[0]);
        Files.createDirectory(imports.resolve("folder.json"));
        assertEquals(Collections.singletonList("event.json"), repo.importFiles());
        assertEquals(
                Collections.singletonList("abyss_awakening"), repo.inspectImportFile("event.json"));
        assertTrue(repo.ids().isEmpty());
        assertFalse(Files.exists(temp.getRoot().toPath().resolve("events.yml")));
    }

    @Test
    public void filePickerRejectsOversizeAndInvalidFilesBeforeChangingDrafts() throws Exception {
        Path imports = temp.getRoot().toPath().resolve("imports");
        Files.createDirectories(imports);
        Files.write(imports.resolve("huge.json"), new byte[2 * 1024 * 1024 + 1]);
        assertThrows(IllegalArgumentException.class, () -> repo.inspectImportFile("huge.json"));
        Files.write(
                imports.resolve("bad.json"),
                "{\"format\":\"unknown\"}".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> repo.inspectImportFile("bad.json"));
        assertTrue(repo.ids().isEmpty());
    }

    @Test
    public void typedMarkedChestsAndGraphSurvivePortablePublication() throws Exception {
        Map<String, Object> draft = DraftSpec.map(bundle("ARENA").getMapList("drafts").get(0));
        draft.put(
                "chest-types",
                ScenarioGraphTest.map(
                        "rare",
                        ScenarioGraphTest.map(
                                "name",
                                "Rare",
                                "visual",
                                "SOP_CUSTOM_BLOCKS",
                                "model",
                                "fantasy_chest",
                                "roll-mode",
                                "CHANCE",
                                "table",
                                Collections.singletonList(
                                        ScenarioGraphTest.map(
                                                "material",
                                                "DIAMOND",
                                                "amount",
                                                2,
                                                "chance",
                                                25)))));
        draft.put(
                "chests",
                ScenarioGraphTest.map(
                        "enabled",
                        true,
                        "mode",
                        "POINTS",
                        "placements",
                        Collections.singletonList(
                                ScenarioGraphTest.map("id", "tower", "type", "rare"))));
        Map<String, Object> e = me.reil.voidrift.wizard.NativePlan.map(draft, "event");
        e.remove("objectives");
        e.put("quest-chain", ScenarioGraphTest.chain());
        e.put(
                "graph",
                ScenarioGraphTest.map(
                        "enabled",
                        true,
                        "nodes",
                        Arrays.asList(
                                ScenarioGraphTest.node("start", "START"),
                                ScenarioGraphTest.map(
                                        "id", "goal", "type", "GOAL", "stage", "stage_a"),
                                ScenarioGraphTest.node("win", "SUCCESS")),
                        "edges",
                        Arrays.asList(
                                ScenarioGraphTest.link("start", "goal"),
                                ScenarioGraphTest.link("goal", "win"))));
        YamlConfiguration data = bundle("ARENA");
        data.set("drafts", Collections.singletonList(draft));
        repo.importBundle(data, false);
        bindArena();
        assertEquals(Collections.singletonList("loot_tower"), repo.pending("demo"));
        repo.bindNext("demo", "loot_tower", at(7, 64, 7));
        repo.publish("demo", false);
        YamlConfiguration arena = StrictYaml.load(new File(temp.getRoot(), "arenas.yml"));
        assertEquals("rare", arena.getString("arenas.vr_demo.loot.random.point-types.tower"));
        assertEquals(7, arena.getInt("arenas.vr_demo.loot.random.static-points.tower.x"));
        assertEquals(
                25,
                ((Map<?, ?>) arena.getMapList("arenas.vr_demo.loot.types.rare.table").get(0))
                        .get("chance"));
        YamlConfiguration events = StrictYaml.load(new File(temp.getRoot(), "events.yml"));
        EventSchema.validate(events.getConfigurationSection("events"));
        assertEquals("stage_a", events.getMapList("events.demo.graph.nodes").get(1).get("stage"));
        assertFalse(events.getBoolean("events.demo.enabled", true));
    }

    @Test
    public void nativeSpawnSettingsAndFmmModelSurvivePublicationAndArenaLoad() throws Exception {
        YamlConfiguration catalog =
                StrictYaml.load(new File("src/main/resources/wizard/catalog.json"));
        Map<?, ?> source = null;
        for (Map<?, ?> row : catalog.getMapList("templates"))
            if ("waves".equals(((Map<?, ?>) row.get("draft")).get("id")))
                source = (Map<?, ?>) row.get("draft");
        me.reil.voidrift.wizard.NativePlan plan = new me.reil.voidrift.wizard.NativePlan(source);
        plan.data.put("id", "demo");
        Map<String, Object> settings =
                me.reil.voidrift.wizard.NativePlan.map(plan.data, "arena-settings");
        settings.put("max-mobs", 42);
        settings.put("interval", 7);
        me.reil.voidrift.wizard.NativePlan.list(plan.data, "mobs")
                .get(0)
                .put("model-id", "void_zombie");
        YamlConfiguration data = bundle("ARENA");
        data.set("drafts", Collections.singletonList(plan.portable()));
        repo.importBundle(data, false);
        bindArena();
        repo.bindNext("demo", null, at(5, 64, 5));
        repo.publish("demo", false);
        YamlConfiguration arenas = StrictYaml.load(new File(temp.getRoot(), "arenas.yml"));
        assertEquals(42, arenas.getInt("arenas.vr_demo.settings.max-mobs"));
        assertEquals(7, arenas.getInt("arenas.vr_demo.settings.spawning.interval-seconds"));
        try (org.mockito.MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
            me.reil.voidrift.arena.ArenaManager manager =
                    new me.reil.voidrift.arena.ArenaManager(plugin, plugin.getEventsConfig());
            assertEquals(
                    "void_zombie", manager.getArena("vr_demo").getMobPools().get(0).getModelId());
        }
    }

    @Test
    public void regularEliteMobsKeepSpeciesLevelAndIndependentRole() throws Exception {
        Map<String, Object> draft = DraftSpec.map(bundle("ARENA").getMapList("drafts").get(0));
        Map<String, Object> mob = new LinkedHashMap<>();
        mob.put("id", "ZOMBIE");
        mob.put("provider", "ELITEMOBS");
        mob.put("elite-level", 25);
        mob.put("boss", false);
        draft.put("mobs", Collections.singletonList(mob));
        YamlConfiguration data = bundle("ARENA");
        data.set("drafts", Collections.singletonList(draft));
        repo.importBundle(data, false);
        bindArena();
        repo.bindNext("demo", null, at(5, 64, 5));
        repo.publish("demo", false);
        Map<?, ?> pool =
                StrictYaml.load(new File(temp.getRoot(), "arenas.yml"))
                        .getMapList("arenas.vr_demo.mobs.list")
                        .get(0);
        assertEquals(25, pool.get("elite-level"));
        assertEquals("ZOMBIE", pool.get("mob-id"));
        assertEquals(false, pool.get("boss"));
        mob.put("elite-level", 0);
        assertThrows(IllegalArgumentException.class, () -> new DraftSpec(draft));
        mob.put("elite-level", 25);
        mob.put("id", "guard.yml");
        assertThrows(IllegalArgumentException.class, () -> new DraftSpec(draft));
    }

    @Test
    public void islandWarsPublishDisabledWithoutCreatingArenaOrPortals() throws Exception {
        YamlConfiguration data =
                StrictYaml.parse(
                        "format: voidrift-drafts\n"
                                + "version: 1\n"
                                + "drafts:\n"
                                + "  - id: war\n"
                                + "    event:\n"
                                + "      type: ISLAND_WAR\n"
                                + "      scope: ARENA\n"
                                + "      exit-required: false\n"
                                + "      quest-chain: []\n"
                                + "    mobs: []\n"
                                + "    loot: []\n");
        repo.importBundle(data, false);
        assertTrue(repo.pending("war").isEmpty());
        repo.publish("war", false);
        assertFalse(new File(temp.getRoot(), "arenas.yml").exists());
        assertFalse(new File(temp.getRoot(), "portals.yml").exists());
        YamlConfiguration cfg = StrictYaml.load(new File(temp.getRoot(), "events.yml"));
        assertFalse(cfg.getBoolean("events.war.enabled", true));
        assertFalse(cfg.contains("events.war.arena"));
    }

    @Test
    public void customBossProviderModelAndRewardSettingsSurvivePublication() throws Exception {
        YamlConfiguration data = bundle("ARENA");
        Map<String, Object> draft = DraftSpec.map(data.getMapList("drafts").get(0));
        Map<String, Object> mob = new LinkedHashMap<>();
        mob.put("id", "void_guard.yml");
        mob.put("provider", "ELITEMOBS");
        mob.put("boss", true);
        draft.put("mobs", Collections.singletonList(mob));
        Map<String, Object> boss = new LinkedHashMap<>();
        boss.put("enabled", true);
        boss.put("mode", "CHEST");
        boss.put("access", "PERSONAL");
        boss.put("recipients", "TOP_DAMAGE");
        boss.put("top-count", 2);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("material", "IRON_INGOT");
        item.put("amount", 2);
        item.put("weight", 1);
        boss.put("table", Collections.singletonList(item));
        draft.put("boss", boss);
        data.set("drafts", Collections.singletonList(draft));
        repo.importBundle(data, false);
        bindArena();
        repo.bindNext("demo", null, at(5, 64, 5));
        repo.publish("demo", false);
        YamlConfiguration arena = StrictYaml.load(new File(temp.getRoot(), "arenas.yml"));
        assertEquals(
                "ELITEMOBS", arena.getMapList("arenas.vr_demo.mobs.list").get(0).get("mob-type"));
        assertTrue(arena.contains("arenas.vr_demo.spawns.by-mob.void_guard_yml.main"));
        assertEquals("PERSONAL", arena.getString("arenas.vr_demo.loot.boss.access"));
        assertEquals("TOP_DAMAGE", arena.getString("arenas.vr_demo.loot.boss.recipients"));
        assertEquals(2, arena.getInt("arenas.vr_demo.loot.boss.top-count"));
    }

    @Test
    public void invalidCustomProviderAndImpossibleBossLootAreRejectedBeforeImport() {
        Map<String, Object> draft = DraftSpec.map(bundle("ARENA").getMapList("drafts").get(0));
        Map<String, Object> mob = new LinkedHashMap<>();
        mob.put("id", "boss.yml");
        mob.put("provider", "TYPO");
        draft.put("mobs", Collections.singletonList(mob));
        assertThrows(IllegalArgumentException.class, () -> new DraftSpec(draft));
        mob.put("provider", "ELITEMOBS");
        mob.put("model-id", "duplicate_model");
        assertThrows(IllegalArgumentException.class, () -> new DraftSpec(draft));
        mob.remove("model-id");
        mob.put("boss", true);
        Map<String, Object> boss = new LinkedHashMap<>();
        boss.put("enabled", true);
        boss.put("mode", "DROP");
        boss.put("recipients", "KILLER");
        draft.put("boss", boss);
        assertThrows(IllegalArgumentException.class, () -> new DraftSpec(draft));
    }

    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private VoidRiftPlugin plugin;
    private DraftRepository repo;
    private World world;

    @Before
    public void setup() {
        plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("draft-test"));
        when(plugin.getEventManager().getActiveEvents()).thenReturn(Collections.emptyList());
        repo = new DraftRepository(plugin);
        world = mock(World.class);
        when(world.getName()).thenReturn("world");
    }

    private YamlConfiguration bundle(String scope) {
        return StrictYaml.parse(
                "format: voidrift-drafts\n"
                        + "version: 1\n"
                        + "drafts:\n"
                        + "  - id: demo\n"
                        + "    event:\n"
                        + "      type: CUSTOM\n"
                        + "      scope: "
                        + scope
                        + "\n"
                        + "      objectives:\n"
                        + "        - type: CUSTOM\n"
                        + "          target: lever\n"
                        + "          amount: 1\n"
                        + "    mobs: []\n"
                        + "    loot: []\n");
    }

    private Location at(double x, double y, double z) {
        return new Location(world, x, y, z);
    }

    private void bindArena() throws Exception {
        repo.bindNext("demo", null, at(0, 60, 0));
        repo.bindNext("demo", null, at(10, 80, 10));
        repo.bindNext("demo", null, at(20, 64, 20));
        repo.bindNext("demo", null, at(5, 64, 5));
        repo.bindNext("demo", null, at(6, 64, 6));
    }

    @Test
    public void allSpatialVariantsPublishWithModifiersAndBoundLocations() throws Exception {
        YamlConfiguration bundle = bundle("ARENA");
        Map<String, Object> spec = DraftSpec.map(bundle.getMapList("drafts").get(0));
        spec.put(
                "mobs",
                Collections.singletonList(
                        ScenarioGraphTest.map(
                                "id",
                                "ZOMBIE",
                                "provider",
                                "VANILLA",
                                "extra-spawns",
                                2,
                                "name",
                                "Guard")));
        spec.put(
                "arena-options",
                ScenarioGraphTest.map(
                        "modifiers",
                        ScenarioGraphTest.map(
                                "mode", "FIXED", "fixed", Arrays.asList("darkness", "extra-mobs")),
                        "loot-cleanup-delay-seconds",
                        42,
                        "entry-portal",
                        ScenarioGraphTest.map("trigger-radius", 2.5),
                        "control-points",
                        Collections.singletonList(
                                ScenarioGraphTest.map("id", "tower", "radius", 6)),
                        "portals",
                        Arrays.asList(
                                ScenarioGraphTest.map(
                                        "id",
                                        "sky",
                                        "type",
                                        "DYNAMIC",
                                        "positions",
                                        2,
                                        "destination",
                                        "ARRIVAL"),
                                ScenarioGraphTest.map(
                                        "id",
                                        "tunnel",
                                        "type",
                                        "INTERMEDIATE",
                                        "destination",
                                        "POINT"))));
        bundle.set("drafts", Collections.singletonList(spec));
        repo.importBundle(bundle, false);
        bindArena();
        for (String key : new ArrayList<>(repo.pending("demo")))
            repo.bindNext("demo", key, key.startsWith("entry_") ? at(20, 64, 20) : at(5, 64, 5));
        repo.publish("demo", false);
        YamlConfiguration arenas = StrictYaml.load(new File(temp.getRoot(), "arenas.yml")),
                portals = StrictYaml.load(new File(temp.getRoot(), "portals.yml"));
        assertEquals("FIXED", arenas.getString("arenas.vr_demo.modifiers.mode"));
        assertEquals(42, arenas.getInt("arenas.vr_demo.loot.cleanup-delay-seconds"));
        assertEquals(
                3,
                arenas.getConfigurationSection("arenas.vr_demo.spawns.by-mob.ZOMBIE")
                        .getKeys(false)
                        .size());
        assertEquals("Guard", arenas.getMapList("arenas.vr_demo.mobs.list").get(0).get("name"));
        assertEquals(6, arenas.getInt("arenas.vr_demo.control.points.tower.radius"));
        assertEquals(2, portals.getMapList("portals.demo.custom_sky.dynamic-locations").size());
        assertEquals("INTERMEDIATE", portals.getString("portals.demo.custom_tunnel.type"));
        assertEquals(2.5, portals.getDouble("portals.demo.entry.trigger-radius"), 0);
    }

    @Test
    public void importsOnlyDraftsWithoutChangingOrEnablingRuntimeEvents() throws Exception {
        Path events = temp.getRoot().toPath().resolve("events.yml");
        String original = "events: {}\n";
        Files.write(events, original.getBytes(StandardCharsets.UTF_8));
        repo.importBundle(bundle("ARENA"), false);
        assertEquals(5, repo.pending("demo").size());
        assertEquals(original, new String(Files.readAllBytes(events), StandardCharsets.UTF_8));
        verify(plugin.getEventManager(), never()).reloadEvents();
    }

    @Test
    public void setupResumesAfterReopeningRepository() throws Exception {
        repo.importBundle(bundle("ARENA"), false);
        repo.bindNext("demo", null, at(0, 60, 0));
        repo = new DraftRepository(plugin);
        assertEquals("arena_max", repo.pending("demo").get(0));
        bindNextRemaining();
        assertTrue(repo.pending("demo").isEmpty());
    }

    private void bindNextRemaining() throws Exception {
        repo.bindNext("demo", null, at(10, 80, 10));
        repo.bindNext("demo", null, at(20, 64, 20));
        repo.bindNext("demo", null, at(5, 64, 5));
        repo.bindNext("demo", null, at(6, 64, 6));
    }

    @Test
    public void refusesOutOfBoundsPointsWithoutCommittingThem() throws Exception {
        repo.importBundle(bundle("ARENA"), false);
        repo.bindNext("demo", null, at(0, 60, 0));
        repo.bindNext("demo", null, at(10, 80, 10));
        byte[] before = Files.readAllBytes(temp.getRoot().toPath().resolve("drafts.yml"));
        assertThrows(
                IllegalArgumentException.class,
                () -> repo.bindNext("demo", "arrival", at(50, 65, 50)));
        assertArrayEquals(
                before, Files.readAllBytes(temp.getRoot().toPath().resolve("drafts.yml")));
    }

    @Test
    public void replacingRulesPreservesCompatibleBindings() throws Exception {
        repo.importBundle(bundle("ARENA"), false);
        bindArena();
        String old = repo.revision("demo");
        YamlConfiguration next = bundle("ARENA");
        Map<?, ?> raw = next.getMapList("drafts").get(0);
        @SuppressWarnings("unchecked")
        Map<String, Object> event = (Map<String, Object>) raw.get("event");
        event.put("display-name", "New name");
        repo.importBundle(next, true);
        assertTrue(repo.pending("demo").isEmpty());
        assertNotEquals(old, repo.revision("demo"));
    }

    @Test
    public void invalidBatchDoesNotPartiallyImport() throws Exception {
        YamlConfiguration data = bundle("GLOBAL");
        List<Map<?, ?>> items = new ArrayList<>(data.getMapList("drafts"));
        Map<String, Object> wrong = new LinkedHashMap<>();
        wrong.put("id", "invalid");
        wrong.put("event", Collections.singletonMap("type", "TYPO"));
        items.add(wrong);
        data.set("drafts", items);
        assertThrows(IllegalArgumentException.class, () -> repo.importBundle(data, false));
        assertTrue(repo.ids().isEmpty());
    }

    @Test
    public void duplicateImportRequiresExplicitReplace() throws Exception {
        repo.importBundle(bundle("GLOBAL"), false);
        assertThrows(
                IllegalArgumentException.class, () -> repo.importBundle(bundle("GLOBAL"), false));
    }

    @Test
    public void globalDraftNeedsNoArenaOrPortal() throws Exception {
        repo.importBundle(bundle("GLOBAL"), false);
        assertTrue(repo.pending("demo").isEmpty());
        repo.publish("demo", false);
        YamlConfiguration live = StrictYaml.load(new File(temp.getRoot(), "events.yml"));
        assertFalse(live.getBoolean("events.demo.enabled", true));
        assertEquals("GLOBAL", live.getString("events.demo.scope"));
        assertFalse(new File(temp.getRoot(), "arenas.yml").exists());
        assertFalse(new File(temp.getRoot(), "portals.yml").exists());
    }

    @Test
    public void publishedVersionHistoryDoesNotChangeRevisionOrRestoreLiveEvent() throws Exception {
        repo.importBundle(bundle("GLOBAL"), false);
        String original = repo.revision("demo");
        repo.publish("demo", false);
        assertEquals(original, repo.revision("demo"));
        assertEquals(1, repo.versions("demo").size());
        repo.publish("demo", false);
        assertEquals(1, repo.versions("demo").size());
        YamlConfiguration changed = bundle("GLOBAL");
        Map<String, Object> spec = DraftSpec.map(changed.getMapList("drafts").get(0));
        DraftSpec.map(spec);
        ((Map<String, Object>) spec.get("event")).put("display-name", "Changed");
        changed.set("drafts", Collections.singletonList(spec));
        repo.importBundle(changed, true);
        repo.publish("demo", false);
        assertEquals(2, repo.versions("demo").size());
        byte[] live = Files.readAllBytes(temp.getRoot().toPath().resolve("events.yml"));
        repo.restoreVersion("demo", 0);
        assertEquals(original, repo.revision("demo"));
        assertArrayEquals(live, Files.readAllBytes(temp.getRoot().toPath().resolve("events.yml")));
        assertEquals(2, repo.versions("demo").size());
    }

    @Test
    public void spatialDraftCannotPublishBeforeAllPointsExist() throws Exception {
        repo.importBundle(bundle("ARENA"), false);
        assertThrows(IllegalArgumentException.class, () -> repo.publish("demo", false));
        assertFalse(new File(temp.getRoot(), "events.yml").exists());
    }

    @Test
    public void publishingBuildsSpatialConfigAndKeepsEventDisabled() throws Exception {
        repo.importBundle(bundle("ARENA"), false);
        bindArena();
        repo.publish("demo", false);
        YamlConfiguration events = StrictYaml.load(new File(temp.getRoot(), "events.yml"));
        assertFalse(events.getBoolean("events.demo.enabled", true));
        assertEquals("vr_demo", events.getString("events.demo.arena"));
        assertTrue(
                StrictYaml.load(new File(temp.getRoot(), "arenas.yml"))
                        .contains("arenas.vr_demo.bounds.pos1"));
        assertEquals(
                "ENTRY",
                StrictYaml.load(new File(temp.getRoot(), "portals.yml"))
                        .getString("portals.demo.entry.type"));
    }

    @Test
    public void manualIdCollisionNeverGetsSilentlyOverwritten() throws Exception {
        repo.importBundle(bundle("GLOBAL"), false);
        Files.write(
                new File(temp.getRoot(), "events.yml").toPath(),
                "events:\n  demo:\n    type: CUSTOM\n    objectives:\n      - type: CUSTOM\n        target: old\n"
                        .getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> repo.publish("demo", false));
        assertFalse(
                StrictYaml.load(new File(temp.getRoot(), "events.yml"))
                        .contains("events.demo.draft-owner"));
    }

    @Test
    public void generatedBrowserTemplatesMatchTheBackendRequirements() throws Exception {
        String text;
        try (InputStream in =
                getClass().getClassLoader().getResourceAsStream("editor/templates.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) != -1) out.write(b, 0, n);
            text = new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
        YamlConfiguration data = StrictYaml.parse(text);
        repo.importBundle(data, false);
        assertEquals(19, repo.ids().size());
        for (String id : repo.ids())
            assertEquals(
                    data.getStringList("expectedPoints." + id),
                    new ArrayList<>(repo.get(id).points.keySet()));
    }

    @Test
    public void importCannotEscapeItsDirectory() {
        assertThrows(IllegalArgumentException.class, () -> repo.importFile("../events.yml", false));
        assertThrows(
                IllegalArgumentException.class, () -> repo.importFile("C:\\events.yml", false));
    }

    @Test
    public void undoMakesTheLastPointPendingAgain() throws Exception {
        repo.importBundle(bundle("ARENA"), false);
        bindArena();
        assertEquals("exit", repo.undo("demo"));
        assertEquals(Collections.singletonList("exit"), repo.pending("demo"));
    }

    @Test
    public void reopeningAnEarlierPointPreservesLaterStepsAndSurvivesReload() throws Exception {
        repo.importBundle(bundle("ARENA"), false);
        bindArena();
        String exit = repo.position("demo", "exit");
        assertEquals("arrival", repo.undo("demo", "arrival"));
        repo = new DraftRepository(plugin);
        assertEquals(Collections.singletonList("arrival"), repo.pending("demo"));
        assertEquals(exit, repo.position("demo", "exit"));
        repo.bindNext("demo", "arrival", at(4, 64, 4));
        assertTrue(repo.pending("demo").isEmpty());
        assertEquals(exit, repo.position("demo", "exit"));
        assertThrows(IllegalArgumentException.class, () -> repo.undo("demo", "not_a_point"));
        assertTrue(repo.pending("demo").isEmpty());
    }

    @Test
    public void guidedCommandsShowSelectedStepAndKeepLaterBindings() throws Exception {
        repo.importBundle(bundle("ARENA"), false);
        bindArena();
        org.bukkit.command.CommandSender sender = mock(org.bukkit.command.CommandSender.class);
        DraftCommands commands = new DraftCommands(repo, temp.getRoot());
        commands.run(sender, new String[] {"draft", "back", "demo", "arrival"});
        assertEquals(Collections.singletonList("arrival"), repo.pending("demo"));
        verify(sender).sendMessage(contains("/riftadmin draft here demo arrival"));
        verify(sender).sendMessage(contains("Остальные точки сохранены"));
        clearInvocations(sender);
        commands.run(sender, new String[] {"draft", "points", "demo"});
        verify(sender).sendMessage(contains("/riftadmin draft setup demo arrival"));
        verify(sender).sendMessage(contains("/riftadmin draft back demo exit"));
        clearInvocations(sender);
        commands.run(sender, new String[] {"draft", "setup", "demo", "wrong"});
        verify(sender).sendMessage(contains("Неизвестная точка"));
    }
}
