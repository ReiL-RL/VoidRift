package me.reil.voidrift.wizard;

import org.bukkit.Location;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ArenaWizardSession {

    private final String arenaId;
    private final String worldName;
    private ArenaTemplate template;
    private int templatePage;
    private ArenaWizardStep step;
    private final List<ArenaWizardStep> history = new ArrayList<>();
    private final List<String> spawnHistory = new ArrayList<>();
    private Location pos1;
    private Location pos2;
    private Location controlPoint;
    private double controlRadius = 5.0D;
    private String lootMode;
    private int lootCount = -1;
    private boolean bossLootEnabled = true;
    private int maxMobs = 15;
    private int scaleMobsPerPlayer = 2;
    private final List<Location> spawnPoints;
    private final Map<String, List<Location>> mobSpawnPoints;
    private final List<MobEntry> mobEntries;
    private int spawnPointCount;
    private String currentSpawnMobId;

    /** Temporary state for mob entry via chat */
    private boolean awaitingChatInput;

    private MobEntryState mobEntryState;
    private String pendingMobId;
    private String pendingMobType;
    private int pendingEliteLevel;
    public int getPendingEliteLevel() { return pendingEliteLevel; }
    public void setPendingEliteLevel(int value) { pendingEliteLevel = value; }
    private String pendingModelId;
    private int pendingWave;
    private int pendingWeight = 1;
    private boolean pendingBoss;

    public ArenaWizardSession(String arenaId, String worldName) {
        this.arenaId = arenaId;
        this.worldName = worldName;
        this.template = null;
        this.templatePage = 0;
        this.step = ArenaWizardStep.SELECT_TEMPLATE;
        this.spawnPoints = new ArrayList<Location>();
        this.mobSpawnPoints = new LinkedHashMap<String, List<Location>>();
        this.mobEntries = new ArrayList<MobEntry>();
        this.spawnPointCount = 0;
        this.awaitingChatInput = false;
        this.mobEntryState = MobEntryState.NONE;
    }

    public String getArenaId() {
        return arenaId;
    }

    public String getWorldName() {
        return worldName;
    }

    public ArenaTemplate getTemplate() {
        return template;
    }

    public int getTemplatePage() {
        return templatePage;
    }

    public void setTemplatePage(int templatePage) {
        this.templatePage = Math.max(0, templatePage);
    }

    public void setTemplate(ArenaTemplate template) {
        this.template = template == null ? ArenaTemplate.COMBAT : template;
        this.maxMobs = this.template.getDefaultMaxMobs();
        this.scaleMobsPerPlayer = this.template.getDefaultScaleMobsPerPlayer();
    }

    public ArenaWizardStep getStep() {
        return step;
    }

    public void setStep(ArenaWizardStep newStep) {
        if (newStep == this.step) return;
        history.add(this.step);
        spawnHistory.add(currentSpawnMobId);
        this.step = newStep;
    }

    public ArenaWizardStep getPreviousStep() {
        return history.isEmpty() ? null : history.get(history.size() - 1);
    }

    public boolean goBack() {
        if (history.isEmpty()) return false;
        this.step = history.remove(history.size() - 1);
        this.currentSpawnMobId = spawnHistory.remove(spawnHistory.size() - 1);
        return true;
    }

    public Location getPos1() {
        return pos1;
    }

    public void setPos1(Location pos1) {
        this.pos1 = pos1;
    }

    public Location getPos2() {
        return pos2;
    }

    public void setPos2(Location pos2) {
        this.pos2 = pos2;
    }

    public Location getControlPoint() {
        return controlPoint;
    }

    public void setControlPoint(Location controlPoint) {
        this.controlPoint = controlPoint;
    }

    public double getControlRadius() {
        return controlRadius;
    }

    public void setControlRadius(double controlRadius) {
        this.controlRadius = Math.max(1.0D, controlRadius);
    }

    public String getLootMode() {
        return lootMode;
    }

    public void setLootMode(String lootMode) {
        this.lootMode = lootMode;
    }

    public int getLootCount() {
        return lootCount;
    }

    public void setLootCount(int lootCount) {
        this.lootCount = Math.max(0, lootCount);
    }

    public boolean isBossLootEnabled() {
        return bossLootEnabled;
    }

    public void setBossLootEnabled(boolean bossLootEnabled) {
        this.bossLootEnabled = bossLootEnabled;
    }

    public int getMaxMobs() {
        return maxMobs;
    }

    public void setMaxMobs(int maxMobs) {
        this.maxMobs = maxMobs;
    }

    public int getScaleMobsPerPlayer() {
        return scaleMobsPerPlayer;
    }

    public void setScaleMobsPerPlayer(int scaleMobsPerPlayer) {
        this.scaleMobsPerPlayer = Math.max(0, scaleMobsPerPlayer);
    }

    public List<Location> getSpawnPoints() {
        return spawnPoints;
    }

    public Map<String, List<Location>> getMobSpawnPoints() {
        return mobSpawnPoints;
    }

    public int getSpawnPointCount() {
        return spawnPointCount;
    }

    public void incrementSpawnPointCount() {
        this.spawnPointCount++;
    }

    public List<MobEntry> getMobEntries() {
        return mobEntries;
    }

    public String getCurrentSpawnMobId() {
        return currentSpawnMobId;
    }

    public void setCurrentSpawnMobId(String currentSpawnMobId) {
        this.currentSpawnMobId = currentSpawnMobId;
    }

    public int getCurrentMobSpawnCount() {
        if (currentSpawnMobId == null || currentSpawnMobId.isEmpty()) return spawnPointCount;
        List<Location> list = mobSpawnPoints.get(currentSpawnMobId);
        return list == null ? 0 : list.size();
    }

    public boolean isCurrentSpawnMobBoss() {
        if (currentSpawnMobId == null || currentSpawnMobId.isEmpty()) return false;
        for (MobEntry entry : mobEntries) {
            if (entry != null && currentSpawnMobId.equals(entry.getMobId())) {
                return entry.isBoss();
            }
        }
        return false;
    }

    public void addSpawnForCurrentMob(Location location) {
        if (currentSpawnMobId == null || currentSpawnMobId.isEmpty()) {
            spawnPoints.add(location);
            incrementSpawnPointCount();
            return;
        }
        List<Location> list = mobSpawnPoints.get(currentSpawnMobId);
        if (list == null) {
            list = new ArrayList<Location>();
            mobSpawnPoints.put(currentSpawnMobId, list);
        }
        list.add(location);
        spawnPoints.add(location);
        incrementSpawnPointCount();
    }

    // Chat input state
    public boolean isAwaitingChatInput() {
        return awaitingChatInput;
    }

    public void setAwaitingChatInput(boolean awaiting) {
        this.awaitingChatInput = awaiting;
    }

    public MobEntryState getMobEntryState() {
        return mobEntryState;
    }

    public void setMobEntryState(MobEntryState state) {
        this.mobEntryState = state;
    }

    public String getPendingMobId() {
        return pendingMobId;
    }

    public void setPendingMobId(String id) {
        this.pendingMobId = id;
    }

    public String getPendingMobType() {
        return pendingMobType;
    }

    public void setPendingMobType(String type) {
        this.pendingMobType = type;
    }

    public String getPendingModelId() {
        return pendingModelId;
    }

    public void setPendingModelId(String modelId) {
        this.pendingModelId = modelId;
    }

    public int getPendingWave() {
        return pendingWave;
    }

    public void setPendingWave(int wave) {
        this.pendingWave = wave;
    }

    public int getPendingWeight() {
        return pendingWeight;
    }

    public void setPendingWeight(int pendingWeight) {
        this.pendingWeight = pendingWeight;
    }

    public boolean isPendingBoss() {
        return pendingBoss;
    }

    public void setPendingBoss(boolean pendingBoss) {
        this.pendingBoss = pendingBoss;
    }

    public enum MobEntryState {
        NONE,
        AWAITING_ID,
        AWAITING_LEVEL,
        AWAITING_MODEL,
        AWAITING_WAVE,
        AWAITING_WEIGHT,
        AWAITING_BOSS
    }

    public static final class MobEntry {
        private final String mobId;
        private final String mobType;
        private final String modelId;
        private final int wave;
        private final int weight;
        private final boolean boss;
        private final int eliteLevel;
        public int getEliteLevel() { return eliteLevel; }

        public MobEntry(String mobId, String mobType, String modelId, int wave, int weight) {
            this(mobId, mobType, modelId, wave, weight, false);
        }

        public MobEntry(
                String mobId, String mobType, String modelId, int wave, int weight, boolean boss) {
            this(mobId, mobType, modelId, wave, weight, boss, 0);
        }
        public MobEntry(String mobId, String mobType, String modelId, int wave, int weight, boolean boss, int eliteLevel) {
            this.mobId = mobId;
            this.mobType = mobType;
            this.modelId = modelId;
            this.wave = wave;
            this.weight = weight;
            this.boss = boss;
            this.eliteLevel = eliteLevel;
        }

        public String getMobId() {
            return mobId;
        }

        public String getMobType() {
            return mobType;
        }

        public String getModelId() {
            return modelId;
        }

        public int getWave() {
            return wave;
        }

        public int getWeight() {
            return weight;
        }

        public boolean isBoss() {
            return boss;
        }
    }
}
