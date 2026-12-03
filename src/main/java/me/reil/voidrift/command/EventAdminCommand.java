package me.reil.voidrift.command;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.arena.ArenaDefinition;
import me.reil.voidrift.objective.Objective;
import me.reil.voidrift.objective.ObjectiveType;
import me.reil.voidrift.portal.PortalDefinition;
import me.reil.voidrift.portal.PortalType;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class EventAdminCommand implements CommandExecutor, TabCompleter {

    private final VoidRiftPlugin plugin;

    public EventAdminCommand(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("voidrift.admin")) {
            sender.sendMessage(plugin.getLang().msg("messages.admin.no-permission"));
            return true;
        }

        if (args.length == 0) {
            openNative(sender, p -> plugin.getNativeEditor().home(p));
            return true;
        }

        String sub = normalizeSub(args[0]);
        try {
            switch (sub) {
                case "menu":
                case "wizard":
                    openNative(sender, p -> plugin.getNativeEditor().home(p));
                    return true;
                case "create":
                    openNative(
                            sender,
                            p -> {
                                if (args.length > 1) plugin.getNativeEditor().create(p, args[1]);
                                else plugin.getNativeEditor().templates(p);
                            });
                    return true;
                case "edit":
                    openNative(
                            sender,
                            p -> {
                                if (args.length > 1) plugin.getNativeEditor().edit(p, args[1]);
                                else plugin.getNativeEditor().events(p);
                            });
                    return true;
                case "list":
                    if (sender instanceof Player)
                        openNative(sender, p -> plugin.getNativeEditor().events(p));
                    else sender.sendMessage("События: " + String.join(", ", eventIds()));
                    return true;
                case "help":
                    sendHelp(sender);
                    return true;
                case "advanced":
                    if (args.length == 1) {
                        AdminHelp.advanced(sender);
                        return true;
                    }
                    return onCommand(
                            sender, command, label, Arrays.copyOfRange(args, 1, args.length));
                case "preview":
                    plugin.getLootChestManager().previewBossChest(sender);
                    return true;
                case "point":
                    if (args.length != 3) {
                        sender.sendMessage("Открой /riftadmin → заготовку → привязка.");
                        return true;
                    }
                    openNative(sender, p -> plugin.getNativeEditor().mark(p, args[1], args[2]));
                    return true;
                case "editor":
                case "import":
                case "draft":
                    if (sub.equals("draft")
                            && args.length == 3
                            && args[1].equalsIgnoreCase("setup")
                            && sender instanceof Player) {
                        openNative(sender, p -> plugin.getNativeEditor().editDraft(p, args[2]));
                        return true;
                    }
                    plugin.getDraftCommands().run(sender, args);
                    return true;
                case "progress":
                    if (args.length < 4 || args.length > 5) {
                        sender.sendMessage(
                                "/riftadmin progress <event> <player> <custom-target> [amount]");
                        return true;
                    }
                    Player target = Bukkit.getPlayerExact(args[2]);
                    me.reil.voidrift.event.ActiveEvent session =
                            plugin.getEventManager().getActiveEvent(args[1]);
                    if (target == null
                            || session == null
                            || session.isFinished()
                            || !session.isParticipant(target.getUniqueId())) {
                        sender.sendMessage(
                                ChatColor.RED
                                        + "Игрок должен быть онлайн и участвовать в указанном"
                                        + " активном событии.");
                        return true;
                    }
                    try {
                        int amount = args.length == 5 ? Integer.parseInt(args[4]) : 1;
                        if (amount < 1 || amount > 1000000) throw new IllegalArgumentException();
                        boolean matches = false;
                        for (me.reil.voidrift.objective.Objective goal :
                                plugin.getObjectiveTracker()
                                        .getCurrentObjectives(session, target.getUniqueId()))
                            if (goal.getType() == me.reil.voidrift.objective.ObjectiveType.CUSTOM
                                    && args[3].equalsIgnoreCase(goal.getTarget())) matches = true;
                        if (!matches) {
                            sender.sendMessage(
                                    ChatColor.RED
                                            + "На текущем этапе нет CUSTOM-цели с target: "
                                            + args[3]);
                            return true;
                        }
                        plugin.getObjectiveTracker()
                                .onCustom(args[1], target.getUniqueId(), args[3], amount);
                        sender.sendMessage(ChatColor.GREEN + "Прогресс CUSTOM-цели обновлён.");
                    } catch (IllegalArgumentException ex) {
                        sender.sendMessage(ChatColor.RED + "amount: целое число от 1 до 1000000.");
                    }
                    return true;
                case "start":
                    if (args.length < 2) {
                        sender.sendMessage(plugin.getLang().msg("messages.admin.usage-start"));
                        return true;
                    }
                    if (!validateBeforeStart(sender, args[1])) return true;
                    boolean queued = plugin.getEventManager().previewAndStart(args[1]);
                    sender.sendMessage(
                            queued
                                    ? plugin.getLang().msg("messages.admin.start-countdown")
                                    : ChatColor.RED
                                            + "Запуск не принят: событие уже запущено, ожидает"
                                            + " старта или сейчас недоступно.");
                    break;
                case "startnow":
                    if (args.length < 2) {
                        sender.sendMessage(plugin.getLang().msg("messages.admin.usage-startnow"));
                        return true;
                    }
                    if (!validateBeforeStart(sender, args[1])) return true;
                    boolean ok = plugin.getEventManager().startEvent(args[1]);
                    sender.sendMessage(
                            ok
                                    ? plugin.getLang().msg("messages.admin.started")
                                    : plugin.getLang().msg("messages.admin.error"));
                    break;
                case "stop":
                    if (args.length < 2) {
                        sender.sendMessage(plugin.getLang().msg("messages.admin.usage-stop"));
                        return true;
                    }
                    if (plugin.getEventManager().isStartPending(args[1])) {
                        plugin.getEventManager().stopEvent(args[1]);
                        sender.sendMessage(
                                ChatColor.GREEN + "Отсчёт отменён. Событие не будет запущено.");
                    } else {
                        boolean stopping = plugin.getEventManager().requestStop(args[1]);
                        sender.sendMessage(
                                stopping
                                        ? plugin.getLang().msg("messages.admin.stop-countdown")
                                        : ChatColor.YELLOW
                                                + "Событие не запущено или уже ожидает остановки.");
                    }
                    break;
                case "stopnow":
                    if (args.length < 2) {
                        sender.sendMessage(plugin.getLang().msg("messages.admin.usage-stopnow"));
                        return true;
                    }
                    boolean stopped = plugin.getEventManager().stopEvent(args[1]);
                    sender.sendMessage(
                            stopped
                                    ? plugin.getLang().msg("messages.admin.stopped")
                                    : plugin.getLang().msg("messages.admin.not-found"));
                    break;
                case "reload":
                    try {
                        if (!plugin.getEventManager().getActiveEvents().isEmpty()) {
                            sender.sendMessage(
                                    ChatColor.RED
                                            + "Дождись завершения активных событий или останови их"
                                            + " перед перезагрузкой арен и порталов.");
                            return true;
                        }
                        // Validate event YAML before the remaining managers are changed.
                        me.reil.voidrift.config.EventSchema.validate(
                                me.reil.voidrift.config.StrictYaml.load(
                                                new File(plugin.getDataFolder(), "events.yml"))
                                        .getConfigurationSection("events"));
                        plugin.updateDefaultConfigs();
                        plugin.getEventsConfig().load();
                        plugin.getLang().load();
                        plugin.getArenaManager().reloadArenas();
                        plugin.getPortalManager().reloadPortals();
                        plugin.getEventManager().reloadEvents();
                        sender.sendMessage(plugin.getLang().msg("messages.admin.reloaded"));
                    } catch (RuntimeException ex) {
                        sender.sendMessage(
                                ChatColor.RED + "Настройки не применены: " + ex.getMessage());
                        plugin.getLogger().warning("Reload rejected: " + ex.getMessage());
                    }
                    break;
                case "setup":
                    if (!(sender instanceof Player)) {
                        sender.sendMessage(plugin.getLang().msg("messages.admin.players-only"));
                        break;
                    }
                    if (args.length < 2) {
                        openNative(sender, p -> plugin.getNativeEditor().home(p));
                        break;
                    }
                    handleSetup((Player) sender, args);
                    break;
                case "event":
                    handleEventEdit(sender, args);
                    break;
                case "arena":
                case "rift":
                case "разлом":
                    handleArenaEdit(sender, args);
                    break;
                case "info":
                    handleInfo(sender, args);
                    break;
                case "doctor":
                    handleDoctor(sender);
                    break;
                case "missions":
                case "mission":
                    handleMissions(sender);
                    break;
                case "stats":
                case "stat":
                    handleStats(sender, args);
                    break;
                case "validate":
                case "valid":
                case "val":
                case "check":
                case "проверить":
                case "валидате":
                    handleValidate(sender, args);
                    break;
                default:
                    sender.sendMessage(
                            ChatColor.YELLOW
                                    + "Неизвестное действие. Открой /riftadmin или выбери команду"
                                    + " ниже.");
                    sendHelp(sender);
                    break;
            }
        } catch (IllegalArgumentException ex) {
            sender.sendMessage(ChatColor.RED + "Настройка не применена: " + ex.getMessage());
        }
        return true;
    }

    private void openNative(CommandSender sender, java.util.function.Consumer<Player> action) {
        if (!(sender instanceof Player)) {
            sendHelp(sender);
            return;
        }
        try {
            action.accept((Player) sender);
        } catch (IllegalArgumentException ex) {
            sender.sendMessage(ChatColor.RED + "Не удалось открыть мастер: " + ex.getMessage());
        }
    }

    private String normalizeSub(String raw) {
        if (raw == null) return "";
        String sub = raw.trim().toLowerCase();
        while (sub.startsWith("/")) sub = sub.substring(1);
        if (sub.startsWith("riftadmin:")) sub = sub.substring("riftadmin:".length());
        if (sub.startsWith("voidrift:")) sub = sub.substring("voidrift:".length());
        if (sub.endsWith(":")) sub = sub.substring(0, sub.length() - 1);
        return sub;
    }

    private void handleSetup(Player player, String[] args) {
        plugin.getNativeEditor().cancelInput(player);
        if (args.length < 2) {
            player.sendMessage(plugin.getLang().msg("messages.admin.usage-setup"));
            return;
        }

        String mode = args[1].toLowerCase();
        if ("event".equals(mode) || "ивент".equals(mode) || "событие".equals(mode)) {
            if (args.length < 3) {
                player.sendMessage(plugin.getLang().msg("messages.admin.usage-setup-event"));
                return;
            }
            plugin.getNativeEditor().create(player, args[2]);
            return;
        }

        if (isArenaKeyword(mode) || "арена".equals(mode)) {
            if (args.length < 3) {
                player.sendMessage(plugin.getLang().msg("messages.admin.usage-setup-arena"));
                return;
            }
            me.reil.voidrift.wizard.ArenaTemplate template =
                    args.length >= 4 ? me.reil.voidrift.wizard.ArenaTemplate.parse(args[3]) : null;
            if (args.length >= 4 && template == null) {
                player.sendMessage(ChatColor.RED + "Неизвестный шаблон разлома: " + args[3]);
                player.sendMessage(
                        ChatColor.GRAY
                                + "Примеры: WAVE_SURVIVAL, BOSS_FIGHT, RESOURCE_RACE, PVP_ARENA,"
                                + " LOOT_HUNT, BOSS_RUSH, DUNGEON_RUN, EXTRACTION.");
                return;
            }
            plugin.getArenaWizard().start(player, args[2], template);
            return;
        }

        if ("portal".equals(mode) || "портал".equals(mode) || "portals".equals(mode)) {
            if (args.length < 3) {
                player.sendMessage(plugin.getLang().msg("messages.admin.usage-setup-portal"));
                return;
            }
            plugin.getSetupWizard().start(player, args[2]);
            return;
        }

        player.sendMessage(plugin.getLang().msg("messages.admin.usage-setup"));
        player.sendMessage(plugin.getLang().msg("messages.admin.usage-setup-arena"));
        player.sendMessage(plugin.getLang().msg("messages.admin.usage-setup-event"));
        player.sendMessage(plugin.getLang().msg("messages.admin.usage-setup-portal"));
    }

    private void handleEventEdit(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(msg("messages.admin-edit.event-usage"));
            return;
        }

        String eventId = args[1];
        File file = new File(plugin.getDataFolder(), "events.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        String root = "events." + eventId;
        if (!cfg.isConfigurationSection(root)) {
            sender.sendMessage(msg("messages.admin-edit.event-not-found", vars("id", eventId)));
            return;
        }

        String action = args[2].toLowerCase(java.util.Locale.ROOT);
        if ("info".equals(action)) {
            sendEventInfo(sender, cfg, root, eventId);
            return;
        }
        if ("validate".equals(action) || "check".equals(action)) {
            validateEventCommand(sender, eventId);
            return;
        }
        if ("enable".equals(action) || "on".equals(action) || "вкл".equals(action)) {
            cfg.set(root + ".enabled", true);
            if (saveYaml(sender, file, cfg)) {
                plugin.getEventManager().reloadEvents();
                sender.sendMessage(msg("messages.admin-edit.event-enabled", vars("id", eventId)));
            }
            return;
        }
        if ("disable".equals(action) || "off".equals(action) || "выкл".equals(action)) {
            cfg.set(root + ".enabled", false);
            if (saveYaml(sender, file, cfg)) {
                plugin.getEventManager().stopEvent(eventId);
                plugin.getEventManager().reloadEvents();
                sender.sendMessage(msg("messages.admin-edit.event-disabled", vars("id", eventId)));
            }
            return;
        }
        if ("set".equals(action)) {
            if (args.length < 5) {
                sender.sendMessage(msg("messages.admin-edit.event-set-usage"));
                return;
            }
            String quick = args[3].toLowerCase(java.util.Locale.ROOT);
            if ("finish".equals(quick) || "finish-mode".equals(quick)) {
                handleEventFinishMode(sender, file, cfg, root, eventId, args);
                return;
            }
            if ("winner".equals(quick) || "winner-mode".equals(quick)) {
                handleEventWinnerMode(sender, file, cfg, root, eventId, args);
                return;
            }
            String field = normalizeField(args[3]);
            String path = eventEditPath(field);
            if (path == null) {
                sender.sendMessage(msg("messages.admin-edit.unknown-field", vars("field", field)));
                sender.sendMessage(msg("messages.admin-edit.event-fields"));
                return;
            }
            Object value = parseEditValue(path, join(args, 4));
            cfg.set(root + "." + path, value);
            if (saveYaml(sender, file, cfg)) {
                plugin.getEventManager().reloadEvents();
                sender.sendMessage(
                        msg(
                                "messages.admin-edit.changed",
                                vars(
                                        "path",
                                        "events." + eventId + "." + path,
                                        "value",
                                        String.valueOf(value))));
            }
            return;
        }
        if ("objective".equals(action) || "objectives".equals(action) || "obj".equals(action)) {
            handleEventObjectiveCommand(sender, file, cfg, root, eventId, args);
            return;
        }
        if ("reward".equals(action) || "rewards".equals(action)) {
            handleEventRewardCommand(sender, file, cfg, root, eventId, args);
            return;
        }

        sender.sendMessage(msg("messages.admin-edit.event-usage"));
    }

    private void handleEventRewardCommand(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String eventId,
            String[] args) {
        if (args.length < 4) {
            sendEventRewardUsage(sender, eventId);
            return;
        }
        String group = args[3].toLowerCase(java.util.Locale.ROOT);
        if ("info".equals(group) || "list".equals(group)) {
            sendEventRewardInfo(sender, cfg, root);
            return;
        }
        if ("participation".equals(group) || "part".equals(group)) {
            if (args.length < 5) {
                sender.sendMessage(
                        ChatColor.RED
                                + "/riftadmin event "
                                + eventId
                                + " reward participation <money|xp|command|clear> <value>");
                return;
            }
            handleRewardSetEdit(
                    sender,
                    file,
                    cfg,
                    root + ".rewards.participation",
                    eventId,
                    "participation",
                    args,
                    4);
            return;
        }
        if ("top".equals(group)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED
                                + "/riftadmin event "
                                + eventId
                                + " reward top <place> <money|xp|command|clear> <value>");
                return;
            }
            int place = parsePositiveInt(args[4], 1);
            handleRewardSetEdit(
                    sender,
                    file,
                    cfg,
                    root + ".rewards.top." + place,
                    eventId,
                    "top-" + place,
                    args,
                    5);
            return;
        }
        sendEventRewardUsage(sender, eventId);
    }

    private void handleRewardSetEdit(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String path,
            String eventId,
            String label,
            String[] args,
            int actionIndex) {
        String action = args[actionIndex].toLowerCase(java.util.Locale.ROOT);
        if ("money".equals(action)) {
            if (args.length <= actionIndex + 1) {
                sender.sendMessage(ChatColor.RED + "Укажи сумму.");
                return;
            }
            double money;
            try {
                money = Double.parseDouble(args[actionIndex + 1].replace(',', '.'));
            } catch (Exception ex) {
                sender.sendMessage(ChatColor.RED + "Нужно число.");
                return;
            }
            cfg.set(path + ".money", Math.max(0.0D, money));
        } else if ("xp".equals(action) || "island-xp".equals(action)) {
            if (args.length <= actionIndex + 1) {
                sender.sendMessage(ChatColor.RED + "Укажи XP.");
                return;
            }
            cfg.set(path + ".island-xp", parseNonNegativeInt(args[actionIndex + 1], 0));
        } else if ("command".equals(action) || "cmd".equals(action)) {
            if (args.length <= actionIndex + 1) {
                sender.sendMessage(ChatColor.RED + "Укажи команду.");
                return;
            }
            List<String> commands = cfg.getStringList(path + ".commands");
            commands.add(join(args, actionIndex + 1));
            cfg.set(path + ".commands", commands);
        } else if ("clear".equals(action)) {
            cfg.set(path, null);
        } else {
            sender.sendMessage(ChatColor.RED + "Поле награды: money, xp, command, clear");
            return;
        }
        saveEventAndReload(
                sender, file, cfg, "Награда " + label + " события " + eventId + " изменена.");
    }

    private void sendEventRewardUsage(CommandSender sender, String eventId) {
        sender.sendMessage(ChatColor.RED + "/riftadmin event " + eventId + " reward info");
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin event "
                        + eventId
                        + " reward participation money <amount>");
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin event "
                        + eventId
                        + " reward participation xp <amount>");
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin event "
                        + eventId
                        + " reward participation command <command...>");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin event " + eventId + " reward participation clear");
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin event "
                        + eventId
                        + " reward top <place> money <amount>");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin event " + eventId + " reward top <place> xp <amount>");
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin event "
                        + eventId
                        + " reward top <place> command <command...>");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin event " + eventId + " reward top <place> clear");
    }

    private void sendEventRewardInfo(CommandSender sender, YamlConfiguration cfg, String root) {
        sender.sendMessage(ChatColor.GOLD + "✦ Награды события");
        sender.sendMessage(
                ChatColor.GRAY
                        + "Обычная: money="
                        + ChatColor.YELLOW
                        + cfg.getDouble(root + ".rewards.money", 0.0D)
                        + ChatColor.GRAY
                        + ", xp="
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".rewards.island-xp", 0)
                        + ChatColor.GRAY
                        + ", commands="
                        + ChatColor.YELLOW
                        + cfg.getStringList(root + ".rewards.commands").size());
        sender.sendMessage(
                ChatColor.GRAY
                        + "Участие: money="
                        + ChatColor.YELLOW
                        + cfg.getDouble(root + ".rewards.participation.money", 0.0D)
                        + ChatColor.GRAY
                        + ", xp="
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".rewards.participation.island-xp", 0)
                        + ChatColor.GRAY
                        + ", commands="
                        + ChatColor.YELLOW
                        + cfg.getStringList(root + ".rewards.participation.commands").size());
        ConfigurationSection top = cfg.getConfigurationSection(root + ".rewards.top");
        if (top == null || top.getKeys(false).isEmpty()) {
            sender.sendMessage(ChatColor.GRAY + "Топ-награды: " + ChatColor.YELLOW + "нет");
            return;
        }
        for (String place : top.getKeys(false)) {
            sender.sendMessage(
                    ChatColor.GRAY
                            + "Топ #"
                            + place
                            + ": money="
                            + ChatColor.YELLOW
                            + cfg.getDouble(root + ".rewards.top." + place + ".money", 0.0D)
                            + ChatColor.GRAY
                            + ", xp="
                            + ChatColor.YELLOW
                            + cfg.getInt(root + ".rewards.top." + place + ".island-xp", 0)
                            + ChatColor.GRAY
                            + ", commands="
                            + ChatColor.YELLOW
                            + cfg.getStringList(root + ".rewards.top." + place + ".commands")
                                    .size());
        }
    }

    private void sendEventInfo(
            CommandSender sender, YamlConfiguration cfg, String root, String eventId) {
        sender.sendMessage(ChatColor.GOLD + "✦ Разлом-событие: " + eventId);
        sender.sendMessage(
                ChatColor.GRAY
                        + "Название: "
                        + ChatColor.YELLOW
                        + cfg.getString(root + ".display-name", eventId));
        sender.sendMessage(
                ChatColor.GRAY + "Тип: " + ChatColor.YELLOW + cfg.getString(root + ".type", "-"));
        sender.sendMessage(
                ChatColor.GRAY
                        + "Разлом: "
                        + ChatColor.YELLOW
                        + cfg.getString(root + ".arena", "-"));
        sender.sendMessage(
                ChatColor.GRAY
                        + "Включено: "
                        + ChatColor.YELLOW
                        + cfg.getBoolean(root + ".enabled", true));
        sender.sendMessage(
                ChatColor.GRAY
                        + "Длительность: "
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".duration-seconds", 0)
                        + " сек.");
        sender.sendMessage(
                ChatColor.GRAY
                        + "Расписание: "
                        + ChatColor.YELLOW
                        + cfg.getString(root + ".schedule", "INTERVAL")
                        + ChatColor.GRAY
                        + " interval="
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".interval-seconds", 0)
                        + ChatColor.GRAY
                        + " random="
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".random-interval-min-seconds", 0)
                        + "-"
                        + cfg.getInt(root + ".random-interval-max-seconds", 0));
        sender.sendMessage(
                ChatColor.GRAY
                        + "Игроки: "
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".min-players", 1)
                        + "-"
                        + cfg.getInt(root + ".max-players", 1));
        boolean exitRequired = cfg.getBoolean(root + ".exit-required", true);
        boolean exitOpensOnComplete = cfg.getBoolean(root + ".exit-opens-on-complete", false);
        String exitMode =
                !exitRequired
                        ? "выход отключён"
                        : (exitOpensOnComplete
                                ? "выходные врата откроются после цели"
                                : "выходные врата открыты сразу");
        sender.sendMessage(ChatColor.GRAY + "Выход: " + ChatColor.YELLOW + exitMode);
        sender.sendMessage(
                ChatColor.GRAY
                        + "Финиш: "
                        + ChatColor.YELLOW
                        + cfg.getString(root + ".finish-mode", "OBJECTIVE")
                        + ChatColor.GRAY
                        + ", победители: "
                        + ChatColor.YELLOW
                        + cfg.getString(root + ".winner-mode", "COMPLETERS")
                        + ChatColor.GRAY
                        + ", count="
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".winner-count", 1)
                        + ChatColor.GRAY
                        + ", min-score="
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".min-score-to-win", 1));
        sender.sendMessage(
                ChatColor.GRAY
                        + "Награды: "
                        + ChatColor.YELLOW
                        + "$"
                        + cfg.getDouble(root + ".rewards.money", 0.0)
                        + ChatColor.GRAY
                        + ", island-xp="
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".rewards.island-xp", 0)
                        + ChatColor.GRAY
                        + ", cooldown="
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".rewards.cooldown-seconds", 0)
                        + ChatColor.GRAY
                        + ", every="
                        + ChatColor.YELLOW
                        + cfg.getInt(root + ".rewards.every-completions", 1));
        sendEventObjectives(sender, cfg, root);
    }

    private void validateEventCommand(CommandSender sender, String eventId) {
        me.reil.voidrift.event.EventDefinition def =
                plugin.getEventManager().getDefinition(eventId);
        if (def == null) {
            sender.sendMessage(msg("messages.admin-edit.event-not-found", vars("id", eventId)));
            return;
        }
        List<String> issues = plugin.getEventManager().validateEvent(def);
        sender.sendMessage(ChatColor.GOLD + "✦ Проверка события: " + eventId);
        if (issues.isEmpty()) {
            sender.sendMessage(ChatColor.GREEN + "✓ Проверка пройдена.");
        } else {
            for (String issue : issues) sender.sendMessage(ChatColor.RED + "✘ " + issue);
        }
    }

    private void handleEventFinishMode(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String eventId,
            String[] args) {
        String mode = args.length >= 5 ? args[4].toUpperCase(java.util.Locale.ROOT) : "OBJECTIVE";
        if ("OBJ".equals(mode) || "OBJECTIVES".equals(mode)) mode = "OBJECTIVE";
        if ("TIME".equals(mode) || "TIMER_END".equals(mode)) mode = "TIMER";
        if (!"OBJECTIVE".equals(mode) && !"TIMER".equals(mode)) {
            sender.sendMessage(
                    ChatColor.RED
                            + "/riftadmin event "
                            + eventId
                            + " set finish <objective|timer>");
            return;
        }
        cfg.set(root + ".finish-mode", mode);
        if ("OBJECTIVE".equals(mode)) {
            cfg.set(root + ".winner-mode", "COMPLETERS");
        }
        saveEventAndReload(sender, file, cfg, "Финиш события " + eventId + ": " + mode + ".");
    }

    private void handleEventWinnerMode(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String eventId,
            String[] args) {
        if (args.length < 5) {
            sender.sendMessage(
                    ChatColor.RED
                            + "/riftadmin event "
                            + eventId
                            + " set winner <completers|top> [count] [min-score]");
            return;
        }
        String mode = args[4].toLowerCase(java.util.Locale.ROOT);
        if ("top".equals(mode) || "top-score".equals(mode) || "score".equals(mode)) {
            int count = args.length >= 6 ? parsePositiveInt(args[5], 1) : 1;
            int minScore = args.length >= 7 ? parseNonNegativeInt(args[6], 1) : 1;
            cfg.set(root + ".finish-mode", "TIMER");
            cfg.set(root + ".winner-mode", "TOP_SCORE");
            cfg.set(root + ".winner-count", count);
            cfg.set(root + ".min-score-to-win", minScore);
            saveEventAndReload(
                    sender,
                    file,
                    cfg,
                    "Победители события "
                            + eventId
                            + ": TOP_SCORE top-"
                            + count
                            + ", min-score="
                            + minScore
                            + ".");
            return;
        }
        if ("completers".equals(mode) || "complete".equals(mode) || "objective".equals(mode)) {
            cfg.set(root + ".finish-mode", "OBJECTIVE");
            cfg.set(root + ".winner-mode", "COMPLETERS");
            saveEventAndReload(
                    sender,
                    file,
                    cfg,
                    "Победители события " + eventId + ": те, кто выполнил цель.");
            return;
        }
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin event "
                        + eventId
                        + " set winner <completers|top> [count] [min-score]");
    }

    private void handleEventObjectiveCommand(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String eventId,
            String[] args) {
        if (args.length < 4) {
            sendEventObjectiveUsage(sender, eventId);
            return;
        }
        String sub = args[3].toLowerCase(java.util.Locale.ROOT);
        if ("list".equals(sub)) {
            sendEventObjectives(sender, cfg, root);
            return;
        }
        if ("clear".equals(sub)) {
            cfg.set(root + ".objectives", new ArrayList<Map<String, Object>>());
            saveEventAndReload(sender, file, cfg, "Цели события " + eventId + " очищены.");
            return;
        }
        if ("remove".equals(sub) || "delete".equals(sub) || "del".equals(sub)) {
            if (args.length < 5) {
                sender.sendMessage(
                        ChatColor.RED
                                + "/riftadmin event "
                                + eventId
                                + " objective remove <index>");
                return;
            }
            int index = parsePositiveInt(args[4], 1) - 1;
            List<Map<String, Object>> objectives =
                    copyMapList(cfg.getMapList(root + ".objectives"));
            if (index < 0 || index >= objectives.size()) {
                sender.sendMessage(ChatColor.RED + "Цель с таким номером не найдена.");
                return;
            }
            objectives.remove(index);
            cfg.set(root + ".objectives", objectives);
            saveEventAndReload(
                    sender,
                    file,
                    cfg,
                    "Цель #" + (index + 1) + " удалена из события " + eventId + ".");
            return;
        }
        if ("add".equals(sub)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED
                                + "/riftadmin event "
                                + eventId
                                + " objective add <type> <amount> [target]");
                return;
            }
            ObjectiveType type;
            try {
                type = ObjectiveType.valueOf(args[4].toUpperCase(java.util.Locale.ROOT));
            } catch (Exception ex) {
                sender.sendMessage(ChatColor.RED + "Неизвестный тип цели: " + args[4]);
                sender.sendMessage(
                        ChatColor.GRAY
                                + "Примеры: KILL_MOBS, KILL_BOSS, SCORE_POINTS, SURVIVE_TIME,"
                                + " MINE_BLOCK, COLLECT_ITEM, USE_PORTAL.");
                return;
            }
            int amount = parsePositiveInt(args[5], 1);
            String target = args.length >= 7 ? join(args, 6) : "";
            List<Map<String, Object>> objectives =
                    copyMapList(cfg.getMapList(root + ".objectives"));
            Map<String, Object> obj = new HashMap<String, Object>();
            obj.put("type", type.name());
            obj.put("amount", amount);
            obj.put("target", target);
            objectives.add(obj);
            cfg.set(root + ".objectives", objectives);
            saveEventAndReload(
                    sender,
                    file,
                    cfg,
                    "Добавлена цель: "
                            + type.name()
                            + " x"
                            + amount
                            + (target.isEmpty() ? "" : " target=" + target)
                            + ".");
            return;
        }
        sendEventObjectiveUsage(sender, eventId);
    }

    private void sendEventObjectiveUsage(CommandSender sender, String eventId) {
        sender.sendMessage(ChatColor.RED + "/riftadmin event " + eventId + " objective list");
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin event "
                        + eventId
                        + " objective add <type> <amount> [target]");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin event " + eventId + " objective remove <index>");
        sender.sendMessage(ChatColor.RED + "/riftadmin event " + eventId + " objective clear");
    }

    private void sendEventObjectives(CommandSender sender, YamlConfiguration cfg, String root) {
        List<Map<?, ?>> objectives = cfg.getMapList(root + ".objectives");
        sender.sendMessage(ChatColor.GRAY + "Цели: " + ChatColor.YELLOW + objectives.size());
        int index = 1;
        for (Map<?, ?> objective : objectives) {
            sender.sendMessage(
                    ChatColor.DARK_GRAY
                            + " "
                            + index
                            + ". "
                            + ChatColor.YELLOW
                            + String.valueOf(objective.get("type"))
                            + ChatColor.GRAY
                            + " amount="
                            + ChatColor.YELLOW
                            + String.valueOf(objective.get("amount"))
                            + ChatColor.GRAY
                            + " target="
                            + ChatColor.YELLOW
                            + String.valueOf(objective.get("target")));
            index++;
        }
    }

    private List<Map<String, Object>> copyMapList(List<Map<?, ?>> source) {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        for (Map<?, ?> old : source) {
            Map<String, Object> copy = new HashMap<String, Object>();
            for (Map.Entry<?, ?> entry : old.entrySet()) {
                if (entry.getKey() != null)
                    copy.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            result.add(copy);
        }
        return result;
    }

    private void handleArenaEdit(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sendArenaUsage(sender);
            return;
        }

        String arenaId = args[1];
        File file = new File(plugin.getDataFolder(), "arenas.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        String root = "arenas." + arenaId;
        if (!cfg.isConfigurationSection(root)) {
            sender.sendMessage(msg("messages.admin-edit.arena-not-found", vars("id", arenaId)));
            return;
        }

        String action = args[2].toLowerCase(java.util.Locale.ROOT);
        if ("info".equals(action)) {
            sendArenaInfo(sender, arenaId);
            return;
        }
        if ("validate".equals(action) || "check".equals(action)) {
            validateArenaCommand(sender, arenaId);
            return;
        }
        if ("enable".equals(action) || "disable".equals(action)) {
            boolean enabled = "enable".equals(action);
            cfg.set(root + ".settings.enabled", enabled);
            if (saveYaml(sender, file, cfg)) {
                plugin.getArenaManager().reloadArenas();
                sender.sendMessage(
                        ChatColor.GREEN
                                + "Разлом "
                                + arenaId
                                + (enabled ? " включён." : " выключен."));
            }
            return;
        }
        if ("set".equals(action)) {
            if (args.length < 5) {
                sender.sendMessage(msg("messages.admin-edit.arena-set-usage"));
                return;
            }
            if ("loot".equalsIgnoreCase(args[3])) {
                handleArenaLootMode(sender, file, cfg, root, arenaId, args);
                return;
            }
            if (handleArenaSpawnSet(sender, file, cfg, root, arenaId, args)) {
                return;
            }
            String field = normalizeField(args[3]);
            String path = arenaEditPath(field);
            if (path == null) {
                sender.sendMessage(msg("messages.admin-edit.unknown-field", vars("field", field)));
                sender.sendMessage(msg("messages.admin-edit.arena-fields"));
                return;
            }
            Object value = parseEditValue(path, join(args, 4));
            cfg.set(root + "." + path, value);
            if (saveYaml(sender, file, cfg)) {
                plugin.getArenaManager().reloadArenas();
                sender.sendMessage(
                        msg(
                                "messages.admin-edit.changed",
                                vars(
                                        "path",
                                        "arenas." + arenaId + "." + path,
                                        "value",
                                        String.valueOf(value))));
            }
            return;
        }
        if ("clear".equals(action)) {
            if (args.length < 4) {
                sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " clear <mobs|spawns|loot>");
                return;
            }
            String target = args[3].toLowerCase(java.util.Locale.ROOT);
            String path;
            if ("mobs".equals(target)) path = "mobs.list";
            else if ("spawns".equals(target)) path = "spawns.by-mob";
            else if ("loot".equals(target)) path = "loot";
            else {
                sender.sendMessage(ChatColor.RED + "Можно очистить только: mobs, spawns, loot");
                return;
            }
            cfg.set(root + "." + path, null);
            if (saveYaml(sender, file, cfg)) {
                plugin.getArenaManager().reloadArenas();
                sender.sendMessage(ChatColor.GREEN + "Очищено: arenas." + arenaId + "." + path);
            }
            return;
        }
        if ("loot".equals(action)) {
            handleArenaLootCommand(sender, file, cfg, root, arenaId, args);
            return;
        }
        if ("mob".equals(action) || "mobs".equals(action)) {
            handleArenaMobCommand(sender, file, cfg, root, arenaId, args);
            return;
        }
        if ("spawn".equals(action) || "spawns".equals(action)) {
            handleArenaSpawnCommand(sender, file, cfg, root, arenaId, args);
            return;
        }
        if ("control".equals(action) || "point".equals(action) || "points".equals(action)) {
            handleArenaControlCommand(sender, file, cfg, root, arenaId, args);
            return;
        }

        sendArenaUsage(sender);
    }

    private void handleArenaControlCommand(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String arenaId,
            String[] args) {
        if (args.length < 4) {
            sender.sendMessage(
                    ChatColor.RED
                            + riftCmd(arenaId)
                            + " control <add|remove|list|clear> [name] [radius]");
            return;
        }
        String sub = args[3].toLowerCase(java.util.Locale.ROOT);
        if ("list".equals(sub)) {
            ConfigurationSection section = cfg.getConfigurationSection(root + ".control.points");
            sender.sendMessage(ChatColor.GOLD + "✦ Контрольные точки: " + arenaId);
            if (section == null || section.getKeys(false).isEmpty()) {
                sender.sendMessage(
                        ChatColor.YELLOW
                                + "Точек нет. Для CAPTURE_POINT/KOTH будет использоваться весь"
                                + " разлом.");
                return;
            }
            for (String name : section.getKeys(false)) {
                ConfigurationSection point = section.getConfigurationSection(name);
                if (point == null) continue;
                sender.sendMessage(
                        ChatColor.GRAY
                                + "- "
                                + ChatColor.YELLOW
                                + name
                                + ChatColor.GRAY
                                + " x="
                                + point.getDouble("x")
                                + " y="
                                + point.getDouble("y")
                                + " z="
                                + point.getDouble("z")
                                + " r="
                                + point.getDouble("radius", 4.0D));
            }
            return;
        }
        if ("clear".equals(sub)) {
            cfg.set(root + ".control.points", null);
            saveArenaAndReload(
                    sender, file, cfg, "Контрольные точки разлома " + arenaId + " очищены.");
            return;
        }
        if ("remove".equals(sub) || "delete".equals(sub) || "del".equals(sub)) {
            if (args.length < 5) {
                sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " control remove <name>");
                return;
            }
            String name = args[4].replaceAll("[^a-zA-Z0-9_-]", "_");
            String pointPath = root + ".control.points." + name;
            if (!cfg.contains(pointPath)) {
                sender.sendMessage(ChatColor.RED + "Контрольная точка не найдена: " + name);
                return;
            }
            cfg.set(pointPath, null);
            saveArenaAndReload(sender, file, cfg, "Контрольная точка '" + name + "' удалена.");
            return;
        }
        if ("add".equals(sub)) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(plugin.getLang().msg("messages.admin.players-only"));
                return;
            }
            if (args.length < 5) {
                sender.sendMessage(
                        ChatColor.RED + riftCmd(arenaId) + " control add <name> [radius]");
                return;
            }
            Player player = (Player) sender;
            String name = args[4].replaceAll("[^a-zA-Z0-9_-]", "_");
            double radius = args.length >= 6 ? parsePositiveDouble(args[5], 4.0D) : 4.0D;
            org.bukkit.Location loc = player.getLocation();
            String pointPath = root + ".control.points." + name;
            cfg.set(pointPath + ".x", loc.getX());
            cfg.set(pointPath + ".y", loc.getY());
            cfg.set(pointPath + ".z", loc.getZ());
            cfg.set(pointPath + ".yaw", loc.getYaw());
            cfg.set(pointPath + ".pitch", loc.getPitch());
            cfg.set(pointPath + ".radius", radius);
            saveArenaAndReload(
                    sender,
                    file,
                    cfg,
                    "Контрольная точка '" + name + "' добавлена, радиус=" + radius + ".");
            return;
        }
        sender.sendMessage(
                ChatColor.RED
                        + riftCmd(arenaId)
                        + " control <add|remove|list|clear> [name] [radius]");
    }

    private void handleArenaMobCommand(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String arenaId,
            String[] args) {
        if (args.length < 4) {
            sendArenaMobUsage(sender, arenaId);
            return;
        }
        String sub = args[3].toLowerCase(java.util.Locale.ROOT);
        if ("list".equals(sub)) {
            sendArenaMobList(sender, cfg, root, arenaId);
            return;
        }
        if ("clear".equals(sub)) {
            cfg.set(root + ".mobs.list", new ArrayList<Map<String, Object>>());
            saveArenaAndReload(sender, file, cfg, "Список мобов разлома " + arenaId + " очищен.");
            return;
        }
        if ("remove".equals(sub) || "delete".equals(sub) || "del".equals(sub)) {
            if (args.length < 5) {
                sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " mob remove <index|mob-id>");
                return;
            }
            List<Map<String, Object>> mobs = copyMapList(cfg.getMapList(root + ".mobs.list"));
            String target = args[4];
            int removed = removeMobEntry(mobs, target);
            if (removed <= 0) {
                sender.sendMessage(ChatColor.RED + "Моб не найден: " + target);
                return;
            }
            cfg.set(root + ".mobs.list", mobs);
            saveArenaAndReload(sender, file, cfg, "Удалено мобов: " + removed + ".");
            return;
        }
        if ("add".equals(sub)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED
                                + riftCmd(arenaId)
                                + " mob add <mob-id> <VANILLA|ELITEMOBS|MYTHICMOBS> [weight] [wave]"
                                + " [boss] [name...]");
                return;
            }
            String mobId = args[4];
            String mobType = args[5].toUpperCase(java.util.Locale.ROOT);
            if (!"VANILLA".equals(mobType)
                    && !"ELITEMOBS".equals(mobType)
                    && !"MYTHICMOBS".equals(mobType)) {
                sender.sendMessage(ChatColor.RED + "Тип моба: VANILLA, ELITEMOBS или MYTHICMOBS.");
                return;
            }
            int weight = args.length >= 7 ? parsePositiveInt(args[6], 1) : 1;
            int wave = args.length >= 8 ? parseNonNegativeInt(args[7], 0) : 0;
            boolean boss = args.length >= 9 && parseBoolean(args[8]).booleanValue();
            String name = args.length >= 10 ? join(args, 9) : null;

            List<Map<String, Object>> mobs = copyMapList(cfg.getMapList(root + ".mobs.list"));
            Map<String, Object> mob = new HashMap<String, Object>();
            mob.put("mob-id", mobId);
            mob.put("mob-type", mobType);
            mob.put("weight", weight);
            mob.put("wave", wave);
            if (boss) mob.put("boss", true);
            if (name != null && !name.trim().isEmpty()) mob.put("name", name);
            mobs.add(mob);
            cfg.set(root + ".mobs.list", mobs);
            saveArenaAndReload(
                    sender,
                    file,
                    cfg,
                    "Добавлен моб "
                            + mobId
                            + " ("
                            + mobType
                            + "), weight="
                            + weight
                            + ", wave="
                            + wave
                            + (boss ? ", boss=true" : "")
                            + ".");
            return;
        }
        sendArenaMobUsage(sender, arenaId);
    }

    private void handleArenaSpawnCommand(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String arenaId,
            String[] args) {
        if (args.length < 4) {
            sendArenaSpawnUsage(sender, arenaId);
            return;
        }
        String sub = args[3].toLowerCase(java.util.Locale.ROOT);
        if ("list".equals(sub)) {
            sendArenaSpawnList(sender, cfg, root, arenaId, args.length >= 5 ? args[4] : null);
            return;
        }
        if ("clear".equals(sub)) {
            if (args.length >= 5) {
                cfg.set(root + ".spawns.by-mob." + args[4], null);
                saveArenaAndReload(sender, file, cfg, "Спавны моба " + args[4] + " очищены.");
            } else {
                cfg.set(root + ".spawns.by-mob", null);
                saveArenaAndReload(
                        sender, file, cfg, "Все спавны разлома " + arenaId + " очищены.");
            }
            return;
        }
        if ("remove".equals(sub) || "delete".equals(sub) || "del".equals(sub)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED
                                + riftCmd(arenaId)
                                + " spawn remove <mob-id> <index|spawn-name>");
                return;
            }
            String mobId = args[4];
            String target = args[5];
            boolean removed = removeSpawnPoint(cfg, root + ".spawns.by-mob." + mobId, target);
            if (!removed) {
                sender.sendMessage(ChatColor.RED + "Спавн не найден: " + mobId + " / " + target);
                return;
            }
            saveArenaAndReload(sender, file, cfg, "Спавн " + target + " для " + mobId + " удалён.");
            return;
        }
        if ("add".equals(sub)) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(plugin.getLang().msg("messages.admin.players-only"));
                return;
            }
            if (args.length < 5) {
                sender.sendMessage(
                        ChatColor.RED + riftCmd(arenaId) + " spawn add <mob-id> [spawn-name]");
                return;
            }
            Player player = (Player) sender;
            String mobId = args[4];
            String spawnName =
                    args.length >= 6
                            ? sanitizeKey(args[5])
                            : nextSpawnName(cfg, root + ".spawns.by-mob." + mobId);
            Location loc = player.getLocation();
            String path = root + ".spawns.by-mob." + mobId + "." + spawnName;
            cfg.set(path + ".x", loc.getX());
            cfg.set(path + ".y", loc.getY());
            cfg.set(path + ".z", loc.getZ());
            cfg.set(path + ".yaw", loc.getYaw());
            cfg.set(path + ".pitch", loc.getPitch());
            saveArenaAndReload(
                    sender, file, cfg, "Спавн " + spawnName + " для " + mobId + " добавлен.");
            return;
        }
        sendArenaSpawnUsage(sender, arenaId);
    }

    private void sendArenaMobUsage(CommandSender sender, String arenaId) {
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " mob list");
        sender.sendMessage(
                ChatColor.RED
                        + riftCmd(arenaId)
                        + " mob add <mob-id> <VANILLA|ELITEMOBS|MYTHICMOBS> [weight] [wave] [boss]"
                        + " [name...]");
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " mob remove <index|mob-id>");
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " mob clear");
    }

    private void sendArenaSpawnUsage(CommandSender sender, String arenaId) {
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " spawn list [mob-id]");
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " spawn add <mob-id> [spawn-name]");
        sender.sendMessage(
                ChatColor.RED + riftCmd(arenaId) + " spawn remove <mob-id> <index|spawn-name>");
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " spawn clear [mob-id]");
    }

    private void sendArenaMobList(
            CommandSender sender, YamlConfiguration cfg, String root, String arenaId) {
        List<Map<?, ?>> mobs = cfg.getMapList(root + ".mobs.list");
        sender.sendMessage(
                ChatColor.GOLD
                        + "✦ Мобы разлома: "
                        + arenaId
                        + ChatColor.GRAY
                        + " ("
                        + mobs.size()
                        + ")");
        int index = 1;
        for (Map<?, ?> mob : mobs) {
            sender.sendMessage(
                    ChatColor.DARK_GRAY
                            + " "
                            + index
                            + ". "
                            + ChatColor.YELLOW
                            + String.valueOf(mob.get("mob-id"))
                            + ChatColor.GRAY
                            + " type="
                            + ChatColor.YELLOW
                            + String.valueOf(mob.get("mob-type"))
                            + ChatColor.GRAY
                            + " weight="
                            + ChatColor.YELLOW
                            + String.valueOf(mob.get("weight"))
                            + ChatColor.GRAY
                            + " wave="
                            + ChatColor.YELLOW
                            + String.valueOf(mob.get("wave"))
                            + ChatColor.GRAY
                            + " boss="
                            + ChatColor.YELLOW
                            + String.valueOf(mob.get("boss")));
            index++;
        }
    }

    private void sendArenaSpawnList(
            CommandSender sender,
            YamlConfiguration cfg,
            String root,
            String arenaId,
            String onlyMob) {
        ConfigurationSection section = cfg.getConfigurationSection(root + ".spawns.by-mob");
        sender.sendMessage(ChatColor.GOLD + "✦ Спавны разлома: " + arenaId);
        if (section == null || section.getKeys(false).isEmpty()) {
            sender.sendMessage(ChatColor.YELLOW + "Спавнов нет.");
            return;
        }
        for (String mobId : section.getKeys(false)) {
            if (onlyMob != null && !onlyMob.equalsIgnoreCase(mobId)) continue;
            ConfigurationSection mobSection = section.getConfigurationSection(mobId);
            if (mobSection == null) continue;
            sender.sendMessage(
                    ChatColor.YELLOW
                            + mobId
                            + ChatColor.GRAY
                            + " ("
                            + mobSection.getKeys(false).size()
                            + ")");
            int index = 1;
            for (String spawnName : mobSection.getKeys(false)) {
                ConfigurationSection point = mobSection.getConfigurationSection(spawnName);
                if (point == null) continue;
                sender.sendMessage(
                        ChatColor.DARK_GRAY
                                + " "
                                + index
                                + ". "
                                + ChatColor.GRAY
                                + spawnName
                                + " x="
                                + ChatColor.YELLOW
                                + point.getDouble("x")
                                + ChatColor.GRAY
                                + " y="
                                + ChatColor.YELLOW
                                + point.getDouble("y")
                                + ChatColor.GRAY
                                + " z="
                                + ChatColor.YELLOW
                                + point.getDouble("z"));
                index++;
            }
        }
    }

    private int removeMobEntry(List<Map<String, Object>> mobs, String target) {
        int removed = 0;
        try {
            int index = Integer.parseInt(target) - 1;
            if (index >= 0 && index < mobs.size()) {
                mobs.remove(index);
                return 1;
            }
        } catch (NumberFormatException ignored) {
        }
        for (int i = mobs.size() - 1; i >= 0; i--) {
            Object id = mobs.get(i).get("mob-id");
            if (id != null && target.equalsIgnoreCase(String.valueOf(id))) {
                mobs.remove(i);
                removed++;
            }
        }
        return removed;
    }

    private boolean removeSpawnPoint(YamlConfiguration cfg, String mobPath, String target) {
        ConfigurationSection section = cfg.getConfigurationSection(mobPath);
        if (section == null) return false;
        String key = null;
        try {
            int index = Integer.parseInt(target);
            int current = 1;
            for (String candidate : section.getKeys(false)) {
                if (current == index) {
                    key = candidate;
                    break;
                }
                current++;
            }
        } catch (NumberFormatException ignored) {
            key = target;
        }
        if (key == null || !section.contains(key)) return false;
        cfg.set(mobPath + "." + key, null);
        return true;
    }

    private String nextSpawnName(YamlConfiguration cfg, String mobPath) {
        ConfigurationSection section = cfg.getConfigurationSection(mobPath);
        int index = 1;
        while (section != null && section.contains("sp" + index)) {
            index++;
        }
        return "sp" + index;
    }

    private String sanitizeKey(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "sp1";
        return raw.trim().replaceAll("[^a-zA-Z0-9_.-]", "_");
    }

    private String eventEditPath(String field) {
        if ("name".equals(field) || "display-name".equals(field)) return "display-name";
        if ("description".equals(field) || "desc".equals(field)) return "description";
        if ("type".equals(field)) return "type";
        if ("arena".equals(field) || "zone".equals(field)) return "arena";
        if ("duration".equals(field) || "duration-seconds".equals(field)) return "duration-seconds";
        if ("interval".equals(field) || "interval-seconds".equals(field)) return "interval-seconds";
        if ("random-min".equals(field)
                || "random-interval-min".equals(field)
                || "random-interval-min-seconds".equals(field))
            return "random-interval-min-seconds";
        if ("random-max".equals(field)
                || "random-interval-max".equals(field)
                || "random-interval-max-seconds".equals(field))
            return "random-interval-max-seconds";
        if ("min".equals(field) || "min-players".equals(field)) return "min-players";
        if ("max".equals(field) || "max-players".equals(field)) return "max-players";
        if ("exit".equals(field) || "exit-required".equals(field)) return "exit-required";
        if ("exit-open".equals(field)
                || "exit-opens".equals(field)
                || "exit-opens-on-complete".equals(field)
                || "exit-after-objective".equals(field)
                || "exit-after-complete".equals(field)) return "exit-opens-on-complete";
        if ("schedule".equals(field)) return "schedule";
        if ("schedule-time".equals(field)) return "schedule-time";
        if ("schedule-day".equals(field)) return "schedule-day";
        if ("reward-cooldown".equals(field)
                || "rewards.cooldown-seconds".equals(field)
                || "cooldown-seconds".equals(field)) return "rewards.cooldown-seconds";
        if ("reward-every".equals(field)
                || "rewards.every-completions".equals(field)
                || "every-completions".equals(field)) return "rewards.every-completions";
        if ("artifact.material".equals(field) || "extraction.artifact.material".equals(field))
            return "extraction.artifact.material";
        if ("artifact.name".equals(field) || "extraction.artifact.name".equals(field))
            return "extraction.artifact.name";
        if ("artifact.target".equals(field) || "extraction.artifact.target".equals(field))
            return "extraction.artifact.target";
        if ("finish".equals(field) || "finish-mode".equals(field)) return "finish-mode";
        if ("quest-progress".equals(field)) return "quest-progress";
        if ("complete-on".equals(field)) return "complete-on";
        if ("winner".equals(field) || "winner-mode".equals(field)) return "winner-mode";
        if ("winner-count".equals(field) || "top-count".equals(field)) return "winner-count";
        if ("min-score".equals(field) || "min-score-to-win".equals(field))
            return "min-score-to-win";
        if ("pvp.kill".equals(field)
                || "pvp.kill-score".equals(field)
                || "kill-score".equals(field)) return "pvp.kill-score";
        if ("pvp.death".equals(field)
                || "pvp.death-penalty".equals(field)
                || "death-penalty".equals(field)) return "pvp.death-penalty";
        if ("control.score".equals(field) || "control.score-per-second".equals(field))
            return "control.score-per-second";
        if ("control.players".equals(field) || "control.max-scoring-players".equals(field))
            return "control.max-scoring-players";
        if ("control.contested".equals(field) || "control.contested-stops-scoring".equals(field))
            return "control.contested-stops-scoring";
        if ("resource.block-score".equals(field) || "resource.default-block-score".equals(field))
            return "resource-race.default-block-score";
        if ("resource.item-score".equals(field) || "resource.default-item-score".equals(field))
            return "resource-race.default-item-score";
        if ("reward-money".equals(field) || "money".equals(field) || "rewards.money".equals(field))
            return "rewards.money";
        if ("reward-xp".equals(field)
                || "island-xp".equals(field)
                || "rewards.island-xp".equals(field)) return "rewards.island-xp";
        return null;
    }

    private String arenaEditPath(String field) {
        if ("max-mobs".equals(field) || "max".equals(field)) return "settings.max-mobs";
        if ("scale".equals(field)
                || "scale-mobs".equals(field)
                || "scale-mobs-per-player".equals(field)) return "settings.scale-mobs-per-player";
        if ("spawn.interval".equals(field)
                || "spawning.interval".equals(field)
                || "spawn-interval".equals(field)) return "settings.spawning.interval-seconds";
        if ("spawn.initial-min".equals(field) || "spawning.initial-min".equals(field))
            return "settings.spawning.initial-min";
        if ("spawn.initial-max".equals(field) || "spawning.initial-max".equals(field))
            return "settings.spawning.initial-max";
        if ("spawn.cycle-min".equals(field)
                || "spawning.cycle-min".equals(field)
                || "spawn.per-cycle-min".equals(field)) return "settings.spawning.per-cycle-min";
        if ("spawn.cycle-max".equals(field)
                || "spawning.cycle-max".equals(field)
                || "spawn.per-cycle-max".equals(field)) return "settings.spawning.per-cycle-max";
        if ("boss.count".equals(field) || "boss-count".equals(field))
            return "settings.spawning.boss-fight.boss-count";
        if ("boss.spawn-on-start".equals(field) || "boss.spawn".equals(field))
            return "settings.spawning.boss-fight.spawn-boss-on-start";
        if ("boss.minions.initial-min".equals(field))
            return "settings.spawning.boss-fight.initial-minions-min";
        if ("boss.minions.initial-max".equals(field))
            return "settings.spawning.boss-fight.initial-minions-max";
        if ("boss.minions.cycle-min".equals(field))
            return "settings.spawning.boss-fight.minions-per-cycle-min";
        if ("boss.minions.cycle-max".equals(field))
            return "settings.spawning.boss-fight.minions-per-cycle-max";
        if ("modifiers.mode".equals(field) || "mods.mode".equals(field)) return "modifiers.mode";
        if ("modifiers.fixed".equals(field) || "mods.fixed".equals(field)) return "modifiers.fixed";
        if ("modifiers.random.allowed".equals(field)
                || "mods.random".equals(field)
                || "mods.allowed".equals(field)) return "modifiers.random.allowed";
        if ("modifiers.random.min-count".equals(field) || "mods.min".equals(field))
            return "modifiers.random.min-count";
        if ("modifiers.random.max-count".equals(field) || "mods.max".equals(field))
            return "modifiers.random.max-count";
        if ("modifiers.random.chance".equals(field) || "mods.chance".equals(field))
            return "modifiers.random.chance";
        return null;
    }

    private boolean handleArenaSpawnSet(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String arenaId,
            String[] args) {
        String field = normalizeField(args[3]);
        if ("spawn.initial".equals(field) || "spawning.initial".equals(field)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED + riftCmd(arenaId) + " set spawn.initial <min> <max>");
                return true;
            }
            int min = parseNonNegativeInt(args[4], 6);
            int max = Math.max(min, parseNonNegativeInt(args[5], 14));
            cfg.set(root + ".settings.spawning.initial-min", min);
            cfg.set(root + ".settings.spawning.initial-max", max);
            saveArenaAndReload(
                    sender, file, cfg, "Стартовая пачка мобов: " + min + "-" + max + ".");
            return true;
        }
        if ("spawn.cycle".equals(field)
                || "spawning.cycle".equals(field)
                || "spawn.per-cycle".equals(field)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED + riftCmd(arenaId) + " set spawn.cycle <min> <max>");
                return true;
            }
            int min = parseNonNegativeInt(args[4], 2);
            int max = Math.max(min, parseNonNegativeInt(args[5], 7));
            cfg.set(root + ".settings.spawning.per-cycle-min", min);
            cfg.set(root + ".settings.spawning.per-cycle-max", max);
            saveArenaAndReload(
                    sender, file, cfg, "Пачка пополнения мобов: " + min + "-" + max + ".");
            return true;
        }
        if ("boss.minions.initial".equals(field)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED + riftCmd(arenaId) + " set boss.minions.initial <min> <max>");
                return true;
            }
            int min = parseNonNegativeInt(args[4], 5);
            int max = Math.max(min, parseNonNegativeInt(args[5], 12));
            cfg.set(root + ".settings.spawning.boss-fight.initial-minions-min", min);
            cfg.set(root + ".settings.spawning.boss-fight.initial-minions-max", max);
            saveArenaAndReload(
                    sender, file, cfg, "Стартовые миньоны босса: " + min + "-" + max + ".");
            return true;
        }
        if ("boss.minions.cycle".equals(field)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED + riftCmd(arenaId) + " set boss.minions.cycle <min> <max>");
                return true;
            }
            int min = parseNonNegativeInt(args[4], 1);
            int max = Math.max(min, parseNonNegativeInt(args[5], 6));
            cfg.set(root + ".settings.spawning.boss-fight.minions-per-cycle-min", min);
            cfg.set(root + ".settings.spawning.boss-fight.minions-per-cycle-max", max);
            saveArenaAndReload(
                    sender, file, cfg, "Миньоны босса за цикл: " + min + "-" + max + ".");
            return true;
        }
        return false;
    }

    private void handleArenaLootMode(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String arenaId,
            String[] args) {
        if (args.length < 5) {
            sender.sendMessage(
                    ChatColor.RED + riftCmd(arenaId) + " set loot <static|dynamic> [count]");
            return;
        }
        String mode = args[4].toLowerCase(java.util.Locale.ROOT);
        if ("static".equals(mode)) {
            cfg.set(root + ".loot.random.enabled", true);
            cfg.set(root + ".loot.random.mode", "STATIC");
            cfg.set(root + ".loot.random.count", null);
            saveArenaAndReload(sender, file, cfg, "Лут разлома " + arenaId + ": STATIC.");
            return;
        }
        if ("dynamic".equals(mode)) {
            int count = args.length >= 6 ? parsePositiveInt(args[5], 3) : 3;
            cfg.set(root + ".loot.random.enabled", true);
            cfg.set(root + ".loot.random.mode", "DYNAMIC");
            cfg.set(root + ".loot.random.count", count);
            saveArenaAndReload(
                    sender,
                    file,
                    cfg,
                    "Лут разлома " + arenaId + ": DYNAMIC, count=" + count + ".");
            return;
        }
        sender.sendMessage(ChatColor.RED + "Режим лута: static или dynamic.");
    }

    private void handleArenaLootCommand(
            CommandSender sender,
            File file,
            YamlConfiguration cfg,
            String root,
            String arenaId,
            String[] args) {
        if (args.length < 4) {
            sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " loot <random|boss|test> ...");
            return;
        }
        String type = args[3].toLowerCase(java.util.Locale.ROOT);
        if ("test".equals(type)) {
            sendArenaLootTest(sender, cfg, root, arenaId);
            return;
        }
        if (!"random".equals(type) && !"boss".equals(type)) {
            sender.sendMessage(ChatColor.RED + "Тип лута: random, boss или test.");
            return;
        }
        if (args.length < 5) {
            sendArenaLootUsage(sender, arenaId, type);
            return;
        }
        String sub = args[4].toLowerCase(java.util.Locale.ROOT);
        if ("list".equals(sub)) {
            sendArenaLootList(sender, cfg, root, arenaId, type);
            return;
        }
        if ("clear".equals(sub)) {
            cfg.set(root + ".loot." + type + ".table", new ArrayList<Map<String, Object>>());
            saveArenaAndReload(
                    sender, file, cfg, "Лут " + type + " разлома " + arenaId + " очищен.");
            return;
        }
        if ("remove".equals(sub) || "delete".equals(sub) || "del".equals(sub)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED + riftCmd(arenaId) + " loot " + type + " remove <index>");
                return;
            }
            List<Map<String, Object>> table =
                    copyMapList(cfg.getMapList(root + ".loot." + type + ".table"));
            int index = parsePositiveInt(args[5], 1) - 1;
            if (index < 0 || index >= table.size()) {
                sender.sendMessage(ChatColor.RED + "Лут с таким номером не найден.");
                return;
            }
            table.remove(index);
            cfg.set(root + ".loot." + type + ".table", table);
            saveArenaAndReload(
                    sender, file, cfg, "Лут #" + (index + 1) + " удалён из " + type + ".");
            return;
        }
        if ("rolls".equals(sub) || "roll".equals(sub)) {
            if (args.length < 6) {
                sender.sendMessage(
                        ChatColor.RED
                                + riftCmd(arenaId)
                                + " loot "
                                + type
                                + " rolls <count> OR <min> <max>");
                return;
            }
            if (args.length >= 7) {
                int min = parsePositiveInt(args[5], 1);
                int max = Math.max(min, parsePositiveInt(args[6], min));
                cfg.set(root + ".loot." + type + ".rolls", null);
                cfg.set(root + ".loot." + type + ".min-rolls", min);
                cfg.set(root + ".loot." + type + ".max-rolls", max);
                saveArenaAndReload(
                        sender, file, cfg, "Rolls " + type + ": " + min + "-" + max + ".");
            } else {
                int rolls = parsePositiveInt(args[5], 1);
                cfg.set(root + ".loot." + type + ".rolls", rolls);
                cfg.set(root + ".loot." + type + ".min-rolls", null);
                cfg.set(root + ".loot." + type + ".max-rolls", null);
                saveArenaAndReload(sender, file, cfg, "Rolls " + type + ": " + rolls + ".");
            }
            return;
        }
        if (!"add".equals(sub)) {
            sendArenaLootUsage(sender, arenaId, type);
            return;
        }
        if (args.length < 8) {
            sender.sendMessage(
                    ChatColor.RED
                            + riftCmd(arenaId)
                            + " loot "
                            + type
                            + " add <material> <amount> <weight> [display-name]");
            return;
        }

        Material material;
        try {
            material = Material.valueOf(args[5].toUpperCase(java.util.Locale.ROOT));
        } catch (Exception ex) {
            sender.sendMessage(ChatColor.RED + "Неизвестный материал: " + args[5]);
            return;
        }

        int amount = parsePositiveInt(args[6], 1);
        int weight = parsePositiveInt(args[7], 1);
        String displayName = args.length >= 9 ? join(args, 8) : null;

        String tablePath = root + ".loot." + type + ".table";
        List<Map<?, ?>> current = cfg.getMapList(tablePath);
        List<Map<String, Object>> updated = new ArrayList<Map<String, Object>>();
        for (Map<?, ?> old : current) {
            Map<String, Object> copy = new HashMap<String, Object>();
            for (Map.Entry<?, ?> entry : old.entrySet()) {
                if (entry.getKey() != null)
                    copy.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            updated.add(copy);
        }
        Map<String, Object> item = new HashMap<String, Object>();
        item.put("material", material.name());
        item.put("amount", amount);
        item.put("weight", weight);
        if (displayName != null && !displayName.trim().isEmpty())
            item.put("display-name", displayName);
        updated.add(item);

        cfg.set(root + ".loot." + type + ".enabled", true);
        cfg.set(tablePath, updated);
        saveArenaAndReload(
                sender,
                file,
                cfg,
                "Добавлен лут "
                        + type
                        + ": "
                        + material.name()
                        + " x"
                        + amount
                        + " weight="
                        + weight
                        + ".");
    }

    private void sendArenaLootUsage(CommandSender sender, String arenaId, String type) {
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " loot " + type + " list");
        sender.sendMessage(
                ChatColor.RED
                        + riftCmd(arenaId)
                        + " loot "
                        + type
                        + " add <material> <amount> <weight> [display-name]");
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " loot " + type + " remove <index>");
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " loot " + type + " clear");
        sender.sendMessage(ChatColor.RED + riftCmd(arenaId) + " loot " + type + " rolls <count>");
        sender.sendMessage(
                ChatColor.RED + riftCmd(arenaId) + " loot " + type + " rolls <min> <max>");
    }

    private void sendArenaLootList(
            CommandSender sender, YamlConfiguration cfg, String root, String arenaId, String type) {
        String base = root + ".loot." + type;
        List<Map<?, ?>> table = cfg.getMapList(base + ".table");
        sender.sendMessage(ChatColor.GOLD + "✦ Лут " + type + ": " + arenaId);
        sender.sendMessage(
                ChatColor.GRAY
                        + "enabled="
                        + ChatColor.YELLOW
                        + cfg.getBoolean(base + ".enabled", true)
                        + ChatColor.GRAY
                        + ", rolls="
                        + ChatColor.YELLOW
                        + cfg.getInt(base + ".rolls", 0)
                        + ChatColor.GRAY
                        + ", min/max="
                        + ChatColor.YELLOW
                        + cfg.getInt(base + ".min-rolls", 0)
                        + "-"
                        + cfg.getInt(base + ".max-rolls", 0));
        if (table.isEmpty()) {
            sender.sendMessage(
                    ChatColor.YELLOW
                            + "Таблица пустая. Может использоваться fallback loot-table события.");
            return;
        }
        int index = 1;
        for (Map<?, ?> item : table) {
            sender.sendMessage(
                    ChatColor.DARK_GRAY
                            + " "
                            + index
                            + ". "
                            + ChatColor.YELLOW
                            + String.valueOf(item.get("material"))
                            + ChatColor.GRAY
                            + " amount="
                            + ChatColor.YELLOW
                            + String.valueOf(item.get("amount"))
                            + ChatColor.GRAY
                            + " weight="
                            + ChatColor.YELLOW
                            + String.valueOf(item.get("weight"))
                            + ChatColor.GRAY
                            + " name="
                            + ChatColor.YELLOW
                            + String.valueOf(item.get("display-name")));
            index++;
        }
    }

    private void sendArenaLootTest(
            CommandSender sender, YamlConfiguration cfg, String root, String arenaId) {
        String mode = cfg.getString(root + ".loot.random.mode", "DYNAMIC");
        int randomItems = cfg.getMapList(root + ".loot.random.table").size();
        int bossItems = cfg.getMapList(root + ".loot.boss.table").size();
        ArenaDefinition arena = plugin.getArenaManager().getArena(arenaId);
        sender.sendMessage(ChatColor.GOLD + "✦ Loot test: " + arenaId);
        sender.sendMessage(ChatColor.GRAY + "Random mode: " + ChatColor.YELLOW + mode);
        sender.sendMessage(
                ChatColor.GRAY + "Random table items: " + ChatColor.YELLOW + randomItems);
        sender.sendMessage(ChatColor.GRAY + "Boss table items: " + ChatColor.YELLOW + bossItems);
        if (arena != null) {
            sender.sendMessage(
                    ChatColor.GRAY
                            + "Configured static points: "
                            + ChatColor.YELLOW
                            + arena.getLootChestPoints().size());
            sender.sendMessage(
                    ChatColor.GRAY
                            + "Arena bounds: "
                            + ChatColor.YELLOW
                            + loc(arena.getPos1())
                            + " -> "
                            + loc(arena.getPos2()));
        }
        if (randomItems == 0)
            sender.sendMessage(
                    ChatColor.YELLOW
                            + "⚠ random.table пустой: обычные сундуки возьмут fallback event"
                            + " loot-table или не появятся.");
        if (bossItems == 0)
            sender.sendMessage(
                    ChatColor.YELLOW
                            + "⚠ boss.table пустой: сундук босса возьмёт fallback event loot-table"
                            + " или не появится.");
    }

    private void validateArenaCommand(CommandSender sender, String arenaId) {
        ArenaDefinition arena = plugin.getArenaManager().getArena(arenaId);
        if (arena == null) {
            sender.sendMessage(msg("messages.admin-edit.arena-not-found", vars("id", arenaId)));
            return;
        }
        sender.sendMessage(ChatColor.GOLD + "✦ Проверка разлома: " + arenaId);
        List<String> issues = plugin.getEventManager().validateArena(arena, true);
        issues.addAll(validateArenaMobs(arena, true));
        if (issues.isEmpty()) {
            sender.sendMessage(ChatColor.GREEN + "✓ Базовая проверка пройдена.");
        } else {
            for (String issue : issues) sender.sendMessage(ChatColor.RED + "✘ " + issue);
        }
        sendArenaLootTest(
                sender,
                YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "arenas.yml")),
                "arenas." + arenaId,
                arenaId);
    }

    private void sendArenaInfo(CommandSender sender, String arenaId) {
        ArenaDefinition arena = plugin.getArenaManager().getArena(arenaId);
        if (arena == null) {
            sender.sendMessage(msg("messages.admin-edit.arena-not-found", vars("id", arenaId)));
            return;
        }
        sender.sendMessage(ChatColor.GOLD + "✦ Разлом: " + arena.getId());
        sender.sendMessage(ChatColor.GRAY + "Мир: " + ChatColor.YELLOW + arena.getWorld());
        sender.sendMessage(
                ChatColor.GRAY
                        + "Границы: "
                        + ChatColor.YELLOW
                        + loc(arena.getPos1())
                        + " -> "
                        + loc(arena.getPos2()));
        sender.sendMessage(
                ChatColor.GRAY + "Лимит обычных мобов: " + ChatColor.YELLOW + arena.getMaxMobs());
        sender.sendMessage(
                ChatColor.GRAY
                        + "Доп. мобов за игрока: "
                        + ChatColor.YELLOW
                        + arena.getScaleMobsPerPlayer());
        sender.sendMessage(
                ChatColor.GRAY
                        + "Спавн: "
                        + ChatColor.YELLOW
                        + "interval="
                        + arena.getSpawnSettings().getIntervalSeconds()
                        + ", initial="
                        + arena.getSpawnSettings().getInitialMin()
                        + "-"
                        + arena.getSpawnSettings().getInitialMax()
                        + ", cycle="
                        + arena.getSpawnSettings().getPerCycleMin()
                        + "-"
                        + arena.getSpawnSettings().getPerCycleMax());
        sender.sendMessage(
                ChatColor.GRAY
                        + "BossFight: "
                        + ChatColor.YELLOW
                        + "boss-count="
                        + arena.getSpawnSettings().getBossCount()
                        + ", initial-minions="
                        + arena.getSpawnSettings().getBossInitialMinionsMin()
                        + "-"
                        + arena.getSpawnSettings().getBossInitialMinionsMax()
                        + ", cycle-minions="
                        + arena.getSpawnSettings().getBossMinionsPerCycleMin()
                        + "-"
                        + arena.getSpawnSettings().getBossMinionsPerCycleMax());
        sender.sendMessage(
                ChatColor.GRAY
                        + "Точек спавна мобов: "
                        + ChatColor.YELLOW
                        + arena.getSpawnPoints().size());
        sender.sendMessage(
                ChatColor.GRAY
                        + "Мобов в списке: "
                        + ChatColor.YELLOW
                        + arena.getMobPools().size());
        sender.sendMessage(
                ChatColor.GRAY
                        + "Static loot points: "
                        + ChatColor.YELLOW
                        + arena.getLootChestPoints().size());
        sender.sendMessage(
                ChatColor.GRAY
                        + "Control points: "
                        + ChatColor.YELLOW
                        + arena.getControlPoints().size());
        for (ArenaDefinition.ControlPoint point : arena.getControlPoints()) {
            sender.sendMessage(
                    ChatColor.DARK_GRAY
                            + " - "
                            + ChatColor.YELLOW
                            + point.getName()
                            + ChatColor.GRAY
                            + " "
                            + loc(point.getLocation())
                            + " r="
                            + point.getRadius());
        }
    }

    private void sendArenaUsage(CommandSender sender) {
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> info");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> enable|disable|validate");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> set max-mobs <count>");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> set scale <count>");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> set spawn.interval <seconds>");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> set spawn.initial <min> <max>");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> set spawn.cycle <min> <max>");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> set boss.count <count>");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin rift <id> set boss.minions.initial <min> <max>");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin rift <id> set boss.minions.cycle <min> <max>");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin rift <id> set loot <static|dynamic> [count]");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> control add <name> [radius]");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> control remove <name>");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> control list|clear");
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin rift <id> mob add <mob-id> <VANILLA|ELITEMOBS|MYTHICMOBS>"
                        + " [weight] [wave] [boss] [name...]");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> mob remove <index|mob-id>");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> mob list|clear");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> spawn add <mob-id> [spawn-name]");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin rift <id> spawn remove <mob-id> <index|spawn-name>");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> spawn list|clear [mob-id]");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> clear <mobs|spawns|loot>");
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin rift <id> loot random add <material> <amount> <weight>"
                        + " [name]");
        sender.sendMessage(
                ChatColor.RED
                        + "/riftadmin rift <id> loot boss add <material> <amount> <weight> [name]");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin rift <id> loot random|boss list|remove|clear");
        sender.sendMessage(
                ChatColor.RED + "/riftadmin rift <id> loot random|boss rolls <count|min max>");
        sender.sendMessage(ChatColor.RED + "/riftadmin rift <id> loot test");
    }

    private void saveArenaAndReload(
            CommandSender sender, File file, YamlConfiguration cfg, String success) {
        if (saveYaml(sender, file, cfg)) {
            plugin.getArenaManager().reloadArenas();
            sender.sendMessage(ChatColor.GREEN + success);
        }
    }

    private void saveEventAndReload(
            CommandSender sender, File file, YamlConfiguration cfg, String success) {
        if (saveYaml(sender, file, cfg)) {
            plugin.getEventManager().reloadEvents();
            sender.sendMessage(ChatColor.GREEN + success);
        }
    }

    private int parsePositiveInt(String raw, int def) {
        try {
            return Math.max(1, Integer.parseInt(raw));
        } catch (Exception ignored) {
            return def;
        }
    }

    private double parsePositiveDouble(String raw, double def) {
        try {
            return Math.max(1.0D, Double.parseDouble(raw));
        } catch (Exception ignored) {
            return def;
        }
    }

    private int parseNonNegativeInt(String raw, int def) {
        try {
            return Math.max(0, Integer.parseInt(raw));
        } catch (Exception ignored) {
            return def;
        }
    }

    private Object parseEditValue(String field, String raw) {
        if (field.contains("fixed") || field.contains("allowed")) {
            return splitList(raw);
        }
        if (field.contains("enabled")
                || field.contains("exit")
                || field.contains("spawn-on-start")) {
            return parseBoolean(raw);
        }
        if (field.contains("chance")) {
            try {
                return Double.parseDouble(raw);
            } catch (NumberFormatException ignored) {
                return raw;
            }
        }
        if (field.contains("duration")
                || field.contains("interval")
                || field.contains("players")
                || field.contains("max-mobs")
                || field.endsWith(".min-count")
                || field.endsWith(".max-count")
                || field.contains("cooldown-seconds")
                || field.contains("every-completions")
                || field.contains("winner-count")
                || field.contains("min-score-to-win")
                || field.contains("kill-score")
                || field.contains("death-penalty")
                || field.contains("score-per-second")
                || field.contains("default-block-score")
                || field.contains("default-item-score")
                || field.contains("island-xp")
                || field.contains("scale-mobs-per-player")
                || field.contains("initial-min")
                || field.contains("initial-max")
                || field.contains("per-cycle-min")
                || field.contains("per-cycle-max")
                || field.contains("boss-count")
                || field.contains("minions-min")
                || field.contains("minions-max")
                || "min".equals(field)
                || "max".equals(field)) {
            try {
                return Integer.parseInt(raw);
            } catch (NumberFormatException ignored) {
                return raw;
            }
        }
        if (field.contains("money")) {
            try {
                return Double.parseDouble(raw.replace(',', '.'));
            } catch (NumberFormatException ignored) {
                return raw;
            }
        }
        return raw;
    }

    private Boolean parseBoolean(String raw) {
        return "true".equalsIgnoreCase(raw)
                || "yes".equalsIgnoreCase(raw)
                || "on".equalsIgnoreCase(raw)
                || "1".equals(raw)
                || "да".equalsIgnoreCase(raw)
                || "вкл".equalsIgnoreCase(raw);
    }

    private List<String> splitList(String raw) {
        List<String> list = new ArrayList<String>();
        for (String part : raw.split(",")) {
            String value = part.trim();
            if (!value.isEmpty()) list.add(value);
        }
        return list;
    }

    private String normalizeField(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }

    private String join(String[] args, int from) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < args.length; i++) {
            if (i > from) sb.append(' ');
            sb.append(args[i]);
        }
        return sb.toString();
    }

    private boolean saveYaml(CommandSender sender, File file, YamlConfiguration cfg) {
        try {
            me.reil.voidrift.config.YamlFiles.save(file, cfg);
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save " + file.getName() + ": " + e.getMessage());
            sender.sendMessage(msg("messages.admin-edit.save-failed"));
            return false;
        }
    }

    private void handlePortal(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getLang().msg("messages.admin.players-only"));
            return;
        }
        Player p = (Player) sender;

        if (args.length < 3) {
            sendPortalHelp(p);
            return;
        }

        String action = args[1].toLowerCase();
        String eventId = args[2];
        Location loc = p.getLocation();

        switch (action) {
            case "entry":
                plugin.getPortalManager().createPortal(eventId, "entry", PortalType.ENTRY);
                plugin.getPortalManager().setPortalLocation(eventId, "entry", loc);
                Map<String, String> entryVars = new HashMap<String, String>();
                entryVars.put("event", eventId);
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.entry-set", entryVars));
                break;

            case "exit":
                plugin.getPortalManager().createPortal(eventId, "exit", PortalType.EXIT);
                plugin.getPortalManager().setPortalLocation(eventId, "exit", loc);
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.exit-set"));
                break;

            case "dynamic":
                plugin.getPortalManager().createPortal(eventId, "entry", PortalType.DYNAMIC);
                plugin.getPortalManager().setPortalDestination(eventId, "entry", loc);
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.dynamic-created"));
                Map<String, String> dynVars = new HashMap<String, String>();
                dynVars.put("event", eventId);
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.dynamic-hint", dynVars));
                break;

            case "addpos":
                plugin.getPortalManager().addDynamicLocation(eventId, "entry", loc);
                Map<String, String> posVars = new HashMap<String, String>();
                posVars.put("x", String.valueOf((int) loc.getX()));
                posVars.put("y", String.valueOf((int) loc.getY()));
                posVars.put("z", String.valueOf((int) loc.getZ()));
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.addpos-done", posVars));
                break;

            case "dest":
                plugin.getPortalManager().setPortalDestination(eventId, "entry", loc);
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.dest-set"));
                break;

            case "return":
                plugin.getPortalManager().setPortalDestination(eventId, "exit", loc);
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.return-set"));
                break;

            case "next":
                if (args.length < 4) {
                    p.sendMessage(plugin.getLang().msg("messages.admin-portal.usage-next"));
                    return;
                }
                String nextId = "next_" + args[3];
                plugin.getPortalManager().createPortal(eventId, nextId, PortalType.INTERMEDIATE);
                plugin.getPortalManager().setPortalLocation(eventId, nextId, loc);
                Map<String, String> nextVars = new HashMap<String, String>();
                nextVars.put("id", args[3]);
                nextVars.put("event", eventId);
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.next-set", nextVars));
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.next-hint", nextVars));
                break;

            case "nextdest":
                if (args.length < 4) {
                    p.sendMessage(plugin.getLang().msg("messages.admin-portal.usage-nextdest"));
                    return;
                }
                String nextDestId = "next_" + args[3];
                plugin.getPortalManager().setPortalDestination(eventId, nextDestId, loc);
                Map<String, String> ndVars = new HashMap<String, String>();
                ndVars.put("id", args[3]);
                p.sendMessage(plugin.getLang().msg("messages.admin-portal.nextdest-set", ndVars));
                break;

            default:
                sendPortalHelp(p);
                break;
        }
    }

    private boolean validateBeforeStart(CommandSender sender, String eventId) {
        me.reil.voidrift.event.EventDefinition def =
                plugin.getEventManager().getDefinition(eventId);
        if (def == null) {
            sender.sendMessage(msg("messages.admin-validate.event-not-found", vars("id", eventId)));
            return false;
        }
        List<String> issues = collectEventIssues(def, true);
        if (issues.isEmpty()) return true;
        sender.sendMessage(msg("messages.admin-validate.cannot-start", vars("id", eventId)));
        for (String issue : issues) {
            sender.sendMessage(msg("messages.admin-validate.issue", vars("issue", issue)));
        }
        return false;
    }

    private void handleInfo(CommandSender sender, String[] args) {
        if (args.length >= 2 && isArenaKeyword(args[1])) {
            handleArenaInfo(sender, args);
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(plugin.getLang().msg("messages.admin.info-events-header"));
            for (me.reil.voidrift.event.EventDefinition def :
                    plugin.getEventManager().getDefinitions()) {
                boolean active = plugin.getEventManager().getActiveEvent(def.getId()) != null;
                sender.sendMessage(
                        (active ? ChatColor.GREEN + "● " : ChatColor.GRAY + "○ ")
                                + ChatColor.YELLOW
                                + def.getId()
                                + ChatColor.GRAY
                                + " - "
                                + def.getDisplayName());
            }
            sender.sendMessage(plugin.getLang().msg("messages.admin.info-portals-header"));
            for (String eventId : plugin.getPortalManager().getAllEventIds()) {
                Collection<PortalDefinition> portals =
                        plugin.getPortalManager().getPortals(eventId);
                for (PortalDefinition portal : portals) {
                    Location loc = portal.getActiveLocation();
                    String locStr =
                            loc != null
                                    ? (int) loc.getX()
                                            + ","
                                            + (int) loc.getY()
                                            + ","
                                            + (int) loc.getZ()
                                    : plugin.getLang().msg("messages.admin.info-loc-not-set");
                    sender.sendMessage(
                            ChatColor.GRAY
                                    + "  "
                                    + eventId
                                    + "."
                                    + portal.getId()
                                    + " ["
                                    + portal.getType().name()
                                    + "] @ "
                                    + locStr);
                }
            }
            return;
        }
        String eventId = args[1];
        me.reil.voidrift.event.ActiveEvent active =
                plugin.getEventManager().getActiveEvent(eventId);
        me.reil.voidrift.event.EventDefinition def =
                plugin.getEventManager().getDefinition(eventId);
        if (def == null) {
            Map<String, String> vars = new HashMap<String, String>();
            vars.put("id", eventId);
            sender.sendMessage(plugin.getLang().msg("messages.admin.not-found-id", vars));
            return;
        }
        Map<String, String> v = new HashMap<String, String>();
        v.put("name", def.getDisplayName());
        v.put("id", def.getId());
        v.put("type", def.getType().name());
        v.put("duration", String.valueOf(def.getDurationSeconds()));
        v.put("interval", String.valueOf(def.getIntervalSeconds()));
        v.put("schedule", def.getSchedule());
        v.put("arena", def.getArenaId() == null ? "-" : def.getArenaId());
        v.put("enabled", String.valueOf(def.isEnabled()));
        v.put("players", def.getMinPlayers() + "-" + def.getMaxPlayers());
        v.put("finish", def.getFinishMode() + "/" + def.getWinnerMode());
        v.put(
                "exit",
                !def.isExitRequired()
                        ? "выход отключён"
                        : (def.isExitOpensOnComplete()
                                ? "врата после цели"
                                : "врата открыты сразу"));
        sender.sendMessage(plugin.getLang().msg("messages.admin.info-header", v));
        sender.sendMessage(plugin.getLang().msg("messages.admin.info-id-type", v));
        sender.sendMessage(plugin.getLang().msg("messages.admin.info-duration-interval", v));
        sender.sendMessage(plugin.getLang().msg("messages.admin.info-settings", v));
        sender.sendMessage(plugin.getLang().msg("messages.admin.info-exit-finish", v));
        if (active != null) {
            Map<String, String> av = new HashMap<String, String>();
            av.put("remaining", String.valueOf(active.getRemainingSeconds()));
            av.put("players", String.valueOf(active.getParticipants().size()));
            sender.sendMessage(plugin.getLang().msg("messages.admin.info-active", av));
        }
        String noStr = plugin.getLang().msg("messages.admin.info-no");
        Collection<PortalDefinition> portals = plugin.getPortalManager().getPortals(eventId);
        for (PortalDefinition portal : portals) {
            Location loc = portal.getActiveLocation();
            Location dest = portal.getDestination();
            String locStr =
                    loc != null
                            ? (int) loc.getX() + "," + (int) loc.getY() + "," + (int) loc.getZ()
                            : noStr;
            String destStr =
                    dest != null
                            ? (int) dest.getX() + "," + (int) dest.getY() + "," + (int) dest.getZ()
                            : noStr;
            sender.sendMessage(
                    ChatColor.GRAY
                            + "  "
                            + portal.getId()
                            + " ["
                            + portal.getType().name()
                            + "] pos="
                            + locStr
                            + " dest="
                            + destStr);
        }
    }

    private void handleArenaInfo(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(msg("messages.admin-arena-info.usage"));
            sender.sendMessage(msg("messages.admin-arena-info.list-header"));
            for (ArenaDefinition zone : plugin.getArenaManager().getArenas()) {
                sender.sendMessage(
                        msg("messages.admin-arena-info.list-entry", vars("id", zone.getId())));
            }
            return;
        }

        ArenaDefinition zone = plugin.getArenaManager().getArena(args[2]);
        if (zone == null) {
            sender.sendMessage(msg("messages.admin-arena-info.not-found", vars("id", args[2])));
            return;
        }

        sender.sendMessage(msg("messages.admin-arena-info.header", vars("id", zone.getId())));
        sender.sendMessage(msg("messages.admin-arena-info.world", vars("world", zone.getWorld())));
        Map<String, String> boundsVars =
                vars("pos1", loc(zone.getPos1()), "pos2", loc(zone.getPos2()));
        sender.sendMessage(msg("messages.admin-arena-info.bounds", boundsVars));
        sender.sendMessage(
                msg(
                        "messages.admin-arena-info.spawns",
                        vars("count", String.valueOf(zone.getSpawnPoints().size()))));
        for (ArenaDefinition.SpawnPoint sp : zone.getSpawnPoints()) {
            sender.sendMessage(
                    msg(
                            "messages.admin-arena-info.spawn-entry",
                            vars("name", sp.getName(), "loc", loc(sp.getLocation()))));
        }
        sender.sendMessage(
                msg(
                        "messages.admin-arena-info.mobs-list",
                        vars("count", String.valueOf(zone.getMobPools().size()))));
        for (ArenaDefinition.MobPool mob : zone.getMobPools()) {
            Map<String, String> mobVars = vars("type", mob.getMobType(), "id", mob.getMobId());
            mobVars.put("model", mob.getModelId() == null ? "-" : mob.getModelId());
            mobVars.put("wave", String.valueOf(mob.getWave()));
            mobVars.put("weight", String.valueOf(mob.getWeight()));
            sender.sendMessage(msg("messages.admin-arena-info.mob-entry", mobVars));
        }
        sender.sendMessage(
                msg(
                        "messages.admin-arena-info.max-mobs",
                        vars("count", String.valueOf(zone.getMaxMobs()))));

        List<String> issues = plugin.getEventManager().validateArena(zone, true);
        issues.addAll(validateArenaMobs(zone, true));
        if (issues.isEmpty()) {
            sender.sendMessage(msg("messages.admin-validate.status-ok"));
        } else {
            sender.sendMessage(msg("messages.admin-validate.issues-header"));
            for (String issue : issues) {
                sender.sendMessage(msg("messages.admin-validate.issue", vars("issue", issue)));
            }
        }
    }

    private String loc(Location loc) {
        if (loc == null || loc.getWorld() == null) return "not set";
        return loc.getWorld().getName()
                + " "
                + loc.getBlockX()
                + ","
                + loc.getBlockY()
                + ","
                + loc.getBlockZ();
    }

    private void handleDoctor(CommandSender sender) {
        sender.sendMessage(msg("messages.admin-doctor.header"));
        sender.sendMessage(
                ChatColor.GRAY
                        + "Mode: "
                        + (plugin.getSkyBoundHook().isAvailable()
                                ? ChatColor.GREEN + "SkyBound addon"
                                : ChatColor.YELLOW + "Standalone"));

        boolean ok = true;
        ok &=
                dependency(
                        sender,
                        "SopLib",
                        true,
                        org.bukkit.Bukkit.getPluginManager().isPluginEnabled("SopLib"));
        dependency(sender, "EliteMobs", false, plugin.getEliteMobsHook().isAvailable());
        dependency(sender, "FreeMinecraftModels", false, plugin.getFmmHook().isAvailable());
        dependency(sender, "SkyBound", false, plugin.getSkyBoundHook().isAvailable());
        dependency(
                sender,
                "Vault",
                false,
                org.bukkit.Bukkit.getPluginManager().isPluginEnabled("Vault"));
        dependency(
                sender,
                "PlaceholderAPI",
                false,
                org.bukkit.Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI"));
        dependency(sender, "MythicMobs", false, plugin.getMythicMobsHook().isAvailable());
        dependency(sender, "Citizens", false, plugin.getCitizensHook().isAvailable());
        dependency(sender, "SopCustomBlocks", false, plugin.getSopCustomBlocksHook().isAvailable());

        List<String> runtimeIssues = validateRuntimeSetup();
        if (!runtimeIssues.isEmpty()) {
            ok = false;
            sender.sendMessage(msg("messages.admin-doctor.runtime-issues"));
            for (String issue : runtimeIssues)
                sender.sendMessage(msg("messages.admin-validate.issue", vars("issue", issue)));
        }

        int events = plugin.getEventManager().getDefinitions().size();
        int zones = plugin.getArenaManager().getArenas().size();
        int portalEvents = plugin.getPortalManager().getAllEventIds().size();
        sender.sendMessage(msg("messages.admin-doctor.events", vars("count", colorCount(events))));
        sender.sendMessage(msg("messages.admin-doctor.arenas", vars("count", colorCount(zones))));
        sender.sendMessage(
                msg("messages.admin-doctor.portals", vars("count", colorCount(portalEvents))));

        if (events == 0) {
            ok = false;
            sender.sendMessage(msg("messages.admin-doctor.no-events"));
        }
        if (zones == 0) {
            sender.sendMessage(msg("messages.admin-doctor.no-arenas"));
        }

        int brokenEvents = 0;
        for (me.reil.voidrift.event.EventDefinition def :
                plugin.getEventManager().getDefinitions()) {
            List<String> issues = collectEventIssues(def, true);
            if (!issues.isEmpty()) {
                brokenEvents++;
                sender.sendMessage(
                        msg("messages.admin-doctor.event-issues", vars("id", def.getId())));
                for (String issue : issues)
                    sender.sendMessage(msg("messages.admin-validate.issue", vars("issue", issue)));
            }
            List<String> warnings = collectEventWarnings(def);
            if (!warnings.isEmpty()) {
                sender.sendMessage(
                        msg("messages.admin-doctor.event-warnings", vars("id", def.getId())));
                for (String warning : warnings)
                    sender.sendMessage(
                            msg("messages.admin-validate.warning", vars("warning", warning)));
            }
        }

        int brokenZones = 0;
        for (ArenaDefinition zone : plugin.getArenaManager().getArenas()) {
            List<String> issues = plugin.getEventManager().validateArena(zone, false);
            issues.addAll(validateArenaMobs(zone, false));
            if (!issues.isEmpty()) {
                brokenZones++;
                sender.sendMessage(
                        msg("messages.admin-doctor.arena-issues", vars("id", zone.getId())));
                for (String issue : issues)
                    sender.sendMessage(msg("messages.admin-validate.issue", vars("issue", issue)));
            }
        }
        for (String warning : validateArenaOverlaps()) {
            sender.sendMessage(msg("messages.admin-validate.warning", vars("warning", warning)));
        }

        if (brokenEvents > 0 || brokenZones > 0) ok = false;
        sender.sendMessage(
                ok
                        ? msg("messages.admin-doctor.result-ok")
                        : msg("messages.admin-doctor.result-bad"));
    }

    private void handleMissions(CommandSender sender) {
        sender.sendMessage(msg("messages.admin-missions.header"));
        sender.sendMessage(msg("messages.admin-missions.type"));
        String[] targets =
                new String[] {
                    "VOIDRIFT_EVENT_COMPLETE",
                    "VOIDRIFT_EVENT_<EVENT_ID>",
                    "VOIDRIFT_KILL_MOB",
                    "VOIDRIFT_KILL_MOB_ZOMBIE",
                    "VOIDRIFT_KILL_BOSS",
                    "VOIDRIFT_KILL_BOSS_BOSS_YML",
                    "VOIDRIFT_KILL_ELITE",
                    "VOIDRIFT_COLLECT_ITEM",
                    "VOIDRIFT_COLLECT_ITEM_DIAMOND",
                    "VOIDRIFT_MINE_BLOCK_STONE",
                    "VOIDRIFT_PLACE_BLOCK",
                    "VOIDRIFT_USE_PORTAL",
                    "VOIDRIFT_REACH_WAVE_5",
                    "VOIDRIFT_CLEAR_WAVE",
                    "VOIDRIFT_SCORE",
                    "VOIDRIFT_DEAL_DAMAGE",
                    "VOIDRIFT_TAKE_DAMAGE",
                    "VOIDRIFT_CRAFT_ITEM",
                    "VOIDRIFT_USE_ITEM",
                    "VOIDRIFT_EAT_FOOD",
                    "VOIDRIFT_DESTROY_HEART",
                    "VOIDRIFT_WIN_ISLAND_WAR"
                };
        for (String target : targets) {
            sender.sendMessage(msg("messages.admin-missions.target", vars("target", target)));
        }
        sender.sendMessage(msg("messages.admin-missions.event-specific"));
        sender.sendMessage(msg("messages.admin-missions.normalize"));
    }

    private boolean dependency(
            CommandSender sender, String name, boolean required, boolean available) {
        ChatColor color =
                available ? ChatColor.GREEN : (required ? ChatColor.RED : ChatColor.YELLOW);
        String status = available ? "OK" : (required ? "MISSING" : "optional/off");
        sender.sendMessage(ChatColor.GRAY + "- " + name + ": " + color + status);
        return available || !required;
    }

    private String colorCount(int value) {
        return (value > 0 ? ChatColor.GREEN : ChatColor.YELLOW).toString() + value;
    }

    private List<String> validateRuntimeSetup() {
        List<String> issues = new ArrayList<String>();

        checkResourceFile(issues, "config.yml");
        checkResourceFile(issues, "events.yml");
        checkResourceFile(issues, "arenas.yml");
        checkResourceFile(issues, "portals.yml");
        checkResourceFile(issues, "lang.yml");

        checkCommand(issues, "event");
        checkCommand(issues, "eventadmin");

        checkPermission(issues, "voidrift.admin");
        checkPermission(issues, "voidrift.join");
        checkPermission(issues, "voidrift.build");

        checkSection(issues, "arena-protection");
        checkSection(issues, "auto-start");
        checkSection(issues, "portal");
        checkSection(issues, "portal.particles");
        checkSection(issues, "sounds");
        checkSection(issues, "display");
        checkLangKeys(issues);

        if (plugin.getConfig().getInt("max-active-events", 1) < 1) {
            issues.add("config.yml max-active-events must be at least 1");
        }
        validateParticle(issues, "portal.particles.entry");
        validateParticle(issues, "portal.particles.exit");
        validateParticle(issues, "portal.particles.intermediate");
        validateParticle(issues, "portal.particles.dynamic");

        validateSound(issues, "sounds.event-start.sound");
        validateSound(issues, "sounds.event-end.sound");
        validateSound(issues, "sounds.wave-clear.sound");
        validateSound(issues, "sounds.boss-spawn.sound");
        validateSound(issues, "sounds.objective-complete.sound");
        validateSound(issues, "sounds.portal-enter.sound");
        validateSound(issues, "sounds.portal-exit.sound");

        return issues;
    }

    private void checkResourceFile(List<String> issues, String name) {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) {
            issues.add(name + " is missing in plugin data folder");
        } else if (!file.isFile()) {
            issues.add(name + " exists but is not a file");
        } else if (!file.canRead()) {
            issues.add(name + " cannot be read");
        }
    }

    private void checkCommand(List<String> issues, String name) {
        if (plugin.getCommand(name) == null) {
            issues.add("plugin.yml command is missing or not registered: " + name);
        }
    }

    private void checkPermission(List<String> issues, String name) {
        boolean found = false;
        for (org.bukkit.permissions.Permission permission :
                plugin.getDescription().getPermissions()) {
            if (permission.getName().equalsIgnoreCase(name)) {
                found = true;
                break;
            }
        }
        if (!found) {
            issues.add("plugin.yml permission is missing: " + name);
        }
    }

    private void checkSection(List<String> issues, String path) {
        if (!plugin.getConfig().isConfigurationSection(path)) {
            issues.add("config.yml section is missing: " + path);
        }
    }

    private void checkLangKeys(List<String> issues) {
        String[] keys =
                new String[] {
                    "messages.players-only",
                    "messages.portal.enter",
                    "messages.portal.exit",
                    "messages.portal.blocked-cmd",
                    "messages.event.started",
                    "messages.event.ending",
                    "messages.event.ended",
                    "messages.event.join-success",
                    "messages.event.join-fail",
                    "messages.event.exit-through-portal",
                    "messages.objective.complete-title",
                    "messages.reward.title",
                    "messages.reward.money",
                    "messages.reward.score",
                    "messages.reward.cooldown",
                    "messages.loot.boss-chest-spawned",
                    "messages.loot.boss-loot-received",
                    "messages.display.objectives-label",
                    "messages.display.score-label",
                    "messages.display.players-label",
                    "messages.admin.no-permission",
                    "messages.admin.usage-start",
                    "messages.admin.usage-startnow",
                    "messages.admin.usage-stop",
                    "messages.admin.usage-stopnow",
                    "messages.admin.usage-setup",
                    "messages.admin.usage-setup-event",
                    "messages.admin.usage-setup-arena",
                    "messages.admin.usage-setup-portal",
                    "messages.admin.reloaded",
                    "messages.admin-help.header",
                    "messages.admin-help.setup-arena",
                    "messages.admin-help.setup-event",
                    "messages.admin-help.setup-portal",
                    "messages.admin-help.quickstart",
                    "messages.admin-help.doctor",
                    "messages.admin-help.validate",
                    "messages.admin-help.edit-event",
                    "messages.admin-help.edit-arena",
                    "messages.admin-help.missions",
                    "messages.admin-edit.event-usage",
                    "messages.admin-edit.arena-usage",
                    "messages.admin-edit.changed",
                    "messages.admin-missions.header",
                    "messages.admin-portal.entry-set",
                    "messages.admin-portal.exit-set",
                    "messages.admin-portal.dest-set",
                    "messages.admin-portal.return-set",
                    "messages.admin-quickstart.header",
                    "messages.admin-quickstart.step1",
                    "messages.admin-quickstart.cmd1",
                    "messages.admin-quickstart.step2",
                    "messages.admin-quickstart.cmd2",
                    "messages.admin-quickstart.step3",
                    "messages.admin-quickstart.cmd3",
                    "messages.admin-quickstart.step4",
                    "messages.admin-quickstart.cmd4",
                    "messages.admin-quickstart.step5",
                    "messages.admin-quickstart.cmd5",
                    "messages.admin-quickstart.doctor",
                    "messages.admin-quickstart.doctor-cmd",
                    "messages.wizard.title",
                    "messages.wizard.step-entry",
                    "messages.wizard.step-dest",
                    "messages.wizard.step-exit",
                    "messages.wizard.finished",
                    "messages.arena-wizard.title",
                    "messages.arena-wizard.step-pos1",
                    "messages.arena-wizard.step-pos2",
                    "messages.arena-wizard.step-spawns",
                    "messages.arena-wizard.step-mobs",
                    "messages.arena-wizard.step-maxmobs",
                    "messages.event-wizard.title",
                    "messages.event-wizard.finished",
                    "messages.arena-protection.no-build"
                };
        for (String key : keys) {
            if (!plugin.getLang().has(key)) {
                issues.add("lang.yml key is missing: " + key);
            }
        }
    }

    private void validateParticle(List<String> issues, String path) {
        String value = plugin.getConfig().getString(path, "");
        if (value == null || value.trim().isEmpty()) {
            issues.add("config.yml " + path + " is empty");
            return;
        }
        try {
            org.bukkit.Particle.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            issues.add("config.yml " + path + " has unknown particle: " + value);
        }
    }

    private void validateSound(List<String> issues, String path) {
        String value = plugin.getConfig().getString(path, "");
        if (value == null || value.trim().isEmpty()) {
            issues.add("config.yml " + path + " is empty");
            return;
        }
        try {
            org.bukkit.Sound.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            issues.add("config.yml " + path + " has unknown sound: " + value);
        }
    }

    private void handleValidate(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(msg("messages.admin-validate.usage"));
            return;
        }

        if ("all".equalsIgnoreCase(args[1])) {
            int checked = 0;
            int broken = 0;
            sender.sendMessage(msg("messages.admin-validate.all-header"));
            for (me.reil.voidrift.event.EventDefinition def :
                    plugin.getEventManager().getDefinitions()) {
                checked++;
                List<String> issues = collectEventIssues(def, true);
                if (issues.isEmpty()) {
                    sender.sendMessage(
                            msg("messages.admin-validate.all-ok", vars("id", def.getId())));
                } else {
                    broken++;
                    sender.sendMessage(
                            msg("messages.admin-validate.all-bad", vars("id", def.getId())));
                    for (String issue : issues)
                        sender.sendMessage(
                                msg("messages.admin-validate.issue", vars("issue", issue)));
                }
                List<String> warnings = collectEventWarnings(def);
                if (!warnings.isEmpty()) {
                    for (String warning : warnings)
                        sender.sendMessage(
                                msg(
                                        "messages.admin-validate.warning-inline",
                                        vars("warning", warning)));
                }
            }
            List<String> arenaWarnings = validateArenaOverlaps();
            for (String warning : arenaWarnings) {
                sender.sendMessage(
                        msg("messages.admin-validate.warning-inline", vars("warning", warning)));
            }
            sender.sendMessage(
                    msg(
                            broken == 0
                                    ? "messages.admin-validate.all-summary-ok"
                                    : "messages.admin-validate.all-summary-bad",
                            vars(
                                    "checked",
                                    String.valueOf(checked),
                                    "issues",
                                    String.valueOf(broken))));
            return;
        }

        me.reil.voidrift.event.EventDefinition def =
                plugin.getEventManager().getDefinition(args[1]);
        if (def == null) {
            sender.sendMessage(msg("messages.admin-validate.event-not-found", vars("id", args[1])));
            return;
        }

        Map<String, String> v = vars("id", def.getId(), "type", def.getType().name());
        v.put(
                "zone",
                def.getArenaId() == null || def.getArenaId().isEmpty() ? "-" : def.getArenaId());
        v.put("players", def.getMinPlayers() + "-" + def.getMaxPlayers());
        v.put("duration", String.valueOf(def.getDurationSeconds()));
        sender.sendMessage(msg("messages.admin-validate.header", v));
        sender.sendMessage(msg("messages.admin-validate.type", v));
        sender.sendMessage(msg("messages.admin-validate.arena", v));
        sender.sendMessage(msg("messages.admin-validate.players", v));
        sender.sendMessage(msg("messages.admin-validate.duration", v));

        List<String> issues = collectEventIssues(def, true);
        if (issues.isEmpty()) {
            sender.sendMessage(msg("messages.admin-validate.event-ok"));
        } else {
            sender.sendMessage(msg("messages.admin-validate.issues-header"));
            for (String issue : issues)
                sender.sendMessage(msg("messages.admin-validate.issue", vars("issue", issue)));
        }
        List<String> warnings = collectEventWarnings(def);
        if (!warnings.isEmpty()) {
            sender.sendMessage(msg("messages.admin-validate.warnings-header"));
            for (String warning : warnings)
                sender.sendMessage(
                        msg("messages.admin-validate.warning", vars("warning", warning)));
        }
    }

    private List<String> collectEventIssues(
            me.reil.voidrift.event.EventDefinition def, boolean includePortals) {
        List<String> issues = new ArrayList<String>();
        if (!def.isEnabled()) {
            issues.add("event is disabled (events.yml enabled: false)");
        }
        issues.addAll(plugin.getEventManager().validateEvent(def));
        issues.addAll(validateObjectives(def));
        issues.addAll(validateRewards(def));
        ArenaDefinition zone =
                def.getArenaId() == null
                        ? null
                        : plugin.getArenaManager().getArena(def.getArenaId());
        if (zone != null) {
            issues.addAll(validateArenaMobs(zone, requiresMobSetup(def)));
            if ((def.getType() == me.reil.voidrift.event.EventType.BOSS_FIGHT
                            || def.getType() == me.reil.voidrift.event.EventType.BOSS_RUSH)
                    && !hasBossMob(zone)) {
                issues.add(
                        def.getType().name()
                                + " requires at least one mobs.list entry with boss: true");
            }
            if (def.getType() == me.reil.voidrift.event.EventType.WAVE_SURVIVAL
                    && !hasRegularMob(zone)) {
                issues.add("WAVE_SURVIVAL requires at least one non-boss mobs.list entry");
            }
        }

        if (includePortals) {
            Collection<PortalDefinition> portals =
                    plugin.getPortalManager().getPortals(def.getId());
            boolean hasEntry = false;
            boolean hasExit = false;
            for (PortalDefinition portal : portals) {
                if ("entry".equalsIgnoreCase(portal.getId())) {
                    hasEntry = true;
                    if (portal.getType() == me.reil.voidrift.portal.PortalType.DYNAMIC
                            && portal.getDynamicLocations().isEmpty()) {
                        issues.add("entry portal is dynamic but has no dynamic locations");
                    }
                    if (portal.getLocation() == null && portal.getDynamicLocations().isEmpty()) {
                        issues.add("entry portal location is not set");
                    }
                    if (portal.getDestination() == null) {
                        issues.add("entry portal destination is not set");
                    }
                }
                if ("exit".equalsIgnoreCase(portal.getId())) {
                    hasExit = true;
                    if (def.isExitRequired() && portal.getLocation() == null) {
                        issues.add("exit portal location is not set");
                    }
                    if (def.isExitRequired() && portal.getDestination() == null) {
                        issues.add("exit portal return destination is not set");
                    }
                }
            }
            if (def.getType() != me.reil.voidrift.event.EventType.ISLAND_WAR) {
                if (!hasEntry)
                    issues.add("entry portal is missing (/riftadmin setup " + def.getId() + ")");
                if (def.isExitRequired() && !hasExit)
                    issues.add("exit portal is missing (/riftadmin setup " + def.getId() + ")");
            }
        }

        return issues;
    }

    private List<String> validateArenaOverlaps() {
        List<String> warnings = new ArrayList<String>();
        List<ArenaDefinition> arenas =
                new ArrayList<ArenaDefinition>(plugin.getArenaManager().getArenas());
        for (int i = 0; i < arenas.size(); i++) {
            ArenaDefinition first = arenas.get(i);
            for (int j = i + 1; j < arenas.size(); j++) {
                ArenaDefinition second = arenas.get(j);
                if (arenasOverlap(first, second)) {
                    warnings.add(
                            "arenas overlap: "
                                    + first.getId()
                                    + " and "
                                    + second.getId()
                                    + " (rollback/protection/loot may conflict)");
                }
            }
        }
        return warnings;
    }

    private boolean arenasOverlap(ArenaDefinition a, ArenaDefinition b) {
        if (a == null
                || b == null
                || a.getPos1() == null
                || a.getPos2() == null
                || b.getPos1() == null
                || b.getPos2() == null) return false;
        if (a.getWorld() == null
                || b.getWorld() == null
                || !a.getWorld().equalsIgnoreCase(b.getWorld())) return false;
        double aMinX = Math.min(a.getPos1().getX(), a.getPos2().getX());
        double aMaxX = Math.max(a.getPos1().getX(), a.getPos2().getX());
        double aMinY = Math.min(a.getPos1().getY(), a.getPos2().getY());
        double aMaxY = Math.max(a.getPos1().getY(), a.getPos2().getY());
        double aMinZ = Math.min(a.getPos1().getZ(), a.getPos2().getZ());
        double aMaxZ = Math.max(a.getPos1().getZ(), a.getPos2().getZ());
        double bMinX = Math.min(b.getPos1().getX(), b.getPos2().getX());
        double bMaxX = Math.max(b.getPos1().getX(), b.getPos2().getX());
        double bMinY = Math.min(b.getPos1().getY(), b.getPos2().getY());
        double bMaxY = Math.max(b.getPos1().getY(), b.getPos2().getY());
        double bMinZ = Math.min(b.getPos1().getZ(), b.getPos2().getZ());
        double bMaxZ = Math.max(b.getPos1().getZ(), b.getPos2().getZ());
        return aMinX <= bMaxX
                && aMaxX >= bMinX
                && aMinY <= bMaxY
                && aMaxY >= bMinY
                && aMinZ <= bMaxZ
                && aMaxZ >= bMinZ;
    }

    private List<String> collectEventWarnings(me.reil.voidrift.event.EventDefinition def) {
        List<String> warnings = new ArrayList<String>();
        warnings.addAll(rewardWarnings(def));
        warnings.addAll(pveSetupWarnings(def));
        return warnings;
    }

    private List<String> pveSetupWarnings(me.reil.voidrift.event.EventDefinition def) {
        List<String> warnings = new ArrayList<String>();
        ArenaDefinition arena =
                def.getArenaId() == null
                        ? null
                        : plugin.getArenaManager().getArena(def.getArenaId());
        if (arena == null) return warnings;

        if (def.getType() == me.reil.voidrift.event.EventType.WAVE_SURVIVAL
                && !hasRegularWaveZero(arena)) {
            int maxConfiguredWave = maxRegularWave(arena);
            int requestedWave = requestedWaveAmount(def);
            if (requestedWave > maxConfiguredWave && maxConfiguredWave > 0) {
                warnings.add(
                        "WAVE_SURVIVAL objective asks for "
                                + requestedWave
                                + " wave(s), but arena has regular mobs only up to wave "
                                + maxConfiguredWave
                                + ". Add mobs with wave: 0 or configure later waves.");
            }
        }

        if (def.getType() == me.reil.voidrift.event.EventType.BOSS_RUSH) {
            int bosses = countBossMobs(arena);
            int requestedBossKills = requestedBossKillAmount(def);
            if (bosses > 0 && requestedBossKills > 0 && requestedBossKills != bosses) {
                warnings.add(
                        "BOSS_RUSH objective asks for "
                                + requestedBossKills
                                + " boss kill(s), but arena has "
                                + bosses
                                + " boss mob(s). Recreate/edit event objective if this is not"
                                + " intentional.");
            }
        }

        if ((def.getType() == me.reil.voidrift.event.EventType.CAPTURE_POINT
                        || def.getType() == me.reil.voidrift.event.EventType.KING_OF_THE_HILL)
                && arena.getControlPoints().isEmpty()) {
            warnings.add(
                    def.getType().name()
                            + " has no control.points configured; the whole arena bounds will be"
                            + " used as the capture area");
        }

        return warnings;
    }

    private List<String> validateRewards(me.reil.voidrift.event.EventDefinition def) {
        List<String> issues = new ArrayList<String>();
        if (def.getRewardMoney() < 0) {
            issues.add("reward money cannot be negative");
        }
        if (def.getRewardIslandXp() < 0) {
            issues.add("reward island-xp cannot be negative");
        }
        if (def.getRewardCooldownSeconds() < 0) {
            issues.add("reward cooldown-seconds cannot be negative");
        }
        if (def.getRewardEveryCompletions() < 0) {
            issues.add("reward every-completions cannot be negative");
        }
        int index = 1;
        for (String command : def.getRewardCommands()) {
            if (command == null || command.trim().isEmpty()) {
                issues.add("reward command[" + index + "] is empty");
            }
            index++;
        }
        return issues;
    }

    private List<String> rewardWarnings(me.reil.voidrift.event.EventDefinition def) {
        List<String> warnings = new ArrayList<String>();
        if (def.getRewardMoney() > 0 && !plugin.getRewardManager().isEconomyAvailable()) {
            warnings.add(
                    "money reward is configured but no SkyBound/Vault economy provider is"
                        + " available; money will be skipped");
        }
        if (def.getRewardIslandXp() > 0 && !plugin.getSkyBoundHook().isAvailable()) {
            warnings.add(
                    "island-xp reward is configured but SkyBound is unavailable; XP will be"
                        + " skipped");
        }
        return warnings;
    }

    private List<String> validateObjectives(me.reil.voidrift.event.EventDefinition def) {
        List<String> issues = new ArrayList<String>();
        if (def.getObjectives().isEmpty()
                && !def.hasQuestChain()
                && def.getGraph() == null
                && def.getType() != me.reil.voidrift.event.EventType.ISLAND_WAR) {
            issues.add("no objectives configured");
            return issues;
        }

        int index = 1;
        for (Objective objective : def.getObjectives()) {
            if (objective.getAmount() <= 0 && objective.getType() != ObjectiveType.NO_DEATH) {
                issues.add("objective[" + index + "] amount must be greater than 0");
            }
            if (!isTrackedObjective(objective.getType())) {
                issues.add(
                        "objective["
                                + index
                                + "] "
                                + objective.getType().name()
                                + " is not tracked by current listeners yet");
            }
            if (objective.getType() == ObjectiveType.COMPLETE_BEFORE) {
                issues.add(
                        "objective["
                                + index
                                + "] COMPLETE_BEFORE should be combined with a real task; alone it"
                                + " may complete too easily");
            }
            index++;
        }
        return issues;
    }

    private boolean isTrackedObjective(ObjectiveType type) {
        switch (type) {
            case KILL_MOBS:
            case KILL_BOSS:
            case KILL_ELITE:
            case DEAL_DAMAGE:
            case TAKE_DAMAGE:
            case NO_DEATH:
            case KILL_STREAK:
            case LAST_HIT_BOSS:
            case REACH_WAVE:
            case SURVIVE_TIME:
            case ALL_MOBS_DEAD:
            case CLEAR_WAVES:
            case COLLECT_ITEM:
            case COLLECT_FROM_MOB:
            case COLLECT_FROM_CHEST:
            case MINE_BLOCK:
            case PLACE_BLOCK:
            case SCORE_POINTS:
            case USE_PORTAL:
            case USE_ITEM:
            case EAT_FOOD:
            case CRAFT_ITEM:
            case COMPLETE_BEFORE:
            case CUSTOM:
                return true;
            default:
                return false;
        }
    }

    private List<String> validateArenaMobs(ArenaDefinition zone, boolean requireMobs) {
        List<String> issues = new ArrayList<String>();
        if (zone == null) return issues;

        if (requireMobs && zone.getMobPools().isEmpty()) {
            issues.add("mobs.list is empty");
        }

        int index = 1;
        for (ArenaDefinition.MobPool mob : zone.getMobPools()) {
            issues.addAll(validateMobPoolEntry(zone.getId(), "mobs.list[" + index + "]", mob));
            if (mob != null && mob.getMobId() != null && !mob.getMobId().trim().isEmpty()) {
                List<ArenaDefinition.SpawnPoint> points =
                        zone.getMobSpawnPoints()
                                .get(mob.getMobId().toLowerCase(java.util.Locale.ROOT));
                if (points == null || points.isEmpty()) {
                    issues.add(
                            zone.getId()
                                    + " mobs.list["
                                    + index
                                    + "]: no spawn points in spawns.by-mob."
                                    + mob.getMobId());
                }
            }
            index++;
        }

        return issues;
    }

    private boolean requiresMobSetup(me.reil.voidrift.event.EventDefinition def) {
        if (def == null || def.getType() == null) return false;
        me.reil.voidrift.event.EventType type = def.getType();
        if (type == me.reil.voidrift.event.EventType.WAVE_SURVIVAL
                || type == me.reil.voidrift.event.EventType.BOSS_FIGHT
                || type == me.reil.voidrift.event.EventType.BOSS_RUSH) {
            return true;
        }
        if (type != me.reil.voidrift.event.EventType.DUNGEON_RUN) return false;
        return hasObjectiveDeep(def, ObjectiveType.KILL_MOBS)
                || hasObjectiveDeep(def, ObjectiveType.KILL_BOSS)
                || hasObjectiveDeep(def, ObjectiveType.KILL_ELITE)
                || hasObjectiveDeep(def, ObjectiveType.ALL_MOBS_DEAD)
                || hasObjectiveDeep(def, ObjectiveType.CLEAR_WAVES);
    }

    private boolean hasObjectiveDeep(
            me.reil.voidrift.event.EventDefinition def, ObjectiveType type) {
        for (Objective objective : def.getObjectives()) {
            if (objective != null && objective.getType() == type) return true;
        }
        for (me.reil.voidrift.objective.QuestStage stage : def.getQuestChain()) {
            if (stage == null) continue;
            for (Objective objective : stage.getObjectives()) {
                if (objective != null && objective.getType() == type) return true;
            }
        }
        return false;
    }

    private boolean hasBossMob(ArenaDefinition zone) {
        if (zone == null) return false;
        for (ArenaDefinition.MobPool mob : zone.getMobPools()) {
            if (mob != null && mob.isBoss()) return true;
        }
        return false;
    }

    private boolean hasRegularMob(ArenaDefinition arena) {
        if (arena == null) return false;
        for (ArenaDefinition.MobPool mob : arena.getMobPools()) {
            if (mob != null && !mob.isBoss()) return true;
        }
        return false;
    }

    private boolean hasRegularWaveZero(ArenaDefinition arena) {
        if (arena == null) return false;
        for (ArenaDefinition.MobPool mob : arena.getMobPools()) {
            if (mob != null && !mob.isBoss() && mob.getWave() == 0) return true;
        }
        return false;
    }

    private int maxRegularWave(ArenaDefinition arena) {
        int max = 0;
        if (arena == null) return max;
        for (ArenaDefinition.MobPool mob : arena.getMobPools()) {
            if (mob != null && !mob.isBoss()) max = Math.max(max, mob.getWave());
        }
        return max;
    }

    private int countBossMobs(ArenaDefinition arena) {
        int count = 0;
        if (arena == null) return count;
        for (ArenaDefinition.MobPool mob : arena.getMobPools()) {
            if (mob != null && mob.isBoss()) count++;
        }
        return count;
    }

    private int requestedWaveAmount(me.reil.voidrift.event.EventDefinition def) {
        int amount = 0;
        for (Objective objective : def.getObjectives()) {
            if (objective.getType() == ObjectiveType.CLEAR_WAVES
                    || objective.getType() == ObjectiveType.REACH_WAVE) {
                amount = Math.max(amount, objective.getAmount());
            }
        }
        return amount;
    }

    private int requestedBossKillAmount(me.reil.voidrift.event.EventDefinition def) {
        int amount = 0;
        for (Objective objective : def.getObjectives()) {
            if (objective.getType() == ObjectiveType.KILL_BOSS) {
                amount = Math.max(amount, objective.getAmount());
            }
        }
        return amount;
    }

    private List<String> validateMobPoolEntry(
            String arenaId, String label, ArenaDefinition.MobPool mob) {
        List<String> issues = new ArrayList<String>();
        if (mob == null) {
            issues.add(arenaId + " " + label + ": mob entry is null");
            return issues;
        }

        String type = mob.getMobType() == null ? "" : mob.getMobType().trim().toUpperCase();
        String id = mob.getMobId() == null ? "" : mob.getMobId().trim();
        String model = mob.getModelId() == null ? "" : mob.getModelId().trim();
        String prefix = arenaId + " " + label + ": ";

        if (type.isEmpty()) {
            issues.add(prefix + "mob type is empty");
        }
        if (id.isEmpty()) {
            issues.add(prefix + "mob id is empty");
        }
        if (mob.getWeight() <= 0) {
            issues.add(prefix + "weight must be greater than 0");
        }
        if (mob.getWave() < 0) {
            issues.add(prefix + "wave cannot be negative");
        }

        if ("ELITEMOBS".equals(type)) {
            if (!plugin.getEliteMobsHook().isAvailable()) {
                issues.add(prefix + "EliteMobs mob configured but EliteMobs hook is unavailable");
            } else if (!id.isEmpty()
                    && (mob.getEliteLevel() != 0
                            ? !plugin.getEliteMobsHook().canCreateMob(id, mob.getEliteLevel())
                            : !plugin.getEliteMobsHook().canCreateBoss(id))) {
                issues.add(prefix + "EliteMobs boss not found or cannot be created: " + id);
            }
            if (!model.isEmpty()) {
                issues.add(
                        prefix
                                + "model-id is ignored for EliteMobs; put customModel in the"
                                + " EliteMobs boss config");
            }
            return issues;
        }

        if ("MYTHICMOBS".equals(type)) {
            if (plugin.getMythicMobsHook() == null || !plugin.getMythicMobsHook().isAvailable()) {
                issues.add(prefix + "MythicMobs mob configured but MythicMobs hook is unavailable");
            }
            if (!model.isEmpty() && !plugin.getFmmHook().isAvailable()) {
                issues.add(
                        prefix
                                + "FMM model configured but FreeMinecraftModels hook is"
                                + " unavailable: "
                                + model);
            }
            return issues;
        }

        if ("VANILLA".equals(type) || type.isEmpty()) {
            if (!id.isEmpty()) {
                try {
                    org.bukkit.entity.EntityType entityType =
                            org.bukkit.entity.EntityType.valueOf(id.toUpperCase());
                    if (!entityType.isAlive()) {
                        issues.add(prefix + "vanilla entity is not a living mob: " + id);
                    }
                } catch (IllegalArgumentException e) {
                    issues.add(prefix + "unknown vanilla EntityType: " + id);
                }
            }
            if (!model.isEmpty() && !plugin.getFmmHook().isAvailable()) {
                issues.add(
                        prefix
                                + "FMM model configured but FreeMinecraftModels hook is"
                                + " unavailable: "
                                + model);
            }
            return issues;
        }

        issues.add(
                prefix
                        + "unsupported mob type '"
                        + type
                        + "'; supported: VANILLA, ELITEMOBS, MYTHICMOBS");
        return issues;
    }

    private void handleStats(CommandSender sender, String[] args) {
        if (plugin.getStatsManager() == null) {
            sender.sendMessage(ChatColor.RED + "Статистика недоступна: StatsManager не загружен.");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "/riftadmin stats <player> [event]");
            sender.sendMessage(ChatColor.RED + "/riftadmin stats export");
            sender.sendMessage(ChatColor.RED + "/riftadmin stats reset <player> [event]");
            return;
        }

        if ("export".equalsIgnoreCase(args[1])) {
            exportStats(sender);
            return;
        }

        if ("reset".equalsIgnoreCase(args[1])) {
            if (args.length < 3) {
                sender.sendMessage(ChatColor.RED + "/riftadmin stats reset <player> [event]");
                return;
            }
            UUID uuid = resolvePlayerUuid(args[2]);
            if (uuid == null) {
                sender.sendMessage(ChatColor.RED + "Игрок не найден: " + args[2]);
                return;
            }
            boolean ok =
                    args.length >= 4
                            ? plugin.getStatsManager().resetStats(uuid, args[3])
                            : plugin.getStatsManager().resetStats(uuid);
            sender.sendMessage(
                    ok
                            ? ChatColor.GREEN + "Статистика сброшена."
                            : ChatColor.RED + "Не удалось сбросить статистику. Смотри консоль.");
            return;
        }

        UUID uuid = resolvePlayerUuid(args[1]);
        if (uuid == null) {
            sender.sendMessage(ChatColor.RED + "Игрок не найден: " + args[1]);
            return;
        }

        if (args.length >= 3) {
            me.reil.voidrift.stats.PlayerStats stats =
                    plugin.getStatsManager().getStats(uuid, args[2]);
            sendStats(sender, playerName(uuid, args[1]), stats);
            return;
        }

        me.reil.voidrift.stats.PlayerStats total = plugin.getStatsManager().getStats(uuid);
        sendStats(sender, playerName(uuid, args[1]), total);
        List<me.reil.voidrift.stats.PlayerStats> perEvent =
                plugin.getStatsManager().getStatsByPlayer(uuid);
        if (!perEvent.isEmpty()) {
            sender.sendMessage(ChatColor.GRAY + "По событиям:");
            int shown = 0;
            for (me.reil.voidrift.stats.PlayerStats stats : perEvent) {
                if (shown++ >= 8) {
                    sender.sendMessage(
                            ChatColor.DARK_GRAY
                                    + "... ещё "
                                    + (perEvent.size() - shown + 1)
                                    + " записей. Используй /riftadmin stats <player> <event>");
                    break;
                }
                sender.sendMessage(
                        ChatColor.DARK_GRAY
                                + "- "
                                + ChatColor.YELLOW
                                + stats.getEventId()
                                + ChatColor.GRAY
                                + ": completions="
                                + stats.getCompletions()
                                + ", kills="
                                + stats.getKills()
                                + ", score="
                                + stats.getScore());
            }
        }
    }

    private void sendStats(
            CommandSender sender, String name, me.reil.voidrift.stats.PlayerStats stats) {
        if (stats == null) {
            sender.sendMessage(ChatColor.YELLOW + "Статистики пока нет для " + name + ".");
            return;
        }
        sender.sendMessage(ChatColor.GOLD + "✦ Статистика: " + name + " / " + stats.getEventId());
        sender.sendMessage(ChatColor.GRAY + "Убийства: " + ChatColor.YELLOW + stats.getKills());
        sender.sendMessage(ChatColor.GRAY + "Смерти: " + ChatColor.YELLOW + stats.getDeaths());
        sender.sendMessage(ChatColor.GRAY + "Очки: " + ChatColor.YELLOW + stats.getScore());
        sender.sendMessage(
                ChatColor.GRAY + "Прохождения: " + ChatColor.YELLOW + stats.getCompletions());
        sender.sendMessage(
                ChatColor.GRAY
                        + "Время: "
                        + ChatColor.YELLOW
                        + formatDuration(stats.getTimePlayedSeconds()));
        sender.sendMessage(
                ChatColor.GRAY
                        + "Последняя игра: "
                        + ChatColor.YELLOW
                        + (stats.getLastPlayed() <= 0
                                ? "-"
                                : new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                                        .format(new java.util.Date(stats.getLastPlayed()))));
    }

    private void exportStats(CommandSender sender) {
        List<me.reil.voidrift.stats.PlayerStats> all = plugin.getStatsManager().getAllStats();
        File ymlFile = new File(plugin.getDataFolder(), "stats-export.yml");
        File csvFile = new File(plugin.getDataFolder(), "stats-export.csv");

        YamlConfiguration yml = new YamlConfiguration();
        int index = 0;
        for (me.reil.voidrift.stats.PlayerStats stats : all) {
            String path = "stats." + index++;
            yml.set(path + ".uuid", stats.getUuid());
            yml.set(path + ".player", playerName(parseUuid(stats.getUuid()), stats.getUuid()));
            yml.set(path + ".event", stats.getEventId());
            yml.set(path + ".kills", stats.getKills());
            yml.set(path + ".deaths", stats.getDeaths());
            yml.set(path + ".score", stats.getScore());
            yml.set(path + ".completions", stats.getCompletions());
            yml.set(path + ".time-played-seconds", stats.getTimePlayedSeconds());
            yml.set(path + ".last-played", stats.getLastPlayed());
        }

        try {
            yml.save(ymlFile);
            writeStatsCsv(csvFile, all);
            sender.sendMessage(ChatColor.GREEN + "Экспортировано " + all.size() + " записей:");
            sender.sendMessage(ChatColor.GRAY + "- " + ymlFile.getName());
            sender.sendMessage(ChatColor.GRAY + "- " + csvFile.getName());
        } catch (Exception ex) {
            sender.sendMessage(
                    ChatColor.RED + "Не удалось экспортировать статистику: " + ex.getMessage());
        }
    }

    private void writeStatsCsv(File file, List<me.reil.voidrift.stats.PlayerStats> all)
            throws IOException {
        PrintWriter writer =
                new PrintWriter(
                        new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8));
        try {
            writer.println(
                    "uuid,player,event,kills,deaths,score,completions,time_played_seconds,last_played");
            for (me.reil.voidrift.stats.PlayerStats stats : all) {
                UUID uuid = parseUuid(stats.getUuid());
                writer.println(
                        csv(stats.getUuid())
                                + ","
                                + csv(playerName(uuid, stats.getUuid()))
                                + ","
                                + csv(stats.getEventId())
                                + ","
                                + stats.getKills()
                                + ","
                                + stats.getDeaths()
                                + ","
                                + stats.getScore()
                                + ","
                                + stats.getCompletions()
                                + ","
                                + stats.getTimePlayedSeconds()
                                + ","
                                + stats.getLastPlayed());
            }
        } finally {
            writer.close();
        }
    }

    private String csv(String value) {
        if (value == null) return "";
        String escaped = value.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    private UUID resolvePlayerUuid(String input) {
        UUID uuid = parseUuid(input);
        if (uuid != null) return uuid;
        Player online = Bukkit.getPlayerExact(input);
        if (online != null) return online.getUniqueId();
        OfflinePlayer offline = Bukkit.getOfflinePlayer(input);
        return offline == null ? null : offline.getUniqueId();
    }

    private UUID parseUuid(String input) {
        try {
            return input == null ? null : UUID.fromString(input);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String playerName(UUID uuid, String fallback) {
        if (uuid == null) return fallback;
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        return offline != null && offline.getName() != null ? offline.getName() : fallback;
    }

    private String formatDuration(int seconds) {
        int safe = Math.max(0, seconds);
        int hours = safe / 3600;
        int minutes = (safe % 3600) / 60;
        int secs = safe % 60;
        if (hours > 0) return hours + "ч " + minutes + "м " + secs + "с";
        if (minutes > 0) return minutes + "м " + secs + "с";
        return secs + "с";
    }

    private void handleQuickStart(CommandSender sender) {
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.header"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.step1"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.cmd1"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.step2"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.cmd2"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.step3"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.cmd3"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.step4"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.cmd4"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.step5"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.cmd5"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.doctor"));
        sender.sendMessage(plugin.getLang().msg("messages.admin-quickstart.doctor-cmd"));
    }

    private void sendPortalHelp(Player p) {
        p.sendMessage(plugin.getLang().msg("messages.admin-portal.help-header"));
        p.sendMessage(plugin.getLang().msg("messages.admin-portal.help-entry"));
        p.sendMessage(plugin.getLang().msg("messages.admin-portal.help-dynamic"));
        p.sendMessage(plugin.getLang().msg("messages.admin-portal.help-addpos"));
        p.sendMessage(plugin.getLang().msg("messages.admin-portal.help-dest"));
        p.sendMessage(plugin.getLang().msg("messages.admin-portal.help-exit"));
        p.sendMessage(plugin.getLang().msg("messages.admin-portal.help-return"));
        p.sendMessage(plugin.getLang().msg("messages.admin-portal.help-next"));
        p.sendMessage(plugin.getLang().msg("messages.admin-portal.help-nextdest"));
    }

    private void sendHelp(CommandSender sender) {
        AdminHelp.send(sender);
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("voidrift.admin")) return Collections.emptyList();
        if (args.length == 0) return new ArrayList<>(AdminHelp.MAIN);
        if (args[0].equalsIgnoreCase("advanced")) {
            if (args.length <= 2)
                return filter(AdminHelp.ADVANCED, args.length == 2 ? args[1] : "");
            return onTabComplete(sender, command, alias, Arrays.copyOfRange(args, 1, args.length));
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("edit")) {
            List<String> ids = eventIds();
            for (String id :
                    plugin.getDraftCommands().complete(new String[] {"draft", "setup", ""}))
                if (!ids.contains(id)) ids.add(id);
            return filter(ids, args[1]);
        }
        if (args.length >= 2
                && ("draft".equalsIgnoreCase(args[0])
                        || "import".equalsIgnoreCase(args[0])
                        || "editor".equalsIgnoreCase(args[0])))
            return plugin.getDraftCommands().complete(args);
        if (args.length >= 2 && "progress".equalsIgnoreCase(args[0])) {
            if (args.length == 2) return filter(eventIds(), args[1]);
            if (args.length == 3) return filter(onlinePlayerNames(), args[2]);
            if (args.length == 4) {
                Player target = Bukkit.getPlayerExact(args[2]);
                me.reil.voidrift.event.ActiveEvent session =
                        plugin.getEventManager().getActiveEvent(args[1]);
                List<String> targets = new ArrayList<>();
                if (session != null && target != null)
                    for (me.reil.voidrift.objective.Objective goal :
                            plugin.getObjectiveTracker()
                                    .getCurrentObjectives(session, target.getUniqueId()))
                        if (goal.getType() == me.reil.voidrift.objective.ObjectiveType.CUSTOM
                                && goal.getTarget() != null) targets.add(goal.getTarget());
                return filter(targets, args[3]);
            }
            return Collections.emptyList();
        }
        if (args.length == 1) return filter(AdminHelp.MAIN, args[0]);
        if (args.length == 2) {
            if ("setup".equals(args[0]))
                return filter(Arrays.asList("rift", "event", "portal", "arena"), args[1]);
            if ("event".equals(args[0])) return filter(eventIds(), args[1]);
            if (isArenaKeyword(args[0])) return filter(arenaIds(), args[1]);
            if ("validate".equals(args[0])
                    || "valid".equals(args[0])
                    || "val".equals(args[0])
                    || "check".equals(args[0])) {
                List<String> options = eventIds();
                options.add("all");
                return filter(options, args[1]);
            }
            if ("info".equals(args[0])) {
                List<String> options = eventIds();
                options.add("rift");
                options.add("arena");
                return filter(options, args[1]);
            }
            if ("start".equals(args[0])
                    || "startnow".equals(args[0])
                    || "stop".equals(args[0])
                    || "stopnow".equals(args[0])) {
                return filter(eventIds(), args[1]);
            }
            if ("stats".equals(args[0])) {
                List<String> options = onlinePlayerNames();
                options.add("export");
                options.add("reset");
                return filter(options, args[1]);
            }
        }
        if (args.length == 3 && "stats".equals(args[0])) {
            if ("reset".equalsIgnoreCase(args[1])) return filter(onlinePlayerNames(), args[2]);
            return filter(eventIds(), args[2]);
        }
        if (args.length == 4 && "stats".equals(args[0]) && "reset".equalsIgnoreCase(args[1])) {
            return filter(eventIds(), args[3]);
        }
        if (args.length == 3 && "event".equals(args[0])) {
            return filter(
                    Arrays.asList(
                            "info", "enable", "disable", "set", "objective", "reward", "validate"),
                    args[2]);
        }
        if (args.length == 4 && "event".equals(args[0]) && "set".equals(args[2])) {
            return filter(
                    Arrays.asList(
                            "display-name",
                            "description",
                            "type",
                            "arena",
                            "duration",
                            "interval",
                            "random-interval-min-seconds",
                            "random-interval-max-seconds",
                            "min-players",
                            "max-players",
                            "exit-required",
                            "schedule",
                            "schedule-time",
                            "schedule-day",
                            "finish",
                            "winner",
                            "finish-mode",
                            "winner-mode",
                            "winner-count",
                            "min-score-to-win",
                            "reward-money",
                            "reward-xp",
                            "rewards.cooldown-seconds",
                            "rewards.every-completions",
                            "pvp.kill-score",
                            "pvp.death-penalty",
                            "control.score-per-second",
                            "control.max-scoring-players",
                            "control.contested-stops-scoring",
                            "resource.default-block-score",
                            "resource.default-item-score",
                            "artifact.material",
                            "artifact.name",
                            "artifact.target"),
                    args[3]);
        }
        if (args.length == 5
                && "event".equals(args[0])
                && "set".equals(args[2])
                && ("finish".equals(args[3]) || "finish-mode".equals(args[3]))) {
            return filter(Arrays.asList("objective", "timer"), args[4]);
        }
        if (args.length == 5
                && "event".equals(args[0])
                && "set".equals(args[2])
                && ("winner".equals(args[3]) || "winner-mode".equals(args[3]))) {
            return filter(Arrays.asList("completers", "top"), args[4]);
        }
        if (args.length == 4
                && "event".equals(args[0])
                && ("objective".equals(args[2])
                        || "objectives".equals(args[2])
                        || "obj".equals(args[2]))) {
            return filter(Arrays.asList("list", "add", "remove", "clear"), args[3]);
        }
        if (args.length == 5
                && "event".equals(args[0])
                && ("objective".equals(args[2])
                        || "objectives".equals(args[2])
                        || "obj".equals(args[2]))
                && "add".equals(args[3])) {
            return filter(
                    Arrays.asList(
                            "KILL_MOBS",
                            "KILL_BOSS",
                            "KILL_ELITE",
                            "SCORE_POINTS",
                            "SURVIVE_TIME",
                            "CLEAR_WAVES",
                            "REACH_WAVE",
                            "NO_DEATH",
                            "KILL_STREAK",
                            "MINE_BLOCK",
                            "COLLECT_ITEM",
                            "COLLECT_FROM_CHEST",
                            "USE_PORTAL",
                            "TRAVEL_DISTANCE",
                            "DEAL_DAMAGE",
                            "TAKE_DAMAGE",
                            "CUSTOM"),
                    args[4]);
        }
        if (args.length == 4
                && "event".equals(args[0])
                && ("reward".equals(args[2]) || "rewards".equals(args[2]))) {
            return filter(Arrays.asList("info", "participation", "top"), args[3]);
        }
        if (args.length == 5
                && "event".equals(args[0])
                && ("reward".equals(args[2]) || "rewards".equals(args[2]))
                && ("participation".equals(args[3]) || "part".equals(args[3]))) {
            return filter(Arrays.asList("money", "xp", "command", "clear"), args[4]);
        }
        if (args.length == 6
                && "event".equals(args[0])
                && ("reward".equals(args[2]) || "rewards".equals(args[2]))
                && "top".equals(args[3])) {
            return filter(Arrays.asList("money", "xp", "command", "clear"), args[5]);
        }
        if (args.length == 3 && isArenaKeyword(args[0])) {
            return filter(
                    Arrays.asList(
                            "info",
                            "enable",
                            "disable",
                            "set",
                            "clear",
                            "loot",
                            "control",
                            "mob",
                            "spawn",
                            "validate"),
                    args[2]);
        }
        if (args.length == 4 && isArenaKeyword(args[0]) && "set".equals(args[2])) {
            return filter(
                    Arrays.asList(
                            "max-mobs",
                            "scale",
                            "spawn.interval",
                            "spawn.initial",
                            "spawn.initial-min",
                            "spawn.initial-max",
                            "spawn.cycle",
                            "spawn.cycle-min",
                            "spawn.cycle-max",
                            "boss.count",
                            "boss.spawn-on-start",
                            "boss.minions.initial",
                            "boss.minions.initial-min",
                            "boss.minions.initial-max",
                            "boss.minions.cycle",
                            "boss.minions.cycle-min",
                            "boss.minions.cycle-max",
                            "loot",
                            "modifiers.mode",
                            "modifiers.fixed",
                            "modifiers.random.allowed",
                            "modifiers.random.min-count",
                            "modifiers.random.max-count",
                            "modifiers.random.chance"),
                    args[3]);
        }
        if (args.length == 5
                && isArenaKeyword(args[0])
                && "set".equals(args[2])
                && "loot".equals(args[3])) {
            return filter(Arrays.asList("static", "dynamic"), args[4]);
        }
        if (args.length == 4 && isArenaKeyword(args[0]) && "clear".equals(args[2])) {
            return filter(Arrays.asList("mobs", "spawns", "loot"), args[3]);
        }
        if (args.length == 4 && isArenaKeyword(args[0]) && "loot".equals(args[2])) {
            return filter(Arrays.asList("random", "boss", "test"), args[3]);
        }
        if (args.length == 4 && isArenaKeyword(args[0]) && "control".equals(args[2])) {
            return filter(Arrays.asList("add", "remove", "list", "clear"), args[3]);
        }
        if (args.length == 4
                && isArenaKeyword(args[0])
                && ("mob".equals(args[2]) || "mobs".equals(args[2]))) {
            return filter(Arrays.asList("list", "add", "remove", "clear"), args[3]);
        }
        if (args.length == 5
                && isArenaKeyword(args[0])
                && ("mob".equals(args[2]) || "mobs".equals(args[2]))
                && "add".equals(args[3])) {
            return filter(
                    Arrays.asList("ZOMBIE", "SKELETON", "IRON_GOLEM", "void_boss.yml"), args[4]);
        }
        if (args.length == 6
                && isArenaKeyword(args[0])
                && ("mob".equals(args[2]) || "mobs".equals(args[2]))
                && "add".equals(args[3])) {
            return filter(Arrays.asList("VANILLA", "ELITEMOBS", "MYTHICMOBS"), args[5]);
        }
        if (args.length == 5
                && isArenaKeyword(args[0])
                && ("mob".equals(args[2]) || "mobs".equals(args[2]))
                && ("remove".equals(args[3])
                        || "delete".equals(args[3])
                        || "del".equals(args[3]))) {
            return filter(arenaMobIds(args[1]), args[4]);
        }
        if (args.length == 4
                && isArenaKeyword(args[0])
                && ("spawn".equals(args[2]) || "spawns".equals(args[2]))) {
            return filter(Arrays.asList("list", "add", "remove", "clear"), args[3]);
        }
        if (args.length == 5
                && isArenaKeyword(args[0])
                && ("spawn".equals(args[2]) || "spawns".equals(args[2]))
                && ("add".equals(args[3])
                        || "list".equals(args[3])
                        || "clear".equals(args[3])
                        || "remove".equals(args[3]))) {
            return filter(arenaMobIds(args[1]), args[4]);
        }
        if (args.length == 6
                && isArenaKeyword(args[0])
                && ("spawn".equals(args[2]) || "spawns".equals(args[2]))
                && ("remove".equals(args[3])
                        || "delete".equals(args[3])
                        || "del".equals(args[3]))) {
            return filter(arenaSpawnIds(args[1], args[4]), args[5]);
        }
        if (args.length == 5
                && isArenaKeyword(args[0])
                && "control".equals(args[2])
                && ("remove".equals(args[3])
                        || "delete".equals(args[3])
                        || "del".equals(args[3]))) {
            return filter(controlPointIds(args[1]), args[4]);
        }
        if (args.length == 5
                && isArenaKeyword(args[0])
                && "loot".equals(args[2])
                && ("random".equals(args[3]) || "boss".equals(args[3]))) {
            return filter(Arrays.asList("list", "add", "remove", "clear", "rolls"), args[4]);
        }
        if (args.length == 6
                && isArenaKeyword(args[0])
                && "loot".equals(args[2])
                && ("random".equals(args[3]) || "boss".equals(args[3]))
                && "add".equals(args[4])) {
            return filter(
                    Arrays.asList(
                            "DIAMOND", "EMERALD", "GOLD_INGOT", "NETHER_STAR", "GOLDEN_APPLE"),
                    args[5]);
        }
        if (args.length == 5
                && isArenaKeyword(args[0])
                && "set".equals(args[2])
                && "modifiers.mode".equals(args[3])) {
            return filter(Arrays.asList("INHERIT", "DISABLED", "FIXED", "RANDOM"), args[4]);
        }
        if (args.length == 3 && "setup".equals(args[0])) {
            if ("portal".equals(args[1])) return filter(eventIds(), args[2]);
            if ("event".equals(args[1]) || isArenaKeyword(args[1])) return Collections.emptyList();
        }
        if (args.length == 4 && "setup".equals(args[0]) && isArenaKeyword(args[1])) {
            return filter(
                    Arrays.asList(
                            "COMBAT",
                            "WAVE_SURVIVAL",
                            "BOSS_FIGHT",
                            "RESOURCE_RACE",
                            "PVP_ARENA",
                            "TIMED_CHALLENGE",
                            "CAPTURE_POINT",
                            "ESCORT",
                            "KING_OF_THE_HILL",
                            "LOOT_HUNT",
                            "BOSS_RUSH",
                            "DUNGEON_RUN",
                            "EXTRACTION",
                            "CUSTOM"),
                    args[3]);
        }
        if (args.length == 3
                && "info".equals(args[0])
                && ("zone".equals(args[1]) || isArenaKeyword(args[1]))) {
            List<String> ids = new ArrayList<String>();
            for (ArenaDefinition zone : plugin.getArenaManager().getArenas()) ids.add(zone.getId());
            return filter(ids, args[2]);
        }
        return Collections.emptyList();
    }

    private List<String> filter(List<String> options, String prefix) {
        List<String> r = new ArrayList<String>();
        for (String s : options) if (s.toLowerCase().startsWith(prefix.toLowerCase())) r.add(s);
        return r;
    }

    private List<String> eventIds() {
        List<String> ids = new ArrayList<String>();
        for (me.reil.voidrift.event.EventDefinition def :
                plugin.getEventManager().getDefinitions()) {
            ids.add(def.getId());
        }
        return ids;
    }

    private List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<String>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            names.add(player.getName());
        }
        return names;
    }

    private List<String> arenaIds() {
        List<String> ids = new ArrayList<String>();
        for (ArenaDefinition zone : plugin.getArenaManager().getArenas()) {
            ids.add(zone.getId());
        }
        return ids;
    }

    private List<String> controlPointIds(String arenaId) {
        List<String> ids = new ArrayList<String>();
        ArenaDefinition arena = plugin.getArenaManager().getArena(arenaId);
        if (arena == null) return ids;
        for (ArenaDefinition.ControlPoint point : arena.getControlPoints()) {
            if (point != null) ids.add(point.getName());
        }
        return ids;
    }

    private List<String> arenaMobIds(String arenaId) {
        List<String> ids = new ArrayList<String>();
        ArenaDefinition arena = plugin.getArenaManager().getArena(arenaId);
        if (arena == null) return ids;
        for (ArenaDefinition.MobPool mob : arena.getMobPools()) {
            if (mob != null && mob.getMobId() != null && !ids.contains(mob.getMobId())) {
                ids.add(mob.getMobId());
            }
        }
        return ids;
    }

    private List<String> arenaSpawnIds(String arenaId, String mobId) {
        List<String> ids = new ArrayList<String>();
        ArenaDefinition arena = plugin.getArenaManager().getArena(arenaId);
        if (arena == null || mobId == null) return ids;
        List<ArenaDefinition.SpawnPoint> points =
                arena.getMobSpawnPoints().get(mobId.toLowerCase(java.util.Locale.ROOT));
        if (points == null) points = arena.getMobSpawnPoints().get(mobId);
        if (points == null) return ids;
        int index = 1;
        for (ArenaDefinition.SpawnPoint point : points) {
            ids.add(String.valueOf(index));
            if (point != null && point.getName() != null) ids.add(point.getName());
            index++;
        }
        return ids;
    }

    private String msg(String key) {
        return plugin.getLang().msg(key);
    }

    private String riftCmd(String arenaId) {
        return "/riftadmin rift " + arenaId;
    }

    private boolean isArenaKeyword(String value) {
        if (value == null) return false;
        String key = value.trim().toLowerCase(java.util.Locale.ROOT);
        return "arena".equals(key)
                || "rift".equals(key)
                || "разлом".equals(key)
                || "разломы".equals(key);
    }

    private String msg(String key, Map<String, String> vars) {
        return plugin.getLang().msg(key, vars);
    }

    private Map<String, String> vars(String k1, String v1) {
        Map<String, String> vars = new HashMap<String, String>();
        vars.put(k1, v1);
        return vars;
    }

    private Map<String, String> vars(String k1, String v1, String k2, String v2) {
        Map<String, String> vars = new HashMap<String, String>();
        vars.put(k1, v1);
        vars.put(k2, v2);
        return vars;
    }
}
