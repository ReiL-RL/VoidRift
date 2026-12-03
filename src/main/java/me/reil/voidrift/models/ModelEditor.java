package me.reil.voidrift.models;

import me.reil.voidrift.VoidRiftPlugin;


import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Private inventory model editor; no player hotbar replacement and no chat broadcast. */
public final class ModelEditor implements Listener {
    private final VoidRiftPlugin plugin;
    private final ModelManager models;
    private final Map<UUID, Consumer<String>> inputs = new ConcurrentHashMap<>();
    private final Map<UUID, Runnable> retryPrompts = new HashMap<>();
    private static final int[] SLOTS = {
        10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38,
        39, 40, 41, 42, 43
    };

    private static final class View implements InventoryHolder {
        UUID owner;
        Inventory inventory;
        Map<Integer, Runnable> actions = new HashMap<>();
        int next;

        public Inventory getInventory() {
            return inventory;
        }
    }

    private interface Edit {
        void run() throws Exception;
    }

    public ModelEditor(VoidRiftPlugin plugin, ModelManager models) {
        this.plugin = plugin;
        this.models = models;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    private void message(Player p, String text) {
        p.sendMessage(ChatColor.GOLD + "Модели » " + ChatColor.GRAY + text);
    }

    private void edit(Player p, Edit action) {
        try {
            action.run();
        } catch (Exception ex) {
            message(p, "Не сохранено: " + ex.getMessage());
            Runnable retry=retryPrompts.get(p.getUniqueId());if(retry!=null)retry.run();
        }
    }

    private View view(Player p, String title, Runnable back) {
        View v = new View();
        v.owner = p.getUniqueId();
        String name = "Модели • " + title;
        v.inventory =
                Bukkit.createInventory(v, 54, name.length() > 32 ? name.substring(0, 32) : name);
        for (int i = 0; i < 54; i++) button(v, i, Material.GRAY_STAINED_GLASS_PANE, " ", "", null);
        button(v, 49, Material.ARROW, "Назад", "Вернуться без потери настроек", back);
        button(
                v,
                53,
                Material.BARRIER,
                "Закрыть",
                "Все подтверждённые изменения сохранены",
                p::closeInventory);
        return v;
    }

    private void button(
            View v, int slot, Material icon, String name, String hint, Runnable action) {
        ItemStack item = new ItemStack(icon);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + name);
        List<String> lore = new ArrayList<>();
        String remaining = hint;
        while (remaining.length() > 38) {
            int end = remaining.lastIndexOf(' ', 38);
            if (end < 8) end = 38;
            lore.add(ChatColor.GRAY + remaining.substring(0, end));
            remaining = remaining.substring(end).trim();
        }
        lore.add(ChatColor.GRAY + remaining);
        meta.setLore(lore);
        item.setItemMeta(meta);
        v.inventory.setItem(slot, item);
        if (action != null) v.actions.put(slot, action);
    }

    private void card(View v, Material icon, String name, String hint, Runnable action) {
        if (v.next < SLOTS.length) button(v, SLOTS[v.next++], icon, name, hint, action);
    }

    private void show(Player p, View v) {
        inputs.remove(p.getUniqueId());
        retryPrompts.remove(p.getUniqueId());
        p.openInventory(v.inventory);
    }

    private void prompt(
            Player p, String title, String hint, Consumer<String> input, Runnable back) {
        retryPrompts.put(p.getUniqueId(),()->prompt(p,title,hint,input,back));
        p.closeInventory();
        message(p, title + ". " + hint + " Отмена — назад.");
        inputs.put(
                p.getUniqueId(),
                text -> {
                    if (text.equalsIgnoreCase("отмена") || text.equalsIgnoreCase("cancel")) {
                        back.run();
                        return;
                    }
                    input.accept(text);
                });
    }

    public void home(Player p) {
        if (!ModelAccess.admin(p)) return;
        list(p, new ArrayList<>(models.ids()), 0);
    }

