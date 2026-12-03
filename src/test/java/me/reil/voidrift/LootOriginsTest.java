package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.event.*;
import me.reil.voidrift.loot.LootOrigins;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.Test;

import java.util.*;

public class LootOriginsTest {
    private ItemStack item() {
        ItemStack item = mock(ItemStack.class);
        ItemMeta meta = mock(ItemMeta.class);
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        Map<Object, String> values = new HashMap<>();
        when(item.hasItemMeta()).thenReturn(true);
        when(item.getItemMeta()).thenReturn(meta);
        when(item.getAmount()).thenReturn(32);
        when(meta.getPersistentDataContainer()).thenReturn(data);
        doAnswer(
                        c -> {
                            values.put(c.getArgument(0), c.getArgument(2));
                            return null;
                        })
                .when(data)
                .set(any(), eq(PersistentDataType.STRING), anyString());
        when(data.get(any(), eq(PersistentDataType.STRING)))
                .thenAnswer(c -> values.get(c.getArgument(0)));
        return item;
    }

    private ActiveEvent event() {
        return new ActiveEvent(mock(EventDefinition.class));
    }

    @Test
    public void partialPickupsAreFiniteAndRedroppingCannotMintMoreMobLoot() {
        LootOrigins source = new LootOrigins();
        ItemStack item = item();
        ActiveEvent run = event();
        source.mark(item, run);
        assertEquals(16, source.collect(item, run, 16));
        assertEquals(16, source.collect(item, run, 32));
        assertEquals(0, source.collect(item, run, 32));
    }

    @Test
    public void anotherRunCannotUseOldDrops() {
        LootOrigins source = new LootOrigins();
        ItemStack item = item();
        ActiveEvent old = event();
        source.mark(item, old);
        assertEquals(0, source.collect(item, event(), 32));
        assertEquals(32, source.collect(item, old, 32));
    }

    @Test
    public void endingTheEventInvalidatesOutstandingReceipts() {
        LootOrigins source = new LootOrigins();
        ItemStack item = item();
        ActiveEvent run = event();
        source.mark(item, run);
        source.end(run);
        assertEquals(0, source.collect(item, run, 32));
    }
}
