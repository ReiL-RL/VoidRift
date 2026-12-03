package me.reil.voidrift.event;

import me.reil.voidrift.graph.ConditionRule;

import org.bukkit.entity.Player;

import java.util.*;

/** Entry limits belong to one event run, so reconnects cannot reset lives or entries. */
public final class EventAdmission {
    public final long joinWindow;
    public final int maxEntries, lives;
    public final ConditionRule conditions;

    public EventAdmission(Object raw) {
        if (raw != null && !(raw instanceof Map))
            throw new IllegalArgumentException("Участие должно быть разделом настроек");
        Map<?, ?> m = raw instanceof Map ? (Map<?, ?>) raw : Collections.emptyMap();
        joinWindow = integer(m, "join-window-seconds", 0, 604800);
        maxEntries = (int) integer(m, "max-entries", 0, 1000);
        lives = (int) integer(m, "lives", 0, 1000);
        conditions = m.containsKey("conditions") ? ConditionRule.read(m.get("conditions")) : null;
        if (conditions != null) check(conditions);
    }

    private void check(ConditionRule rule) {
        if (rule.fact.equals("variable"))
            throw new IllegalArgumentException(
                    "Переменная прохождения недоступна до входа; выбери право, уровень или другой"
                        + " показатель");
        for (ConditionRule child : rule.children) check(child);
    }

    private static long integer(Map<?, ?> m, String key, int fallback, int max) {
        Object n = m.get(key);
        if (n == null) return fallback;
        if (!(n instanceof Number)
                || !Double.isFinite(((Number) n).doubleValue())
                || ((Number) n).doubleValue() != ((Number) n).longValue()
                || ((Number) n).longValue() < 0
                || ((Number) n).longValue() > max)
            throw new IllegalArgumentException("Участие: " + key + " — целое число 0–" + max);
        return ((Number) n).longValue();
    }

    public String rejection(ActiveEvent e, Player p, long now) {
        UUID id = p.getUniqueId();
        if (joinWindow > 0 && now - e.getStartedAt() > joinWindow * 1000)
            return "Вход в это событие уже закрыт.";
        if (maxEntries > 0 && e.getEntries(id) >= maxEntries)
            return "Лимит входов в это событие исчерпан.";
        if (lives > 0 && e.getDeaths(id) >= lives) return "Жизни в этом событии закончились.";
        if (conditions != null
                && !conditions.test(
                        (fact, key) -> {
                            switch (fact) {
                                case "score":
                                    return e.getScore(id);
                                case "participants":
                                    return e.getParticipants().size();
                                case "elapsed":
                                    return Math.max(0, (now - e.getStartedAt()) / 1000);
                                case "remaining":
                                    return e.getRemainingSeconds();
                                case "health":
                                    return p.getHealth();
                                case "level":
                                    return p.getLevel();
                                case "world":
                                    return p.getWorld().getName();
                                case "permission":
                                    return p.hasPermission(key);
                                default:
                                    return null;
                            }
                        },
                        new Random(
                                        id.getMostSignificantBits()
                                                ^ id.getLeastSignificantBits()
                                                ^ e.getStartedAt()
                                                ^ e.getEntries(id))
                                ::nextDouble)) return "Условия участия пока не выполнены.";
        return null;
    }
}
