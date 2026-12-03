package me.reil.voidrift.event;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Arrays;

/** Optional modules compose with any template; absent settings retain legacy behavior. */
public final class EventMechanics {
    private String spawning = "INHERIT";
    private Boolean resources, pvp, control;

    public static EventMechanics load(ConfigurationSection section) {
        EventMechanics value = new EventMechanics();
        if (section == null) return value;
        for (String key : section.getKeys(false))
            if (!Arrays.asList("mob-spawning", "resources", "pvp", "control").contains(key))
                throw new IllegalArgumentException("Unknown mechanics field: " + key);
        value.spawning = section.getString("mob-spawning", "INHERIT");
        if (!Arrays.asList(
                        "INHERIT",
                        "NONE",
                        "WAVE_SURVIVAL",
                        "BOSS_FIGHT",
                        "BOSS_RUSH",
                        "DUNGEON_RUN")
                .contains(value.spawning))
            throw new IllegalArgumentException("Invalid mechanics.mob-spawning");
        for (String key : Arrays.asList("resources", "pvp", "control"))
            if (section.contains(key) && !section.isBoolean(key))
                throw new IllegalArgumentException("mechanics." + key + ": true/false");
        value.resources = section.contains("resources") ? section.getBoolean("resources") : null;
        value.pvp = section.contains("pvp") ? section.getBoolean("pvp") : null;
        value.control = section.contains("control") ? section.getBoolean("control") : null;
        return value;
    }

    public EventType spawning(EventType base) {
        return spawning.equals("INHERIT")
                ? base
                : spawning.equals("NONE") ? EventType.CUSTOM : EventType.valueOf(spawning);
    }

    public boolean resources(EventType base) {
        return resources == null ? base == EventType.RESOURCE_RACE : resources;
    }

    public boolean pvp(EventType base) {
        return pvp == null ? base == EventType.PVP_ARENA : pvp;
    }

    public boolean control(EventType base) {
        return control == null
                ? base == EventType.CAPTURE_POINT || base == EventType.KING_OF_THE_HILL
                : control;
    }

    public boolean spatialOverride() {
        return !spawning.equals("INHERIT") && !spawning.equals("NONE")
                || Boolean.TRUE.equals(pvp)
                || Boolean.TRUE.equals(control);
    }
}
