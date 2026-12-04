package me.reil.voidrift.loot;

import org.bukkit.Material;

/** A single loot entry with material, amount, chance/weight, and optional display name. */
public final class LootEntry {

    private final Material material;
    private final int amount;
    private final double chance;
    private final int weight;
    private final String displayName;
    private final HintBook book;

    public HintBook getBook() {
        return book;
    }

    public LootEntry(Material material, int amount, double chance, String displayName) {
        this(material, amount, chance, 0, displayName);
    }

    public LootEntry(Material material, int amount, double chance, int weight, String displayName) {
        this(material, amount, chance, weight, displayName, null);
    }

    public LootEntry(
            Material material,
            int amount,
            double chance,
            int weight,
            String displayName,
            HintBook book) {
        if (book != null && (material != Material.WRITTEN_BOOK || amount != 1))
            throw new IllegalArgumentException("Книга-подсказка: WRITTEN_BOOK, количество 1");
        this.book = book;
        this.material = material;
        this.amount = amount;
        this.chance = chance;
        this.weight = weight;
        this.displayName = displayName;
    }

    public Material getMaterial() {
        return material;
    }

    public int getAmount() {
        return amount;
    }

    public double getChance() {
        return chance;
    }

    public int getWeight() {
        return weight;
    }

    public String getDisplayName() {
        return displayName;
    }
}
