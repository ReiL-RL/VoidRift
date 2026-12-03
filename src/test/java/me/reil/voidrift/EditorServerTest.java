package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.draft.*;

import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.net.*;
import java.util.*;

public class EditorServerTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private EditorServer server;
    private CommandSender admin;
    private String base, token;

    @Before
    public void setup() throws Exception {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class);
        YamlConfiguration config = new YamlConfiguration();
        config.set("editor.port", 0);
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        when(plugin.getResource(anyString()))
                .thenAnswer(
                        call ->
                                getClass()
                                        .getClassLoader()
                                        .getResourceAsStream(call.getArgument(0)));
        admin = mock(CommandSender.class);
        when(admin.hasPermission("voidrift.admin")).thenReturn(true);
        server = new EditorServer(plugin, new DraftRepository(plugin));
        connect();
    }

    private void connect() throws Exception {
        String link = server.link(admin);
        base = link.substring(0, link.indexOf("/#"));
        token = link.substring(link.indexOf("#access=") + 8);
    }

    private HttpURLConnection request(String path, String bearer) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(base + path).openConnection();
        conn.setConnectTimeout(2000);
        conn.setReadTimeout(2000);
        if (bearer != null) conn.setRequestProperty("Authorization", "Bearer " + bearer);
        return conn;
    }

    @After
    public void close() {
        server.close();
    }

    @Test
    public void bundledEditorServesWithoutSeparateHostingAndProtectsApi() throws Exception {
        HttpURLConnection conn = request("/", null);
        assertEquals(200, conn.getResponseCode());
        assertEquals("DENY", conn.getHeaderField("X-Frame-Options"));
        assertTrue(conn.getHeaderField("Content-Security-Policy").contains("script-src 'self'"));
        conn.disconnect();
        assertEquals(200, request("/connection.js", null).getResponseCode());
        assertEquals(401, request("/api/drafts", null).getResponseCode());
        assertEquals(401, request("/api/drafts", "wrong-token").getResponseCode());
        assertEquals(404, request("/../events.yml", null).getResponseCode());
        assertEquals(405, request("/api/start", token).getResponseCode());
    }

    @Test
    public void closingEditorRevokesAllLinksAndOnlyAdminsCanCreateLinks() throws Exception {
        CommandSender player = mock(CommandSender.class);
        assertThrows(IllegalArgumentException.class, () -> server.link(player));
        String old = token;
        server.close();
        connect();
        assertEquals(401, request("/api/drafts", old).getResponseCode());
    }

    @Test
    public void apiJsonEscapesStringsAndPreservesTypes() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("text", "quote\"\n\\");
        value.put("ok", true);
        value.put("n", Arrays.asList(1, 2));
        assertEquals(
                "{\"text\":\"quote\\\"\\u000a\\\\\",\"ok\":true,\"n\":[1,2]}",
                EditorServer.json(value));
    }
}
