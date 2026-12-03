package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.graph.ScenarioGraph;
import me.reil.voidrift.wizard.*;

import org.junit.Test;

import java.util.*;

public class ScenarioPlanTest {
    private NativePlan plan() {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("id", "example");
        NativePlan p = new NativePlan(d);
        p.event().put("scope", "GLOBAL");
        return p;
    }

    @Test
    public void simpleAndGraphUseOneExecutableDefinition() {
        NativePlan p = plan();
        ScenarioPlan.ensure(p);
        ScenarioPlan.append(p, "GOAL");
        ScenarioPlan.append(p, "REWARD");
        ScenarioPlan.append(p, "SET_VARIABLE");
        Map<String, Object> graph = ScenarioPlan.ensure(p);
        new ScenarioGraph(graph, p.stages());
        assertEquals(1, p.stages().size());
        List<Map<String, Object>> order = ScenarioPlan.ordered(p);
        assertEquals("GOAL", order.get(1).get("type"));
        ScenarioPlan.move(p, order.get(2), -1);
        assertEquals("REWARD", ScenarioPlan.ordered(p).get(1).get("type"));
        new ScenarioGraph(graph, p.stages());
        Map<String, Object> goal = ScenarioPlan.ordered(p).get(2);
        ScenarioPlan.remove(p, goal);
        assertTrue(p.stages().isEmpty());
        new ScenarioGraph(graph, p.stages());
    }

    @Test
    public void complexGraphCannotBeFlattenedBySimpleView() {
        NativePlan p = plan();
        ScenarioPlan.append(p, "GOAL");
        Map<String, Object> g = ScenarioPlan.ensure(p);
        Map<String, Object> node = NativePlan.list(g, "nodes").get(1);
        node.put("timeout-seconds", 5);
        List<Map<String, Object>> before = NativePlan.list(g, "edges");
        assertNull(ScenarioPlan.ordered(p));
        assertThrows(IllegalArgumentException.class, () -> ScenarioPlan.append(p, "DELAY"));
        assertSame(before, g.get("edges"));
        assertEquals(1, p.stages().size());
    }
}
