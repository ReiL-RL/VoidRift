package me.reil.voidrift;

import me.reil.voidrift.arena.ArenaManager;
import me.reil.voidrift.arena.ArenaRollbackManager;
import me.reil.voidrift.arena.WaveSpawner;
import me.reil.voidrift.command.EventAdminCommand;
import me.reil.voidrift.command.EventCommand;
import me.reil.voidrift.config.ConfigUpdater;
import me.reil.voidrift.config.EventsConfig;
import me.reil.voidrift.display.BossBarDisplay;
import me.reil.voidrift.display.SoundManager;
import me.reil.voidrift.event.EventManager;
import me.reil.voidrift.extraction.ExtractionManager;
import me.reil.voidrift.gui.EventGui;
import me.reil.voidrift.integration.CitizensHook;
import me.reil.voidrift.integration.EliteMobsHook;
import me.reil.voidrift.integration.FreeMinecraftModelsHook;
import me.reil.voidrift.integration.MythicMobsHook;
import me.reil.voidrift.integration.SkyBoundHook;
import me.reil.voidrift.integration.SopItemsHook;
import me.reil.voidrift.lang.LangManager;
import me.reil.voidrift.leaderboard.Leaderboard;
import me.reil.voidrift.listener.EventListener;
import me.reil.voidrift.listener.PortalListener;
import me.reil.voidrift.loot.LootManager;
import me.reil.voidrift.modifier.ModifierManager;
import me.reil.voidrift.player.PlayerSettingsManager;
import me.reil.voidrift.portal.PortalManager;
import me.reil.voidrift.reward.RewardManager;
import me.reil.voidrift.stats.StatsManager;
import me.reil.voidrift.wizard.EventWizard;
import me.reil.voidrift.wizard.SetupWizard;
import me.reil.voidrift.wizard.WizardListener;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * VoidRift Plugin.
 *
 * <p>Modes: - Standalone: works independently, rewards via Vault/commands - Addon: integrates with
 * SkyBound Core for island XP, missions, bank rewards
 *
 * <p>Auto integrations when installed: - EliteMobs: spawn EM mobs/bosses in event arenas -
 * FreeMinecraftModels: custom mob models in arenas - MythicMobs: spawn MM mobs in event arenas -
 * Citizens: NPC support for event info
 */
public final class VoidRiftPlugin extends JavaPlugin {

    private EventsConfig eventsConfig;
    private me.reil.voidrift.draft.DraftCommands draftCommands;
    private me.reil.voidrift.wizard.NativeEventEditor nativeEditor;
    private me.reil.voidrift.draft.DraftPositionWizard positionWizard;

    public me.reil.voidrift.draft.DraftPositionWizard getPositionWizard() {
        return positionWizard;
    }

    public me.reil.voidrift.wizard.NativeEventEditor getNativeEditor() {
        return nativeEditor;
    }

    private me.reil.voidrift.draft.EditorServer editorServer;

    public me.reil.voidrift.draft.DraftCommands getDraftCommands() {
        return draftCommands;
    }

    private EventManager eventManager;
    private ArenaManager arenaManager;
    private ArenaRollbackManager arenaRollbackManager;
    private WaveSpawner waveSpawner;
    private PortalManager portalManager;
    private RewardManager rewardManager;
    private me.reil.voidrift.loot.LootOrigins lootOrigins;

    public me.reil.voidrift.loot.LootOrigins getLootOrigins() {
        return lootOrigins;
    }

    private SkyBoundHook skyBoundHook;
    private EliteMobsHook eliteMobsHook;
    private FreeMinecraftModelsHook fmmHook;
    private MythicMobsHook mythicMobsHook;
    private CitizensHook citizensHook;
    private SopItemsHook sopItemsHook;
    private me.reil.voidrift.integration.SopCustomBlocksHook sopCustomBlocksHook;
    private me.reil.voidrift.models.ModelManager modelManager;
    private me.reil.voidrift.reward.ScenarioRewards scenarioRewards;

    public me.reil.voidrift.reward.ScenarioRewards getScenarioRewards() {
        if (scenarioRewards == null)
            scenarioRewards = new me.reil.voidrift.reward.ScenarioRewards(this);
        return scenarioRewards;
    }

    private me.reil.voidrift.models.ModelEditor modelEditor;

    public me.reil.voidrift.models.ModelManager getModelManager() {
        return modelManager;
    }

    public me.reil.voidrift.models.ModelEditor getModelEditor() {
        return modelEditor;
    }

