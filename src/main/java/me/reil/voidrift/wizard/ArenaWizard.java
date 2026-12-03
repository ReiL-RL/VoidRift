package me.reil.voidrift.wizard;

import me.reil.voidrift.VoidRiftPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hotbar-based arena setup wizard.
 */
public final class ArenaWizard {

    private final VoidRiftPlugin plugin;
    private final Map<UUID, ArenaWizardSession> sessions = new LinkedHashMap<UUID, ArenaWizardSession>();
    private static final int TEMPLATE_PAGE_SIZE = 6;
    private static final ArenaTemplate[] TEMPLATE_ORDER = new ArenaTemplate[] {
            ArenaTemplate.CUSTOM,
            ArenaTemplate.COMBAT,
            ArenaTemplate.WAVE_SURVIVAL,
            ArenaTemplate.BOSS_FIGHT,
            ArenaTemplate.BOSS_RUSH,
            ArenaTemplate.DUNGEON_RUN,
            ArenaTemplate.RESOURCE_RACE,
            ArenaTemplate.PVP_ARENA,
            ArenaTemplate.CAPTURE_POINT,
            ArenaTemplate.CAPTURE_POINT_PVE,
            ArenaTemplate.KING_OF_THE_HILL,
            ArenaTemplate.LOOT_HUNT,
            ArenaTemplate.EXTRACTION,
            ArenaTemplate.TIMED_CHALLENGE,
            ArenaTemplate.ESCORT
    };

    public ArenaWizard(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    public void start(Player player, String arenaId) {
        start(player, arenaId, null);
    }

    public void start(Player player, String arenaId, ArenaTemplate template) {
        ArenaWizardSession session = new ArenaWizardSession(arenaId, player.getWorld().getName());
        if (template != null) {
            session.setTemplate(template);
            session.setStep(ArenaWizardStep.SET_POS1);
        }
        sessions.put(player.getUniqueId(), session);

        refreshStep(player, session);

        Map<String, String> vars = vars("zone", arenaId);
        vars.put("arena", arenaId);
        player.sendMessage("");
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.title", vars));
        if (template == null) {
            sendTemplateHelp(player);
        } else {
            sendTemplateSelected(player, session);
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step1"));
        }
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.hotbar-hint"));
        player.sendMessage("");
    }

    public boolean handleInteract(Player player, int slot) {
        ArenaWizardSession session = sessions.get(player.getUniqueId());
        if (session == null) return false;
        if (session.isAwaitingChatInput()
                && slot != 7 && slot != 8
                && session.getStep() != ArenaWizardStep.SET_MAX_MOBS
                && session.getStep() != ArenaWizardStep.SET_SCALE_MOBS) return true;

        if (session.getStep() == ArenaWizardStep.SELECT_TEMPLATE) {
            return handleSelectTemplate(player, session, slot);
        }

        if (slot == 8) { cancel(player); return true; }
        if (slot == 7) { handleBack(player, session); return true; }
        if (slot == 6) { handleSkip(player, session); return true; }

        switch (session.getStep()) {
            case SELECT_TEMPLATE: return handleSelectTemplate(player, session, slot);
            case SET_POS1: return handleSetPos1(player, session, slot);
            case SET_POS2: return handleSetPos2(player, session, slot);
            case SET_CONTROL_POINT: return handleSetControlPoint(player, session, slot);
            case SET_LOOT_MODE: return handleSetLootMode(player, session, slot);
            case ADD_SPAWN_POINTS: return handleAddSpawnPoints(player, session, slot);
            case ADD_MOB_POOL: return handleAddMobPool(player, session, slot);
            case SET_MAX_MOBS: return handleSetMaxMobs(player, session, slot);
            case SET_SCALE_MOBS: return handleSetScaleMobs(player, session, slot);
            default: return false;
        }
    }

    private boolean handleSelectTemplate(Player player, ArenaWizardSession session, int slot) {
        if (slot == 8) {
            cancel(player);
            return true;
        }
        if (slot == 6 && hasNextTemplatePage(session)) {
            session.setTemplatePage(session.getTemplatePage() + 1);
            refreshStep(player, session);
            sendTemplateHelp(player);
            return true;
        }
        if (slot == 7 && session.getTemplatePage() > 0) {
            session.setTemplatePage(session.getTemplatePage() - 1);
            refreshStep(player, session);
            sendTemplateHelp(player);
            return true;
        }
        ArenaTemplate template = templateBySlot(session, slot);
        if (template == null) return true;
        session.setTemplate(template);
        session.setStep(ArenaWizardStep.SET_POS1);
        refreshStep(player, session);
        sendTemplateSelected(player, session);
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step1"));
        return true;
    }

    public boolean handleChat(Player player, String message) {
        ArenaWizardSession session = sessions.get(player.getUniqueId());
        if (session == null || !session.isAwaitingChatInput()) return false;

        String msg = message.trim();
        if (msg.equalsIgnoreCase("back") || msg.equalsIgnoreCase("назад")) {
            handleBack(player, session);
            return true;
        }
        if (msg.equalsIgnoreCase("cancel") || msg.equalsIgnoreCase("отмена")) {
            cancel(player);
            return true;
        }

        if (session.getStep() == ArenaWizardStep.SET_MAX_MOBS) {
            try {
                int max = Math.max(0, Integer.parseInt(msg));
                session.setMaxMobs(max);
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.maxmobs-set",
                        vars("count", String.valueOf(max))));
                session.setAwaitingChatInput(false);
                session.setStep(ArenaWizardStep.SET_SCALE_MOBS);
                session.setAwaitingChatInput(true);
                refreshStep(player, session);
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step6-scale"));
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step6-hotbar"));
            } catch (NumberFormatException e) {
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-number-error"));
            }
            return true;
        }

