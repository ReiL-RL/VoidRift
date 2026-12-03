package me.reil.voidrift.draft;

import me.reil.voidrift.VoidRiftPlugin;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** A complete portable editor: no listening socket, web host, CDN or build step. */
public final class OfflineEditor {
    public static final List<String> ASSETS =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "index.html",
                            "editor.css",
                            "core.js",
                            "connection.js",
                            "graph-ui.js",
                            "scenario-ui.js",
                            "simulation.js",
                            "app.js",
                            "START_HERE.txt"));

    private OfflineEditor() {}

    public static byte[] archive(VoidRiftPlugin plugin) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(data)) {
            for (String name : ASSETS) {
                try (InputStream in = plugin.getResource("editor/" + name)) {
                    if (in == null) throw new IOException("Missing editor asset: " + name);
                    ZipEntry entry = new ZipEntry(name);
                    entry.setTime(0L);
                    zip.putNextEntry(entry);
                    byte[] buffer = new byte[8192];
                    int count, total = 0;
                    while ((count = in.read(buffer)) != -1) {
                        total += count;
                        if (total > 2 * 1024 * 1024)
                            throw new IOException("Editor asset exceeds 2 MiB");
                        zip.write(buffer, 0, count);
                    }
                    zip.closeEntry();
                }
            }
        }
        return data.toByteArray();
    }

    public static File write(VoidRiftPlugin plugin) throws IOException {
        byte[] content = archive(plugin);
        Path folder = plugin.getDataFolder().toPath();
        Files.createDirectories(folder);
        Path target = folder.resolve("VoidRift-editor.zip");
        if (Files.exists(target)
                && Files.size(target) == content.length
                && Arrays.equals(Files.readAllBytes(target), content)) return target.toFile();
        Path temp = Files.createTempFile(folder, ".editor-", ".tmp");
        try {
            Files.write(temp, content);
            try {
                Files.move(
                        temp,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        return target.toFile();
    }
}
