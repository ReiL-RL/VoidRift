package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.draft.*;

import org.bukkit.command.CommandSender;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class OfflineEditorTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private VoidRiftPlugin plugin;

    @Before
    public void setup() {
        plugin = mock(VoidRiftPlugin.class);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        when(plugin.getResource(anyString()))
                .thenAnswer(a -> getClass().getClassLoader().getResourceAsStream(a.getArgument(0)));
    }

    @Test
    public void singleJarPreparesCompleteOfflineArchiveAndDoesNotRewriteUnchangedFiles()
            throws Exception {
        File file = OfflineEditor.write(plugin);
        Map<String, byte[]> assets = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new FileInputStream(file))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                while ((read = zip.read(buffer)) != -1) data.write(buffer, 0, read);
                assets.put(entry.getName(), data.toByteArray());
            }
        }
        assertEquals(new LinkedHashSet<>(OfflineEditor.ASSETS), assets.keySet());
        for (String name : OfflineEditor.ASSETS)
            assertArrayEquals(
                    Files.readAllBytes(Paths.get("src/main/resources/editor", name)),
                    assets.get(name));
        java.nio.file.attribute.FileTime modified = Files.getLastModifiedTime(file.toPath());
        assertArrayEquals(Files.readAllBytes(file.toPath()), OfflineEditor.archive(plugin));
        OfflineEditor.write(plugin);
        assertEquals(modified, Files.getLastModifiedTime(file.toPath()));
        assertEquals(1, Objects.requireNonNull(temp.getRoot().list()).length);
    }

    @Test
    public void missingAssetNeverReplacesThePreviousWorkingArchive() throws Exception {
        File file = OfflineEditor.write(plugin);
        byte[] old = Files.readAllBytes(file.toPath());
        when(plugin.getResource("editor/core.js")).thenReturn(null);
        assertThrows(IOException.class, () -> OfflineEditor.write(plugin));
        assertArrayEquals(old, Files.readAllBytes(file.toPath()));
    }

    @Test
    public void defaultEditorCommandDoesNotStartHttpAndGivesOfflineInstructions() throws Exception {
        EditorServer server = mock(EditorServer.class);
        DraftCommands commands = new DraftCommands(new DraftRepository(plugin), temp.getRoot());
        commands.setEditorServer(server);
        CommandSender admin = mock(CommandSender.class);
        commands.run(admin, new String[] {"editor"});
        verifyNoInteractions(server);
        verify(admin).sendMessage(contains("VoidRift-editor.zip"));
        verify(admin).sendMessage(contains("Распакуй архив"));
    }
}
