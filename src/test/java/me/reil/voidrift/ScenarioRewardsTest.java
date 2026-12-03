package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.event.*;
import me.reil.voidrift.graph.*;
import me.reil.voidrift.loot.*;
import me.reil.voidrift.reward.ScenarioRewards;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.*;

public class ScenarioRewardsTest {
    @Test
    public void groupChestNeverRerollsForExistingRecipientsAndAcceptsLateParticipants() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class);
        LootChestManager loot = mock(LootChestManager.class);
        when(plugin.getLootChestManager()).thenReturn(loot);
        when(loot.createScenarioChest(any(), any(), any(), anySet(), anyBoolean()))
                .thenReturn(true);
        EventDefinition def = mock(EventDefinition.class);
        when(def.getId()).thenReturn("demo");
        when(def.getDurationSeconds()).thenReturn(600L);
        when(def.getChestCatalog()).thenReturn(new ChestCatalog(null));
        ActiveEvent event = new ActiveEvent(def);
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        event.addParticipant(first);
        ScenarioGraph graph =
                new ScenarioGraph(
                        ScenarioGraphTest.map(
                                "nodes",
                                Arrays.asList(
                                        ScenarioGraphTest.node("start", "START"),
                                        ScenarioGraphTest.map(
                                                "id",
                                                "reward",
                                                "type",
                                                "REWARD",
                                                "reward",
                                                ScenarioGraphTest.map(
                                                        "delivery",
                                                        "CHEST",
                                                        "recipients",
                                                        "PARTICIPANTS",
                                                        "table",
                                                        Collections.singletonList(
                                                                ScenarioGraphTest.map(
                                                                        "material",
                                                                        "DIAMOND",
                                                                        "amount",
                                                                        1,
                                                                        "weight",
                                                                        1)))),
                                        ScenarioGraphTest.node("win", "SUCCESS")),
                                "edges",
                                Arrays.asList(
                                        ScenarioGraphTest.link("start", "reward"),
                                        ScenarioGraphTest.link("reward", "win"))),
                        Collections.emptyList());
        ScenarioRewards service = new ScenarioRewards(plugin);
        Player p = mock(Player.class);
        when(p.isOnline()).thenReturn(true);
        World world = mock(World.class);
        Location at = new Location(world, 0, 64, 0);
        when(p.getLocation()).thenReturn(at);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(first)).thenReturn(p);
            bukkit.when(() -> Bukkit.getPlayer(second)).thenReturn(p);
            service.grant(event, first, graph.nodes.get("reward"));
            service.grant(event, first, graph.nodes.get("reward"));
            event.addParticipant(second);
            service.grant(event, second, graph.nodes.get("reward"));
            service.grant(event, first, graph.nodes.get("reward"));
        }
        verify(loot)
                .createScenarioChest(
                        eq(event), eq(at), any(), eq(Collections.singleton(first)), eq(true));
        verify(loot)
                .createScenarioChest(
                        eq(event), eq(at), any(), eq(Collections.singleton(second)), eq(true));
        verifyNoMoreInteractions(loot);
    }

    @Test
    public void retainedChestTypesCannotReplaceDirectInventoryItems() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new StepReward(
                                ScenarioGraphTest.map(
                                        "delivery",
                                        "INVENTORY",
                                        "types",
                                        ScenarioGraphTest.map("rare", 1))));
    }
}