    private void list(Player p, List<String> ids, int page) {
        View v = view(p, "Каталог", p::closeInventory);
        button(v,47,Material.CLOCK,"Перечитать модели","Загрузить внешние изменения models.yml.",()->edit(p,()->{models.reload();home(p);}));
        for (int i = page * 26; i < Math.min(ids.size(), (page + 1) * 26); i++) {
            String id = ids.get(i);
            card(
                    v,
                    Material.CHEST,
                    models.name(id),
                    "ID: " + id + ". Части, вид, анимация и размещение.",
                    () -> model(p, id));
        }
        card(
                v,
                Material.ANVIL,
                "Создать модель",
                "Новый ID, затем части и предметы ресурспака.",
                () ->
                        prompt(
                                p,
                                "ID новой модели",
                                "Строчная латиница, цифры, _ и -.",
                                id ->
                                        edit(
                                                p,
                                                () -> {
                                                    models.create(id);
                                                    model(p, id);
                                                }),
                                () -> home(p)));
        card(
                v,
                Material.KNOWLEDGE_BOOK,
                "Как подготовить модель",
                "Форму и текстуры создают в Blockbench. Здесь связываются части с предметами,"
                    + " настраиваются позиции и открытие. Содержимое сундука задаётся в VoidRift.",
                null);
        if (page > 0)
            button(v, 45, Material.ARROW, "Предыдущая страница", "", () -> list(p, ids, page - 1));
        if ((page + 1) * 26 < ids.size())
            button(v, 53, Material.ARROW, "Следующая страница", "", () -> list(p, ids, page + 1));
        show(p, v);
    }

    private void model(Player p, String id) {
        View v = view(p, models.name(id), () -> home(p));
        Runnable back = () -> model(p, id);
        ConfigurationSection s = models.section(id);
        card(
                v,
                Material.NAME_TAG,
                "Название",
                models.name(id),
                () ->
                        prompt(
                                p,
                                "Название модели",
                                "До 100 символов.",
                                text ->
                                        edit(
                                                p,
                                                () -> {
                                                    if (text.length() > 100
                                                            || text.trim().isEmpty())
                                                        throw new IllegalArgumentException(
                                                                "Название: 1..100 символов");
                                                    models.update(id, "name", text);
                                                    back.run();
                                                }),
                                back));
        card(
                v,
                Material.CRAFTING_TABLE,
                "Части модели",
                "Корпус, крышка и другие отдельные элементы.",
                () -> parts(p, id));
        duration(v, p, id, "animation.open-ticks", "Время открытия", back);
        duration(v, p, id, "animation.close-ticks", "Время закрытия", back);
        card(
                v,
                Material.SLIME_BLOCK,
                "Область нажатия",
                "Ширина "
                        + s.getDouble("hitbox.width", 1)
                        + ", высота "
                        + s.getDouble("hitbox.height", 1)
                        + ". Введи ширину и высоту в блоках.",
                () ->
                        prompt(
                                p,
                                "Область нажатия",
                                "Два числа: ширина высота, например 1.35 1.15.",
                                text ->
                                        edit(
                                                p,
                                                () -> {
                                                    double[] n = numbers(text, 2);
                                                    Map<String, Object> value =
                                                            new LinkedHashMap<>();
                                                    value.put("width", n[0]);
                                                    value.put("height", n[1]);
                                                    models.update(id, "hitbox", value);
                                                    back.run();
                                                }),
                                back));
        card(
                v,
                Material.PAPER,
                "Получить предмет размещения",
                "ПКМ по поверхности — поставить модель. Блоки мира не меняются.",
                () -> {
                    p.getInventory()
                            .addItem(models.placer(id))
                            .values()
                            .forEach(item -> p.getWorld().dropItemNaturally(p.getLocation(), item));
                    message(p, "Предмет размещения выдан.");
                });
        card(
                v,
                Material.ARMOR_STAND,
                "Поставить здесь",
                "Модель будет сохранена на месте твоих ног. ПКМ по ней — открыть/закрыть для"
                    + " проверки.",
                () ->
                        edit(
                                p,
                                () -> {
                                    if (!ModelAccess.canBuild(p, p.getLocation()))
                                        throw new IllegalArgumentException(
                                                "Размещение здесь запрещено");
                                    models.place(id, p.getLocation());
                                    message(
                                            p,
                                            "Модель поставлена. Для удаления выбери кнопку рядом.");
                                    back.run();
                                }));
        card(
                v,
                Material.RED_DYE,
                "Убрать ближайшую модель",
                "Только размещённую через этот каталог, не сундуки активного события.",
                () -> remove(p, back));
        card(v,Material.WRITABLE_BOOK,"Создать копию модели","Сохранит исходник и создаст отдельный ID для другого типа сундука.",()->prompt(p,"ID новой копии","Строчная латиница, цифры, _ и -.",next->edit(p,()->{models.copy(id,next);model(p,next);}),back));
        show(p, v);
    }

