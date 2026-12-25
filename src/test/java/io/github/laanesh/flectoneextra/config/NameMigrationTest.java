package io.github.laanesh.flectoneextra.config;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NameMigrationTest {
    @Test void oldSettingsMoveNewWinsAndOtherAddonsUntouched() {
        var addons=Map.<String,Object>of("flectoneaddons",Map.of("guestmode",Map.of("enable",true,"cooldown",60),"interactive_chat",Map.of("enable",true)),
                "flectoneextra",Map.of("guestmode",Map.of("enable",false)),"other",Map.of("enabled",true));
        var result=NameMigration.move(addons,false,false);
        assertFalse(result.containsKey("flectoneaddons"));
        assertEquals(Map.of("guestmode",Map.of("enable",false,"cooldown",60),"interactive_chat",Map.of("enable",true)),result.get("flectoneextra"));
        assertEquals(addons.get("other"),result.get("other"));
        assertTrue(addons.containsKey("flectoneaddons"));
    }
    @Test void prefixNamesAndTemplatesMigrate() {
        var permission=Map.<String,Object>of("flectoneaddons",Map.of("verify",Map.of("name","flectoneaddons.command.verify","type","OP")));
        assertEquals(Map.of("verify",Map.of("name","flectoneextra.command.verify","type","OP")),NameMigration.move(permission,true,false).get("flectoneextra"));
        assertEquals("Flectone Extra /fe reload /flectoneextra verify",NameMigration.renameText("FlectoneAddons /fa reload /flectoneaddons verify"));
    }
    @Test void copyWithoutOldKeyIsNoOp() {
        var map=Map.<String,Object>of("flectoneextra",Map.of("enable",true));
        assertSame(map,NameMigration.move(map,true,true));
    }
}
