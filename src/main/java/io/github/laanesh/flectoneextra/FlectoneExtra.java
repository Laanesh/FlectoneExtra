package io.github.laanesh.flectoneextra;

import io.github.laanesh.flectoneextra.config.*;
import io.github.laanesh.flectoneextra.module.guest.*;
import io.github.laanesh.flectoneextra.module.interactivechat.InteractiveChat;
import io.github.laanesh.flectoneextra.module.ipdetect.*;
import io.github.laanesh.flectoneextra.service.*;
import net.flectone.pulse.*;
import net.flectone.pulse.annotation.Addon;
import net.flectone.pulse.annotation.Pulse;
import net.flectone.pulse.checker.PermissionChecker;
import net.flectone.pulse.config.AddonConfig;
import net.flectone.pulse.config.AddonLocalization;
import net.flectone.pulse.constant.AddonFileTarget;
import net.flectone.pulse.listener.PulseListener;
import net.flectone.pulse.model.entity.FPlayer;
import net.flectone.pulse.model.event.player.PlayerJoinEvent;
import net.flectone.pulse.model.event.player.PlayerQuitEvent;
import net.flectone.pulse.platform.registry.*;
import net.flectone.pulse.scheduler.TaskScheduler;
import net.flectone.pulse.service.FPlayerService;
import net.flectone.pulse.service.SocialService;
import net.flectone.pulse.library.cloud.cloud.parser.ParserDescriptor;
import net.flectone.pulse.parser.string.SingleMessageParser;
import net.flectone.pulse.parser.player.OfflinePlayerParser;
import net.flectone.pulse.library.cloud.cloud.suggestion.SuggestionProvider;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

@Addon(id="flectoneextra",name="Flectone Extra",version="2.0.0-SNAPSHOT",authors={"Lanesh"})
public final class FlectoneExtra implements AddonInitializer, PulseListener {
    private static final String KEY = "flectoneextra";
    private AddonConfig<Settings> settings;
    private AddonConfig<Settings.Commands> commands;
    private AddonLocalization<Settings.Texts> texts;
    private AddonConfig<Permissions.Options> permissionOptions;
    private FlectonePulse pulse;
    private FPlayerService players;
    private PermissionChecker permission;
    private MessageService messages;
    private TaskScheduler scheduler;
    private JavaPlugin loader;
    private VerifiedPlayers verified;
    private GuestMode guest;
    private IpDetect ipdetect;
    private InteractiveChat interactiveChat;
    private AtomicBoolean generation = new AtomicBoolean(false);
    private final Cooldowns reloadCooldown = new Cooldowns(), ipCooldown = new Cooldowns();
    private final AtomicBoolean reloading = new AtomicBoolean();
    private final Object verificationLock = new Object();
    private final Logger log = Logger.getLogger("Flectone Extra");

    @Override public void onLoad(FlectonePulse pulse) {
        AddonConfigRegistry registry = pulse.get(AddonConfigRegistry.class);
        if (!(pulse.getLoader() instanceof JavaPlugin plugin)) return;
        NameMigration.migrate(pulse.get(net.flectone.pulse.file.FileFacade.class),plugin.getDataFolder().toPath());
        var legacy = new LegacyMigration(plugin.getDataFolder().toPath().resolveSibling("FlectoneAddons"));
        settings = legacy.exists("config.yml") ? registry.register(AddonFileTarget.CONFIG,KEY,Settings.class,legacy.settings())
                : registry.registerResource(AddonFileTarget.CONFIG,KEY,Settings.class,"config.yml");
        commands = legacy.exists("command.yml") ? registry.register(AddonFileTarget.COMMAND,KEY,Settings.Commands.class,legacy.commands())
                : registry.registerResource(AddonFileTarget.COMMAND,KEY,Settings.Commands.class,"command.yml");
        permissionOptions = registry.register(AddonFileTarget.PERMISSION,KEY,Permissions.Options.class,legacy.permissionDefaults(plugin.getDataFolder().toPath()));
        texts = registry.registerLocalization(KEY,Settings.Texts.class,
                Map.of("en_us",legacy.texts("en_us",plugin.getDataFolder().toPath()),"ru_ru",legacy.texts("ru_ru",plugin.getDataFolder().toPath())));
    }

