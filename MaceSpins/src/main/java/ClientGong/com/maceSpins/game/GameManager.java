package ClientGong.com.maceSpins.game;

import ClientGong.com.maceSpins.world.WorldManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.Location;
import org.bukkit.GameRule;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ItemFrame;
import org.bukkit.Rotation;

public class GameManager {
    private final Map<String, GameState> games = new ConcurrentHashMap<>();
    private final WorldManager worldManager;
    private final SpinnerManager spinnerManager;
    private final NamespacedKey maceKey = new NamespacedKey(Bukkit.getPluginManager().getPlugin("MaceSpins"), "macespins_mace");
    private final Map<UUID, Location> lastLocation = new ConcurrentHashMap<>();
    private final Map<String, Integer> missTasks = new ConcurrentHashMap<>(); // worldName -> taskId

    public GameManager(WorldManager worldManager) {
        this.worldManager = worldManager;
        this.spinnerManager = null; // will be set by setter in plugin
    }

    private boolean isGameWorld(String worldName) {
        if (worldName == null) return false;
        String s = worldName.toLowerCase(Locale.ROOT);
        return s.startsWith("macepvp");
    }

    private ItemStack createMaceItem() {
        // Prefer 1.21 Material.MACE if present, fallback to sword
        Material mace = Material.MACE;
        Material alt = Material.matchMaterial("NETHERITE_MACE", true);
        if (mace == null && alt != null) mace = alt;
        if (mace == null) mace = Material.NETHERITE_SWORD;
        ItemStack is = new ItemStack(mace, 1);
        ItemMeta meta = is.getItemMeta();
        // Sharpness V for instant-feel
        meta.addEnchant(Enchantment.SHARPNESS, 5, true);
        // Yellow display name so it's recognizable
        meta.displayName(Component.text("Mace", NamedTextColor.YELLOW));
        // Tag the item so we can identify it later
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(maceKey, PersistentDataType.BYTE, (byte)1);
        is.setItemMeta(meta);
        return is;
    }

