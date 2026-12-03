package me.reil.voidrift.loot;

import me.reil.voidrift.VoidRiftPlugin;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.*;
import java.util.*;

/** Optional model overlay. The real chest and its access/loot rules remain authoritative. */
public final class FantasyBossChests implements Listener {
    private final VoidRiftPlugin plugin;
    private final LootChestManager loot;
    private final Map<Location, Model> models = new LinkedHashMap<>();
    private final Set<UUID> accepted = new HashSet<>();
    private final boolean enabled;
    private final BukkitTask task;
    private boolean warned;
    private int ticks;
    private static final String TAG = "voidrift_boss_chest_visual";

    public FantasyBossChests(VoidRiftPlugin plugin, LootChestManager loot) {
        this.plugin = plugin;
        this.loot = loot;
        boolean supported;
        try {
            EntityType.valueOf("ITEM_DISPLAY");
            Class.forName("org.joml.Quaternionf");
            supported = true;
        } catch (Exception ex) {
            supported = false;
        }
        enabled = supported && plugin.getConfig().getBoolean("boss-chest-visuals.enabled", false);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (enabled) {
            for (World world : Bukkit.getWorlds())
                for (Entity entity : world.getEntities())
                    if (entity.getScoreboardTags().contains(TAG)) entity.remove();
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
        } else task = null;
    }

    public boolean hasAcceptedPack(Player player){return accepted.contains(player.getUniqueId());}

    public void preview(org.bukkit.command.CommandSender sender) {
        if (!sender.hasPermission("voidrift.admin")) return;
        if (!(sender instanceof Player)) {
            sender.sendMessage("Команда доступна игроку в мире.");
            return;
        }
        Player player = (Player) sender;
        if (!enabled) {
            player.sendMessage(
                    "Включи boss-chest-visuals.enabled. Для модели нужна версия"
                            + " 1.21.4+ и ресурспак.");
            return;
        }
        if (!accepted.contains(player.getUniqueId())) {
            player.sendMessage("Сначала прими ресурспак сервера с моделью сундука.");
            return;
        }
        org.bukkit.util.Vector direction = player.getLocation().getDirection().setY(0);
        if (direction.lengthSquared() < .0001) direction = new org.bukkit.util.Vector(0, 0, 1);
        Location at = player.getLocation().add(direction.normalize().multiply(2));
        if (models.containsKey(at.getBlock().getLocation())) {
            player.sendMessage("Здесь уже стоит модель сундука. Отойди немного.");
            return;
        }
        for (Model model : new ArrayList<>(models.values())) if (model.preview) remove(model.at);
        add(at, true);
        if (!models.containsKey(at.getBlock().getLocation())) {
            player.sendMessage(
                    "Модель не удалось создать. Подробности записаны в журнал" + " сервера.");
            return;
        }
        player.sendMessage(
                "Сундук для проверки на 60 секунд: нажми по нему правой кнопкой"
                        + " мыши. Крышка откроется вместе с пустым окном и закроется"
                        + " после выхода. Наград нет, блоки мира не меняются.");
        return;
    }

    public void add(Location at) {
        add(at, false);
    }

    private void add(Location at, boolean preview) {
        if (!enabled) return;
        Location key = at.getBlock().getLocation();
        remove(key);
        Entity body = null, lid = null, hitbox = null;
        try {
            body = part(key.clone().add(.5, .5, .5), "body", 97001);
            lid = part(key.clone().add(.5, .625, .9375), "lid", 97002);
            org.bukkit.inventory.Inventory inventory = null;
            if (preview) {
                hitbox =
                        key.getWorld()
                                .spawnEntity(
                                        key.clone().add(.5, 0, .5),
                                        EntityType.valueOf("INTERACTION"));
                hitbox.setPersistent(false);
                hitbox.addScoreboardTag(TAG);
                Class<?> interaction = Class.forName("org.bukkit.entity.Interaction");
                interaction.getMethod("setInteractionWidth", float.class).invoke(hitbox, 1.35f);
                interaction.getMethod("setInteractionHeight", float.class).invoke(hitbox, 1.05f);
                interaction.getMethod("setResponsive", boolean.class).invoke(hitbox, true);
                inventory = Bukkit.createInventory(null, 27, "Предпросмотр сундука — без награды");
            }
            Model model = new Model(key, body, lid, hitbox, inventory, preview, ticks + 1200);
            rotate(lid, 0);
            models.put(key, model);
            for (Player player : Bukkit.getOnlinePlayers()) sync(player, model);
        } catch (Exception ex) {
            if (body != null) body.remove();
            if (lid != null) lid.remove();
            if (hitbox != null) hitbox.remove();
            if (!warned) {
                plugin.getLogger()
                        .warning(
                                "Fantasy chest models unavailable; using normal chests: "
                                        + ex.getMessage());
                warned = true;
            }
        }
    }

