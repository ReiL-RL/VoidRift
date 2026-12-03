package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.event.*;

import org.bukkit.entity.Player;
import org.junit.Test;

import java.util.*;

public class EventAdmissionTest {
    @Test
    public void reconnectCannotResetEntryLimitsOrLives() {
        EventDefinition d = mock(EventDefinition.class);
        when(d.getDurationSeconds()).thenReturn(600L);
        ActiveEvent event = new ActiveEvent(d);
        Player p = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(p.getUniqueId()).thenReturn(id);
        EventAdmission a = new EventAdmission(ScenarioGraphTest.map("max-entries", 1, "lives", 2));
        assertNull(a.rejection(event, p, event.getStartedAt()));
        event.addParticipant(id);
        event.addParticipant(id);
        assertEquals(1, event.getEntries(id));
        event.removeParticipant(id);
        assertNotNull(a.rejection(event, p, event.getStartedAt()));
        event.recordDeath(id);
        event.recordDeath(id);
        assertEquals(2, event.getDeaths(id));
        a = new EventAdmission(ScenarioGraphTest.map("lives", 2));
        assertNotNull(a.rejection(event, p, event.getStartedAt()));
    }

    @Test
    public void permissionAndJoinWindowApplyBeforeEntry() {
        EventDefinition d = mock(EventDefinition.class);
        ActiveEvent event = new ActiveEvent(d);
        Player p = mock(Player.class);
        when(p.getUniqueId()).thenReturn(UUID.randomUUID());
        EventAdmission a =
                new EventAdmission(
                        ScenarioGraphTest.map(
                                "join-window-seconds",
                                10,
                                "conditions",
                                ScenarioGraphTest.map(
                                        "fact",
                                        "permission",
                                        "key",
                                        "event.access",
                                        "compare",
                                        "EQ",
                                        "value",
                                        true)));
        assertNotNull(a.rejection(event, p, event.getStartedAt()));
        when(p.hasPermission("event.access")).thenReturn(true);
        assertNull(a.rejection(event, p, event.getStartedAt() + 9999));
        assertNotNull(a.rejection(event, p, event.getStartedAt() + 11000));
    }

    @Test
    public void invalidRulesAreRejectedAndChanceCannotBeRerolledByAutoJoin() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new EventAdmission(ScenarioGraphTest.map("lives", 1.5)));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new EventAdmission(
                                ScenarioGraphTest.map(
                                        "conditions",
                                        ScenarioGraphTest.map(
                                                "fact",
                                                "variable",
                                                "key",
                                                "quest.x",
                                                "value",
                                                1))));
        EventDefinition d = mock(EventDefinition.class);
        ActiveEvent e = new ActiveEvent(d);
        Player p = mock(Player.class);
        when(p.getUniqueId()).thenReturn(UUID.randomUUID());
        EventAdmission a =
                new EventAdmission(
                        ScenarioGraphTest.map(
                                "conditions",
                                ScenarioGraphTest.map("fact", "chance", "value", 50)));
        String result = a.rejection(e, p, e.getStartedAt());
        for (int i = 0; i < 100; i++) assertEquals(result, a.rejection(e, p, e.getStartedAt() + i));
    }
}
