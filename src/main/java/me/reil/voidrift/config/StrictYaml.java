package me.reil.voidrift.config;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

public final class StrictYaml {
    private StrictYaml() {}

    public static YamlConfiguration load(File file) {
        try {
            if (!file.isFile()) throw new IllegalArgumentException("File missing or unreadable");
            if (java.nio.file.Files.size(file.toPath()) > 2 * 1024 * 1024)
                throw new IllegalArgumentException("YAML exceeds 2 MiB limit");
            return parse(
                    new String(
                            java.nio.file.Files.readAllBytes(file.toPath()),
                            java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalArgumentException(file.getName() + ": " + e.getMessage(), e);
        }
    }

    public static YamlConfiguration parse(String text) {
        try {
            org.yaml.snakeyaml.LoaderOptions options = new org.yaml.snakeyaml.LoaderOptions();
            options.setAllowDuplicateKeys(false);
            options.setMaxAliasesForCollections(50);
            org.yaml.snakeyaml.DumperOptions dumper = new org.yaml.snakeyaml.DumperOptions();
            Object root =
                    new org.yaml.snakeyaml.Yaml(
                                    new org.yaml.snakeyaml.constructor.SafeConstructor(options),
                                    new org.yaml.snakeyaml.representer.Representer(dumper),
                                    dumper,
                                    options)
                            .load(text);
            if (!(root instanceof java.util.Map))
                throw new IllegalArgumentException("Expected a non-empty YAML mapping");
            YamlConfiguration config = new YamlConfiguration();
            config.loadFromString(text);
            return config;
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid YAML: " + e.getMessage(), e);
        }
    }
}
