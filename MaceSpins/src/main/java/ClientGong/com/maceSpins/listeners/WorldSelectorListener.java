package ClientGong.com.maceSpins.listeners;

import ClientGong.com.maceSpins.MaceSpins;
import ClientGong.com.maceSpins.commands.BotpCommand;
import ClientGong.com.maceSpins.game.GameManager;
import ClientGong.com.maceSpins.gui.WorldSelectGUI;
import ClientGong.com.maceSpins.world.WorldManager;
import org.bukkit.ChatColor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public class WorldSelectorListener implements Listener {
    private final MaceSpins plugin;
    private final WorldManager worldManager;
    private final GameManager gameManager;

    public WorldSelectorListener(MaceSpins plugin, WorldManager worldManager, GameManager gameManager) {
        this.plugin = plugin;
        this.worldManager = worldManager;
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onRightClickBot(PlayerInteractAtEntityEvent event) {
        Entity e = event.getRightClicked();
        if (e.hasMetadata(BotpCommand.BOTPCommandMetaKey())) {
            event.setCancelled(true);
            WorldSelectGUI.open(event.getPlayer(), worldManager);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getView().getTitle().equals(WorldSelectGUI.TITLE)) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null) return;
            ItemMeta meta = clicked.getItemMeta();
            if (meta == null || meta.getDisplayName() == null) return;
            String name = ChatColor.stripColor(meta.getDisplayName());
            Player p = (Player) event.getWhoClicked();
            p.closeInventory();
            int count = worldManager.getPlayerCount(name);
            if (count >= 8) {
                p.sendMessage(ChatColor.RED + "That world is full (8/8). Pick another.");
                return;
            }
            // Remember return location before joining the game world
            gameManager.rememberReturnLocation(p);
            worldManager.sendToWorld(p, name);
            p.sendMessage(ChatColor.GREEN + "Sending you to " + name + "...");
        }
    }
}
