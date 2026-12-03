package me.reil.voidrift.command;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

import java.util.*;

public final class AdminHelp {
    private AdminHelp() {}

    public static final List<String> MAIN =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "menu", "create", "edit", "list", "start", "stop", "check", "help"));
    public static final List<String> ADVANCED =
            Collections.unmodifiableList(
                    Arrays.asList(
                            "editor",
                            "import",
                            "draft",
                            "setup",
                            "event",
                            "rift",
                            "startnow",
                            "stopnow",
                            "reload",
                            "info",
                            "doctor",
                            "missions",
                            "stats",
                            "progress",
                            "preview"));

    public static void send(CommandSender sender) {
        sender.sendMessage(ChatColor.GOLD + "VoidRift • Администрирование");
        sender.sendMessage(
                ChatColor.YELLOW + "/riftadmin" + ChatColor.GRAY + " — меню и пошаговая настройка");
        sender.sendMessage(
                ChatColor.YELLOW
                        + "/riftadmin create"
                        + ChatColor.GRAY
                        + " — создать событие в мастере");
        sender.sendMessage(
                ChatColor.YELLOW
                        + "/riftadmin edit <id>"
                        + ChatColor.GRAY
                        + " — настроить существующее");
        sender.sendMessage(
                ChatColor.YELLOW
                        + "/riftadmin start|stop <id>"
                        + ChatColor.GRAY
                        + " — запустить или завершить");
        sender.sendMessage(
                ChatColor.YELLOW
                        + "/riftadmin check <id>"
                        + ChatColor.GRAY
                        + " — проверить настройки");
        sender.sendMessage(ChatColor.DARK_GRAY + "Служебные команды: /riftadmin advanced");
    }

    public static void advanced(CommandSender sender) {
        sender.sendMessage(ChatColor.GOLD + "VoidRift • Служебные команды");
        sender.sendMessage(ChatColor.GRAY + "Пакеты и сайт: editor, import, draft");
        sender.sendMessage(ChatColor.GRAY + "Ручная настройка: event, rift, setup");
        sender.sendMessage(
                ChatColor.GRAY + "Диагностика: doctor, info, stats; модель сундука: preview");
        sender.sendMessage(
                ChatColor.GRAY + "Перечитать файлы: reload; внешний сигнал цели: progress");
        sender.sendMessage(
                ChatColor.DARK_GRAY
                        + "После /riftadmin advanced нажми Tab. Обычная настройка: /riftadmin");
    }
}