    @Override public void onEnable(FlectonePulse pulse) {
        if (!(pulse.getLoader() instanceof JavaPlugin plugin)) {
            log.warning("This release requires a Bukkit/Paper/Leaf backend."); return;
        }
        loader = plugin; this.pulse = pulse;
        players = pulse.get(FPlayerService.class); permission = pulse.get(PermissionChecker.class);
        scheduler = pulse.get(TaskScheduler.class); messages = new MessageService(pulse,texts);
        Permissions.register(pulse.get(PermissionRegistry.class),permissionOptions.get());
        // NameMigration copies the original verification file. Never overwrite migrated data.
        verified = new VerifiedPlayers(loader.getDataFolder().toPath().resolveSibling("FlectoneExtra").resolve("verified-players.yml"));
        try { synchronized (verificationLock) { verified.load(); } }
        catch (Exception ex) { log.severe("Cannot load verification data; addon refused to enable: " + ex.getClass().getSimpleName()); return; }
        generation = new AtomicBoolean(true);
        var current = generation;
        try {
            if (settings.get().guestmode().enable()) {
                guest = new GuestMode(settings.get().guestmode(),verified,players,messages);
                Bukkit.getPluginManager().registerEvents(guest,loader);
            }
            ipdetect = new IpDetect(pulse,messages,settings.get().ipdetect(),current::get);
            ListenerRegistry listeners = pulse.get(ListenerRegistry.class);
            listeners.register(this);
            if (settings.get().ipdetect().enable()) listeners.register(ipdetect);
            var interactive=settings.get().interactiveChat();
            if(interactive!=null && interactive.enable()) {
                interactiveChat=new InteractiveChat(pulse,loader,interactive,messages);
                listeners.register(interactiveChat);
            }
            registerCommands(pulse.get(CommandRegistry.class));
        } catch (RuntimeException | LinkageError ex) {
            onDisable(); throw ex;
        }
    }

    @Override public void onDisable() {
        synchronized (verificationLock) { generation.set(false); }
        if (guest != null) { HandlerList.unregisterAll(guest); guest = null; }
        if(interactiveChat!=null) { interactiveChat.shutdown(); interactiveChat=null; }
        reloadCooldown.clear(); ipCooldown.clear();
    }

    @Pulse(ignoreCancelled=true)
    public void join(PlayerJoinEvent event) {
        var module = guest;
        if (module == null || !generation.get()) return;
        var current = generation;
        var player = Bukkit.getPlayer(event.player().uuid());
        if (player != null) player.getScheduler().run(loader, task -> {
            if (current.get()) module.welcome(player);
        }, null);
    }

    @Pulse public void quit(PlayerQuitEvent event) {
        reloadCooldown.forget(event.player().uuid()); ipCooldown.forget(event.player().uuid());
    }

    private void registerCommands(CommandRegistry registry) {
        // Use the same native Pulse parser as /flectonepulse: Brigadier otherwise
        // maps Cloud's standard StringParser to client-only string arguments.
        var word = ParserDescriptor.of(pulse.get(SingleMessageParser.class),String.class);
        registry.registerCommand(manager -> manager.commandBuilder("flectoneextra","fe")
                .permission(Permissions.COMMAND_ACCESS)
                .required("action",word,SuggestionProvider.blockingStrings((context,input) -> {
                    var options = commands.get();
                    var result = new LinkedHashSet<String>();
                    if (options.verify().enable() && allowed(context.sender(),Permissions.VERIFY)) {
                        result.add("verify"); result.addAll(options.verify().aliases());
                    }
                    if (options.reload().enable() && allowed(context.sender(),Permissions.RELOAD)
                            && (context.sender().isConsole() || allowed(context.sender(),"flectonepulse.module.command.flectonepulse"))) {
                        result.add("reload"); result.addAll(options.reload().aliases());
                    }
                    return List.copyOf(result);
                }))
                .optional("operation",word,SuggestionProvider.blockingStrings((context,input) ->
                        isVerify(context.sender(),context.<String>optional("action").orElse("")) ? List.of("add","remove","list") : List.of()))
                .optional("player",word,SuggestionProvider.blockingStrings((context,input) -> {
                    if (!isVerify(context.sender(),context.<String>optional("action").orElse(""))) return List.of();
                    String operation = context.<String>optional("operation").orElse("");
                    if (operation.equalsIgnoreCase("remove")) return verified.snapshot().values().stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
                    if (operation.equalsIgnoreCase("add")) return players.getOnlineFPlayers().stream()
                            .filter(player -> !player.isUnknown() && !player.isConsole())
                            .filter(player -> pulse.get(SocialService.class).canSeeVanished(player,context.sender()))
                            .map(FPlayer::name).sorted(String.CASE_INSENSITIVE_ORDER).toList();
                    return List.of();
                }))
                .handler(context -> mainCommand(context.sender(),String.join(" ",
                        context.<String>optional("action").orElse(""),context.<String>optional("operation").orElse(""),
                        context.<String>optional("player").orElse("")).strip())));
        if(interactiveChat!=null) registry.registerCommand(manager -> manager.commandBuilder("chatview")
                .permission(Permissions.CHAT_VIEW).required("token",word)
                .handler(context -> {
                    var current=interactiveChat;
                    if(current!=null) current.open(context.sender(),context.<String>get("token"));
                }));
        var ip = commands.get().ipcheck();
        if (ip.enable()) registry.registerCommand(manager -> manager.commandBuilder("ipcheck",ip.aliases().toArray(String[]::new))
                .permission(Permissions.IPCHECK)
                .required("player",ParserDescriptor.of(pulse.get(OfflinePlayerParser.class),String.class))
                .handler(context -> ipCommand(context.sender(),context.<String>optional("player").orElse(""))));
    }

