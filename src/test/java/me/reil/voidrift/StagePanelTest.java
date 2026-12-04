package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.display.*;
import me.reil.voidrift.event.ActiveEvent;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.*;

public class StagePanelTest {
    @Test
    public void allInstructionTextSurvivesPaginationAndRowsFitNativeLimits() {
        String text = String.join(" ", Collections.nCopies(100, "Длинная подсказка😀"));
        List<List<String>> pages = StagePanel.pages(Collections.singletonList(text), 9);
        assertTrue(pages.size() > 1);
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            all.append(String.join("", pages.get(i)));
            List<String> rows =
                    StagePanel.rows(
                            pages,
                            i,
                            Arrays.asList("Победить мобов: 1/5", "Найти тайник: 0/1"),
                            "Время: 12:00",
                            true);
            assertTrue(rows.size() <= 15);
            for (String row : rows) assertTrue(row.length() <= 64);
        }
        assertEquals(text.replace(" ", ""), all.toString().replace(" ", ""));
    }

    @Test
    public void textPanelRendersPersistentlyEvenWhenNormalSidebarIsDisabledWithoutOpeningBook()
            throws Exception {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
            Player player = mock(Player.class);
            UUID id = UUID.randomUUID();
            when(player.getUniqueId()).thenReturn(id);
            Scoreboard board = mock(Scoreboard.class, RETURNS_DEEP_STUBS);
            org.bukkit.scoreboard.Objective objective =
                    mock(org.bukkit.scoreboard.Objective.class, RETURNS_DEEP_STUBS);
            when(board.getObjective("voidrift")).thenReturn(null);
            when(board.registerNewObjective(eq("voidrift"), eq("dummy"), anyString()))
                    .thenReturn(objective);
            when(player.getScoreboard()).thenReturn(board);
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.singletonList(player));
            ActiveEvent event = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
            when(event.isParticipant(id)).thenReturn(true);
            when(event.getDefinition().getScenarioDisplay()).thenReturn("PANEL");
            when(event.getDefinition().getDisplayName()).thenReturn("Порт");
            when(plugin.getEventManager().getActiveEvents())
                    .thenReturn(Collections.singletonList(event));
            when(plugin.getObjectiveTracker().getCurrentScenarioMessages(event, id))
                    .thenReturn(Collections.singletonList("Идите к маяку"));
            when(plugin.getObjectiveTracker().getCurrentObjectives(event, id))
                    .thenReturn(Collections.emptyList());
            EventDisplay display = new EventDisplay(plugin);
            java.lang.reflect.Method update = EventDisplay.class.getDeclaredMethod("update");
            update.setAccessible(true);
            update.invoke(display);
            when(board.getObjective("voidrift")).thenReturn(objective);
            update.invoke(display);
            verify(board, times(1)).registerNewObjective(eq("voidrift"), eq("dummy"), anyString());
            verify(board.getTeam("vrhint_2"), times(2)).setPrefix(contains("Идите к маяку"));
            verify(player, never()).openBook(any());
            display.stop();
            verify(board.getTeam("vrhint_2")).unregister();
        }
    }
}
