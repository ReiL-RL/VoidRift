package me.reil.voidrift.wizard;

/**
 * Rift setup presets. They do not replace event types; they prepare arenas.yml
 * with sane defaults for the kind of event an admin wants to build.
 */
public enum ArenaTemplate {
    COMBAT("Обычный PvE разлом", true, false, false, 15, 2),
    WAVE_SURVIVAL("Волны мобов", true, false, false, 20, 2),
    BOSS_FIGHT("Босс", true, true, false, 15, 1),
    RESOURCE_RACE("Сбор ресурсов", false, false, false, 1, 0),
    PVP_ARENA("PvP разлом", false, false, false, 1, 0),
    TIMED_CHALLENGE("Испытание на время", false, false, false, 1, 0),
    CAPTURE_POINT("Удержание точки", false, false, false, 1, 0),
    CAPTURE_POINT_PVE("Удержание точки + мобы", true, false, false, 15, 2),
    ESCORT("Сопровождение NPC/объекта", false, false, false, 1, 0),
    KING_OF_THE_HILL("Царь горы", false, false, false, 1, 0),
    LOOT_HUNT("Поиск сундуков", false, false, true, 1, 0),
    BOSS_RUSH("Боссы подряд", true, true, true, 20, 1),
    DUNGEON_RUN("Данж / цепочка комнат", true, false, true, 25, 2),
    EXTRACTION("Забрать артефакт и выйти", false, false, true, 1, 0),
    CUSTOM("Свой разлом — с нуля", true, false, false, 15, 1);

    private final String displayName;
    private final boolean mobSetup;
    private final boolean bossRecommended;
    private final boolean lootRecommended;
    private final int defaultMaxMobs;
    private final int defaultScaleMobsPerPlayer;

    ArenaTemplate(String displayName, boolean mobSetup, boolean bossRecommended, boolean lootRecommended,
                  int defaultMaxMobs, int defaultScaleMobsPerPlayer) {
        this.displayName = displayName;
        this.mobSetup = mobSetup;
        this.bossRecommended = bossRecommended;
        this.lootRecommended = lootRecommended;
        this.defaultMaxMobs = defaultMaxMobs;
        this.defaultScaleMobsPerPlayer = defaultScaleMobsPerPlayer;
    }

    public String getDisplayName() { return displayName; }
    public boolean usesMobSetup() { return mobSetup; }
    public boolean isBossRecommended() { return bossRecommended; }
    public boolean isLootRecommended() { return lootRecommended; }
    public int getDefaultMaxMobs() { return defaultMaxMobs; }
    public int getDefaultScaleMobsPerPlayer() { return defaultScaleMobsPerPlayer; }

    public static ArenaTemplate parse(String input) {
        if (input == null || input.trim().isEmpty()) return null;
        String key = input.trim().replace('-', '_').replace(' ', '_').toUpperCase(java.util.Locale.ROOT);
        if ("PVE".equals(key) || "MOBS".equals(key) || "DEFAULT".equals(key)) return COMBAT;
        if ("WAVE".equals(key) || "WAVES".equals(key)) return WAVE_SURVIVAL;
        if ("BOSS".equals(key)) return BOSS_FIGHT;
        if ("RESOURCE".equals(key) || "RACE".equals(key) || "MINE".equals(key)) return RESOURCE_RACE;
        if ("PVP".equals(key)) return PVP_ARENA;
        if ("TIMED".equals(key) || "TIME".equals(key)) return TIMED_CHALLENGE;
        if ("CAPTURE".equals(key) || "POINT".equals(key)) return CAPTURE_POINT;
        if ("CAPTURE_PVE".equals(key) || "POINT_PVE".equals(key) || "CAPTURE_POINT_PVE".equals(key)) return CAPTURE_POINT_PVE;
        if ("KOTH".equals(key) || "HILL".equals(key)) return KING_OF_THE_HILL;
        if ("LOOT".equals(key) || "HUNT".equals(key)) return LOOT_HUNT;
        if ("RUSH".equals(key) || "BOSSRUSH".equals(key) || "BOSS_RUSH".equals(key)) return BOSS_RUSH;
        if ("DUNGEON".equals(key) || "DANJ".equals(key) || "DUNGEONRUN".equals(key) || "DUNGEON_RUN".equals(key)) return DUNGEON_RUN;
        if ("EXTRACT".equals(key) || "EXIT".equals(key)) return EXTRACTION;
        try {
            return ArenaTemplate.valueOf(key);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