    private Entity part(Location at, String name, int customData) throws Exception {
        Entity entity = at.getWorld().spawnEntity(at, EntityType.valueOf("ITEM_DISPLAY"));
        try {
            entity.setPersistent(false);
            entity.setInvulnerable(true);
            entity.setGravity(false);
            entity.addScoreboardTag(TAG);
            ItemStack item = new ItemStack(Material.PAPER);
            ItemMeta meta = item.getItemMeta();
            meta.setCustomModelData(customData);
            // New item-model components avoid overriding any other plugin's PAPER model.
            applyItemModel(meta, new NamespacedKey("voidrift", "boss_chest/" + name));
            item.setItemMeta(meta);
            Class<?> display = Class.forName("org.bukkit.entity.ItemDisplay");
            display.getMethod("setItemStack", ItemStack.class).invoke(entity, item);
            Class<?> transform =
                    Class.forName("org.bukkit.entity.ItemDisplay$ItemDisplayTransform");
            Object fixed = transform.getField("FIXED").get(null);
            display.getMethod("setItemDisplayTransform", transform).invoke(entity, fixed);
            Class<?> base = Class.forName("org.bukkit.entity.Display");
            base.getMethod("setInterpolationDuration", int.class).invoke(entity, 2);
            base.getMethod("setViewRange", float.class).invoke(entity, 1f);
            base.getMethod("setShadowRadius", float.class).invoke(entity, 0f);
            Class<?> brightness = Class.forName("org.bukkit.entity.Display$Brightness");
            base.getMethod("setBrightness", brightness)
                    .invoke(
                            entity,
                            brightness.getConstructor(int.class, int.class).newInstance(15, 15));
            return entity;
        } catch (Exception ex) {
            entity.remove();
            throw ex;
        }
    }

    private static void applyItemModel(ItemMeta meta, NamespacedKey model) throws Exception {
        // CraftMetaItem is package-private on modern Paper; invoke its public interface.
        ItemMeta.class.getMethod("setItemModel", NamespacedKey.class).invoke(meta, model);
    }

    private static void rotate(Entity lid, float angle) throws Exception {
        Class<?> vector = Class.forName("org.joml.Vector3f");
        Class<?> quaternion = Class.forName("org.joml.Quaternionf");
        Class<?> transformation = Class.forName("org.bukkit.util.Transformation");
        Object rotation = quaternion.getConstructor().newInstance();
        quaternion.getMethod("rotateX", float.class).invoke(rotation, angle);
        Object state =
                transformation
                        .getConstructor(vector, quaternion, vector, quaternion)
                        .newInstance(
                                vector.getConstructor().newInstance(),
                                rotation,
                                vector.getConstructor(float.class).newInstance(1f),
                                quaternion.getConstructor().newInstance());
        Class<?> display = Class.forName("org.bukkit.entity.Display");
        display.getMethod("setInterpolationDelay", int.class).invoke(lid, 0);
        display.getMethod("setTransformation", transformation).invoke(lid, state);
    }

    private void tick() {
        ticks += 2;
        for (Model model : new ArrayList<>(models.values())) {
            if (model.preview) {
                if (ticks >= model.expires && model.viewers.isEmpty()) {
                    remove(model.at);
                    continue;
                }
            }
            if (!model.body.isValid() || !model.lid.isValid()) {
                remove(model.at);
                continue;
            }
            float target = model.viewers.isEmpty() ? 0f : 1f;
            if (model.progress != target) {
                model.progress =
                        target > model.progress
                                ? Math.min(1, model.progress + 1f / 7)
                                : Math.max(0, model.progress - 1f / 7);
                try {
                    rotate(model.lid, lidAngle(model.progress));
                } catch (Exception ex) {
                    remove(model.at);
                    continue;
                }
            }
            if (ticks % 20 == 0)
                for (Player player : Bukkit.getOnlinePlayers()) sync(player, model);
        }
    }

    public static float lidAngle(float progress) {
        float p = Math.max(0, Math.min(1, progress));
        return (float) Math.toRadians(100) * (1 - (1 - p) * (1 - p) * (1 - p));
    }

