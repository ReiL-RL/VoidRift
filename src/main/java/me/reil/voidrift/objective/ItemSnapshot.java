package me.reil.voidrift.objective;

import java.util.*;
import org.bukkit.inventory.ItemStack;

/** Captured at the action, not read from the player's hand later at a mob's death. */
public final class ItemSnapshot {
    private final String material;
    private final Map<String,Integer> enchantments;
    public ItemSnapshot(String material,Map<String,Integer> enchantments) {
        this.material=material==null?"AIR":material.toUpperCase(Locale.ROOT);
        Map<String,Integer> copy=new LinkedHashMap<>();
        enchantments.forEach((key,level)->copy.put(ItemCondition.enchantmentId(key),level));
        this.enchantments=Collections.unmodifiableMap(copy);
    }
    public static ItemSnapshot capture(ItemStack item) {
        Map<String,Integer> enchantments=new LinkedHashMap<>();
        if(item!=null)item.getEnchantments().forEach((key,level)->enchantments.put(key.getKey().toString(),level));
        return new ItemSnapshot(item==null?"AIR":item.getType().name(),enchantments);
    }
    public String getMaterial(){return material;}
    public Map<String,Integer> getEnchantments(){return enchantments;}
}
