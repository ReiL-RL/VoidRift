package me.reil.voidrift.objective;

/** A single objective/condition for event completion. Loaded from events.yml objectives section. */
public final class Objective {

    private final ObjectiveType type;
    private final int amount; // target amount (kills, score, seconds, wave)
    private final String target; // boss filename, item material, mob type, etc.
    private final ItemCondition itemCondition;

    public Objective(ObjectiveType type, int amount, String target) {
        this(type, amount, target, null);
    }

    public Objective(ObjectiveType type, int amount, String target, Object itemCondition) {
        if (type == ObjectiveType.CUSTOM
                && target != null
                && target.startsWith("book:")
                && (amount != 1 || !target.substring(5).matches("[a-z0-9][a-z0-9_-]{0,47}")))
            throw new IllegalArgumentException("Открытие книги: book:ID_книги, количество 1");
        if (type == ObjectiveType.CUSTOM
                && target != null
                && target.startsWith("answer:")
                && (amount != 1 || !target.substring(7).matches("[a-z0-9][a-z0-9_-]{0,47}")))
            throw new IllegalArgumentException("Ответ головоломки: answer:ID, количество 1");
        this.type = type;
        this.amount = amount;
        this.target = target;
        this.itemCondition = ItemCondition.parse(itemCondition, type);
    }

    public ObjectiveType getType() {
        return type;
    }

    public int getAmount() {
        return amount;
    }

    public String getTarget() {
        return target;
    }

    public ItemCondition getItemCondition() {
        return itemCondition;
    }
}
