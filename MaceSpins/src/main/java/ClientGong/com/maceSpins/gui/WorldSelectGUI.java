package ClientGong.com.maceSpins.gui;

import ClientGong.com.maceSpins.world.WorldManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class WorldSelectGUI {
    public static final String TITLE = ChatColor.DARK_AQUA + "Select Mace World";

    public static Inventory buildMenu(WorldManager worldManager) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);
        List<String> worlds = worldManager.listWorlds(10);
        // Sort by player count descending (most players first)
        worlds.sort((a, b) -> Integer.compare(worldManager.getPlayerCount(b), worldManager.getPlayerCount(a)));
        int slot = 10;
        for (String w : worlds) {
            int pc = worldManager.getPlayerCount(w);
            Material icon = Material.LIME_WOOL;
            if (pc >= 8) icon = Material.RED_WOOL; // full
            else if (pc >= 4) icon = Material.YELLOW_WOOL; // almost full

            ItemStack item = new ItemStack(icon);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(ChatColor.GOLD + w);
                List<String> lore = new ArrayList<>();
                lore.add(ChatColor.YELLOW + "Players: " + ChatColor.WHITE + pc + ChatColor.GRAY + "/8");
                if (pc >= 8) lore.add(ChatColor.RED + "FULL");
                meta.setLore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(slot, item);
            slot++;
            if (slot == 17) slot = 19;
        }
        return inv;
    }

    public static void open(Player player, WorldManager worldManager) {
        player.openInventory(buildMenu(worldManager));
    }
}
