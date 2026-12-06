package me.reil.voidrift.display;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.objective.Objective;
import me.reil.voidrift.objective.PlayerProgress;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Scoreboard;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Displays event progress via ActionBar and Sidebar scoreboard. Both can be toggled in config.yml.
 */
public final class EventDisplay {

    private final VoidRiftPlugin plugin;
    private BukkitTask task;
    private final Map<UUID, PanelClock> panelClocks = new HashMap<>();

    private static final class PanelClock {
        final String text;
        final long since = System.currentTimeMillis();

        PanelClock(String text) {
            this.text = text;
        }
    }

    private static boolean panel(ActiveEvent event) {
        return "PANEL".equals(event.getDefinition().getScenarioDisplay())
                || "BOTH".equals(event.getDefinition().getScenarioDisplay());
    }

    public EventDisplay(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::update, 20L, 20L);
    }

    public void stop() {
        if (task != null) task.cancel();
        for (Player player : Bukkit.getOnlinePlayers()) clearSidebar(player);
        panelClocks.clear();
    }

    private void update() {
        panelClocks.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        for (Player player : Bukkit.getOnlinePlayers()) {
            ActiveEvent event = getPlayerEvent(player.getUniqueId());
            if (event == null) {
                clearSidebar(player);
                continue;
            }
            if (plugin.getConfig().getBoolean("display.actionbar", true)) {
                sendActionBar(player, event);
            }
            if (panel(event) || plugin.getConfig().getBoolean("display.sidebar", true)) {
                updateSidebar(player, event);
            } else clearSidebar(player);
        }
    }

    private void sendActionBar(Player player, ActiveEvent event) {
        long remaining = event.getRemainingSeconds();
        int score = event.getScore(player.getUniqueId());
        String msg =
                ChatColor.GOLD
                        + "✦ "
                        + ChatColor.YELLOW
                        + event.getDefinition().getDisplayName()
                        + ChatColor.GRAY
                        + " | "
                        + ChatColor.WHITE
                        + formatTime(remaining)
                        + ChatColor.GRAY
                        + " | "
                        + ChatColor.GREEN
                        + "★ "
                        + score;

        List<Objective> objectives =
                plugin.getObjectiveTracker().getCurrentObjectives(event, player.getUniqueId());
        if (event.getDefinition().getGraph() != null)
            msg += ChatColor.GRAY + " | Целей активно: " + objectives.size();
        else if (event.getDefinition().hasQuestChain())
            msg +=
                    ChatColor.GRAY
                            + " | Этап "
                            + Math.min(
                                    event.getDefinition().getQuestChain().size(),
                                    plugin.getObjectiveTracker()
                                                    .getCurrentStage(event, player.getUniqueId())
                                            + 1)
                            + "/"
                            + event.getDefinition().getQuestChain().size();
        if (!objectives.isEmpty()) {
            PlayerProgress progress = getProgress(event, player.getUniqueId());
            if (progress != null) {
                Objective first = objectives.get(0);
                int current =
                        plugin.getObjectiveTracker()
                                .getObjectiveProgress(event, player.getUniqueId(), 0);
                msg += ChatColor.GRAY + " | " + ChatColor.AQUA + current + "/" + first.getAmount();
            }
        }

        player.spigot()
                .sendMessage(
                        ChatMessageType.ACTION_BAR,
                        TextComponent.fromLegacyText(
                                ChatColor.translateAlternateColorCodes('&', msg)));
    }

    private void updateSidebar(Player player, ActiveEvent event) {
        Scoreboard board = player.getScoreboard();
        if (board == Bukkit.getScoreboardManager().getMainScoreboard()) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            player.setScoreboard(board);
        }

        org.bukkit.scoreboard.Objective obj = board.getObjective("voidrift");
        boolean continuingPanel =
                panel(event) && panelClocks.containsKey(player.getUniqueId()) && obj != null;
        if (obj != null && !continuingPanel) obj.unregister();

        if (!continuingPanel)
            obj =
                    board.registerNewObjective(
                            "voidrift",
                            "dummy",
                            ChatColor.GOLD
                                    + ""
                                    + ChatColor.BOLD
                                    + "✦ "
                                    + event.getDefinition().getDisplayName());
        if (obj.getDisplaySlot() != DisplaySlot.SIDEBAR) obj.setDisplaySlot(DisplaySlot.SIDEBAR);

        if (panel(event)) {
            renderStagePanel(player, event, board, obj);
            return;
        }
        clearPanelTeams(board);
        panelClocks.remove(player.getUniqueId());

        int line = 15;

        List<String> lines = plugin.getConfig().getStringList("display.sidebar-lines");
        if (lines == null || lines.isEmpty()) {
            lines = defaultSidebarLines();
        }

        Map<String, String> vars = sidebarVars(player, event);
        int blank = 0;
        for (String raw : lines) {
            if (line <= 0) break;
            if (raw == null) continue;

            if ("{objectives}".equalsIgnoreCase(raw.trim())) {
                line = addObjectiveLines(obj, line, event, player);
                continue;
            }

            if ("{modifiers}".equalsIgnoreCase(raw.trim())) {
                String modifiers = vars.get("modifiers");
                if (modifiers == null || modifiers.isEmpty()) continue;
                obj.getScore(uniqueLine(plugin.getLang().render(player, modifiers), blank++))
                        .setScore(line--);
                continue;
            }

            String rendered = replace(raw, vars);
            if (rendered.trim().isEmpty()) rendered = repeat(" ", ++blank);
            obj.getScore(uniqueLine(plugin.getLang().render(player, rendered), blank++))
                    .setScore(line--);
        }
    }

    private void renderStagePanel(
            Player player,
            ActiveEvent event,
            Scoreboard board,
            org.bukkit.scoreboard.Objective objective) {
        List<String> messages =
                plugin.getObjectiveTracker()
                        .getCurrentScenarioMessages(event, player.getUniqueId());
        String signature =
                event.getStartedAt()
                        + ":"
                        + plugin.getObjectiveTracker().scenarioContext(event, player.getUniqueId())
                        + ":"
                        + messages;
        PanelClock clock = panelClocks.get(player.getUniqueId());
        if (clock == null || !clock.text.equals(signature)) {
            PanelClock next = new PanelClock(signature);
            clock = next;
            panelClocks.put(player.getUniqueId(), clock);
        }
        int lifeLimit = event.getDefinition().getAdmission().lives;
        Integer lives =
                lifeLimit > 0
                        ? Math.max(0, lifeLimit - event.getDeaths(player.getUniqueId()))
                        : null;
        List<String> progressLines = new java.util.ArrayList<>();
        List<Objective> goals =
                plugin.getObjectiveTracker().getCurrentObjectives(event, player.getUniqueId());
        for (int i = 0; i < Math.min(goals.size(), 2); i++) {
            String ratio =
                    plugin.getObjectiveTracker()
                                    .getObjectiveProgress(event, player.getUniqueId(), i)
                            + "/"
                            + goals.get(i).getAmount();
            String label = goals.size() == 1 ? "Прогресс" : objectiveName(goals.get(i));
            int budget = 132 - PanelHud.width(ratio) - 8;
            progressLines.add(budget >= 18 ? PanelHud.crop(label, budget) + ": " + ratio : ratio);
        }
        boolean packed = plugin.getLootChestManager().hasAcceptedVisualPack(player);
        boolean seamless = packed && PanelHud.available();
        boolean paper =
                "PARCHMENT"
                        .equalsIgnoreCase(
                                plugin.getConfig().getString("display.stage-panel.theme", "DARK"));
        int capacity = StagePanel.capacity(progressLines.size(), lives != null, seamless);
        int requestedLines =
                plugin.getConfig().getBoolean("display.stage-panel.auto-height", true)
                        ? capacity
                        : plugin.getConfig().getInt("display.stage-panel.lines-per-page", 6);
        List<List<String>> pages =
                StagePanel.pages(messages, Math.max(1, Math.min(capacity, requestedLines)));
        int page =
                StagePanel.pageIndex(
                        pages,
                        System.currentTimeMillis() - clock.since,
                        plugin.getConfig().getInt("display.stage-panel.page-seconds", 12),
                        plugin.getConfig()
                                .getBoolean("display.stage-panel.adaptive-page-time", true));
        List<String> rows =
                StagePanel.rows(
                        pages,
                        page,
                        progressLines,
                        "Осталось " + formatTime(event.getRemainingSeconds()),
                        packed,
                        lives,
                        seamless);
        StagePanel.hideNumbers(objective);
        try {
            if (seamless)
                PanelHud.title(
                        objective,
                        event.getDefinition().getDisplayName(),
                        paper,
                        page,
                        pages.size());
            else
                objective.setDisplayName(
                        ChatColor.GOLD
                                + "✦ "
                                + StagePanel.crop(event.getDefinition().getDisplayName(), 22));
            for (int i = 0; i < rows.size(); i++) {
                String name = "vrhint_" + i;
                org.bukkit.scoreboard.Team team = board.getTeam(name);
                if (team == null) team = board.registerNewTeam(name);
                String entry = panelEntry(i);
                if (!team.hasEntry(entry)) team.addEntry(entry);
                if (seamless) {
                    String raw = rows.get(i);
                    if (raw.equals("§f\ue462")) PanelHud.row(team, "", 0xe462, paper);
                    else {
                        String prefix = "§f\ue461\ue463§f  ";
                        PanelHud.row(
                                team,
                                raw.startsWith(prefix) ? raw.substring(prefix.length()) : raw,
                                0xe461,
                                paper);
                    }
                } else if (!rows.get(i).equals(team.getPrefix())) team.setPrefix(rows.get(i));
                objective.getScore(entry).setScore(15 - i);
            }
        } catch (ReflectiveOperationException failed) {
            PanelHud.disable();
            plugin.getLogger()
                    .warning(
                            "Custom panel HUD unavailable; using legacy sidebar: "
                                    + failed.getMessage());
            renderStagePanel(player, event, board, objective);
            return;
        }
        for (int i = rows.size(); i < 15; i++) {
            board.resetScores(panelEntry(i));
            org.bukkit.scoreboard.Team team = board.getTeam("vrhint_" + i);
            if (team != null) team.unregister();
        }
    }

    private static String panelEntry(int index) {
        return ChatColor.values()[index].toString() + "§r§0";
    }

    private void clearPanelTeams(Scoreboard board) {
        for (int i = 0; i < 15; i++) {
            org.bukkit.scoreboard.Team team = board.getTeam("vrhint_" + i);
            if (team != null) team.unregister();
        }
    }

    private int addObjectiveLines(
            org.bukkit.scoreboard.Objective boardObjective,
            int line,
            ActiveEvent event,
            Player player) {
        List<Objective> objectives =
                plugin.getObjectiveTracker().getCurrentObjectives(event, player.getUniqueId());
        PlayerProgress progress = getProgress(event, player.getUniqueId());
        if (objectives.isEmpty() || progress == null) return line;

        int max = plugin.getConfig().getInt("display.sidebar-objectives-limit", 5);
        for (int i = 0; i < Math.min(objectives.size(), max); i++) {
            if (line <= 0) break;
            Objective o = objectives.get(i);
            int cur =
                    plugin.getObjectiveTracker()
                            .getObjectiveProgress(event, player.getUniqueId(), i);
            boolean done = cur >= o.getAmount();

            Map<String, String> vars = new HashMap<String, String>();
            vars.put("name", objectiveName(o));
            vars.put("current", String.valueOf(cur));
            vars.put("amount", String.valueOf(o.getAmount()));
            vars.put("target", o.getTarget() != null ? o.getTarget() : "");
            vars.put(
                    "status",
                    done
                            ? plugin.getConfig().getString("display.objective-done-symbol", "✔")
                            : plugin.getConfig().getString("display.objective-active-symbol", "○"));

            String format =
                    plugin.getConfig()
                            .getString(
                                    "display.objective-line-format",
                                    "&f{status} {name} &7{current}/{amount}");
            boardObjective
                    .getScore(uniqueLine(plugin.getLang().render(player, replace(format, vars)), i))
                    .setScore(line--);
        }
        return line;
    }

    private Map<String, String> sidebarVars(Player player, ActiveEvent event) {
        Map<String, String> vars = new HashMap<String, String>();
        vars.put("event", event.getDefinition().getDisplayName());
        vars.put("id", event.getDefinition().getId());
        vars.put("time", formatTime(event.getRemainingSeconds()));
        vars.put("seconds", String.valueOf(event.getRemainingSeconds()));
        vars.put("score", String.valueOf(event.getScore(player.getUniqueId())));
        vars.put("players", String.valueOf(event.getParticipants().size()));
        vars.put("max_players", String.valueOf(event.getDefinition().getMaxPlayers()));
        vars.put("wave", String.valueOf(event.getCurrentWave()));
        vars.put(
                "modifiers",
                plugin.getModifierManager() != null
                        ? plugin.getModifierManager().getModifierDisplay(event)
                        : "");
        return vars;
    }

    private List<String> defaultSidebarLines() {
        java.util.ArrayList<String> lines = new java.util.ArrayList<String>();
        lines.add("&e⏱ {time}");
        lines.add("");
        lines.add("&a★ Очки: {score}");
        lines.add("");
        lines.add("&bЦели:");
        lines.add("{objectives}");
        lines.add("");
        lines.add("&dИгроков: {players}/{max_players}");
        lines.add("{modifiers}");
        return lines;
    }

    private String replace(String text, Map<String, String> vars) {
        String result = text;
        for (Map.Entry<String, String> entry : vars.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return result;
    }

    private String uniqueLine(String text, int salt) {
        String line = text == null ? "" : text;
        if (line.length() > 38) line = line.substring(0, 38);
        return line + ChatColor.values()[Math.abs(salt) % ChatColor.values().length];
    }

    private String repeat(String text, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) sb.append(text);
        return sb.toString();
    }

    private void clearSidebar(Player player) {
        panelClocks.remove(player.getUniqueId());
        Scoreboard board = player.getScoreboard();
        clearPanelTeams(board);
        org.bukkit.scoreboard.Objective obj = board.getObjective("voidrift");
        if (obj != null) obj.unregister();
    }

    private PlayerProgress getProgress(ActiveEvent event, UUID playerId) {
        return plugin.getObjectiveTracker()
                .getPlayerProgress(event.getDefinition().getId(), playerId);
    }

    private ActiveEvent getPlayerEvent(UUID playerId) {
        for (ActiveEvent event : plugin.getEventManager().getActiveEvents()) {
            if (event.isParticipant(playerId)) return event;
        }
        return null;
    }

    private String objectiveName(Objective obj) {
        switch (obj.getType()) {
            case KILL_MOBS:
                return plugin.getLang().msg("messages.objective-names.kill-mobs");
            case KILL_BOSS:
                return plugin.getLang().msg("messages.objective-names.kill-boss");
            case KILL_ELITE:
                return plugin.getLang().msg("messages.objective-names.kill-elite");
            case SURVIVE_TIME:
                return plugin.getLang().msg("messages.objective-names.survive-time");
            case REACH_WAVE:
                return plugin.getLang().msg("messages.objective-names.reach-wave");
            case CLEAR_WAVES:
                return plugin.getLang().msg("messages.objective-names.clear-waves");
            case ALL_MOBS_DEAD:
                return plugin.getLang().msg("messages.objective-names.all-mobs-dead");
            case COLLECT_ITEM:
                return plugin.getLang().msg("messages.objective-names.collect-item");
            case COLLECT_FROM_CHEST:
                return plugin.getLang().msg("messages.objective-names.collect-from-chest");
            case COLLECT_FROM_MOB:
                return plugin.getLang().msg("messages.objective-names.collect-from-mob");
            case MINE_BLOCK:
                return plugin.getLang().msg("messages.objective-names.mine-block");
            case PLACE_BLOCK:
                return plugin.getLang().msg("messages.objective-names.place-block");
            case SCORE_POINTS:
                return plugin.getLang().msg("messages.objective-names.score-points");
            case SCORE_TOP:
                return plugin.getLang().msg("messages.objective-names.score-top");
            case NO_DEATH:
                return plugin.getLang().msg("messages.objective-names.no-death");
            case DEAL_DAMAGE:
                return plugin.getLang().msg("messages.objective-names.deal-damage");
            case TAKE_DAMAGE:
                return plugin.getLang().msg("messages.objective-names.take-damage");
            case KILL_STREAK:
                return plugin.getLang().msg("messages.objective-names.kill-streak");
            case LAST_HIT_BOSS:
                return plugin.getLang().msg("messages.objective-names.last-hit-boss");
            case ENTER_ZONE:
                return plugin.getLang().msg("messages.objective-names.enter-zone");
            case REACH_LOCATION:
                return plugin.getLang().msg("messages.objective-names.reach-location");
            case USE_PORTAL:
                return plugin.getLang().msg("messages.objective-names.use-portal");
            case TRAVEL_DISTANCE:
                return plugin.getLang().msg("messages.objective-names.travel-distance");
            case USE_ITEM:
                return plugin.getLang().msg("messages.objective-names.use-item");
            case EAT_FOOD:
                return plugin.getLang().msg("messages.objective-names.eat-food");
            case CRAFT_ITEM:
                return plugin.getLang().msg("messages.objective-names.craft-item");
            case ENCHANT_ITEM:
                return plugin.getLang().msg("messages.objective-names.enchant-item");
            case PLAYERS_IN_EVENT:
                return plugin.getLang().msg("messages.objective-names.players-in-event");
            case REVIVE_PLAYER:
                return plugin.getLang().msg("messages.objective-names.revive-player");
            case COMPLETE_BEFORE:
                return plugin.getLang().msg("messages.objective-names.complete-before");
            case SPEED_KILL:
                return plugin.getLang().msg("messages.objective-names.speed-kill");
            case CUSTOM:
                return plugin.getLang().msg("messages.objective-names.custom");
            default:
                return obj.getType().name();
        }
    }

    private String formatTime(long seconds) {
        long m = seconds / 60;
        long s = seconds % 60;
        return String.format("%d:%02d", m, s);
    }
}
