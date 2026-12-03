package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.command.*;
import me.reil.voidrift.config.StrictYaml;
import me.reil.voidrift.draft.*;
import me.reil.voidrift.wizard.*;

import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

public class NativeWizardTest {
    @Test public void wizardRejectsTimeOnlyStagesAndBossGoalsWithBossSpawningDisabled()throws Exception {
        NativePlan plan=new NativePlan(template("boss"));NativePlan.map(plan.data,"arena-settings").put("boss-on-start",false);
        assertTrue(assertThrows(IllegalArgumentException.class,plan::validate).getMessage().contains("автопоявление"));
        plan=new NativePlan(template("global_mine"));Map<String,Object> goal=NativePlan.list(plan.stages().get(0),"objectives").get(0);goal.put("type","COMPLETE_BEFORE");goal.remove("target");
        NativePlan timed=plan;assertTrue(assertThrows(IllegalArgumentException.class,timed::validate).getMessage().contains("основную цель"));
    }
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private YamlConfiguration catalog() throws Exception {
        return StrictYaml.parse(
                new String(
                        Files.readAllBytes(
                                new File("src/main/resources/wizard/catalog.json").toPath()),
                        StandardCharsets.UTF_8));
    }

    private Map<?, ?> template(String id) throws Exception {
        for (Map<?, ?> entry : catalog().getMapList("templates")) {
            Map<?, ?> draft = (Map<?, ?>) entry.get("draft");
            if (id.equals(draft.get("id"))) return draft;
        }
        throw new AssertionError(id);
    }

    @Test
    public void sharedCatalogCoversAllTypesGoalsAndTemplates() throws Exception {
        YamlConfiguration c = catalog();
        assertEquals(20, c.getMapList("templates").size());
        assertEquals(14, c.getConfigurationSection("types").getKeys(false).size());
        assertEquals(32, c.getConfigurationSection("goals").getKeys(false).size());
        assertEquals("Любым предметом", c.getString("tools.ANY"));
        assertEquals("Алмаз", c.getString("items.DIAMOND"));
        for (Map<?, ?> entry : c.getMapList("templates")) {
            NativePlan plan = new NativePlan((Map<?, ?>) entry.get("draft"));
            if (plan.id().equals("blank")) {
                assertEquals("UNSET", plan.event().get("scope"));
                assertThrows(IllegalArgumentException.class, plan::validate);
            } else assertNotNull(plan.validate());
        }
    }

    @Test
    public void changingScenarioPreservesStagesAndNativeConditionsExportCorrectly()
            throws Exception {
        NativePlan plan = new NativePlan(template("global_mine"));
        Map<String, Object> before = NativePlan.copy(plan.stages().get(0));
        plan.type("BOSS_FIGHT");
        assertEquals("ARENA", plan.event().get("scope"));
        assertEquals(before, plan.stages().get(0));
        plan.scope("GLOBAL");
        assertEquals("CUSTOM", plan.event().get("type"));
        Map<String, Object> goal = NativePlan.list(plan.stages().get(0), "objectives").get(0);
        Map<String, Object> item = NativePlan.map(goal, "item-condition");
        item.put("material", "ANY");
        item.put("enchanted", true);
        NativePlan.map(plan.event(), "rewards").put("island-xp", 100);
        Map<String, Object> portable = plan.portable();
        assertFalse(
                NativePlan.map(NativePlan.map(portable, "event"), "rewards")
                        .containsKey("island-xp"));
        assertNotNull(plan.validate());
        assertEquals("ANY", item.get("material"));
        assertTrue(NativePlan.list(portable, "mobs").isEmpty());
    }

