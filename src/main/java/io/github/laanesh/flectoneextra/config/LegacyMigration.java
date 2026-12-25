package io.github.laanesh.flectoneextra.config;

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
        return new Settings.Commands(action(y,"reload",List.of(),true),action(y,"verify",List.of(),false),
                action(y,"ipcheck",List.of("alts","altcheck"),false));
    }
    public Permissions.Options permissionDefaults(Path pulseDirectory) {
        var defaults=new HashMap<>(Permissions.defaultTypes());
        if (exists("permission.yml")) {
            var y=load("permission.yml");
            for (String key : y.getKeys(true)) {
                if (!key.endsWith(".type")) continue;
                String prefix=key.substring(0,key.length()-5);
                String node=NameMigration.permissionName(y.getString(prefix+".name"));
                if (!defaults.containsKey(node)) continue;
                defaults.put(node,Permission.Type.valueOf(y.getString(key,"OP")));
            }
        }
        var current = readCurrent(pulseDirectory.resolve("permission.yml"));
        if (current != null) {
            var section = current.getConfigurationSection("addons/flectoneaddons/types");
            if (section != null) section.getValues(false).forEach((node,value) -> {
                String migrated=NameMigration.permissionName(node);
                if (defaults.containsKey(migrated)) defaults.put(migrated,Permission.Type.valueOf(String.valueOf(value)));
            });

        }
        return Permissions.from(defaults);
    }
    private static String pulseColors(String text) {
        return text.replace("&c","<color:#ff7171>").replace("&a","<color:#98FB98>").replace("&e","<color:#ffd500>").replace("&7","<fcolor:2>").replace("&f","<fcolor:1>").replace("<red>","<color:#ff7171>").replace("</red>","</color>").replace("<green>","<color:#98FB98>").replace("</green>","</color>").replace("<yellow>","<color:#ffd500>").replace("</yellow>","</color>").replace("<gray>","<fcolor:2>").replace("</gray>","</fcolor>").replace("<white>","<fcolor:1>").replace("</white>","</fcolor>");
    }
    private static YamlConfiguration readCurrent(Path file) {
        if (!Files.isRegularFile(file)) return null;
        try {
            var yaml = new YamlConfiguration();
            yaml.options().pathSeparator('/');
            yaml.load(file.toFile()); return yaml;
        } catch (Exception ex) { throw new IllegalStateException("Cannot read existing addon settings: "+file.getFileName(),ex); }
    }
    public Settings.Texts texts(String locale,Path pulseDirectory) {
        var messages=new HashMap<String,String>();
        try (InputStream stream=LegacyMigration.class.getResourceAsStream("/localizations/"+locale+".yml")) {
            if(stream==null) throw new IOException("Missing default locale "+locale);
            var y=YamlConfiguration.loadConfiguration(new InputStreamReader(stream,StandardCharsets.UTF_8));
            messages.put("chat_item",y.getString("interactive_chat.item"));
            messages.put("chat_empty_hand",y.getString("interactive_chat.empty_hand"));
            messages.put("chat_location",y.getString("interactive_chat.location"));
            messages.put("chat_inventory",y.getString("interactive_chat.inventory"));
            messages.put("chat_ender_chest",y.getString("interactive_chat.ender_chest"));
            messages.put("chat_cursor",y.getString("interactive_chat.cursor"));
            messages.put("chat_no_block",y.getString("interactive_chat.no_block"));
            messages.put("chat_view_hover",y.getString("interactive_chat.view_hover"));
            messages.put("chat_block_hover",y.getString("interactive_chat.block_hover"));
            messages.put("chat_location_hover",y.getString("interactive_chat.location_hover"));
            messages.put("chat_inventory_title",y.getString("interactive_chat.inventory_title"));
            messages.put("chat_ender_title",y.getString("interactive_chat.ender_title"));
            messages.put("chat_block_title",y.getString("interactive_chat.block_title"));
            messages.put("chat_expired",y.getString("interactive_chat.expired"));
            messages.put("chat_unavailable",y.getString("interactive_chat.unavailable"));
            messages.put("guest_blocked",y.getString("guestmode.blocked"));
            messages.put("guest_welcome",y.getString("guestmode.welcome"));
            messages.put("added",y.getString("verify.added"));
            messages.put("already_verified",y.getString("verify.already_verified"));
            messages.put("removed",y.getString("verify.removed"));
            messages.put("not_verified",y.getString("verify.not_verified"));
            messages.put("list",y.getString("verify.list"));
            messages.put("list_empty",y.getString("verify.list_empty"));
            messages.put("player_missing",y.getString("verify.player_missing"));
            messages.put("ip_alert",y.getString("ipdetect.alert"));
            messages.put("ip_empty",y.getString("ipdetect.empty"));
            messages.put("ip_result",y.getString("ipdetect.result"));
            messages.put("ip_usage",y.getString("ipdetect.usage"));
            messages.put("ip_player_missing",y.getString("ipdetect.player_missing"));
            messages.put("reloaded",y.getString("reload.success"));
            messages.put("usage",y.getString("common.usage"));
            messages.put("no_permission",y.getString("common.no_permission"));
            messages.put("cooldown",y.getString("common.cooldown"));
            messages.put("error",y.getString("common.error"));
            messages.put("unavailable",y.getString("common.unavailable"));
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
        var current = readCurrent(pulseDirectory.resolve(path));
        if (current != null) {
            var section = current.getConfigurationSection("addons/flectoneaddons/messages");
            if (section != null) {
                messages.replaceAll((key,value) -> section.getString(key,value));
                if (section.isString("player_missing")) messages.put("ip_player_missing",section.getString("player_missing"));
            }
        }
        messages.replaceAll((key,value) -> NameMigration.renameText(pulseColors(value)));
        return Settings.Texts.from(messages);
    }
}
