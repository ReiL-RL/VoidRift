package me.reil.voidrift.wizard;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.EventType;
import me.reil.voidrift.objective.ObjectiveType;
import me.reil.voidrift.arena.ArenaDefinition;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Simple chat wizard for creating event definitions without editing events.yml.
 */
public final class EventWizard {

    private static final int STEP_NAME = 1;
    private static final int STEP_DESCRIPTION = 2;
    private static final int STEP_TYPE = 3;
    private static final int STEP_ARENA = 4;
    private static final int STEP_TYPE_SETTINGS = 5;
    private static final int STEP_DURATION = 6;
    private static final int STEP_SCHEDULE_MODE = 7;
    private static final int STEP_INTERVAL = 8;
    private static final int STEP_RANDOM_MIN = 9;
    private static final int STEP_RANDOM_MAX = 10;
    private static final int STEP_SCHEDULE_DAY = 11;
    private static final int STEP_SCHEDULE_TIME = 12;
    private static final int STEP_MIN_PLAYERS = 13;
    private static final int STEP_MAX_PLAYERS = 14;
    private static final int STEP_REWARD_MONEY = 15;
    private static final int STEP_REWARD_ISLAND_XP = 16;
    private static final int STEP_EXIT_REQUIRED = 17;
    private static final int STEP_EXIT_OPEN_ON_COMPLETE = 18;
    private static final int STEP_CONFIRM = 19;

    private final VoidRiftPlugin plugin;
    private final Map<UUID, EventWizardSession> sessions = new LinkedHashMap<UUID, EventWizardSession>();

