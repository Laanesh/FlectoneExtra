package io.github.laanesh.flectoneaddons.module.ipdetect;

import io.github.laanesh.flectoneaddons.config.Settings;
import java.util.*;
import java.util.stream.Collectors;

public final class IpPrivacy {
    public record Account(UUID uuid, String name, String ip) {}
    private final Set<String> names;
    private final Set<String> ips;
    private final int limit;
    public IpPrivacy(Settings.IpDetect config) {
        names = config.blacklist().names().stream().map(IpPrivacy::canonical).collect(Collectors.toUnmodifiableSet());
        ips = config.blacklist().ips().stream().map(IpPrivacy::canonical).collect(Collectors.toUnmodifiableSet());
        limit = config.maxAccounts();
    }
    private static String canonical(String text) { return text == null ? "" : text.strip().toLowerCase(Locale.ROOT); }
    public boolean hiddenName(String name) { return names.contains(canonical(name)); }
    public boolean hidden(Account a) { return hiddenName(a.name()) || ips.contains(canonical(a.ip())); }
    public List<String> visible(Account target, Collection<Account> candidates, boolean bypass) {
        if (!bypass && hidden(target)) return List.of();
        if (target.ip() == null || target.ip().isBlank()) return List.of();
        Set<UUID> seen = new HashSet<>();
        List<String> result = new ArrayList<>();
        for (Account other : candidates) {
            if (other.uuid().equals(target.uuid()) || !Objects.equals(target.ip(),other.ip())) continue;
            if (!bypass && hidden(other) || !seen.add(other.uuid())) continue;
            result.add(other.name());
            if (limit > 0 && result.size() == limit) break;
        }
        return List.copyOf(result);
    }
}