    private void sync(Player player, Model model) {
        boolean show = accepted.contains(player.getUniqueId());
        try {
            Method visibility =
                    Player.class.getMethod(
                            show ? "showEntity" : "hideEntity",
                            org.bukkit.plugin.Plugin.class,
                            Entity.class);
            visibility.invoke(player, plugin, model.body);
            visibility.invoke(player, plugin, model.lid);
            if (model.hitbox != null) visibility.invoke(player, plugin, model.hitbox);
            if (!model.preview
                    && player.getWorld().equals(model.at.getWorld())
                    && player.getLocation().distanceSquared(model.at) < 4096)
                player.sendBlockChange(
                        model.at,
                        show
                                ? Material.BARRIER.createBlockData()
                                : model.at.getBlock().getBlockData());
        } catch (Exception ignored) {
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void pack(PlayerResourcePackStatusEvent event) {
        String expected = plugin.getConfig().getString("boss-chest-visuals.accepted-pack-id", "");
        if (!expected.isEmpty()) {
            try {
                if (!expected.equalsIgnoreCase(
                        String.valueOf(
                                PlayerResourcePackStatusEvent.class
                                        .getMethod("getID")
                                        .invoke(event)))) return;
            } catch (Exception ex) {
                return;
            }
        }
        if (event.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED)
            accepted.add(event.getPlayer().getUniqueId());
        else if (event.getStatus().name().contains("DECLINED")
                || event.getStatus().name().contains("FAILED")
                || event.getStatus().name().equals("DISCARDED")
                || event.getStatus().name().equals("INVALID_URL"))
            accepted.remove(event.getPlayer().getUniqueId());
        for (Model model : models.values()) sync(event.getPlayer(), model);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void open(InventoryOpenEvent event) {
        Model model = inventoryModel(event.getInventory());
        if (model != null) model.viewers.add(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void close(InventoryCloseEvent event) {
        Model model = inventoryModel(event.getInventory());
        if (model != null) model.viewers.remove(event.getPlayer().getUniqueId());
    }

    private Model inventoryModel(org.bukkit.inventory.Inventory inventory) {
        if (inventory == null) return null;
        for (Model model : models.values()) if (model.inventory == inventory) return model;
        Location at = loot.inventoryLocation(inventory);
        return at == null ? null : models.get(at.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void clickPreview(PlayerInteractEntityEvent event) {
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        for (Model model : models.values())
            if (model.hitbox != null && model.hitbox.equals(event.getRightClicked())) {
                event.setCancelled(true);
                if (event.getPlayer().hasPermission("voidrift.admin")
                        && accepted.contains(event.getPlayer().getUniqueId()))
                    event.getPlayer().openInventory(model.inventory);
                return;
            }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void clickPreviewAt(PlayerInteractAtEntityEvent event) {
        clickPreview(event);
    }

    @EventHandler(ignoreCancelled = true)
    public void protectPreview(InventoryClickEvent event) {
        Model model = inventoryModel(event.getView().getTopInventory());
        if (model != null && model.preview) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void protectPreviewDrag(InventoryDragEvent event) {
        Model model = inventoryModel(event.getView().getTopInventory());
        if (model != null && model.preview) event.setCancelled(true);
    }

    @EventHandler
    public void join(PlayerJoinEvent event) {
        accepted.remove(event.getPlayer().getUniqueId());
        Bukkit.getScheduler()
                .runTask(
                        plugin,
                        () -> {
                            for (Model model : models.values()) sync(event.getPlayer(), model);
                        });
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        accepted.remove(event.getPlayer().getUniqueId());
        for (Model model : models.values()) model.viewers.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void loaded(org.bukkit.event.world.ChunkLoadEvent event) {
        for (Entity entity : event.getChunk().getEntities())
            if (entity.getScoreboardTags().contains(TAG)
                    && models.values().stream()
                            .noneMatch(
                                    m ->
                                            m.body.equals(entity)
                                                    || m.lid.equals(entity)
                                                    || entity.equals(m.hitbox))) entity.remove();
    }

    public void remove(Location at) {
        if (!enabled) return;
        Model model = models.remove(at.getBlock().getLocation());
        if (model == null) return;
        model.body.remove();
        model.lid.remove();
        if (model.hitbox != null) model.hitbox.remove();
        if (model.inventory != null) {
            for (HumanEntity viewer : new ArrayList<>(model.inventory.getViewers()))
                viewer.closeInventory();
            model.inventory.clear();
        }
        for (Player player : Bukkit.getOnlinePlayers())
            if (player.getWorld().equals(at.getWorld()))
                player.sendBlockChange(model.at, model.at.getBlock().getBlockData());
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (Location at : new ArrayList<>(models.keySet())) remove(at);
        accepted.clear();
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void unload(org.bukkit.event.world.WorldUnloadEvent event) {
        for(Location at:new ArrayList<>(models.keySet()))if(event.getWorld().equals(at.getWorld()))remove(at);
    }

    private static final class Model {
        final Location at;
        final Entity body, lid, hitbox;
        final org.bukkit.inventory.Inventory inventory;
        final Set<UUID> viewers = new HashSet<>();
        final boolean preview;
        final int expires;
        float progress;

        Model(
                Location at,
                Entity body,
                Entity lid,
                Entity hitbox,
                org.bukkit.inventory.Inventory inventory,
                boolean preview,
                int expires) {
            this.at = at;
            this.body = body;
            this.lid = lid;
            this.hitbox = hitbox;
            this.inventory = inventory;
            this.preview = preview;
            this.expires = expires;
        }
    }
}
