package io.github.laanesh.flectoneaddons;
import io.github.laanesh.flectoneaddons.config.Settings;
import io.github.laanesh.flectoneaddons.config.LegacyMigration;
import net.flectone.pulse.config.Permission;
import io.github.laanesh.flectoneaddons.module.ipdetect.IpPrivacy;
import io.github.laanesh.flectoneaddons.module.guest.VerifiedPlayers;
import io.github.laanesh.flectoneaddons.service.Cooldowns;
import net.flectone.pulse.model.value.Sound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ModulesTest {
    @TempDir Path temp;
    private static IpPrivacy.Account account(String name,String ip) { return new IpPrivacy.Account(UUID.randomUUID(),name,ip); }
    private static IpPrivacy privacy(int max) {
        return new IpPrivacy(new Settings.IpDetect(true,max,true,new Settings.Blacklist(List.of("OWNER"),List.of("127.0.0.1")),Sound.DEFAULT));
    }
    @Test void protectedTargetAndSharedAddressCannotLeak() {
        var owner=account("owner","198.51.100.10"); var alt=account("Alt",owner.ip());
        assertEquals(List.of(),privacy(5).visible(owner,List.of(alt),false));
        assertEquals(List.of("Alt"),privacy(5).visible(owner,List.of(alt),true));
        var loop=account("Player","127.0.0.1");
        assertEquals(List.of(),privacy(5).visible(loop,List.of(account("Alt",loop.ip())),false));
    }
    @Test void filteringBeforeLimitAndDeduplication() {
        var target=account("User","198.51.100.10"); var owner=account("OWNER",target.ip());
        var alt=account("Alt",target.ip()); var other=account("Other",target.ip());
        var wrong=account("Wrong","203.0.113.1");
        assertEquals(List.of("Alt","Other"),privacy(2).visible(target,List.of(target,owner,alt,alt,wrong,other),false));
        assertEquals(List.of("OWNER","Alt"),privacy(2).visible(target,List.of(target,owner,alt,other),true));
        assertEquals(List.of("Alt","Other"),privacy(0).visible(target,List.of(alt,other),false));
    }
    @Test void unknownAddressNotMatched() {
        var target=account("User",null);
        assertEquals(List.of(),privacy(0).visible(target,List.of(account("Alt",null)),true));
    }
    @Test void cooldownIsAtomicAndExpires() {
        var cd=new Cooldowns(); var uuid=UUID.randomUUID();
        assertEquals(0,cd.remaining(uuid,60,0));
        assertEquals(3,cd.remaining(uuid,60,1));
        assertEquals(0,cd.remaining(uuid,60,3_000_000_000L));
        cd.forget(uuid);
        assertEquals(0,cd.remaining(uuid,60,3_000_000_001L));
    }
    @Test void verifiesPersistAndReadOldYaml() throws Exception {
        var id=UUID.randomUUID(); Path path=temp.resolve("verified-players.yml");
        Files.writeString(path,"players:\n  "+id+": Steve\n");
        var store=new VerifiedPlayers(path); store.load(); assertTrue(store.contains(id));
        assertFalse(store.change(id,"Steve",true));
        assertTrue(store.change(id,"Steve",false));
        var newId=UUID.randomUUID(); assertTrue(store.change(newId,"Alex",true));
        var fresh=new VerifiedPlayers(path); fresh.load();
        assertFalse(fresh.contains(id)); assertTrue(fresh.contains(newId));
        assertEquals(Map.of(newId,"Alex"),fresh.snapshot());
    }
    @Test void flatPermissionAndLocaleMigrationPreserveOverrides() throws Exception {
        Path current = Files.createDirectories(temp.resolve("pulse"));
        Files.writeString(current.resolve("permission.yml"),"""
                addons:
                  flectoneaddons:
                    types:
                      flectoneaddons.command: FALSE
                      flectoneaddons.command.verify: TRUE
                      flectoneaddons.command.reload.cooldown.bypass: FALSE
                """.replace(": FALSE",": \"FALSE\"").replace(": TRUE",": \"TRUE\""));
        Path locales = Files.createDirectories(current.resolve("localizations"));
        Files.writeString(locales.resolve("ru_ru.yml"),"""
                addons:
                  flectoneaddons:
                    messages:
                      added: "<green>{player} ok"
                      ip_empty: "&7nothing"
                """);
        var migration = new LegacyMigration(temp.resolve("legacy"));
        var permissions = migration.permissionDefaults(current);
        assertEquals(Permission.Type.FALSE,permissions.command().type());
        assertEquals(Permission.Type.TRUE,permissions.command().verify().type());
        assertEquals(Permission.Type.FALSE,permissions.command().reload().cooldownBypass().type());
        var texts = migration.texts("ru_ru",current);
        assertEquals("<color:#98FB98>{player} ok",texts.verify().added());
        assertEquals("<fcolor:2>nothing",texts.ipdetect().empty());
        assertNotNull(texts.verify().list());
    }
    @Test void invalidStoreFailsWithoutDestroyingIt() throws Exception {
        Path path=temp.resolve("verified-players.yml");
        String raw="players:\n  invalid: Alex\n"; Files.writeString(path,raw);
        assertThrows(IllegalArgumentException.class,()->new VerifiedPlayers(path).load());
        assertEquals(raw,Files.readString(path));
    }
}
