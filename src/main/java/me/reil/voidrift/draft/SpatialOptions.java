package me.reil.voidrift.draft;

import me.reil.voidrift.loot.ChestProfile;

import java.util.*;

/** Additional locations are symbolic until the in-game binding step. */
public final class SpatialOptions {
    public static final List<String> PORTAL_TEXT =
            Arrays.asList("particle", "preview-title", "preview-subtitle", "preview-sound");

    private SpatialOptions() {}

    public static void validate(Map<String, Object> options) {
        for (String key : Arrays.asList("entry-portal", "exit-portal"))
            if (options.containsKey(key)) portalFields(asMap(options.get(key)), false);
        Set<String> ids = new HashSet<>();
        for (Map<String, Object> p : list(options, "portals", 16)) {
            String id = id(p);
            if (!ids.add(id)) fail("Повтор ID портала");
            String type = String.valueOf(p.getOrDefault("type", "ENTRY"));
            if (!Arrays.asList("ENTRY", "EXIT", "INTERMEDIATE", "DYNAMIC").contains(type))
                fail("Неизвестный тип портала");
            ChestProfile.integer(
                    p.getOrDefault("positions", 1),
                    1,
                    type.equals("DYNAMIC") ? 16 : 1,
                    "Число позиций портала");
            String dest = String.valueOf(p.getOrDefault("destination", "ARRIVAL"));
            if (!Arrays.asList("ARRIVAL", "RETURN", "POINT").contains(dest))
                fail("Место назначения портала: прибытие, возврат или точка");
            portalFields(p, true);
        }
        ids.clear();
        for (Map<String, Object> p : list(options, "control-points", 16)) {
            if (id(p).equals("main") || !ids.add(id(p)))
                fail("ID точки main зарезервирован, остальные должны быть уникальными");
            ChestProfile.number(p.getOrDefault("radius", 4), 1, 256, "Радиус точки удержания");
        }
    }

    private static void portalFields(Map<String, Object> p, boolean custom) {
        Set<String> allowed = new HashSet<>(PORTAL_TEXT);
        allowed.addAll(
                Arrays.asList(
                        "trigger-radius",
                        "preview-seconds",
                        "preview-sound-volume",
                        "preview-sound-pitch"));
        if (custom) allowed.addAll(Arrays.asList("id", "type", "positions", "destination"));
        for (String key : p.keySet())
            if (!allowed.contains(key)) fail("Неизвестный параметр портала: " + key);
        for (String key : PORTAL_TEXT)
            if (p.containsKey(key)
                    && (!(p.get(key) instanceof String) || ((String) p.get(key)).length() > 1024))
                fail("Текст портала: до 1024 символов");
        if (p.containsKey("trigger-radius"))
            ChestProfile.number(p.get("trigger-radius"), 0.25, 32, "Радиус портала");
        if (p.containsKey("preview-seconds"))
            ChestProfile.integer(p.get("preview-seconds"), 0, 3600, "Предпросмотр портала");
        for (String key : Arrays.asList("preview-sound-volume", "preview-sound-pitch"))
            if (p.containsKey(key))
                ChestProfile.number(p.get(key), 0, key.endsWith("pitch") ? 2 : 10, key);
    }

    public static List<Map<String, Object>> list(Map<String, Object> options, String key, int max) {
        Object raw = options.getOrDefault(key, Collections.emptyList());
        if (!(raw instanceof List) || ((List<?>) raw).size() > max)
            throw new IllegalArgumentException(key + ": список до " + max);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Object value : (List<?>) raw) list.add(asMap(value));
        return list;
    }

    private static Map<String, Object> asMap(Object raw) {
        if (!(raw instanceof Map)) throw new IllegalArgumentException("Ожидается раздел настроек");
        return DraftSpec.map((Map<?, ?>) raw);
    }

    private static String id(Map<String, Object> value) {
        String id = String.valueOf(value.getOrDefault("id", ""));
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,31}"))
            fail("ID точки: 1–32 строчных латинских символа, цифры, _ и -");
        return id;
    }

    public static String portalPoint(Map<String, Object> p, int index) {
        return (Arrays.asList("ENTRY", "DYNAMIC").contains(p.getOrDefault("type", "ENTRY"))
                        ? "entry_custom_"
                        : "portal_")
                + id(p)
                + "_"
                + index;
    }

    public static String destinationPoint(Map<String, Object> p) {
        return ("EXIT".equals(p.get("type")) ? "entry_destination_" : "destination_") + id(p);
    }

    public static Map<String, String> points(
            Map<String, Object> options, List<Map<String, Object>> mobs) {
        Map<String, String> points = new LinkedHashMap<>();
        Set<String> spawnKeys = new HashSet<>();
        for (Map<String, Object> mob : mobs) {
            int count =
                    ChestProfile.integer(
                            mob.getOrDefault("extra-spawns", 0),
                            0,
                            8,
                            "Дополнительные спавны моба");
            String main = "mob_" + SpawnGroups.key(mob);
            if (!spawnKeys.add(main.toLowerCase(Locale.ROOT)))
                fail("Имена позиций разных групп совпадают. Измени ID группы.");
            for (int i = 1; i <= count; i++) {
                if (!spawnKeys.add((main + "_extra_" + i).toLowerCase(Locale.ROOT)))
                    fail("Имена позиций разных групп совпадают. Измени ID группы.");
                points.put(
                        "mob_" + SpawnGroups.key(mob) + "_extra_" + i,
                        SpawnGroups.label(mob) + " — точка " + (i + 1) + " из " + (count + 1));
            }
        }
        for (Map<String, Object> p : list(options, "control-points", 16))
            points.put("control_" + id(p), "Точка удержания: " + id(p));
        for (Map<String, Object> p : list(options, "portals", 16)) {
            int count = ((Number) p.getOrDefault("positions", 1)).intValue();
            for (int i = 1; i <= count; i++)
                points.put(portalPoint(p, i), "Портал " + id(p) + " · позиция " + i);
            if ("POINT".equals(p.get("destination")))
                points.put(destinationPoint(p), "Назначение портала " + id(p));
        }
        return points;
    }

    private static void fail(String text) {
        throw new IllegalArgumentException(text);
    }
}
