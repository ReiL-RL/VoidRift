package me.reil.voidrift.event;

import me.reil.voidrift.objective.Objective;
import me.reil.voidrift.objective.QuestStage;

import org.bukkit.Material;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Defines an event loaded from config. */
public final class EventDefinition {

    private final String id;
    private final String displayName;
    private final String description;
    private final EventType type;
    private EventMechanics mechanics = new EventMechanics();

    public void setMechanics(EventMechanics mechanics) {
        this.mechanics = mechanics;
    }

    public EventType getMobMechanic() {
        return mechanics.spawning(type);
    }

    public boolean isResourceScoring() {
        return mechanics.resources(type);
    }

    public boolean isPvpScoring() {
        return mechanics.pvp(type);
    }

    public boolean isControlScoring() {
        return mechanics.control(type);
    }

    private boolean blockNaturalSpawns, navigationCompass;
    private String navigationMode, hintDisplay = "CHAT";
    private String stageNotification = "DEFAULT";
    public String getStageNotification() { return stageNotification; }
    public void setStageNotification(String mode) {
        if (!java.util.Arrays.asList("DEFAULT", "NONE", "TITLE", "SOUND", "BOTH").contains(mode))
            throw new IllegalArgumentException("stage-notification: DEFAULT / NONE / TITLE / SOUND / BOTH");
        stageNotification = mode;
    }
    private String scenarioDisplay = "CHAT";
    public String getScenarioDisplay() { return scenarioDisplay; }
    public void setScenarioDisplay(String mode) {
        if(!java.util.Arrays.asList("CHAT","PANEL","BOTH").contains(mode))
            throw new IllegalArgumentException("scenario-display: CHAT / PANEL / BOTH");
        scenarioDisplay=mode;
    }

    public String getNavigationMode() {
        return navigationMode == null ? (navigationCompass ? "COMPASS" : "NONE") : navigationMode;
    }

    public void setNavigationMode(String mode) {
        if (!java.util.Arrays.asList("NONE", "COMPASS", "HUD").contains(mode))
            throw new IllegalArgumentException("navigation-mode: NONE / COMPASS / HUD");
        navigationMode = mode;
    }

    public String getHintDisplay() { return hintDisplay; }
    public void setHintDisplay(String mode) {
        if (!java.util.Arrays.asList("CHAT", "JOURNAL", "BOTH").contains(mode))
            throw new IllegalArgumentException("hint-display: CHAT / JOURNAL / BOTH");
        hintDisplay = mode;
    }
    private boolean vanillaMobDrops = true;
    private Map<String, me.reil.voidrift.puzzle.PuzzleSpec> puzzles = Collections.emptyMap();

    public Map<String, me.reil.voidrift.puzzle.PuzzleSpec> getPuzzles() {
        return puzzles;
    }

    public void setPuzzles(Object raw) {
        puzzles = me.reil.voidrift.puzzle.PuzzleSpec.readAll(raw);
    }

    private String returnMode = "ORIGIN";

    public String getReturnMode() {
        return returnMode;
    }

    public void setReturnMode(String value) {
        if (!java.util.Arrays.asList("ORIGIN", "SPAWN").contains(value))
            throw new IllegalArgumentException("return-mode: ORIGIN / SPAWN");
        returnMode = value;
    }

    public boolean isVanillaMobDrops() {
        return vanillaMobDrops;
    }

    public void setVanillaMobDrops(boolean value) {
        vanillaMobDrops = value;
    }

    public boolean isBlockNaturalSpawns() {
        return blockNaturalSpawns;
    }

    public void setBlockNaturalSpawns(boolean value) {
        blockNaturalSpawns = value;
    }

    public boolean isNavigationCompass() {
        return navigationCompass;
    }

    public void setNavigationCompass(boolean value) {
        navigationCompass = value;
    }

    private final String arenaId;
    private boolean global;
    private boolean automaticParticipation;
    private List<String> worlds = Collections.emptyList();

    public boolean isGlobal() {
        return global;
    }

    public void setGlobal(boolean global) {
        this.global = global;
    }

    public boolean isAutomaticParticipation() {
        return automaticParticipation;
    }

    public void setAutomaticParticipation(boolean automatic) {
        this.automaticParticipation = automatic;
    }

    public void setWorlds(List<String> worlds) {
        this.worlds = Collections.unmodifiableList(new java.util.ArrayList<>(worlds));
    }

    public boolean allowsWorld(org.bukkit.Location location) {
        return location != null
                && location.getWorld() != null
                && (worlds.isEmpty() || worlds.contains(location.getWorld().getName()));
    }

