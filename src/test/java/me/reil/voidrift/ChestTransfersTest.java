package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.loot.ChestTransfers;

import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.Test;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public class ChestTransfersTest {
    private ItemStack stack(int amount) {
        ItemStack stack = mock(ItemStack.class);
        when(stack.getType()).thenReturn(Material.DIAMOND);
        when(stack.getAmount()).thenReturn(amount);
        when(stack.clone()).thenReturn(stack);
        when(stack.isSimilar(any(ItemStack.class))).thenReturn(true);
        return stack;
    }

    @Test
    public void rightClickCountsOnlyTheRemovedHalfStack() {
        AtomicReference<ItemStack> current = new AtomicReference<>(stack(32));
        Inventory inventory = mock(Inventory.class);
        when(inventory.getItem(0)).thenAnswer(c -> current.get());
        List<Runnable> tasks = new ArrayList<>();
        List<Integer> amounts = new ArrayList<>();
        ChestTransfers tracker = new ChestTransfers(tasks::add);
        tracker.record(inventory, 0, (item, n) -> amounts.add(n));
        current.set(stack(16));
        tasks.forEach(Runnable::run);
        assertEquals(Collections.singletonList(16), amounts);
    }

    @Test
    public void failedShiftTransferDoesNotGiveProgress() {
        ItemStack unchanged = stack(32);
        Inventory inventory = mock(Inventory.class);
        when(inventory.getItem(0)).thenReturn(unchanged);
        List<Runnable> tasks = new ArrayList<>();
        List<Integer> amounts = new ArrayList<>();
        ChestTransfers tracker = new ChestTransfers(tasks::add);
        tracker.record(inventory, 0, (item, n) -> amounts.add(n));
        tasks.forEach(Runnable::run);
        assertTrue(amounts.isEmpty());
    }

    @Test
    public void consecutivePlayersDoNotCountTheSameItemsTwice() {
        AtomicReference<ItemStack> current = new AtomicReference<>(stack(32));
        Inventory inventory = mock(Inventory.class);
        when(inventory.getItem(0)).thenAnswer(c -> current.get());
        List<Runnable> tasks = new ArrayList<>();
        List<Integer> first = new ArrayList<>(), second = new ArrayList<>();
        ChestTransfers tracker = new ChestTransfers(tasks::add);
        tracker.record(inventory, 0, (item, n) -> first.add(n));
        current.set(stack(16));
        tracker.record(inventory, 0, (item, n) -> second.add(n));
        current.set(null);
        tasks.forEach(Runnable::run);
        assertEquals(Collections.singletonList(16), first);
        assertEquals(Collections.singletonList(16), second);
    }
}
