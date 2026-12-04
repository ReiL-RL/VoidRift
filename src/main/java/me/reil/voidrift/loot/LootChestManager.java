package me.reil.voidrift.loot;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.arena.ArenaDefinition;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.event.EventType;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Manages loot chests in events.
 *
 * <p>Two types: 1. RANDOM — spawn at random locations in arena, stay until looted 2. BOSS — spawn
 * at boss death location (chest or item drop, configurable)
 *
 * <p>Arena-specific config is stored in arenas.yml under: arenas.<id>.loot.random
 * arenas.<id>.loot.boss
 *
 * <p>config.yml only contains global cleanup timing.
 */
public final class LootChestManager implements org.bukkit.event.Listener {

    private final VoidRiftPlugin plugin;
    private final Set<Location> customBlockVisuals = new HashSet<>();
    private final Map<Location, Material> reusedCustomBlocks = new LinkedHashMap<>();
    private final BossDamage bossDamage = new BossDamage();

    public BossDamage getBossDamage() {
        return bossDamage;
    }

    private final Random random = new Random();
    private final List<ActiveLootChest> activeChests = new ArrayList<ActiveLootChest>();
    private final Map<String, BukkitTask> cleanupTasks = new LinkedHashMap<String, BukkitTask>();
    private final Set<String> extractionArtifactSpawned = new HashSet<String>();
    private BukkitTask particleTask;
    private final FantasyBossChests fantasy;
    private final SopChestVisuals modelVisuals;
    private final org.bukkit.NamespacedKey dropRecipients;

    public void previewBossChest(org.bukkit.command.CommandSender sender) {
        fantasy.preview(sender);
    }

    public LootChestManager(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        startParticleTask();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        fantasy = new FantasyBossChests(plugin, this);
        modelVisuals = new SopChestVisuals(plugin, this, fantasy);
        dropRecipients = new org.bukkit.NamespacedKey(plugin, "drop_recipients");
    }

    // === Random chests — spawn at event start, stay until looted ===

    /** Spawn random loot chests in the arena when event starts. */
    public ItemStack scenarioItem(LootEntry item) {
        return itemStack(item);
    }

    public void dropScenarioItem(Location at, ItemStack item, Set<UUID> eligible) {
        if (at == null || at.getWorld() == null)
            throw new IllegalArgumentException("Место награды недоступно");
        protectDrop(at.getWorld().dropItemNaturally(at, item), eligible);
    }

    public Location randomScenarioLocation(ActiveEvent event) {
        ArenaDefinition arena =
                plugin.getArenaManager().getArena(event.getDefinition().getArenaId());
        return arena == null ? null : getRandomLocationInZone(arena, 80);
    }

    public boolean createScenarioChest(
            ActiveEvent event,
            Location requested,
            ChestProfile profile,
            Set<UUID> eligible,
            boolean personal) {
        if (requested == null
                || requested.getWorld() == null
                || profile == null
                || eligible.isEmpty()) return false;
        int existing = 0;
        for (ActiveLootChest chest : activeChests)
            if (chest.eventId.equals(event.getDefinition().getId())) existing++;
        if (existing
                >= Math.max(
                        1,
                        Math.min(
                                256,
                                plugin.getConfig()
                                        .getInt("scenario-limits.max-chests-per-event", 64))))
            return false;
        Location selected = null;
        ArenaDefinition scenarioArena =
                event.getDefinition().isGlobal()
                        ? null
                        : plugin.getArenaManager().getArena(event.getDefinition().getArenaId());
        search:
        for (int distance = 0; distance <= 4; distance++)
            for (int x = -distance; x <= distance; x++)
                for (int z = -distance; z <= distance; z++) {
                    if (distance > 0 && Math.abs(x) != distance && Math.abs(z) != distance)
                        continue;
                    Location at = requested.getBlock().getLocation().add(x, 0, z);
                    Block block = at.getBlock();
                    if (scenarioArena != null && !scenarioArena.isInside(at)) continue;
                    if (!block.getType().isAir()
                            || !block.getRelative(org.bukkit.block.BlockFace.DOWN)
                                    .getType()
                                    .isSolid()) continue;
                    boolean occupied = false;
                    for (ActiveLootChest chest : activeChests)
                        if (isSameBlock(chest.location, at)) {
                            occupied = true;
                            break;
                        }
                    if (occupied) continue;
                    selected = at;
                    break search;
                }
        if (selected == null) return false;
        Block block = selected.getBlock();
        Material original = block.getType();
        ActiveLootChest chest =
                new ActiveLootChest(
                        event.getDefinition().getId(),
                        selected,
                        original,
                        ChestType.RANDOM,
                        "ENCHANTMENT_TABLE",
                        true);
        chest.profile = profile;
        chest.context = event;
        personal = personal || profile.hasHintBooks();
        chest.personal = personal;
        chest.eligible = new HashSet<>(eligible);
        List<ItemStack> contents = new ArrayList<>();
        if (!personal)
            for (LootEntry entry : profile.roll(random)) {
                ItemStack item = itemStack(entry);
                plugin.getLootOrigins().mark(item, event);
                contents.add(item);
            }
        chest.setLootItems(contents);
        try {
            block.setType(Material.CHEST);
            activeChests.add(chest);
            if (!personal) fillPhysicalChest(chest, contents);
            applyVisual(chest);
            return true;
        } catch (RuntimeException error) {
            activeChests.remove(chest);
            removeCustomVisual(selected);
            modelVisuals.remove(selected);
            fantasy.remove(selected);
            if (block.getType() == Material.CHEST) block.setType(original);
            throw error;
        }
    }

    public void spawnRandomChests(ActiveEvent event) {
        if (!arenaBoolean(event, "random.enabled", true)) return;
        cancelPendingCleanup(event.getDefinition().getId());
        cleanupEventChests(event.getDefinition().getId());

        ArenaDefinition zone =
                plugin.getArenaManager().getArena(event.getDefinition().getArenaId());
        if (zone == null) return;

        if (lootTable(event, ChestType.RANDOM) == null
                && !usesChestTypes(event, "random")
                && event.getDefinition().getType() != EventType.EXTRACTION) {
            plugin.getLogger()
                    .warning(
                            "LootChestManager: random chests enabled for event '"
                                    + event.getDefinition().getId()
                                    + "', but no loot table was found. Check arenas."
                                    + event.getDefinition().getArenaId()
                                    + ".loot.random.table or events."
                                    + event.getDefinition().getId()
                                    + ".loot-table.");
            warnAboutMisplacedArenaLoot(event);
            return;
        }

        int attempts = arenaInt(event, "random.attempts", 80);
        String mode =
                arenaString(event, "random.mode", "DYNAMIC").toUpperCase(java.util.Locale.ROOT);
        String particle = arenaString(event, "random.particle", "VILLAGER_HAPPY");

        if ("STATIC".equals(mode) || "POINTS".equals(mode)) {
            List<ArenaDefinition.SpawnPoint> points = zone.getLootChestPoints();
            if (points.isEmpty()) {
                points = findExistingChestPoints(zone);
            }

            plugin.getLogger()
                    .info(
                            "LootChestManager: random loot for event '"
                                    + event.getDefinition().getId()
                                    + "' uses mode=STATIC, found "
                                    + points.size()
                                    + " static chest(s), arena="
                                    + zone.getId()
                                    + ".");

            if (points.isEmpty()) {
                plugin.getLogger()
                        .warning(
                                "LootChestManager: STATIC random loot is enabled for arena '"
                                        + zone.getId()
                                        + "', but no chests were found inside arena bounds.");
                return;
            }

            for (ArenaDefinition.SpawnPoint point : points) {
                if (point == null
                        || point.getLocation() == null
                        || point.getLocation().getWorld() == null) continue;
                Location loc =
                        new Location(
                                point.getLocation().getWorld(),
                                point.getLocation().getBlockX(),
                                point.getLocation().getBlockY(),
                                point.getLocation().getBlockZ());
                Block block = loc.getBlock();
                if ("POINTS".equals(mode)
                        && block.getType() != Material.CHEST
                        && !block.getType().isAir()) {
                    plugin.getLogger()
                            .warning(
                                    "LootChestManager: marked chest point is occupied; skipped "
                                            + point.getName());
                    continue;
                }
                if (block.getType() != Material.CHEST
                        && !"POINTS".equals(mode)
                        && (plugin.getSopCustomBlocksHook() == null
                                || !plugin.getSopCustomBlocksHook().isCustomBlock(loc))) {
                    plugin.getLogger()
                            .warning(
                                    "LootChestManager: skipped STATIC loot point at "
                                            + loc.getWorld().getName()
                                            + " "
                                            + loc.getBlockX()
                                            + ","
                                            + loc.getBlockY()
                                            + ","
                                            + loc.getBlockZ()
                                            + " because there is no chest there.");
                    continue;
                }
                spawnRandomLootChest(
                        event,
                        loc,
                        particle,
                        "POINTS".equals(mode) && block.getType() != Material.CHEST,
                        mode,
                        point.getName());
            }
            return;
        }

        int count = arenaInt(event, "random.count", 3);
        plugin.getLogger()
                .info(
                        "LootChestManager: random loot for event '"
                                + event.getDefinition().getId()
                                + "' uses mode=DYNAMIC, count="
                                + count
                                + ", arena="
                                + zone.getId()
                                + ".");

        for (int i = 0; i < count; i++) {
            Location loc = getRandomLocationInZone(zone, attempts);
            if (loc == null) {
                plugin.getLogger()
                        .warning(
                                "LootChestManager: DYNAMIC random chest #"
                                        + (i + 1)
                                        + " was not created because no safe location was found"
                                        + " inside arena '"
                                        + zone.getId()
                                        + "'.");
                continue;
            }
            spawnRandomLootChest(event, loc, particle, true, "DYNAMIC", null);
        }
    }

