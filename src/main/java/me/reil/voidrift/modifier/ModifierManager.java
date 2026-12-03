package me.reil.voidrift.modifier;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.arena.ArenaDefinition;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Manages event modifiers (buffs/debuffs).
 * Modifiers are configured per arena, not globally in config.yml.
 */
public final class ModifierManager {

    private final VoidRiftPlugin plugin;
    private final Random random = new Random();

    public ModifierManager(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Legacy no-arg call: no global modifiers.
     */
    public List<EventModifier> rollModifiers() {
        return Collections.emptyList();
    }

    /**
     * Roll modifiers for concrete arena.
     *
     * Source:
     * arenas.yml -> arenas.<arena>.modifiers
     *
     * Local sections support:
     * modifiers:
     *   enabled: true
     *   mode: FIXED        # INHERIT, DISABLED, FIXED, RANDOM
     *   fixed: [darkness]
     *   random:
     *     chance: 1.0
     *     min-count: 1
     *     max-count: 2
     *     allowed: [darkness, extra-mobs]
     */
    public List<EventModifier> rollModifiers(ArenaDefinition zone) {
        ConfigurationSection arenaSection = getArenaModifierSection(zone);
        ModifierDecision arenaDecision = rollFromSection(arenaSection, false);
        if (arenaDecision.resolved) return arenaDecision.modifiers;

        return Collections.emptyList();
    }

    private ModifierDecision rollFromSection(ConfigurationSection section, boolean forceResolve) {
        if (section == null) return new ModifierDecision(forceResolve, Collections.<EventModifier>emptyList());
        if (!section.contains("enabled") && !section.contains("mode") && !section.contains("fixed")
                && !section.contains("list") && !section.contains("random")) {
            return new ModifierDecision(forceResolve, Collections.<EventModifier>emptyList());
        }

        if (!section.getBoolean("enabled", true)) {
            return new ModifierDecision(true, Collections.<EventModifier>emptyList());
        }

        String mode = section.getString("mode", "INHERIT").trim().toUpperCase(java.util.Locale.ROOT);
        if ("INHERIT".equals(mode) || "DEFAULT".equals(mode)) {
            return new ModifierDecision(forceResolve, Collections.<EventModifier>emptyList());
        }
        if ("DISABLED".equals(mode) || "OFF".equals(mode) || "NONE".equals(mode)) {
            return new ModifierDecision(true, Collections.<EventModifier>emptyList());
        }
        if ("FIXED".equals(mode) || "STATIC".equals(mode)) {
            List<String> names = section.getStringList("fixed");
            if (names.isEmpty()) names = section.getStringList("list");
            return new ModifierDecision(true, parseModifiers(names));
        }
        if ("RANDOM".equals(mode) || "RANDOMIZED".equals(mode)) {
            ConfigurationSection randomSection = section.getConfigurationSection("random");
            if (randomSection == null) randomSection = section;
            return new ModifierDecision(true, rollRandomSection(randomSection));
        }

        return new ModifierDecision(forceResolve, Collections.<EventModifier>emptyList());
    }

    private List<EventModifier> rollRandomSection(ConfigurationSection section) {
        double chance = section.getDouble("chance", section.getDouble("roll-chance", 1.0));
        if (chance <= 0.0 || random.nextDouble() > chance) return Collections.emptyList();

        int maxCount = Math.max(0, section.getInt("max-count", 2));
        if (maxCount <= 0) return Collections.emptyList();
        int minCount = Math.min(maxCount, Math.max(0, section.getInt("min-count", 0)));

        List<EventModifier> candidates = new ArrayList<EventModifier>();
        List<String> allowed = section.getStringList("allowed");
        if (allowed.isEmpty()) allowed = section.getStringList("types");

        if (!allowed.isEmpty()) {
            candidates.addAll(parseModifiers(allowed));
        } else {
            ConfigurationSection types = section.getConfigurationSection("types");
            if (types != null) {
                for (String key : types.getKeys(false)) {
                    EventModifier modifier = parseModifier(key);
                    if (modifier == null) continue;
                    ConfigurationSection ms = types.getConfigurationSection(key);
                    boolean enabled = ms == null || ms.getBoolean("enabled", true);
                    double modifierChance = ms == null ? 1.0 : ms.getDouble("chance", 1.0);
                    if (enabled && modifierChance > 0.0 && random.nextDouble() <= modifierChance) {
                        candidates.add(modifier);
                    }
                }
            } else {
                candidates.addAll(Arrays.asList(EventModifier.values()));
            }
        }

        if (candidates.isEmpty()) return Collections.emptyList();
        Collections.shuffle(candidates, random);
        int count = minCount + random.nextInt(Math.max(1, maxCount - minCount + 1));
        return new ArrayList<EventModifier>(candidates.subList(0, Math.min(count, candidates.size())));
    }

    private List<EventModifier> parseModifiers(List<String> names) {
        List<EventModifier> result = new ArrayList<EventModifier>();
        for (String name : names) {
            EventModifier modifier = parseModifier(name);
            if (modifier != null && !result.contains(modifier)) {
                result.add(modifier);
            }
        }
        return result;
    }

    private EventModifier parseModifier(String value) {
        if (value == null) return null;
        String normalized = value.trim().replace('_', '-').toLowerCase(java.util.Locale.ROOT);
        for (EventModifier modifier : EventModifier.values()) {
            if (modifier.getConfigKey().equalsIgnoreCase(normalized)
                    || modifier.name().replace('_', '-').equalsIgnoreCase(normalized)) {
                return modifier;
            }
        }
        return null;
    }

    private ConfigurationSection getArenaModifierSection(ArenaDefinition arena) {
        if (arena == null) return null;
        File file = new File(plugin.getDataFolder(), "arenas.yml");
        if (!file.exists()) return null;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        return cfg.getConfigurationSection("arenas." + arena.getId() + ".modifiers");
    }

    private static final class ModifierDecision {
        private final boolean resolved;
        private final List<EventModifier> modifiers;

        private ModifierDecision(boolean resolved, List<EventModifier> modifiers) {
            this.resolved = resolved;
            this.modifiers = modifiers != null ? modifiers : Collections.<EventModifier>emptyList();
        }
    }

    /**
     * Apply modifier effects to a player entering an event.
     */
    public void applyToPlayer(Player player, ActiveEvent event) {
        List<EventModifier> modifiers = event.getModifiers();
        if (modifiers == null || modifiers.isEmpty()) return;

        int duration = (int) (event.getRemainingSeconds() * 20L); // ticks
        if (duration <= 0) duration = 6000; // fallback 5 min

        for (EventModifier mod : modifiers) {
            switch (mod) {
                case HALF_HEALTH:
                    double maxHealth = getMaxHealth(player);
                    if (player.getHealth() > maxHealth / 2.0) {
                        player.setHealth(maxHealth / 2.0);
                    }
                    break;
                case DOUBLE_DAMAGE:
                case SPEED_BOOST:
                case DARKNESS:
                case SLOW_MOBS:
                    if (mod.hasPotionEffect()) {
                        player.addPotionEffect(new PotionEffect(mod.getPotionEffect(), duration, mod.getAmplifier(), true, false));
                    }
                    break;
                case NO_REGEN:
                    // Remove regen and prevent natural regen via potion
                    PotionEffectType wither = PotionEffectType.getByName("WITHER");
                    if (wither != null) {
                        player.addPotionEffect(new PotionEffect(wither, duration, 0, true, false));
                    }
                    break;
                default:
                    // DOUBLE_LOOT, EXTRA_MOBS are checked as flags, not potion effects
                    break;
            }
        }
    }

    private double getMaxHealth(Player player) {
        AttributeInstance attribute = player.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        return attribute != null ? attribute.getValue() : 20.0;
    }

    /**
     * Check if an active event has a specific modifier.
     */
    public boolean hasModifier(ActiveEvent event, EventModifier modifier) {
        List<EventModifier> modifiers = event.getModifiers();
        return modifiers != null && modifiers.contains(modifier);
    }

    /**
     * Get display string of active modifiers for sidebar.
     */
    public String getModifierDisplay(ActiveEvent event) {
        List<EventModifier> modifiers = event.getModifiers();
        if (modifiers == null || modifiers.isEmpty()) return "";

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < modifiers.size(); i++) {
            if (i > 0) sb.append(", ");
            EventModifier modifier = modifiers.get(i);
            String key = "modifier." + modifier.getConfigKey();
            sb.append(plugin.getLang().has(key) ? plugin.getLang().msg(key) : fallbackName(modifier));
        }
        return sb.toString();
    }

    private String fallbackName(EventModifier modifier) {
        String raw = modifier.getConfigKey().replace('-', ' ');
        StringBuilder sb = new StringBuilder();
        boolean upper = true;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (upper && Character.isLetter(c)) {
                sb.append(Character.toUpperCase(c));
                upper = false;
            } else {
                sb.append(c);
            }
            if (c == ' ') upper = true;
        }
        return sb.toString();
    }
}
