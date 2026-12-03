package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.graph.*;
import me.reil.voidrift.wizard.*;

import org.junit.Test;

import java.util.*;

public class ScenarioSimulationTest {
    @Test
    public void virtualTimeUsesProductionInterpreterAndRewardReceipts() {
        Map<String, Object> d = ScenarioGraphTest.map("id", "demo");
        NativePlan p = new NativePlan(d);
        ScenarioPlan.append(p, "GOAL");
        ScenarioPlan.append(p, "DELAY");
        ScenarioPlan.append(p, "REWARD");
        ScenarioSimulation sim =
                new ScenarioSimulation(new ScenarioGraph(ScenarioPlan.ensure(p), p.stages()));
        assertEquals(Collections.singleton("step_1"), sim.active());
        sim.tick(20);
        assertNull(sim.result());
        sim.completeActiveGoals();
        assertEquals(Collections.singleton("step_2"), sim.active());
        sim.tick(4);
        assertNull(sim.result());
        sim.tick(1);
        assertEquals(Boolean.TRUE, sim.result());
        sim.completeActiveGoals();
        sim.tick(100);
        assertEquals(1, sim.trace().stream().filter(x -> x.contains("Пробная награда")).count());
    }

    @Test
    public void waitingConditionsReevaluateAndVariablesStayIsolated() {
        NativePlan p = new NativePlan(ScenarioGraphTest.map("id", "demo"));
        ScenarioPlan.append(p, "WAIT_CONDITION");
        ScenarioPlan.append(p, "SET_VARIABLE");
        Map<String, Object> wait = ScenarioPlan.ordered(p).get(1);
        wait.put(
                "conditions",
                ScenarioGraphTest.map("fact", "score", "compare", "GTE", "value", 10));
        ScenarioGraph g = new ScenarioGraph(ScenarioPlan.ensure(p), p.stages());
        ScenarioSimulation one = new ScenarioSimulation(g), two = new ScenarioSimulation(g);
        one.fact("score", 10);
        assertEquals(Boolean.TRUE, one.result());
        assertNull(two.result());
        assertEquals(0, one.variables().get("quest.value"));
        assertTrue(two.variables().isEmpty());
    }
}
