package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.wizard.*;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.junit.Test;

import java.util.Map;
import java.util.UUID;

public class WizardNavigationTest {
    @SuppressWarnings("unchecked")
    private ArenaWizardSession attach(
            ArenaWizard wizard, Player player, ArenaTemplate template, String source)
            throws Exception {
        ArenaWizardSession session = new ArenaWizardSession("test", "world");
        session.setTemplate(template);
        session.setStep(ArenaWizardStep.ADD_MOB_POOL);
        session.setPendingMobType(source);
        session.setAwaitingChatInput(true);
        session.setMobEntryState(ArenaWizardSession.MobEntryState.AWAITING_ID);
        java.lang.reflect.Field field = ArenaWizard.class.getDeclaredField("sessions");
        field.setAccessible(true);
        ((Map<UUID, ArenaWizardSession>) field.get(wizard)).put(player.getUniqueId(), session);
        return session;
    }

    @Test
    public void mobQuestionsDependOnProviderAndScenario() throws Exception {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        when(plugin.getFmmHook().isAvailable()).thenReturn(true);
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        ArenaWizard wizard = new ArenaWizard(plugin);
        ArenaWizardSession elite = attach(wizard, player, ArenaTemplate.BOSS_FIGHT, "ELITEMOBS");
        wizard.handleChat(player, "boss.yml");
        assertEquals(ArenaWizardSession.MobEntryState.AWAITING_BOSS, elite.getMobEntryState());
        wizard.handleChat(player, "no");
        assertEquals(ArenaWizardSession.MobEntryState.AWAITING_WEIGHT, elite.getMobEntryState());
        ArenaWizardSession wave = attach(wizard, player, ArenaTemplate.WAVE_SURVIVAL, "MYTHICMOBS");
        wizard.handleChat(player, "VoidGuard");
        assertEquals(ArenaWizardSession.MobEntryState.AWAITING_WAVE, wave.getMobEntryState());
        wizard.handleChat(player, "2");
        assertEquals(2, wave.getPendingWave());
        assertEquals(ArenaWizardSession.MobEntryState.AWAITING_BOSS, wave.getMobEntryState());
        ArenaWizardSession vanilla = attach(wizard, player, ArenaTemplate.COMBAT, "VANILLA");
        wizard.handleChat(player, "not_a_mob");
        assertEquals(ArenaWizardSession.MobEntryState.AWAITING_ID, vanilla.getMobEntryState());
        wizard.handleChat(player, "zombie");
        assertEquals("ZOMBIE", vanilla.getPendingMobId());
        assertEquals(ArenaWizardSession.MobEntryState.AWAITING_MODEL, vanilla.getMobEntryState());
        wizard.handleChat(player, "-");
        assertEquals(ArenaWizardSession.MobEntryState.AWAITING_BOSS, vanilla.getMobEntryState());
    }

    @Test
    public void goingBackRestoresTheMobWhoseSpawnsWereBeingEdited() {
        ArenaWizardSession s = new ArenaWizardSession("test", "world");
        s.setCurrentSpawnMobId("ZOMBIE");
        s.setStep(ArenaWizardStep.ADD_SPAWN_POINTS);
        s.setStep(ArenaWizardStep.ADD_MOB_POOL);
        s.setCurrentSpawnMobId(null);
        assertTrue(s.goBack());
        assertEquals(ArenaWizardStep.ADD_SPAWN_POINTS, s.getStep());
        assertEquals("ZOMBIE", s.getCurrentSpawnMobId());
    }

    @Test
    public void eventBackSkipsUnusedScheduleQuestionsAndWarArenaSteps() {
        VoidRiftPlugin plugin = mock(VoidRiftPlugin.class, RETURNS_DEEP_STUBS);
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        EventWizard wizard = new EventWizard(plugin);
        wizard.start(player, "war");
        for (String answer : new String[] {"War", "-", "ISLAND_WAR", "default", "300", "manual"})
            assertTrue(wizard.handleChat(player, answer));
        clearInvocations(plugin.getLang());
        wizard.handleChat(player, "back");
        verify(plugin.getLang()).msg("messages.event-wizard.step6");
        verify(plugin.getLang(), never()).msg("messages.event-wizard.step6-time");
        wizard.handleChat(player, "manual");
        wizard.handleChat(player, "1");
        clearInvocations(plugin.getLang());
        wizard.handleChat(player, "10");
        verify(plugin.getLang()).msg("messages.event-wizard.step13");
        verify(plugin.getLang(), never()).msg("messages.event-wizard.step9");
        verify(plugin.getLang(), never()).msg("messages.event-wizard.step12-exit");
        clearInvocations(plugin.getLang());
        wizard.handleChat(player, "back");
        verify(plugin.getLang()).msg("messages.event-wizard.step8");
    }

    @Test
    public void arenaBackTraversesVisitedStepsAndKeepsSettings() {
        ArenaWizardSession s = new ArenaWizardSession("test", "world");
        s.setTemplate(ArenaTemplate.COMBAT);
        s.setPos1(new Location(null, 1, 2, 3));
        s.setStep(ArenaWizardStep.SET_POS1);
        s.setStep(ArenaWizardStep.SET_POS2);
        s.setStep(ArenaWizardStep.ADD_MOB_POOL);
        assertTrue(s.goBack());
        assertEquals(ArenaWizardStep.SET_POS2, s.getStep());
        assertTrue(s.goBack());
        assertEquals(ArenaWizardStep.SET_POS1, s.getStep());
        assertEquals(1, s.getPos1().getX(), 0);
        s.setStep(ArenaWizardStep.SET_POS2);
        s.setStep(ArenaWizardStep.SET_POS2);
        assertTrue(s.goBack());
        assertEquals(ArenaWizardStep.SET_POS1, s.getStep());
    }

    @Test
    public void portalBackTraversesActualRouteAndPreservesPositions() {
        WizardSession s = new WizardSession("test", WizardStep.CHOOSE_TYPE, null);
        s.setStep(WizardStep.SET_ENTRY);
        s.setEntryLocation(new Location(null, 10, 64, 20));
        s.setStep(WizardStep.SET_DEST);
        s.setStep(WizardStep.SET_EXIT);
        assertTrue(s.goBack());
        assertEquals(WizardStep.SET_DEST, s.getStep());
        assertTrue(s.goBack());
        assertEquals(WizardStep.SET_ENTRY, s.getStep());
        assertEquals(10, s.getEntryLocation().getX(), 0);
        assertFalse(s.goBack());
    }
}
