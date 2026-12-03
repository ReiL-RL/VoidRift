package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.config.*;
import me.reil.voidrift.draft.*;
import me.reil.voidrift.graph.StepReward;
import me.reil.voidrift.loot.*;

import org.junit.Test;

import java.util.*;

public class FullEventOptionsTest {
    @Test
    public void legacyModifierShapesKeepTheirProbabilities() {
        Map<String, Object> raw =
                ScenarioGraphTest.map(
                        "modifiers",
                        ScenarioGraphTest.map(
                                "mode",
                                "RANDOMIZED",
                                "roll-chance",
                                .25,
                                "min-count",
                                1,
                                "max-count",
                                2,
                                "types",
                                Arrays.asList("DARKNESS", "EXTRA_MOBS")));
        Map<?, ?> m = (Map<?, ?>) ArenaOptions.read(raw).get("modifiers"),
                r = (Map<?, ?>) m.get("random");
        assertEquals("RANDOM", m.get("mode"));
        assertEquals(.25, ((Number) r.get("chance")).doubleValue(), 0);
        assertEquals(Arrays.asList("darkness", "extra-mobs"), r.get("allowed"));
        assertFalse(r.containsKey("types"));
    }

    @Test
    public void browserGeneratedFullExampleHasTheSameServerContract() throws Exception {
        org.bukkit.configuration.file.YamlConfiguration file =
                StrictYaml.load(
                        new java.io.File("src/main/resources/examples/full-constructor.json"));
        assertEquals(2, file.getInt("version"));
        DraftSpec spec = new DraftSpec(file.getMapList("drafts").get(0));
        assertEquals(14, spec.points.size());
        assertEquals("RANDOM", ((Map<?, ?>) spec.arenaOptions.get("modifiers")).get("mode"));
        assertEquals(2, ((Number) spec.mobs.get(0).get("extra-spawns")).intValue());
        assertEquals(3, new ChestCatalog(spec.chestTypes).get("rare").maxRolls);
    }

    @Test
    public void modifiersValidateTheirModesTypesAndProbabilities() {
        Map<String, Object> options =
                ScenarioGraphTest.map(
                        "modifiers",
                        ScenarioGraphTest.map(
                                "mode",
                                "RANDOM",
                                "random",
                                ScenarioGraphTest.map(
                                        "chance",
                                        .5,
                                        "min-count",
                                        1,
                                        "max-count",
                                        3,
                                        "types",
                                        ScenarioGraphTest.map(
                                                "darkness",
                                                ScenarioGraphTest.map(
                                                        "enabled", true, "chance", .25)))));
        assertEquals(options, ArenaOptions.read(options));
        Map<String, Object> r =
                (Map<String, Object>) ((Map<?, ?>) options.get("modifiers")).get("random");
        r.put("chance", 1.1);
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.read(options));
        r.put("chance", .5);
        r.put("min-count", 4);
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.read(options));
    }

    @Test
    public void coordinatesCannotBypassSymbolicBindingsThroughPortalOptions() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        ArenaOptions.read(
                                ScenarioGraphTest.map(
                                        "entry-portal",
                                        ScenarioGraphTest.map(
                                                "location", ScenarioGraphTest.map("x", 1)))));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        ArenaOptions.read(
                                ScenarioGraphTest.map(
                                        "control-points",
                                        Collections.singletonList(
                                                ScenarioGraphTest.map(
                                                        "id", "main", "radius", 4)))));
        Map<String, Object> p =
                ScenarioGraphTest.map(
                        "id", "gate", "type", "DYNAMIC", "positions", 3, "destination", "POINT");
        Map<String, Object> options =
                ScenarioGraphTest.map("portals", Collections.singletonList(p));
        assertEquals(
                4,
                SpatialOptions.points(ArenaOptions.read(options), Collections.emptyList()).size());
        p.put("positions", 17);
        assertThrows(IllegalArgumentException.class, () -> ArenaOptions.read(options));
    }

    @Test
    public void variableRewardCountsAreRolledAndSurviveStepProfiles() {
        Map<String, Object> source =
                ScenarioGraphTest.map(
                        "min-rolls",
                        0,
                        "max-rolls",
                        3,
                        "table",
                        Collections.singletonList(
                                ScenarioGraphTest.map("material", "DIAMOND", "weight", 1)));
        ChestProfile profile = ChestProfile.read("rare", source);
        Set<Integer> counts = new HashSet<>();
        Random random = new Random(1);
        for (int i = 0; i < 100; i++) counts.add(profile.roll(random).size());
        assertEquals(new HashSet<>(Arrays.asList(0, 1, 2, 3)), counts);
        Map<String, Object> reward = new LinkedHashMap<>(source);
        reward.put("delivery", "INVENTORY");
        assertEquals(3, new StepReward(reward).items.maxRolls);
        source.put("min-rolls", 4);
        assertThrows(IllegalArgumentException.class, () -> ChestProfile.read("rare", source));
    }

    @Test
    public void malformedOptionalSettingsNeverSilentlyBecomeDefaults() {
        EventOptions.validate(
                StrictYaml.parse(
                        "preview: {seconds: -1}\n"
                            + "rewards: {top: {'1': {money: 20, commands: ['give {player} diamond"
                            + " 1']}}}"));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        EventOptions.validate(
                                StrictYaml.parse("rewards: {participation: {money: -1}}")));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        EventOptions.validate(
                                StrictYaml.parse("scoring: {mobs: {ZOMBIE: not-a-number}}")));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        EventOptions.validate(
                                StrictYaml.parse("announcements: {warning-seconds: [1, nope]}")));
    }
}
