package io.github.laanesh.flectoneaddons.config;

import org.bukkit.configuration.file.YamlConfiguration;
import net.flectone.pulse.model.value.Sound;
import net.flectone.pulse.config.Permission;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Imports 1.x values as registry defaults only. Existing 2.x settings always win. */
public final class LegacyMigration {
    private final Path directory;
    public LegacyMigration(Path directory) { this.directory = directory; }
    public boolean exists(String path) { return Files.isRegularFile(directory.resolve(path)); }
    private YamlConfiguration load(String path) {
        try {
            var yaml = new YamlConfiguration();
            yaml.load(directory.resolve(path).toFile());
            return yaml;
        } catch (Exception ex) { throw new IllegalStateException("Legacy file is unreadable: "+path,ex); }
    }
    private static Sound sound(YamlConfiguration yaml, String path) {
        boolean enabled = yaml.getBoolean(path+".enable",false);
        if (!enabled) return Sound.DEFAULT;
        String name=yaml.getString(path+".name","minecraft:block.note_block.bell");
        name=switch(name) {
            case "ENTITY_PLAYER_LEVELUP" -> "minecraft:entity.player.levelup";
            case "ENTITY_EXPERIENCE_ORB_PICKUP" -> "minecraft:entity.experience_orb.pickup";
            default -> name;
        };
        return new Sound(true,(float)yaml.getDouble(path+".volume",1),(float)yaml.getDouble(path+".pitch",1),
                yaml.getString(path+".category","BLOCK"),name);
    }
    private static Settings.Cooldown cooldown(YamlConfiguration yaml,String path,boolean enabled) {
        return new Settings.Cooldown(yaml.getBoolean(path+".enable",enabled),yaml.getLong(path+".duration",60));
    }
    public Settings settings() {
        var y=load("config.yml");
        return new Settings(new Settings.Guest(y.getBoolean("guestmode.enable",true),cooldown(y,"guestmode.cooldown",true),
                y.getStringList("guestmode.allowed-commands"),sound(y,"guestmode.sound"),
                new Settings.Welcome(y.getBoolean("guestmode.welcome-message.enable",true),sound(y,"guestmode.welcome-message.sound"))),
                new Settings.IpDetect(y.getBoolean("ipdetect.enable",true),y.getInt("ipdetect.max-accounts",5),
                        y.getBoolean("ipdetect.log-to-console",true),new Settings.Blacklist(y.getStringList("ipdetect.blacklist.names"),
                        y.getStringList("ipdetect.blacklist.ips")),sound(y,"ipdetect.sound")));
    }
    private static Settings.Commands.Action action(YamlConfiguration y,String name,List<String> defaultAliases,boolean cd) {
        return new Settings.Commands.Action(y.getBoolean(name+".enable",true),
                y.isList(name+".aliases") ? y.getStringList(name+".aliases") : defaultAliases,
                cooldown(y,name+".cooldown",cd),sound(y,name+".sound"));
    }
    public Settings.Commands commands() {
        var y=load("command.yml");
        return new Settings.Commands(action(y,"reload",List.of("rl"),true),action(y,"verify",List.of("v"),false),
                action(y,"ipcheck",List.of("alts","altcheck"),false));
    }
    public Permissions.Options permissionDefaults() {
        var defaults=new HashMap<>(Permissions.defaults().types());
        if (exists("permission.yml")) {
            var y=load("permission.yml");
            for (String key : y.getKeys(true)) {
                if (!key.endsWith(".type")) continue;
                String prefix=key.substring(0,key.length()-5);
                String node=y.getString(prefix+".name");
                if (!defaults.containsKey(node)) continue;
                defaults.put(node,Permission.Type.valueOf(y.getString(key,"OP")));
            }
        }
        return new Permissions.Options(defaults);
    }
    public Settings.Texts texts(String locale) {
        var messages=new HashMap<String,String>();
        try (InputStream stream=LegacyMigration.class.getResourceAsStream("/localizations/"+locale+".yml")) {
            if(stream==null) throw new IOException("Missing default locale "+locale);
            var y=YamlConfiguration.loadConfiguration(new InputStreamReader(stream,StandardCharsets.UTF_8));
            var section=y.getConfigurationSection("messages");
            if(section!=null) section.getKeys(false).forEach(key->messages.put(key,section.getString(key)));
        } catch(IOException ex) { throw new IllegalStateException("Cannot read localization defaults",ex); }
        String path="localizations/"+locale+".yml";
        if (exists(path)) {
            var y=load(path);
            Map<String,String> mapping=Map.ofEntries(
                    Map.entry("guest_blocked","guestmode.message"), Map.entry("guest_welcome","welcome-message.message"),
                    Map.entry("ip_alert","ipdetect.alert"),Map.entry("ip_empty","command.ipcheck.empty"),
                    Map.entry("ip_result","command.ipcheck.result"),Map.entry("usage","command.usage"),
                    Map.entry("ip_usage","command.ipcheck.usage"),Map.entry("no_permission","command.verify.no-permission"),
                    Map.entry("cooldown","command.reload.cooldown"),Map.entry("player_missing","command.ipcheck.player-not-found"),
                    Map.entry("added","command.verify.added"),Map.entry("already_verified","command.verify.already-verified"),
                    Map.entry("removed","command.verify.removed"),Map.entry("not_verified","command.verify.not-verified"),
                    Map.entry("list","command.verify.list-header"),Map.entry("list_empty","command.verify.list-empty"),
                    Map.entry("reloaded","command.reload.success"));
            mapping.forEach((newKey,oldKey)-> { if(y.isString(oldKey)) messages.put(newKey,y.getString(oldKey)); });
        }
        return new Settings.Texts(messages);
    }
}
