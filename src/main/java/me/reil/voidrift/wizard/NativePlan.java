package me.reil.voidrift.wizard;

import me.reil.voidrift.draft.DraftSpec;

import java.util.*;

/** Editable, possibly unfinished rules. Only a validated portable copy reaches DraftRepository. */
public final class NativePlan {
    public Map<String, Object> data;

    public NativePlan(Map<?, ?> data) {
        this.data = DraftSpec.map(data);
        defaults();
    }

    private static void defaults(Map<String, Object> map, Object... values) {
        for (int i = 0; i < values.length; i += 2)
            map.putIfAbsent((String) values[i], values[i + 1]);
    }

    private void defaults() {
        Map<String, Object> e = event();
        defaults(
                e,
                "scope",
                "UNSET",
                "type",
                "CUSTOM",
                "duration-seconds",
                600,
                "min-players",
                1,
                "max-players",
                10,
                "quest-progress",
                "PLAYER",
                "finish-mode",
                "OBJECTIVE",
                "winner-mode",
                "COMPLETERS",
                "schedule",
                "MANUAL",
                "interval-seconds",
                1800,
                "random-interval-min-seconds",
                1800,
                "random-interval-max-seconds",
                3600,
                "schedule-time",
                "19:00",
                "schedule-day",
                "SATURDAY",
                "worlds",
                new ArrayList<>(),
                "exit-required",
                arena(),
                "exit-opens-on-complete",
                false,
                "participation",
                "MANUAL");
        defaults(map(e, "rewards"), "money", 0, "commands", new ArrayList<>());
        defaults(
                map(e, "mechanics"),
                "mob-spawning",
                "INHERIT",
                "resources",
                "RESOURCE_RACE".equals(e.get("type")),
                "pvp",
                "PVP_ARENA".equals(e.get("type")),
                "control",
                Arrays.asList("CAPTURE_POINT", "KING_OF_THE_HILL").contains(e.get("type")));
        defaults(map(e, "resource-race"), "default-block-score", 1, "default-item-score", 1);
        defaults(map(e, "pvp"), "kill-score", 1, "death-penalty", 0);
        defaults(
                map(e, "control"),
                "radius",
                4,
                "score-per-second",
                1,
                "max-scoring-players",
                1,
                "contested-stops-scoring",
                false);
        defaults(map(e, "random-pool"), "weight", 1, "cooldown-seconds", 3600, "min-online", 1);
        Map<String, Object> boss = map(data, "boss");
        defaults(
                boss,
                "enabled",
                false,
                "mode",
                "CHEST",
                "access",
                "PERSONAL",
                "recipients",
                "CONTRIBUTORS",
                "top-count",
                1,
                "min-damage-percent",
                1,
                "rolls",
                2,
                "table",
                new ArrayList<>());
        defaults(map(boss, "rewards"), "money", 0, "commands", new ArrayList<>());
        defaults(
                boss,
                "roll-mode",
                "WEIGHTED",
                "location-mode",
                "DEATH",
                "drop-access",
                "PUBLIC",
                "drop-location",
                "DEATH",
                "overflow-location",
                "PLAYER");
        map(data, "chest-types");
        defaults(
                map(data, "chests"),
                "enabled",
                Arrays.asList("LOOT_HUNT", "EXTRACTION").contains(e.get("type")),
                "mode",
                "STATIC",
                "access",
                "SHARED",
                "rolls",
                1);
        defaults(map(data, "chests"), "count", 3, "roll-mode", "WEIGHTED");
        list(data, "mobs");
        list(data, "loot");
        defaults(
                map(data, "arena-settings"),
                "max-mobs",
                20,
                "scale",
                0,
                "interval",
                2,
                "initial-min",
                6,
                "initial-max",
                14,
                "cycle-min",
                2,
                "cycle-max",
                7,
                "boss-count",
                0,
                "boss-on-start",
                true,
                "minions-initial-min",
                5,
                "minions-initial-max",
                12,
                "minions-cycle-min",
                1,
                "minions-cycle-max",
                6);
    }

    public static Map<String, Object> copy(Map<?, ?> data) {
        return DraftSpec.map(data);
    }

