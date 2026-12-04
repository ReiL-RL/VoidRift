package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.config.*;
import me.reil.voidrift.draft.*;
import me.reil.voidrift.graph.*;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class BlackTideScenarioTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void portScenarioCompilesThroughTheRealImportBindingAndPublicationFlow()
            throws Exception {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        when(plugin.getEliteMobsHook().isAvailable()).thenReturn(true);
        when(plugin.getEliteMobsHook().canCreateBoss("voidrift_black_tide_captain.yml"))
                .thenReturn(true);
        when(plugin.getEventManager().getActiveEvents()).thenReturn(Collections.emptyList());
        World world = mock(World.class);
        when(world.getName()).thenReturn("Amberlight");
        World lobby = mock(World.class);
        when(lobby.getName()).thenReturn("world");
        DraftRepository repo = new DraftRepository(plugin);
        repo.importBundle(
                StrictYaml.load(new File("src/main/resources/examples/black-tide.json")), false);
        DraftSpec spec = repo.get("black_tide");
        assertFalse(spec.points.containsKey("loot"));
        YamlConfiguration bindings =
                StrictYaml.load(new File("assets/black-tide-amberlight-bindings.json"));
        assertEquals(spec.points.keySet(), bindings.getKeys(false));
        for (String key : spec.points.keySet())
            repo.bindNext(
                    "black_tide",
                    key,
                    new Location(
                            bindings.getString(key + ".world").equals("world") ? lobby : world,
                            bindings.getDouble(key + ".x"),
                            bindings.getDouble(key + ".y"),
                            bindings.getDouble(key + ".z"),
                            (float) bindings.getDouble(key + ".yaw"),
                            (float) bindings.getDouble(key + ".pitch")));
        assertTrue(repo.pending("black_tide").isEmpty());
        repo.publish("black_tide", false);
        YamlConfiguration events = StrictYaml.load(new File(temp.getRoot(), "events.yml"));
        assertEquals(
                Collections.singleton("black_tide"),
                events.getConfigurationSection("events").getKeys(false));
        assertFalse(events.getBoolean("events.black_tide.enabled"));
        assertFalse(events.getBoolean("events.black_tide.vanilla-mob-drops", true));

        YamlConfiguration portals = StrictYaml.load(new File(temp.getRoot(), "portals.yml"));
        assertEquals("world", portals.getString("portals.black_tide.entry.world"));
        assertEquals("Amberlight", portals.getString("portals.black_tide.entry.destination.world"));
        assertEquals("world", portals.getString("portals.black_tide.exit.destination.world"));
        YamlConfiguration arenas = StrictYaml.load(new File(temp.getRoot(), "arenas.yml"));
        assertFalse(arenas.getBoolean("arenas.vr_black_tide.loot.random.enabled"));
        assertEquals(
                "SOP_CUSTOM_BLOCKS",
                arenas.getString("arenas.vr_black_tide.loot.types.mythic.visual"));
        try (org.mockito.MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("Amberlight")).thenReturn(world);
            me.reil.voidrift.arena.ArenaManager manager =
                    new me.reil.voidrift.arena.ArenaManager(plugin, plugin.getEventsConfig());
            me.reil.voidrift.command.EventAdminCommand command =
                    new me.reil.voidrift.command.EventAdminCommand(plugin);
            java.lang.reflect.Method validate =
                    command.getClass()
                            .getDeclaredMethod(
                                    "validateArenaMobs",
                                    me.reil.voidrift.arena.ArenaDefinition.class,
                                    boolean.class);
            validate.setAccessible(true);
            me.reil.voidrift.arena.ArenaDefinition arena = manager.getArena("vr_black_tide");
            assertEquals(4, arena.getMobPools().size());
            assertEquals(Collections.emptyList(), validate.invoke(command, arena, true));
        }
        Map<?, ?> bookRow =
                (Map<?, ?>) arenas.getList("arenas.vr_black_tide.loot.types.manifest.table").get(0);
        assertEquals("WRITTEN_BOOK", bookRow.get("material"));
        assertEquals("port_manifest", ((Map<?, ?>) bookRow.get("book")).get("id"));
        Map<String, Object> compiled =
                DraftSpec.map(
                        (Map<?, ?>)
                                DraftSpec.plain(
                                        events.getConfigurationSection("events.black_tide")));
        ScenarioGraph graph =
                new ScenarioGraph(compiled.get("graph"), (List<?>) compiled.get("quest-chain"));
        assertEquals(
                4, graph.nodes.values().stream().filter(n -> n.type.equals("SPAWN_MOBS")).count());
        Path output = Paths.get("target/black-tide-install");
        Files.createDirectories(output);
        for (String file : new String[] {"events.yml", "arenas.yml", "portals.yml", "drafts.yml"})
            Files.copy(
                    new File(temp.getRoot(), file).toPath(),
                    output.resolve(file),
                    StandardCopyOption.REPLACE_EXISTING);
    }
}