    private void remove(Player p, Runnable back) {
        String key = models.nearest(p.getLocation(), 5);
        if (key == null) {
            message(p, "Рядом нет сохранённых моделей.");
            return;
        }
        View v = view(p, "Убрать модель?", back);
        card(v, Material.MAP, "Выбрана модель", models.describe(key), null);
        card(
                v,
                Material.RED_DYE,
                "Да, убрать",
                "Блоки и постройки останутся.",
                () ->
                        edit(
                                p,
                                () -> {
                                    models.remove(key);
                                    message(p, "Модель убрана.");
                                    back.run();
                                }));
        show(p, v);
    }

    private void duration(View v, Player p, String id, String key, String title, Runnable back) {
        double seconds = models.section(id).getInt(key, 10) / 20.0;
        card(
                v,
                Material.CLOCK,
                title,
                "Сейчас: " + seconds + " сек.",
                () ->
                        prompt(
                                p,
                                title,
                                "Секунды: от 0.05 до 60.",
                                text ->
                                        edit(
                                                p,
                                                () -> {
                                                    double value =
                                                            Double.parseDouble(
                                                                    text.replace(',', '.'));
                                                    if (!Double.isFinite(value)
                                                            || value < .05
                                                            || value > 60)
                                                        throw new IllegalArgumentException(
                                                                "От 0.05 до 60 секунд");
                                                    models.update(
                                                            id, key, (int) Math.round(value * 20));
                                                    back.run();
                                                }),
                                back));
    }

    private void parts(Player p, String id) {
        View v = view(p, "Части модели", () -> model(p, id));
        ConfigurationSection all = models.section(id).getConfigurationSection("parts");
        // Definition validation limits the count; pages reserve room for the add action.
        List<String> names = new ArrayList<>(all.getKeys(false));
        partPage(p, id, names, 0);
    }

    private void partPage(Player p, String id, List<String> names, int page) {
        View v = view(p, "Части модели", () -> model(p, id));
        for (int i = page * 27; i < Math.min(names.size(), (page + 1) * 27); i++) {
            String part = names.get(i);
            card(
                    v,
                    Material.CHEST,
                    part,
                    "Предмет, закрытое и открытое положение, точка вращения.",
                    () -> part(p, id, part));
        }
        card(
                v,
                Material.ANVIL,
                "Добавить часть",
                "Например: lid, handle, crystal.",
                () ->
                        prompt(
                                p,
                                "Имя части",
                                "Строчная латиница, цифры, _ и -.",
                                name ->
                                        edit(
                                                p,
                                                () -> {
                                                    models.addPart(id, name);
                                                    part(p, id, name);
                                                }),
                                () -> parts(p, id)));
        if (page > 0)
            button(
                    v,
                    45,
                    Material.ARROW,
                    "Предыдущая страница",
                    "",
                    () -> partPage(p, id, names, page - 1));
        if ((page + 1) * 27 < names.size())
            button(
                    v,
                    53,
                    Material.ARROW,
                    "Следующая страница",
                    "",
                    () -> partPage(p, id, names, page + 1));
        show(p, v);
    }

