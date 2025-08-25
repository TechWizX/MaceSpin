package ClientGong.com.maceSpins.commands;

import ClientGong.com.maceSpins.world.WorldManager;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

public class CrateCommand implements CommandExecutor {
    private final WorldManager worldManager;

    public CrateCommand(WorldManager worldManager) {
        this.worldManager = worldManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        worldManager.createDefaultWorlds(10);
        sender.sendMessage(ChatColor.GREEN + "Created/loaded worlds macepvp1..macepvp10 with void arenas.");
        return true;
    }
}
