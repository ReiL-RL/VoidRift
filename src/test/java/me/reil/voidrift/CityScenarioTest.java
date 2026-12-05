package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.config.StrictYaml;
import me.reil.voidrift.draft.*;
import me.reil.voidrift.graph.*;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;

public class CityScenarioTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void portableCityScenarioPublishesWithAllBindingsAndBothCatalogsMatch()
            throws Exception {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        when(plugin.getEventManager().getActiveEvents()).thenReturn(Collections.emptyList());
        World city = mock(World.class), lobby = mock(World.class);
        when(city.getName()).thenReturn("Amberlight");
        when(lobby.getName()).thenReturn("world");
        DraftRepository repo = new DraftRepository(plugin);
        YamlConfiguration bundle =
                StrictYaml.load(new File("src/main/resources/examples/city-without-dawn.json"));
        assertEquals(8, bundle.getInt("version"));
        repo.importBundle(bundle, false);
        DraftSpec spec = repo.get("city_without_dawn");
        YamlConfiguration points =
                StrictYaml.load(new File("assets/city-without-dawn-amberlight-bindings.json"));
        assertEquals(spec.points.keySet(), points.getKeys(false));
        for (String key : spec.points.keySet())
            repo.bindNext(
                    spec.id,
                    key,
                    new Location(
                            points.getString(key + ".world").equals("world") ? lobby : city,
                            points.getDouble(key + ".x"),
                            points.getDouble(key + ".y"),
                            points.getDouble(key + ".z"),
                            (float) points.getDouble(key + ".yaw"),
                            (float) points.getDouble(key + ".pitch")));
        assertTrue(repo.pending(spec.id).isEmpty());
        repo.publish(spec.id, false);
        YamlConfiguration events = StrictYaml.load(new File(temp.getRoot(), "events.yml")),
                arenas = StrictYaml.load(new File(temp.getRoot(), "arenas.yml"));
        assertFalse(events.getBoolean("events.city_without_dawn.enabled"));
        assertEquals(
                DraftSpec.plain(
                        events.getConfigurationSection("events.city_without_dawn.chest-types")),
                DraftSpec.plain(
                        arenas.getConfigurationSection("arenas.vr_city_without_dawn.loot.types")));
        assertEquals(
                "PERSONAL", arenas.getString("arenas.vr_city_without_dawn.loot.random.access"));
        assertEquals(
                4,
                arenas.getConfigurationSection(
                                "arenas.vr_city_without_dawn.loot.random.static-points")
                        .getKeys(false)
                        .size());
        assertEquals(
                4,
                arenas.getConfigurationSection(
                                "arenas.vr_city_without_dawn.loot.random.point-types")
                        .getKeys(false)
                        .size());
        Path output = Paths.get("target/city-without-dawn-install");
        Files.createDirectories(output);
        for (String file : new String[] {"events.yml", "arenas.yml", "portals.yml", "drafts.yml"})
            Files.copy(
                    new File(temp.getRoot(), file).toPath(),
                    output.resolve(file),
                    StandardCopyOption.REPLACE_EXISTING);
    }

    @Test
    public void parallelEvidenceMustAllFinishAndSecretNeverBlocksEitherFinale() throws Exception {
        YamlConfiguration raw =
                StrictYaml.load(new File("src/main/resources/examples/city-without-dawn.json"));
        Map<?, ?> draft = raw.getMapList("drafts").get(0);
        Map<?, ?> event = (Map<?, ?>) draft.get("event");
        List<?> stages = (List<?>) event.get("quest-chain");
        ScenarioGraph graph = new ScenarioGraph(event.get("graph"), stages);
        for (boolean secretFound : new boolean[] {false, true}) {
            Set<String> evidence = new HashSet<>();
            List<String> rewards = new ArrayList<>();
            AtomicLong now = new AtomicLong();
            AtomicReference<Boolean> success = new AtomicReference<>();
            GraphRun run = new GraphRun(graph);
            GraphRun.Host host =
                    new GraphRun.Host() {
                        public boolean goalsMet(ScenarioGraph.Node node, long since) {
                            Map<?, ?> stage = (Map<?, ?>) stages.get(node.stage);
                            for (Object value : (List<?>) stage.get("objectives")) {
                                Map<?, ?> goal = (Map<?, ?>) value;
                                String target = String.valueOf(goal.get("target"));
                                if (target.equals("answer:legacy") && !secretFound) return false;
                                if (Arrays.asList(
                                                        "book:city_archive",
                                                        "book:city_clinic",
                                                        "book:city_station")
                                                .contains(target)
                                        && !evidence.contains(target)) return false;
                                if ("SURVIVE_TIME".equals(goal.get("type"))
                                        && now.get() - since < 90000) return false;
                            }
                            return true;
                        }

                        public boolean condition(ScenarioGraph.Node node) {
                            return node.rules.test(
                                    (fact, key) ->
                                            fact.equals("variable")
                                                    ? run.variables().get(key)
                                                    : null,
                                    () -> 0);
                        }

                        public void entered(ScenarioGraph.Node node) {}

                        public void finished(boolean value) {
                            success.set(value);
                        }

                        public void action(ScenarioGraph.Node node) {
                            if (node.type.equals("REWARD"))
                                rewards.addAll(node.reward.types.keySet());
                        }
                    };
            run.advance(0, host);
            assertFalse(run.finished());
            assertFalse(rewards.contains("engineering"));
            evidence.add("book:city_archive");
            run.advance(0, host);
            evidence.add("book:city_clinic");
            run.advance(0, host);
            assertFalse(rewards.contains("engineering"));
            evidence.add("book:city_station");
            run.advance(0, host);
            assertTrue(rewards.contains("engineering"));
            assertFalse(run.finished());
            now.set(89000);
            run.advance(now.get(), host);
            assertFalse(run.finished());
            now.set(90000);
            run.advance(now.get(), host);
            assertFalse(run.finished());
            now.set(98000);
            run.advance(now.get(), host);
            assertEquals(Boolean.TRUE, success.get());
            assertEquals(
                    1,
                    Collections.frequency(rewards, secretFound ? "city_legendary" : "city_rare"));
            assertEquals(
                    0,
                    Collections.frequency(rewards, secretFound ? "city_rare" : "city_legendary"));
        }
    }
    @Test
    public void optionalSecretOnlyActivatesAfterArrivalInThePark() throws Exception {
        YamlConfiguration raw = StrictYaml.load(
                new File("src/main/resources/examples/city-without-dawn.json"));
        Map<?, ?> event = (Map<?, ?>) raw.getMapList("drafts").get(0).get("event");
        ScenarioGraph graph = new ScenarioGraph(event.get("graph"), (List<?>) event.get("quest-chain"));
        GraphRun run = new GraphRun(graph);
        Set<String> completed = new HashSet<>();
        GraphRun.Host host = new GraphRun.Host() {
            public boolean goalsMet(ScenarioGraph.Node node, long since) {
                return completed.contains(node.id);
            }
            public boolean condition(ScenarioGraph.Node node) { return false; }
            public void entered(ScenarioGraph.Node node) {}
            public void finished(boolean success) {}
            public void action(ScenarioGraph.Node node) {}
        };
        run.advance(0, host);
        assertEquals(Collections.singleton("step_2"), run.active());
        long now = 0;
        for (int budget = 0; budget < graph.nodes.size() && !run.active().contains("step_31"); budget++) {
            assertFalse("Secret must stay hidden before the park", run.active().contains("step_43"));
            completed.addAll(run.active());
            run.advance(now += 100000, host);
        }
        assertTrue("Reached the park arrival goal", run.active().contains("step_31"));
        assertFalse(run.active().contains("step_43"));
        completed.add("step_31");
        run.advance(now + 100000, host);
        assertTrue("Secret unlocks in the park", run.active().contains("step_43"));
        assertTrue("Main route stays active", run.active().contains("step_33"));
        assertFalse("Boss goal stays hidden", run.active().contains("step_42"));
    }

}
