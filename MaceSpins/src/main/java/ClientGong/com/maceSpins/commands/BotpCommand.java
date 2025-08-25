package ClientGong.com.maceSpins.commands;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import ClientGong.com.maceSpins.MaceSpins;
import ClientGong.com.maceSpins.npc.NPCManager;

public class BotpCommand implements CommandExecutor {
    public static final String BOT_META = "macespins_world_selector";
    private final MaceSpins plugin;

    public BotpCommand(MaceSpins plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Players only.");
            return true;
        }
        World w = p.getWorld();
        Location loc = p.getLocation();
        NPCManager npcMgr = new NPCManager(plugin, plugin.getWorldManager());
        boolean useProfile = plugin.getConfig().getBoolean("npc.usePlayerProfileSkin", true);
        if (useProfile) {
            npcMgr.spawnSelectorNPCFromPlayer(p);
            sender.sendMessage(ChatColor.GREEN + "Spawned world selector NPC with your current skin.");
        } else {
            String skin = plugin.getConfig().getString("npc.skinName", p.getName());
            npcMgr.spawnSelectorNPC(loc, skin);
            sender.sendMessage(ChatColor.GREEN + "Spawned world selector NPC with Mojang skin: " + ChatColor.AQUA + skin);
        }
        return true;
    }

    public static String BOTPCommandMetaKey() { return BOT_META; }
}
