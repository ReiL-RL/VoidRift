package me.reil.voidrift.draft;

import me.reil.voidrift.loot.ChestProfile;
import me.reil.voidrift.modifier.EventModifier;

import java.util.*;

/** Portable arena features that are separate from spawn counts and chest profiles. */
public final class ArenaOptions {
    public static Map<String, Object> read(Object raw) {
        if (raw == null) return new LinkedHashMap<>();
        if (!(raw instanceof Map))
            throw new IllegalArgumentException("Параметры арены должны быть разделом");
        Map<String, Object> result = DraftSpec.map((Map<?, ?>) raw);
        for (String key : result.keySet())
            if (!Arrays.asList(
                            "modifiers",
                            "loot-cleanup-delay-seconds",
                            "entry-portal",
                            "exit-portal",
                            "portals",
                            "control-points")
                    .contains(key))
                throw new IllegalArgumentException("Неизвестный параметр арены: " + key);
        if (result.containsKey("loot-cleanup-delay-seconds"))
            ChestProfile.integer(
                    result.get("loot-cleanup-delay-seconds"), 0, 86400, "Срок уборки сундуков");
        if (result.containsKey("modifiers")) {
            if (!(result.get("modifiers") instanceof Map))
                throw new IllegalArgumentException("Модификаторы должны быть разделом");
            Map<String, Object> m = DraftSpec.map((Map<?, ?>) result.get("modifiers"));
            String mode =
                    String.valueOf(m.getOrDefault("mode", "INHERIT")).toUpperCase(Locale.ROOT);
            switch (mode) {
                case "NONE":
                case "OFF":
                    mode = "DISABLED";
                    break;
                case "STATIC":
                    mode = "FIXED";
                    break;
                case "RANDOMIZED":
                    mode = "RANDOM";
                    break;
                case "DEFAULT":
                    mode = "INHERIT";
            }
            if (!Arrays.asList("INHERIT", "DISABLED", "FIXED", "RANDOM").contains(mode))
                throw new IllegalArgumentException("Выбери режим модификаторов");
            m.put("mode", mode);
            if (!m.containsKey("fixed") && m.containsKey("list")) m.put("fixed", m.get("list"));
            if (m.containsKey("enabled") && !(m.get("enabled") instanceof Boolean))
                throw new IllegalArgumentException("enabled модификаторов: да/нет");
            checkNames(m.get("fixed"));
            checkNames(m.get("list"));
            Object rawRandom = m.get("random");
            if (rawRandom == null && mode.equals("RANDOM")) {
                Map<String, Object> legacy = new LinkedHashMap<>();
                for (String key :
                        Arrays.asList(
                                "chance",
                                "roll-chance",
                                "min-count",
                                "max-count",
                                "allowed",
                                "types")) if (m.containsKey(key)) legacy.put(key, m.get(key));
                if (!legacy.isEmpty()) {
                    rawRandom = legacy;
                    m.put("random", legacy);
                }
            }
            if (rawRandom != null && !(rawRandom instanceof Map))
                throw new IllegalArgumentException("Случайные модификаторы должны быть разделом");
            Map<String, Object> random =
                    rawRandom instanceof Map
                            ? DraftSpec.map((Map<?, ?>) rawRandom)
                            : new LinkedHashMap<>();
            if (!random.containsKey("chance") && random.containsKey("roll-chance"))
                random.put("chance", random.get("roll-chance"));
            if (random.get("types") instanceof List) {
                if (!random.containsKey("allowed")) random.put("allowed", random.get("types"));
                random.remove("types");
            }
            if (random.containsKey("chance"))
                ChestProfile.number(random.get("chance"), 0, 1, "Шанс модификаторов");
            int
                    min =
                            ChestProfile.integer(
                                    random.getOrDefault("min-count", 0),
                                    0,
                                    8,
                                    "Минимум модификаторов"),
                    max =
                            ChestProfile.integer(
                                    random.getOrDefault("max-count", 2),
                                    0,
                                    8,
                                    "Максимум модификаторов");
            if (min > max)
                throw new IllegalArgumentException("Минимум модификаторов больше максимума");
            checkNames(random.get("allowed"));
            Object types = random.get("types");
            if (types != null) {
                if (!(types instanceof Map))
                    throw new IllegalArgumentException("Типы модификаторов должны быть разделом");
                Map<String, Object> canonicalTypes = new LinkedHashMap<>();
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) types).entrySet())
                    canonicalTypes.put(checkName(String.valueOf(entry.getKey())), entry.getValue());
                random.put("types", canonicalTypes);
                types = canonicalTypes;
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) types).entrySet()) {
                    checkName(String.valueOf(entry.getKey()));
                    if (!(entry.getValue() instanceof Map))
                        throw new IllegalArgumentException(
                                "Параметры модификатора должны быть разделом");
                    Map<?, ?> settings = (Map<?, ?>) entry.getValue();
                    if (settings.containsKey("chance"))
                        ChestProfile.number(settings.get("chance"), 0, 1, "Шанс типа модификатора");
                    if (settings.containsKey("enabled")
                            && !(settings.get("enabled") instanceof Boolean))
                        throw new IllegalArgumentException("Тип модификатора: да/нет");
                }
            }
            if (rawRandom != null) m.put("random", random);
            result.put("modifiers", m);
        }
        SpatialOptions.validate(result);
        return result;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void checkNames(Object list) {
        if (list == null) return;
        if (!(list instanceof List) || ((List<?>) list).size() > 8)
            throw new IllegalArgumentException("Выбери до 8 модификаторов");
        ListIterator iterator = ((List) list).listIterator();
        while (iterator.hasNext()) iterator.set(checkName(String.valueOf(iterator.next())));
    }

    private static String checkName(String name) {
        for (EventModifier modifier : EventModifier.values())
            if (modifier.getConfigKey().equalsIgnoreCase(name)
                    || modifier.name().equalsIgnoreCase(name)) return modifier.getConfigKey();
        throw new IllegalArgumentException("Неизвестный модификатор: " + name);
    }
}