    // === Boss chests — spawn on boss kill ===

    /**
     * Called when a boss is killed. Handles loot based on config mode. Modes: CHEST (place chest),
     * DROP (items on ground), KILLER (to killer inventory), TOP_DAMAGE (to top damager)
     */
    public void onBossKill(ActiveEvent event, Location deathLocation, Player killer) {
        onBossKill(event, deathLocation, killer, null);
    }

    public void onBossKill(ActiveEvent event, Location deathLocation, Player killer, UUID bossId) {
        Map<UUID, Double> hits =
                bossId == null ? java.util.Collections.emptyMap() : bossDamage.take(bossId);
        if (!arenaBoolean(event, "boss.enabled", true)) return;
        if (deathLocation == null || deathLocation.getWorld() == null) return;
        String mode = arenaString(event, "boss.mode", "CHEST").toUpperCase(java.util.Locale.ROOT);
        String policy =
                arenaString(
                        event,
                        "boss.recipients",
                        mode.equals("TOP_DAMAGE")
                                ? "TOP_DAMAGE"
                                : mode.equals("KILLER") ? "KILLER" : "PARTICIPANTS");
        List<UUID> eligible =
                BossDamage.recipients(
                        hits,
                        event.getParticipants(),
                        killer == null ? null : killer.getUniqueId(),
                        policy,
                        Math.max(1, arenaInt(event, "boss.top-count", 1)),
                        arenaDouble(event, "boss.min-damage-percent", 0));
        ConfigurationSection section = arenaLootSection(event);
        ConfigurationSection reward =
                section == null ? null : section.getConfigurationSection("boss.rewards");
        for (UUID id : eligible) {
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline()) continue;
            if (reward != null)
                plugin.getRewardManager()
                        .giveBossReward(
                                player,
                                event,
                                new me.reil.voidrift.event.EventDefinition.RewardSet(
                                        reward.getDouble("money"),
                                        reward.getLong("island-xp"),
                                        reward.getStringList("commands")));
        }
        if (mode.equals("NONE")
                || lootTable(event, ChestType.BOSS) == null
                        && !(mode.equals("CHEST") && usesChestTypes(event, "boss"))) return;
        if (mode.equals("CHEST")) {
            if (!eligible.isEmpty()) spawnBossChest(event, deathLocation, eligible);
        } else if (mode.equals("DROP")) {
            String access = arenaString(event, "boss.drop-access", "PUBLIC");
            if (!access.equals("PUBLIC") && eligible.isEmpty()) return;
            if (access.equals("PERSONAL"))
                for (UUID id : eligible) {
                    Player receiver = Bukkit.getPlayer(id);
                    if (receiver == null || !receiver.isOnline()) continue;
                    Location at = dropLocation(event, deathLocation, receiver);
                    if (at != null) dropLootItems(event, at, java.util.Collections.singleton(id));
                }
            else {
                Location at = dropLocation(event, deathLocation, null);
                if (at != null)
                    dropLootItems(
                            event,
                            at,
                            access.equals("RECIPIENTS") ? new HashSet<>(eligible) : null);
            }
        } else
            for (UUID id : eligible) {
                Player player = Bukkit.getPlayer(id);
                if (player != null && player.isOnline())
                    giveLootToPlayer(event, player, deathLocation);
            }
    }

    private void spawnRandomLootChest(
            ActiveEvent event,
            Location loc,
            String particle,
            boolean pluginPlaced,
            String mode,
            String pointId) {
        if (loc == null || loc.getWorld() == null) return;
        Block block = loc.getBlock();
        Material originalType = block.getType();
        ChestProfile selectedProfile = selectProfile(event, "random", pointId);
        me.reil.voidrift.integration.SopCustomBlocksHook customHook =
                plugin.getSopCustomBlocksHook();
        boolean existingCustom = customHook != null && customHook.isCustomBlock(loc);
        if (existingCustom
                && (pluginPlaced
                        || selectedProfile == null
                        || !selectedProfile.visual.equals("SOP_CUSTOM_BLOCKS")
                        || !selectedProfile.model.equals(customHook.getBlockId(loc)))) {
            plugin.getLogger()
                    .warning(
                            "Статическая точка содержит другой кастомный блок; пропущена: "
                                    + pointId);
            return;
        }

        if (pluginPlaced) {
            if (!canPlaceChest(block)) return;
            plugin.getArenaRollbackManager().recordState(block.getState());
            block.setType(Material.CHEST);
        } else if (block.getType() != Material.CHEST && !existingCustom) {
            return;
        }
        if ("PERSONAL".equalsIgnoreCase(arenaString(event, "random.access", "SHARED"))
                && adjacentChest(block)) {
            plugin.getLogger()
                    .warning("Personal loot requires a single chest, not a double chest.");
            return;
        }

        ActiveLootChest chest =
                new ActiveLootChest(
                        event.getDefinition().getId(),
                        loc,
                        originalType,
                        ChestType.RANDOM,
                        particle,
                        pluginPlaced);
        chest.context = event;
        chest.profile = selectedProfile;
        if (!fillChest(chest, event)) {
            restoreBlock(chest);
            plugin.getLogger()
                    .warning(
                            "LootChestManager: skipped empty random chest for event '"
                                    + event.getDefinition().getId()
                                    + "'. Check loot weights/chances.");
            return;
        }
        activeChests.add(chest);
        applyVisual(chest);
        plugin.getLogger()
                .info(
                        "LootChestManager: spawned "
                                + mode
                                + " random loot chest for event '"
                                + event.getDefinition().getId()
                                + "' at "
                                + loc.getWorld().getName()
                                + " "
                                + loc.getBlockX()
                                + ","
                                + loc.getBlockY()
                                + ","
                                + loc.getBlockZ()
                                + " (pluginPlaced="
                                + pluginPlaced
                                + ").");
    }

    /** Handle player right-clicking a chest. Returns true if it's a loot chest. */
    public boolean handleChestOpen(Player player, Location blockLoc) {
        for (ActiveLootChest chest : activeChests) {
            if (!isSameBlock(chest.location, blockLoc)) continue;
            ActiveEvent event = plugin.getEventManager().getActiveEvent(chest.eventId);
            if (event == null) event = chest.context;
            if (chest.eligible != null && !chest.eligible.contains(player.getUniqueId()))
                return true;
            if (!chest.personal) {
                if (chest.sharedInventory != null) {
                    player.openInventory(chest.sharedInventory);
                    return true;
                }
                return false;
            }
            if (chest.eligible == null
                    && (event == null || !event.isParticipant(player.getUniqueId()))) return true;
            Inventory inventory = chest.personalInventories.get(player.getUniqueId());
            if (inventory == null) {
                inventory = Bukkit.createInventory(null, 54, chestTitle(chest, true));
                chest.personalInventories.put(player.getUniqueId(), inventory);
                List<ItemStack> items = new ArrayList<>();
                if (chest.profile != null)
                    for (LootEntry entry : chest.profile.roll(random)) {
                        ItemStack item = personalItem(entry, event, player);
                        if (item != null) items.add(item);
                    }
                else if (event != null)
                    for (LootEntry entry :
                            rollLoot(event, chest.type, lootTable(event, chest.type))) {
                        ItemStack item = personalItem(entry, event, player);
                        if (item != null) items.add(item);
                    }
                else for (ItemStack item : chest.lootItems) items.add(item.clone());
                if (event != null
                        && event.getDefinition().getType() == EventType.EXTRACTION
                        && chest.type == ChestType.RANDOM)
                    items.add(plugin.getExtractionManager().createArtifact(event.getDefinition()));
                if (plugin.getHintBooks() != null)
                    items.sort(
                            java.util.Comparator.comparing(
                                    item -> !plugin.getHintBooks().isHint(item)));
                for (ItemStack item : items)
                    for (ItemStack leftover : inventory.addItem(item).values()) {
                        if (plugin.getHintBooks() != null
                                && plugin.getHintBooks().isHint(leftover)) {
                            plugin.getLogger()
                                    .warning(
                                            "Hint book inventory overflow: reduce the chest table"
                                                    + " to 54 books or fewer.");
                            continue;
                        }
                        if (chest.context != null)
                            plugin.getLootOrigins().mark(leftover, chest.context);
                        protectDrop(
                                player.getWorld().dropItemNaturally(player.getLocation(), leftover),
                                java.util.Collections.singleton(player.getUniqueId()));
                    }
            }
            player.openInventory(inventory);
            return true;
        }
        return false;
    }

    public Location inventoryLocation(Inventory inventory) {
        for (ActiveLootChest chest : activeChests)
            if (chest.sharedInventory == inventory
                    || chest.personalInventories.containsValue(inventory)) return chest.location;
        return inventory.getLocation();
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void protectOpen(org.bukkit.event.inventory.InventoryOpenEvent event) {
        Inventory inventory = event.getInventory();
        for (ActiveLootChest chest : activeChests) {
            if (chest.sharedInventory == inventory) {
                if (chest.eligible != null
                        && !chest.eligible.contains(event.getPlayer().getUniqueId()))
                    event.setCancelled(true);
                return;
            }
            if (chest.personalInventories.containsValue(inventory)) {
                if (chest.personalInventories.get(event.getPlayer().getUniqueId()) != inventory)
                    event.setCancelled(true);
                return;
            }
            Location at = inventory.getLocation();
            if (at != null
                    && isSameBlock(chest.location, at)
                    && (chest.personal
                            || chest.eligible != null
                                    && !chest.eligible.contains(event.getPlayer().getUniqueId())))
                event.setCancelled(true);
        }
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void protectBreak(org.bukkit.event.block.BlockBreakEvent event) {
        for (ActiveLootChest chest : activeChests)
            if ((chest.personal || chest.eligible != null)
                    && isSameBlock(chest.location, event.getBlock().getLocation()))
                event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void protectChestMerge(org.bukkit.event.block.BlockPlaceEvent event) {
        Material type = event.getBlockPlaced().getType();
        if (type != Material.CHEST && type != Material.TRAPPED_CHEST) return;
        Location placed = event.getBlockPlaced().getLocation();
        for (ActiveLootChest chest : activeChests)
            if ((chest.personal || chest.eligible != null)
                    && chest.location.getWorld().equals(placed.getWorld())
                    && chest.location.getBlockY() == placed.getBlockY()
                    && Math.abs(chest.location.getBlockX() - placed.getBlockX())
                                    + Math.abs(chest.location.getBlockZ() - placed.getBlockZ())
                            == 1) event.setCancelled(true);
    }

    private boolean protectedAt(Location at) {
        for (ActiveLootChest chest : activeChests)
            if ((chest.personal
                            || chest.eligible != null
                            || chest.profile != null
                                    && chest.profile.visual.equals("SOP_CUSTOM_BLOCKS"))
                    && isSameBlock(chest.location, at)) return true;
        return false;
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void protectExplosion(org.bukkit.event.entity.EntityExplodeEvent event) {
        event.blockList().removeIf(block -> protectedAt(block.getLocation()));
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void protectBlockExplosion(org.bukkit.event.block.BlockExplodeEvent event) {
        event.blockList().removeIf(block -> protectedAt(block.getLocation()));
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void protectHoppers(org.bukkit.event.inventory.InventoryMoveItemEvent event) {
        for (ActiveLootChest chest : activeChests)
            if (chest.personal || chest.eligible != null) {
                Location source = event.getSource().getLocation(),
                        destination = event.getDestination().getLocation();
                if (source != null && isSameBlock(chest.location, source)
                        || destination != null && isSameBlock(chest.location, destination))
                    event.setCancelled(true);
            }
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void preventPersonalDeposits(org.bukkit.event.inventory.InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        boolean personal = false;
        for (ActiveLootChest chest : activeChests)
            if (chest.sharedInventory == top || chest.personalInventories.containsValue(top)) {
                personal = true;
                break;
            }
        if (!personal) return;
        String action = event.getAction().name();
        if (event.getRawSlot() >= top.getSize() && event.isShiftClick()
                || event.getRawSlot() < top.getSize()
                        && (action.startsWith("PLACE")
                                || action.startsWith("SWAP")
                                || action.startsWith("HOTBAR"))) event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void preventPersonalDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        for (ActiveLootChest chest : activeChests)
            if (chest.sharedInventory == top || chest.personalInventories.containsValue(top))
                for (int slot : event.getRawSlots())
                    if (slot < top.getSize()) {
                        event.setCancelled(true);
                        return;
                    }
    }

    public List<Location> navigationBookChests(String eventId, UUID playerId, String bookId) {
        List<Location> result = new ArrayList<>();
        for (ActiveLootChest chest : activeChests) {
            if (!eventId.equals(chest.eventId)
                    || chest.eligible != null && !chest.eligible.contains(playerId)) continue;
            boolean match = chest.profile != null && chest.profile.containsHintBook(bookId);
            if (chest.profile == null && chest.context != null) {
                LootTable table = lootTable(chest.context, chest.type);
                if (table != null)
                    for (LootEntry entry : table.getEntries())
                        if (entry.getBook() != null && entry.getBook().id.equals(bookId))
                            match = true;
            }
            if (match) result.add(chest.location.clone());
        }
        return result;
    }

    public List<Location> navigationChests(String eventId, UUID playerId) {
        List<Location> result = new ArrayList<>();
        for (ActiveLootChest chest : activeChests)
            if (eventId.equals(chest.eventId)
                    && (chest.eligible == null || chest.eligible.contains(playerId))
                    && !(chest.context != null
                            && chest.context.isFinished()
                            && (chest.personal
                                    ? chest.rewarded.contains(playerId)
                                    : chest.sharedRewarded))) result.add(chest.location.clone());
        return result;
    }

    public boolean isActiveLootChest(String eventId, Location blockLoc) {
        if (eventId == null || blockLoc == null || blockLoc.getWorld() == null) return false;
        for (ActiveLootChest chest : activeChests) {
            if (!eventId.equals(chest.getEventId())) continue;
            Location loc = chest.getLocation();
            if (loc == null || loc.getWorld() == null) continue;
            if (!loc.getWorld().equals(blockLoc.getWorld())) continue;
            if (loc.getBlockX() == blockLoc.getBlockX()
                    && loc.getBlockY() == blockLoc.getBlockY()
                    && loc.getBlockZ() == blockLoc.getBlockZ()) {
                return true;
            }
        }
        return false;
    }

    /** Remove all chests for an event (on event end). */
    public void onEventEnd(ActiveEvent event) {
        if (event == null || event.getDefinition() == null) return;
        String eventId = event.getDefinition().getId();
        cancelPendingCleanup(eventId);
        bossDamage.clearEvent(eventId);
        extractionArtifactSpawned.remove(eventId);
        int delaySeconds = Math.max(0, arenaInt(event, "cleanup-delay-seconds", 60));
        if (delaySeconds <= 0) {
            cleanupEventChests(eventId);
            return;
        }

        plugin.getLogger()
                .info(
                        "LootChestManager: loot chests for event '"
                                + eventId
                                + "' will be cleaned in "
                                + delaySeconds
                                + " second(s).");
        BukkitTask task =
                Bukkit.getScheduler()
                        .runTaskLater(
                                plugin,
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        cleanupTasks.remove(eventId);
                                        cleanupEventChests(eventId);
                                    }
                                },
                                delaySeconds * 20L);
        cleanupTasks.put(eventId, task);
    }

    private void cleanupEventChests(String eventId) {
        Iterator<ActiveLootChest> it = activeChests.iterator();
        while (it.hasNext()) {
            ActiveLootChest chest = it.next();
            if (chest.getEventId().equals(eventId)) {
                restoreBlock(chest);
                it.remove();
            }
        }
    }

    /** World unload cannot wait for the usual post-event loot grace period. */
    public void cleanupWorld(org.bukkit.World world) {
        Set<String> ids = new HashSet<>();
        for (ActiveLootChest chest : activeChests)
            if (world.equals(chest.location.getWorld())) ids.add(chest.eventId);
        for (String id : ids) {
            cancelPendingCleanup(id);
            cleanupEventChests(id);
        }
    }

    private void cancelPendingCleanup(String eventId) {
        BukkitTask task = cleanupTasks.remove(eventId);
        if (task != null) task.cancel();
    }

    public void shutdown() {
        modelVisuals.close();
        fantasy.shutdown();
        if (particleTask != null) particleTask.cancel();
        for (BukkitTask task : cleanupTasks.values()) {
            if (task != null) task.cancel();
        }
        cleanupTasks.clear();
        for (ActiveLootChest chest : activeChests) {
            restoreBlock(chest);
        }
        activeChests.clear();
        bossDamage.clear();
        extractionArtifactSpawned.clear();
    }

    // === Private ===

    private void dropLootItems(ActiveEvent event, Location location, Set<UUID> eligible) {
        LootTable table = lootTable(event, ChestType.BOSS);
        if (table == null) return;

        for (LootEntry entry : rollLoot(event, ChestType.BOSS, table)) {
            ItemStack item = itemStack(entry);
            plugin.getLootOrigins().mark(item, event);
            Item dropped = location.getWorld().dropItem(location, item);
            protectDrop(dropped, eligible);
            dropped.setVelocity(
                    new Vector(
                            (random.nextDouble() - 0.5) * 0.3,
                            0.3,
                            (random.nextDouble() - 0.5) * 0.3));
        }
    }

    private void spawnBossChest(ActiveEvent event, Location deathLocation, List<UUID> eligible) {
        Location chestLoc = findBossChestLocation(event, deathLocation);
        if (chestLoc == null) {
            plugin.getLogger()
                    .warning(
                            "LootChestManager: boss chest for event '"
                                    + event.getDefinition().getId()
                                    + "' was not created because no safe chest location was found"
                                    + " near boss death.");
            return;
        }

        Block block = chestLoc.getBlock();
        if (!canPlaceChest(block)) {
            plugin.getLogger()
                    .warning(
                            "LootChestManager: boss chest for event '"
                                    + event.getDefinition().getId()
                                    + "' was not created because target block is not placeable at "
                                    + chestLoc.getWorld().getName()
                                    + " "
                                    + chestLoc.getBlockX()
                                    + ","
                                    + chestLoc.getBlockY()
                                    + ","
                                    + chestLoc.getBlockZ()
                                    + ".");
            return;
        }
        Material originalType = block.getType();
        plugin.getArenaRollbackManager().recordState(block.getState());
        block.setType(Material.CHEST);

        String particle = arenaString(event, "boss.particle", "FLAME");
        ActiveLootChest chest =
                new ActiveLootChest(
                        event.getDefinition().getId(),
                        chestLoc,
                        originalType,
                        ChestType.BOSS,
                        particle,
                        true);
        chest.eligible = new HashSet<>(eligible);
        chest.context = event;
        chest.profile = selectProfile(event, "boss", null);
        if (!fillChest(chest, event)) {
            restoreBlock(chest);
            plugin.getLogger()
                    .warning(
                            "LootChestManager: skipped empty boss chest for event '"
                                    + event.getDefinition().getId()
                                    + "'. Check boss loot weights/chances.");
            return;
        }
        activeChests.add(chest);
        applyVisual(chest);
        plugin.getLogger()
                .info(
                        "LootChestManager: spawned boss loot chest for event '"
                                + event.getDefinition().getId()
                                + "' at "
                                + chestLoc.getWorld().getName()
                                + " "
                                + chestLoc.getBlockX()
                                + ","
                                + chestLoc.getBlockY()
                                + ","
                                + chestLoc.getBlockZ()
                                + ".");

        for (UUID playerId : event.getParticipants()) {
            Player p = Bukkit.getPlayer(playerId);
            if (p != null && p.isOnline()) {
                p.sendMessage(plugin.getLang().msg("messages.loot.boss-chest-spawned"));
                p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 1.0f, 0.8f);
            }
        }
    }

    private void giveLootToPlayer(ActiveEvent event, Player player, Location deathLocation) {
        LootTable table = lootTable(event, ChestType.BOSS);
        if (table == null) return;

        List<ItemStack> given = new ArrayList<ItemStack>();
        for (LootEntry entry : rollLoot(event, ChestType.BOSS, table)) {
            ItemStack item = itemStack(entry);
            // Try to add to inventory, drop if full
            plugin.getLootOrigins().mark(item, event);
            java.util.HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(item);
            int received = item.getAmount();
            for (ItemStack leftover : overflow.values()) received -= leftover.getAmount();
            int mobLoot = plugin.getLootOrigins().collect(item, event, Math.max(0, received));
            if (mobLoot > 0)
                plugin.getObjectiveTracker()
                        .onMobItemCollect(
                                event.getDefinition().getId(),
                                player.getUniqueId(),
                                item.getType().name(),
                                mobLoot);
            if (!overflow.isEmpty()) {
                for (ItemStack leftover : overflow.values()) {
                    Location at =
                            arenaString(event, "boss.overflow-location", "PLAYER").equals("DEATH")
                                    ? deathLocation
                                    : player.getLocation();
                    Item drop = at.getWorld().dropItem(at, leftover);
                    protectDrop(drop, java.util.Collections.singleton(player.getUniqueId()));
                }
            }
            given.add(item);
        }

        if (!given.isEmpty()) {
            player.sendMessage(plugin.getLang().msg("messages.loot.boss-loot-received"));
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.0f);
        }
    }

    private boolean fillChest(ActiveLootChest chest, ActiveEvent event) {
        LootTable table = lootTable(event, chest.getType());
        chest.personal =
                "PERSONAL"
                        .equalsIgnoreCase(
                                arenaString(
                                        event,
                                        chest.type == ChestType.BOSS
                                                ? "boss.access"
                                                : "random.access",
                                        "SHARED"));

        if (chest.profile != null && chest.profile.hasHintBooks()) chest.personal = true;
        if (table != null)
            for (LootEntry entry : table.getEntries())
                if (entry.getBook() != null) chest.personal = true;
        List<ItemStack> items = new ArrayList<ItemStack>();
        if (chest.profile != null && !chest.personal)
            for (LootEntry entry : chest.profile.roll(random)) items.add(itemStack(entry));
        else if (table != null && chest.profile == null) {
            for (LootEntry entry : rollLoot(event, chest.getType(), table)) {
                items.add(itemStack(entry));
            }
        }
        maybeAddExtractionArtifact(event, chest, items);
        if (items.isEmpty() && chest.profile == null) {
            return false;
        }
        chest.setLootItems(items);
        if (!chest.personal) fillPhysicalChest(chest, items);
        else clearPhysicalChest(chest.getLocation().getBlock());
        plugin.getLogger()
                .info(
                        "LootChestManager: filled "
                                + chest.getType().name().toLowerCase(java.util.Locale.ROOT)
                                + " chest for event '"
                                + event.getDefinition().getId()
                                + "' at "
                                + chest.getLocation().getWorld().getName()
                                + " "
                                + chest.getLocation().getBlockX()
                                + ","
                                + chest.getLocation().getBlockY()
                                + ","
                                + chest.getLocation().getBlockZ()
                                + " with "
                                + items.size()
                                + " item stack(s).");
        return true;
    }

    private void maybeAddExtractionArtifact(
            ActiveEvent event, ActiveLootChest chest, List<ItemStack> items) {
        if (event == null || event.getDefinition() == null || chest == null || items == null)
            return;
        if (event.getDefinition().getType() != EventType.EXTRACTION) return;
        if (chest.getType() != ChestType.RANDOM) return;
        String eventId = event.getDefinition().getId();
        if (extractionArtifactSpawned.contains(eventId)) return;
        items.add(plugin.getExtractionManager().createArtifact(event.getDefinition()));
        extractionArtifactSpawned.add(eventId);
        plugin.getLogger()
                .info(
                        "LootChestManager: added extraction artifact for event '"
                                + eventId
                                + "' to random chest.");
    }

    private void restoreBlock(ActiveLootChest chest) {
        boolean ownedCustom = customBlockVisuals.contains(chest.getLocation());
        removeCustomVisual(chest.getLocation());
        modelVisuals.remove(chest.getLocation());
        fantasy.remove(chest.getLocation());
        for (Inventory inventory : chest.personalInventories.values()) {
            for (org.bukkit.entity.HumanEntity viewer : new ArrayList<>(inventory.getViewers()))
                viewer.closeInventory();
            inventory.clear();
        }
        chest.personalInventories.clear();
        if (chest.sharedInventory != null) {
            for (org.bukkit.entity.HumanEntity viewer :
                    new ArrayList<>(chest.sharedInventory.getViewers())) viewer.closeInventory();
            chest.sharedInventory.clear();
        }
        Location loc = chest.getLocation();
        if (loc.getWorld() != null) {
            Block block = loc.getBlock();
            if (block.getType() == Material.CHEST) {
                clearPhysicalChest(block);
                if (chest.isPluginPlaced()) {
                    block.setType(chest.getOriginalType());
                }
            }
            if (ownedCustom && !customBlockVisuals.contains(loc))
                block.setType(chest.getOriginalType());
            Material reused = reusedCustomBlocks.remove(loc);
            if (reused != null) block.setType(reused);
        }
    }

    private void fillPhysicalChest(ActiveLootChest chest, List<ItemStack> items) {
        if (chest == null || items == null) return;
        if (chest.profile != null && chest.profile.visual.equals("SOP_CUSTOM_BLOCKS")) return;
        Location loc = chest.getLocation();
        if (loc == null || loc.getWorld() == null) return;
        if (writeItemsToPhysicalChest(chest, items)) return;
        Bukkit.getScheduler()
                .runTaskLater(
                        plugin,
                        new Runnable() {
                            @Override
                            public void run() {
                                if (activeChests.contains(chest))
                                    writeItemsToPhysicalChest(chest, items);
                            }
                        },
                        1L);
    }

    private boolean writeItemsToPhysicalChest(ActiveLootChest chest, List<ItemStack> items) {
        if (chest.inventoryWritten) return true;
        Location loc = chest.location;
        if (loc == null || loc.getWorld() == null || items == null) return false;
        Block block = loc.getBlock();
        if (block.getType() != Material.CHEST) return false;
        if (!(block.getState() instanceof Chest)) return false;

        Chest blockChest = (Chest) block.getState();
        Inventory inventory = blockChest.getBlockInventory();
        inventory.clear();
        chest.inventoryWritten = true;
        List<Integer> freeSlots = new ArrayList<Integer>();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            freeSlots.add(slot);
        }
        for (ItemStack item : items) {
            if (item == null) continue;
            if (freeSlots.isEmpty()) {
                for (ItemStack leftover : inventory.addItem(item.clone()).values()) {
                    if (chest.context != null)
                        plugin.getLootOrigins().mark(leftover, chest.context);
                    protectDrop(
                            loc.getWorld().dropItemNaturally(loc.clone().add(.5, 1, .5), leftover),
                            chest.eligible);
                }
                continue;
            }
            int index = random.nextInt(freeSlots.size());
            int slot = freeSlots.remove(index);
            inventory.setItem(slot, item.clone());
        }
        return true;
    }

    private void clearPhysicalChest(Block block) {
        if (block == null || block.getType() != Material.CHEST) return;
        if (!(block.getState() instanceof Chest)) return;
        Chest blockChest = (Chest) block.getState();
        blockChest.getBlockInventory().clear();
    }

    private Location getRandomLocationInZone(ArenaDefinition zone, int attempts) {
        if (zone.getPos1() == null || zone.getPos2() == null) return null;
        Location p1 = zone.getPos1();
        Location p2 = zone.getPos2();
        if (p1.getWorld() == null) return null;

        attempts = Math.max(1, attempts);
        int minX = (int) Math.floor(Math.min(p1.getX(), p2.getX()));
        int maxX = (int) Math.floor(Math.max(p1.getX(), p2.getX()));
        int minY =
                Math.max(
                        p1.getWorld().getMinHeight(),
                        (int) Math.floor(Math.min(p1.getY(), p2.getY())));
        int maxY =
                Math.min(
                        p1.getWorld().getMaxHeight() - 1,
                        (int) Math.floor(Math.max(p1.getY(), p2.getY())));
        int minZ = (int) Math.floor(Math.min(p1.getZ(), p2.getZ()));
        int maxZ = (int) Math.floor(Math.max(p1.getZ(), p2.getZ()));

        for (int attempt = 0; attempt < attempts; attempt++) {
            int x = randomBetween(minX, maxX);
            int z = randomBetween(minZ, maxZ);
            Location loc = findSafeChestLocationAt(zone, p1.getWorld(), x, z, minY, maxY);
            if (loc != null) return loc;
        }
        return null;
    }

    private Location getStaticLootChestLocation(ArenaDefinition zone, int index) {
        List<ArenaDefinition.SpawnPoint> points = zone.getLootChestPoints();
        if (points.isEmpty()) {
            points = findExistingChestPoints(zone);
        }
        if (points.isEmpty()) return null;
        Location loc = points.get(index % points.size()).getLocation();
        if (loc == null || loc.getWorld() == null) return null;
        Location blockLoc =
                new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        Block block = blockLoc.getBlock();
        return zone.isInside(blockLoc)
                        && (block.getType() == Material.CHEST || canPlaceChest(block))
                ? blockLoc
                : null;
    }

    private List<ArenaDefinition.SpawnPoint> findExistingChestPoints(ArenaDefinition zone) {
        List<ArenaDefinition.SpawnPoint> result = new ArrayList<ArenaDefinition.SpawnPoint>();
        if (zone.getPos1() == null || zone.getPos2() == null || zone.getPos1().getWorld() == null)
            return result;

        Location p1 = zone.getPos1();
        Location p2 = zone.getPos2();
        org.bukkit.World world = p1.getWorld();
        int minX = (int) Math.floor(Math.min(p1.getX(), p2.getX()));
        int maxX = (int) Math.floor(Math.max(p1.getX(), p2.getX()));
        int minY = Math.max(world.getMinHeight(), (int) Math.floor(Math.min(p1.getY(), p2.getY())));
        int maxY =
                Math.min(
                        world.getMaxHeight() - 1, (int) Math.floor(Math.max(p1.getY(), p2.getY())));
        int minZ = (int) Math.floor(Math.min(p1.getZ(), p2.getZ()));
        int maxZ = (int) Math.floor(Math.max(p1.getZ(), p2.getZ()));

        int index = 1;
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Location loc = new Location(world, x, y, z);
                    if (!zone.isInside(loc)) continue;
                    if (loc.getBlock().getType() == Material.CHEST) {
                        result.add(new ArenaDefinition.SpawnPoint("chest" + index, loc));
                        index++;
                    }
                }
            }
        }
        return result;
    }

    private Location findBossChestLocation(ActiveEvent event, Location deathLocation) {
        String placement = arenaString(event, "boss.location-mode", "DEATH");
        ArenaDefinition selectedArena =
                plugin.getArenaManager().getArena(event.getDefinition().getArenaId());
        if (placement.equals("RANDOM"))
            return selectedArena == null ? null : getRandomLocationInZone(selectedArena, 80);
        if (placement.equals("POINT"))
            return configuredPoint(event, "boss.location", selectedArena);
        Location fallback = deathLocation.clone();
        fallback.setX(Math.floor(fallback.getX()));
        fallback.setY(Math.floor(fallback.getY()));
        fallback.setZ(Math.floor(fallback.getZ()));

        if (!arenaBoolean(event, "boss.safe-location", true)) return fallback;

        ArenaDefinition zone =
                plugin.getArenaManager().getArena(event.getDefinition().getArenaId());
        if (zone != null
                && zone.getPos1() != null
                && zone.getPos2() != null
                && fallback.getWorld() != null
                && zone.isInside(fallback)) {
            if (canPlaceChest(fallback.getBlock())) return fallback;

            Location above = fallback.clone().add(0, 1, 0);
            if (zone.isInside(above) && canPlaceChest(above.getBlock())) return above;

            Location sameColumn = findSafeChestLocationInSameColumn(zone, fallback, 4);
            if (sameColumn != null) return sameColumn;

            Location near = findSafeChestLocationNear(zone, fallback, 6, 3);
            if (near != null) return near;
        }

        return canPlaceChest(fallback.getBlock()) ? fallback : null;
    }

    private Location findSafeChestLocationInSameColumn(
            ArenaDefinition zone, Location center, int verticalRadius) {
        if (zone == null || center == null || center.getWorld() == null) return null;
        for (int dy = 1; dy <= Math.max(1, verticalRadius); dy++) {
            Location down = center.clone().add(0, -dy, 0);
            if (zone.isInside(down) && canPlaceChest(down.getBlock())) return down;
            Location up = center.clone().add(0, dy, 0);
            if (zone.isInside(up) && canPlaceChest(up.getBlock())) return up;
        }
        return null;
    }

    private Location findSafeChestLocationNear(
            ArenaDefinition zone, Location center, int radius, int verticalRadius) {
        if (zone == null || center == null || center.getWorld() == null) return null;
        int minY =
                Math.max(
                        center.getWorld().getMinHeight(),
                        center.getBlockY() - Math.max(0, verticalRadius));
        int maxY =
                Math.min(
                        center.getWorld().getMaxHeight() - 1,
                        center.getBlockY() + Math.max(0, verticalRadius));

        for (int r = 1; r <= Math.max(1, radius); r++) {
            for (int dy = 0; dy <= Math.max(0, verticalRadius); dy++) {
                Location loc =
                        findSafeChestLocationAtYRing(
                                zone, center, r, center.getBlockY() + dy, minY, maxY);
                if (loc != null) return loc;
                if (dy > 0) {
                    loc =
                            findSafeChestLocationAtYRing(
                                    zone, center, r, center.getBlockY() - dy, minY, maxY);
                    if (loc != null) return loc;
                }
            }
        }
        return null;
    }

    private Location findSafeChestLocationAtYRing(
            ArenaDefinition zone, Location center, int radius, int y, int minY, int maxY) {
        if (y < minY || y > maxY) return null;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (Math.abs(dx) != radius && Math.abs(dz) != radius) continue;
                Location loc =
                        new Location(
                                center.getWorld(),
                                center.getBlockX() + dx,
                                y,
                                center.getBlockZ() + dz);
                if (!zone.isInside(loc)) continue;
                if (canPlaceChest(loc.getBlock())) return loc;
            }
        }
        return null;
    }

    private Location findSafeChestLocationAt(
            ArenaDefinition zone, org.bukkit.World world, int x, int z, int minY, int maxY) {
        for (int y = maxY; y >= minY; y--) {
            Location loc = new Location(world, x, y, z);
            if (!zone.isInside(loc)) continue;
            if (canPlaceChest(loc.getBlock())) return loc;
        }
        return null;
    }

    private boolean canPlaceChest(Block block) {
        if (block == null || block.getWorld() == null) return false;
        Material type = block.getType();
        if (adjacentChest(block)) return false;
        if (!(type == Material.AIR || type == Material.CAVE_AIR || type == Material.VOID_AIR))
            return false;
        Block below = block.getRelative(0, -1, 0);
        return below.getType().isSolid();
    }

    private boolean adjacentChest(Block block) {
        for (int[] offset : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            Material type = block.getRelative(offset[0], 0, offset[1]).getType();
            if (type == Material.CHEST || type == Material.TRAPPED_CHEST) return true;
        }
        return false;
    }

    private int randomBetween(int min, int max) {
        if (max <= min) return min;
        return min + random.nextInt(max - min + 1);
    }

    private boolean isSameBlock(Location a, Location b) {
        return a.getBlockX() == b.getBlockX()
                && a.getBlockY() == b.getBlockY()
                && a.getBlockZ() == b.getBlockZ()
                && a.getWorld() != null
                && a.getWorld().equals(b.getWorld());
    }

    private LootTable lootTable(ActiveEvent event, ChestType type) {
        String path = type == ChestType.BOSS ? "boss.table" : "random.table";
        LootTable arenaTable = arenaLootTable(event, path);
        if (arenaTable != null) return arenaTable;
        return plugin.getLootManager().getLootTable(event.getDefinition().getId());
    }

    private boolean arenaBoolean(ActiveEvent event, String path, boolean def) {
        ConfigurationSection section = arenaLootSection(event);
        return section != null && section.contains(path) ? section.getBoolean(path, def) : def;
    }

    private double arenaDouble(ActiveEvent event, String path, double value) {
        ConfigurationSection section = arenaLootSection(event);
        return section == null ? value : section.getDouble(path, value);
    }

    private int arenaInt(ActiveEvent event, String path, int def) {
        ConfigurationSection section = arenaLootSection(event);
        return section != null && section.contains(path) ? section.getInt(path, def) : def;
    }

    private boolean usesChestTypes(ActiveEvent event, String root) {
        ConfigurationSection section = arenaLootSection(event);
        if (section == null) return false;
        ConfigurationSection pool = section.getConfigurationSection(root + ".types"),
                points = section.getConfigurationSection(root + ".point-types");
        return pool != null && !pool.getKeys(false).isEmpty()
                || points != null && !points.getKeys(false).isEmpty();
    }

    public List<String> validateScenarioModels(me.reil.voidrift.event.EventDefinition definition) {
        List<String> issues = new ArrayList<>();
        if (definition.getGraph() == null) return issues;
        Set<String> used = new HashSet<>();
        for (me.reil.voidrift.graph.ScenarioGraph.Node node : definition.getGraph().nodes.values())
            if (node.reward != null && node.reward.delivery.equals("CHEST"))
                used.addAll(node.reward.types.keySet());
        for (String id : used) {
            ChestProfile profile = definition.getChestCatalog().get(id);
            if (profile.visual.equals("SOP_CUSTOM_BLOCKS")
                    && (plugin.getSopCustomBlocksHook() == null
                            || !plugin.getSopCustomBlocksHook().isAvailable()
                            || plugin.getSopCustomBlocksHook().getItem(profile.model) == null))
                issues.add(
                        "Тип сундука " + id + ": недоступен блок SopCustomBlocks " + profile.model);
            if (profile.visual.equals("MODEL")
                    && (plugin.getModelManager() == null
                            || !plugin.getModelManager().ids().contains(profile.model)))
                issues.add(
                        "Тип сундука "
                                + id
                                + ": недоступна старая модель VoidRift "
                                + profile.model);
        }
        return issues;
    }

    public List<String> validateSettings(ArenaDefinition arena) {
        List<String> issues = new ArrayList<>();
        File file = new File(plugin.getDataFolder(), "arenas.yml");
        if (!file.exists()) return issues;
        ConfigurationSection loot =
                me.reil.voidrift.config.StrictYaml.load(file)
                        .getConfigurationSection("arenas." + arena.getId() + ".loot");
        if (loot == null) return issues;
        try {
            ChestCatalog catalog =
                    new ChestCatalog(
                            me.reil.voidrift.draft.DraftSpec.plain(
                                    loot.getConfigurationSection("types")));
            Set<String> used = new HashSet<>();
            for (String root : new String[] {"random", "boss"}) {
                if (!loot.getBoolean(root + ".enabled", true)
                        || root.equals("boss")
                                && !loot.getString("boss.mode", "CHEST").equals("CHEST")) continue;
                Object pool =
                        me.reil.voidrift.draft.DraftSpec.plain(
                                loot.getConfigurationSection(root + ".types"));
                catalog.validatePool(pool);
                if (pool instanceof Map)
                    for (Object id : ((Map<?, ?>) pool).keySet()) used.add(String.valueOf(id));
                ConfigurationSection specific = loot.getConfigurationSection(root + ".point-types");
                if (specific != null)
                    for (String key : specific.getKeys(false)) used.add(specific.getString(key));
            }
            for (String id : used) {
                ChestProfile type = catalog.get(id);
                if (type.visual.equals("SOP_CUSTOM_BLOCKS")
                        && (plugin.getSopCustomBlocksHook() == null
                                || !plugin.getSopCustomBlocksHook().isAvailable()
                                || plugin.getSopCustomBlocksHook().getItem(type.model) == null))
                    issues.add(
                            "Тип сундука "
                                    + id
                                    + ": блок SopCustomBlocks недоступен: "
                                    + type.model);
                if (type.visual.equals("MODEL")
                        && (plugin.getModelManager() == null
                                || !plugin.getModelManager().ids().contains(type.model)))
                    issues.add("Тип сундука " + id + ": модель VoidRift не найдена: " + type.model);
            }
            if (loot.getBoolean("boss.enabled", true)) {
                if (loot.getString("boss.mode", "CHEST").equals("CHEST")
                        && loot.getString("boss.location-mode", "DEATH").equals("POINT")
                        && !loot.isConfigurationSection("boss.location"))
                    issues.add("Отметь место сундука босса");
                if (loot.getString("boss.mode", "CHEST").equals("DROP")
                        && loot.getString("boss.drop-location", "DEATH").equals("POINT")
                        && !loot.isConfigurationSection("boss.drop-point"))
                    issues.add("Отметь место дропа босса");
            }
            if (loot.getBoolean("random.enabled", true)
                    && loot.getString("random.mode", "STATIC").equals("POINTS")
                    && arena.getLootChestPoints().isEmpty())
                issues.add("Для фиксированных сундуков нужны отмеченные точки");
        } catch (IllegalArgumentException ex) {
            issues.add(ex.getMessage());
        }
        return issues;
    }

    private ChestProfile selectProfile(ActiveEvent event, String root, String point) {
        ConfigurationSection section = arenaLootSection(event);
        if (section == null) return null;
        try {
            ChestCatalog catalog =
                    new ChestCatalog(
                            me.reil.voidrift.draft.DraftSpec.plain(
                                    section.getConfigurationSection("types")));
            String specific =
                    point == null ? "" : section.getString(root + ".point-types." + point, "");
            if (!specific.isEmpty()) return catalog.get(specific);
            return catalog.choose(
                    me.reil.voidrift.draft.DraftSpec.plain(
                            section.getConfigurationSection(root + ".types")),
                    random);
        } catch (IllegalArgumentException ex) {
            plugin.getLogger()
                    .warning(
                            "Chest type rejected for "
                                    + event.getDefinition().getId()
                                    + ": "
                                    + ex.getMessage());
            return null;
        }
    }

    private String chestTitle(ActiveLootChest chest, boolean personal) {
        String title =
                ChatColor.translateAlternateColorCodes(
                        '&',
                        chest.profile == null
                                ? (personal ? "Личная добыча" : "Добыча команды")
                                : chest.profile.name);
        if (title.length() > 32) title = title.substring(0, 32);
        if (title.endsWith("§")) title = title.substring(0, title.length() - 1);
        return title;
    }

    private void applyVisual(ActiveLootChest chest) {
        if (chest.profile == null) {
            if (chest.type == ChestType.BOSS) fantasy.add(chest.location);
            return;
        }
        if (chest.profile.visual.equals("SOP_CUSTOM_BLOCKS")) {
            me.reil.voidrift.integration.SopCustomBlocksHook hook = plugin.getSopCustomBlocksHook();
            if (hook == null || !hook.isAvailable())
                throw new IllegalStateException("SopCustomBlocks недоступен");
            if (hook.isCustomBlock(chest.location)) {
                if (!chest.profile.model.equals(hook.getBlockId(chest.location)))
                    throw new IllegalStateException("В точке стоит другой блок SopCustomBlocks");
                reusedCustomBlocks.put(chest.location.clone(), chest.getOriginalType());
            } else {
                recordCustomChest(chest);
                customBlockVisuals.add(chest.location.clone());
                if (!hook.placeBlock(chest.profile.model, chest.location)) {
                    customBlockVisuals.remove(chest.location);
                    forgetCustomChest(chest.location);
                    throw new IllegalStateException(
                            "Не удалось установить блок SopCustomBlocks: " + chest.profile.model);
                }
            }
            clearPhysicalChest(chest.location.getBlock());
            modelVisuals.addCustomBlock(chest.location, chest.profile.model);
            if (!chest.personal) {
                chest.sharedInventory = Bukkit.createInventory(null, 54, chestTitle(chest, false));
                for (ItemStack item : chest.lootItems)
                    for (ItemStack leftover : chest.sharedInventory.addItem(item).values()) {
                        if (chest.context != null)
                            plugin.getLootOrigins().mark(leftover, chest.context);
                        protectDrop(
                                chest.location
                                        .getWorld()
                                        .dropItemNaturally(
                                                chest.location.clone().add(.5, 1, .5), leftover),
                                chest.eligible);
                    }
            }
        } else if (chest.profile.visual.equals("FANTASY")) fantasy.add(chest.location);
        else if (chest.profile.visual.equals("MODEL"))
            modelVisuals.add(chest.location, chest.profile.model);
    }

    public boolean hasAcceptedVisualPack(Player player) { return fantasy.hasAcceptedPack(player); }

    public void protectCustomBlockChests() {
        plugin.getSopCustomBlocksHook()
                .protectBlocks(
                        at -> {
                            for (ActiveLootChest chest : activeChests)
                                if (chest.profile != null
                                        && chest.profile.visual.equals("SOP_CUSTOM_BLOCKS")
                                        && isSameBlock(chest.location, at)) return true;
                            return false;
                        });
    }

    private File customLedgerFile() {
        return new File(plugin.getDataFolder(), "active-custom-chests.yml");
    }

    private String customLedgerKey(Location at) {
        return "entries."
                + UUID.nameUUIDFromBytes(
                        (at.getWorld().getName()
                                        + ":"
                                        + at.getBlockX()
                                        + ":"
                                        + at.getBlockY()
                                        + ":"
                                        + at.getBlockZ())
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private YamlConfiguration customLedger() {
        try {
            return customLedgerFile().exists()
                    ? me.reil.voidrift.config.StrictYaml.load(customLedgerFile())
                    : new YamlConfiguration();
        } catch (RuntimeException error) {
            throw new IllegalStateException("Не удалось прочитать реестр событийных блоков", error);
        }
    }

    private void saveCustomLedger(YamlConfiguration data) {
        try {
            me.reil.voidrift.config.YamlFiles.save(customLedgerFile(), data);
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Не удалось сохранить реестр событийных блоков", error);
        }
    }

    private void recordCustomChest(ActiveLootChest chest) {
        YamlConfiguration data = customLedger();
        String key = customLedgerKey(chest.location);
        data.set(key + ".world", chest.location.getWorld().getName());
        data.set(key + ".x", chest.location.getBlockX());
        data.set(key + ".y", chest.location.getBlockY());
        data.set(key + ".z", chest.location.getBlockZ());
        data.set(key + ".block", chest.profile.model);
        data.set(key + ".original", chest.getOriginalType().name());
        saveCustomLedger(data);
    }

    private void forgetCustomChest(Location at) {
        YamlConfiguration data = customLedger();
        data.set(customLedgerKey(at), null);
        saveCustomLedger(data);
    }

    /**
     * The external plugin persists its blocks; stale event-owned blocks must not survive a crash.
     */
    public void recoverCustomBlockChests() {
        if (!customLedgerFile().exists()) return;
        me.reil.voidrift.integration.SopCustomBlocksHook hook = plugin.getSopCustomBlocksHook();
        if (hook == null || !hook.isAvailable()) {
            plugin.getLogger()
                    .warning("Остались событийные блоки; для уборки нужен SopCustomBlocks.");
            return;
        }
        YamlConfiguration data = customLedger();
        ConfigurationSection entries = data.getConfigurationSection("entries");
        if (entries == null) return;
        for (String id : new HashSet<>(entries.getKeys(false))) {
            ConfigurationSection row = entries.getConfigurationSection(id);
            org.bukkit.World world = Bukkit.getWorld(row.getString("world", ""));
            if (world == null) continue;
            Location at = new Location(world, row.getInt("x"), row.getInt("y"), row.getInt("z"));
            if (customBlockVisuals.contains(at)) continue;
            String current = hook.getBlockId(at);
            if (current != null && !current.equals(row.getString("block"))) continue;
            if (current != null && !hook.removeBlock(at)) continue;
            Material original = Material.matchMaterial(row.getString("original", "AIR"));
            if (original == null) continue;
            if (current != null || at.getBlock().getType() == Material.CHEST)
                at.getBlock().setType(original);
            data.set("entries." + id, null);
        }
        saveCustomLedger(data);
    }

    @org.bukkit.event.EventHandler
    public void recoverCustomChestsOnWorldLoad(org.bukkit.event.world.WorldLoadEvent event) {
        // Startup records are separate from live ownership; never remove current-run chests.
        recoverCustomBlockChests();
    }

    private void removeCustomVisual(Location location) {
        if (!customBlockVisuals.contains(location)) return;
        org.bukkit.block.BlockState state = location.getBlock().getState();
        if (plugin.getSopCustomBlocksHook().removeBlock(location)) {
            customBlockVisuals.remove(location);
            state.update(true, false);
            forgetCustomChest(location);
        }
    }

    @org.bukkit.event.EventHandler(
            priority = org.bukkit.event.EventPriority.HIGHEST,
            ignoreCancelled = false)
    public void onCustomChestClick(org.bukkit.event.player.PlayerInteractEntityEvent action) {
        for (ActiveLootChest chest : activeChests) {
            if (chest.profile == null || !chest.profile.visual.equals("SOP_CUSTOM_BLOCKS"))
                continue;
            me.reil.voidrift.integration.SopCustomBlocksHook hook = plugin.getSopCustomBlocksHook();
            if (hook == null || !hook.isVisualEntity(chest.location, action.getRightClicked()))
                continue;
            action.setCancelled(true);
            if (!handleChestOpen(action.getPlayer(), chest.location)
                    && chest.location.getBlock().getState() instanceof Chest)
                action.getPlayer()
                        .openInventory(
                                ((Chest) chest.location.getBlock().getState()).getBlockInventory());
            return;
        }
    }

    private Location configuredPoint(ActiveEvent event, String path, ArenaDefinition arena) {
        ConfigurationSection root = arenaLootSection(event),
                p = root == null ? null : root.getConfigurationSection(path);
        if (p == null) return null;
        org.bukkit.World world = Bukkit.getWorld(p.getString("world", ""));
        if (world == null) return null;
        double x = p.getDouble("x"), y = p.getDouble("y"), z = p.getDouble("z");
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
        Location at = new Location(world, Math.floor(x), Math.floor(y), Math.floor(z));
        return arena != null && arena.isInside(at) && canPlaceChest(at.getBlock()) ? at : null;
    }

    private Location dropLocation(ActiveEvent event, Location death, Player player) {
        String mode = arenaString(event, "boss.drop-location", "DEATH");
        if (mode.equals("PLAYER")) return player == null ? null : player.getLocation();
        if (mode.equals("DEATH")) return death.clone();
        ArenaDefinition arena =
                plugin.getArenaManager().getArena(event.getDefinition().getArenaId());
        Location at =
                mode.equals("POINT")
                        ? configuredPoint(event, "boss.drop-point", arena)
                        : arena == null ? null : getRandomLocationInZone(arena, 80);
        return at == null ? null : at.add(.5, .2, .5);
    }

    private void protectDrop(Item item, Set<UUID> eligible) {
        if (eligible == null) return;
        java.util.TreeSet<String> ids = new java.util.TreeSet<>();
        for (UUID id : eligible) ids.add(id.toString());
        item.getPersistentDataContainer()
                .set(
                        dropRecipients,
                        org.bukkit.persistence.PersistentDataType.STRING,
                        String.join(",", ids));
    }

    @org.bukkit.event.EventHandler(
            priority = org.bukkit.event.EventPriority.HIGHEST,
            ignoreCancelled = true)
    public void pickupRestrictedDrop(org.bukkit.event.entity.EntityPickupItemEvent event) {
        String allowed =
                event.getItem()
                        .getPersistentDataContainer()
                        .get(dropRecipients, org.bukkit.persistence.PersistentDataType.STRING);
        if (allowed == null) return;
        if (!(event.getEntity() instanceof Player)
                || !java.util.Arrays.asList(allowed.split(","))
                        .contains(event.getEntity().getUniqueId().toString()))
            event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(
            priority = org.bukkit.event.EventPriority.HIGHEST,
            ignoreCancelled = true)
    public void preventRestrictedHopperPickup(
            org.bukkit.event.inventory.InventoryPickupItemEvent event) {
        if (event.getItem()
                        .getPersistentDataContainer()
                        .get(dropRecipients, org.bukkit.persistence.PersistentDataType.STRING)
                != null) event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(
            priority = org.bukkit.event.EventPriority.HIGHEST,
            ignoreCancelled = true)
    public void preventDropAccessMerge(org.bukkit.event.entity.ItemMergeEvent event) {
        String
                source =
                        event.getEntity()
                                .getPersistentDataContainer()
                                .get(
                                        dropRecipients,
                                        org.bukkit.persistence.PersistentDataType.STRING),
                target =
                        event.getTarget()
                                .getPersistentDataContainer()
                                .get(
                                        dropRecipients,
                                        org.bukkit.persistence.PersistentDataType.STRING);
        if (!java.util.Objects.equals(source, target)) event.setCancelled(true);
    }

    @org.bukkit.event.EventHandler(
            priority = org.bukkit.event.EventPriority.MONITOR,
            ignoreCancelled = true)
    public void rewardChestOpen(org.bukkit.event.inventory.InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Location at = inventoryLocation(event.getInventory());
        if (at == null) return;
        for (ActiveLootChest chest : activeChests)
            if (isSameBlock(chest.location, at)
                    && chest.profile != null
                    && chest.profile.hasExtraRewards()) {
                UUID id = event.getPlayer().getUniqueId();
                if (chest.eligible != null && !chest.eligible.contains(id)) return;
                if (chest.personal) {
                    if (chest.personalInventories.get(id) != event.getInventory()
                            || !chest.rewarded.add(id)) return;
                } else {
                    if (chest.sharedRewarded) return;
                    chest.sharedRewarded = true;
                }
                List<String> commands = new ArrayList<>();
                for (String command : chest.profile.commands)
                    commands.add(
                            command.replace("{chest_type}", chest.profile.id)
                                    .replace("{chest_name}", chest.profile.name));
                plugin.getRewardManager()
                        .giveChestReward(
                                (Player) event.getPlayer(),
                                chest.context,
                                new me.reil.voidrift.event.EventDefinition.RewardSet(
                                        chest.profile.money, 0, commands));
                return;
            }
    }

    private String arenaString(ActiveEvent event, String path, String def) {
        ConfigurationSection section = arenaLootSection(event);
        return section != null && section.contains(path) ? section.getString(path, def) : def;
    }

    private ConfigurationSection arenaLootSection(ActiveEvent event) {
        if (event == null || event.getDefinition() == null) return null;
        String arenaId = event.getDefinition().getArenaId();
        if (arenaId == null || arenaId.isEmpty()) return null;
        File file = new File(plugin.getDataFolder(), "arenas.yml");
        if (!file.exists()) return null;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        return cfg.getConfigurationSection("arenas." + arenaId + ".loot");
    }

    private void warnAboutMisplacedArenaLoot(ActiveEvent event) {
        if (event == null || event.getDefinition() == null) return;
        File file = new File(plugin.getDataFolder(), "arenas.yml");
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        String arenaId = event.getDefinition().getArenaId();
        ConfigurationSection arenaLoot = cfg.getConfigurationSection("arenas." + arenaId + ".loot");
        boolean arenaLootEmpty = arenaLoot == null || arenaLoot.getKeys(false).isEmpty();
        if (arenaLootEmpty
                && (cfg.isConfigurationSection("random") || cfg.isConfigurationSection("boss"))) {
            plugin.getLogger()
                    .warning(
                            "LootChestManager: looks like 'random:' or 'boss:' is placed at the"
                                    + " root of arenas.yml. Move it under arenas."
                                    + arenaId
                                    + ".loot with 6 spaces before random/boss.");
        }
    }

    private LootTable arenaLootTable(ActiveEvent event, String path) {
        ConfigurationSection section = arenaLootSection(event);
        if (section == null) return null;
        List<java.util.Map<?, ?>> raw = section.getMapList(path);
        if (raw == null || raw.isEmpty()) return null;
        List<LootEntry> entries = new ArrayList<LootEntry>();
        String selection =
                section.getString(path.substring(0, path.lastIndexOf('.')) + ".roll-mode", "AUTO");
        for (java.util.Map<?, ?> map : raw) {
            LootEntry entry =
                    parseLootEntry(
                            map,
                            "CHANCE"
                                    .equals(
                                            section.getString(
                                                    path.substring(0, path.lastIndexOf('.'))
                                                            + ".roll-mode",
                                                    "AUTO")),
                            selection.equals("WEIGHTED"));
            if (entry != null) entries.add(entry);
        }
        return entries.isEmpty() ? null : new LootTable(entries);
    }

    private List<LootEntry> rollLoot(ActiveEvent event, ChestType type, LootTable table) {
        if (table == null) return new ArrayList<LootEntry>();
        String mode =
                arenaString(
                        event, (type == ChestType.BOSS ? "boss" : "random") + ".roll-mode", "AUTO");
        if (mode.equals("WEIGHTED") || !mode.equals("CHANCE") && table.hasWeightedEntries()) {
            return table.rollWeighted(lootRolls(event, type));
        }

        List<LootEntry> result = new ArrayList<LootEntry>();
        for (LootEntry entry : table.getEntries()) {
            if (entry.getChance() > 0 && random.nextDouble() < entry.getChance()) {
                result.add(entry);
            }
        }
        return result;
    }

    private int lootRolls(ActiveEvent event, ChestType type) {
        String root = type == ChestType.BOSS ? "boss" : "random";
        int rolls = arenaInt(event, root + ".rolls", -1);
        if (rolls > 0) return rolls;

        int min = arenaInt(event, root + ".min-rolls", type == ChestType.BOSS ? 2 : 1);
        int max = arenaInt(event, root + ".max-rolls", type == ChestType.BOSS ? 4 : 3);
        min = Math.max(1, min);
        max = Math.max(min, max);
        return randomBetween(min, max);
    }

    private LootEntry parseLootEntry(java.util.Map<?, ?> map, boolean percent, boolean weighted) {
        String matName = readMapString(map, "material", readMapString(map, "item", "DIAMOND"));
        Material material;
        try {
            material = Material.valueOf(matName.toUpperCase(java.util.Locale.ROOT));
        } catch (Exception e) {
            material = Material.DIAMOND;
        }
        int amount = readMapInt(map, "amount", 1);
        double chance = readMapDouble(map, "chance", percent ? 100 : 1.0) / (percent ? 100 : 1);
        int weight = readMapInt(map, "weight", weighted ? 1 : 0);
        String displayName = readMapString(map, "display-name", readMapString(map, "name", null));
        return new LootEntry(
                material,
                Math.max(1, amount),
                Math.max(0.0, Math.min(1.0, chance)),
                Math.max(0, weight),
                displayName,
                map.containsKey("book") ? new HintBook(map.get("book")) : null);
    }

    private String readMapString(java.util.Map<?, ?> map, String key, String def) {
        Object value = map.get(key);
        return value == null ? def : String.valueOf(value);
    }

    private int readMapInt(java.util.Map<?, ?> map, String key, int def) {
        Object value = map.get(key);
        if (value == null) return def;
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private double readMapDouble(java.util.Map<?, ?> map, String key, double def) {
        Object value = map.get(key);
        if (value == null) return def;
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private ItemStack personalItem(LootEntry entry, ActiveEvent event, Player player) {
        ItemStack item = itemStack(entry);
        if (entry.getBook() != null && event != null && plugin.getHintBooks() != null)
            item = plugin.getHintBooks().prepare(item, entry.getBook(), event, player);
        if (item != null && event != null) plugin.getLootOrigins().mark(item, event);
        return item;
    }

    private ItemStack itemStack(LootEntry entry) {
        ItemStack item = new ItemStack(entry.getMaterial(), entry.getAmount());
        if (entry.getDisplayName() != null
                && !entry.getDisplayName().isEmpty()
                && !entry.getDisplayName().startsWith("sop:")) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(
                        ChatColor.translateAlternateColorCodes('&', entry.getDisplayName()));
                item.setItemMeta(meta);
            }
        }
        if (entry.getBook() != null) entry.getBook().apply(item, "{player}", "{event}");
        return item;
    }

    private void startParticleTask() {
        this.particleTask =
                Bukkit.getScheduler()
                        .runTaskTimer(
                                plugin,
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        for (ActiveLootChest chest : activeChests) {
                                            Location loc = chest.getLocation();
                                            if (loc.getWorld() == null) continue;
                                            String pName = chest.getParticleName();
                                            Particle p;
                                            try {
                                                p = Particle.valueOf(pName);
                                            } catch (IllegalArgumentException e) {
                                                p = Particle.END_ROD;
                                            }
                                            loc.getWorld()
                                                    .spawnParticle(
                                                            p,
                                                            loc.getX() + 0.5,
                                                            loc.getY() + 1.2,
                                                            loc.getZ() + 0.5,
                                                            5,
                                                            0.3,
                                                            0.3,
                                                            0.3,
                                                            0);
                                        }
                                    }
                                },
                                20L,
                                5L);
    }

    // === Types ===

    private enum ChestType {
        RANDOM,
        BOSS
    }

    private static final class ActiveLootChest {
        private ChestProfile profile;
        private ActiveEvent context;
        private final Set<UUID> rewarded = new HashSet<>();
        private boolean sharedRewarded;
        private boolean inventoryWritten;
        private final String eventId;
        private final Location location;
        private final Material originalType;
        private final ChestType type;
        private final String particleName;
        private final boolean pluginPlaced;
        private List<ItemStack> lootItems;
        private Inventory sharedInventory;
        private boolean personal;
        private Set<UUID> eligible;
        private final Map<UUID, Inventory> personalInventories = new LinkedHashMap<>();

        ActiveLootChest(
                String eventId,
                Location location,
                Material originalType,
                ChestType type,
                String particleName,
                boolean pluginPlaced) {
            this.eventId = eventId;
            this.location = location;
            this.originalType = originalType;
            this.type = type;
            this.particleName =
                    particleName == null || particleName.isEmpty()
                            ? "VILLAGER_HAPPY"
                            : particleName;
            this.pluginPlaced = pluginPlaced;
        }

        String getEventId() {
            return eventId;
        }

        Location getLocation() {
            return location;
        }

        Material getOriginalType() {
            return originalType;
        }

        ChestType getType() {
            return type;
        }

        String getParticleName() {
            return particleName;
        }

        boolean isPluginPlaced() {
            return pluginPlaced;
        }

        List<ItemStack> getLootItems() {
            return lootItems;
        }

        void setLootItems(List<ItemStack> items) {
            this.lootItems = items;
        }
    }
}
