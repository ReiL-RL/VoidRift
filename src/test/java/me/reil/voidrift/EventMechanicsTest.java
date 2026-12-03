package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.config.StrictYaml;
import me.reil.voidrift.draft.DraftSpec;
import me.reil.voidrift.event.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.util.*;

public class EventMechanicsTest {
    @Test
    public void absentModulesPreserveLegacyEventBehavior() {
        EventMechanics modules = EventMechanics.load(null);
        assertEquals(EventType.WAVE_SURVIVAL, modules.spawning(EventType.WAVE_SURVIVAL));
        assertTrue(modules.resources(EventType.RESOURCE_RACE));
        assertFalse(modules.resources(EventType.CUSTOM));
        assertTrue(modules.pvp(EventType.PVP_ARENA));
        assertTrue(modules.control(EventType.CAPTURE_POINT));
    }

    @Test
    public void aCustomScenarioCanCombineWavesResourcesPvpAndControl() {
        YamlConfiguration cfg =
                StrictYaml.parse(
                        "mechanics:\n"
                            + "  mob-spawning: WAVE_SURVIVAL\n"
                            + "  resources: true\n"
                            + "  pvp: true\n"
                            + "  control: true\n");
        EventMechanics modules = EventMechanics.load(cfg.getConfigurationSection("mechanics"));
        assertEquals(EventType.WAVE_SURVIVAL, modules.spawning(EventType.CUSTOM));
        assertTrue(modules.resources(EventType.CUSTOM));
        assertTrue(modules.pvp(EventType.CUSTOM));
        assertTrue(modules.control(EventType.CUSTOM));
    }

    @Test
    public void explicitDisabledModulesOverrideAnyTemplate() {
        EventMechanics modules =
                EventMechanics.load(
                        StrictYaml.parse(
                                        "m:\n"
                                            + "  mob-spawning: NONE\n"
                                            + "  resources: false\n"
                                            + "  pvp: false\n"
                                            + "  control: false\n")
                                .getConfigurationSection("m"));
        assertEquals(EventType.CUSTOM, modules.spawning(EventType.BOSS_FIGHT));
        assertFalse(modules.resources(EventType.RESOURCE_RACE));
        assertFalse(modules.control(EventType.KING_OF_THE_HILL));
        assertFalse(modules.pvp(EventType.PVP_ARENA));
    }

    @Test
    public void customSpawnsAndControlProduceRealWorldBindingRequirements() {
        YamlConfiguration cfg =
                StrictYaml.parse(
                        "id: mixed\n"
                            + "event:\n"
                            + "  scope: ARENA\n"
                            + "  type: CUSTOM\n"
                            + "  mechanics:\n"
                            + "    mob-spawning: WAVE_SURVIVAL\n"
                            + "    resources: true\n"
                            + "    control: true\n"
                            + "  objectives:\n"
                            + "    - type: CLEAR_WAVES\n"
                            + "      amount: 2\n"
                            + "mobs:\n"
                            + "  - id: ZOMBIE\n"
                            + "loot: []\n");
        DraftSpec spec = new DraftSpec(DraftSpec.map(cfg.getValues(false)));
        assertTrue(spec.points.containsKey("mob_ZOMBIE"));
        assertTrue(spec.points.containsKey("control"));
        Map<?, ?> result = (Map<?, ?>) spec.compileEvent(null).get("mechanics");
        assertEquals("WAVE_SURVIVAL", result.get("mob-spawning"));
        assertEquals(true, result.get("resources"));
    }

    @Test
    public void incompatibleGlobalModulesAndWaveGoalsFailBeforeInstallation() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new DraftSpec(
                                DraftSpec.map(
                                        StrictYaml.parse(
                                                        "id: bad\n"
                                                            + "event:\n"
                                                            + "  scope: GLOBAL\n"
                                                            + "  type: CUSTOM\n"
                                                            + "  mechanics:\n"
                                                            + "    control: true\n"
                                                            + "  objectives:\n"
                                                            + "    - type: MINE_BLOCK\n"
                                                            + "      amount: 1\n")
                                                .getValues(false))));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new DraftSpec(
                                DraftSpec.map(
                                        StrictYaml.parse(
                                                        "id: bad\n"
                                                            + "event:\n"
                                                            + "  type: CUSTOM\n"
                                                            + "  mechanics:\n"
                                                            + "    mob-spawning: BOSS_FIGHT\n"
                                                            + "  objectives:\n"
                                                            + "    - type: CLEAR_WAVES\n"
                                                            + "      amount: 1\n"
                                                            + "mobs:\n"
                                                            + "  - id: ZOMBIE\n"
                                                            + "    boss: true\n")
                                                .getValues(false))));
    }
}
