package me.reil.voidrift.event;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.arena.ArenaDefinition;
import me.reil.voidrift.arena.ArenaManager;
import me.reil.voidrift.arena.WaveSpawner;
import me.reil.voidrift.config.EventsConfig;
import me.reil.voidrift.loot.LootEntry;
import me.reil.voidrift.loot.LootTable;
import me.reil.voidrift.modifier.EventModifier;
import me.reil.voidrift.objective.Objective;
import me.reil.voidrift.objective.ObjectiveType;
import me.reil.voidrift.objective.QuestStage;
import me.reil.voidrift.portal.PortalManager;
import me.reil.voidrift.reward.RewardManager;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Core event manager. Loads events from config, starts/stops them, manages lifecycle. */
public final class EventManager {

    private final VoidRiftPlugin plugin;
    private final EventsConfig config;
    private RandomEventPool randomPool;

    public YamlConfiguration getEventRules() {
        return me.reil.voidrift.config.StrictYaml.load(
                new File(plugin.getDataFolder(), "events.yml"));
    }

    private final ArenaManager arenaManager;
    private final WaveSpawner waveSpawner;
    private final PortalManager portalManager;
    private final RewardManager rewardManager;
    private final Map<String, EventDefinition> definitions =
            new LinkedHashMap<String, EventDefinition>();
    private final Map<String, ActiveEvent> activeEvents = new LinkedHashMap<String, ActiveEvent>();
    private final Map<String, Long> nextStartTimes = new LinkedHashMap<String, Long>();
    private final Map<String, LootTable> lootTables = new LinkedHashMap<String, LootTable>();
    private final Map<String, Set<Integer>> announcedWarnings =
            new LinkedHashMap<String, Set<Integer>>();
    private final Set<String> completionStopScheduled = new HashSet<String>();
    private final Set<String> completionExitOpened = new HashSet<String>();
    private final Map<String, Object> previewTokens = new LinkedHashMap<String, Object>();
    private final Set<String> manualStopScheduled = new HashSet<String>();

    public boolean isStartPending(String eventId) {
        return previewTokens.containsKey(eventId);
    }

    // Track last scheduled start date to avoid double-starting
    private final Map<String, String> lastScheduledStart = new LinkedHashMap<String, String>();

    public EventManager(
            VoidRiftPlugin plugin,
            EventsConfig config,
            ArenaManager arenaManager,
            WaveSpawner waveSpawner,
            PortalManager portalManager,
            RewardManager rewardManager) {
        this.plugin = plugin;
        this.config = config;
        this.arenaManager = arenaManager;
        this.waveSpawner = waveSpawner;
        this.portalManager = portalManager;
        this.rewardManager = rewardManager;
        loadEvents();
    }