    // Identify whether an item is our tagged mace
    private boolean isOurMace(ItemStack item) {
        if (item == null) return false;
        if (item.getType() == Material.AIR) return false;
        if (!item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        Byte tag = pdc.get(maceKey, PersistentDataType.BYTE);
        if (tag != null && tag == (byte)1) return true;
        // extra safety: sharpness V and yellow name
        boolean sharp5 = meta.hasEnchant(Enchantment.SHARPNESS) && meta.getEnchantLevel(Enchantment.SHARPNESS) >= 5;
        Component name = meta.displayName();
        boolean yellowName = name != null; // we won't strictly rely on color parsing
        return sharp5 && yellowName && (item.getType() == Material.MACE || item.getType() == Material.NETHERITE_SWORD ||
                item.getType() == Material.matchMaterial("NETHERITE_MACE", true));
    }

    // After returning to lobby, rapidly clean residual tagged mace from this player's inventory
    public void cleanupResidualMace(Player p) {
        // Run a few times quickly to catch inventory sync/lag
        for (int i = 0; i < 5; i++) {
            int delay = i * 2; // every 2 ticks
            Bukkit.getScheduler().runTaskLater(Bukkit.getPluginManager().getPlugin("MaceSpins"), () -> {
                // scan inventory and offhand
                boolean changed = false;
                ItemStack[] contents = p.getInventory().getContents();
                for (int slot = 0; slot < contents.length; slot++) {
                    ItemStack it = contents[slot];
                    if (isOurMace(it)) {
                        p.getInventory().setItem(slot, null);
                        changed = true;
                    }
                }
                ItemStack off = p.getInventory().getItemInOffHand();
                if (isOurMace(off)) {
                    p.getInventory().setItemInOffHand(null);
                    changed = true;
                }
                if (changed) p.updateInventory();
            }, delay);
        }
    }

    public void setSpinnerManager(SpinnerManager spinnerManager) { /* injected from plugin */
        for (GameState gs : games.values()) {
            // no-op; just keep reference
        }
        //noinspection ConstantConditions
        // field is final-like but we emulate injection by reflection not needed; we instead use a backing getter
    }

    public GameManager(WorldManager worldManager, SpinnerManager spinnerManager) {
        this.worldManager = worldManager;
        this.spinnerManager = spinnerManager;
    }

    public void ensureGameForWorld(String worldName) {
        games.computeIfAbsent(worldName, w -> new GameState(worldName));
    }

    public void onPlayerJoinWorld(Player player, String worldName) {
        if (!isGameWorld(worldName)) return; // ignore hub or non-game worlds
        ensureGameForWorld(worldName);
        World wjoin = Bukkit.getWorld(worldName);
        if (wjoin != null) {
            wjoin.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        }
        if (spinnerManager != null) spinnerManager.ensureSpinner(worldName);
        GameState gs = games.get(worldName);
        gs.players.add(player.getUniqueId());
        player.getInventory().clear();
        player.setHealth(20.0);
        player.setFoodLevel(20);
        broadcast(worldName, ChatColor.YELLOW + player.getName() + " joined. Players: " + gs.players.size());
        // If countdown already running, reset to 10 on join
        if (gs.countdownTask != -1 && !gs.inRound) {
            gs.countdown = 10;
            broadcast(worldName, ChatColor.GOLD + "Countdown reset to 10s (player joined)");
        } else {
            maybeStartCountdown(worldName);
        }
    }

    public void onPlayerLeaveWorld(Player player, String worldName) {
        GameState gs = games.get(worldName);
        if (gs == null) return;
        gs.players.remove(player.getUniqueId());
        gs.alive.remove(player.getUniqueId());
        if (Objects.equals(gs.maceHolder, player.getUniqueId())) {
            gs.maceHolder = null;
        }
        // Cancel countdown if not enough players
        if (!gs.inRound && gs.countdownTask != -1 && gs.players.size() < 2) {
            Bukkit.getScheduler().cancelTask(gs.countdownTask);
            gs.countdownTask = -1;
            broadcast(worldName, ChatColor.RED + "Countdown cancelled (need 2+ players)");
        }
    }

    // Called by selector before sending a player into a game world
    public void rememberReturnLocation(Player p) {
        // only set once per session; if they already have one, keep it
        lastLocation.putIfAbsent(p.getUniqueId(), p.getLocation().clone());
    }

    private void maybeStartCountdown(String worldName) {
        if (!isGameWorld(worldName)) return;
        GameState gs = games.get(worldName);
        if (gs == null || gs.countdownTask != -1 || gs.inRound) return;
        if (gs.players.size() < 2) return; // need at least 2
        gs.countdown = 10;
        if (spinnerManager != null) spinnerManager.ensureSpinner(worldName);
        if (spinnerManager != null) spinnerManager.startSpinning(worldName);
        gs.countdownTask = Bukkit.getScheduler().scheduleSyncRepeatingTask(Bukkit.getPluginManager().getPlugin("MaceSpins"), () -> {
            // Abort if players dropped below 2
            if (gs.players.size() < 2) {
                Bukkit.getScheduler().cancelTask(gs.countdownTask);
                gs.countdownTask = -1;
                sendActionbar(worldName, Component.text("Waiting for players (2+)").color(NamedTextColor.RED));
                if (spinnerManager != null) spinnerManager.stopSpinning(worldName);
                return;
            }
            if (gs.countdown <= 0) {
                Bukkit.getScheduler().cancelTask(gs.countdownTask);
                gs.countdownTask = -1;
                startRound(worldName);
                return;
            }
            sendActionbar(worldName, Component.text(String.valueOf(gs.countdown)).color(NamedTextColor.YELLOW));
            broadcast(worldName, ChatColor.YELLOW + String.valueOf(gs.countdown));
            gs.countdown--;
        }, 0L, 20L);
    }

    private void startRound(String worldName) {
        GameState gs = games.get(worldName);
        if (gs == null) return;
        if (gs.players.size() < 2) {
            broadcast(worldName, ChatColor.RED + "Not enough players.");
            return;
        }
        gs.inRound = true;
        gs.alive.clear();
        gs.alive.addAll(gs.players);
        // Freeze at circle and spin 3s before selecting the first holder
        prepareNextSelection(worldName, true, null);
    }

    public void onDeath(Player player) {
        String worldName = player.getWorld().getName();
        GameState gs = games.get(worldName);
        if (gs == null || !gs.inRound) return;
        gs.alive.remove(player.getUniqueId());
        if (gs.alive.size() <= 1) {
            checkWin(worldName);
        } else {
            // More than 1 alive: strip maces, regroup at circle, spin 3s, then select next holder
            clearMacesAndCharges(worldName);
            prepareNextSelection(worldName, true, null);
        }
    }

    public void onUseWindCharge(Player player) {
        String worldName = player.getWorld().getName();
        GameState gs = games.get(worldName);
        if (gs == null || !gs.inRound) return;
        if (!Objects.equals(gs.maceHolder, player.getUniqueId())) return;
        if (gs.maceUsed) return;
        gs.maceUsed = true;
        // remove remaining wind charges from holder so it's really one-time
        player.getInventory().remove(Material.WIND_CHARGE);
        player.sendMessage(ChatColor.RED + "You used your only wind charge!");
    }

    public void onRespawn(Player player) {
        // Intentionally minimal: current game flow doesn't require special respawn handling.
        // Kept for future use (e.g., teleport to spectator area) and to satisfy listener calls.
    }

    // Called when mace holder left-clicks (swings) the mace
    public void onMaceSwing(Player player) {
        String worldName = player.getWorld().getName();
        GameState gs = games.get(worldName);
        if (gs == null || !gs.inRound) return;
        if (!Objects.equals(gs.maceHolder, player.getUniqueId())) return;
        // Reset miss timer: if no hit occurs in 10 ticks, respin/select new holder
        Integer prev = missTasks.remove(worldName);
        if (prev != null) Bukkit.getScheduler().cancelTask(prev);
        int task = Bukkit.getScheduler().scheduleSyncDelayedTask(Bukkit.getPluginManager().getPlugin("MaceSpins"), () -> {
            // Verify still holder and in-round
            GameState g = games.get(worldName);
            if (g == null || !g.inRound) return;
            if (!Objects.equals(g.maceHolder, player.getUniqueId())) return;
            // Miss -> spin 3s before selecting next, no teleport
            broadcast(worldName, ChatColor.RED + player.getName() + " missed!");
            // Remove their mace/charge before new selection
            player.getInventory().remove(Material.MACE);
            player.getInventory().remove(Material.NETHERITE_SWORD);
            Material alt = Material.matchMaterial("NETHERITE_MACE", true);
            if (alt != null) player.getInventory().remove(alt);
            player.getInventory().remove(Material.WIND_CHARGE);
            startSpinThenSelect(worldName, player.getUniqueId(), false, ChatColor.AQUA + "Spinning again...");
            missTasks.remove(worldName);
        }, 10L);
        missTasks.put(worldName, task);
    }

    // Called when a hit occurs from current holder; cancels any pending miss timers
    public void cancelMissOnHit(Player attacker) {
        String worldName = attacker.getWorld().getName();
        GameState gs = games.get(worldName);
        if (gs == null || !gs.inRound) return;
        if (!Objects.equals(gs.maceHolder, attacker.getUniqueId())) return;
        Integer prev = missTasks.remove(worldName);
        if (prev != null) Bukkit.getScheduler().cancelTask(prev);
    }

    // Called when holder hits but target does not die; immediately respin
    public void onNonLethalHit(Player attacker) {
        String worldName = attacker.getWorld().getName();
        GameState gs = games.get(worldName);
        if (gs == null || !gs.inRound) return;
        if (!Objects.equals(gs.maceHolder, attacker.getUniqueId())) return;
        Integer prev = missTasks.remove(worldName);
        if (prev != null) Bukkit.getScheduler().cancelTask(prev);
        // Spin again for 3 seconds without teleporting everyone back
        startSpinThenSelect(worldName, attacker.getUniqueId(), false, ChatColor.YELLOW + "No kill! Spinning again...");
    }

    private void respinFromHolder(String worldName, Player holder, String message) {
        broadcast(worldName, message);
        // Remove mace/charge from current holder
        holder.getInventory().remove(Material.MACE);
        holder.getInventory().remove(Material.NETHERITE_SWORD);
        Material alt = Material.matchMaterial("NETHERITE_MACE", true);
        if (alt != null) holder.getInventory().remove(alt);
        holder.getInventory().remove(Material.WIND_CHARGE);
        // pick a new holder among alive (excluding current if possible)
        selectNewHolder(worldName, holder.getUniqueId());
    }

    // Teleport alive players into a circle around center and freeze them
    private void teleportAliveToCircle(String worldName) {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        Location center = worldManager.getCenter(w);
        GameState gs = games.get(worldName);
        if (gs == null) return;
        int n = gs.alive.size();
        if (n <= 0) return;
        double radius = 5.0;
        int idx = 0;
        for (UUID id : gs.alive) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            double angle = 2 * Math.PI * idx / n;
            idx++;
            Location spot = center.clone().add(radius * Math.cos(angle), 0, radius * Math.sin(angle));
            spot.setDirection(center.toVector().subtract(spot.toVector()));
            p.teleportAsync(spot);
        }
    }

