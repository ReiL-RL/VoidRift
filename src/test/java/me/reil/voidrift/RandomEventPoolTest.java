package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.event.*;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;

import java.io.File;
import java.util.*;

public class RandomEventPoolTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private VoidRiftPlugin plugin;
    private EventManager manager;
    private YamlConfiguration config;
    private MockedStatic<Bukkit> bukkit;

    @Before
    public void setup() {
        plugin = mock(VoidRiftPlugin.class);
        config = new YamlConfiguration();
        config.set("random-events.chance", 1);
        config.set("random-events.min-gap-seconds", 0);
        config.set("random-events.check-seconds", 30);
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        manager = mock(EventManager.class);
        when(manager.getActiveEvents()).thenReturn(Collections.emptyList());
        when(manager.getEventRules()).thenReturn(new YamlConfiguration());
        EventDefinition def = mock(EventDefinition.class);
        when(def.getId()).thenReturn("probe");
        when(def.getSchedule()).thenReturn("RANDOM_POOL");
        when(def.isEnabled()).thenReturn(true);
        when(def.getMinPlayers()).thenReturn(1);
        when(manager.getDefinitions()).thenReturn(Collections.singleton(def));
        when(manager.validateEvent(def)).thenReturn(Collections.emptyList());
        when(manager.startEvent("probe")).thenReturn(true);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.singleton(mock(Player.class)));
    }

    @After
    public void close() {
        bukkit.close();
    }

    @Test
    public void zeroChanceCanHaveNoEventsAndDoesNotReserveState() {
        config.set("random-events.chance", 0);
        RandomEventPool pool = new RandomEventPool(plugin);
        long now = System.currentTimeMillis();
        for (int i = 0; i < 100; i++) pool.tick(manager, now + i * 60000L, 3);
        verify(manager, never()).startEvent(anyString());
        assertFalse(new File(temp.getRoot(), "random-state.yml").exists());
    }

    @Test
    public void dailyCapSurvivesSchedulerRecreation() {
        config.set("random-events.max-per-day", 1);
        long now = System.currentTimeMillis();
        new RandomEventPool(plugin).tick(manager, now, 3);
        new RandomEventPool(plugin).tick(manager, now + 60000, 3);
        verify(manager, times(1)).startEvent("probe");
        YamlConfiguration state =
                YamlConfiguration.loadConfiguration(new File(temp.getRoot(), "random-state.yml"));
        assertEquals(1, state.getInt("count"));
        assertEquals(now, state.getLong("events.probe"));
    }

    @Test
    public void perEventCooldownSurvivesRestartWithoutDailyCap() {
        long now = System.currentTimeMillis();
        new RandomEventPool(plugin).tick(manager, now, 3);
        new RandomEventPool(plugin).tick(manager, now + 60000, 3);
        verify(manager, times(1)).startEvent("probe");
        new RandomEventPool(plugin).tick(manager, now + 3601000, 3);
        verify(manager, times(2)).startEvent("probe");
    }
}
