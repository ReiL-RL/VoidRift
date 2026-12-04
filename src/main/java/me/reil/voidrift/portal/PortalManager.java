package me.reil.voidrift.portal;

import me.reil.voidrift.config.EventsConfig;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Portal system with rift particle visuals.
 *
 * Logic:
 * 1. Entry portal (static or dynamic) — walking into it teleports to event location
 * 2. Exit portal — on event location, only way to leave
 * 3. Return point — where players go when event ends or they exit
 * 4. Commands blocked inside event arena (without permission)
 */
public final class PortalManager {

    private final JavaPlugin plugin;
    private final EventReturnQueue returnQueue;
    private final Map<UUID, Location> quitLocations = new LinkedHashMap<>();
    private final EventsConfig config;
    private final Map<String, List<PortalDefinition>> eventPortals = new LinkedHashMap<String, List<PortalDefinition>>();
    private final Set<String> activeEventIds = new HashSet<String>();
    private final Set<String> exitOpenEventIds = new HashSet<String>();
    private final Map<UUID, Location> returnLocations = new LinkedHashMap<UUID, Location>();
    private final Map<UUID, String> playerEventIds = new LinkedHashMap<UUID, String>();
    private final Map<String, List<ArmorStand>> portalLabels = new LinkedHashMap<String, List<ArmorStand>>();
    private final Set<UUID> playersInEvent = new HashSet<UUID>();
    private BukkitTask ambientTask;
    private static final String LABEL_TAG = "voidrift_portal_label";
    private static final String LABEL_EVENT_PREFIX = "voidrift_event_";

    private static final long COOLDOWN_MS = 2000L;
    private final Map<UUID, Long> teleportCooldowns = new LinkedHashMap<UUID, Long>();

    public PortalManager(JavaPlugin plugin, EventsConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.returnQueue = new EventReturnQueue(plugin);
        loadPortals();
        startAmbientTask();
    }

    // === Lifecycle ===

    public void buildPortal(String eventId) {
        buildPortal(eventId, true);
    }

    public void buildPortal(String eventId, boolean includeExitPortals) {
        activeEventIds.add(eventId);
        if (includeExitPortals) {
            exitOpenEventIds.add(eventId);
        } else {
            exitOpenEventIds.remove(eventId);
        }
        purgeStalePortalLabels();
        purgePortalLabels(eventId);
        List<PortalDefinition> portals = eventPortals.get(eventId);
        if (portals == null || portals.isEmpty()) {
            plugin.getLogger().warning("No portals configured for event: " + eventId);
            return;
        }

        for (PortalDefinition portal : portals) {
            if (portal.getType() == PortalType.EXIT && !includeExitPortals) continue;
            if (portal.getType() == PortalType.DYNAMIC) {
                portal.rollDynamicLocation();
            }
            Location loc = portal.getActiveLocation();
            if (loc != null && loc.getWorld() != null) {
                loc.getWorld().playSound(loc, Sound.BLOCK_PORTAL_TRIGGER, 1.0f, 1.5f);
                spawnPortalLabel(eventId, portal, loc);
                plugin.getLogger().info("Portal " + portal.getId() + " activated at " + (int)loc.getX() + "," + (int)loc.getY() + "," + (int)loc.getZ());
            } else {
                plugin.getLogger().warning("Portal " + portal.getId() + " has no location set!");
            }
        }
    }

    public void openExitPortals(String eventId) {
        if (eventId == null || !activeEventIds.contains(eventId)) return;
        if (!exitOpenEventIds.add(eventId)) return;
        List<PortalDefinition> portals = eventPortals.get(eventId);
        if (portals == null || portals.isEmpty()) return;
        for (PortalDefinition portal : portals) {
            if (portal.getType() != PortalType.EXIT) continue;
            Location loc = portal.getActiveLocation();
            if (loc == null) loc = portal.getLocation();
            if (loc != null && loc.getWorld() != null) {
                loc.getWorld().playSound(loc, Sound.BLOCK_PORTAL_TRIGGER, 1.0f, 1.8f);
                spawnPortalLabel(eventId, portal, loc);
                plugin.getLogger().info("Exit portal " + portal.getId() + " unlocked at "
                        + (int) loc.getX() + "," + (int) loc.getY() + "," + (int) loc.getZ());
            }
        }
    }

