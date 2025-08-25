package ClientGong.com.maceSpins.listeners;

import ClientGong.com.maceSpins.MaceSpins;
import ClientGong.com.maceSpins.game.GameManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.Location;

public class GameListener implements Listener {
    private final GameManager gameManager;
    private final MaceSpins plugin;

    public GameListener(GameManager gameManager, MaceSpins plugin) {
        this.gameManager = gameManager;
        this.plugin = plugin;
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        if (!gameManager.isFrozen(p)) return;
        // Prevent any position change; allow only head rotation
        if (event.getFrom().getX() != event.getTo().getX() ||
                event.getFrom().getY() != event.getTo().getY() ||
                event.getFrom().getZ() != event.getTo().getZ()) {
            event.setTo(event.getFrom());
        }
    }

    @EventHandler
    public void onMoveVoidCheck(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        World w = p.getWorld();
        String wn = w.getName();
        if (!wn.toLowerCase().startsWith("macepvp")) return;
        double minY = w.getMinHeight() + 1;
        if (p.getLocation().getY() < minY) {
            // Treat as death to keep round flow moving
            gameManager.onDeath(p);
            // Teleport to safe center at ground level to avoid falling loop
            Location center = Bukkit.getWorld(wn) != null ? Bukkit.getWorld(wn).getSpawnLocation() : w.getSpawnLocation();
            p.teleportAsync(center);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        String worldName = p.getWorld().getName();
        // If they logged back into a mace world in an odd state, send to main spawn
        if (worldName.toLowerCase().startsWith("macepvp")) {
            World main = Bukkit.getWorlds().isEmpty() ? p.getWorld() : Bukkit.getWorlds().get(0);
            if (main != null && !main.getName().toLowerCase().startsWith("macepvp")) {
                p.teleportAsync(main.getSpawnLocation());
                gameManager.cleanupResidualMace(p);
                return;
            }
        }
        gameManager.onPlayerJoinWorld(p, worldName);
        // If joining a non-mace world, ensure no tagged mace remains
        if (!p.getWorld().getName().toLowerCase().startsWith("macepvp")) {
            gameManager.cleanupResidualMace(p);
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player p = event.getPlayer();
        String from = event.getFrom().getName();
        String to = p.getWorld().getName();
        if (from != null) gameManager.onPlayerLeaveWorld(p, from);
        gameManager.onPlayerJoinWorld(p, to);
        // After switching worlds, quickly strip any tagged mace if landing in non-game world
        if (!to.toLowerCase().startsWith("macepvp")) {
            gameManager.cleanupResidualMace(p);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        String worldName = p.getWorld().getName();
        gameManager.onPlayerLeaveWorld(p, worldName);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        gameManager.onDeath(p);
        p.sendMessage(ChatColor.RED + "You died! You'll spectate until next round.");
        p.spigot().respawn();
        // Clear death screen remnants shortly after respawn
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            p.closeInventory();
            p.showTitle(net.kyori.adventure.title.Title.title(net.kyori.adventure.text.Component.empty(), net.kyori.adventure.text.Component.empty()));
        }, 2L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        gameManager.onRespawn(p);
        if (!p.getWorld().getName().toLowerCase().startsWith("macepvp")) {
            gameManager.cleanupResidualMace(p);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Action a = event.getAction();
        Player p = event.getPlayer();
        // Right-click wind charge handling
        if (a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK) {
            if (p.getInventory().getItemInMainHand().getType() == Material.WIND_CHARGE ||
                    p.getInventory().getItemInOffHand().getType() == Material.WIND_CHARGE) {
                if (!gameManager.canUseWindCharge(p)) return;
                gameManager.markWindChargeUsed(p);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    p.getInventory().remove(Material.WIND_CHARGE);
                    p.sendMessage(ChatColor.RED + "You used your only wind charge!");
                }, 1L);
                return;
            }
        }
        // Left-click mace swing handling
        if (a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK) {
            Material main = p.getInventory().getItemInMainHand().getType();
            Material off = p.getInventory().getItemInOffHand().getType();
            boolean hasMace = (main == Material.MACE || off == Material.MACE ||
                    main == Material.NETHERITE_SWORD || off == Material.NETHERITE_SWORD ||
                    Material.matchMaterial("NETHERITE_MACE", true) == main ||
                    Material.matchMaterial("NETHERITE_MACE", true) == off);
            if (hasMace) {
                gameManager.onMaceSwing(p);
            }
        }
    }

    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)) return;
        Player attacker = (Player) event.getDamager();
        Material main = attacker.getInventory().getItemInMainHand().getType();
        Material off = attacker.getInventory().getItemInOffHand().getType();
        boolean hasMace = (main == Material.MACE || off == Material.MACE ||
                main == Material.NETHERITE_SWORD || off == Material.NETHERITE_SWORD ||
                Material.matchMaterial("NETHERITE_MACE", true) == main ||
                Material.matchMaterial("NETHERITE_MACE", true) == off);
        if (!hasMace) return;

        // Determine lethal vs non-lethal
        double finalDamage = event.getFinalDamage();
        double targetHealth = 0.0;
        if (event.getEntity() instanceof Player) {
            targetHealth = ((Player) event.getEntity()).getHealth();
        } else {
            // For non-player entities, treat any hit as non-lethal handling for respin logic
            targetHealth = Double.MAX_VALUE;
        }
        boolean lethal = finalDamage >= targetHealth;
        if (lethal) {
            // Lethal hit ends the holder's turn naturally; just cancel miss timer
            gameManager.cancelMissOnHit(attacker);
        } else {
            // Non-lethal hit -> immediate respin
            gameManager.onNonLethalHit(attacker);
        }
    }
}
