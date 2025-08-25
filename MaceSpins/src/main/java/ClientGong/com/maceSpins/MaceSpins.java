package ClientGong.com.maceSpins;

import org.bukkit.plugin.java.JavaPlugin;
import ClientGong.com.maceSpins.world.WorldManager;
import ClientGong.com.maceSpins.game.GameManager;
import ClientGong.com.maceSpins.commands.CrateCommand;
import ClientGong.com.maceSpins.commands.BotpCommand;
import ClientGong.com.maceSpins.listeners.WorldSelectorListener;
import ClientGong.com.maceSpins.listeners.GameListener;
import org.bukkit.plugin.PluginManager;
import ClientGong.com.maceSpins.game.SpinnerManager;
import ClientGong.com.maceSpins.listeners.SpinnerProtectListener;

public final class MaceSpins extends JavaPlugin {

    private WorldManager worldManager;
    private GameManager gameManager;
    private SpinnerManager spinnerManager;

    @Override
    public void onEnable() {
        // Ensure config.yml exists in plugin data folder
        saveDefaultConfig();

        // Plugin startup logic
        this.worldManager = new WorldManager();
        this.spinnerManager = new SpinnerManager(this, worldManager);
        this.gameManager = new GameManager(worldManager, spinnerManager);

        // Commands
        if (getCommand("crate") != null) {
            getCommand("crate").setExecutor(new CrateCommand(worldManager));
        }
        if (getCommand("botp") != null) {
            getCommand("botp").setExecutor(new BotpCommand(this));
        }

        // Listeners
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new WorldSelectorListener(this, worldManager, gameManager), this);
        pm.registerEvents(new GameListener(gameManager, this), this);
        pm.registerEvents(new SpinnerProtectListener(this), this);
        // Config validation / info
        boolean legacyProto = getConfig().getBoolean("npc.useProtocolLib", false);
        if (legacyProto) {
            getLogger().warning("Config 'npc.useProtocolLib' is legacy and ignored. Citizens2 is used for NPCs.");
        }
        if (getConfig().getBoolean("npc.anchorArmorStand", false)) {
            getLogger().warning("Config 'npc.anchorArmorStand' is legacy and ignored.");
        }
        boolean useProfile = getConfig().getBoolean("npc.usePlayerProfileSkin", true);
        String skinName = getConfig().getString("npc.skinName", "");
        String title = getConfig().getString("npc.title", "Mace Spin");
        getLogger().info("Config loaded: npc.title='" + title + "', npc.skinName='" + skinName + "', npc.usePlayerProfileSkin=" + useProfile);
    }

    @Override
    public void onDisable() {
        // Plugin shutdown logic
    }

    public WorldManager getWorldManager() {
        return worldManager;
    }
}
