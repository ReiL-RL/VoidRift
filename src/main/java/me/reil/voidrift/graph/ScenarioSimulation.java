package me.reil.voidrift.graph;

import java.util.*;

/**
 * Uses the production interpreter with virtual time and receipts, never Bukkit or reward services.
 */
public final class ScenarioSimulation implements GraphRun.Host {
    private final ScenarioGraph graph;
    private final GraphRun run;
    private final Random random = new Random(1);
    private final Set<String> goals = new HashSet<>();
    private final Map<String, Object> facts = new LinkedHashMap<>();
    private final List<String> trace = new ArrayList<>();
    private long now;
    private Boolean success;
    private final long duration;

    public ScenarioSimulation(ScenarioGraph graph) {
        this(graph, 600);
    }

    public ScenarioSimulation(ScenarioGraph graph, long duration) {
        this.graph = graph;
        this.duration = duration;
        run = new GraphRun(graph);
        facts.put("participants", 1);
        facts.put("score", 0);
        facts.put("health", 20);
        facts.put("level", 0);
        facts.put("world", "world");
        run.advance(now, this);
    }

    public void fact(String key, Object value) {
        facts.put(key, value);
        run.advance(now, this);
    }

    public void tick(long seconds) {
        if (seconds < 0 || seconds > 604800)
            throw new IllegalArgumentException("Перемотка: 0–604800 секунд");
        for (long i = 0; i < seconds && !run.finished(); i++) {
            now += 1000;
            if (now >= duration * 1000) {
                run.cancel();
                success = false;
                record("Общее время события истекло. Наград в пробе нет.");
                break;
            }
            run.advance(now, this);
        }
    }

    public void completeActiveGoals() {
        for (String id : run.active()) if (graph.nodes.get(id).type.equals("GOAL")) goals.add(id);
        run.advance(now, this);
    }

    public long seconds() {
        return now / 1000;
    }

    public Boolean result() {
        return success;
    }

    public Set<String> active() {
        return run.active();
    }

    public List<String> trace() {
        return Collections.unmodifiableList(new ArrayList<>(trace));
    }

    public Map<String, Object> variables() {
        return run.variables();
    }

    public boolean goalsMet(ScenarioGraph.Node node, long since) {
        return goals.contains(node.id);
    }

    public boolean condition(ScenarioGraph.Node node) {
        return node.rules.test(
                (fact, key) ->
                        fact.equals("variable")
                                ? run.variables().get(key)
                                : fact.equals("elapsed")
                                        ? seconds()
                                        : fact.equals("remaining")
                                                ? Math.max(0, duration - seconds())
                                                : fact.equals("permission")
                                                        ? facts.get("permission:" + key)
                                                        : facts.get(fact),
                random::nextDouble);
    }

    public void entered(ScenarioGraph.Node node) {
        record("Вход " + node.id + " · " + node.type);
    }

    public void action(ScenarioGraph.Node node) {
        if (node.type.equals("SPAWN_MOBS")) {
            record(
                    "Пробное появление "
                            + node.spawnGroup
                            + " × "
                            + node.spawnCount
                            + ". Настоящие мобы не создаются.");
            return;
        }
        record(
                "Пробная награда "
                        + node.id
                        + " · "
                        + node.reward.delivery
                        + ". Реальной выдачи нет.");
    }

    public void error(ScenarioGraph.Node node, RuntimeException error) {
        record("Ошибка " + node.id + ": " + error.getMessage());
    }

    public void finished(boolean success) {
        this.success = success;
        record(success ? "Успех. Итоговая награда только показана." : "Провал.");
    }

    private void record(String text) {
        if (trace.size() < 512) trace.add(seconds() + " с · " + text);
    }
}
