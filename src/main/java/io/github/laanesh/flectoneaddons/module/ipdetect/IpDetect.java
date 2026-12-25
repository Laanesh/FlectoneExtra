package io.github.laanesh.flectoneaddons.module.ipdetect;

import io.github.laanesh.flectoneaddons.config.*;
import io.github.laanesh.flectoneaddons.service.MessageService;
import net.flectone.pulse.FlectonePulse;
import net.flectone.pulse.annotation.Pulse;
import net.flectone.pulse.checker.PermissionChecker;
import net.flectone.pulse.listener.PulseListener;
import net.flectone.pulse.model.entity.FPlayer;
import net.flectone.pulse.model.event.player.PlayerJoinEvent;
import net.flectone.pulse.scheduler.TaskScheduler;
import net.flectone.pulse.platform.adapter.PlatformPlayerAdapter;
import net.flectone.pulse.service.FPlayerService;
import java.util.*;
import java.util.function.BooleanSupplier;

public final class IpDetect implements PulseListener {
    private final FPlayerService players;
    private final PermissionChecker permission;
    private final PlatformPlayerAdapter platform;
    private final TaskScheduler scheduler;
    private final MessageService messages;
    private final Settings.IpDetect config;
    private final IpPrivacy privacy;
    private final BooleanSupplier active;
    public IpDetect(FlectonePulse pulse, MessageService messages, Settings.IpDetect config, BooleanSupplier active) {
        players = pulse.get(FPlayerService.class); permission = pulse.get(PermissionChecker.class);
        platform = pulse.get(PlatformPlayerAdapter.class);
        scheduler = pulse.get(TaskScheduler.class); this.messages = messages; this.config = config;
        privacy = new IpPrivacy(config); this.active = active;
    }
    private static IpPrivacy.Account account(FPlayer player) {
        return new IpPrivacy.Account(player.uuid(), player.name(), player.ip());
    }
    private List<IpPrivacy.Account> lookup(FPlayer target) {
        if (target.ip() == null || target.ip().isBlank()) return List.of();
        return players.getFPlayersByIp(target.ip()).stream().filter(p -> !p.isUnknown() && !p.isConsole()).map(IpDetect::account).toList();
    }
    private boolean eligible(FPlayer p, String perm) {
        return active.getAsBoolean() && !p.isUnknown() && (p.isConsole() || platform.isOnline(p))
                && permission.check(p,perm);
    }
    @Pulse(ignoreCancelled = true)
    public void join(PlayerJoinEvent event) {
        if (!config.enable() || !active.getAsBoolean()) return;
        var joined = event.player();
        if (joined.isUnknown() || joined.isConsole()) return;
        scheduler.runAsync(() -> {
            if (!active.getAsBoolean()) return;
            var target = account(joined);
            var alternatives = lookup(joined);
            for (FPlayer receiver : players.getPlatformFPlayers()) {
                if (!eligible(receiver,Permissions.NOTIFY)) continue;
                alert(receiver,target,alternatives,permission.check(receiver,Permissions.BLACKLIST_BYPASS));
            }
            if (config.logToConsole() && active.getAsBoolean()) alert(players.getConsole(),target,alternatives,true);
        });
    }
    private void alert(FPlayer reader, IpPrivacy.Account target, List<IpPrivacy.Account> candidates, boolean bypass) {
        var visible = privacy.visible(target,candidates,bypass);
        if (visible.isEmpty() || !active.getAsBoolean()) return;
        messages.send(reader,"ip_alert",values(target.name(),visible));
        messages.sound(reader,config.sound());
    }
    public void check(FPlayer reader, String name) {
        if (!eligible(reader,Permissions.IPCHECK)) return;
        scheduler.runAsync(() -> {
            if (!eligible(reader,Permissions.IPCHECK)) return;
            boolean bypass = permission.check(reader,Permissions.BLACKLIST_BYPASS);
            if (!bypass && privacy.hiddenName(name)) {
                messages.send(reader,"ip_empty",Map.of("player",name)); return;
            }
            FPlayer target = players.getFPlayer(name);
            if (target.isUnknown() || !name.equalsIgnoreCase(target.name())) {
                messages.send(reader,"ip_player_missing",Map.of("player",name)); return;
            }
            var candidates = lookup(target);
            if (!eligible(reader,Permissions.IPCHECK)) return;
            bypass = permission.check(reader,Permissions.BLACKLIST_BYPASS);
            var visible = privacy.visible(account(target),candidates,bypass);
            messages.send(reader,visible.isEmpty() ? "ip_empty" : "ip_result",values(target.name(),visible));
        });
    }
    private static Map<String,String> values(String target,List<String> names) {
        return Map.of("player",target,"accounts",String.join(", ",names),"count",Integer.toString(names.size()));
    }
}
