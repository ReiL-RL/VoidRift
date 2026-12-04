package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.config.*;

import org.bukkit.plugin.java.JavaPlugin;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class DefaultRegistriesTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void bundledRegistriesHaveNoInstalledEventsOrArenas() {
        for (String root : new String[] {"events", "arenas", "portals", "zones"}) {
            org.bukkit.configuration.ConfigurationSection data =
                    StrictYaml.load(new File("src/main/resources/" + root + ".yml"))
                            .getConfigurationSection(root);
            assertNotNull(root, data);
            assertTrue(root, data.getKeys(false).isEmpty());
        }
    }

    @Test
    public void updatingRegistriesNeverResurrectsDeletedEntries() throws Exception {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        for (String root : new String[] {"events", "arenas", "portals", "zones"}) {
            File file = new File(temp.getRoot(), root + ".yml");
            byte[] content = (root + ": {}\n").getBytes(StandardCharsets.UTF_8);
            Files.write(file.toPath(), content);
            when(plugin.getResource(root + ".yml"))
                    .thenReturn(
                            new ByteArrayInputStream(
                                    (root + ":\n  unwanted_example: {}\n")
                                            .getBytes(StandardCharsets.UTF_8)));
            assertFalse(ConfigUpdater.update(plugin, root + ".yml"));
            assertArrayEquals(content, Files.readAllBytes(file.toPath()));
        }
        verify(plugin, never()).getResource(anyString());
    }
}
