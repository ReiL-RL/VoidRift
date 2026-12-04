package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.objective.*;
import me.reil.voidrift.puzzle.*;

import org.bukkit.entity.Player;
import org.junit.Test;

import java.util.*;

public class PuzzleManagerTest {
    @Test
    public void journalHintIsOnlyDiscoveredForAnActivePuzzleAndIsNotPrintedToChat() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        ActiveEvent active = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
        when(active.isParticipant(id)).thenReturn(true);
        when(active.getDefinition().getId()).thenReturn("city");
        when(active.getDefinition().getHintDisplay()).thenReturn("JOURNAL");
        Map<String, Object> data = spec();
        data.put("hint", "Найди маяк");
        when(active.getDefinition().getPuzzles())
                .thenReturn(PuzzleSpec.readAll(Collections.singletonMap("gate", data)));
        when(plugin.getEventManager().getActiveEvents())
                .thenReturn(Collections.singletonList(active));
        when(plugin.getObjectiveTracker().getCurrentObjectives(active, id))
                .thenReturn(
                        Collections.singletonList(
                                new Objective(ObjectiveType.CUSTOM, 1, "answer:gate")));
        when(plugin.getJournal()
                        .discover(
                                eq(active), eq(player), eq("puzzle_gate"), anyString(), anyList()))
                .thenReturn(true);
        new PuzzleManager(plugin).show(player, "gate", true);
        verify(plugin.getJournal()).open(player, "city", "puzzle_gate", 1);
        verify(player, never()).sendMessage(anyString());
    }

    private Map<String, Object> spec() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("question", "Какой код?");
        value.put("answers", Arrays.asList("1739", "Ёлка"));
        value.put("cooldown-seconds", 5);
        return value;
    }

    @Test
    public void normalizationAndInvalidDefinitionsAreChecked() {
        PuzzleSpec puzzle =
                PuzzleSpec.readAll(Collections.singletonMap("gate", spec())).get("gate");
        assertTrue(puzzle.accepts("  ЕЛКА  "));
        assertTrue(puzzle.accepts("１７３９"));
        assertFalse(puzzle.accepts("9371"));
        Map<String, Object> bad = spec();
        bad.put("cooldown-seconds", 0);
        try {
            PuzzleSpec.readAll(Collections.singletonMap("gate", bad));
            fail();
        } catch (IllegalArgumentException expected) {
        }
        bad = spec();
        bad.put("answers", Collections.emptyList());
        try {
            PuzzleSpec.readAll(Collections.singletonMap("gate", bad));
            fail();
        } catch (IllegalArgumentException expected) {
        }
        try {
            new Objective(ObjectiveType.CUSTOM, 2, "answer:gate");
            fail();
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void onlyActiveParticipantAnswersAdvanceAndWrongAnswersHaveCooldown() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        Player player = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        ActiveEvent event = mock(ActiveEvent.class, RETURNS_DEEP_STUBS);
        when(event.getDefinition().getId()).thenReturn("event");
        when(event.getStartedAt()).thenReturn(123L);
        when(event.getDefinition().getPuzzles())
                .thenReturn(PuzzleSpec.readAll(Collections.singletonMap("gate", spec())));
        when(plugin.getEventManager().getActiveEvents())
                .thenReturn(Collections.singletonList(event));
        when(plugin.getObjectiveTracker().getCurrentObjectives(event, id))
                .thenReturn(
                        Collections.singletonList(
                                new Objective(ObjectiveType.CUSTOM, 1, "answer:gate")));
        PuzzleManager manager = new PuzzleManager(plugin);
        assertFalse(manager.submit(player, "gate", "1739", 1000));
        when(event.isParticipant(id)).thenReturn(true);
        assertEquals(Collections.singletonList("gate"), manager.activeIds(player));
        assertFalse(manager.submit(player, "gate", "wrong", 1000));
        assertFalse(manager.submit(player, "gate", "1739", 1500));
        verify(plugin.getObjectiveTracker(), never()).onCustom(anyString(), any(), anyString());
        assertTrue(manager.submit(player, "gate", "1739", 6000));
        verify(plugin.getObjectiveTracker()).onCustom("event", id, "answer:gate");
        when(plugin.getObjectiveTracker().getCurrentObjectives(event, id))
                .thenReturn(Collections.emptyList());
        assertFalse(manager.submit(player, "gate", "1739", 12000));
        verify(plugin.getObjectiveTracker(), times(1)).onCustom("event", id, "answer:gate");
    }
}
