package ClientGong.com.maceSpins.world;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.jetbrains.annotations.NotNull;

import java.util.Random;

public class ArenaChunkGenerator extends ChunkGenerator {
    private static final int ARENA_Y = 64;
    private static final int ARENA_RADIUS = 7; // 15x15 across (radius 7 around center)

    @Override
    public boolean shouldGenerateNoise() { return false; }
    @Override
    public boolean shouldGenerateCaves() { return false; }
    @Override
    public boolean shouldGenerateDecorations() { return false; }
    @Override
    public boolean shouldGenerateMobs() { return false; }
    @Override
    public boolean shouldGenerateStructures() { return false; }

    @Override
    public void generateSurface(@NotNull WorldInfo worldInfo, @NotNull Random random, int chunkX, int chunkZ, @NotNull ChunkData chunkData) {
        // Void world; we'll only place the arena in the spawn chunk (0,0)
        if (chunkX == 0 && chunkZ == 0) {
            for (int x = -ARENA_RADIUS; x <= ARENA_RADIUS; x++) {
                for (int z = -ARENA_RADIUS; z <= ARENA_RADIUS; z++) {
                    if ((x * x) + (z * z) <= (ARENA_RADIUS * ARENA_RADIUS)) {
                        int bx = x + 8; // chunk-local (0..15) around center
                        int bz = z + 8;
                        if (bx >= 0 && bx < 16 && bz >= 0 && bz < 16) {
                            chunkData.setRegion(bx, ARENA_Y, bz, bx + 1, ARENA_Y + 1, bz + 1, Material.BEDROCK);
                        }
                    }
                }
            }
        }
    }

    @Override
    public @NotNull Location getFixedSpawnLocation(@NotNull World world, @NotNull Random random) {
        // Platform is centered around chunk (0,0) local center ~ (8,8)
        return new Location(world, 8.5, ARENA_Y + 1, 8.5);
    }
}
