package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.config.StrictYaml;
import me.reil.voidrift.draft.*;
import me.reil.voidrift.loot.*;

import org.bukkit.Material;
import org.junit.Test;

import java.util.*;

public class ChestCatalogTest {
    @Test
    public void guidedExampleIsAcceptedByTheServerAndKeepsFourIndependentBlockTypes() {
        org.bukkit.configuration.file.YamlConfiguration file =
                StrictYaml.load(
                        new java.io.File("src/main/resources/examples/guided-sanctuary.json"));
        DraftSpec draft = new DraftSpec(file.getMapList("drafts").get(0));
        assertEquals(4, file.getInt("version"));
        assertEquals(4, draft.chestTypes.size());
        new me.reil.voidrift.graph.ScenarioGraph(
                draft.event.get("graph"), (List<?>) draft.event.get("quest-chain"));
        Map<String, Object> block = (Map<String, Object>) draft.chestTypes.get("mythic");
        assertEquals("voidrift_mythic", block.get("model"));
    }

    @Test
    public void eachRarityPreservesItsOwnCustomBlockAndLootProfile() {
        Map<String, Object> types = new LinkedHashMap<>();
        for (String id : Arrays.asList("common", "rare", "legendary", "mythic")) {
            Map<String, Object> settings = profile("CHANCE");
            settings.put("visual", "SOP_CUSTOM_BLOCKS");
            settings.put("model", id + "_chest");
            types.put(id, settings);
        }
        ChestCatalog catalog = new ChestCatalog(types);
        for (String id : types.keySet()) {
            assertEquals("SOP_CUSTOM_BLOCKS", catalog.get(id).visual);
            assertEquals(id + "_chest", catalog.get(id).model);
            assertEquals(1, catalog.get(id).roll(new Random(1)).size());
        }
        assertEquals(types, catalog.toMap());
        Map<String, Object> upper = profile("CHANCE");
        upper.put("visual", "SOP_CUSTOM_BLOCKS");
        upper.put("model", "My_Rare_Chest");
        assertEquals("My_Rare_Chest", ChestProfile.read("custom", upper).model);
    }

    @Test
    public void runtimeChanceFractionsAndImplicitDefaultsMigrateWithoutChangingRewards() {
        Map<String, Object> settings = new LinkedHashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(ScenarioGraphTest.map("material", "DIAMOND", "chance", .25));
        me.reil.voidrift.wizard.NativePlan.runtimeLoot(settings, rows, true);
        assertEquals("CHANCE", settings.get("roll-mode"));
        assertEquals(25D, ((Number) rows.get(0).get("chance")).doubleValue(), 0);
        assertEquals("SHARED", settings.get("access"));
        assertEquals("PARTICIPANTS", settings.get("recipients"));
        assertEquals(2, settings.get("min-rolls"));
        assertEquals(4, settings.get("max-rolls"));
        assertFalse(settings.containsKey("rolls"));
        settings = new LinkedHashMap<>();
        rows = new ArrayList<>();
        rows.add(ScenarioGraphTest.map("material", "DIAMOND", "weight", 5));
        rows.add(ScenarioGraphTest.map("material", "STONE"));
        me.reil.voidrift.wizard.NativePlan.runtimeLoot(settings, rows, false);
        assertEquals("WEIGHTED", settings.get("roll-mode"));
        assertEquals(0, rows.get(1).get("weight"));
        assertEquals("DYNAMIC", settings.get("mode"));
    }

    private Map<String, Object> profile(String mode) {
        return DraftSpec.map(
                (Map<?, ?>)
                        DraftSpec.plain(
                                StrictYaml.parse(
                                        "name: Rare chest\nvisual: VANILLA\nroll-mode: "
                                                + mode
                                                + "\n"
                                                + "rolls: 2\n"
                                                + "table:\n"
                                                + " - {material: STONE, amount: 1, weight: 99,"
                                                + " chance: 0}\n"
                                                + " - {material: DIAMOND, amount: 3, weight: 1,"
                                                + " chance: 100}\n")));
    }

    @Test
    public void independentChancesRespectZeroAndHundredPercentAndIgnoreWeights() {
        ChestProfile type = ChestProfile.read("rare", profile("CHANCE"));
        Random zero =
                new Random() {
                    @Override
                    public double nextDouble() {
                        return 0;
                    }
                };
        List<LootEntry> loot = type.roll(zero);
        assertEquals(1, loot.size());
        assertEquals(Material.DIAMOND, loot.get(0).getMaterial());
        assertEquals(3, loot.get(0).getAmount());
    }

