package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.draft.ArenaOptions;
import me.reil.voidrift.draft.SpatialOptions;
import me.reil.voidrift.wizard.*;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedStatic;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public class NativeMenuTest {
    @Test
    public void nativeGroupCopiesKeepSpeciesAndOwnPointCounts() throws Exception {
        editor.templates(player);
        click("Страж разлома");
        editor.step(player, 2);
        click("Мобы и боссы");
        click("ZOMBIE");
        click("Количество точек спавна");
        chat("3");
        click("Название группы");
        chat("Стража ворот");
        click("Копировать группу");
        editor.step(player, 5);
        click("Привязать позиции — пошагово");
        me.reil.voidrift.draft.DraftRepository repo =
                new me.reil.voidrift.draft.DraftRepository(plugin);
        me.reil.voidrift.draft.DraftSpec spec = repo.get(repo.ids().get(0));
        assertEquals(2, spec.mobs.size());
        assertEquals(spec.mobs.get(0).get("id"), spec.mobs.get(1).get("id"));
        assertNotEquals(
                me.reil.voidrift.draft.SpawnGroups.key(spec.mobs.get(0)),
                me.reil.voidrift.draft.SpawnGroups.key(spec.mobs.get(1)));
        assertEquals(3, me.reil.voidrift.draft.SpawnGroups.points(spec.mobs.get(1)));
    }

    @Test
    public void disablingExitRemovesItsPointAndDependentSetting() throws Exception {
        editor.templates(player);
        click("Страж разлома");
        click("Открывать выход после целей");
        click("Выход через портал");
        assertThrows(AssertionError.class, () -> slot("Открывать выход после целей"));
        editor.step(player, 5);
        click("Привязать позиции — пошагово");
        me.reil.voidrift.draft.DraftRepository repo =
                new me.reil.voidrift.draft.DraftRepository(plugin);
        me.reil.voidrift.draft.DraftSpec spec = repo.get(repo.ids().get(0));
        assertFalse(spec.points.containsKey("exit"));
        assertEquals(false, spec.event.get("exit-opens-on-complete"));
    }

    private me.reil.voidrift.draft.DraftPositionWizard positionWizard;

    private void realPositionWizard() {
        positionWizard = new me.reil.voidrift.draft.DraftPositionWizard(plugin);
        when(plugin.getPositionWizard()).thenReturn(positionWizard);
        bukkit.when(
                        () ->
                                Bukkit.createBossBar(
                                        anyString(),
                                        any(org.bukkit.boss.BarColor.class),
                                        any(org.bukkit.boss.BarStyle.class)))
                .thenReturn(mock(org.bukkit.boss.BossBar.class));
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getHeldItemSlot()).thenReturn(0);
    }

    private void savePosition(String id, World world, double x, double y, double z)
            throws Exception {
        java.lang.reflect.Field field = positionWizard.getClass().getDeclaredField("sessions");
        field.setAccessible(true);
        Object session = ((Map<?, ?>) field.get(positionWizard)).get(player.getUniqueId());
        java.lang.reflect.Field last = session.getClass().getDeclaredField("lastClick");
        last.setAccessible(true);
        last.setLong(session, 0);
        when(player.getLocation()).thenReturn(new Location(world, x, y, z));
        PlayerInteractEvent event = mock(PlayerInteractEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getHand()).thenReturn(EquipmentSlot.HAND);
        when(event.getAction()).thenReturn(org.bukkit.event.block.Action.RIGHT_CLICK_AIR);
        positionWizard.interact(event);
        verify(event).setCancelled(true);
    }

    private void finishPositioningAndInstall(String id) throws Exception {
        me.reil.voidrift.draft.DraftRepository repo =
                new me.reil.voidrift.draft.DraftRepository(plugin);
        World world = mock(World.class);
        when(world.getName()).thenReturn("test_world");
        for (String key : new ArrayList<>(repo.pending(id))) {
            if (key.equals("arena_min")) savePosition(id, world, 0, 60, 0);
            else if (key.equals("arena_max")) savePosition(id, world, 100, 180, 100);
            else savePosition(id, world, 10, 90, 10);
        }
        assertTrue(repo.pending(id).isEmpty());
        assertTrue(positionWizard.active(player));
        savePosition(id, world, 10, 90, 10);
        assertFalse(positionWizard.active(player));
        slot("Установить сценарий");
        click("Установить сценарий");
        click("Установить выключенным");
        org.bukkit.configuration.file.YamlConfiguration events =
                me.reil.voidrift.config.StrictYaml.load(new File(temp.getRoot(), "events.yml"));
        assertTrue(events.contains("events." + id));
        assertFalse(events.getBoolean("events." + id + ".enabled", true));
        assertEquals(
                "test_world",
                me.reil.voidrift.config.StrictYaml.load(new File(temp.getRoot(), "arenas.yml"))
                        .getString("arenas.vr_" + id + ".settings.world"));
        verify(plugin.getEventManager(), never()).startEvent(anyString());
    }

    @Test
    public void webFileToHotbarToDisabledInstallationWorksThroughMenus() throws Exception {
        realPositionWizard();
        File imports = new File(temp.getRoot(), "imports");
        imports.mkdirs();
        Files.copy(
                new File("src/main/resources/examples/abyss_awakening.json").toPath(),
                new File(imports, "abyss_awakening.json").toPath());
        editor.home(player);
        click("Черновики с сайта");
        click("Загрузить файл из imports");
        click("abyss_awakening.json");
        assertTrue(positionWizard.active(player));
        World world = mock(World.class);
        when(world.getName()).thenReturn("test_world");
        savePosition("abyss_awakening", world, 0, 60, 0);
        positionWizard.stop(player);
        editor.drafts(player);
        click("abyss_awakening");
        assertEquals(
                "arena_max",
                new me.reil.voidrift.draft.DraftRepository(plugin)
                        .pending("abyss_awakening")
                        .get(0));
        finishPositioningAndInstall("abyss_awakening");
    }

    @Test
    public void nativeTemplateToHotbarToDisabledInstallationWorksThroughMenus() throws Exception {
        realPositionWizard();
        editor.templates(player);
        click("Страж разлома");
        click("Название события");
        chat("Страж тестового замка");
        for (int step = 0; step < 5; step++) click("Следующий шаг");
        click("Привязать позиции — пошагово");
        assertTrue(positionWizard.active(player));
        String id = new me.reil.voidrift.draft.DraftRepository(plugin).ids().get(0);
        finishPositioningAndInstall(id);
        assertEquals(
                "Страж тестового замка",
                me.reil.voidrift.config.StrictYaml.load(new File(temp.getRoot(), "events.yml"))
                        .getString("events." + id + ".display-name"));
    }

    @Test
    public void repeatedFileSelectionRequiresExplicitReplacement() throws Exception {
        File imports = new File(temp.getRoot(), "imports");
        imports.mkdirs();
        Files.copy(
                new File("src/main/resources/examples/abyss_awakening.json").toPath(),
                new File(imports, "event.json").toPath());
        me.reil.voidrift.draft.DraftRepository repo =
                new me.reil.voidrift.draft.DraftRepository(plugin);
        repo.importFile("event.json", false);
        String revision = repo.revision("abyss_awakening");
        editor.drafts(player);
        click("Загрузить файл из imports");
        click("event.json");
        slot("Продолжить сохранённую привязку");
        slot("Обновить черновики из файла");
        assertEquals(revision, repo.revision("abyss_awakening"));
        assertFalse(new File(temp.getRoot(), "events.yml").exists());
    }

    @Test
    public void choosingImportedTemplateStartsResidualPositionWizard() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration bundle =
                new org.bukkit.configuration.file.YamlConfiguration();
        bundle.load(new File("src/main/resources/examples/abyss_awakening.json"));
        new me.reil.voidrift.draft.DraftRepository(plugin).importBundle(bundle, false);
        editor.drafts(player);
        click("abyss_awakening");
        verify(plugin.getPositionWizard())
                .start(eq(player), eq("abyss_awakening"), isNull(), any(Runnable.class));
    }

    private void privateMenu(String name) throws Exception {
        java.lang.reflect.Field field = NativeEventEditor.class.getDeclaredField("sessions");
        field.setAccessible(true);
        Object ctx = ((Map<?, ?>) field.get(editor)).get(player.getUniqueId());
        java.lang.reflect.Method method =
                NativeEventEditor.class.getDeclaredMethod(
                        name, Player.class, ctx.getClass(), Runnable.class);
        method.setAccessible(true);
        method.invoke(editor, player, ctx, (Runnable) () -> {});
    }

    @Test
    public void chestTypesAreEditableAndSavedWithIndependentItemChances() throws Exception {
        blank();
        privateMenu("chests");
        click("Каталог типов сундуков");
        click("Создать тип сундука");
        chat("rare");
        click("Как выбираются предметы");
        click("Независимый шанс каждого");
        click("Предметы награды");
        click("DIAMOND");
        click("Шанс предмета, %");
        chat("25");
        Map<String, Object> draft =
                NativePlan.map(
                        library.load(player.getUniqueId(), library.selected(player.getUniqueId())),
                        "draft");
        Map<String, Object> rare = NativePlan.map(NativePlan.map(draft, "chest-types"), "rare");
        assertEquals("CHANCE", rare.get("roll-mode"));
        assertEquals(
                25D,
                ((Number) NativePlan.list(rare, "table").get(0).get("chance")).doubleValue(),
                0);
        assertFalse(new File(temp.getRoot(), "events.yml").exists());
    }

    @Test
    public void fullEventFieldsUseCatalogAndSaveOptionalScoring() throws Exception {
        blank();
        privateMenu("fullEventFields");
        click("Очки за босса");
        chat("25");
        Map<String, Object> d =
                NativePlan.map(
                        library.load(player.getUniqueId(), library.selected(player.getUniqueId())),
                        "draft");
        assertEquals(
                25,
                ((Number) NativePlan.map(NativePlan.map(d, "event"), "scoring").get("boss-kill"))
                        .intValue());
        slot("Награда за участие");
        slot("Награды за места");
        assertFalse(new File(temp.getRoot(), "events.yml").exists());
    }

    @Test
    public void portalWizardExposesEveryTypeAndDynamicPositions() throws Exception {
        blank();
        click("Место проведения");
        click("На отдельной арене");
        privateMenu("spatialPortals");
        click("Добавить портал");
        chat("gate");
        click("gate");
        click("Тип портала");
        slot("Дополнительный вход");
        slot("Дополнительный выход");
        slot("Переход внутри арены");
        click("Вход в случайной позиции");
        click("Количество возможных позиций");
        chat("3");
        Map<String, Object> d =
                NativePlan.map(
                        library.load(player.getUniqueId(), library.selected(player.getUniqueId())),
                        "draft");
        Map<String, Object> options = ArenaOptions.read(d.get("arena-options"));
        assertEquals(3, SpatialOptions.points(options, Collections.emptyList()).size());
        assertFalse(new File(temp.getRoot(), "portals.yml").exists());
    }

    @Test
    public void nativeGraphCreatesTasksInlineAndChangingViewPreservesConnections()
            throws Exception {
        blank();
        click("Следующий шаг");
        click("Шаги события");
        click("Добавить шаг");
        click("Задание");
        privateMenu("graph");
        click("Узлы и переходы");
        click("step_1");
        slot("Задание для игрока");
        slot("Цели задания");
        slot("Переходы из узла");
        Map<String, Object>
                draft =
                        NativePlan.map(
                                library.load(
                                        player.getUniqueId(),
                                        library.selected(player.getUniqueId())),
                                "draft"),
                event = NativePlan.map(draft, "event");
        Map<String, Object> graph = NativePlan.map(event, "graph");
        assertEquals(
                NativePlan.list(event, "quest-chain").get(0).get("graph-id"),
                NativePlan.list(graph, "nodes").get(1).get("stage"));
        privateMenu("graph");
        click("Простая настройка");
        draft =
                NativePlan.map(
                        library.load(player.getUniqueId(), library.selected(player.getUniqueId())),
                        "draft");
        graph = NativePlan.map(NativePlan.map(draft, "event"), "graph");
        assertEquals(true, graph.get("enabled"));
        assertEquals(2, NativePlan.list(graph, "edges").size());
    }

    @Test
    public void rewardOnlyScenarioCanConfigureAllDeliveryModesAndBindItsOwnPoint()
            throws Exception {
        blank();
        click("Место проведения");
        click("В обычных мирах");
        click("Следующий шаг");
        click("Шаги события");
        click("Добавить шаг");
        click("Выдать награду");
        click("1. Выдать награду");
        click("Настроить награду шага");
        click("Способ выдачи");
        slot("В инвентарь");
        slot("Личный дроп");
        slot("Через сундук");
        slot("Только деньги и команды");
        click("Через сундук");
        click("Место появления");
        click("Отмеченная точка");
        Map<String, Object> draft =
                NativePlan.map(
                        library.load(player.getUniqueId(), library.selected(player.getUniqueId())),
                        "draft");
        NativePlan plan = new NativePlan(draft);
        assertTrue(plan.stages().isEmpty());
        assertTrue(plan.validate().points.containsKey("reward_step_1"));
        assertFalse(new File(temp.getRoot(), "events.yml").exists());
    }

    @Test
    public void copyingAConfiguredVariantKeepsTheOriginalAndUsesANewId() throws Exception {
        blank();
        String original = library.selected(player.getUniqueId());
        Map<String, Object> before = library.load(player.getUniqueId(), original);
        click("Создать копию варианта");
        String copy = library.selected(player.getUniqueId());
        assertNotEquals(original, copy);
        assertEquals(2, library.ids(player.getUniqueId()).size());
        assertEquals(before, library.load(player.getUniqueId(), original));
        assertFalse(new File(temp.getRoot(), "events.yml").exists());
    }

    @Test
    public void globalChanceUsesPercentAndRefreshesTheRuntimeSettingsCache() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration config =
                me.reil.voidrift.config.StrictYaml.parse("random-events:\n  chance: 0.1\n");
        me.reil.voidrift.config.YamlFiles.save(new File(temp.getRoot(), "config.yml"), config);
        when(plugin.getConfig()).thenReturn(config);
        editor.settings(player);
        click("Шанс запуска на проверке");
        chat("25");
        assertEquals(
                .25,
                me.reil.voidrift.config.StrictYaml.load(new File(temp.getRoot(), "config.yml"))
                        .getDouble("random-events.chance"),
                0);
        verify(plugin.getEventsConfig()).load();
    }

    @Test
    public void revokingPermissionCancelsThePendingPrivateInputWithoutTrappingFutureChat() {
        blank();
        click("Длительность события, секунд");
        when(player.hasPermission("voidrift.admin")).thenReturn(false);
        chat("120");
        AsyncPlayerChatEvent ordinary = mock(AsyncPlayerChatEvent.class);
        when(ordinary.getPlayer()).thenReturn(player);
        when(ordinary.getMessage()).thenReturn("обычное сообщение");
        editor.chat(ordinary);
        verify(ordinary, never()).setCancelled(true);
    }

    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private MockedStatic<Bukkit> bukkit;
    private VoidRiftPlugin plugin;
    private NativeEventEditor editor;
    private NativeDraftLibrary library;
    private Player player;
    private final AtomicReference<Inventory> current = new AtomicReference<>();
    private final Deque<Runnable> tasks = new ArrayDeque<>();
    private boolean immediate = true;

    @Before
    public void setup() throws Exception {
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getPluginManager)
                .thenReturn(mock(org.bukkit.plugin.PluginManager.class));
        plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getDataFolder()).thenReturn(temp.getRoot());
        when(plugin.getResource("wizard/catalog.json"))
                .thenAnswer(
                        a ->
                                new ByteArrayInputStream(
                                        Files.readAllBytes(
                                                new File("src/main/resources/wizard/catalog.json")
                                                        .toPath())));
        ItemFactory factory = mock(ItemFactory.class);
        bukkit.when(Bukkit::getItemFactory).thenReturn(factory);
        when(factory.getItemMeta(any(Material.class)))
                .thenAnswer(
                        a -> {
                            ItemMeta meta = mock(ItemMeta.class);
                            AtomicReference<String> name = new AtomicReference<>("");
                            AtomicReference<List<String>> lore = new AtomicReference<>();
                            doAnswer(
                                            x -> {
                                                name.set(x.getArgument(0));
                                                return null;
                                            })
                                    .when(meta)
                                    .setDisplayName(anyString());
                            when(meta.getDisplayName()).thenAnswer(x -> name.get());
                            doAnswer(
                                            x -> {
                                                lore.set(x.getArgument(0));
                                                return null;
                                            })
                                    .when(meta)
                                    .setLore(anyList());
                            when(meta.getLore()).thenAnswer(x -> lore.get());
                            when(meta.clone()).thenReturn(meta);
                            return meta;
                        });
        when(factory.isApplicable(any(ItemMeta.class), any(Material.class))).thenReturn(true);
        when(factory.updateMaterial(any(ItemMeta.class), any(Material.class)))
                .thenAnswer(a -> a.getArgument(1));
        when(factory.asMetaFor(any(ItemMeta.class), any(Material.class)))
                .thenAnswer(a -> a.getArgument(0));
        bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), eq(54), anyString()))
                .thenAnswer(
                        a -> {
                            Inventory inventory = mock(Inventory.class);
                            ItemStack[] items = new ItemStack[54];
                            when(inventory.getHolder()).thenReturn(a.getArgument(0));
                            when(inventory.getSize()).thenReturn(54);
                            doAnswer(
                                            x -> {
                                                items[x.getArgument(0)] = x.getArgument(1);
                                                return null;
                                            })
                                    .when(inventory)
                                    .setItem(anyInt(), any(ItemStack.class));
                            when(inventory.getItem(anyInt()))
                                    .thenAnswer(x -> items[x.getArgument(0)]);
                            when(inventory.getContents()).thenAnswer(x -> items.clone());
                            return inventory;
                        });
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        when(plugin.getServer().getScheduler()).thenReturn(scheduler);
        when(scheduler.runTask(eq(plugin), any(Runnable.class)))
                .thenAnswer(
                        a -> {
                            Runnable task = a.getArgument(1);
                            if (immediate) task.run();
                            else tasks.add(task);
                            return null;
                        });
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.hasPermission("voidrift.admin")).thenReturn(true);
        when(player.openInventory(any(Inventory.class)))
                .thenAnswer(
                        a -> {
                            Inventory inv = a.getArgument(0);
                            current.set(inv);
                            InventoryView view = mock(InventoryView.class);
                            when(view.getTopInventory()).thenReturn(inv);
                            return view;
                        });
        when(player.getOpenInventory())
                .thenAnswer(
                        a -> {
                            InventoryView view = mock(InventoryView.class);
                            when(view.getTopInventory()).thenReturn(current.get());
                            return view;
                        });
        doAnswer(
                        a -> {
                            current.set(null);
                            return null;
                        })
                .when(player)
                .closeInventory();
        when(plugin.getEventManager().getActiveEvents()).thenReturn(Collections.emptyList());
        editor = new NativeEventEditor(plugin);
        library = new NativeDraftLibrary(temp.getRoot());
    }

    @After
    public void close() {
        bukkit.close();
    }

    private int slot(String title) {
        for (int i = 0; i < 54; i++) {
            ItemStack item = current.get().getItem(i);
            if (item != null
                    && title.equals(ChatColor.stripColor(item.getItemMeta().getDisplayName())))
                return i;
        }
        List<String> visible = new ArrayList<>();
        for (ItemStack item : current.get().getContents())
            if (item != null)
                visible.add(ChatColor.stripColor(item.getItemMeta().getDisplayName()));
        List<Object> messages = new ArrayList<>();
        for (org.mockito.invocation.Invocation call : mockingDetails(player).getInvocations())
            if (call.getMethod().getName().equals("sendMessage"))
                messages.add(Arrays.toString(call.getArguments()));
        throw new AssertionError(
                "Missing menu item: " + title + "; menu=" + visible + "; messages=" + messages);
    }

    private void click(String title) {
        int targetSlot = slot(title);
        Inventory inv = current.get();
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(inv);
        when(event.getView()).thenReturn(view);
        when(event.getWhoClicked()).thenReturn(player);
        when(event.getClick()).thenReturn(ClickType.LEFT);
        when(event.getRawSlot()).thenReturn(targetSlot);
        editor.click(event);
        verify(event).setCancelled(true);
    }

    private void chat(String text) {
        AsyncPlayerChatEvent event = mock(AsyncPlayerChatEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getMessage()).thenReturn(text);
        editor.chat(event);
        verify(event).setCancelled(true);
    }

    private void blank() {
        editor.templates(player);
        click("Свой сценарий — с нуля");
    }

    @Test
    public void arenaMobTargetsIncludeAllHeadsEvenBeforeTheSpawnPoolIsConfigured() {
        blank();
        click("Место проведения");
        click("На отдельной арене");
        click("Следующий шаг");
        click("Шаги события");
        click("Добавить шаг");
        click("Задание");
        click("1. Задание");
        click("Цели задания");
        click("Добавить цель");
        click("Победить мобов");
        click("Победить мобов");
        click("Каких мобов учитывать");
        assertEquals(
                Material.ZOMBIE_HEAD,
                current.get().getItem(slot("Любой подходящий моб")).getType());
        int heads = 0;
        boolean otherId = false;
        int[] slots = {
            10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37,
            38, 39, 40, 41, 42, 43
        };
        for (int page = 0; page < 10; page++) {
            for (int index : slots) {
                ItemStack item = current.get().getItem(index);
                if (item == null) continue;
                String type = item.getType().name();
                if (type.endsWith("_HEAD") || type.endsWith("_SKULL")) heads++;
                if ("Указать другой ID"
                        .equals(ChatColor.stripColor(item.getItemMeta().getDisplayName()))) {
                    assertEquals(Material.NAME_TAG, item.getType());
                    otherId = true;
                }
            }
            ItemStack next = current.get().getItem(53);
            if (!"Следующая страница"
                    .equals(ChatColor.stripColor(next.getItemMeta().getDisplayName()))) break;
            click("Следующая страница");
        }
        int mobs = 0;
        for (org.bukkit.entity.EntityType type : org.bukkit.entity.EntityType.values())
            if (type.isAlive() && type.isSpawnable()) mobs++;
        assertEquals(mobs + 1, heads);
        assertTrue(otherId);
    }

    @Test
    public void scenarioAndGoalChoicesUseMeaningfulIcons() {
        blank();
        click("Сценарий");
        assertEquals(Material.SPAWNER, current.get().getItem(slot("Волны мобов")).getType());
        assertEquals(Material.DRAGON_HEAD, current.get().getItem(slot("Бой с боссом")).getType());
        click("Свой сценарий");
        click("Следующий шаг");
        click("Шаги события");
        click("Добавить шаг");
        click("Задание");
        click("1. Задание");
        click("Цели задания");
        click("Добавить цель");
        assertEquals(
                Material.DIAMOND_PICKAXE, current.get().getItem(slot("Добыть блоки")).getType());
        assertEquals(
                Material.CHEST,
                current.get().getItem(slot("Забрать предметы из сундука")).getType());
        assertEquals(Material.IRON_SWORD, current.get().getItem(slot("Победить мобов")).getType());
    }

    @Test
    public void deletingDraftRequiresConfirmationAndPreservesInstalledFiles() throws Exception {
        blank();
        String id = library.selected(player.getUniqueId());
        java.nio.file.Path events = temp.getRoot().toPath().resolve("events.yml");
        byte[] installed = "events: {}\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        java.nio.file.Files.write(events, installed);
        click("Удалить мою заготовку");
        assertTrue(library.ids(player.getUniqueId()).contains(id));
        click("Назад");
        assertTrue(library.ids(player.getUniqueId()).contains(id));
        click("Удалить мою заготовку");
        click("Да, удалить заготовку");
        assertTrue(library.ids(player.getUniqueId()).isEmpty());
        assertEquals("", library.selected(player.getUniqueId()));
        assertArrayEquals(installed, java.nio.file.Files.readAllBytes(events));
        editor.home(player);
        slot("Создать событие");
    }

    @Test
    public void mainWizardUsesPrivateMenusAndDoesNotTouchTheHotbar() {
        editor.home(player);
        assertNotNull(current.get());
        slot("Создать событие");
        slot("Настройки плагина");
        verify(player, never()).getInventory();
        assertFalse(new File(temp.getRoot(), "events.yml").exists());
    }

    @Test
    public void blankHasEveryScenarioAndNumbersSaveThroughPrivateChat() throws Exception {
        blank();
        click("Сценарий");
        slot("Волны мобов");
        slot("Война островов SkyBound");
        click("Свой сценарий");
        click("Длительность события, секунд");
        assertNull(current.get());
        chat("120");
        String id = library.selected(player.getUniqueId());
        Map<String, Object> document = library.load(player.getUniqueId(), id);
        assertEquals(
                120,
                NativePlan.map(NativePlan.map(document, "draft"), "event").get("duration-seconds"));
        click("Длительность события, секунд");
        chat("не число");
        assertNull(current.get());
        chat("отмена");
        assertNotNull(current.get());
        assertFalse(new File(temp.getRoot(), "events.yml").exists());
        editor.quit(new PlayerQuitEvent(player, ""));
        editor.home(player);
        click("Мои заготовки");
        click(id);
        slot("Длительность события, секунд");
    }

    @Test
    public void stageGoalsIncludeAllChoicesAndContextualMiningControls() {
        blank();
        click("Следующий шаг");
        click("Шаги события");
        click("Добавить шаг");
        click("Задание");
        click("1. Задание");
        click("Цели задания");
        click("Добавить цель");
        slot("Добыть блоки");
        click("Следующая страница");
        slot("Возродить игрока — внешний API");
        click("Предыдущая страница");
        click("Добыть блоки");
        click("Добыть блоки");
        slot("Какой блок добыть");
        slot("Оружие, инструмент и чары");
    }

    @Test
    public void shiftClicksDragsAndStaleActionsCannotTakeItemsOrExecute() {
        editor.templates(player);
        Inventory inv = current.get();
        int template = slot("Свой сценарий — с нуля");
        InventoryClickEvent shift = mock(InventoryClickEvent.class);
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(inv);
        when(shift.getView()).thenReturn(view);
        when(shift.getWhoClicked()).thenReturn(player);
        when(shift.getClick()).thenReturn(ClickType.SHIFT_LEFT);
        when(shift.getRawSlot()).thenReturn(template);
        editor.click(shift);
        verify(shift).setCancelled(true);
        assertTrue(library.ids(player.getUniqueId()).isEmpty());
        InventoryDragEvent drag = mock(InventoryDragEvent.class);
        when(drag.getView()).thenReturn(view);
        editor.drag(drag);
        verify(drag).setCancelled(true);
        immediate = false;
        click("Свой сценарий — с нуля");
        editor.home(player);
        while (!tasks.isEmpty()) tasks.remove().run();
        assertTrue(library.ids(player.getUniqueId()).isEmpty());
    }
}