    private void part(Player p, String id, String part) {
        View v = view(p, part, () -> parts(p, id));
        Runnable back = () -> part(p, id, part);
        String root = "parts." + part;
        ConfigurationSection s = models.section(id).getConfigurationSection(root);
        card(
                v,
                Material.SPAWNER,
                "ID блока SopCustomBlocks",
                s.getString("block-id", "Не выбран")
                        + ". Знак - включает прямые настройки предмета ниже.",
                () ->
                        prompt(
                                p,
                                "ID блока",
                                "ID из blocks.yml или -.",
                                text ->
                                        edit(
                                                p,
                                                () -> {
                                                    models.update(
                                                            id,
                                                            root + ".block-id",
                                                            text.equals("-") ? null : text);
                                                    back.run();
                                                }),
                                back));
        if (s.getString("block-id", "").isEmpty()) {
            card(
                    v,
                    Material.ITEM_FRAME,
                    "Материал предмета",
                    s.getString("material", "PAPER"),
                    () ->
                            prompt(
                                    p,
                                    "Материал",
                                    "Например PAPER или CHEST.",
                                    text ->
                                            edit(
                                                    p,
                                                    () -> {
                                                        models.update(
                                                                id,
                                                                root + ".material",
                                                                text.toUpperCase(Locale.ROOT));
                                                        back.run();
                                                    }),
                                    back));
            card(
                    v,
                    Material.PAINTING,
                    "Модель ресурспака",
                    s.getString("item-model", "Не задана")
                            + ". ID предметной модели namespace:path, не путь к PNG.",
                    () ->
                            prompt(
                                    p,
                                    "ID модели ресурспака",
                                    "Например sopcustomblocks:chests/fantasy/body. Знак - очищает.",
                                    text ->
                                            edit(
                                                    p,
                                                    () -> {
                                                        models.update(
                                                                id,
                                                                root + ".item-model",
                                                                text.equals("-") ? null : text);
                                                        back.run();
                                                    }),
                                    back));
            card(
                    v,
                    Material.CRAFTING_TABLE,
                    "CustomModelData",
                    s.getString("custom-model-data", "Не задан") + ". Для моделей старого формата.",
                    () ->
                            prompt(
                                    p,
                                    "CustomModelData",
                                    "Целое число от 0 или - для очистки.",
                                    text ->
                                            edit(
                                                    p,
                                                    () -> {
                                                        models.update(
                                                                id,
                                                                root + ".custom-model-data",
                                                                text.equals("-")
                                                                        ? null
                                                                        : Integer.parseInt(text));
                                                        back.run();
                                                    }),
                                    back));
        }
        vector(
                v,
                p,
                id,
                root + ".closed",
                "Положение закрытой части",
                new String[] {"x", "y", "z"},
                new double[] {.5, .5, .5},
                back);
        vector(
                v,
                p,
                id,
                root + ".closed",
                "Поворот закрытой части",
                new String[] {"rotation-x", "rotation-y", "rotation-z"},
                new double[] {0, 0, 0},
                back);
        vector(
                v,
                p,
                id,
                root + ".closed",
                "Размер части",
                new String[] {"scale-x", "scale-y", "scale-z"},
                new double[] {1, 1, 1},
                back);
        vector(
                v,
                p,
                id,
                root + ".pivot",
                "Точка вращения",
                new String[] {"x", "y", "z"},
                new double[] {0, 0, 0},
                back);
        vector(
                v,
                p,
                id,
                root + ".open",
                "Положение открытой части",
                new String[] {"x", "y", "z"},
                new double[] {
                    s.getDouble("closed.x", .5),
                    s.getDouble("closed.y", .5),
                    s.getDouble("closed.z", .5)
                },
                back);
        vector(
                v,
                p,
                id,
                root + ".open",
                "Поворот открытой части",
                new String[] {"rotation-x", "rotation-y", "rotation-z"},
                new double[] {
                    s.getDouble("closed.rotation-x", 0),
                    s.getDouble("closed.rotation-y", 0),
                    s.getDouble("closed.rotation-z", 0)
                },
                back);
        card(
                v,
                Material.RED_DYE,
                "Удалить часть",
                "В модели должна остаться хотя бы одна часть.",
                () -> {
                    View confirm = view(p, "Удалить часть?", back);
                    card(
                            confirm,
                            Material.RED_DYE,
                            "Удалить " + part,
                            "Изменит модель и обновит её размещённые экземпляры.",
                            () ->
                                    edit(
                                            p,
                                            () -> {
                                                models.removePart(id, part);
                                                parts(p, id);
                                            }));
                    show(p, confirm);
                });
        show(p, v);
    }

