package me.reil.voidrift.wizard;

import java.util.*;

/** Editing operations preserve the executable graph in both views. */
public final class ScenarioPlan {
    private ScenarioPlan() {}

    private static Map<String, Object> values(Object... pairs) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) r.put((String) pairs[i], pairs[i + 1]);
        return r;
    }

    public static final Set<String> SIMPLE =
            new LinkedHashSet<>(
                    Arrays.asList(
                            "GOAL",
                            "DELAY",
                            "MESSAGE",
                            "REWARD",
                            "WAIT_CONDITION",
                            "SET_VARIABLE",
                            "SPAWN_MOBS"));

    public static Map<String, Object> ensure(NativePlan p) {
        Map<String, Object> e = p.event();
        if (e.get("graph") instanceof Map
                && !Boolean.FALSE.equals(NativePlan.map(e, "graph").get("enabled")))
            return NativePlan.map(e, "graph");
        if (e.get("graph") instanceof Map)
            p.data.put("_previousGraph", NativePlan.copy(NativePlan.map(e, "graph")));
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("enabled", true);
        g.put("nodes", new ArrayList<Map<String, Object>>());
        g.put("edges", new ArrayList<Map<String, Object>>());
        e.put("graph", g);
        List<Map<String, Object>> order = NativePlan.list(g, "nodes");
        order.add(new LinkedHashMap<>(values("id", "start", "type", "START")));
        int i = 0;
        for (Map<String, Object> s : p.stages()) {
            s.putIfAbsent("graph-id", "stage_" + UUID.randomUUID());
            order.add(
                    new LinkedHashMap<>(
                            values(
                                    "id",
                                    "goal_" + (++i),
                                    "type",
                                    "GOAL",
                                    "stage",
                                    s.get("graph-id"))));
        }
        order.add(new LinkedHashMap<>(values("id", "success", "type", "SUCCESS")));
        relink(p, new ArrayList<>(order));
        return g;
    }

    public static List<Map<String, Object>> ordered(NativePlan p) {
        Map<String, Object> g = ensure(p);
        List<Map<String, Object>> nodes = NativePlan.list(g, "nodes"),
                edges = NativePlan.list(g, "edges"),
                order = new ArrayList<>();
        Set<Object> seen = new HashSet<>();
        Map<String, Object> cursor =
                nodes.stream().filter(n -> "START".equals(n.get("type"))).findFirst().orElse(null);
        while (cursor != null && seen.add(cursor.get("id"))) {
            order.add(cursor);
            String type = String.valueOf(cursor.get("type"));
            Object id = cursor.get("id");
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> edge : edges)
                if (Objects.equals(id, edge.get("from"))) out.add(edge);
            if (type.equals("SUCCESS"))
                return out.isEmpty() && order.size() == nodes.size() ? order : null;
            if (!type.equals("START") && !SIMPLE.contains(type)
                    || out.size() != 1
                    || !"next".equals(out.get(0).getOrDefault("port", "next"))
                    || ((type.equals("GOAL") || type.equals("WAIT_CONDITION"))
                            && ((Number) cursor.getOrDefault("timeout-seconds", 0)).doubleValue()
                                    > 0)) return null;
            Object next = out.get(0).get("to");
            cursor =
                    nodes.stream()
                            .filter(n -> Objects.equals(next, n.get("id")))
                            .findFirst()
                            .orElse(null);
        }
        return null;
    }

    private static void relink(NativePlan p, List<Map<String, Object>> order) {
        Map<String, Object> g = ensure(p);
        g.put("nodes", new ArrayList<>(order));
        List<Map<String, Object>> edges = new ArrayList<>();
        for (int i = 0; i < order.size() - 1; i++)
            edges.add(
                    new LinkedHashMap<>(
                            values(
                                    "from",
                                    order.get(i).get("id"),
                                    "to",
                                    order.get(i + 1).get("id"),
                                    "port",
                                    "next")));
        g.put("edges", edges);
    }

    public static Map<String, Object> newNode(NativePlan p, String type) {
        Map<String, Object> g = ensure(p);
        List<Map<String, Object>> nodes = NativePlan.list(g, "nodes");
        if (nodes.size() >= 128) throw new IllegalArgumentException("Максимум 128 шагов.");
        Set<Object> ids = new HashSet<>();
        for (Map<String, Object> n : nodes) ids.add(n.get("id"));
        int index = 1;
        while (ids.contains("step_" + index)) index++;
        String id = "step_" + index;
        Map<String, Object> n = new LinkedHashMap<>(values("id", id, "type", type));
        if (type.equals("GOAL")) {
            if (p.stages().size() >= 32) throw new IllegalArgumentException("Максимум 32 задания.");
            Map<String, Object> s = new LinkedHashMap<>();
            String ref = "task_" + UUID.randomUUID();
            s.put("graph-id", ref);
            s.put("message", "Выполни задание.");
            s.put("complete-on", "ALL");
            s.put(
                    "objectives",
                    new ArrayList<>(
                            Arrays.asList(
                                    new LinkedHashMap<>(
                                            values("type", "TRAVEL_DISTANCE", "amount", 10)))));
            p.stages().add(s);
            n.put("stage", ref);
        }
        if (type.equals("DELAY")) n.put("seconds", 5);
        if (type.equals("MERGE")) n.put("join", "ALL");
        if (type.equals("CONDITION") || type.equals("WAIT_CONDITION"))
            n.put("conditions", defaultCondition());
        if (type.equals("SPAWN_MOBS")) {
            n.put("mob-group", "");
            n.put("count", 1);
            n.put("spawn-mode", "ONCE");
        }
        if (type.equals("SET_VARIABLE")) {
            n.put("variable-key", "quest.value");
            n.put("variable-operation", "SET");
            n.put("variable-value", 0);
        }
        if (type.equals("REWARD")) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("delivery", "INVENTORY");
            r.put("recipients", "CURRENT");
            r.put("rolls", 1);
            r.put("roll-mode", "WEIGHTED");
            r.put(
                    "table",
                    new ArrayList<>(
                            Arrays.asList(
                                    new LinkedHashMap<>(
                                            values(
                                                    "material",
                                                    "IRON_INGOT",
                                                    "amount",
                                                    1,
                                                    "weight",
                                                    1,
                                                    "chance",
                                                    100)))));
            r.put("commands", new ArrayList<>());
            n.put("reward", r);
        }
        return n;
    }

    public static Map<String, Object> defaultCondition() {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("operator", "ALL");
        r.put(
                "rules",
                new ArrayList<>(
                        Arrays.asList(
                                new LinkedHashMap<>(
                                        values(
                                                "fact",
                                                "participants",
                                                "compare",
                                                "GTE",
                                                "value",
                                                1)))));
        return r;
    }

    public static void append(NativePlan p, String type) {
        List<Map<String, Object>> order = ordered(p);
        if (order == null || !SIMPLE.contains(type))
            throw new IllegalArgumentException("Для развилок используй схему связей.");
        order.add(order.size() - 1, newNode(p, type));
        relink(p, order);
    }

    public static void move(NativePlan p, Map<String, Object> n, int delta) {
        List<Map<String, Object>> order = ordered(p);
        if (order == null)
            throw new IllegalArgumentException("Порядок сложной схемы задают переходы.");
        int i = order.indexOf(n), to = i + delta;
        if (i > 0 && to > 0 && to < order.size() - 1) {
            Collections.swap(order, i, to);
            relink(p, order);
        }
    }

    public static void remove(NativePlan p, Map<String, Object> n) {
        if (Arrays.asList("START", "SUCCESS").contains(n.get("type")))
            throw new IllegalArgumentException("Старт и итог нельзя удалить.");
        List<Map<String, Object>> order = ordered(p);
        Map<String, Object> g = ensure(p);
        if (order != null) {
            order.remove(n);
            relink(p, order);
        } else {
            NativePlan.list(g, "nodes").remove(n);
            NativePlan.list(g, "edges")
                    .removeIf(
                            edge ->
                                    Objects.equals(edge.get("from"), n.get("id"))
                                            || Objects.equals(edge.get("to"), n.get("id")));
        }
        if ("GOAL".equals(n.get("type")))
            p.stages().removeIf(s -> Objects.equals(s.get("graph-id"), n.get("stage")));
    }
}
