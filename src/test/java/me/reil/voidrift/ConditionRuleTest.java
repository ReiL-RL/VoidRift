package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.graph.ConditionRule;

import org.junit.Test;

import java.util.*;

public class ConditionRuleTest {
    @Test
    public void groupedConditionsCombineNumericAndPermissionChecks() {
        Map<String, Object> rule =
                ScenarioGraphTest.map(
                        "operator",
                        "ALL",
                        "rules",
                        Arrays.asList(
                                ScenarioGraphTest.map(
                                        "fact", "score", "compare", "GTE", "value", 10),
                                ScenarioGraphTest.map(
                                        "operator",
                                        "NOT",
                                        "rules",
                                        Collections.singletonList(
                                                ScenarioGraphTest.map(
                                                        "fact",
                                                        "permission",
                                                        "key",
                                                        "event.blocked",
                                                        "value",
                                                        true)))));
        ConditionRule predicate = ConditionRule.read(rule);
        assertTrue(predicate.test((fact, key) -> fact.equals("score") ? 12 : false, () -> 0));
        assertFalse(predicate.test((fact, key) -> fact.equals("score") ? 9 : false, () -> 0));
        assertFalse(predicate.test((fact, key) -> fact.equals("score") ? 12 : true, () -> 0));
    }

    @Test
    public void missingFactsDoNotPassNegativeChecksAndChanceEndpointsAreExact() {
        assertFalse(
                ConditionRule.read(
                                ScenarioGraphTest.map(
                                        "fact",
                                        "variable",
                                        "key",
                                        "quest.key",
                                        "compare",
                                        "NE",
                                        "value",
                                        1))
                        .test((f, k) -> null, () -> 0));
        assertFalse(ConditionRule.legacy("CHANCE", 0).test((f, k) -> null, () -> 0));
        assertTrue(ConditionRule.legacy("CHANCE", 100).test((f, k) -> null, () -> 1));
    }

    @Test
    public void malformedRulesAndUnboundedTreesFailBeforeExecution() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        ConditionRule.read(
                                ScenarioGraphTest.map(
                                        "fact", "variable", "key", "x.__proto__.y", "value", 1)));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        ConditionRule.read(
                                ScenarioGraphTest.map(
                                        "fact", "score", "compare", "GT", "value", "ten")));
        Object leaf = ScenarioGraphTest.map("fact", "score", "value", 1);
        for (int i = 0; i < 7; i++)
            leaf =
                    ScenarioGraphTest.map(
                            "operator", "NOT", "rules", Collections.singletonList(leaf));
        Object deep = leaf;
        assertThrows(IllegalArgumentException.class, () -> ConditionRule.read(deep));
    }
}
