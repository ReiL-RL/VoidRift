package me.reil.voidrift.graph;

import java.util.*;

/** One run per player or team; no scheduler or world state is retained after its owner ends. */
public final class GraphRun {
    public interface Host {
        boolean goalsMet(ScenarioGraph.Node node, long startedAt);

        boolean condition(ScenarioGraph.Node node);

        void entered(ScenarioGraph.Node node);

        void finished(boolean success);

        default void action(ScenarioGraph.Node node) {
            throw new IllegalStateException("No executor for " + node.type);
        }

        default void error(ScenarioGraph.Node node, RuntimeException error) {}
    }

    private final ScenarioGraph graph;
    private final LinkedHashMap<String, Long> active = new LinkedHashMap<>();
    private final Set<String> done = new HashSet<>(), arrivals = new HashSet<>();
    private final Map<String, Object> variables = new LinkedHashMap<>();

    public Map<String, Object> variables() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(variables));
    }

    public Set<String> completed() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(done));
    }

    private boolean started, finished;
    private boolean advancing;

    public GraphRun(ScenarioGraph graph) {
        this.graph = Objects.requireNonNull(graph);
        variables.putAll(graph.initialVariables);
    }

    public boolean finished() {
        return finished;
    }

    public Set<String> active() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(active.keySet()));
    }

    public long startedAt(String id) {
        return active.getOrDefault(id, 0L);
    }

    public void cancel() {
        finished = true;
        active.clear();
        arrivals.clear();
        done.clear();
    }

    public void advance(long now, Host host) {
        if (finished || advancing) return;
        advancing = true;
        try {
            if (!started) {
                started = true;
                enter(graph.start, now, host);
            }
            Map<String, Boolean> checked = new HashMap<>();
            // A validated DAG can finish at most once per node; still bound work defensively.
            for (int budget = 0; budget <= graph.nodes.size() && !finished; budget++) {
                boolean changed = false;
                for (String id : new ArrayList<>(active.keySet())) {
                    if (finished) break;
                    if (!active.containsKey(id)) continue;
                    ScenarioGraph.Node node = graph.nodes.get(id);
                    long since = active.get(id);
                    String port = "next";
                    switch (node.type) {
                        case "GOAL":
                            if (node.timeout > 0 && now - since >= node.timeout * 1000L)
                                port = "timeout";
                            else if (!host.goalsMet(node, since)) continue;
                            break;
                        case "DELAY":
                            if (now - since < node.seconds * 1000L) continue;
                            break;
                        case "CONDITION":
                            port =
                                    checked.computeIfAbsent(id, k -> host.condition(node))
                                            ? "yes"
                                            : "no";
                            break;
                        case "WAIT_CONDITION":
                            if (checked.computeIfAbsent(id, k -> host.condition(node))) break;
                            if (node.timeout > 0 && now - since >= node.timeout * 1000L)
                                port = "timeout";
                            else continue;
                            break;
                        case "SPAWN_MOBS":
                        case "REWARD":
                            // An action is attempted once. Unknown/partial external results must
                            // never auto-repeat.
                            try {
                                host.action(node);
                            } catch (RuntimeException error) {
                                done.add(id);
                                finished = true;
                                active.clear();
                                host.error(node, error);
                                host.finished(false);
                            }
                            if (finished) continue;
                            break;
                        case "SET_VARIABLE":
                            try {
                                if (node.variableOperation.equals("REMOVE"))
                                    variables.remove(node.variableKey);
                                else {
                                    if (!variables.containsKey(node.variableKey)
                                            && variables.size() >= 64)
                                        throw new IllegalStateException(
                                                "Достигнут лимит 64 переменных");
                                    Object value = node.variableValue;
                                    if (node.variableOperation.equals("ADD")) {
                                        Object old = variables.getOrDefault(node.variableKey, 0);
                                        if (!(old instanceof Number))
                                            throw new IllegalStateException(
                                                    "Переменная не является числом: "
                                                            + node.variableKey);
                                        double sum =
                                                ((Number) old).doubleValue()
                                                        + ((Number) value).doubleValue();
                                        if (!Double.isFinite(sum) || Math.abs(sum) > 1e12)
                                            throw new IllegalStateException(
                                                    "Переполнение переменной: " + node.variableKey);
                                        value = sum;
                                    }
                                    variables.put(node.variableKey, value);
                                }
                            } catch (RuntimeException error) {
                                done.add(id);
                                finished = true;
                                active.clear();
                                host.error(node, error);
                                host.finished(false);
                            }
                            if (finished) continue;
                            break;
                        case "MERGE":
                            if (node.join.equals("ALL")) {
                                boolean all = true;
                                for (ScenarioGraph.Edge edge : graph.in(id))
                                    if (!arrivals.contains(edge.key)) all = false;
                                if (!all) continue;
                            }
                            break;
                        case "SUCCESS":
                        case "FAILURE":
                            finished = true;
                            active.clear();
                            host.finished(node.type.equals("SUCCESS"));
                            continue;
                        default:
                            break;
                    }
                    active.remove(id);
                    done.add(id);
                    changed = true;
                    for (ScenarioGraph.Edge edge : graph.out(id))
                        if (edge.port.equals(port)) {
                            arrivals.add(edge.key);
                            enter(edge.to, now, host);
                        }
                }
                if (!changed) break;
            }
        } finally {
            advancing = false;
        }
    }

    private void enter(String id, long now, Host host) {
        if (finished || done.contains(id) || active.containsKey(id)) return;
        if (graph.nodes.get(id).join.equals("ALL"))
            for (ScenarioGraph.Edge edge : graph.in(id)) if (!arrivals.contains(edge.key)) return;
        active.put(id, now);
        host.entered(graph.nodes.get(id));
    }
}
