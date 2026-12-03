package me.reil.voidrift.draft;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.*;
import java.util.*;

public final class DraftCommands {
    private final DraftRepository repository;
    private final File folder;
    private EditorServer editorServer;
    private DraftPositionWizard positionWizard;

    public void setPositionWizard(DraftPositionWizard wizard) {
        positionWizard = wizard;
    }

    public void setEditorServer(EditorServer editorServer) {
        this.editorServer = editorServer;
    }

    public DraftCommands(DraftRepository repository, File folder) {
        this.repository = repository;
        this.folder = folder;
    }

    public List<String> complete(String[] args) {
        try {
            List<String> options = new ArrayList<>();
            if (args[0].equalsIgnoreCase("editor") && args.length == 2)
                options.addAll(Arrays.asList("file", "web", "close"));
            if (args[0].equalsIgnoreCase("draft")) {
                if (args.length == 2)
                    options.addAll(
                            Arrays.asList(
                                    "list", "setup", "status", "points", "here", "undo", "back",
                                    "publish"));
                else if (args.length == 3) options.addAll(repository.ids());
                else if (args.length == 4
                        && Arrays.asList("here", "undo", "back", "setup")
                                .contains(args[1].toLowerCase(Locale.ROOT)))
                    options.addAll(repository.get(args[2]).points.keySet());
                else if (args.length == 4 && args[1].equalsIgnoreCase("publish"))
                    options.add("replace");
            } else if (args[0].equalsIgnoreCase("import")) {
                if (args.length == 2) {
                    String[] files =
                            new File(folder, "imports")
                                    .list(
                                            (dir, name) ->
                                                    name.matches(
                                                            "[A-Za-z0-9][A-Za-z0-9._-]{0,79}\\.(?:json|yml|yaml)"));
                    if (files != null) options.addAll(Arrays.asList(files));
                } else if (args.length == 3) options.add("replace");
            }
            String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
            options.removeIf(value -> !value.toLowerCase(Locale.ROOT).startsWith(prefix));
            return options;
        } catch (IllegalArgumentException ex) {
            return Collections.emptyList();
        }
    }

