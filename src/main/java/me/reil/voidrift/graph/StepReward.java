package me.reil.voidrift.graph;

import me.reil.voidrift.loot.ChestProfile;

import java.util.*;

/** A reward belongs to a scenario step, not to an editor page. */
public final class StepReward {
    public final String delivery, recipients, access, locationMode;
    public final int topCount;
    public final double money;
    public final List<String> commands;
    public final Map<String, Object> types, location;
    public final ChestProfile items;

    public StepReward(Object raw) {
        if (!(raw instanceof Map))
            throw new IllegalArgumentException("Добавь настройки награды шага");
        Map<String, Object> data = ChestProfile.copy((Map<?, ?>) raw);
        delivery = String.valueOf(data.getOrDefault("delivery", "INVENTORY"));
        recipients = String.valueOf(data.getOrDefault("recipients", "CURRENT"));
        access = String.valueOf(data.getOrDefault("access", "PERSONAL"));
        locationMode = String.valueOf(data.getOrDefault("location-mode", "PLAYER"));
        if (!Arrays.asList("INVENTORY", "DROP", "CHEST", "NONE").contains(delivery))
            fail("Награда: инвентарь, дроп, сундук или только деньги и команды");
        if (!Arrays.asList("CURRENT", "PARTICIPANTS", "TOP_SCORE").contains(recipients))
            fail("Награда: выбери получателей");
        if (!Arrays.asList("PERSONAL", "SHARED").contains(access))
            fail("Сундук: личный или общий запас");
        if (!Arrays.asList("PLAYER", "POINT", "RANDOM").contains(locationMode))
            fail("Награда: место игрока, отмеченная точка или случайное место арены");
        topCount =
                ChestProfile.integer(
                        data.getOrDefault("top-count", 1), 1, 1000, "Число получателей в топе");
        money = ChestProfile.number(data.getOrDefault("money", 0), 0, 1e9, "Деньги шага");
        Object list = data.getOrDefault("commands", Collections.emptyList());
        if (!(list instanceof List) || ((List<?>) list).size() > 32)
            fail("Награда шага: до 32 команд");
        List<String> cmd = new ArrayList<>();
        for (Object value : (List<?>) list) {
            if (!(value instanceof String)
                    || ((String) value).trim().isEmpty()
                    || ((String) value).length() > 1024
                    || ((String) value).contains("\n")
                    || ((String) value).startsWith("/")) fail("Команда награды: одна строка без /");
            cmd.add((String) value);
        }
        commands = Collections.unmodifiableList(cmd);
        Object pool = data.getOrDefault("types", Collections.emptyMap());
        if (!(pool instanceof Map)) fail("Типы сундука: ID и вес выбора");
        types = Collections.unmodifiableMap(ChestProfile.copy((Map<?, ?>) pool));
        Object at = data.getOrDefault("location", Collections.emptyMap());
        if (!(at instanceof Map)) fail("Точка награды должна быть разделом");
        location = Collections.unmodifiableMap(ChestProfile.copy((Map<?, ?>) at));
        Object table = data.getOrDefault("table", Collections.emptyList());
        if (!(table instanceof List)) fail("Таблица награды должна быть списком");
        ChestProfile.integer(data.getOrDefault("rolls", 1), 1, 54, "Число выборов награды");
        if (!Arrays.asList("WEIGHTED", "CHANCE")
                .contains(String.valueOf(data.getOrDefault("roll-mode", "WEIGHTED"))))
            fail("Награда: выбор по весу или независимый шанс");
        if (!((List<?>) table).isEmpty()) {
            Map<String, Object> profile = new LinkedHashMap<>();
            profile.put("name", "Награда шага");
            profile.put("visual", "VANILLA");
            profile.put("table", table);
            if (data.containsKey("rolls")) profile.put("rolls", data.get("rolls"));
            else {
                profile.put("min-rolls", data.getOrDefault("min-rolls", 1));
                profile.put(
                        "max-rolls",
                        data.getOrDefault("max-rolls", data.getOrDefault("min-rolls", 1)));
            }
            profile.put("roll-mode", data.getOrDefault("roll-mode", "WEIGHTED"));
            items = ChestProfile.read("step", profile);
        } else items = null;
        if (items != null && items.hasHintBooks() && !delivery.equals("CHEST"))
            fail("Личные книги-подсказки выдаются через сундук");
        if (delivery.equals("CHEST") && types.isEmpty() && items == null)
            fail("Для сундука шага выбери тип или добавь предметы");
        if (!delivery.equals("NONE")
                && items == null
                && (!delivery.equals("CHEST") || types.isEmpty())
                && money == 0
                && commands.isEmpty()) fail("Добавь предметы, деньги или команды награды");
        if (delivery.equals("NONE") && money == 0 && commands.isEmpty())
            fail("Добавь деньги или команды награды");
    }

    private static void fail(String text) {
        throw new IllegalArgumentException(text);
    }
}
