package me.reil.voidrift.loot;

import java.util.*;

/** Damage is accounted per boss, never inferred from event scores or other boss fights. */
public final class BossDamage {
    private final Map<UUID, Map<UUID, Double>> damage = new HashMap<>();
    private final Map<UUID, String> owners = new HashMap<>();

    public void assign(UUID boss, String eventId) {
        owners.put(boss, eventId);
    }

    public void clearEvent(String eventId) {
        for (UUID id : new ArrayList<>(owners.keySet()))
            if (eventId.equals(owners.get(id))) {
                owners.remove(id);
                damage.remove(id);
            }
    }

    public void add(UUID boss, UUID player, double finalDamage, double remainingHealth) {
        double value = Math.min(finalDamage, remainingHealth);
        if (!Double.isFinite(value) || value <= 0) return;
        damage.computeIfAbsent(boss, key -> new LinkedHashMap<>())
                .merge(player, value, Double::sum);
    }

    public Map<UUID, Double> take(UUID boss) {
        owners.remove(boss);
        Map<UUID, Double> result = damage.remove(boss);
        return result == null ? Collections.emptyMap() : result;
    }

    public static List<UUID> recipients(
            Map<UUID, Double> hits,
            Collection<UUID> participants,
            UUID killer,
            String policy,
            int topCount,
            double minPercent) {
        Set<UUID> allowed = new HashSet<>(participants);
        if ("KILLER".equals(policy))
            return killer != null && allowed.contains(killer)
                    ? Collections.singletonList(killer)
                    : Collections.emptyList();
        if ("PARTICIPANTS".equals(policy)) return new ArrayList<>(allowed);
        double total =
                hits.entrySet().stream()
                        .filter(e -> allowed.contains(e.getKey()))
                        .mapToDouble(Map.Entry::getValue)
                        .sum();
        List<UUID> ranked = new ArrayList<>();
        hits.entrySet().stream()
                .filter(
                        e ->
                                allowed.contains(e.getKey())
                                        && e.getValue() > 0
                                        && total > 0
                                        && e.getValue() * 100.0 / total >= minPercent)
                .sorted(
                        Comparator.<Map.Entry<UUID, Double>>comparingDouble(Map.Entry::getValue)
                                .reversed()
                                .thenComparing(e -> e.getKey().toString()))
                .forEach(e -> ranked.add(e.getKey()));
        if ("TOP_DAMAGE".equals(policy) && ranked.size() > topCount)
            return new ArrayList<>(ranked.subList(0, topCount));
        return ranked;
    }

    public void clear() {
        damage.clear();
        owners.clear();
    }
}