    private final long durationSeconds;
    private final long intervalSeconds;
    private final int minPlayers;
    private final int maxPlayers;
    private final List<String> rewardCommands;
    private final double rewardMoney;
    private final long rewardIslandXp;
    private long rewardCooldownSeconds;
    private int rewardEveryCompletions;
    private final List<Objective> objectives;
    private final boolean completeOnAll;
    private final String flexAchievement;
    private boolean enabled;
    private boolean previewEnabled;
    private int previewSeconds;
    private boolean announcementsEnabled;
    private List<Integer> warningSeconds;
    private List<QuestStage> questChain;
    private me.reil.voidrift.loot.ChestCatalog chestCatalog =
            new me.reil.voidrift.loot.ChestCatalog(null);

    public me.reil.voidrift.loot.ChestCatalog getChestCatalog() {
        return chestCatalog;
    }

    public void setChestCatalog(Object value) {
        chestCatalog = new me.reil.voidrift.loot.ChestCatalog(value);
    }

    private me.reil.voidrift.graph.ScenarioGraph graph;
    private EventAdmission admission = new EventAdmission(null);

    public EventAdmission getAdmission() {
        return admission;
    }

    public void setAdmission(Object raw) {
        admission = new EventAdmission(raw);
    }

    public me.reil.voidrift.graph.ScenarioGraph getGraph() {
        return graph;
    }

    public void setGraph(me.reil.voidrift.graph.ScenarioGraph value) {
        graph = value;
    }

    private boolean sharedQuest = true;

    public boolean isSharedQuest() {
        return sharedQuest;
    }

    public void setSharedQuest(boolean sharedQuest) {
        this.sharedQuest = sharedQuest;
    }

    private boolean exitRequired;
    private boolean exitOpensOnComplete;
    private int defaultKillScore;
    private int bossKillScore;
    private Map<String, Integer> mobKillScores;
    private int resourceDefaultBlockScore;
    private int resourceDefaultItemScore;
    private Map<String, Integer> resourceBlockScores;
    private Map<String, Integer> resourceItemScores;
    private int pvpKillScore;
    private int pvpDeathPenalty;
    private int controlScorePerSecond;
    private int controlMaxScoringPlayers;
    private boolean controlContestedStopsScoring;
    private Material extractionArtifactMaterial;
    private String extractionArtifactName;
    private List<String> extractionArtifactLore;
    private String extractionArtifactTarget;
    private String schedule; // INTERVAL, RANDOM_INTERVAL, DAILY, WEEKLY, MANUAL
    private String scheduleTime; // "18:00"
    private String scheduleDay; // MONDAY, TUESDAY, etc.
    private long randomIntervalMinSeconds;
    private long randomIntervalMaxSeconds;
    private String finishMode;
    private String winnerMode;
    private int winnerCount;
    private int minScoreToWin;
    private RewardSet participationReward;
    private Map<Integer, RewardSet> topRewards;

    public EventDefinition(
            String id,
            String displayName,
            String description,
            EventType type,
            String arenaId,
            long durationSeconds,
            long intervalSeconds,
            int minPlayers,
            int maxPlayers,
            List<String> rewardCommands,
            double rewardMoney,
            long rewardIslandXp,
            List<Objective> objectives,
            boolean completeOnAll,
            String flexAchievement) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.type = type;
        this.arenaId = arenaId;
        this.durationSeconds = durationSeconds;
        this.intervalSeconds = intervalSeconds;
        this.minPlayers = minPlayers;
        this.maxPlayers = maxPlayers;
        this.rewardCommands = rewardCommands;
        this.rewardMoney = rewardMoney;
        this.rewardIslandXp = rewardIslandXp;
        this.rewardCooldownSeconds = 0L;
        this.rewardEveryCompletions = 1;
        this.objectives = objectives != null ? objectives : Collections.<Objective>emptyList();
        this.completeOnAll = completeOnAll;
        this.flexAchievement = flexAchievement;
        this.enabled = true;
        this.previewEnabled = true;
        this.previewSeconds = -1;
        this.announcementsEnabled = true;
        this.warningSeconds = Collections.emptyList();
        this.questChain = Collections.emptyList();
        this.exitRequired = true;
        this.exitOpensOnComplete = false;
        this.defaultKillScore = 1;
        this.bossKillScore = 5;
        this.mobKillScores = new LinkedHashMap<String, Integer>();
        this.resourceDefaultBlockScore = 1;
        this.resourceDefaultItemScore = 1;
        this.resourceBlockScores = new LinkedHashMap<String, Integer>();
        this.resourceItemScores = new LinkedHashMap<String, Integer>();
        this.pvpKillScore = 1;
        this.pvpDeathPenalty = 0;
        this.controlScorePerSecond = 1;
        this.controlMaxScoringPlayers = 1;
        this.controlContestedStopsScoring = false;
        this.extractionArtifactMaterial = Material.NETHER_STAR;
        this.extractionArtifactName = "&d✦ Реликт Бездны";
        this.extractionArtifactLore = Collections.emptyList();
        this.extractionArtifactTarget = "artifact";
        this.schedule = "INTERVAL";
        this.scheduleTime = null;
        this.scheduleDay = null;
        this.randomIntervalMinSeconds = intervalSeconds;
        this.randomIntervalMaxSeconds = intervalSeconds;
        this.finishMode = "OBJECTIVE";
        this.winnerMode = "COMPLETERS";
        this.winnerCount = 1;
        this.minScoreToWin = 1;
        this.participationReward = RewardSet.empty();
        this.topRewards = new LinkedHashMap<Integer, RewardSet>();
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public EventType getType() {
        return type;
    }