    private boolean isVerify(FPlayer sender,String action) {
        var verify = commands.get().verify();
        return generation.get() && verify.enable() && allowed(sender,Permissions.VERIFY)
                && (action.equalsIgnoreCase("verify") || verify.aliases().stream().anyMatch(alias -> alias.equalsIgnoreCase(action)));
    }

    private boolean check(FPlayer sender, String node) {
        if (!generation.get()) return false;
        if (allowed(sender,node)) return true;
        messages.send(sender,"no_permission"); return false;
    }
    private boolean allowed(FPlayer sender,String node) { return !sender.isUnknown() && permission.check(sender,node); }
    private boolean cooldown(FPlayer sender, Settings.Cooldown spec, Cooldowns cooldowns, String bypass) {
        if (sender.isConsole() || !spec.enable() || allowed(sender,bypass)) return true;
        long remaining = cooldowns.remaining(sender.uuid(),spec.duration(),System.nanoTime());
        if (remaining <= 0) return true;
        messages.send(sender,"cooldown",Map.of("seconds",Long.toString(remaining))); return false;
    }
    private void ipCommand(FPlayer sender,String name) {
        if (!check(sender,Permissions.IPCHECK)) return;
        if (!validName(name)) { messages.send(sender,"ip_usage"); return; }
        if (!cooldown(sender,commands.get().ipcheck().cooldown(),ipCooldown,Permissions.IPCHECK_COOLDOWN)) return;
        ipdetect.check(sender,name);
    }
    private void mainCommand(FPlayer sender,String arguments) {
        if (!generation.get()) return;
        String[] parts = arguments.strip().split("\\s+");
        String action = parts[0].toLowerCase(Locale.ROOT);
        var options = commands.get();
        if (action.equals("reload") || options.reload().aliases().contains(action)) {
            if (!options.reload().enable() || !check(sender,Permissions.RELOAD)) return;
            // Native reload affects all of Pulse; don't grant it through an addon-only permission.
            if (!sender.isConsole() && !allowed(sender,"flectonepulse.module.command.flectonepulse")) {
                messages.send(sender,"no_permission"); return;
            }
            if (!cooldown(sender,options.reload().cooldown(),reloadCooldown,Permissions.RELOAD_COOLDOWN)) return;
            if (!reloading.compareAndSet(false,true)) return;
            try {
                pulse.reload();
                var refreshed = sender.isConsole() ? players.getConsole() : players.getFPlayer(sender.uuid());
                messages.send(refreshed,"reloaded"); messages.sound(refreshed,commands.get().reload().sound());
            } catch (Exception ex) {
                log.warning("Reload failed: " + ex.getClass().getSimpleName());
                messages.send(sender,"error");
            } finally { reloading.set(false); }
            return;
        }
        if (!action.equals("verify") && !options.verify().aliases().contains(action)) { messages.send(sender,"usage"); return; }
        if (!options.verify().enable() || !check(sender,Permissions.VERIFY)) return;
        if (parts.length == 2 && parts[1].equalsIgnoreCase("list")) {
            Map<UUID,String> all = verified.snapshot();
            messages.send(sender,all.isEmpty() ? "list_empty" : "list",
                    Map.of("count",Integer.toString(all.size()),"list",String.join(", ",all.values().stream().sorted(String.CASE_INSENSITIVE_ORDER).toList())));
            return;
        }
        if (parts.length != 3 || !(parts[1].equalsIgnoreCase("add") || parts[1].equalsIgnoreCase("remove")) || !validName(parts[2])) {
            messages.send(sender,"usage"); return;
        }
        var current = generation;
        var store = verified;
        String name = parts[2];
        boolean add = parts[1].equalsIgnoreCase("add");
        scheduler.runAsync(() -> {
            if (!current.get() || !allowed(sender,Permissions.VERIFY)) return;
            FPlayer target = players.getFPlayer(name);
            UUID targetId = target.isUnknown() || !name.equalsIgnoreCase(target.name()) ? null : target.uuid();
            String targetName = targetId == null ? name : target.name();
            if (!add && targetId == null) {
                var old = store.snapshot().entrySet().stream().filter(e -> name.equalsIgnoreCase(e.getValue())).findFirst().orElse(null);
                if (old != null) { targetId = old.getKey(); targetName = old.getValue(); }
            }
            if (targetId == null) { messages.send(sender,"player_missing",Map.of("player",name)); return; }
            try {
                if (!current.get() || !allowed(sender,Permissions.VERIFY)) return;
                boolean changed;
                synchronized (verificationLock) {
                    if (!current.get()) return;
                    changed = store.change(targetId,targetName,add);
                }
                if (!current.get()) return;
                messages.send(sender,add ? (changed ? "added" : "already_verified") : (changed ? "removed" : "not_verified"),Map.of("player",targetName));
                if (changed) messages.sound(sender,options.verify().sound());
            } catch (Exception ex) {
                log.warning("Verification save failed: " + ex.getClass().getSimpleName()); messages.send(sender,"error");
            }
        });
    }

    private static boolean validName(String name) { return name.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,31}") || name.matches("\\.[A-Za-z0-9_]{1,31}"); }
}
