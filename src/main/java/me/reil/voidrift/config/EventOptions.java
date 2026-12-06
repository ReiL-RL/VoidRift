package me.reil.voidrift.config;

import me.reil.voidrift.loot.ChestProfile;

import org.bukkit.configuration.ConfigurationSection;

import java.util.*;

/** Reject malformed optional editor fields instead of silently replacing them with defaults. */
public final class EventOptions {
    private EventOptions() {}

    public static void validate(ConfigurationSection s) {
        if (s.contains("stage-notification") && !Arrays.asList("DEFAULT", "NONE", "TITLE", "SOUND", "BOTH").contains(s.getString("stage-notification")))
            fail("stage-notification: DEFAULT / NONE / TITLE / SOUND / BOTH");
        if(s.contains("scenario-display") && !Arrays.asList("CHAT","PANEL","BOTH").contains(s.getString("scenario-display")))
            fail("scenario-display: CHAT / PANEL / BOTH");
        if (s.contains("navigation-mode") && !Arrays.asList("NONE", "COMPASS", "HUD").contains(s.getString("navigation-mode")))
            fail("navigation-mode: NONE / COMPASS / HUD");
        if (s.contains("hint-display") && !Arrays.asList("CHAT", "JOURNAL", "BOTH").contains(s.getString("hint-display")))
            fail("hint-display: CHAT / JOURNAL / BOTH");
        for (String key : Arrays.asList("preview.enabled", "announcements.enabled"))
            if (s.contains(key) && !s.isBoolean(key)) fail(key + ": да/нет");
        for (String key :
                Arrays.asList(
                        "scoring.default-kill",
                        "scoring.boss-kill",
                        "rewards.cooldown-seconds",
                        "rewards.every-completions"))
            if (s.contains(key))
                ChestProfile.integer(
                        s.get(key), 0, key.contains("cooldown") ? 31536000 : 1000000000, key);
        if (s.contains("preview.seconds"))
            ChestProfile.integer(
                    s.get("preview.seconds"), -1, 3600, "Предупреждение перед запуском");
        if (s.contains("announcements.warning-seconds")) {
            Object raw = s.get("announcements.warning-seconds");
            if (!(raw instanceof List) || ((List<?>) raw).size() > 64)
                fail("Предупреждения: до 64 значений");
            for (Object value : (List<?>) raw)
                ChestProfile.integer(value, 0, 604800, "Секунды предупреждения");
        }
        for (String path :
                Arrays.asList("scoring.mobs", "resource-race.blocks", "resource-race.items")) {
            if (s.contains(path) && !s.isConfigurationSection(path))
                fail(path + ": раздел ID → очки");
            ConfigurationSection section = s.getConfigurationSection(path);
            if (section != null) {
                if (section.getKeys(false).size() > 256) fail(path + ": до 256 правил");
                for (String key : section.getKeys(false))
                    ChestProfile.integer(section.get(key), 0, 1000000000, "Очки " + key);
            }
        }
        reward(s.getConfigurationSection("rewards"));
        reward(s.getConfigurationSection("rewards.participation"));
        ConfigurationSection top = s.getConfigurationSection("rewards.top");
        if (top != null)
            for (String key : top.getKeys(false)) {
                if (!key.matches("[1-9][0-9]{0,3}") || Integer.parseInt(key) > 1000)
                    fail("Место рейтинга: 1–1000");
                if (!top.isConfigurationSection(key)) fail("Награда места должна быть разделом");
                reward(top.getConfigurationSection(key));
            }
    }

    private static void reward(ConfigurationSection r) {
        if (r == null) return;
        if (r.contains("money"))
            ChestProfile.number(r.get("money"), 0, 1000000000, "Деньги награды");
        if (r.contains("commands")) {
            Object raw = r.get("commands");
            if (!(raw instanceof List) || ((List<?>) raw).size() > 128)
                fail("Награда: до 128 команд");
            for (Object command : (List<?>) raw)
                if (!(command instanceof String)
                        || ((String) command).length() > 1024
                        || ((String) command).contains("\n")
                        || ((String) command).trim().isEmpty())
                    fail("Команда награды: одна непустая строка");
        }
    }

    private static void fail(String text) {
        throw new IllegalArgumentException(text);
    }
}
