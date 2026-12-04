package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.config.*;
import me.reil.voidrift.loot.ChestProfile;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;
import org.yaml.snakeyaml.Yaml;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class ConfigDocumentationTest {
    private String source(String name) throws Exception {
        return new String(
                        Files.readAllBytes(Paths.get("src/main/resources", name)),
                        StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
    }

    private Object parseYaml(String text) {
        return new Yaml().load(text);
    }

    @Test
    public void allBundledConfigsKeepValuesAndCommentsAcrossRepeatedSaves() throws Exception {
        for (String name :
                Arrays.asList(
                        "config.yml",
                        "events.yml",
                        "arenas.yml",
                        "portals.yml",
                        "zones.yml",
                        "lang.yml",
                        "models.yml")) {
            String original = source(name);
            String saved = StrictYaml.parse(original).saveToString();
            String documented = ConfigDocumentation.annotate(name, saved);
            assertEquals(name, parseYaml(original), parseYaml(documented));
            assertTrue(name, documented.contains("# VOIDRIFT /"));
            assertEquals(name, documented, ConfigDocumentation.annotate(name, documented));
        }
    }

    @Test
    public void registryCommentsApplyToUserIdsAndNeverInstallExamples() throws Exception {
        String input =
                "events:\n"
                        + "  custom_id:\n"
                        + "    enabled: false\n"
                        + "    duration-seconds: 57\n"
                        + "    block-natural-spawns: true\n";
        String documented = ConfigDocumentation.annotate("events.yml", input);
        assertEquals(parseYaml(input), parseYaml(documented));
        assertTrue(documented.contains("# Максимальная длительность"));
        assertFalse(StrictYaml.parse(documented).contains("events.sample_event"));
        assertFalse(StrictYaml.parse(documented).getBoolean("events.custom_id.enabled"));
        assertEquals(57, StrictYaml.parse(documented).getInt("events.custom_id.duration-seconds"));
    }

    @Test
    public void blockScalarsAndUnknownServiceFilesRemainIntact() throws Exception {
        String input =
                "events:\n"
                        + "  custom_id:\n"
                        + "    description: |-\n"
                        + "      duration-seconds: 999\n"
                        + "      # part of a description\n"
                        + "      enabled: true\n"
                        + "    enabled: false\n";
        assertEquals(
                parseYaml(input), parseYaml(ConfigDocumentation.annotate("events.yml", input)));
        assertEquals(input, ConfigDocumentation.annotate("pending-returns.yml", input));
    }

    @Test
    public void commentedExamplesPassCurrentEventAndLootValidation() throws Exception {
        for (String name : Arrays.asList("events.yml", "arenas.yml", "portals.yml")) {
            String text = source(name);
            String example =
                    text.substring(
                            text.indexOf("# BEGIN EXAMPLE\n") + "# BEGIN EXAMPLE\n".length(),
                            text.indexOf("# END EXAMPLE"));
            StringBuilder yaml = new StringBuilder();
            for (String line : example.split("\n"))
                yaml.append(line.startsWith("# ") ? line.substring(2) : "").append('\n');
            YamlConfiguration cfg = StrictYaml.parse(yaml.toString());
            if (name.equals("events.yml")) {
                EventSchema.validate(cfg.getConfigurationSection("events"));
                assertTrue(cfg.getBoolean("events.sample_event.block-natural-spawns"));
            }
            if (name.equals("arenas.yml")) {
                for (String id :
                        cfg.getConfigurationSection("arenas.sample_arena.loot.types")
                                .getKeys(false)) {
                    ChestProfile profile =
                            ChestProfile.read(
                                    id,
                                    cfg.getConfigurationSection(
                                                    "arenas.sample_arena.loot.types." + id)
                                            .getValues(false));
                    assertEquals(id, profile.id);
                }
                assertEquals("world", cfg.getString("arenas.sample_arena.settings.world"));
            }
            if (name.equals("portals.yml"))
                assertEquals("ENTRY", cfg.getString("portals.sample_event.entry.type"));
        }
    }
}
