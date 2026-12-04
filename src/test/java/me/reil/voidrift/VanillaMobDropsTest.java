package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.listener.EventListener;

import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.junit.Test;

import java.util.*;

public class VanillaMobDropsTest {
    @Test
    public void onlyTaggedEventMobsLoseDropsAndExperienceIsPreserved() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        EventListener listener = new EventListener(plugin, plugin.getEventManager());
        LivingEntity mob = mock(LivingEntity.class);
        EntityDeathEvent event = mock(EntityDeathEvent.class);
        when(event.getEntity()).thenReturn(mob);
        List<ItemStack> drops =
                new ArrayList<>(Collections.singletonList(new ItemStack(Material.ROTTEN_FLESH)));
        when(event.getDrops()).thenReturn(drops);
        listener.vanillaMobDrops(event);
        assertEquals(1, drops.size());
        when(mob.hasMetadata("voidrift.event")).thenReturn(true);
        when(mob.getMetadata("voidrift.event"))
                .thenReturn(Collections.singletonList(new FixedMetadataValue(plugin, "event")));
        ActiveEvent active = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
        when(plugin.getEventManager().getActiveEvent("event")).thenReturn(active);
        when(active.getDefinition().isVanillaMobDrops()).thenReturn(true);
        listener.vanillaMobDrops(event);
        assertEquals(1, drops.size());
        when(active.getDefinition().isVanillaMobDrops()).thenReturn(false);
        listener.vanillaMobDrops(event);
        assertTrue(drops.isEmpty());
        verify(event, never()).setDroppedExp(anyInt());
        verifyNoInteractions(plugin.getLootChestManager());
    }
}
