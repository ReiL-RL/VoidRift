package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.graph.*;

import org.junit.Test;

import java.util.*;

public class DirectPortsTest {
    private ScenarioGraph graph(String inputMode, boolean legacy) {
        Map<String, Object> join = ScenarioGraphTest.map("id", "reward", "type", "MESSAGE");
        join.put(legacy ? "join" : "input-mode", inputMode);
        return new ScenarioGraph(
                ScenarioGraphTest.map(
                        "nodes",
                        Arrays.asList(
                                ScenarioGraphTest.node("start", "START"),
                                ScenarioGraphTest.map("id", "a", "type", "DELAY", "seconds", 1),
                                ScenarioGraphTest.map("id", "b", "type", "DELAY", "seconds", 3),
                                join,
                                ScenarioGraphTest.node("win", "SUCCESS")),
                        "edges",
                        Arrays.asList(
                                ScenarioGraphTest.link("start", "a"),
                                ScenarioGraphTest.link("start", "b"),
                                ScenarioGraphTest.link("a", "reward"),
                                ScenarioGraphTest.link("b", "reward"),
                                ScenarioGraphTest.link("reward", "win"))),
                Collections.emptyList());
    }

    @Test
    public void parallelOutputsAndAllInputsNeedNoRoutingNodes() {
        GraphRun run = new GraphRun(graph("ALL", false));
        ScenarioGraphTest.Host host = new ScenarioGraphTest.Host();
        run.advance(0, host);
        assertEquals(new HashSet<>(Arrays.asList("a", "b")), run.active());
        run.advance(1000, host);
        assertNull(host.success);
        assertFalse(run.active().contains("reward"));
        run.advance(3000, host);
        assertEquals(Boolean.TRUE, host.success);
        run.advance(4000, host);
        assertEquals(1, host.finishes);
    }

    @Test
    public void anyInputContinuesOnceAndLegacyIgnoredJoinStaysCompatible() {
        for (boolean legacy : Arrays.asList(false, true)) {
            GraphRun run = new GraphRun(graph(legacy ? "ALL" : "ANY", legacy));
            ScenarioGraphTest.Host host = new ScenarioGraphTest.Host();
            run.advance(0, host);
            run.advance(1000, host);
            assertEquals(Boolean.TRUE, host.success);
            run.advance(3000, host);
            assertEquals(1, host.finishes);
        }
    }

    @Test
    public void allInputsCannotWaitForBothExclusiveConditionResults() {
        Map<String, Object> g =
                ScenarioGraphTest.map(
                        "nodes",
                        Arrays.asList(
                                ScenarioGraphTest.node("start", "START"),
                                ScenarioGraphTest.node("if", "CONDITION"),
                                ScenarioGraphTest.map(
                                        "id", "win", "type", "SUCCESS", "input-mode", "ALL")),
                        "edges",
                        Arrays.asList(
                                ScenarioGraphTest.link("start", "if"),
                                ScenarioGraphTest.map("from", "if", "to", "win", "port", "yes"),
                                ScenarioGraphTest.map("from", "if", "to", "win", "port", "no")));
        assertThrows(
                IllegalArgumentException.class,
                () -> new ScenarioGraph(g, Collections.emptyList()));
    }
}
