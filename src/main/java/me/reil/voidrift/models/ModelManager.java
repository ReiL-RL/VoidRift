package me.reil.voidrift.models;

import me.reil.voidrift.VoidRiftPlugin;

import net.enelson.sopli.lib.models.*;

import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Definitions are reusable; saved scenery and transient plugin-owned event models stay separate.
 */
public final class ModelManager implements Listener, AutoCloseable {
    private final VoidRiftPlugin plugin;
    private final File file, placementsFile;
    private final NamespacedKey placerKey;
    private YamlConfiguration config;
    private byte[] revision;
    private final Map<UUID, Long> clicks = new HashMap<>();
    private Map<String, ModelDefinition> definitions = new LinkedHashMap<>();
    private final Map<String, Saved> saved = new LinkedHashMap<>();
    private final Map<String, AnimatedModel> live = new LinkedHashMap<>();

    private static final class Saved {
        String id, world;
        double x, y, z;
        float yaw;

        Location location() {
            World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z, yaw, 0);
        }
    }

    public ModelManager(VoidRiftPlugin plugin) throws IOException {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "models.yml");
        placementsFile = new File(plugin.getDataFolder(), "models-placed.yml");
        placerKey = new NamespacedKey(plugin, "model_placer");
        if (!file.exists()) plugin.saveResource("models.yml", false);
        reload();
        if (placementsFile.exists()) {
            YamlConfiguration stored = load(placementsFile);
            ConfigurationSection all = stored.getConfigurationSection("placed");
            if (all != null)
                for (String key : all.getKeys(false)) {
                    ConfigurationSection s = all.getConfigurationSection(key);
                    if (s == null) throw new IOException("Invalid saved model: " + key);
                    Saved at = new Saved();
                    at.id = s.getString("model", "");
                    at.world = s.getString("world", "");
                    at.x = s.getDouble("x");
                    at.y = s.getDouble("y");
                    at.z = s.getDouble("z");
                    at.yaw = (float) s.getDouble("yaw");
                    if (!Double.isFinite(at.x)
                            || !Double.isFinite(at.y)
                            || !Double.isFinite(at.z)
                            || !Float.isFinite(at.yaw))
                        throw new IOException("Invalid saved model position: " + key);
                    saved.put(key, at);
                }
        }
        if (AnimatedModel.supported()) {
            for (World world : Bukkit.getWorlds())
                for (Entity entity : world.getEntities())
                    if (entity.getScoreboardTags().contains("soplib_model:" + plugin.getName()))
                        entity.remove();
            for (String key : saved.keySet()) restore(key);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private static YamlConfiguration load(File file) throws IOException {
        YamlConfiguration cfg = new YamlConfiguration();
        try {
            cfg.load(file);
        } catch (org.bukkit.configuration.InvalidConfigurationException ex) {
            throw new IOException("Invalid YAML: " + file.getName() + ": " + ex.getMessage(), ex);
        }
        return cfg;
    }

    private Map<String, ModelDefinition> parse(YamlConfiguration next) {
        Map<String, ModelDefinition> result = new LinkedHashMap<>();
        ConfigurationSection models = next.getConfigurationSection("models");
        if (models == null) return result;
        if (models.getKeys(false).size() > 256)
            throw new IllegalArgumentException("Maximum 256 models");
        for (String id : models.getKeys(false)) {
            ConfigurationSection cfg = models.getConfigurationSection(id);
            if (cfg == null) throw new IllegalArgumentException("Invalid model " + id);
            result.put(
                    id,
                    ModelDefinition.read(
                            id,
                            cfg,
                            part -> {
                                String block = part.getString("block-id", "").trim();
                                return block.isEmpty()
                                        ? ModelItems.read(part)
                                        : plugin.getSopCustomBlocksHook().getItem(block);
                            }));
        }
        return result;
    }

    public void reload() throws IOException {
        byte[] expected = Files.readAllBytes(file.toPath());
        YamlConfiguration next = load(file);
        Map<String, ModelDefinition> parsed = parse(next);
        if (!Arrays.equals(expected, Files.readAllBytes(file.toPath())))
            throw new IOException("models.yml changed while loading; retry reload");
        config = next;
        definitions = parsed;
        revision = expected;
        for (String key : new ArrayList<>(live.keySet())) refresh(key);
    }

    public Set<String> ids() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(definitions.keySet()));
    }

    public String name(String id) {
        return config.getString("models." + id + ".name", id);
    }

    public ConfigurationSection section(String id) {
        if (!definitions.containsKey(id))
            throw new IllegalArgumentException("Неизвестная модель: " + id);
        return config.getConfigurationSection("models." + id);
    }

    public ModelDefinition definition(String id) {
        ModelDefinition result = definitions.get(id);
        if (result == null) throw new IllegalArgumentException("Неизвестная модель: " + id);
        return result;
    }

    public AnimatedModel spawn(String id, Location at, Plugin owner) {
        return AnimatedModel.spawn(owner, at, definition(id), false);
    }

    /** Optional animation binding; unknown administrator blocks keep their original visual. */
    public String animationForBlock(String blockId) {
        for (String id : definitions.keySet())
            if (blockId.equals(config.getString("models." + id + ".custom-block", ""))) return id;
        return null;
    }

    public void update(String id, String path, Object value) throws IOException {
        if (!definitions.containsKey(id)) throw new IllegalArgumentException("Неизвестная модель");
        YamlConfiguration next = new YamlConfiguration();
        try {
            next.loadFromString(config.saveToString());
        } catch (Exception ex) {
            throw new IOException(ex);
        }
        next.set("models." + id + "." + path, value);
        commit(next);
    }

    public void create(String id) throws IOException {
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,63}") || definitions.containsKey(id))
            throw new IllegalArgumentException(
                    "ID занят или неверен: строчная латиница, цифры, _ и -");
        YamlConfiguration next = new YamlConfiguration();
        try {
            next.loadFromString(config.saveToString());
        } catch (Exception ex) {
            throw new IOException(ex);
        }
        String p = "models." + id;
        next.set(p + ".name", id);
        next.set(p + ".parts.body.material", "CHEST");
        commit(next);
    }

    public void copy(String source, String id) throws IOException {
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,63}") || definitions.containsKey(id))
            throw new IllegalArgumentException("ID занят или неверен");
        ConfigurationSection original = section(source);
        YamlConfiguration next = new YamlConfiguration();
        try {
            next.loadFromString(config.saveToString());
        } catch (Exception ex) {
            throw new IOException(ex);
        }
        next.createSection("models." + id, plain(original));
        next.set("models." + id + ".name", name(source) + " — копия");
        commit(next);
    }

    private static Map<String, Object> plain(ConfigurationSection section) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : section.getValues(false).entrySet())
            out.put(
                    e.getKey(),
                    e.getValue() instanceof ConfigurationSection
                            ? plain((ConfigurationSection) e.getValue())
                            : e.getValue());
        return out;
    }

    private void commit(YamlConfiguration next) throws IOException {
        // Bukkit stores set(path, Map) as a raw map until a YAML round trip.
        try {
            next.loadFromString(next.saveToString());
        } catch (org.bukkit.configuration.InvalidConfigurationException ex) {
            throw new IOException(ex);
        }
        Map<String, ModelDefinition> parsed = parse(next);
        if (!Arrays.equals(revision, Files.readAllBytes(file.toPath())))
            throw new IllegalArgumentException(
                    "models.yml изменён извне. Сначала выполни /riftadmin → Модели и декорации →"
                        + " Перечитать модели.");
        save(file, next);
        revision = Files.readAllBytes(file.toPath());
        config = next;
        definitions = parsed;
        for (String key : new ArrayList<>(live.keySet())) refresh(key);
    }

    public void addPart(String id, String part) throws IOException {
        if (!part.matches("[a-z0-9][a-z0-9_-]{0,47}") || section(id).contains("parts." + part))
            throw new IllegalArgumentException("Имя части занято или неверно");
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("material", "PAPER");
        update(id, "parts." + part, value);
    }

    public void removePart(String id, String part) throws IOException {
        if (section(id).getConfigurationSection("parts").getKeys(false).size() <= 1)
            throw new IllegalArgumentException("Нужна хотя бы одна часть");
        update(id, "parts." + part, null);
    }

    private void refresh(String key) {
        Saved at = saved.get(key);
        AnimatedModel old = live.get(key);
        if (at == null) return;
        try {
            Location location = at.location();
            if (location == null
                    || !location.getWorld()
                            .isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4))
                return;
            AnimatedModel model = AnimatedModel.spawn(plugin, location, definition(at.id), true);
            live.put(key, model);
            if (old != null) old.close();
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Cannot refresh model " + key + ": " + ex.getMessage());
        }
    }

    private void restore(String key) {
        if (live.containsKey(key)) return;
        refresh(key);
    }

    public String place(String id, Location location) throws IOException {
        definition(id);
        if (location == null || location.getWorld() == null)
            throw new IllegalArgumentException("Нужен мир");
        Location at = location.getBlock().getLocation();
        at.setYaw(location.getYaw());
        for (Saved old : saved.values())
            if (old.world.equals(at.getWorld().getName())
                    && (int) old.x == at.getBlockX()
                    && (int) old.y == at.getBlockY()
                    && (int) old.z == at.getBlockZ())
                throw new IllegalArgumentException("В этой точке уже стоит модель");
        if (saved.size() >= 10000)
            throw new IllegalArgumentException("Лимит размещённых моделей: 10000");
        AnimatedModel model = AnimatedModel.spawn(plugin, at, definition(id), true);
        String key = UUID.randomUUID().toString();
        Saved data = new Saved();
        data.id = id;
        data.world = at.getWorld().getName();
        data.x = at.getX();
        data.y = at.getY();
        data.z = at.getZ();
        data.yaw = at.getYaw();
        saved.put(key, data);
        try {
            savePlacements();
            live.put(key, model);
        } catch (IOException ex) {
            saved.remove(key);
            model.close();
            throw ex;
        }
        return key;
    }

    public String nearest(Location at, double maxDistance) {
        String result = null;
        double best = maxDistance * maxDistance;
        for (Map.Entry<String, Saved> entry : saved.entrySet()) {
            Location loc = entry.getValue().location();
            if (loc == null || !loc.getWorld().equals(at.getWorld())) continue;
            double d = loc.distanceSquared(at);
            if (d <= best) {
                best = d;
                result = entry.getKey();
            }
        }
        return result;
    }

    public String describe(String key) {
        Saved s = saved.get(key);
        if (s == null) throw new IllegalArgumentException("Модель уже убрана");
        return name(s.id) + " • " + s.world + " " + (int) s.x + " " + (int) s.y + " " + (int) s.z;
    }

    public void remove(String key) throws IOException {
        Saved data = saved.remove(key);
        if (data == null) return;
        try {
            savePlacements();
        } catch (IOException ex) {
            saved.put(key, data);
            throw ex;
        }
        AnimatedModel model = live.remove(key);
        if (model != null) model.close();
    }

    private void savePlacements() throws IOException {
        YamlConfiguration data = new YamlConfiguration();
        for (Map.Entry<String, Saved> e : saved.entrySet()) {
            Saved s = e.getValue();
            String p = "placed." + e.getKey();
            data.set(p + ".model", s.id);
            data.set(p + ".world", s.world);
            data.set(p + ".x", s.x);
            data.set(p + ".y", s.y);
            data.set(p + ".z", s.z);
            data.set(p + ".yaw", s.yaw);
        }
        save(placementsFile, data);
    }

    private static void save(File file, YamlConfiguration data) throws IOException {
        Path parent = file.toPath().toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, ".models-", ".tmp");
        try {
            Files.write(
                    temp,
                    me.reil.voidrift.config.ConfigDocumentation.annotate(file.getName(), data.saveToString())
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            try {
                Files.move(
                        temp,
                        file.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public ItemStack placer(String id) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "Модель: " + name(id));
        meta.setLore(
                Arrays.asList(
                        ChatColor.GRAY + "ПКМ по блоку — поставить модель.",
                        ChatColor.GRAY + "Только для администратора; блоки мира не меняются."));
        meta.getPersistentDataContainer().set(placerKey, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler(ignoreCancelled = true)
    public void placeItem(PlayerInteractEvent event) {
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND
                || event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK
                || event.getItem() == null
                || !event.getItem().hasItemMeta()) return;
        String id =
                event.getItem()
                        .getItemMeta()
                        .getPersistentDataContainer()
                        .get(placerKey, PersistentDataType.STRING);
        if (id == null) return;
        event.setCancelled(true);
        if (!ModelAccess.admin(event.getPlayer())) return;
        Location at = event.getClickedBlock().getRelative(event.getBlockFace()).getLocation();
        at.setYaw(event.getPlayer().getLocation().getYaw());
        if (!ModelAccess.canBuild(event.getPlayer(), at)) {
            event.getPlayer().sendMessage(ChatColor.RED + "В этой точке размещение запрещено.");
            return;
        }
        try {
            place(id, at);
            event.getPlayer().sendMessage(ChatColor.GREEN + "Модель размещена.");
        } catch (Exception ex) {
            event.getPlayer().sendMessage(ChatColor.RED + ex.getMessage());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void interact(PlayerInteractEntityEvent event) {
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        for (AnimatedModel model : live.values())
            if (model.contains(event.getRightClicked())) {
                event.setCancelled(true);
                long now = System.nanoTime();
                Long last = clicks.get(event.getPlayer().getUniqueId());
                if (last != null && now - last < 150000000L) return;
                clicks.put(event.getPlayer().getUniqueId(), now);
                model.setOpen(!model.isOpen());
                return;
            }
    }

    @EventHandler(ignoreCancelled = true)
    public void interactAt(PlayerInteractAtEntityEvent event) {
        interact(event);
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        clicks.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void protect(EntityDamageEvent event) {
        for (AnimatedModel model : live.values())
            if (model.contains(event.getEntity())) {
                event.setCancelled(true);
                return;
            }
    }

    @EventHandler
    public void chunkLoaded(ChunkLoadEvent event) {
        for (Map.Entry<String, Saved> e : saved.entrySet()) {
            Saved s = e.getValue();
            if (s.world.equals(event.getWorld().getName())
                    && (int) s.x >> 4 == event.getChunk().getX()
                    && (int) s.z >> 4 == event.getChunk().getZ()) restore(e.getKey());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void chunkUnloaded(ChunkUnloadEvent event) {
        for (String key : new ArrayList<>(live.keySet())) {
            Location at = live.get(key).location();
            if (at.getWorld().equals(event.getWorld())
                    && at.getBlockX() >> 4 == event.getChunk().getX()
                    && at.getBlockZ() >> 4 == event.getChunk().getZ()) {
                live.remove(key).close();
            }
        }
    }

    @Override
    public void close() {
        for (AnimatedModel model : live.values()) model.close();
        live.clear();
        HandlerList.unregisterAll(this);
    }
}
