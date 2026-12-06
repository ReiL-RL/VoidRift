package me.reil.voidrift.objective;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.event.EventDefinition;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks objective progress for all players in active events. Checks completion and triggers
 * rewards + FlexAchievements.
 */
public final class ObjectiveTracker {

    private final VoidRiftPlugin plugin;
    private final me.reil.voidrift.display.StageNotifications stageNotifications;
    private final Map<String, Map<UUID, PlayerProgress>> eventProgress =
            new LinkedHashMap<String, Map<UUID, PlayerProgress>>();
    // Track players who already completed (don't reward twice)
    private final Map<String, Set<UUID>> completedPlayers = new LinkedHashMap<String, Set<UUID>>();
    private final Map<String, Map<UUID,String>> scenarioMessages = new LinkedHashMap<>();
    private final Map<String, Map<UUID,ScenarioHint>> scenarioHints = new LinkedHashMap<>();
    private final Map<String,Map<UUID,Set<String>>> pendingNarratives=new LinkedHashMap<>();
    private final Map<String,Map<UUID,ScenarioHint>> visibleNarratives=new LinkedHashMap<>();
    private static final class ScenarioHint {
        final String context, text;
        ScenarioHint(String context,String text){this.context=context;this.text=text;}
    }

    public ObjectiveTracker(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        this.stageNotifications = new me.reil.voidrift.display.StageNotifications(plugin);
    }

    // === Lifecycle ===

    public void onEventStart(String eventId) {
        stageNotifications.clear(eventId);
        scenarioMessages.remove(eventId);
        scenarioHints.remove(eventId);
        pendingNarratives.remove(eventId);visibleNarratives.remove(eventId);
        scenarioErrors.remove(eventId);
        eventProgress.put(eventId, new LinkedHashMap<UUID, PlayerProgress>());
        completedPlayers.put(eventId, new HashSet<UUID>());
    }

    public void onEventEnd(String eventId) {
        stageNotifications.clear(eventId);
        scenarioMessages.remove(eventId);
        scenarioHints.remove(eventId);
        pendingNarratives.remove(eventId);visibleNarratives.remove(eventId);
        if (plugin.getScenarioRewards() != null) plugin.getScenarioRewards().clear(eventId);
        Map<UUID, me.reil.voidrift.graph.GraphRun> runs = graphRuns.remove(eventId);
        if (runs != null) for (me.reil.voidrift.graph.GraphRun run : runs.values()) run.cancel();
        eventProgress.remove(eventId);
        completedPlayers.remove(eventId);
    }

    public void onPlayerJoin(String eventId, UUID playerId) {
        Map<UUID, PlayerProgress> map = eventProgress.get(eventId);
        if (map != null && !map.containsKey(playerId)) {
            map.put(playerId, new PlayerProgress(playerId));
        }
    }

    public PlayerProgress getPlayerProgress(String eventId, UUID playerId) {
        Map<UUID, PlayerProgress> map = eventProgress.get(eventId);
        if (map == null) return null;
        return map.get(playerId);
    }

    public boolean hasCompleted(String eventId, UUID playerId) {
        Set<UUID> completed = completedPlayers.get(eventId);
        return completed != null && completed.contains(playerId);
    }

    // === Progress reporters ===

    public void onMobKill(
            String eventId, UUID playerId, String mobType, String bossFile, boolean eliteMob) {
        onMobKill(eventId, playerId, mobType, bossFile, eliteMob, null);
    }

