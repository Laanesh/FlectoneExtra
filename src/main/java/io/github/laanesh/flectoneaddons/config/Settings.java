package io.github.laanesh.flectoneaddons.config;

import net.flectone.pulse.model.value.Sound;
import java.util.List;

public record Settings(Guest guestmode, IpDetect ipdetect) {
    public record Cooldown(boolean enable, long duration) {}
    public record Welcome(boolean enable, Sound sound) {}
    public record Guest(boolean enable, Cooldown cooldown, List<String> allowedCommands, Sound sound, Welcome welcomeMessage) {
        public Guest { allowedCommands = List.copyOf(allowedCommands); }
    }
    public record Blacklist(List<String> names, List<String> ips) {
        public Blacklist { names = List.copyOf(names); ips = List.copyOf(ips); }
    }
    public record IpDetect(boolean enable, int maxAccounts, boolean logToConsole, Blacklist blacklist, Sound sound) {}
    public record Commands(Action reload, Action verify, Action ipcheck) {
        public Commands {
            reload = withoutAlias(reload,"rl");
            verify = withoutAlias(verify,"v");
        }
        private static Action withoutAlias(Action action,String deprecated) {
            if (action == null) return null;
            return new Action(action.enable(),action.aliases().stream().filter(alias -> !alias.equalsIgnoreCase(deprecated)).toList(),
                    action.cooldown(),action.sound());
        }
        public record Action(boolean enable, List<String> aliases, Cooldown cooldown, Sound sound) {
            public Action { aliases = List.copyOf(aliases); }
        }
    }
    public record Texts(Guestmode guestmode, Verify verify, Ipdetect ipdetect, Reload reload, Common common) {
        public record Guestmode(String blocked, String welcome) {}
        public record Verify(String added, String alreadyVerified, String removed, String notVerified, String list, String listEmpty, String playerMissing) {}
        public record Ipdetect(String alert, String empty, String result, String usage, String playerMissing) {}
        public record Reload(String success) {}
        public record Common(String usage, String noPermission, String cooldown, String error, String unavailable) {}
        public static Texts from(java.util.Map<String,String> values) {
            return new Texts(new Guestmode(values.get("guest_blocked"), values.get("guest_welcome")),
                    new Verify(values.get("added"), values.get("already_verified"), values.get("removed"), values.get("not_verified"), values.get("list"), values.get("list_empty"), values.get("player_missing")),
                    new Ipdetect(values.get("ip_alert"), values.get("ip_empty"), values.get("ip_result"), values.get("ip_usage"),values.getOrDefault("ip_player_missing",values.get("player_missing"))),
                    new Reload(values.get("reloaded")),
                    new Common(values.get("usage"), values.get("no_permission"), values.get("cooldown"), values.get("error"), values.get("unavailable")));
        }
        public String text(String key) {
            return switch (key) {
                case "guest_blocked" -> guestmode.blocked();
                case "guest_welcome" -> guestmode.welcome();
                case "added" -> verify.added();
                case "already_verified" -> verify.alreadyVerified();
                case "removed" -> verify.removed();
                case "not_verified" -> verify.notVerified();
                case "list" -> verify.list();
                case "list_empty" -> verify.listEmpty();
                case "player_missing" -> verify.playerMissing();
                case "ip_alert" -> ipdetect.alert();
                case "ip_empty" -> ipdetect.empty();
                case "ip_result" -> ipdetect.result();
                case "ip_usage" -> ipdetect.usage();
                case "ip_player_missing" -> ipdetect.playerMissing();
                case "reloaded" -> reload.success();
                case "usage" -> common.usage();
                case "no_permission" -> common.noPermission();
                case "cooldown" -> common.cooldown();
                case "error" -> common.error();
                case "unavailable" -> common.unavailable();
                default -> key;
            };
        }
    }
}
