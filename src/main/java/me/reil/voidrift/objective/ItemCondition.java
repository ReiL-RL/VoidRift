package me.reil.voidrift.objective;

import java.util.*;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;

/** An optional item requirement shared by mining and kill objectives. */
public final class ItemCondition {
    private static final Set<String> GROUPS=new HashSet<>(Arrays.asList("ANY_SWORD","ANY_PICKAXE","ANY_AXE","ANY_SHOVEL","ANY_HOE","ANY_RANGED"));
    private String material;
    private Boolean enchanted;
    private boolean all=true;
    private final List<EnchantRule> rules=new ArrayList<>();
    public static boolean supports(ObjectiveType type) {
        return EnumSet.of(ObjectiveType.MINE_BLOCK,ObjectiveType.KILL_MOBS,ObjectiveType.KILL_BOSS,
                ObjectiveType.KILL_ELITE,ObjectiveType.KILL_STREAK,ObjectiveType.LAST_HIT_BOSS,ObjectiveType.SPEED_KILL).contains(type);
    }
    public static ItemCondition parse(Object raw,ObjectiveType type) {
        ItemCondition value=new ItemCondition();if(raw==null)return value;
        if(raw instanceof org.bukkit.configuration.ConfigurationSection)raw=((org.bukkit.configuration.ConfigurationSection)raw).getValues(false);
        if(!supports(type))fail("Для этой цели нельзя задавать требования к инструменту");
        if(!(raw instanceof Map))fail("item-condition: ожидается описание предмета");
        Map<?,?> map=(Map<?,?>)raw;
        for(Object key:map.keySet())if(!Arrays.asList("material","enchanted","enchantments","enchantments-match").contains(String.valueOf(key)))fail("Неизвестное поле item-condition: "+key);
        if(map.get("material")!=null&&!String.valueOf(map.get("material")).trim().isEmpty()) {
            value.material=String.valueOf(map.get("material")).toUpperCase(Locale.ROOT);
            if(!GROUPS.contains(value.material))try {Material item=Material.valueOf(value.material);if(item!=Material.AIR&&!item.isItem())fail("Материал инструмента должен быть предметом");}
            catch(IllegalArgumentException ex){throw new IllegalArgumentException("Неизвестный материал инструмента: "+value.material);}
        }
        if(map.containsKey("enchanted")) {
            if(!(map.get("enchanted") instanceof Boolean))fail("item-condition.enchanted: true/false");
            value.enchanted=(Boolean)map.get("enchanted");
        }
        String match=String.valueOf(map.containsKey("enchantments-match")?map.get("enchantments-match"):"ALL");
        if(!Arrays.asList("ALL","ANY").contains(match))fail("enchantments-match: ALL или ANY");
        value.all=match.equals("ALL");
        Object entries=map.get("enchantments");
        if(entries!=null) {
            if(!(entries instanceof List)||((List<?>)entries).size()>16)fail("Задай не больше 16 требований к зачарованиям");
            for(Object entry:(List<?>)entries) {
                if(!(entry instanceof Map))fail("Зачарование: нужны id, level и comparison");
                Map<?,?> rule=(Map<?,?>)entry;
                if(!(rule.get("id") instanceof String)||((String)rule.get("id")).trim().isEmpty())fail("Укажи ID зачарования, например minecraft:fortune");
                for(Object key:rule.keySet())if(!Arrays.asList("id","level","comparison").contains(String.valueOf(key)))fail("Неизвестное поле зачарования: "+key);
                String id=enchantmentId(String.valueOf(rule.get("id")));
                int level;
                try {level=Integer.parseInt(String.valueOf(rule.containsKey("level")?rule.get("level"):1));}catch(NumberFormatException ex){throw new IllegalArgumentException("Уровень зачарования: целое число 1–32767");}
                if(level<1||level>32767)fail("Уровень зачарования: 1–32767");
                String comparison=String.valueOf(rule.containsKey("comparison")?rule.get("comparison"):"AT_LEAST");
                if(!Arrays.asList("AT_LEAST","EXACT").contains(comparison))fail("Сравнение уровня: AT_LEAST или EXACT");
                value.rules.add(new EnchantRule(id,level,comparison.equals("EXACT")));
            }
        }
        if(Boolean.FALSE.equals(value.enchanted)&&!value.rules.isEmpty())fail("Нельзя одновременно требовать предмет без зачарований и конкретное зачарование");
        return value;
    }
    public boolean matches(ItemSnapshot item) {
        if(material==null&&enchanted==null&&rules.isEmpty())return true;
        if(item==null)return false;
        if(material!=null&&!matchesMaterial(material,item.getMaterial()))return false;
        Map<String,Integer> enchants=item.getEnchantments();
        if(enchanted!=null&&enchanted!=!enchants.isEmpty())return false;
        if(rules.isEmpty())return true;
        boolean matched=all;
        for(EnchantRule rule:rules) {
            int level=enchants.getOrDefault(rule.id,0);
            boolean present=rule.exact?level==rule.level:level>=rule.level;
            if(all&&!present)return false;
            if(!all&&present)return true;
        }
        return matched;
    }
    public List<String> unavailableEnchantments() {
        List<String> missing=new ArrayList<>();
        for(EnchantRule rule:rules) {
            String[] parts=rule.id.split(":",2);
            if(Enchantment.getByKey(new NamespacedKey(parts[0],parts[1]))==null)missing.add(rule.id);
        }
        return missing;
    }
    public static String enchantmentId(String raw) {
        String id=raw.toLowerCase(Locale.ROOT).trim();if(!id.contains(":"))id="minecraft:"+id;
        if(!id.matches("[a-z0-9._-]{1,64}:[a-z0-9/._-]{1,96}"))throw new IllegalArgumentException("Укажи ID зачарования, например minecraft:fortune");
        return id;
    }
    private static boolean matchesMaterial(String wanted,String actual) {
        if(wanted.equals("ANY_RANGED"))return Arrays.asList("BOW","CROSSBOW","TRIDENT").contains(actual);
        return wanted.startsWith("ANY_")?actual.endsWith("_"+wanted.substring(4)):wanted.equals(actual);
    }
    private static void fail(String message){throw new IllegalArgumentException(message);}
    private static final class EnchantRule {final String id;final int level;final boolean exact;EnchantRule(String id,int level,boolean exact){this.id=id;this.level=level;this.exact=exact;}}
}