    private SetupWizard setupWizard;
    private me.reil.voidrift.wizard.ArenaWizard arenaWizard;
    private EventWizard eventWizard;
    private me.reil.voidrift.objective.ObjectiveTracker objectiveTracker;
    private me.reil.voidrift.display.EventDisplay eventDisplay;
    private me.reil.voidrift.integration.PlaceholderHook placeholderHook;
    private BossBarDisplay bossBarDisplay;
    private EventGui eventGui;
    private LootManager lootManager;
    private me.reil.voidrift.loot.LootChestManager lootChestManager;
    private ExtractionManager extractionManager;
    private Leaderboard leaderboard;
    private LangManager langManager;
    private SoundManager soundManager;
    private ModifierManager modifierManager;
    private StatsManager statsManager;
    private PlayerSettingsManager playerSettingsManager;
    private me.reil.voidrift.islandwar.IslandWarManager islandWarManager;
    private me.reil.voidrift.islandwar.IslandWarMenu islandWarMenu;
    private BukkitTask schedulerTask;

    private me.reil.voidrift.navigation.EventNavigation navigation;
    private me.reil.voidrift.loot.HintBooks hintBooks;
    private me.reil.voidrift.journal.EventJournal journal;
    public me.reil.voidrift.journal.EventJournal getJournal() { return journal; }
    private me.reil.voidrift.puzzle.PuzzleManager puzzles;
    public me.reil.voidrift.puzzle.PuzzleManager getPuzzles(){return puzzles;}
    public me.reil.voidrift.loot.HintBooks getHintBooks() { return hintBooks; }