    public void onMobKill(
            String eventId,
            UUID playerId,
            String mobType,
            String bossFile,
            boolean eliteMob,
            ItemSnapshot item) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished() || !canTrack(event, playerId)) return;
        trackSkyBoundMission(playerId, eventId, "KILL_MOB", mobType, 1);
        if (eliteMob) {
            trackSkyBoundMission(playerId, eventId, "KILL_ELITE", mobType, 1);
        }
        if (bossFile != null && !bossFile.isEmpty()) {
            trackSkyBoundMission(playerId, eventId, "KILL_BOSS", bossFile, 1);
            trackSkyBoundMission(playerId, eventId, "LAST_HIT_BOSS", bossFile, 1);
        }

        List<Objective> objectives = getTrackObjectives(event, playerId);
        if (objectives.isEmpty()) return;

        PlayerProgress progress = getOrCreate(eventId, playerId);
        int offset = getTrackObjectiveOffset(event, playerId);

        for (int i = 0; i < objectives.size(); i++) {
            if (!graphTracks(event, playerId, i)) continue;
            Objective obj = objectives.get(i);
            if (!obj.getItemCondition().matches(item)) continue;
            int progressIndex = offset + i;
            switch (obj.getType()) {
                case KILL_MOBS:
                    if (matchesTarget(obj, mobType, bossFile))
                        progress.addProgress(progressIndex, 1);
                    break;
                case KILL_BOSS:
                    if (bossFile != null && matchesTarget(obj, null, bossFile))
                        progress.addProgress(progressIndex, 1);
                    break;
                case KILL_ELITE:
                    if (eliteMob && matchesTarget(obj, mobType, bossFile))
                        progress.addProgress(progressIndex, 1);
                    break;
                case KILL_STREAK:
                    if (matchesTarget(obj, mobType, bossFile))
                        progress.addProgress(progressIndex, 1);
                    break;
                case LAST_HIT_BOSS:
                    if (bossFile != null
                            && !bossFile.isEmpty()
                            && matchesTarget(obj, null, bossFile))
                        progress.addProgress(progressIndex, 1);
                    break;
                default:
                    break;
            }
        }
        checkCompletion(eventId, playerId, event);
    }

    public void onPlayerDeath(String eventId, UUID playerId) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished() || !canTrack(event, playerId)) return;
        trackSkyBoundMission(playerId, eventId, "DEATH", null, 1);
        int deaths = event.recordDeath(playerId);
        int lives = event.getDefinition().getAdmission().lives;
        if (lives > 0 && deaths >= lives) {
            event.removeParticipant(playerId);
            event.optOut(playerId);
            Player eliminated = Bukkit.getPlayer(playerId);
            if (eliminated != null)
                eliminated.sendMessage(
                        org.bukkit.ChatColor.RED + "Жизни в этом событии закончились.");
            return;
        }

        List<Objective> objectives = getTrackObjectives(event, playerId);
        if (objectives.isEmpty()) return;

        PlayerProgress progress = getOrCreate(eventId, playerId);
        int offset = getTrackObjectiveOffset(event, playerId);

        for (int i = 0; i < objectives.size(); i++) {
            if (!graphTracks(event, playerId, i)) continue;
            Objective obj = objectives.get(i);
            int progressIndex = offset + i;
            switch (obj.getType()) {
                case NO_DEATH:
                    progress.setProgress(progressIndex, -1); // Failed
                    break;
                case KILL_STREAK:
                    progress.setProgress(progressIndex, 0); // Reset streak
                    break;
                default:
                    break;
            }
        }
    }

    public void onPlayerKill(String eventId, UUID playerId) {
        onPlayerKill(eventId, playerId, null);
    }

    public void onPlayerKill(String eventId, UUID playerId, ItemSnapshot item) {
        updateTargeted(eventId, playerId, ObjectiveType.KILL_STREAK, "PLAYER", 1, item);
    }

    public void onDamageDealt(String eventId, UUID playerId, double damage) {
        accumulate(eventId, playerId, ObjectiveType.DEAL_DAMAGE, damage);
    }

    public void onDamageTaken(String eventId, UUID playerId, double damage) {
        accumulate(eventId, playerId, ObjectiveType.TAKE_DAMAGE, damage);
    }

    public void onItemCollect(String eventId, UUID playerId, String material) {
        updateItemCollect(eventId, playerId, material, ObjectiveType.COLLECT_ITEM);
    }

    public void onItemCollect(String eventId, UUID playerId, String material, int amount) {
        updateItemCollect(eventId, playerId, material, amount, ObjectiveType.COLLECT_ITEM);
    }

    public void onChestItemCollect(String eventId, UUID playerId, String material) {
        updateItemCollect(
                eventId,
                playerId,
                material,
                ObjectiveType.COLLECT_ITEM,
                ObjectiveType.COLLECT_FROM_CHEST);
    }

    public void onChestItemCollect(String eventId, UUID playerId, String material, int amount) {
        updateItemCollect(
                eventId,
                playerId,
                material,
                amount,
                ObjectiveType.COLLECT_ITEM,
                ObjectiveType.COLLECT_FROM_CHEST);
    }

    public void onMobItemCollect(String eventId, UUID playerId, String material) {
        updateItemCollect(
                eventId,
                playerId,
                material,
                ObjectiveType.COLLECT_ITEM,
                ObjectiveType.COLLECT_FROM_MOB);
    }

    public void onMobItemCollect(String eventId, UUID playerId, String material, int amount) {
        updateItemCollect(
                eventId,
                playerId,
                material,
                amount,
                ObjectiveType.COLLECT_ITEM,
                ObjectiveType.COLLECT_FROM_MOB);
    }

    private void updateItemCollect(
            String eventId, UUID playerId, String material, ObjectiveType... allowedTypes) {
        updateItemCollect(eventId, playerId, material, 1, allowedTypes);
    }

    private void updateItemCollect(
            String eventId,
            UUID playerId,
            String material,
            int amount,
            ObjectiveType... allowedTypes) {
        if (amount <= 0) return;
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished() || !canTrack(event, playerId)) return;
        trackSkyBoundMission(playerId, eventId, "COLLECT_ITEM", material, amount);

        List<Objective> objectives = getTrackObjectives(event, playerId);
        if (objectives.isEmpty()) return;

        PlayerProgress progress = getOrCreate(eventId, playerId);
        int offset = getTrackObjectiveOffset(event, playerId);
        for (int i = 0; i < objectives.size(); i++) {
            if (!graphTracks(event, playerId, i)) continue;
            Objective obj = objectives.get(i);
            if (isAllowedCollectType(obj.getType(), allowedTypes)) {
                if (obj.getTarget() == null || obj.getTarget().equalsIgnoreCase(material)) {
                    progress.addProgress(offset + i, amount);
                }
            }
        }
        checkCompletion(eventId, playerId, event);
    }

    private boolean isAllowedCollectType(ObjectiveType type, ObjectiveType[] allowedTypes) {
        if (allowedTypes == null) return false;
        for (ObjectiveType allowed : allowedTypes) {
            if (type == allowed) return true;
        }
        return false;
    }

    public void onBlockBreak(String eventId, UUID playerId, String blockType) {
        onBlockBreak(eventId, playerId, blockType, null);
    }

    public void onBlockBreak(String eventId, UUID playerId, String blockType, ItemSnapshot item) {
        trackSkyBoundMission(playerId, eventId, "MINE_BLOCK", blockType, 1);
        updateTargeted(eventId, playerId, ObjectiveType.MINE_BLOCK, blockType, 1, item);
    }

    public void onBlockPlace(String eventId, UUID playerId, String blockType) {
        trackSkyBoundMission(playerId, eventId, "PLACE_BLOCK", blockType, 1);
        updateTargeted(eventId, playerId, ObjectiveType.PLACE_BLOCK, blockType);
    }

    public void onWaveReached(String eventId, int wave) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished()) return;
        for (UUID participant : event.getParticipants()) {
            trackSkyBoundMission(participant, eventId, "CLEAR_WAVE", String.valueOf(wave), 1);
        }

        Map<UUID, PlayerProgress> map = eventProgress.get(eventId);
        if (map == null) return;

        int stageBefore = event.getCurrentQuestStage();
        Set<String> graphBefore =
                event.getDefinition().getGraph() != null && !event.getParticipants().isEmpty()
                        ? graphRun(event, event.getParticipants().iterator().next()).active()
                        : null;
        for (Map.Entry<UUID, PlayerProgress> entry :
                new ArrayList<Map.Entry<UUID, PlayerProgress>>(map.entrySet())) {
            if (event.getDefinition().isSharedQuest()
                    && event.getCurrentQuestStage() != stageBefore) break;
            if (graphBefore != null
                    && event.getDefinition().isSharedQuest()
                    && !graphBefore.equals(graphRun(event, entry.getKey()).active())) break;
            if (!event.isParticipant(entry.getKey()) || event.isFinished()) continue;
            List<Objective> objectives = getTrackObjectives(event, entry.getKey());
            int offset = getTrackObjectiveOffset(event, entry.getKey());
            PlayerProgress progress = entry.getValue();
            for (int i = 0; i < objectives.size(); i++) {
                if (!graphTracks(event, entry.getKey(), i)) continue;
                Objective obj = objectives.get(i);
                int progressIndex = offset + i;
                if (obj.getType() == ObjectiveType.CLEAR_WAVES)
                    progress.addProgress(progressIndex, 1);
                if (obj.getType() == ObjectiveType.ALL_MOBS_DEAD)
                    progress.setProgress(progressIndex, 1);
            }
            checkCompletion(eventId, entry.getKey(), event);
        }
    }

    public void onWaveStarted(String eventId, int wave) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished()) return;
        Set<String> graphBefore =
                event.getDefinition().getGraph() != null && !event.getParticipants().isEmpty()
                        ? graphRun(event, event.getParticipants().iterator().next()).active()
                        : null;
        for (UUID id : new java.util.HashSet<UUID>(event.getParticipants())) {
            if (graphBefore != null
                    && event.getDefinition().isSharedQuest()
                    && !graphBefore.equals(graphRun(event, id).active())) break;
            trackSkyBoundMission(id, eventId, "REACH_WAVE", String.valueOf(wave), 1);
            List<Objective> goals = getTrackObjectives(event, id);
            int offset = getTrackObjectiveOffset(event, id);
            for (int i = 0; i < goals.size(); i++)
                if (graphTracks(event, id, i) && goals.get(i).getType() == ObjectiveType.REACH_WAVE)
                    getOrCreate(eventId, id).setProgress(offset + i, wave);
            checkCompletion(eventId, id, event);
        }
    }

    public void onScoreUpdate(String eventId, UUID playerId, int totalScore) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished() || !canTrack(event, playerId)) return;
        List<Objective> objectives = getTrackObjectives(event, playerId);
        if (objectives.isEmpty()) return;

        PlayerProgress progress = getOrCreate(eventId, playerId);
        int offset = getTrackObjectiveOffset(event, playerId);
        for (int i = 0; i < objectives.size(); i++) {
            if (!graphTracks(event, playerId, i)) continue;
            if (objectives.get(i).getType() == ObjectiveType.SCORE_POINTS) {
                progress.setProgress(offset + i, totalScore);
            }
        }
        checkCompletion(eventId, playerId, event);
    }

    public void onPortalUse(String eventId, UUID playerId, String portalId) {
        trackSkyBoundMission(playerId, eventId, "USE_PORTAL", portalId, 1);
        updateTargeted(eventId, playerId, ObjectiveType.USE_PORTAL, portalId);
    }

    public void onPortalUse(String eventId, UUID playerId, String portalId, String alias) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished() || !canTrack(event, playerId)) return;
        List<Objective> objectives = getTrackObjectives(event, playerId);
        int offset = getTrackObjectiveOffset(event, playerId);
        for (int i = 0; i < objectives.size(); i++) {
            if (!graphTracks(event, playerId, i)) continue;
            Objective obj = objectives.get(i);
            if (obj.getType() == ObjectiveType.USE_PORTAL
                    && (obj.getTarget() == null
                            || obj.getTarget().equalsIgnoreCase(portalId)
                            || obj.getTarget().equalsIgnoreCase(alias)))
                getOrCreate(eventId, playerId).addProgress(offset + i, 1);
        }
        checkCompletion(eventId, playerId, event);
    }

    public void onEnterZone(String eventId, UUID playerId, String arenaId) {
        trackSkyBoundMission(playerId, eventId, "ENTER_ARENA", arenaId, 1);
        updateTargeted(eventId, playerId, ObjectiveType.ENTER_ZONE, arenaId);
    }

    public void onDistanceTraveled(String eventId, UUID playerId, double distance) {
        accumulate(eventId, playerId, ObjectiveType.TRAVEL_DISTANCE, distance);
    }

    public void onEatFood(String eventId, UUID playerId, String food) {
        trackSkyBoundMission(playerId, eventId, "EAT_FOOD", food, 1);
        updateTargeted(eventId, playerId, ObjectiveType.EAT_FOOD, food);
    }

    public void onCraftItem(String eventId, UUID playerId, String item) {
        onCraftItem(eventId, playerId, item, 1);
    }

    public void onCraftItem(String eventId, UUID playerId, String item, int amount) {
        if (amount <= 0) return;
        trackSkyBoundMission(playerId, eventId, "CRAFT_ITEM", item, amount);
        updateTargeted(eventId, playerId, ObjectiveType.CRAFT_ITEM, item, amount);
    }

    public void onUseItem(String eventId, UUID playerId, String item) {
        trackSkyBoundMission(playerId, eventId, "USE_ITEM", item, 1);
        updateTargeted(eventId, playerId, ObjectiveType.USE_ITEM, item);
    }

    public void onCustom(String eventId, UUID playerId, String customId) {
        trackSkyBoundMission(playerId, eventId, "CUSTOM", customId, 1);
        updateTargeted(eventId, playerId, ObjectiveType.CUSTOM, customId);
    }

    public void onCustom(String eventId, UUID playerId, String customId, int amount) {
        if (amount <= 0) throw new IllegalArgumentException("amount must be positive");
        updateTargeted(eventId, playerId, ObjectiveType.CUSTOM, customId, amount);
    }

    public void onBossKilledWithin(String eventId, UUID playerId, String boss, long ageMillis) {
        onBossKilledWithin(eventId, playerId, boss, ageMillis, null);
    }

    public void onBossKilledWithin(
            String eventId, UUID playerId, String boss, long ageMillis, ItemSnapshot item) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished() || !canTrack(event, playerId) || ageMillis < 0)
            return;
        List<Objective> objectives = getTrackObjectives(event, playerId);
        int offset = getTrackObjectiveOffset(event, playerId);
        for (int i = 0; i < objectives.size(); i++) {
            if (!graphTracks(event, playerId, i)) continue;
            Objective obj = objectives.get(i);
            if (obj.getType() == ObjectiveType.SPEED_KILL
                    && obj.getItemCondition().matches(item)
                    && matchesTarget(obj, null, boss)
                    && ageMillis <= obj.getAmount() * 1000L)
                getOrCreate(eventId, playerId).setProgress(offset + i, obj.getAmount());
        }
        checkCompletion(eventId, playerId, event);
    }

    public void onRevive(String eventId, UUID playerId) {
        updateNumeric(eventId, playerId, ObjectiveType.REVIVE_PLAYER, 1);
    }

    public void onEventEnding(ActiveEvent event) {
        List<Map.Entry<UUID, Integer>> top = event.getTopPlayers(Integer.MAX_VALUE);
        int place = 0;
        for (Map.Entry<UUID, Integer> entry : top) {
            if (!event.isParticipant(entry.getKey())) continue;
            place++;
            UUID id = entry.getKey();
            List<Objective> objectives = getTrackObjectives(event, id);
            int offset = getTrackObjectiveOffset(event, id);
            for (int i = 0; i < objectives.size(); i++) {
                if (!graphTracks(event, id, i)) continue;
                Objective obj = objectives.get(i);
                if (obj.getType() == ObjectiveType.SCORE_TOP
                        && place <= obj.getAmount()
                        && entry.getValue() >= event.getDefinition().getMinScoreToWin())
                    getOrCreate(event.getDefinition().getId(), id)
                            .setProgress(offset + i, obj.getAmount());
            }
            checkCompletion(event.getDefinition().getId(), id, event);
        }
    }

    public int getObjectiveProgress(ActiveEvent event, UUID playerId, int objectiveIndex) {
        if (event.getDefinition().getGraph() != null) {
            List<Integer> indices = graphIndices(event, playerId);
            if (objectiveIndex < 0 || objectiveIndex >= indices.size()) return 0;
            int index = indices.get(objectiveIndex);
            return graphValue(event, playerId, index, graphObjectives(event).get(index));
        }
        int offset = getTrackObjectiveOffset(event, playerId);
        if (!event.getDefinition().hasQuestChain() || !event.getDefinition().isSharedQuest())
            return getOrCreate(event.getDefinition().getId(), playerId)
                    .getProgress(offset + objectiveIndex);
        ObjectiveType type = getCurrentObjectives(event, playerId).get(objectiveIndex).getType();
        boolean max =
                java.util.EnumSet.of(
                                ObjectiveType.NO_DEATH,
                                ObjectiveType.COMPLETE_BEFORE,
                                ObjectiveType.SURVIVE_TIME,
                                ObjectiveType.REACH_WAVE,
                                ObjectiveType.PLAYERS_IN_EVENT,
                                ObjectiveType.CLEAR_WAVES,
                                ObjectiveType.ALL_MOBS_DEAD)
                        .contains(type);
        long total = 0;
        for (UUID id : event.getParticipants()) {
            int value =
                    getOrCreate(event.getDefinition().getId(), id)
                            .getProgress(offset + objectiveIndex);
            if (type == ObjectiveType.NO_DEATH && value < 0) return -1;
            total =
                    max
                            ? Math.max(total, value)
                            : Math.min(Integer.MAX_VALUE, total + Math.max(0, value));
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    public void onEnchant(String eventId, UUID playerId, String material) {
        updateTargeted(eventId, playerId, ObjectiveType.ENCHANT_ITEM, material);
    }

    private void accumulate(String eventId, UUID playerId, ObjectiveType type, double amount) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished() || !canTrack(event, playerId)) return;
        if (event.getDefinition().getGraph() != null) {
            PlayerProgress progress = getOrCreate(eventId, playerId);
            List<Objective> goals = graphObjectives(event);
            int reported = 0;
            for (int index : graphIndices(event, playerId))
                if (goals.get(index).getType() == type) {
                    int whole = progress.accumulate("graph:" + index + ":" + type.name(), amount);
                    if (whole > 0) progress.addProgress(index, whole);
                    reported = Math.max(reported, whole);
                }
            if (reported > 0) trackSkyBoundMission(playerId, eventId, type.name(), null, reported);
            checkCompletion(eventId, playerId, event);
            return;
        }
        int n = getOrCreate(eventId, playerId).accumulate(type.name(), amount);
        if (n > 0) {
            trackSkyBoundMission(playerId, eventId, type.name(), null, n);
            updateNumeric(eventId, playerId, type, n);
        }
    }

    public void onScoreGain(String eventId, UUID playerId, int amount) {
        trackSkyBoundMission(playerId, eventId, "SCORE", null, Math.max(1, amount));
    }

    /** Called every second — checks SURVIVE_TIME and COMPLETE_BEFORE. */
    public void tick(ActiveEvent event) {
        if (event.isFinished()) return;
        String eventId = event.getDefinition().getId();
        for (UUID id : new java.util.HashSet<UUID>(event.getParticipants())) {
            if (event.isFinished()) break;
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline() || player.isDead() || !canTrack(event, id))
                continue;
            PlayerProgress progress = getOrCreate(eventId, id);
            long since =
                    !event.getDefinition().hasQuestChain()
                            ? progress.getJoinedAt()
                            : event.getDefinition().isSharedQuest()
                                    ? event.getQuestStageStartedAt()
                                    : progress.getStageStartedAt();
            int elapsed =
                    (int) Math.min(Integer.MAX_VALUE, (System.currentTimeMillis() - since) / 1000);
            List<Objective> objectives = getTrackObjectives(event, id);
            int offset = getTrackObjectiveOffset(event, id);
            for (int i = 0; i < objectives.size(); i++) {
                if (!graphTracks(event, id, i)) continue;
                Objective obj = objectives.get(i);
                if (obj.getType() == ObjectiveType.SURVIVE_TIME
                        || obj.getType() == ObjectiveType.COMPLETE_BEFORE)
                    progress.setProgress(offset + i, graphElapsed(event, id, i, elapsed));
                if (obj.getType() == ObjectiveType.ALL_MOBS_DEAD
                        && !plugin.getWaveSpawner().hasLivingOrQueuedMobs(event))
                    progress.setProgress(offset + i, 1);
                if (obj.getType() == ObjectiveType.PLAYERS_IN_EVENT)
                    progress.setProgress(offset + i, event.getParticipants().size());
                if (obj.getType() == ObjectiveType.NO_DEATH
                        && progress.getProgress(offset + i) >= 0)
                    progress.setProgress(offset + i, 1);
                if (obj.getType() == ObjectiveType.REACH_LOCATION
                        && LocationTarget.parse(obj.getTarget()).contains(player.getLocation()))
                    progress.setProgress(offset + i, obj.getAmount());
            }
            checkCompletion(eventId, id, event);
        }
    }

    // === Completion ===

    private void checkCompletion(String eventId, UUID playerId, ActiveEvent event) {
        Set<UUID> completed = completedPlayers.get(eventId);
        if (completed != null && completed.contains(playerId)) return; // Already rewarded

        EventDefinition def = event.getDefinition();

        if (def.getGraph() != null) {
            advanceGraph(event, playerId, graphRun(event, playerId));
            return;
        }

        // Quest chain mode
        if (def.hasQuestChain()) {
            checkQuestChainCompletion(eventId, playerId, event);
            return;
        }

        List<Objective> objectives = def.getObjectives();
        if (objectives.isEmpty()) return;

        PlayerProgress progress = getOrCreate(eventId, playerId);

        // Check individual objective completion for sound effects
        Player soundPlayer = Bukkit.getPlayer(playerId);
        if (soundPlayer != null && soundPlayer.isOnline()) {
            for (int i = 0; i < objectives.size(); i++) {
                if (!progress.isObjectiveNotified(i)
                        && isObjectiveMet(objectives.get(i), progress.getProgress(i))) {
                    progress.setObjectiveNotified(i);
                    soundPlayer.playSound(
                            soundPlayer.getLocation(),
                            Sound.ENTITY_EXPERIENCE_ORB_PICKUP,
                            1.0f,
                            1.0f);
                }
            }
        }

        boolean done = objectivesMet(objectives, progress, 0, def.isCompleteOnAll());

        if (done) {
            if (completed != null) completed.add(playerId);
            plugin.getEventManager().recordCompletion(event, playerId);
            plugin.getEventManager().openCompletionExit(event);
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                if (!def.isTimerFinishMode()) {
                    plugin.getRewardManager().giveRewards(player, event);
                }
                fireFlexAchievement(player, def);
                fireFlexEvent(player, "VOIDRIFT_EVENT_COMPLETE", def.getId());
                player.sendMessage(plugin.getLang().msg("messages.objective.complete"));
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.5f);
                if (plugin.getSoundManager() != null) {
                    plugin.getSoundManager().playSound(player, "objective-complete");
                }
                // Send title with objective summary
                String completedObjective = getCompletedObjectiveSummary(objectives);
                player.sendTitle(
                        plugin.getLang().msg("messages.objective.complete-title"),
                        ChatColor.YELLOW + completedObjective,
                        10,
                        60,
                        20);
            }
            if (!def.isTimerFinishMode()) {
                plugin.getEventManager().scheduleCompletionStop(event);
            }
        }
    }

    /** Check quest chain stage completion for a player. */
    private void checkQuestChainCompletion(String eventId, UUID playerId, ActiveEvent event) {
        EventDefinition def = event.getDefinition();
        int currentStage = stage(event, playerId);
        List<QuestStage> chain = def.getQuestChain();
        if (currentStage >= chain.size()) return;
        List<Objective> objectives = chain.get(currentStage).getObjectives();
        int offset = getQuestChainObjectiveOffset(chain, currentStage);
        PlayerProgress progress = getOrCreate(eventId, playerId);
        if (def.isSharedQuest()) {
            PlayerProgress combined = new PlayerProgress(playerId);
            for (int i = 0; i < objectives.size(); i++) {
                Objective objective = objectives.get(i);
                int value = 0;
                for (UUID id : event.getParticipants()) {
                    PlayerProgress member = getOrCreate(eventId, id);
                    int amount = member.getProgress(offset + i);
                    if (objective.getType() == ObjectiveType.NO_DEATH && amount < 0) {
                        value = -1;
                        break;
                    }
                    if (objective.getType() == ObjectiveType.NO_DEATH
                            || objective.getType() == ObjectiveType.COMPLETE_BEFORE
                            || objective.getType() == ObjectiveType.SURVIVE_TIME
                            || objective.getType() == ObjectiveType.REACH_WAVE
                            || objective.getType() == ObjectiveType.PLAYERS_IN_EVENT
                            || objective.getType() == ObjectiveType.CLEAR_WAVES
                            || objective.getType() == ObjectiveType.ALL_MOBS_DEAD)
                        value = Math.max(value, amount);
                    else
                        value =
                                (int)
                                        Math.min(
                                                Integer.MAX_VALUE,
                                                (long) value + Math.max(0, amount));
                }
                combined.setProgress(offset + i, value);
            }
            progress = combined;
        }
        if (!objectivesMet(objectives, progress, offset, chain.get(currentStage).isCompleteOnAll()))
            return;
        if (def.isSharedQuest()) event.advanceQuestStage();
        else getOrCreate(eventId, playerId).advanceQuestStage();
        int nextStage = stage(event, playerId);
        Set<UUID> members =
                def.isSharedQuest()
                        ? new java.util.HashSet<UUID>(event.getParticipants())
                        : java.util.Collections.singleton(playerId);
        for (UUID id : members) {
            Player player = Bukkit.getPlayer(id);
            if (nextStage >= chain.size()) {
                Set<UUID> completed = completedPlayers.get(eventId);
                if (completed != null && !completed.add(id)) continue;
                plugin.getEventManager().recordCompletion(event, id);
                plugin.getEventManager().openCompletionExit(event);
                if (player != null && player.isOnline()) {
                    if (!def.isTimerFinishMode())
                        plugin.getRewardManager().giveRewards(player, event);
                    fireFlexAchievement(player, def);
                    fireFlexEvent(player, "VOIDRIFT_EVENT_COMPLETE", def.getId());
                    player.sendMessage(plugin.getLang().msg("messages.objective.complete"));
                }
            } else if (player != null && player.isOnline()) {
                if (!"PANEL".equals(def.getScenarioDisplay()))
                    player.sendMessage(plugin.getLang().msg("messages.objective.stage-complete"));
                String message = chain.get(nextStage).getMessage();
                if (message != null && !message.isEmpty()) announceScenario(event, player, message);
            }
        }
        if (nextStage < chain.size())
            stageNotifications.show(event, playerId, true, chain.get(nextStage).getMessage(), 1);
        else stageNotifications.cancel(event, playerId);
        if (nextStage >= chain.size() && !def.isTimerFinishMode())
            plugin.getEventManager().scheduleCompletionStop(event);
    }

    private boolean objectivesMet(
            List<Objective> objectives, PlayerProgress progress, int offset, boolean all) {
        boolean action = false, met = all;
        for (int i = 0; i < objectives.size(); i++) {
            Objective obj = objectives.get(i);
            boolean guard =
                    obj.getType() == ObjectiveType.NO_DEATH
                            || obj.getType() == ObjectiveType.COMPLETE_BEFORE;
            boolean success = isObjectiveMet(obj, progress.getProgress(offset + i));
            if (guard) {
                if (!success) return false;
            } else {
                action = true;
                met = all ? met && success : met || success;
            }
        }
        return action && met;
    }

    private int stage(ActiveEvent event, UUID playerId) {
        return event.getDefinition().isSharedQuest()
                ? event.getCurrentQuestStage()
                : getOrCreate(event.getDefinition().getId(), playerId).getQuestStage();
    }

    public int getCurrentStage(ActiveEvent event, UUID playerId) {
        return stage(event, playerId);
    }

    private void announceScenario(ActiveEvent event, Player player, String message) {
        scenarioMessages.computeIfAbsent(event.getDefinition().getId(), k->new LinkedHashMap<>())
                .put(player.getUniqueId(),message);
        if(!"PANEL".equals(event.getDefinition().getScenarioDisplay()))
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',message));
    }

    public String scenarioContext(ActiveEvent event, UUID player) {
        if(event.isFinished())return "finished:"+event.getEntries(player);
        String scope=event.getDefinition().isSharedQuest()?"team":String.valueOf(event.getEntries(player));
        if(event.getDefinition().getGraph()!=null)
            return scope+":"+new java.util.TreeSet<>(graphRun(event,player).active());
        return scope+":"+getCurrentStage(event,player);
    }

    public void showScenarioHint(ActiveEvent event, Player player, String message) {
        if(!event.isParticipant(player.getUniqueId()) || event.isFinished())return;
        scenarioHints.computeIfAbsent(event.getDefinition().getId(), k->new LinkedHashMap<>())
                .put(player.getUniqueId(),new ScenarioHint(scenarioContext(event,player.getUniqueId()),message));
        if("BOTH".equals(event.getDefinition().getScenarioDisplay()))
            player.sendMessage(ChatColor.translateAlternateColorCodes('&',message));
    }

    /** Current instructions only: never traverse future graph nodes or completed chapters. */
    public List<String> getCurrentScenarioMessages(ActiveEvent event, UUID player) {
        if(!event.isParticipant(player))return java.util.Collections.emptyList();
        if(event.isFinished()||hasCompleted(event.getDefinition().getId(),player))return java.util.Collections.singletonList("Событие завершено. Забери награду и покинь локацию.");
        EventDefinition def=event.getDefinition();
        Set<String> messages=new java.util.LinkedHashSet<>();
        if(def.getGraph()!=null) {
            List<String> displayNodes = new ArrayList<>(graphRun(event,player).active());
            displayNodes.sort(java.util.Comparator.comparingInt(id -> {
                int stage = def.getGraph().nodes.get(id).stage;
                return stage < 0 ? Integer.MAX_VALUE : stage;
            }));
            for(String id:displayNodes) {
                me.reil.voidrift.graph.ScenarioGraph.Node node=def.getGraph().nodes.get(id);
                String text=node.message;
                if(text.isEmpty() && node.type.equals("GOAL"))text=def.getQuestChain().get(node.stage).getMessage();
                if(text!=null && !text.trim().isEmpty())messages.add(text);
            }
        } else if(def.hasQuestChain()) {
            int current=getCurrentStage(event,player);
            if(current<def.getQuestChain().size()) {
                String text=def.getQuestChain().get(current).getMessage();
                if(text!=null && !text.trim().isEmpty())messages.add(text);
            }
        }
        if(messages.isEmpty() && def.getGraph()==null) {
            String text=scenarioMessages.getOrDefault(def.getId(),java.util.Collections.emptyMap()).get(player);
            if(text!=null && !text.trim().isEmpty())messages.add(text);
        }
        String context=scenarioContext(event,player);
        UUID narrativeKey=def.isSharedQuest()?GRAPH_TEAM:player;
        Map<UUID,Set<String>> queued=pendingNarratives.get(def.getId());
        Set<String> pending=queued==null?null:queued.remove(narrativeKey);
        ScenarioHint narrative=visibleNarratives.getOrDefault(def.getId(),java.util.Collections.emptyMap()).get(narrativeKey);
        if(pending!=null&&!pending.isEmpty()) {
            String text=String.join("\n\n",pending);
            if(narrative!=null&&narrative.context.equals(context)&&!narrative.text.equals(text))text=narrative.text+"\n\n"+text;
            narrative=new ScenarioHint(context,text);
            visibleNarratives.computeIfAbsent(def.getId(),k->new LinkedHashMap<>()).put(narrativeKey,narrative);
        }
        if(narrative!=null&&narrative.context.equals(context))messages.add(narrative.text);
        ScenarioHint hint=scenarioHints.getOrDefault(def.getId(),java.util.Collections.emptyMap()).get(player);
        if(hint!=null && hint.context.equals(context))messages.add(hint.text);
        if(messages.isEmpty())messages.add("Выполни текущие задачи события.");
        return new ArrayList<>(messages);
    }

    /** Get the global objective index offset for a quest chain stage. */
    private int getQuestChainObjectiveOffset(
            List<me.reil.voidrift.objective.QuestStage> chain, int stageIndex) {
        int offset = 0;
        for (int i = 0; i < stageIndex; i++) {
            offset += chain.get(i).getObjectives().size();
        }
        return offset;
    }

    /**
     * Get the current stage objectives for quest chain tracking. Used by ObjectiveTracker to only
     * track current stage.
     */
    public List<Objective> getCurrentObjectives(ActiveEvent event) {
        if (event.getDefinition().getGraph() != null) {
            // Future graph goals must not trigger spawning before a participant reaches them.
            List<Objective> active = new ArrayList<>();
            for (UUID participant : event.getParticipants())
                for (Objective goal : getCurrentObjectives(event, participant))
                    if (!active.contains(goal)) active.add(goal);
            return active;
        }
        UUID id =
                event.getParticipants().isEmpty()
                        ? new UUID(0, 0)
                        : event.getParticipants().iterator().next();
        return getCurrentObjectives(event, id);
    }

    public List<Objective> getCurrentObjectives(ActiveEvent event, UUID playerId) {
        EventDefinition def = event.getDefinition();
        if (def.getGraph() != null && !event.isParticipant(playerId))
            return java.util.Collections.emptyList();
        if (def.getGraph() != null) {
            List<Objective> all = graphObjectives(event), active = new ArrayList<>();
            for (int index : graphIndices(event, playerId)) active.add(all.get(index));
            return active;
        }
        if (def.hasQuestChain()) {
            int stage = stage(event, playerId);
            List<me.reil.voidrift.objective.QuestStage> chain = def.getQuestChain();
            if (stage < chain.size()) {
                return chain.get(stage).getObjectives();
            }
            return java.util.Collections.emptyList();
        }
        return def.getObjectives();
    }

    /** Remaining regular enemies needed by active dungeon goals, before subtracting living mobs. */
    public int remainingDungeonMobs(ActiveEvent event, String mobId, boolean elite) {
        long total = 0;
        for (UUID participant : event.getParticipants()) {
            List<Objective> goals = getTrackObjectives(event, participant);
            int offset = getTrackObjectiveOffset(event, participant);
            int needed = 0;
            for (int i = 0; i < goals.size(); i++) {
                if (!graphTracks(event, participant, i)) continue;
                Objective goal = goals.get(i);
                if (goal.getType() == ObjectiveType.SURVIVE_TIME) return Integer.MAX_VALUE;
                if (goal.getType() != ObjectiveType.KILL_MOBS
                        && goal.getType() != ObjectiveType.KILL_STREAK
                        && !(elite && goal.getType() == ObjectiveType.KILL_ELITE)) continue;
                if (!matchesTarget(goal, mobId, null)) continue;
                int progress = graphValue(event, participant, offset + i, goal);
                needed = Math.max(needed, Math.max(0, goal.getAmount() - progress));
            }
            total = Math.min(Integer.MAX_VALUE, total + needed);
            if (event.getDefinition().isSharedQuest()) break;
        }
        return (int) total;
    }

    private List<Objective> getTrackObjectives(ActiveEvent event, UUID playerId) {
        if (event == null || event.getDefinition() == null)
            return java.util.Collections.emptyList();
        if (event.getDefinition().getGraph() != null) {
            graphRun(event, playerId);
            return graphObjectives(event);
        }
        return getCurrentObjectives(event, playerId);
    }

    private int getTrackObjectiveOffset(ActiveEvent event, UUID playerId) {
        if (event == null
                || event.getDefinition() == null
                || !event.getDefinition().hasQuestChain()) return 0;
        if (event.getDefinition().getGraph() != null) return 0;
        return getQuestChainObjectiveOffset(
                event.getDefinition().getQuestChain(), stage(event, playerId));
    }

    private boolean isObjectiveMet(Objective obj, int progress) {
        switch (obj.getType()) {
            case NO_DEATH:
                return progress >= 0 && progress >= obj.getAmount(); // -1 = died
            case COMPLETE_BEFORE:
                return progress >= 0
                        && progress <= obj.getAmount(); // Must complete within N seconds
            case SCORE_TOP:
                return progress >= 1; // Checked separately at event end
            default:
                return progress >= obj.getAmount();
        }
    }

    private void fireFlexAchievement(Player player, EventDefinition def) {
        String achievementId = def.getFlexAchievement();
        if (achievementId == null || achievementId.isEmpty()) return;
        try {
            Class<?> pluginClass = Class.forName("ru.flexachievements.FlexAchievementsPlugin");
            Object api = pluginClass.getMethod("getApi").invoke(null);
            if (api != null) {
                Map<String, Object> context = new LinkedHashMap<String, Object>();
                context.put("event_id", def.getId());
                context.put("custom_event", achievementId);
                api.getClass()
                        .getMethod("fireCustomEvent", Player.class, String.class, Map.class)
                        .invoke(api, player, achievementId, context);
            }
        } catch (Exception ignored) {
        }
    }

    private void fireFlexEvent(Player player, String eventType, String eventId) {
        try {
            Class<?> pluginClass = Class.forName("ru.flexachievements.FlexAchievementsPlugin");
            Object instance = pluginClass.getMethod("getInstance").invoke(null);
            if (instance == null) return;
            java.lang.reflect.Method processMethod =
                    instance.getClass().getMethod("process", Player.class, String.class, Map.class);
            Map<String, Object> context = new LinkedHashMap<String, Object>();
            context.put("event_id", eventId);
            processMethod.invoke(instance, player, eventType, context);
        } catch (Exception ignored) {
        }
    }

    // === Helpers ===

    private static final UUID GRAPH_TEAM = new UUID(0, 0);
    private final Map<String, Map<UUID, me.reil.voidrift.graph.GraphRun>> graphRuns =
            new LinkedHashMap<>();
    private final Map<String, String> scenarioErrors = new LinkedHashMap<>();

    public Map<String, Object> scenarioState(String eventId) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<UUID, me.reil.voidrift.graph.GraphRun> runs = graphRuns.get(eventId);
        if (runs != null)
            for (Map.Entry<UUID, me.reil.voidrift.graph.GraphRun> entry : runs.entrySet()) {
                Map<String, Object> state = new LinkedHashMap<>();
                state.put("active", entry.getValue().active());
                state.put("completed", entry.getValue().completed());
                state.put("variables", entry.getValue().variables());
                state.put("finished", entry.getValue().finished());
                result.put(
                        entry.getKey().equals(GRAPH_TEAM) ? "Команда" : entry.getKey().toString(),
                        state);
            }
        if (scenarioErrors.containsKey(eventId))
            result.put("Последняя ошибка", scenarioErrors.get(eventId));
        return result;
    }

    public boolean isScenarioNodeActive(ActiveEvent event, UUID actor, String node) {
        if (event.getDefinition().getGraph() == null) return false;
        if (event.getDefinition().isSharedQuest()) {
            for (UUID participant : event.getParticipants())
                return graphRun(event, participant).active().contains(node);
            return false;
        }
        return event.isParticipant(actor) && graphRun(event, actor).active().contains(node);
    }

    private me.reil.voidrift.graph.GraphRun graphRun(ActiveEvent event, UUID playerId) {
        String id = event.getDefinition().getId();
        UUID key = event.getDefinition().isSharedQuest() ? GRAPH_TEAM : playerId;
        Map<UUID, me.reil.voidrift.graph.GraphRun> runs =
                graphRuns.computeIfAbsent(id, k -> new LinkedHashMap<>());
        me.reil.voidrift.graph.GraphRun run = runs.get(key);
        if (run == null) {
            run = new me.reil.voidrift.graph.GraphRun(event.getDefinition().getGraph());
            runs.put(key, run);
            advanceGraph(event, playerId, run);
        }
        return run;
    }

    private void advanceGraph(
            final ActiveEvent event, final UUID actor, me.reil.voidrift.graph.GraphRun run) {
        final EventDefinition def = event.getDefinition();
        final boolean initialized = !run.active().isEmpty() || !run.completed().isEmpty();
        final Set<String> beforeGoals = activeGoalNodes(def, run);
        final Set<String> metGoals = new HashSet<>();
        run.advance(
                System.currentTimeMillis(),
                new me.reil.voidrift.graph.GraphRun.Host() {
                    public void action(me.reil.voidrift.graph.ScenarioGraph.Node node) {
                        if (node.type.equals("SPAWN_MOBS"))
                            plugin.getWaveSpawner()
                                    .queueGroup(
                                            event,
                                            node.spawnGroup,
                                            node.spawnCount,
                                            node.spawnUntil,
                                            node.spawnMode.equals("REFILL"),
                                            actor);
                        else plugin.getScenarioRewards().grant(event, actor, node);
                    }

                    public void error(
                            me.reil.voidrift.graph.ScenarioGraph.Node node,
                            RuntimeException error) {
                        scenarioErrors.put(
                                def.getId(),
                                node.id
                                        + ": "
                                        + error.getMessage()
                                        + ". Автоматического повтора награды не будет.");
                        plugin.getLogger()
                                .severe(
                                        "Scenario reward "
                                                + def.getId()
                                                + "/"
                                                + node.id
                                                + " stopped after an error; it will not be repeated"
                                                + " automatically: "
                                                + error.getMessage());
                    }

                    public boolean goalsMet(
                            me.reil.voidrift.graph.ScenarioGraph.Node node, long since) {
                        QuestStage stage = def.getQuestChain().get(node.stage);
                        PlayerProgress combined = new PlayerProgress(actor);
                        for (int i = 0; i < stage.getObjectives().size(); i++) {
                            Objective goal = stage.getObjectives().get(i);
                            int index = node.offset + i,
                                    value = graphValue(event, actor, index, goal);
                            if (goal.getType() == ObjectiveType.SURVIVE_TIME
                                    || goal.getType() == ObjectiveType.COMPLETE_BEFORE)
                                value =
                                        (int)
                                                Math.min(
                                                        Integer.MAX_VALUE,
                                                        (System.currentTimeMillis() - since)
                                                                / 1000);
                            if (goal.getType() == ObjectiveType.NO_DEATH && value >= 0) value = 1;
                            combined.setProgress(index, value);
                        }
                        boolean met = objectivesMet(
                                stage.getObjectives(), combined, node.offset, stage.isCompleteOnAll());
                        if (met) metGoals.add(node.id);
                        return met;
                    }

                    public boolean condition(me.reil.voidrift.graph.ScenarioGraph.Node node) {
                        return node.rules.test(
                                (fact, key) -> {
                                    Player player = Bukkit.getPlayer(actor);
                                    switch (fact) {
                                        case "score":
                                            long score = 0;
                                            if (def.isSharedQuest())
                                                for (UUID member : event.getParticipants())
                                                    score += event.getScore(member);
                                            else score = event.getScore(actor);
                                            return score;
                                        case "participants":
                                            return event.getParticipants().size();
                                        case "remaining":
                                            return event.getRemainingSeconds();
                                        case "elapsed":
                                            return Math.max(
                                                    0,
                                                    def.getDurationSeconds()
                                                            - event.getRemainingSeconds());
                                        case "health":
                                            return player == null ? null : player.getHealth();
                                        case "level":
                                            return player == null ? null : player.getLevel();
                                        case "world":
                                            return player == null
                                                    ? null
                                                    : player.getWorld().getName();
                                        case "permission":
                                            return player == null
                                                    ? null
                                                    : player.hasPermission(key);
                                        case "variable":
                                            return run.variables().get(key);
                                        default:
                                            return null;
                                    }
                                },
                                () ->
                                        java.util.concurrent.ThreadLocalRandom.current()
                                                .nextDouble());
                    }

                    public void entered(me.reil.voidrift.graph.ScenarioGraph.Node node) {
                        String message = node.message;
                        if (message.isEmpty() && node.type.equals("GOAL"))
                            message = def.getQuestChain().get(node.stage).getMessage();
                        if (message == null || message.isEmpty()) return;
                        for (UUID id : graphMembers(event, actor)) {
                            Player p = Bukkit.getPlayer(id);
                            if (p != null && p.isOnline()) {
                                if(!node.type.equals("GOAL"))pendingNarratives.computeIfAbsent(def.getId(),k->new LinkedHashMap<>())
                                        .computeIfAbsent(def.isSharedQuest()?GRAPH_TEAM:id,k->new java.util.LinkedHashSet<>()).add(message);
                                announceScenario(event, p, message);
                            }
                        }
                    }

                    public void finished(boolean success) {
                        String eventId = def.getId();
                        if (success) {
                            for (UUID id : graphMembers(event, actor)) {
                                Set<UUID> completed =
                                        completedPlayers.computeIfAbsent(
                                                eventId, k -> new HashSet<>());
                                if (!completed.add(id)) continue;
                                plugin.getEventManager().recordCompletion(event, id);
                                plugin.getEventManager().openCompletionExit(event);
                                Player p = Bukkit.getPlayer(id);
                                if (p != null && p.isOnline()) {
                                    if (!def.isTimerFinishMode())
                                        plugin.getRewardManager().giveRewards(p, event);
                                    fireFlexAchievement(p, def);
                                    fireFlexEvent(p, "VOIDRIFT_EVENT_COMPLETE", eventId);
                                    p.sendMessage(
                                            plugin.getLang().msg("messages.objective.complete"));
                                }
                            }
                            if (!def.isTimerFinishMode())
                                plugin.getEventManager().scheduleCompletionStop(event);
                        } else {
                            for (UUID id : graphMembers(event, actor)) {
                                Player p = Bukkit.getPlayer(id);
                                if (p != null && p.isOnline())
                                    p.sendMessage(
                                            plugin.getLang()
                                                    .msg("messages.objective.graph-failed"));
                            }
                            if (def.isSharedQuest())
                                Bukkit.getScheduler()
                                        .runTask(
                                                plugin,
                                                () -> {
                                                    if (plugin.getEventManager()
                                                                    .getActiveEvent(eventId)
                                                            == event)
                                                        plugin.getEventManager().stopEvent(eventId);
                                                });
                        }
                    }
                });
        if (run.finished()) { stageNotifications.cancel(event, actor); return; }
        if (!initialized) return;
        Set<String> afterGoals = activeGoalNodes(def, run);
        List<String> entered = new ArrayList<>();
        for (String id : afterGoals) if (!beforeGoals.contains(id)) entered.add(id);
        if (!metGoals.isEmpty() || !entered.isEmpty()) {
            String next = "";
            if (!entered.isEmpty()) {
                me.reil.voidrift.graph.ScenarioGraph.Node node = def.getGraph().nodes.get(entered.get(0));
                next = node.message.isEmpty() ? def.getQuestChain().get(node.stage).getMessage() : node.message;
            }
            stageNotifications.show(event, actor, !metGoals.isEmpty(), next, afterGoals.size());
        }
    }

    private Set<String> activeGoalNodes(EventDefinition def, me.reil.voidrift.graph.GraphRun run) {
        Set<String> goals = new java.util.LinkedHashSet<>();
        for (String id : run.active()) if ("GOAL".equals(def.getGraph().nodes.get(id).type)) goals.add(id);
        return goals;
    }

    private Set<UUID> graphMembers(ActiveEvent event, UUID actor) {
        return event.getDefinition().isSharedQuest()
                ? new HashSet<>(event.getParticipants())
                : java.util.Collections.singleton(actor);
    }

    private int graphValue(ActiveEvent event, UUID actor, int index, Objective objective) {
        if (!event.getDefinition().isSharedQuest())
            return getOrCreate(event.getDefinition().getId(), actor).getProgress(index);
        ObjectiveType type = objective.getType();
        boolean max =
                java.util.EnumSet.of(
                                ObjectiveType.NO_DEATH,
                                ObjectiveType.COMPLETE_BEFORE,
                                ObjectiveType.SURVIVE_TIME,
                                ObjectiveType.REACH_WAVE,
                                ObjectiveType.PLAYERS_IN_EVENT,
                                ObjectiveType.CLEAR_WAVES,
                                ObjectiveType.ALL_MOBS_DEAD)
                        .contains(type);
        long total = 0;
        for (UUID id : event.getParticipants()) {
            int value = getOrCreate(event.getDefinition().getId(), id).getProgress(index);
            if (type == ObjectiveType.NO_DEATH && value < 0) return -1;
            total =
                    max
                            ? Math.max(total, value)
                            : Math.min(Integer.MAX_VALUE, total + Math.max(0, value));
        }
        return (int) total;
    }

    private List<Objective> graphObjectives(ActiveEvent event) {
        List<Objective> goals = new ArrayList<>();
        for (QuestStage stage : event.getDefinition().getQuestChain())
            goals.addAll(stage.getObjectives());
        return goals;
    }

    private List<Integer> graphIndices(ActiveEvent event, UUID playerId) {
        List<Integer> indices = new ArrayList<>();
        me.reil.voidrift.graph.GraphRun run = graphRun(event, playerId);
        for (String id : run.active()) {
            me.reil.voidrift.graph.ScenarioGraph.Node node =
                    event.getDefinition().getGraph().nodes.get(id);
            if (!node.type.equals("GOAL")) continue;
            for (int i = 0;
                    i
                            < event.getDefinition()
                                    .getQuestChain()
                                    .get(node.stage)
                                    .getObjectives()
                                    .size();
                    i++) indices.add(node.offset + i);
        }
        java.util.Collections.sort(indices);
        return indices;
    }

    private boolean graphTracks(ActiveEvent event, UUID playerId, int index) {
        return event.getDefinition().getGraph() == null
                || graphIndices(event, playerId).contains(index);
    }

    private int graphElapsed(ActiveEvent event, UUID playerId, int index, int fallback) {
        if (event.getDefinition().getGraph() == null) return fallback;
        me.reil.voidrift.graph.GraphRun run = graphRun(event, playerId);
        for (String id : run.active()) {
            me.reil.voidrift.graph.ScenarioGraph.Node node =
                    event.getDefinition().getGraph().nodes.get(id);
            if (node.type.equals("GOAL")
                    && index >= node.offset
                    && index
                            < node.offset
                                    + event.getDefinition()
                                            .getQuestChain()
                                            .get(node.stage)
                                            .getObjectives()
                                            .size())
                return (int)
                        Math.min(
                                Integer.MAX_VALUE,
                                (System.currentTimeMillis() - run.startedAt(id)) / 1000);
        }
        return 0;
    }

    private boolean canTrack(ActiveEvent event, UUID playerId) {
        if (!event.isParticipant(playerId)) return false;
        if (!event.getDefinition().isGlobal()) return true;
        Player player = Bukkit.getPlayer(playerId);
        return player != null
                && player.isOnline()
                && player.getGameMode() == org.bukkit.GameMode.SURVIVAL
                && event.getDefinition().allowsWorld(player.getLocation());
    }

    private void updateNumeric(String eventId, UUID playerId, ObjectiveType type, int amount) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished() || !canTrack(event, playerId)) return;
        List<Objective> objectives = getTrackObjectives(event, playerId);
        if (objectives.isEmpty()) return;

        PlayerProgress progress = getOrCreate(eventId, playerId);
        int offset = getTrackObjectiveOffset(event, playerId);
        for (int i = 0; i < objectives.size(); i++) {
            if (!graphTracks(event, playerId, i)) continue;
            if (objectives.get(i).getType() == type) {
                progress.addProgress(offset + i, amount);
            }
        }
        checkCompletion(eventId, playerId, event);
    }

    private void updateTargeted(String eventId, UUID playerId, ObjectiveType type, String target) {
        updateTargeted(eventId, playerId, type, target, 1);
    }

    private void updateTargeted(
            String eventId, UUID playerId, ObjectiveType type, String target, int amount) {
        updateTargeted(eventId, playerId, type, target, amount, null);
    }

    private void updateTargeted(
            String eventId,
            UUID playerId,
            ObjectiveType type,
            String target,
            int amount,
            ItemSnapshot item) {
        ActiveEvent event = plugin.getEventManager().getActiveEvent(eventId);
        if (event == null || event.isFinished() || !canTrack(event, playerId)) return;
        List<Objective> objectives = getTrackObjectives(event, playerId);
        if (objectives.isEmpty()) return;

        PlayerProgress progress = getOrCreate(eventId, playerId);
        int offset = getTrackObjectiveOffset(event, playerId);
        for (int i = 0; i < objectives.size(); i++) {
            if (!graphTracks(event, playerId, i)) continue;
            Objective obj = objectives.get(i);
            if (obj.getType() == type && obj.getItemCondition().matches(item)) {
                if (obj.getTarget() == null
                        || obj.getTarget().isEmpty()
                        || obj.getTarget().equalsIgnoreCase(target)) {
                    progress.addProgress(offset + i, amount);
                }
            }
        }
        checkCompletion(eventId, playerId, event);
    }

    private void trackSkyBoundMission(
            UUID playerId, String eventId, String action, String target, int amount) {
        if (playerId == null || eventId == null || action == null || amount <= 0) return;
        ActiveEvent session = plugin.getEventManager().getActiveEvent(eventId);
        if (session == null || session.isFinished() || !session.isParticipant(playerId)) return;
        if (!plugin.getSkyBoundHook().isAvailable()) return;
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) return;

        String actionKey = normalizeMissionPart(action);
        String eventKey = normalizeMissionPart(eventId);
        String targetKey = normalizeMissionPart(target);

        String base = "VOIDRIFT_" + actionKey;
        plugin.getSkyBoundHook().trackMission(player, "CUSTOM", base, amount);
        plugin.getSkyBoundHook()
                .trackMission(
                        player, "CUSTOM", "VOIDRIFT_EVENT_" + eventKey + "_" + actionKey, amount);

        if (!targetKey.isEmpty()) {
            plugin.getSkyBoundHook().trackMission(player, "CUSTOM", base + "_" + targetKey, amount);
            plugin.getSkyBoundHook()
                    .trackMission(
                            player,
                            "CUSTOM",
                            "VOIDRIFT_EVENT_" + eventKey + "_" + actionKey + "_" + targetKey,
                            amount);
        }
    }

    private String normalizeMissionPart(String value) {
        if (value == null) return "";
        String upper = value.trim().toUpperCase(java.util.Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        boolean lastUnderscore = false;
        for (int i = 0; i < upper.length(); i++) {
            char c = upper.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
            if (ok) {
                sb.append(c);
                lastUnderscore = false;
            } else if (!lastUnderscore) {
                sb.append('_');
                lastUnderscore = true;
            }
        }
        while (sb.length() > 0 && sb.charAt(sb.length() - 1) == '_') {
            sb.deleteCharAt(sb.length() - 1);
        }
        while (sb.length() > 0 && sb.charAt(0) == '_') {
            sb.deleteCharAt(0);
        }
        return sb.toString();
    }

    private boolean matchesTarget(Objective obj, String mobType, String bossFile) {
        if (obj.getTarget() == null || obj.getTarget().isEmpty()) return true;
        if (bossFile != null && obj.getTarget().equalsIgnoreCase(bossFile)) return true;
        if (mobType != null && obj.getTarget().equalsIgnoreCase(mobType)) return true;
        return false;
    }

    private String getCompletedObjectiveSummary(List<Objective> objectives) {
        if (objectives.isEmpty()) return "";
        if (objectives.size() == 1) return objectiveName(objectives.get(0));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(objectives.size(), 3); i++) {
            if (i > 0) sb.append(", ");
            sb.append(objectiveName(objectives.get(i)));
        }
        return sb.toString();
    }

    private String objectiveName(Objective obj) {
        switch (obj.getType()) {
            case KILL_MOBS:
                return plugin.getLang().msg("messages.objective-names.kill-mobs");
            case KILL_BOSS:
                return plugin.getLang().msg("messages.objective-names.kill-boss");
            case KILL_ELITE:
                return plugin.getLang().msg("messages.objective-names.kill-elite");
            case SURVIVE_TIME:
                return plugin.getLang().msg("messages.objective-names.survive-time");
            case REACH_WAVE:
                return plugin.getLang().msg("messages.objective-names.reach-wave");
            case CLEAR_WAVES:
                return plugin.getLang().msg("messages.objective-names.clear-waves");
            case ALL_MOBS_DEAD:
                return plugin.getLang().msg("messages.objective-names.all-mobs-dead");
            case COLLECT_ITEM:
                return plugin.getLang().msg("messages.objective-names.collect-item");
            case COLLECT_FROM_CHEST:
                return plugin.getLang().msg("messages.objective-names.collect-from-chest");
            case COLLECT_FROM_MOB:
                return plugin.getLang().msg("messages.objective-names.collect-from-mob");
            case MINE_BLOCK:
                return plugin.getLang().msg("messages.objective-names.mine-block");
            case PLACE_BLOCK:
                return plugin.getLang().msg("messages.objective-names.place-block");
            case SCORE_POINTS:
                return plugin.getLang().msg("messages.objective-names.score-points");
            case SCORE_TOP:
                return plugin.getLang().msg("messages.objective-names.score-top");
            case NO_DEATH:
                return plugin.getLang().msg("messages.objective-names.no-death");
            case DEAL_DAMAGE:
                return plugin.getLang().msg("messages.objective-names.deal-damage");
            case TAKE_DAMAGE:
                return plugin.getLang().msg("messages.objective-names.take-damage");
            case KILL_STREAK:
                return plugin.getLang().msg("messages.objective-names.kill-streak");
            case LAST_HIT_BOSS:
                return plugin.getLang().msg("messages.objective-names.last-hit-boss");
            case ENTER_ZONE:
                return plugin.getLang().msg("messages.objective-names.enter-zone");
            case REACH_LOCATION:
                return plugin.getLang().msg("messages.objective-names.reach-location");
            case USE_PORTAL:
                return plugin.getLang().msg("messages.objective-names.use-portal");
            case TRAVEL_DISTANCE:
                return plugin.getLang().msg("messages.objective-names.travel-distance");
            case USE_ITEM:
                return plugin.getLang().msg("messages.objective-names.use-item");
            case EAT_FOOD:
                return plugin.getLang().msg("messages.objective-names.eat-food");
            case CRAFT_ITEM:
                return plugin.getLang().msg("messages.objective-names.craft-item");
            case ENCHANT_ITEM:
                return plugin.getLang().msg("messages.objective-names.enchant-item");
            case PLAYERS_IN_EVENT:
                return plugin.getLang().msg("messages.objective-names.players-in-event");
            case REVIVE_PLAYER:
                return plugin.getLang().msg("messages.objective-names.revive-player");
            case COMPLETE_BEFORE:
                return plugin.getLang().msg("messages.objective-names.complete-before");
            case SPEED_KILL:
                return plugin.getLang().msg("messages.objective-names.speed-kill");
            case CUSTOM:
                return plugin.getLang().msg("messages.objective-names.custom");
            default:
                return obj.getType().name();
        }
    }

    private PlayerProgress getOrCreate(String eventId, UUID playerId) {
        Map<UUID, PlayerProgress> map = eventProgress.get(eventId);
        if (map == null) {
            map = new LinkedHashMap<UUID, PlayerProgress>();
            eventProgress.put(eventId, map);
        }
        PlayerProgress p = map.get(playerId);
        if (p == null) {
            p = new PlayerProgress(playerId);
            map.put(playerId, p);
        }
        return p;
    }
}
