package me.reil.voidrift.event;

/**
 * Types of events.
 */
public enum EventType {

    /** Wave-based mob survival. */
    WAVE_SURVIVAL,

    /** Kill a boss mob. */
    BOSS_FIGHT,

    /** Collect resources in an arena. */
    RESOURCE_RACE,

    /** PvP arena. */
    PVP_ARENA,

    /** Timed challenge. */
    TIMED_CHALLENGE,

    /** Island War — destroy other islands' hearts. */
    ISLAND_WAR,

    /** Hold a point/arena area long enough to score. */
    CAPTURE_POINT,

    /** Escort an NPC/object through an arena route. */
    ESCORT,

    /** PvP/PvE point control. */
    KING_OF_THE_HILL,

    /** Find and loot arena chests/artifacts. */
    LOOT_HUNT,

    /** Kill several bosses in sequence or during one event. */
    BOSS_RUSH,

    /** Multi-stage dungeon driven by quest-chain. */
    DUNGEON_RUN,

    /** Take an artifact/resource and escape via portal. */
    EXTRACTION,

    /** Custom scripted by objectives/quest-chain/commands. */
    CUSTOM
}
