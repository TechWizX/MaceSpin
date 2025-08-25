package ClientGong.com.maceSpins.game;

import ClientGong.com.maceSpins.world.WorldManager;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.block.BlockFace;
import org.bukkit.Rotation;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.Plugin;
 

import java.util.*;

public class SpinnerManager {
    public static final String META_KEY = "macespins_spinner";

    private final Plugin plugin;
    private final WorldManager worldManager;
    private final Map<String, UUID> spinnerIds = new HashMap<>();
    private final Map<String, Integer> spinTasks = new HashMap<>();
    private final Map<String, Integer> cleanupTasks = new HashMap<>();

    public SpinnerManager(Plugin plugin, WorldManager worldManager) {
        this.plugin = plugin;
        this.worldManager = worldManager;
    }

    public void ensureSpinner(String worldName) {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        Entity existing = findSpinner(w);
        if (existing == null || !(existing instanceof ItemFrame)) {
            // Remove wrong-type leftover
            if (existing != null) existing.remove();
            Location center = worldManager.getCenter(w);
            // Place slightly above ground so it looks on the floor
            center.setY(Math.floor(center.getY()) + 0.01);
            cleanupStrays(w, center);
            ItemFrame frame = w.spawn(center, ItemFrame.class, f -> {
                f.setFacingDirection(BlockFace.UP, true);
                f.setVisible(false);
                f.setFixed(true);
                f.setInvulnerable(true);
                f.setPersistent(true);
                f.setSilent(true);
                f.setRotation(Rotation.NONE);
                f.setMetadata(META_KEY, new FixedMetadataValue(plugin, true));
                f.setItem(createMaceItem(), false);
            });
            spinnerIds.put(worldName, frame.getUniqueId());
            cleanupDuplicates(w, frame.getUniqueId());
            cleanupStrays(w, center);
        } else {
            spinnerIds.put(worldName, existing.getUniqueId());
            Location center = worldManager.getCenter(w);
            // Ensure correct item is shown even for existing spinner
            if (existing instanceof ItemFrame frame) {
                frame.setItem(createMaceItem(), false);
                frame.setVisible(false);
                frame.setFixed(true);
                frame.setInvulnerable(true);
                frame.setRotation(Rotation.NONE);
                if (!existing.hasMetadata(META_KEY))
                    existing.setMetadata(META_KEY, new FixedMetadataValue(plugin, true));
            }
            cleanupDuplicates(w, existing.getUniqueId());
            cleanupStrays(w, center);
        }
        startCleanup(worldName);
        startSpinning(worldName);
    }

    public void startSpinning(String worldName) {
        stopSpinning(worldName);
        int task = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
            ItemFrame frame = getItemFrame(worldName);
            if (frame == null || frame.isDead()) return;
            Rotation r = frame.getRotation();
            Rotation next;
            switch (r) {
                case NONE:
                    next = Rotation.CLOCKWISE_45; break;
                case CLOCKWISE_45:
                    next = Rotation.CLOCKWISE; break;
                case CLOCKWISE:
                    next = Rotation.CLOCKWISE_135; break;
                case CLOCKWISE_135:
                    next = Rotation.FLIPPED; break;
                case FLIPPED:
                    next = Rotation.COUNTER_CLOCKWISE; break; // skip CCW_135 if not present
                case COUNTER_CLOCKWISE:
                    next = Rotation.COUNTER_CLOCKWISE_45; break;
                case COUNTER_CLOCKWISE_45:
                default:
                    next = Rotation.NONE; break;
            }
            frame.setRotation(next);
        }, 0L, 2L); // fast spin
        spinTasks.put(worldName, task);
    }

    public void stopSpinning(String worldName) {
        Integer t = spinTasks.remove(worldName);
        if (t != null) Bukkit.getScheduler().cancelTask(t);
    }

    public void removeSpinner(String worldName) {
        stopSpinning(worldName);
        Integer c = cleanupTasks.remove(worldName);
        if (c != null) Bukkit.getScheduler().cancelTask(c);
        ItemFrame frame = getItemFrame(worldName);
        if (frame != null && !frame.isDead()) {
            frame.removeMetadata(META_KEY, plugin);
            frame.remove();
        }
        spinnerIds.remove(worldName);
    }

    private void startCleanup(String worldName) {
        Integer prev = cleanupTasks.remove(worldName);
        if (prev != null) Bukkit.getScheduler().cancelTask(prev);
        int task = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
            World w = Bukkit.getWorld(worldName);
            if (w == null) return;
            Location center = worldManager.getCenter(w);
            cleanupStrays(w, center);
        }, 0L, 100L); // every 5 seconds
        cleanupTasks.put(worldName, task);
    }

    public ItemFrame getItemFrame(String worldName) {
        UUID id = spinnerIds.get(worldName);
        if (id == null) return null;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return null;
        Entity e = Bukkit.getEntity(id);
        if (e instanceof ItemFrame && e.hasMetadata(META_KEY)) return (ItemFrame) e;
        Entity found = findSpinner(w);
        return (found instanceof ItemFrame) ? (ItemFrame) found : null;
    }

    private Entity findSpinner(World w) {
        for (Entity e : w.getEntities()) {
            if (e.hasMetadata(META_KEY)) return e;
        }
        return null;
    }

    private void cleanupDuplicates(World w, UUID keepId) {
        for (Entity e : w.getEntities()) {
            if (e.hasMetadata(META_KEY) && !e.getUniqueId().equals(keepId)) {
                e.remove();
            }
        }
    }

    private ItemStack createMaceItem() {
        try {
            return new ItemStack(Material.MACE);
        } catch (Throwable t) {
            plugin.getLogger().warning("[Spinner] Material.MACE not available, falling back to NETHERITE_SWORD");
            return new ItemStack(Material.NETHERITE_SWORD);
        }
    }

    private void cleanupStrays(World w, Location center) {
        double r2 = 144.0; // 12 block radius squared
        for (Entity e : w.getEntities()) {
            Location l = e.getLocation();
            double dx = l.getX() - center.getX();
            double dz = l.getZ() - center.getZ();
            if (dx*dx + dz*dz > r2) continue;

            // Remove ANY dropped items near center
            if (e instanceof org.bukkit.entity.Item) {
                e.remove();
                continue;
            }

            // Remove item frames that are NOT our spinner
            if (e instanceof ItemFrame) {
                if (!e.hasMetadata(META_KEY)) {
                    e.remove();
                    continue;
                } else {
                    continue; // keep our spinner
                }
            }

            // Remove ANY armor stands near center (we no longer use them)
            if (e instanceof ArmorStand as) {
                e.remove();
            }
        }
    }
}
