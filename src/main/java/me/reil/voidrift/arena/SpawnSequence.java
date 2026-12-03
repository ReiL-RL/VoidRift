package me.reil.voidrift.arena;

import java.util.*;

/** Per-event group cursors. ALL distributes a bounded burst without multiplying the mob budget. */
public final class SpawnSequence {
    private final Map<String, Integer> cursors = new HashMap<>();

    public int next(String event, String group, String mode, int points, Random random) {
        if (points < 1) return -1;
        if ("RANDOM".equals(mode)) return random.nextInt(points);
        String key = event + "\n" + group;
        int at = cursors.getOrDefault(key, 0) % points;
        cursors.put(key, (at + 1) % points);
        return at;
    }

    public void clear(String event) {
        cursors.keySet().removeIf(k -> k.startsWith(event + "\n"));
    }
}
