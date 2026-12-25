package io.github.laanesh.flectoneaddons.module.guest;

import io.github.laanesh.flectoneaddons.config.Permissions;
import io.github.laanesh.flectoneaddons.config.Settings;
import io.github.laanesh.flectoneaddons.service.Cooldowns;
import io.github.laanesh.flectoneaddons.service.MessageService;
import net.flectone.pulse.service.FPlayerService;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import java.util.*;

public final class GuestMode implements Listener {
    private final Settings.Guest settings;
    private final VerifiedPlayers verified;
    private final FPlayerService players;
    private final MessageService messages;
    private final Cooldowns cooldown = new Cooldowns();
    private final Set<String> allowed;
    public GuestMode(Settings.Guest settings, VerifiedPlayers verified, FPlayerService players, MessageService messages) {
        this.settings = settings; this.verified = verified; this.players = players; this.messages = messages;
        Set<String> labels = new HashSet<>();
        settings.allowedCommands().forEach(label -> labels.add(normalize(label)));
        allowed = Set.copyOf(labels);
    }
    private static String normalize(String label) {
        return label.strip().replaceFirst("^/", "").toLowerCase(Locale.ROOT);
    }
    private boolean guest(Player player) {
        return !player.isOp() && !player.hasPermission(Permissions.BYPASS) && !verified.contains(player.getUniqueId());
    }
    private void block(Player player, Cancellable event) {
        if (!guest(player)) return;
        event.setCancelled(true);
        var cd = settings.cooldown();
        if (cd.enable() && cooldown.remaining(player.getUniqueId(), cd.duration(), System.nanoTime()) > 0) return;
        var target = players.getFPlayer(player.getUniqueId());
        messages.send(target, "guest_blocked");
        messages.sound(target, settings.sound());
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void breakBlock(BlockBreakEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void place(BlockPlaceEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void interact(PlayerInteractEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void entity(PlayerInteractEntityEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void drop(PlayerDropItemEvent e) { block(e.getPlayer(), e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void pickup(EntityPickupItemEvent e) { if (e.getEntity() instanceof Player p) block(p,e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void bucketFill(PlayerBucketFillEvent e) { block(e.getPlayer(),e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void bucketEmpty(PlayerBucketEmptyEvent e) { block(e.getPlayer(),e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void inventory(InventoryClickEvent e) { if (e.getWhoClicked() instanceof Player p) block(p,e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void inventoryDrag(InventoryDragEvent e) { if (e.getWhoClicked() instanceof Player p) block(p,e); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void damage(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p) block(p,e);
        else if (e.getDamager() instanceof Projectile projectile && projectile.getShooter() instanceof Player p) block(p,e);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void target(EntityTargetEvent e) { if (e.getTarget() instanceof Player p && guest(p)) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void hunger(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && guest(p) && e.getFoodLevel() < p.getFoodLevel()) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void command(PlayerCommandPreprocessEvent e) {
        String label = normalize(e.getMessage().split("\\s+", 2)[0]);
        // A namespaced variant must be explicitly permitted to avoid forwarding to another plugin.
        if (!allowed.contains(label)) block(e.getPlayer(),e);
    }
    @EventHandler public void quit(PlayerQuitEvent e) { cooldown.forget(e.getPlayer().getUniqueId()); }
    public void welcome(Player player) {
        if (!guest(player) || !settings.welcomeMessage().enable()) return;
        var target = players.getFPlayer(player.getUniqueId());
        messages.send(target, "guest_welcome", Map.of("player",player.getName()));
        messages.sound(target, settings.welcomeMessage().sound());
    }
}
