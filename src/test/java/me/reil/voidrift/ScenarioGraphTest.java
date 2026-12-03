package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.graph.*;

import org.junit.Test;

import java.util.*;

public class ScenarioGraphTest {
    @Test
    public void delayedMobActionRunsOnceAtItsPlaceInTheScenario() {
        List<Map<String, Object>> nodes =
                Arrays.asList(
                        node("start", "START"),
                        map("id", "pause", "type", "DELAY", "seconds", 10),
                        map(
                                "id",
                                "spawn",
                                "type",
                                "SPAWN_MOBS",
                                "mob-group",
                                "guards",
                                "count",
                                12),
                        node("win", "SUCCESS"));
        ScenarioGraph graph =
                new ScenarioGraph(
                        map(
                                "nodes",
                                nodes,
                                "edges",
                                Arrays.asList(
                                        link("start", "pause"),
                                        link("pause", "spawn"),
                                        link("spawn", "win"))),
                        Collections.emptyList());
        List<String> actions = new ArrayList<>();
        Host host =
                new Host() {
                    public void action(ScenarioGraph.Node node) {
                        actions.add(node.spawnGroup + ":" + node.spawnCount);
                    }
                };
        GraphRun run = new GraphRun(graph);
        run.advance(0, host);
        run.advance(9000, host);
        assertTrue(actions.isEmpty());
        run.advance(10000, host);
        run.advance(11000, host);
        assertEquals(Collections.singletonList("guards:12"), actions);
        assertEquals(1, host.finishes);
    }