        if (session.getStep() == ArenaWizardStep.SET_SCALE_MOBS) {
            try {
                int scale = Math.max(0, Integer.parseInt(msg));
                session.setScaleMobsPerPlayer(scale);
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.scale-set",
                        vars("count", String.valueOf(scale))));
                session.setAwaitingChatInput(false);
                finishWizard(player, session);
            } catch (NumberFormatException e) {
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-number-error"));
            }
            return true;
        }

        if (session.getStep() == ArenaWizardStep.SET_CONTROL_POINT) {
            try {
                double radius = Double.parseDouble(msg.replace(',', '.'));
                if (!Double.isFinite(radius) || radius < 1 || radius > 256)
                    throw new NumberFormatException();
                session.setControlRadius(radius);
                player.sendMessage(plugin.getLang().color("&a✔ Радиус точки удержания: &e" + radius));
                session.setAwaitingChatInput(false);
                refreshStep(player, session);
                sendControlPointHelp(player, session);
            } catch (NumberFormatException e) {
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-number-error"));
            }
            return true;
        }

        if (session.getStep() == ArenaWizardStep.SET_LOOT_MODE) {
            try {
                int count = Math.max(0, Integer.parseInt(msg));
                session.setLootCount(count);
                player.sendMessage(plugin.getLang().color("&a✔ Количество динамических сундуков: &e" + count));
                session.setAwaitingChatInput(false);
                refreshStep(player, session);
                sendLootHelp(player, session);
            } catch (NumberFormatException e) {
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-number-error"));
            }
            return true;
        }

        switch (session.getMobEntryState()) {
            case AWAITING_ID:
                if ("VANILLA".equals(session.getPendingMobType()) || session.getPendingEliteLevel() > 0) {
                    try {
                        org.bukkit.entity.EntityType entity = org.bukkit.entity.EntityType.valueOf(msg.toUpperCase(java.util.Locale.ROOT));
                        if (!entity.isAlive() || !entity.isSpawnable()) throw new IllegalArgumentException();
                        msg = entity.name();
                    } catch (IllegalArgumentException ex) {
                        player.sendMessage(plugin.getLang().color("&cНужен тип живого моба Minecraft, например ZOMBIE или SKELETON."));
                        return true;
                    }
                } else if (!msg.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,95}")) {
                    player.sendMessage(plugin.getLang().color("&cID моба: латиница, цифры, _, - и точка; до 96 символов."));
                    return true;
                }
                for (ArenaWizardSession.MobEntry entry : session.getMobEntries()) {
                    if (entry.getMobId().replace('.', '_').equalsIgnoreCase(msg.replace('.', '_'))) {
                        player.sendMessage(plugin.getLang().color("&cЭтот моб уже добавлен. Используй другой ID."));
                        return true;
                    }
                }
                session.setPendingMobId(msg);
                if (session.getPendingEliteLevel() > 0) {
                    session.setMobEntryState(ArenaWizardSession.MobEntryState.AWAITING_LEVEL);
                    player.sendMessage(plugin.getLang().color("&eВведи уровень элитного моба: 1–1000."));
                    return true;
                }
                if (plugin.getFmmHook().isAvailable() && "VANILLA".equals(session.getPendingMobType())) {
                    session.setMobEntryState(ArenaWizardSession.MobEntryState.AWAITING_MODEL);
                    player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-model"));
                } else {
                    session.setPendingModelId(null);
                    askWaveOrRole(player, session);
                }
                return true;

            case AWAITING_LEVEL:
                try {
                    int level = Integer.parseInt(msg);
                    if (level < 1 || level > 1000) throw new NumberFormatException();
                    session.setPendingEliteLevel(level);
                    askWaveOrRole(player, session);
                } catch (NumberFormatException ex) {
                    player.sendMessage(plugin.getLang().color("&cУровень должен быть целым числом от 1 до 1000."));
                }
                return true;
            case AWAITING_MODEL:
                if (!"-".equals(msg) && !"none".equalsIgnoreCase(msg) && !msg.matches("[A-Za-z0-9_-]{1,96}")) {
                    player.sendMessage(plugin.getLang().color("&cУкажи ID модели FMM или - для обычного вида моба."));
                    return true;
                }
                session.setPendingModelId("-".equals(msg) || "none".equalsIgnoreCase(msg) ? null : msg);
                askWaveOrRole(player, session);
                return true;

            case AWAITING_WAVE:
                try {
                    int wave = Integer.parseInt(msg);
                    if (wave < 0 || wave > 10000) throw new NumberFormatException();
                    session.setPendingWave(wave);
                    session.setMobEntryState(ArenaWizardSession.MobEntryState.AWAITING_BOSS);
                    player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-boss"));
                } catch (NumberFormatException e) {
                    player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-number-error"));
                }
                return true;

            case AWAITING_WEIGHT:
                try {
                    int weight = Integer.parseInt(msg);
                    if (weight < 1 || weight > 10000) throw new NumberFormatException();
                    session.setPendingWeight(weight);
                    addPendingMobAndGoToSpawns(player, session);
                } catch (NumberFormatException e) {
                    player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-number-error"));
                }
                return true;

            case AWAITING_BOSS:
                boolean boss;
                if ("yes".equalsIgnoreCase(msg) || "y".equalsIgnoreCase(msg) || "да".equalsIgnoreCase(msg) || "true".equalsIgnoreCase(msg)) {
                    boss = true;
                } else if ("no".equalsIgnoreCase(msg) || "n".equalsIgnoreCase(msg) || "нет".equalsIgnoreCase(msg) || "false".equalsIgnoreCase(msg) || "-".equals(msg)) {
                    boss = false;
                } else {
                    player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-boss-error"));
                    return true;
                }
                session.setPendingBoss(boss);
                if (boss) addPendingMobAndGoToSpawns(player, session);
                else {
                    session.setMobEntryState(ArenaWizardSession.MobEntryState.AWAITING_WEIGHT);
                    player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-weight"));
                    player.sendMessage(plugin.getLang().color("&7Вес 1–10000: чем он больше, тем чаще выбирается этот обычный моб относительно остальных."));
                }
                return true;

            default:
                return false;
        }
    }

    private void addPendingMobAndGoToSpawns(Player player, ArenaWizardSession session) {
                session.getMobEntries().add(new ArenaWizardSession.MobEntry(
                        session.getPendingMobId(),
                        session.getPendingMobType(),
                        session.getPendingModelId(),
                        session.getPendingWave(),
                        session.getPendingWeight(),
                session.isPendingBoss(), session.getPendingEliteLevel()));
                session.setCurrentSpawnMobId(session.getPendingMobId());
                session.setAwaitingChatInput(false);
                session.setMobEntryState(ArenaWizardSession.MobEntryState.NONE);
                Map<String, String> mobVars = vars("mob", session.getPendingMobId());
                mobVars.put("type", session.getPendingMobType());
        player.sendMessage(plugin.getLang().msgFor(player, session.isPendingBoss()
                        ? "messages.arena-wizard.boss-mob-added"
                        : "messages.arena-wizard.mob-added", mobVars));
                session.setStep(ArenaWizardStep.ADD_SPAWN_POINTS);
                refreshStep(player, session);
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step4"));
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step4-hint"));
    }

    private void askWaveOrRole(Player player, ArenaWizardSession session) {
        if (template(session) == ArenaTemplate.WAVE_SURVIVAL) {
            session.setMobEntryState(ArenaWizardSession.MobEntryState.AWAITING_WAVE);
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-wave"));
        } else {
            session.setPendingWave(0);
            session.setMobEntryState(ArenaWizardSession.MobEntryState.AWAITING_BOSS);
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.chat-boss"));
        }
    }

    public boolean isInWizard(UUID playerId) {
        return sessions.containsKey(playerId);
    }

    public boolean isAwaitingChat(UUID playerId) {
        ArenaWizardSession session = sessions.get(playerId);
        return session != null && session.isAwaitingChatInput();
    }

    public void cancel(Player player) {
        sessions.remove(player.getUniqueId());
        clearHotbar(player);
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.cancelled"));
    }

    private boolean handleSetPos1(Player player, ArenaWizardSession session, int slot) {
        if (slot == 0) {
            session.setPos1(player.getLocation().clone());
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.pos1-set"));
            session.setStep(ArenaWizardStep.SET_POS2);
            refreshStep(player, session);
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step2"));
        }
        return true;
    }

    private boolean handleSetPos2(Player player, ArenaWizardSession session, int slot) {
        if (slot == 0) {
            session.setPos2(player.getLocation().clone());
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.pos2-set"));
            if (isControlTemplate(template(session))) {
                session.setStep(ArenaWizardStep.SET_CONTROL_POINT);
                refreshStep(player, session);
                sendControlPointHelp(player, session);
            } else if (usesLootSetup(session)) {
                goToLootSetup(player, session);
            } else if (usesMobSetup(session)) {
                goToMobSetup(player, session);
            } else {
                finishWizard(player, session);
            }
        }
        return true;
    }

    private boolean handleSetControlPoint(Player player, ArenaWizardSession session, int slot) {
        if (slot == 0) {
            session.setControlPoint(player.getLocation().clone());
            player.sendMessage(plugin.getLang().color("&a✔ Точка удержания поставлена здесь. Радиус: &e" + session.getControlRadius()));
            afterControlPoint(player, session);
        } else if (slot == 1) {
            Location center = centerOf(session.getPos1(), session.getPos2());
            if (center != null) {
                session.setControlPoint(center);
                player.sendMessage(plugin.getLang().color("&a✔ Точка удержания поставлена в центре разлома. Радиус: &e" + session.getControlRadius()));
            }
            afterControlPoint(player, session);
        } else if (slot == 2) {
            session.setAwaitingChatInput(true);
            player.sendMessage(plugin.getLang().color("&eВведи радиус точки удержания, например 5 или 8.5:"));
        }
        return true;
    }

    private void afterControlPoint(Player player, ArenaWizardSession session) {
        if (usesLootSetup(session)) {
            goToLootSetup(player, session);
        } else if (usesMobSetup(session)) {
            goToMobSetup(player, session);
        } else {
            finishWizard(player, session);
        }
    }

    private boolean handleSetLootMode(Player player, ArenaWizardSession session, int slot) {
        if (slot == 0) {
            session.setLootMode("DYNAMIC");
            if (session.getLootCount() < 0) session.setLootCount(defaultLootCount(template(session)));
            player.sendMessage(plugin.getLang().color("&a✔ Лут: динамические сундуки. Количество: &e" + session.getLootCount()));
            afterLootSetup(player, session);
        } else if (slot == 1) {
            session.setLootMode("STATIC");
            player.sendMessage(plugin.getLang().color("&a✔ Лут: статичные сундуки, которые админ поставил внутри разлома."));
            afterLootSetup(player, session);
        } else if (slot == 2) {
            session.setLootMode("DISABLED");
            session.setLootCount(0);
            player.sendMessage(plugin.getLang().color("&e▶ Лут-сундуки отключены для этого разлома."));
            afterLootSetup(player, session);
        } else if (slot == 3) {
            session.setAwaitingChatInput(true);
            player.sendMessage(plugin.getLang().color("&eВведи количество динамических сундуков, например 1, 3 или 5:"));
        } else if (slot == 4) {
            session.setBossLootEnabled(!session.isBossLootEnabled());
            player.sendMessage(plugin.getLang().color(session.isBossLootEnabled()
                    ? "&a✔ Сундук босса включён."
                    : "&e▶ Сундук босса отключён."));
            refreshStep(player, session);
            sendLootHelp(player, session);
        }
        return true;
    }

    private void afterLootSetup(Player player, ArenaWizardSession session) {
        if (usesMobSetup(session)) {
            goToMobSetup(player, session);
        } else {
            finishWizard(player, session);
        }
    }

    private void goToLootSetup(Player player, ArenaWizardSession session) {
        session.setStep(ArenaWizardStep.SET_LOOT_MODE);
        if (session.getLootMode() == null) {
            session.setLootMode(defaultLootMode(template(session)));
            session.setLootCount(defaultLootCount(template(session)));
            session.setBossLootEnabled(template(session).isBossRecommended());
        }
        refreshStep(player, session);
        sendLootHelp(player, session);
    }

    private void goToMobSetup(Player player, ArenaWizardSession session) {
        session.setStep(ArenaWizardStep.ADD_MOB_POOL);
        refreshStep(player, session);
        showMobStepHelp(player);
    }

    private boolean handleAddSpawnPoints(Player player, ArenaWizardSession session, int slot) {
        if (slot == 0) {
            session.addSpawnForCurrentMob(player.getLocation().clone());
            Map<String, String> spawnVars = vars("count", String.valueOf(session.getCurrentMobSpawnCount()));
            String mobId = session.getCurrentSpawnMobId();
            spawnVars.put("mob", mobId == null || mobId.isEmpty() ? "-" : mobId);
            player.sendMessage(plugin.getLang().msgFor(player, session.isCurrentSpawnMobBoss()
                    ? "messages.arena-wizard.boss-spawn-added"
                    : "messages.arena-wizard.spawn-added", spawnVars));
        } else if (slot == 1) {
            session.setStep(ArenaWizardStep.ADD_MOB_POOL);
            session.setCurrentSpawnMobId(null);
            refreshStep(player, session);
            showMobStepHelp(player);
        }
        return true;
    }

    private boolean handleAddMobPool(Player player, ArenaWizardSession session, int slot) {
        if (slot == 0) {
            startMobEntry(player, session, "VANILLA");
        } else if (slot == 1) {
            startMobEntry(player, session, "ELITEMOBS");
        } else if (slot == 2) {
            session.setStep(ArenaWizardStep.SET_MAX_MOBS);
            session.setAwaitingChatInput(true);
            refreshStep(player, session);
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step5-maxmobs"));
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step5-hotbar"));
        } else if (slot == 3) {
            startMobEntry(player, session, "MYTHICMOBS");
        } else if (slot == 4) {
            startMobEntry(player, session, "ELITEMOBS_NORMAL");
        }
        return true;
    }

    private boolean handleSetMaxMobs(Player player, ArenaWizardSession session, int slot) {
        if (slot == 0) {
            session.setMaxMobs(template(session).getDefaultMaxMobs());
            session.setAwaitingChatInput(false);
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.maxmobs-set",
                    vars("count", String.valueOf(session.getMaxMobs()))));
            session.setStep(ArenaWizardStep.SET_SCALE_MOBS);
            session.setAwaitingChatInput(true);
            refreshStep(player, session);
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step6-scale"));
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step6-hotbar"));
        }
        return true;
    }

    private boolean handleSetScaleMobs(Player player, ArenaWizardSession session, int slot) {
        if (slot == 0) {
            session.setScaleMobsPerPlayer(template(session).getDefaultScaleMobsPerPlayer());
            session.setAwaitingChatInput(false);
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.scale-set",
                    vars("count", String.valueOf(session.getScaleMobsPerPlayer()))));
            finishWizard(player, session);
        }
        return true;
    }

    private void startMobEntry(Player player, ArenaWizardSession session, String type) {
        boolean normalElite = "ELITEMOBS_NORMAL".equals(type);
        if (normalElite) type = "ELITEMOBS";
        if ("MYTHICMOBS".equals(type) && !plugin.getMythicMobsHook().isAvailable()) {
            player.sendMessage(plugin.getLang().color("&cДля этого источника нужен подключённый MythicMobs."));
            return;
        }
        if ("ELITEMOBS".equalsIgnoreCase(type) && !plugin.getEliteMobsHook().isAvailable()) {
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.em-required"));
            return;
        }
        session.setPendingMobType(type);
        session.setPendingEliteLevel(normalElite ? 10 : 0);
        session.setPendingMobId(null);
        session.setPendingModelId(null);
        session.setPendingWave(0);
        session.setPendingWeight(1);
        session.setPendingBoss(false);
        session.setAwaitingChatInput(true);
        session.setMobEntryState(ArenaWizardSession.MobEntryState.AWAITING_ID);

        player.sendMessage("");
        player.sendMessage(plugin.getLang().color("&e" + ("MYTHICMOBS".equals(type)
                ? "Введи внутренний ID моба MythicMobs. Модель и навыки задаются в его конфигурации."
                : normalElite ? "Введи вид элитного моба Minecraft, например ZOMBIE. Затем выбери уровень; файл не нужен."
                : "ELITEMOBS".equals(type) ? "Введи имя файла моба EliteMobs с .yml. Это может быть обычный моб или босс; роль выберешь дальше."
                : "Введи тип моба Minecraft, например ZOMBIE или SKELETON.")));
    }

    private void handleSkip(Player player, ArenaWizardSession session) {
        switch (session.getStep()) {
            case SET_POS1:
                session.setStep(ArenaWizardStep.SET_POS2);
                refreshStep(player, session);
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.skip-pos1"));
                return;
            case SET_POS2:
                if (isControlTemplate(template(session))) {
                    session.setStep(ArenaWizardStep.SET_CONTROL_POINT);
                    refreshStep(player, session);
                    player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.skip-pos2"));
                    sendControlPointHelp(player, session);
                } else if (usesLootSetup(session)) {
                    goToLootSetup(player, session);
                    player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.skip-pos2"));
                } else if (usesMobSetup(session)) {
                    goToMobSetup(player, session);
                    player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.skip-pos2"));
                } else {
                    finishWizard(player, session);
                }
                return;
            case SET_CONTROL_POINT:
                session.setControlPoint(centerOf(session.getPos1(), session.getPos2()));
                player.sendMessage(plugin.getLang().color("&e▶ Точка удержания поставлена в центр разлома."));
                afterControlPoint(player, session);
                return;
            case SET_LOOT_MODE:
                player.sendMessage(plugin.getLang().color("&e▶ Настройки лута оставлены по умолчанию."));
                afterLootSetup(player, session);
                return;
            case ADD_SPAWN_POINTS:
                session.setStep(ArenaWizardStep.ADD_MOB_POOL);
                session.setCurrentSpawnMobId(null);
                refreshStep(player, session);
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.skip-spawns"));
                showMobStepHelp(player);
                return;
            case ADD_MOB_POOL:
                session.setStep(ArenaWizardStep.SET_MAX_MOBS);
                session.setAwaitingChatInput(true);
                refreshStep(player, session);
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.skip-mobs"));
                return;
            case SET_MAX_MOBS:
                session.setAwaitingChatInput(true);
                session.setStep(ArenaWizardStep.SET_SCALE_MOBS);
                refreshStep(player, session);
                player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step6-scale"));
                return;
            case SET_SCALE_MOBS:
                session.setAwaitingChatInput(false);
                finishWizard(player, session);
                return;
            default:
                break;
        }
    }

    private void handleBack(Player player, ArenaWizardSession session) {
        if (session.isAwaitingChatInput()) {
            session.setAwaitingChatInput(false);
            session.setMobEntryState(ArenaWizardSession.MobEntryState.NONE);
        }
        if (!session.goBack()) {
            player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.back-nowhere"));
            return;
        }
        refreshStep(player, session);
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.back-to",
                vars("step", stepName(session.getStep()))));
        if (session.getStep() == ArenaWizardStep.SET_MAX_MOBS
                || session.getStep() == ArenaWizardStep.SET_SCALE_MOBS)
            session.setAwaitingChatInput(true);
        if (session.getStep() == ArenaWizardStep.ADD_MOB_POOL) showMobStepHelp(player);
        if (session.getStep() == ArenaWizardStep.SET_CONTROL_POINT) sendControlPointHelp(player, session);
        if (session.getStep() == ArenaWizardStep.SET_LOOT_MODE) sendLootHelp(player, session);
    }

    private void finishWizard(Player player, ArenaWizardSession session) {
        if (!saveArena(session)) {
            player.sendMessage(plugin.getLang().color("&cАрену сохранить не удалось. Настройки остаются в текущем мастере; проверь файл и повтори завершение."));
            return;
        }
        session.setStep(ArenaWizardStep.DONE);
        clearHotbar(player);
        sessions.remove(player.getUniqueId());
        plugin.getArenaManager().reloadArenas();

        player.sendMessage("");
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.finished",
                arenaVars(session.getArenaId())));
        player.sendMessage(plugin.getLang().color("&7Шаблон разлома: &e" + templateName(session)));
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.finished-spawns",
                vars("count", String.valueOf(session.getSpawnPointCount()))));
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.finished-mobs",
                vars("count", String.valueOf(session.getMobEntries().size()))));
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.finished-maxmobs",
                vars("count", String.valueOf(session.getMaxMobs()))));
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.finished-scale",
                vars("count", String.valueOf(session.getScaleMobsPerPlayer()))));
        sendPostFinishHint(player, session);
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.finished-hint",
                arenaVars(session.getArenaId())));
        player.sendMessage("");
    }

    private boolean saveArena(ArenaWizardSession session) {
        java.io.File file = new java.io.File(plugin.getDataFolder(), "arenas.yml");
        org.bukkit.configuration.file.YamlConfiguration cfg;
        try {
            cfg = file.exists() ? me.reil.voidrift.config.StrictYaml.load(file)
                    : new org.bukkit.configuration.file.YamlConfiguration();
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().severe("Cannot read arenas.yml: " + ex.getMessage());
            return false;
        }

        String path = "arenas." + session.getArenaId();
        cfg.set(path, null);
        cfg.set(path + ".template", template(session).name());
        cfg.set(path + ".settings.world", session.getWorldName());
        cfg.set(path + ".settings.max-mobs", session.getMaxMobs());
        cfg.set(path + ".settings.scale-mobs-per-player", session.getScaleMobsPerPlayer());
        saveTemplateSpawnDefaults(cfg, path, template(session));
        cfg.set(path + ".settings.spawning.boss-fight.spawn-boss-on-start", true);
        cfg.set(path + ".settings.spawning.boss-fight.boss-count", 0);
        cfg.set(path + ".settings.spawning.boss-fight.initial-minions-min", 5);
        cfg.set(path + ".settings.spawning.boss-fight.initial-minions-max", 12);
        cfg.set(path + ".settings.spawning.boss-fight.minions-per-cycle-min", 1);
        cfg.set(path + ".settings.spawning.boss-fight.minions-per-cycle-max", 6);

        if (session.getPos1() != null) {
            cfg.set(path + ".bounds.pos1.x", session.getPos1().getX());
            cfg.set(path + ".bounds.pos1.y", session.getPos1().getY());
            cfg.set(path + ".bounds.pos1.z", session.getPos1().getZ());
        }
        if (session.getPos2() != null) {
            cfg.set(path + ".bounds.pos2.x", session.getPos2().getX());
            cfg.set(path + ".bounds.pos2.y", session.getPos2().getY());
            cfg.set(path + ".bounds.pos2.z", session.getPos2().getZ());
        }

        for (Map.Entry<String, List<Location>> entry : session.getMobSpawnPoints().entrySet()) {
            int idx = 1;
            for (Location loc : entry.getValue()) {
                String spPath = path + ".spawns.by-mob." + entry.getKey().replace('.', '_') + ".sp" + idx;
                cfg.set(spPath + ".x", loc.getX());
                cfg.set(spPath + ".y", loc.getY());
                cfg.set(spPath + ".z", loc.getZ());
                idx++;
            }
        }

        List<Map<String, Object>> poolList = new ArrayList<Map<String, Object>>();
        for (ArenaWizardSession.MobEntry entry : session.getMobEntries()) {
            Map<String, Object> mob = new LinkedHashMap<String, Object>();
            mob.put("mob-id", entry.getMobId());
            mob.put("mob-type", entry.getMobType());
            if (entry.getEliteLevel() > 0) mob.put("elite-level", entry.getEliteLevel());
            if (entry.getModelId() != null && !entry.getModelId().isEmpty()) {
                mob.put("model", entry.getModelId());
            }
            mob.put("weight", entry.getWeight());
            mob.put("wave", entry.getWave());
            if (entry.isBoss()) {
                mob.put("boss", true);
            }
            poolList.add(mob);
        }
        cfg.set(path + ".mobs.list", poolList);

        cfg.set(path + ".modifiers.mode", "DISABLED");
        saveTemplateLootDefaults(cfg, path, template(session), session);
        saveTemplateControlDefaults(cfg, path, session);

        try {
            me.reil.voidrift.config.YamlFiles.save(file, cfg);
            return true;
        } catch (java.io.IOException e) {
            plugin.getLogger().severe("Failed to save arenas.yml: " + e.getMessage());
            return false;
        }
    }

    private void showMobStepHelp(Player player) {
        player.sendMessage("");
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step3"));
        ArenaTemplate template = template(sessions.get(player.getUniqueId()));
        if (template.isBossRecommended()) {
            player.sendMessage(plugin.getLang().color("&7Этому шаблону нужен босс: когда мастер спросит 'Это босс?', ответь &eyes&7."));
            player.sendMessage(plugin.getLang().color("&7Одна точка босса = он всегда появится там. Несколько точек = точка выбирается случайно."));
        }
        if (template == ArenaTemplate.BOSS_RUSH) {
            player.sendMessage(plugin.getLang().color("&7Босс-раш: добавь несколько мобов с &eboss=yes&7. Каждый такой босс появится один раз."));
        }
        if (template == ArenaTemplate.DUNGEON_RUN) {
            player.sendMessage(plugin.getLang().color("&7Данж: добавь обычных мобов и хотя бы одного босса для финальной стадии."));
        }
        player.sendMessage(plugin.getLang().msgFor(player, "messages.arena-wizard.step3-hotbar"));
        player.sendMessage(plugin.getLang().color("&7Дополнительно: слот 4 — MythicMobs. Источник можно выбирать заново для каждого моба."));
        player.sendMessage(plugin.getLang().msgFor(player, plugin.getEliteMobsHook().isAvailable()
                ? "messages.arena-wizard.step4-em-available"
                : "messages.arena-wizard.step4-em-missing"));
        player.sendMessage(plugin.getLang().msgFor(player, plugin.getFmmHook().isAvailable()
                ? "messages.arena-wizard.step4-fmm-available"
                : "messages.arena-wizard.step4-fmm-missing"));
    }

    private void sendControlPointHelp(Player player, ArenaWizardSession session) {
        player.sendMessage("");
        player.sendMessage(plugin.getLang().color("&eШаг 3: настрой точку удержания."));
        player.sendMessage(plugin.getLang().color("&7Зелёный = поставить точку на твоей позиции."));
        player.sendMessage(plugin.getLang().color("&7Жёлтый = поставить точку в центр разлома."));
        player.sendMessage(plugin.getLang().color("&7Синий = изменить радиус. Сейчас радиус: &e" + session.getControlRadius()));
        player.sendMessage(plugin.getLang().color("&7Оранжевый = пропустить и использовать центр."));
    }

    private void sendLootHelp(Player player, ArenaWizardSession session) {
        player.sendMessage("");
        player.sendMessage(plugin.getLang().color("&eШаг лута: выбери, как в этом разломе будут работать сундуки."));
        player.sendMessage(plugin.getLang().color("&aЗелёный &7= динамические сундуки сами появляются в безопасных местах."));
        player.sendMessage(plugin.getLang().color("&eЖёлтый &7= статичные сундуки, которые ты сам поставил внутри разлома."));
        player.sendMessage(plugin.getLang().color("&cКрасный &7= отключить обычные лут-сундуки."));
        player.sendMessage(plugin.getLang().color("&bСиний &7= изменить количество динамических сундуков. Сейчас: &e" + session.getLootCount()));
        if (template(session).isBossRecommended()) {
            player.sendMessage(plugin.getLang().color("&5Фиолетовый &7= включить/выключить сундук босса. Сейчас: "
                    + (session.isBossLootEnabled() ? "&aвключён" : "&cвыключен")));
        }
    }

    private void saveTemplateSpawnDefaults(org.bukkit.configuration.file.YamlConfiguration cfg, String path, ArenaTemplate template) {
        if (template == ArenaTemplate.BOSS_FIGHT || template == ArenaTemplate.BOSS_RUSH) {
            cfg.set(path + ".settings.spawning.interval-seconds", 2);
            cfg.set(path + ".settings.spawning.initial-min", 4);
            cfg.set(path + ".settings.spawning.initial-max", 8);
            cfg.set(path + ".settings.spawning.per-cycle-min", 1);
            cfg.set(path + ".settings.spawning.per-cycle-max", 4);
            cfg.set(path + ".settings.spawning.boss-fight.spawn-boss-on-start", true);
            cfg.set(path + ".settings.spawning.boss-fight.boss-count", 0);
            cfg.set(path + ".settings.spawning.boss-fight.initial-minions-min", 5);
            cfg.set(path + ".settings.spawning.boss-fight.initial-minions-max", 12);
            cfg.set(path + ".settings.spawning.boss-fight.minions-per-cycle-min", 1);
            cfg.set(path + ".settings.spawning.boss-fight.minions-per-cycle-max", 6);
            return;
        }

        if (template == ArenaTemplate.WAVE_SURVIVAL || template == ArenaTemplate.DUNGEON_RUN || template == ArenaTemplate.COMBAT || template == ArenaTemplate.CUSTOM) {
            cfg.set(path + ".settings.spawning.interval-seconds", 2);
            cfg.set(path + ".settings.spawning.initial-min", 6);
            cfg.set(path + ".settings.spawning.initial-max", 14);
            cfg.set(path + ".settings.spawning.per-cycle-min", 2);
            cfg.set(path + ".settings.spawning.per-cycle-max", 7);
        } else {
            cfg.set(path + ".settings.spawning.interval-seconds", 2);
            cfg.set(path + ".settings.spawning.initial-min", 0);
            cfg.set(path + ".settings.spawning.initial-max", 0);
            cfg.set(path + ".settings.spawning.per-cycle-min", 0);
            cfg.set(path + ".settings.spawning.per-cycle-max", 0);
        }

        cfg.set(path + ".settings.spawning.boss-fight.spawn-boss-on-start", true);
        cfg.set(path + ".settings.spawning.boss-fight.boss-count", 0);
        cfg.set(path + ".settings.spawning.boss-fight.initial-minions-min", 0);
        cfg.set(path + ".settings.spawning.boss-fight.initial-minions-max", 0);
        cfg.set(path + ".settings.spawning.boss-fight.minions-per-cycle-min", 0);
        cfg.set(path + ".settings.spawning.boss-fight.minions-per-cycle-max", 0);
    }

    private void saveTemplateLootDefaults(org.bukkit.configuration.file.YamlConfiguration cfg, String path, ArenaTemplate template) {
        saveTemplateLootDefaults(cfg, path, template, null);
    }

    private void saveTemplateLootDefaults(org.bukkit.configuration.file.YamlConfiguration cfg, String path, ArenaTemplate template, ArenaWizardSession session) {
        boolean loot = template.isLootRecommended();
        String mode = session != null && session.getLootMode() != null ? session.getLootMode() : (loot ? "DYNAMIC" : "DISABLED");
        int count = session != null && session.getLootCount() >= 0 ? session.getLootCount() : defaultLootCount(template);
        boolean bossLoot = session != null ? session.isBossLootEnabled() : template.isBossRecommended();
        if ("DISABLED".equalsIgnoreCase(mode)) {
            loot = false;
            count = 0;
        } else if ("STATIC".equalsIgnoreCase(mode) || "DYNAMIC".equalsIgnoreCase(mode)) {
            loot = true;
        }
        cfg.set(path + ".loot.random.enabled", loot);
        cfg.set(path + ".loot.random.mode", mode);
        cfg.set(path + ".loot.random.count", count);
        cfg.set(path + ".loot.random.attempts", 80);
        cfg.set(path + ".loot.boss.enabled", bossLoot);
        cfg.set(path + ".loot.boss.mode", "CHEST");
        cfg.set(path + ".loot.boss.safe-location", true);
        cfg.set(path + ".loot.cleanup-delay-seconds", 60);
    }

    private void saveTemplateControlDefaults(org.bukkit.configuration.file.YamlConfiguration cfg, String path, ArenaWizardSession session) {
        ArenaTemplate template = template(session);
        if (!isControlTemplate(template)) {
            cfg.set(path + ".control.points", null);
            return;
        }
        Location point = session.getControlPoint() != null ? session.getControlPoint() : centerOf(session.getPos1(), session.getPos2());
        if (point == null) return;
        cfg.set(path + ".control.points.main.x", point.getX());
        cfg.set(path + ".control.points.main.y", point.getY());
        cfg.set(path + ".control.points.main.z", point.getZ());
        cfg.set(path + ".control.points.main.radius", session.getControlRadius());
    }

    private Location centerOf(Location a, Location b) {
        if (a == null || b == null || a.getWorld() == null) return null;
        return new Location(a.getWorld(), (a.getX() + b.getX()) / 2.0D, (a.getY() + b.getY()) / 2.0D, (a.getZ() + b.getZ()) / 2.0D);
    }

    private void refreshStep(Player player, ArenaWizardSession session) {
        clearHotbar(player);
        giveStepItems(player, session);
        player.sendMessage(plugin.getLang().color("&eНастройка арены: &f" + stepName(session.getStep())
                + " &7· изменения выполняются правой кнопкой мыши"));
        if (session.getStep() == ArenaWizardStep.SET_POS1)
            player.sendMessage(plugin.getLang().color("&7Отметь нижний угол всего объёма арены, затем противоположный верхний угол."));
        if (session.getStep() == ArenaWizardStep.SET_POS2)
            player.sendMessage(plugin.getLang().color("&7Второй угол должен охватывать высоту арены и места появления мобов."));
        if (session.getStep() == ArenaWizardStep.ADD_SPAWN_POINTS)
            player.sendMessage(plugin.getLang().color("&7Сейчас задаются места появления: &f" + session.getCurrentSpawnMobId()
                    + "&7. Можно добавить несколько точек, затем нажать «Далее»."));
    }

    private void giveStepItems(Player player, ArenaWizardSession session) {
        switch (session.getStep()) {
            case SELECT_TEMPLATE:
                giveTemplateItems(player, session);
                if (hasNextTemplatePage(session)) {
                    player.getInventory().setItem(6, makeItem(Material.LIME_CONCRETE, "&aСледующая страница"));
                }
                if (session.getTemplatePage() > 0) {
                    player.getInventory().setItem(7, makeItem(Material.GRAY_CONCRETE, "&7Прошлая страница"));
                }
                player.getInventory().setItem(8, makeItem(Material.RED_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-cancel")));
                break;
            case SET_POS1:
            case SET_POS2:
                player.getInventory().setItem(0, makeItem(Material.LIME_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-confirm")));
                player.getInventory().setItem(6, makeItem(Material.ORANGE_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-skip")));
                player.getInventory().setItem(7, makeItem(Material.GRAY_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-back")));
                player.getInventory().setItem(8, makeItem(Material.RED_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-cancel")));
                break;
            case SET_CONTROL_POINT:
                player.getInventory().setItem(0, makeItem(Material.LIME_CONCRETE, "&aПоставить точку здесь"));
                player.getInventory().setItem(1, makeItem(Material.YELLOW_CONCRETE, "&eТочка в центр разлома"));
                player.getInventory().setItem(2, makeItem(Material.LIGHT_BLUE_CONCRETE, "&bИзменить радиус"));
                player.getInventory().setItem(6, makeItem(Material.ORANGE_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-skip")));
                player.getInventory().setItem(7, makeItem(Material.GRAY_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-back")));
                player.getInventory().setItem(8, makeItem(Material.RED_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-cancel")));
                break;
            case SET_LOOT_MODE:
                player.getInventory().setItem(0, makeItem(Material.LIME_CONCRETE, "&aДинамические сундуки"));
                player.getInventory().setItem(1, makeItem(Material.YELLOW_CONCRETE, "&eСтатичные сундуки"));
                player.getInventory().setItem(2, makeItem(Material.RED_CONCRETE, "&cОтключить лут"));
                player.getInventory().setItem(3, makeItem(Material.LIGHT_BLUE_CONCRETE, "&bКоличество сундуков"));
                if (template(session).isBossRecommended()) {
                    player.getInventory().setItem(4, makeItem(Material.PURPLE_CONCRETE, session.isBossLootEnabled()
                            ? "&5Сундук босса: &aвкл"
                            : "&5Сундук босса: &cвыкл"));
                }
                player.getInventory().setItem(6, makeItem(Material.ORANGE_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-skip")));
                player.getInventory().setItem(7, makeItem(Material.GRAY_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-back")));
                player.getInventory().setItem(8, makeItem(Material.RED_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-cancel")));
                break;
            case ADD_SPAWN_POINTS:
                player.getInventory().setItem(0, makeItem(Material.LIME_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-add-spawn")));
                player.getInventory().setItem(1, makeItem(Material.YELLOW_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-next")));
                player.getInventory().setItem(6, makeItem(Material.ORANGE_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-skip")));
                player.getInventory().setItem(7, makeItem(Material.GRAY_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-back")));
                player.getInventory().setItem(8, makeItem(Material.RED_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-cancel")));
                break;
            case ADD_MOB_POOL:
                player.getInventory().setItem(0, makeItem(Material.ZOMBIE_HEAD, plugin.getLang().msg("messages.arena-wizard.btn-add-vanilla")));
                player.getInventory().setItem(1, makeItem(Material.WITHER_SKELETON_SKULL, plugin.getLang().msg("messages.arena-wizard.btn-add-elitemob")));
                player.getInventory().setItem(2, makeItem(Material.YELLOW_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-next")));
                player.getInventory().setItem(3, makeItem(Material.DRAGON_HEAD, "&dДобавить моба MythicMobs"));
                player.getInventory().setItem(4, makeItem(Material.SKELETON_SKULL, "&eОбычный моб EliteMobs: вид и уровень"));
                player.getInventory().setItem(6, makeItem(Material.ORANGE_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-skip")));
                player.getInventory().setItem(7, makeItem(Material.GRAY_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-back")));
                player.getInventory().setItem(8, makeItem(Material.RED_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-cancel")));
                break;
            case SET_MAX_MOBS:
                player.getInventory().setItem(0, makeItem(Material.LIME_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-default-15")));
                player.getInventory().setItem(6, makeItem(Material.ORANGE_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-skip")));
                player.getInventory().setItem(7, makeItem(Material.GRAY_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-back")));
                player.getInventory().setItem(8, makeItem(Material.RED_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-cancel")));
                break;
            case SET_SCALE_MOBS:
                player.getInventory().setItem(0, makeItem(Material.LIME_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-default-scale")));
                player.getInventory().setItem(6, makeItem(Material.ORANGE_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-skip")));
                player.getInventory().setItem(7, makeItem(Material.GRAY_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-back")));
                player.getInventory().setItem(8, makeItem(Material.RED_CONCRETE, plugin.getLang().msg("messages.arena-wizard.btn-cancel")));
                break;
            default:
                break;
        }
    }

    private void clearHotbar(Player player) {
        for (int i = 0; i < 9; i++) {
            player.getInventory().setItem(i, null);
        }
    }

    private ItemStack makeItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(plugin.getLang().color(name));
            item.setItemMeta(meta);
        }
        return item;
    }

    private String stepName(ArenaWizardStep step) {
        switch (step) {
            case SELECT_TEMPLATE: return "select template";
            case SET_POS1: return plugin.getLang().msg("messages.arena-wizard.step-pos1");
            case SET_POS2: return plugin.getLang().msg("messages.arena-wizard.step-pos2");
            case SET_CONTROL_POINT: return "точка удержания";
            case SET_LOOT_MODE: return "настройка лута";
            case ADD_SPAWN_POINTS: return plugin.getLang().msg("messages.arena-wizard.step-spawns");
            case ADD_MOB_POOL: return plugin.getLang().msg("messages.arena-wizard.step-mobs");
            case SET_MAX_MOBS: return plugin.getLang().msg("messages.arena-wizard.step-maxmobs");
            case SET_SCALE_MOBS: return plugin.getLang().msg("messages.arena-wizard.step-scale");
            default: return step.name();
        }
    }

    private Map<String, String> vars(String key, String value) {
        Map<String, String> vars = new HashMap<String, String>();
        vars.put(key, value);
        return vars;
    }

    private Map<String, String> arenaVars(String arenaId) {
        Map<String, String> vars = new HashMap<String, String>();
        vars.put("zone", arenaId);
        vars.put("arena", arenaId);
        return vars;
    }

    private ArenaTemplate template(ArenaWizardSession session) {
        return session == null || session.getTemplate() == null ? ArenaTemplate.COMBAT : session.getTemplate();
    }

    private String templateName(ArenaWizardSession session) {
        ArenaTemplate template = template(session);
        return template.name() + " (" + template.getDisplayName() + ")";
    }

    private boolean usesMobSetup(ArenaWizardSession session) {
        return template(session).usesMobSetup();
    }

    private boolean usesLootSetup(ArenaWizardSession session) {
        ArenaTemplate template = template(session);
        return template.isLootRecommended() || template.isBossRecommended();
    }

    private String defaultLootMode(ArenaTemplate template) {
        if (template == ArenaTemplate.LOOT_HUNT || template == ArenaTemplate.EXTRACTION || template == ArenaTemplate.DUNGEON_RUN) {
            return "DYNAMIC";
        }
        if (template == ArenaTemplate.BOSS_FIGHT || template == ArenaTemplate.BOSS_RUSH) {
            return "DISABLED";
        }
        return template.isLootRecommended() ? "DYNAMIC" : "DISABLED";
    }

    private int defaultLootCount(ArenaTemplate template) {
        if (template == ArenaTemplate.EXTRACTION) return 1;
        if (template == ArenaTemplate.LOOT_HUNT) return 5;
        if (template == ArenaTemplate.DUNGEON_RUN) return 3;
        if (template == ArenaTemplate.BOSS_RUSH) return 2;
        return template.isLootRecommended() ? 3 : 0;
    }

    private void giveTemplateItems(Player player, ArenaWizardSession session) {
        int start = session.getTemplatePage() * TEMPLATE_PAGE_SIZE;
        for (int slot = 0; slot < TEMPLATE_PAGE_SIZE; slot++) {
            int index = start + slot;
            if (index >= TEMPLATE_ORDER.length) break;
            ArenaTemplate template = TEMPLATE_ORDER[index];
            player.getInventory().setItem(slot, makeItem(templateMaterial(template),
                    templateColor(template) + template.name() + " &7- &f" + template.getDisplayName()));
        }
    }

    private ArenaTemplate templateBySlot(ArenaWizardSession session, int slot) {
        if (session == null || slot < 0 || slot >= TEMPLATE_PAGE_SIZE) return null;
        int index = (session.getTemplatePage() * TEMPLATE_PAGE_SIZE) + slot;
        if (index < 0 || index >= TEMPLATE_ORDER.length) return null;
        return TEMPLATE_ORDER[index];
    }

    private boolean hasNextTemplatePage(ArenaWizardSession session) {
        if (session == null) return false;
        return (session.getTemplatePage() + 1) * TEMPLATE_PAGE_SIZE < TEMPLATE_ORDER.length;
    }

    private int templatePageCount() {
        return (int) Math.ceil(TEMPLATE_ORDER.length / (double) TEMPLATE_PAGE_SIZE);
    }

    private Material templateMaterial(ArenaTemplate template) {
        switch (template) {
            case COMBAT: return Material.IRON_SWORD;
            case WAVE_SURVIVAL: return Material.ZOMBIE_HEAD;
            case BOSS_FIGHT: return Material.WITHER_SKELETON_SKULL;
            case BOSS_RUSH: return Material.NETHER_STAR;
            case DUNGEON_RUN: return Material.MAP;
            case RESOURCE_RACE: return Material.DIAMOND_PICKAXE;
            case PVP_ARENA: return Material.DIAMOND_SWORD;
            case CAPTURE_POINT: return Material.BEACON;
            case CAPTURE_POINT_PVE: return Material.SPAWNER;
            case KING_OF_THE_HILL: return Material.GOLDEN_HELMET;
            case LOOT_HUNT: return Material.CHEST;
            case EXTRACTION: return Material.ENDER_EYE;
            case TIMED_CHALLENGE: return Material.CLOCK;
            case ESCORT: return Material.LEAD;
            case CUSTOM: return Material.WRITABLE_BOOK;
            default: return Material.PAPER;
        }
    }

    private String templateColor(ArenaTemplate template) {
        switch (template) {
            case COMBAT:
            case WAVE_SURVIVAL: return "&a";
            case BOSS_FIGHT:
            case BOSS_RUSH: return "&c";
            case DUNGEON_RUN:
            case CUSTOM: return "&d";
            case RESOURCE_RACE: return "&b";
            case PVP_ARENA:
            case KING_OF_THE_HILL: return "&4";
            case CAPTURE_POINT_PVE:
            case CAPTURE_POINT: return "&e";
            case LOOT_HUNT:
            case EXTRACTION: return "&6";
            case TIMED_CHALLENGE: return "&f";
            case ESCORT: return "&9";
            default: return "&7";
        }
    }

    private void sendTemplateHelp(Player player) {
        ArenaWizardSession session = sessions.get(player.getUniqueId());
        int page = session == null ? 0 : session.getTemplatePage();
        int total = templatePageCount();
        player.sendMessage(plugin.getLang().color("&eШаг 1: выбери конкретный тип разлома."));
        player.sendMessage(plugin.getLang().color("&7Теперь каждый тип отдельной кнопкой, без общих предметов."));
        player.sendMessage(plugin.getLang().color("&7Страница: &e" + (page + 1) + "&7/&e" + total));
        player.sendMessage(plugin.getLang().color("&7Кнопки 6/7 переключают страницы, если они доступны."));
    }

    private void sendTemplateSelected(Player player, ArenaWizardSession session) {
        ArenaTemplate template = template(session);
        player.sendMessage(plugin.getLang().color("&aТип разлома: &e" + template.name() + " &7- " + template.getDisplayName()));
        sendTemplateSpecificHelp(player, session, template);
    }

    private void sendPostFinishHint(Player player, ArenaWizardSession session) {
        ArenaTemplate template = template(session);
        if (isControlTemplate(template)) {
            player.sendMessage(plugin.getLang().color("&eПодсказка: &7точка удержания создана в центре разлома."));
            player.sendMessage(plugin.getLang().color("&7Изменить: &f/riftadmin rift " + session.getArenaId() + " control add main 6"));
            player.sendMessage(plugin.getLang().color("&7Удалить точку: &f/riftadmin rift " + session.getArenaId() + " control remove main"));
        } else if (template == ArenaTemplate.LOOT_HUNT) {
            player.sendMessage(plugin.getLang().color("&eПодсказка: &7лут-сундуки включены. Для STATIC поставь сундуки внутри границ разлома."));
        } else if (template == ArenaTemplate.EXTRACTION) {
            player.sendMessage(plugin.getLang().color("&eПодсказка: &7создай EXTRACTION событие и поставь портал выхода с id &fexit&7."));
        }
    }

    private void sendTemplateSpecificHelp(Player player, ArenaWizardSession session, ArenaTemplate template) {
        switch (template) {
            case COMBAT:
                player.sendMessage(plugin.getLang().color("&7Обычный PvE разлом: границы + мобы + лимиты спавна."));
                break;
            case WAVE_SURVIVAL:
                player.sendMessage(plugin.getLang().color("&7Волны: границы + мобы. &ewave: 0&7 = все волны, &ewave: 3&7 = только 3 волна."));
                break;
            case BOSS_FIGHT:
                player.sendMessage(plugin.getLang().color("&7Босс-файт: добавь босса через &eboss=yes&7 и при желании обычных миньонов."));
                player.sendMessage(plugin.getLang().color("&7Одна точка босса = статично, несколько точек = рандомная точка."));
                break;
            case BOSS_RUSH:
                player.sendMessage(plugin.getLang().color("&7Босс-раш: добавь несколько мобов с &eboss=yes&7. Они будут идти по очереди."));
                break;
            case PVP_ARENA:
                player.sendMessage(plugin.getLang().color("&7PvP разлом: мобы не нужны. Мастер настроит только границы разлома."));
                player.sendMessage(plugin.getLang().color("&7Очки/убийства настраиваются в событии PVP_ARENA."));
                break;
            case CAPTURE_POINT:
                player.sendMessage(plugin.getLang().color("&7Удержание точки: мобы не обязательны. После границ мастер создаст точку в центре."));
                player.sendMessage(plugin.getLang().color("&7Вариант без мобов: подходит для PvP или спокойного удержания."));
                break;
            case CAPTURE_POINT_PVE:
                player.sendMessage(plugin.getLang().color("&7Удержание точки + мобы: мастер создаст точку и попросит настроить мобов."));
                player.sendMessage(plugin.getLang().color("&7Подходит для режима, где участники вместе отбиваются от мобов."));
                break;
            case KING_OF_THE_HILL:
                player.sendMessage(plugin.getLang().color("&7Царь горы: одна точка, обычно PvP. Если на точке несколько игроков — очки могут стопаться."));
                break;
            case RESOURCE_RACE:
                player.sendMessage(plugin.getLang().color("&7Сбор ресурсов: мобы не нужны. Игроки получают очки за добычу/предметы."));
                break;
            case LOOT_HUNT:
                player.sendMessage(plugin.getLang().color("&7Поиск лута: мобы не нужны. Настраиваются сундуки и лут разлома."));
                break;
            case EXTRACTION:
                player.sendMessage(plugin.getLang().color("&7Extraction: игрок берёт артефакт из сундука и выходит через портал exit."));
                break;
            case DUNGEON_RUN:
                player.sendMessage(plugin.getLang().color("&7Данж: мобы + лут + цепочка целей. Хорошо подходит для комнат."));
                break;
            case TIMED_CHALLENGE:
                player.sendMessage(plugin.getLang().color("&7Испытание на время: мобы не обязательны, главная настройка будет в событии."));
                break;
            case ESCORT:
                player.sendMessage(plugin.getLang().color("&7Сопровождение: мобы не обязательны. Базовый режим — довести игрока/объект до выходных врат exit."));
                player.sendMessage(plugin.getLang().color("&7Если нужен NPC-маршрут, событие можно переключить на custom-цель в мастере события."));
                break;
            case CUSTOM:
                player.sendMessage(plugin.getLang().color("&7Кастом: универсальный разлом, лишние настройки можно править вручную."));
                break;
            default:
                break;
        }
        if (!template.usesMobSetup()) {
            player.sendMessage(plugin.getLang().color("&aЭтот тип пропускает настройку мобов."));
        }
        if (template.isLootRecommended()) {
            player.sendMessage(plugin.getLang().color("&6Для этого типа будут включены базовые настройки лута."));
        }
    }

    private boolean isControlTemplate(ArenaTemplate template) {
        return template == ArenaTemplate.CAPTURE_POINT
                || template == ArenaTemplate.CAPTURE_POINT_PVE
                || template == ArenaTemplate.KING_OF_THE_HILL;
    }

}