    /** Runtime AUTO used fractional chances; portable editor tables use explicit percentages. */
    public static void runtimeLoot(
            Map<String, Object> settings, List<Map<String, Object>> rows, boolean boss) {
        settings.putIfAbsent("enabled", true);
        settings.putIfAbsent("access", "SHARED");
        if (boss) {
            String delivery = String.valueOf(settings.getOrDefault("mode", "CHEST"));
            if (Arrays.asList("TOP_DAMAGE", "KILLER").contains(delivery)) {
                settings.putIfAbsent("recipients", delivery);
                settings.put("mode", "INVENTORY");
            }
            settings.putIfAbsent("recipients", "PARTICIPANTS");
            settings.putIfAbsent("min-damage-percent", 0);
        } else settings.putIfAbsent("mode", "DYNAMIC");
        String old = String.valueOf(settings.getOrDefault("roll-mode", "AUTO"));
        boolean legacy = old.equals("AUTO"), weighted = old.equals("WEIGHTED");
        if (legacy)
            for (Map<String, Object> row : rows)
                if (row.get("weight") instanceof Number
                        && ((Number) row.get("weight")).doubleValue() > 0) weighted = true;
        settings.put("roll-mode", weighted ? "WEIGHTED" : "CHANCE");
        if (!settings.containsKey("rolls")) {
            settings.putIfAbsent("min-rolls", boss ? 2 : 1);
            settings.putIfAbsent("max-rolls", boss ? 4 : 3);
        }
        for (Map<String, Object> row : rows) {
            row.putIfAbsent("amount", 1);
            if (legacy && !weighted) {
                double chance =
                        row.get("chance") instanceof Number
                                ? ((Number) row.get("chance")).doubleValue()
                                : 1;
                row.put("chance", Math.max(0, Math.min(1, chance)) * 100);
            }
            row.putIfAbsent("weight", legacy && weighted ? 0 : 1);
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Map<String, Object> root, String key) {
        Object value = root.get(key);
        if (!(value instanceof Map)) {
            value = new LinkedHashMap<String, Object>();
            root.put(key, value);
        }
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> list(Map<String, Object> root, String key) {
        Object value = root.get(key);
        if (!(value instanceof List)) {
            value = new ArrayList<Map<String, Object>>();
            root.put(key, value);
        }
        return (List<Map<String, Object>>) value;
    }

    public String id() {
        return String.valueOf(data.get("id"));
    }

    public Map<String, Object> event() {
        return map(data, "event");
    }

    public List<Map<String, Object>> stages() {
        return list(event(), "quest-chain");
    }

    public boolean arena() {
        return "ARENA".equals(event().get("scope")) && !"ISLAND_WAR".equals(event().get("type"));
    }

    public void scope(String value) {
        if (!Arrays.asList("ARENA", "GLOBAL").contains(value))
            throw new IllegalArgumentException("Выбери арену или обычные миры.");
        event().put("scope", value);
        event().put("participation", value.equals("GLOBAL") ? "AUTO" : "MANUAL");
        event().put("exit-required", value.equals("ARENA"));
        event().put("exit-opens-on-complete", false);
        if (value.equals("GLOBAL")
                && !Arrays.asList("CUSTOM", "TIMED_CHALLENGE", "RESOURCE_RACE")
                        .contains(event().get("type"))) event().put("type", "CUSTOM");
    }

    public void type(String value) {
        if ("ISLAND_WAR".equals(value)
                || "GLOBAL".equals(event().get("scope"))
                        && !Arrays.asList("CUSTOM", "TIMED_CHALLENGE", "RESOURCE_RACE")
                                .contains(value)) scope("ARENA");
        event().put("type", value);
        Map<String, Object> mechanics = map(event(), "mechanics");
        if (Arrays.asList("WAVE_SURVIVAL", "BOSS_FIGHT", "BOSS_RUSH", "DUNGEON_RUN")
                .contains(value)) mechanics.put("mob-spawning", "INHERIT");
        if (value.equals("RESOURCE_RACE")) mechanics.put("resources", true);
        if (value.equals("PVP_ARENA")) mechanics.put("pvp", true);
        if (Arrays.asList("CAPTURE_POINT", "KING_OF_THE_HILL").contains(value))
            mechanics.put("control", true);
    }

    public Map<String, Object> portable() {
        Map<String, Object> result = copy(data),
                event = map(result, "event"),
                boss = map(result, "boss");
        if (!Arrays.asList("ARENA", "GLOBAL").contains(event.get("scope")))
            throw new IllegalArgumentException("Основное → выбери место проведения.");
        if (String.valueOf(event.getOrDefault("display-name", "")).trim().isEmpty())
            throw new IllegalArgumentException("Основное → укажи название события для игроков.");
        map(event, "rewards").remove("island-xp");
        map(boss, "rewards").remove("island-xp");
        for (Map<String, Object> stage : list(event, "quest-chain"))
            for (Map<String, Object> goal : list(stage, "objectives")) {
                if (goal.get("item-condition") instanceof Map) {
                    Map<String, Object> condition = map(goal, "item-condition");
                    if ("ANY".equals(condition.get("material"))) condition.remove("material");
                }
            }
        for (String key :
                Arrays.asList(
                        "_scenarioCache",
                        "_arenaType",
                        "_arenaExit",
                        "_placeChosen",
                        "_editorMode",
                        "_previousGraph",
                        "_versions")) result.remove(key);
        if ("GLOBAL".equals(event.get("scope")) || "ISLAND_WAR".equals(event.get("type"))) {
            result.put("mobs", new ArrayList<>());
            result.put("loot", new ArrayList<>());
            boss.put("enabled", false);
            map(result, "chests").put("enabled", false);
            event.put("exit-required", false);
            event.put("exit-opens-on-complete", false);
            Map<String, Object> mechanics = map(event, "mechanics");
            mechanics.put("mob-spawning", "NONE");
            mechanics.put("pvp", false);
            mechanics.put("control", false);
            if ("ISLAND_WAR".equals(event.get("type"))) {
                event.put("quest-chain", new ArrayList<>());
                event.remove("objectives");
                mechanics.put("resources", false);
            }
        }
        boolean scenarioRule =
                event.get("graph") instanceof Map
                        && !Boolean.FALSE.equals(map(event, "graph").get("enabled"))
                        && list(map(event, "graph"), "nodes").stream()
                                .anyMatch(
                                        n ->
                                                !Arrays.asList(
                                                                "START",
                                                                "SUCCESS",
                                                                "FAILURE",
                                                                "PARALLEL",
                                                                "MERGE")
                                                        .contains(n.get("type")));
        if (!"ISLAND_WAR".equals(event.get("type"))
                && list(event, "quest-chain").isEmpty()
                && !scenarioRule)
            throw new IllegalArgumentException("Задачи → добавь первый этап и основную цель.");
        for (Map<String, Object> stage : list(event, "quest-chain"))
            if (list(stage, "objectives").stream()
                    .noneMatch(
                            g ->
                                    !Arrays.asList("NO_DEATH", "COMPLETE_BEFORE")
                                            .contains(String.valueOf(g.get("type")))))
                throw new IllegalArgumentException(
                        "Задачи → добавь основную цель: что сделать. Ограничения времени и смертей"
                                + " сами по себе не являются заданием.");
        return result;
    }

    public DraftSpec validate() {
        return new DraftSpec(portable());
    }
}
