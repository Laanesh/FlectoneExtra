package io.github.laanesh.flectoneextra.config;

import net.flectone.pulse.config.Localization;
import net.flectone.pulse.file.FileFacade;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** One-time migration of the old addon namespace, leaving an untouched backup. */
public final class NameMigration {
    static final String OLD="flectoneaddons", NEW="flectoneextra";
    static final String OLD_FOLDER="FlectoneAddons", NEW_FOLDER="FlectoneExtra";
    private NameMigration() {}

    public static void migrate(FileFacade facade, Path pulseDirectory) {
        try {
            var oldFile=pulseDirectory.resolveSibling(OLD_FOLDER).resolve("verified-players.yml");
            var newFile=pulseDirectory.resolveSibling(NEW_FOLDER).resolve("verified-players.yml");
            if(Files.isRegularFile(oldFile) && !Files.exists(newFile)) {
                // Validate before copying; a malformed old verification store must not be silently erased.
                var store=new io.github.laanesh.flectoneextra.module.guest.VerifiedPlayers(oldFile);
                store.load();
                Files.createDirectories(newFile.getParent());
                Path temp=Files.createTempFile(newFile.getParent(),"verified-migration-",".tmp");
                try {
                    Files.copy(oldFile,temp,StandardCopyOption.REPLACE_EXISTING);
                    Files.move(temp,newFile,StandardCopyOption.ATOMIC_MOVE);
                } finally { Files.deleteIfExists(temp); }
            }

            boolean old=hasOld(facade.config().addons()) || hasOld(facade.command().addons())
                    || hasOld(facade.permission().addons()) || facade.localizations().values().stream().anyMatch(l->hasOld(l.addons()));
            if(!old) return;
            Path dataDirectory=Files.createDirectories(pulseDirectory.resolveSibling(NEW_FOLDER));
            Path backup=Files.createTempDirectory(dataDirectory,"name-migration-");
            for(String file : List.of("config.yml","command.yml","permission.yml")) copyIfPresent(pulseDirectory.resolve(file),backup.resolve(file));
            for(String locale:facade.localizations().keySet()) {
                if(locale.matches("[A-Za-z0-9_-]+"))
                    copyIfPresent(pulseDirectory.resolve("localizations").resolve(locale+".yml"),backup.resolve("localizations").resolve(locale+".yml"));
            }
            facade.updateFilePack(pack->{
                var locales=new LinkedHashMap<String,Localization>();
                pack.localizations().forEach((locale,localization)->locales.put(locale,localization.withAddons(move(localization.addons(),false,true))));
                return pack.withConfig(pack.config().withAddons(move(pack.config().addons(),false,false)))
                        .withCommand(pack.command().withAddons(move(pack.command().addons(),false,false)))
                        .withPermission(pack.permission().withAddons(move(pack.permission().addons(),true,false)))
                        .withLocalizations(locales);
            });
            // Pulse's AddonConfigRegistry initialization saves the migrated target files.
        } catch(Exception e) { throw new IllegalStateException("Flectone Extra name migration failed; original data retained",e); }
    }

    private static void copyIfPresent(Path source,Path destination) throws IOException {
        if(!Files.isRegularFile(source)) return;
        Files.createDirectories(destination.getParent());
        Files.copy(source,destination);
    }
    private static boolean hasOld(Map<String,Object> addons) { return addons!=null && addons.containsKey(OLD); }

    static Map<String,Object> move(Map<String,Object> addons,boolean permission,boolean localization) {
        if(!hasOld(addons)) return addons;
        Map<String,Object> result=new LinkedHashMap<>(addons);
        Object previous=transform(result.remove(OLD),permission,localization);
        Object existing=result.get(NEW);
        result.put(NEW,existing==null?previous:merge(previous,existing));
        return result;
    }

    private static Object merge(Object old,Object fresh) {
        if(old instanceof Map<?,?> oldMap && fresh instanceof Map<?,?> freshMap) {
            Map<String,Object> result=new LinkedHashMap<>();
            oldMap.forEach((key,value)->result.put(String.valueOf(key),value));
            freshMap.forEach((key,value)->result.merge(String.valueOf(key),value,NameMigration::merge));
            return result;
        }
        return fresh;
    }
    private static Object transform(Object old,boolean permission,boolean localization) {
        if(old instanceof Map<?,?> map) {
            Map<String,Object> result=new LinkedHashMap<>();
            map.forEach((key,value)->{
                String newKey=permission?permissionName(String.valueOf(key)):String.valueOf(key);
                result.put(newKey,transform(value,permission,localization));
            });
            return result;
        }
        if(old instanceof List<?> list) return list.stream().map(v->transform(v,permission,localization)).toList();
        if(old instanceof String value) {
            if(permission) return permissionName(value);
            if(localization) return renameText(value);
        }
        return old;
    }
    static String permissionName(String name) {
        return name!=null && name.startsWith(OLD+".")?NEW+name.substring(OLD.length()):name;
    }
    static String renameText(String text) {
        return text==null?null:text.replace(OLD_FOLDER,"Flectone Extra").replace("/flectoneaddons ","/flectoneextra ").replace("/fa ","/fe ");
    }
}
