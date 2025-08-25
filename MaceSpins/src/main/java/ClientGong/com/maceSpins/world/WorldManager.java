package ClientGong.com.maceSpins.world;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class WorldManager {
    public static final String WORLD_PREFIX = "macepvp";

    public World getOrCreateWorld(String name) {
        World world = Bukkit.getWorld(name);
        if (world == null) {
            WorldCreator wc = new WorldCreator(name);
            wc.generator(new ArenaChunkGenerator());
            world = wc.createWorld();
            if (world != null) {
                world.setPVP(true);
                world.setSpawnLocation(new Location(world, 8.5, 65, 8.5));
                world.setTime(6000);
                world.setStorm(false);
                world.setGameRuleValue("doDaylightCycle", "false");
                world.setGameRuleValue("doMobSpawning", "false");
                world.setGameRuleValue("doWeatherCycle", "false");
                // Preload spawn chunk to ensure platform exists before teleport
                world.getChunkAt(0, 0).load(true);
            }
        }
        return world;
    }

    public void createDefaultWorlds(int count) {
        for (int i = 1; i <= count; i++) {
            getOrCreateWorld(WORLD_PREFIX + i);
        }
    }

    public int getPlayerCount(String worldName) {
        World w = Bukkit.getWorld(worldName);
        return w == null ? 0 : w.getPlayers().size();
        
    }

    public List<String> listWorlds(int count) {
        List<String> names = new ArrayList<>();
        for (int i = 1; i <= count; i++) names.add(WORLD_PREFIX + i);
        return names;
    }

    public void sendToWorld(Player player, String worldName) {
        World w = getOrCreateWorld(worldName);
        if (w == null) return;
        if (w.getPlayers().size() >= 8) {
            player.sendMessage("§cThat world is full (8/8). Pick another.");
            return;
        }
        player.teleport(Objects.requireNonNull(w.getSpawnLocation()));
    }

    public Location getCenter(World world) {
        return new Location(world, 8.5, 65, 8.5);
    }
}
