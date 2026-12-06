package me.reil.voidrift.wizard;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.config.*;
import me.reil.voidrift.draft.*;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;

/**
 * A private inventory wizard. Editing never mutates live events; installation is a separate step.
 */
public final class NativeEventEditor implements Listener {
    private final VoidRiftPlugin plugin;
    private final DraftRepository repository;
    private final NativeDraftLibrary library;
    private final YamlConfiguration catalog;
    private final Map<UUID, Ctx> sessions = new HashMap<>();
    private final Map<UUID, Input> inputs = new ConcurrentHashMap<>();
    private static final int[] SLOTS = {
        10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38,
        39, 40, 41, 42, 43
    };
    private static final String[] STEPS = {
        "Основное", "Задачи", "Мобы", "Награды", "Запуск", "Привязка"
    };

    public NativeEventEditor(VoidRiftPlugin plugin) {
        this.plugin = plugin;
        repository = new DraftRepository(plugin);
        library = new NativeDraftLibrary(plugin.getDataFolder());
        try (InputStream in = plugin.getResource("wizard/catalog.json")) {
            if (in == null) throw new IOException("wizard/catalog.json missing");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) bytes.write(buffer, 0, read);
            catalog = StrictYaml.parse(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot load native wizard", ex);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private static final class Ctx {
        NativePlan plan;
        Map<String, Object> undo;
        String base = "", runtime = "", savedId, undoBase, undoRuntime;
        me.reil.voidrift.graph.ScenarioSimulation simulation;
        int step;

        Ctx(Map<?, ?> draft) {
            plan = new NativePlan(draft);
        }

        Map<String, Object> document() {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("draft", plan.data);
            d.put("base-revision", base);
            d.put("runtime-revision", runtime);
            d.put("step", step);
            return d;
        }
    }

    private static final class Input {
        final Consumer<String> accept;
        final Runnable back;

        Input(Consumer<String> accept, Runnable back) {
            this.accept = accept;
            this.back = back;
        }
    }

    private static final class View implements InventoryHolder {
        final UUID owner;
        final Map<Integer, Runnable> actions = new HashMap<>();
        Inventory inventory;
        int next;

        View(UUID owner) {
            this.owner = owner;
        }

        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Choice {
        final String name, description;
        final ItemStack icon;
        final Runnable action;

        Choice(String name, String description, Material icon, Runnable action) {
            this(name, description, new ItemStack(icon), action);
        }

        Choice(String name, String description, ItemStack icon, Runnable action) {
            this.name = name;
            this.description = description;
            this.icon = icon;
            this.action = action;
        }
    }

    private String label(String group, Object key) {
        if (group.equals("mobs")) {
            if ("MUSHROOM_COW".equals(key)) key = "MOOSHROOM";
            if ("SNOWMAN".equals(key)) key = "SNOW_GOLEM";
            if ("PIG_ZOMBIE".equals(key)) key = "ZOMBIFIED_PIGLIN";
        }
        return catalog.getString(group + "." + key, String.valueOf(key));
    }

    private Map<String, String> labels(String group) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String key : catalog.getConfigurationSection(group).getKeys(false))
            result.put(key, catalog.getString(group + "." + key));
        return result;
    }

