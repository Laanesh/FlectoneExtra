package io.github.laanesh.flectoneaddons.module.interactivechat;

import net.flectone.pulse.library.adventure.text.Component;
import net.flectone.pulse.library.adventure.text.TextComponent;
import net.flectone.pulse.library.adventure.text.event.ClickEvent;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class InteractiveChatTest {
    @Test void tokensMatchStandaloneAndIgnoreEscapedOrSuffixes() {
        var matcher=InteractiveChat.TOKENS.matcher("^item, ^LOC ^loс ^inv ^ec ^cursor \\^inv ^inventory a^item ^ec2");
        List<String> hits=new ArrayList<>();
        while(matcher.find()) hits.add(matcher.group());
        assertEquals(List.of("^item","^LOC","^loс","^inv","^ec","^cursor"),hits);
    }
    @Test void onlyVisibleTextIsReplacedAndUnrelatedHoverAndClickRemain() {
        Component original=Component.text("Hi ^inv!").hoverEvent(Component.text("^inv tooltip"))
                .append(Component.text(" ^ec").clickEvent(ClickEvent.suggestCommand("/example")));
        Component result=InteractiveChat.replace(original,m->m.group(1).equals("inv")?Component.text("[snapshot]").clickEvent(ClickEvent.runCommand("/chatview id")):null);
        assertEquals("Hi [snapshot]! ^ec",flatten(result));
        assertEquals(original.hoverEvent(),result.hoverEvent());
        assertEquals(ClickEvent.runCommand("/chatview id"),result.children().get(1).clickEvent());
        assertEquals(ClickEvent.suggestCommand("/example"),result.children().getLast().clickEvent());
    }
    @Test void repeatedTokensGiveOneReplacementPerOccurrence() {
        Component result=InteractiveChat.replace(Component.text("^inv ^inv ^cursor"),m->Component.text(m.group(1)));
        assertEquals("inv inv cursor",flatten(result));
    }
    private static String flatten(Component c) {
        StringBuilder text=new StringBuilder(c instanceof TextComponent t?t.content():"");
        for(Component child:c.children()) text.append(flatten(child));
        return text.toString();
    }
}
