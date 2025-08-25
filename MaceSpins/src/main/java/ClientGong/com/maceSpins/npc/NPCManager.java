package ClientGong.com.maceSpins.npc;

import ClientGong.com.maceSpins.MaceSpins;
import ClientGong.com.maceSpins.gui.WorldSelectGUI;
import ClientGong.com.maceSpins.world.WorldManager;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.trait.Trait;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.plugin.Plugin;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.logging.Logger;

public class NPCManager {
    private final Plugin plugin;
    private final WorldManager worldManager;
    private final boolean citizensAvailable;
    private Integer citizensNpcId = null;

    public NPCManager(MaceSpins plugin, WorldManager worldManager) {
        this.plugin = plugin;
        this.worldManager = worldManager;
        this.citizensAvailable = Bukkit.getPluginManager().getPlugin("Citizens") != null;
        if (citizensAvailable) {
            // Register Citizens right-click listener to open GUI
            Bukkit.getPluginManager().registerEvents(new Listener() {
                @EventHandler
                public void onNPCClick(NPCRightClickEvent event) {
                    NPC clicked = event.getNPC();
                    int clickedId = (clicked == null ? -1 : clicked.getId());
                    plugin.getLogger().info("Citizens NPCRightClickEvent: clickedId=" + clickedId + ", trackedId=" + citizensNpcId);
                    if (citizensNpcId != null && clicked != null && clicked.getId() == citizensNpcId) {
                        Player p = event.getClicker();
                        plugin.getLogger().info("Opening WorldSelectGUI for player " + p.getName() + " via NPC id=" + citizensNpcId);
                        Bukkit.getScheduler().runTask(plugin, () -> WorldSelectGUI.open(p, worldManager));
                    }
                }
            }, plugin);

            // Fallback: also listen to Bukkit interact events and route to the same GUI
            Bukkit.getPluginManager().registerEvents(new Listener() {
                @EventHandler
                public void onInteractEntity(PlayerInteractEntityEvent event) {
                    if (citizensNpcId == null) return;
                    Entity entity = event.getRightClicked();
                    if (entity == null) return;
                    NPC npc = CitizensAPI.getNPCRegistry().getNPC(entity);
                    if (npc == null) return;
                    int clickedId = npc.getId();
                    plugin.getLogger().info("Bukkit Interact: clickedId=" + clickedId + ", trackedId=" + citizensNpcId);
                    if (clickedId == citizensNpcId) {
                        Player p = event.getPlayer();
                        plugin.getLogger().info("Opening WorldSelectGUI (fallback) for player " + p.getName() + " via NPC id=" + citizensNpcId);
                        Bukkit.getScheduler().runTask(plugin, () -> WorldSelectGUI.open(p, worldManager));
                    }
                }
            }, plugin);
        } else {
            plugin.getLogger().warning("Citizens not found. NPC features are disabled.");
        }
    }

    // Reflection-based extraction of the 'textures' property from PlayerProfile
    private SkinData extractSkinFromPlayer(Player p) {
        try {
            Object profile = p.getClass().getMethod("getPlayerProfile").invoke(p);
            if (profile == null) return null;
            Object props = profile.getClass().getMethod("getProperties").invoke(profile);
            if (props == null) return null;
            java.util.UUID uuid = p.getUniqueId();
            for (Object prop : (java.util.Collection<?>) props) {
                String name = String.valueOf(prop.getClass().getMethod("getName").invoke(prop));
                if ("textures".equalsIgnoreCase(name)) {
                    String value = String.valueOf(prop.getClass().getMethod("getValue").invoke(prop));
                    Object sigObj = null;
                    try { sigObj = prop.getClass().getMethod("getSignature").invoke(prop); } catch (Throwable ignored) {}
                    String signature = sigObj == null ? null : String.valueOf(sigObj);
                    plugin.getLogger().info("PlayerProfile textures found: valueLen=" + (value == null ? 0 : value.length()) + ", hasSignature=" + (signature != null));
                    if (value != null && !value.isEmpty()) {
                        return new SkinData(uuid == null ? null : uuid.toString().replace("-", ""), value, signature);
                    }
                }
            }
            plugin.getLogger().warning("No 'textures' property found in PlayerProfile for " + p.getName());
        } catch (Throwable t) {
            plugin.getLogger().warning("extractSkinFromPlayer failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        return null;
    }

    public void spawnSelectorNPC(Location loc, String username) {
        if (!citizensAvailable) {
            plugin.getLogger().warning("Cannot spawn NPC: Citizens is not installed or not enabled.");
            return;
        }
        // Fetch skin asynchronously, then spawn on main thread with persistent skin data
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            SkinData skin = fetchSkin(username);
            Bukkit.getScheduler().runTask(plugin, () -> spawnCitizensNPCWithSkin(loc, username, skin));
        });
    }

