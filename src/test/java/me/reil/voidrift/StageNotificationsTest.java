package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.display.StageNotifications;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.event.EventDefinition;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.*;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.*;

public class StageNotificationsTest {
    @Test
    public void choicesSeparatelyControlTitleAndSoundAndSupersededTitlesAreCancelled() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class);
        YamlConfiguration config = new YamlConfiguration();
        when(plugin.getConfig()).thenReturn(config);
        UUID id = UUID.randomUUID();
        Player player = mock(Player.class);
        when(player.isOnline()).thenReturn(true);
        when(player.getLocation()).thenReturn(mock(Location.class));
        ActiveEvent event = mock(ActiveEvent.class);
        EventDefinition def = mock(EventDefinition.class);
        when(event.getDefinition()).thenReturn(def);
        when(def.getId()).thenReturn("probe");
        when(event.isParticipant(id)).thenReturn(true);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        List<Runnable> tasks = new ArrayList<>();
        List<BukkitTask> handles = new ArrayList<>();
        when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), anyLong()))
                .thenAnswer(
                        call -> {
                            tasks.add(call.getArgument(1));
                            BukkitTask handle = mock(BukkitTask.class);
                            handles.add(handle);
                            return handle;
                        });
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
            StageNotifications notifications = new StageNotifications(plugin);
            for (String mode : Arrays.asList("NONE", "TITLE", "SOUND", "BOTH", "DEFAULT")) {
                clearInvocations(player);
                when(def.getStageNotification()).thenReturn(mode);
                config.set("display.stage-notifications.mode", "SOUND");
                notifications.show(event, id, true, "&bНайдите маяк", 1);
                boolean title = mode.equals("TITLE") || mode.equals("BOTH");
                boolean sound =
                        mode.equals("SOUND") || mode.equals("BOTH") || mode.equals("DEFAULT");
                verify(player, times(title ? 1 : 0))
                        .sendTitle(anyString(), anyString(), anyInt(), anyInt(), anyInt());
                verify(player, times(sound ? 1 : 0))
                        .playSound(
                                any(Location.class),
                                eq(Sound.BLOCK_NOTE_BLOCK_CHIME),
                                anyFloat(),
                                anyFloat());
            }
            clearInvocations(player);
            when(def.getStageNotification()).thenReturn("BOTH");
            notifications.show(event, id, true, "Откройте тайник", 1);
            Runnable stale = tasks.get(tasks.size() - 1);
            BukkitTask old = handles.get(handles.size() - 1);
            notifications.show(event, id, true, "Найдите капитана", 1);
            verify(old).cancel();
            stale.run();
            verify(player, never())
                    .sendTitle(
                            eq("§6Новое задание"),
                            eq("§fОткройте тайник"),
                            anyInt(),
                            anyInt(),
                            anyInt());
            tasks.get(tasks.size() - 1).run();
            verify(player)
                    .sendTitle(
                            eq("§6Новое задание"), eq("§fНайдите капитана"), eq(2), eq(16), eq(2));
            notifications.show(event, id, true, "Следующий этап", 1);
            Runnable stopped = tasks.get(tasks.size() - 1);
            notifications.clear("probe");
            clearInvocations(player);
            stopped.run();
            verifyNoInteractions(player);
        }
    }

    @Test
    public void longTaskNameRemainsAPlainShortSingleLine() {
        String text =
                StageNotifications.shortTask(
                        "&aНайдите\nмаяк " + String.join("", Collections.nCopies(60, "я")));
        assertTrue(text.endsWith("…"));
        assertEquals(36, text.codePointCount(0, text.length()));
        assertFalse(text.contains("§"));
        assertFalse(text.contains("\n"));
    }
}