    @Test
    public void unfinishedDraftsSurviveReloadAndCannotOverwriteAnotherOwnersWork()
            throws Exception {
        NativeDraftLibrary library = new NativeDraftLibrary(temp.getRoot());
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("draft", template("blank"));
        library.save(first, null, "draft_a", document);
        library.save(second, null, "draft_b", document);
        library = new NativeDraftLibrary(temp.getRoot());
        assertEquals(Collections.singleton("draft_a"), library.ids(first));
        assertEquals(Collections.singleton("draft_b"), library.ids(second));
        assertEquals(
                "UNSET",
                NativePlan.map(NativePlan.map(library.load(first, "draft_a"), "draft"), "event")
                        .get("scope"));
        final NativeDraftLibrary same = library;
        assertThrows(IllegalArgumentException.class, () -> same.load(first, "draft_b"));
        library.save(first, null, "occupied", document);
        byte[] original =
                Files.readAllBytes(new File(temp.getRoot(), "native-drafts.yml").toPath());
        assertThrows(
                IllegalArgumentException.class,
                () -> same.save(first, "draft_a", "occupied", document));
        assertArrayEquals(
                original,
                Files.readAllBytes(new File(temp.getRoot(), "native-drafts.yml").toPath()));
        assertThrows(
                IllegalArgumentException.class,
                () -> same.save(first, null, "../outside", document));
        assertEquals(1, temp.getRoot().listFiles().length);
    }

    @Test
    public void spawnRangesAreValidatedBeforeImportAndCannotWriteArbitraryPaths() throws Exception {
        NativePlan plan = new NativePlan(template("waves"));
        Map<String, Object> settings = NativePlan.map(plan.data, "arena-settings");
        settings.put("initial-min", 20);
        settings.put("initial-max", 2);
        assertThrows(IllegalArgumentException.class, plan::validate);
        settings.put("initial-max", 30);
        assertEquals(20, plan.validate().arenaSettings.get("initial-min"));
        settings.put("world", "other");
        assertThrows(IllegalArgumentException.class, plan::validate);
    }