    // Preferred: copy the player's current skin directly, no HTTP required
    public void spawnSelectorNPCFromPlayer(Player player) {
        if (!citizensAvailable) {
            plugin.getLogger().warning("Cannot spawn NPC: Citizens is not installed or not enabled.");
            return;
        }
        Location loc = player.getLocation();
        String username = player.getName();
        Bukkit.getScheduler().runTask(plugin, () -> {
            SkinData skin = extractSkinFromPlayer(player);
            if (skin != null) {
                plugin.getLogger().info("PlayerProfile skin extracted for " + username + ": using in-game textures.");
                spawnCitizensNPCWithSkin(loc, username, skin);
            } else {
                plugin.getLogger().warning("PlayerProfile skin extraction returned null for " + username + ". Falling back to Mojang fetch.");
                // Fallback to Mojang fetch asynchronously
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    SkinData fetched = fetchSkin(username);
                    Bukkit.getScheduler().runTask(plugin, () -> spawnCitizensNPCWithSkin(loc, username, fetched));
                });
            }
        });
    }

    private void spawnCitizensNPCWithSkin(Location loc, String username, SkinData skin) {
        try {
            String title = plugin.getConfig().getString("npc.title", "Mace Spin");
            // Remove previous
            if (citizensNpcId != null) {
                NPC old = CitizensAPI.getNPCRegistry().getById(citizensNpcId);
                if (old != null) {
                    try { old.destroy(); } catch (Throwable ignored) {}
                }
                citizensNpcId = null;
            }
            NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, title);
            // Traits: nameplate visible by default, make it protected
            npc.setProtected(true);
            // Apply skin via Citizens SkinTrait (reflection for compatibility)
            try {
                Class<?> skinTraitCls = resolveSkinTraitClass();
                if (skinTraitCls == null) throw new ClassNotFoundException("SkinTrait class not found in known packages");
                Trait trait = npc.getOrAddTrait((Class<? extends Trait>) skinTraitCls);
                boolean applied = false;
                if (skin != null && skin.value != null && skin.signature != null && skin.uuid != null) {
                    plugin.getLogger().info("Applying persistent skin from data for username=" + username);
                    try {
                        try { skinTraitCls.getMethod("clearTexture").invoke(trait); } catch (Throwable ignored) {}
                        skinTraitCls.getMethod("setSkinPersistent", String.class, String.class, String.class, String.class)
                                .invoke(trait, username, skin.uuid, skin.value, skin.signature);
                        applied = true;
                    } catch (NoSuchMethodException ignored) {}
                }
                if (!applied) {
                    plugin.getLogger().info("Applying skin by name via Citizens for username=" + username);
                    try { skinTraitCls.getMethod("clearTexture").invoke(trait); } catch (Throwable ignored) {}
                    try {
                        skinTraitCls.getMethod("setSkinName", String.class, boolean.class).invoke(trait, username, true);
                        applied = true;
                    } catch (NoSuchMethodException nsme) {
                        try { skinTraitCls.getMethod("setSkinName", String.class).invoke(trait, username); applied = true; }
                        catch (NoSuchMethodException ignored) {}
                    }
                }
                try { skinTraitCls.getMethod("setUpdateSkins", boolean.class).invoke(trait, true); } catch (Throwable ignored) {}
                try { skinTraitCls.getMethod("setShouldUpdateSkins", boolean.class).invoke(trait, true); } catch (Throwable ignored) {}
                try { skinTraitCls.getMethod("requestSkinUpdate").invoke(trait); } catch (Throwable ignored) {}
                if (!applied) plugin.getLogger().warning("SkinTrait: skin not applied (method missing in this Citizens build).");
            } catch (Throwable t) {
                plugin.getLogger().warning("SkinTrait reflection failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
            npc.spawn(loc);
            citizensNpcId = npc.getId();
            plugin.getLogger().info("Citizens NPC spawned: id=" + citizensNpcId + ", name=" + title + ", skin=" + username);
            // Schedule a delayed refresh to ensure the client receives updated textures
            try {
                Class<?> skinTraitCls = resolveSkinTraitClass();
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    try {
                        NPC n = CitizensAPI.getNPCRegistry().getById(citizensNpcId);
                        if (n != null) {
                            Trait t = n.getOrAddTrait((Class<? extends Trait>) skinTraitCls);
                            try { skinTraitCls.getMethod("setShouldUpdateSkins", boolean.class).invoke(t, true); } catch (Throwable ignored) {}
                            try { skinTraitCls.getMethod("requestSkinUpdate").invoke(t); } catch (Throwable ignored) {}
                            plugin.getLogger().info("Delayed skin refresh requested for NPC id=" + citizensNpcId);
                        }
                    } catch (Throwable ignored) {}
                }, 20L);
            } catch (Throwable ignored) {}
        } catch (Exception e) {
            plugin.getLogger().warning("Citizens NPC spawn failed: " + e.getMessage());
        }
    }

    // Try multiple known SkinTrait class names across Citizens builds
    @SuppressWarnings("unchecked")
    private Class<?> resolveSkinTraitClass() {
        String[] candidates = new String[] {
                "net.citizensnpcs.api.trait.trait.SkinTrait", // newer builds
                "net.citizensnpcs.trait.SkinTrait"            // older builds
        };
        for (String cn : candidates) {
            try {
                Class<?> cls = Class.forName(cn);
                plugin.getLogger().info("Using SkinTrait class: " + cn);
                return cls;
            } catch (ClassNotFoundException ignored) {}
        }
        plugin.getLogger().warning("No compatible SkinTrait class found. Skins may not apply.");
        return null;
    }

    // Minimal Mojang skin fetch (no API keys). Returns signed texture props for SkinTrait.setSkinPersistent
    private SkinData fetchSkin(String username) {
        try {
            // 1) Get UUID by name
            String profileUrl = "https://api.mojang.com/users/profiles/minecraft/" + username;
            String profileJson = httpGet(profileUrl);
            if (profileJson == null || profileJson.isEmpty()) {
                plugin.getLogger().warning("Mojang profile lookup returned empty for username=" + username);
                return null;
            }
            String id = extractJsonValue(profileJson, "id");
            if (id == null || id.isEmpty()) {
                plugin.getLogger().warning("Mojang profile lookup missing id for username=" + username + ": " + profileJson);
                return null;
            }
            // 2) Get signed textures
            String sessionUrl = "https://sessionserver.mojang.com/session/minecraft/profile/" + id + "?unsigned=false";
            String sessionJson = httpGet(sessionUrl);
            if (sessionJson == null || sessionJson.isEmpty()) {
                plugin.getLogger().warning("Mojang sessionserver returned empty for uuid=" + id + " (username=" + username + ")");
                return null;
            }
            String value = extractJsonValue(sessionJson, "value");
            String signature = extractJsonValue(sessionJson, "signature");
            plugin.getLogger().info("Mojang textures fetch: valueLen=" + (value == null ? 0 : value.length()) + ", hasSignature=" + (signature != null) + ", uuid=" + id);
            if (value == null || signature == null) return null;
            return new SkinData(id, value, signature);
        } catch (Exception e) {
            plugin.getLogger().warning("Skin fetch failed for " + username + ": " + e.getMessage());
            return null;
        }
    }

    private String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            int code = conn.getResponseCode();
            if (code != 200) return null;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                return sb.toString();
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    // naive JSON helpers
    private String extractJsonValue(String json, String key) {
        String k = "\"" + key + "\"" + ":";
        int i = json.indexOf(k);
        if (i < 0) return null;
        int start = json.indexOf('"', i + k.length());
        if (start < 0) return null;
        int end = json.indexOf('"', start + 1);
        if (end < 0) return null;
        return json.substring(start + 1, end);
    }

    private String extractJsonArrayObjectValue(String json, String arrayKey, String objKey) {
        String ak = "\"" + arrayKey + "\"" + ":";
        int ai = json.indexOf(ak);
        if (ai < 0) return null;
        int arrStart = json.indexOf('[', ai);
        int arrEnd = json.indexOf(']', arrStart);
        if (arrStart < 0 || arrEnd < 0) return null;
        String arr = json.substring(arrStart + 1, arrEnd);
        int objStart = arr.indexOf('{');
        int objEnd = arr.indexOf('}', objStart);
        if (objStart < 0 || objEnd < 0) return null;
        String obj = arr.substring(objStart, objEnd + 1);
        String k = "\"" + objKey + "\"" + ":";
        int i = obj.indexOf(k);
        if (i < 0) return null;
        int start = obj.indexOf('"', i + k.length());
        if (start < 0) return null;
        int end = obj.indexOf('"', start + 1);
        if (end < 0) return null;
        return obj.substring(start + 1, end);
    }

    private static class SkinData {
        final String uuid; // no dashes
        final String value;
        final String signature;
        SkinData(String uuid, String value, String signature) {
            this.uuid = uuid;
            this.value = value;
            this.signature = signature;
        }
    }
}
