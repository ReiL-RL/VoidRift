package me.reil.voidrift.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Adds missing keys from bundled YAML resources without overwriting user values. */
public final class ConfigUpdater {

    private ConfigUpdater() {}

    public static boolean update(JavaPlugin plugin, String resourceName) {
        File file = new File(plugin.getDataFolder(), resourceName);
        if (!file.exists()) {
            plugin.saveResource(resourceName, false);
            return true;
        }

        // User registries are data, not defaults: never resurrect deleted events or arenas.
        if (java.util.Arrays.asList("events.yml", "arenas.yml", "portals.yml", "zones.yml")
                .contains(resourceName)) return false;

        InputStream stream = plugin.getResource(resourceName);
        if (stream == null) {
            plugin.getLogger()
                    .warning("Cannot update " + resourceName + ": bundled resource not found.");
            return false;
        }

        try {
            YamlConfiguration current = StrictYaml.load(file);
            YamlConfiguration defaults =
                    YamlConfiguration.loadConfiguration(
                            new InputStreamReader(stream, StandardCharsets.UTF_8));

            boolean changed = copyMissing(current, defaults, "");
            if (!changed) return false;

            YamlFiles.save(file, current);
            plugin.getLogger().info("Updated " + resourceName + ": added missing config keys.");
            return true;
        } catch (Exception ex) {
            plugin.getLogger().warning("Failed to update " + resourceName + ": " + ex.getMessage());
            return false;
        }
    }

    private static boolean copyMissing(
            YamlConfiguration current, ConfigurationSection defaults, String basePath) {
        boolean changed = false;
        for (String key : defaults.getKeys(false)) {
            String path = basePath.isEmpty() ? key : basePath + "." + key;
            Object defaultValue = defaults.get(key);

            if (defaultValue instanceof ConfigurationSection) {
                if (current.contains(path) && !current.isConfigurationSection(path)) {
                    continue;
                }
                if (!current.isConfigurationSection(path)) {
                    current.createSection(path);
                    changed = true;
                }
                changed |= copyMissing(current, (ConfigurationSection) defaultValue, path);
                continue;
            }

            if (!current.contains(path)) {
                current.set(path, defaultValue);
                changed = true;
            }
        }
        return changed;
    }
}