    @Override
    public void onEnable() {
        // Config
        updateDefaultConfigs();
        this.eventsConfig = new EventsConfig(this);
        this.eventsConfig.load();

        // Lang
        this.langManager = new LangManager(this);

        // Managers
        this.soundManager = new SoundManager(this);
        this.modifierManager = new ModifierManager(this);
        this.statsManager = new StatsManager(this);
        this.playerSettingsManager = new PlayerSettingsManager(this);
        this.rewardManager = new RewardManager(this);
        this.arenaManager = new ArenaManager(this, eventsConfig);
        this.arenaRollbackManager = new ArenaRollbackManager(this);
        this.waveSpawner = new WaveSpawner(this, arenaManager);
        this.portalManager = new PortalManager(this, eventsConfig);
        this.lootManager = new LootManager(this);
        this.extractionManager = new ExtractionManager(this);
        this.puzzles = new me.reil.voidrift.puzzle.PuzzleManager(this);
        this.hintBooks = new me.reil.voidrift.loot.HintBooks(this);
        this.journal = new me.reil.voidrift.journal.EventJournal(this);
        this.lootChestManager = new me.reil.voidrift.loot.LootChestManager(this);
        this.eventManager =
                new EventManager(
                        this,
                        eventsConfig,
                        arenaManager,
                        waveSpawner,
                        portalManager,
                        rewardManager);

        // Integrations
        this.skyBoundHook = new SkyBoundHook(this);
        this.eliteMobsHook = new EliteMobsHook(this);
        this.fmmHook = new FreeMinecraftModelsHook(this);
        if (!eliteMobsHook.isAvailable()) {
            getLogger()
                    .warning(
                            "EliteMobs is unavailable. EliteMobs mobs/bosses will not work until"
                                    + " installed with a compatible version.");
        }
        if (!fmmHook.isAvailable()) {
            getLogger()
                    .warning(
                            "FreeMinecraftModels is unavailable. FMM models will not work until"
                                    + " installed with a compatible version.");
        }
        this.mythicMobsHook = new MythicMobsHook(this);
        this.citizensHook = new CitizensHook(this);
        this.sopItemsHook = new SopItemsHook(this);
        this.sopCustomBlocksHook = new me.reil.voidrift.integration.SopCustomBlocksHook(this);
        this.lootChestManager.protectCustomBlockChests();
        this.lootChestManager.recoverCustomBlockChests();
        try {
            this.modelManager = new me.reil.voidrift.models.ModelManager(this);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Cannot load VoidRift models.yml", ex);
        }
        this.modelEditor = new me.reil.voidrift.models.ModelEditor(this, modelManager);
        this.setupWizard = new SetupWizard(this);
        this.arenaWizard = new me.reil.voidrift.wizard.ArenaWizard(this);
        this.eventWizard = new EventWizard(this);
        this.draftCommands =
                new me.reil.voidrift.draft.DraftCommands(
                        new me.reil.voidrift.draft.DraftRepository(this), getDataFolder());
        this.editorServer =
                new me.reil.voidrift.draft.EditorServer(
                        this, new me.reil.voidrift.draft.DraftRepository(this));
        this.draftCommands.setEditorServer(editorServer);
        this.positionWizard = new me.reil.voidrift.draft.DraftPositionWizard(this);
        this.positionWizard.recoverOnline();
        this.draftCommands.setPositionWizard(positionWizard);
        Bukkit.getPluginManager().registerEvents(positionWizard, this);
        this.nativeEditor = new me.reil.voidrift.wizard.NativeEventEditor(this);
        this.objectiveTracker = new me.reil.voidrift.objective.ObjectiveTracker(this);
        this.lootOrigins = new me.reil.voidrift.loot.LootOrigins();
        this.eventDisplay = new me.reil.voidrift.display.EventDisplay(this);
        this.placeholderHook = new me.reil.voidrift.integration.PlaceholderHook(this);
        this.bossBarDisplay = new BossBarDisplay(this);
        this.eventGui = new EventGui(this);
        this.leaderboard = new Leaderboard(this);

        Bukkit.getScheduler()
                .runTaskLater(
                        this,
                        new Runnable() {
                            @Override
                            public void run() {
                                new me.reil.voidrift.startup.StartupCleanupManager(
                                                VoidRiftPlugin.this)
                                        .run();
                            }
                        },
                        1L);

        // Island War (only if SkyBound available)
        this.islandWarManager = new me.reil.voidrift.islandwar.IslandWarManager(this);
        this.islandWarMenu = new me.reil.voidrift.islandwar.IslandWarMenu(this, islandWarManager);

        // Init Vault economy cache
        this.rewardManager.initVault();

        // Start display updaters
        this.eventDisplay.start();
        this.bossBarDisplay.start();

        // Register PlaceholderAPI
        this.placeholderHook.register();

        // Commands
        PluginCommand evCmd = getCommand("event");
        if (evCmd != null) {
            EventCommand exec = new EventCommand(this);
            evCmd.setExecutor(exec);
            evCmd.setTabCompleter(exec);
        }
        EventAdminCommand adminExec = new EventAdminCommand(this);
        registerCommand("riftadmin", adminExec);

        // Listeners
        Bukkit.getPluginManager().registerEvents(new EventListener(this, eventManager), this);
        navigation = new me.reil.voidrift.navigation.EventNavigation(this);
        Bukkit.getPluginManager()
                .registerEvents(new PortalListener(this, portalManager, eventManager), this);
        Bukkit.getPluginManager().registerEvents(new WizardListener(this), this);
        Bukkit.getPluginManager().registerEvents(eventGui, this);
        Bukkit.getPluginManager().registerEvents(islandWarMenu, this);
        Bukkit.getPluginManager()
                .registerEvents(
                        new me.reil.voidrift.islandwar.IslandHeartListener(this, islandWarManager),
                        this);

        // Scheduler (event tick every second)
        this.schedulerTask =
                Bukkit.getScheduler()
                        .runTaskTimer(
                                this,
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        eventManager.tick();
                                    }
                                },
                                20L,
                                20L);

        getLogger().info("VoidRift v" + getDescription().getVersion() + " enabled.");
        getLogger().info("Mode: " + (skyBoundHook.isAvailable() ? "SkyBound Addon" : "Standalone"));
        getLogger()
                .info("Loot system: physical chest mode (static=all arena chests, dynamic=count).");
        if (eliteMobsHook.isAvailable()) getLogger().info("EliteMobs integration: enabled");
        if (fmmHook.isAvailable()) getLogger().info("FreeMinecraftModels integration: enabled");
        if (mythicMobsHook.isAvailable()) getLogger().info("MythicMobs integration: enabled");
        if (citizensHook.isAvailable()) getLogger().info("Citizens integration: enabled");
    }

    @Override
    public void onDisable() {
        if (positionWizard != null) positionWizard.close();
        if (editorServer != null) editorServer.close();
        if (schedulerTask != null) schedulerTask.cancel();
        if (eventDisplay != null) eventDisplay.stop();
        if (bossBarDisplay != null) bossBarDisplay.stop();
        if (navigation != null) navigation.close();
        if (lootChestManager != null) lootChestManager.shutdown();
        if (hintBooks != null) hintBooks.close();
        if (journal != null) journal.close();
        if (modelManager != null) modelManager.close();
        if (eventManager != null) eventManager.shutdown();
        if (portalManager != null) portalManager.shutdown();
        if (arenaRollbackManager != null) arenaRollbackManager.shutdown();
        if (waveSpawner != null) waveSpawner.shutdown();
        if (statsManager != null) statsManager.close();
        getLogger().info("VoidRift disabled.");
    }

    public EventsConfig getEventsConfig() {
        return eventsConfig;
    }

    public EventManager getEventManager() {
        return eventManager;
    }

    public ArenaManager getArenaManager() {
        return arenaManager;
    }

    public ArenaRollbackManager getArenaRollbackManager() {
        return arenaRollbackManager;
    }

    public WaveSpawner getWaveSpawner() {
        return waveSpawner;
    }

    public PortalManager getPortalManager() {
        return portalManager;
    }

    public RewardManager getRewardManager() {
        return rewardManager;
    }

    public SkyBoundHook getSkyBoundHook() {
        return skyBoundHook;
    }

    public EliteMobsHook getEliteMobsHook() {
        return eliteMobsHook;
    }

    public FreeMinecraftModelsHook getFmmHook() {
        return fmmHook;
    }

    public MythicMobsHook getMythicMobsHook() {
        return mythicMobsHook;
    }

    public CitizensHook getCitizensHook() {
        return citizensHook;
    }

    public SetupWizard getSetupWizard() {
        return setupWizard;
    }

    public me.reil.voidrift.wizard.ArenaWizard getArenaWizard() {
        return arenaWizard;
    }

    public EventWizard getEventWizard() {
        return eventWizard;
    }

    public me.reil.voidrift.objective.ObjectiveTracker getObjectiveTracker() {
        return objectiveTracker;
    }

    public me.reil.voidrift.display.EventDisplay getEventDisplay() {
        return eventDisplay;
    }

    public me.reil.voidrift.integration.PlaceholderHook getPlaceholderHook() {
        return placeholderHook;
    }

    public BossBarDisplay getBossBarDisplay() {
        return bossBarDisplay;
    }

    public EventGui getEventGui() {
        return eventGui;
    }

    public LootManager getLootManager() {
        return lootManager;
    }

    public Leaderboard getLeaderboard() {
        return leaderboard;
    }

    public LangManager getLang() {
        return langManager;
    }

    public SoundManager getSoundManager() {
        return soundManager;
    }

    public ModifierManager getModifierManager() {
        return modifierManager;
    }

    public StatsManager getStatsManager() {
        return statsManager;
    }

    public PlayerSettingsManager getPlayerSettingsManager() {
        return playerSettingsManager;
    }

    public SopItemsHook getSopItemsHook() {
        return sopItemsHook;
    }

    public me.reil.voidrift.integration.SopCustomBlocksHook getSopCustomBlocksHook() {
        return sopCustomBlocksHook;
    }

    public me.reil.voidrift.loot.LootChestManager getLootChestManager() {
        return lootChestManager;
    }

    public ExtractionManager getExtractionManager() {
        return extractionManager;
    }

    public me.reil.voidrift.islandwar.IslandWarManager getIslandWarManager() {
        return islandWarManager;
    }

    public me.reil.voidrift.islandwar.IslandWarMenu getIslandWarMenu() {
        return islandWarMenu;
    }

    public void updateDefaultConfigs() {
        for (String asset :
                new String[] {
                    "editor/index.html",
                    "editor/editor.css",
                    "editor/core.js",
                    "editor/connection.js",
                    "editor/graph-ui.js",
                    "editor/scenario-ui.js",
                    "editor/simulation.js",
                    "editor/app.js",
                    "editor/START_HERE.txt"
                }) saveResource(asset, true);
        try {
            me.reil.voidrift.draft.OfflineEditor.write(this);
        } catch (java.io.IOException ex) {
            getLogger().warning("Cannot prepare offline editor archive: " + ex.getMessage());
        }
        saveResource("DRAFTS.txt", true);
        saveResource("START_HERE.txt", true);
        saveResource("NATIVE_EDITOR.txt", true);
        saveResource("CHESTS_AND_GRAPHS.txt", true);
        saveResource("MODELS.txt", true);
        saveResource("HINT_BOOKS.txt", true);
        saveResource("PUZZLES.txt", true);
        if (!new java.io.File(getDataFolder(), "models-resourcepack.zip").exists())
            saveResource("models-resourcepack.zip", false);
        saveResource("boss-chest-pack.zip", true);
        new java.io.File(getDataFolder(), "imports").mkdirs();
        if (!new java.io.File(getDataFolder(), "SCENARIOS.txt").exists())
            saveResource("SCENARIOS.txt", false);
        ConfigUpdater.update(this, "config.yml");
        ConfigUpdater.update(this, "lang.yml");
        ConfigUpdater.update(this, "events.yml");
        ConfigUpdater.update(this, "arenas.yml");
        ConfigUpdater.update(this, "portals.yml");
    }

    private void registerCommand(String name, org.bukkit.command.CommandExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().warning("Command not found in plugin.yml: " + name);
            return;
        }
        command.setExecutor(executor);
        if (executor instanceof org.bukkit.command.TabCompleter) {
            command.setTabCompleter((org.bukkit.command.TabCompleter) executor);
        }
        getLogger().info("Registered command: /" + name);
    }
}
