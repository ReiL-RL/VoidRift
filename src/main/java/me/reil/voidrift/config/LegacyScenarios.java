package me.reil.voidrift.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.*;

/** Read old zone-based definitions without modifying the files on disk. */
public final class LegacyScenarios {
    private LegacyScenarios() {}

    public static void adaptEvents(ConfigurationSection events) {
        if (events == null) return;
        for (String id : events.getKeys(false)) {
            ConfigurationSection event = events.getConfigurationSection(id);
            if (event == null || !event.contains("zone") || event.contains("arena")) continue;
            event.set("arena", event.getString("zone"));
            if (event.contains("objectives") || event.contains("quest-chain")) continue;
            String type = event.getString("type", "WAVE_SURVIVAL").toUpperCase(Locale.ROOT);
            String objective = null;
            int amount = 1;
            if (type.equals("WAVE_SURVIVAL")) {
                objective = "CLEAR_WAVES";
                amount = 3;
            }
            if (type.equals("BOSS_FIGHT")) objective = "KILL_BOSS";
            if (type.equals("RESOURCE_RACE")) {
                objective = "SCORE_POINTS";
                amount = 100;
                event.set("finish-mode", "TIMER");
                event.set("winner-mode", "TOP_SCORE");
            }
            if (objective == null) continue;
            Map<String, Object> goal = new LinkedHashMap<>();
            goal.put("type", objective);
            goal.put("amount", amount);
            event.set("objectives", Collections.singletonList(goal));
            event.set("complete-on", "ALL");
        }
    }
}
