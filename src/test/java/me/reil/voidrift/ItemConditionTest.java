package me.reil.voidrift;

import static org.junit.Assert.*;
import java.util.*;
import me.reil.voidrift.config.*;
import me.reil.voidrift.objective.*;
import org.junit.Test;

public class ItemConditionTest {
    private ItemCondition condition(String yaml){return EventSchema.objective(StrictYaml.parse("type: MINE_BLOCK\namount: 1\n"+yaml).getValues(false)).getItemCondition();}
    private ItemSnapshot item(String material,Object... entries){Map<String,Integer> map=new LinkedHashMap<>();for(int i=0;i<entries.length;i+=2)map.put((String)entries[i],(Integer)entries[i+1]);return new ItemSnapshot(material,map);}
    @Test public void existingGoalsAcceptActionsWithoutItemInformation() {
        assertTrue(new Objective(ObjectiveType.MINE_BLOCK,1,null).getItemCondition().matches(null));
        assertTrue(new Objective(ObjectiveType.KILL_MOBS,1,null).getItemCondition().matches(item("AIR")));
    }
    @Test public void exactMaterialAndToolFamiliesAreDistinct() {
        ItemCondition exact=condition("item-condition:\n  material: IRON_PICKAXE\n");
        assertTrue(exact.matches(item("IRON_PICKAXE")));assertFalse(exact.matches(item("DIAMOND_PICKAXE")));assertFalse(exact.matches(null));
        ItemCondition axes=condition("item-condition:\n  material: ANY_AXE\n");assertTrue(axes.matches(item("DIAMOND_AXE")));assertFalse(axes.matches(item("DIAMOND_PICKAXE")));
    }
    @Test public void minimumExactAndAllAnyEnchantmentRulesWork() {
        ItemCondition minimum=condition("item-condition:\n  material: ANY_PICKAXE\n  enchantments:\n    - id: minecraft:fortune\n      level: 3\n");
        assertFalse(minimum.matches(item("IRON_PICKAXE","fortune",2)));assertTrue(minimum.matches(item("IRON_PICKAXE","fortune",3)));assertTrue(minimum.matches(item("IRON_PICKAXE","fortune",4)));assertFalse(minimum.matches(item("IRON_SWORD","fortune",3)));
        ItemCondition exact=condition("item-condition:\n  enchantments:\n    - id: minecraft:fortune\n      level: 3\n      comparison: EXACT\n");assertTrue(exact.matches(item("IRON_PICKAXE","fortune",3)));assertFalse(exact.matches(item("IRON_PICKAXE","fortune",4)));
        String rules="  enchantments:\n    - id: minecraft:fortune\n      level: 3\n    - id: minecraft:unbreaking\n      level: 2\n";
        ItemCondition all=condition("item-condition:\n"+rules),any=condition("item-condition:\n  enchantments-match: ANY\n"+rules);
        assertFalse(all.matches(item("IRON_PICKAXE","fortune",3)));assertTrue(any.matches(item("IRON_PICKAXE","fortune",3)));assertTrue(all.matches(item("IRON_PICKAXE","fortune",3,"unbreaking",2)));
    }
    @Test public void enchantedAndUnenchantedModesDoNotSilentlyOverlap() {
        assertTrue(condition("item-condition:\n  enchanted: false\n").matches(item("IRON_PICKAXE")));
        assertFalse(condition("item-condition:\n  enchanted: false\n").matches(item("IRON_PICKAXE","unbreaking",1)));
        assertFalse(condition("item-condition:\n  enchanted: true\n").matches(item("IRON_PICKAXE")));
        assertThrows(IllegalArgumentException.class,()->condition("item-condition:\n  enchanted: false\n  enchantments:\n    - id: minecraft:fortune\n      level: 1\n"));
    }
    @Test public void snapshotsAreImmutableAndMalformedRulesFail() {
        Map<String,Integer> map=new HashMap<>();map.put("fortune",3);ItemSnapshot shot=new ItemSnapshot("BOW",map);map.clear();assertEquals(Integer.valueOf(3),shot.getEnchantments().get("minecraft:fortune"));assertThrows(UnsupportedOperationException.class,()->shot.getEnchantments().clear());
        assertThrows(IllegalArgumentException.class,()->condition("item-condition:\n  enchantments:\n    - id: minecraft:fortune\n      level: 0\n"));
        assertThrows(IllegalArgumentException.class,()->condition("item-condition:\n  enchantments:\n    - level: 3\n"));
        assertThrows(IllegalArgumentException.class,()->ItemCondition.parse(Collections.singletonMap("material","IRON_PICKAXE"),ObjectiveType.COMPLETE_BEFORE));
    }
}
