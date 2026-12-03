package me.reil.voidrift.draft;

import java.util.*;

/** Stable group identity is independent from entity species and display name. */
public final class SpawnGroups {
    private SpawnGroups() {}

    public static String key(Map<String, Object> mob) {
        return String.valueOf(
                mob.getOrDefault("group-id", DraftSpec.pointKey(String.valueOf(mob.get("id")))));
    }

    public static String label(Map<String, Object> mob) {
        return String.valueOf(
                mob.getOrDefault("group-name", mob.getOrDefault("name", mob.get("id"))));
    }

    public static int points(Map<String, Object> mob) {
        return 1 + ((Number) mob.getOrDefault("extra-spawns", 0)).intValue();
    }

    public static String nextId(List<Map<String, Object>> mobs) {
        Set<String> ids = new HashSet<>();
        for (Map<String, Object> m : mobs) ids.add(key(m));
        int n = 1;
        while (ids.contains("group_" + n)) n++;
        return "group_" + n;
    }

    public static void validate(Map<String, Object> mob) {
        if (mob.containsKey("group-id")
                && !String.valueOf(mob.get("group-id")).matches("[a-z0-9][a-z0-9_-]{0,31}"))
            throw new IllegalArgumentException(
                    "ID группы: 1–32 строчных латинских символа, цифры, _ или -.");
        if (mob.containsKey("group-name")
                && (!(mob.get("group-name") instanceof String)
                        || ((String) mob.get("group-name")).trim().isEmpty()
                        || ((String) mob.get("group-name")).length() > 128))
            throw new IllegalArgumentException("Укажи название группы до 128 символов.");
        if (!Arrays.asList("RANDOM", "ROUND_ROBIN", "ALL")
                .contains(mob.getOrDefault("spawn-mode", "RANDOM")))
            throw new IllegalArgumentException("Спавн: RANDOM / ROUND_ROBIN / ALL.");
    }
}