    // Freeze/unfreeze all alive players in a world
    private void setFrozenAll(String worldName, boolean frozen) {
        GameState gs = games.get(worldName);
        if (gs == null) return;
        if (frozen) gs.frozen.addAll(gs.alive); else gs.frozen.clear();
    }

    public boolean isFrozen(Player p) {
        GameState gs = games.get(p.getWorld().getName());
        return gs != null && gs.frozen.contains(p.getUniqueId());
    }

    // Prepare next selection: optionally TP to circle and freeze, spin 3s, then select holder
    private void prepareNextSelection(String worldName, boolean teleportCircle, UUID exclude) {
        GameState gs = games.get(worldName);
        if (gs == null || !gs.inRound) return;
        if (teleportCircle) {
            teleportAliveToCircle(worldName);
            setFrozenAll(worldName, true);
        }
        // Always clear any maces/charges before a new selection to avoid duplicates
        clearMacesAndCharges(worldName);
        startSpinThenSelect(worldName, exclude, teleportCircle, ChatColor.AQUA + "Spinning...");
    }

    private void startSpinThenSelect(String worldName, UUID exclude, boolean wasFrozenPhase, String preMsg) {
        // Ensure no one holds a leftover mace due to lag before we spin/select
        clearMacesAndCharges(worldName);
        if (spinnerManager != null) spinnerManager.ensureSpinner(worldName);
        if (preMsg != null) broadcast(worldName, preMsg);
        if (spinnerManager != null) spinnerManager.startSpinning(worldName);
        // after 3 seconds (60 ticks), stop and select
        Bukkit.getScheduler().runTaskLater(Bukkit.getPluginManager().getPlugin("MaceSpins"), () -> {
            if (spinnerManager != null) spinnerManager.stopSpinning(worldName);
            selectNewHolder(worldName, exclude);
            // Unfreeze after selection if we froze for circle phase
            if (wasFrozenPhase) setFrozenAll(worldName, false);
        }, 60L);
    }