    public void tick() {
        long now = System.currentTimeMillis();

        // Check for expired events — delayed stop (10 sec grace period with announcement)
        List<String> toStop = new ArrayList<String>();
        for (Map.Entry<String, ActiveEvent> entry : activeEvents.entrySet()) {
            ActiveEvent event = entry.getValue();
            if (event.isExpired() && !event.isFinished()) {
                // Mark as finishing, announce, stop after 10 seconds
                long overTime = now - event.getEndsAt();
                if (!event.isFinished()) {
                    // First tick after expiry — announce ending with title
                    event.finish();
                    Map<String, String> vars = new HashMap<String, String>();
                    vars.put("event", event.getDefinition().getDisplayName());
                    vars.put("id", event.getDefinition().getId());
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendTitle(
                                plugin.getLang()
                                        .color("&c✦ " + event.getDefinition().getDisplayName()),
                                plugin.getLang().msg("messages.event.ending-subtitle"),
                                10,
                                40,
                                10);
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.5f);
                    }
                    Bukkit.broadcastMessage(plugin.getLang().msg("messages.event.ending", vars));
                    final String eid = entry.getKey();
                    Bukkit.getScheduler()
                            .runTaskLater(
                                    plugin,
                                    new Runnable() {
                                        @Override
                                        public void run() {
                                            if (activeEvents.get(eid) == event) finalizeStop(eid);
                                        }
                                    },
                                    200L);
                }
            }
        }

        // Check scheduled events (DAILY/WEEKLY)
        if (config.isAutoStartEnabled()) {
            checkScheduledEvents(now);
            if (randomPool == null) randomPool = new RandomEventPool(plugin);
            randomPool.tick(this, now, config.getMaxActiveEvents());
        }

        // Auto-start events with 10 second preview
        if (config.isAutoStartEnabled()) {
            for (EventDefinition def : definitions.values()) {
                if (!def.isEnabled()) continue;
                // Skip fixed-time/manual events (they use their own scheduling or are started by
                // command)
                if (!isIntervalSchedule(def)) continue;
                if (activeEvents.containsKey(def.getId())) continue;
                Long nextStart = nextStartTimes.get(def.getId());
                if (nextStart == null) {
                    scheduleNextStart(def, now);
                    continue;
                }
                long timeUntilStart = nextStart - now;
                announceStartWarnings(def, timeUntilStart);
                if (now >= nextStart && activeEvents.size() < config.getMaxActiveEvents()) {
                    announcedWarnings.remove(def.getId());
                    previewAndStart(def.getId());
                }
            }
        }

        // Tick wave spawner for active events
        for (ActiveEvent event : new ArrayList<ActiveEvent>(activeEvents.values())) {
            if (!event.isFinished()) {
                if (!event.getDefinition().isGlobal()) waveSpawner.tick(event);
                tickControlScoring(event);
                plugin.getObjectiveTracker().tick(event);
            }
        }
    }

    private void tickControlScoring(ActiveEvent event) {
        if (event == null || event.getDefinition() == null) return;
        EventType type = event.getDefinition().getType();
        if (!event.getDefinition().isControlScoring()) return;

        ArenaDefinition arena = arenaManager.getArena(event.getDefinition().getArenaId());
        if (arena == null) return;

        spawnControlPointParticles(arena);

        int score = event.getDefinition().getControlScorePerSecond();
        if (score <= 0) return;

        List<Player> inside = new ArrayList<Player>();
        for (UUID playerId : event.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null
                    && player.isOnline()
                    && isInsideControlArea(arena, player.getLocation())) {
                inside.add(player);
            }
        }
        if (inside.isEmpty()) return;
        if (event.getDefinition().isControlContestedStopsScoring() && inside.size() > 1) return;

        Collections.sort(
                inside,
                new java.util.Comparator<Player>() {
                    @Override
                    public int compare(Player a, Player b) {
                        return Double.compare(
                                distanceToNearestControlPoint(arena, a.getLocation()),
                                distanceToNearestControlPoint(arena, b.getLocation()));
                    }
                });

        int limit = Math.min(inside.size(), event.getDefinition().getControlMaxScoringPlayers());
        for (int i = 0; i < limit; i++) {
            Player player = inside.get(i);
            event.addScore(player.getUniqueId(), score);
            plugin.getObjectiveTracker()
                    .onScoreUpdate(
                            event.getDefinition().getId(),
                            player.getUniqueId(),
                            event.getScore(player.getUniqueId()));
            plugin.getObjectiveTracker()
                    .onScoreGain(event.getDefinition().getId(), player.getUniqueId(), score);
        }
    }

    private boolean isInsideControlArea(ArenaDefinition arena, org.bukkit.Location location) {
        if (arena == null || location == null) return false;
        if (!arena.getControlPoints().isEmpty()) {
            for (ArenaDefinition.ControlPoint point : arena.getControlPoints()) {
                if (point != null && point.isInside(location)) return true;
            }
            return false;
        }
        return arena.isInside(location);
    }

    private double distanceToNearestControlPoint(ArenaDefinition arena, Location location) {
        if (arena == null || location == null || arena.getControlPoints().isEmpty()) return 0.0D;
        double best = Double.MAX_VALUE;
        for (ArenaDefinition.ControlPoint point : arena.getControlPoints()) {
            if (point == null
                    || point.getLocation() == null
                    || point.getLocation().getWorld() == null) continue;
            if (location.getWorld() == null
                    || !location.getWorld().equals(point.getLocation().getWorld())) continue;
            best = Math.min(best, location.distanceSquared(point.getLocation()));
        }
        return best == Double.MAX_VALUE ? 0.0D : best;
    }

    private void spawnControlPointParticles(ArenaDefinition arena) {
        if (arena == null || arena.getControlPoints().isEmpty()) return;
        if (!plugin.getConfig().getBoolean("display.control-points.enabled", true)) return;
        String particleName =
                plugin.getConfig().getString("display.control-points.particle", "END_ROD");
        Particle particle;
        try {
            particle = Particle.valueOf(particleName);
        } catch (Exception e) {
            particle = Particle.END_ROD;
        }
        int points =
                Math.max(8, plugin.getConfig().getInt("display.control-points.ring-points", 24));
        double yOffset = plugin.getConfig().getDouble("display.control-points.y-offset", 0.15D);

        for (ArenaDefinition.ControlPoint point : arena.getControlPoints()) {
            if (point == null
                    || point.getLocation() == null
                    || point.getLocation().getWorld() == null) continue;
            Location center = point.getLocation();
            double radius = Math.max(1.0D, point.getRadius());
            for (int i = 0; i < points; i++) {
                double angle = (Math.PI * 2.0D * i) / points;
                double x = center.getX() + Math.cos(angle) * radius;
                double z = center.getZ() + Math.sin(angle) * radius;
                center.getWorld()
                        .spawnParticle(particle, x, center.getY() + yOffset, z, 1, 0, 0, 0, 0);
            }
        }
    }

    /** Actually stop the event (called 10 seconds after expiry announcement). */
    private void finalizeStop(String eventId) {
        stopEvent(eventId);
    }

    public void recordCompletion(ActiveEvent event, UUID playerId) {
        if (!event.markCompletion(playerId)) return;
        if (plugin.getStatsManager() != null) {
            long seconds =
                    Math.max(0L, (System.currentTimeMillis() - event.getStartedAt()) / 1000L);
            plugin.getStatsManager()
                    .addCompletion(
                            playerId,
                            event.getDefinition().getId(),
                            event.getScore(playerId),
                            (int) Math.min(Integer.MAX_VALUE, seconds));
        }
    }

    public boolean startEvent(String eventId) {
        previewTokens.remove(eventId);
        EventDefinition def = definitions.get(eventId);
        if (def == null || activeEvents.containsKey(eventId)) return false;
        if (activeEvents.size() >= config.getMaxActiveEvents()) return false;
        for (ActiveEvent running : activeEvents.values())
            if (!def.isGlobal()
                    && !running.getDefinition().isGlobal()
                    && def.getArenaId() != null
                    && !def.getArenaId().isEmpty()
                    && def.getArenaId().equals(running.getDefinition().getArenaId())) return false;
        if (!def.isEnabled()) {
            plugin.getLogger().warning("Cannot start event '" + eventId + "': event is disabled");
            return false;
        }

        List<String> issues = validateEvent(def);
        if (!issues.isEmpty()) {
            plugin.getLogger().warning("Cannot start event '" + eventId + "':");
            for (String issue : issues) {
                plugin.getLogger().warning(" - " + issue);
            }
            return false;
        }

        ActiveEvent event = new ActiveEvent(def);

        // Roll modifiers
        if (!def.isGlobal()
                && def.getType() != EventType.ISLAND_WAR
                && plugin.getModifierManager() != null) {
            ArenaDefinition zone = arenaManager.getArena(def.getArenaId());
            List<EventModifier> mods = plugin.getModifierManager().rollModifiers(zone);
            event.setModifiers(mods);
        }

        activeEvents.put(eventId, event);

        // Init objective tracking
        plugin.getObjectiveTracker().onEventStart(eventId);

        if (!def.isGlobal() && def.getType() != EventType.ISLAND_WAR) {
            // Spawn first pack immediately so events do not feel empty at start.
            waveSpawner.spawnNow(event);

            // Spawn random loot chests
            plugin.getLootChestManager().spawnRandomChests(event);

            // Build portals. Some hard rifts keep the exit closed until the objective is complete.
            portalManager.buildPortal(eventId, !def.isExitOpensOnComplete());

        } else if (def.isAutomaticParticipation()) {
            for (Player player : Bukkit.getOnlinePlayers()) tryAutomaticJoin(player);
        }

        // Island War initialization (auto-register all online islands)
        if (def.getType() == EventType.ISLAND_WAR && plugin.getIslandWarManager() != null) {
            plugin.getIslandWarManager().onStart(event);
        }

        // Sound effect
        if (plugin.getSoundManager() != null) {
            plugin.getSoundManager().playSoundAll("event-start");
        }

        // Broadcast start
        Map<String, String> startVars = new HashMap<String, String>();
        startVars.put("event", def.getDisplayName());
        startVars.put("id", eventId);
        Bukkit.broadcastMessage(plugin.getLang().msg("messages.event.started", startVars));

        // Title to all players
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendTitle(
                    plugin.getLang().color("&d✦ " + def.getDisplayName()),
                    plugin.getLang().msg("messages.event.portal-open-subtitle"),
                    10,
                    40,
                    10);
            p.playSound(p.getLocation(), Sound.BLOCK_PORTAL_TRIGGER, 0.7f, 1.5f);
        }

        plugin.getLogger().info("Event started: " + eventId);
        return true;
    }

    /**
     * Start event with preview countdown (title + subtitle + sound every second). Like the old
     * SkyBound plugin.
     */
    public boolean previewAndStart(final String eventId) {
        if (previewTokens.containsKey(eventId)) return false;
        final EventDefinition def = definitions.get(eventId);
        if (def == null || activeEvents.containsKey(eventId)) return false;
        if (!def.isEnabled()) return false;
        if (def.getType() == EventType.ISLAND_WAR) return startEvent(eventId);

        // Get preview settings from first ENTRY portal
        int previewSeconds = 10;
        String previewTitle = "&d✦ Событие начинается";
        String previewSubtitle = "&eЧерез {seconds} сек...";
        Sound previewSound = Sound.BLOCK_NOTE_BLOCK_PLING;
        float previewVolume = 1.0f;
        float previewPitch = 1.0f;

        for (me.reil.voidrift.portal.PortalDefinition portal : portalManager.getPortals(eventId)) {
            if (portal.getType() == me.reil.voidrift.portal.PortalType.ENTRY
                    || portal.getType() == me.reil.voidrift.portal.PortalType.DYNAMIC) {
                previewSeconds = portal.getPreviewSeconds();
                previewTitle = portal.getPreviewTitle();
                previewSubtitle = portal.getPreviewSubtitle();
                previewSound = portal.getPreviewSound();
                previewVolume = portal.getPreviewSoundVolume();
                previewPitch = portal.getPreviewSoundPitch();
                break;
            }
        }
        if (!def.isPreviewEnabled()) {
            previewSeconds = 0;
        } else if (def.getPreviewSeconds() >= 0) {
            previewSeconds = def.getPreviewSeconds();
        }

        if (previewSeconds <= 0) {
            return startEvent(eventId);
        }
        final Object previewToken = new Object();
        previewTokens.put(eventId, previewToken);

        // Countdown with title/subtitle/sound each second
        final String fTitle = previewTitle;
        final String fSubtitle = previewSubtitle;
        final Sound fSound = previewSound;
        final float fVol = previewVolume;
        final float fPitch = previewPitch;

        for (int i = previewSeconds; i >= 1; i--) {
            final int countdown = i;
            Bukkit.getScheduler()
                    .runTaskLater(
                            plugin,
                            new Runnable() {
                                @Override
                                public void run() {
                                    if (previewTokens.get(eventId) != previewToken
                                            || definitions.get(eventId) != def) return;
                                    String title =
                                            ChatColor.translateAlternateColorCodes('&', fTitle);
                                    String subtitle =
                                            ChatColor.translateAlternateColorCodes(
                                                    '&',
                                                    fSubtitle.replace(
                                                            "{seconds}",
                                                            String.valueOf(countdown)));
                                    for (Player p : Bukkit.getOnlinePlayers()) {
                                        p.sendTitle(title, subtitle, 0, 25, 0);
                                        p.playSound(p.getLocation(), fSound, fVol, fPitch);
                                    }
                                }
                            },
                            (long) (previewSeconds - i) * 20L);
        }

        // Start after countdown
        Bukkit.getScheduler()
                .runTaskLater(
                        plugin,
                        new Runnable() {
                            @Override
                            public void run() {
                                if (previewTokens.get(eventId) != previewToken
                                        || definitions.get(eventId) != def) return;
                                previewTokens.remove(eventId);
                                if (!startEvent(eventId))
                                    nextStartTimes.put(
                                            eventId, System.currentTimeMillis() + 30000L);
                            }
                        },
                        (long) previewSeconds * 20L);

        return true;
    }

    public boolean stopEvent(String eventId) {
        manualStopScheduled.remove(eventId);
        boolean cancelledPreview = previewTokens.remove(eventId) != null;
        ActiveEvent event = activeEvents.get(eventId);
        if (event == null) return cancelledPreview;
        plugin.getObjectiveTracker().onEventEnding(event);
        activeEvents.remove(eventId);
        completionStopScheduled.remove(eventId);
        if (plugin.getPuzzles() != null) plugin.getPuzzles().clear(eventId);
        completionExitOpened.remove(eventId);

        event.finish();

        // Island War cleanup
        if (event.getDefinition().getType() == EventType.ISLAND_WAR
                && plugin.getIslandWarManager() != null) {
            plugin.getIslandWarManager().onEnd(event);
        }

        // Update leaderboard
        plugin.getLeaderboard().onEventEnd(event);

        rewardTimerWinners(event);

        // Optional consolation/end reward for unfinished players.
        if (!event.getDefinition().isTopScoreWinnerMode()
                && event.getDefinition().getGraph() == null
                && plugin.getConfig()
                        .getBoolean("event-completion.reward-unfinished-on-stop", false)) {
            for (UUID playerId : event.getParticipants()) {
                if (plugin.getObjectiveTracker().hasCompleted(eventId, playerId)) continue;
                Player player = Bukkit.getPlayer(playerId);
                if (player != null) {
                    rewardManager.giveRewards(player, event);
                }
            }
        }
        giveParticipationRewards(event);

        if (!event.getDefinition().isGlobal()) {
            // Destroy portal (particles disappear, players returned)
            portalManager.returnEventPlayers(event);
            portalManager.destroyPortal(eventId);

            // Despawn mobs
            waveSpawner.cleanup(event);

            // Restore arena blocks changed during the event
            plugin.getArenaRollbackManager().restore(event);

            // Remove temporary loot chests

        }
        plugin.getLootOrigins().end(event);
        plugin.getLootChestManager().onEventEnd(event);
        // Clear objective progress after rewards are resolved.
        plugin.getObjectiveTracker().onEventEnd(eventId);

        // Schedule next
        EventDefinition def = definitions.get(eventId);
        if (def != null && isIntervalSchedule(def)) {
            scheduleNextStart(def, System.currentTimeMillis());
        }

        Map<String, String> stopVars = new HashMap<String, String>();
        stopVars.put("event", event.getDefinition().getDisplayName());
        stopVars.put("id", eventId);
        Bukkit.broadcastMessage(plugin.getLang().msg("messages.event.ended", stopVars));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendTitle(
                    plugin.getLang().color("&6✦ " + event.getDefinition().getDisplayName()),
                    plugin.getLang().msg("messages.event.completed-subtitle"),
                    10,
                    40,
                    10);
        }
        return true;
    }

    private void rewardTimerWinners(ActiveEvent event) {
        if (event == null || event.getDefinition() == null) return;
        EventDefinition def = event.getDefinition();
        if (!def.isTimerFinishMode()) return;
        if (!def.isTopScoreWinnerMode()) {
            for (UUID id : event.getParticipants()) {
                if (!plugin.getObjectiveTracker().hasCompleted(def.getId(), id)) continue;
                Player player = Bukkit.getPlayer(id);
                if (player != null && player.isOnline()) rewardManager.giveRewards(player, event);
            }
            return;
        }

        int winners = Math.max(1, def.getWinnerCount());
        int minScore = Math.max(0, def.getMinScoreToWin());
        List<Map.Entry<UUID, Integer>> top =
                event.getTopPlayers(def.getGraph() == null ? winners : Integer.MAX_VALUE);
        if (top.isEmpty()) return;

        int place = 1;
        for (Map.Entry<UUID, Integer> entry : top) {
            if (def.getGraph() != null
                    && !plugin.getObjectiveTracker().hasCompleted(def.getId(), entry.getKey()))
                continue;
            if (place > winners) break;
            if (entry.getValue() == null || entry.getValue().intValue() < minScore) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) continue;
            recordCompletion(event, entry.getKey());
            rewardManager.giveTopReward(player, event, place);
            player.sendMessage(
                    plugin.getLang()
                            .color(
                                    "&a✦ Победа! &7Место: &e#"
                                            + place
                                            + " &7Очки: &e"
                                            + entry.getValue()));
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
            place++;
        }
    }

    private void giveParticipationRewards(ActiveEvent event) {
        if (event == null || event.getDefinition() == null) return;
        if (event.getDefinition().getParticipationReward() == null
                || event.getDefinition().getParticipationReward().isEmpty()) return;
        for (UUID playerId : event.getParticipants()) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                rewardManager.giveParticipationReward(player, event);
            }
        }
    }

    /** Stop event with 10 second countdown (title + broadcast). */
    public void previewAndStop(final String eventId) {
        requestStop(eventId);
    }

    public boolean requestStop(final String eventId) {
        final ActiveEvent event = activeEvents.get(eventId);
        if (event == null || !manualStopScheduled.add(eventId)) return false;

        // Announce
        Map<String, String> psVars = new HashMap<String, String>();
        psVars.put("event", event.getDefinition().getDisplayName());
        psVars.put("id", eventId);
        Bukkit.broadcastMessage(plugin.getLang().msg("messages.event.ending", psVars));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendTitle(
                    plugin.getLang().color("&c✦ " + event.getDefinition().getDisplayName()),
                    plugin.getLang().msg("messages.event.ending-subtitle"),
                    10,
                    40,
                    10);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.5f);
        }

        // Stop after 10 seconds
        Bukkit.getScheduler()
                .runTaskLater(
                        plugin,
                        new Runnable() {
                            @Override
                            public void run() {
                                if (activeEvents.get(eventId) == event) stopEvent(eventId);
                            }
                        },
                        200L);
        return true;
    }

    /**
     * Called by ObjectiveTracker when a player/team completes the event objective. The event is
     * marked as finishing immediately so waves stop, then cleaned up after the configured delay.
     */
    public void scheduleCompletionStop(final ActiveEvent event) {
        if (event == null) return;
        // Personal global challenges remain available to everyone else until their timer expires.
        if (event.getDefinition().isGlobal() && !event.getDefinition().isSharedQuest()) return;
        final String eventId = event.getDefinition().getId();
        if (!plugin.getConfig().getBoolean("event-completion.auto-stop-enabled", true)) return;
        if (!activeEvents.containsKey(eventId)) return;
        if (!completionStopScheduled.add(eventId)) return;

        event.finish();
        if (!event.getDefinition().isGlobal()) waveSpawner.cleanup(event);
        openCompletionExit(event);

        int delaySeconds =
                Math.max(0, plugin.getConfig().getInt("event-completion.stop-delay-seconds", 10));
        Map<String, String> vars = new HashMap<String, String>();
        vars.put("event", event.getDefinition().getDisplayName());
        vars.put("id", eventId);
        vars.put("seconds", String.valueOf(delaySeconds));
        Bukkit.broadcastMessage(plugin.getLang().msg("messages.event.completed-closing", vars));

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendTitle(
                    plugin.getLang().color("&a✦ " + event.getDefinition().getDisplayName()),
                    plugin.getLang().msg("messages.event.completed-closing-subtitle", vars),
                    10,
                    50,
                    10);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.1f);
        }

        Bukkit.getScheduler()
                .runTaskLater(
                        plugin,
                        new Runnable() {
                            @Override
                            public void run() {
                                if (activeEvents.get(eventId) == event) stopEvent(eventId);
                            }
                        },
                        delaySeconds * 20L);
    }

    public void openCompletionExit(ActiveEvent event) {
        if (event == null || event.getDefinition() == null) return;
        if (event.getDefinition().isGlobal()) return;
        String eventId = event.getDefinition().getId();
        if (!activeEvents.containsKey(eventId)) return;
        if (!event.getDefinition().isExitRequired()
                || !event.getDefinition().isExitOpensOnComplete()) return;
        if (!completionExitOpened.add(eventId)) return;

        portalManager.openExitPortals(eventId);
        Map<String, String> exitVars = new HashMap<String, String>();
        exitVars.put("event", event.getDefinition().getDisplayName());
        exitVars.put("id", eventId);
        Bukkit.broadcastMessage(plugin.getLang().msg("messages.event.exit-opened", exitVars));
    }

    public void tryAutomaticJoin(Player player) {
        if (player == null
                || !player.isOnline()
                || player.getGameMode() != org.bukkit.GameMode.SURVIVAL
                || !player.hasPermission("voidrift.join")) return;
        for (ActiveEvent event : new ArrayList<ActiveEvent>(activeEvents.values())) {
            EventDefinition def = event.getDefinition();
            if (def.isGlobal()
                    && def.isAutomaticParticipation()
                    && !event.isFinished()
                    && !event.hasOptedOut(player.getUniqueId())
                    && !event.isParticipant(player.getUniqueId())
                    && def.allowsWorld(player.getLocation())) joinEvent(player, def.getId());
        }
    }

    public boolean joinEvent(Player player, String eventId) {
        if (!player.hasPermission("voidrift.join")) return false;
        ActiveEvent event = activeEvents.get(eventId);
        if (event == null || event.isFinished()) return false;
        for (ActiveEvent other : activeEvents.values()) {
            if (other == event && other.isParticipant(player.getUniqueId())) return true;
            if (other != event
                    && !other.getDefinition().isGlobal()
                    && !event.getDefinition().isGlobal()
                    && other.isParticipant(player.getUniqueId())) return false;
        }
        if (event.getParticipants().size() >= event.getDefinition().getMaxPlayers()) return false;
        if (event.getDefinition()
                        .getAdmission()
                        .rejection(event, player, System.currentTimeMillis())
                != null) return false;

        if (event.getDefinition().isGlobal()
                && (!event.getDefinition().allowsWorld(player.getLocation())
                        || player.getGameMode() != org.bukkit.GameMode.SURVIVAL)) return false;
        event.optIn(player.getUniqueId());
        // Island War: register the player's island (places heart + adds all members)
        if (event.getDefinition().getType() == EventType.ISLAND_WAR) {
            if (plugin.getIslandWarManager() == null) return false;
            return plugin.getIslandWarManager().registerIsland(event, player);
        }

        event.addParticipant(player.getUniqueId());
        if (portalManager != null) portalManager.rememberJoin(event, player);
        plugin.getObjectiveTracker().onPlayerJoin(eventId, player.getUniqueId());
        if (!event.getDefinition().isGlobal()) waveSpawner.spawnNow(event);
        // Apply modifiers to player
        if (!event.getDefinition().isGlobal() && plugin.getModifierManager() != null) {
            plugin.getModifierManager().applyToPlayer(player, event);
        }
        // Fire FlexAchievements event
        fireFlexEvent(player, "VOIDRIFT_EVENT_JOIN", eventId);
        return true;
    }

    public boolean leaveEvent(Player player, String eventId) {
        ActiveEvent event = activeEvents.get(eventId);
        if (event == null || !event.isParticipant(player.getUniqueId())) return false;
        if (event.getDefinition().isGlobal()) event.optOut(player.getUniqueId());
        event.removeParticipant(player.getUniqueId());
        return true;
    }

    public ActiveEvent getActiveEvent(String eventId) {
        return activeEvents.get(eventId);
    }

    public Collection<ActiveEvent> getActiveEvents() {
        return Collections.unmodifiableCollection(
                new ArrayList<ActiveEvent>(activeEvents.values()));
    }

    public Collection<EventDefinition> getDefinitions() {
        return Collections.unmodifiableCollection(definitions.values());
    }

    public EventDefinition getDefinition(String eventId) {
        return definitions.get(eventId);
    }

    public LootTable getLootTable(String eventId) {
        return lootTables.get(eventId);
    }

    /** Reload event definitions from file (hot reload). */
    public void reloadEvents() {
        loadEvents();
    }

    public void shutdown() {
        previewTokens.clear();
        for (String id : new ArrayList<String>(activeEvents.keySet())) {
            stopEvent(id);
        }
    }

    public void onMobKill(UUID playerId, String eventId) {
        ActiveEvent event = activeEvents.get(eventId);
        if (event != null && event.isParticipant(playerId)) {
            event.addScore(playerId, 1);
            // Update objective tracker
            plugin.getObjectiveTracker().onScoreUpdate(eventId, playerId, event.getScore(playerId));
            // Record kill stat
            if (plugin.getStatsManager() != null) {
                plugin.getStatsManager().addKill(playerId, eventId);
            }
        }
    }

    /** Called when a mob is killed — with details for objective tracking. */
    public void onMobKillDetailed(
            UUID playerId, String eventId, String mobType, String bossFile, boolean eliteMob) {
        onMobKillDetailed(playerId, eventId, mobType, bossFile, eliteMob, null);
    }

    public void onMobKillDetailed(
            UUID playerId,
            String eventId,
            String mobType,
            String bossFile,
            boolean eliteMob,
            me.reil.voidrift.objective.ItemSnapshot item) {
        ActiveEvent event = activeEvents.get(eventId);
        if (event != null && event.getDefinition().isGlobal()) {
            Player player = Bukkit.getPlayer(playerId);
            if (player == null
                    || !player.isOnline()
                    || player.getGameMode() != org.bukkit.GameMode.SURVIVAL
                    || !event.getDefinition().allowsWorld(player.getLocation())) return;
        }
        if (event != null && event.isParticipant(playerId)) {
            int score =
                    event.getDefinition()
                            .getKillScore(mobType, bossFile != null && !bossFile.isEmpty());
            event.addScore(playerId, score);
            plugin.getObjectiveTracker().onScoreUpdate(eventId, playerId, event.getScore(playerId));
            plugin.getObjectiveTracker()
                    .onMobKill(eventId, playerId, mobType, bossFile, eliteMob, item);
            plugin.getObjectiveTracker().onScoreGain(eventId, playerId, score);
            // Record kill stat
            if (plugin.getStatsManager() != null) {
                plugin.getStatsManager().addKill(playerId, eventId);
            }
            // Fire FlexAchievements boss kill event
            if (bossFile != null) {
                Player player = Bukkit.getPlayer(playerId);
                if (player != null) {
                    fireFlexEvent(player, "VOIDRIFT_BOSS_KILL", eventId);
                }
            }
        }
    }

    /** Fire a FlexAchievements event via reflection (if FlexAchievements is present). */
    private void fireFlexEvent(Player player, String eventType, String eventId) {
        try {
            Class<?> pluginClass = Class.forName("ru.flexachievements.FlexAchievementsPlugin");
            Object instance = pluginClass.getMethod("getInstance").invoke(null);
            if (instance == null) return;
            java.lang.reflect.Method processMethod =
                    instance.getClass()
                            .getMethod("process", Player.class, String.class, java.util.Map.class);
            java.util.Map<String, Object> context = new java.util.LinkedHashMap<String, Object>();
            context.put("event_id", eventId);
            processMethod.invoke(instance, player, eventType, context);
        } catch (Exception ignored) {
        }
    }

    private void loadEvents() {
        File file = new File(plugin.getDataFolder(), "events.yml");
        if (!file.exists()) {
            plugin.saveResource("events.yml", false);
        }

        FileConfiguration cfg = me.reil.voidrift.config.StrictYaml.load(file);
        ConfigurationSection section = cfg.getConfigurationSection("events");
        if (section != null)
            for (String id : section.getKeys(false)) {
                ConfigurationSection raw = section.getConfigurationSection(id);
                if (raw != null
                        && raw.contains("zone")
                        && !raw.contains("arena")
                        && !raw.contains("objectives")
                        && !raw.contains("quest-chain"))
                    plugin.getLogger()
                            .warning(
                                    "Legacy event '"
                                            + id
                                            + "': applying default completion rule in memory."
                                            + " Configure explicit objectives; see SCENARIOS.txt.");
            }
        me.reil.voidrift.config.EventSchema.validate(section);
        Map<String, EventDefinition> nextDefinitions = new LinkedHashMap<>();
        Map<String, LootTable> nextLoot = new LinkedHashMap<>();

        for (String id : section.getKeys(false)) {
            ConfigurationSection es = section.getConfigurationSection(id);
            if (es == null) continue;

            String displayName = es.getString("display-name", id);
            String description = es.getString("description", "");
            EventType type = parseType(es.getString("type", "WAVE_SURVIVAL"));
            String arenaId = es.getString("arena", es.getString("zone", ""));
            long duration = es.getLong("duration-seconds", 300);
            long interval = es.getLong("interval-seconds", 1800);
            int minPlayers = es.getInt("min-players", 1);
            int maxPlayers = es.getInt("max-players", 10);
            List<String> rewardCmds = es.getStringList("rewards.commands");
            double rewardMoney = es.getDouble("rewards.money", 0.0);
            long rewardXp = es.getLong("rewards.island-xp", 0L);
            long rewardCooldownSeconds = es.getLong("rewards.cooldown-seconds", 0L);
            int rewardEveryCompletions = es.getInt("rewards.every-completions", 1);

            // Objectives
            List<me.reil.voidrift.objective.Objective> objectives =
                    new ArrayList<me.reil.voidrift.objective.Objective>();
            List<Map<?, ?>> objList = es.getMapList("objectives");
            for (Map<?, ?> objMap : objList) {
                objectives.add(parseObjective(objMap));
            }
            String completeOn = es.getString("complete-on", "ANY");
            boolean completeOnAll = "ALL".equalsIgnoreCase(completeOn);
            String flexAchievement = es.getString("rewards.flex-achievement", null);

            EventDefinition def =
                    new EventDefinition(
                            id,
                            displayName,
                            description,
                            type,
                            arenaId,
                            duration,
                            interval,
                            minPlayers,
                            maxPlayers,
                            rewardCmds,
                            rewardMoney,
                            rewardXp,
                            objectives,
                            completeOnAll,
                            flexAchievement);
            def.setGlobal("GLOBAL".equalsIgnoreCase(es.getString("scope", "ARENA")));
            def.setAutomaticParticipation(
                    "AUTO".equalsIgnoreCase(es.getString("participation", "MANUAL")));
            def.setWorlds(es.getStringList("worlds"));
            def.setMechanics(EventMechanics.load(es.getConfigurationSection("mechanics")));
            def.setRewardCooldownSeconds(rewardCooldownSeconds);
            def.setRewardEveryCompletions(rewardEveryCompletions);
            def.setParticipationReward(
                    readRewardSet(es.getConfigurationSection("rewards.participation")));
            def.setTopRewards(readTopRewards(es.getConfigurationSection("rewards.top")));
            def.setEnabled(es.getBoolean("enabled", true));
            def.setPreviewEnabled(es.getBoolean("preview.enabled", true));
            def.setPreviewSeconds(es.getInt("preview.seconds", -1));
            def.setAnnouncementsEnabled(es.getBoolean("announcements.enabled", true));
            def.setWarningSeconds(readWarningSeconds(es));
            def.setPuzzles(
                    me.reil.voidrift.draft.DraftSpec.plain(es.getConfigurationSection("puzzles")));
            def.setReturnMode(es.getString("return-mode", "ORIGIN"));
            def.setVanillaMobDrops(es.getBoolean("vanilla-mob-drops", true));
            def.setBlockNaturalSpawns(es.getBoolean("block-natural-spawns", false));
            def.setNavigationCompass(es.getBoolean("navigation-compass", false));
            if (es.contains("navigation-mode")) def.setNavigationMode(es.getString("navigation-mode"));
            def.setHintDisplay(es.getString("hint-display", "CHAT"));
            def.setScenarioDisplay(es.getString("scenario-display", "CHAT"));
            def.setStageNotification(es.getString("stage-notification", "DEFAULT"));
            def.setExitRequired(es.getBoolean("exit-required", !def.isGlobal()));
            def.setExitOpensOnComplete(es.getBoolean("exit-opens-on-complete", false));
            def.setDefaultKillScore(es.getInt("scoring.default-kill", 1));
            def.setBossKillScore(es.getInt("scoring.boss-kill", 5));
            def.setMobKillScores(readMobKillScores(es.getConfigurationSection("scoring.mobs")));
            def.setResourceDefaultBlockScore(es.getInt("resource-race.default-block-score", 1));
            def.setResourceDefaultItemScore(es.getInt("resource-race.default-item-score", 1));
            def.setResourceBlockScores(
                    readScoreMap(es.getConfigurationSection("resource-race.blocks")));
            def.setResourceItemScores(
                    readScoreMap(es.getConfigurationSection("resource-race.items")));
            def.setPvpKillScore(es.getInt("pvp.kill-score", 1));
            def.setPvpDeathPenalty(es.getInt("pvp.death-penalty", 0));
            def.setControlScorePerSecond(es.getInt("control.score-per-second", 1));
            def.setControlMaxScoringPlayers(es.getInt("control.max-scoring-players", 1));
            def.setControlContestedStopsScoring(
                    es.getBoolean("control.contested-stops-scoring", false));
            def.setExtractionArtifactMaterial(
                    parseMaterial(
                            es.getString("extraction.artifact.material", "NETHER_STAR"),
                            Material.NETHER_STAR));
            def.setExtractionArtifactName(
                    es.getString("extraction.artifact.name", "&d✦ Реликт Бездны"));
            def.setExtractionArtifactLore(es.getStringList("extraction.artifact.lore"));
            def.setExtractionArtifactTarget(es.getString("extraction.artifact.target", "artifact"));

            // Schedule
            String schedule = es.getString("schedule", "INTERVAL");
            def.setSchedule(schedule);
            def.setScheduleTime(es.getString("schedule-time", null));
            def.setScheduleDay(es.getString("schedule-day", null));
            def.setRandomIntervalMinSeconds(
                    es.getLong(
                            "random-interval-min-seconds",
                            es.getLong("random-interval.min-seconds", Math.max(30L, interval))));
            def.setRandomIntervalMaxSeconds(
                    es.getLong(
                            "random-interval-max-seconds",
                            es.getLong("random-interval.max-seconds", Math.max(30L, interval))));
            def.setFinishMode(es.getString("finish-mode", "OBJECTIVE"));
            def.setWinnerMode(es.getString("winner-mode", "COMPLETERS"));
            def.setWinnerCount(es.getInt("winner-count", 1));
            def.setMinScoreToWin(es.getInt("min-score-to-win", 1));

            // Quest chain
            List<Map<?, ?>> questChainList = es.getMapList("quest-chain");
            if (!questChainList.isEmpty()) {
                List<QuestStage> stages = new ArrayList<QuestStage>();
                for (Map<?, ?> stageMap : questChainList) {
                    String stageMessage =
                            stageMap.containsKey("message")
                                    ? String.valueOf(stageMap.get("message"))
                                    : "";
                    List<Objective> stageObjectives = new ArrayList<Objective>();
                    Object objsRaw = stageMap.get("objectives");
                    if (objsRaw instanceof List) {
                        List<?> objsList = (List<?>) objsRaw;
                        for (Object o : objsList) {
                            if (o instanceof Map) {
                                stageObjectives.add(parseObjective((Map<?, ?>) o));
                            }
                        }
                    }
                    stages.add(
                            new QuestStage(
                                    stageObjectives,
                                    stageMessage,
                                    !stageMap.containsKey("complete-on")
                                            || "ALL"
                                                    .equalsIgnoreCase(
                                                            String.valueOf(
                                                                    stageMap.get("complete-on")))));
                }
                def.setQuestChain(stages);
            }

            def.setSharedQuest("TEAM".equalsIgnoreCase(es.getString("quest-progress", "TEAM")));
            def.setChestCatalog(
                    me.reil.voidrift.draft.DraftSpec.plain(
                            es.getConfigurationSection("chest-types")));
            if (es.contains("graph") && es.getBoolean("graph.enabled", true))
                def.setGraph(
                        new me.reil.voidrift.graph.ScenarioGraph(
                                me.reil.voidrift.draft.DraftSpec.plain(es.get("graph")),
                                questChainList));
            def.setAdmission(me.reil.voidrift.draft.DraftSpec.plain(es.get("admission")));
            nextDefinitions.put(id, def);

            // Load loot table
            List<Map<?, ?>> lootList = es.getMapList("loot-table");
            if (lootList.isEmpty()) {
                lootList = es.getMapList("loot");
            }
            if (!lootList.isEmpty()) {
                List<LootEntry> lootEntries = new ArrayList<LootEntry>();
                for (Map<?, ?> lootMap : lootList) {
                    String matStr = "DIAMOND";
                    if (lootMap.containsKey("item")) {
                        matStr = String.valueOf(lootMap.get("item"));
                    } else if (lootMap.containsKey("material")) {
                        matStr = String.valueOf(lootMap.get("material"));
                    }

                    // Check for sop: prefix (SopItemsCreator integration)
                    if (matStr.startsWith("sop:")) {
                        // Will be handled at drop time; store as-is with BARRIER placeholder
                        int lootAmount =
                                lootMap.containsKey("amount")
                                        ? Integer.parseInt(String.valueOf(lootMap.get("amount")))
                                        : 1;
                        double chance =
                                lootMap.containsKey("chance")
                                        ? Double.parseDouble(String.valueOf(lootMap.get("chance")))
                                        : 0.5;
                        String lootDisplayName =
                                lootMap.containsKey("display-name")
                                        ? String.valueOf(lootMap.get("display-name"))
                                        : matStr;
                        lootEntries.add(
                                new LootEntry(Material.BARRIER, lootAmount, chance, matStr));
                    } else {
                        Material mat;
                        try {
                            mat = Material.valueOf(matStr.toUpperCase());
                        } catch (IllegalArgumentException e) {
                            mat = Material.DIAMOND;
                        }
                        int lootAmount =
                                lootMap.containsKey("amount")
                                        ? Integer.parseInt(String.valueOf(lootMap.get("amount")))
                                        : 1;
                        double chance =
                                lootMap.containsKey("chance")
                                        ? Double.parseDouble(String.valueOf(lootMap.get("chance")))
                                        : 0.5;
                        String lootDisplayName =
                                lootMap.containsKey("display-name")
                                        ? String.valueOf(lootMap.get("display-name"))
                                        : null;
                        lootEntries.add(new LootEntry(mat, lootAmount, chance, lootDisplayName));
                    }
                }
                nextLoot.put(id, new LootTable(lootEntries));
            }
        }

        definitions.clear();
        definitions.putAll(nextDefinitions);
        previewTokens.clear();
        lootTables.clear();
        lootTables.putAll(nextLoot);
        nextStartTimes.keySet().retainAll(definitions.keySet());
        plugin.getLogger().info("Loaded " + definitions.size() + " event definitions.");
    }

    private Objective parseObjective(Map<?, ?> objMap) {
        return me.reil.voidrift.config.EventSchema.objective(objMap);
    }

    private Map<String, Integer> readMobKillScores(ConfigurationSection section) {
        return readScoreMap(section, true);
    }

    private Map<String, Integer> readScoreMap(ConfigurationSection section) {
        return readScoreMap(section, false);
    }

    private Map<String, Integer> readScoreMap(ConfigurationSection section, boolean lowerCaseKeys) {
        Map<String, Integer> result = new LinkedHashMap<String, Integer>();
        if (section == null) return result;
        for (String key : section.getKeys(false)) {
            String normalized =
                    lowerCaseKeys
                            ? key.toLowerCase(java.util.Locale.ROOT)
                            : key.toUpperCase(java.util.Locale.ROOT);
            result.put(normalized, Math.max(0, section.getInt(key, 1)));
        }
        return result;
    }

    private EventDefinition.RewardSet readRewardSet(ConfigurationSection section) {
        if (section == null) return EventDefinition.RewardSet.empty();
        double money = section.getDouble("money", 0.0D);
        long islandXp = section.getLong("island-xp", 0L);
        List<String> commands = section.getStringList("commands");
        return new EventDefinition.RewardSet(money, islandXp, commands);
    }

    private Map<Integer, EventDefinition.RewardSet> readTopRewards(ConfigurationSection section) {
        Map<Integer, EventDefinition.RewardSet> result =
                new LinkedHashMap<Integer, EventDefinition.RewardSet>();
        if (section == null) return result;
        for (String key : section.getKeys(false)) {
            try {
                int place = Math.max(1, Integer.parseInt(key));
                result.put(
                        Integer.valueOf(place),
                        readRewardSet(section.getConfigurationSection(key)));
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }

    /** Check for DAILY/WEEKLY scheduled events and start them at the configured time. */
    private void checkScheduledEvents(long now) {
        Calendar cal = Calendar.getInstance();
        int currentHour = cal.get(Calendar.HOUR_OF_DAY);
        int currentMinute = cal.get(Calendar.MINUTE);
        int currentSecond = cal.get(Calendar.SECOND);
        int currentDayOfWeek = cal.get(Calendar.DAY_OF_WEEK); // 1=Sunday, 2=Monday, ...
        String todayKey = cal.get(Calendar.YEAR) + "-" + cal.get(Calendar.DAY_OF_YEAR);

        for (EventDefinition def : definitions.values()) {
            String schedule = def.getSchedule();
            if (!def.isEnabled()) continue;
            if ("INTERVAL".equalsIgnoreCase(schedule)
                    || "RANDOM_INTERVAL".equalsIgnoreCase(schedule)
                    || "RANDOM".equalsIgnoreCase(schedule)
                    || "RANDOM_POOL".equalsIgnoreCase(schedule)
                    || "MANUAL".equalsIgnoreCase(schedule)) continue;
            if (activeEvents.containsKey(def.getId())) continue;
            if (activeEvents.size() >= config.getMaxActiveEvents()) continue;

            String scheduleTime = def.getScheduleTime();
            if (scheduleTime == null || scheduleTime.isEmpty()) continue;

            // Parse time "HH:mm"
            String[] parts = scheduleTime.split(":");
            if (parts.length != 2) continue;
            int targetHour, targetMinute;
            try {
                targetHour = Integer.parseInt(parts[0]);
                targetMinute = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                continue;
            }

            // Check if it's time to start (within 1 second window)
            if (currentHour != targetHour || currentMinute != targetMinute || currentSecond > 1)
                continue;

            if ("DAILY".equalsIgnoreCase(schedule)) {
                String key = def.getId() + "_" + todayKey;
                if (lastScheduledStart.containsKey(key)) continue;
                lastScheduledStart.put(key, todayKey);
                previewAndStart(def.getId());
            } else if ("WEEKLY".equalsIgnoreCase(schedule)) {
                String scheduleDay = def.getScheduleDay();
                if (scheduleDay == null) continue;
                int targetDay = parseDayOfWeek(scheduleDay);
                if (targetDay != currentDayOfWeek) continue;
                String key = def.getId() + "_" + todayKey;
                if (lastScheduledStart.containsKey(key)) continue;
                lastScheduledStart.put(key, todayKey);
                previewAndStart(def.getId());
            }
        }
    }

    private int parseDayOfWeek(String day) {
        switch (day.toUpperCase()) {
            case "SUNDAY":
                return Calendar.SUNDAY;
            case "MONDAY":
                return Calendar.MONDAY;
            case "TUESDAY":
                return Calendar.TUESDAY;
            case "WEDNESDAY":
                return Calendar.WEDNESDAY;
            case "THURSDAY":
                return Calendar.THURSDAY;
            case "FRIDAY":
                return Calendar.FRIDAY;
            case "SATURDAY":
                return Calendar.SATURDAY;
            default:
                return -1;
        }
    }

    private boolean isIntervalSchedule(EventDefinition def) {
        if (def == null || def.getSchedule() == null) return true;
        String schedule = def.getSchedule();
        return "INTERVAL".equalsIgnoreCase(schedule)
                || "RANDOM_INTERVAL".equalsIgnoreCase(schedule)
                || "RANDOM".equalsIgnoreCase(schedule);
    }

    private void scheduleNextStart(EventDefinition def, long fromMillis) {
        long seconds = Math.max(30L, def.getIntervalSeconds());
        String schedule = def.getSchedule();
        if ("RANDOM_INTERVAL".equalsIgnoreCase(schedule) || "RANDOM".equalsIgnoreCase(schedule)) {
            long min = Math.max(30L, def.getRandomIntervalMinSeconds());
            long max = Math.max(min, def.getRandomIntervalMaxSeconds());
            if (max > min) {
                seconds =
                        min
                                + java.util.concurrent.ThreadLocalRandom.current()
                                        .nextLong((max - min) + 1L);
            } else {
                seconds = min;
            }
        }
        nextStartTimes.put(def.getId(), fromMillis + (seconds * 1000L));
    }

    private void announceStartWarnings(EventDefinition def, long timeUntilStartMs) {
        if (!def.isAnnouncementsEnabled()) return;
        if (timeUntilStartMs <= 0L) return;
        if (activeEvents.size() >= config.getMaxActiveEvents()) return;

        Set<Integer> sent = announcedWarnings.get(def.getId());
        if (sent == null) {
            sent = new HashSet<Integer>();
            announcedWarnings.put(def.getId(), sent);
        }

        for (Integer warning : def.getWarningSeconds()) {
            if (warning == null || warning.intValue() <= 0) continue;
            int seconds = warning.intValue();
            long targetMs = seconds * 1000L;
            if (timeUntilStartMs <= targetMs && !sent.contains(Integer.valueOf(seconds))) {
                sent.add(Integer.valueOf(seconds));
                Map<String, String> vars = new HashMap<String, String>();
                vars.put("event", def.getDisplayName());
                vars.put("id", def.getId());
                vars.put("seconds", String.valueOf(seconds));
                vars.put("time", formatSeconds(seconds));
                String message = plugin.getLang().msg("messages.event.starting-soon", vars);
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (plugin.getPlayerSettingsManager()
                            .isStartWarningsEnabled(player.getUniqueId())) {
                        player.sendMessage(message);
                    }
                }
            }
        }
    }

    private List<Integer> readWarningSeconds(ConfigurationSection es) {
        List<Integer> warnings = new ArrayList<Integer>();
        if (es.isList("announcements.warning-seconds")) {
            for (Object raw : es.getList("announcements.warning-seconds")) {
                Integer value = parsePositiveInt(raw);
                if (value != null) warnings.add(value);
            }
        } else if (es.isInt("announcements.warning-seconds")) {
            int value = es.getInt("announcements.warning-seconds");
            if (value > 0) warnings.add(Integer.valueOf(value));
        }
        if (warnings.isEmpty()) {
            warnings.add(Integer.valueOf(300));
            warnings.add(Integer.valueOf(60));
            warnings.add(Integer.valueOf(10));
        }
        Collections.sort(warnings, Collections.reverseOrder());
        return warnings;
    }

    private Integer parsePositiveInt(Object raw) {
        if (raw == null) return null;
        try {
            int value = Integer.parseInt(String.valueOf(raw));
            return value > 0 ? Integer.valueOf(value) : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String formatSeconds(int seconds) {
        if (seconds >= 60 && seconds % 60 == 0) {
            return (seconds / 60) + " мин.";
        }
        if (seconds >= 60) {
            return (seconds / 60) + "м " + (seconds % 60) + "с";
        }
        return seconds + "с";
    }

    public List<String> validateEvent(EventDefinition def) {
        List<String> issues = new ArrayList<String>();
        if (def == null) {
            issues.add("event definition is null");
            return issues;
        }

        List<me.reil.voidrift.objective.Objective> puzzleGoals =
                new ArrayList<>(def.getObjectives());
        for (me.reil.voidrift.objective.QuestStage stage : def.getQuestChain())
            puzzleGoals.addAll(stage.getObjectives());
        for (me.reil.voidrift.objective.Objective goal : puzzleGoals)
            if (goal.getType() == me.reil.voidrift.objective.ObjectiveType.CUSTOM
                    && goal.getTarget() != null
                    && goal.getTarget().startsWith("answer:")
                    && !def.getPuzzles().containsKey(goal.getTarget().substring(7)))
                issues.add("Не настроена головоломка: " + goal.getTarget().substring(7));
        if (def.getDurationSeconds() <= 0) issues.add("duration-seconds must be greater than 0");
        if (def.getMaxPlayers() < 1) issues.add("max-players must be at least 1");
        if (def.getMinPlayers() < 0) issues.add("min-players cannot be negative");
        if (def.getMinPlayers() > def.getMaxPlayers())
            issues.add("min-players cannot be greater than max-players");
        if (def.isExitOpensOnComplete() && !def.isExitRequired()) {
            issues.add("exit-opens-on-complete requires exit-required: true");
        }

        List<Objective> itemGoals = new ArrayList<>(def.getObjectives());
        for (QuestStage stage : def.getQuestChain()) itemGoals.addAll(stage.getObjectives());
        for (Objective goal : itemGoals)
            for (String id : goal.getItemCondition().unavailableEnchantments())
                issues.add("Enchantment is not registered: " + id);
        if (plugin.getLootChestManager() != null) {
            List<String> modelIssues = plugin.getLootChestManager().validateScenarioModels(def);
            if (modelIssues != null) issues.addAll(modelIssues);
        }
        if (def.isGlobal()) return issues;

        if (def.getType() == EventType.ISLAND_WAR) {
            if (!plugin.getSkyBoundHook().isAvailable()) {
                issues.add("ISLAND_WAR requires SkyBound addon mode");
            }
            return issues;
        }

        String arenaId = def.getArenaId();
        if (arenaId == null || arenaId.trim().isEmpty()) {
            issues.add("arena is not set");
            return issues;
        }

        ArenaDefinition zone = arenaManager.getArena(arenaId);
        if (zone == null) {
            issues.add("arena '" + arenaId + "' does not exist");
            return issues;
        }
        issues.addAll(validateArena(zone, requiresMobs(def)));
        if (plugin.getLootChestManager() != null) {
            List<String> chestIssues = plugin.getLootChestManager().validateSettings(zone);
            if (chestIssues != null) for (String issue : chestIssues) issues.add(issue);
        }
        if (def.getMobMechanic() == EventType.BOSS_FIGHT && !hasBossMob(zone)) {
            issues.add("BOSS_FIGHT event requires at least one mobs.list entry with boss: true");
        }
        if (def.getMobMechanic() == EventType.BOSS_RUSH && !hasBossMob(zone)) {
            issues.add("BOSS_RUSH event requires mobs.list entries with boss: true");
        }
        validateEventTypeSettings(def, issues);
        return issues;
    }

    private void validateEventTypeSettings(EventDefinition def, List<String> issues) {
        if (def.getType() == EventType.RESOURCE_RACE) {
            if (def.getResourceDefaultBlockScore() <= 0
                    && def.getResourceBlockScores().isEmpty()
                    && def.getResourceDefaultItemScore() <= 0
                    && def.getResourceItemScores().isEmpty()) {
                issues.add(
                        "RESOURCE_RACE has no scoring: configure resource-race.default-* or"
                                + " resource-race.blocks/items");
            }
            if (!hasObjective(def, ObjectiveType.SCORE_POINTS)
                    && !hasObjective(def, ObjectiveType.MINE_BLOCK)
                    && !hasObjective(def, ObjectiveType.COLLECT_ITEM)) {
                issues.add(
                        "RESOURCE_RACE should have SCORE_POINTS, MINE_BLOCK or COLLECT_ITEM"
                                + " objective");
            }
        } else if (def.getType() == EventType.PVP_ARENA) {
            if (def.getPvpKillScore() <= 0) {
                issues.add("PVP_ARENA pvp.kill-score must be greater than 0");
            }
            if (!hasObjective(def, ObjectiveType.SCORE_POINTS)
                    && !hasObjective(def, ObjectiveType.KILL_STREAK)) {
                issues.add("PVP_ARENA should have SCORE_POINTS or KILL_STREAK objective");
            }
        } else if (def.getType() == EventType.TIMED_CHALLENGE) {
            if (!hasObjective(def, ObjectiveType.SURVIVE_TIME)
                    && !hasObjective(def, ObjectiveType.COMPLETE_BEFORE)
                    && !hasObjective(def, ObjectiveType.SCORE_POINTS)
                    && !hasObjective(def, ObjectiveType.KILL_MOBS)
                    && !hasObjective(def, ObjectiveType.MINE_BLOCK)
                    && !hasObjective(def, ObjectiveType.TRAVEL_DISTANCE)
                    && !hasObjective(def, ObjectiveType.DEAL_DAMAGE)
                    && !hasObjective(def, ObjectiveType.TAKE_DAMAGE)
                    && !hasObjective(def, ObjectiveType.CUSTOM)) {
                issues.add("TIMED_CHALLENGE has no supported objective");
            }
        } else if (def.getType() == EventType.WAVE_SURVIVAL) {
            if (!hasObjective(def, ObjectiveType.CLEAR_WAVES)
                    && !hasObjective(def, ObjectiveType.REACH_WAVE)
                    && !hasObjective(def, ObjectiveType.SURVIVE_TIME)) {
                issues.add(
                        "WAVE_SURVIVAL should have CLEAR_WAVES, REACH_WAVE or SURVIVE_TIME"
                                + " objective");
            }
        } else if (def.getType() == EventType.CAPTURE_POINT
                || def.getType() == EventType.KING_OF_THE_HILL) {
            if (def.getControlScorePerSecond() <= 0) {
                issues.add(
                        def.getType().name() + " control.score-per-second must be greater than 0");
            }
            if (!hasObjective(def, ObjectiveType.SCORE_POINTS)) {
                issues.add(def.getType().name() + " should have SCORE_POINTS objective");
            }
        } else if (def.getType() == EventType.BOSS_RUSH) {
            if (!hasObjective(def, ObjectiveType.KILL_BOSS)) {
                issues.add("BOSS_RUSH should have KILL_BOSS objective");
            }
        } else if (def.getType() == EventType.LOOT_HUNT || def.getType() == EventType.EXTRACTION) {
            if (!hasObjective(def, ObjectiveType.COLLECT_ITEM)
                    && !hasObjective(def, ObjectiveType.COLLECT_FROM_CHEST)
                    && !hasObjective(def, ObjectiveType.SCORE_POINTS)) {
                issues.add(
                        def.getType().name()
                                + " should have COLLECT_ITEM, COLLECT_FROM_CHEST or SCORE_POINTS"
                                + " objective");
            }
            if (def.getType() == EventType.EXTRACTION
                    && !hasObjective(def, ObjectiveType.USE_PORTAL)) {
                issues.add("EXTRACTION should have USE_PORTAL objective for exit");
            }
        } else if (def.getType() == EventType.DUNGEON_RUN) {
            if (!def.hasQuestChain() && def.getObjectives().isEmpty() && def.getGraph() == null) {
                issues.add("DUNGEON_RUN should have quest-chain or objectives");
            }
        } else if (def.getType() == EventType.ESCORT) {
            if (!hasObjective(def, ObjectiveType.USE_PORTAL)
                    && !hasObjective(def, ObjectiveType.CUSTOM)) {
                issues.add("ESCORT should have USE_PORTAL or CUSTOM objective");
            }
        } else if (def.getType() == EventType.CUSTOM
                && def.getObjectives().isEmpty()
                && !def.hasQuestChain()
                && def.getGraph() == null) {
            issues.add("CUSTOM event should have objectives or quest-chain");
        }
    }

    private boolean hasObjective(EventDefinition def, ObjectiveType type) {
        for (Objective objective : def.getObjectives()) {
            if (objective != null && objective.getType() == type) return true;
        }
        for (QuestStage stage : def.getQuestChain())
            for (Objective objective : stage.getObjectives())
                if (objective.getType() == type) return true;
        return false;
    }

    private Material parseMaterial(String raw, Material def) {
        if (raw == null || raw.trim().isEmpty()) return def;
        try {
            return Material.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (Exception ignored) {
            return def;
        }
    }

    public List<String> validateArena(ArenaDefinition zone, boolean requireMobs) {
        List<String> issues = new ArrayList<String>();
        if (zone == null) {
            issues.add("arena is null");
            return issues;
        }
        if (zone.getWorld() == null || Bukkit.getWorld(zone.getWorld()) == null) {
            issues.add("world is not loaded: " + zone.getWorld());
        }
        if (zone.getPos1() == null || zone.getPos2() == null) {
            issues.add("bounds.pos1/pos2 are not configured");
        }
        if (zone.getMaxMobs() < 0) issues.add("settings.max-mobs cannot be negative");
        if (zone.getScaleMobsPerPlayer() < 0)
            issues.add("settings.scale-mobs-per-player cannot be negative");
        validateSpawnSettings(zone, issues);
        for (ArenaDefinition.MobPool pool : zone.getMobPools()) {
            if ("ELITEMOBS".equalsIgnoreCase(pool.getMobType())) {
                if (plugin.getEliteMobsHook() == null || !plugin.getEliteMobsHook().isAvailable())
                    issues.add("EliteMobs unavailable: " + pool.getMobId());
                else if (pool.getEliteLevel() != 0
                        ? !plugin.getEliteMobsHook()
                                .canCreateMob(pool.getMobId(), pool.getEliteLevel())
                        : !plugin.getEliteMobsHook().canCreateBoss(pool.getMobId()))
                    issues.add("EliteMobs mob not found or invalid: " + pool.getMobId());
            } else if ("MYTHICMOBS".equalsIgnoreCase(pool.getMobType())
                    && (plugin.getMythicMobsHook() == null
                            || !plugin.getMythicMobsHook().isAvailable()))
                issues.add("MythicMobs unavailable: " + pool.getMobId());
            if (pool.getModelId() != null
                    && !pool.getModelId().isEmpty()
                    && (plugin.getFmmHook() == null || !plugin.getFmmHook().isAvailable()))
                issues.add("FreeMinecraftModels unavailable: " + pool.getModelId());
        }
        if (requireMobs) {
            if (zone.getSpawnPoints().isEmpty()) issues.add("no spawn points configured");
            if (zone.getMobPools().isEmpty()) issues.add("no mobs.list configured");
            if (zone.getMaxMobs() <= 0)
                issues.add("max-mobs must be greater than 0 for mob events");
        }
        return issues;
    }

    private boolean hasBossMob(ArenaDefinition zone) {
        if (zone == null) return false;
        for (ArenaDefinition.MobPool pool : zone.getMobPools()) {
            if (pool != null && pool.isBoss()) return true;
        }
        return false;
    }

    private void validateSpawnSettings(ArenaDefinition zone, List<String> issues) {
        ArenaDefinition.SpawnSettings spawn = zone.getSpawnSettings();
        if (spawn == null) {
            issues.add("settings.spawning is missing");
            return;
        }
        if (spawn.getIntervalSeconds() < 1)
            issues.add("settings.spawning.interval-seconds must be at least 1");
        if (spawn.getInitialMin() > spawn.getInitialMax())
            issues.add("settings.spawning.initial-min cannot be greater than initial-max");
        if (spawn.getPerCycleMin() > spawn.getPerCycleMax())
            issues.add("settings.spawning.per-cycle-min cannot be greater than per-cycle-max");
        if (spawn.getBossInitialMinionsMin() > spawn.getBossInitialMinionsMax()) {
            issues.add(
                    "settings.spawning.boss-fight.initial-minions-min cannot be greater than"
                            + " initial-minions-max");
        }
        if (spawn.getBossMinionsPerCycleMin() > spawn.getBossMinionsPerCycleMax()) {
            issues.add(
                    "settings.spawning.boss-fight.minions-per-cycle-min cannot be greater than"
                            + " minions-per-cycle-max");
        }
    }

    private boolean requiresMobs(EventDefinition def) {
        if (def == null || def.getType() == null) return false;
        EventType type = def.getMobMechanic();
        if (type == EventType.WAVE_SURVIVAL
                || type == EventType.BOSS_FIGHT
                || type == EventType.BOSS_RUSH) return true;
        if (type != EventType.DUNGEON_RUN) return false;
        return hasMobObjective(def, ObjectiveType.KILL_MOBS)
                || hasMobObjective(def, ObjectiveType.KILL_BOSS)
                || hasMobObjective(def, ObjectiveType.KILL_ELITE)
                || hasMobObjective(def, ObjectiveType.ALL_MOBS_DEAD)
                || hasMobObjective(def, ObjectiveType.CLEAR_WAVES);
    }

    private boolean hasMobObjective(EventDefinition def, ObjectiveType type) {
        if (hasObjective(def, type)) return true;
        for (QuestStage stage : def.getQuestChain()) {
            if (stage == null) continue;
            for (Objective objective : stage.getObjectives()) {
                if (objective != null && objective.getType() == type) return true;
            }
        }
        return false;
    }

    private EventType parseType(String str) {
        try {
            return EventType.valueOf(str.toUpperCase());
        } catch (IllegalArgumentException e) {
            return EventType.CUSTOM;
        }
    }
}
