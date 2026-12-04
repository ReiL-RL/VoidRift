package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.arena.ArenaDefinition;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.navigation.EventNavigation;
import me.reil.voidrift.objective.*;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.*;

public class EventNavigationTest {
    @Test
    public void hudNeedsNoInventorySlotAndIsRemovedWhenTheEventEnds() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
            when(plugin.getName()).thenReturn("VoidRift");
            World world = mock(World.class);
            when(world.getName()).thenReturn("world");
            Player player = mock(Player.class, RETURNS_DEEP_STUBS);
            UUID id = UUID.randomUUID();
            when(player.getUniqueId()).thenReturn(id);
            when(player.getWorld()).thenReturn(world);
            when(player.getLocation()).thenReturn(new Location(world, 0, 64, 0));
            when(player.isOnline()).thenReturn(true);
            bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
            bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.singletonList(player));
            List<Runnable> tasks = new ArrayList<>();
            when(Bukkit.getScheduler()
                            .runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong()))
                    .thenAnswer(
                            call -> {
                                tasks.add(call.getArgument(1));
                                return mock(org.bukkit.scheduler.BukkitTask.class);
                            });
            org.bukkit.boss.BossBar bar = mock(org.bukkit.boss.BossBar.class);
            bukkit.when(
                            () ->
                                    Bukkit.createBossBar(
                                            anyString(),
                                            eq(org.bukkit.boss.BarColor.WHITE),
                                            eq(org.bukkit.boss.BarStyle.SOLID)))
                    .thenReturn(bar);
            ActiveEvent active = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
            when(active.getDefinition().getId()).thenReturn("event");
            when(active.getDefinition().getNavigationMode()).thenReturn("HUD");
            when(active.isParticipant(id)).thenReturn(true);
            when(plugin.getEventManager().getActiveEvents())
                    .thenReturn(Collections.singletonList(active));
            when(plugin.getObjectiveTracker().getCurrentObjectives(active, id))
                    .thenReturn(
                            Collections.singletonList(
                                    new Objective(
                                            ObjectiveType.REACH_LOCATION, 1, "world,10,64,0,3")));
            EventNavigation navigation = new EventNavigation(plugin);
            navigation.tick();
            tasks.get(1).run();
            verify(bar).addPlayer(player);
            verify(player.getInventory(), never()).setItem(anyInt(), any());
            when(plugin.getEventManager().getActiveEvents()).thenReturn(Collections.emptyList());
            navigation.tick();
            verify(bar).removeAll();
            navigation.close();
        }
    }

    @Test
    public void naturalSpawnRestrictionHonoursRegionFlagAndSpawnReason() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
            when(plugin.getName()).thenReturn("VoidRift");
            EventNavigation navigation = new EventNavigation(plugin);
            ActiveEvent active = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
            when(plugin.getEventManager().getActiveEvents())
                    .thenReturn(Collections.singletonList(active));
            when(active.getDefinition().getArenaId()).thenReturn("arena");
            when(active.getDefinition().isBlockNaturalSpawns()).thenReturn(true);
            ArenaDefinition arena = mock(ArenaDefinition.class);
            when(plugin.getArenaManager().getArena("arena")).thenReturn(arena);
            when(arena.isInside(any())).thenReturn(true);
            CreatureSpawnEvent event = mock(CreatureSpawnEvent.class);
            when(event.getSpawnReason()).thenReturn(CreatureSpawnEvent.SpawnReason.NATURAL);
            navigation.spawn(event);
            verify(event).setCancelled(true);
            clearInvocations(event);
            when(event.getSpawnReason()).thenReturn(CreatureSpawnEvent.SpawnReason.CUSTOM);
            navigation.spawn(event);
            verify(event, never()).setCancelled(anyBoolean());
            when(event.getSpawnReason()).thenReturn(CreatureSpawnEvent.SpawnReason.NATURAL);
            when(arena.isInside(any())).thenReturn(false);
            navigation.spawn(event);
            verify(event, never()).setCancelled(anyBoolean());
            when(arena.isInside(any())).thenReturn(true);
            when(active.getDefinition().isBlockNaturalSpawns()).thenReturn(false);
            navigation.spawn(event);
            verify(event, never()).setCancelled(anyBoolean());
        }
    }

    @Test
    public void compassTracksStageChangeAndCleanupPreservesPersonalItem() throws Exception {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
            when(plugin.getName()).thenReturn("VoidRift");
            EventNavigation navigation = new EventNavigation(plugin);
            Player player = mock(Player.class, RETURNS_DEEP_STUBS);
            UUID id = UUID.randomUUID();
            when(player.getUniqueId()).thenReturn(id);
            World world = mock(World.class);
            when(world.getName()).thenReturn("test");
            bukkit.when(() -> Bukkit.getWorld("test")).thenReturn(world);
            when(player.getLocation()).thenReturn(new Location(world, 0, 64, 0));
            ActiveEvent event = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
            when(event.getDefinition().getId()).thenReturn("event");
            when(plugin.getObjectiveTracker().getCurrentObjectives(event, id))
                    .thenReturn(
                            Collections.singletonList(
                                    new Objective(
                                            ObjectiveType.REACH_LOCATION, 1, "test,10,64,20,3")));
            java.lang.reflect.Method target =
                    EventNavigation.class.getDeclaredMethod(
                            "target", ActiveEvent.class, Player.class);
            target.setAccessible(true);
            assertEquals(10, ((Location) target.invoke(navigation, event, player)).getX(), 0);
            when(plugin.getObjectiveTracker().getCurrentObjectives(event, id))
                    .thenReturn(
                            Collections.singletonList(
                                    new Objective(
                                            ObjectiveType.REACH_LOCATION, 1, "test,30,64,40,3")));
            assertEquals(30, ((Location) target.invoke(navigation, event, player)).getX(), 0);
            when(plugin.getObjectiveTracker().getCurrentObjectives(event, id))
                    .thenReturn(
                            Collections.singletonList(
                                    new Objective(ObjectiveType.CUSTOM, 1, "book:journal")));
            when(plugin.getLootChestManager().navigationBookChests("event", id, "journal"))
                    .thenReturn(Collections.singletonList(new Location(world, 55, 64, 10)));
            assertEquals(55, ((Location) target.invoke(navigation, event, player)).getX(), 0);
            when(plugin.getObjectiveTracker().getCurrentObjectives(event, id))
                    .thenReturn(
                            Arrays.asList(
                                    new Objective(ObjectiveType.CUSTOM, 1, "book:journal"),
                                    new Objective(ObjectiveType.CUSTOM, 1, "book:nearby")));
            when(plugin.getLootChestManager().navigationBookChests("event", id, "nearby"))
                    .thenReturn(Collections.singletonList(new Location(world, 5, 64, 0)));
            assertEquals(5, ((Location) target.invoke(navigation, event, player)).getX(), 0);
            ItemStack personal = mock(ItemStack.class);
            ItemStack temporary = mock(ItemStack.class, RETURNS_DEEP_STUBS);
            when(temporary.hasItemMeta()).thenReturn(true);
            when(temporary
                            .getItemMeta()
                            .getPersistentDataContainer()
                            .has(
                                    new NamespacedKey(plugin, "event_compass"),
                                    PersistentDataType.STRING))
                    .thenReturn(true);
            when(player.getInventory().getSize()).thenReturn(2);
            when(player.getInventory().getItem(0)).thenReturn(personal);
            when(player.getInventory().getItem(1)).thenReturn(temporary);
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.singletonList(player));
            navigation.tick();
            verify(player.getInventory()).setItem(1, null);
            verify(player.getInventory(), never()).setItem(eq(0), any());
            verify(player, never()).setCompassTarget(any());
        }
    }
}
