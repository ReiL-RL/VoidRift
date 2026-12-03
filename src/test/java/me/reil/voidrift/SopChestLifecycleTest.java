package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.integration.SopCustomBlocksHook;
import me.reil.voidrift.loot.*;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public class SopChestLifecycleTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    MockedStatic<Bukkit> bukkit;
    VoidRiftPlugin plugin;
    SopCustomBlocksHook hook;
    LootChestManager manager;
    World world;
    Block block;
    Location at;
    Inventory inventory;
    AtomicReference<Material> material;
    Class<?> chestClass;

    @Before
    public void setup() throws Exception {
        bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS);
        plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getName()).thenReturn("VoidRift");
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        hook = mock(SopCustomBlocksHook.class);
        when(plugin.getSopCustomBlocksHook()).thenReturn(hook);
        when(hook.isAvailable()).thenReturn(true);
        when(hook.placeBlock(anyString(), any()))
                .thenAnswer(
                        call -> {
                            material.set(Material.BARRIER);
                            return true;
                        });
        when(hook.removeBlock(any())).thenReturn(true);
        world = mock(World.class);
        when(world.getName()).thenReturn("arena");
        at = new Location(world, 1, 64, 2);
        block = mock(Block.class);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(block);
        when(world.getBlockAt(any(Location.class))).thenReturn(block);
        when(block.getLocation()).thenReturn(at);
        material = new AtomicReference<>(Material.CHEST);
        when(block.getType()).thenAnswer(call -> material.get());
        doAnswer(
                        call -> {
                            material.set(call.getArgument(0));
                            return null;
                        })
                .when(block)
                .setType(any(Material.class));
        BlockState state = mock(BlockState.class);
        when(block.getState()).thenReturn(state);
        inventory = mock(Inventory.class);
        when(inventory.getViewers()).thenReturn(Collections.emptyList());
        bukkit.when(() -> Bukkit.createInventory(null, 54, "VoidRift - shared loot"))
                .thenReturn(inventory);
        bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
        manager = new LootChestManager(plugin);
        chestClass = Class.forName("me.reil.voidrift.loot.LootChestManager$ActiveLootChest");
    }

    @After
    public void close() {
        bukkit.close();
    }

    Object chest(boolean placed) throws Exception {
        Class<?> kind = Class.forName("me.reil.voidrift.loot.LootChestManager$ChestType");
        Constructor<?> constructor =
                chestClass.getDeclaredConstructor(
                        String.class,
                        Location.class,
                        Material.class,
                        kind,
                        String.class,
                        boolean.class);
        constructor.setAccessible(true);
        Object chest =
                constructor.newInstance(
                        "test",
                        at,
                        placed ? Material.AIR : Material.BARRIER,
                        kind.getEnumConstants()[0],
                        "",
                        placed);
        set(
                chest,
                "profile",
                ChestProfile.read(
                        "rare",
                        ScenarioGraphTest.map(
                                "visual",
                                "SOP_CUSTOM_BLOCKS",
                                "model",
                                "rare_block",
                                "rewards",
                                ScenarioGraphTest.map("money", 1))));
        set(chest, "lootItems", Collections.emptyList());
        Field field = LootChestManager.class.getDeclaredField("activeChests");
        field.setAccessible(true);
        ((List<Object>) field.get(manager)).add(chest);
        return chest;
    }

    void set(Object value, String name, Object data) throws Exception {
        Field f = chestClass.getDeclaredField(name);
        f.setAccessible(true);
        f.set(value, data);
    }

    void invoke(String method, Object chest) throws Exception {
        Method m = LootChestManager.class.getDeclaredMethod(method, chestClass);
        m.setAccessible(true);
        m.invoke(manager, chest);
    }

    @Test
    public void staticCustomPointIsLoadedThroughTheActualSpawnerAndPreserved() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration config =
                new org.bukkit.configuration.file.YamlConfiguration();
        config.set(
                "arenas.arena.loot.types.rare",
                ScenarioGraphTest.map(
                        "visual",
                        "SOP_CUSTOM_BLOCKS",
                        "model",
                        "rare_block",
                        "rewards",
                        ScenarioGraphTest.map("money", 1)));
        config.set("arenas.arena.loot.random.point-types.p1", "rare");
        config.save(new java.io.File(temp.getRoot(), "arenas.yml"));
        me.reil.voidrift.event.ActiveEvent event =
                mock(me.reil.voidrift.event.ActiveEvent.class, RETURNS_DEEP_STUBS);
        when(event.getDefinition().getArenaId()).thenReturn("arena");
        when(event.getDefinition().getId()).thenReturn("test");
        when(event.getDefinition().getType()).thenReturn(me.reil.voidrift.event.EventType.CUSTOM);
        when(hook.isCustomBlock(at)).thenReturn(true);
        when(hook.getBlockId(at)).thenReturn("rare_block");
        material.set(Material.BARRIER);
        Method spawn =
                LootChestManager.class.getDeclaredMethod(
                        "spawnRandomLootChest",
                        me.reil.voidrift.event.ActiveEvent.class,
                        Location.class,
                        String.class,
                        boolean.class,
                        String.class,
                        String.class);
        spawn.setAccessible(true);
        spawn.invoke(manager, event, at, "", false, "STATIC", "p1");
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        assertTrue(manager.handleChestOpen(player, at));
        verify(player).openInventory(inventory);
        Method cleanup =
                LootChestManager.class.getDeclaredMethod("cleanupEventChests", String.class);
        cleanup.setAccessible(true);
        cleanup.invoke(manager, "test");
        verify(hook, never()).removeBlock(any());
        assertEquals(Material.BARRIER, material.get());
    }

    @Test
    public void temporaryModelOnAnExistingVanillaChestRestoresThatChest() throws Exception {
        Object chest = chest(false);
        set(chest, "originalType", Material.CHEST);
        invoke("applyVisual", chest);
        invoke("restoreBlock", chest);
        verify(hook).removeBlock(at);
        assertEquals(Material.CHEST, material.get());
    }

    @Test
    public void sharedCustomChestUsesOneVirtualInventoryAndRestoresItsBlock() throws Exception {
        Object chest = chest(true);
        Player first = mock(Player.class),
                second = mock(Player.class),
                outsider = mock(Player.class);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        when(first.getUniqueId()).thenReturn(a);
        when(second.getUniqueId()).thenReturn(b);
        when(outsider.getUniqueId()).thenReturn(UUID.randomUUID());
        set(chest, "eligible", new HashSet<>(Arrays.asList(a, b)));
        invoke("applyVisual", chest);
        assertEquals(Material.BARRIER, material.get());
        assertTrue(manager.handleChestOpen(first, at));
        assertTrue(manager.handleChestOpen(second, at));
        assertTrue(manager.handleChestOpen(outsider, at));
        verify(first).openInventory(inventory);
        verify(second).openInventory(inventory);
        verify(outsider, never()).openInventory(any(Inventory.class));
        assertEquals(at, manager.inventoryLocation(inventory));
        invoke("restoreBlock", chest);
        verify(hook).removeBlock(at);
        assertEquals(Material.AIR, material.get());
    }

    @Test
    public void existingStaticCustomBlockIsReusedAndNeverRemoved() throws Exception {
        when(hook.isCustomBlock(at)).thenReturn(true);
        when(hook.getBlockId(at)).thenReturn("rare_block");
        material.set(Material.BARRIER);
        Object chest = chest(false);
        invoke("applyVisual", chest);
        invoke("restoreBlock", chest);
        verify(hook, never()).placeBlock(anyString(), any());
        verify(hook, never()).removeBlock(any());
        assertEquals(Material.BARRIER, material.get());
    }

    @Test
    public void staleOwnedBlocksAreRecoveredButForeignReplacementsArePreserved() throws Exception {
        String text =
                "entries:\n"
                        + "  old:\n"
                        + "    world: arena\n"
                        + "    x: 1\n"
                        + "    y: 64\n"
                        + "    z: 2\n"
                        + "    block: rare_block\n"
                        + "    original: AIR\n";
        java.nio.file.Files.write(
                new java.io.File(temp.getRoot(), "active-custom-chests.yml").toPath(),
                text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        when(hook.getBlockId(at)).thenReturn("another_admin_block");
        manager.recoverCustomBlockChests();
        verify(hook, never()).removeBlock(any());
        when(hook.getBlockId(at)).thenReturn("rare_block");
        manager.recoverCustomBlockChests();
        verify(hook).removeBlock(at);
        assertEquals(Material.AIR, material.get());
    }
}
