package me.reil.voidrift.draft;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.config.*;

import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Durable drafts are separate from runnable configuration; importing never enables an event. */
public final class DraftRepository {
    private final VoidRiftPlugin plugin;
    private final File folder, file;

    public DraftRepository(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        folder = plugin.getDataFolder();
        file = new File(folder, "drafts.yml");
    }

    private YamlConfiguration read() {
        return file.exists() ? StrictYaml.load(file) : empty("drafts");
    }

    private static YamlConfiguration empty(String root) {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.createSection(root);
        return cfg;
    }

    private void save(YamlConfiguration cfg) throws IOException {
        YamlFiles.save(file, cfg);
    }

    public List<String> ids() {
        ConfigurationSection s = read().getConfigurationSection("drafts");
        return s == null ? Collections.emptyList() : new ArrayList<>(s.getKeys(false));
    }

    private String root(String id) {
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}"))
            throw new IllegalArgumentException("Неверный ID черновика");
        return "drafts." + id;
    }

    public DraftSpec get(String id) {
        ConfigurationSection spec = read().getConfigurationSection(root(id) + ".spec");
        if (spec == null) throw new IllegalArgumentException("Черновик не найден: " + id);
        return new DraftSpec(DraftSpec.map(spec.getValues(false)));
    }

    public List<String> importFile(String name, boolean replace) throws IOException {
        return importBundle(readImportFile(name), replace);
    }

    public List<String> importFiles() throws IOException {
        File directory = new File(folder, "imports");
        Files.createDirectories(directory.toPath());
        File[] entries = directory.listFiles();
        List<String> names = new ArrayList<>();
        if (entries != null)
            for (File entry : entries)
                if (entry.isFile()
                        && entry.getName()
                                .matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}\\.(?:json|yml|yaml)"))
                    names.add(entry.getName());
        Collections.sort(names);
        return names;
    }

    public List<String> inspectImportFile(String name) throws IOException {
        YamlConfiguration bundle = readImportFile(name);
        if (!"voidrift-drafts".equals(bundle.getString("format"))
                || !Arrays.asList(1, 2, 3, 4, 5, 6, 7, 8, 9).contains(bundle.getInt("version")))
            throw new IllegalArgumentException("Ожидается пакет voidrift-drafts версии 1–8");
        List<Map<?, ?>> values = bundle.getMapList("drafts");
        if (values.isEmpty() || values.size() > 64)
            throw new IllegalArgumentException("Пакет должен содержать 1–64 черновика");
        List<String> ids = new ArrayList<>();
        for (Map<?, ?> value : values) {
            String id = new DraftSpec(value).id;
            if (ids.contains(id))
                throw new IllegalArgumentException("В пакете повторяется ID: " + id);
            ids.add(id);
        }
        return ids;
    }

    private YamlConfiguration readImportFile(String name) throws IOException {
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}\\.(?:json|yml|yaml)"))
            throw new IllegalArgumentException("Укажи имя файла .json/.yml из папки imports");
        Path imports = folder.toPath().resolve("imports");
        Files.createDirectories(imports);
        Path source = imports.resolve(name).toRealPath();
        if (!source.getParent().equals(imports.toRealPath()))
            throw new IllegalArgumentException("Файл должен находиться внутри imports");
        if (Files.size(source) > 2 * 1024 * 1024)
            throw new IllegalArgumentException("Файл больше 2 МБ.");
        return StrictYaml.load(source.toFile());
    }

    public List<String> importBundle(YamlConfiguration bundle, boolean replace) throws IOException {
        if (!"voidrift-drafts".equals(bundle.getString("format"))
                || !Arrays.asList(1, 2, 3, 4, 5, 6, 7, 8, 9).contains(bundle.getInt("version")))
            throw new IllegalArgumentException("Ожидается пакет voidrift-drafts версии 1–8");
        Object raw = bundle.get("drafts");
        if (!(raw instanceof List) || ((List<?>) raw).isEmpty() || ((List<?>) raw).size() > 64)
            throw new IllegalArgumentException("Пакет должен содержать 1–64 черновика");
        List<DraftSpec> specs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        YamlConfiguration next = read();
        for (Object value : (List<?>) raw) {
            if (!(value instanceof Map))
                throw new IllegalArgumentException("Неверная запись черновика");
            DraftSpec spec = new DraftSpec((Map<?, ?>) value);
            if (!seen.add(spec.id))
                throw new IllegalArgumentException("В пакете повторяется ID: " + spec.id);
            if (next.contains(root(spec.id)) && !replace)
                throw new IllegalArgumentException(
                        "ID уже есть: "
                                + spec.id
                                + ". Для замены добавь replace к команде импорта");
            specs.add(spec);
        }
        for (DraftSpec spec : specs) {
            // Stable point names retain their binding when rules or rewards change.
            Map<String, Object> kept = new LinkedHashMap<>();
            ConfigurationSection old = next.getConfigurationSection(root(spec.id) + ".bindings");
            ConfigurationSection oldSpec = next.getConfigurationSection(root(spec.id) + ".spec");
            if (old != null
                    && oldSpec != null
                    && new DraftSpec(DraftSpec.map(oldSpec.getValues(false))).global == spec.global)
                for (String key : spec.points.keySet())
                    if (old.isConfigurationSection(key))
                        kept.put(key, DraftSpec.plain(old.getConfigurationSection(key)));
            Object versions = next.get(root(spec.id) + ".versions");
            next.set(root(spec.id), null);
            next.set(root(spec.id) + ".spec", spec.toMap());
            next.set(root(spec.id) + ".bindings", kept);
            if (versions != null) next.set(root(spec.id) + ".versions", versions);
        }
        ConfigurationSection all = next.getConfigurationSection("drafts");
        if (all.getKeys(false).size() > 256)
            throw new IllegalArgumentException("Не больше 256 сохранённых черновиков");
        save(next);
        return new ArrayList<>(seen);
    }

    public List<String> pending(String id) {
        DraftSpec spec = get(id);
        YamlConfiguration cfg = read();
        List<String> pending = new ArrayList<>();
        for (String key : spec.points.keySet())
            if (!cfg.isConfigurationSection(root(id) + ".bindings." + key)) pending.add(key);
        return pending;
    }

    public String bindNext(String id, String requested, Location at) throws IOException {
        DraftSpec spec = get(id);
        List<String> pending = pending(id);
        String point = requested;
        if (point == null) {
            if (pending.isEmpty()) throw new IllegalArgumentException("Все точки уже заданы");
            point = pending.get(0);
        }
        if (!spec.points.containsKey(point))
            throw new IllegalArgumentException("Неизвестная точка: " + point);
        if (at == null
                || at.getWorld() == null
                || !Double.isFinite(at.getX())
                || !Double.isFinite(at.getY())
                || !Double.isFinite(at.getZ()))
            throw new IllegalArgumentException("Недоступное положение игрока");
        YamlConfiguration cfg = read();
        String base = root(id) + ".bindings";
        if (!point.equals("entry") && !point.equals("arena_min")) {
            ConfigurationSection min = cfg.getConfigurationSection(base + ".arena_min");
            if (min != null && !at.getWorld().getName().equals(min.getString("world")))
                throw new IllegalArgumentException("Эта точка должна находиться в мире арены");
        }
        cfg.set(base + "." + point, null);
        cfg.createSection(base + "." + point, location(at));
        checkGeometry(cfg.getConfigurationSection(base), false);
        save(cfg);
        return point;
    }

    public String undo(String id) throws IOException {
        return undo(id, null);
    }

    /** Reopen one step without deleting any later bindings. */
    public String undo(String id, String requested) throws IOException {
        DraftSpec spec = get(id);
        YamlConfiguration cfg = read();
        ConfigurationSection bindings = cfg.getConfigurationSection(root(id) + ".bindings");
        if (bindings == null || bindings.getKeys(false).isEmpty())
            throw new IllegalArgumentException("Пока нет привязанных точек");
        List<String> keys = new ArrayList<>(bindings.getKeys(false));
        String key = requested == null ? keys.get(keys.size() - 1) : requested;
        if (!spec.points.containsKey(key) || !bindings.isConfigurationSection(key))
            throw new IllegalArgumentException("Эта точка ещё не задана: " + key);
        bindings.set(key, null);
        save(cfg);
        return key;
    }

    public String position(String id, String key) {
        if (!get(id).points.containsKey(key))
            throw new IllegalArgumentException("Неизвестная точка: " + key);
        ConfigurationSection point = read().getConfigurationSection(root(id) + ".bindings." + key);
        if (point == null) return "не задана";
        return String.format(
                Locale.ROOT,
                "%s: %.1f, %.1f, %.1f",
                point.getString("world"),
                point.getDouble("x"),
                point.getDouble("y"),
                point.getDouble("z"));
    }

    private void checkGeometry(ConfigurationSection b, boolean complete) {
        if (b == null) return;
        ConfigurationSection min = b.getConfigurationSection("arena_min"),
                max = b.getConfigurationSection("arena_max");
        if (min == null || max == null) return;
        if (!Objects.equals(min.getString("world"), max.getString("world")))
            throw new IllegalArgumentException("Углы арены должны находиться в одном мире");
        if (Math.abs(min.getDouble("x") - max.getDouble("x")) < 2
                || Math.abs(min.getDouble("z") - max.getDouble("z")) < 2
                || Math.abs(min.getDouble("y") - max.getDouble("y")) < 2)
            throw new IllegalArgumentException(
                    "Отметь противоположные углы объёма арены: минимум 2 блока по каждой оси");
        for (String key : b.getKeys(false)) {
            if (key.equals("entry") || key.startsWith("entry_") || key.startsWith("arena_"))
                continue;
            ConfigurationSection p = b.getConfigurationSection(key);
            if (p == null) continue;
            if (!Objects.equals(p.getString("world"), min.getString("world")))
                throw new IllegalArgumentException(key + ": другой мир");
            for (String axis : Arrays.asList("x", "y", "z"))
                if (p.getDouble(axis) < Math.min(min.getDouble(axis), max.getDouble(axis))
                        || p.getDouble(axis) > Math.max(min.getDouble(axis), max.getDouble(axis)))
                    throw new IllegalArgumentException(key + ": точка за границами арены");
        }
    }

    public String revision(String id) {
        YamlConfiguration cfg = read();
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("spec", DraftSpec.plain(cfg.getConfigurationSection(root(id) + ".spec")));
        content.put(
                "bindings", DraftSpec.plain(cfg.getConfigurationSection(root(id) + ".bindings")));
        try {
            byte[] bytes =
                    MessageDigest.getInstance("SHA-256")
                            .digest(
                                    String.valueOf(content)
                                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte value : bytes) hex.append(String.format("%02x", value));
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public String status(String id) {
        List<String> pending = pending(id);
        if (!pending.isEmpty()) return "Нужно привязать: " + pending.size() + " точек";
        File events = new File(folder, "events.yml");
        if (events.exists()
                && revision(id)
                        .equals(
                                StrictYaml.load(events)
                                        .getString("events." + id + ".draft-revision")))
            return "Установлен (включение — отдельной командой)";
        return "Готов к публикации";
    }

    public void publish(String id, boolean replace) throws IOException {
        DraftSpec spec = get(id);
        if (!pending(id).isEmpty())
            throw new IllegalArgumentException("Сначала привяжи все точки: " + pending(id));
        if (!plugin.getEventManager().getActiveEvents().isEmpty())
            throw new IllegalArgumentException(
                    "Дождись завершения активных событий перед публикацией");
        ConfigurationSection bindings = read().getConfigurationSection(root(id) + ".bindings");
        checkGeometry(bindings, true);
        YamlConfiguration events = load("events.yml", "events"),
                arenas = load("arenas.yml", "arenas"),
                portals = load("portals.yml", "portals");
        String eventPath = "events." + id,
                arenaPath = "arenas.vr_" + id,
                portalPath = "portals." + id;
        if (!replace
                && (events.contains(eventPath)
                                && !id.equals(events.getString(eventPath + ".draft-owner"))
                        || spec.spatial
                                && arenas.contains(arenaPath)
                                && !id.equals(arenas.getString(arenaPath + ".draft-owner"))
                        || spec.spatial
                                && portals.contains(portalPath)
                                && !id.equals(portals.getString(portalPath + ".draft-owner"))))
            throw new IllegalArgumentException(
                    "Такой ID уже используется вручную. Для явной замены: publish "
                            + id
                            + " replace");
        Map<String, Object> compiled = spec.compileEvent(bindings);
        compiled.put("draft-revision", revision(id));
        events.set(eventPath, null);
        events.createSection(eventPath, compiled);
        EventSchema.validate(events.getConfigurationSection("events"));
        if (spec.spatial) {
            File runningFile = new File(folder, "events.yml");
            if (runningFile.exists()) {
                YamlConfiguration quiet = StrictYaml.load(runningFile);
                if (quiet.contains(eventPath) && quiet.getBoolean(eventPath + ".enabled", true)) {
                    quiet.set(eventPath + ".enabled", false);
                    YamlFiles.save(runningFile, quiet);
                    plugin.getEventManager().reloadEvents();
                }
            }
            arenas.set(arenaPath, null);
            arenas.set(arenaPath + ".draft-owner", id);
            arenas.set(arenaPath + ".settings.world", bindings.getString("arena_min.world"));
            arenas.set(arenaPath + ".settings.max-mobs", spec.mobs.isEmpty() ? 0 : 20);
            for (Map.Entry<String, Object> setting : spec.arenaSettings.entrySet())
                arenas.set(
                        arenaPath + ".settings." + DraftSpec.ARENA_FIELDS.get(setting.getKey()),
                        setting.getValue());
            arenas.set(
                    arenaPath + ".bounds.pos1",
                    DraftSpec.plain(bindings.getConfigurationSection("arena_min")));
            arenas.set(
                    arenaPath + ".bounds.pos2",
                    DraftSpec.plain(bindings.getConfigurationSection("arena_max")));
            if (spec.arenaOptions.containsKey("modifiers"))
                arenas.set(arenaPath + ".modifiers", spec.arenaOptions.get("modifiers"));
            if (spec.arenaOptions.containsKey("loot-cleanup-delay-seconds"))
                arenas.set(
                        arenaPath + ".loot.cleanup-delay-seconds",
                        spec.arenaOptions.get("loot-cleanup-delay-seconds"));
            List<Map<String, Object>> pools = new ArrayList<>();
            String spawning =
                    spec.event.get("mechanics") instanceof Map
                            ? String.valueOf(
                                    ((Map<?, ?>) spec.event.get("mechanics"))
                                            .getOrDefault("mob-spawning", null))
                            : "INHERIT";
            if (spawning.equals("INHERIT") || spawning.equals("null"))
                spawning = String.valueOf(spec.event.get("type"));
            for (Map<String, Object> mob : spec.mobs) {
                Map<String, Object> pool = new LinkedHashMap<>();
                pool.put("mob-id", mob.get("id"));
                if (mob.containsKey("group-id")) pool.put("group-id", SpawnGroups.key(mob));
                pool.put("spawn-mode", mob.getOrDefault("spawn-mode", "RANDOM"));
                if (mob.containsKey("group-name")) pool.put("group-name", mob.get("group-name"));
                pool.put("mob-type", mob.getOrDefault("provider", "VANILLA"));
                if (mob.containsKey("elite-level")) pool.put("elite-level", mob.get("elite-level"));
                pool.put("model-id", mob.getOrDefault("model-id", ""));
                if (mob.containsKey("name")) pool.put("name", mob.get("name"));
                pool.put("boss", Boolean.TRUE.equals(mob.get("boss")));
                pool.put(
                        "wave", spawning.equals("WAVE_SURVIVAL") ? mob.getOrDefault("wave", 0) : 0);
                pool.put("weight", mob.getOrDefault("weight", 1));
                pools.add(pool);
                arenas.set(
                        arenaPath + ".spawns.by-mob." + SpawnGroups.key(mob) + ".main",
                        DraftSpec.plain(
                                bindings.getConfigurationSection("mob_" + SpawnGroups.key(mob))));
            }
            arenas.set(arenaPath + ".mobs.list", pools);
            if (bindings.contains("control")) {
                arenas.set(
                        arenaPath + ".control.points.main",
                        DraftSpec.plain(bindings.getConfigurationSection("control")));
                Object radius =
                        spec.event.get("control") instanceof Map
                                ? ((Map<?, ?>) spec.event.get("control")).get("radius")
                                : null;
                double controlRadius =
                        radius instanceof Number ? ((Number) radius).doubleValue() : 4;
                if (!Double.isFinite(controlRadius) || controlRadius < 1 || controlRadius > 256)
                    throw new IllegalArgumentException("Радиус зоны: от 1 до 256 блоков");
                arenas.set(arenaPath + ".control.points.main.radius", controlRadius);
            }
            if (bindings.contains("loot")) {
                arenas.set(arenaPath + ".loot.random.enabled", true);
                arenas.set(arenaPath + ".loot.random.mode", "STATIC");
                arenas.set(
                        arenaPath + ".loot.random.static-points.main",
                        DraftSpec.plain(bindings.getConfigurationSection("loot")));
                arenas.set(arenaPath + ".loot.random.table", spec.loot);
            }
            for (Map.Entry<String, Object> setting : spec.chests.entrySet())
                arenas.set(arenaPath + ".loot.random." + setting.getKey(), setting.getValue());
            for (Map.Entry<String, Object> setting : spec.boss.entrySet())
                arenas.set(arenaPath + ".loot.boss." + setting.getKey(), setting.getValue());
            arenas.set(arenaPath + ".loot.types", spec.chestTypes);
            arenas.set(arenaPath + ".loot.random.table", spec.loot);
            // Only symbolic bindings supply coordinates, including when a draft came from runtime.
            arenas.set(arenaPath + ".loot.random.static-points", null);
            arenas.set(arenaPath + ".loot.random.point-types", null);
            if (bindings.contains("loot"))
                arenas.set(
                        arenaPath + ".loot.random.static-points.main",
                        DraftSpec.plain(bindings.getConfigurationSection("loot")));
            Object placements = spec.chests.get("placements");
            if (placements instanceof List)
                for (Object value : (List<?>) placements) {
                    Map<?, ?> point = (Map<?, ?>) value;
                    String key = String.valueOf(point.get("id"));
                    if (bindings.contains("loot_" + key)) {
                        arenas.set(
                                arenaPath + ".loot.random.static-points." + key,
                                DraftSpec.plain(bindings.getConfigurationSection("loot_" + key)));
                        if (point.containsKey("type")
                                && !String.valueOf(point.get("type")).isEmpty())
                            arenas.set(
                                    arenaPath + ".loot.random.point-types." + key,
                                    point.get("type"));
                    }
                }
            arenas.set(
                    arenaPath + ".loot.boss.location",
                    bindings.contains("boss_loot")
                            ? DraftSpec.plain(bindings.getConfigurationSection("boss_loot"))
                            : null);
            arenas.set(
                    arenaPath + ".loot.boss.drop-point",
                    bindings.contains("boss_drop")
                            ? DraftSpec.plain(bindings.getConfigurationSection("boss_drop"))
                            : null);
            portals.set(portalPath, null);
            portals.set(portalPath + ".draft-owner", id);
            portal(
                    portals,
                    portalPath + ".entry",
                    "ENTRY",
                    bindings.getConfigurationSection("entry"),
                    bindings.getConfigurationSection("arrival"));
            if (bindings.contains("exit"))
                portal(
                        portals,
                        portalPath + ".exit",
                        "EXIT",
                        bindings.getConfigurationSection("exit"),
                        bindings.getConfigurationSection("entry"));
            for (Map<String, Object> mob : spec.mobs) {
                int count = ((Number) mob.getOrDefault("extra-spawns", 0)).intValue();
                for (int i = 1; i <= count; i++) {
                    String key = SpawnGroups.key(mob);
                    arenas.set(
                            arenaPath + ".spawns.by-mob." + key + ".extra_" + i,
                            DraftSpec.plain(
                                    bindings.getConfigurationSection(
                                            "mob_" + key + "_extra_" + i)));
                }
            }
            for (Map<String, Object> point :
                    SpatialOptions.list(spec.arenaOptions, "control-points", 16)) {
                String key = String.valueOf(point.get("id"));
                arenas.set(
                        arenaPath + ".control.points." + key,
                        DraftSpec.plain(bindings.getConfigurationSection("control_" + key)));
                arenas.set(
                        arenaPath + ".control.points." + key + ".radius",
                        point.getOrDefault("radius", 4));
            }
            for (String key : Arrays.asList("entry", "exit"))
                if (spec.arenaOptions.get(key + "-portal") instanceof Map)
                    for (Map.Entry<?, ?> option :
                            ((Map<?, ?>) spec.arenaOptions.get(key + "-portal")).entrySet())
                        portals.set(
                                portalPath + "." + key + "." + option.getKey(), option.getValue());
            for (Map<String, Object> point :
                    SpatialOptions.list(spec.arenaOptions, "portals", 16)) {
                String key = portalPath + ".custom_" + point.get("id"),
                        type = String.valueOf(point.getOrDefault("type", "ENTRY")),
                        destination = String.valueOf(point.getOrDefault("destination", "ARRIVAL"));
                ConfigurationSection
                        at = bindings.getConfigurationSection(SpatialOptions.portalPoint(point, 1)),
                        to =
                                bindings.getConfigurationSection(
                                        destination.equals("POINT")
                                                ? SpatialOptions.destinationPoint(point)
                                                : destination.equals("RETURN")
                                                        ? "entry"
                                                        : "arrival");
                portal(portals, key, type, at, to);
                for (String field :
                        Arrays.asList(
                                "trigger-radius",
                                "particle",
                                "preview-seconds",
                                "preview-title",
                                "preview-subtitle",
                                "preview-sound",
                                "preview-sound-volume",
                                "preview-sound-pitch"))
                    if (point.containsKey(field)) portals.set(key + "." + field, point.get(field));
                if (type.equals("DYNAMIC")) {
                    List<Object> locations = new ArrayList<>();
                    int count = ((Number) point.getOrDefault("positions", 1)).intValue();
                    for (int i = 1; i <= count; i++) {
                        ConfigurationSection location =
                                bindings.getConfigurationSection(
                                        SpatialOptions.portalPoint(point, i));
                        if (!Objects.equals(at.getString("world"), location.getString("world")))
                            throw new IllegalArgumentException(
                                    "Все позиции динамического портала должны быть в одном мире");
                        locations.add(DraftSpec.plain(location));
                    }
                    portals.set(key + ".dynamic-locations", locations);
                }
            }
            // The disabled event is committed last: partially written spatial settings cannot
            // auto-start.
            YamlFiles.save(new File(folder, "arenas.yml"), arenas);
            YamlFiles.save(new File(folder, "portals.yml"), portals);
            plugin.getArenaManager().reloadArenas();
            plugin.getPortalManager().reloadPortals();
        }
        YamlFiles.save(new File(folder, "events.yml"), events);
        plugin.getEventManager().reloadEvents();
        rememberVersion(id);
    }

    public List<Map<String, Object>> versions(String id) {
        Object raw = read().get(root(id) + ".versions");
        List<Map<String, Object>> result = new ArrayList<>();
        if (raw instanceof List)
            for (Object value : (List<?>) raw)
                if (value instanceof Map) result.add(DraftSpec.map((Map<?, ?>) value));
        return result;
    }

    private void rememberVersion(String id) throws IOException {
        YamlConfiguration cfg = read();
        List<Map<String, Object>> versions = versions(id);
        String revision = revision(id);
        if (!versions.isEmpty()
                && revision.equals(versions.get(versions.size() - 1).get("revision"))) return;
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("revision", revision);
        version.put("time", System.currentTimeMillis());
        version.put("spec", DraftSpec.plain(cfg.getConfigurationSection(root(id) + ".spec")));
        version.put(
                "bindings", DraftSpec.plain(cfg.getConfigurationSection(root(id) + ".bindings")));
        versions.add(version);
        while (versions.size() > 20) versions.remove(0);
        cfg.set(root(id) + ".versions", versions);
        save(cfg);
    }

    public void restoreVersion(String id, int index) throws IOException {
        List<Map<String, Object>> versions = versions(id);
        if (index < 0 || index >= versions.size())
            throw new IllegalArgumentException("Версия не найдена");
        Map<String, Object> version = versions.get(index);
        DraftSpec spec = new DraftSpec((Map<?, ?>) version.get("spec"));
        YamlConfiguration cfg = read();
        cfg.set(root(id) + ".spec", spec.toMap());
        cfg.set(root(id) + ".bindings", version.get("bindings"));
        save(cfg);
    }

    private YamlConfiguration load(String name, String root) {
        File source = new File(folder, name);
        return source.exists() ? StrictYaml.load(source) : empty(root);
    }

    private static void portal(
            YamlConfiguration cfg,
            String root,
            String type,
            ConfigurationSection at,
            ConfigurationSection destination) {
        cfg.set(root + ".type", type);
        cfg.set(root + ".world", at.getString("world"));
        cfg.set(root + ".location", DraftSpec.plain(at));
        cfg.set(root + ".destination", DraftSpec.plain(destination));
        cfg.set(root + ".trigger-radius", 1.5);
    }

    private static Map<String, Object> location(Location at) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("world", at.getWorld().getName());
        p.put("x", at.getX());
        p.put("y", at.getY());
        p.put("z", at.getZ());
        p.put("yaw", at.getYaw());
        p.put("pitch", at.getPitch());
        return p;
    }
}
