package io.github.laanesh.flectoneaddons.module.guest;

import org.bukkit.configuration.file.YamlConfiguration;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public final class VerifiedPlayers {
    private final Path file;
    private volatile Map<UUID, String> players = Map.of();
    public VerifiedPlayers(Path file) { this.file = file; }
    public synchronized void load() throws Exception {
        if (!Files.exists(file)) return;
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file.toFile()); // fail rather than wiping a malformed file
        var section = yaml.getConfigurationSection("players");
        Map<UUID, String> loaded = new HashMap<>();
        if (section != null) for (String key : section.getKeys(false)) {
            loaded.put(UUID.fromString(key), section.getString(key, key));
        }
        players = Map.copyOf(loaded);
    }
    public boolean contains(UUID id) { return players.containsKey(id); }
    public Map<UUID, String> snapshot() { return players; }
    public synchronized boolean change(UUID uuid, String name, boolean add) throws IOException {
        Map<UUID, String> updated = new HashMap<>(players);
        if (add ? updated.putIfAbsent(uuid, name) != null : updated.remove(uuid) == null) return false;
        YamlConfiguration yaml = new YamlConfiguration();
        updated.forEach((id, nick) -> yaml.set("players." + id, nick));
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "verified-", ".tmp");
        try {
            yaml.save(temporary.toFile());
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            players = Map.copyOf(updated);
        } finally { Files.deleteIfExists(temporary); }
        return true;
    }
}