    @Test
    public void portableExampleHasValidChestTypesAndExecutableGraph() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration file =
                me.reil.voidrift.config.StrictYaml.load(
                        new java.io.File("src/main/resources/examples/chest-types-graph.json"));
        me.reil.voidrift.draft.DraftSpec draft =
                new me.reil.voidrift.draft.DraftSpec(file.getMapList("drafts").get(0));
        assertEquals(3, draft.chestTypes.size());
        assertEquals("MODEL", ((Map<?, ?>) draft.chestTypes.get("rare")).get("visual"));
    }

    static Map<String, Object> map(Object... args) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i += 2) m.put((String) args[i], args[i + 1]);
        return m;
    }

    static Map<String, Object> node(String id, String type) {
        return map("id", id, "type", type);
    }

    static Map<String, Object> link(String from, String to) {
        return map("from", from, "to", to, "port", "next");
    }

    static List<Map<String, Object>> chain() {
        return Collections.singletonList(
                map(
                        "graph-id",
                        "stage_a",
                        "objectives",
                        Collections.singletonList(
                                map("type", "MINE_BLOCK", "amount", 2, "target", "STONE"))));
    }

    static class Host implements GraphRun.Host {
        boolean met, condition;
        int finishes;
        Boolean success;
        List<String> entered = new ArrayList<>();

        public boolean goalsMet(ScenarioGraph.Node n, long at) {
            return met;
        }

        public boolean condition(ScenarioGraph.Node n) {
            return condition;
        }

        public void entered(ScenarioGraph.Node n) {
            entered.add(n.id);
        }

        public void finished(boolean value) {
            finishes++;
            success = value;
        }
    }

    @Test
    public void parallelBranchesWaitForEveryArrivalAndRewardOnlyOnce() {
        List<Map<String, Object>> nodes =
                Arrays.asList(
                        node("start", "START"),
                        node("split", "PARALLEL"),
                        map("id", "goal", "type", "GOAL", "stage", "stage_a"),
                        map("id", "delay", "type", "DELAY", "seconds", 2),
                        node("merge", "MERGE"),
                        node("win", "SUCCESS"));
        List<Map<String, Object>> edges =
                Arrays.asList(
                        link("start", "split"),
                        link("split", "goal"),
                        link("split", "delay"),
                        link("goal", "merge"),
                        link("delay", "merge"),
                        link("merge", "win"));
        GraphRun run =
                new GraphRun(new ScenarioGraph(map("nodes", nodes, "edges", edges), chain()));
        Host host = new Host();
        run.advance(1000, host);
        assertTrue(run.active().containsAll(Arrays.asList("goal", "delay")));
        host.met = true;
        run.advance(2000, host);
        assertNull(host.success);
        assertFalse(run.active().contains("merge")); // ALL starts only after every input arrives.
        run.advance(3000, host);
        assertEquals(Boolean.TRUE, host.success);
        run.advance(4000, host);
        assertEquals(1, host.finishes);
    }

    @Test
    public void timeoutChoosesFailureAndCancelsOtherWork() {
        List<Map<String, Object>> nodes =
                Arrays.asList(
                        node("start", "START"),
                        map("id", "goal", "type", "GOAL", "stage", "stage_a", "timeout-seconds", 2),
                        node("win", "SUCCESS"),
                        node("lose", "FAILURE"));
        List<Map<String, Object>> edges =
                Arrays.asList(
                        link("start", "goal"),
                        link("goal", "win"),
                        map("from", "goal", "to", "lose", "port", "timeout"));
        GraphRun run =
                new GraphRun(new ScenarioGraph(map("nodes", nodes, "edges", edges), chain()));
        Host host = new Host();
        run.advance(1000, host);
        run.advance(3000, host);
        assertEquals(Boolean.FALSE, host.success);
        assertTrue(run.active().isEmpty());
        host.met = true;
        run.advance(4000, host);
        assertEquals(1, host.finishes);
    }

    @Test
    public void conditionVisitsOnlyItsChosenBranchAndCancelPreventsCallbacks() {
        List<Map<String, Object>> nodes =
                Arrays.asList(
                        node("start", "START"),
                        node("test", "CONDITION"),
                        node("win", "SUCCESS"),
                        node("lose", "FAILURE"));
        List<Map<String, Object>> edges =
                Arrays.asList(
                        link("start", "test"),
                        map("from", "test", "to", "win", "port", "yes"),
                        map("from", "test", "to", "lose", "port", "no"));
        ScenarioGraph graph =
                new ScenarioGraph(map("nodes", nodes, "edges", edges), Collections.emptyList());
        Host host = new Host();
        new GraphRun(graph).advance(0, host);
        assertEquals(Boolean.FALSE, host.success);
        assertFalse(host.entered.contains("win"));
        GraphRun cancelled = new GraphRun(graph);
        cancelled.cancel();
        cancelled.advance(
                0,
                new Host() {
                    public void entered(ScenarioGraph.Node n) {
                        fail("Cancelled run must not enter nodes");
                    }
                });
    }

    @Test
    public void malformedGraphsCannotInstallOrLoopForever() {
        List<Map<String, Object>> nodes =
                Arrays.asList(
                        node("start", "START"), node("delay", "DELAY"), node("win", "SUCCESS"));
        List<Map<String, Object>> edges =
                new ArrayList<>(Arrays.asList(link("start", "delay"), link("delay", "win")));
        assertNotNull(
                new ScenarioGraph(map("nodes", nodes, "edges", edges), Collections.emptyList()));
        edges.set(1, link("delay", "delay"));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new ScenarioGraph(
                                map("nodes", nodes, "edges", edges), Collections.emptyList()));
        edges.set(1, link("delay", "missing"));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new ScenarioGraph(
                                map("nodes", nodes, "edges", edges), Collections.emptyList()));
        edges.clear();
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new ScenarioGraph(
                                map("nodes", nodes, "edges", edges), Collections.emptyList()));
    }

    @Test
    public void stageReferencesStayStableWhenStagesAreReordered() {
        Map<String, Object> goal = map("id", "goal", "type", "GOAL", "stage", "stage_a");
        List<Map<String, Object>> nodes =
                Arrays.asList(
                        node("start", "START"),
                        map("id", "other", "type", "GOAL", "stage", "stage_b"),
                        goal,
                        node("win", "SUCCESS"));
        List<Map<String, Object>> edges =
                Arrays.asList(link("start", "other"), link("other", "goal"), link("goal", "win"));
        List<Map<String, Object>> stages = new ArrayList<>(chain());
        stages.add(
                0,
                map(
                        "graph-id",
                        "stage_b",
                        "objectives",
                        Arrays.asList(
                                map("type", "KILL_MOBS", "amount", 2),
                                map("type", "SURVIVE_TIME", "amount", 3))));
        ScenarioGraph graph = new ScenarioGraph(map("nodes", nodes, "edges", edges), stages);
        assertEquals(1, graph.nodes.get("goal").stage);
        assertEquals(2, graph.nodes.get("goal").offset);
        stages.remove(1);
        assertThrows(
                IllegalArgumentException.class,
                () -> new ScenarioGraph(map("nodes", nodes, "edges", edges), stages));
    }

    @Test
    public void allMergeCannotWaitForMutuallyExclusiveConditionOutputs() {
        List<Map<String, Object>> nodes =
                Arrays.asList(
                        node("start", "START"),
                        node("test", "CONDITION"),
                        node("merge", "MERGE"),
                        node("win", "SUCCESS"));
        List<Map<String, Object>> edges =
                Arrays.asList(
                        link("start", "test"),
                        map("from", "test", "to", "merge", "port", "yes"),
                        map("from", "test", "to", "merge", "port", "no"),
                        link("merge", "win"));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new ScenarioGraph(
                                map("nodes", nodes, "edges", edges), Collections.emptyList()));
        nodes.get(2).put("join", "ANY");
        ScenarioGraph graph =
                new ScenarioGraph(map("nodes", nodes, "edges", edges), Collections.emptyList());
        Host host = new Host();
        new GraphRun(graph).advance(0, host);
        assertEquals(Boolean.TRUE, host.success);
    }
}
