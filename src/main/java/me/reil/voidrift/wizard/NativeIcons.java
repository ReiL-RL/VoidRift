package me.reil.voidrift.wizard;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Local texture identifiers; opening a menu never performs a server-side network lookup. */
public final class NativeIcons {
    private static final Properties TEXTURES = new Properties();
    private static final Map<String, Object> PROFILES = new HashMap<>();

    static {
        try (InputStream in =
                NativeIcons.class.getResourceAsStream("/wizard/head-textures.properties")) {
            if (in == null) throw new IllegalStateException("Missing wizard head textures");
            TEXTURES.load(in);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private NativeIcons() {}

    public static String texture(String entity) {
        return TEXTURES.getProperty(
                entity.toUpperCase(Locale.ROOT), TEXTURES.getProperty("UNKNOWN"));
    }

    public static boolean isMob(String key) {
        try {
            org.bukkit.entity.EntityType type = org.bukkit.entity.EntityType.valueOf(key);
            return type.isAlive() && type.isSpawnable();
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    public static ItemStack mob(String entity, String provider, boolean boss) {
        String key = entity == null ? "UNKNOWN" : entity.toUpperCase(Locale.ROOT);
        if (!"VANILLA".equals(provider))
            key = boss ? "WITHER" : "ELITEMOBS".equals(provider) ? "ILLUSIONER" : "ENDERMAN";
        String nativeHead;
        switch (key) {
            case "ZOMBIE":
                nativeHead = "ZOMBIE_HEAD";
                break;
            case "SKELETON":
                nativeHead = "SKELETON_SKULL";
                break;
            case "WITHER_SKELETON":
                nativeHead = "WITHER_SKELETON_SKULL";
                break;
            case "CREEPER":
                nativeHead = "CREEPER_HEAD";
                break;
            case "ENDER_DRAGON":
                nativeHead = "DRAGON_HEAD";
                break;
            case "PIGLIN":
                nativeHead = "PIGLIN_HEAD";
                break;
            default:
                nativeHead = null;
        }
        Material nativeMaterial = nativeHead == null ? null : Material.matchMaterial(nativeHead);
        if (nativeMaterial != null) return new ItemStack(nativeMaterial);
        final String hash = texture(key);
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = head.getItemMeta();
        if (meta instanceof SkullMeta) {
            try {
                applyTexture((SkullMeta) meta, hash);
                head.setItemMeta(meta);
            } catch (ReflectiveOperationException | java.net.MalformedURLException ignored) {
                // Older server APIs still show a head, without preventing configuration.
            }
        }
        return head;
    }

    private static void applyTexture(SkullMeta meta, String hash)
            throws ReflectiveOperationException, java.net.MalformedURLException {
        Class<?> profileType = Class.forName("org.bukkit.profile.PlayerProfile");
        Class<?> texturesType = Class.forName("org.bukkit.profile.PlayerTextures");
        Object profile = PROFILES.get(hash);
        if (profile == null) {
            UUID uuid =
                    UUID.nameUUIDFromBytes(("voidrift:" + hash).getBytes(StandardCharsets.UTF_8));
            profile = Bukkit.class.getMethod("createPlayerProfile", UUID.class).invoke(null, uuid);
            Object textures = profileType.getMethod("getTextures").invoke(profile);
            texturesType
                    .getMethod("setSkin", URL.class)
                    .invoke(textures, new URL("https://textures.minecraft.net/texture/" + hash));
            profileType.getMethod("setTextures", texturesType).invoke(profile, textures);
            PROFILES.put(hash, profile);
        }
        SkullMeta.class.getMethod("setOwnerProfile", profileType).invoke(meta, profile);
    }

    public static Material choice(String key) {
        switch (key.toUpperCase(Locale.ROOT)) {
            case "VANILLA":
                return Material.ZOMBIE_HEAD;
            case "LAST_HIT":
                return Material.DIAMOND_SWORD;
            case "TOP_DAMAGE":
                return Material.GOLDEN_SWORD;
            case "CONTRIBUTORS":
                return Material.IRON_SWORD;
            case "PARTICIPANTS":
                return Material.PLAYER_HEAD;
            case "DROP":
                return Material.HOPPER;
            case "AIR":
                return Material.STRING;
            case "ANY_PICKAXE":
                return Material.DIAMOND_PICKAXE;
            case "ANY_SWORD":
                return Material.DIAMOND_SWORD;
            case "ANY_AXE":
                return Material.IRON_AXE;
            case "ANY_SHOVEL":
                return Material.IRON_SHOVEL;
            case "ANY_HOE":
                return Material.IRON_HOE;
            case "ANY_RANGED":
                return Material.BOW;
            case "PLACE_BLOCK":
                return Material.BRICKS;
            case "USE_ITEM":
                return Material.ENDER_PEARL;
            case "EAT_FOOD":
                return Material.APPLE;
            case "LAST_HIT_BOSS":
                return Material.NETHERITE_SWORD;
            case "ALL_MOBS_DEAD":
                return Material.WITHER_SKELETON_SKULL;
            case "SCORE_TOP":
                return Material.GOLD_BLOCK;
            case "ENTER_ZONE":
                return Material.OAK_DOOR;
            case "PLAYERS_IN_EVENT":
                return Material.PLAYER_HEAD;
            case "SPEED_KILL":
                return Material.CLOCK;
            case "TIMED_CHALLENGE":
                return Material.CLOCK;
            case "CAPTURE_POINT":
            case "KING_OF_THE_HILL":
                return Material.BEACON;
            case "LOOT_HUNT":
                return Material.CHEST;
            case "ESCORT":
                return Material.LEAD;
            case "ELITEMOBS":
                return Material.WITHER_SKELETON_SKULL;
            case "MYTHICMOBS":
            case "BOSS_FIGHT":
            case "BOSS_RUSH":
            case "KILL_BOSS":
                return Material.DRAGON_HEAD;
            case "COMBAT":
            case "KILL_MOBS":
            case "KILL_ELITE":
            case "KILL_STREAK":
                return Material.IRON_SWORD;
            case "WAVE_SURVIVAL":
            case "CLEAR_WAVES":
            case "REACH_WAVE":
                return Material.SPAWNER;
            case "MINE_BLOCK":
            case "RESOURCE_RACE":
                return Material.DIAMOND_PICKAXE;
            case "COLLECT_ITEM":
                return Material.DIAMOND;
            case "COLLECT_FROM_MOB":
                return Material.ROTTEN_FLESH;
            case "COLLECT_FROM_CHEST":
            case "CHEST":
            case "LOOT_RACE":
                return Material.CHEST;
            case "FISH_ITEM":
                return Material.FISHING_ROD;
            case "CRAFT_ITEM":
                return Material.CRAFTING_TABLE;
            case "SMELT_ITEM":
                return Material.FURNACE;
            case "ENCHANT_ITEM":
                return Material.ENCHANTING_TABLE;
            case "BREW_POTION":
                return Material.BREWING_STAND;
            case "DEAL_DAMAGE":
            case "PVP_ARENA":
            case "PVP_KILLS":
                return Material.DIAMOND_SWORD;
            case "TAKE_DAMAGE":
            case "NO_DEATH":
                return Material.SHIELD;
            case "SURVIVE_TIME":
            case "COMPLETE_BEFORE":
            case "TIME_TRIAL":
            case "INTERVAL":
            case "DAILY":
            case "WEEKLY":
                return Material.CLOCK;
            case "REACH_LOCATION":
            case "TRAVEL_DISTANCE":
            case "EXPLORATION":
                return Material.COMPASS;
            case "USE_PORTAL":
            case "ENTRY":
            case "EXIT":
            case "ARENA":
                return Material.END_PORTAL_FRAME;
            case "GLOBAL":
                return Material.GRASS_BLOCK;
            case "CUSTOM":
                return Material.WRITABLE_BOOK;
            case "RANDOM":
            case "RANDOM_INTERVAL":
            case "RANDOM_POOL":
                return Material.ENDER_EYE;
            case "MANUAL":
                return Material.LEVER;
            case "PERSONAL":
            case "INVENTORY":
                return Material.ENDER_CHEST;
            case "SHARED":
            case "ALL":
                return Material.CHEST;
            case "ANY":
                return Material.HOPPER;
            case "NONE":
            case "UNSET":
            case "DISABLED":
                return Material.BARRIER;
            case "PARKOUR":
                return Material.FEATHER;
            case "EXTRACTION":
                return Material.NETHER_STAR;
            case "ISLAND_WAR":
                return Material.BEACON;
            case "DUNGEON_RUN":
                return Material.MOSSY_STONE_BRICKS;
            case "CONTROL_POINT":
            case "SCORE_POINTS":
                return Material.BEACON;
            case "REVIVE_PLAYER":
            case "HEAL_PLAYER":
                return Material.GOLDEN_APPLE;
            default:
                Material material = Material.matchMaterial(key);
                return material != null && material.isItem() ? material : Material.COMPARATOR;
        }
    }

    public static Material field(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        if (k.contains("second")
                || k.contains("duration")
                || k.contains("interval")
                || k.contains("delay")) return Material.CLOCK;
        if (k.contains("player") || k.contains("winner") || k.contains("top"))
            return Material.PLAYER_HEAD;
        if (k.contains("money")) return Material.EMERALD;
        if (k.contains("weight") || k.contains("score")) return Material.GOLD_NUGGET;
        if (k.contains("level")) return Material.EXPERIENCE_BOTTLE;
        if (k.contains("chance")) return Material.RABBIT_FOOT;
        if (k.contains("wave") || k.contains("mob") || k.contains("initial") || k.contains("cycle"))
            return Material.SPAWNER;
        if (k.contains("radius") || k.contains("distance")) return Material.COMPASS;
        return Material.COMPARATOR;
    }
}
