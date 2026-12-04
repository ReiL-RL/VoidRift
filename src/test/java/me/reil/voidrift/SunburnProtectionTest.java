package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.listener.EventListener;

import org.bukkit.entity.*;
import org.bukkit.event.entity.*;
import org.bukkit.metadata.MetadataValue;
import org.junit.Test;

import java.util.*;

public class SunburnProtectionTest {
    @Test
    public void onlyActiveEventMobsAreProtectedAndSettingCanDisableIt() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        EventListener listener = new EventListener(plugin, plugin.getEventManager());
        LivingEntity mob = mock(LivingEntity.class);
        when(mob.hasMetadata("voidrift.event")).thenReturn(true);
        MetadataValue tag = mock(MetadataValue.class);
        when(tag.getOwningPlugin()).thenReturn(plugin);
        when(tag.value()).thenReturn("city");
        when(mob.getMetadata("voidrift.event")).thenReturn(Collections.singletonList(tag));
        ActiveEvent active = mock(ActiveEvent.class);
        when(plugin.getEventManager().getActiveEvent("city")).thenReturn(active);
        when(plugin.getConfig().getBoolean("mob-spawning.defaults.prevent-sunburn", true))
                .thenReturn(true);
        EntityCombustEvent sun = new EntityCombustEvent(mob, 8);
        listener.preventSunburn(sun);
        assertTrue(sun.isCancelled());
        EntityCombustEvent normal = new EntityCombustEvent(mock(LivingEntity.class), 8);
        listener.preventSunburn(normal);
        assertFalse(normal.isCancelled());
        when(active.isFinished()).thenReturn(true);
        EntityCombustEvent finished = new EntityCombustEvent(mob, 8);
        listener.preventSunburn(finished);
        assertFalse(finished.isCancelled());
        when(active.isFinished()).thenReturn(false);
        when(plugin.getConfig().getBoolean("mob-spawning.defaults.prevent-sunburn", true))
                .thenReturn(false);
        EntityCombustEvent disabled = new EntityCombustEvent(mob, 8);
        listener.preventSunburn(disabled);
        assertFalse(disabled.isCancelled());
    }

    @Test
    public void combatAndBlockFireAndPlayersAreNotMadeImmune() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        EventListener listener = new EventListener(plugin, plugin.getEventManager());
        EntityCombustByEntityEvent attack =
                new EntityCombustByEntityEvent(mock(Entity.class), mock(LivingEntity.class), 8);
        EntityCombustByBlockEvent block =
                new EntityCombustByBlockEvent(null, mock(LivingEntity.class), 8);
        EntityCombustEvent player = new EntityCombustEvent(mock(Player.class), 8);
        listener.preventSunburn(attack);
        listener.preventSunburn(block);
        listener.preventSunburn(player);
        assertFalse(attack.isCancelled());
        assertFalse(block.isCancelled());
        assertFalse(player.isCancelled());
    }
}
