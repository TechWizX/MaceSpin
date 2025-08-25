package ClientGong.com.maceSpins.listeners;

import ClientGong.com.maceSpins.MaceSpins;
import ClientGong.com.maceSpins.game.SpinnerManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.entity.Entity;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;

public class SpinnerProtectListener implements Listener {
    private final MaceSpins plugin;

    public SpinnerProtectListener(MaceSpins plugin) {
        this.plugin = plugin;
    }

    private boolean isSpinner(Entity e) {
        return e != null && e.hasMetadata(SpinnerManager.META_KEY);
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        if (isSpinner(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (isSpinner(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (isSpinner(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }
}
