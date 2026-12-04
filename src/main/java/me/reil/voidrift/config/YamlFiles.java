package me.reil.voidrift.config;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Replace only complete validated files. No backup copies are made. */
public final class YamlFiles {
    private YamlFiles() {}

    public static void save(File file, YamlConfiguration cfg) throws IOException {
        if (file.getName().equals("events.yml"))
            EventSchema.validate(cfg.getConfigurationSection("events"));
        String text = ConfigDocumentation.annotate(file.getName(), cfg.saveToString());
        StrictYaml.parse(text);
        Path target = file.toPath().toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), ".voidrift-", ".tmp");
        try {
            try (FileOutputStream stream = new FileOutputStream(temp.toFile())) {
                stream.write(text.getBytes(StandardCharsets.UTF_8));
                stream.getFD().sync();
            }
            Files.move(
                    temp,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