    private void vector(
            View v,
            Player p,
            String id,
            String path,
            String title,
            String[] keys,
            double[] fallback,
            Runnable back) {
        ConfigurationSection s = models.section(id);
        String value =
                s.getDouble(path + "." + keys[0], fallback[0])
                        + " "
                        + s.getDouble(path + "." + keys[1], fallback[1])
                        + " "
                        + s.getDouble(path + "." + keys[2], fallback[2]);
        card(
                v,
                Material.COMPASS,
                title,
                "Сейчас: " + value + ". Позиции в блоках, повороты в градусах.",
                () ->
                        prompt(
                                p,
                                title,
                                "Три числа X Y Z через пробел. Например " + value,
                                text ->
                                        edit(
                                                p,
                                                () -> {
                                                    double[] n = numbers(text, 3);
                                                    ConfigurationSection old =
                                                            models.section(id)
                                                                    .getConfigurationSection(path);
                                                    Map<String, Object> next =
                                                            new LinkedHashMap<>();
                                                    if (old != null)
                                                        next.putAll(old.getValues(false));
                                                    for (int i = 0; i < 3; i++)
                                                        next.put(keys[i], n[i]);
                                                    models.update(id, path, next);
                                                    back.run();
                                                }),
                                back));
    }

    private static double[] numbers(String text, int count) {
        String[] values = text.trim().replace(',', '.').split("[;\\s]+");
        if (values.length != count) throw new IllegalArgumentException("Нужно чисел: " + count);
        double[] result = new double[count];
        for (int i = 0; i < count; i++) {
            result[i] = Double.parseDouble(values[i]);
            if (!Double.isFinite(result[i]))
                throw new IllegalArgumentException("Нужно конечное число");
        }
        return result;
    }

    @EventHandler
    public void click(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof View)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player p = (Player) event.getWhoClicked();
        View v = (View) top.getHolder();
        if (!v.owner.equals(p.getUniqueId())
                || !ModelAccess.admin(p)
                || event.getClick() != ClickType.LEFT) return;
        Runnable action = v.actions.get(event.getRawSlot());
        if (action != null)
            Bukkit.getScheduler()
                    .runTask(
                            plugin,
                            () -> {
                                if (p.isOnline()
                                        && ModelAccess.admin(p)
                                        && p.getOpenInventory().getTopInventory() == top)
                                    edit(p, action::run);
                            });
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof View) event.setCancelled(true);
    }

    @EventHandler
    public void chat(AsyncPlayerChatEvent event) {
        Consumer<String> input = inputs.get(event.getPlayer().getUniqueId());
        if (input == null) return;
        event.setCancelled(true);
        Bukkit.getScheduler()
                .runTask(
                        plugin,
                        () -> {
                            if (inputs.remove(event.getPlayer().getUniqueId(), input)
                                    && event.getPlayer().isOnline()
                                    && ModelAccess.admin(event.getPlayer()))
                                input.accept(event.getMessage().trim());
                        });
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        inputs.remove(event.getPlayer().getUniqueId());
        retryPrompts.remove(event.getPlayer().getUniqueId());
    }
}
