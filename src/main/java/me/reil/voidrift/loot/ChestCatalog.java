package me.reil.voidrift.loot;

import java.util.*;

/** A scenario-owned catalog shared by static, random and boss chests. */
public final class ChestCatalog {
    private final Map<String, ChestProfile> types = new LinkedHashMap<>();

    public ChestCatalog(Object raw) {
        if (raw == null) return;
        if (!(raw instanceof Map))
            throw new IllegalArgumentException("chest-types должен быть разделом");
        Map<?, ?> map = (Map<?, ?>) raw;
        if (map.size() > 32)
            throw new IllegalArgumentException("Не больше 32 типов сундуков на сценарий");
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getValue() instanceof Map))
                throw new IllegalArgumentException("Неверный тип сундука: " + entry.getKey());
            String id = String.valueOf(entry.getKey());
            types.put(id, ChestProfile.read(id, (Map<?, ?>) entry.getValue()));
        }
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (ChestProfile profile : types.values()) out.put(profile.id, profile.toMap());
        return out;
    }

    public ChestProfile get(String id) {
        ChestProfile type = types.get(id);
        if (type == null) throw new IllegalArgumentException("Неизвестный тип сундука: " + id);
        return type;
    }

    public boolean empty() {
        return types.isEmpty();
    }

    public void validatePool(Object raw) {
        if (raw == null) return;
        if (!(raw instanceof Map))
            throw new IllegalArgumentException("types: укажи тип сундука и вес выбора");
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) raw).entrySet()) {
            get(String.valueOf(entry.getKey()));
            ChestProfile.integer(entry.getValue(), 1, 10000, "Вес типа сундука");
        }
    }

    public ChestProfile choose(Object raw, Random random) {
        if (!(raw instanceof Map) || ((Map<?, ?>) raw).isEmpty()) return null;
        validatePool(raw);
        int total = 0;
        for (Object n : ((Map<?, ?>) raw).values()) total += ((Number) n).intValue();
        int pick = random.nextInt(total);
        for (Map.Entry<?, ?> e : ((Map<?, ?>) raw).entrySet()) {
            pick -= ((Number) e.getValue()).intValue();
            if (pick < 0) return get(String.valueOf(e.getKey()));
        }
        throw new IllegalStateException();
    }

    public static boolean hasPool(Map<String, Object> delivery) {
        Object pool = delivery.get("types");
        return pool instanceof Map && !((Map<?, ?>) pool).isEmpty();
    }

    public static boolean usesTypes(Map<String, Object> delivery) {
        if (hasPool(delivery)) return true;
        Object points = delivery.get("placements");
        if ("DYNAMIC".equals(delivery.get("mode"))
                || !(points instanceof List)
                || ((List<?>) points).isEmpty()) return false;
        for (Object p : (List<?>) points)
            if (!(p instanceof Map)
                    || ((Map<?, ?>) p).get("type") == null
                    || String.valueOf(((Map<?, ?>) p).get("type")).isEmpty()) return false;
        return true;
    }

    public void validatePlacements(Object raw) {
        if (raw == null) return;
        if (!(raw instanceof List) || ((List<?>) raw).size() > 64)
            throw new IllegalArgumentException("placements: список до 64 точек сундуков");
        Set<String> seen = new HashSet<>();
        for (Object value : (List<?>) raw) {
            if (!(value instanceof Map))
                throw new IllegalArgumentException("Точка сундука должна быть разделом");
            Map<?, ?> entry = (Map<?, ?>) value;
            String id = String.valueOf(entry.get("id"));
            if (!id.matches("[a-z0-9][a-z0-9_-]{0,31}") || !seen.add(id))
                throw new IllegalArgumentException(
                        "ID точек сундуков должны быть уникальны: " + id);
            String type = entry.containsKey("type") ? String.valueOf(entry.get("type")) : "";
            if (!type.isEmpty()) get(type);
        }
    }
}