    @Test
    public void rarityWeightsAndItemWeightsAreIndependentAndSnapshotsAreImmutable() {
        Map<String, Object> source = profile("WEIGHTED");
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("common", source);
        raw.put("rare", source);
        raw.put("legendary", source);
        ChestCatalog catalog = new ChestCatalog(raw);
        Map<String, Object> weights = new LinkedHashMap<>();
        weights.put("common", 75);
        weights.put("rare", 20);
        weights.put("legendary", 5);
        Random last =
                new Random() {
                    @Override
                    public int nextInt(int bound) {
                        return bound - 1;
                    }
                };
        ChestProfile selected = catalog.choose(weights, last);
        assertEquals("legendary", selected.id);
        assertEquals(2, selected.roll(last).size());
        assertEquals(Material.DIAMOND, selected.roll(last).get(0).getMaterial());
        ((Map<String, Object>) ((List<?>) source.get("table")).get(1)).put("amount", 64);
        assertEquals(3, selected.roll(last).get(0).getAmount());
    }

    @Test
    public void invalidModelsTypesReferencesAndChanceRangesAreRejected() {
        Map<String, Object> source = profile("CHANCE");
        source.put("visual", "SOP_CUSTOM_BLOCKS");
        assertThrows(IllegalArgumentException.class, () -> ChestProfile.read("rare", source));
        source.put("model", "rare_chest");
        ChestProfile.read("rare", source);
        ((Map<String, Object>) ((List<?>) source.get("table")).get(1)).put("chance", 101);
        assertThrows(IllegalArgumentException.class, () -> ChestProfile.read("rare", source));
        ChestCatalog catalog =
                new ChestCatalog(Collections.singletonMap("rare", profile("WEIGHTED")));
        assertThrows(
                IllegalArgumentException.class,
                () -> catalog.validatePool(Collections.singletonMap("typo", 1)));
        assertThrows(
                IllegalArgumentException.class,
                () -> catalog.validatePool(Collections.singletonMap("rare", 0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> catalog.validatePool(Collections.singletonMap("rare", 1.5)));
    }

    private Map<String, Object> draft(String id) throws Exception {
        for (Map<?, ?> template :
                StrictYaml.load(new java.io.File("src/main/resources/wizard/catalog.json"))
                        .getMapList("templates")) {
            Map<?, ?> raw = (Map<?, ?>) template.get("draft");
            if (id.equals(raw.get("id"))) return new NativeCopy(raw).data;
        }
        throw new AssertionError(id);
    }

    private static class NativeCopy {
        Map<String, Object> data;

        NativeCopy(Map<?, ?> source) {
            data = me.reil.voidrift.wizard.NativePlan.copy(source);
        }
    }

    @Test
    public void bossDeliveryBranchesRequireOnlyTheirOwnPointsAndKeepOtherSettings()
            throws Exception {
        Map<String, Object> d = draft("boss");
        Map<String, Object> boss = me.reil.voidrift.wizard.NativePlan.map(d, "boss");
        boss.put("enabled", true);
        boss.put("mode", "CHEST");
        boss.put("location-mode", "POINT");
        d.put("chest-types", Collections.singletonMap("rare", profile("CHANCE")));
        boss.put("types", Collections.singletonMap("rare", 1));
        boss.put("table", new ArrayList<>());
        assertTrue(new DraftSpec(d).points.containsKey("boss_loot"));
        boss.put("mode", "DROP");
        boss.put("drop-access", "PERSONAL");
        boss.put("drop-location", "PLAYER");
        boss.put(
                "table",
                Collections.singletonList(Collections.singletonMap("material", "DIAMOND")));
        assertFalse(new DraftSpec(d).points.containsKey("boss_loot"));
        boss.put("drop-location", "POINT");
        assertTrue(new DraftSpec(d).points.containsKey("boss_drop"));
        boss.put("mode", "INVENTORY");
        assertFalse(new DraftSpec(d).points.containsKey("boss_drop"));
        assertEquals("POINT", boss.get("location-mode"));
    }

    @Test
    public void fixedChestsHaveNamedPointsWhileRandomChestsRequireNoFakePoint() throws Exception {
        Map<String, Object> d = draft("loot");
        Map<String, Object> chests = me.reil.voidrift.wizard.NativePlan.map(d, "chests");
        chests.put("enabled", true);
        chests.put("mode", "POINTS");
        d.put("chest-types", Collections.singletonMap("rare", profile("CHANCE")));
        Map<String, Object> point = new LinkedHashMap<>();
        point.put("id", "tower");
        point.put("type", "rare");
        chests.put("placements", Collections.singletonList(point));
        d.put("loot", new ArrayList<>());
        DraftSpec spec = new DraftSpec(d);
        assertTrue(spec.points.containsKey("loot_tower"));
        assertFalse(spec.points.containsKey("loot"));
        chests.put("mode", "DYNAMIC");
        chests.put("types", Collections.singletonMap("rare", 1));
        spec = new DraftSpec(d);
        assertFalse(
                spec.points.keySet().stream()
                        .anyMatch(k -> k.equals("loot") || k.startsWith("loot_")));
    }
}