    @Test
    public void mainCompletionIsShortAndServiceCommandsAreSeparate() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class);
        EventAdminCommand handler = new EventAdminCommand(plugin);
        CommandSender admin = mock(CommandSender.class);
        when(admin.hasPermission("voidrift.admin")).thenReturn(true);
        Command command = mock(Command.class);
        assertEquals(
                AdminHelp.MAIN,
                handler.onTabComplete(admin, command, "riftadmin", new String[] {""}));
        assertFalse(
                handler.onTabComplete(admin, command, "riftadmin", new String[] {""})
                        .contains("progress"));
        assertTrue(
                handler.onTabComplete(admin, command, "riftadmin", new String[] {"advanced", ""})
                        .contains("progress"));
        when(admin.hasPermission("voidrift.admin")).thenReturn(false);
        assertTrue(handler.onTabComplete(admin, command, "riftadmin", new String[] {""}).isEmpty());
    }

    @Test
    public void importedDraftButtonUsesTheNativeDraftEditorRatherThanTheRuntimeEvent() {
        VoidRiftPlugin plugin=mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        org.bukkit.entity.Player player=mock(org.bukkit.entity.Player.class);
        when(player.hasPermission("voidrift.admin")).thenReturn(true);
        new EventAdminCommand(plugin).onCommand(player,mock(Command.class),"riftadmin",new String[]{"draft","setup","existing"});
        verify(plugin.getNativeEditor()).editDraft(player,"existing");
        verify(plugin.getNativeEditor(),never()).edit(any(),anyString());
        verify(plugin.getDraftCommands(),never()).run(any(),any());
    }

    @Test
    public void headTexturesCoverSpawnableMobsAndVisualChoicesAreNotPaper() throws Exception {
        Properties textures = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/wizard/head-textures.properties")) { textures.load(in); }
        for (org.bukkit.entity.EntityType type : org.bukkit.entity.EntityType.values()) {
            if (type.isAlive() && type.isSpawnable()) {
                assertTrue("Missing head: " + type.name(), textures.containsKey(type.name()));
                assertTrue(textures.getProperty(type.name()).matches("[a-f0-9]{32,64}"));
            }
        }
        assertNotEquals(NativeIcons.texture("COW"), NativeIcons.texture("PIG"));
        assertNotEquals("5c90ca5073c49b898a6f8cdbc72e6aca0a425ec83bc4355e3b834fd859282bdd", NativeIcons.texture("UNKNOWN"));
        assertEquals(NativeIcons.texture("ILLUSIONER"),NativeIcons.texture("UNKNOWN"));
        for (String category : Arrays.asList("types", "goals")) {
            for (String key : catalog().getConfigurationSection(category).getKeys(false)) {
                assertNotEquals("Unclear icon: " + key, org.bukkit.Material.COMPARATOR, NativeIcons.choice(key));
                assertNotEquals(org.bukkit.Material.PAPER, NativeIcons.choice(key));
            }
        }
        assertEquals(org.bukkit.Material.DIAMOND_PICKAXE, NativeIcons.choice("ANY_PICKAXE"));
        assertEquals(org.bukkit.Material.EMERALD, NativeIcons.field("money"));
    }

    @Test
    public void draftDeletionIsIsolatedAndRenameWorksAtCapacity() throws Exception {
        NativeDraftLibrary library = new NativeDraftLibrary(temp.getRoot());
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        Map<String,Object> doc = new LinkedHashMap<>();
        doc.put("draft", template("global_mine"));
        library.save(other, null, "draft_0", doc);
        for (int i=0;i<64;i++) library.save(owner, null, "draft_"+i, doc);
        assertThrows(IllegalArgumentException.class, () -> library.save(owner, null, "overflow", doc));
        library.save(owner, "draft_0", "renamed", doc);
        assertEquals(64, library.ids(owner).size());
        assertEquals("renamed", library.selected(owner));
        library.delete(owner, "renamed");
        assertEquals("", library.selected(owner));
        assertEquals(63, library.ids(owner).size());
        assertEquals(Collections.singleton("draft_0"), library.ids(other));
        library.save(owner, null, "free_slot", doc);
        assertEquals(64, library.ids(owner).size());
    }

    @Test
    public void stopCommandCancelsAQueuedStartAndReportsRejectedStopHonestly() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        EventAdminCommand handler = new EventAdminCommand(plugin);
        CommandSender admin = mock(CommandSender.class);
        when(admin.hasPermission("voidrift.admin")).thenReturn(true);
        Command command = mock(Command.class);
        when(plugin.getEventManager().isStartPending("probe")).thenReturn(true);
        assertTrue(handler.onCommand(admin, command, "riftadmin", new String[]{"stop", "probe"}));
        verify(plugin.getEventManager()).stopEvent("probe");
        verify(plugin.getEventManager(), never()).requestStop(anyString());
        verify(admin).sendMessage(contains("Отсчёт отменён"));
        when(plugin.getEventManager().isStartPending("probe")).thenReturn(false);
        when(plugin.getEventManager().requestStop("probe")).thenReturn(false);
        handler.onCommand(admin, command, "riftadmin", new String[]{"stop", "probe"});
        verify(admin).sendMessage(contains("не запущено или уже ожидает остановки"));
        verify(plugin.getLang(), never()).msg("messages.admin.stop-countdown");
    }

    @Test
    public void helpIsConciseAndLegacyNamesAreAliases() throws Exception {
        CommandSender console = mock(CommandSender.class);
        AdminHelp.send(console);
        verify(console, times(7)).sendMessage(anyString());
        YamlConfiguration y = StrictYaml.load(new File("src/main/resources/plugin.yml"));
        assertEquals(
                Arrays.asList("eventadmin", "evadmin"),
                y.getStringList("commands.riftadmin.aliases"));
        assertFalse(y.contains("commands.eventadmin"));
        assertFalse(y.contains("commands.evadmin"));
        assertEquals(new LinkedHashSet<>(Arrays.asList("event", "riftadmin")), y.getConfigurationSection("commands").getKeys(false));
        assertFalse(y.contains("commands.riftchestpreview"));
        assertFalse(y.contains("commands.riftvalidate"));
    }
}
