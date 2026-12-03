package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.integration.EliteMobsHook;
import me.reil.voidrift.loot.FantasyBossChests;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.logging.Logger;

public class FantasyChestTest {
    @Test
    @SuppressWarnings("unchecked")
    public void previewStaysClosedUntilClickedAndClosesAfterItsLastViewer() throws Exception {
        try (MockedStatic<Bukkit> ignored = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
            me.reil.voidrift.loot.LootChestManager loot =
                    mock(me.reil.voidrift.loot.LootChestManager.class);
            FantasyBossChests renderer = new FantasyBossChests(plugin, loot);
            Entity body = mock(Entity.class), lid = mock(Entity.class), hitbox = mock(Entity.class);
            when(body.isValid()).thenReturn(true);
            when(lid.isValid()).thenReturn(true);
            org.bukkit.inventory.Inventory inventory = mock(org.bukkit.inventory.Inventory.class);
            Class<?> type = Class.forName("me.reil.voidrift.loot.FantasyBossChests$Model");
            java.lang.reflect.Constructor<?> constructor =
                    type.getDeclaredConstructor(
                            Location.class,
                            Entity.class,
                            Entity.class,
                            Entity.class,
                            org.bukkit.inventory.Inventory.class,
                            boolean.class,
                            int.class);
            constructor.setAccessible(true);
            Location at = new Location(null, 0, 64, 0);
            Object model = constructor.newInstance(at, body, lid, hitbox, inventory, true, 1200);
            Field models = FantasyBossChests.class.getDeclaredField("models");
            models.setAccessible(true);
            ((java.util.Map<Location, Object>) models.get(renderer)).put(at, model);
            Field viewers = type.getDeclaredField("viewers");
            viewers.setAccessible(true);
            java.util.Set<java.util.UUID> visitors =
                    (java.util.Set<java.util.UUID>) viewers.get(model);
            java.lang.reflect.Method tick = FantasyBossChests.class.getDeclaredMethod("tick");
            tick.setAccessible(true);
            for (int i = 0; i < 40; i++) tick.invoke(renderer);
            assertTrue("An idle preview must not open on its own", visitors.isEmpty());
            Field progress = type.getDeclaredField("progress");
            progress.setAccessible(true);
            assertEquals(0, progress.getFloat(model), 0);
            Player first = mock(Player.class), second = mock(Player.class);
            when(first.getUniqueId()).thenReturn(java.util.UUID.randomUUID());
            when(second.getUniqueId()).thenReturn(java.util.UUID.randomUUID());
            when(first.hasPermission("voidrift.admin")).thenReturn(true);
            Field accepted = FantasyBossChests.class.getDeclaredField("accepted");
            accepted.setAccessible(true);
            ((java.util.Set<java.util.UUID>) accepted.get(renderer)).add(first.getUniqueId());
            org.bukkit.event.player.PlayerInteractEntityEvent click =
                    mock(org.bukkit.event.player.PlayerInteractEntityEvent.class);
            when(click.getHand()).thenReturn(org.bukkit.inventory.EquipmentSlot.HAND);
            when(click.getPlayer()).thenReturn(first);
            when(click.getRightClicked()).thenReturn(hitbox);
            renderer.clickPreview(click);
            verify(first).openInventory(inventory);
            org.bukkit.event.inventory.InventoryOpenEvent open =
                    mock(org.bukkit.event.inventory.InventoryOpenEvent.class);
            when(open.getInventory()).thenReturn(inventory);
            when(open.getPlayer()).thenReturn(first);
            renderer.open(open);
            when(open.getPlayer()).thenReturn(second);
            renderer.open(open);
            assertEquals(2, visitors.size());
            org.bukkit.event.inventory.InventoryCloseEvent close =
                    mock(org.bukkit.event.inventory.InventoryCloseEvent.class);
            when(close.getInventory()).thenReturn(inventory);
            when(close.getPlayer()).thenReturn(first);
            renderer.close(close);
            assertEquals(java.util.Collections.singleton(second.getUniqueId()), visitors);
            when(close.getPlayer()).thenReturn(second);
            renderer.close(close);
            assertTrue(visitors.isEmpty());
        }
    }

    public static class Elite {
        static int level;
        static SpawnReason reason;
        private final LivingEntity body;

        public Elite(LivingEntity body, int level, SpawnReason reason) {
            this.body = body;
            Elite.level = level;
            Elite.reason = reason;
        }

        public LivingEntity getLivingEntity() {
            return body;
        }
    }

    private void set(Object value, String key, Object setting) throws Exception {
        Field f = value.getClass().getDeclaredField(key);
        f.setAccessible(true);
        f.set(value, setting);
    }

    @Test
    public void normalEliteSpawnUsesSelectedLevelAndRejectsUnregisteredBodies() throws Exception {
        try (MockedStatic<Bukkit> ignored = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            VoidRiftPlugin plugin = mock(VoidRiftPlugin.class);
            when(plugin.getLogger()).thenReturn(Logger.getLogger("elite-test"));
            EliteMobsHook hook = spy(new EliteMobsHook(plugin));
            set(hook, "available", true);
            set(
                    hook,
                    "eliteConstructor",
                    Elite.class.getConstructor(LivingEntity.class, int.class, SpawnReason.class));
            set(hook, "eliteLiving", Elite.class.getMethod("getLivingEntity"));
            doReturn(true).when(hook).canCreateMob("ZOMBIE", 25);
            LivingEntity body = mock(LivingEntity.class);
            World world = mock(World.class);
            when(world.spawnEntity(any(Location.class), eq(EntityType.ZOMBIE))).thenReturn(body);
            doReturn(true).when(hook).isEliteMob(body);
            assertSame(body, hook.spawnMob("ZOMBIE", 25, new Location(world, 0, 64, 0)));
            assertEquals(25, Elite.level);
            assertEquals(SpawnReason.CUSTOM, Elite.reason);
            doReturn(false).when(hook).isEliteMob(body);
            assertNull(hook.spawnMob("ZOMBIE", 25, new Location(world, 0, 64, 0)));
            verify(body).remove();
        }
    }

    @Test
    public void lidStopsAtItsHingeLimitsAndOpensSmoothly() {
        assertEquals(0, FantasyBossChests.lidAngle(-1), 0);
        assertEquals(Math.toRadians(100), FantasyBossChests.lidAngle(2), .00001);
        float previous = 0;
        for (int i = 0; i <= 100; i++) {
            float angle = FantasyBossChests.lidAngle(i / 100f);
            assertTrue(angle >= previous);
            assertTrue(angle <= Math.toRadians(100) + .00001);
            previous = angle;
        }
    }
}
