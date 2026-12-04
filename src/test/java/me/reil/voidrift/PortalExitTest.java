package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.portal.*;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;

import java.nio.file.Files;
import java.util.UUID;

public class PortalExitTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void commandJoinedParticipantCanExitButOutsiderAndLockedExitCannot() throws Exception {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
            when(plugin.getDataFolder()).thenReturn(temp.getRoot());
            Files.write(
                    temp.getRoot().toPath().resolve("portals.yml"),
                    "portals: {}\n".getBytes("UTF-8"));
            World world = mock(World.class);
            when(world.getName()).thenReturn("test");
            Location at = new Location(world, 10, 64, 10);
            Location destination = new Location(world, 50, 64, 50);
            PortalManager manager = new PortalManager(plugin, plugin.getEventsConfig());
            manager.createPortal("event", "exit", me.reil.voidrift.portal.PortalType.EXIT);
            manager.setPortalLocation("event", "exit", at);
            manager.setPortalDestination("event", "exit", destination);
            // Avoid unrelated visual setup: activate the event without spawning the locked exit.
            manager.buildPortal("event", false);
            Player player = mock(Player.class);
            UUID id = UUID.randomUUID();
            when(player.getUniqueId()).thenReturn(id);
            when(player.getLocation()).thenReturn(at);
            when(player.getWorld()).thenReturn(world);
            when(player.teleport(destination)).thenReturn(true);
            assertFalse(manager.handlePlayerMove(player));
            when(plugin.getEventManager().getActiveEvent("event").isParticipant(id))
                    .thenReturn(true);
            assertTrue(manager.handlePlayerMove(player));
            verify(player, never()).teleport(any(Location.class));
            // A different participant avoids the intentional two-second cooldown.
            Player ready = mock(Player.class);
            UUID readyId = UUID.randomUUID();
            when(ready.getUniqueId()).thenReturn(readyId);
            when(ready.getLocation()).thenReturn(at);
            when(ready.getWorld()).thenReturn(world);
            when(ready.teleport(destination)).thenReturn(true);
            when(plugin.getEventManager().getActiveEvent("event").isParticipant(readyId))
                    .thenReturn(true);
            manager.openExitPortals("event");
            assertTrue(manager.handlePlayerMove(ready));
            verify(ready).teleport(destination);
            verify(plugin.getEventManager()).leaveEvent(ready, "event");
        }
    }
}
