package me.reil.voidrift.listener;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.event.EventDefinition;
import me.reil.voidrift.event.EventManager;
import me.reil.voidrift.event.EventType;
import me.reil.voidrift.loot.LootTable;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.MetadataValue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Sends Bukkit gameplay events into event progress/objective systems. */
public final class EventListener implements Listener {

    private final VoidRiftPlugin plugin;
    private final EventManager eventManager;
    private final me.reil.voidrift.loot.ChestTransfers chestTransfers;
    private final me.reil.voidrift.objective.CraftingTransactions crafting;
    private final Map<UUID, Location> lastMoveLocations = new LinkedHashMap<UUID, Location>();

    public EventListener(VoidRiftPlugin plugin, EventManager eventManager) {
        this.plugin = plugin;
        this.eventManager = eventManager;
        this.crafting =
                new me.reil.voidrift.objective.CraftingTransactions(
                        task -> org.bukkit.Bukkit.getScheduler().runTask(plugin, task));
        this.chestTransfers =
                new me.reil.voidrift.loot.ChestTransfers(
                        task -> org.bukkit.Bukkit.getScheduler().runTask(plugin, task));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArenaWorldUnload(org.bukkit.event.world.WorldUnloadEvent unloading) {
        for (ActiveEvent active : new java.util.ArrayList<>(eventManager.getActiveEvents())) {
            if (active.getDefinition().isGlobal()) continue;
            me.reil.voidrift.arena.ArenaDefinition arena =
                    plugin.getArenaManager().getArena(active.getDefinition().getArenaId());
            if (arena != null && unloading.getWorld().getName().equals(arena.getWorld()))
                eventManager.stopEvent(active.getDefinition().getId());
        }
        plugin.getLootChestManager().cleanupWorld(unloading.getWorld());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void vanillaMobDrops(EntityDeathEvent event) {
        if (event.getEntity() instanceof Player) return;
        String id = metadata(event.getEntity(), "voidrift.event");
        ActiveEvent active = id == null ? null : eventManager.getActiveEvent(id);
        if (active != null && !active.getDefinition().isVanillaMobDrops()) event.getDrops().clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void preventSunburn(org.bukkit.event.entity.EntityCombustEvent event) {
        // Fire blocks/lava and attacks have dedicated subclasses and retain their normal damage.
        if (event.getClass() != org.bukkit.event.entity.EntityCombustEvent.class
                || event.getEntity() instanceof Player
                || !plugin.getConfig().getBoolean("mob-spawning.defaults.prevent-sunburn", true))
            return;
        String id = metadata(event.getEntity(), "voidrift.event");
        ActiveEvent active = id == null ? null : eventManager.getActiveEvent(id);
        if (active != null && !active.isFinished()) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity instanceof Player) return;
        Player killer = entity.getKiller();
        if (killer == null) {
            String eventId = metadata(entity, "voidrift.event");
            ActiveEvent active = eventId == null ? null : eventManager.getActiveEvent(eventId);
            if (active != null && metadata(entity, "voidrift.boss.file") != null)
                plugin.getLootChestManager()
                        .onBossKill(active, entity.getLocation(), null, entity.getUniqueId());
            return;
        }
        for (ActiveEvent global : eventManager.getActiveEvents())
            if (global.getDefinition().isGlobal()
                    && enrolled(global, killer)
                    && inside(global, entity.getLocation()))
                eventManager.onMobKillDetailed(
                        killer.getUniqueId(),
                        global.getDefinition().getId(),
                        entity.getType().name(),
                        null,
                        false,
                        killingItem(entity, killer));

        String taggedEventId = metadata(entity, "voidrift.event");
        if (taggedEventId != null && !taggedEventId.isEmpty()) {
            ActiveEvent active = eventManager.getActiveEvent(taggedEventId);
            if (active != null && enrolled(active, killer)) {
                handleMobDeath(active, entity, killer, event.getDrops());
                return;
            }
            return;
        }

        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (!active.getDefinition().isGlobal()
                    && !active.isFinished()
                    && enrolled(active, killer)
                    && inside(active, entity.getLocation())) {
                handleMobDeath(active, entity, killer, event.getDrops());
                return;
            }
        }
    }

    private void handleMobDeath(
            ActiveEvent active,
            LivingEntity entity,
            Player killer,
            java.util.List<ItemStack> drops) {
        String eventId = active.getDefinition().getId();
        for (ItemStack drop : drops) plugin.getLootOrigins().mark(drop, active);
        String mobType = metadata(entity, "voidrift.mob.id");
        if (mobType == null || mobType.isEmpty()) mobType = entity.getType().name();

        String sourceType = metadata(entity, "voidrift.mob.type");
        boolean eliteMob = "ELITEMOBS".equalsIgnoreCase(sourceType);
        if (!eliteMob
                && plugin.getEliteMobsHook().isAvailable()
                && plugin.getEliteMobsHook().isEliteMob(entity)) {
            eliteMob = true;
        }

        String bossFile = metadata(entity, "voidrift.boss.file");

        eventManager.onMobKillDetailed(
                killer.getUniqueId(),
                eventId,
                mobType,
                bossFile,
                eliteMob,
                killingItem(entity, killer));
        if (bossFile != null) {
            String spawned = metadata(entity, "voidrift.spawned-at");
            if (spawned != null)
                try {
                    plugin.getObjectiveTracker()
                            .onBossKilledWithin(
                                    eventId,
                                    killer.getUniqueId(),
                                    bossFile,
                                    System.currentTimeMillis() - Long.parseLong(spawned),
                                    killingItem(entity, killer));
                } catch (NumberFormatException ignored) {
                }
        }

        if (bossFile != null && !bossFile.isEmpty()) {
            plugin.getLogger()
                    .info(
                            "LootChestManager: boss kill detected for event '"
                                    + eventId
                                    + "' mob='"
                                    + mobType
                                    + "' boss='"
                                    + bossFile
                                    + "' at "
                                    + entity.getWorld().getName()
                                    + " "
                                    + entity.getLocation().getBlockX()
                                    + ","
                                    + entity.getLocation().getBlockY()
                                    + ","
                                    + entity.getLocation().getBlockZ()
                                    + ".");
            plugin.getLootChestManager()
                    .onBossKill(active, entity.getLocation(), killer, entity.getUniqueId());
            plugin.getWaveSpawner().onBossKilled(active);
        } else if (Boolean.parseBoolean(metadata(entity, "voidrift.mob.boss"))) {
            plugin.getLogger()
                    .warning(
                            "LootChestManager: killed mob in event '"
                                    + eventId
                                    + "' has boss metadata but no voidrift.boss.file. Boss chest"
                                    + " will not spawn.");
        }

        LootTable lootTable = eventManager.getLootTable(eventId);
        if (lootTable != null) {
            lootTable.rollAndDrop(
                    entity.getLocation(), item -> plugin.getLootOrigins().mark(item, active));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (enrolled(active, player) && inside(active, player.getLocation())) {
                String eventId = active.getDefinition().getId();
                plugin.getObjectiveTracker().onPlayerDeath(eventId, player.getUniqueId());
                Player killer = player.getKiller();
                if (killer != null
                        && enrolled(active, killer)
                        && active.getDefinition().isPvpScoring()) {
                    int killScore = active.getDefinition().getPvpKillScore();
                    plugin.getObjectiveTracker()
                            .onPlayerKill(
                                    eventId, killer.getUniqueId(), killingItem(player, killer));
                    active.addScore(killer.getUniqueId(), killScore);
                    plugin.getObjectiveTracker()
                            .onScoreUpdate(
                                    eventId,
                                    killer.getUniqueId(),
                                    active.getScore(killer.getUniqueId()));
                    if (killScore > 0) {
                        plugin.getObjectiveTracker()
                                .onScoreGain(eventId, killer.getUniqueId(), killScore);
                    }
                    int deathPenalty = active.getDefinition().getPvpDeathPenalty();
                    if (deathPenalty > 0) {
                        active.addScore(player.getUniqueId(), -deathPenalty);
                        plugin.getObjectiveTracker()
                                .onScoreUpdate(
                                        eventId,
                                        player.getUniqueId(),
                                        active.getScore(player.getUniqueId()));
                    }
                }
                if (plugin.getStatsManager() != null) {
                    plugin.getStatsManager().addDeath(player.getUniqueId(), eventId);
                }
                if (!active.getDefinition().isGlobal()
                        && active.getDefinition().getType() != EventType.ISLAND_WAR
                        && !active.getDefinition().isExitRequired()) {
                    eventManager.leaveEvent(player, eventId);
                    plugin.getPortalManager().releasePlayer(player.getUniqueId());
                }
                // Track other enrolled global events as well.
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (event.isCancelled() || event.getFinalDamage() <= 0) return;
        org.bukkit.entity.Entity attacker = event.getDamager();
        if (attacker instanceof org.bukkit.entity.Projectile) {
            Object shooter = ((org.bukkit.entity.Projectile) attacker).getShooter();
            attacker =
                    shooter instanceof org.bukkit.entity.Entity
                            ? (org.bukkit.entity.Entity) shooter
                            : null;
        }
        if (!(attacker instanceof Player)) return;
        Player player = (Player) attacker;
        if (event.getFinalDamage() > 0) {
            me.reil.voidrift.objective.ItemSnapshot item =
                    event.getDamager() instanceof org.bukkit.entity.Projectile
                            ? actionItem(event.getDamager())
                            : heldItem(player);
            event.getEntity()
                    .setMetadata(
                            "voidrift.last-item",
                            new org.bukkit.metadata.FixedMetadataValue(plugin, item));
            event.getEntity()
                    .setMetadata(
                            "voidrift.last-attacker",
                            new org.bukkit.metadata.FixedMetadataValue(
                                    plugin, player.getUniqueId().toString()));
        }
        String bossEvent = metadata(event.getEntity(), "voidrift.event");
        ActiveEvent bossSession = bossEvent == null ? null : eventManager.getActiveEvent(bossEvent);
        if (bossSession != null
                && !bossSession.isFinished()
                && enrolled(bossSession, player)
                && metadata(event.getEntity(), "voidrift.boss.file") != null
                && event.getEntity() instanceof LivingEntity) {
            plugin.getLootChestManager()
                    .getBossDamage()
                    .assign(event.getEntity().getUniqueId(), bossEvent);
            plugin.getLootChestManager()
                    .getBossDamage()
                    .add(
                            event.getEntity().getUniqueId(),
                            player.getUniqueId(),
                            event.getFinalDamage(),
                            ((LivingEntity) event.getEntity()).getHealth());
        }
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (enrolled(active, player) && inside(active, event.getEntity().getLocation())) {
                plugin.getObjectiveTracker()
                        .onDamageDealt(
                                active.getDefinition().getId(),
                                player.getUniqueId(),
                                event.getFinalDamage());
                // Other global events may track the same action.
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnyDamage(org.bukkit.event.entity.EntityDamageEvent event) {
        if (event.isCancelled()
                || event.getFinalDamage() <= 0
                || !(event.getEntity() instanceof Player)) return;
        Player player = (Player) event.getEntity();
        for (ActiveEvent active : eventManager.getActiveEvents())
            if (enrolled(active, player) && inside(active, player.getLocation())) {
                plugin.getObjectiveTracker()
                        .onDamageTaken(
                                active.getDefinition().getId(),
                                player.getUniqueId(),
                                event.getFinalDamage());
                // Other global events may track the same action.
            }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(org.bukkit.event.enchantment.EnchantItemEvent event) {
        if (event.isCancelled()) return;
        for (ActiveEvent active : eventManager.getActiveEvents())
            if (enrolled(active, event.getEnchanter())
                    && inside(active, event.getEnchanter().getLocation())) {
                plugin.getObjectiveTracker()
                        .onEnchant(
                                active.getDefinition().getId(),
                                event.getEnchanter().getUniqueId(),
                                event.getItem().getType().name());
                // Other global events may track the same action.
            }
    }

    @EventHandler
    public void onGlobalJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        eventManager.tryAutomaticJoin(event.getPlayer());
    }

    @EventHandler
    public void onGlobalQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        for (ActiveEvent active : eventManager.getActiveEvents())
            if (active.getDefinition().isGlobal())
                active.removeParticipant(event.getPlayer().getUniqueId());
    }

    private boolean enrolled(ActiveEvent active, Player player) {
        return active.isParticipant(player.getUniqueId())
                && (!active.getDefinition().isGlobal()
                        || (player.getGameMode() == org.bukkit.GameMode.SURVIVAL
                                && active.getDefinition().allowsWorld(player.getLocation())));
    }

    private boolean inside(ActiveEvent active, Location location) {
        if (active.isFinished()) return false;
        if (active.getDefinition().isGlobal()) return active.getDefinition().allowsWorld(location);
        me.reil.voidrift.arena.ArenaDefinition arena =
                plugin.getArenaManager().getArena(active.getDefinition().getArenaId());
        return arena != null && arena.isInside(location);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        plugin.getArenaRollbackManager().recordState(event.getBlock().getState());

        Player player = event.getPlayer();
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (enrolled(active, player) && inside(active, player.getLocation())) {
                plugin.getObjectiveTracker()
                        .onBlockBreak(
                                active.getDefinition().getId(),
                                player.getUniqueId(),
                                event.getBlock().getType().name(),
                                heldItem(player));
                if (active.getDefinition().isResourceScoring()) {
                    int score =
                            active.getDefinition()
                                    .getResourceBlockScore(event.getBlock().getType().name());
                    active.addScore(player.getUniqueId(), score);
                    plugin.getObjectiveTracker()
                            .onScoreUpdate(
                                    active.getDefinition().getId(),
                                    player.getUniqueId(),
                                    active.getScore(player.getUniqueId()));
                    if (score > 0) {
                        plugin.getObjectiveTracker()
                                .onScoreGain(
                                        active.getDefinition().getId(),
                                        player.getUniqueId(),
                                        score);
                    }
                }
                // Other global events may track the same action.
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArenaBlockBreak(BlockBreakEvent event) {
        if (!shouldBlockBuild(
                event.getPlayer(),
                event.getBlock().getLocation(),
                false,
                event.getBlock().getType().name())) return;
        event.setCancelled(true);
        event.getPlayer()
                .sendMessage(
                        plugin.getLang()
                                .msgFor(event.getPlayer(), "messages.arena-protection.no-build"));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        plugin.getArenaRollbackManager().recordState(event.getBlockReplacedState());

        Player player = event.getPlayer();
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (enrolled(active, player) && inside(active, player.getLocation())) {
                plugin.getObjectiveTracker()
                        .onBlockPlace(
                                active.getDefinition().getId(),
                                player.getUniqueId(),
                                event.getBlock().getType().name());
                // Other global events may track the same action.
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArenaBlockPlace(BlockPlaceEvent event) {
        if (!shouldBlockBuild(
                event.getPlayer(),
                event.getBlock().getLocation(),
                true,
                event.getBlock().getType().name())) return;
        event.setCancelled(true);
        event.getPlayer()
                .sendMessage(
                        plugin.getLang()
                                .msgFor(event.getPlayer(), "messages.arena-protection.no-build"));
    }

    private boolean shouldBlockBuild(
            Player player, org.bukkit.Location blockLocation, boolean place, String material) {
        if (player.hasPermission("voidrift.build")) return false;
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (active.getDefinition().isGlobal()) continue;
            if (!enrolled(active, player) || !inside(active, blockLocation)) continue;
            if (!place
                    && active.getDefinition().isResourceScoring()
                    && active.getDefinition().getResourceBlockScore(material) > 0) return false;
            for (me.reil.voidrift.objective.Objective goal :
                    plugin.getObjectiveTracker()
                            .getCurrentObjectives(active, player.getUniqueId())) {
                if (goal.getType()
                                == (place
                                        ? me.reil.voidrift.objective.ObjectiveType.PLACE_BLOCK
                                        : me.reil.voidrift.objective.ObjectiveType.MINE_BLOCK)
                        && (goal.getTarget() == null
                                || goal.getTarget().equalsIgnoreCase(material))) return false;
            }
        }
        if (!plugin.getConfig().getBoolean("arena-protection.block-build", true)) return false;

        if (plugin.getConfig()
                .getBoolean("arena-protection.block-event-players-everywhere", true)) {
            if (plugin.getPortalManager().isPlayerInEvent(player.getUniqueId())) return true;
            for (ActiveEvent active : eventManager.getActiveEvents()) {
                if (active.getDefinition().isGlobal()) continue;
                if (enrolled(active, player)) return true;
            }
        }

        if (plugin.getConfig().getBoolean("arena-protection.block-arenas", true)) {
            return plugin.getArenaManager().getArenaAt(blockLocation) != null;
        }

        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (org.bukkit.block.Block block : event.blockList()) {
            plugin.getArenaRollbackManager().recordState(block.getState());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (org.bukkit.block.Block block : event.blockList()) {
            plugin.getArenaRollbackManager().recordState(block.getState());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemConsume(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (enrolled(active, player) && inside(active, player.getLocation())) {
                plugin.getObjectiveTracker()
                        .onEatFood(
                                active.getDefinition().getId(),
                                player.getUniqueId(),
                                event.getItem().getType().name());
                // Other global events may track the same action.
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        java.util.List<ActiveEvent> eligible = new java.util.ArrayList<>();
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (enrolled(active, player) && inside(active, player.getLocation()))
                eligible.add(active);
        }
        if (eligible.isEmpty()) return;
        crafting.record(
                event,
                (result, amount) -> {
                    for (ActiveEvent active : eligible) {
                        String id = active.getDefinition().getId();
                        if (eventManager.getActiveEvent(id) == active
                                && !active.isFinished()
                                && enrolled(active, player))
                            plugin.getObjectiveTracker()
                                    .onCraftItem(
                                            id,
                                            player.getUniqueId(),
                                            result.getType().name(),
                                            amount);
                    }
                });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void settleCraftBeforeClick(InventoryClickEvent event) {
        crafting.flush(event.getInventory());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void settleCraftBeforeDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        crafting.flush(event.getInventory());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void settleCraftBeforeClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        crafting.flush(event.getInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player player = (Player) event.getEntity();
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (enrolled(active, player) && inside(active, player.getLocation())) {
                ItemStack stack = event.getItem().getItemStack();
                int received = Math.max(0, stack.getAmount() - event.getRemaining());
                if (received == 0) return;
                if (active.getDefinition().getType() == EventType.EXTRACTION) {
                    if (plugin.getExtractionManager().isArtifact(stack, active.getDefinition())) {
                        plugin.getObjectiveTracker()
                                .onItemCollect(
                                        active.getDefinition().getId(),
                                        player.getUniqueId(),
                                        plugin.getExtractionManager()
                                                .artifactTarget(active.getDefinition()));
                    }
                } else {
                    int fromMob = plugin.getLootOrigins().collect(stack, active, received);
                    if (fromMob > 0)
                        plugin.getObjectiveTracker()
                                .onMobItemCollect(
                                        active.getDefinition().getId(),
                                        player.getUniqueId(),
                                        stack.getType().name(),
                                        fromMob);
                    if (received > fromMob)
                        plugin.getObjectiveTracker()
                                .onItemCollect(
                                        active.getDefinition().getId(),
                                        player.getUniqueId(),
                                        stack.getType().name(),
                                        received - fromMob);
                }
                if (active.getDefinition().isResourceScoring()) {
                    EventDefinition def = active.getDefinition();
                    int perItemScore = def.getResourceItemScore(stack.getType().name());
                    int score = (int) Math.min(Integer.MAX_VALUE, (long) perItemScore * received);
                    active.addScore(player.getUniqueId(), score);
                    plugin.getObjectiveTracker()
                            .onScoreUpdate(
                                    active.getDefinition().getId(),
                                    player.getUniqueId(),
                                    active.getScore(player.getUniqueId()));
                    if (score > 0) {
                        plugin.getObjectiveTracker()
                                .onScoreGain(
                                        active.getDefinition().getId(),
                                        player.getUniqueId(),
                                        score);
                    }
                }
                // Other global events may track the same action.
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.isCancelled() || !(event.getWhoClicked() instanceof Player)) return;
        if (event.getClickedInventory() == null || event.getView() == null) return;
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        switch (event.getAction()) {
            case PICKUP_ALL:
            case PICKUP_HALF:
            case PICKUP_ONE:
            case PICKUP_SOME:
            case MOVE_TO_OTHER_INVENTORY:
            case HOTBAR_SWAP:
            case HOTBAR_MOVE_AND_READD:
            case SWAP_WITH_CURSOR:
                break;
            default:
                return;
        }
        InventoryType type = event.getView().getTopInventory().getType();
        if (type != InventoryType.CHEST
                && type != InventoryType.BARREL
                && type != InventoryType.SHULKER_BOX) return;
        Player player = (Player) event.getWhoClicked();
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (!enrolled(active, player) || !inside(active, player.getLocation())) continue;
            String eventId = active.getDefinition().getId();
            boolean chestEvent =
                    active.getDefinition().getType() == EventType.LOOT_HUNT
                            || active.getDefinition().getType() == EventType.EXTRACTION
                            || active.getDefinition().getType() == EventType.DUNGEON_RUN
                            || plugin.getLootChestManager()
                                    .isActiveLootChest(
                                            eventId,
                                            plugin.getLootChestManager()
                                                    .inventoryLocation(
                                                            event.getClickedInventory()));
            if (chestEvent
                    && !plugin.getLootChestManager()
                            .isActiveLootChest(
                                    eventId,
                                    plugin.getLootChestManager()
                                            .inventoryLocation(event.getClickedInventory())))
                return;
            chestTransfers.record(
                    event.getClickedInventory(),
                    event.getSlot(),
                    (stack, amount) -> {
                        if (!player.isOnline()
                                || eventManager.getActiveEvent(eventId) != active
                                || active.isFinished()
                                || !enrolled(active, player)) return;
                        if (active.getDefinition().getType() == EventType.EXTRACTION) {
                            if (!plugin.getExtractionManager()
                                    .isArtifact(stack, active.getDefinition())) return;
                            plugin.getObjectiveTracker()
                                    .onChestItemCollect(
                                            eventId,
                                            player.getUniqueId(),
                                            plugin.getExtractionManager()
                                                    .artifactTarget(active.getDefinition()),
                                            amount);
                        } else if (chestEvent) {
                            plugin.getObjectiveTracker()
                                    .onChestItemCollect(
                                            eventId,
                                            player.getUniqueId(),
                                            stack.getType().name(),
                                            amount);
                        } else {
                            plugin.getObjectiveTracker()
                                    .onItemCollect(
                                            eventId,
                                            player.getUniqueId(),
                                            stack.getType().name(),
                                            amount);
                        }
                        if (chestEvent && !active.isFinished()) {
                            active.addScore(player.getUniqueId(), amount);
                            plugin.getObjectiveTracker()
                                    .onScoreUpdate(
                                            eventId,
                                            player.getUniqueId(),
                                            active.getScore(player.getUniqueId()));
                            plugin.getObjectiveTracker()
                                    .onScoreGain(eventId, player.getUniqueId(), amount);
                        }
                    });
            return;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUseItem(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || item.getType() == Material.AIR) return;

        Player player = event.getPlayer();
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (enrolled(active, player) && inside(active, player.getLocation())) {
                plugin.getObjectiveTracker()
                        .onUseItem(
                                active.getDefinition().getId(),
                                player.getUniqueId(),
                                item.getType().name());
                // Other global events may track the same action.
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.isCancelled() || event instanceof org.bukkit.event.player.PlayerTeleportEvent)
            return;
        eventManager.tryAutomaticJoin(event.getPlayer());
        Location to = event.getTo(), from = event.getFrom();
        if (to == null
                || from == null
                || to.getWorld() == null
                || !to.getWorld().equals(from.getWorld())) return;
        double distance = from.distance(to);
        if (!Double.isFinite(distance) || distance <= 0 || distance > 12) return;
        for (ActiveEvent active : eventManager.getActiveEvents()) {
            if (enrolled(active, event.getPlayer()) && inside(active, to)) {
                plugin.getObjectiveTracker()
                        .onDistanceTraveled(
                                active.getDefinition().getId(),
                                event.getPlayer().getUniqueId(),
                                distance);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.getClickedBlock() == null) return;

        Player player = event.getPlayer();

        boolean handled =
                plugin.getLootChestManager()
                        .handleChestOpen(player, event.getClickedBlock().getLocation());
        if (handled) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBowShot(org.bukkit.event.entity.EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player) || event.getBow() == null) return;
        event.getProjectile()
                .setMetadata(
                        "voidrift.action-item",
                        new org.bukkit.metadata.FixedMetadataValue(
                                plugin,
                                me.reil.voidrift.objective.ItemSnapshot.capture(event.getBow())));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onProjectileLaunch(org.bukkit.event.entity.ProjectileLaunchEvent event) {
        if (!(event.getEntity().getShooter() instanceof Player)) return;
        me.reil.voidrift.objective.ItemSnapshot item =
                event.getEntity() instanceof org.bukkit.entity.Trident
                        ? me.reil.voidrift.objective.ItemSnapshot.capture(
                                ((org.bukkit.entity.Trident) event.getEntity()).getItem())
                        : heldItem((Player) event.getEntity().getShooter());
        if (actionItem(event.getEntity()) == null)
            event.getEntity()
                    .setMetadata(
                            "voidrift.action-item",
                            new org.bukkit.metadata.FixedMetadataValue(plugin, item));
    }

    private me.reil.voidrift.objective.ItemSnapshot heldItem(Player player) {
        return me.reil.voidrift.objective.ItemSnapshot.capture(
                player.getInventory() == null ? null : player.getInventory().getItemInMainHand());
    }

    private me.reil.voidrift.objective.ItemSnapshot actionItem(Entity entity) {
        return snapshotMetadata(entity, "voidrift.action-item");
    }

    private me.reil.voidrift.objective.ItemSnapshot killingItem(Entity victim, Player killer) {
        if (killer == null
                || !killer.getUniqueId()
                        .toString()
                        .equals(metadata(victim, "voidrift.last-attacker"))) return null;
        return snapshotMetadata(victim, "voidrift.last-item");
    }

    private me.reil.voidrift.objective.ItemSnapshot snapshotMetadata(Entity entity, String key) {
        for (MetadataValue value : entity.getMetadata(key))
            if (value.getOwningPlugin() == plugin
                    && value.value() instanceof me.reil.voidrift.objective.ItemSnapshot)
                return (me.reil.voidrift.objective.ItemSnapshot) value.value();
        return null;
    }

    private String metadata(Entity entity, String key) {
        if (entity == null || !entity.hasMetadata(key)) return null;
        for (MetadataValue value : entity.getMetadata(key)) {
            if (value == null || value.getOwningPlugin() != plugin) continue;
            Object raw = value.value();
            return raw != null ? String.valueOf(raw) : null;
        }
        return null;
    }
}