    public void destroyPortal(String eventId) {
        activeEventIds.remove(eventId);
        exitOpenEventIds.remove(eventId);
        removePortalLabels(eventId);
        purgePortalLabels(eventId);
        purgeStalePortalLabels();
        List<PortalDefinition> portals = eventPortals.get(eventId);
        if (portals != null) {
            for (PortalDefinition portal : portals) {
                Location loc = portal.getActiveLocation();
                if (loc != null && loc.getWorld() != null) {
                    loc.getWorld().playSound(loc, Sound.BLOCK_GLASS_BREAK, 0.8f, 0.5f);
                }
                if (portal.getType() == PortalType.DYNAMIC) {
                    portal.clearActiveLocation();
                }
            }
        }
        returnAllPlayers(eventId);
    }

    // === Teleport logic ===

    /**
     * Check if player walks into any portal and teleport.
     * Called from PlayerMoveEvent.
     */
    public boolean handlePlayerMove(Player player) {
        if (isOnCooldown(player.getUniqueId())) return false;

        for (String eventId : activeEventIds) {
            List<PortalDefinition> portals = eventPortals.get(eventId);
            if (portals == null) continue;

            for (PortalDefinition portal : portals) {
                if (!portal.isInTriggerArea(player.getLocation())) continue;

                switch (portal.getType()) {
                    case ENTRY:
                    case DYNAMIC:
                        if (playersInEvent.contains(player.getUniqueId())) {
                            String currentEvent = playerEventIds.get(player.getUniqueId());
                            if (currentEvent != null && !currentEvent.equals(eventId)) continue;
                        }
                        // Reject a full/finished session before moving or recording a return point.
                        me.reil.voidrift.VoidRiftPlugin vrEntry = (me.reil.voidrift.VoidRiftPlugin) plugin;
                        me.reil.voidrift.event.ActiveEvent entering = vrEntry.getEventManager().getActiveEvent(eventId);
                        if (entering == null || entering.isFinished() || !player.hasPermission("voidrift.join")) return false;
                        if (entering.getParticipants().size() >= entering.getDefinition().getMaxPlayers()
                                && !entering.isParticipant(player.getUniqueId())) return false;
                        Location dest = portal.getDestination();
                        if (dest == null || dest.getWorld() == null) continue;
                        Location origin = player.getLocation().clone();
                        if (!player.teleport(dest)) return false;
                        if (!vrEntry.getEventManager().joinEvent(player, eventId)) {
                            player.teleport(origin);
                            return false;
                        }
                        returnLocations.putIfAbsent(player.getUniqueId(), origin);
                        playersInEvent.add(player.getUniqueId());
                        playerEventIds.put(player.getUniqueId(), eventId);
                        vrEntry.getObjectiveTracker().onPortalUse(eventId, player.getUniqueId(), portal.getId());
                        vrEntry.getObjectiveTracker().onEnterZone(eventId, player.getUniqueId(), entering.getDefinition().getArenaId());
                        player.sendMessage(vrEntry.getLang().msg("messages.portal.enter"));
                        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                        setCooldown(player.getUniqueId());
                        return true;

                    case EXIT:
                        String trackedEvent = playerEventIds.get(player.getUniqueId());
                        if (trackedEvent != null && !eventId.equals(trackedEvent)) continue;
                        me.reil.voidrift.event.ActiveEvent exiting =
                                ((me.reil.voidrift.VoidRiftPlugin) plugin)
                                        .getEventManager().getActiveEvent(eventId);
                        if (!eventId.equals(trackedEvent)
                                && (exiting == null || !exiting.isParticipant(player.getUniqueId()))) continue;
                        if (!exitOpenEventIds.contains(eventId)) {
                            try {
                                me.reil.voidrift.VoidRiftPlugin vr = (me.reil.voidrift.VoidRiftPlugin) plugin;
                                player.sendMessage(vr.getLang().msg("messages.portal.exit-locked"));
                            } catch (Exception ignored) {}
                            setCooldown(player.getUniqueId());
                            return true;
                        }
                        // Teleport OUT of event
                        Location returnLoc = returnLocations.get(player.getUniqueId());
                        if (returnLoc == null) returnLoc = portal.getDestination();
                        if (returnLoc == null) returnLoc = player.getWorld().getSpawnLocation();
                        if (!player.teleport(returnLoc)) return false;
                        returnLocations.remove(player.getUniqueId());
                        playersInEvent.remove(player.getUniqueId());
                        playerEventIds.remove(player.getUniqueId());
                        try {
                            me.reil.voidrift.VoidRiftPlugin vr = (me.reil.voidrift.VoidRiftPlugin) plugin;
                            vr.getObjectiveTracker().onPortalUse(eventId, player.getUniqueId(), portal.getId(), "exit");
                            vr.getEventManager().leaveEvent(player, eventId);
                        } catch (Exception ignored) {}
                        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.2f);
                        // Use lang message
                        try {
                            me.reil.voidrift.VoidRiftPlugin vr = (me.reil.voidrift.VoidRiftPlugin) plugin;
                            player.sendMessage(vr.getLang().msg("messages.portal.exit"));
                            if (vr.getSoundManager() != null) vr.getSoundManager().playSound(player, "portal-exit");
                        } catch (Exception e2) {
                            player.sendMessage(((me.reil.voidrift.VoidRiftPlugin) plugin).getLang().msg("messages.portal.exit"));
                        }
                        setCooldown(player.getUniqueId());
                        return true;

                    case INTERMEDIATE:
                        if (!eventId.equals(playerEventIds.get(player.getUniqueId()))) continue;
                        // Teleport between arena portals
                        Location intDest = portal.getDestination();
                        if (intDest == null || intDest.getWorld() == null) continue;
                        if (!player.teleport(intDest)) return false;
                        try {
                            me.reil.voidrift.VoidRiftPlugin vr = (me.reil.voidrift.VoidRiftPlugin) plugin;
                            vr.getObjectiveTracker().onPortalUse(eventId, player.getUniqueId(), portal.getId());
                        } catch (Exception ignored) {}
                        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.5f);
                        setCooldown(player.getUniqueId());
                        return true;
                }
            }
        }
        return false;
    }

    // === Player state ===

    public boolean isPlayerInEvent(UUID playerId) {
        return playersInEvent.contains(playerId);
    }

    public void releasePlayer(UUID playerId) {
        if (playerId == null) return;
        playersInEvent.remove(playerId);
        returnLocations.remove(playerId);
        playerEventIds.remove(playerId);
    }

    public void rememberJoin(me.reil.voidrift.event.ActiveEvent event, Player player) {
        if (event.getDefinition().isGlobal()
                || event.getDefinition().getType() == me.reil.voidrift.event.EventType.ISLAND_WAR)
            return;
        me.reil.voidrift.arena.ArenaDefinition arena =
                ((me.reil.voidrift.VoidRiftPlugin) plugin)
                        .getArenaManager()
                        .getArena(event.getDefinition().getArenaId());
        if (arena != null && !arena.isInside(player.getLocation()))
            returnLocations.putIfAbsent(player.getUniqueId(), player.getLocation().clone());
    }

    public void rememberQuit(Player player) {
        for (me.reil.voidrift.event.ActiveEvent event :
                ((me.reil.voidrift.VoidRiftPlugin) plugin).getEventManager().getActiveEvents())
            if (event.isParticipant(player.getUniqueId()))
                quitLocations.put(player.getUniqueId(), player.getLocation().clone());
    }

    public void returnEventPlayers(me.reil.voidrift.event.ActiveEvent event) {
        if (event.getDefinition().isGlobal()
                || event.getDefinition().getType() == me.reil.voidrift.event.EventType.ISLAND_WAR)
            return;
        String eventId = event.getDefinition().getId();
        me.reil.voidrift.arena.ArenaDefinition arena =
                ((me.reil.voidrift.VoidRiftPlugin) plugin)
                        .getArenaManager()
                        .getArena(event.getDefinition().getArenaId());
        Set<UUID> members = new HashSet<>(event.getParticipants());
        for (UUID id : playersInEvent) if (eventId.equals(playerEventIds.get(id))) members.add(id);
        Map<UUID, Location> destinations = new LinkedHashMap<>();
        for (UUID id : members) {
            String tracked = playerEventIds.get(id);
            if (tracked != null && !eventId.equals(tracked)) continue;
            Player player = Bukkit.getPlayer(id);
            Location at =
                    player != null && player.isOnline()
                            ? player.getLocation()
                            : quitLocations.get(id);
            if (arena != null && at != null && !arena.isInside(at)) {
                releasePlayer(id);
                quitLocations.remove(id);
                continue;
            }
            Location target =
                    returnDestination(eventId, id, arena, event.getDefinition().getReturnMode());
            if (target != null) destinations.put(id, target);
            else
                plugin.getLogger()
                        .severe(
                                "No return destination outside arena for event "
                                        + eventId
                                        + " player "
                                        + id);
            releasePlayer(id);
            quitLocations.remove(id);
        }
        returnQueue.enqueueAll(destinations);
    }

    private Location returnDestination(
            String eventId, UUID id, me.reil.voidrift.arena.ArenaDefinition arena, String mode) {
        List<Location> choices = new ArrayList<>();
        if (!"SPAWN".equals(mode)) choices.add(returnLocations.get(id));
        Location hub = essentialsSpawn();
        if ("SPAWN".equals(mode)) {
            choices.add(hub);
            List<World> worlds = Bukkit.getWorlds();
            if (!worlds.isEmpty()) choices.add(worlds.get(0).getSpawnLocation());
        }
        for (PortalDefinition portal : getPortals(eventId))
            if (portal.getType() == PortalType.EXIT) choices.add(portal.getDestination());
        for (PortalDefinition portal : getPortals(eventId))
            if (portal.getType() == PortalType.ENTRY || portal.getType() == PortalType.DYNAMIC)
                choices.add(portal.getActiveLocation());
        choices.add(hub);
        for (World world : Bukkit.getWorlds()) choices.add(world.getSpawnLocation());
        for (Location point : choices)
            if (point != null
                    && point.getWorld() != null
                    && (arena == null || !arena.isInside(point))) return point.clone();
        return null;
    }

    private Location essentialsSpawn() {
        org.bukkit.plugin.Plugin essentials = Bukkit.getPluginManager().getPlugin("Essentials");
        if (essentials == null) return null;
        File spawn = new File(essentials.getDataFolder(), "spawn.yml");
        if (!spawn.isFile()) return null;
        ConfigurationSection point =
                me.reil.voidrift.config.StrictYaml.load(spawn)
                        .getConfigurationSection("spawns.default");
        if (point == null) return null;
        World world = Bukkit.getWorld(point.getString("world-name", ""));
        if (world == null)
            try {
                world = Bukkit.getWorld(UUID.fromString(point.getString("world", "")));
            } catch (IllegalArgumentException ignored) {
            }
        return world == null
                ? null
                : new Location(
                        world,
                        point.getDouble("x"),
                        point.getDouble("y"),
                        point.getDouble("z"),
                        (float) point.getDouble("yaw"),
                        (float) point.getDouble("pitch"));
    }

    public void returnAllPlayers(String eventId) {
        for (UUID id : new ArrayList<>(playersInEvent)) {
            if (!eventId.equals(playerEventIds.get(id))) continue;
            Location target = returnDestination(eventId, id, null, "ORIGIN");
            if (target != null) returnQueue.enqueue(id, target);
            releasePlayer(id);
        }
    }

    // === Admin methods (save to file after each change) ===

    public void setPortalLocation(String eventId, String portalId, Location location) {
        List<PortalDefinition> portals = eventPortals.get(eventId);
        if (portals == null) return;
        for (PortalDefinition portal : portals) {
            if (portal.getId().equals(portalId)) { portal.setLocation(location); break; }
        }
        savePortals();
    }

    public void setPortalDestination(String eventId, String portalId, Location location) {
        List<PortalDefinition> portals = eventPortals.get(eventId);
        if (portals == null) return;
        for (PortalDefinition portal : portals) {
            if (portal.getId().equals(portalId)) { portal.setDestination(location); break; }
        }
        savePortals();
    }

    public void addDynamicLocation(String eventId, String portalId, Location location) {
        List<PortalDefinition> portals = eventPortals.get(eventId);
        if (portals == null) return;
        for (PortalDefinition portal : portals) {
            if (portal.getId().equals(portalId)) { portal.getDynamicLocations().add(location.clone()); break; }
        }
        savePortals();
    }

    /**
     * Create a new portal definition for an event (or update type if exists).
     */
    public void createPortal(String eventId, String portalId, PortalType type) {
        List<PortalDefinition> portals = eventPortals.get(eventId);
        if (portals == null) {
            portals = new ArrayList<PortalDefinition>();
            eventPortals.put(eventId, portals);
        }
        // If exists, update type
        for (PortalDefinition p : portals) {
            if (p.getId().equals(portalId)) {
                p.setType(type);
                savePortals();
                return;
            }
        }
        portals.add(new PortalDefinition(portalId, eventId, type));
        savePortals();
    }

    /**
     * Save all portal data to portals.yml.
     */
    public void savePortals() {
        File file = new File(plugin.getDataFolder(), "portals.yml");
        YamlConfiguration cfg = new YamlConfiguration();

        for (Map.Entry<String, List<PortalDefinition>> entry : eventPortals.entrySet()) {
            String eventId = entry.getKey();
            for (PortalDefinition portal : entry.getValue()) {
                String path = "portals." + eventId + "." + portal.getId();
                cfg.set(path + ".type", portal.getType().name());

                Location loc = portal.getLocation();
                if (loc != null) {
                    cfg.set(path + ".world", loc.getWorld() != null ? loc.getWorld().getName() : "world");
                    cfg.set(path + ".location.x", loc.getX());
                    cfg.set(path + ".location.y", loc.getY());
                    cfg.set(path + ".location.z", loc.getZ());
                    cfg.set(path + ".location.yaw", (double) loc.getYaw());
                    cfg.set(path + ".location.pitch", (double) loc.getPitch());
                }

                Location dest = portal.getDestination();
                if (dest != null) {
                    cfg.set(path + ".destination.world", dest.getWorld() != null ? dest.getWorld().getName() : "world");
                    cfg.set(path + ".destination.x", dest.getX());
                    cfg.set(path + ".destination.y", dest.getY());
                    cfg.set(path + ".destination.z", dest.getZ());
                }

                cfg.set(path + ".trigger-radius", portal.getTriggerRadius());
                cfg.set(path + ".particle", portal.getAmbientParticle().name());
                cfg.set(path + ".preview-seconds", portal.getPreviewSeconds());
                cfg.set(path + ".preview-title", portal.getPreviewTitle());
                cfg.set(path + ".preview-subtitle", portal.getPreviewSubtitle());
                cfg.set(path + ".preview-sound", portal.getPreviewSound().name());
                cfg.set(path + ".preview-sound-volume", (double) portal.getPreviewSoundVolume());
                cfg.set(path + ".preview-sound-pitch", (double) portal.getPreviewSoundPitch());

                // Dynamic locations
                if (!portal.getDynamicLocations().isEmpty()) {
                    List<Map<String, Object>> dynList = new ArrayList<Map<String, Object>>();
                    for (Location dl : portal.getDynamicLocations()) {
                        Map<String, Object> m = new LinkedHashMap<String, Object>();
                        m.put("x", dl.getX());
                        m.put("y", dl.getY());
                        m.put("z", dl.getZ());
                        dynList.add(m);
                    }
                    cfg.set(path + ".dynamic-locations", dynList);
                }
            }
        }

        try {
            me.reil.voidrift.config.YamlFiles.save(file, cfg);
        } catch (java.io.IOException e) {
            plugin.getLogger().severe("Failed to save portals.yml: " + e.getMessage());
        }
    }

    public boolean isEventActive(String eventId) { return activeEventIds.contains(eventId); }

    /**
     * Reload portals from file.
     */
    public void reloadPortals() {
        eventPortals.clear();
        purgeAllPortalLabels();
        loadPortals();
    }
    public Collection<PortalDefinition> getPortals(String eventId) {
        List<PortalDefinition> p = eventPortals.get(eventId);
        return p != null ? Collections.unmodifiableList(p) : Collections.<PortalDefinition>emptyList();
    }

    public Set<String> getAllEventIds() {
        return Collections.unmodifiableSet(eventPortals.keySet());
    }

    public void shutdown() {
        if (ambientTask != null) ambientTask.cancel();
        for (String eventId : new ArrayList<String>(portalLabels.keySet())) {
            removePortalLabels(eventId);
        }
        purgeAllPortalLabels();
        // Return everyone
        for (UUID playerId : new ArrayList<UUID>(playersInEvent)) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                Location ret = returnLocations.remove(playerId);
                if (ret != null) player.teleport(ret);
            }
        }
        playersInEvent.clear();
        playerEventIds.clear();
        activeEventIds.clear();
        returnQueue.close();
    }

    // === Ambient particles (rift effect) ===

    private void startAmbientTask() {
        this.ambientTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            private int tick = 0;
            @Override
            public void run() {
                tick++;
                boolean detailed = tick % 2 == 0;
                if (tick % 200 == 0) purgeStalePortalLabels();
                for (String eventId : activeEventIds) {
                    List<PortalDefinition> portals = eventPortals.get(eventId);
                    if (portals == null) continue;
                    for (PortalDefinition portal : portals) {
                        if (portal.getType() == PortalType.EXIT && !exitOpenEventIds.contains(eventId)) continue;
                        Location loc = portal.getActiveLocation();
                        if (loc == null || loc.getWorld() == null) continue;
                        Particle particle = getConfiguredParticle(portal.getType());
                        if (portal.getType() == PortalType.ENTRY || portal.getType() == PortalType.DYNAMIC) {
                            RiftParticles.spawnFull(loc, particle, detailed);
                        } else {
                            RiftParticles.spawnSmall(loc, particle, detailed);
                        }
                    }
                }
            }
        }, 20L, 3L); // Every 0.15 seconds for smooth rift
    }

    /**
     * Get configured particle type for a portal type from config.
     * Falls back to PORTAL if not configured.
     */
    public Particle getConfiguredParticle(PortalType type) {
        String configKey;
        switch (type) {
            case ENTRY: configKey = "portal.particles.entry"; break;
            case EXIT: configKey = "portal.particles.exit"; break;
            case INTERMEDIATE: configKey = "portal.particles.intermediate"; break;
            case DYNAMIC: configKey = "portal.particles.dynamic"; break;
            default: configKey = "portal.particles.entry"; break;
        }
        String particleName = plugin.getConfig().getString(configKey, "PORTAL");
        try {
            return Particle.valueOf(particleName.toUpperCase());
        } catch (IllegalArgumentException e) {
            return Particle.PORTAL;
        }
    }

    // === Cooldown ===

    private boolean isOnCooldown(UUID playerId) {
        Long last = teleportCooldowns.get(playerId);
        return last != null && (System.currentTimeMillis() - last) < COOLDOWN_MS;
    }

    private void setCooldown(UUID playerId) {
        teleportCooldowns.put(playerId, System.currentTimeMillis());
    }

    private void spawnPortalLabel(String eventId, PortalDefinition portal, Location base) {
        if (!plugin.getConfig().getBoolean("portal.labels.enabled", true)) return;
        if (portal.getType() != PortalType.ENTRY && portal.getType() != PortalType.DYNAMIC) return;

        String name = eventId;
        try {
            me.reil.voidrift.VoidRiftPlugin vr = (me.reil.voidrift.VoidRiftPlugin) plugin;
            me.reil.voidrift.event.EventDefinition def = vr.getEventManager().getDefinition(eventId);
            if (def != null) name = def.getDisplayName();
        } catch (Exception ignored) {}

        String format = plugin.getConfig().getString("portal.labels.format", "&d✦ {event}");
        double offsetY = plugin.getConfig().getDouble("portal.labels.offset-y", 2.4);
        Location labelLoc = base.clone().add(0.0, offsetY, 0.0);
        ArmorStand stand = (ArmorStand) labelLoc.getWorld().spawnEntity(labelLoc, EntityType.ARMOR_STAND);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setSmall(true);
        stand.setCustomNameVisible(true);
        try {
            stand.setMarker(true);
        } catch (NoSuchMethodError ignored) {}
        try {
            stand.addScoreboardTag(LABEL_TAG);
            stand.addScoreboardTag(LABEL_EVENT_PREFIX + eventId.toLowerCase(java.util.Locale.ROOT));
        } catch (NoSuchMethodError ignored) {}
        try {
            me.reil.voidrift.VoidRiftPlugin vr = (me.reil.voidrift.VoidRiftPlugin) plugin;
            stand.setCustomName(vr.getLang().color(format.replace("{event}", name).replace("{id}", eventId)));
        } catch (Exception e) {
            stand.setCustomName(format.replace("{event}", name).replace("{id}", eventId));
        }

        List<ArmorStand> list = portalLabels.get(eventId);
        if (list == null) {
            list = new ArrayList<ArmorStand>();
            portalLabels.put(eventId, list);
        }
        list.add(stand);
    }

    private void removePortalLabels(String eventId) {
        List<ArmorStand> labels = portalLabels.remove(eventId);
        if (labels == null) return;
        for (ArmorStand stand : labels) {
            if (stand != null && !stand.isDead()) {
                stand.remove();
            }
        }
    }

    private void purgePortalLabels(String eventId) {
        String eventTag = LABEL_EVENT_PREFIX + eventId.toLowerCase(java.util.Locale.ROOT);
        String displayName = eventId;
        try {
            me.reil.voidrift.VoidRiftPlugin vr = (me.reil.voidrift.VoidRiftPlugin) plugin;
            me.reil.voidrift.event.EventDefinition def = vr.getEventManager().getDefinition(eventId);
            if (def != null) displayName = ChatColor.stripColor(vr.getLang().color(def.getDisplayName()));
        } catch (Exception ignored) {}
        for (World world : Bukkit.getWorlds()) {
            for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
                String name = stand.getCustomName();
                String cleanName = name != null ? ChatColor.stripColor(name) : null;
                if (cleanName != null && (cleanName.contains(eventId) || cleanName.contains(displayName))) {
                    stand.remove();
                    continue;
                }
                try {
                    if (stand.getScoreboardTags().contains(LABEL_TAG)
                            && stand.getScoreboardTags().contains(eventTag)) {
                        stand.remove();
                    }
                } catch (NoSuchMethodError ignored) {
                    if (name != null && name.contains(eventId)) {
                        stand.remove();
                    }
                }
            }
        }
    }

    private void purgeAllPortalLabels() {
        for (World world : Bukkit.getWorlds()) {
            for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
                if (isVoidRiftPortalLabel(stand)) {
                    stand.remove();
                }
            }
        }
        portalLabels.clear();
    }

    private void purgeStalePortalLabels() {
        Set<String> activeTags = new HashSet<String>();
        for (String eventId : activeEventIds) {
            activeTags.add(LABEL_EVENT_PREFIX + eventId.toLowerCase(java.util.Locale.ROOT));
        }

        for (World world : Bukkit.getWorlds()) {
            for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
                if (!isVoidRiftPortalLabel(stand)) continue;
                boolean active = false;
                try {
                    for (String tag : stand.getScoreboardTags()) {
                        if (activeTags.contains(tag)) {
                            active = true;
                            break;
                        }
                    }
                } catch (NoSuchMethodError ignored) {}
                if (!active) stand.remove();
            }
        }
    }

    private boolean isVoidRiftPortalLabel(ArmorStand stand) {
        if (stand == null || stand.isDead()) return false;
        try {
            if (stand.getScoreboardTags().contains(LABEL_TAG)) return true;
        } catch (NoSuchMethodError ignored) {}

        String name = stand.getCustomName();
        String clean = name != null ? ChatColor.stripColor(name).trim() : "";
        return clean.startsWith("✦ ") && !stand.isVisible();
    }

    // === Config loading ===

    private void loadPortals() {
        File file = new File(plugin.getDataFolder(), "portals.yml");
        if (!file.exists()) { plugin.saveResource("portals.yml", false); }

        FileConfiguration cfg = me.reil.voidrift.config.StrictYaml.load(file);
        ConfigurationSection section = cfg.getConfigurationSection("portals");
        if (section == null) throw new IllegalArgumentException("Expected portals mapping");
        eventPortals.clear();

        for (String eventId : section.getKeys(false)) {
            ConfigurationSection eventSection = section.getConfigurationSection(eventId);
            if (eventSection == null) continue;

            List<PortalDefinition> portals = new ArrayList<PortalDefinition>();
            for (String portalId : eventSection.getKeys(false)) {
                ConfigurationSection ps = eventSection.getConfigurationSection(portalId);
                if (ps == null) continue;

                PortalType type = parseType(ps.getString("type", "ENTRY"));
                PortalDefinition portal = new PortalDefinition(portalId, eventId, type);

                String worldName = ps.getString("world", "world");
                World world = Bukkit.getWorld(worldName);

                if (ps.contains("location")) {
                    ConfigurationSection ls = ps.getConfigurationSection("location");
                    if (ls != null) portal.setLocation(new Location(world, ls.getDouble("x"), ls.getDouble("y"), ls.getDouble("z"), (float) ls.getDouble("yaw", 0), (float) ls.getDouble("pitch", 0)));
                }
                if (ps.contains("destination")) {
                    ConfigurationSection ds = ps.getConfigurationSection("destination");
                    if (ds != null) {
                        String dw = ds.getString("world", worldName);
                        portal.setDestination(new Location(Bukkit.getWorld(dw), ds.getDouble("x"), ds.getDouble("y"), ds.getDouble("z")));
                    }
                }
                if (ps.contains("dynamic-locations")) {
                    List<Map<?, ?>> dynList = ps.getMapList("dynamic-locations");
                    for (Map<?, ?> m : dynList) {
                        portal.getDynamicLocations().add(new Location(world,
                                Double.parseDouble(String.valueOf(m.get("x"))),
                                Double.parseDouble(String.valueOf(m.get("y"))),
                                Double.parseDouble(String.valueOf(m.get("z")))));
                    }
                }
                portal.setTriggerRadius(ps.getDouble("trigger-radius", 2.0));
                String particleName = ps.getString("particle", "PORTAL");
                try { portal.setAmbientParticle(Particle.valueOf(particleName)); } catch (IllegalArgumentException ignored) {}

                // Preview settings
                portal.setPreviewSeconds(ps.getInt("preview-seconds", 10));
                if (ps.contains("preview-title")) portal.setPreviewTitle(ps.getString("preview-title"));
                if (ps.contains("preview-subtitle")) portal.setPreviewSubtitle(ps.getString("preview-subtitle"));
                String prevSound = ps.getString("preview-sound", "BLOCK_NOTE_BLOCK_PLING");
                try { portal.setPreviewSound(Sound.valueOf(prevSound)); } catch (IllegalArgumentException ignored) {}
                portal.setPreviewSoundVolume((float) ps.getDouble("preview-sound-volume", 1.0));
                portal.setPreviewSoundPitch((float) ps.getDouble("preview-sound-pitch", 1.0));

                portals.add(portal);
            }
            if (!portals.isEmpty()) eventPortals.put(eventId, portals);
        }
        plugin.getLogger().info("Loaded portals for " + eventPortals.size() + " events.");
    }

    private PortalType parseType(String str) {
        try { return PortalType.valueOf(str.toUpperCase()); }
        catch (IllegalArgumentException e) { return PortalType.ENTRY; }
    }
}