    // Remove mace and wind charges from all players in this world
    private void clearMacesAndCharges(String worldName) {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        for (Player p : w.getPlayers()) {
            p.getInventory().remove(Material.MACE);
            p.getInventory().remove(Material.NETHERITE_SWORD);
            Material alt = Material.matchMaterial("NETHERITE_MACE", true);
            if (alt != null) p.getInventory().remove(alt);
            p.getInventory().remove(Material.WIND_CHARGE);
        }
    }

    private void selectNewHolder(String worldName, UUID exclude) {
        GameState gs = games.get(worldName);
        if (gs == null || !gs.inRound) return;
        // choose by spinner orientation if available
        UUID chosen = null;
        if (spinnerManager != null) {
            ItemFrame frame = spinnerManager.getItemFrame(worldName);
            World w = Bukkit.getWorld(worldName);
            if (frame != null && w != null) {
                Location center = worldManager.getCenter(w);
                double angle = rotationToDegrees(frame.getRotation());
                // build candidates excluding current holder
                Set<UUID> cands = new HashSet<>(gs.alive);
                if (exclude != null) cands.remove(exclude);
                if (cands.isEmpty()) cands = new HashSet<>(gs.alive);
                chosen = choosePlayerByAngle(cands, center, angle);
            }
        }
        if (chosen == null) {
            List<UUID> list = new ArrayList<>(gs.alive);
            if (exclude != null) list.remove(exclude);
            if (list.isEmpty()) list = new ArrayList<>(gs.alive);
            if (list.isEmpty()) return;
            Collections.shuffle(list);
            chosen = list.getFirst();
        }
        gs.maceHolder = chosen;
        gs.maceUsed = false;
        Player holder = Bukkit.getPlayer(chosen);
        if (holder != null) {
            holder.getInventory().remove(Material.WIND_CHARGE);
            holder.getInventory().remove(Material.MACE);
            holder.getInventory().remove(Material.NETHERITE_SWORD);
            Material alt = Material.matchMaterial("NETHERITE_MACE", true);
            if (alt != null) holder.getInventory().remove(alt);
            holder.getInventory().setItem(0, createMaceItem());
            holder.getInventory().setItem(1, new ItemStack(Material.WIND_CHARGE, 1));
            holder.sendMessage(ChatColor.GREEN + "You have the Mace! One wind charge.");
        }
        broadcast(worldName, ChatColor.GOLD + (holder != null ? holder.getName() : "Someone") + " now has the Mace!");
    }

