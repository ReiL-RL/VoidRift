package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.arena.ArenaDefinition;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.portal.*;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;

import java.nio.file.Files;
import java.util.*;

public class EventReturnTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    MockedStatic<Bukkit> bukkit;
    VoidRiftPlugin plugin;
    PortalManager manager;
    ActiveEvent event;
    World arenaWorld, lobby;
    Location inside, spawn, home;

    @Before
    public void setup() throws Exception {
        bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS);
        plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getName()).thenReturn("VoidRift");
        org.bukkit.plugin.PluginManager plugins = Bukkit.getPluginManager();
        when(plugins.getPlugin("Essentials")).thenReturn(null);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        Files.write(
                temp.getRoot().toPath().resolve("portals.yml"), "portals: {}\n".getBytes("UTF-8"));
        arenaWorld = mock(World.class);
        lobby = mock(World.class);
        when(arenaWorld.getName()).thenReturn("arena");
        when(lobby.getName()).thenReturn("lobby");
        bukkit.when(() -> Bukkit.getWorld("lobby")).thenReturn(lobby);
        bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(arenaWorld);
        inside = new Location(arenaWorld, 10, 64, 10);
        spawn = new Location(lobby, 0, 70, 0);
        home = new Location(lobby, 100, 70, 100);
        when(lobby.getSpawnLocation()).thenReturn(spawn);
        bukkit.when(Bukkit::getWorlds).thenReturn(Collections.singletonList(lobby));
        ArenaDefinition arena = mock(ArenaDefinition.class);
        when(arena.isInside(any()))
                .thenAnswer(
                        call -> {
                            Location at = call.getArgument(0);
                            return at != null && at.getWorld() == arenaWorld;
                        });
        when(plugin.getArenaManager().getArena("arena")).thenReturn(arena);
        event = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
        when(event.getDefinition().getId()).thenReturn("event");
        when(event.getDefinition().getArenaId()).thenReturn("arena");
        when(event.getDefinition().getReturnMode()).thenReturn("ORIGIN");
        manager = new PortalManager(plugin, plugin.getEventsConfig());
        manager.createPortal("event", "exit", me.reil.voidrift.portal.PortalType.EXIT);
        manager.setPortalLocation("event", "exit", inside);
        manager.setPortalDestination("event", "exit", spawn);
    }

    @After
    public void close() {
        manager.shutdown();
        bukkit.close();
    }

    private Player player(Location at, boolean online, boolean dead) {
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        when(player.getLocation()).thenReturn(at);
        when(player.isOnline()).thenReturn(online);
        when(player.isDead()).thenReturn(dead);
        when(player.teleport(any(Location.class))).thenReturn(true);
        if (online) bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        return player;
    }

    @Test
    public void commandJoinedPlayersReturnButAlreadyDepartedPlayersAreNotMoved() {
        Player waiting = player(inside, true, false), left = player(home, true, false);
        doReturn(new HashSet<>(Arrays.asList(waiting.getUniqueId(), left.getUniqueId())))
                .when(event)
                .getParticipants();
        manager.returnEventPlayers(event);
        verify(waiting).teleport(spawn);
        verify(left, never()).teleport(any(Location.class));
    }

    @Test
    public void savedEntryReturnsHomeAndGlobalEventsNeverEvacuatePlayers() {
        Player waiting = player(home, true, false);
        manager.rememberJoin(event, waiting);
        when(waiting.getLocation()).thenReturn(inside);
        doReturn(Collections.singleton(waiting.getUniqueId())).when(event).getParticipants();
        manager.returnEventPlayers(event);
        verify(waiting).teleport(home);
        clearInvocations(waiting);
        when(waiting.getLocation()).thenReturn(home);
        manager.rememberJoin(event, waiting);
        when(waiting.getLocation()).thenReturn(inside);
        when(event.getDefinition().getReturnMode()).thenReturn("SPAWN");
        manager.returnEventPlayers(event);
        verify(waiting).teleport(spawn);
        clearInvocations(waiting);
        when(event.getDefinition().isGlobal()).thenReturn(true);
        manager.returnEventPlayers(event);
        verify(waiting, never()).teleport(any(Location.class));
    }

    @Test
    public void offlineDeadAndCancelledTeleportsRemainPendingAcrossRestart() {
        Player offline = player(inside, false, false), dead = player(inside, true, true);
        doReturn(new HashSet<>(Arrays.asList(offline.getUniqueId(), dead.getUniqueId())))
                .when(event)
                .getParticipants();
        manager.returnEventPlayers(event);
        verify(dead, never()).teleport(any(Location.class));
        manager.shutdown();
        EventReturnQueue queue = new EventReturnQueue(plugin);
        assertTrue(queue.hasPending(offline.getUniqueId()));
        assertTrue(queue.hasPending(dead.getUniqueId()));
        when(offline.isOnline()).thenReturn(true);
        when(offline.teleport(any(Location.class))).thenReturn(false);
        queue.attempt(offline);
        assertTrue(queue.hasPending(offline.getUniqueId()));
        when(offline.teleport(any(Location.class))).thenReturn(true);
        queue.attempt(offline);
        assertFalse(queue.hasPending(offline.getUniqueId()));
        PlayerRespawnEvent respawn = mock(PlayerRespawnEvent.class);
        when(respawn.getPlayer()).thenReturn(dead);
        queue.respawn(respawn);
        verify(respawn).setRespawnLocation(spawn);
        when(dead.isDead()).thenReturn(false);
        queue.attempt(dead);
        verify(dead).teleport(spawn);
        assertFalse(queue.hasPending(dead.getUniqueId()));
        queue.close();
    }
}
