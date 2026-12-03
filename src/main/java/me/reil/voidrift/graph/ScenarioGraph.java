package me.reil.voidrift.graph;

import java.util.*;

/**
 * Validated acyclic execution graph. Goal nodes reference stable IDs of the shared stage library.
 */
public final class ScenarioGraph {
    public static final List<String> KINDS =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "START",
                            "GOAL",
                            "DELAY",
                            "CONDITION",
                            "WAIT_CONDITION",
                            "PARALLEL",
                            "MERGE",
                            "MESSAGE",
                            "REWARD",
                            "SPAWN_MOBS",
                            "SET_VARIABLE",
                            "SUCCESS",
                            "FAILURE"));

    public static final class Node {
        public final String id, type, message, condition, join;
        public final int stage, offset, seconds, timeout;
        public final double value;
        public final ConditionRule rules;
        public final StepReward reward;
        public final String spawnGroup, spawnMode, spawnUntil;
        public final int spawnCount;
        public final String variableKey, variableOperation;
        public final Object variableValue;

        Node(Map<?, ?> raw, Map<String, Integer> stages, List<Integer> offsets) {
            id = text(raw, "id", "");
            type = text(raw, "type", "");
            message = text(raw, "message", "");
            condition = text(raw, "condition", "SCORE");
            join =
                    text(
                            raw,
                            type.equals("MERGE") ? "join" : "input-mode",
                            type.equals("MERGE") ? "ALL" : "ANY");
            if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}") || !KINDS.contains(type))
                fail("Граф: неверный ID или тип узла " + id);
            stage = stages.getOrDefault(text(raw, "stage", ""), -1);
            offset = stage < 0 ? 0 : offsets.get(stage);
            seconds = integer(raw, "seconds", 5, 1, 86400);
            timeout = integer(raw, "timeout-seconds", 0, 0, 86400);
            value = number(raw, "value", 1, 0, condition.equals("CHANCE") ? 100 : 1e9);
            rules =
                    raw.containsKey("conditions")
                            ? ConditionRule.read(raw.get("conditions"))
                            : ConditionRule.legacy(condition, value);
            reward = type.equals("REWARD") ? new StepReward(raw.get("reward")) : null;
            spawnGroup = text(raw, "mob-group", "");
            spawnCount = type.equals("SPAWN_MOBS") ? integer(raw, "count", 1, 1, 512) : 1;
            spawnMode = text(raw, "spawn-mode", "ONCE");
            spawnUntil = text(raw, "until-node", "");
            if (type.equals("SPAWN_MOBS") && !Arrays.asList("ONCE", "REFILL").contains(spawnMode))
                fail("Появление: ONCE / REFILL");
            if (type.equals("SPAWN_MOBS") && !spawnGroup.matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}"))
                fail("Появление мобов: выбери группу");
            variableKey = text(raw, "variable-key", "");
            variableOperation = text(raw, "variable-operation", "SET");
            variableValue = raw.containsKey("variable-value") ? raw.get("variable-value") : 0;
            if (type.equals("SET_VARIABLE")) {
                if (!Arrays.asList("SET", "ADD", "REMOVE").contains(variableOperation))
                    fail("Переменная: установить, увеличить или удалить");
                Map<String, Object> rule = new LinkedHashMap<>();
                rule.put("fact", "variable");
                rule.put("key", variableKey);
                rule.put("value", 1);
                ConditionRule.read(rule);
                if (!variableOperation.equals("REMOVE")) {
                    rule.put("value", variableValue);
                    ConditionRule.read(rule);
                    if (variableValue instanceof List)
                        fail("Значение переменной: строка, число или переключатель");
                }
                if (variableOperation.equals("ADD") && !(variableValue instanceof Number))
                    fail("Для увеличения переменной нужно число");
            }
            if (message.length() > 1024) fail("Граф: сообщение до 1024 символов");
            if (type.equals("GOAL") && stage < 0) fail("Граф: выбери существующий этап для " + id);
            if (type.equals("CONDITION")
                    && !Arrays.asList("SCORE", "PARTICIPANTS", "CHANCE").contains(condition))
                fail("Граф: неизвестное условие " + condition);
            if (!Arrays.asList("ALL", "ANY").contains(join)) fail("Граф: объединение ALL / ANY");
        }

        public Set<String> ports() {
            if (type.equals("SUCCESS") || type.equals("FAILURE")) return Collections.emptySet();
            if (type.equals("CONDITION")) return new LinkedHashSet<>(Arrays.asList("yes", "no"));
            if (type.equals("GOAL") && timeout > 0)
                return new LinkedHashSet<>(Arrays.asList("next", "timeout"));
            if (type.equals("WAIT_CONDITION") && timeout > 0)
                return new LinkedHashSet<>(Arrays.asList("next", "timeout"));
            return Collections.singleton("next");
        }
    }

    public static final class Edge {
        public final String from, to, port, key;

        Edge(String from, String to, String port) {
            this.from = from;
            this.to = to;
            this.port = port;
            key = from + ":" + port + ":" + to;
        }
    }

    public final Map<String, Node> nodes;
    public final List<Edge> edges;
    public final String start;
    public final Map<String, Object> initialVariables;
    private final Map<String, List<Edge>> outgoing = new LinkedHashMap<>(),
            incoming = new LinkedHashMap<>();

    public ScenarioGraph(Object raw, List<?> chain) {
        if (!(raw instanceof Map)) throw new IllegalArgumentException("Граф должен быть разделом");
        Map<?, ?> document = (Map<?, ?>) raw;
        if (document.containsKey("enabled") && !(document.get("enabled") instanceof Boolean))
            fail("Граф: enabled — true/false");
        Object variables =
                document.containsKey("variables")
                        ? document.get("variables")
                        : Collections.emptyMap();
        if (!(variables instanceof Map) || ((Map<?, ?>) variables).size() > 64)
            fail("В сценарии допускается до 64 начальных переменных");
        Map<String, Object> initial = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) variables).entrySet()) {
            Map<String, Object> rule = new LinkedHashMap<>();
            rule.put("fact", "variable");
            rule.put("key", String.valueOf(entry.getKey()));
            rule.put("value", entry.getValue());
            ConditionRule.read(rule);
            if (entry.getValue() instanceof List)
                fail("Значение переменной: строка, число или переключатель");
            initial.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        initialVariables = Collections.unmodifiableMap(initial);
        Map<String, Integer> stageIds = new LinkedHashMap<>();
        List<Integer> offsets = new ArrayList<>();
        int offset = 0;
        for (int i = 0; i < chain.size(); i++) {
            Map<?, ?> stage = (Map<?, ?>) chain.get(i);
            String id = text(stage, "graph-id", "");
            if (!id.isEmpty() && stageIds.put(id, i) != null)
                fail("Граф: ID этапов должны быть уникальны");
            offsets.add(offset);
            Object goals = stage.get("objectives");
            if (goals instanceof List) offset += ((List<?>) goals).size();
        }
        Object rawNodes = document.get("nodes"), rawEdges = document.get("edges");
        if (!(rawNodes instanceof List)
                || ((List<?>) rawNodes).isEmpty()
                || ((List<?>) rawNodes).size() > 128
                || !(rawEdges instanceof List)
                || ((List<?>) rawEdges).size() > 256) fail("Граф: 1–128 узлов и до 256 связей");
        Map<String, Node> parsed = new LinkedHashMap<>();
        String entry = null;
        Set<Integer> usedStages = new HashSet<>();
        for (Object value : (List<?>) rawNodes) {
            if (!(value instanceof Map)) fail("Граф: неверный узел");
            Node node = new Node((Map<?, ?>) value, stageIds, offsets);
            if (parsed.put(node.id, node) != null) fail("Граф: повтор ID узла " + node.id);
            if (node.type.equals("START")) {
                if (entry != null) fail("Граф: нужен ровно один старт");
                entry = node.id;
            }
            if (node.type.equals("GOAL") && !usedStages.add(node.stage))
                fail("Граф: один этап нельзя использовать в двух узлах; создай копию этапа");
            outgoing.put(node.id, new ArrayList<>());
            incoming.put(node.id, new ArrayList<>());
        }
        if (entry == null) fail("Граф: добавь старт");
        if (usedStages.size() != chain.size())
            fail("Граф: подключи каждый этап узлом «Выполнить этап» или удали лишний этап.");
        start = entry;
        for (Node node : parsed.values())
            if (node.type.equals("SPAWN_MOBS")
                    && node.spawnMode.equals("REFILL")
                    && (!parsed.containsKey(node.spawnUntil)
                            || !parsed.get(node.spawnUntil).type.equals("GOAL")))
                fail("Пополнение мобов: выбери задание, до завершения которого идёт натиск");
        nodes = Collections.unmodifiableMap(parsed);
        List<Edge> links = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object value : (List<?>) rawEdges) {
            if (!(value instanceof Map)) fail("Граф: неверная связь");
            Map<?, ?> e = (Map<?, ?>) value;
            Edge edge = new Edge(text(e, "from", ""), text(e, "to", ""), text(e, "port", "next"));
            Node from = nodes.get(edge.from), to = nodes.get(edge.to);
            if (from == null
                    || to == null
                    || !from.ports().contains(edge.port)
                    || to.type.equals("START")
                    || !seen.add(edge.key)) fail("Граф: неверная или повторная связь " + edge.key);
            links.add(edge);
            outgoing.get(edge.from).add(edge);
            incoming.get(edge.to).add(edge);
        }
        edges = Collections.unmodifiableList(links);
        for (Node node : nodes.values()) {
            for (String port : node.ports()) {
                int count = 0;
                for (Edge edge : outgoing.get(node.id)) if (edge.port.equals(port)) count++;
                if (count == 0)
                    fail(
                            "Граф: свяжи выход «"
                                    + port
                                    + "» узла "
                                    + node.id
                                    + " хотя бы с одним узлом");
            }
        }
        Set<String> visiting = new HashSet<>(), visited = new LinkedHashSet<>();
        visit(start, visiting, visited);
        if (visited.size() != nodes.size()) fail("Граф: есть узлы без пути от старта");
        for (Node node : nodes.values())
            if (node.type.equals("SPAWN_MOBS")
                    && node.spawnMode.equals("REFILL")
                    && !descendants(node.id, "next").contains(node.spawnUntil))
                fail(
                        "Натиск должен завершаться последующим заданием, доступным из действия"
                                + " появления");
        for (Node fork : nodes.values())
            if (fork.ports().size() == 2) {
                List<String> ports = new ArrayList<>(fork.ports());
                Set<String> left = descendants(fork.id, ports.get(0)),
                        right = descendants(fork.id, ports.get(1));
                for (Node merge : nodes.values())
                    if (merge.join.equals("ALL")) {
                        boolean a = false, b = false;
                        for (Edge edge : incoming.get(merge.id)) {
                            if (edge.from.equals(fork.id)) {
                                a |= edge.port.equals(ports.get(0));
                                b |= edge.port.equals(ports.get(1));
                            } else {
                                a |= left.contains(edge.from) && !right.contains(edge.from);
                                b |= right.contains(edge.from) && !left.contains(edge.from);
                            }
                        }
                        if (a && b)
                            fail(
                                    "Граф: узел "
                                            + merge.id
                                            + " ждёт взаимоисключающие выходы "
                                            + fork.id
                                            + ". Выбери «После любого входа».");
                    }
            }
        boolean success = false;
        for (Node node : nodes.values()) if (node.type.equals("SUCCESS")) success = true;
        if (!success) fail("Граф: нужен выход успеха");
    }

    private void visit(String id, Set<String> visiting, Set<String> visited) {
        if (visiting.contains(id))
            fail("Граф: циклы запрещены; используй ограниченные цели и таймеры");
        if (visited.contains(id)) return;
        visiting.add(id);
        for (Edge edge : outgoing.get(id)) visit(edge.to, visiting, visited);
        visiting.remove(id);
        visited.add(id);
    }

    private Set<String> descendants(String id, String port) {
        Set<String> result = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        for (Edge edge : outgoing.get(id)) if (edge.port.equals(port)) queue.add(edge.to);
        while (!queue.isEmpty()) {
            String next = queue.remove();
            if (!result.add(next)) continue;
            for (Edge edge : outgoing.get(next)) queue.add(edge.to);
        }
        return result;
    }

    public List<Edge> out(String id) {
        return Collections.unmodifiableList(outgoing.get(id));
    }

    public List<Edge> in(String id) {
        return Collections.unmodifiableList(incoming.get(id));
    }

    private static String text(Map<?, ?> m, String key, String fallback) {
        Object v = m.get(key);
        return v == null ? fallback : String.valueOf(v);
    }

    private static double number(Map<?, ?> m, String key, double fallback, double min, double max) {
        Object v = m.get(key);
        if (v == null) return fallback;
        if (!(v instanceof Number)) throw new IllegalArgumentException("Граф: " + key + " — число");
        double n = ((Number) v).doubleValue();
        if (!Double.isFinite(n) || n < min || n > max)
            fail("Граф: " + key + " от " + min + " до " + max);
        return n;
    }

    private static int integer(Map<?, ?> m, String key, int fallback, int min, int max) {
        double n = number(m, key, fallback, min, max);
        if (n != Math.rint(n)) fail("Граф: " + key + " — целое");
        return (int) n;
    }

    private static void fail(String error) {
        throw new IllegalArgumentException(error);
    }
}
