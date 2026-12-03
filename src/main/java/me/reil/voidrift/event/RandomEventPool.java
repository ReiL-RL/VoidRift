package me.reil.voidrift.event;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.config.YamlFiles;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.time.LocalDate;
import java.util.*;

/** A draw may select no event. Relative weights only choose among eligible events. */
public final class RandomEventPool {
    private final VoidRiftPlugin plugin;
    private final Random random = new Random();
    private long nextDraw;
    private final File file;
    private final YamlConfiguration state;

    public RandomEventPool(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "random-state.yml");
        state = YamlConfiguration.loadConfiguration(file);
    }

    public void tick(EventManager manager, long now, int maxActive) {
        if (now < nextDraw) return;
        int interval = Math.max(30, plugin.getConfig().getInt("random-events.check-seconds", 300));
        nextDraw = now + (interval / 2 + random.nextInt(interval + 1)) * 1000L;
        if (!plugin.getConfig().getBoolean("random-events.enabled", true)
                || manager.getActiveEvents().size() >= maxActive) return;
        String day = LocalDate.now().toString();
        int count = day.equals(state.getString("day")) ? state.getInt("count") : 0;
        int cap = Math.max(0, plugin.getConfig().getInt("random-events.max-per-day", 0));
        if (cap > 0 && count >= cap) return;
        double chance = plugin.getConfig().getDouble("random-events.chance", 0.1);
        if (!Double.isFinite(chance) || random.nextDouble() >= Math.max(0, Math.min(1, chance)))
            return;
        if (now - state.getLong("last-start", 0)
                < Math.max(0, plugin.getConfig().getLong("random-events.min-gap-seconds", 1800))
                        * 1000L) return;
        List<EventDefinition> eligible = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        YamlConfiguration rules = manager.getEventRules();
        for (EventDefinition def : manager.getDefinitions()) {
            if (!def.isEnabled()
                    || !"RANDOM_POOL".equalsIgnoreCase(def.getSchedule())
                    || manager.getActiveEvent(def.getId()) != null) continue;
            String path = "events." + def.getId() + ".random-pool.";
            int weight = rules.getInt(path + "weight", 1);
            if (weight < 1
                    || Bukkit.getOnlinePlayers().size()
                            < Math.max(def.getMinPlayers(), rules.getInt(path + "min-online", 1)))
                continue;
            if (now - state.getLong("events." + def.getId(), 0)
                    < rules.getLong(path + "cooldown-seconds", 3600) * 1000L) continue;
            if (!manager.validateEvent(def).isEmpty()) continue;
            eligible.add(def);
            weights.add(weight);
        }
        int pick = pick(weights, random.nextDouble());
        if (pick < 0) return;
        String id = eligible.get(pick).getId();
        // Reserve before starting: a restart or write failure cannot duplicate a scheduled draw.
        YamlConfiguration next = new YamlConfiguration();
        try {
            next.loadFromString(state.saveToString());
        } catch (Exception ex) {
            return;
        }
        next.set("day", day);
        next.set("count", count + 1);
        next.set("last-start", now);
        next.set("events." + id, now);
        try {
            YamlFiles.save(file, next);
            state.loadFromString(next.saveToString());
        } catch (Exception ex) {
            plugin.getLogger().warning("Random pool state was not saved: " + ex.getMessage());
            return;
        }
        manager.startEvent(id);
    }

    public static int pick(List<Integer> weights, double draw) {
        long total = 0;
        for (int weight : weights) total += Math.max(0, weight);
        if (total == 0) return -1;
        double needle = Math.max(0, Math.min(Math.nextDown(1.0), draw)) * total;
        long sum = 0;
        for (int i = 0; i < weights.size(); i++) {
            sum += Math.max(0, weights.get(i));
            if (needle < sum) return i;
        }
        return -1;
    }
}
