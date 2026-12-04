package me.reil.voidrift.puzzle;

import me.reil.voidrift.VoidRiftPlugin;
import me.reil.voidrift.event.ActiveEvent;
import me.reil.voidrift.objective.*;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.*;

/** Submissions are restricted to the participant's currently active puzzle goals. */
public final class PuzzleManager {
    private final VoidRiftPlugin plugin;
    private final Map<String, Long> cooldowns = new HashMap<>();

    public PuzzleManager(VoidRiftPlugin plugin) {
        this.plugin = plugin;
    }

    private static final class Active {
        final ActiveEvent event;
        final PuzzleSpec puzzle;

        Active(ActiveEvent event, PuzzleSpec puzzle) {
            this.event = event;
            this.puzzle = puzzle;
        }
    }

    private List<Active> active(Player player) {
        List<Active> list = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ActiveEvent event : plugin.getEventManager().getActiveEvents()) {
            if (event.isFinished() || !event.isParticipant(player.getUniqueId())) continue;
            for (Objective goal :
                    plugin.getObjectiveTracker().getCurrentObjectives(event, player.getUniqueId()))
                if (goal.getType() == ObjectiveType.CUSTOM
                        && goal.getTarget() != null
                        && goal.getTarget().startsWith("answer:")) {
                    PuzzleSpec puzzle =
                            event.getDefinition().getPuzzles().get(goal.getTarget().substring(7));
                    if (puzzle != null && seen.add(event.getDefinition().getId() + "/" + puzzle.id))
                        list.add(new Active(event, puzzle));
                }
        }
        return list;
    }

    public List<String> activeIds(Player player) {
        List<String> ids = new ArrayList<>();
        for (Active row : active(player)) if (!ids.contains(row.puzzle.id)) ids.add(row.puzzle.id);
        return ids;
    }

    public void show(Player player, String selected, boolean hint) {
        List<Active> choices = active(player);
        boolean shown = false;
        for (Active row : choices)
            if (selected.isEmpty() || selected.equals(row.puzzle.id)) {
                shown = true;
                if (!"CHAT".equals(row.event.getDefinition().getScenarioDisplay())
                        && row.event.getDefinition().getScenarioDisplay()!=null) {
                    String text=row.puzzle.question;
                    if(hint)text+="\n"+(row.puzzle.hint.isEmpty()?"Подсказка для этой задачи отключена.":row.puzzle.hint);
                    text+="\nОтвет: /event answer "+row.puzzle.id+" <ответ>";
                    plugin.getObjectiveTracker().showScenarioHint(row.event,player,text);
                    continue;
                }
                String display = row.event.getDefinition().getHintDisplay();
                if (hint && !row.puzzle.hint.isEmpty() && !"CHAT".equals(display)) {
                    boolean saved = plugin.getJournal().discover(row.event, player, "puzzle_"+row.puzzle.id,
                            "Подсказка: "+row.puzzle.id,
                            Arrays.asList(color(row.puzzle.question),color(row.puzzle.hint),"Ответ: /event answer "+row.puzzle.id+" <ответ>"));
                    if(saved && "JOURNAL".equals(display)) {
                        plugin.getJournal().open(player,row.event.getDefinition().getId(),"puzzle_"+row.puzzle.id,1);
                        continue;
                    }
                }
                player.sendMessage(color("&6" + row.puzzle.question));
                if (hint)
                    player.sendMessage(
                            color(
                                    row.puzzle.hint.isEmpty()
                                            ? "&7Для этой задачи подсказка отключена."
                                            : "&bПодсказка: " + row.puzzle.hint));
                player.sendMessage("§7Ответ: §f/event answer " + row.puzzle.id + " <ответ>");
            }
        if (!shown) player.sendMessage("§eСейчас у тебя нет такой активной головоломки.");
    }

    public boolean submit(Player player, String selected, String answer, long now) {
        List<Active> choices = new ArrayList<>();
        for (Active row : active(player))
            if (selected.isEmpty() || selected.equals(row.puzzle.id)) choices.add(row);
        if (choices.size() != 1) {
            player.sendMessage(
                    choices.isEmpty()
                            ? "§eСейчас нет такой активной головоломки."
                            : "§eУкажи ID задачи: /event answer <id> <ответ>. Список: /event"
                                  + " puzzle");
            return false;
        }
        Active current = choices.get(0);
        String key =
                current.event.getDefinition().getId()
                        + "/"
                        + current.event.getStartedAt()
                        + "/"
                        + player.getUniqueId()
                        + "/"
                        + current.puzzle.id;
        long allowed = cooldowns.getOrDefault(key, 0L);
        if (now < allowed) {
            player.sendMessage(
                    "§eСледующая попытка через " + ((allowed - now + 999) / 1000) + " сек.");
            return false;
        }
        if (answer == null || answer.length() > 128 || answer.trim().isEmpty()) {
            player.sendMessage("§eВведи ответ длиной 1–128 символов.");
            return false;
        }
        cooldowns.put(key, now + current.puzzle.cooldown * 1000L);
        if (!current.puzzle.accepts(answer)) {
            player.sendMessage(color("&c" + current.puzzle.wrong));
            return false;
        }
        plugin.getObjectiveTracker()
                .onCustom(
                        current.event.getDefinition().getId(),
                        player.getUniqueId(),
                        "answer:" + current.puzzle.id);
        player.sendMessage(color("&a" + current.puzzle.success));
        return true;
    }

    public void command(Player player, String[] args) {
        if (args[0].equalsIgnoreCase("puzzle") || args[0].equalsIgnoreCase("hint")) {
            show(player, args.length > 1 ? args[1] : "", args[0].equalsIgnoreCase("hint"));
            return;
        }
        if (args.length < 2) {
            player.sendMessage("§e/event answer [id] <ответ> · /event puzzle · /event hint [id]");
            return;
        }
        String selected = "";
        int from = 1;
        if (args.length > 2 && activeIds(player).contains(args[1])) {
            selected = args[1];
            from = 2;
        }
        submit(
                player,
                selected,
                String.join(" ", Arrays.copyOfRange(args, from, args.length)),
                System.currentTimeMillis());
    }

    public void clear(String event) {
        cooldowns.keySet().removeIf(key -> key.startsWith(event + "/"));
    }

    private static String color(String value) {
        return ChatColor.translateAlternateColorCodes('&', value);
    }
}
