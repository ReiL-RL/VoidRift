package me.reil.voidrift.player;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

/**
 * Stores simple per-player preferences.
 */
public final class PlayerSettingsManager {

    private final JavaPlugin plugin;
    private final File file;
    private FileConfiguration config;

    public PlayerSettingsManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "player-settings.yml");
        load();
    }

    public void load() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        this.config = YamlConfiguration.loadConfiguration(file);
    }

    public boolean isStartWarningsEnabled(UUID playerId) {
        if (playerId == null) return true;
        return config.getBoolean("players." + playerId + ".start-warnings", true);
    }

    public boolean toggleStartWarnings(UUID playerId) {
        boolean next = !isStartWarningsEnabled(playerId);
        setStartWarnings(playerId, next);
        return next;
    }

    public void setStartWarnings(UUID playerId, boolean enabled) {
        if (playerId == null) return;
        config.set("players." + playerId + ".start-warnings", enabled);
        save();
    }

    private void save() {
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save player-settings.yml: " + e.getMessage());
        }
    }
}
