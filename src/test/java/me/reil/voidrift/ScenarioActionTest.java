package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.graph.*;

import org.junit.Test;

import java.util.*;

public class ScenarioActionTest {
    private ScenarioGraph graph(List<Map<String, Object>> nodes, List<Map<String, Object>> edges) {
        return new ScenarioGraph(
                ScenarioGraphTest.map("nodes", nodes, "edges", edges), Collections.emptyList());
    }

    @Test
    public void rewardActionRunsOnceAndCannotReenterTheRunner() {
        ScenarioGraph graph =
                graph(
                        Arrays.asList(
                                ScenarioGraphTest.node("start", "START"),
                                ScenarioGraphTest.map(
                                        "id",
                                        "reward",
                                        "type",
                                        "REWARD",
                                        "reward",
                                        ScenarioGraphTest.map("delivery", "NONE", "money", 10)),
                                ScenarioGraphTest.node("win", "SUCCESS")),
                        Arrays.asList(
                                ScenarioGraphTest.link("start", "reward"),
                                ScenarioGraphTest.link("reward", "win")));
        GraphRun run = new GraphRun(graph);
        final int[] calls = {0};
        ScenarioGraphTest.Host host =
                new ScenarioGraphTest.Host() {
                    public void action(ScenarioGraph.Node node) {
                        calls[0]++;
                        run.advance(0, this);
                    }
                };
        run.advance(0, host);
        run.advance(1, host);
        assertEquals(1, calls[0]);
        assertEquals(Boolean.TRUE, host.success);
        assertEquals(1, host.finishes);
    }

    @Test
    public void unknownPartialRewardFailureNeverRetries() {
        ScenarioGraph graph =
                graph(
                        Arrays.asList(
                                ScenarioGraphTest.node("start", "START"),
                                ScenarioGraphTest.map(
                                        "id",
                                        "reward",
                                        "type",
                                        "REWARD",
                                        "reward",
                                        ScenarioGraphTest.map("delivery", "NONE", "money", 10)),
                                ScenarioGraphTest.node("win", "SUCCESS")),
                        Arrays.asList(
                                ScenarioGraphTest.link("start", "reward"),
                                ScenarioGraphTest.link("reward", "win")));
        GraphRun run = new GraphRun(graph);
        final int[] calls = {0};
        ScenarioGraphTest.Host host =
                new ScenarioGraphTest.Host() {
                    public void action(ScenarioGraph.Node node) {
                        calls[0]++;
                        throw new IllegalStateException("unknown external result");
                    }
                };
        run.advance(0, host);
        run.advance(1, host);
        assertEquals(1, calls[0]);
        assertEquals(Boolean.FALSE, host.success);
    }

    @Test
    public void waitingConditionHasItsOwnTimeoutAndVariablesBelongToOneRun() {
        Map<String, Object> waiting =
                ScenarioGraphTest.map(
                        "id",
                        "wait",
                        "type",
                        "WAIT_CONDITION",
                        "timeout-seconds",
                        2,
                        "conditions",
                        ScenarioGraphTest.map(
                                "fact", "participants", "compare", "GTE", "value", 2));
        ScenarioGraph graph =
                graph(
                        Arrays.asList(
                                ScenarioGraphTest.node("start", "START"),
                                waiting,
                                ScenarioGraphTest.node("win", "SUCCESS"),
                                ScenarioGraphTest.node("lose", "FAILURE")),
                        Arrays.asList(
                                ScenarioGraphTest.link("start", "wait"),
                                ScenarioGraphTest.link("wait", "win"),
                                ScenarioGraphTest.map(
                                        "from", "wait", "to", "lose", "port", "timeout")));
        GraphRun run = new GraphRun(graph);
        ScenarioGraphTest.Host host = new ScenarioGraphTest.Host();
        run.advance(1000, host);
        assertNull(host.success);
        run.advance(3000, host);
        assertEquals(Boolean.FALSE, host.success);
        ScenarioGraph variables =
                graph(
                        Arrays.asList(
                                ScenarioGraphTest.node("start", "START"),
                                ScenarioGraphTest.map(
                                        "id",
                                        "set",
                                        "type",
                                        "SET_VARIABLE",
                                        "variable-key",
                                        "quest.keys",
                                        "variable-value",
                                        3),
                                ScenarioGraphTest.node("win", "SUCCESS")),
                        Arrays.asList(
                                ScenarioGraphTest.link("start", "set"),
                                ScenarioGraphTest.link("set", "win")));
        GraphRun a = new GraphRun(variables), b = new GraphRun(variables);
        a.advance(0, new ScenarioGraphTest.Host());
        assertEquals(3, a.variables().get("quest.keys"));
        assertTrue(b.variables().isEmpty());
    }
}