    public void run(CommandSender sender, String[] args) {
        try {
            if (args[0].equalsIgnoreCase("editor")) {
                if (args.length >= 2 && args[1].equalsIgnoreCase("web")) {
                    String url = editorServer.link(sender);
                    sender.sendMessage(ChatColor.GOLD + "Редактор на сервере: " + url);
                    if (sender instanceof Player) {
                        net.md_5.bungee.api.chat.TextComponent button =
                                new net.md_5.bungee.api.chat.TextComponent(
                                        "[Открыть редактор в браузере]");
                        button.setColor(net.md_5.bungee.api.ChatColor.AQUA);
                        button.setUnderlined(true);
                        button.setClickEvent(
                                new net.md_5.bungee.api.chat.ClickEvent(
                                        net.md_5.bungee.api.chat.ClickEvent.Action.OPEN_URL, url));
                        ((Player) sender).spigot().sendMessage(button);
                    }
                    sender.sendMessage(
                            "Ссылка действует 1 час. Не передавай её игрокам. Администратор должен"
                                    + " оставаться онлайн.");
                    sender.sendMessage(
                            "Для другого компьютера настрой editor.bind и editor.public-url. Доступ"
                                    + " извне требует открытого порта или VPN.");
                    sender.sendMessage(
                            "Без доступа к порту: /riftadmin editor file — переносимый редактор.");
                    return;
                }
                if (args.length >= 2 && args[1].equalsIgnoreCase("close")) {
                    editorServer.close();
                    sender.sendMessage("Веб-редактор остановлен, ссылки отозваны.");
                    return;
                }
                if (args.length >= 2 && !args[1].equalsIgnoreCase("file"))
                    throw new IllegalArgumentException("/riftadmin editor [file|web|close]");
                sender.sendMessage(ChatColor.GOLD + "VoidRift • Веб-редактор без портов");
                sender.sendMessage(
                        ChatColor.YELLOW
                                + "1. Скачай через панель хостинга:"
                                + " plugins/VoidRift/VoidRift-editor.zip");
                sender.sendMessage(
                        ChatColor.GRAY
                                + "2. Распакуй архив на своём компьютере и открой index.html в"
                                + " браузере.");
                sender.sendMessage(
                        ChatColor.GRAY + "3. Настрой события и нажми «Скачать для плагина».");
                sender.sendMessage(
                        ChatColor.GRAY
                                + "4. Загрузи .json в plugins/VoidRift/imports → /riftadmin import"
                                + " <файл>.");
                sender.sendMessage(
                        ChatColor.GRAY
                                + "5. /riftadmin → Черновики с сайта → правила, точки и"
                                + " установка.");
                sender.sendMessage(
                        ChatColor.DARK_GRAY
                                + "В полном архиве плагина редактор уже есть в папке editor."
                                + " Дополнительный сетевой режим: /riftadmin editor web.");
                return;
            }
            if (args[0].equalsIgnoreCase("import")) {
                if (args.length < 2)
                    throw new IllegalArgumentException("/riftadmin import <файл.json> [replace]");
                List<String> imported =
                        repository.importFile(
                                args[1], args.length > 2 && args[2].equalsIgnoreCase("replace"));
                sender.sendMessage(
                        ChatColor.GREEN
                                + "Импортированы черновики: "
                                + String.join(", ", imported));
                sender.sendMessage(
                        "Ничего не запущено. Продолжить: /riftadmin → Черновики с сайта.");
                for (String id : imported)
                    action(sender, "Настроить «" + id + "»", "/riftadmin draft setup " + id);
                return;
            }
            if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
                for (String id : repository.ids())
                    sender.sendMessage(
                            ChatColor.YELLOW + id + ChatColor.GRAY + " — " + repository.status(id));
                sender.sendMessage(
                        "/riftadmin draft setup <id> — пошаговая настройка; points <id> — все"
                                + " точки");
                return;
            }
            if (args.length < 3)
                throw new IllegalArgumentException(
                        "Укажи ID: /riftadmin draft " + args[1] + " <id>");
            String id = args[2], action = args[1].toLowerCase(Locale.ROOT);
            DraftSpec spec = repository.get(id);
            if (action.equals("points")) {
                showPoints(sender, spec);
                return;
            }
            if (action.equals("here")) {
                if (!(sender instanceof Player))
                    throw new IllegalArgumentException("Отметить точку может игрок в мире");
                String key =
                        repository.bindNext(
                                id,
                                args.length > 3 ? args[3] : null,
                                ((Player) sender).getLocation());
                sender.sendMessage(ChatColor.GREEN + "Сохранено: " + spec.points.get(key));
            } else if (action.equals("undo") || action.equals("back")) {
                String key = repository.undo(id, args.length > 3 ? args[3] : null);
                sender.sendMessage(
                        ChatColor.YELLOW
                                + "Вернулись к точке: "
                                + spec.points.get(key)
                                + ". Остальные точки сохранены.");
                showStep(sender, spec, key);
                return;
            } else if (action.equals("publish")) {
                repository.publish(id, args.length > 3 && args[3].equalsIgnoreCase("replace"));
                sender.sendMessage(ChatColor.GREEN + "Сценарий установлен и оставлен выключенным.");
                sender.sendMessage(
                        "Проверка: /riftadmin validate "
                                + id
                                + ". Включение: /riftadmin event "
                                + id
                                + " enable");
                return;
            } else if (!action.equals("setup") && !action.equals("status"))
                throw new IllegalArgumentException("Неизвестное действие черновика");
            String preferred = action.equals("setup") && args.length > 3 ? args[3] : null;
            if (preferred != null && !spec.points.containsKey(preferred))
                throw new IllegalArgumentException("Неизвестная точка: " + preferred);
            if (action.equals("setup") && sender instanceof Player && positionWizard != null) {
                Player p = (Player) sender;
                positionWizard.start(p, id, preferred, null);
            } else showStep(sender, spec, preferred);
        } catch (IOException | IllegalArgumentException ex) {
            sender.sendMessage(ChatColor.RED + "Не выполнено: " + ex.getMessage());
        }
    }

    private void showStep(CommandSender sender, DraftSpec spec, String preferred) {
        String id = spec.id;
        List<String> pending = repository.pending(id);
        sender.sendMessage(
                ChatColor.GOLD
                        + "Настройка «"
                        + spec.event.getOrDefault("display-name", id)
                        + "» — "
                        + (spec.points.size() - pending.size())
                        + "/"
                        + spec.points.size()
                        + " точек");
        if (pending.isEmpty()) {
            sender.sendMessage(
                    ChatColor.GREEN
                            + (spec.spatial
                                    ? "Разметка готова."
                                    : spec.global
                                            ? "Событие действует в выбранных мирах. Размечать арену"
                                                    + " не нужно."
                                            : "Используются родные острова SkyBound. Размечать"
                                                    + " арену не нужно."));
            sender.sendMessage(
                    "Установка сохранит сценарий выключенным. Затем проверь его перед включением.");
            action(sender, "Установить сценарий", "/riftadmin draft publish " + id);
        } else {
            String key = preferred == null ? pending.get(0) : preferred;
            int index = new ArrayList<>(spec.points.keySet()).indexOf(key) + 1;
            sender.sendMessage(ChatColor.YELLOW + "Шаг " + index + ": " + spec.points.get(key));
            sender.sendMessage(pointHelp(key));
            action(sender, "Сохранить моё положение", "/riftadmin draft here " + id + " " + key);
            sender.sendMessage(
                    ChatColor.GRAY
                            + "Записывается положение ног и направление взгляда, не блок под"
                            + " прицелом.");
        }
        if (spec.points.size() > pending.size())
            action(sender, "Назад: исправить последнюю точку", "/riftadmin draft back " + id);
        if (!spec.points.isEmpty())
            action(sender, "Все точки / исправить выбранную", "/riftadmin draft points " + id);
        sender.sendMessage(
                ChatColor.GRAY
                        + "Можно продолжить позже: /riftadmin draft setup "
                        + id
                        + ". Прогресс сохраняется после выхода и перезапуска.");
    }

    private void showPoints(CommandSender sender, DraftSpec spec) {
        if (spec.points.isEmpty()) {
            showStep(sender, spec, null);
            return;
        }
        Set<String> pending = new HashSet<>(repository.pending(spec.id));
        sender.sendMessage(ChatColor.GOLD + "Точки «" + spec.id + "» — выбери, что исправить:");
        for (Map.Entry<String, String> point : spec.points.entrySet()) {
            boolean missing = pending.contains(point.getKey());
            sender.sendMessage(
                    (missing ? ChatColor.YELLOW : ChatColor.GREEN)
                            + point.getValue()
                            + ChatColor.GRAY
                            + " — "
                            + repository.position(spec.id, point.getKey()));
            action(
                    sender,
                    missing ? "Показать этот шаг" : "Исправить эту точку",
                    "/riftadmin draft "
                            + (missing ? "setup " : "back ")
                            + spec.id
                            + " "
                            + point.getKey());
        }
        action(sender, "Продолжить настройку", "/riftadmin draft setup " + spec.id);
    }

    public static String pointHelp(String key) {
        switch (key) {
            case "arena_min":
                return "Отметь один нижний угол всего объёма арены, включая место для мобов и"
                        + " полёта.";
            case "arena_max":
                return "Отметь противоположный верхний угол в том же мире. Объём — минимум 2 блока"
                        + " по каждой оси.";
            case "entry":
                return "Встань там, где игроки будут входить в событие. Этот портал может быть за"
                        + " пределами арены.";
            case "arrival":
                return "Встань в безопасном месте внутри арены и посмотри, куда должны смотреть"
                        + " прибывшие игроки.";
            case "exit":
                return "Встань внутри арены там, где должен появиться портал выхода после события.";
            case "control":
                return "Встань в центре удерживаемой зоны внутри арены. Радиус уже задан в"
                        + " сценарии.";
            case "loot":
                return "Встань прямо на одиночный сундук внутри арены: записывается блок под"
                        + " ногами. Сначала поставь сундук.";
            default:
                if (key.startsWith("reward_") || key.equals("boss_loot") || key.equals("boss_drop"))
                    return "Отметь свободное место внутри арены для появления награды. Проверь"
                            + " твёрдый пол и свободное пространство над ним.";
                if (key.startsWith("entry_")
                        || key.startsWith("portal_")
                        || key.startsWith("destination_"))
                    return "Отметь позицию портала или его назначения. Сохраняются положение ног и"
                            + " направление взгляда.";
                return key.startsWith("mob_")
                        ? "Встань в свободном безопасном месте внутри арены: здесь будет появляться"
                                + " указанный моб или босс."
                        : "Встань в точке внутри арены, до которой игрок должен дойти для"
                                + " выполнения цели.";
        }
    }

    private static void action(CommandSender sender, String label, String command) {
        sender.sendMessage(ChatColor.AQUA + command);
        if (!(sender instanceof Player)) return;
        net.md_5.bungee.api.chat.TextComponent button =
                new net.md_5.bungee.api.chat.TextComponent("[" + label + "]");
        button.setColor(net.md_5.bungee.api.ChatColor.AQUA);
        button.setClickEvent(
                new net.md_5.bungee.api.chat.ClickEvent(
                        net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, command));
        ((Player) sender).spigot().sendMessage(button);
    }
}
