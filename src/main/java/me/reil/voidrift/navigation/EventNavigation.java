package me.reil.voidrift.navigation;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.arena.ArenaDefinition;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.objective.*;
import me.reil.voidrift.portal.PortalType;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/** Optional event navigation. Own compasses never replace or retarget personal items. */
public final class EventNavigation implements Listener, AutoCloseable {
    private final VoidRiftPlugin plugin;
    private final NamespacedKey key;
    private final BukkitTask task;
    private final Set<UUID> fullNotified = new HashSet<>();
    private final Map<UUID, org.bukkit.boss.BossBar> ribbons = new HashMap<>();
    private final Map<UUID, Location> ribbonTargets = new HashMap<>();
    private final BukkitTask ribbonTask;

    public EventNavigation(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        key = new NamespacedKey(plugin, "event_compass");
        Bukkit.getPluginManager().registerEvents(this, plugin);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
        ribbonTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateRibbons, 20L, 2L);
    }

    public static boolean naturalReason(String reason) {
        return Arrays.asList("NATURAL", "CHUNK_GEN", "PATROL", "REINFORCEMENTS").contains(reason);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void spawn(CreatureSpawnEvent event) {
        if (!naturalReason(event.getSpawnReason().name())) return;
        for (ActiveEvent active : plugin.getEventManager().getActiveEvents()) {
            if (!active.getDefinition().isBlockNaturalSpawns() || active.getDefinition().isGlobal())
                continue;
            ArenaDefinition arena =
                    plugin.getArenaManager().getArena(active.getDefinition().getArenaId());
            if (arena != null && arena.isInside(event.getLocation())) {
                event.setCancelled(true);
                return;
            }
        }
    }

    public boolean owned(ItemStack item) {
        return item != null
                && item.hasItemMeta()
                && item.getItemMeta()
                        .getPersistentDataContainer()
                        .has(key, PersistentDataType.STRING);
    }

    private void clear(Player player) {
        clearRibbon(player.getUniqueId());
        clearCompass(player);
    }

    private void clearRibbon(UUID id) {
        ribbonTargets.remove(id);
        org.bukkit.boss.BossBar bar = ribbons.remove(id);
        if (bar != null) bar.removeAll();
    }

    private void clearCompass(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getSize(); i++)
            if (owned(inventory.getItem(i))) inventory.setItem(i, null);
        if (owned(player.getItemOnCursor())) player.setItemOnCursor(null);
        fullNotified.remove(player.getUniqueId());
    }

    public void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            ActiveEvent selected = null;
            for (ActiveEvent active : plugin.getEventManager().getActiveEvents())
                if (!active.getDefinition().getNavigationMode().equals("NONE")
                        && active.isParticipant(player.getUniqueId())) {
                    selected = active;
                    break;
                }
            if (selected == null || player.isDead()) {
                clear(player);
                continue;
            }
            Location target = target(selected, player);
            if (selected.getDefinition().getNavigationMode().equals("HUD")) {
                clearCompass(player);
                if (target == null) clearRibbon(player.getUniqueId());
                else ribbonTargets.put(player.getUniqueId(), target.clone());
                continue;
            }
            clearRibbon(player.getUniqueId());
            ItemStack compass = null;
            int slot = -1;
            for (int i = 0; i < player.getInventory().getSize(); i++) {
                ItemStack item = player.getInventory().getItem(i);
                if (!owned(item)) continue;
                if (compass == null && i < 36) {
                    compass = item;
                    slot = i;
                } else player.getInventory().setItem(i, null);
            }
            if (target == null) {
                // A waiting stage has no destination; keep the most recent useful direction.
                continue;
            }
            if (compass == null) {
                // Prefer a free quick-access slot; never overwrite existing items.
                for (int i = 0; i < 36; i++) {
                    ItemStack item = player.getInventory().getItem(i);
                    if (item == null || item.getType() == Material.AIR) {
                        slot = i;
                        break;
                    }
                }
                if (slot < 0) {
                    if (fullNotified.add(player.getUniqueId()))
                        player.sendMessage("§eОсвободите один слот для компаса события.");
                    continue;
                }
                compass = new ItemStack(Material.COMPASS);
            }
            fullNotified.remove(player.getUniqueId());
            CompassMeta meta = (CompassMeta) compass.getItemMeta();
            meta.getPersistentDataContainer()
                    .set(key, PersistentDataType.STRING, selected.getDefinition().getId());
            meta.setDisplayName("§bКомпас текущей цели");
            meta.setLore(
                    Arrays.asList(
                            "§7Указывает на цель текущего этапа.",
                            "§7После выхода из события исчезнет."));
            meta.setLodestoneTracked(false);
            meta.setLodestone(target);
            compass.setItemMeta(meta);
            player.getInventory().setItem(slot, compass);
        }
    }

    private void updateRibbons() {
        for (UUID id : new ArrayList<>(ribbonTargets.keySet())) {
            Player player = Bukkit.getPlayer(id);
            Location target = ribbonTargets.get(id);
            if (player == null
                    || !player.isOnline()
                    || player.isDead()
                    || !player.getWorld().equals(target.getWorld())) {
                clearRibbon(id);
                continue;
            }
            Location at = player.getLocation();
            String title =
                    NavigationRibbon.title(
                            at.getYaw(),
                            target.getX() - at.getX(),
                            target.getY() - at.getY(),
                            target.getZ() - at.getZ(),
                            plugin.getLootChestManager().hasAcceptedVisualPack(player));
            org.bukkit.boss.BossBar bar = ribbons.get(id);
            if (bar == null) {
                bar =
                        Bukkit.createBossBar(
                                title,
                                org.bukkit.boss.BarColor.WHITE,
                                org.bukkit.boss.BarStyle.SOLID);
                bar.setProgress(0);
                bar.addPlayer(player);
                ribbons.put(id, bar);
            } else bar.setTitle(title);
        }
    }

    private Location target(ActiveEvent event, Player player) {
        String id = event.getDefinition().getId();
        if (event.isFinished()) {
            // Loot first; once opened, navigationChests excludes the claimed personal trophy.
            Location chest =
                    nearest(
                            player,
                            plugin.getLootChestManager()
                                    .navigationChests(id, player.getUniqueId()));
            if (chest != null) return chest;
            List<Location> exits = new ArrayList<>();
            for (me.reil.voidrift.portal.PortalDefinition portal :
                    plugin.getPortalManager().getPortals(id))
                if (portal.getType() == PortalType.EXIT) exits.add(portal.getActiveLocation());
            return nearest(player, exits);
        }
        List<Objective> goals =
                plugin.getObjectiveTracker().getCurrentObjectives(event, player.getUniqueId());
        List<Location> locations = new ArrayList<>();
        for (Objective goal : goals)
            if (goal.getType() == ObjectiveType.REACH_LOCATION)
                locations.add(LocationTarget.parse(goal.getTarget()).location());
        Location destination = nearest(player, locations);
        if (destination != null) return destination;
        locations.clear();
        for (Objective goal : goals)
            if (goal.getType() == ObjectiveType.CUSTOM
                    && goal.getTarget() != null
                    && goal.getTarget().startsWith("book:"))
                locations.addAll(
                        plugin.getLootChestManager()
                                .navigationBookChests(
                                        id, player.getUniqueId(), goal.getTarget().substring(5)));
        destination = nearest(player, locations);
        if (destination != null) return destination;
        locations.clear();
        for (Objective goal : goals) {
            if (goal.getType() == ObjectiveType.COLLECT_FROM_CHEST)
                return nearest(
                        player,
                        plugin.getLootChestManager().navigationChests(id, player.getUniqueId()));
            if (Arrays.asList(
                            ObjectiveType.KILL_MOBS,
                            ObjectiveType.KILL_BOSS,
                            ObjectiveType.KILL_ELITE,
                            ObjectiveType.ALL_MOBS_DEAD)
                    .contains(goal.getType())) {
                for (Entity entity : plugin.getWaveSpawner().navigationEntities(id)) {
                    if (entity == null || entity.isDead() || !entity.isValid()) continue;
                    if (goal.getType() == ObjectiveType.KILL_BOSS
                            && (!entity.hasMetadata("voidrift.mob.boss")
                                    || !entity.getMetadata("voidrift.mob.boss").get(0).asBoolean()))
                        continue;
                    String match = goal.getTarget();
                    if (match != null
                            && !match.isEmpty()
                            && !match.equalsIgnoreCase(entity.getType().name())
                            && (!entity.hasMetadata("voidrift.mob.id")
                                    || !match.equalsIgnoreCase(
                                            entity.getMetadata("voidrift.mob.id")
                                                    .get(0)
                                                    .asString()))) continue;
                    locations.add(entity.getLocation());
                }
                return nearest(player, locations);
            }
        }
        return null;
    }

    private Location nearest(Player player, Collection<Location> choices) {
        Location at = player.getLocation(), best = null;
        double distance = Double.MAX_VALUE;
        for (Location point : choices) {
            if (point == null
                    || point.getWorld() == null
                    || !point.getWorld().equals(at.getWorld())) continue;
            double next = at.distanceSquared(point);
            if (next < distance) {
                distance = next;
                best = point;
            }
        }
        return best;
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        clear(event.getPlayer());
    }

    @EventHandler
    public void join(PlayerJoinEvent event) {
        clear(event.getPlayer());
    }

    @EventHandler
    public void death(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::owned);
        clear(event.getEntity());
    }

    @EventHandler(ignoreCancelled = true)
    public void drop(PlayerDropItemEvent event) {
        if (owned(event.getItemDrop().getItemStack())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        boolean hotbar =
                event.getWhoClicked() instanceof Player
                        && event.getHotbarButton() >= 0
                        && owned(
                                ((Player) event.getWhoClicked())
                                        .getInventory()
                                        .getItem(event.getHotbarButton()));
        if (owned(event.getCurrentItem()) || owned(event.getCursor()) || hotbar) {
            // Keep the temporary item in the participant's inventory, including shift/hotbar swaps.
            if (event.getView().getTopInventory().getType() != InventoryType.CRAFTING
                    || event.getRawSlot() < event.getView().getTopInventory().getSize())
                event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void drag(InventoryDragEvent event) {
        if (owned(event.getOldCursor()))
            for (int slot : event.getRawSlots())
                if (slot < event.getView().getTopInventory().getSize()) {
                    event.setCancelled(true);
                    break;
                }
    }

    @EventHandler(ignoreCancelled = true)
    public void use(PlayerInteractEvent event) {
        if (owned(event.getItem())) event.setCancelled(true);
    }

    @Override
    public void close() {
        task.cancel();
        ribbonTask.cancel();
        for (Player player : Bukkit.getOnlinePlayers()) clear(player);
        for (UUID id : new ArrayList<>(ribbons.keySet())) clearRibbon(id);
    }
}
