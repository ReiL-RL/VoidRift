package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.command.EventAdminCommand;
import me.reil.voidrift.event.*;

import org.junit.Test;

import java.util.*;

public class ObjectiveValidationTest {
    @Test
    public void chainAndGraphDoNotProduceFalseMissingObjectivesWarning() throws Exception {
        EventAdminCommand command = new EventAdminCommand(mock(VoidRiftPlugin.class));
        java.lang.reflect.Method method =
                EventAdminCommand.class.getDeclaredMethod(
                        "validateObjectives", EventDefinition.class);
        method.setAccessible(true);
        EventDefinition def = mock(EventDefinition.class);
        when(def.getObjectives()).thenReturn(Collections.emptyList());
        when(def.getType()).thenReturn(EventType.CUSTOM);
        assertTrue(((List<?>) method.invoke(command, def)).contains("no objectives configured"));
        when(def.hasQuestChain()).thenReturn(true);
        assertTrue(((List<?>) method.invoke(command, def)).isEmpty());
        when(def.hasQuestChain()).thenReturn(false);
        when(def.getGraph()).thenReturn(mock(me.reil.voidrift.graph.ScenarioGraph.class));
        assertTrue(((List<?>) method.invoke(command, def)).isEmpty());
    }
}