    public EventWizard(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    public void start(Player player, String eventId) {
        if (eventId == null || !eventId.matches("[a-zA-Z0-9_-]+")) {
            player.sendMessage(msg("messages.event-wizard.invalid-id"));
            return;
        }

        EventWizardSession session = new EventWizardSession(eventId.toLowerCase());
        sessions.put(player.getUniqueId(), session);

        Map<String, String> vars = new HashMap<String, String>();
        vars.put("id", session.eventId);

        player.sendMessage("");
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.title", vars));
        player.sendMessage(msg("messages.event-wizard.commands"));
        prompt(player, session);
    }

    public boolean handleChat(Player player, String message) {
        EventWizardSession session = sessions.get(player.getUniqueId());
        if (session == null) return false;

        String msg = message.trim();
        if (msg.isEmpty()) {
            prompt(player, session);
            return true;
        }

        if (isCancel(msg)) {
            cancel(player);
            return true;
        }
        if (isBack(msg)) {
            if (!session.history.isEmpty()) {
                session.step = session.history.remove(session.history.size() - 1);
                session.lastPrompt = session.step;
                player.sendMessage(msg("messages.event-wizard.back"));
            } else {
                player.sendMessage(msg("messages.event-wizard.back-first"));
            }
            prompt(player, session);
            return true;
        }
        if (isList(msg)) {
            showList(player, session);
            return true;
        }

        switch (session.step) {
            case STEP_NAME:
                session.displayName = msg;
                ok(player, "Имя", ChatColor.translateAlternateColorCodes('&', msg));
                next(player, session);
                break;
            case STEP_DESCRIPTION:
                if (isDefault(msg) || isSkip(msg) || "-".equals(msg)) {
                    session.description = "";
                    ok(player, "Описание", "пусто");
                } else {
                    session.description = msg;
                    ok(player, "Описание", msg);
                }
                next(player, session);
                break;
            case STEP_TYPE:
                EventType type = parseType(msg);
                if (type == null) {
                    player.sendMessage(msg("messages.event-wizard.type-error"));
                    showTypes(player);
                    return true;
                }
                session.type = type;
                applyDefaults(session);
                ok(player, "Тип", friendlyType(type));
                next(player, session);
                break;
            case STEP_ARENA:
                if (isDefault(msg) || isSkip(msg) || "none".equalsIgnoreCase(msg) || "-".equals(msg)) {
                    if (session.type == EventType.ISLAND_WAR) {
                        session.arenaId = "";
                        ok(player, "Разлом", "не нужен для войны островов");
                    } else {
                        ArenaDefinition first = firstArena();
                        if (first == null) {
                            player.sendMessage(msg("messages.event-wizard.no-arenas-create"));
                            return true;
                        }
                        session.arenaId = first.getId();
                        ok(player, "Разлом", session.arenaId);
                    }
                    next(player, session);
                    return true;
                }

                ArenaDefinition zone = parseArena(msg);
                if (zone == null) {
                    player.sendMessage(msg("messages.event-wizard.arena-not-found"));
                    showArenas(player, session);
                    return true;
                }
                session.arenaId = zone.getId();
                ok(player, "Разлом", session.arenaId);
                next(player, session);
                break;
            case STEP_TYPE_SETTINGS:
                if (!applyTypeSettings(player, session, msg)) return true;
                next(player, session);
                break;
            case STEP_DURATION:
                Integer duration = parseInt(player, msg, session.durationSeconds, 10, "длительность");
                if (duration == null) return true;
                session.durationSeconds = duration.intValue();
                ok(player, "Длительность", session.durationSeconds + "с");
                next(player, session);
                break;
            case STEP_SCHEDULE_MODE:
                if ("1".equals(msg) || "interval".equalsIgnoreCase(msg) || "интервал".equalsIgnoreCase(msg)) {
                    session.schedule = "INTERVAL";
                    ok(player, "Запуск", "каждый промежуток времени");
                    session.step = STEP_INTERVAL;
                    prompt(player, session);
                } else if ("2".equals(msg) || "random".equalsIgnoreCase(msg) || "рандом".equalsIgnoreCase(msg)) {
                    session.schedule = "RANDOM_INTERVAL";
                    ok(player, "Запуск", "случайный промежуток времени");
                    session.step = STEP_RANDOM_MIN;
                    prompt(player, session);
                } else if ("3".equals(msg) || "daily".equalsIgnoreCase(msg) || "каждый день".equalsIgnoreCase(msg)) {
                    session.schedule = "DAILY";
                    ok(player, "Запуск", "каждый день в своё время");
                    session.step = STEP_SCHEDULE_TIME;
                    prompt(player, session);
                } else if ("4".equals(msg) || "weekly".equalsIgnoreCase(msg) || "неделя".equalsIgnoreCase(msg)) {
                    session.schedule = "WEEKLY";
                    ok(player, "Запуск", "раз в неделю");
                    session.step = STEP_SCHEDULE_DAY;
                    prompt(player, session);
                } else if ("5".equals(msg) || "manual".equalsIgnoreCase(msg) || "ручной".equalsIgnoreCase(msg)) {
                    session.schedule = "MANUAL";
                    ok(player, "Запуск", "только вручную командой");
                    session.step = STEP_MIN_PLAYERS;
                    prompt(player, session);
                } else {
                    player.sendMessage(msg("messages.event-wizard.schedule-error"));
                    showScheduleModes(player);
                }
                break;
            case STEP_INTERVAL:
                Integer interval = parseInt(player, msg, session.intervalSeconds, 30, "интервал");
                if (interval == null) return true;
                session.intervalSeconds = interval.intValue();
                session.randomIntervalMinSeconds = interval.intValue();
                session.randomIntervalMaxSeconds = interval.intValue();
                ok(player, "Интервал", session.intervalSeconds + "с");
                session.step = STEP_MIN_PLAYERS;
                prompt(player, session);
                break;
            case STEP_RANDOM_MIN:
                Integer randomMin = parseInt(player, msg, session.randomIntervalMinSeconds, 30, "минимальный случайный интервал");
                if (randomMin == null) return true;
                session.randomIntervalMinSeconds = randomMin.intValue();
                ok(player, "Мин. случайный интервал", session.randomIntervalMinSeconds + "с");
                session.step = STEP_RANDOM_MAX;
                prompt(player, session);
                break;
            case STEP_RANDOM_MAX:
                Integer randomMax = parseInt(player, msg, session.randomIntervalMaxSeconds, session.randomIntervalMinSeconds, "максимальный случайный интервал");
                if (randomMax == null) return true;
                session.randomIntervalMaxSeconds = randomMax.intValue();
                session.intervalSeconds = session.randomIntervalMinSeconds;
                ok(player, "Макс. случайный интервал", session.randomIntervalMaxSeconds + "с");
                session.step = STEP_MIN_PLAYERS;
                prompt(player, session);
                break;
            case STEP_SCHEDULE_DAY:
                String day = parseScheduleDay(msg);
                if (day == null) {
                    player.sendMessage(msg("messages.event-wizard.schedule-day-error"));
                    return true;
                }
                session.scheduleDay = day;
                ok(player, "День недели", day);
                session.step = STEP_SCHEDULE_TIME;
                prompt(player, session);
                break;
            case STEP_SCHEDULE_TIME:
                if (!isValidTime(msg)) {
                    player.sendMessage(msg("messages.event-wizard.schedule-time-error"));
                    return true;
                }
                session.scheduleTime = msg;
                ok(player, "Время запуска", session.scheduleTime);
                session.step = STEP_MIN_PLAYERS;
                prompt(player, session);
                break;
            case STEP_MIN_PLAYERS:
                Integer minPlayers = parseInt(player, msg, session.minPlayers, 1, "минимум игроков");
                if (minPlayers == null) return true;
                session.minPlayers = minPlayers.intValue();
                ok(player, "Мин. игроков", String.valueOf(session.minPlayers));
                next(player, session);
                break;
            case STEP_MAX_PLAYERS:
                Integer maxPlayers = parseInt(player, msg, session.maxPlayers, Math.max(1, session.minPlayers), "максимум игроков");
                if (maxPlayers == null) return true;
                if (maxPlayers.intValue() < session.minPlayers) {
                    player.sendMessage(msg("messages.event-wizard.max-less-min"));
                    return true;
                }
                session.maxPlayers = maxPlayers.intValue();
                ok(player, "Макс. игроков", String.valueOf(session.maxPlayers));
                next(player, session);
                break;
            case STEP_REWARD_MONEY:
                Double money = parseDouble(player, msg, session.rewardMoney, 0.0, "денежную награду");
                if (money == null) return true;
                session.rewardMoney = money.doubleValue();
                ok(player, "Деньги", String.valueOf(session.rewardMoney));
                next(player, session);
                break;
            case STEP_REWARD_ISLAND_XP:
                Integer xp = parseInt(player, msg, session.rewardIslandXp, 0, "XP острова");
                if (xp == null) return true;
                session.rewardIslandXp = xp.intValue();
                ok(player, "XP острова", String.valueOf(session.rewardIslandXp));
                next(player, session);
                break;
            case STEP_EXIT_REQUIRED:
                if (isYes(msg)) {
                    session.exitRequired = true;
                    ok(player, "Портал выхода", "обязателен");
                    next(player, session);
                } else if (isNo(msg)) {
                    if (requiresExitPortal(session)) {
                        player.sendMessage(color("&cДля этого типа нужны выходные врата, иначе цель нельзя будет выполнить."));
                        player.sendMessage(color("&7Оставляю портал выхода обязательным. Напиши &ayes&7, чтобы продолжить."));
                        return true;
                    }
                    session.exitRequired = false;
                    session.exitOpensOnComplete = false;
                    ok(player, "Портал выхода", "не нужен (hard-разлом)");
                    session.step = STEP_CONFIRM;
                    prompt(player, session);
                } else {
                    player.sendMessage(msg("messages.event-wizard.exit-required-error"));
                }
                break;
            case STEP_EXIT_OPEN_ON_COMPLETE:
                if (isYes(msg)) {
                    session.exitOpensOnComplete = true;
                    ok(player, "Выход после цели", "да, выход откроется только после выполнения задачи");
                    next(player, session);
                } else if (isNo(msg)) {
                    session.exitOpensOnComplete = false;
                    ok(player, "Выход после цели", "нет, выход доступен сразу");
                    next(player, session);
                } else {
                    player.sendMessage(msg("messages.event-wizard.exit-open-error"));
                }
                break;
            case STEP_CONFIRM:
                if (isYes(msg)) {
                    finishWizard(player, session);
                } else if (isNo(msg)) {
                    player.sendMessage(msg("messages.event-wizard.confirm-reset"));
                    session.step = STEP_NAME;
                    prompt(player, session);
                } else {
                    player.sendMessage(msg("messages.event-wizard.confirm-error"));
                }
                break;
            default:
                sessions.remove(player.getUniqueId());
                break;
        }
        return true;
    }

    public boolean isInWizard(UUID playerId) {
        return sessions.containsKey(playerId);
    }

    public void cancel(Player player) {
        sessions.remove(player.getUniqueId());
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.cancelled"));
    }

    private void next(Player player, EventWizardSession session) {
        session.step++;
        prompt(player, session);
    }

    private void prompt(Player player, EventWizardSession session) {
        if (session.step == STEP_REWARD_ISLAND_XP) {
            session.rewardIslandXp = 0;
            session.step = STEP_EXIT_REQUIRED;
        }
        if (session.type == EventType.ISLAND_WAR) {
            if (session.step == STEP_ARENA) session.step = STEP_TYPE_SETTINGS;
            if (session.step >= STEP_REWARD_MONEY && session.step < STEP_CONFIRM) {
                session.exitRequired = false;
                session.exitOpensOnComplete = false;
                session.rewardMoney = 0;
                session.rewardIslandXp = 0;
                session.step = STEP_CONFIRM;
            }
        }
        if (session.lastPrompt != session.step) {
            if (session.lastPrompt > 0) session.history.add(session.lastPrompt);
            session.lastPrompt = session.step;
        }
        player.sendMessage("");
        player.sendMessage(color("&7Назад — предыдущий показанный шаг; отмена — выйти из мастера. Введённые настройки сохраняются при возврате назад."));
        switch (session.step) {
            case STEP_NAME:
                player.sendMessage(plugin.getLang().msg("messages.event-wizard.step1"));
                player.sendMessage(plugin.getLang().msg("messages.event-wizard.step1-hint"));
                break;
            case STEP_DESCRIPTION:
                player.sendMessage(msg("messages.event-wizard.step2"));
                player.sendMessage(msg("messages.event-wizard.step2-hint"));
                break;
            case STEP_TYPE:
                player.sendMessage(msg("messages.event-wizard.step3"));
                player.sendMessage(msg("messages.event-wizard.step3-hint"));
                showTypes(player);
                break;
            case STEP_ARENA:
                player.sendMessage(msg("messages.event-wizard.step4"));
                if (session.type == EventType.ISLAND_WAR) {
                    player.sendMessage(msg("messages.event-wizard.step4-island-war"));
                }
                showArenas(player, session);
                break;
            case STEP_TYPE_SETTINGS:
                showTypeSettingsPrompt(player, session);
                break;
            case STEP_DURATION:
                player.sendMessage(msg("messages.event-wizard.step5"));
                player.sendMessage(msg("messages.event-wizard.default-hint", vars("value", String.valueOf(session.durationSeconds))));
                break;
            case STEP_SCHEDULE_MODE:
                player.sendMessage(msg("messages.event-wizard.step6"));
                showScheduleModes(player);
                break;
            case STEP_INTERVAL:
                player.sendMessage(msg("messages.event-wizard.step6-interval"));
                player.sendMessage(msg("messages.event-wizard.interval-hint", vars("value", String.valueOf(session.intervalSeconds))));
                break;
            case STEP_RANDOM_MIN:
                player.sendMessage(msg("messages.event-wizard.step6-random-min"));
                player.sendMessage(msg("messages.event-wizard.random-min-hint", vars("value", String.valueOf(session.randomIntervalMinSeconds))));
                break;
            case STEP_RANDOM_MAX:
                player.sendMessage(msg("messages.event-wizard.step6-random-max"));
                player.sendMessage(msg("messages.event-wizard.random-max-hint", vars("value", String.valueOf(session.randomIntervalMaxSeconds))));
                break;
            case STEP_SCHEDULE_DAY:
                player.sendMessage(msg("messages.event-wizard.step6-weekly-day"));
                break;
            case STEP_SCHEDULE_TIME:
                player.sendMessage(msg("messages.event-wizard.step6-time"));
                player.sendMessage(msg("messages.event-wizard.schedule-time-hint"));
                break;
            case STEP_MIN_PLAYERS:
                player.sendMessage(msg("messages.event-wizard.step7"));
                player.sendMessage(msg("messages.event-wizard.default-hint", vars("value", String.valueOf(session.minPlayers))));
                break;
            case STEP_MAX_PLAYERS:
                player.sendMessage(msg("messages.event-wizard.step8"));
                player.sendMessage(msg("messages.event-wizard.default-hint", vars("value", String.valueOf(session.maxPlayers))));
                break;
            case STEP_REWARD_MONEY:
                player.sendMessage(msg("messages.event-wizard.step9"));
                player.sendMessage(msg("messages.event-wizard.money-hint", vars("value", String.valueOf(session.rewardMoney))));
                break;
            case STEP_REWARD_ISLAND_XP:
                player.sendMessage(msg("messages.event-wizard.step10"));
                player.sendMessage(msg("messages.event-wizard.xp-hint", vars("value", String.valueOf(session.rewardIslandXp))));
                break;
            case STEP_EXIT_REQUIRED:
                player.sendMessage(msg("messages.event-wizard.step12-exit"));
                player.sendMessage(msg("messages.event-wizard.exit-required-hint"));
                break;
            case STEP_EXIT_OPEN_ON_COMPLETE:
                player.sendMessage(msg("messages.event-wizard.step12b-exit-open"));
                player.sendMessage(msg("messages.event-wizard.exit-open-hint"));
                break;
            case STEP_CONFIRM:
                showSummary(player, session);
                player.sendMessage(msg("messages.event-wizard.step13"));
                break;
            default:
                break;
        }
    }

    private void showList(Player player, EventWizardSession session) {
        if (session.step == STEP_TYPE) {
            showTypes(player);
        } else if (session.step == STEP_ARENA) {
            showArenas(player, session);
        } else {
            prompt(player, session);
        }
    }

    private void showTypes(Player player) {
        for (int i = 1; i <= 14; i++) {
            player.sendMessage(msg("messages.event-wizard.type-" + i));
        }
    }

    private void showScheduleModes(Player player) {
        player.sendMessage(msg("messages.event-wizard.schedule-1"));
        player.sendMessage(msg("messages.event-wizard.schedule-2"));
        player.sendMessage(msg("messages.event-wizard.schedule-3"));
        player.sendMessage(msg("messages.event-wizard.schedule-4"));
        player.sendMessage(msg("messages.event-wizard.schedule-5"));
    }

    private void showTypeSettingsPrompt(Player player, EventWizardSession session) {
        player.sendMessage(msg("messages.event-wizard.step4b"));
        player.sendMessage(msg("messages.event-wizard.step4b-hint"));
        switch (session.type) {
            case WAVE_SURVIVAL:
                player.sendMessage(color("&7Что настраиваем: цель волн. Мобы берутся из разлома."));
                player.sendMessage(color("&7Режимы: &fclear&7 = зачистить N волн, &freach&7 = дойти до N волны, &fsurvive&7 = выжить N секунд."));
                player.sendMessage(color("&7Формат: &fрежим число&7. Сейчас: &e" + session.typeMode + " " + session.waveTarget));
                player.sendMessage(color("&8Примеры: &fclear 5&8, &freach 10&8, &fsurvive 300"));
                break;
            case BOSS_FIGHT:
                player.sendMessage(color("&7Что настраиваем: условие победы по боссу. Босс должен быть добавлен в разломе как boss=yes."));
                player.sendMessage(color("&7Режимы: &fkill&7 = убить, &fspeed&7 = убить за время, &flast_hit&7 = добить, &fdamage&7 = нанести урон."));
                player.sendMessage(color("&8Примеры: &fkill 1&8, &fspeed 1 120&8, &flast_hit&8, &fdamage 1 5000"));
                break;
            case BOSS_RUSH:
                player.sendMessage(color("&7Что настраиваем: сколько боссов нужно пройти. В разломе добавь несколько boss=yes мобов."));
                player.sendMessage(color("&7Режимы: &fkill&7 = убить всех, &fno_death&7 = пройти без смерти, &fspeed&7 = пройти за время."));
                player.sendMessage(color("&7Если написать &fdefault&7, мастер попробует взять число боссов из разлома."));
                player.sendMessage(color("&8Примеры: &fkill 3&8, &fno_death 3&8, &fspeed 3 420"));
                break;
            case RESOURCE_RACE:
                player.sendMessage(color("&7Что настраиваем: как игроки получают результат в гонке ресурсов."));
                player.sendMessage(color("&7Режимы: &fscore&7 = набрать очки, &fmine&7 = сломать блоки, &fitem&7 = собрать предметы."));
                player.sendMessage(color("&8Примеры: &fscore 100 1&8, &fmine DIAMOND_ORE 20&8, &fitem DIAMOND 16"));
                break;
            case PVP_ARENA:
                player.sendMessage(color("&7Что настраиваем: PvP-результат. Мобы для этого типа не обязательны."));
                player.sendMessage(color("&7Режимы: &fscore&7 = набрать очки, &ftop&7 = победители по топу, &fstreak&7 = серия убийств."));
                player.sendMessage(color("&8Примеры: &fscore 10 1 0&8, &ftop 1 0&8, &fstreak 5"));
                break;
            case TIMED_CHALLENGE:
                player.sendMessage(color("&7Что настраиваем: задание с таймером. Можно сделать не только 'продержаться'."));
                player.sendMessage(color("&7Режимы: &fsurvive&7 = выжить, &fno_death&7 = без смерти, &fkills&7 = убийства, &fmine&7 = добыча, &ftravel&7 = дистанция, &fdamage&7 = урон, &ftank&7 = получить урон."));
                player.sendMessage(color("&8Примеры: &fsurvive 180&8, &fno_death 180&8, &fkills 30 180 ZOMBIE"));
                player.sendMessage(color("&8Ещё: &fmine STONE 64 180&8, &ftravel 500 180&8, &fdamage 5000 180&8, &ftank 200 180"));
                break;
            case CAPTURE_POINT:
            case KING_OF_THE_HILL:
                player.sendMessage(color("&7Что настраиваем: удержание точки. Точка и радиус задаются в мастере разлома."));
                player.sendMessage(color("&7Режимы: &fscore&7 = набрать очки, &fno_death&7 = удержать без смерти, &ftop&7 = победители по топу."));
                player.sendMessage(color("&7Формат: &fрежим цель_очков [очки_в_сек] [сколько_игроков_получают_очки]"));
                player.sendMessage(color("&8Примеры: &fscore 120 1 3&8, &fno_death 120 1 3&8, &ftop 150 1 1"));
                break;
            case LOOT_HUNT:
                player.sendMessage(color("&7Что настраиваем: поиск лута. Сундуки настраиваются в разломе."));
                player.sendMessage(color("&7Режимы: &fchest&7 = открыть/собрать сундуки VoidRift, &fitem&7 = собрать конкретный предмет."));
                player.sendMessage(color("&8Примеры: &fchest 5&8, &fchest 3 DIAMOND&8, &fitem EMERALD 10"));
                break;
            case DUNGEON_RUN:
                player.sendMessage(color("&7Что настраиваем: прохождение данжа. Разлом задаёт мобов, боссов и лут."));
                player.sendMessage(color("&7Режимы: &fcombat&7 = зачистка + босс, &floot&7 = собрать лут."));
                player.sendMessage(color("&8Примеры: &fcombat 20 1&8, &floot 5"));
                break;
            case EXTRACTION:
                player.sendMessage(color("&7Что настраиваем: предмет эвакуации. Для победы игрок должен забрать цель и выйти."));
                player.sendMessage(color("&7Режимы: &fartifact&7 = взять и выйти, &fboss&7 = убить босса, взять и выйти."));
                player.sendMessage(color("&8Примеры: &fartifact NETHER_STAR artifact&8, &fboss NETHER_STAR relic"));
                break;
            case ESCORT:
                player.sendMessage(color("&7Что настраиваем: базовое сопровождение до финиша."));
                player.sendMessage(color("&7Режимы: &fexit&7 = довести до выходных врат, &fcustom&7 = внешняя механика/NPC."));
                player.sendMessage(color("&8Примеры: &fexit&8, &fexit finish&8, &fcustom escort_complete"));
                break;
            case CUSTOM:
                player.sendMessage(color("&7Введи: &ftarget [amount]&7. Это удобно для скриптов, команд и нестандартных целей."));
                player.sendMessage(color("&8Пример: &fmy_custom_goal 1"));
                break;
            case ISLAND_WAR:
                player.sendMessage(color("&7Для войны островов специальных настроек пока нет. Напиши &fdefault&7."));
                break;
            default:
                player.sendMessage(color("&7Для этого типа специальных настроек нет. Напиши &fdefault&7."));
                break;
        }
    }

    private boolean applyTypeSettings(Player player, EventWizardSession session, String input) {
        if (isDefault(input) || isSkip(input) || "-".equals(input)) {
            if (session.type == EventType.BOSS_RUSH) {
                session.bossRushTarget = defaultBossRushTarget(session);
                ok(player, "Боссы для босс-раша", String.valueOf(session.bossRushTarget));
            } else {
                applyWinnerModeDefaults(session);
                ok(player, "Настройки типа", "по умолчанию");
            }
            return true;
        }

        String[] parts = input.trim().split("\\s+");
        try {
            switch (session.type) {
                case WAVE_SURVIVAL:
                    session.typeMode = modeOrDefault(parts, "clear", "clear", "reach", "survive");
                    int waveOffset = startsWithMode(parts, "clear", "reach", "survive") ? 1 : 0;
                    if ("survive".equals(session.typeMode)) {
                        session.surviveTargetSeconds = positiveInt(valueAt(parts, waveOffset, parts[0]), 1);
                        ok(player, "Волны", "survive " + session.surviveTargetSeconds + "с без смерти");
                    } else {
                        session.waveTarget = positiveInt(valueAt(parts, waveOffset, parts[0]), 1);
                        ok(player, "Волны", session.typeMode + " " + session.waveTarget);
                    }
                    return true;
                case BOSS_FIGHT:
                    session.typeMode = modeOrDefault(parts, "kill", "kill", "speed", "last_hit", "damage");
                    int bossOffset = startsWithMode(parts, "kill", "speed", "last_hit", "damage") ? 1 : 0;
                    session.bossTarget = positiveInt(valueAt(parts, bossOffset, "1"), 1);
                    if ("speed".equals(session.typeMode)) session.surviveTargetSeconds = positiveInt(valueAt(parts, bossOffset + 1, "120"), 1);
                    if ("damage".equals(session.typeMode)) session.scoreTarget = positiveInt(valueAt(parts, bossOffset + 1, "5000"), 1);
                    ok(player, "Босс", typeSettingsSummary(session));
                    return true;
                case BOSS_RUSH:
                    session.typeMode = modeOrDefault(parts, "kill", "kill", "no_death", "speed");
                    int rushOffset = startsWithMode(parts, "kill", "no_death", "speed") ? 1 : 0;
                    session.bossRushTarget = positiveInt(valueAt(parts, rushOffset, parts[0]), 1);
                    if ("speed".equals(session.typeMode)) session.surviveTargetSeconds = positiveInt(valueAt(parts, rushOffset + 1, "420"), 1);
                    ok(player, "Босс-раш", typeSettingsSummary(session));
                    return true;
                case RESOURCE_RACE:
                    session.typeMode = modeOrDefault(parts, "score", "score", "mine", "item");
                    int resourceOffset = startsWithMode(parts, "score", "mine", "item") ? 1 : 0;
                    if ("mine".equals(session.typeMode) || "item".equals(session.typeMode)) {
                        session.objectiveTarget = valueAt(parts, resourceOffset, "DIAMOND");
                        session.scoreTarget = positiveInt(valueAt(parts, resourceOffset + 1, "10"), 1);
                    } else {
                        session.scoreTarget = positiveInt(valueAt(parts, resourceOffset, parts[0]), 1);
                        if (parts.length > resourceOffset + 1) session.resourceDefaultBlockScore = positiveInt(parts[resourceOffset + 1], 0);
                    }
                    ok(player, "Сбор ресурсов", typeSettingsSummary(session));
                    return true;
                case PVP_ARENA:
                    session.typeMode = modeOrDefault(parts, "score", "score", "top", "streak");
                    int pvpOffset = startsWithMode(parts, "score", "top", "streak") ? 1 : 0;
                    session.scoreTarget = positiveInt(valueAt(parts, pvpOffset, "10"), 1);
                    if (parts.length > pvpOffset + 1) session.pvpKillScore = positiveInt(parts[pvpOffset + 1], 1);
                    if (parts.length > pvpOffset + 2) session.pvpDeathPenalty = positiveInt(parts[pvpOffset + 2], 0);
                    applyWinnerModeDefaults(session);
                    ok(player, "PvP", typeSettingsSummary(session));
                    return true;
                case TIMED_CHALLENGE:
                    session.typeMode = modeOrDefault(parts, "survive", "survive", "no_death", "kills", "mine", "travel", "damage", "tank");
                    int timedOffset = startsWithMode(parts, "survive", "no_death", "kills", "mine", "travel", "damage", "tank") ? 1 : 0;
                    if ("kills".equals(session.typeMode)) {
                        session.scoreTarget = positiveInt(valueAt(parts, timedOffset, "30"), 1);
                        session.surviveTargetSeconds = positiveInt(valueAt(parts, timedOffset + 1, "180"), 1);
                        session.objectiveTarget = valueAt(parts, timedOffset + 2, "");
                    } else if ("mine".equals(session.typeMode)) {
                        session.objectiveTarget = valueAt(parts, timedOffset, "STONE");
                        session.scoreTarget = positiveInt(valueAt(parts, timedOffset + 1, "64"), 1);
                        session.surviveTargetSeconds = positiveInt(valueAt(parts, timedOffset + 2, "180"), 1);
                    } else if ("travel".equals(session.typeMode) || "damage".equals(session.typeMode) || "tank".equals(session.typeMode)) {
                        session.scoreTarget = positiveInt(valueAt(parts, timedOffset, "100"), 1);
                        session.surviveTargetSeconds = positiveInt(valueAt(parts, timedOffset + 1, "180"), 1);
                    } else {
                        session.surviveTargetSeconds = positiveInt(valueAt(parts, timedOffset, parts[0]), 1);
                    }
                    ok(player, "Испытание", typeSettingsSummary(session));
                    return true;
                case CAPTURE_POINT:
                case KING_OF_THE_HILL:
                    session.typeMode = modeOrDefault(parts, "score", "score", "no_death", "top");
                    int controlOffset = startsWithMode(parts, "score", "no_death", "top") ? 1 : 0;
                    session.scoreTarget = positiveInt(valueAt(parts, controlOffset, "150"), 1);
                    if (parts.length > controlOffset + 1) session.controlScorePerSecond = positiveInt(parts[controlOffset + 1], 1);
                    if (parts.length > controlOffset + 2) session.controlMaxScoringPlayers = positiveInt(parts[controlOffset + 2], 1);
                    applyWinnerModeDefaults(session);
                    ok(player, "Удержание", typeSettingsSummary(session));
                    return true;
                case LOOT_HUNT:
                    session.typeMode = modeOrDefault(parts, "chest", "chest", "item");
                    int lootOffset = startsWithMode(parts, "chest", "item") ? 1 : 0;
                    if ("item".equals(session.typeMode)) {
                        session.objectiveTarget = valueAt(parts, lootOffset, "DIAMOND");
                        session.lootChestTarget = positiveInt(valueAt(parts, lootOffset + 1, "5"), 1);
                    } else {
                        session.lootChestTarget = positiveInt(valueAt(parts, lootOffset, parts[0]), 1);
                        session.objectiveTarget = valueAt(parts, lootOffset + 1, "");
                    }
                    ok(player, "Лут", typeSettingsSummary(session));
                    return true;
                case DUNGEON_RUN:
                    session.typeMode = modeOrDefault(parts, "combat", "combat", "loot");
                    int dungeonOffset = startsWithMode(parts, "combat", "loot") ? 1 : 0;
                    if ("loot".equals(session.typeMode)) {
                        session.lootChestTarget = positiveInt(valueAt(parts, dungeonOffset, "5"), 1);
                    } else {
                        session.dungeonMobTarget = positiveInt(valueAt(parts, dungeonOffset, parts[0]), 1);
                        if (parts.length > dungeonOffset + 1) session.dungeonBossTarget = positiveInt(parts[dungeonOffset + 1], 0);
                    }
                    ok(player, "Данж", typeSettingsSummary(session));
                    return true;
                case EXTRACTION:
                    session.typeMode = modeOrDefault(parts, "artifact", "artifact", "boss");
                    int extractionOffset = startsWithMode(parts, "artifact", "boss") ? 1 : 0;
                    session.extractionMaterial = valueAt(parts, extractionOffset, parts[0]).toUpperCase(java.util.Locale.ROOT);
                    session.extractionTarget = valueAt(parts, extractionOffset + 1, "artifact");
                    ok(player, "Эвакуация", typeSettingsSummary(session));
                    return true;
                case ESCORT:
                    session.typeMode = modeOrDefault(parts, "exit", "exit", "custom");
                    int escortOffset = startsWithMode(parts, "exit", "custom") ? 1 : 0;
                    if ("custom".equals(session.typeMode)) {
                        session.customObjectiveTarget = valueAt(parts, escortOffset, session.eventId + "_escort_complete");
                    } else {
                        session.customObjectiveTarget = valueAt(parts, escortOffset, "exit");
                        session.exitRequired = true;
                    }
                    ok(player, "Сопровождение", typeSettingsSummary(session));
                    return true;
                case CUSTOM:
                    session.customObjectiveTarget = parts[0];
                    if (parts.length > 1) session.customObjectiveAmount = positiveInt(parts[1], 1);
                    ok(player, "Кастомная цель", session.customObjectiveTarget + " x" + session.customObjectiveAmount);
                    return true;
                case ISLAND_WAR:
                default:
                    ok(player, "Настройки типа", "по умолчанию");
                    return true;
            }
        } catch (NumberFormatException ex) {
            player.sendMessage(plugin.getLang().msg("messages.event-wizard.number-error"));
            showTypeSettingsPrompt(player, session);
            return false;
        }
    }

    private void applyWinnerModeDefaults(EventWizardSession session) {
        if (session == null) return;
        if ("top".equals(session.typeMode)) {
            session.finishMode = "TIMER";
            session.winnerMode = "TOP_SCORE";
            session.winnerCount = session.type == EventType.KING_OF_THE_HILL ? 1 : 3;
            session.minScoreToWin = Math.max(1, session.scoreTarget);
        } else {
            session.finishMode = "OBJECTIVE";
            session.winnerMode = "COMPLETERS";
            session.winnerCount = 1;
            session.minScoreToWin = 1;
        }
    }

    private boolean requiresExitPortal(EventWizardSession session) {
        if (session == null || session.type == null) return false;
        if (session.type == EventType.EXTRACTION) return true;
        return session.type == EventType.ESCORT && !"custom".equals(session.typeMode);
    }

    private void showArenas(Player player, EventWizardSession session) {
        Collection<ArenaDefinition> arenas = plugin.getArenaManager().getArenas();
        if (arenas.isEmpty()) {
            player.sendMessage(plugin.getLang().msg("messages.event-wizard.step3-no-arenas"));
            return;
        }

        int index = 1;
        for (ArenaDefinition arena : arenas) {
            player.sendMessage(color("&7" + index + ". &e" + arena.getId() + " &8(" + arena.getWorld() + ")"));
            index++;
        }
        player.sendMessage(msg("messages.event-wizard.arenas-hint"));
        if (session.type == EventType.ISLAND_WAR) {
            player.sendMessage(msg("messages.event-wizard.arenas-skip-hint"));
        }
    }

    private void showSummary(Player player, EventWizardSession session) {
        Map<String, String> vars = summaryVars(session);
        player.sendMessage(msg("messages.event-wizard.summary-title"));
        player.sendMessage(msg("messages.event-wizard.summary-id", vars));
        player.sendMessage(msg("messages.event-wizard.summary-name", vars));
        player.sendMessage(msg("messages.event-wizard.summary-description", vars));
        player.sendMessage(msg("messages.event-wizard.summary-type", vars));
        player.sendMessage(msg("messages.event-wizard.summary-arena", vars));
        player.sendMessage(msg("messages.event-wizard.summary-duration", vars));
        player.sendMessage(msg("messages.event-wizard.summary-interval", vars));
        player.sendMessage(msg("messages.event-wizard.summary-players", vars));
        player.sendMessage(color("&7Настройки типа: &e" + typeSettingsSummary(session)));
        player.sendMessage(color("&7Финиш/победители: &e" + finishSummary(session)));
        player.sendMessage(msg("messages.event-wizard.summary-exit-required", vars));
        player.sendMessage(msg("messages.event-wizard.summary-exit-open", vars));
        player.sendMessage(color("&7Награда: &a" + session.rewardMoney + " &7денег. Для денег нужна экономика сервера."));
        player.sendMessage(msg("messages.event-wizard.summary-objectives"));
    }

    private void finishWizard(Player player, EventWizardSession session) {
        List<String> issues = validateSession(session);
        if (!issues.isEmpty()) {
            player.sendMessage(msg("messages.event-wizard.cannot-save"));
            for (String issue : issues) {
                player.sendMessage(color("&7- &c" + issue));
            }
            prompt(player, session);
            return;
        }

        try {
            saveEvent(session);
            plugin.getEventManager().reloadEvents();
        } catch (RuntimeException ex) {
            player.sendMessage(ChatColor.RED + "Сценарий не сохранён: " + ex.getMessage());
            return;
        }
        sessions.remove(player.getUniqueId());

        Map<String, String> vars = new HashMap<String, String>();
        vars.put("id", session.eventId);
        vars.put("name", ChatColor.translateAlternateColorCodes('&', session.displayName));
        vars.put("type", session.type.name());
        String arena = session.arenaId == null || session.arenaId.isEmpty() ? "-" : session.arenaId;
        vars.put("zone", arena);
        vars.put("arena", arena);
        vars.put("duration", String.valueOf(session.durationSeconds));
        vars.put("players", String.valueOf(session.maxPlayers));
        vars.put("reward", String.valueOf(session.rewardMoney));

        player.sendMessage("");
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.finished", vars));
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.finished-name", vars));
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.finished-type", vars));
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.finished-arena", vars));
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.finished-duration", vars));
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.finished-players", vars));
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.finished-reward", vars));
        player.sendMessage(plugin.getLang().msg("messages.event-wizard.finished-hint", vars));
        player.sendMessage(msg("messages.event-wizard.finished-check", vars));
        player.sendMessage("");
    }

    private List<String> validateSession(EventWizardSession session) {
        List<String> issues = new ArrayList<String>();
        if (session.displayName == null || session.displayName.trim().isEmpty()) issues.add("не указано имя");
        if (session.type == null) issues.add("не указан тип");
        if (session.durationSeconds < 10) issues.add("duration-seconds меньше 10");
        if (("INTERVAL".equalsIgnoreCase(session.schedule) || "RANDOM_INTERVAL".equalsIgnoreCase(session.schedule))
                && session.intervalSeconds < 30) issues.add("interval-seconds меньше 30");
        if ("RANDOM_INTERVAL".equalsIgnoreCase(session.schedule)
                && session.randomIntervalMaxSeconds < session.randomIntervalMinSeconds) {
            issues.add("random-interval-max-seconds меньше random-interval-min-seconds");
        }
        if (("DAILY".equalsIgnoreCase(session.schedule) || "WEEKLY".equalsIgnoreCase(session.schedule))
                && !isValidTime(session.scheduleTime)) {
            issues.add("schedule-time должен быть в формате HH:mm");
        }
        if ("WEEKLY".equalsIgnoreCase(session.schedule) && parseScheduleDay(session.scheduleDay) == null) {
            issues.add("schedule-day должен быть MONDAY/TUESDAY/... или русским днём недели");
        }
        if (session.minPlayers < 1) issues.add("min-players меньше 1");
        if (session.maxPlayers < session.minPlayers) issues.add("max-players меньше min-players");
        if (session.exitOpensOnComplete && !session.exitRequired) {
            issues.add("выход после цели требует включённый портал выхода");
        }

        boolean arenaRequired = session.type != EventType.ISLAND_WAR;
        if (arenaRequired && (session.arenaId == null || plugin.getArenaManager().getArena(session.arenaId) == null)) {
            issues.add("разлом не найден: " + session.arenaId);
        }
        return issues;
    }

    private void saveEvent(EventWizardSession session) {
        File file = new File(plugin.getDataFolder(), "events.yml");
        YamlConfiguration cfg = me.reil.voidrift.config.StrictYaml.load(file);

        String path = "events." + session.eventId;
        cfg.set(path + ".display-name", session.displayName);
        cfg.set(path + ".description", session.description);
        cfg.set(path + ".enabled", true);
        cfg.set(path + ".type", session.type.name());
        cfg.set(path + ".arena", session.arenaId == null ? "" : session.arenaId);
        cfg.set(path + ".exit-required", session.exitRequired);
        cfg.set(path + ".exit-opens-on-complete", session.exitOpensOnComplete);
        cfg.set(path + ".duration-seconds", session.durationSeconds);
        cfg.set(path + ".interval-seconds", session.intervalSeconds);
        cfg.set(path + ".random-interval-min-seconds", session.randomIntervalMinSeconds);
        cfg.set(path + ".random-interval-max-seconds", session.randomIntervalMaxSeconds);
        cfg.set(path + ".min-players", session.minPlayers);
        cfg.set(path + ".max-players", session.maxPlayers);
        cfg.set(path + ".schedule", session.schedule);
        cfg.set(path + ".schedule-time", session.scheduleTime);
        cfg.set(path + ".schedule-day", session.scheduleDay);
        cfg.set(path + ".finish-mode", session.finishMode);
        cfg.set(path + ".winner-mode", session.winnerMode);
        cfg.set(path + ".winner-count", session.winnerCount);
        cfg.set(path + ".min-score-to-win", session.minScoreToWin);
        cfg.set(path + ".announcements.enabled", true);
        cfg.set(path + ".announcements.warning-seconds", java.util.Arrays.asList(Integer.valueOf(300), Integer.valueOf(60), Integer.valueOf(10)));
        cfg.set(path + ".preview.enabled", true);
        cfg.set(path + ".preview.seconds", 10);
        cfg.set(path + ".complete-on", defaultCompleteOn(session.type));
        cfg.set(path + ".objectives", defaultObjectives(session));
        saveTypeDefaults(cfg, path, session);
        cfg.set(path + ".rewards.money", session.rewardMoney);
        cfg.set(path + ".rewards.island-xp", null);
        cfg.set(path + ".rewards.cooldown-seconds", 0);
        cfg.set(path + ".rewards.every-completions", 1);
        cfg.set(path + ".rewards.commands", new ArrayList<String>());
        cfg.set(path + ".rewards.flex-achievement", null);

        try {
            me.reil.voidrift.config.YamlFiles.save(file, cfg);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save events.yml: " + e.getMessage());
            throw new IllegalStateException("Не удалось записать events.yml", e);
        }
    }

    private List<Map<String, Object>> defaultObjectives(EventWizardSession session) {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();

        switch (session.type) {
            case WAVE_SURVIVAL:
                if ("reach".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.REACH_WAVE.name(), session.waveTarget, ""));
                } else if ("survive".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.SURVIVE_TIME.name(), session.surviveTargetSeconds, ""));
                    list.add(objective(ObjectiveType.NO_DEATH.name(), 1, ""));
                } else {
                    list.add(objective(ObjectiveType.CLEAR_WAVES.name(), session.waveTarget, ""));
                }
                break;
            case BOSS_FIGHT:
                list.add(objective(ObjectiveType.KILL_BOSS.name(), session.bossTarget, ""));
                if ("speed".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.COMPLETE_BEFORE.name(), session.surviveTargetSeconds, ""));
                } else if ("last_hit".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.LAST_HIT_BOSS.name(), 1, ""));
                } else if ("damage".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.DEAL_DAMAGE.name(), session.scoreTarget, ""));
                }
                break;
            case RESOURCE_RACE:
                if ("mine".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.MINE_BLOCK.name(), session.scoreTarget, session.objectiveTarget));
                } else if ("item".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.COLLECT_ITEM.name(), session.scoreTarget, session.objectiveTarget));
                } else {
                    list.add(objective(ObjectiveType.SCORE_POINTS.name(), session.scoreTarget, ""));
                }
                break;
            case PVP_ARENA:
                if ("top".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.SCORE_POINTS.name(), session.scoreTarget, ""));
                } else if ("streak".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.KILL_STREAK.name(), session.scoreTarget, ""));
                } else {
                    list.add(objective(ObjectiveType.SCORE_POINTS.name(), session.scoreTarget, ""));
                }
                break;
            case TIMED_CHALLENGE:
                if ("kills".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.KILL_MOBS.name(), session.scoreTarget, session.objectiveTarget));
                    list.add(objective(ObjectiveType.COMPLETE_BEFORE.name(), session.surviveTargetSeconds, ""));
                } else if ("mine".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.MINE_BLOCK.name(), session.scoreTarget, session.objectiveTarget));
                    list.add(objective(ObjectiveType.COMPLETE_BEFORE.name(), session.surviveTargetSeconds, ""));
                } else if ("travel".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.TRAVEL_DISTANCE.name(), session.scoreTarget, ""));
                    list.add(objective(ObjectiveType.COMPLETE_BEFORE.name(), session.surviveTargetSeconds, ""));
                } else if ("damage".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.DEAL_DAMAGE.name(), session.scoreTarget, ""));
                    list.add(objective(ObjectiveType.COMPLETE_BEFORE.name(), session.surviveTargetSeconds, ""));
                } else if ("tank".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.TAKE_DAMAGE.name(), session.scoreTarget, ""));
                    list.add(objective(ObjectiveType.SURVIVE_TIME.name(), session.surviveTargetSeconds, ""));
                } else {
                    list.add(objective(ObjectiveType.SURVIVE_TIME.name(), session.surviveTargetSeconds, ""));
                    if ("no_death".equals(session.typeMode)) {
                        list.add(objective(ObjectiveType.NO_DEATH.name(), 1, ""));
                    }
                }
                break;
            case CAPTURE_POINT:
                list.add(objective(ObjectiveType.SCORE_POINTS.name(), session.scoreTarget, ""));
                if ("no_death".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.NO_DEATH.name(), 1, ""));
                }
                break;
            case KING_OF_THE_HILL:
                if ("top".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.SCORE_POINTS.name(), session.scoreTarget, ""));
                } else {
                    list.add(objective(ObjectiveType.SCORE_POINTS.name(), session.scoreTarget, ""));
                }
                break;
            case LOOT_HUNT:
                if ("item".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.COLLECT_ITEM.name(), session.lootChestTarget, session.objectiveTarget));
                } else {
                    list.add(objective(ObjectiveType.COLLECT_FROM_CHEST.name(), session.lootChestTarget, session.objectiveTarget));
                }
                break;
            case BOSS_RUSH:
                list.add(objective(ObjectiveType.KILL_BOSS.name(), session.bossRushTarget, ""));
                if ("no_death".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.NO_DEATH.name(), 1, ""));
                } else if ("speed".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.COMPLETE_BEFORE.name(), session.surviveTargetSeconds, ""));
                }
                break;
            case DUNGEON_RUN:
                if ("loot".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.COLLECT_FROM_CHEST.name(), session.lootChestTarget, ""));
                } else {
                    list.add(objective(ObjectiveType.KILL_MOBS.name(), session.dungeonMobTarget, ""));
                    if (session.dungeonBossTarget > 0) {
                        list.add(objective(ObjectiveType.KILL_BOSS.name(), session.dungeonBossTarget, ""));
                    }
                }
                break;
            case EXTRACTION:
                list.add(objective(ObjectiveType.COLLECT_ITEM.name(), 1, session.extractionTarget));
                if ("boss".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.KILL_BOSS.name(), 1, ""));
                }
                list.add(objective(ObjectiveType.USE_PORTAL.name(), 1, "exit"));
                break;
            case ESCORT:
                if ("custom".equals(session.typeMode)) {
                    list.add(objective(ObjectiveType.CUSTOM.name(), 1, session.customObjectiveTarget));
                } else {
                    list.add(objective(ObjectiveType.USE_PORTAL.name(), 1, session.customObjectiveTarget));
                }
                break;
            case ISLAND_WAR:
                break;
            case CUSTOM:
            default:
                list.add(objective(ObjectiveType.CUSTOM.name(), session.customObjectiveAmount, session.customObjectiveTarget));
                break;
        }

        return list;
    }

    private Map<String, Object> objective(String type, int amount, String target) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("type", type);
        map.put("amount", amount);
        map.put("target", target);
        return map;
    }

    private int defaultBossRushTarget(EventWizardSession session) {
        if (session != null && session.arenaId != null && !session.arenaId.trim().isEmpty()) {
            ArenaDefinition arena = plugin.getArenaManager().getArena(session.arenaId);
            if (arena != null) {
                int bosses = 0;
                for (ArenaDefinition.MobPool pool : arena.getMobPools()) {
                    if (pool != null && pool.isBoss()) bosses++;
                }
                if (bosses > 0) return bosses;
            }
        }
        return 3;
    }

    private String defaultCompleteOn(EventType type) {
        if (type == EventType.ISLAND_WAR) return "ANY";
        return "ALL";
    }

    private void saveTypeDefaults(YamlConfiguration cfg, String path, EventWizardSession session) {
        EventType type = session.type;
        saveCommonScoringDefaults(cfg, path);

        if (type == EventType.RESOURCE_RACE) {
            cfg.set(path + ".resource-race.default-block-score", session.resourceDefaultBlockScore);
            cfg.set(path + ".resource-race.default-item-score", 0);
            cfg.set(path + ".resource-race.blocks.COAL_ORE", 2);
            cfg.set(path + ".resource-race.blocks.DEEPSLATE_COAL_ORE", 2);
            cfg.set(path + ".resource-race.blocks.IRON_ORE", 4);
            cfg.set(path + ".resource-race.blocks.DEEPSLATE_IRON_ORE", 4);
            cfg.set(path + ".resource-race.blocks.GOLD_ORE", 6);
            cfg.set(path + ".resource-race.blocks.DEEPSLATE_GOLD_ORE", 6);
            cfg.set(path + ".resource-race.blocks.DIAMOND_ORE", 12);
            cfg.set(path + ".resource-race.blocks.DEEPSLATE_DIAMOND_ORE", 12);
            cfg.set(path + ".resource-race.blocks.EMERALD_ORE", 14);
            cfg.set(path + ".resource-race.blocks.DEEPSLATE_EMERALD_ORE", 14);
            cfg.set(path + ".resource-race.items.COAL", 1);
            cfg.set(path + ".resource-race.items.IRON_INGOT", 4);
            cfg.set(path + ".resource-race.items.GOLD_INGOT", 6);
            cfg.set(path + ".resource-race.items.DIAMOND", 12);
            cfg.set(path + ".resource-race.items.EMERALD", 14);
        } else {
            cfg.set(path + ".resource-race", null);
        }

        if (type == EventType.CAPTURE_POINT || type == EventType.KING_OF_THE_HILL) {
            cfg.set(path + ".control.score-per-second", session.controlScorePerSecond);
            cfg.set(path + ".control.max-scoring-players", session.controlMaxScoringPlayers);
            cfg.set(path + ".control.contested-stops-scoring", type == EventType.KING_OF_THE_HILL);
        } else {
            cfg.set(path + ".control", null);
        }

        if (type == EventType.PVP_ARENA) {
            cfg.set(path + ".pvp.kill-score", session.pvpKillScore);
            cfg.set(path + ".pvp.death-penalty", session.pvpDeathPenalty);
        } else {
            cfg.set(path + ".pvp", null);
        }

        if (type == EventType.DUNGEON_RUN) {
            cfg.set(path + ".objectives", null);
            cfg.set(path + ".quest-chain", defaultDungeonQuestChain(session));
            cfg.set(path + ".quest-progress", "TEAM");
            cfg.set(path + ".complete-on", "ALL");
        } else {
            cfg.set(path + ".quest-chain", null);
        }

        if (type == EventType.EXTRACTION) {
            cfg.set(path + ".extraction.artifact.material", session.extractionMaterial);
            cfg.set(path + ".extraction.artifact.name", session.extractionName);
            List<String> lore = new ArrayList<String>();
            lore.add("&7Забери этот предмет и выберись через портал выхода.");
            lore.add("&7Обычные предметы такого же типа не засчитываются.");
            cfg.set(path + ".extraction.artifact.lore", lore);
            cfg.set(path + ".extraction.artifact.target", session.extractionTarget);
        } else {
            cfg.set(path + ".extraction", null);
        }
    }

    private void saveCommonScoringDefaults(YamlConfiguration cfg, String path) {
        cfg.set(path + ".scoring.default-kill", 1);
        cfg.set(path + ".scoring.boss-kill", 10);
        cfg.set(path + ".scoring.mobs.ZOMBIE", 1);
        cfg.set(path + ".scoring.mobs.SKELETON", 2);
    }

    private List<Map<String, Object>> defaultDungeonQuestChain(EventWizardSession session) {
        List<Map<String, Object>> stages = new ArrayList<Map<String, Object>>();

        if ("loot".equals(session.typeMode)) {
            Map<String, Object> lootRoom = new LinkedHashMap<String, Object>();
            lootRoom.put("message", "&eДанж: найди и забери лут из сундуков.");
            List<Map<String, Object>> lootObjectives = new ArrayList<Map<String, Object>>();
            lootObjectives.add(objective(ObjectiveType.COLLECT_FROM_CHEST.name(), session.lootChestTarget, ""));
            lootRoom.put("objectives", lootObjectives);
            stages.add(lootRoom);
            return stages;
        }

        Map<String, Object> clearRoom = new LinkedHashMap<String, Object>();
        clearRoom.put("message", "&eКомната 1: зачисти мобов.");
        List<Map<String, Object>> clearObjectives = new ArrayList<Map<String, Object>>();
        clearObjectives.add(objective(ObjectiveType.KILL_MOBS.name(), session.dungeonMobTarget, ""));
        clearRoom.put("objectives", clearObjectives);
        stages.add(clearRoom);

        if (session.dungeonBossTarget > 0) {
            Map<String, Object> killBoss = new LinkedHashMap<String, Object>();
            killBoss.put("message", "&cФинал: убей босса данжа.");
            List<Map<String, Object>> bossObjectives = new ArrayList<Map<String, Object>>();
            bossObjectives.add(objective(ObjectiveType.KILL_BOSS.name(), session.dungeonBossTarget, ""));
            killBoss.put("objectives", bossObjectives);
            stages.add(killBoss);
        }

        return stages;
    }

    private void applyDefaults(EventWizardSession session) {
        switch (session.type) {
            case WAVE_SURVIVAL:
                session.typeMode = "clear";
                session.durationSeconds = 300;
                session.intervalSeconds = 1800;
                session.minPlayers = 1;
                session.maxPlayers = 10;
                session.rewardMoney = 5000.0;
                session.rewardIslandXp = 150;
                session.waveTarget = 5;
                session.scoreTarget = 5;
                break;
            case BOSS_FIGHT:
                session.typeMode = "kill";
                session.durationSeconds = 240;
                session.intervalSeconds = 2400;
                session.minPlayers = 1;
                session.maxPlayers = 8;
                session.rewardMoney = 8000.0;
                session.rewardIslandXp = 250;
                session.bossTarget = 1;
                break;
            case RESOURCE_RACE:
                session.typeMode = "score";
                session.objectiveTarget = "";
                session.durationSeconds = 180;
                session.intervalSeconds = 1800;
                session.minPlayers = 1;
                session.maxPlayers = 12;
                session.rewardMoney = 4000.0;
                session.rewardIslandXp = 100;
                session.scoreTarget = 100;
                session.resourceDefaultBlockScore = 1;
                break;
            case PVP_ARENA:
                session.typeMode = "score";
                session.durationSeconds = 300;
                session.intervalSeconds = 2400;
                session.minPlayers = 2;
                session.maxPlayers = 16;
                session.rewardMoney = 6000.0;
                session.rewardIslandXp = 120;
                session.scoreTarget = 10;
                session.pvpKillScore = 1;
                session.pvpDeathPenalty = 0;
                break;
            case TIMED_CHALLENGE:
                session.typeMode = "no_death";
                session.objectiveTarget = "";
                session.durationSeconds = 180;
                session.intervalSeconds = 1800;
                session.minPlayers = 1;
                session.maxPlayers = 10;
                session.rewardMoney = 4500.0;
                session.rewardIslandXp = 120;
                session.surviveTargetSeconds = 180;
                break;
            case CAPTURE_POINT:
                session.typeMode = "score";
                session.durationSeconds = 240;
                session.intervalSeconds = 1800;
                session.minPlayers = 1;
                session.maxPlayers = 12;
                session.rewardMoney = 5000.0;
                session.rewardIslandXp = 150;
                session.scoreTarget = 120;
                session.controlScorePerSecond = 1;
                session.controlMaxScoringPlayers = 3;
                break;
            case KING_OF_THE_HILL:
                session.typeMode = "score";
                session.durationSeconds = 300;
                session.intervalSeconds = 2400;
                session.minPlayers = 2;
                session.maxPlayers = 16;
                session.rewardMoney = 7000.0;
                session.rewardIslandXp = 180;
                session.scoreTarget = 150;
                session.controlScorePerSecond = 1;
                session.controlMaxScoringPlayers = 1;
                break;
            case LOOT_HUNT:
                session.typeMode = "chest";
                session.objectiveTarget = "";
                session.durationSeconds = 240;
                session.intervalSeconds = 1800;
                session.minPlayers = 1;
                session.maxPlayers = 12;
                session.rewardMoney = 4500.0;
                session.rewardIslandXp = 120;
                session.lootChestTarget = 5;
                break;
            case BOSS_RUSH:
                session.typeMode = "kill";
                session.durationSeconds = 420;
                session.intervalSeconds = 3600;
                session.minPlayers = 1;
                session.maxPlayers = 10;
                session.rewardMoney = 12000.0;
                session.rewardIslandXp = 350;
                session.bossRushTarget = 3;
                break;
            case DUNGEON_RUN:
                session.typeMode = "combat";
                session.durationSeconds = 600;
                session.intervalSeconds = 3600;
                session.minPlayers = 1;
                session.maxPlayers = 8;
                session.rewardMoney = 10000.0;
                session.rewardIslandXp = 300;
                session.dungeonMobTarget = 20;
                session.dungeonBossTarget = 1;
                break;
            case EXTRACTION:
                session.typeMode = "artifact";
                session.durationSeconds = 300;
                session.intervalSeconds = 2400;
                session.minPlayers = 1;
                session.maxPlayers = 8;
                session.rewardMoney = 8000.0;
                session.rewardIslandXp = 220;
                session.extractionMaterial = "NETHER_STAR";
                session.extractionName = "&d✦ Реликт Бездны";
                session.extractionTarget = "artifact";
                break;
            case ESCORT:
                session.typeMode = "exit";
                session.durationSeconds = 420;
                session.intervalSeconds = 2400;
                session.minPlayers = 1;
                session.maxPlayers = 8;
                session.rewardMoney = 7000.0;
                session.rewardIslandXp = 200;
                session.customObjectiveTarget = "exit";
                session.customObjectiveAmount = 1;
                session.exitRequired = true;
                break;
            case ISLAND_WAR:
                session.typeMode = "default";
                session.durationSeconds = 1800;
                session.intervalSeconds = 7200;
                session.minPlayers = 2;
                session.maxPlayers = 100;
                session.rewardMoney = 15000.0;
                session.rewardIslandXp = 500;
                break;
            case CUSTOM:
            default:
                session.typeMode = "custom";
                session.durationSeconds = 300;
                session.intervalSeconds = 1800;
                session.minPlayers = 1;
                session.maxPlayers = 10;
                session.rewardMoney = 3000.0;
                session.rewardIslandXp = 100;
                session.customObjectiveTarget = session.eventId;
                session.customObjectiveAmount = 1;
                break;
        }
        session.randomIntervalMinSeconds = session.intervalSeconds;
        session.randomIntervalMaxSeconds = Math.max(session.intervalSeconds, session.intervalSeconds * 2);
        applyWinnerModeDefaults(session);
    }

    private EventType parseType(String input) {
        String msg = input.trim();
        String low = msg.toLowerCase(java.util.Locale.ROOT);
        if ("1".equals(msg) || "wave".equals(low) || "waves".equals(low) || "волны".equals(low) || "волна".equals(low)) return EventType.WAVE_SURVIVAL;
        if ("2".equals(msg) || "boss".equals(low) || "босс".equals(low)) return EventType.BOSS_FIGHT;
        if ("3".equals(msg) || "resource".equals(low) || "race".equals(low) || "ресурсы".equals(low) || "добыча".equals(low)) return EventType.RESOURCE_RACE;
        if ("4".equals(msg) || "pvp".equals(low) || "пвп".equals(low)) return EventType.PVP_ARENA;
        if ("5".equals(msg) || "timed".equals(low) || "time".equals(low) || "таймер".equals(low) || "время".equals(low)) return EventType.TIMED_CHALLENGE;
        if ("6".equals(msg) || "war".equals(low) || "islandwar".equals(low) || "война".equals(low)) return EventType.ISLAND_WAR;
        if ("7".equals(msg) || "custom".equals(low) || "кастом".equals(low)) return EventType.CUSTOM;
        if ("8".equals(msg) || "capture".equals(low) || "point".equals(low) || "точка".equals(low) || "удержание".equals(low)) return EventType.CAPTURE_POINT;
        if ("9".equals(msg) || "koth".equals(low) || "hill".equals(low) || "гора".equals(low)) return EventType.KING_OF_THE_HILL;
        if ("10".equals(msg) || "loot".equals(low) || "hunt".equals(low) || "лут".equals(low) || "сундуки".equals(low)) return EventType.LOOT_HUNT;
        if ("11".equals(msg) || "rush".equals(low) || "bossrush".equals(low) || "боссраш".equals(low) || "раш".equals(low)) return EventType.BOSS_RUSH;
        if ("12".equals(msg) || "dungeon".equals(low) || "dungeonrun".equals(low) || "данж".equals(low)) return EventType.DUNGEON_RUN;
        if ("13".equals(msg) || "extraction".equals(low) || "extract".equals(low) || "эвакуация".equals(low) || "вынос".equals(low)) return EventType.EXTRACTION;
        if ("14".equals(msg) || "escort".equals(low) || "сопровождение".equals(low) || "эскорт".equals(low)) return EventType.ESCORT;
        try {
            return EventType.valueOf(msg.toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private ArenaDefinition parseArena(String input) {
        Collection<ArenaDefinition> arenas = plugin.getArenaManager().getArenas();
        try {
            int index = Integer.parseInt(input.trim());
            if (index > 0 && index <= arenas.size()) {
                int current = 1;
                for (ArenaDefinition arena : arenas) {
                    if (current == index) return arena;
                    current++;
                }
            }
        } catch (NumberFormatException ignored) {
        }
        return plugin.getArenaManager().getArena(input.trim());
    }

    private ArenaDefinition firstArena() {
        Collection<ArenaDefinition> arenas = plugin.getArenaManager().getArenas();
        for (ArenaDefinition arena : arenas) return arena;
        return null;
    }

    private boolean isValidTime(String input) {
        if (input == null || !input.matches("\\d{1,2}:\\d{2}")) return false;
        String[] parts = input.split(":");
        try {
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            return hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private String parseScheduleDay(String input) {
        String day = input == null ? "" : input.trim().toLowerCase();
        if ("1".equals(day) || "mon".equals(day) || "monday".equals(day) || "пн".equals(day) || "понедельник".equals(day)) return "MONDAY";
        if ("2".equals(day) || "tue".equals(day) || "tuesday".equals(day) || "вт".equals(day) || "вторник".equals(day)) return "TUESDAY";
        if ("3".equals(day) || "wed".equals(day) || "wednesday".equals(day) || "ср".equals(day) || "среда".equals(day)) return "WEDNESDAY";
        if ("4".equals(day) || "thu".equals(day) || "thursday".equals(day) || "чт".equals(day) || "четверг".equals(day)) return "THURSDAY";
        if ("5".equals(day) || "fri".equals(day) || "friday".equals(day) || "пт".equals(day) || "пятница".equals(day)) return "FRIDAY";
        if ("6".equals(day) || "sat".equals(day) || "saturday".equals(day) || "сб".equals(day) || "суббота".equals(day)) return "SATURDAY";
        if ("7".equals(day) || "sun".equals(day) || "sunday".equals(day) || "вс".equals(day) || "воскресенье".equals(day)) return "SUNDAY";
        return null;
    }

    private Integer parseInt(Player player, String msg, int defaultValue, int min, String label) {
        if (isDefault(msg) || isSkip(msg)) return Integer.valueOf(defaultValue);
        try {
            int value = Integer.parseInt(msg);
            if (value < min) {
                player.sendMessage(msg("messages.event-wizard.min-error", vars("label", label, "min", String.valueOf(min))));
                return null;
            }
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            player.sendMessage(plugin.getLang().msg("messages.event-wizard.number-error"));
            return null;
        }
    }

    private int positiveInt(String input, int min) {
        int value = Integer.parseInt(input);
        return Math.max(min, value);
    }

    private String valueAt(String[] parts, int index, String fallback) {
        if (parts == null || index < 0 || index >= parts.length) return fallback;
        return parts[index];
    }

    private String modeOrDefault(String[] parts, String fallback, String... allowed) {
        if (startsWithMode(parts, allowed)) return parts[0].toLowerCase(java.util.Locale.ROOT);
        return fallback;
    }

    private boolean startsWithMode(String[] parts, String... allowed) {
        if (parts == null || parts.length == 0 || parts[0] == null) return false;
        String first = parts[0].toLowerCase(java.util.Locale.ROOT);
        for (String mode : allowed) {
            if (mode != null && mode.equalsIgnoreCase(first)) return true;
        }
        return false;
    }

    private Double parseDouble(Player player, String msg, double defaultValue, double min, String label) {
        if (isDefault(msg) || isSkip(msg)) return Double.valueOf(defaultValue);
        try {
            double value = Double.parseDouble(msg.replace(',', '.'));
            if (value < min) {
                player.sendMessage(msg("messages.event-wizard.min-error", vars("label", label, "min", String.valueOf(min))));
                return null;
            }
            return Double.valueOf(value);
        } catch (NumberFormatException e) {
            player.sendMessage(plugin.getLang().msg("messages.event-wizard.number-error"));
            return null;
        }
    }

    private void ok(Player player, String label, String value) {
        player.sendMessage(msg("messages.event-wizard.ok", vars("label", label, "value", value)));
    }

    private String friendlyType(EventType type) {
        switch (type) {
            case WAVE_SURVIVAL: return "Волны мобов";
            case BOSS_FIGHT: return "Босс";
            case RESOURCE_RACE: return "Сбор ресурсов";
            case PVP_ARENA: return "PvP разлом";
            case TIMED_CHALLENGE: return "Испытание на время";
            case ISLAND_WAR: return "Война островов";
            case CAPTURE_POINT: return "Удержание точки";
            case ESCORT: return "Сопровождение";
            case KING_OF_THE_HILL: return "Царь горы";
            case LOOT_HUNT: return "Поиск лута";
            case BOSS_RUSH: return "Босс-раш";
            case DUNGEON_RUN: return "Данж";
            case EXTRACTION: return "Эвакуация";
            case CUSTOM: return "Кастомное событие";
            default: return type.name();
        }
    }

    private String scheduleSummary(EventWizardSession session) {
        if ("RANDOM_INTERVAL".equalsIgnoreCase(session.schedule)) {
            return "случайно каждые " + session.randomIntervalMinSeconds + "-" + session.randomIntervalMaxSeconds + "с";
        }
        if ("DAILY".equalsIgnoreCase(session.schedule)) {
            return "каждый день в " + (session.scheduleTime == null ? "??:??" : session.scheduleTime);
        }
        if ("WEEKLY".equalsIgnoreCase(session.schedule)) {
            return "каждую неделю: " + (session.scheduleDay == null ? "?" : session.scheduleDay)
                    + " " + (session.scheduleTime == null ? "??:??" : session.scheduleTime);
        }
        if ("MANUAL".equalsIgnoreCase(session.schedule)) {
            return "только вручную";
        }
        return "каждые " + session.intervalSeconds + "с";
    }

    private String typeSettingsSummary(EventWizardSession session) {
        if (session == null || session.type == null) return "-";
        switch (session.type) {
            case WAVE_SURVIVAL:
                if ("survive".equals(session.typeMode)) return "выжить " + session.surviveTargetSeconds + "с без смерти";
                if ("reach".equals(session.typeMode)) return "дойти до волны " + session.waveTarget;
                return "зачистить волн: " + session.waveTarget;
            case BOSS_FIGHT:
                if ("speed".equals(session.typeMode)) return "убить боссов: " + session.bossTarget + " за " + session.surviveTargetSeconds + "с";
                if ("last_hit".equals(session.typeMode)) return "добить босса последним ударом";
                if ("damage".equals(session.typeMode)) return "боссов: " + session.bossTarget + ", урона: " + session.scoreTarget;
                return "убить боссов: " + session.bossTarget;
            case BOSS_RUSH:
                if ("speed".equals(session.typeMode)) return "боссов " + session.bossRushTarget + " за " + session.surviveTargetSeconds + "с";
                if ("no_death".equals(session.typeMode)) return "боссов без смерти: " + session.bossRushTarget;
                return "убить боссов подряд: " + session.bossRushTarget;
            case RESOURCE_RACE:
                if ("mine".equals(session.typeMode)) return "добыть " + session.objectiveTarget + " x" + session.scoreTarget;
                if ("item".equals(session.typeMode)) return "собрать " + session.objectiveTarget + " x" + session.scoreTarget;
                return "набрать очков: " + session.scoreTarget + ", обычный блок: " + session.resourceDefaultBlockScore;
            case PVP_ARENA:
                if ("top".equals(session.typeMode)) return "топ по очкам: цель " + session.scoreTarget + ", убийство=+" + session.pvpKillScore + ", смерть=-" + session.pvpDeathPenalty;
                if ("streak".equals(session.typeMode)) return "серия убийств: " + session.scoreTarget;
                return "набрать очков: " + session.scoreTarget + ", убийство=+" + session.pvpKillScore + ", смерть=-" + session.pvpDeathPenalty;
            case TIMED_CHALLENGE:
                if ("kills".equals(session.typeMode)) return "убить " + session.scoreTarget + " за " + session.surviveTargetSeconds + "с" + targetSuffix(session.objectiveTarget);
                if ("mine".equals(session.typeMode)) return "добыть " + session.objectiveTarget + " x" + session.scoreTarget + " за " + session.surviveTargetSeconds + "с";
                if ("travel".equals(session.typeMode)) return "пройти " + session.scoreTarget + " блоков за " + session.surviveTargetSeconds + "с";
                if ("damage".equals(session.typeMode)) return "нанести " + session.scoreTarget + " урона за " + session.surviveTargetSeconds + "с";
                if ("tank".equals(session.typeMode)) return "получить " + session.scoreTarget + " урона и выжить " + session.surviveTargetSeconds + "с";
                if ("no_death".equals(session.typeMode)) return "выжить без смерти " + session.surviveTargetSeconds + "с";
                return "выжить " + session.surviveTargetSeconds + "с";
            case CAPTURE_POINT:
            case KING_OF_THE_HILL:
                if ("top".equals(session.typeMode)) return "топ удержания: цель " + session.scoreTarget + ", +" + session.controlScorePerSecond + "/сек";
                String controlMode = "no_death".equals(session.typeMode) ? "без смерти" : "очки";
                return controlMode + ": цель " + session.scoreTarget + ", +" + session.controlScorePerSecond
                        + "/сек, игроков: " + session.controlMaxScoringPlayers;
            case LOOT_HUNT:
                if ("item".equals(session.typeMode)) return "собрать " + session.objectiveTarget + " x" + session.lootChestTarget;
                return "собрать сундуков: " + session.lootChestTarget + targetSuffix(session.objectiveTarget);
            case DUNGEON_RUN:
                if ("loot".equals(session.typeMode)) return "собрать сундуков: " + session.lootChestTarget;
                return "зачистить мобов: " + session.dungeonMobTarget + ", боссов: " + session.dungeonBossTarget;
            case EXTRACTION:
                return ("boss".equals(session.typeMode) ? "босс + эвакуация" : "эвакуация") + ": " + session.extractionMaterial + ", цель: " + session.extractionTarget;
            case CUSTOM:
                return "цель: " + session.customObjectiveTarget + ", количество: " + session.customObjectiveAmount;
            case ESCORT:
                if ("custom".equals(session.typeMode)) return "внешняя цель сопровождения: " + session.customObjectiveTarget;
                return "довести до врат: " + session.customObjectiveTarget;
            case ISLAND_WAR:
                return "без отдельного разлома";
            default:
                return "-";
        }
    }

    private String finishSummary(EventWizardSession session) {
        if (session == null) return "-";
        if ("TIMER".equalsIgnoreCase(session.finishMode) && "TOP_SCORE".equalsIgnoreCase(session.winnerMode)) {
            return "по таймеру, награда топ-" + session.winnerCount + ", минимум " + session.minScoreToWin + " очков";
        }
        return "по выполнению цели";
    }

    private String targetSuffix(String target) {
        return target == null || target.trim().isEmpty() ? "" : " (" + target + ")";
    }

    private boolean isCancel(String msg) {
        return "cancel".equalsIgnoreCase(msg) || "отмена".equalsIgnoreCase(msg);
    }

    private boolean isBack(String msg) {
        return "back".equalsIgnoreCase(msg) || "назад".equalsIgnoreCase(msg);
    }

    private boolean isDefault(String msg) {
        return "default".equalsIgnoreCase(msg) || "def".equalsIgnoreCase(msg) || "по умолчанию".equalsIgnoreCase(msg);
    }

    private boolean isSkip(String msg) {
        return "skip".equalsIgnoreCase(msg) || "пропустить".equalsIgnoreCase(msg);
    }

    private boolean isList(String msg) {
        return "list".equalsIgnoreCase(msg) || "список".equalsIgnoreCase(msg);
    }

    private boolean isYes(String msg) {
        return "yes".equalsIgnoreCase(msg) || "y".equalsIgnoreCase(msg) || "да".equalsIgnoreCase(msg) || "save".equalsIgnoreCase(msg);
    }

    private boolean isNo(String msg) {
        return "no".equalsIgnoreCase(msg) || "n".equalsIgnoreCase(msg) || "нет".equalsIgnoreCase(msg);
    }

    private String color(String text) {
        return plugin.getLang().color(text);
    }

    private String msg(String key) {
        return plugin.getLang().msg(key);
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

    private Map<String, String> summaryVars(EventWizardSession session) {
        Map<String, String> vars = new HashMap<String, String>();
        vars.put("id", session.eventId);
        vars.put("name", ChatColor.translateAlternateColorCodes('&', session.displayName));
        vars.put("description", session.description.isEmpty() ? "-" : session.description);
        vars.put("type", session.type.name());
        String arena = session.arenaId == null || session.arenaId.isEmpty() ? "-" : session.arenaId;
        vars.put("zone", arena);
        vars.put("arena", arena);
        vars.put("duration", String.valueOf(session.durationSeconds));
        vars.put("interval", String.valueOf(session.intervalSeconds));
        vars.put("schedule", scheduleSummary(session));
        vars.put("min", String.valueOf(session.minPlayers));
        vars.put("max", String.valueOf(session.maxPlayers));
        vars.put("exit_required", session.exitRequired ? "yes" : "no");
        vars.put("exit_open", session.exitOpensOnComplete ? "после цели" : "сразу");
        vars.put("money", String.valueOf(session.rewardMoney));
        vars.put("xp", String.valueOf(session.rewardIslandXp));
        return vars;
    }

    private static final class EventWizardSession {
        private final String eventId;
        private int step = STEP_NAME;
        private int lastPrompt;
        private final List<Integer> history = new ArrayList<>();
        private String displayName;
        private String description = "";
        private EventType type;
        private String arenaId = "";
        private int durationSeconds = 300;
        private int intervalSeconds = 1800;
        private String schedule = "INTERVAL";
        private int randomIntervalMinSeconds = 1800;
        private int randomIntervalMaxSeconds = 3600;
        private String scheduleTime = null;
        private String scheduleDay = null;
        private int minPlayers = 1;
        private int maxPlayers = 10;
        private double rewardMoney = 5000.0;
        private int rewardIslandXp = 100;
        private boolean exitRequired = true;
        private boolean exitOpensOnComplete = false;
        private String typeMode = "default";
        private String objectiveTarget = "";
        private String finishMode = "OBJECTIVE";
        private String winnerMode = "COMPLETERS";
        private int winnerCount = 1;
        private int minScoreToWin = 1;
        private int waveTarget = 5;
        private int bossTarget = 1;
        private int bossRushTarget = 3;
        private int scoreTarget = 100;
        private int surviveTargetSeconds = 180;
        private int lootChestTarget = 5;
        private int dungeonMobTarget = 20;
        private int dungeonBossTarget = 1;
        private int resourceDefaultBlockScore = 1;
        private int pvpKillScore = 1;
        private int pvpDeathPenalty = 0;
        private int controlScorePerSecond = 1;
        private int controlMaxScoringPlayers = 3;
        private String extractionMaterial = "NETHER_STAR";
        private String extractionName = "&d✦ Реликт Бездны";
        private String extractionTarget = "artifact";
        private String customObjectiveTarget;
        private int customObjectiveAmount = 1;

        private EventWizardSession(String eventId) {
            this.eventId = eventId;
            this.customObjectiveTarget = eventId;
        }
    }
}
