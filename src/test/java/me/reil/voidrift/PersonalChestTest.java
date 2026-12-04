package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.loot.LootChestManager;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.junit.*;
import org.mockito.*;

import java.lang.reflect.*;
import java.util.*;

public class PersonalChestTest {
    private MockedStatic<Bukkit> bukkit;
    private LootChestManager manager;
    private VoidRiftPlugin plugin;
    private Object record;
    private Player first, second, outsider;
    private Location at;
    private World world;
    private final List<Inventory> created = new ArrayList<>();

    @Before
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void setup() throws Exception {
        plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getName()).thenReturn("VoidRift");
        when(plugin.getEventManager().getActiveEvent("probe")).thenReturn(null);
        bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS);
        bukkit.when(() -> Bukkit.createInventory(isNull(), eq(54), anyString()))
                .thenAnswer(
                        call -> {
                            Inventory inventory = mock(Inventory.class);
                            when(inventory.addItem(any(ItemStack.class)))
                                    .thenReturn(new java.util.HashMap<>());
                            created.add(inventory);
                            return inventory;
                        });
        manager = new LootChestManager(plugin);
        first = player();
        second = player();
        outsider = player();
        world = mock(World.class);
        at = new Location(world, 5, 64, 5);
        Class<?> type = Class.forName("me.reil.voidrift.loot.LootChestManager$ChestType");
        Class<?> chest = Class.forName("me.reil.voidrift.loot.LootChestManager$ActiveLootChest");
        Constructor<?> ctor = chest.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        record =
                ctor.newInstance(
                        "probe",
                        at,
                        Material.AIR,
                        Enum.valueOf((Class) type, "BOSS"),
                        "FLAME",
                        true);
        set(record, "personal", true);
        set(
                record,
                "eligible",
                new HashSet<>(Arrays.asList(first.getUniqueId(), second.getUniqueId())));
        ItemStack item = mock(ItemStack.class);
        when(item.clone()).thenAnswer(call -> mock(ItemStack.class));
        set(record, "lootItems", Collections.singletonList(item));
        Field field = LootChestManager.class.getDeclaredField("activeChests");
        field.setAccessible(true);
        ((List) field.get(manager)).add(record);
    }

    private Player player() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        return player;
    }

    private me.reil.voidrift.loot.ChestProfile profile() {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("material", "DIAMOND");
        item.put("amount", 3);
        item.put("chance", 100);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("roll-mode", "CHANCE");
        data.put("table", Collections.singletonList(item));
        data.put("rewards", Collections.singletonMap("money", 5));
        return me.reil.voidrift.loot.ChestProfile.read("rare", data);
    }

    @Test
    public void typedPersonalLootKeepsItsVariantAndDoesNotRerollOnReopen() throws Exception {
        set(record, "profile", profile());
        manager.handleChestOpen(first, at);
        manager.handleChestOpen(second, at);
        manager.handleChestOpen(first, at);
        ArgumentCaptor<ItemStack> item = ArgumentCaptor.forClass(ItemStack.class);
        verify(created.get(0), times(1)).addItem(item.capture());
        assertEquals(Material.DIAMOND, item.getValue().getType());
        assertEquals(3, item.getValue().getAmount());
        assertEquals(2, created.size());
    }

    @Test
    public void chestCurrencyIsPaidOncePerPersonalOwnerAndOnceForSharedStock() throws Exception {
        set(record, "profile", profile());
        set(record, "context", mock(me.reil.voidrift.event.ActiveEvent.class, RETURNS_DEEP_STUBS));
        manager.handleChestOpen(first, at);
        manager.handleChestOpen(second, at);
        org.bukkit.event.inventory.InventoryOpenEvent open =
                mock(org.bukkit.event.inventory.InventoryOpenEvent.class);
        when(open.getPlayer()).thenReturn(first);
        when(open.getInventory()).thenReturn(created.get(0));
        manager.rewardChestOpen(open);
        manager.rewardChestOpen(open);
        verify(plugin.getRewardManager(), times(1)).giveChestReward(eq(first), any(), any());
        when(open.getPlayer()).thenReturn(second);
        when(open.getInventory()).thenReturn(created.get(1));
        manager.rewardChestOpen(open);
        verify(plugin.getRewardManager()).giveChestReward(eq(second), any(), any());
        set(record, "personal", false);
        Inventory shared = mock(Inventory.class);
        when(shared.getLocation()).thenReturn(at);
        when(open.getInventory()).thenReturn(shared);
        manager.rewardChestOpen(open);
        when(open.getPlayer()).thenReturn(first);
        manager.rewardChestOpen(open);
        verify(plugin.getRewardManager(), times(3)).giveChestReward(any(), any(), any());
    }

    @Test
    public void privateGroundRewardsCannotBePickedUpByOutsidersOrMergedIntoPublicItems()
            throws Exception {
        Field field = LootChestManager.class.getDeclaredField("dropRecipients");
        field.setAccessible(true);
        NamespacedKey key = (NamespacedKey) field.get(manager);
        org.bukkit.entity.Item source = mock(org.bukkit.entity.Item.class),
                target = mock(org.bukkit.entity.Item.class);
        org.bukkit.persistence.PersistentDataContainer
                from = mock(org.bukkit.persistence.PersistentDataContainer.class),
                to = mock(org.bukkit.persistence.PersistentDataContainer.class);
        when(source.getPersistentDataContainer()).thenReturn(from);
        when(target.getPersistentDataContainer()).thenReturn(to);
        String ownerId = first.getUniqueId().toString();
        when(from.get(key, org.bukkit.persistence.PersistentDataType.STRING)).thenReturn(ownerId);
        org.bukkit.event.entity.EntityPickupItemEvent pickup =
                mock(org.bukkit.event.entity.EntityPickupItemEvent.class);
        when(pickup.getItem()).thenReturn(source);
        when(pickup.getEntity()).thenReturn(outsider);
        manager.pickupRestrictedDrop(pickup);
        verify(pickup).setCancelled(true);
        clearInvocations(pickup);
        when(pickup.getEntity()).thenReturn(first);
        manager.pickupRestrictedDrop(pickup);
        verify(pickup, never()).setCancelled(true);
        org.bukkit.event.entity.ItemMergeEvent merge =
                mock(org.bukkit.event.entity.ItemMergeEvent.class);
        when(merge.getEntity()).thenReturn(source);
        when(merge.getTarget()).thenReturn(target);
        manager.preventDropAccessMerge(merge);
        verify(merge).setCancelled(true);
        clearInvocations(merge);
        when(to.get(key, org.bukkit.persistence.PersistentDataType.STRING)).thenReturn(ownerId);
        manager.preventDropAccessMerge(merge);
        verify(merge, never()).setCancelled(true);
        org.bukkit.event.inventory.InventoryPickupItemEvent hopper =
                mock(org.bukkit.event.inventory.InventoryPickupItemEvent.class);
        when(hopper.getItem()).thenReturn(source);
        manager.preventRestrictedHopperPickup(hopper);
        verify(hopper).setCancelled(true);
    }

    @Test
    public void fillingTheSamePhysicalChestTwiceCannotRestoreAlreadyTakenRewards()
            throws Exception {
        org.bukkit.block.Block block = mock(org.bukkit.block.Block.class);
        org.bukkit.block.Chest chest = mock(org.bukkit.block.Chest.class);
        Inventory inventory = mock(Inventory.class);
        when(world.getBlockAt(5, 64, 5)).thenReturn(block);
        when(world.getBlockAt(any(Location.class))).thenReturn(block);
        when(block.getType()).thenReturn(Material.CHEST);
        when(block.getState()).thenReturn(chest);
        when(chest.getBlockInventory()).thenReturn(inventory);
        when(inventory.getSize()).thenReturn(27);
        ItemStack item = mock(ItemStack.class);
        when(item.clone()).thenReturn(item);
        Method fill =
                LootChestManager.class.getDeclaredMethod(
                        "fillPhysicalChest", record.getClass(), List.class);
        fill.setAccessible(true);
        fill.invoke(manager, record, Collections.singletonList(item));
        fill.invoke(manager, record, Collections.singletonList(item));
        verify(inventory, times(1)).clear();
        verify(inventory, times(1)).setItem(anyInt(), any(ItemStack.class));
    }

    private void set(Object value, String name, Object setting) throws Exception {
        Field field = value.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(value, setting);
    }

    @After
    public void close() {
        bukkit.close();
    }

    @Test
    public void twoRecipientsHaveSeparateInventoriesAndReopeningNeverRerolls() {
        assertTrue(manager.handleChestOpen(first, at));
        assertTrue(manager.handleChestOpen(second, at));
        assertTrue(manager.handleChestOpen(first, at));
        assertEquals(2, created.size());
        verify(first, times(2)).openInventory(created.get(0));
        verify(second).openInventory(created.get(1));
        assertNotSame(created.get(0), created.get(1));
        verify(created.get(0), times(1)).addItem(any(ItemStack.class));
        assertEquals(at, manager.inventoryLocation(created.get(0)));
    }

    @Test
    public void outsidersCannotOpenLootAndHoppersCannotBypassAccess() {
        assertTrue(manager.handleChestOpen(outsider, at));
        verify(outsider, never()).openInventory(any(Inventory.class));
        assertTrue(created.isEmpty());
        org.bukkit.event.inventory.InventoryMoveItemEvent move =
                mock(org.bukkit.event.inventory.InventoryMoveItemEvent.class, RETURNS_DEEP_STUBS);
        when(move.getSource().getLocation()).thenReturn(at);
        manager.protectHoppers(move);
        verify(move).setCancelled(true);
    }

    @Test
    public void personalLootCannotBeUsedAsStorage() {
        manager.handleChestOpen(first, at);
        Inventory inventory = created.get(0);
        when(inventory.getSize()).thenReturn(54);
        org.bukkit.event.inventory.InventoryClickEvent click =
                mock(org.bukkit.event.inventory.InventoryClickEvent.class, RETURNS_DEEP_STUBS);
        when(click.getView().getTopInventory()).thenReturn(inventory);
        when(click.getRawSlot()).thenReturn(0);
        when(click.getAction()).thenReturn(org.bukkit.event.inventory.InventoryAction.PLACE_ALL);
        manager.preventPersonalDeposits(click);
        verify(click).setCancelled(true);
    }

    @Test
    public void restrictedChestCannotMergeIntoAnUnprotectedHalfOrExplode() {
        org.bukkit.event.block.BlockPlaceEvent place =
                mock(org.bukkit.event.block.BlockPlaceEvent.class, RETURNS_DEEP_STUBS);
        when(place.getBlockPlaced().getType()).thenReturn(Material.CHEST);
        when(place.getBlockPlaced().getLocation()).thenReturn(at.clone().add(1, 0, 0));
        manager.protectChestMerge(place);
        verify(place).setCancelled(true);
        org.bukkit.block.Block block = mock(org.bukkit.block.Block.class);
        when(block.getLocation()).thenReturn(at);
        org.bukkit.event.entity.EntityExplodeEvent blast =
                mock(org.bukkit.event.entity.EntityExplodeEvent.class);
        List<org.bukkit.block.Block> blocks = new ArrayList<>(Collections.singletonList(block));
        when(blast.blockList()).thenReturn(blocks);
        manager.protectExplosion(blast);
        assertTrue(blocks.isEmpty());
    }
}