    public String getArenaId() {
        return arenaId;
    }

    public long getDurationSeconds() {
        return durationSeconds;
    }

    public long getIntervalSeconds() {
        return intervalSeconds;
    }

    public int getMinPlayers() {
        return minPlayers;
    }

    public int getMaxPlayers() {
        return maxPlayers;
    }

    public List<String> getRewardCommands() {
        return rewardCommands;
    }

    public double getRewardMoney() {
        return rewardMoney;
    }

    public long getRewardIslandXp() {
        return rewardIslandXp;
    }

    public long getRewardCooldownSeconds() {
        return rewardCooldownSeconds;
    }

    public void setRewardCooldownSeconds(long rewardCooldownSeconds) {
        this.rewardCooldownSeconds = Math.max(0L, rewardCooldownSeconds);
    }

    public int getRewardEveryCompletions() {
        return rewardEveryCompletions;
    }

    public void setRewardEveryCompletions(int rewardEveryCompletions) {
        this.rewardEveryCompletions = Math.max(0, rewardEveryCompletions);
    }

    public List<Objective> getObjectives() {
        return objectives;
    }

    public boolean isCompleteOnAll() {
        return completeOnAll;
    }

    public String getFlexAchievement() {
        return flexAchievement;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isPreviewEnabled() {
        return previewEnabled;
    }

    public void setPreviewEnabled(boolean previewEnabled) {
        this.previewEnabled = previewEnabled;
    }

    public int getPreviewSeconds() {
        return previewSeconds;
    }

    public void setPreviewSeconds(int previewSeconds) {
        this.previewSeconds = previewSeconds;
    }

    public boolean isAnnouncementsEnabled() {
        return announcementsEnabled;
    }

    public void setAnnouncementsEnabled(boolean announcementsEnabled) {
        this.announcementsEnabled = announcementsEnabled;
    }

    public List<Integer> getWarningSeconds() {
        return warningSeconds;
    }

    public void setWarningSeconds(List<Integer> warningSeconds) {
        this.warningSeconds =
                warningSeconds != null ? warningSeconds : Collections.<Integer>emptyList();
    }

    public List<QuestStage> getQuestChain() {
        return questChain;
    }

    public void setQuestChain(List<QuestStage> questChain) {
        this.questChain = questChain != null ? questChain : Collections.<QuestStage>emptyList();
    }

    public boolean hasQuestChain() {
        return questChain != null && !questChain.isEmpty();
    }

    public boolean isExitRequired() {
        return exitRequired;
    }

    public void setExitRequired(boolean exitRequired) {
        this.exitRequired = exitRequired;
    }

    public boolean isExitOpensOnComplete() {
        return exitOpensOnComplete;
    }

    public void setExitOpensOnComplete(boolean exitOpensOnComplete) {
        this.exitOpensOnComplete = exitOpensOnComplete;
    }

    public int getDefaultKillScore() {
        return defaultKillScore;
    }

    public void setDefaultKillScore(int defaultKillScore) {
        this.defaultKillScore = Math.max(0, defaultKillScore);
    }

    public int getBossKillScore() {
        return bossKillScore;
    }

    public void setBossKillScore(int bossKillScore) {
        this.bossKillScore = Math.max(0, bossKillScore);
    }

    public Map<String, Integer> getMobKillScores() {
        return Collections.unmodifiableMap(mobKillScores);
    }

    public void setMobKillScores(Map<String, Integer> mobKillScores) {
        this.mobKillScores =
                mobKillScores != null
                        ? new LinkedHashMap<String, Integer>(mobKillScores)
                        : new LinkedHashMap<String, Integer>();
    }

    public int getKillScore(String mobId, boolean boss) {
        if (mobId != null) {
            Integer specific = mobKillScores.get(mobId.toLowerCase(java.util.Locale.ROOT));
            if (specific != null) return Math.max(0, specific.intValue());
        }
        return boss ? bossKillScore : defaultKillScore;
    }

    public int getResourceDefaultBlockScore() {
        return resourceDefaultBlockScore;
    }

    public void setResourceDefaultBlockScore(int resourceDefaultBlockScore) {
        this.resourceDefaultBlockScore = Math.max(0, resourceDefaultBlockScore);
    }

    public int getResourceDefaultItemScore() {
        return resourceDefaultItemScore;
    }

    public void setResourceDefaultItemScore(int resourceDefaultItemScore) {
        this.resourceDefaultItemScore = Math.max(0, resourceDefaultItemScore);
    }

    public Map<String, Integer> getResourceBlockScores() {
        return Collections.unmodifiableMap(resourceBlockScores);
    }

    public void setResourceBlockScores(Map<String, Integer> resourceBlockScores) {
        this.resourceBlockScores = normalizeScoreMap(resourceBlockScores);
    }

    public Map<String, Integer> getResourceItemScores() {
        return Collections.unmodifiableMap(resourceItemScores);
    }

    public void setResourceItemScores(Map<String, Integer> resourceItemScores) {
        this.resourceItemScores = normalizeScoreMap(resourceItemScores);
    }

    public int getResourceBlockScore(String blockType) {
        Integer score = lookupScore(resourceBlockScores, blockType);
        return score == null ? resourceDefaultBlockScore : Math.max(0, score.intValue());
    }

    public int getResourceItemScore(String itemType) {
        Integer score = lookupScore(resourceItemScores, itemType);
        return score == null ? resourceDefaultItemScore : Math.max(0, score.intValue());
    }

    public int getPvpKillScore() {
        return pvpKillScore;
    }

    public void setPvpKillScore(int pvpKillScore) {
        this.pvpKillScore = Math.max(0, pvpKillScore);
    }

    public int getPvpDeathPenalty() {
        return pvpDeathPenalty;
    }

    public void setPvpDeathPenalty(int pvpDeathPenalty) {
        this.pvpDeathPenalty = Math.max(0, pvpDeathPenalty);
    }

    public int getControlScorePerSecond() {
        return controlScorePerSecond;
    }

    public void setControlScorePerSecond(int controlScorePerSecond) {
        this.controlScorePerSecond = Math.max(0, controlScorePerSecond);
    }

    public int getControlMaxScoringPlayers() {
        return controlMaxScoringPlayers;
    }

    public void setControlMaxScoringPlayers(int controlMaxScoringPlayers) {
        this.controlMaxScoringPlayers = Math.max(1, controlMaxScoringPlayers);
    }

    public boolean isControlContestedStopsScoring() {
        return controlContestedStopsScoring;
    }

    public void setControlContestedStopsScoring(boolean controlContestedStopsScoring) {
        this.controlContestedStopsScoring = controlContestedStopsScoring;
    }

    public Material getExtractionArtifactMaterial() {
        return extractionArtifactMaterial;
    }

    public void setExtractionArtifactMaterial(Material extractionArtifactMaterial) {
        this.extractionArtifactMaterial =
                extractionArtifactMaterial == null
                        ? Material.NETHER_STAR
                        : extractionArtifactMaterial;
    }

    public String getExtractionArtifactName() {
        return extractionArtifactName;
    }

    public void setExtractionArtifactName(String extractionArtifactName) {
        this.extractionArtifactName =
                extractionArtifactName == null || extractionArtifactName.trim().isEmpty()
                        ? "&d✦ Реликт Бездны"
                        : extractionArtifactName;
    }

    public List<String> getExtractionArtifactLore() {
        return extractionArtifactLore;
    }

    public void setExtractionArtifactLore(List<String> extractionArtifactLore) {
        this.extractionArtifactLore =
                extractionArtifactLore != null
                        ? extractionArtifactLore
                        : Collections.<String>emptyList();
    }

    public String getExtractionArtifactTarget() {
        return extractionArtifactTarget;
    }

    public void setExtractionArtifactTarget(String extractionArtifactTarget) {
        this.extractionArtifactTarget =
                extractionArtifactTarget == null || extractionArtifactTarget.trim().isEmpty()
                        ? "artifact"
                        : extractionArtifactTarget;
    }

    public String getSchedule() {
        return schedule;
    }

    public void setSchedule(String schedule) {
        this.schedule = schedule;
    }

    public String getScheduleTime() {
        return scheduleTime;
    }

    public void setScheduleTime(String scheduleTime) {
        this.scheduleTime = scheduleTime;
    }

    public String getScheduleDay() {
        return scheduleDay;
    }

    public void setScheduleDay(String scheduleDay) {
        this.scheduleDay = scheduleDay;
    }

    public long getRandomIntervalMinSeconds() {
        return randomIntervalMinSeconds;
    }

    public void setRandomIntervalMinSeconds(long randomIntervalMinSeconds) {
        this.randomIntervalMinSeconds = Math.max(30L, randomIntervalMinSeconds);
    }

    public long getRandomIntervalMaxSeconds() {
        return randomIntervalMaxSeconds;
    }

    public void setRandomIntervalMaxSeconds(long randomIntervalMaxSeconds) {
        this.randomIntervalMaxSeconds = Math.max(30L, randomIntervalMaxSeconds);
    }

    public String getFinishMode() {
        return finishMode;
    }

    public void setFinishMode(String finishMode) {
        this.finishMode =
                finishMode == null || finishMode.trim().isEmpty()
                        ? "OBJECTIVE"
                        : finishMode.trim().toUpperCase(java.util.Locale.ROOT);
    }

    public boolean isTimerFinishMode() {
        return "TIMER".equalsIgnoreCase(finishMode);
    }

    public String getWinnerMode() {
        return winnerMode;
    }

    public void setWinnerMode(String winnerMode) {
        this.winnerMode =
                winnerMode == null || winnerMode.trim().isEmpty()
                        ? "COMPLETERS"
                        : winnerMode.trim().toUpperCase(java.util.Locale.ROOT);
    }

    public boolean isTopScoreWinnerMode() {
        return "TOP_SCORE".equalsIgnoreCase(winnerMode);
    }

    public int getWinnerCount() {
        return winnerCount;
    }

    public void setWinnerCount(int winnerCount) {
        this.winnerCount = Math.max(1, winnerCount);
    }

    public int getMinScoreToWin() {
        return minScoreToWin;
    }

    public void setMinScoreToWin(int minScoreToWin) {
        this.minScoreToWin = Math.max(0, minScoreToWin);
    }

    public RewardSet getParticipationReward() {
        return participationReward;
    }

    public void setParticipationReward(RewardSet participationReward) {
        this.participationReward =
                participationReward == null ? RewardSet.empty() : participationReward;
    }

    public Map<Integer, RewardSet> getTopRewards() {
        return Collections.unmodifiableMap(topRewards);
    }

    public void setTopRewards(Map<Integer, RewardSet> topRewards) {
        this.topRewards =
                topRewards != null
                        ? new LinkedHashMap<Integer, RewardSet>(topRewards)
                        : new LinkedHashMap<Integer, RewardSet>();
    }

    public RewardSet getTopReward(int place) {
        RewardSet exact = topRewards.get(Integer.valueOf(place));
        if (exact != null) return exact;
        return RewardSet.empty();
    }

    private Map<String, Integer> normalizeScoreMap(Map<String, Integer> source) {
        Map<String, Integer> result = new LinkedHashMap<String, Integer>();
        if (source == null) return result;
        for (Map.Entry<String, Integer> entry : source.entrySet()) {
            if (entry.getKey() == null) continue;
            int value = entry.getValue() == null ? 0 : Math.max(0, entry.getValue().intValue());
            result.put(entry.getKey().toUpperCase(java.util.Locale.ROOT), value);
        }
        return result;
    }

    private Integer lookupScore(Map<String, Integer> scores, String key) {
        if (key == null) return null;
        return scores.get(key.toUpperCase(java.util.Locale.ROOT));
    }

    public static final class RewardSet {
        private final double money;
        private final long islandXp;
        private final List<String> commands;

        public RewardSet(double money, long islandXp, List<String> commands) {
            this.money = Math.max(0.0D, money);
            this.islandXp = Math.max(0L, islandXp);
            this.commands = commands != null ? commands : Collections.<String>emptyList();
        }

        public static RewardSet empty() {
            return new RewardSet(0.0D, 0L, Collections.<String>emptyList());
        }

        public double getMoney() {
            return money;
        }

        public long getIslandXp() {
            return islandXp;
        }

        public List<String> getCommands() {
            return commands;
        }

        public boolean isEmpty() {
            return money <= 0.0D && islandXp <= 0L && commands.isEmpty();
        }
    }
}
