package me.reil.voidrift.config;

import me.reil.voidrift.event.EventType;
import me.reil.voidrift.objective.*;

import org.bukkit.configuration.ConfigurationSection;

import java.time.*;
import java.util.*;

/** Validate before replacing a running configuration. Never turn a typo into another game. */
public final class EventSchema {
    private EventSchema() {}

    public static void validate(ConfigurationSection events) {
        LegacyScenarios.adaptEvents(events);
        if (events == null)
            throw new IllegalArgumentException("events.yml: expected events: mapping");
        List<String> errors = new ArrayList<>();
        for (String id : events.getKeys(false)) {
            try {
                validateOne(id, events.getConfigurationSection(id));
            } catch (RuntimeException e) {
                errors.add("events." + id + ": " + e.getMessage());
            }
        }
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("\n", errors));
    }

    private static void validateOne(String id, ConfigurationSection s) {
        if (!id.matches("[A-Za-z0-9_-]{1,64}")) fail("ID: use letters, numbers, _ or -");
        if (s == null) fail("expected mapping");
        EventOptions.validate(s);
        enumValue(EventType.class, s.getString("type", "WAVE_SURVIVAL"), "type");
        if (s.contains("mechanics") && !s.isConfigurationSection("mechanics"))
            fail("mechanics: expected mapping");
        me.reil.voidrift.event.EventMechanics mechanics =
                me.reil.voidrift.event.EventMechanics.load(s.getConfigurationSection("mechanics"));
        if ("GLOBAL".equalsIgnoreCase(s.getString("scope", "ARENA")) && mechanics.spatialOverride())
            fail("GLOBAL does not support arena spawning, PvP or control modules");
        choice(s.getString("scope", "ARENA"), "scope", "ARENA", "GLOBAL");
        choice(s.getString("participation", "MANUAL"), "participation", "MANUAL", "AUTO");
        if (s.contains("worlds")) {
            if (!(s.get("worlds") instanceof List)) fail("worlds: expected world names list");
            for (Object world : s.getList("worlds"))
                if (!(world instanceof String) || ((String) world).trim().isEmpty())
                    fail("worlds: expected nonempty world names");
        }
        if ("GLOBAL".equalsIgnoreCase(s.getString("scope", "ARENA"))) {
            choice(
                    s.getString("type", "CUSTOM"),
                    "GLOBAL type",
                    "CUSTOM",
                    "TIMED_CHALLENGE",
                    "RESOURCE_RACE");
            if (s.getBoolean("exit-opens-on-complete", false))
                fail("GLOBAL events do not have an exit portal");
            if (s.getBoolean("exit-required", false))
                fail("GLOBAL events do not require exit portals");
        }
        positive(s, "duration-seconds", 300, 604800);
        if (s.contains("control.radius")) {
            double radius = s.getDouble("control.radius", Double.NaN);
            if (!Double.isFinite(radius) || radius < 1 || radius > 256)
                fail("control.radius must be in 1..256");
        }
        positive(s, "max-players", 10, 1000);
        if (s.getInt("min-players", 1) < 1
                || s.getInt("min-players", 1) > s.getInt("max-players", 10))
            fail("min-players must be in 1..max-players");
        choice(s.getString("complete-on", "ANY"), "complete-on", "ALL", "ANY");
        choice(s.getString("finish-mode", "OBJECTIVE"), "finish-mode", "OBJECTIVE", "TIMER");
        choice(s.getString("winner-mode", "COMPLETERS"), "winner-mode", "COMPLETERS", "TOP_SCORE");
        choice(s.getString("quest-progress", "TEAM"), "quest-progress", "TEAM", "PLAYER");
        if (s.getString("winner-mode", "COMPLETERS").equalsIgnoreCase("TOP_SCORE")
                && !s.getString("finish-mode", "OBJECTIVE").equalsIgnoreCase("TIMER"))
            fail("TOP_SCORE requires finish-mode: TIMER");
        if (s.getBoolean("exit-opens-on-complete", false)
                && s.getString("type", "").equalsIgnoreCase("EXTRACTION"))
            fail(
                    "EXTRACTION requires exit-opens-on-complete: false; otherwise the exit goal"
                            + " locks its own portal");
        String schedule = s.getString("schedule", "INTERVAL").toUpperCase(Locale.ROOT);
        choice(
                schedule,
                "schedule",
                "INTERVAL",
                "RANDOM_INTERVAL",
                "RANDOM_POOL",
                "RANDOM",
                "DAILY",
                "WEEKLY",
                "MANUAL");
        if (schedule.equals("DAILY") || schedule.equals("WEEKLY")) {
            String time = s.getString("schedule-time", "");
            if (!time.matches("\\d{2}:\\d{2}")) fail("schedule-time: expected HH:mm");
            LocalTime.parse(time);
            if (schedule.equals("WEEKLY"))
                enumValue(DayOfWeek.class, s.getString("schedule-day", ""), "schedule-day");
        }
        if (schedule.equals("INTERVAL")) positive(s, "interval-seconds", 1800, 31536000);
        if (schedule.equals("RANDOM_POOL")) {
            positive(s, "random-pool.weight", 1, 10000);
            positive(s, "random-pool.cooldown-seconds", 3600, 31536000);
            positive(s, "random-pool.min-online", 1, 1000);
        }
        if (schedule.equals("RANDOM") || schedule.equals("RANDOM_INTERVAL")) {
            long min =
                    s.getLong(
                            "random-interval-min-seconds",
                            s.getLong("random-interval.min-seconds", 1800));
            long max =
                    s.getLong(
                            "random-interval-max-seconds",
                            s.getLong("random-interval.max-seconds", 1800));
            if (min < 30 || max < min || max > 31536000)
                fail("random interval: expected 30 <= min <= max <= 31536000");
        }
        for (String key : Arrays.asList("enabled", "exit-required", "exit-opens-on-complete"))
            if (s.contains(key) && !s.isBoolean(key)) fail(key + ": expected true/false");
        for (String key : Arrays.asList("rewards.money", "rewards.island-xp"))
            if (!Double.isFinite(s.getDouble(key)) || s.getDouble(key) < 0)
                fail(key + ": expected nonnegative number");
        List<?> objectives = list(s, "objectives");
        List<?> chain = list(s, "quest-chain");
        new me.reil.voidrift.event.EventAdmission(
                me.reil.voidrift.draft.DraftSpec.plain(s.get("admission")));
        boolean scenarioRule = false;
        if (s.contains("graph") && s.getBoolean("graph.enabled", true)) {
            if (s.getString("type", "").equalsIgnoreCase("ISLAND_WAR"))
                fail("Граф не применяется к войне островов");
            me.reil.voidrift.graph.ScenarioGraph graph =
                    new me.reil.voidrift.graph.ScenarioGraph(
                            me.reil.voidrift.draft.DraftSpec.plain(s.get("graph")), chain);
            scenarioRule =
                    graph.nodes.values().stream()
                            .anyMatch(
                                    node ->
                                            !Arrays.asList(
                                                            "START",
                                                            "SUCCESS",
                                                            "FAILURE",
                                                            "PARALLEL",
                                                            "MERGE")
                                                    .contains(node.type));
            me.reil.voidrift.loot.ChestCatalog catalog =
                    new me.reil.voidrift.loot.ChestCatalog(
                            me.reil.voidrift.draft.DraftSpec.plain(
                                    s.getConfigurationSection("chest-types")));
            for (me.reil.voidrift.graph.ScenarioGraph.Node node : graph.nodes.values())
                if (node.reward != null) catalog.validatePool(node.reward.types);
        }
        validateObjectives(objectives, "objectives");
        if ("GLOBAL".equalsIgnoreCase(s.getString("scope", "ARENA"))) {
            validateGlobalObjectives(objectives);
            for (Object raw : chain)
                if (raw instanceof Map && ((Map<?, ?>) raw).get("objectives") instanceof List)
                    validateGlobalObjectives((List<?>) ((Map<?, ?>) raw).get("objectives"));
        }
        if (!objectives.isEmpty() && !chain.isEmpty())
            fail("choose objectives OR quest-chain; root objectives are ignored by a chain");
        int stageIndex = 0;
        for (Object raw : chain) {
            if (!(raw instanceof Map)) fail("quest-chain: expected stage mappings");
            Map<?, ?> stage = (Map<?, ?>) raw;
            if (stage.containsKey("complete-on"))
                choice(String.valueOf(stage.get("complete-on")), "stage.complete-on", "ALL", "ANY");
            Object value = stage.get("objectives");
            if (!(value instanceof List) || ((List<?>) value).isEmpty())
                fail("quest-chain[" + stageIndex + "].objectives is empty");
            validateObjectives((List<?>) value, "quest-chain[" + stageIndex++ + "].objectives");
        }
        if (objectives.isEmpty()
                && chain.isEmpty()
                && !scenarioRule
                && !s.getString("type", "").equalsIgnoreCase("ISLAND_WAR")
                && !s.getString("winner-mode", "COMPLETERS").equalsIgnoreCase("TOP_SCORE"))
            fail("no objectives or quest-chain: this event has no completion rule");
    }

    private static void validateGlobalObjectives(List<?> goals) {
        for (Object raw : goals) {
            if (!(raw instanceof Map)) continue;
            String type = String.valueOf(((Map<?, ?>) raw).get("type")).toUpperCase(Locale.ROOT);
            if (Arrays.asList(
                            "KILL_BOSS",
                            "KILL_ELITE",
                            "LAST_HIT_BOSS",
                            "SPEED_KILL",
                            "USE_PORTAL",
                            "ENTER_ZONE",
                            "CLEAR_WAVES",
                            "REACH_WAVE",
                            "ALL_MOBS_DEAD",
                            "COLLECT_FROM_CHEST",
                            "COLLECT_FROM_MOB")
                    .contains(type)) fail("GLOBAL objective requires an arena: " + type);
        }
    }

    private static List<?> list(ConfigurationSection s, String path) {
        Object raw = s.get(path);
        if (raw == null) return Collections.emptyList();
        if (!(raw instanceof List))
            throw new IllegalArgumentException(path + ": expected YAML list");
        return (List<?>) raw;
    }

    private static void validateObjectives(List<?> list, String path) {
        boolean action = false;
        int i = 0;
        for (Object raw : list) {
            if (!(raw instanceof Map)) fail(path + ": expected objective mapping");
            Objective obj = objective((Map<?, ?>) raw);
            if ((obj.getType() == ObjectiveType.NO_DEATH
                            || obj.getType() == ObjectiveType.ALL_MOBS_DEAD
                            || obj.getType() == ObjectiveType.REACH_LOCATION)
                    && obj.getAmount() != 1)
                fail(path + ": " + obj.getType() + " requires amount: 1");
            if (obj.getType() != ObjectiveType.NO_DEATH
                    && obj.getType() != ObjectiveType.COMPLETE_BEFORE) action = true;
            if ((obj.getType() == ObjectiveType.CUSTOM
                            || obj.getType() == ObjectiveType.REACH_LOCATION)
                    && (obj.getTarget() == null || obj.getTarget().trim().isEmpty()))
                fail(path + "[" + i + "].target is required");
            if (obj.getType() == ObjectiveType.REACH_LOCATION)
                LocationTarget.parse(obj.getTarget());
            i++;
        }
        if (!list.isEmpty() && !action)
            fail(
                    path
                            + ": NO_DEATH/COMPLETE_BEFORE are restrictions; add a goal such as"
                            + " SURVIVE_TIME or KILL_MOBS");
    }

    public static Objective objective(Map<?, ?> raw) {
        for (Object key : raw.keySet())
            if (!Arrays.asList("type", "amount", "target", "boss", "item", "mob", "item-condition")
                    .contains(String.valueOf(key))) fail("unknown objective field: " + key);
        ObjectiveType type =
                enumValue(ObjectiveType.class, String.valueOf(raw.get("type")), "objective.type");
        String number = raw.containsKey("amount") ? String.valueOf(raw.get("amount")) : "1";
        int amount;
        try {
            amount = Integer.parseInt(number);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("objective.amount: expected positive integer");
        }
        if (amount <= 0) fail("objective.amount must be positive");
        Object target = raw.get("target");
        for (String alias : Arrays.asList("boss", "item", "mob"))
            if (target == null) target = raw.get(alias);
        return new Objective(
                type,
                amount,
                target == null || String.valueOf(target).trim().isEmpty()
                        ? null
                        : String.valueOf(target),
                raw.get("item-condition"));
    }

    private static void positive(ConfigurationSection s, String key, int fallback, int max) {
        if (s.contains(key) && !(s.get(key) instanceof Integer) && !(s.get(key) instanceof Long))
            fail(key + ": expected integer");
        long n = s.getLong(key, fallback);
        if (n < 1 || n > max) fail(key + ": expected 1.." + max);
    }

    private static void choice(String raw, String key, String... options) {
        for (String option : options) if (option.equalsIgnoreCase(raw)) return;
        fail(key + ": expected " + String.join(" / ", options));
    }

    private static <T extends Enum<T>> T enumValue(Class<T> cls, String value, String key) {
        try {
            return Enum.valueOf(cls, value.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(key + ": unknown value '" + value + "'");
        }
    }

    private static void fail(String message) {
        throw new IllegalArgumentException(message);
    }
}