    private static Map<String, String> options(String... pairs) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) out.put(pairs[i], pairs[i + 1]);
        return out;
    }

    private static String value(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null || v.toString().isEmpty() ? "Не задано" : v.toString();
    }

    private static Map<String, Object> m(Map<String, Object> root, String key) {
        return NativePlan.map(root, key);
    }

    private static List<Map<String, Object>> l(Map<String, Object> root, String key) {
        return NativePlan.list(root, key);
    }

    private static Material icon(String name) {
        Material material = Material.matchMaterial(name);
        return material != null && material.isItem() ? material : Material.PAPER;
    }

    private static List<String> wrap(String text) {
        List<String> lines = new ArrayList<>();
        String remaining = ChatColor.stripColor(text == null ? "" : text);
        while (remaining.length() > 38) {
            int end = remaining.lastIndexOf(' ', 38);
            if (end < 8) end = 38;
            lines.add(ChatColor.GRAY + remaining.substring(0, end));
            remaining = remaining.substring(end).trim();
        }
        lines.add(ChatColor.GRAY + remaining);
        return lines;
    }

    private View view(Player p, String title, Runnable back) {
        View v = new View(p.getUniqueId());
        String name = "VoidRift • " + title;
        v.inventory =
                Bukkit.createInventory(v, 54, name.length() > 32 ? name.substring(0, 32) : name);
        for (int slot :
                new int[] {
                    0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 17, 18, 26, 27, 35, 36, 44, 45, 46, 47, 48, 49,
                    50, 51, 52, 53
                }) button(v, slot, Material.GRAY_STAINED_GLASS_PANE, " ", "", null);
        button(v, 49, Material.ARROW, "Назад", "Вернуться к предыдущему экрану.", back);
        button(
                v,
                53,
                Material.BARRIER,
                "Закрыть",
                "Заготовка сохранена. Продолжить: /riftadmin",
                p::closeInventory);
        return v;
    }

    private void button(
            View v, int slot, Material material, String name, String description, Runnable action) {
        button(v, slot, new ItemStack(material), name, description, action);
    }

    private void button(
            View v, int slot, ItemStack icon, String name, String description, Runnable action) {
        ItemStack item = icon.clone();
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + name);
        meta.setLore(wrap(description));
        item.setItemMeta(meta);
        v.inventory.setItem(slot, item);
        if (action != null) v.actions.put(slot, action);
        else v.actions.remove(slot);
    }

    private void card(View v, Material icon, String name, String description, Runnable action) {
        if (v.next < SLOTS.length) button(v, SLOTS[v.next++], icon, name, description, action);
    }

    private void card(View v, ItemStack icon, String name, String description, Runnable action) {
        if (v.next < SLOTS.length) button(v, SLOTS[v.next++], icon, name, description, action);
    }

    private void show(Player p, View v) {
        p.openInventory(v.inventory);
    }

    private void message(Player p, String text) {
        p.sendMessage(ChatColor.GOLD + "VoidRift » " + ChatColor.GRAY + text);
    }

    private void fail(Player p, Exception ex) {
        message(p, "Не сохранено: " + ex.getMessage());
    }

    private boolean ready(Player p) {
        if (!p.hasPermission("voidrift.admin")) {
            message(p, "Нет права на настройку событий.");
            return false;
        }
        if (plugin.getPositionWizard() != null && plugin.getPositionWizard().active(p)
                || plugin.getEventWizard().isInWizard(p.getUniqueId())
                || plugin.getArenaWizard().isInWizard(p.getUniqueId())
                || plugin.getSetupWizard().isInWizard(p.getUniqueId())) {
            message(p, "Заверши или отмени предыдущий мастер, затем открой /riftadmin.");
            return false;
        }
        return true;
    }

    private void list(Player p, String title, List<Choice> choices, int page, Runnable back) {
        int max = Math.max(0, (choices.size() - 1) / SLOTS.length);
        page = Math.max(0, Math.min(page, max));
        final int current = page;
        View v = view(p, title, back);
        for (int i = page * SLOTS.length;
                i < Math.min(choices.size(), (page + 1) * SLOTS.length);
                i++) {
            Choice c = choices.get(i);
            card(v, c.icon, c.name, c.description, c.action);
        }
        if (page > 0)
            button(
                    v,
                    45,
                    Material.ARROW,
                    "Предыдущая страница",
                    "Страница " + page,
                    () -> list(p, title, choices, current - 1, back));
        if (page < max)
            button(
                    v,
                    53,
                    Material.ARROW,
                    "Следующая страница",
                    "Страница " + (page + 2),
                    () -> list(p, title, choices, current + 1, back));
        if (choices.isEmpty())
            card(
                    v,
                    Material.PAPER,
                    "Пока пусто",
                    "Вернись назад, чтобы создать первый вариант.",
                    null);
        show(p, v);
    }

    private void pick(
            Player p,
            String title,
            Map<String, String> choices,
            Consumer<String> selected,
            Runnable back) {
        List<Choice> entries = new ArrayList<>();
        for (Map.Entry<String, String> e : choices.entrySet())
            entries.add(
                    new Choice(
                            e.getValue(),
                            "Нажми, чтобы выбрать.",
                            choiceIcon(p, e.getKey()),
                            () -> selected.accept(e.getKey())));
        list(p, title, entries, 0, back);
    }

    private ItemStack choiceIcon(Player p, String key) {
        if (key.isEmpty()) return new ItemStack(Material.ZOMBIE_HEAD);
        if (key.equals("_ID")) return new ItemStack(Material.NAME_TAG);
        if (NativeIcons.isMob(key) || catalog.contains("mobs." + key))
            return NativeIcons.mob(key, "VANILLA", false);
        if (catalog.contains("enchantments." + key)) return new ItemStack(Material.ENCHANTED_BOOK);
        Ctx c = sessions.get(p.getUniqueId());
        if (c != null)
            for (Map<String, Object> mob : l(c.plan.data, "mobs")) {
                if (!key.isEmpty() && key.equals(mob.get("id")))
                    return NativeIcons.mob(
                            key,
                            mob.containsKey("elite-level")
                                    ? "VANILLA"
                                    : String.valueOf(mob.get("provider")),
                            Boolean.TRUE.equals(mob.get("boss")));
            }
        if (key.equals("ELITEMOBS") || key.equals("MYTHICMOBS"))
            return NativeIcons.mob("", key, false);
        return new ItemStack(NativeIcons.choice(key));
    }

    private void prompt(
            Player p, String title, String hint, Consumer<String> accept, Runnable back) {
        inputs.put(p.getUniqueId(), new Input(accept, back));
        p.closeInventory();
        p.sendMessage("");
        p.sendMessage(ChatColor.GOLD + "▸ " + title);
        for (String line : wrap(hint)) p.sendMessage(line);
        p.sendMessage(
                ChatColor.DARK_GRAY + "Напиши ответ в чат. «Отмена» — вернуться без изменений.");
    }

    public void cancelInput(Player p) {
        inputs.remove(p.getUniqueId());
    }

    private Ctx current(Player p) {
        Ctx c = sessions.get(p.getUniqueId());
        if (c == null) throw new IllegalArgumentException("Открой заготовку через /riftadmin.");
        return c;
    }

    private void save(Player p, Ctx c) throws IOException {
        library.save(p.getUniqueId(), c.savedId, c.plan.id(), c.document());
        c.savedId = c.plan.id();
    }

    private void change(Player p, Ctx c, Runnable mutation, Runnable back) {
        Map<String, Object> old = NativePlan.copy(c.plan.data);
        String base = c.base, runtime = c.runtime;
        try {
            mutation.run();
            c.simulation = null;
            save(p, c);
            c.undo = old;
            c.undoBase = base;
            c.undoRuntime = runtime;
        } catch (IOException | IllegalArgumentException ex) {
            c.plan.data = old;
            c.base = base;
            c.runtime = runtime;
            fail(p, ex);
            step(p, c.step);
            return;
        }
        back.run();
    }

    private void text(
            View v,
            Player p,
            Ctx c,
            String name,
            Map<String, Object> map,
            String key,
            String hint,
            Runnable back) {
        card(
                v,
                map.containsKey("provider")
                        ? NativeIcons.mob(
                                String.valueOf(map.get("id")),
                                map.containsKey("elite-level")
                                        ? "VANILLA"
                                        : String.valueOf(map.get("provider")),
                                Boolean.TRUE.equals(map.get("boss")))
                        : new ItemStack(Material.NAME_TAG),
                name,
                "Сейчас: " + value(map, key) + ". " + hint,
                () ->
                        prompt(
                                p,
                                name,
                                hint
                                        + " Текущее значение: "
                                        + value(map, key)
                                        + ". Знак - очищает поле.",
                                s -> change(p, c, () -> map.put(key, s.equals("-") ? "" : s), back),
                                back));
    }

    private void number(
            View v,
            Player p,
            Ctx c,
            String name,
            Map<String, Object> map,
            String key,
            double min,
            double max,
            boolean decimal,
            String hint,
            Runnable back) {
        card(
                v,
                NativeIcons.field(key),
                name,
                "Сейчас: " + value(map, key) + ". " + hint,
                () ->
                        prompt(
                                p,
                                name,
                                hint
                                        + " Введи "
                                        + (decimal ? "число" : "целое число")
                                        + " от "
                                        + min
                                        + " до "
                                        + max
                                        + ". Сейчас: "
                                        + value(map, key),
                                s -> {
                                    double n;
                                    try {
                                        n = Double.parseDouble(s.replace(',', '.'));
                                    } catch (NumberFormatException ex) {
                                        throw new IllegalArgumentException("Нужно число. " + hint);
                                    }
                                    if (!Double.isFinite(n)
                                            || n < min
                                            || n > max
                                            || !decimal && n != Math.rint(n))
                                        throw new IllegalArgumentException(
                                                "Допустимо: "
                                                        + min
                                                        + "–"
                                                        + max
                                                        + (decimal ? "" : " без дробной части"));
                                    final Object result =
                                            decimal
                                                    ? (Object) Double.valueOf(n)
                                                    : Integer.valueOf((int) n);
                                    change(p, c, () -> map.put(key, result), back);
                                },
                                back));
    }

    private void toggle(
            View v,
            Player p,
            Ctx c,
            String name,
            Map<String, Object> map,
            String key,
            String hint,
            Runnable back) {
        card(
                v,
                Boolean.TRUE.equals(map.get(key)) ? Material.LIME_DYE : Material.GRAY_DYE,
                name,
                (Boolean.TRUE.equals(map.get(key)) ? "Включено. " : "Выключено. ") + hint,
                () ->
                        change(
                                p,
                                c,
                                () -> {
                                    boolean enabled = !Boolean.TRUE.equals(map.get(key));
                                    map.put(key, enabled);
                                    if (key.equals("exit-required") && !enabled)
                                        map.put("exit-opens-on-complete", false);
                                },
                                back));
    }

    private void choice(
            View v,
            Player p,
            Ctx c,
            String name,
            Map<String, Object> map,
            String key,
            Map<String, String> choices,
            String hint,
            Runnable back) {
        card(
                v,
                Material.COMPASS,
                name,
                "Сейчас: "
                        + choices.getOrDefault(String.valueOf(map.get(key)), "Не выбрано")
                        + ". "
                        + hint,
                () -> pick(p, name, choices, s -> change(p, c, () -> map.put(key, s), back), back));
    }

    public void home(Player p) {
        if (!ready(p)) return;
        cancelInput(p);
        View v = view(p, "Администратор", p::closeInventory);
        card(
                v,
                Material.ARMOR_STAND,
                "Старые модели — совместимость",
                "Для новых сундуков выбери блок SopCustomBlocks в типе награды.",
                () -> plugin.getModelEditor().home(p));
        card(
                v,
                Material.WRITABLE_BOOK,
                "Создать событие",
                "Выбери пустую заготовку или готовый пример. Ничего не запустится само.",
                () -> templates(p));
        card(
                v,
                Material.BOOK,
                "Мои заготовки",
                "Продолжить незаконченные варианты. Они сохраняются после выхода и перезапуска.",
                () -> saved(p));
        card(
                v,
                Material.ENDER_PEARL,
                "События сервера",
                "Настроить, проверить, включить или запустить существующее событие.",
                () -> events(p));
        card(
                v,
                Material.MAP,
                "Черновики с сайта",
                "Настроить импортированные варианты и отметить точки прямо в игре.",
                () -> drafts(p));
        card(
                v,
                Material.KNOWLEDGE_BOOK,
                "Как настраивать",
                "1. Правила → 2. Задачи → 3. Мобы → 4. Награды → 5. Запуск → 6. Привязка. Каждый"
                        + " шаг сохраняется.",
                () -> guide(p));
        card(
                v,
                Material.REDSTONE,
                "Настройки плагина",
                "Случайный пул, лимиты запуска, вход и защита арен.",
                () -> settings(p));
        card(
                v,
                Material.COMPARATOR,
                "Служебные действия",
                "Редактор в браузере, диагностика, проверка модели и перезагрузка настроек.",
                () -> tools(p));
        show(p, v);
    }

    private void guide(Player p) {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        org.bukkit.inventory.meta.BookMeta meta =
                (org.bukkit.inventory.meta.BookMeta) book.getItemMeta();
        meta.setTitle("Мастер VoidRift");
        meta.setAuthor("VoidRift");
        meta.setPages(
                Arrays.asList(
                        "§5§lСоздание события\n\n"
                                + "§0Открой /riftadmin.\n\n"
                                + "Выбери пустую заготовку или готовый пример.\n\n"
                                + "Укажи название, место и сценарий.\n\n"
                                + "Кнопки снизу ведут к следующему шагу. Правки сохраняются сами.",
                        "§5§lЗадачи и мобы\n\n"
                                + "§0В этапах выбери, что должен сделать игрок.\n\n"
                                + "Например: добыть 20 блоков железа нужной киркой.\n\n"
                                + "Лимит времени — дополнение к задаче.\n\n"
                                + "Источник моба и роль босса задаются отдельно.",
                        "§5§lНаграды\n\n"
                                + "§0За событие и за босса награды настраиваются отдельно.\n\n"
                                + "Укажи, кто получает лут и как его выдать.\n\n"
                                + "Одна случайная награда — одна выбранная строка списка с её"
                                + " количеством.\n\n"
                                + "Повторы возможны.",
                        "§5§lТочки в мире\n\n"
                                + "§0На последнем шаге отметь нужные позиции.\n\n"
                                + "Закрой меню, подойди к месту и нажми кнопку в чате.\n\n"
                                + "Записывается положение ног, не блок под прицелом.\n\n"
                                + "Точки можно исправлять по одной.",
                        "§5§lУстановка\n\n"
                            + "§0Установленный сценарий сначала выключен.\n\n"
                            + "Проверь настройки, затем включи расписание или запусти вручную.\n\n"
                            + "Кнопка отмены возвращает последнее изменение.\n\n"
                            + "Копия варианта сохраняет исходник.\n\n"
                            + "Продолжить: /riftadmin."));
        book.setItemMeta(meta);
        p.closeInventory();
        p.openBook(book);
    }

    public void templates(Player p) {
        if (!ready(p)) return;
        templates(p, null);
    }

    public void create(Player p, String id) {
        if (!ready(p)) return;
        if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}"))
            throw new IllegalArgumentException(
                    "ID: до 48 символов, строчная латиница, цифры, _ и -.");
        if (repository.ids().contains(id) || runtime("events.yml").contains("events." + id)) {
            edit(p, id);
            return;
        }
        if (library.ids(p.getUniqueId()).contains(id)) {
            loadSaved(p, id);
            return;
        }
        templates(p, id);
    }

    private void templates(Player p, String requestedId) {
        List<Choice> entries = new ArrayList<>();
        for (Map<?, ?> template : catalog.getMapList("templates")) {
            Map<String, Object> draft = NativePlan.copy((Map<?, ?>) template.get("draft"));
            entries.add(
                    new Choice(
                            String.valueOf(template.get("name")),
                            String.valueOf(template.get("description")),
                            NativeIcons.choice(
                                    String.valueOf(((Map<?, ?>) draft.get("event")).get("type"))),
                            () -> {
                                try {
                                    String id =
                                            requestedId == null
                                                    ? "scenario_"
                                                            + Long.toString(
                                                                    System.currentTimeMillis(), 36)
                                                    : requestedId;
                                    while (repository.ids().contains(id)
                                            || library.ids(p.getUniqueId()).contains(id))
                                        id += "_2";
                                    draft.put("id", id);
                                    Ctx c = new Ctx(draft);
                                    save(p, c);
                                    sessions.put(p.getUniqueId(), c);
                                    step(p, 0);
                                } catch (IOException | IllegalArgumentException ex) {
                                    fail(p, ex);
                                }
                            }));
        }
        list(p, "Выбери заготовку", entries, 0, () -> home(p));
    }

    private void saved(Player p) {
        List<Choice> choices = new ArrayList<>();
        for (String id : library.ids(p.getUniqueId()))
            choices.add(
                    new Choice(
                            id,
                            "Продолжить настройку сохранённой заготовки.",
                            Material.BOOK,
                            () -> loadSaved(p, id)));
        list(p, "Мои заготовки", choices, 0, () -> home(p));
    }

    private void loadSaved(Player p, String id) {
        try {
            Map<String, Object> d = library.load(p.getUniqueId(), id);
            Ctx c = new Ctx((Map<?, ?>) d.get("draft"));
            c.base = String.valueOf(d.getOrDefault("base-revision", ""));
            c.runtime = String.valueOf(d.getOrDefault("runtime-revision", ""));
            c.savedId = id;
            c.step =
                    Math.max(
                            0,
                            Math.min(
                                    5,
                                    (d.get("step") instanceof Number
                                            ? ((Number) d.get("step")).intValue()
                                            : 0)));
            sessions.put(p.getUniqueId(), c);
            step(p, c.step);
        } catch (IllegalArgumentException ex) {
            fail(p, ex);
        }
    }

    public void drafts(Player p) {
        List<Choice> list = new ArrayList<>();
        list.add(
                new Choice(
                        "Загрузить файл из imports",
                        "Выбери скачанный JSON. Затем мастер предложит оставшиеся позиции.",
                        Material.HOPPER,
                        () -> importFiles(p)));
        for (String id : repository.ids())
            list.add(new Choice(id, repository.status(id), Material.MAP, () -> editDraft(p, id)));
        list(p, "Черновики с сайта", list, 0, () -> home(p));
    }

    private void importFiles(Player p) {
        try {
            List<Choice> files = new ArrayList<>();
            for (String name : repository.importFiles())
                files.add(
                        new Choice(
                                name,
                                "Загрузить настройки и перейти к привязке позиций.",
                                Material.PAPER,
                                () -> selectImportFile(p, name)));
            if (files.isEmpty())
                files.add(
                        new Choice(
                                "В папке imports нет файлов",
                                "Помести JSON в plugins/VoidRift/imports и открой список заново.",
                                Material.BARRIER,
                                () -> drafts(p)));
            list(p, "Файлы для импорта", files, 0, () -> drafts(p));
        } catch (IOException | IllegalArgumentException ex) {
            fail(p, ex);
        }
    }

    private void selectImportFile(Player p, String name) {
        try {
            List<String> ids = repository.inspectImportFile(name);
            if (Collections.disjoint(ids, repository.ids())) {
                loadImportFile(p, name, false);
                return;
            }
            View v = view(p, "Файл уже загружен", () -> importFiles(p));
            card(
                    v,
                    Material.COMPASS,
                    "Продолжить сохранённую привязку",
                    "Без замены настроек из файла.",
                    () -> selectImported(p, ids));
            card(
                    v,
                    Material.ORANGE_DYE,
                    "Обновить черновики из файла",
                    "Явно заменить совпавшие черновики. Совместимые позиции сохранятся. Работающие"
                            + " события не изменятся.",
                    () -> loadImportFile(p, name, true));
            show(p, v);
        } catch (IOException | IllegalArgumentException ex) {
            fail(p, ex);
        }
    }

    private void loadImportFile(Player p, String name, boolean replace) {
        try {
            List<String> ids = repository.importFile(name, replace);
            message(p, "Файл загружен. События не установлены и не запущены.");
            selectImported(p, ids);
        } catch (IOException | IllegalArgumentException ex) {
            fail(p, ex);
        }
    }

    private void selectImported(Player p, List<String> ids) {
        if (ids.size() == 1) {
            editDraft(p, ids.get(0));
            return;
        }
        List<Choice> choices = new ArrayList<>();
        for (String id : ids)
            choices.add(
                    new Choice(id, repository.status(id), Material.MAP, () -> editDraft(p, id)));
        list(p, "Выбери шаблон", choices, 0, () -> drafts(p));
    }

    public void events(Player p) {
        List<Choice> entries = new ArrayList<>();
        YamlConfiguration cfg = runtime("events.yml");
        org.bukkit.configuration.ConfigurationSection all = cfg.getConfigurationSection("events");
        if (all != null)
            for (String id : all.getKeys(false))
                entries.add(
                        new Choice(
                                ChatColor.stripColor(
                                        cfg.getString("events." + id + ".display-name", id)),
                                "ID: "
                                        + id
                                        + ". "
                                        + (cfg.getBoolean("events." + id + ".enabled", true)
                                                ? "Включено"
                                                : "Выключено"),
                                Material.ENDER_PEARL,
                                () -> manage(p, id)));
        list(p, "События сервера", entries, 0, () -> home(p));
    }

    private void runtimeState(Player p, String id) {
        me.reil.voidrift.event.ActiveEvent event = plugin.getEventManager().getActiveEvent(id);
        List<Choice> entries = new ArrayList<>();
        if (event == null)
            entries.add(
                    new Choice(
                            "Событие не запущено",
                            "Запуск и остановка доступны в меню события.",
                            Material.GRAY_DYE,
                            null));
        else {
            entries.add(
                    new Choice(
                            "Осталось " + event.getRemainingSeconds() + " секунд",
                            "Участников: "
                                    + event.getParticipants().size()
                                    + ". Волна: "
                                    + event.getCurrentWave(),
                            Material.CLOCK,
                            null));
            for (Map.Entry<String, Object> row :
                    plugin.getObjectiveTracker().scenarioState(id).entrySet())
                entries.add(
                        new Choice(
                                row.getKey(),
                                String.valueOf(row.getValue()),
                                Material.COMPARATOR,
                                () -> {
                                    message(p, row.getKey());
                                    message(p, String.valueOf(row.getValue()));
                                    runtimeState(p, id);
                                }));
        }
        list(p, "Состояние события", entries, 0, () -> manage(p, id));
    }

    private void versions(Player p, String id) {
        List<Choice> entries = new ArrayList<>();
        List<Map<String, Object>> versions = repository.versions(id);
        for (int i = versions.size() - 1; i >= 0; i--) {
            final int index = i;
            Map<String, Object> version = versions.get(i);
            entries.add(
                    new Choice(
                            "Версия " + (i + 1),
                            new java.util.Date(((Number) version.get("time")).longValue())
                                    + ". Восстановить в черновик; рабочее событие не изменится.",
                            Material.BOOK,
                            () ->
                                    pick(
                                            p,
                                            "Восстановить в черновик?",
                                            options(
                                                    "NO",
                                                    "Оставить текущий",
                                                    "YES",
                                                    "Восстановить версию"),
                                            answer -> {
                                                if (answer.equals("YES"))
                                                    try {
                                                        repository.restoreVersion(id, index);
                                                        editDraft(p, id);
                                                        return;
                                                    } catch (IOException
                                                            | IllegalArgumentException ex) {
                                                        fail(p, ex);
                                                    }
                                                versions(p, id);
                                            },
                                            () -> versions(p, id))));
        }
        list(p, "Установленные версии", entries, 0, () -> manage(p, id));
    }

    private void manage(Player p, String id) {
        View v = view(p, id, () -> events(p));
        card(
                v,
                Material.BOOK,
                "Версии настройки",
                "Последние 20 установок; восстановление сначала в черновик.",
                () -> versions(p, id));
        card(
                v,
                Material.COMPASS,
                "Состояние прохождения",
                "Участники, активные шаги и переменные без изменения прогресса.",
                () -> runtimeState(p, id));
        card(
                v,
                Material.WRITABLE_BOOK,
                "Настроить событие",
                "Открыть правила в мастере. Действующее событие не меняется до установки.",
                () -> edit(p, id));
        card(
                v,
                Material.LIME_DYE,
                "Включить событие",
                "Разрешить ручной запуск и автоматические запуски по выбранному расписанию.",
                () -> run(p, "event " + id + " enable", () -> manage(p, id)));
        card(
                v,
                Material.GRAY_DYE,
                "Выключить событие",
                "Запретить новые ручные и автоматические запуски. Для завершения текущего события"
                        + " выбери остановку.",
                () -> run(p, "event " + id + " disable", () -> manage(p, id)));
        card(
                v,
                Material.CLOCK,
                "Запустить событие",
                "Запуск с предупреждением и обратным отсчётом.",
                () -> run(p, "start " + id, () -> manage(p, id)));
        card(
                v,
                Material.BARRIER,
                "Остановить событие",
                "Завершить с предупреждением и вернуть участников. Если идёт отсчёт перед стартом —"
                        + " отменить запуск.",
                () -> run(p, "stop " + id, () -> manage(p, id)));
        card(
                v,
                Material.COMPASS,
                "Проверить настройки",
                "Проверка арены, целей, интеграций и наград. Результат появится в чате.",
                () -> run(p, "validate " + id, null));
        show(p, v);
    }

    private YamlConfiguration runtime(String name) {
        File file = new File(plugin.getDataFolder(), name);
        return file.exists() ? StrictYaml.load(file) : new YamlConfiguration();
    }

    private String runtimeHash() {
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            for (String name : new String[] {"events.yml", "arenas.yml", "portals.yml"}) {
                File file = new File(plugin.getDataFolder(), name);
                if (file.exists()) hash.update(java.nio.file.Files.readAllBytes(file.toPath()));
            }
            return Base64.getEncoder().encodeToString(hash.digest());
        } catch (Exception ex) {
            throw new IllegalArgumentException("Не удалось прочитать текущие настройки.", ex);
        }
    }

    public void edit(Player p, String id) {
        edit(p, id, runtime("events.yml").contains("events." + id));
    }

    public void editDraft(Player p, String id) {
        if (!ready(p)) return;
        if (!repository.pending(id).isEmpty()) {
            plugin.getPositionWizard()
                    .start(
                            p,
                            id,
                            null,
                            () -> {
                                edit(p, id, false, true);
                                step(p, 5);
                            });
        } else {
            edit(p, id, false, true);
            step(p, 5);
        }
    }

    private void edit(Player p, String id, boolean fromRuntime) {
        edit(p, id, fromRuntime, false);
    }

    private void edit(Player p, String id, boolean fromRuntime, boolean replaceWorkspace) {
        if (!ready(p)) return;
        try {
            Ctx c;
            if (repository.ids().contains(id) && !fromRuntime) {
                c = new Ctx(repository.get(id).toMap());
                c.base = repository.revision(id);
            } else {
                YamlConfiguration cfg = runtime("events.yml");
                LegacyScenarios.adaptEvents(cfg.getConfigurationSection("events"));
                org.bukkit.configuration.ConfigurationSection section =
                        cfg.getConfigurationSection("events." + id);
                if (section == null)
                    throw new IllegalArgumentException("Событие не найдено: " + id);
                Map<String, Object> event = NativePlan.copy((Map<?, ?>) DraftSpec.plain(section));
                String type = String.valueOf(event.getOrDefault("type", "CUSTOM"));
                Map<?, ?> template =
                        catalog.getMapList("templates").stream()
                                .filter(
                                        t ->
                                                type.equals(
                                                        ((Map<?, ?>) t.get("draft")).get("event")
                                                                        instanceof Map
                                                                ? ((Map<?, ?>)
                                                                                ((Map<?, ?>)
                                                                                                t
                                                                                                        .get(
                                                                                                                "draft"))
                                                                                        .get(
                                                                                                "event"))
                                                                        .get("type")
                                                                : null))
                                .findFirst()
                                .orElse(catalog.getMapList("templates").get(0));
                c = new Ctx((Map<?, ?>) template.get("draft"));
                c.plan.data.put("id", id);
                if (repository.ids().contains(id))
                    c.plan.data.put(
                            "arena-options", NativePlan.copy(repository.get(id).arenaOptions));
                if (event.containsKey("objectives") && !event.containsKey("quest-chain"))
                    c.plan.event().remove("quest-chain");
                c.plan.event().putAll(event);
                c.plan.event().putIfAbsent("scope", "ARENA");
                String arena =
                        String.valueOf(event.getOrDefault("arena", event.getOrDefault("zone", "")));
                YamlConfiguration arenas = runtime("arenas.yml");
                String root = "arenas." + arena;
                List<Map<String, Object>> mobs = new ArrayList<>();
                for (Map<?, ?> pool : arenas.getMapList(root + ".mobs.list")) {
                    Map<String, Object> mob = new LinkedHashMap<>();
                    mob.put("id", pool.get("mob-id"));
                    for (String key : Arrays.asList("group-id", "group-name", "spawn-mode"))
                        if (pool.containsKey(key)) mob.put(key, pool.get(key));
                    org.bukkit.configuration.ConfigurationSection spawnSection =
                            arenas.getConfigurationSection(
                                    root + ".spawns.by-mob." + SpawnGroups.key(mob));
                    if (spawnSection != null)
                        mob.put(
                                "extra-spawns",
                                Math.max(0, spawnSection.getKeys(false).size() - 1));
                    mob.put(
                            "provider",
                            pool.containsKey("mob-type") ? pool.get("mob-type") : "VANILLA");
                    mob.put("boss", Boolean.TRUE.equals(pool.get("boss")));
                    if (pool.containsKey("name")) mob.put("name", pool.get("name"));
                    mob.put("wave", pool.containsKey("wave") ? pool.get("wave") : 0);
                    mob.put("weight", pool.containsKey("weight") ? pool.get("weight") : 1);
                    if (pool.containsKey("elite-level"))
                        mob.put("elite-level", pool.get("elite-level"));
                    mob.put(
                            "model-id",
                            pool.containsKey("model-id")
                                    ? pool.get("model-id")
                                    : pool.containsKey("model") ? pool.get("model") : "");
                    mobs.add(mob);
                }
                c.plan.data.put("mobs", mobs);
                c.plan.data.put("loot", arenas.getMapList(root + ".loot.random.table"));
                List<Map<String, Object>> fallback =
                        event.get("loot-table") instanceof List
                                ? l(event, "loot-table")
                                : event.get("loot") instanceof List
                                        ? l(event, "loot")
                                        : Collections.emptyList();
                if (l(c.plan.data, "loot").isEmpty())
                    for (Map<String, Object> row : fallback)
                        l(c.plan.data, "loot").add(NativePlan.copy(row));
                if (arenas.isConfigurationSection(root + ".loot.types"))
                    c.plan.data.put(
                            "chest-types",
                            NativePlan.copy(
                                    (Map<?, ?>)
                                            DraftSpec.plain(
                                                    arenas.getConfigurationSection(
                                                            root + ".loot.types"))));
                if (arenas.isConfigurationSection(root + ".loot.random")) {
                    Map<String, Object> random =
                            NativePlan.copy(
                                    (Map<?, ?>)
                                            DraftSpec.plain(
                                                    arenas.getConfigurationSection(
                                                            root + ".loot.random")));
                    random.remove("table");
                    random.remove("static-points");
                    random.remove("point-types");
                    NativePlan.runtimeLoot(random, l(c.plan.data, "loot"), false);
                    m(c.plan.data, "chests").putAll(random);
                    if (!random.containsKey("rolls")) m(c.plan.data, "chests").remove("rolls");
                }
                org.bukkit.configuration.ConfigurationSection staticPoints =
                        arenas.getConfigurationSection(root + ".loot.random.static-points");
                if (staticPoints != null) {
                    List<Map<String, Object>> placements = new ArrayList<>();
                    for (String point : staticPoints.getKeys(false)) {
                        if (point.equals("main")
                                && staticPoints.getKeys(false).size() == 1
                                && arenas.getString(root + ".loot.random.point-types.main", "")
                                        .isEmpty()) continue;
                        Map<String, Object> placement = new LinkedHashMap<>();
                        placement.put("id", point);
                        String typeId =
                                arenas.getString(root + ".loot.random.point-types." + point, "");
                        if (!typeId.isEmpty()) placement.put("type", typeId);
                        placements.add(placement);
                    }
                    if (!placements.isEmpty())
                        m(c.plan.data, "chests").put("placements", placements);
                }
                if (arenas.isConfigurationSection(root + ".loot.boss")) {
                    m(c.plan.data, "boss")
                            .putAll(
                                    NativePlan.copy(
                                            (Map<?, ?>)
                                                    DraftSpec.plain(
                                                            arenas.getConfigurationSection(
                                                                    root + ".loot.boss"))));
                    Map<String, Object> raw =
                            NativePlan.copy(
                                    (Map<?, ?>)
                                            DraftSpec.plain(
                                                    arenas.getConfigurationSection(
                                                            root + ".loot.boss")));
                    if (l(raw, "table").isEmpty())
                        for (Map<String, Object> row : fallback)
                            l(raw, "table").add(NativePlan.copy(row));
                    NativePlan.runtimeLoot(raw, l(raw, "table"), true);
                    m(c.plan.data, "boss").putAll(raw);
                    if (!raw.containsKey("rolls")) m(c.plan.data, "boss").remove("rolls");
                }
                if (arenas.contains(root + ".modifiers"))
                    m(c.plan.data, "arena-options")
                            .put("modifiers", DraftSpec.plain(arenas.get(root + ".modifiers")));
                if (arenas.contains(root + ".loot.cleanup-delay-seconds"))
                    m(c.plan.data, "arena-options")
                            .put(
                                    "loot-cleanup-delay-seconds",
                                    arenas.getInt(root + ".loot.cleanup-delay-seconds"));
                Map<String, Object> settings = m(c.plan.data, "arena-settings");
                for (Map.Entry<String, String> field : DraftSpec.ARENA_FIELDS.entrySet())
                    if (arenas.contains(root + ".settings." + field.getValue()))
                        settings.put(
                                field.getKey(), arenas.get(root + ".settings." + field.getValue()));
                if (c.plan.data.containsKey("arena-options"))
                    c.plan.data.put(
                            "arena-options", ArenaOptions.read(c.plan.data.get("arena-options")));
                c.runtime = runtimeHash();
                if (repository.ids().contains(id)) c.base = repository.revision(id);
                message(
                        p,
                        "Правила скопированы в заготовку. Сохранившиеся привязки используются"
                                + " повторно; недостающие отметишь на последнем шаге. До установки"
                                + " событие не меняется.");
            }
            Map<String, Object> e = c.plan.event();
            if (!(e.get("quest-chain") instanceof List) && e.get("objectives") instanceof List) {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("message", "Выполни задачи события.");
                s.put("complete-on", e.getOrDefault("complete-on", "ALL"));
                s.put("objectives", e.get("objectives"));
                e.put("quest-chain", new ArrayList<>(Collections.singletonList(s)));
            }
            e.remove("objectives");
            e.putIfAbsent("worlds", new ArrayList<>());
            e.putIfAbsent("mechanics", new LinkedHashMap<>());
            e.putIfAbsent("rewards", new LinkedHashMap<>());
            m(e, "rewards").putIfAbsent("commands", new ArrayList<>());
            m(e, "rewards").putIfAbsent("money", 0);
            m(m(c.plan.data, "boss"), "rewards").putIfAbsent("commands", new ArrayList<>());
            if (!c.plan.id().matches("[a-z0-9][a-z0-9_-]{0,47}")) {
                String copy = "copy_" + id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
                copy = copy.substring(0, Math.min(40, copy.length()));
                while (repository.ids().contains(copy)
                        || library.ids(p.getUniqueId()).contains(copy)
                        || runtime("events.yml").contains("events." + copy)) copy += "_2";
                c.plan.data.put("id", copy);
                c.runtime = "";
                message(
                        p,
                        "Старый ID нельзя использовать в конструкторе. Создана отдельная копия "
                                + copy
                                + "; исходное событие останется на месте.");
            }
            if (library.ids(p.getUniqueId()).contains(c.plan.id()) && !replaceWorkspace) {
                message(
                        p,
                        "У тебя уже есть заготовка с этим ID. Открываю её, чтобы сохранить"
                                + " незаконченные правки.");
                loadSaved(p, c.plan.id());
                return;
            }
            if (replaceWorkspace && library.ids(p.getUniqueId()).contains(c.plan.id())) {
                c.savedId = c.plan.id();
                Ctx previous = sessions.get(p.getUniqueId());
                if (previous != null && previous.plan.id().equals(c.plan.id())) {
                    c.undo = NativePlan.copy(previous.plan.data);
                    c.undoBase = previous.base;
                    c.undoRuntime = previous.runtime;
                }
            }
            save(p, c);
            sessions.put(p.getUniqueId(), c);
            step(p, 0);
        } catch (IOException | IllegalArgumentException ex) {
            fail(p, ex);
        }
    }

    private void run(Player p, String command, Runnable back) {
        p.closeInventory();
        p.performCommand("riftadmin " + command);
        if (back != null) back.run();
    }

    private void globalToggle(
            View v, Player p, String name, String path, String hint, Runnable back) {
        card(
                v,
                plugin.getConfig().getBoolean(path) ? Material.LIME_DYE : Material.GRAY_DYE,
                name,
                (plugin.getConfig().getBoolean(path) ? "Включено. " : "Выключено. ") + hint,
                () -> {
                    try {
                        saveGlobal(path, !plugin.getConfig().getBoolean(path));
                        back.run();
                    } catch (IOException | IllegalArgumentException ex) {
                        fail(p, ex);
                    }
                });
    }

    private void globalNumber(
            View v,
            Player p,
            String name,
            String path,
            double min,
            double max,
            boolean decimal,
            String hint,
            Runnable back) {
        card(
                v,
                Material.CLOCK,
                name,
                "Сейчас: "
                        + (path.equals("random-events.chance")
                                ? plugin.getConfig().getDouble(path) * 100 + "%"
                                : plugin.getConfig().get(path))
                        + ". "
                        + hint,
                () ->
                        prompt(
                                p,
                                name,
                                hint + " Допустимо " + min + "–" + max,
                                s -> {
                                    double n;
                                    try {
                                        n = Double.parseDouble(s.replace(',', '.'));
                                    } catch (NumberFormatException ex) {
                                        throw new IllegalArgumentException("Нужно число.");
                                    }
                                    if (!Double.isFinite(n)
                                            || n < min
                                            || n > max
                                            || !decimal && n != Math.rint(n))
                                        throw new IllegalArgumentException(
                                                "Проверь диапазон " + min + "–" + max);
                                    try {
                                        saveGlobal(
                                                path,
                                                path.equals("random-events.chance")
                                                        ? (Object) Double.valueOf(n / 100)
                                                        : (decimal
                                                                ? (Object) Double.valueOf(n)
                                                                : Integer.valueOf((int) n)));
                                        back.run();
                                    } catch (IOException ex) {
                                        throw new IllegalArgumentException(
                                                "Не удалось записать конфиг: " + ex.getMessage());
                                    }
                                },
                                back));
    }

    private void saveGlobal(String path, Object value) throws IOException {
        if (!plugin.getEventManager().getActiveEvents().isEmpty())
            throw new IllegalArgumentException(
                    "Сначала заверши активные события, чтобы менять общие правила.");
        YamlConfiguration cfg = runtime("config.yml");
        cfg.set(path, value);
        YamlFiles.save(new File(plugin.getDataFolder(), "config.yml"), cfg);
        plugin.reloadConfig();
        plugin.getEventsConfig().load();
    }

    public void settings(Player p) {
        View v = view(p, "Настройки плагина", () -> home(p));
        Runnable back = () -> settings(p);
        globalToggle(
                v,
                p,
                "Общий случайный пул",
                "random-events.enabled",
                "Выбирает включённые события с режимом RANDOM_POOL.",
                back);
        globalNumber(
                v,
                p,
                "Проверять случайный пул, секунд",
                "random-events.check-seconds",
                30,
                31536000,
                false,
                "Средняя пауза между попытками. Сам запуск не гарантирован.",
                back);
        globalNumber(
                v,
                p,
                "Шанс запуска на проверке",
                "random-events.chance",
                0,
                100,
                true,
                "Укажи вероятность в процентах: 10 означает 10%.",
                back);
        globalNumber(
                v,
                p,
                "Общая пауза между событиями",
                "random-events.min-gap-seconds",
                0,
                31536000,
                false,
                "Секунды между любыми запусками общего пула.",
                back);
        globalNumber(
                v,
                p,
                "Случайных событий в день",
                "random-events.max-per-day",
                0,
                10000,
                false,
                "0 — без ограничения. Даже с большим пределом день может пройти без событий.",
                back);
        globalNumber(
                v,
                p,
                "Одновременно активных событий",
                "max-active-events",
                1,
                100,
                false,
                "Общий предел одновременно идущих событий.",
                back);
        globalToggle(
                v,
                p,
                "Автоматические запуски",
                "auto-start.enabled",
                "Общий переключатель расписаний.",
                back);
        globalToggle(
                v,
                p,
                "Вход через /event join",
                "commands.join-enabled",
                "Если выключено, используются входные порталы.",
                back);
        globalToggle(
                v,
                p,
                "Меню событий для игроков",
                "gui.enabled",
                "Открывается командой /event.",
                back);
        globalToggle(
                v,
                p,
                "Защищать арены от строительства",
                "arena-protection.block-build",
                "Целевые блоки добычи и установки остаются разрешены по правилам цели.",
                back);
        globalToggle(
                v,
                p,
                "Фэнтези-сундук босса",
                "boss-chest-visuals.enabled",
                "Изменение применяется после полного перезапуска. Нужен ресурспак.",
                back);
        show(p, v);
    }

    private void tools(Player p) {
        View v = view(p, "Служебные действия", () -> home(p));
        card(
                v,
                Material.BOOK,
                "Получить веб-редактор",
                "Автономный редактор в архиве. Открывается на твоём компьютере без хостинга и"
                        + " портов.",
                () -> run(p, "editor", null));
        card(
                v,
                Material.COMPARATOR,
                "Проверить сервер",
                "Показать проблемы интеграций и конфигурации.",
                () -> run(p, "doctor", null));
        card(
                v,
                Material.CHEST,
                "Проверить модель сундука",
                "Создать закрытый сундук для проверки по клику.",
                () -> {
                    p.closeInventory();
                    plugin.getLootChestManager().previewBossChest(p);
                });
        card(
                v,
                Material.REDSTONE,
                "Перечитать настройки",
                "Применить изменения файлов. Недоступно во время активных событий.",
                () -> run(p, "reload", null));
        show(p, v);
    }

    private void duplicate(Player p, Ctx source) {
        String
                root =
                        source.plan.id().substring(0, Math.min(34, source.plan.id().length()))
                                + "_copy",
                id = root;
        int n = 2;
        while (repository.ids().contains(id)
                || library.ids(p.getUniqueId()).contains(id)
                || runtime("events.yml").contains("events." + id)) id = root + "_" + n++;
        Ctx copy = new Ctx(source.plan.data);
        copy.plan.data.put("id", id);
        copy.plan
                .event()
                .put("display-name", value(source.plan.event(), "display-name") + " — вариант");
        copy.step = source.step;
        try {
            save(p, copy);
            sessions.put(p.getUniqueId(), copy);
            message(
                    p,
                    "Создана отдельная копия. Исходная заготовка сохранена; точки нового варианта"
                            + " нужно привязать отдельно.");
            step(p, copy.step);
        } catch (IOException | IllegalArgumentException ex) {
            fail(p, ex);
        }
    }

    private void reloadWorkspace(Player p, Ctx c, Runnable back) {
        View v = view(p, "Получить правила с сервера", back);
        card(
                v,
                Material.PAPER,
                "Заменить правила заготовки",
                "Загрузит актуальное событие или импортированный черновик вместо незаконченных"
                        + " правок. Последнюю замену можно отменить.",
                null);
        card(
                v,
                Material.LIME_DYE,
                "Загрузить актуальные правила",
                "Постройки и действующее событие не меняются.",
                () ->
                        edit(
                                p,
                                c.plan.id(),
                                runtime("events.yml").contains("events." + c.plan.id()),
                                true));
        show(p, v);
    }

    private void deleteWorkspace(Player p, Ctx c, Runnable back) {
        View v = view(p, "Удалить заготовку?", back);
        card(
                v,
                Material.PAPER,
                c.plan.id(),
                "Удалится только твоя сохранённая заготовка. Установленное событие, импортированные"
                        + " правила и постройки останутся.",
                null);
        card(
                v,
                Material.RED_DYE,
                "Да, удалить заготовку",
                "Восстановить незаконченные правки после удаления нельзя.",
                () -> {
                    try {
                        library.delete(p.getUniqueId(), c.savedId);
                        cancelInput(p);
                        sessions.remove(p.getUniqueId());
                        message(p, "Твоя заготовка удалена. Установленное событие не изменилось.");
                        saved(p);
                    } catch (IOException | IllegalArgumentException ex) {
                        fail(p, ex);
                    }
                });
        show(p, v);
    }

    public void step(Player p, int index) {
        Ctx c = current(p);
        c.step = index;
        Runnable back = () -> step(p, index);
        View v = view(p, (index + 1) + ". " + STEPS[index], () -> home(p));
        switch (index) {
            case 0:
                basic(v, p, c, back);
                break;
            case 1:
                tasks(v, p, c, back);
                break;
            case 2:
                mobs(v, p, c, back);
                break;
            case 3:
                rewards(v, p, c, back);
                break;
            case 4:
                schedule(v, p, c, back);
                break;
            case 5:
                binding(v, p, c, back);
                break;
            default:
                throw new IllegalArgumentException("Неизвестный шаг");
        }
        if (index > 0)
            button(
                    v,
                    45,
                    Material.ARROW,
                    "Предыдущий шаг",
                    STEPS[index - 1],
                    () -> step(p, index - 1));
        if (index < 5)
            button(
                    v,
                    51,
                    Material.LIME_DYE,
                    "Следующий шаг",
                    STEPS[index + 1],
                    () -> step(p, index + 1));
        if (c.undo != null)
            button(
                    v,
                    47,
                    Material.CLOCK,
                    "Отменить последнее изменение",
                    "Вернуть последнее изменённое значение.",
                    () -> {
                        Map<String, Object> undo = c.undo;
                        String base = c.undoBase, runtime = c.undoRuntime;
                        change(
                                p,
                                c,
                                () -> {
                                    boolean sameId = c.plan.id().equals(undo.get("id"));
                                    c.plan.data = undo;
                                    if (!sameId) {
                                        c.base = base;
                                        c.runtime = runtime;
                                    }
                                },
                                back);
                    });
        button(
                v,
                50,
                Material.RED_DYE,
                "Удалить мою заготовку",
                "Удаление с подтверждением. Установленное событие останется.",
                () -> deleteWorkspace(p, c, back));
        button(
                v,
                52,
                Material.WRITABLE_BOOK,
                "Создать копию варианта",
                "Отдельная заготовка с новым ID. Исходник останется на месте.",
                () -> duplicate(p, c));
        if (repository.ids().contains(c.plan.id())
                || runtime("events.yml").contains("events." + c.plan.id()))
            button(
                    v,
                    48,
                    Material.COMPASS,
                    "Загрузить правила с сервера",
                    "Если другой редактор изменил сценарий, можно получить актуальные правила.",
                    () -> reloadWorkspace(p, c, back));
        button(
                v,
                4,
                Material.BOOK,
                c.plan.id(),
                "Изменения сохраняются автоматически. Действующие события не меняются до"
                        + " установки.",
                null);
        show(p, v);
    }

    private void basic(View v, Player p, Ctx c, Runnable back) {
        Map<String, Object> e = c.plan.event();
        text(v, p, c, "Название события", e, "display-name", "Его увидят игроки.", back);
        card(
                v,
                Material.NAME_TAG,
                "ID события",
                c.plan.id()
                        + ". Постоянное короткое имя. Для отдельного варианта нажми «Создать"
                        + " копию».",
                () ->
                        prompt(
                                p,
                                "ID события",
                                "Строчная латиница, цифры, _ и -. Например night_hunt.",
                                s -> {
                                    if (!s.matches("[a-z0-9][a-z0-9_-]{0,47}"))
                                        throw new IllegalArgumentException(
                                                "Нужен ID до 48 символов из строчной латиницы,"
                                                        + " цифр, _ и -.");
                                    if (!s.equals(c.plan.id())
                                            && (repository.ids().contains(s)
                                                    || library.ids(p.getUniqueId()).contains(s)
                                                    || runtime("events.yml")
                                                            .contains("events." + s)))
                                        throw new IllegalArgumentException(
                                                "Этот ID уже занят. Выбери другое имя.");
                                    change(
                                            p,
                                            c,
                                            () -> {
                                                c.plan.data.put("id", s);
                                                c.base = "";
                                                c.runtime = "";
                                            },
                                            back);
                                },
                                back));
        card(
                v,
                Material.COMPASS,
                "Место проведения",
                "Сейчас: "
                        + options("ARENA", "Отдельная арена", "GLOBAL", "Обычные миры")
                                .getOrDefault(String.valueOf(e.get("scope")), "Ещё не выбрано"),
                () ->
                        pick(
                                p,
                                "Место проведения",
                                options("ARENA", "На отдельной арене", "GLOBAL", "В обычных мирах"),
                                s -> change(p, c, () -> c.plan.scope(s), back),
                                back));
        card(
                v,
                Material.MAP,
                "Сценарий",
                "Сейчас: "
                        + label("types", e.get("type"))
                        + ". Доступны все сценарии; текущие этапы сохранятся.",
                () ->
                        pick(
                                p,
                                "Выбери сценарий",
                                labels("types"),
                                s -> change(p, c, () -> c.plan.type(s), back),
                                back));
        number(
                v,
                p,
                c,
                "Длительность события, секунд",
                e,
                "duration-seconds",
                1,
                604800,
                false,
                "Общий срок события. Ограничения отдельных этапов задаются в задачах.",
                back);
        number(
                v,
                p,
                c,
                "Минимум игроков",
                e,
                "min-players",
                1,
                1000,
                false,
                "Сколько участников нужно для запуска.",
                back);
        number(
                v,
                p,
                c,
                "Максимум игроков",
                e,
                "max-players",
                1,
                1000,
                false,
                "Лимит участников.",
                back);
        choice(
                v,
                p,
                c,
                "Как считать прогресс",
                e,
                "quest-progress",
                options("PLAYER", "Каждый проходит сам", "TEAM", "Общая цель участников"),
                "Общая цель не означает команды островов.",
                back);
        if ("GLOBAL".equals(e.get("scope"))) {
            card(
                    v,
                    Material.GRASS_BLOCK,
                    "Выбрать миры",
                    String.valueOf(e.get("worlds")) + ". Пустой список — все миры.",
                    () -> worlds(p, c, back));
            choice(
                    v,
                    p,
                    c,
                    "Как вступать",
                    e,
                    "participation",
                    options(
                            "AUTO",
                            "Автоматически в выбранных мирах",
                            "MANUAL",
                            "По команде /event join"),
                    "",
                    back);
        }
        card(
                v,
                Material.TRIPWIRE_HOOK,
                "Головоломки с ответами",
                "Вопрос, варианты ответа, подсказка и пауза. Игрок отвечает через /event answer.",
                () -> puzzleList(p, c, back));
        e.putIfAbsent("vanilla-mob-drops", true);
        toggle(
                v,
                p,
                c,
                "Обычный дроп мобов",
                e,
                "vanilla-mob-drops",
                "Выключи, чтобы с мобов сценария не падали стандартные предметы. Награды VoidRift"
                        + " сохраняются.",
                back);
        e.putIfAbsent("navigation-mode", Boolean.TRUE.equals(e.get("navigation-compass")) ? "COMPASS" : "NONE");
        choice(
                v,
                p,
                c,
                "Навигация к текущей цели",
                e,
                "navigation-mode",
                options("NONE", "Выключена", "COMPASS", "Компас в инвентаре", "HUD", "Полоска сверху"),
                "Полоска показывает направление относительно взгляда и расстояние. Без ресурспака — упрощённый вид.",
                back);
        e.putIfAbsent("scenario-display", "CHAT");
        choice(v,p,c,"Текст текущего этапа",e,"scenario-display",
                options("CHAT","В чат","PANEL","Постоянная панель справа","BOTH","Панель и чат"),
                "Текущие указания постоянно видны без открытия чата. Длинный текст показывается страницами; будущие этапы не видны.",back);
        e.putIfAbsent("stage-notification", "DEFAULT");
        choice(v,p,c,"Сигнал смены задания",e,"stage-notification",
                options("DEFAULT","Как в config.yml","NONE","Выключено","TITLE","Текст в центре","SOUND","Только звук","BOTH","Текст и звук"),
                "Только при смене задания: сначала завершение, затем кратко новая задача. Счётчики не вызывают сигнал. Длительность и звук — в config.yml.",back);
        e.putIfAbsent("hint-display", "CHAT");
        choice(v, p, c, "Книги и дневник", e, "hint-display",
                options("CHAT", "Обычные книги и чат", "JOURNAL", "Дневник на экране", "BOTH", "Обычный вид и архив дневника"),
                "В дневнике только прочитанные книги и запрошенные подсказки, без целей и будущих записей. /event journal — открыть снова.",
                back);
        if (c.plan.arena()) {
            choice(
                    v,
                    p,
                    c,
                    "Куда вернуть после закрытия",
                    e,
                    "return-mode",
                    options("ORIGIN", "К месту входа; иначе на спаун", "SPAWN", "На спаун сервера"),
                    "Оставшиеся на арене участники возвращаются автоматически. Ушедших с локации не"
                            + " переносим.",
                    back);
            toggle(
                    v,
                    p,
                    c,
                    "Запрет естественного спавна",
                    e,
                    "block-natural-spawns",
                    "В зоне активного события не появляются природные мобы, патрули и подкрепления."
                            + " Мобы сценария разрешены.",
                    back);
            toggle(
                    v,
                    p,
                    c,
                    "Выход через портал",
                    e,
                    "exit-required",
                    "Необязательно. Выключи, если выход предусмотрен без портала; точка выхода"
                            + " исчезнет из мастера.",
                    back);
            if (Boolean.TRUE.equals(e.get("exit-required")))
                toggle(
                        v,
                        p,
                        c,
                        "Открывать выход после целей",
                        e,
                        "exit-opens-on-complete",
                        "Если выключено, выход доступен сразу.",
                        back);
        }
    }

    @SuppressWarnings("unchecked")
    private void worlds(Player p, Ctx c, Runnable back) {
        Map<String, Object> e = c.plan.event();
        List<String> selected = (List<String>) e.get("worlds");
        List<Choice> choices = new ArrayList<>();
        choices.add(
                new Choice(
                        "Все миры",
                        "Убрать ограничения по миру.",
                        Material.COMPASS,
                        () -> change(p, c, selected::clear, back)));
        for (World w : Bukkit.getWorlds())
            choices.add(
                    new Choice(
                            (selected.contains(w.getName()) ? "✓ " : "+ ") + w.getName(),
                            "Включить или исключить этот мир.",
                            Material.GRASS_BLOCK,
                            () ->
                                    change(
                                            p,
                                            c,
                                            () -> {
                                                if (!selected.remove(w.getName()))
                                                    selected.add(w.getName());
                                            },
                                            () -> worlds(p, c, back))));
        list(p, "Миры события", choices, 0, back);
    }

    private void fullEventFields(Player p, Ctx c, Runnable back) {
        View v = view(p, "Полные параметры события", back);
        Runnable again = () -> fullEventFields(p, c, back);
        for (Map<?, ?> row : catalog.getMapList("event-fields")) {
            List<?> f = (List<?>) row.get("fields");
            String path = String.valueOf(f.get(0)),
                    label = String.valueOf(f.get(1)),
                    type = String.valueOf(f.get(2));
            if (path.startsWith("extraction.") && !"EXTRACTION".equals(c.plan.event().get("type")))
                continue;
            Map<String, Object> parent = c.plan.event();
            String[] parts = path.split("\\.");
            for (int i = 0; i < parts.length - 1; i++) parent = m(parent, parts[i]);
            String key = parts[parts.length - 1];
            parent.putIfAbsent(key, f.get(3));
            final Map<String, Object> target = parent;
            if (type.equals("boolean"))
                toggle(v, p, c, label, target, key, "Параметр всего события.", again);
            else if (type.equals("number"))
                number(
                        v,
                        p,
                        c,
                        label,
                        target,
                        key,
                        ((Number) f.get(4)).doubleValue(),
                        ((Number) f.get(5)).doubleValue(),
                        false,
                        "Параметр всего события.",
                        again);
            else if (type.equals("text"))
                text(v, p, c, label, target, key, "Необязательная настройка всего события.", again);
            else
                card(
                        v,
                        Material.BOOK,
                        label,
                        String.valueOf(parent.get(key)),
                        () ->
                                prompt(
                                        p,
                                        label,
                                        "Значения через запятую. - очищает список.",
                                        value ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            List<Object> values = new ArrayList<>();
                                                            if (!value.equals("-"))
                                                                for (String part :
                                                                        value.split(",")) {
                                                                    if (type.equals("numbers")) {
                                                                        int n =
                                                                                Integer.parseInt(
                                                                                        part
                                                                                                .trim());
                                                                        if (n < 0 || n > 604800)
                                                                            throw new IllegalArgumentException(
                                                                                    "Числа от 0 до"
                                                                                        + " 604800.");
                                                                        values.add(n);
                                                                    } else values.add(part.trim());
                                                                }
                                                            target.put(key, values);
                                                        },
                                                        again),
                                        again));
        }
        card(
                v,
                Material.GOLD_NUGGET,
                "Очки за конкретного моба",
                "Отдельная стоимость каждого вида.",
                () -> scoreRules(p, c, m(m(c.plan.event(), "scoring"), "mobs"), again));
        card(
                v,
                Material.DIAMOND_ORE,
                "Очки за конкретный блок",
                "Стоимость добычи блока.",
                () -> scoreRules(p, c, m(m(c.plan.event(), "resource-race"), "blocks"), again));
        card(
                v,
                Material.DIAMOND,
                "Очки за конкретный предмет",
                "Стоимость подбора предмета.",
                () -> scoreRules(p, c, m(m(c.plan.event(), "resource-race"), "items"), again));
        card(
                v,
                Material.CHEST,
                "Награда за участие",
                "Выдача при завершении события.",
                () ->
                        eventRewardSet(
                                p,
                                c,
                                m(m(c.plan.event(), "rewards"), "participation"),
                                "Награда за участие",
                                again));
        card(
                v,
                Material.GOLD_BLOCK,
                "Награды за места",
                "Своя выдача за каждое место рейтинга.",
                () -> rankRewards(p, c, again));
        show(p, v);
    }

    private void eventRewardSet(
            Player p, Ctx c, Map<String, Object> rewards, String title, Runnable back) {
        View v = view(p, title, back);
        Runnable again = () -> eventRewardSet(p, c, rewards, title, back);
        number(v, p, c, "Деньги", rewards, "money", 0, 1e9, true, "", again);
        card(
                v,
                Material.COMMAND_BLOCK,
                "Команды",
                "Без /; ник: {player}.",
                () -> commands(p, c, rewards, again));
        show(p, v);
    }

    private void scoreRules(Player p, Ctx c, Map<String, Object> rules, Runnable back) {
        List<Choice> entries = new ArrayList<>();
        Runnable again = () -> scoreRules(p, c, rules, back);
        for (String key : new ArrayList<>(rules.keySet()))
            entries.add(
                    new Choice(
                            key,
                            String.valueOf(rules.get(key)) + " очков",
                            Material.GOLD_NUGGET,
                            () -> {
                                View v = view(p, key, again);
                                number(
                                        v,
                                        p,
                                        c,
                                        "Очки",
                                        rules,
                                        key,
                                        0,
                                        1e9,
                                        false,
                                        "",
                                        () -> scoreRules(p, c, rules, back));
                                card(
                                        v,
                                        Material.BARRIER,
                                        "Удалить правило",
                                        "Вернётся базовое значение очков.",
                                        () -> change(p, c, () -> rules.remove(key), again));
                                show(p, v);
                            }));
        entries.add(
                new Choice(
                        "Добавить правило",
                        "ID моба или материала Minecraft.",
                        Material.LIME_DYE,
                        () ->
                                prompt(
                                        p,
                                        "ID правила",
                                        "Латиница, цифры, _ или :",
                                        id ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            if (!id.matches("[A-Za-z0-9_:\\-]+"))
                                                                throw new IllegalArgumentException(
                                                                        "Некорректный ID");
                                                            rules.putIfAbsent(id, 1);
                                                        },
                                                        again),
                                        again)));
        list(p, "Правила очков", entries, 0, back);
    }

    private void rankRewards(Player p, Ctx c, Runnable back) {
        Map<String, Object> ranks = m(m(c.plan.event(), "rewards"), "top");
        Runnable again = () -> rankRewards(p, c, back);
        List<Choice> entries = new ArrayList<>();
        for (String key : ranks.keySet())
            entries.add(
                    new Choice(
                            "Место " + key,
                            "Деньги и команды за это место.",
                            Material.GOLD_BLOCK,
                            () -> eventRewardSet(p, c, m(ranks, key), "Место " + key, again)));
        entries.add(
                new Choice(
                        "Добавить место",
                        "Номер от 1 до 1000.",
                        Material.LIME_DYE,
                        () ->
                                prompt(
                                        p,
                                        "Номер места",
                                        "Целое число 1–1000.",
                                        value ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            int n = Integer.parseInt(value);
                                                            if (n < 1 || n > 1000)
                                                                throw new IllegalArgumentException(
                                                                        "Место: 1–1000");
                                                            m(ranks, String.valueOf(n));
                                                        },
                                                        again),
                                        again)));
        list(p, "Награды рейтинга", entries, 0, back);
    }

    private void admission(Player p, Ctx c, Runnable back) {
        Map<String, Object> a = m(c.plan.event(), "admission");
        View v = view(p, "Условия участия", back);
        Runnable again = () -> admission(p, c, back);
        number(
                v,
                p,
                c,
                "Вход открыт после старта, секунд",
                a,
                "join-window-seconds",
                0,
                604800,
                false,
                "0 — до конца события.",
                again);
        number(
                v,
                p,
                c,
                "Число входов за событие",
                a,
                "max-entries",
                0,
                1000,
                false,
                "0 — без ограничения. Прогресс при повторном входе сохраняется.",
                again);
        number(
                v,
                p,
                c,
                "Смертей до выбывания",
                a,
                "lives",
                0,
                1000,
                false,
                "0 — без ограничения. Перезаход жизни не восстанавливает.",
                again);
        if (a.get("conditions") instanceof Map) {
            card(
                    v,
                    Material.COMPARATOR,
                    "Условия входа",
                    "Права, уровень, мир и другие показатели.",
                    () -> scenarioAdmissionConditions(p, c, m(a, "conditions"), again));
            card(
                    v,
                    Material.BARRIER,
                    "Убрать условия входа",
                    "Лимиты входов и жизней сохранятся.",
                    () -> change(p, c, () -> a.remove("conditions"), again));
        } else
            card(
                    v,
                    Material.LIME_DYE,
                    "Добавить условия входа",
                    "Например право или минимальный уровень опыта.",
                    () ->
                            change(
                                    p,
                                    c,
                                    () -> {
                                        Map<String, Object> rule = ScenarioPlan.defaultCondition();
                                        Map<String, Object> leaf = l(rule, "rules").get(0);
                                        leaf.put("fact", "level");
                                        leaf.put("value", 0);
                                        a.put("conditions", rule);
                                    },
                                    again));
        show(p, v);
    }

    private void tasks(View v, Player p, Ctx c, Runnable back) {
        if ("ISLAND_WAR".equals(c.plan.event().get("type"))) {
            card(
                    v,
                    Material.BEACON,
                    "Правила войны островов",
                    "Победу определяет SkyBound. Цели конструктора в этом режиме не применяются.",
                    null);
            return;
        }
        card(
                v,
                Material.IRON_CHESTPLATE,
                "Условия участия",
                "Срок входа, число входов, жизни и ограничения доступа.",
                () -> admission(p, c, back));
        card(
                v,
                Material.BOOK,
                "Полные параметры события",
                "Объявления, очки, награды за участие и места, ограничения выдачи.",
                () -> fullEventFields(p, c, back));
        card(
                v,
                Material.BOOK,
                "Шаги события",
                c.plan.stages().size() + ". Настрой действия игрока и порядок прохождения.",
                () -> scenarioSteps(p, c, back));
        card(
                v,
                Material.REDSTONE,
                "Связи сценария",
                "Порядок, условия, таймеры, параллельные ветки и результаты.",
                () -> graph(p, c, back));
        card(
                v,
                Material.COMPARATOR,
                "Дополнительные действия",
                "Спавн мобов, очки за ресурсы, PvP и удержание зоны включаются отдельно.",
                () -> mechanics(p, c, back));
        choice(
                v,
                p,
                c,
                "Когда заканчивать",
                c.plan.event(),
                "finish-mode",
                options("OBJECTIVE", "После выполнения задач", "TIMER", "По общему таймеру"),
                "",
                back);
        choice(
                v,
                p,
                c,
                "Кто побеждает",
                c.plan.event(),
                "winner-mode",
                options("COMPLETERS", "Выполнившие задачи", "TOP_SCORE", "Лучшие по очкам"),
                "Для победителей по очкам выбери завершение по таймеру.",
                back);
    }

    private void goals(Player p, Ctx c, Map<String, Object> s, Runnable back) {
        List<Map<String, Object>> goals = l(s, "objectives");
        List<Choice> entries = new ArrayList<>();
        for (Map<String, Object> g : goals)
            entries.add(
                    new Choice(
                            label("goals", g.get("type")),
                            "Количество: " + g.get("amount") + ". Цель: " + value(g, "target"),
                            NativeIcons.choice(String.valueOf(g.get("type"))),
                            () -> goal(p, c, g, () -> goals(p, c, s, back))));
        entries.add(
                new Choice(
                        "Добавить цель",
                        "Все 32 типа действий доступны в каждом сценарии.",
                        Material.WRITABLE_BOOK,
                        () ->
                                pick(
                                        p,
                                        "Что должен сделать игрок",
                                        labels("goals"),
                                        type ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            if (goals.size() >= 16)
                                                                throw new IllegalArgumentException(
                                                                        "Максимум 16 целей в одном"
                                                                                + " этапе.");
                                                            Map<String, Object> g =
                                                                    new LinkedHashMap<>();
                                                            g.put("type", type);
                                                            g.put(
                                                                    "amount",
                                                                    Arrays.asList(
                                                                                            "SURVIVE_TIME",
                                                                                            "COMPLETE_BEFORE")
                                                                                    .contains(type)
                                                                            ? 60
                                                                            : 1);
                                                            if (type.equals("CUSTOM"))
                                                                g.put("target", "signal");
                                                            if (type.equals("REACH_LOCATION"))
                                                                g.put("target", "@finish");
                                                            goals.add(g);
                                                        },
                                                        () -> goals(p, c, s, back)),
                                        () -> goals(p, c, s, back))));
        entries.add(
                new Choice(
                        "Удалить цель",
                        "Выбери цель, которую нужно убрать.",
                        Material.BARRIER,
                        () -> {
                            Map<String, String> choices = new LinkedHashMap<>();
                            for (int i = 0; i < goals.size(); i++)
                                choices.put(
                                        String.valueOf(i),
                                        (i + 1) + ". " + label("goals", goals.get(i).get("type")));
                            pick(
                                    p,
                                    "Убрать цель",
                                    choices,
                                    key ->
                                            change(
                                                    p,
                                                    c,
                                                    () -> goals.remove(Integer.parseInt(key)),
                                                    () -> goals(p, c, s, back)),
                                    () -> goals(p, c, s, back));
                        }));
        list(p, "Цели этапа", entries, 0, back);
    }

    private void goal(Player p, Ctx c, Map<String, Object> g, Runnable back) {
        View v = view(p, label("goals", g.get("type")), back);
        Runnable again = () -> goal(p, c, g, back);
        String type = String.valueOf(g.get("type"));
        card(
                v,
                Material.MAP,
                "Действие",
                label("goals", g.get("type")),
                () ->
                        pick(
                                p,
                                "Что должен сделать игрок",
                                labels("goals"),
                                key ->
                                        change(
                                                p,
                                                c,
                                                () -> {
                                                    g.put("type", key);
                                                    g.remove("target");
                                                    if (!catalog.getStringList("itemGoals")
                                                            .contains(key))
                                                        g.remove("item-condition");
                                                    if (key.equals("REACH_LOCATION"))
                                                        g.put("target", "@finish");
                                                    if (key.equals("CUSTOM"))
                                                        g.put("target", "signal");
                                                },
                                                again),
                                again));
        number(
                v,
                p,
                c,
                Arrays.asList("SURVIVE_TIME", "COMPLETE_BEFORE", "SPEED_KILL").contains(type)
                        ? "Сколько секунд"
                        : "Сколько нужно выполнить",
                g,
                "amount",
                1,
                2147483647,
                false,
                type.equals("COMPLETE_BEFORE")
                        ? "За это время нужно выполнить основные цели этого этапа. Добавь,"
                                + " например, добычу или убийства."
                        : type.equals("MINE_BLOCK")
                                ? "Считаются разрушенные блоки, а не выпавшие предметы."
                                : "Количество действия, указанного в названии цели.",
                again);
        if (type.equals("MINE_BLOCK") || type.equals("PLACE_BLOCK"))
            card(
                    v,
                    Material.DIAMOND_PICKAXE,
                    type.equals("MINE_BLOCK") ? "Какой блок добыть" : "Какой блок поставить",
                    "Сейчас: " + value(g, "target"),
                    () ->
                            materials(
                                    p,
                                    true,
                                    key -> change(p, c, () -> g.put("target", key), again),
                                    again,
                                    ""));
        else if (Arrays.asList(
                        "KILL_MOBS", "KILL_BOSS", "KILL_ELITE", "LAST_HIT_BOSS", "SPEED_KILL")
                .contains(type))
            card(
                    v,
                    choiceIcon(p, g.containsKey("target") ? String.valueOf(g.get("target")) : ""),
                    "Каких мобов учитывать",
                    "Сейчас: "
                            + value(g, "target")
                            + ". Выбери вид Minecraft или ID моба сценария. Это условие цели, а не"
                            + " настройка появления мобов.",
                    () -> mobTargets(p, c, g, again));
        else if (Arrays.asList(
                        "COLLECT_ITEM",
                        "USE_ITEM",
                        "EAT_FOOD",
                        "CRAFT_ITEM",
                        "ENCHANT_ITEM",
                        "COLLECT_FROM_CHEST",
                        "COLLECT_FROM_MOB")
                .contains(type))
            card(
                    v,
                    Material.DIAMOND,
                    "Какой предмет",
                    "Сейчас: " + value(g, "target"),
                    () ->
                            materials(
                                    p,
                                    false,
                                    key -> change(p, c, () -> g.put("target", key), again),
                                    again,
                                    ""));
        else if (type.equals("REACH_LOCATION"))
            text(
                    v,
                    p,
                    c,
                    "Точка назначения",
                    g,
                    "target",
                    "Имя с @: например @finish. Координаты отметишь в игре на последнем шаге.",
                    again);
        else if (type.equals("CUSTOM"))
            text(
                    v,
                    p,
                    c,
                    "Сигнал механизма",
                    g,
                    "target",
                    "Это внешний сигнал плагина или команды progress. Рычаг сам не создаётся.",
                    again);
        else if (type.equals("USE_PORTAL"))
            choice(
                    v,
                    p,
                    c,
                    "Какие врата использовать",
                    g,
                    "target",
                    options("", "Любые врата", "entry", "Входные врата", "exit", "Выходные врата"),
                    "Выходные врата должны быть включены на первом шаге.",
                    again);
        if ("EXTRACTION".equals(c.plan.event().get("type"))
                && Arrays.asList("COLLECT_ITEM", "COLLECT_FROM_CHEST", "COLLECT_FROM_MOB")
                        .contains(type))
            card(
                    v,
                    Material.NETHER_STAR,
                    "Учитывать артефакт эвакуации",
                    "Использовать особый предмет этого события вместо обычного материала.",
                    () ->
                            change(
                                    p,
                                    c,
                                    () ->
                                            g.put(
                                                    "target",
                                                    m(m(c.plan.event(), "extraction"), "artifact")
                                                            .getOrDefault("target", "artifact")),
                                    again));
        if (catalog.getStringList("itemGoals").contains(type))
            card(
                    v,
                    Material.ENCHANTED_BOOK,
                    "Оружие, инструмент и чары",
                    "Задай, чем выполнить действие, и какие чары должны быть на предмете.",
                    () -> itemCondition(p, c, g, again));
        if (type.equals("REVIVE_PLAYER"))
            toggle(
                    v,
                    p,
                    c,
                    "Подключено внешнее возрождение",
                    m(c.plan.event(), "integrations"),
                    "revive",
                    "Нужен реальный вызов API возрождения от другого плагина. Мастер не создаёт"
                            + " нокаут.",
                    again);
        card(
                v,
                Material.MILK_BUCKET,
                "Любой предмет / моб",
                "Убрать ограничение на конкретный target.",
                () -> change(p, c, () -> g.remove("target"), again));
        show(p, v);
    }

    private void mobTargets(Player p, Ctx c, Map<String, Object> goal, Runnable back) {
        Map<String, String> choices = new LinkedHashMap<>();
        choices.put("", "Любой подходящий моб");
        for (Map<String, Object> mob : l(c.plan.data, "mobs"))
            choices.put(
                    String.valueOf(mob.get("id")),
                    label("mobs", mob.get("id"))
                            + (Boolean.TRUE.equals(mob.get("boss")) ? " • босс" : " • моб"));
        for (EntityType type : EntityType.values())
            if (type.isAlive() && type.isSpawnable() && !choices.containsKey(type.name()))
                choices.put(type.name(), label("mobs", type.name()));
        choices.put("_ID", "Указать другой ID");
        pick(
                p,
                "Какие мобы",
                choices,
                key -> {
                    if (key.equals("_ID"))
                        prompt(
                                p,
                                "ID моба",
                                "Например ZOMBIE или имя файла EliteMobs.",
                                s -> change(p, c, () -> goal.put("target", s), back),
                                back);
                    else change(p, c, () -> goal.put("target", key), back);
                },
                back);
    }

    private void materials(
            Player p, boolean blocks, Consumer<String> choose, Runnable back, String search) {
        List<Choice> entries = new ArrayList<>();
        entries.add(
                new Choice(
                        "Найти предмет / блок",
                        "Введи часть названия или ID, например iron.",
                        Material.COMPASS,
                        () ->
                                prompt(
                                        p,
                                        "Поиск",
                                        "Часть названия или ID. Знак - показывает все варианты.",
                                        s ->
                                                materials(
                                                        p,
                                                        blocks,
                                                        choose,
                                                        back,
                                                        s.equals("-") ? "" : s),
                                        back)));
        for (Material material : Material.values()) {
            if (material == Material.AIR
                    || material.isLegacy()
                    || !material.isItem()
                    || blocks && !material.isBlock()) continue;
            String title = label("blocks", material.name());
            if (!search.isEmpty()
                    && !material.name()
                            .toLowerCase(Locale.ROOT)
                            .contains(search.toLowerCase(Locale.ROOT))
                    && !title.toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT)))
                continue;
            entries.add(
                    new Choice(
                            title,
                            material.name() + ". Нажми, чтобы выбрать.",
                            material,
                            () -> choose.accept(material.name())));
        }
        list(p, blocks ? "Выбери блок" : "Выбери предмет", entries, 0, back);
    }

    private void itemCondition(Player p, Ctx c, Map<String, Object> g, Runnable back) {
        Map<String, Object> item = m(g, "item-condition");
        View v = view(p, "Чем выполнить действие", back);
        Runnable again = () -> itemCondition(p, c, g, back);
        Map<String, String> tools = labels("tools");
        tools.remove("_OTHER");
        choice(
                v,
                p,
                c,
                "Инструмент или оружие",
                item,
                "material",
                tools,
                "Можно выбрать категорию: любой меч, любая кирка и т. п.",
                again);
        card(
                v,
                Material.DIAMOND_PICKAXE,
                "Точный предмет",
                "Выбрать любой предмет Minecraft вместо категории.",
                () ->
                        materials(
                                p,
                                false,
                                key -> change(p, c, () -> item.put("material", key), again),
                                again,
                                ""));
        card(
                v,
                Material.ENCHANTED_BOOK,
                "Наличие зачарований",
                "Можно запретить чары, требовать любые или перечислить конкретные.",
                () ->
                        pick(
                                p,
                                "Зачарования",
                                options(
                                        "ANY",
                                        "Без ограничения",
                                        "NONE",
                                        "Без зачарований",
                                        "SOME",
                                        "С любыми чарами",
                                        "RULES",
                                        "С конкретными чарами"),
                                key ->
                                        change(
                                                p,
                                                c,
                                                () -> {
                                                    item.remove("enchanted");
                                                    if (!key.equals("RULES"))
                                                        item.remove("enchantments");
                                                    if (key.equals("NONE"))
                                                        item.put("enchanted", false);
                                                    if (key.equals("SOME"))
                                                        item.put("enchanted", true);
                                                },
                                                key.equals("RULES")
                                                        ? () -> enchantments(p, c, item, again)
                                                        : again),
                                again));
        card(
                v,
                Material.BOOK,
                "Настроить конкретные чары",
                "Уровень, точное совпадение или минимум; все чары или любые из списка.",
                () -> enchantments(p, c, item, again));
        card(
                v,
                Material.MILK_BUCKET,
                "Убрать условия предмета",
                "Действие засчитывается любым предметом.",
                () -> change(p, c, () -> g.remove("item-condition"), back));
        show(p, v);
    }

    private void enchantments(Player p, Ctx c, Map<String, Object> item, Runnable back) {
        List<Choice> entries = new ArrayList<>();
        List<Map<String, Object>> rules = l(item, "enchantments");
        for (Map<String, Object> rule : rules)
            entries.add(
                    new Choice(
                            label("enchantments", rule.get("id")),
                            "Уровень " + rule.get("level"),
                            Material.ENCHANTED_BOOK,
                            () ->
                                    enchantment(
                                            p,
                                            c,
                                            item,
                                            rule,
                                            () -> enchantments(p, c, item, back))));
        entries.add(
                new Choice(
                        "Добавить зачарование",
                        "Выбери чары из списка или укажи зарегистрированный ID.",
                        Material.ENCHANTED_BOOK,
                        () -> {
                            Map<String, String> options = labels("enchantments");
                            pick(
                                    p,
                                    "Какие чары",
                                    options,
                                    key -> {
                                        Consumer<String> add =
                                                id ->
                                                        change(
                                                                p,
                                                                c,
                                                                () -> {
                                                                    if (rules.size() >= 16)
                                                                        throw new IllegalArgumentException(
                                                                                "Максимум 16"
                                                                                    + " зачарований.");
                                                                    item.remove("enchanted");
                                                                    Map<String, Object> r =
                                                                            new LinkedHashMap<>();
                                                                    r.put("id", id);
                                                                    r.put("level", 1);
                                                                    r.put("comparison", "AT_LEAST");
                                                                    rules.add(r);
                                                                },
                                                                () ->
                                                                        enchantments(
                                                                                p, c, item, back));
                                        if (key.equals("_OTHER"))
                                            prompt(
                                                    p,
                                                    "ID зачарования",
                                                    "Например minecraft:fortune. Описание предмета"
                                                            + " с текстом чар не заменяет настоящее"
                                                            + " зачарование.",
                                                    add,
                                                    back);
                                        else add.accept(key);
                                    },
                                    back);
                        }));
        entries.add(
                new Choice(
                        "Все чары или любые",
                        "Сейчас: "
                                + ("ANY".equals(item.get("enchantments-match"))
                                        ? "Любое из списка"
                                        : "Все из списка"),
                        Material.COMPARATOR,
                        () ->
                                pick(
                                        p,
                                        "Совпадение чар",
                                        options(
                                                "ALL",
                                                "Требовать все чары",
                                                "ANY",
                                                "Хватит любых из списка"),
                                        s ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> item.put("enchantments-match", s),
                                                        () -> enchantments(p, c, item, back)),
                                        back)));
        list(p, "Требуемые зачарования", entries, 0, back);
    }

    private void enchantment(
            Player p, Ctx c, Map<String, Object> item, Map<String, Object> rule, Runnable back) {
        View v = view(p, label("enchantments", rule.get("id")), back);
        Runnable again = () -> enchantment(p, c, item, rule, back);
        number(
                v,
                p,
                c,
                "Уровень зачарования",
                rule,
                "level",
                1,
                32767,
                false,
                "Укажи требуемый уровень.",
                again);
        choice(
                v,
                p,
                c,
                "Как сравнивать уровень",
                rule,
                "comparison",
                options("AT_LEAST", "Не ниже указанного", "EXACT", "Ровно указанный"),
                "",
                again);
        card(
                v,
                Material.BARRIER,
                "Убрать зачарование",
                "Удалить только это правило.",
                () -> change(p, c, () -> l(item, "enchantments").remove(rule), back));
        show(p, v);
    }

    private void mechanics(Player p, Ctx c, Runnable back) {
        View v = view(p, "Дополнительные действия", back);
        Runnable again = () -> mechanics(p, c, back);
        Map<String, Object> e = c.plan.event(), mechanics = m(e, "mechanics");
        if (c.plan.arena())
            choice(
                    v,
                    p,
                    c,
                    "Способ появления мобов",
                    mechanics,
                    "mob-spawning",
                    labels("spawning"),
                    "Мобы и их точки задаются на третьем шаге.",
                    again);
        toggle(
                v,
                p,
                c,
                "Очки за добычу и предметы",
                mechanics,
                "resources",
                "Включить подсчёт очков за ресурсы.",
                again);
        if (Boolean.TRUE.equals(mechanics.get("resources"))) {
            Map<String, Object> rules = m(e, "resource-race");
            number(
                    v,
                    p,
                    c,
                    "Очков за блок",
                    rules,
                    "default-block-score",
                    0,
                    1000000,
                    false,
                    "Награда очками за один разрушенный блок.",
                    again);
            number(
                    v,
                    p,
                    c,
                    "Очков за предмет",
                    rules,
                    "default-item-score",
                    0,
                    1000000,
                    false,
                    "Очки за один подобранный предмет.",
                    again);
        }
        if (c.plan.arena()) {
            toggle(
                    v,
                    p,
                    c,
                    "Очки за PvP",
                    mechanics,
                    "pvp",
                    "Сражения должны быть разрешены в самом мире.",
                    again);
            if (Boolean.TRUE.equals(mechanics.get("pvp"))) {
                Map<String, Object> rules = m(e, "pvp");
                number(
                        v,
                        p,
                        c,
                        "Очков за убийство игрока",
                        rules,
                        "kill-score",
                        0,
                        1000000,
                        false,
                        "",
                        again);
                number(
                        v,
                        p,
                        c,
                        "Потеря очков за смерть",
                        rules,
                        "death-penalty",
                        0,
                        1000000,
                        false,
                        "",
                        again);
            }
            toggle(
                    v,
                    p,
                    c,
                    "Очки за удержание зоны",
                    mechanics,
                    "control",
                    "Центр зоны отметишь на последнем шаге.",
                    again);
            if (Boolean.TRUE.equals(mechanics.get("control"))) {
                Map<String, Object> rules = m(e, "control");
                number(
                        v,
                        p,
                        c,
                        "Радиус зоны, блоков",
                        rules,
                        "radius",
                        1,
                        256,
                        true,
                        "Расстояние от центра удержания.",
                        again);
                number(
                        v,
                        p,
                        c,
                        "Очков в секунду",
                        rules,
                        "score-per-second",
                        0,
                        1000000,
                        false,
                        "",
                        again);
                number(
                        v,
                        p,
                        c,
                        "Сколько игроков получают очки",
                        rules,
                        "max-scoring-players",
                        1,
                        1000,
                        false,
                        "Лимит одновременно получающих очки в зоне.",
                        again);
                toggle(
                        v,
                        p,
                        c,
                        "Останавливать очки при соперниках",
                        rules,
                        "contested-stops-scoring",
                        "Если соперники спорят за точку, очки не начисляются.",
                        again);
            }
        }
        show(p, v);
    }

    private void portalFields(Player p, Ctx c, Map<String, Object> settings, Runnable back) {
        View v = view(p, "Параметры портала", back);
        Runnable again = () -> portalFields(p, c, settings, back);
        for (Map<?, ?> row : catalog.getMapList("portal-fields")) {
            List<?> f = (List<?>) row.get("fields");
            String key = String.valueOf(f.get(0)),
                    label = String.valueOf(f.get(1)),
                    type = String.valueOf(f.get(2));
            if (type.equals("number"))
                number(
                        v,
                        p,
                        c,
                        label,
                        settings,
                        key,
                        ((Number) f.get(4)).doubleValue(),
                        ((Number) f.get(5)).doubleValue(),
                        !key.equals("preview-seconds"),
                        "",
                        again);
            else
                text(
                        v,
                        p,
                        c,
                        label,
                        settings,
                        key,
                        "Необязательно, допустимое имя Minecraft.",
                        again);
        }
        show(p, v);
    }

    private void spatialPortals(Player p, Ctx c, Runnable back) {
        Map<String, Object> options = m(c.plan.data, "arena-options");
        List<Map<String, Object>> portals = l(options, "portals");
        List<Choice> entries = new ArrayList<>();
        Runnable again = () -> spatialPortals(p, c, back);
        for (String key : Arrays.asList("entry", "exit"))
            entries.add(
                    new Choice(
                            key.equals("entry") ? "Основной вход" : "Основной выход",
                            "Радиус, частицы, звук и предпросмотр.",
                            Material.ENDER_PEARL,
                            () -> portalFields(p, c, m(options, key + "-portal"), again)));
        for (Map<String, Object> portal : portals)
            entries.add(
                    new Choice(
                            String.valueOf(portal.get("id")),
                            String.valueOf(portal.get("type")),
                            Material.ENDER_EYE,
                            () -> spatialPortal(p, c, portal, again)));
        entries.add(
                new Choice(
                        "Добавить портал",
                        "Вход, выход, переход внутри арены или случайная позиция.",
                        Material.LIME_DYE,
                        () ->
                                prompt(
                                        p,
                                        "ID портала",
                                        "Строчная латиница, цифры, _ и -, до 32 символов.",
                                        id ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            if (!id.matches(
                                                                            "[a-z0-9][a-z0-9_-]{0,31}")
                                                                    || portals.stream()
                                                                            .anyMatch(
                                                                                    x ->
                                                                                            id
                                                                                                    .equals(
                                                                                                            x
                                                                                                                    .get(
                                                                                                                            "id")))
                                                                    || portals.size() >= 16)
                                                                throw new IllegalArgumentException(
                                                                        "Нужен уникальный ID; до 16"
                                                                                + " порталов.");
                                                            Map<String, Object> portal =
                                                                    new LinkedHashMap<>();
                                                            portal.put("id", id);
                                                            portal.put("type", "ENTRY");
                                                            portal.put("positions", 1);
                                                            portal.put("destination", "ARRIVAL");
                                                            portals.add(portal);
                                                        },
                                                        again),
                                        again)));
        list(p, "Порталы события", entries, 0, back);
    }

    private void spatialPortal(Player p, Ctx c, Map<String, Object> portal, Runnable back) {
        Runnable again = () -> spatialPortal(p, c, portal, back);
        View v = view(p, "Портал " + portal.get("id"), back);
        card(
                v,
                Material.ENDER_EYE,
                "Тип портала",
                String.valueOf(portal.get("type")),
                () ->
                        pick(
                                p,
                                "Тип портала",
                                catalogOptions("portal-types"),
                                type ->
                                        change(
                                                p,
                                                c,
                                                () -> {
                                                    portal.put("type", type);
                                                    if (!type.equals("DYNAMIC"))
                                                        portal.put("positions", 1);
                                                },
                                                again),
                                again));
        choice(
                v,
                p,
                c,
                "Назначение",
                portal,
                "destination",
                options(
                        "ARRIVAL",
                        "Основное место прибытия",
                        "RETURN",
                        "Основной вход снаружи",
                        "POINT",
                        "Своя точка"),
                "Все точки отметишь на шаге привязки.",
                again);
        if ("DYNAMIC".equals(portal.get("type")))
            number(
                    v,
                    p,
                    c,
                    "Количество возможных позиций",
                    portal,
                    "positions",
                    1,
                    16,
                    false,
                    "Позиции должны быть в одном мире.",
                    again);
        card(
                v,
                Material.COMPARATOR,
                "Внешний вид и срабатывание",
                "Радиус, частицы, звук и предпросмотр.",
                () -> portalFields(p, c, portal, again));
        card(
                v,
                Material.BARRIER,
                "Удалить портал",
                "Точки других порталов сохранятся.",
                () ->
                        change(
                                p,
                                c,
                                () -> l(m(c.plan.data, "arena-options"), "portals").remove(portal),
                                back));
        show(p, v);
    }

    private void extraControlPoints(Player p, Ctx c, Runnable back) {
        List<Map<String, Object>> points = l(m(c.plan.data, "arena-options"), "control-points");
        Runnable again = () -> extraControlPoints(p, c, back);
        List<Choice> entries = new ArrayList<>();
        for (Map<String, Object> point : points)
            entries.add(
                    new Choice(
                            String.valueOf(point.get("id")),
                            "Радиус: " + point.getOrDefault("radius", 4),
                            Material.BEACON,
                            () -> {
                                View v = view(p, "Точка " + point.get("id"), again);
                                number(
                                        v,
                                        p,
                                        c,
                                        "Радиус",
                                        point,
                                        "radius",
                                        1,
                                        256,
                                        true,
                                        "",
                                        () -> extraControlPoints(p, c, back));
                                card(
                                        v,
                                        Material.BARRIER,
                                        "Удалить точку",
                                        "Основная точка остаётся.",
                                        () -> change(p, c, () -> points.remove(point), again));
                                show(p, v);
                            }));
        entries.add(
                new Choice(
                        "Добавить точку удержания",
                        "Механику удержания включи в действиях события.",
                        Material.LIME_DYE,
                        () ->
                                prompt(
                                        p,
                                        "ID точки",
                                        "Строчная латиница, цифры, _ и -, кроме main.",
                                        id ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            if (!id.matches(
                                                                            "[a-z0-9][a-z0-9_-]{0,31}")
                                                                    || id.equals("main")
                                                                    || points.size() >= 16
                                                                    || points.stream()
                                                                            .anyMatch(
                                                                                    x ->
                                                                                            id
                                                                                                    .equals(
                                                                                                            x
                                                                                                                    .get(
                                                                                                                            "id"))))
                                                                throw new IllegalArgumentException(
                                                                        "Уникальный ID; до 16"
                                                                                + " дополнительных"
                                                                                + " точек.");
                                                            Map<String, Object> point =
                                                                    new LinkedHashMap<>();
                                                            point.put("id", id);
                                                            point.put("radius", 4);
                                                            points.add(point);
                                                        },
                                                        again),
                                        again)));
        list(p, "Точки удержания", entries, 0, back);
    }

    private void arenaOptions(Player p, Ctx c, Runnable back) {
        Map<String, Object> options = m(c.plan.data, "arena-options"),
                mods = m(options, "modifiers");
        Runnable again = () -> arenaOptions(p, c, back);
        View v = view(p, "Правила арены", back);
        card(
                v,
                Material.ENDER_EYE,
                "Порталы события",
                "Все четыре типа порталов и параметры срабатывания.",
                () -> spatialPortals(p, c, back));
        card(
                v,
                Material.BEACON,
                "Дополнительные точки удержания",
                "Радиус и отдельная привязка каждой точки.",
                () -> extraControlPoints(p, c, back));
        mods.putIfAbsent("mode", "INHERIT");
        mods.putIfAbsent("enabled", true);
        number(
                v,
                p,
                c,
                "Убрать сундуки после события, секунд",
                options,
                "loot-cleanup-delay-seconds",
                0,
                86400,
                false,
                "0 — сразу; обычно 60 секунд.",
                again);
        toggle(
                v,
                p,
                c,
                "Применять модификаторы",
                mods,
                "enabled",
                "Общий переключатель модификаторов арены.",
                again);
        choice(
                v,
                p,
                c,
                "Режим модификаторов",
                mods,
                "mode",
                options(
                        "INHERIT",
                        "Наследовать",
                        "DISABLED",
                        "Отключить",
                        "FIXED",
                        "Постоянный набор",
                        "RANDOM",
                        "Случайный набор"),
                "Усложнения принадлежат арене.",
                again);
        if ("FIXED".equals(mods.get("mode")))
            card(
                    v,
                    Material.POTION,
                    "Постоянные модификаторы",
                    "Выбрать набор.",
                    () -> modifierNames(p, c, mods, "fixed", again));
        if ("RANDOM".equals(mods.get("mode"))) {
            Map<String, Object> r = m(mods, "random");
            r.putIfAbsent("chance", 1D);
            r.putIfAbsent("min-count", 0);
            r.putIfAbsent("max-count", 2);
            number(
                    v,
                    p,
                    c,
                    "Общий шанс 0–1",
                    r,
                    "chance",
                    0,
                    1,
                    true,
                    "0.25 = 25 процентов.",
                    again);
            number(v, p, c, "Минимум модификаторов", r, "min-count", 0, 8, false, "", again);
            number(v, p, c, "Максимум модификаторов", r, "max-count", 0, 8, false, "", again);
            card(
                    v,
                    Material.POTION,
                    "Разрешённые модификаторы",
                    "Пустой список — все типы с шансами ниже.",
                    () -> modifierNames(p, c, r, "allowed", again));
            Object allowed = r.get("allowed");
            if (!(allowed instanceof List) || ((List<?>) allowed).isEmpty()) {
                boolean defaultEnabled = !r.containsKey("types");
                Map<String, Object> types = m(r, "types");
                for (String id : catalogOptions("modifiers").keySet()) {
                    boolean present = types.containsKey(id);
                    Map<String, Object> type = m(types, id);
                    type.putIfAbsent("enabled", present || defaultEnabled);
                    type.putIfAbsent("chance", 1D);
                    card(
                            v,
                            Material.POTION,
                            catalogOptions("modifiers").get(id),
                            "Включение и шанс типа.",
                            () -> {
                                View t = view(p, catalogOptions("modifiers").get(id), again);
                                toggle(
                                        t,
                                        p,
                                        c,
                                        "Участвует в выборе",
                                        type,
                                        "enabled",
                                        "",
                                        () -> arenaOptions(p, c, back));
                                number(
                                        t,
                                        p,
                                        c,
                                        "Шанс типа 0–1",
                                        type,
                                        "chance",
                                        0,
                                        1,
                                        true,
                                        "0.25 = 25 процентов.",
                                        () -> arenaOptions(p, c, back));
                                show(p, t);
                            });
                }
            }
        }
        show(p, v);
    }

    @SuppressWarnings("unchecked")
    private void modifierNames(
            Player p, Ctx c, Map<String, Object> owner, String key, Runnable back) {
        if (!(owner.get(key) instanceof List)) owner.put(key, new ArrayList<>());
        List<String> names = (List<String>) owner.get(key);
        List<Choice> entries = new ArrayList<>();
        Runnable again = () -> modifierNames(p, c, owner, key, back);
        for (Map.Entry<String, String> type : catalogOptions("modifiers").entrySet())
            entries.add(
                    new Choice(
                            (names.contains(type.getKey()) ? "✓ " : "○ ") + type.getValue(),
                            "Нажми для переключения.",
                            Material.POTION,
                            () ->
                                    change(
                                            p,
                                            c,
                                            () -> {
                                                if (!names.remove(type.getKey()))
                                                    names.add(type.getKey());
                                            },
                                            again)));
        list(p, "Модификаторы", entries, 0, back);
    }

    private boolean explicitSpawns(NativePlan plan) {
        Object raw = plan.event().get("graph");
        if (!(raw instanceof Map) || Boolean.FALSE.equals(((Map<?, ?>) raw).get("enabled")))
            return false;
        Object nodes = ((Map<?, ?>) raw).get("nodes");
        if (!(nodes instanceof List)) return false;
        for (Object node : (List<?>) nodes)
            if (node instanceof Map && "SPAWN_MOBS".equals(((Map<?, ?>) node).get("type")))
                return true;
        return false;
    }

    private void spawnSettings(Player p, Ctx c, Runnable back) {
        View v = view(p, "Появление мобов", back);
        Runnable again = () -> spawnSettings(p, c, back);
        Map<String, Object> settings = m(c.plan.data, "arena-settings");
        number(
                v,
                p,
                c,
                "Максимум обычных мобов",
                settings,
                "max-mobs",
                1,
                10000,
                false,
                "Общий предел одновременно живых обычных мобов.",
                again);
        if (explicitSpawns(c.plan)) {
            number(
                    v,
                    p,
                    c,
                    "Максимум боссов одновременно",
                    settings,
                    "boss-count",
                    0,
                    10000,
                    false,
                    "0 — по настроенным группам. В череде боссы всё равно выходят по одному.",
                    again);
            number(
                    v,
                    p,
                    c,
                    "Пауза между пополнениями, секунд",
                    settings,
                    "interval",
                    1,
                    3600,
                    false,
                    "Частота проверки очередей и натиска. Порции и момент появления задаются в"
                            + " шагах.",
                    again);
            card(
                    v,
                    Material.COMMAND_BLOCK,
                    "Появления задаются в этапах",
                    "Один раз или натиск до задания. Автоматические начальные группы здесь не"
                            + " применяются.",
                    () -> scenarioSteps(p, c, back));
            show(p, v);
            return;
        }
        number(
                v,
                p,
                c,
                "Дополнительно за игрока",
                settings,
                "scale",
                0,
                1000,
                false,
                "На сколько увеличивать предел за каждого участника.",
                again);
        number(
                v,
                p,
                c,
                "Пауза между появлениями, секунд",
                settings,
                "interval",
                1,
                3600,
                false,
                "Как часто создавать следующую группу.",
                again);
        number(
                v,
                p,
                c,
                "Мобов в начале: минимум",
                settings,
                "initial-min",
                0,
                10000,
                false,
                "Начальная случайная группа.",
                again);
        number(
                v,
                p,
                c,
                "Мобов в начале: максимум",
                settings,
                "initial-max",
                0,
                10000,
                false,
                "Не меньше минимума.",
                again);
        number(
                v,
                p,
                c,
                "За один цикл: минимум",
                settings,
                "cycle-min",
                0,
                10000,
                false,
                "Сколько создавать после паузы.",
                again);
        number(
                v,
                p,
                c,
                "За один цикл: максимум",
                settings,
                "cycle-max",
                0,
                10000,
                false,
                "Не меньше минимума.",
                again);
        card(
                v,
                Material.WITHER_SKELETON_SKULL,
                "Появление босса и помощников",
                "Отдельные правила боя с боссом.",
                () -> bossSpawns(p, c, again));
        show(p, v);
    }

    private void bossSpawns(Player p, Ctx c, Runnable back) {
        View v = view(p, "Босс и помощники", back);
        Runnable again = () -> bossSpawns(p, c, back);
        Map<String, Object> settings = m(c.plan.data, "arena-settings");
        toggle(
                v,
                p,
                c,
                "Создавать босса сразу",
                settings,
                "boss-on-start",
                "Выключение блокирует автоспавн в бою и раше. Для босса на этапе выбери способ"
                        + " «Мобы и боссы по этапам».",
                again);
        number(
                v,
                p,
                c,
                "Сколько боссов",
                settings,
                "boss-count",
                0,
                10000,
                false,
                "0 — использовать все настроенные виды боссов.",
                again);
        number(
                v,
                p,
                c,
                "Помощников в начале: минимум",
                settings,
                "minions-initial-min",
                0,
                10000,
                false,
                "",
                again);
        number(
                v,
                p,
                c,
                "Помощников в начале: максимум",
                settings,
                "minions-initial-max",
                0,
                10000,
                false,
                "Не меньше минимума.",
                again);
        number(
                v,
                p,
                c,
                "Помощников за цикл: минимум",
                settings,
                "minions-cycle-min",
                0,
                10000,
                false,
                "",
                again);
        number(
                v,
                p,
                c,
                "Помощников за цикл: максимум",
                settings,
                "minions-cycle-max",
                0,
                10000,
                false,
                "Не меньше минимума.",
                again);
        show(p, v);
    }

    private void mobs(View v, Player p, Ctx c, Runnable back) {
        if (!c.plan.arena()) {
            card(
                    v,
                    Material.COMPASS,
                    "Спавны здесь не настраиваются",
                    "Для обычных миров задай вид моба в цели. Для отдельного спавна выбери арену на"
                            + " первом шаге.",
                    null);
            return;
        }
        card(
                v,
                Material.POTION,
                "Модификаторы и уборка сундуков",
                "Все усложнения арены и срок уборки наград.",
                () -> arenaOptions(p, c, back));
        choice(
                v,
                p,
                c,
                "Способ появления мобов",
                m(c.plan.event(), "mechanics"),
                "mob-spawning",
                labels("spawning"),
                "Волны, босс сразу, боссы по очереди или появление по этапам.",
                back);
        card(
                v,
                Material.SPAWNER,
                "Мобы и боссы",
                "Добавлено видов: "
                        + l(c.plan.data, "mobs").size()
                        + ". Источник и роль выбираются независимо.",
                () -> mobList(p, c, back));
        card(
                v,
                Material.CLOCK,
                "Лимиты и частота появления",
                "Сколько мобов создавать и с какой паузой.",
                () -> spawnSettings(p, c, back));
    }

    private void mobList(Player p, Ctx c, Runnable back) {
        List<Map<String, Object>> mobs = l(c.plan.data, "mobs");
        List<Choice> choices = new ArrayList<>();
        for (Map<String, Object> mob : mobs)
            choices.add(
                    new Choice(
                            SpawnGroups.label(mob),
                            "Точек: "
                                    + SpawnGroups.points(mob)
                                    + " • "
                                    + value(mob, "spawn-mode")
                                    + " • "
                                    + value(mob, "provider")
                                    + " • "
                                    + (Boolean.TRUE.equals(mob.get("boss"))
                                            ? "Босс"
                                            : "Обычный моб"),
                            NativeIcons.mob(
                                    String.valueOf(mob.get("id")),
                                    mob.containsKey("elite-level")
                                            ? "VANILLA"
                                            : String.valueOf(mob.get("provider")),
                                    Boolean.TRUE.equals(mob.get("boss"))),
                            () -> mob(p, c, mob, () -> mobList(p, c, back))));
        choices.add(
                new Choice(
                        "Добавить моба",
                        "Minecraft, EliteMobs или MythicMobs.",
                        Material.ZOMBIE_HEAD,
                        () ->
                                change(
                                        p,
                                        c,
                                        () -> {
                                            if (mobs.size() >= 32)
                                                throw new IllegalArgumentException(
                                                        "Максимум 32 типа мобов.");
                                            Map<String, Object> mob = new LinkedHashMap<>();
                                            mob.put("id", "");
                                            mob.put("provider", "VANILLA");
                                            mob.put("group-id", SpawnGroups.nextId(mobs));
                                            mob.put("boss", false);
                                            mob.put("wave", 0);
                                            mob.put("weight", 1);
                                            mobs.add(mob);
                                            Map<String, Object> mechanics =
                                                    m(c.plan.event(), "mechanics");
                                            if ("NONE".equals(mechanics.get("mob-spawning")))
                                                mechanics.put("mob-spawning", "DUNGEON_RUN");
                                        },
                                        () ->
                                                mob(
                                                        p,
                                                        c,
                                                        mobs.get(mobs.size() - 1),
                                                        () -> mobList(p, c, back)))));
        list(p, "Мобы события", choices, 0, back);
    }

    private void entityTypes(Player p, Consumer<String> choose, Runnable back) {
        List<Choice> entries = new ArrayList<>();
        for (EntityType type : EntityType.values())
            if (type.isAlive() && type.isSpawnable())
                entries.add(
                        new Choice(
                                label("mobs", type.name()),
                                type.name(),
                                NativeIcons.mob(type.name(), "VANILLA", false),
                                () -> choose.accept(type.name())));
        list(p, "Выбери вид моба", entries, 0, back);
    }

    private void mob(Player p, Ctx c, Map<String, Object> mob, Runnable back) {
        View v = view(p, "Настройка моба", back);
        Runnable again = () -> mob(p, c, mob, back);
        String provider = String.valueOf(mob.getOrDefault("provider", "VANILLA"));
        text(v, p, c, "Имя моба в игре", mob, "name", "Необязательно, цвет через &.", again);
        text(
                v,
                p,
                c,
                "Название группы",
                mob,
                "group-name",
                "Для администратора: например, Стража ворот. Имя над головой задаётся отдельно.",
                again);
        card(
                v,
                Material.COMPASS,
                "Количество точек спавна",
                "Сейчас: " + SpawnGroups.points(mob) + ". Это позиции, не количество мобов.",
                () ->
                        prompt(
                                p,
                                "Количество точек спавна",
                                "Введи число от 1 до 9.",
                                value -> {
                                    int count = Integer.parseInt(value);
                                    if (count < 1 || count > 9)
                                        throw new IllegalArgumentException(
                                                "Нужно от 1 до 9 точек.");
                                    change(p, c, () -> mob.put("extra-spawns", count - 1), again);
                                },
                                again));
        choice(
                v,
                p,
                c,
                "Как выбирать точки",
                mob,
                "spawn-mode",
                options(
                        "RANDOM",
                        "Случайная точка",
                        "ROUND_ROBIN",
                        "По очереди",
                        "ALL",
                        "Во всех точках за цикл"),
                "Обычные мобы: общий лимит и количество сохраняются. Боссы: по одному на точку, в"
                        + " череде — последовательно.",
                again);
        card(
                v,
                Material.WRITABLE_BOOK,
                "Копировать группу",
                "Такой же моб с отдельными позициями.",
                () ->
                        change(
                                p,
                                c,
                                () -> {
                                    List<Map<String, Object>> groups = l(c.plan.data, "mobs");
                                    if (groups.size() >= 32)
                                        throw new IllegalArgumentException("Максимум 32 группы.");
                                    Map<String, Object> copy = NativePlan.copy(mob);
                                    copy.put("group-id", SpawnGroups.nextId(groups));
                                    String title = SpawnGroups.label(mob) + " — копия";
                                    copy.put(
                                            "group-name",
                                            title.substring(0, Math.min(title.length(), 128)));
                                    groups.add(copy);
                                },
                                () -> mobList(p, c, back)));
        card(
                v,
                NativeIcons.mob(
                        String.valueOf(mob.get("id")),
                        mob.containsKey("elite-level") ? "VANILLA" : provider,
                        Boolean.TRUE.equals(mob.get("boss"))),
                "Источник моба",
                options(
                                "VANILLA",
                                "Minecraft",
                                "ELITEMOBS",
                                "EliteMobs",
                                "MYTHICMOBS",
                                "MythicMobs")
                        .get(provider),
                () ->
                        pick(
                                p,
                                "Источник моба",
                                options(
                                        "VANILLA",
                                        "Minecraft",
                                        "ELITEMOBS",
                                        "EliteMobs",
                                        "MYTHICMOBS",
                                        "MythicMobs"),
                                key ->
                                        change(
                                                p,
                                                c,
                                                () -> {
                                                    mob.put("provider", key);
                                                    mob.put("id", "");
                                                    mob.remove("model-id");
                                                    mob.remove("elite-level");
                                                    if (key.equals("ELITEMOBS"))
                                                        mob.put("elite-level", 10);
                                                },
                                                again),
                                again));
        if (provider.equals("ELITEMOBS"))
            card(
                    v,
                    Material.ENCHANTED_BOOK,
                    "Какой моб EliteMobs",
                    mob.containsKey("elite-level")
                            ? "Обычный элитный моб: вид и уровень"
                            : "Моб из файла custombosses. Он не обязан быть боссом в событии.",
                    () ->
                            pick(
                                    p,
                                    "Вариант EliteMobs",
                                    options(
                                            "NORMAL",
                                            "Обычный элитный моб",
                                            "CUSTOM",
                                            "Моб из файла EliteMobs"),
                                    key ->
                                            change(
                                                    p,
                                                    c,
                                                    () -> {
                                                        mob.put("id", "");
                                                        mob.remove("elite-level");
                                                        if (key.equals("NORMAL"))
                                                            mob.put("elite-level", 10);
                                                    },
                                                    again),
                                    again));
        if (provider.equals("VANILLA") || mob.containsKey("elite-level"))
            card(
                    v,
                    NativeIcons.mob(String.valueOf(mob.get("id")), "VANILLA", false),
                    "Вид моба",
                    "Сейчас: " + label("mobs", mob.get("id")),
                    () ->
                            entityTypes(
                                    p,
                                    key -> change(p, c, () -> mob.put("id", key), again),
                                    again));
        else
            text(
                    v,
                    p,
                    c,
                    provider.equals("ELITEMOBS") ? "Файл моба EliteMobs" : "ID моба MythicMobs",
                    mob,
                    "id",
                    provider.equals("ELITEMOBS")
                            ? "Точное имя файла с .yml из custombosses. Роль выбирается отдельно."
                            : "Внутренний ID настроенного моба MythicMobs.",
                    again);
        if (mob.containsKey("elite-level"))
            number(
                    v,
                    p,
                    c,
                    "Уровень элитного моба",
                    mob,
                    "elite-level",
                    1,
                    1000,
                    false,
                    "Файл кастомного моба не нужен.",
                    again);
        if (provider.equals("VANILLA"))
            text(
                    v,
                    p,
                    c,
                    "Модель FreeMinecraftModels",
                    mob,
                    "model-id",
                    "Необязательно: ID установленной модели. Знак - убирает модель.",
                    again);
        toggle(
                v,
                p,
                c,
                "Считать боссом события",
                mob,
                "boss",
                "Босс участвует в целях босса и отдельной выдаче его награды.",
                again);
        String spawn =
                String.valueOf(
                        m(c.plan.event(), "mechanics").getOrDefault("mob-spawning", "INHERIT"));
        if (!explicitSpawns(c.plan)
                && (spawn.equals("WAVE_SURVIVAL")
                        || spawn.equals("INHERIT")
                                && "WAVE_SURVIVAL".equals(c.plan.event().get("type"))))
            number(
                    v,
                    p,
                    c,
                    "На какой волне появляется",
                    mob,
                    "wave",
                    0,
                    10000,
                    false,
                    "0 — подходит для любой волны.",
                    again);
        if (!explicitSpawns(c.plan) && !Boolean.TRUE.equals(mob.get("boss")))
            number(
                    v,
                    p,
                    c,
                    "Как часто выбирать моба",
                    mob,
                    "weight",
                    0,
                    10000,
                    false,
                    "0 исключает обычного моба. 10 выбирается чаще, чем 1.",
                    again);
        card(
                v,
                Material.BARRIER,
                "Удалить этого моба",
                "Остальные виды и их точки не меняются.",
                () -> change(p, c, () -> l(c.plan.data, "mobs").remove(mob), back));
        show(p, v);
    }

    private void rewards(View v, Player p, Ctx c, Runnable back) {
        if ("ISLAND_WAR".equals(c.plan.event().get("type"))) {
            card(
                    v,
                    Material.BEACON,
                    "Награда войны островов",
                    "Передача сердец и победа задаются правилами SkyBound. Общие награды не"
                            + " применяются.",
                    null);
            return;
        }
        Map<String, Object> rewards = m(c.plan.event(), "rewards");
        number(
                v,
                p,
                c,
                "Деньги за выполнение",
                rewards,
                "money",
                0,
                1000000000,
                true,
                "За успешное выполнение события. Нужна подключённая экономика.",
                back);
        if ("EXTRACTION".equals(c.plan.event().get("type")))
            card(
                    v,
                    Material.NETHER_STAR,
                    "Артефакт эвакуации",
                    "Какой особый предмет найти и вынести из события.",
                    () -> artifact(p, c, back));
        card(
                v,
                Material.COMMAND_BLOCK,
                "Команды за выполнение",
                "Можно выдать предметы, валюту или другую награду. Ник игрока: {player}.",
                () -> commands(p, c, rewards, back));
        if (c.plan.arena()) {
            card(
                    v,
                    Material.CHEST,
                    "Сундуки на арене",
                    "Содержимое, личный или общий запас, количество случайных наград.",
                    () -> chests(p, c, back));
            card(
                    v,
                    Material.ENDER_CHEST,
                    "Награда за босса",
                    "Получатель по урону или последнему удару, фэнтези-сундук и другие способы"
                            + " выдачи.",
                    () -> bossRewards(p, c, back));
        }
    }

    private void artifact(Player p, Ctx c, Runnable back) {
        Map<String, Object> a = m(m(c.plan.event(), "extraction"), "artifact");
        a.putIfAbsent("material", "NETHER_STAR");
        a.putIfAbsent("target", "artifact");
        a.putIfAbsent("name", "Реликт Бездны");
        View v = view(p, "Артефакт эвакуации", back);
        Runnable again = () -> artifact(p, c, back);
        card(
                v,
                icon(value(a, "material")),
                "Предмет артефакта",
                value(a, "material"),
                () ->
                        materials(
                                p,
                                false,
                                key -> change(p, c, () -> a.put("material", key), again),
                                again,
                                ""));
        text(v, p, c, "Название артефакта", a, "name", "Название, которое увидит игрок.", again);
        text(
                v,
                p,
                c,
                "ID артефакта для целей",
                a,
                "target",
                "Например artifact. В целях сбора выбери «Учитывать артефакт эвакуации».",
                again);
        show(p, v);
    }

    @SuppressWarnings("unchecked")
    private void commands(Player p, Ctx c, Map<String, Object> rewards, Runnable back) {
        List<String> commands =
                (List<String>) rewards.computeIfAbsent("commands", key -> new ArrayList<String>());
        List<Choice> choices = new ArrayList<>();
        for (int i = 0; i < commands.size(); i++) {
            final int index = i;
            choices.add(
                    new Choice(
                            commands.get(i),
                            "Нажми, чтобы удалить эту команду. Изменение можно отменить.",
                            Material.PAPER,
                            () ->
                                    change(
                                            p,
                                            c,
                                            () -> commands.remove(index),
                                            () -> commands(p, c, rewards, back))));
        }
        choices.add(
                new Choice(
                        "Добавить команду награды",
                        "Без начального /. Ник: {player}. Выполняется сервером.",
                        Material.COMMAND_BLOCK,
                        () ->
                                prompt(
                                        p,
                                        "Команда награды",
                                        "Например give {player} diamond 2. Только одна команда за"
                                                + " раз.",
                                        s -> {
                                            String command = s.startsWith("/") ? s.substring(1) : s;
                                            if (command.isEmpty()
                                                    || command.length() > 256
                                                    || commands.size() >= 64)
                                                throw new IllegalArgumentException(
                                                        "Нужна команда длиной 1–256 символов,"
                                                                + " максимум 64 команды.");
                                            change(
                                                    p,
                                                    c,
                                                    () -> commands.add(command),
                                                    () -> commands(p, c, rewards, back));
                                        },
                                        back)));
        list(p, "Команды награды", choices, 0, back);
    }

    private void scenarioSteps(Player p, Ctx c, Runnable back) {
        ScenarioPlan.ensure(c.plan);
        List<Map<String, Object>> order = ScenarioPlan.ordered(c.plan);
        if (order == null) {
            message(p, "Сценарий содержит развилки. Они сохранены; редактируй связи.");
            graph(p, c, back);
            return;
        }
        List<Choice> entries = new ArrayList<>();
        Runnable again = () -> scenarioSteps(p, c, back);
        int i = 0;
        for (Map<String, Object> n : order)
            if (!Arrays.asList("START", "SUCCESS").contains(n.get("type")))
                entries.add(
                        new Choice(
                                (++i) + ". " + graphTypes().get(n.get("type")),
                                String.valueOf(
                                        n.getOrDefault(
                                                "message", "Цели, условия и награда внутри шага.")),
                                NativeIcons.choice(String.valueOf(n.get("type"))),
                                () -> graphNode(p, c, n, again)));
        Map<String, Object> success = order.get(order.size() - 1);
        entries.add(
                new Choice(
                        "Успех и итоговая награда",
                        "Деньги, команды; можно добавить сундук, дроп или предметы перед"
                                + " завершением.",
                        Material.CHEST,
                        () -> graphNode(p, c, success, again)));
        entries.add(
                new Choice(
                        "Добавить шаг",
                        "Задание, пауза, награда, сообщение, ожидание или переменная.",
                        Material.LIME_DYE,
                        () -> {
                            Map<String, String> types = new LinkedHashMap<>();
                            for (String key : ScenarioPlan.SIMPLE)
                                types.put(key, graphTypes().get(key));
                            pick(
                                    p,
                                    "Что сделать на этом шаге",
                                    types,
                                    type ->
                                            change(
                                                    p,
                                                    c,
                                                    () -> ScenarioPlan.append(c.plan, type),
                                                    again),
                                    again);
                        }));
        entries.add(
                new Choice(
                        "Открыть схему связей",
                        "Тот же сценарий; условия переходов и параллельные ветки.",
                        Material.REDSTONE,
                        () -> graph(p, c, back)));
        entries.add(
                new Choice(
                        "Пробное прохождение",
                        "Без спавна и настоящей выдачи наград.",
                        Material.COMPASS,
                        () -> scenarioSimulation(p, c, again)));
        list(p, "Шаги события", entries, 0, back);
    }

    private void scenarioSimulation(Player p, Ctx c, Runnable back) {
        try {
            if (c.simulation == null)
                c.simulation =
                        new me.reil.voidrift.graph.ScenarioSimulation(
                                new me.reil.voidrift.graph.ScenarioGraph(
                                        ScenarioPlan.ensure(c.plan), c.plan.stages()),
                                ((Number) c.plan.event().get("duration-seconds")).longValue());
        } catch (IllegalArgumentException ex) {
            fail(p, ex);
            back.run();
            return;
        }
        me.reil.voidrift.graph.ScenarioSimulation sim = c.simulation;
        Runnable again = () -> scenarioSimulation(p, c, back);
        View v = view(p, "Пробное прохождение", back);
        card(
                v,
                Material.COMPASS,
                "Статус",
                sim.seconds() + " с. Ожидание: " + sim.active() + ". Результат: " + sim.result(),
                null);
        card(
                v,
                Material.LIME_DYE,
                "Выполнить активные задания",
                "Это только проверка переходов; реальные мобы не появляются.",
                () -> {
                    sim.completeActiveGoals();
                    again.run();
                });
        card(
                v,
                Material.CLOCK,
                "Пропустить 10 секунд",
                "Виртуальное время; награды не выдаются.",
                () -> {
                    sim.tick(10);
                    again.run();
                });
        card(
                v,
                Material.CLOCK,
                "Пропустить 60 секунд",
                "Проверка таймеров и ожидания.",
                () -> {
                    sim.tick(60);
                    again.run();
                });
        card(
                v,
                Material.COMPARATOR,
                "Задать пробный показатель",
                "score, participants, health, level, world, permission:право.",
                () ->
                        prompt(
                                p,
                                "Пробный показатель",
                                "Например score=20 или permission:event.allowed=true",
                                value -> {
                                    int at = value.indexOf('=');
                                    if (at < 1) {
                                        message(p, "Формат: показатель=значение");
                                        again.run();
                                        return;
                                    }
                                    sim.fact(
                                            value.substring(0, at).trim(),
                                            scenarioScalar(value.substring(at + 1).trim()));
                                    again.run();
                                },
                                again));
        card(
                v,
                Material.BOOK,
                "Журнал пробы",
                sim.trace().size() + " записей. Никаких реальных наград.",
                () -> {
                    for (String line : sim.trace()) message(p, line);
                    again.run();
                });
        card(
                v,
                Material.BARRIER,
                "Начать заново",
                "Сбросить только пробное прохождение.",
                () -> {
                    c.simulation = null;
                    again.run();
                });
        show(p, v);
    }

    private void scenarioAdmissionConditions(
            Player p, Ctx c, Map<String, Object> rule, Runnable back) {
        scenarioCondition(p, c, rule, 0, back, true);
    }

    private void scenarioCondition(
            Player p, Ctx c, Map<String, Object> rule, int depth, Runnable back) {
        scenarioCondition(p, c, rule, depth, back, false);
    }

    private void scenarioCondition(
            Player p,
            Ctx c,
            Map<String, Object> rule,
            int depth,
            Runnable back,
            boolean admission) {
        Runnable again = () -> scenarioCondition(p, c, rule, depth, back, admission);
        View v = view(p, "Условия шага", back);
        if (rule.containsKey("operator")) {
            choice(
                    v,
                    p,
                    c,
                    "Как объединить",
                    rule,
                    "operator",
                    options("ALL", "Все условия", "ANY", "Любое условие", "NOT", "Не выполняется"),
                    "У группы «Не» должно быть ровно одно условие.",
                    again);
            List<Map<String, Object>> rules = l(rule, "rules");
            int index = 0;
            for (Map<String, Object> child : new ArrayList<>(rules)) {
                final int at = ++index;
                card(
                        v,
                        Material.COMPARATOR,
                        "Условие " + at,
                        String.valueOf(child.getOrDefault("operator", child.get("fact"))),
                        () -> {
                            View actions = view(p, "Правило " + at, again);
                            card(
                                    actions,
                                    Material.COMPARATOR,
                                    "Настроить",
                                    "Показатель, сравнение или вложенная группа.",
                                    () ->
                                            scenarioCondition(
                                                    p, c, child, depth + 1, again, admission));
                            card(
                                    actions,
                                    Material.BARRIER,
                                    "Удалить правило",
                                    "Пустая группа не пройдёт проверку.",
                                    () -> change(p, c, () -> rules.remove(child), again));
                            show(p, actions);
                        });
            }
            if (rules.size() < 32 && (!"NOT".equals(rule.get("operator")) || rules.isEmpty())) {
                card(
                        v,
                        Material.LIME_DYE,
                        "Добавить условие",
                        "Очки, время, здоровье, право, переменная и другие показатели.",
                        () ->
                                change(
                                        p,
                                        c,
                                        () ->
                                                rules.add(
                                                        new LinkedHashMap<>(
                                                                ScenarioPlan.defaultCondition()
                                                                                .containsKey(
                                                                                        "rules")
                                                                        ? l(
                                                                                        ScenarioPlan
                                                                                                .defaultCondition(),
                                                                                        "rules")
                                                                                .get(0)
                                                                        : Collections.emptyMap())),
                                        again));
                if (depth < 4)
                    card(
                            v,
                            Material.REDSTONE,
                            "Добавить группу",
                            "Вложенные «Все», «Любое» или «Не».",
                            () ->
                                    change(
                                            p,
                                            c,
                                            () -> rules.add(ScenarioPlan.defaultCondition()),
                                            again));
            }
        } else {
            Map<String, String> facts = catalogOptions("condition-facts");
            if (admission) facts.remove("variable");
            choice(
                    v,
                    p,
                    c,
                    "Что проверить",
                    rule,
                    "fact",
                    facts,
                    "В личном сценарии — игрок, в общем очки суммируются.",
                    again);
            choice(
                    v,
                    p,
                    c,
                    "Как сравнить",
                    rule,
                    "compare",
                    catalogOptions("condition-comparisons"),
                    "Для чисел: больше/меньше; для списка: в списке.",
                    again);
            if (Arrays.asList("permission", "variable").contains(rule.get("fact")))
                text(
                        v,
                        p,
                        c,
                        "Ключ права или переменной",
                        rule,
                        "key",
                        "Например event.allowed или quest.keys.",
                        again);
            if (!"EXISTS".equals(rule.get("compare")))
                card(
                        v,
                        Material.NAME_TAG,
                        "Значение",
                        String.valueOf(rule.get("value")),
                        () ->
                                prompt(
                                        p,
                                        "Значение условия",
                                        "Число, текст, true/false. Для IN — значения через"
                                                + " запятую.",
                                        value ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            if ("IN".equals(rule.get("compare"))) {
                                                                List<Object> values =
                                                                        new ArrayList<>();
                                                                for (String part : value.split(","))
                                                                    values.add(
                                                                            scenarioScalar(
                                                                                    part.trim()));
                                                                rule.put("value", values);
                                                            } else
                                                                rule.put(
                                                                        "value",
                                                                        scenarioScalar(value));
                                                        },
                                                        again),
                                        again));
        }
        show(p, v);
    }

    private Map<String, String> catalogOptions(String path) {
        Map<String, String> result = new LinkedHashMap<>();
        org.bukkit.configuration.ConfigurationSection section =
                catalog.getConfigurationSection(path);
        if (section != null)
            for (String key : section.getKeys(false)) result.put(key, section.getString(key));
        return result;
    }

    private Object scenarioScalar(String text) {
        if (text.equalsIgnoreCase("true")) return true;
        if (text.equalsIgnoreCase("false")) return false;
        try {
            double number = Double.parseDouble(text);
            if (!Double.isFinite(number))
                throw new IllegalArgumentException("Нужно конечное число.");
            return number;
        } catch (NumberFormatException ex) {
            if (text.length() > 1024) throw new IllegalArgumentException("До 1024 символов.");
            return text;
        }
    }

    private void scenarioReward(Player p, Ctx c, Map<String, Object> r, Runnable back) {
        Runnable again = () -> scenarioReward(p, c, r, back);
        View v = view(p, "Награда шага", back);
        r.putIfAbsent("delivery", "INVENTORY");
        r.putIfAbsent("recipients", "CURRENT");
        r.putIfAbsent("access", "PERSONAL");
        r.putIfAbsent("location-mode", "PLAYER");
        r.putIfAbsent("roll-mode", "WEIGHTED");
        if (!r.containsKey("min-rolls")) r.putIfAbsent("rolls", 1);
        choice(
                v,
                p,
                c,
                "Способ выдачи",
                r,
                "delivery",
                options(
                        "INVENTORY",
                        "В инвентарь",
                        "DROP",
                        "Личный дроп",
                        "CHEST",
                        "Через сундук",
                        "NONE",
                        "Только деньги и команды"),
                "Предметы напрямую выдаются онлайн-участникам.",
                again);
        choice(
                v,
                p,
                c,
                "Получатели",
                r,
                "recipients",
                options(
                        "CURRENT",
                        "Игрок; в общем сценарии команда",
                        "PARTICIPANTS",
                        "Все онлайн-участники",
                        "TOP_SCORE",
                        "Лучшие по очкам"),
                "Награда за этот шаг, отдельно от итога события.",
                again);
        if ("TOP_SCORE".equals(r.get("recipients")))
            number(v, p, c, "Мест в топе", r, "top-count", 1, 1000, false, "", again);
        if (Arrays.asList("CHEST", "DROP").contains(r.get("delivery")))
            choice(
                    v,
                    p,
                    c,
                    "Место появления",
                    r,
                    "location-mode",
                    c.plan.arena()
                            ? options(
                                    "PLAYER",
                                    "Возле игрока",
                                    "POINT",
                                    "Отмеченная точка",
                                    "RANDOM",
                                    "Случайно на арене")
                            : options("PLAYER", "Возле игрока", "POINT", "Отмеченная точка"),
                    "Точку отметишь в разделе привязки.",
                    again);
        if ("CHEST".equals(r.get("delivery"))) {
            choice(
                    v,
                    p,
                    c,
                    "Запас сундука",
                    r,
                    "access",
                    options("PERSONAL", "Каждому свой", "SHARED", "Общий для получателей"),
                    "Личный сундук доступен получателям до уборки.",
                    again);
            card(
                    v,
                    Material.CHEST,
                    "Типы сундуков",
                    "Модель, награды и шансы каждого типа.",
                    () -> chestPool(p, c, r, again));
            card(
                    v,
                    Material.BOOK,
                    "Каталог сундуков",
                    "Создать обычный, редкий, легендарный и свои типы.",
                    () -> chestCatalog(p, c, again));
        }
        if (!"NONE".equals(r.get("delivery"))
                && (!"CHEST".equals(r.get("delivery")) || m(r, "types").isEmpty())) {
            rewardTable(v, p, c, r, l(r, "table"), again);
        }
        number(
                v,
                p,
                c,
                "Деньги за шаг",
                r,
                "money",
                0,
                1e9,
                true,
                "Через подключённую экономику.",
                again);
        card(
                v,
                Material.COMMAND_BLOCK,
                "Команды за шаг",
                "Без /; ник — {player}.",
                () -> commands(p, c, r, again));
        show(p, v);
    }

    private Map<String, String> editableGraphTypes() {
        Map<String, String> types = new LinkedHashMap<>(graphTypes());
        types.remove("PARALLEL");
        types.remove("MERGE");
        return types;
    }

    private Map<String, String> graphTypes() {
        return catalogOptions("graph-types");
    }

    private void graph(Player p, Ctx c, Runnable back) {
        ScenarioPlan.ensure(c.plan);
        View v = view(p, "Связи сценария", back);
        Runnable again = () -> graph(p, c, back);
        card(
                v,
                Material.COMPARATOR,
                "Узлы и переходы",
                "Тот же сценарий: задания, награды, условия и развилки.",
                () -> graphNodes(p, c, again));
        card(
                v,
                Material.BOOK,
                "Простая настройка",
                "Не изменяет связи. Для сложной схемы доступен только просмотр через связи.",
                () -> scenarioSteps(p, c, back));
        card(
                v,
                Material.LIME_DYE,
                "Проверить связи",
                "До установки также проверяются все цели и награды.",
                () -> {
                    try {
                        new me.reil.voidrift.graph.ScenarioGraph(
                                m(c.plan.event(), "graph"), c.plan.stages());
                        message(p, "Связи сценария корректны.");
                    } catch (IllegalArgumentException ex) {
                        fail(p, ex);
                    }
                    again.run();
                });
        show(p, v);
    }

    private void graphNodes(Player p, Ctx c, Runnable back) {
        Map<String, Object> graph = m(c.plan.event(), "graph");
        List<Map<String, Object>> nodes = l(graph, "nodes");
        List<Choice> entries = new ArrayList<>();
        Runnable again = () -> graphNodes(p, c, back);
        for (Map<String, Object> node : nodes)
            entries.add(
                    new Choice(
                            String.valueOf(node.get("id")),
                            graphTypes()
                                    .getOrDefault(
                                            String.valueOf(node.get("type")), "Неизвестный узел"),
                            Material.COMPARATOR,
                            () -> graphNode(p, c, node, again)));
        entries.add(
                new Choice(
                        "Добавить узел",
                        "Выбрать действие или условие.",
                        Material.LIME_DYE,
                        () ->
                                pick(
                                        p,
                                        "Тип нового узла",
                                        editableGraphTypes(),
                                        type ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            if (nodes.size() >= 128)
                                                                throw new IllegalArgumentException(
                                                                        "Максимум 128 узлов.");
                                                            if (type.equals("START")
                                                                    && nodes.stream()
                                                                            .anyMatch(
                                                                                    n ->
                                                                                            "START"
                                                                                                    .equals(
                                                                                                            n
                                                                                                                    .get(
                                                                                                                            "type"))))
                                                                throw new IllegalArgumentException(
                                                                        "Старт уже есть.");
                                                            Map<String, Object> node =
                                                                    ScenarioPlan.newNode(
                                                                            c.plan, type);
                                                            nodes.add(node);
                                                        },
                                                        again),
                                        again)));
        list(p, "Узлы сценария", entries, 0, back);
    }

    private void graphNode(Player p, Ctx c, Map<String, Object> node, Runnable back) {
        View v = view(p, "Узел: " + node.get("id"), back);
        Runnable again = () -> graphNode(p, c, node, back);
        Map<String, Object> graph = m(c.plan.event(), "graph");
        String type = String.valueOf(node.get("type"));
        text(
                v,
                p,
                c,
                "Сообщение при входе",
                node,
                "message",
                "Необязательно; цвет через &.",
                again);
        if (type.equals("GOAL")) {
            for (Map<String, Object> task : c.plan.stages())
                if (Objects.equals(task.get("graph-id"), node.get("stage"))) {
                    text(
                            v,
                            p,
                            c,
                            "Задание для игрока",
                            task,
                            "message",
                            "Текст при начале задания.",
                            again);
                    choice(
                            v,
                            p,
                            c,
                            "Когда переходить дальше",
                            task,
                            "complete-on",
                            options("ALL", "Все основные цели", "ANY", "Любая основная цель"),
                            "Время и запрет смертей — ограничения, а не задачи.",
                            again);
                    card(
                            v,
                            Material.DIAMOND_PICKAXE,
                            "Цели задания",
                            "Кого победить, что добыть, чем и с какими зачарованиями.",
                            () -> goals(p, c, task, again));
                    if (c.plan.arena()
                            && l(task, "objectives").stream()
                                    .anyMatch(
                                            g ->
                                                    Arrays.asList(
                                                                    "KILL_MOBS",
                                                                    "KILL_BOSS",
                                                                    "KILL_ELITE",
                                                                    "LAST_HIT_BOSS",
                                                                    "SPEED_KILL",
                                                                    "COLLECT_FROM_MOB",
                                                                    "ALL_MOBS_DEAD")
                                                            .contains(g.get("type")))) {
                        card(
                                v,
                                Material.SPAWNER,
                                "Мобы для события",
                                "Общий набор всех боевых шагов; источники, модели и роль босса.",
                                () -> {
                                    View mobsView = view(p, "Мобы для события", again);
                                    mobs(mobsView, p, c, () -> graphNode(p, c, node, back));
                                    show(p, mobsView);
                                });
                        card(
                                v,
                                Material.CHEST,
                                "Награда за убийство босса",
                                "Общее правило за каждого босса. Награду после задания добавь"
                                        + " отдельным шагом.",
                                () -> bossRewards(p, c, again));
                    }
                    break;
                }
            number(
                    v,
                    p,
                    c,
                    "Срок выполнения, секунд",
                    node,
                    "timeout-seconds",
                    0,
                    86400,
                    false,
                    "0 — без ограничения. Иначе нужен переход timeout.",
                    again);
        }
        if (type.equals("START"))
            card(
                    v,
                    Material.BOOK,
                    "Параметры всего события",
                    "Объявления, очки и правила наград.",
                    () -> fullEventFields(p, c, again));
        if (type.equals("SUCCESS")) {
            number(
                    v,
                    p,
                    c,
                    "Итоговые деньги",
                    m(c.plan.event(), "rewards"),
                    "money",
                    0,
                    1e9,
                    true,
                    "По правилам завершения события.",
                    again);
            card(
                    v,
                    Material.COMMAND_BLOCK,
                    "Итоговые команды",
                    "Ник: {player}. По правилам завершения события.",
                    () -> commands(p, c, m(c.plan.event(), "rewards"), again));
            card(
                    v,
                    Material.CHEST,
                    "Предметы, сундук или дроп перед успехом",
                    "Добавит полноценный шаг награды перед этим результатом.",
                    () ->
                            change(
                                    p,
                                    c,
                                    () -> {
                                        Map<String, Object> reward =
                                                ScenarioPlan.newNode(c.plan, "REWARD");
                                        for (Map<String, Object> edge : l(graph, "edges"))
                                            if (Objects.equals(edge.get("to"), node.get("id")))
                                                edge.put("to", reward.get("id"));
                                        l(graph, "nodes").add(reward);
                                        Map<String, Object> edge = new LinkedHashMap<>();
                                        edge.put("from", reward.get("id"));
                                        edge.put("to", node.get("id"));
                                        edge.put("port", "next");
                                        l(graph, "edges").add(edge);
                                    },
                                    back));
        }
        if (type.equals("DELAY"))
            number(
                    v,
                    p,
                    c,
                    "Ждать секунд",
                    node,
                    "seconds",
                    1,
                    86400,
                    false,
                    "От момента входа в узел.",
                    again);
        if (type.equals("CONDITION") || type.equals("WAIT_CONDITION")) {
            if (!(node.get("conditions") instanceof Map)) {
                Map<String, Object> rule = ScenarioPlan.defaultCondition();
                Map<String, Object> leaf = l(rule, "rules").get(0);
                leaf.put(
                        "fact",
                        "CHANCE".equals(node.get("condition"))
                                ? "chance"
                                : "PARTICIPANTS".equals(node.get("condition"))
                                        ? "participants"
                                        : "score");
                leaf.put("value", node.getOrDefault("value", 1));
                node.put("conditions", rule);
            }
            card(
                    v,
                    Material.COMPARATOR,
                    "Условия шага",
                    "Все / Любое / Не; показатели, права, переменные и сравнения.",
                    () -> scenarioCondition(p, c, m(node, "conditions"), 0, again));
            if (type.equals("WAIT_CONDITION"))
                number(
                        v,
                        p,
                        c,
                        "Срок ожидания, секунд",
                        node,
                        "timeout-seconds",
                        0,
                        86400,
                        false,
                        "0 — до конца события. Иначе нужен выход timeout.",
                        again);
        }
        if (type.equals("SPAWN_MOBS")) {
            Map<String, String> groups = new LinkedHashMap<>();
            for (Map<String, Object> mob : l(c.plan.data, "mobs"))
                groups.put(
                        me.reil.voidrift.draft.SpawnGroups.key(mob),
                        me.reil.voidrift.draft.SpawnGroups.label(mob));
            choice(
                    v,
                    p,
                    c,
                    "Кого создать",
                    node,
                    "mob-group",
                    groups,
                    "Группа и её собственные точки.",
                    again);
            number(
                    v,
                    p,
                    c,
                    "Количество мобов",
                    node,
                    "count",
                    1,
                    512,
                    false,
                    "Учитывается лимит живых мобов арены; оставшиеся ждут места.",
                    again);
            choice(
                    v,
                    p,
                    c,
                    "Появление",
                    node,
                    "spawn-mode",
                    options(
                            "ONCE",
                            "Один раз без пополнения",
                            "REFILL",
                            "Поддерживать натиск до конца задания"),
                    "В этом месте последовательности.",
                    again);
            if ("REFILL".equals(node.get("spawn-mode"))) {
                Map<String, String> goals = new LinkedHashMap<>();
                for (Map<String, Object> goal : l(m(c.plan.event(), "graph"), "nodes"))
                    if ("GOAL".equals(goal.get("type")))
                        goals.put(
                                String.valueOf(goal.get("id")), String.valueOf(goal.get("stage")));
                choice(
                        v,
                        p,
                        c,
                        "До завершения задания",
                        node,
                        "until-node",
                        goals,
                        "Выбери задание сразу после появления мобов.",
                        again);
            }
        }
        if (type.equals("REWARD"))
            card(
                    v,
                    Material.CHEST,
                    "Настроить награду шага",
                    "Инвентарь, дроп или сундук; получатели, предметы, деньги и команды.",
                    () -> scenarioReward(p, c, m(node, "reward"), again));
        if (type.equals("SET_VARIABLE")) {
            text(v, p, c, "Ключ переменной", node, "variable-key", "Например quest.keys.", again);
            choice(
                    v,
                    p,
                    c,
                    "Изменение переменной",
                    node,
                    "variable-operation",
                    options("SET", "Установить", "ADD", "Прибавить число", "REMOVE", "Удалить"),
                    "Изолирована внутри прохождения.",
                    again);
            if (!"REMOVE".equals(node.get("variable-operation")))
                card(
                        v,
                        Material.NAME_TAG,
                        "Значение переменной",
                        String.valueOf(node.getOrDefault("variable-value", 0)),
                        () ->
                                prompt(
                                        p,
                                        "Значение",
                                        "Число, текст или true/false.",
                                        value ->
                                                change(
                                                        p,
                                                        c,
                                                        () ->
                                                                node.put(
                                                                        "variable-value",
                                                                        scenarioScalar(value)),
                                                        again),
                                        again));
        }
        if (ScenarioPlan.ordered(c.plan) != null
                && !Arrays.asList("START", "SUCCESS").contains(type)) {
            card(
                    v,
                    Material.ARROW,
                    "Переместить раньше",
                    "Меняет реальный порядок выполнения.",
                    () -> change(p, c, () -> ScenarioPlan.move(c.plan, node, -1), back));
            card(
                    v,
                    Material.ARROW,
                    "Переместить позже",
                    "Меняет реальный порядок выполнения.",
                    () -> change(p, c, () -> ScenarioPlan.move(c.plan, node, 1), back));
        }
        if (!type.equals("START")
                && l(graph, "edges").stream()
                                .filter(edge -> Objects.equals(edge.get("to"), node.get("id")))
                                .count()
                        > 1)
            choice(
                    v,
                    p,
                    c,
                    "Когда продолжать",
                    node,
                    type.equals("MERGE") ? "join" : "input-mode",
                    options(
                            "ALL",
                            "После всех входящих веток",
                            "ANY",
                            "После первой входящей ветки"),
                    "Для альтернативных выходов условия выбирай ANY.",
                    again);
        if (!Arrays.asList("SUCCESS", "FAILURE").contains(type))
            card(
                    v,
                    Material.REPEATER,
                    "Переходы из узла",
                    "Условия: yes/no. Задачи со сроком: next/timeout.",
                    () -> graphEdges(p, c, node, again));
        card(
                v,
                Material.BARRIER,
                "Удалить узел",
                "Также удаляет его входящие и исходящие связи.",
                () ->
                        pick(
                                p,
                                "Удалить узел?",
                                options("NO", "Сохранить", "YES", "Удалить узел и связи"),
                                answer -> {
                                    if (answer.equals("NO")) {
                                        again.run();
                                        return;
                                    }
                                    change(
                                            p,
                                            c,
                                            () -> {
                                                ScenarioPlan.remove(c.plan, node);
                                            },
                                            back);
                                },
                                again));
        show(p, v);
    }

    private void graphEdges(Player p, Ctx c, Map<String, Object> node, Runnable back) {
        Map<String, Object> graph = m(c.plan.event(), "graph");
        List<Map<String, Object>> edges = l(graph, "edges");
        List<Choice> entries = new ArrayList<>();
        Runnable again = () -> graphEdges(p, c, node, back);
        String id = String.valueOf(node.get("id")), type = String.valueOf(node.get("type"));
        for (Map<String, Object> edge : new ArrayList<>(edges))
            if (id.equals(edge.get("from")))
                entries.add(
                        new Choice(
                                edge.getOrDefault("port", "next") + " → " + edge.get("to"),
                                "Нажми, чтобы удалить связь.",
                                Material.REDSTONE,
                                () -> change(p, c, () -> edges.remove(edge), again)));
        entries.add(
                new Choice(
                        "Добавить переход",
                        "Выбрать выход и следующий узел.",
                        Material.LIME_DYE,
                        () -> {
                            Map<String, String> ports =
                                    type.equals("CONDITION")
                                            ? options("yes", "Да", "no", "Нет")
                                            : type.equals("GOAL")
                                                            && ((Number)
                                                                                    node
                                                                                            .getOrDefault(
                                                                                                    "timeout-seconds",
                                                                                                    0))
                                                                            .intValue()
                                                                    > 0
                                                    ? options(
                                                            "next",
                                                            "Задача выполнена",
                                                            "timeout",
                                                            "Время истекло")
                                                    : options("next", "Дальше");
                            pick(
                                    p,
                                    "Какой выход",
                                    ports,
                                    port -> {
                                        Map<String, String> targets = new LinkedHashMap<>();
                                        for (Map<String, Object> target : l(graph, "nodes"))
                                            if (!id.equals(target.get("id"))
                                                    && !"START".equals(target.get("type")))
                                                targets.put(
                                                        String.valueOf(target.get("id")),
                                                        target.get("id")
                                                                + " · "
                                                                + graphTypes()
                                                                        .get(
                                                                                String.valueOf(
                                                                                        target.get(
                                                                                                "type"))));
                                        pick(
                                                p,
                                                "Следующий узел",
                                                targets,
                                                to ->
                                                        change(
                                                                p,
                                                                c,
                                                                () -> {
                                                                    if (edges.size() >= 256)
                                                                        throw new IllegalArgumentException(
                                                                                "Максимум 256"
                                                                                    + " связей.");
                                                                    for (Map<String, Object> edge :
                                                                            edges)
                                                                        if (id.equals(
                                                                                        edge.get(
                                                                                                "from"))
                                                                                && to.equals(
                                                                                        edge.get(
                                                                                                "to"))
                                                                                && port.equals(
                                                                                        edge
                                                                                                .getOrDefault(
                                                                                                        "port",
                                                                                                        "next")))
                                                                            return;
                                                                    Map<String, Object> edge =
                                                                            new LinkedHashMap<>();
                                                                    edge.put("from", id);
                                                                    edge.put("to", to);
                                                                    edge.put("port", port);
                                                                    edges.add(edge);
                                                                },
                                                                again),
                                                again);
                                    },
                                    again);
                        }));
        list(p, "Переходы: " + id, entries, 0, back);
    }

    private void chests(Player p, Ctx c, Runnable back) {
        Map<String, Object> settings = m(c.plan.data, "chests");
        View v = view(p, "Сундуки события", back);
        Runnable again = () -> chests(p, c, back);
        card(
                v,
                Material.WRITTEN_BOOK,
                "Добавить сундук с личной книгой",
                "С начала события. Место отметишь мастером. Для появления после этапа используй"
                        + " награду шага.",
                () -> change(p, c, () -> addHintChest(c), again));
        toggle(
                v,
                p,
                c,
                "Сундуки с добычей",
                settings,
                "enabled",
                "Правила действуют во время события.",
                again);
        card(
                v,
                Material.ENDER_CHEST,
                "Каталог типов сундуков",
                "Модели и награды обычных, редких и своих сундуков.",
                () -> chestCatalog(p, c, again));
        if (Boolean.TRUE.equals(settings.get("enabled"))) {
            choice(
                    v,
                    p,
                    c,
                    "Где появляются сундуки",
                    settings,
                    "mode",
                    options(
                            "STATIC",
                            "В отмеченных готовых сундуках",
                            "POINTS",
                            "Создавать в отмеченных точках",
                            "DYNAMIC",
                            "Случайные места на арене"),
                    "Точки отмечаются на последнем шаге.",
                    again);
            if ("DYNAMIC".equals(settings.get("mode")))
                number(
                        v,
                        p,
                        c,
                        "Количество сундуков",
                        settings,
                        "count",
                        1,
                        64,
                        false,
                        "На один запуск события.",
                        again);
            else
                card(
                        v,
                        Material.MAP,
                        "Точки сундуков",
                        "Назови точки и при желании закрепи за каждой тип.",
                        () -> chestPlacements(p, c, again));
            choice(
                    v,
                    p,
                    c,
                    "Кому достаётся содержимое",
                    settings,
                    "access",
                    options("SHARED", "Один запас на всех", "PERSONAL", "Каждому свой запас"),
                    "Повторное открытие не обновляет добычу.",
                    again);
            card(
                    v,
                    Material.CHEST,
                    "Выбор типов сундуков",
                    "Вес определяет частоту типа. Пустой список использует общий список предметов.",
                    () -> chestPool(p, c, settings, again));
            if (!me.reil.voidrift.loot.ChestCatalog.hasPool(settings))
                rewardTable(v, p, c, settings, l(c.plan.data, "loot"), again);
        }
        show(p, v);
    }

    private void bossRewards(Player p, Ctx c, Runnable back) {
        View v = view(p, "Награда за босса", back);
        Runnable again = () -> bossRewards(p, c, back);
        Map<String, Object> b = m(c.plan.data, "boss");
        toggle(
                v,
                p,
                c,
                "Награждать за босса",
                b,
                "enabled",
                "Отдельно от награды за событие.",
                again);
        if (Boolean.TRUE.equals(b.get("enabled"))) {
            choice(
                    v,
                    p,
                    c,
                    "Способ выдачи",
                    b,
                    "mode",
                    options(
                            "CHEST",
                            "Сундук",
                            "DROP",
                            "Предметы на земле",
                            "INVENTORY",
                            "В инвентарь",
                            "NONE",
                            "Только деньги и команды"),
                    "При переключении настройки других способов сохраняются.",
                    again);
            choice(
                    v,
                    p,
                    c,
                    "Кто получает награду",
                    b,
                    "recipients",
                    options(
                            "KILLER",
                            "Последний удар",
                            "TOP_DAMAGE",
                            "Лучшие по урону",
                            "CONTRIBUTORS",
                            "Достаточно урона",
                            "PARTICIPANTS",
                            "Все участники"),
                    "Для общего публичного дропа ограничивает только деньги и команды.",
                    again);
            if ("TOP_DAMAGE".equals(b.get("recipients")))
                number(
                        v,
                        p,
                        c,
                        "Мест в топе",
                        b,
                        "top-count",
                        1,
                        1000,
                        false,
                        "Первые N по урону этому боссу.",
                        again);
            if (Arrays.asList("TOP_DAMAGE", "CONTRIBUTORS").contains(b.get("recipients")))
                number(
                        v,
                        p,
                        c,
                        "Минимум урона, %",
                        b,
                        "min-damage-percent",
                        0,
                        100,
                        true,
                        "От суммарного урона участников по боссу.",
                        again);
            String mode = String.valueOf(b.get("mode"));
            if ("CHEST".equals(mode)) {
                choice(
                        v,
                        p,
                        c,
                        "Где появляется сундук",
                        b,
                        "location-mode",
                        options(
                                "DEATH",
                                "У места смерти",
                                "RANDOM",
                                "Случайно на арене",
                                "POINT",
                                "В отмеченной точке"),
                        "Для точки появится отдельный шаг привязки.",
                        again);
                choice(
                        v,
                        p,
                        c,
                        "Содержимое сундука",
                        b,
                        "access",
                        options(
                                "SHARED",
                                "Один запас получателям",
                                "PERSONAL",
                                "Каждому свой запас"),
                        "Открывать могут выбранные получатели.",
                        again);
                card(
                        v,
                        Material.ENDER_CHEST,
                        "Каталог типов сундуков",
                        "Свои модели, предметы и награды за открытие.",
                        () -> chestCatalog(p, c, again));
                card(
                        v,
                        Material.CHEST,
                        "Выбор типа сундука босса",
                        "Один тип или несколько с разной частотой.",
                        () -> chestPool(p, c, b, again));
            } else if ("DROP".equals(mode)) {
                choice(
                        v,
                        p,
                        c,
                        "Кто может подобрать",
                        b,
                        "drop-access",
                        options(
                                "PUBLIC",
                                "Любой игрок: общий дроп",
                                "RECIPIENTS",
                                "Получатели: общий запас",
                                "PERSONAL",
                                "Получатели: каждому свой дроп"),
                        "Личные предметы защищены от чужих игроков и воронок.",
                        again);
                Map<String, String> locations =
                        options(
                                "DEATH",
                                "У места смерти",
                                "RANDOM",
                                "Случайно на арене",
                                "POINT",
                                "В отмеченной точке");
                if ("PERSONAL".equals(b.get("drop-access")))
                    locations.put("PLAYER", "Возле каждого получателя");
                choice(
                        v,
                        p,
                        c,
                        "Где появляются предметы",
                        b,
                        "drop-location",
                        locations,
                        "Если меняешь личный дроп на общий, выбери общее место.",
                        again);
            } else if ("INVENTORY".equals(mode))
                choice(
                        v,
                        p,
                        c,
                        "Если инвентарь заполнен",
                        b,
                        "overflow-location",
                        options(
                                "PLAYER",
                                "Личный дроп возле игрока",
                                "DEATH",
                                "Личный дроп у места смерти"),
                        "Остаток защищён от чужого подбора.",
                        again);
            if (!"NONE".equals(mode)
                    && (!"CHEST".equals(mode) || !me.reil.voidrift.loot.ChestCatalog.hasPool(b)))
                rewardTable(v, p, c, b, l(b, "table"), again);
            number(
                    v,
                    p,
                    c,
                    "Деньги за босса",
                    m(b, "rewards"),
                    "money",
                    0,
                    1000000000,
                    true,
                    "Каждому получателю; нужна экономика.",
                    again);
            card(
                    v,
                    Material.COMMAND_BLOCK,
                    "Команды за босса",
                    "Каждому получателю. Ник: {player}.",
                    () -> commands(p, c, m(b, "rewards"), again));
        }
        show(p, v);
    }

    private void rewardTable(
            View v,
            Player p,
            Ctx c,
            Map<String, Object> settings,
            List<Map<String, Object>> table,
            Runnable back) {
        choice(
                v,
                p,
                c,
                "Как выбираются предметы",
                settings,
                "roll-mode",
                options(
                        "WEIGHTED",
                        "Несколько выборов по весу",
                        "CHANCE",
                        "Независимый шанс каждого"),
                "Вес — относительная частота. Шанс — отдельный процент 0–100.",
                back);
        boolean chance = "CHANCE".equals(settings.get("roll-mode"));
        if (!chance) {
            card(
                    v,
                    Material.CHEST,
                    "Число выборов",
                    settings.containsKey("rolls") ? "Точное" : "Случайный диапазон",
                    () ->
                            pick(
                                    p,
                                    "Сколько предметов выбирать",
                                    options("FIXED", "Точное число", "RANGE", "Случайный диапазон"),
                                    mode ->
                                            change(
                                                    p,
                                                    c,
                                                    () -> {
                                                        if (mode.equals("RANGE")) {
                                                            settings.put(
                                                                    "min-rolls",
                                                                    settings.getOrDefault(
                                                                            "rolls", 1));
                                                            settings.put(
                                                                    "max-rolls",
                                                                    settings.getOrDefault(
                                                                            "rolls", 3));
                                                            settings.remove("rolls");
                                                        } else
                                                            settings.put(
                                                                    "rolls",
                                                                    settings.getOrDefault(
                                                                            "min-rolls", 1));
                                                    },
                                                    back),
                                    back));
            if (!settings.containsKey("rolls") && settings.containsKey("min-rolls")) {
                number(v, p, c, "Минимум выборов", settings, "min-rolls", 0, 54, false, "", back);
                number(v, p, c, "Максимум выборов", settings, "max-rolls", 0, 54, false, "", back);
            } else
                number(
                        v,
                        p,
                        c,
                        "Сколько выборов из списка",
                        settings,
                        "rolls",
                        1,
                        54,
                        false,
                        "Вес 0 исключает предмет. Повторы возможны.",
                        back);
        }
        card(
                v,
                Material.DIAMOND,
                "Предметы награды",
                chance
                        ? "Каждая строка проверяется один раз по своему проценту."
                        : "Количество и вес каждой строки.",
                () -> loot(p, c, table, chance, back));
    }

    private void chestCatalog(Player p, Ctx c, Runnable back) {
        Map<String, Object> catalog = m(c.plan.data, "chest-types");
        Runnable again = () -> chestCatalog(p, c, back);
        List<Choice> choices = new ArrayList<>();
        for (String id : catalog.keySet())
            choices.add(
                    new Choice(
                            String.valueOf(m(catalog, id).getOrDefault("name", id)),
                            "ID: " + id,
                            Material.ENDER_CHEST,
                            () -> chestProfile(p, c, id, again)));
        choices.add(
                new Choice(
                        "Создать тип сундука",
                        "Например common, rare, legendary или своё имя.",
                        Material.ANVIL,
                        () ->
                                prompt(
                                        p,
                                        "ID нового типа",
                                        "Строчная латиница, цифры, _ и -. До 48 символов.",
                                        id ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            if (!id.matches(
                                                                            "[a-z0-9][a-z0-9_-]{0,47}")
                                                                    || catalog.containsKey(id)
                                                                    || catalog.size() >= 32)
                                                                throw new IllegalArgumentException(
                                                                        "Нужен уникальный ID;"
                                                                            + " максимум 32 типа.");
                                                            Map<String, Object> profile =
                                                                    new LinkedHashMap<>();
                                                            profile.put("name", id);
                                                            profile.put("visual", "VANILLA");
                                                            profile.put("roll-mode", "WEIGHTED");
                                                            profile.put("rolls", 2);
                                                            Map<String, Object> item =
                                                                    new LinkedHashMap<>();
                                                            item.put("material", "DIAMOND");
                                                            item.put("amount", 1);
                                                            item.put("weight", 1);
                                                            item.put("chance", 100);
                                                            profile.put(
                                                                    "table",
                                                                    new ArrayList<>(
                                                                            Collections
                                                                                    .singletonList(
                                                                                            item)));
                                                            catalog.put(id, profile);
                                                        },
                                                        () -> chestProfile(p, c, id, again)),
                                        again)));
        list(p, "Типы сундуков", choices, 0, back);
    }

    private void chestProfile(Player p, Ctx c, String id, Runnable back) {
        Map<String, Object> catalog = m(c.plan.data, "chest-types"), profile = m(catalog, id);
        View v = view(p, "Тип: " + id, back);
        Runnable again = () -> chestProfile(p, c, id, back);
        text(v, p, c, "Название сундука", profile, "name", "Для меню и сообщений.", again);
        choice(
                v,
                p,
                c,
                "Внешний вид",
                profile,
                "visual",
                options(
                        "VANILLA",
                        "Обычный Minecraft",
                        "FANTASY",
                        "Встроенный фэнтези-сундук",
                        "MODEL",
                        "Модель из каталога VoidRift",
                        "SOP_CUSTOM_BLOCKS",
                        "Блок SopCustomBlocks"),
                "Модель меняет внешний вид, содержимое задаётся ниже.",
                again);
        if ("SOP_CUSTOM_BLOCKS".equals(profile.get("visual"))) {
            Map<String, String> blocks = new LinkedHashMap<>();
            if (plugin.getSopCustomBlocksHook() != null)
                for (String block : plugin.getSopCustomBlocksHook().ids()) blocks.put(block, block);
            if (!blocks.isEmpty())
                choice(
                        v,
                        p,
                        c,
                        "Блок SopCustomBlocks",
                        profile,
                        "model",
                        blocks,
                        "Каждый тип сундука может использовать свой блок.",
                        again);
            text(
                    v,
                    p,
                    c,
                    "ID блока SopCustomBlocks",
                    profile,
                    "model",
                    "ID блока из SopCustomBlocks. Свой для каждого типа сундука.",
                    again);
        }
        if ("MODEL".equals(profile.get("visual"))) {
            card(
                    v,
                    Material.ARMOR_STAND,
                    "Модель VoidRift",
                    "Сейчас: "
                            + profile.getOrDefault("model", "не выбрана")
                            + ". Создать модель: /riftadmin → Модели и декорации.",
                    () -> {
                        Map<String, String> models = new LinkedHashMap<>();
                        me.reil.voidrift.models.ModelManager hook = plugin.getModelManager();
                        if (hook != null)
                            for (String model : hook.ids())
                                models.put(model, hook.name(model) + " · " + model);
                        if (models.isEmpty()) {
                            message(
                                    p,
                                    "Моделей пока нет. Создай модель через /riftadmin → Модели и"
                                            + " декорации или проверь подключение плагина.");
                            again.run();
                        } else
                            pick(
                                    p,
                                    "Выбор модели",
                                    models,
                                    key -> change(p, c, () -> profile.put("model", key), again),
                                    again);
                    });
        }
        rewardTable(v, p, c, profile, l(profile, "table"), again);
        number(
                v,
                p,
                c,
                "Деньги за открытие",
                m(profile, "rewards"),
                "money",
                0,
                1000000000,
                true,
                "Личный запас — один раз каждому; общий — первому открывшему.",
                again);
        card(
                v,
                Material.COMMAND_BLOCK,
                "Команды за открытие",
                "{player}, {chest_type}, {chest_name}.",
                () -> commands(p, c, m(profile, "rewards"), again));
        card(
                v,
                Material.WRITABLE_BOOK,
                "Копировать тип",
                "Создать независимый вариант с другим ID.",
                () ->
                        prompt(
                                p,
                                "ID копии",
                                "Уникальный ID: строчная латиница, цифры, _ и -.",
                                key ->
                                        change(
                                                p,
                                                c,
                                                () -> {
                                                    if (!key.matches("[a-z0-9][a-z0-9_-]{0,47}")
                                                            || catalog.containsKey(key)
                                                            || catalog.size() >= 32)
                                                        throw new IllegalArgumentException(
                                                                "Нужен уникальный ID; максимум 32"
                                                                        + " типа.");
                                                    catalog.put(key, NativePlan.copy(profile));
                                                },
                                                back),
                                again));
        card(
                v,
                Material.BARRIER,
                "Удалить тип",
                "Удаление также очистит его выбор и привязки к точкам.",
                () ->
                        pick(
                                p,
                                "Удалить тип " + id + "?",
                                options("NO", "Сохранить тип", "YES", "Удалить тип и ссылки"),
                                answer -> {
                                    if (answer.equals("NO")) {
                                        again.run();
                                        return;
                                    }
                                    change(
                                            p,
                                            c,
                                            () -> {
                                                catalog.remove(id);
                                                m(m(c.plan.data, "boss"), "types").remove(id);
                                                m(m(c.plan.data, "chests"), "types").remove(id);
                                                for (Map<String, Object> point :
                                                        l(m(c.plan.data, "chests"), "placements"))
                                                    if (id.equals(point.get("type")))
                                                        point.remove("type");
                                            },
                                            back);
                                },
                                again));
        show(p, v);
    }

    private void chestPool(Player p, Ctx c, Map<String, Object> delivery, Runnable back) {
        Map<String, Object> catalog = m(c.plan.data, "chest-types"), pool = m(delivery, "types");
        Runnable again = () -> chestPool(p, c, delivery, back);
        List<Choice> entries = new ArrayList<>();
        for (String id : catalog.keySet())
            entries.add(
                    new Choice(
                            String.valueOf(m(catalog, id).getOrDefault("name", id)),
                            "Вес: " + pool.getOrDefault(id, 0) + ". 0 — не выбирать этот тип.",
                            Material.CHEST,
                            () ->
                                    prompt(
                                            p,
                                            "Вес типа " + id,
                                            "Целое от 0 до 10000. Частота относительно остальных"
                                                    + " типов.",
                                            s ->
                                                    change(
                                                            p,
                                                            c,
                                                            () -> {
                                                                int n;
                                                                try {
                                                                    n = Integer.parseInt(s);
                                                                } catch (NumberFormatException ex) {
                                                                    throw new IllegalArgumentException(
                                                                            "Введи целый вес.");
                                                                }
                                                                if (n < 0 || n > 10000)
                                                                    throw new IllegalArgumentException(
                                                                            "Вес от 0 до 10000.");
                                                                if (n == 0) pool.remove(id);
                                                                else pool.put(id, n);
                                                            },
                                                            again),
                                            again)));
        entries.add(
                new Choice(
                        "Настроить каталог",
                        "Добавить или изменить типы сундуков.",
                        Material.ANVIL,
                        () -> chestCatalog(p, c, again)));
        list(p, "Частота типов сундуков", entries, 0, back);
    }

    private void chestPlacements(Player p, Ctx c, Runnable back) {
        List<Map<String, Object>> points = l(m(c.plan.data, "chests"), "placements");
        Runnable again = () -> chestPlacements(p, c, back);
        List<Choice> entries = new ArrayList<>();
        for (Map<String, Object> point : points)
            entries.add(
                    new Choice(
                            String.valueOf(point.get("id")),
                            "Тип: " + point.getOrDefault("type", "из общего выбора"),
                            Material.MAP,
                            () -> {
                                View v = view(p, "Точка: " + point.get("id"), again);
                                Map<String, String> types = new LinkedHashMap<>();
                                types.put("", "Из общего выбора или списка предметов");
                                for (String id : m(c.plan.data, "chest-types").keySet())
                                    types.put(id, id);
                                choice(
                                        v,
                                        p,
                                        c,
                                        "Тип в этой точке",
                                        point,
                                        "type",
                                        types,
                                        "Точное место отметишь на последнем шаге.",
                                        () -> chestPlacements(p, c, back));
                                card(
                                        v,
                                        Material.BARRIER,
                                        "Удалить точку",
                                        "Удаляет привязку в заготовке.",
                                        () -> change(p, c, () -> points.remove(point), again));
                                show(p, v);
                            }));
        entries.add(
                new Choice(
                        "Добавить точку",
                        "Если список пуст, используется одна общая точка loot.",
                        Material.LIME_DYE,
                        () ->
                                prompt(
                                        p,
                                        "ID точки",
                                        "Например tower или cave. Латиница, цифры, _ и -, до 32"
                                                + " символов.",
                                        id ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            if (!id.matches(
                                                                            "[a-z0-9][a-z0-9_-]{0,31}")
                                                                    || points.size() >= 64
                                                                    || points.stream()
                                                                            .anyMatch(
                                                                                    x ->
                                                                                            id
                                                                                                    .equals(
                                                                                                            x
                                                                                                                    .get(
                                                                                                                            "id"))))
                                                                throw new IllegalArgumentException(
                                                                        "Нужен уникальный ID;"
                                                                                + " максимум 64"
                                                                                + " точки.");
                                                            Map<String, Object> point =
                                                                    new LinkedHashMap<>();
                                                            point.put("id", id);
                                                            points.add(point);
                                                        },
                                                        again),
                                        again)));
        list(p, "Точки сундуков", entries, 0, back);
    }

    private void loot(Player p, Ctx c, List<Map<String, Object>> table, Runnable back) {
        loot(p, c, table, false, back);
    }

    private void loot(
            Player p, Ctx c, List<Map<String, Object>> table, boolean chance, Runnable back) {
        List<Choice> choices = new ArrayList<>();
        for (Map<String, Object> item : table)
            choices.add(
                    new Choice(
                            String.valueOf(item.get("material")),
                            "Количество: "
                                    + item.get("amount")
                                    + (chance
                                            ? ". Шанс, %: " + item.getOrDefault("chance", 100)
                                            : ". Вес: " + item.getOrDefault("weight", 1)),
                            icon(String.valueOf(item.get("material"))),
                            () ->
                                    lootItem(
                                            p,
                                            c,
                                            table,
                                            item,
                                            chance,
                                            () -> loot(p, c, table, chance, back))));
        choices.add(
                new Choice(
                        "Добавить книгу-подсказку",
                        "Личный экземпляр каждому игроку. Страницы и повторы настраиваются"
                                + " отдельно.",
                        Material.WRITTEN_BOOK,
                        () ->
                                change(
                                        p,
                                        c,
                                        () -> {
                                            if (table.size() >= 128)
                                                throw new IllegalArgumentException(
                                                        "Максимум 128 строк.");
                                            int n = 1;
                                            while (containsBookId(c.plan.data, "hint_" + n)) n++;
                                            Map<String, Object> item = new LinkedHashMap<>();
                                            item.put("material", "WRITTEN_BOOK");
                                            item.put("amount", 1);
                                            item.put("weight", 1);
                                            item.put("chance", 100);
                                            item.put("book", hintDocument("hint_" + n));
                                            table.add(item);
                                        },
                                        () -> loot(p, c, table, chance, back))));
        choices.add(
                new Choice(
                        "Добавить предмет",
                        "Выбрать предмет Minecraft.",
                        Material.DIAMOND,
                        () ->
                                materials(
                                        p,
                                        false,
                                        key ->
                                                change(
                                                        p,
                                                        c,
                                                        () -> {
                                                            if (table.size() >= 128)
                                                                throw new IllegalArgumentException(
                                                                        "Максимум 128 строк"
                                                                                + " добычи.");
                                                            Map<String, Object> item =
                                                                    new LinkedHashMap<>();
                                                            item.put("material", key);
                                                            item.put("amount", 1);
                                                            item.put("weight", 1);
                                                            item.put("chance", 100);
                                                            table.add(item);
                                                        },
                                                        () -> loot(p, c, table, chance, back)),
                                        back,
                                        "")));
        list(p, "Предметы награды", choices, 0, back);
    }

    private void lootItem(
            Player p,
            Ctx c,
            List<Map<String, Object>> table,
            Map<String, Object> item,
            boolean chance,
            Runnable back) {
        View v = view(p, "Настройка предмета", back);
        Runnable again = () -> lootItem(p, c, table, item, chance, back);
        card(
                v,
                icon(String.valueOf(item.get("material"))),
                "Какой предмет",
                value(item, "material"),
                () ->
                        materials(
                                p,
                                false,
                                key -> change(p, c, () -> item.put("material", key), again),
                                again,
                                ""));
        number(
                v,
                p,
                c,
                "Количество за один выбор",
                item,
                "amount",
                1,
                64,
                false,
                "Если выбрана эта строка, выдаётся столько предметов.",
                again);
        number(
                v,
                p,
                c,
                chance ? "Шанс предмета, %" : "Вес предмета",
                item,
                chance ? "chance" : "weight",
                0,
                chance ? 100 : 10000,
                chance,
                chance
                        ? "Независимая проверка: 0 — никогда, 100 — всегда."
                        : "Относительная частота среди остальных строк.",
                again);
        text(
                v,
                p,
                c,
                "Название предмета",
                item,
                "display-name",
                "Необязательно. Для SopItemsCreator можно указать sop:ID_предмета.",
                again);
        if (item.get("book") instanceof Map)
            card(
                    v,
                    Material.WRITTEN_BOOK,
                    "Книга: страницы и повторная выдача",
                    "Личный экземпляр. Условие открытия — счётчик book:ID, количество 1.",
                    () -> hintBookSettings(p, c, m(item, "book"), again));
        card(
                v,
                Material.BARRIER,
                "Удалить предмет",
                "Удалить только эту строку таблицы.",
                () -> change(p, c, () -> table.remove(item), back));
        show(p, v);
    }

    private void puzzleList(Player p, Ctx c, Runnable back) {
        Map<String, Object> puzzles = m(c.plan.event(), "puzzles");
        List<Choice> choices = new ArrayList<>();
        for (String id : puzzles.keySet())
            choices.add(
                    new Choice(
                            id,
                            String.valueOf(m(puzzles, id).getOrDefault("question", "Вопрос")),
                            Material.TRIPWIRE_HOOK,
                            () -> puzzleSettings(p, c, id, () -> puzzleList(p, c, back))));
        choices.add(
                new Choice(
                        "Добавить головоломку",
                        "Уникальный ID: латиница, цифры, _ и -.",
                        Material.LIME_DYE,
                        () ->
                                prompt(
                                        p,
                                        "ID головоломки",
                                        "Например circuit_code",
                                        id -> {
                                            if (!id.matches("[a-z0-9][a-z0-9_-]{0,47}")
                                                    || puzzles.containsKey(id)
                                                    || puzzles.size() >= 32)
                                                throw new IllegalArgumentException(
                                                        "Нужен уникальный ID; максимум 32 задачи.");
                                            change(
                                                    p,
                                                    c,
                                                    () -> {
                                                        Map<String, Object> data =
                                                                new LinkedHashMap<>();
                                                        data.put("question", "Введи вопрос задачи");
                                                        data.put(
                                                                "answers",
                                                                new ArrayList<>(
                                                                        Collections.singletonList(
                                                                                "ответ")));
                                                        data.put("cooldown-seconds", 5);
                                                        puzzles.put(id, data);
                                                    },
                                                    () ->
                                                            puzzleSettings(
                                                                    p,
                                                                    c,
                                                                    id,
                                                                    () -> puzzleList(p, c, back)));
                                        },
                                        back)));
        list(p, "Головоломки с ответами", choices, 0, back);
    }

    private void puzzleSettings(Player p, Ctx c, String id, Runnable back) {
        Map<String, Object> data = m(m(c.plan.event(), "puzzles"), id);
        View v = view(p, "Головоломка: " + id, back);
        Runnable again = () -> puzzleSettings(p, c, id, back);
        text(
                v,
                p,
                c,
                "Вопрос",
                data,
                "question",
                "Показывается по /event puzzle. Максимум 500 символов.",
                again);
        text(
                v,
                p,
                c,
                "Подсказка",
                data,
                "hint",
                "По /event hint. Знак - отключает подсказку.",
                again);
        text(v, p, c, "При верном ответе", data, "success-message", "Текст после решения.", again);
        text(v, p, c, "При ошибке", data, "wrong-message", "Текст неправильного ответа.", again);
        number(
                v,
                p,
                c,
                "Пауза между попытками",
                data,
                "cooldown-seconds",
                1,
                60,
                false,
                "В секундах, отдельно для каждого игрока.",
                again);
        card(
                v,
                Material.PAPER,
                "Допустимые ответы",
                "Регистр, ё/е и лишние пробелы не учитываются.",
                () -> puzzleAnswers(p, c, data, again));
        card(
                v,
                Material.LECTERN,
                "Добавить задание ответа",
                "В конце сценария. Перемести к нужному этапу.",
                () ->
                        change(
                                p,
                                c,
                                () -> {
                                    ScenarioPlan.append(c.plan, "GOAL");
                                    Map<String, Object> stage =
                                            c.plan.stages().get(c.plan.stages().size() - 1);
                                    stage.put(
                                            "message",
                                            String.valueOf(data.get("question"))
                                                    + " · /event answer "
                                                    + id
                                                    + " <ответ>");
                                    Map<String, Object> goal = new LinkedHashMap<>();
                                    goal.put("type", "CUSTOM");
                                    goal.put("amount", 1);
                                    goal.put("target", "answer:" + id);
                                    stage.put(
                                            "objectives",
                                            new ArrayList<>(Collections.singletonList(goal)));
                                },
                                again));
        card(
                v,
                Material.BARRIER,
                "Удалить головоломку",
                "Сначала убери связанные задания ответа.",
                () -> change(p, c, () -> m(c.plan.event(), "puzzles").remove(id), back));
        show(p, v);
    }

    @SuppressWarnings("unchecked")
    private void puzzleAnswers(Player p, Ctx c, Map<String, Object> data, Runnable back) {
        List<String> answers =
                (List<String>) data.computeIfAbsent("answers", key -> new ArrayList<String>());
        List<Choice> choices = new ArrayList<>();
        for (int i = 0; i < answers.size(); i++) {
            final int index = i;
            choices.add(
                    new Choice(
                            answers.get(i),
                            "Нажми, чтобы удалить вариант.",
                            Material.PAPER,
                            () ->
                                    change(
                                            p,
                                            c,
                                            () -> answers.remove(index),
                                            () -> puzzleAnswers(p, c, data, back))));
        }
        choices.add(
                new Choice(
                        "Добавить вариант ответа",
                        "До 16 вариантов, по 128 символов.",
                        Material.LIME_DYE,
                        () ->
                                prompt(
                                        p,
                                        "Ответ",
                                        "Не показывается игрокам.",
                                        value -> {
                                            if (value.trim().isEmpty()
                                                    || value.length() > 128
                                                    || answers.size() >= 16)
                                                throw new IllegalArgumentException(
                                                        "Ответ до 128 символов, максимум 16"
                                                            + " вариантов.");
                                            change(
                                                    p,
                                                    c,
                                                    () -> answers.add(value),
                                                    () -> puzzleAnswers(p, c, data, back));
                                        },
                                        back)));
        list(p, "Ответы головоломки", choices, 0, back);
    }

    private void addHintChest(Ctx c) {
        Map<String, Object> settings = m(c.plan.data, "chests"),
                catalog = m(c.plan.data, "chest-types");
        List<Map<String, Object>> points = NativePlan.list(settings, "placements");
        if (catalog.size() >= 32 || points.size() >= 64)
            throw new IllegalArgumentException("Достигнут лимит типов или точек.");
        if (Boolean.TRUE.equals(settings.get("enabled")) && "DYNAMIC".equals(settings.get("mode")))
            throw new IllegalArgumentException(
                    "Для случайных сундуков добавь книгу в тип или используй сундук этапа.");
        int n = 1;
        while (catalog.containsKey("hint_" + n) || containsBookId(c.plan.data, "hint_" + n)) n++;
        String id = "hint_" + n;
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("material", "WRITTEN_BOOK");
        item.put("amount", 1);
        item.put("chance", 100);
        item.put("weight", 1);
        item.put("book", hintDocument(id));
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("name", "Сундук с подсказкой " + n);
        profile.put("visual", "VANILLA");
        profile.put("roll-mode", "CHANCE");
        profile.put("rolls", 1);
        profile.put("table", new ArrayList<>(Collections.singletonList(item)));
        catalog.put(id, profile);
        if (!Boolean.TRUE.equals(settings.get("enabled"))) settings.put("mode", "POINTS");
        settings.put("enabled", true);
        Map<String, Object> point = new LinkedHashMap<>();
        point.put("id", id);
        point.put("type", id);
        points.add(point);
    }

    private static boolean containsBookId(Object value, String id) {
        if (value instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) value;
            if (map.get("book") instanceof Map
                    && id.equals(((Map<?, ?>) map.get("book")).get("id"))) return true;
            for (Object child : map.values()) if (containsBookId(child, id)) return true;
        } else if (value instanceof List)
            for (Object child : (List<?>) value) if (containsBookId(child, id)) return true;
        return false;
    }

    private static Map<String, Object> hintDocument(String id) {
        Map<String, Object> book = new LinkedHashMap<>();
        book.put("id", id);
        book.put("title", "Забытый журнал");
        book.put("author", "Неизвестный автор");
        book.put("repeat", "RUN");
        book.put(
                "pages",
                new ArrayList<>(
                        Collections.singletonList(
                                "{player}, найди следующую подсказку на этой локации.")));
        return book;
    }

    private void hintBookSettings(Player p, Ctx c, Map<String, Object> book, Runnable back) {
        View v = view(p, "Книга-подсказка", back);
        Runnable again = () -> hintBookSettings(p, c, book, back);
        text(
                v,
                p,
                c,
                "Постоянный ID книги",
                book,
                "id",
                "Латиница, цифры, _ и -. Один ID — одна подсказка в событии.",
                again);
        text(
                v,
                p,
                c,
                "Название книги",
                book,
                "title",
                "1–32 символа. Подстановки: {player}, {event}.",
                again);
        text(v, p, c, "Автор", book, "author", "1–64 символа.", again);
        choice(
                v,
                p,
                c,
                "Повторная выдача",
                book,
                "repeat",
                options(
                        "PLAYTHROUGH",
                        "Каждая новая попытка игрока",
                        "RUN",
                        "Раз игроку за запуск события",
                        "FOREVER",
                        "Раз игроку навсегда"),
                "Получение считается при взятии, не при открытии сундука.",
                again);
        card(
                v,
                Material.LECTERN,
                "Добавить задание открытия книги",
                "Добавится в конец сценария. Перемести задание к нужному этапу.",
                () ->
                        change(
                                p,
                                c,
                                () -> {
                                    ScenarioPlan.append(c.plan, "GOAL");
                                    Map<String, Object> stage =
                                            c.plan.stages().get(c.plan.stages().size() - 1);
                                    stage.put(
                                            "message",
                                            "Откройте книгу «" + value(book, "title") + "».");
                                    Map<String, Object> goal = new LinkedHashMap<>();
                                    goal.put("type", "CUSTOM");
                                    goal.put("amount", 1);
                                    goal.put("target", "book:" + value(book, "id"));
                                    stage.put(
                                            "objectives",
                                            new ArrayList<>(Collections.singletonList(goal)));
                                },
                                again));
        card(
                v,
                Material.WRITTEN_BOOK,
                "Страницы книги",
                "До 50 страниц. Для открытия по этапу: свой счётчик book:"
                        + value(book, "id")
                        + ", количество 1.",
                () -> hintPages(p, c, book, again));
        show(p, v);
    }

    @SuppressWarnings("unchecked")
    private void hintPages(Player p, Ctx c, Map<String, Object> book, Runnable back) {
        List<String> pages = (List<String>) book.get("pages");
        List<Choice> choices = new ArrayList<>();
        for (int i = 0; i < pages.size(); i++) {
            final int index = i;
            choices.add(
                    new Choice(
                            "Страница " + (i + 1),
                            pages.get(i),
                            Material.PAPER,
                            () -> hintPage(p, c, book, index, () -> hintPages(p, c, book, back))));
        }
        choices.add(
                new Choice(
                        "Добавить страницу",
                        "Максимум 50 страниц.",
                        Material.WRITABLE_BOOK,
                        () ->
                                change(
                                        p,
                                        c,
                                        () -> {
                                            if (pages.size() >= 50)
                                                throw new IllegalArgumentException(
                                                        "Максимум 50 страниц.");
                                            pages.add("");
                                        },
                                        () -> hintPages(p, c, book, back))));
        list(p, "Страницы книги", choices, 0, back);
    }

    @SuppressWarnings("unchecked")
    private void hintPage(Player p, Ctx c, Map<String, Object> book, int index, Runnable back) {
        List<String> pages = (List<String>) book.get("pages");
        View v = view(p, "Страница " + (index + 1), back);
        Runnable again = () -> hintPage(p, c, book, index, back);
        for (boolean append : new boolean[] {false, true})
            card(
                    v,
                    Material.WRITABLE_BOOK,
                    append ? "Дополнить текст" : "Заменить текст",
                    "Текст: "
                            + pages.get(index)
                            + ". Перенос строки: \\n. Длинный текст можно дополнять частями.",
                    () ->
                            prompt(
                                    p,
                                    "Текст страницы",
                                    "Подстановки: {player}, {event}. Перенос строки: \\n.",
                                    value -> {
                                        String next =
                                                (append ? pages.get(index) : "")
                                                        + value.replace("\\n", "\n");
                                        if (next.length() > 2048)
                                            throw new IllegalArgumentException(
                                                    "Страница до 2048 символов.");
                                        change(p, c, () -> pages.set(index, next), again);
                                    },
                                    again));
        card(
                v,
                Material.BARRIER,
                "Удалить страницу",
                "В книге должна остаться хотя бы одна страница.",
                () ->
                        change(
                                p,
                                c,
                                () -> {
                                    if (pages.size() < 2)
                                        throw new IllegalArgumentException("Нужна одна страница.");
                                    pages.remove(index);
                                },
                                back));
        show(p, v);
    }

    private void schedule(View v, Player p, Ctx c, Runnable back) {
        Map<String, Object> e = c.plan.event();
        choice(
                v,
                p,
                c,
                "Как запускать событие",
                e,
                "schedule",
                options(
                        "MANUAL",
                        "Только вручную",
                        "INTERVAL",
                        "Через одинаковый промежуток",
                        "RANDOM_INTERVAL",
                        "Через случайный промежуток",
                        "DAILY",
                        "Каждый день в заданное время",
                        "WEEKLY",
                        "В заданный день недели",
                        "RANDOM_POOL",
                        "Непредсказуемый общий пул"),
                "Настроенное расписание действует только после явного включения события.",
                back);
        String schedule = String.valueOf(e.get("schedule"));
        if (schedule.equals("INTERVAL"))
            number(
                    v,
                    p,
                    c,
                    "Промежуток, секунд",
                    e,
                    "interval-seconds",
                    30,
                    31536000,
                    false,
                    "Пауза между запусками.",
                    back);
        if (schedule.equals("RANDOM_INTERVAL")) {
            number(
                    v,
                    p,
                    c,
                    "Минимальная пауза, секунд",
                    e,
                    "random-interval-min-seconds",
                    30,
                    31536000,
                    false,
                    "",
                    back);
            number(
                    v,
                    p,
                    c,
                    "Максимальная пауза, секунд",
                    e,
                    "random-interval-max-seconds",
                    30,
                    31536000,
                    false,
                    "Не меньше минимальной.",
                    back);
        }
        if (schedule.equals("DAILY") || schedule.equals("WEEKLY"))
            text(
                    v,
                    p,
                    c,
                    "Время запуска",
                    e,
                    "schedule-time",
                    "Формат ЧЧ:ММ, например 19:30. Часовой пояс сервера.",
                    back);
        if (schedule.equals("WEEKLY"))
            choice(
                    v,
                    p,
                    c,
                    "День недели",
                    e,
                    "schedule-day",
                    options(
                            "MONDAY",
                            "Понедельник",
                            "TUESDAY",
                            "Вторник",
                            "WEDNESDAY",
                            "Среда",
                            "THURSDAY",
                            "Четверг",
                            "FRIDAY",
                            "Пятница",
                            "SATURDAY",
                            "Суббота",
                            "SUNDAY",
                            "Воскресенье"),
                    "",
                    back);
        if (schedule.equals("RANDOM_POOL")) {
            Map<String, Object> pool = m(e, "random-pool");
            number(
                    v,
                    p,
                    c,
                    "Как часто выбирать событие",
                    pool,
                    "weight",
                    1,
                    10000,
                    false,
                    "Вес относительно других событий пула. Больший вес выбирается чаще.",
                    back);
            number(
                    v,
                    p,
                    c,
                    "Личная пауза события, секунд",
                    pool,
                    "cooldown-seconds",
                    1,
                    31536000,
                    false,
                    "Сколько ждать после его запуска.",
                    back);
            number(
                    v,
                    p,
                    c,
                    "Минимум игроков онлайн",
                    pool,
                    "min-online",
                    1,
                    1000,
                    false,
                    "Событие участвует в выборе при таком онлайне.",
                    back);
            card(
                    v,
                    Material.CLOCK,
                    "Общий случайный пул",
                    "За день может не быть событий. Общая частота и дневной предел задаются в"
                            + " настройках пула сервера.",
                    null);
        }
    }

    private void imported(Player p, Ctx c) throws IOException {
        DraftSpec spec = c.plan.validate();
        boolean exists = repository.ids().contains(spec.id);
        if (exists && (c.base.isEmpty() || !c.base.equals(repository.revision(spec.id))))
            throw new IllegalArgumentException(
                    "Черновик изменён другим редактором. Открой его заново или задай новый ID для"
                            + " своего варианта.");
        YamlConfiguration bundle = new YamlConfiguration();
        bundle.set("format", "voidrift-drafts");
        bundle.set("version", 8);
        bundle.set("drafts", Collections.singletonList(c.plan.portable()));
        repository.importBundle(bundle, exists);
        c.base = repository.revision(spec.id);
        save(p, c);
    }

    private void binding(View v, Player p, Ctx c, Runnable back) {
        DraftSpec spec;
        try {
            spec = c.plan.validate();
        } catch (IllegalArgumentException ex) {
            card(
                    v,
                    Material.REDSTONE,
                    "Нужно исправить правила",
                    ex.getMessage() + ". Вернись к соответствующему шагу.",
                    null);
            return;
        }
        card(
                v,
                Material.LIME_DYE,
                "Правила заполнены",
                "Проверка структуры пройдена. Точек для привязки: "
                        + spec.points.size()
                        + ". Событие ещё не установлено.",
                null);
        card(
                v,
                Material.COMPASS,
                "Привязать позиции — пошагово",
                "Границы, вход, выход, мобы и цели — только те, которые нужны этому сценарию.",
                () -> {
                    try {
                        imported(p, c);
                        plugin.getPositionWizard()
                                .start(p, c.plan.id(), null, () -> editDraft(p, c.plan.id()));
                    } catch (IOException | IllegalArgumentException ex) {
                        fail(p, ex);
                    }
                });
        card(
                v,
                Material.BOOK,
                "Установить сценарий",
                "После всех точек. Событие будет сохранено выключенным; запуск — отдельным"
                        + " действием.",
                () -> {
                    try {
                        imported(p, c);
                        if (!repository.pending(c.plan.id()).isEmpty()) {
                            message(p, "Сначала отметь оставшиеся точки.");
                            points(p, c, back);
                            return;
                        }
                        confirmInstall(p, c, back);
                    } catch (IOException | IllegalArgumentException ex) {
                        fail(p, ex);
                    }
                });
    }

    public void mark(Player p, String id, String key) {
        cancelInput(p);
        Ctx c = current(p);
        if (!c.plan.id().equals(id))
            throw new IllegalArgumentException("Открой заготовку " + id + " через /riftadmin.");
        try {
            imported(p, c);
            if (!key.equals("menu")) {
                repository.bindNext(id, key, p.getLocation());
                c.base = repository.revision(id);
                save(p, c);
                message(p, "Точка сохранена. Остальные привязки не изменились.");
            }
            points(p, c, () -> step(p, 5));
        } catch (IOException ex) {
            throw new IllegalArgumentException("Не удалось записать точку: " + ex.getMessage());
        }
    }

    private void positionMode(Player p, Ctx c, String key) {
        plugin.getPositionWizard().start(p, c.plan.id(), key, () -> editDraft(p, c.plan.id()));
    }

    private void points(Player p, Ctx c, Runnable back) {
        View v = view(p, "Привязка позиций", back);
        card(
                v,
                Material.COMPASS,
                "Продолжить пошаговую привязку",
                "Панель быстрого доступа проведёт только по оставшимся точкам.",
                () ->
                        plugin.getPositionWizard()
                                .start(p, c.plan.id(), null, () -> editDraft(p, c.plan.id())));
        card(
                v,
                Material.MAP,
                "Исправить сохранённую позицию",
                "Дополнительный список всех точек. Обычная привязка проходит без меню.",
                () -> pointList(p, c, back));
    }

    private void pointList(Player p, Ctx c, Runnable back) {
        DraftSpec spec = repository.get(c.plan.id());
        Set<String> pending = new HashSet<>(repository.pending(spec.id));
        List<Choice> entries = new ArrayList<>();
        for (Map.Entry<String, String> point : spec.points.entrySet())
            entries.add(
                    new Choice(
                            (pending.contains(point.getKey()) ? "○ " : "✓ ") + point.getValue(),
                            repository.position(spec.id, point.getKey()),
                            pending.contains(point.getKey()) ? Material.COMPASS : Material.LIME_DYE,
                            () ->
                                    plugin.getPositionWizard()
                                            .start(
                                                    p,
                                                    c.plan.id(),
                                                    point.getKey(),
                                                    () -> editDraft(p, c.plan.id()))));
        if (entries.isEmpty())
            entries.add(
                    new Choice(
                            "Разметка не нужна",
                            "Для этого события не нужны отдельная арена и порталы.",
                            Material.PAPER,
                            back));
        list(p, "Точки события", entries, 0, back);
    }

    private void confirmInstall(Player p, Ctx c, Runnable back) {
        boolean replace = runtime("events.yml").contains("events." + c.plan.id());
        View v = view(p, "Установка события", back);
        card(
                v,
                Material.PAPER,
                c.plan.id(),
                replace
                        ? "Заменит правила существующего события. Событие останется выключенным."
                                + " Арены мира и постройки не удаляются."
                        : "Создаст новое выключенное событие. После проверки его можно включить.",
                null);
        card(
                v,
                Material.LIME_DYE,
                replace ? "Заменить и оставить выключенным" : "Установить выключенным",
                "Применить подготовленные правила и привязки.",
                () -> {
                    try {
                        if (!c.runtime.isEmpty() && !c.runtime.equals(runtimeHash()))
                            throw new IllegalArgumentException(
                                    "Файлы сервера изменились после открытия заготовки. Открой"
                                            + " событие заново или сохрани вариант с новым ID.");
                        if (!c.base.equals(repository.revision(c.plan.id())))
                            throw new IllegalArgumentException(
                                    "Привязки изменены другим администратором. Открой их заново.");
                        repository.publish(c.plan.id(), replace);
                        c.runtime = "";
                        save(p, c);
                        message(
                                p,
                                "Сценарий установлен и выключен. Сначала проверь его, затем включи"
                                        + " или запусти.");
                        manage(p, c.plan.id());
                    } catch (IOException | IllegalArgumentException ex) {
                        fail(p, ex);
                    }
                });
        show(p, v);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void click(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof View)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player p = (Player) event.getWhoClicked();
        View v = (View) top.getHolder();
        if (!v.owner.equals(p.getUniqueId())
                || !p.hasPermission("voidrift.admin")
                || event.getClick() != ClickType.LEFT) return;
        Runnable action = v.actions.get(event.getRawSlot());
        if (action == null || event.getRawSlot() < 0 || event.getRawSlot() >= top.getSize()) return;
        Bukkit.getScheduler()
                .runTask(
                        plugin,
                        () -> {
                            if (!p.isOnline()
                                    || !p.hasPermission("voidrift.admin")
                                    || p.getOpenInventory().getTopInventory() != top) return;
                            try {
                                action.run();
                            } catch (IllegalArgumentException ex) {
                                fail(p, ex);
                            }
                        });
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof View) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void chat(AsyncPlayerChatEvent event) {
        UUID owner = event.getPlayer().getUniqueId();
        Input input = inputs.get(owner);
        if (input == null) return;
        event.setCancelled(true);
        String text = event.getMessage().trim();
        Player p = event.getPlayer();
        Bukkit.getScheduler()
                .runTask(
                        plugin,
                        () -> {
                            if (inputs.get(owner) != input) return;
                            if (!p.isOnline() || !p.hasPermission("voidrift.admin")) {
                                inputs.remove(owner, input);
                                return;
                            }
                            if (text.equalsIgnoreCase("отмена")
                                    || text.equalsIgnoreCase("cancel")
                                    || text.equalsIgnoreCase("назад")) {
                                inputs.remove(owner, input);
                                input.back.run();
                                return;
                            }
                            try {
                                if (text.isEmpty() || text.length() > 512)
                                    throw new IllegalArgumentException(
                                            "Нужен ответ длиной 1–512 символов.");
                                input.accept.accept(text);
                                inputs.remove(owner, input);
                            } catch (IllegalArgumentException ex) {
                                message(
                                        p,
                                        ex.getMessage() + " Попробуй снова или напиши «отмена».");
                            }
                        });
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        inputs.remove(event.getPlayer().getUniqueId());
        sessions.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void commands(PlayerCommandSendEvent event) {
        for (String name : new ArrayList<>(event.getCommands())) {
            String plain = name.toLowerCase(Locale.ROOT);
            if (plain.startsWith("voidrift:")
                    || Arrays.asList("eventadmin", "evadmin", "ev", "events", "rift")
                                    .contains(plain)
                            && plugin.getCommand(plain) != null) event.getCommands().remove(name);
        }
    }
}
