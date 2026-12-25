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
        public record Action(boolean enable, List<String> aliases, Cooldown cooldown, Sound sound) {
            public Action { aliases = List.copyOf(aliases); }
        }
    }
    public record Texts(java.util.Map<String, String> messages) {
        public Texts { messages = java.util.Map.copyOf(messages); }
        public String text(String key) { return messages.getOrDefault(key, key); }
    }
}
