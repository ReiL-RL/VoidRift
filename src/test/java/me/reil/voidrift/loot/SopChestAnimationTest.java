package me.reil.voidrift.loot;

import static org.mockito.Mockito.*;

import me.reil.voidrift.VoidRiftPlugin;

import net.enelson.sopli.lib.models.AnimatedModel;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.*;

public class SopChestAnimationTest {
    @Test
    public void eventInventoryOpensLidAndOnlyLastViewerClosesIt() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
            LootChestManager loot = mock(LootChestManager.class);
            FantasyBossChests packs = mock(FantasyBossChests.class);
            World world = mock(World.class);
            Block block = mock(Block.class);
            Location at = new Location(world, 10, 64, 20);
            when(world.getBlockAt(10, 64, 20)).thenReturn(block);
            when(world.getBlockAt(any(Location.class))).thenReturn(block);
            when(block.getLocation()).thenReturn(at);
            Entity original = mock(Entity.class);
            AnimatedModel animated = mock(AnimatedModel.class);
            when(plugin.getModelManager().animationForBlock("crate")).thenReturn("crate_animation");
            when(plugin.getSopCustomBlocksHook().visualEntity(at)).thenReturn(original);
            when(plugin.getSopCustomBlocksHook().rotationYaw(at)).thenReturn(45f);
            when(plugin.getModelManager().spawn(eq("crate_animation"), any(), eq(plugin)))
                    .thenAnswer(
                            call -> {
                                org.junit.Assert.assertEquals(
                                        45f, ((Location) call.getArgument(1)).getYaw(), 0);
                                return animated;
                            });
            SopChestVisuals visuals = new SopChestVisuals(plugin, loot, packs);
            visuals.addCustomBlock(at, "crate");
            Inventory inventory = mock(Inventory.class);
            when(loot.inventoryLocation(inventory)).thenReturn(at);
            Player first = mock(Player.class), second = mock(Player.class);
            when(first.getUniqueId()).thenReturn(UUID.randomUUID());
            when(second.getUniqueId()).thenReturn(UUID.randomUUID());
            InventoryOpenEvent open1 = mock(InventoryOpenEvent.class),
                    open2 = mock(InventoryOpenEvent.class);
            when(open1.getInventory()).thenReturn(inventory);
            when(open1.getPlayer()).thenReturn(first);
            when(open2.getInventory()).thenReturn(inventory);
            when(open2.getPlayer()).thenReturn(second);
            visuals.open(open1);
            visuals.open(open2);
            verify(animated, times(2)).setOpen(true);
            InventoryCloseEvent close = mock(InventoryCloseEvent.class);
            when(close.getInventory()).thenReturn(inventory);
            when(close.getPlayer()).thenReturn(first);
            visuals.close(close);
            verify(animated, never()).setOpen(false);
            visuals.quit(new PlayerQuitEvent(second, ""));
            verify(animated).setOpen(false);
            visuals.remove(at);
            verify(animated).close();
            verify(original, never()).remove();
            visuals.close();
        }
    }
}
