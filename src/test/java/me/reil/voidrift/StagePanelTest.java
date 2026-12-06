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
    public void seamlessRowsHaveZeroNativeWidthAndTheHeaderHasOnlyItsAnchorWidth() {
        assertEquals(6, PanelHud.advance('А'));
        assertEquals(155, PanelHud.advance(0xe461));
        for (String text :
                Arrays.asList(
                        "Доберитесь до причала.",
                        "Следуйте за указателем.",
                        "§aПрогресс: 0/1",
                        "§7Осталось 11:08",
                        "")) assertEquals(text, 0, PanelHud.width(PanelHud.row(text, 0xe461, 0)));
        assertEquals(8, PanelHud.width(PanelHud.row("§6§lЧёрный прилив", 0xe460, 8)));
        assertEquals(-1023, PanelHud.width(PanelHud.space(-1023)));
        assertEquals(1023, PanelHud.width(PanelHud.space(1023)));
    }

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
            when(plugin.getConfig().getBoolean("display.stage-panel.auto-height", true))
                    .thenReturn(true);
            Player player = mock(Player.class);
            UUID id = UUID.randomUUID();
            when(player.getUniqueId()).thenReturn(id);
            Scoreboard board = mock(Scoreboard.class, RETURNS_DEEP_STUBS);
            org.bukkit.scoreboard.Objective objective =
                    mock(org.bukkit.scoreboard.Objective.class, RETURNS_DEEP_STUBS);
            java.util.concurrent.atomic.AtomicReference<org.bukkit.scoreboard.DisplaySlot> slot =
                    new java.util.concurrent.atomic.AtomicReference<>();
            when(objective.getDisplaySlot()).thenAnswer(call -> slot.get());
            doAnswer(
                            call -> {
                                slot.set(call.getArgument(0));
                                return null;
                            })
                    .when(objective)
                    .setDisplaySlot(any());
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
            verify(board.getTeam("vrhint_3"), times(2)).setPrefix(contains("Идите к маяку"));
            when(plugin.getObjectiveTracker().getCurrentScenarioMessages(event, id))
                    .thenReturn(
                            Arrays.asList(
                                    "Первая задача",
                                    String.join(
                                            " ", Collections.nCopies(24, "Необязательная цель"))));
            update.invoke(display);
            when(plugin.getObjectiveTracker().getCurrentScenarioMessages(event, id))
                    .thenReturn(Collections.singletonList("Снова короткий текст"));
            update.invoke(display);
            verify(board, times(1)).registerNewObjective(eq("voidrift"), eq("dummy"), anyString());
            verify(objective, never()).unregister();
            verify(objective, times(1)).setDisplaySlot(org.bukkit.scoreboard.DisplaySlot.SIDEBAR);
            verify(board, atLeastOnce()).resetScores(endsWith("§r§0"));
            verify(player, never()).openBook(any());
            display.stop();
            verify(board.getTeam("vrhint_3")).unregister();
        }
    }

    @Test
    public void parchmentInkPreservesTextAndNativeLayoutWidth() {
        String original = "§fТекущий этап §a0/1 §6§lНазвание";
        String ink = me.reil.voidrift.display.PanelHud.paperText(original);
        assertEquals(
                org.bukkit.ChatColor.stripColor(original), org.bukkit.ChatColor.stripColor(ink));
        assertEquals(
                me.reil.voidrift.display.PanelHud.width(original),
                me.reil.voidrift.display.PanelHud.width(ink));
        assertEquals(
                0,
                me.reil.voidrift.display.PanelHud.width(
                        me.reil.voidrift.display.PanelHud.row(ink, 0xe461, 0)));
    }

    @Test
    public void secondaryTaskDoesNotSplitThePrimaryTaskAndEveryLineFits() {
        List<List<String>> pages =
                StagePanel.pages(
                        Arrays.asList(
                                "Первое действие\nВторое действие\nТретье действие",
                                "Необязательная тайна\n"
                                        + "Откройте найденную книгу\n"
                                        + "Ищите спрятанное имя"),
                        4);
        assertEquals(2, pages.size());
        assertEquals("Первое действие", pages.get(0).get(0));
        assertEquals("Необязательная тайна", pages.get(1).get(0));
        for (List<String> page : pages)
            for (String line : page) assertTrue(PanelHud.width(line) <= 132);
        assertEquals(1, StagePanel.pages(Collections.emptyList(), 6).size());
    }

    @Test
    public void pageIndicatorStaysVisibleInsideTheNarrowHeader() {
        String caption =
                PanelHud.caption("Очень длинное название события с необязательным заданием", 1, 3);
        assertTrue(org.bukkit.ChatColor.stripColor(caption).endsWith("2/3"));
        assertTrue(PanelHud.width(caption) <= 132);
        assertFalse(PanelHud.caption("Событие", 0, 1).contains("1/1"));
    }

    @Test
    public void automaticHeightUsesSpaceBeforeSplittingAndAllLayoutsFitFifteenRows() {
        List<String> text =
                Collections.singletonList(
                        String.join("\n", Collections.nCopies(10, "Строка задания")));
        assertEquals(1, StagePanel.pages(text, StagePanel.capacity(2, true, true)).size());
        List<List<String>> packedTasks =
                StagePanel.pages(
                        Arrays.asList(
                                "Первая задача",
                                "Вторая задача",
                                String.join("\n", Collections.nCopies(8, "Строка задания"))),
                        10);
        assertEquals(1, packedTasks.size());
        assertEquals(10, packedTasks.get(0).size());
        for (boolean seamless : new boolean[] {false, true})
            for (boolean lives : new boolean[] {false, true})
                for (int progress = 0; progress <= 2; progress++) {
                    int capacity = StagePanel.capacity(progress, lives, seamless);
                    List<String> counters =
                            new ArrayList<>(Collections.nCopies(progress, "Прогресс: 0/1"));
                    List<List<String>> pages =
                            StagePanel.pages(
                                    Collections.singletonList(
                                            String.join(
                                                    "\n",
                                                    Collections.nCopies(
                                                            capacity + 2, "Строка задания"))),
                                    capacity);
                    assertEquals(2, pages.size());
                    for (int page = 0; page < pages.size(); page++)
                        assertEquals(
                                15,
                                StagePanel.rows(
                                                pages,
                                                page,
                                                counters,
                                                "Осталось 12:00",
                                                true,
                                                lives ? 3 : null,
                                                seamless)
                                        .size());
                }
        List<List<String>> shortPage =
                StagePanel.pages(
                        Collections.singletonList("Короткое задание"),
                        StagePanel.capacity(1, true, true));
        assertTrue(
                StagePanel.rows(
                                        shortPage,
                                        0,
                                        Collections.singletonList("0/1"),
                                        "Осталось 12:00",
                                        true,
                                        3,
                                        true)
                                .size()
                        < 15);
    }

    @Test
    public void longPageGetsTimeToReadAndShortPageDoesNotAdvanceOnLongPagesOldTimer() {
        List<String> longPage = Collections.nCopies(10, "Достаточно длинная строка");
        List<String> shortPage = Collections.singletonList("Короткая задача");
        int seconds = StagePanel.readingSeconds(longPage, 12, true);
        assertTrue(seconds >= 20);
        List<List<String>> pages = Arrays.asList(longPage, shortPage);
        assertEquals(0, StagePanel.pageIndex(pages, 12000, 12, true));
        assertEquals(1, StagePanel.pageIndex(pages, seconds * 1000L, 12, true));
        assertEquals(0, StagePanel.pageIndex(pages, (seconds + 12) * 1000L, 12, true));
        assertEquals(12, StagePanel.readingSeconds(longPage, 12, false));
    }
}
