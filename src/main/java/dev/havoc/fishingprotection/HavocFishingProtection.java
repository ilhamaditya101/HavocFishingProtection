package dev.havoc.fishingprotection;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class HavocFishingProtection extends JavaPlugin implements Listener {
    private final Map<UUID, FishingSession> sessions = new ConcurrentHashMap<>();
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::tickSessions, 10L, 10L);
        getLogger().info("HavocFishingProtection enabled.");
    }

    @Override
    public void onDisable() {
        sessions.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        FishingSession session = sessions.get(id);

        if (session == null) {
            if (event.getState() == PlayerFishEvent.State.FISHING) {
                sessions.put(id, new FishingSession(player.getLocation(), now));
                debug(player.getName() + " started fishing.");
            }
            return;
        }
        // Preserve the same timer through Auto Fish reel/cast cycles.
        session.lastFishingEventAt = now;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;

        // Ignore camera rotation; only position changes count.
        if (from.getWorld() == to.getWorld()
                && Math.abs(from.getX() - to.getX()) < 0.000001
                && Math.abs(from.getY() - to.getY()) < 0.000001
                && Math.abs(from.getZ() - to.getZ()) < 0.000001) return;

        FishingSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null) return;

        double tolerance = Math.max(0.0, getConfig().getDouble("fishing.movement-tolerance", 0.05));
        boolean moved = from.getWorld() != to.getWorld()
                || from.distanceSquared(to) > tolerance * tolerance;
        if (moved) {
            sessions.remove(event.getPlayer().getUniqueId());
            if (session.protectedPlayer) {
                showLostProtection(event.getPlayer());
                debug(event.getPlayer().getName() + " lost protection after moving.");
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!getConfig().getBoolean("protection.full-damage-immunity", true)) return;
        if (event.getEntity() instanceof Player player) {
            FishingSession session = sessions.get(player.getUniqueId());
            if (session != null && session.protectedPlayer) event.setCancelled(true);
        }
    }

    private void tickSessions() {
        long now = System.currentTimeMillis();
        long required = Math.max(1, getConfig().getLong("fishing.afk-time-seconds", 300)) * 1000L;
        long grace = Math.max(0, getConfig().getLong("fishing.inactive-grace-seconds", 12)) * 1000L;

        for (Map.Entry<UUID, FishingSession> entry : sessions.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            FishingSession session = entry.getValue();
            if (player == null || !player.isOnline()) {
                sessions.remove(entry.getKey());
                continue;
            }

            FishHook hook = player.getFishHook();
            boolean bobberActive = hook != null && hook.isValid() && !hook.isDead();
            if (bobberActive) {
                session.lastFishingEventAt = now;
            } else if (now - session.lastFishingEventAt > grace) {
                sessions.remove(entry.getKey());
                if (session.protectedPlayer) {
                    showLostProtection(player);
                    debug(player.getName() + " protection ended because fishing stopped.");
                }
                continue;
            }

            long elapsed = now - session.startedAt;
            if (!session.protectedPlayer && elapsed >= required) {
                session.protectedPlayer = true;
                showAfkProtection(player);
                debug(player.getName() + " gained full fishing protection.");
            }

            String bar = session.protectedPlayer
                    ? getConfig().getString("messages.protection-actionbar", "")
                    : getConfig().getString("messages.progress-actionbar", "");
            if (bar != null && !bar.isBlank()) {
                bar = bar.replace("<seconds>", String.valueOf(elapsed / 1000L))
                        .replace("<required>", String.valueOf(required / 1000L));
                player.sendActionBar(parse(bar));
            }
        }
    }

    private void showAfkProtection(Player player) {
        sendTitle(player, getConfig().getString("messages.afk-title", "<green>AFK PROTECTION"),
                getConfig().getString("messages.afk-subtitle", "<white>You are now protected!"));
    }

    private void showLostProtection(Player player) {
        sendTitle(player, getConfig().getString("messages.lost-title", "<red>PROTECTION LOST"),
                getConfig().getString("messages.lost-subtitle", "<white>You moved from your AFK position!"));
        player.sendActionBar(Component.empty());
    }

    private void sendTitle(Player player, String title, String subtitle) {
        int fadeIn = Math.max(0, getConfig().getInt("titles.fade-in", 10));
        int stay = Math.max(0, getConfig().getInt("titles.stay", 50));
        int fadeOut = Math.max(0, getConfig().getInt("titles.fade-out", 10));
        player.showTitle(net.kyori.adventure.title.Title.title(parse(title), parse(subtitle),
                net.kyori.adventure.title.Title.Times.times(
                        java.time.Duration.ofMillis(fadeIn * 50L),
                        java.time.Duration.ofMillis(stay * 50L),
                        java.time.Duration.ofMillis(fadeOut * 50L))));
    }

    private Component parse(String text) {
        return miniMessage.deserialize(text == null ? "" : text);
    }

    private void debug(String message) {
        if (getConfig().getBoolean("debug", false)) getLogger().info("[Debug] " + message);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("hfp")) return false;
        if (!sender.hasPermission("havocfishingprotection.admin")) {
            sender.sendMessage(parse("<red>You do not have permission."));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            sender.sendMessage(parse("<green>HavocFishingProtection config reloaded."));
            return true;
        }
        sender.sendMessage(parse("<yellow>Usage: /hfp reload"));
        return true;
    }

    private static final class FishingSession {
        private final Location initialPosition;
        private final long startedAt;
        private volatile long lastFishingEventAt;
        private volatile boolean protectedPlayer;

        private FishingSession(Location position, long now) {
            this.initialPosition = position.clone();
            this.startedAt = now;
            this.lastFishingEventAt = now;
        }
    }
}
