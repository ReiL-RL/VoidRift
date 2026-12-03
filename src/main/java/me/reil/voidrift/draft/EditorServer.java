package me.reil.voidrift.draft;

import com.sun.net.httpserver.*;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.config.StrictYaml;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

/** Optional server-owned editor. Web requests can import drafts, never publish or start events. */
public final class EditorServer implements AutoCloseable {
    private static final List<String> ASSETS = OfflineEditor.ASSETS;
    private final VoidRiftPlugin plugin;
    private final DraftRepository repository;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private HttpServer server;
    private ExecutorService executor;

    public EditorServer(VoidRiftPlugin plugin, DraftRepository repository) {
        this.plugin = plugin;
        this.repository = repository;
    }

    public synchronized String link(CommandSender owner) throws IOException {
        if (!owner.hasPermission("voidrift.admin"))
            throw new IllegalArgumentException("voidrift.admin required");
        if (server == null) {
            int port = plugin.getConfig().getInt("editor.port", 8765);
            String bind = plugin.getConfig().getString("editor.bind", "127.0.0.1");
            server = HttpServer.create(new InetSocketAddress(bind, port), 16);
            executor =
                    new ThreadPoolExecutor(
                            2,
                            2,
                            0L,
                            TimeUnit.MILLISECONDS,
                            new ArrayBlockingQueue<>(16),
                            r -> {
                                Thread t = new Thread(r, "VoidRift-editor");
                                t.setDaemon(true);
                                return t;
                            },
                            new ThreadPoolExecutor.AbortPolicy());
            server.setExecutor(executor);
            server.createContext("/", this::handle);
            server.start();
        }
        long now = System.currentTimeMillis();
        sessions.entrySet().removeIf(e -> e.getValue().expires < now);
        if (sessions.size() >= 16)
            throw new IllegalArgumentException("Too many editor sessions; retry after expiration");
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(
                token,
                new Session(
                        owner instanceof Player ? ((Player) owner).getUniqueId() : null,
                        now + 3600000L));
        String base =
                plugin.getConfig()
                        .getString(
                                "editor.public-url",
                                "http://127.0.0.1:" + server.getAddress().getPort());
        return base.replaceAll("/+$", "") + "/#access=" + token;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
            exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
            exchange.getResponseHeaders()
                    .set(
                            "Content-Security-Policy",
                            "default-src 'self'; script-src 'self'; style-src 'self'; img-src"
                                + " 'self' data:; connect-src 'self'; object-src 'none'; base-uri"
                                + " 'none'; frame-ancestors 'none'");
            String path = exchange.getRequestURI().getPath();
            if (path.startsWith("/api/")) {
                api(exchange, path);
                return;
            }
            if (!exchange.getRequestMethod().equals("GET")) {
                reply(exchange, 405, "text/plain", "Method not allowed");
                return;
            }
            if (path.equals("/editor.zip")) {
                zip(exchange);
                return;
            }
            String name = path.equals("/") ? "index.html" : path.substring(1);
            if (!ASSETS.contains(name)) {
                reply(exchange, 404, "text/plain", "Not found");
                return;
            }
            try (InputStream in = plugin.getResource("editor/" + name)) {
                if (in == null) {
                    reply(exchange, 404, "text/plain", "Missing asset");
                    return;
                }
                String type =
                        name.endsWith(".js")
                                ? "application/javascript"
                                : name.endsWith(".css")
                                        ? "text/css"
                                        : name.endsWith(".txt") ? "text/plain" : "text/html";
                reply(exchange, 200, type, read(in, 2 * 1024 * 1024));
            }
        } catch (Exception ex) {
            try {
                reply(exchange, 400, "text/plain", String.valueOf(ex.getMessage()));
            } catch (IOException ignored) {
            }
        } finally {
            exchange.close();
        }
    }

    private void api(HttpExchange exchange, String path) throws Exception {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        Session session =
                auth != null && auth.startsWith("Bearer ") ? sessions.get(auth.substring(7)) : null;
        if (session == null || session.expires < System.currentTimeMillis()) {
            reply(exchange, 401, "text/plain", "Session expired. Run /riftadmin editor web again.");
            return;
        }
        String method = exchange.getRequestMethod();
        if (!(path.equals("/api/drafts") && method.equals("GET"))
                && !(path.equals("/api/import") && method.equals("POST"))) {
            reply(exchange, 405, "text/plain", "Unknown API operation");
            return;
        }
        byte[] body =
                method.equals("POST")
                        ? read(exchange.getRequestBody(), 2 * 1024 * 1024)
                        : new byte[0];
        CompletableFuture<String> result = new CompletableFuture<>();
        Bukkit.getScheduler()
                .runTask(
                        plugin,
                        () -> {
                            try {
                                if (sessions.get(auth.substring(7)) != session
                                        || session.expires < System.currentTimeMillis())
                                    throw new IllegalArgumentException(
                                            "Editor session was revoked");
                                if (session.owner != null) {
                                    Player player = Bukkit.getPlayer(session.owner);
                                    if (player == null
                                            || !player.isOnline()
                                            || !player.hasPermission("voidrift.admin"))
                                        throw new IllegalArgumentException(
                                                "Administrator must be online and have"
                                                        + " voidrift.admin");
                                }
                                if (method.equals("POST")) {
                                    boolean replace =
                                            "replace=true"
                                                    .equals(exchange.getRequestURI().getQuery());
                                    result.complete(
                                            String.join(
                                                    ", ",
                                                    repository.importBundle(
                                                            StrictYaml.parse(
                                                                    new String(
                                                                            body,
                                                                            StandardCharsets
                                                                                    .UTF_8)),
                                                            replace)));
                                } else {
                                    List<Map<String, Object>> drafts = new ArrayList<>();
                                    for (String id : repository.ids())
                                        drafts.add(repository.get(id).toMap());
                                    org.bukkit.configuration.file.YamlConfiguration out =
                                            new org.bukkit.configuration.file.YamlConfiguration();
                                    out.set("format", "voidrift-editor");
                                    out.set("version", 4);
                                    out.set("drafts", drafts);
                                    // JSON is emitted without an external JSON dependency.
                                    result.complete(json(DraftSpec.map(out.getValues(false))));
                                }
                            } catch (Exception ex) {
                                result.completeExceptionally(ex);
                            }
                        });
        try {
            reply(
                    exchange,
                    200,
                    path.equals("/api/drafts") ? "application/json" : "text/plain",
                    result.get(10, TimeUnit.SECONDS));
        } catch (TimeoutException ex) {
            reply(
                    exchange,
                    503,
                    "text/plain",
                    "Server is busy. Check draft list before retrying import.");
        } catch (ExecutionException ex) {
            reply(exchange, 400, "text/plain", String.valueOf(ex.getCause().getMessage()));
        }
    }

    private void zip(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders()
                .set("Content-Disposition", "attachment; filename=VoidRift-editor.zip");
        reply(exchange, 200, "application/zip", OfflineEditor.archive(plugin));
    }

    private static byte[] read(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = in.read(buffer)) != -1) {
            if (out.size() + count > max) throw new IOException("File exceeds 2 MiB");
            out.write(buffer, 0, count);
        }
        return out.toByteArray();
    }

    private static void reply(HttpExchange e, int status, String type, String body)
            throws IOException {
        reply(e, status, type, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void reply(HttpExchange e, int status, String type, byte[] body)
            throws IOException {
        e.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        e.sendResponseHeaders(status, body.length);
        e.getResponseBody().write(body);
    }

    public static String json(Object value) {
        if (value == null) return "null";
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        if (value instanceof Map) {
            List<String> entries = new ArrayList<>();
            ((Map<?, ?>) value)
                    .forEach(
                            (key, item) ->
                                    entries.add(json(String.valueOf(key)) + ":" + json(item)));
            return "{" + String.join(",", entries) + "}";
        }
        if (value instanceof Iterable) {
            List<String> entries = new ArrayList<>();
            for (Object item : (Iterable<?>) value) entries.add(json(item));
            return "[" + String.join(",", entries) + "]";
        }
        StringBuilder text = new StringBuilder("\"");
        for (char c : String.valueOf(value).toCharArray()) {
            if (c == '"' || c == '\\') text.append('\\').append(c);
            else if (c < 32) text.append(String.format("\\u%04x", (int) c));
            else text.append(c);
        }
        return text.append('"').toString();
    }

    public synchronized void close() {
        sessions.clear();
        if (server != null) server.stop(0);
        if (executor != null) executor.shutdownNow();
        server = null;
    }

    private static final class Session {
        final UUID owner;
        final long expires;

        Session(UUID owner, long expires) {
            this.owner = owner;
            this.expires = expires;
        }
    }
}