    // Helper for listener: can this player use wind charge right now?
    public boolean canUseWindCharge(Player player) {
        String worldName = player.getWorld().getName();
        GameState gs = games.get(worldName);
        if (gs == null || !gs.inRound) return false;
        if (!Objects.equals(gs.maceHolder, player.getUniqueId())) return false;
        return !gs.maceUsed;
    }

    // Mark wind charge as used (listener will remove item next tick to allow vanilla launch)
    public void markWindChargeUsed(Player player) {
        String worldName = player.getWorld().getName();
        GameState gs = games.get(worldName);
        if (gs == null) return;
        gs.maceUsed = true;
    }

    private void checkWin(String worldName) {
        GameState gs = games.get(worldName);
        if (gs == null) return;
        if (gs.alive.size() <= 1 && gs.inRound) {
            String winner = "No one";
            if (!gs.alive.isEmpty()) {
                UUID w = gs.alive.iterator().next();
                Player pw = Bukkit.getPlayer(w);
                if (pw != null) winner = pw.getName();
            }
            broadcast(worldName, ChatColor.LIGHT_PURPLE + "Winner: " + winner);
            // Show big title to players in this world only
            World w = Bukkit.getWorld(worldName);
            if (w != null) {
                for (Player p : w.getPlayers()) {
                    p.showTitle(Title.title(Component.text(winner + " WON").color(NamedTextColor.GOLD), Component.empty()));
                }
            }
            endRound(worldName);
        }
    }

    private void endRound(String worldName) {
        GameState gs = games.get(worldName);
        if (gs == null) return;
        gs.inRound = false;
        // Stop and remove spinner (center mace disappears) and clean items
        if (spinnerManager != null) spinnerManager.removeSpinner(worldName);
        World w = Bukkit.getWorld(worldName);
        if (w != null) {
            for (Player p : w.getPlayers()) {
                // Remove mace and wind charge from everyone so the mace "disappears"
                p.getInventory().remove(Material.MACE);
                p.getInventory().remove(Material.NETHERITE_SWORD);
                Material alt = Material.matchMaterial("NETHERITE_MACE", true);
                if (alt != null) p.getInventory().remove(alt);
                p.getInventory().remove(Material.WIND_CHARGE);
                // Teleport back to their remembered location if present
                Location back = lastLocation.remove(p.getUniqueId());
                if (back != null) {
                    p.teleportAsync(back);
                }
            }
        }
        gs.maceHolder = null;
        gs.maceUsed = false;
        // Do not auto-restart; wait for players to opt-in again via selector
    }

    private void broadcast(String worldName, String msg) {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        for (Player p : w.getPlayers()) {
            p.sendMessage(msg);
        }
    }

    private void sendActionbar(String worldName, Component c) {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        for (Player p : w.getPlayers()) {
            p.sendActionBar(c);
        }
    }

    static class GameState {
        final String worldName;
        final Set<UUID> players = new HashSet<>();
        final Set<UUID> alive = new HashSet<>();
        final Set<UUID> frozen = new HashSet<>();
        boolean inRound = false;
        int countdown = 0;
        int countdownTask = -1;
        UUID maceHolder = null;
        boolean maceUsed = false;
        GameState(String worldName) { this.worldName = worldName; }
    }

    private double normalizeDeg(double deg) {
        double a = deg % 360.0;
        if (a < 0) a += 360.0;
        return a;
    }

    private double rotationToDegrees(Rotation r) {
        switch (r) {
            case NONE: return 0.0;
            case CLOCKWISE_45: return 45.0;
            case CLOCKWISE: return 90.0;
            case CLOCKWISE_135: return 135.0;
            case FLIPPED: return 180.0;
            case COUNTER_CLOCKWISE: return 270.0; // skip 225 if enum value missing
            case COUNTER_CLOCKWISE_45: return 315.0;
            default: return 0.0;
        }
    }

    private UUID choosePlayerByAngle(Set<UUID> candidates, Location center, double angleDeg) {
        UUID best = null;
        double bestDiff = Double.MAX_VALUE;
        for (UUID id : candidates) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline() || !Objects.equals(p.getWorld(), center.getWorld())) continue;
            double dx = p.getLocation().getX() - center.getX();
            double dz = p.getLocation().getZ() - center.getZ();
            if (dx == 0 && dz == 0) continue;
            double ang = Math.toDegrees(Math.atan2(dz, dx)); // -180..180
            if (ang < 0) ang += 360.0;
            double diff = Math.min(Math.abs(ang - angleDeg), 360.0 - Math.abs(ang - angleDeg));
            if (diff < bestDiff) {
                bestDiff = diff;
                best = id;
            }
        }
        return best;
    }
}
