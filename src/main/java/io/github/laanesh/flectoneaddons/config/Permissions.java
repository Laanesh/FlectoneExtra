package io.github.laanesh.flectoneaddons.config;

import net.flectone.pulse.config.Permission;
import net.flectone.pulse.platform.registry.PermissionRegistry;

public final class Permissions {
    private static final String P = "flectoneaddons.";
    public static final String GUEST = P + "module.guestmode";
    public static final String BYPASS = GUEST + ".bypass";
    public static final String IP = P + "module.ipdetect";
    public static final String NOTIFY = IP + ".notify";
    public static final String BLACKLIST_BYPASS = IP + ".blacklist-bypass";
    public static final String INTERACTIVE = P + "module.interactivechat";
    public static final String CHAT_ITEM = INTERACTIVE + ".item";
    public static final String CHAT_LOCATION = INTERACTIVE + ".location";
    public static final String CHAT_INVENTORY = INTERACTIVE + ".inventory";
    public static final String CHAT_ENDER = INTERACTIVE + ".enderchest";
    public static final String CHAT_CURSOR = INTERACTIVE + ".cursor";
    public static final String CHAT_BLOCK_INVENTORY = INTERACTIVE + ".blockinventory";
    public static final String CHAT_VIEW = INTERACTIVE + ".view";
    public static final String COMMAND_ACCESS = P + "command.access";
    public static final String RELOAD = P + "command.reload";
    public static final String VERIFY = P + "command.verify";
    public static final String IPCHECK = P + "command.ipcheck";
    public static final String RELOAD_COOLDOWN = RELOAD + ".cooldown.bypass";
    public static final String IPCHECK_COOLDOWN = IPCHECK + ".cooldown.bypass";
    public record Node(String name, Permission.Type type) {}
    public record Guestmode(String name, Permission.Type type, Node bypass) {}
    public record Ipdetect(String name, Permission.Type type, Node notification, Node blacklistBypass) {}
    public record Interactivechat(String name, Permission.Type type, Node item, Node location, Node inventory, Node enderchest,
                                  Node cursor, Node blockinventory, Node view) {}
    public record Action(String name, Permission.Type type, Node cooldownBypass) {}
    public record Command(String name, Permission.Type type, Node access, Node verify, Action ipcheck, Action reload) {}
    public record Options(Node module, Guestmode guestmode, Ipdetect ipdetect, Interactivechat interactivechat, Command command) {}
    public static java.util.Map<String,Permission.Type> defaultTypes() {
        var types = new java.util.LinkedHashMap<String,Permission.Type>();
        types.put(P + "module", Permission.Type.TRUE);
        types.put(GUEST, Permission.Type.TRUE);
        types.put(BYPASS, Permission.Type.FALSE);
        types.put(IP, Permission.Type.TRUE);
        types.put(NOTIFY, Permission.Type.OP);
        types.put(BLACKLIST_BYPASS, Permission.Type.FALSE);
        for (String p : new String[]{INTERACTIVE,CHAT_ITEM,CHAT_LOCATION,CHAT_INVENTORY,CHAT_ENDER,CHAT_CURSOR,CHAT_BLOCK_INVENTORY,CHAT_VIEW}) types.put(p,Permission.Type.TRUE);
        types.put(P + "command", Permission.Type.OP);
        types.put(COMMAND_ACCESS, Permission.Type.TRUE);
        for (String p : new String[]{RELOAD, VERIFY, IPCHECK, RELOAD_COOLDOWN, IPCHECK_COOLDOWN}) {
            types.put(p, Permission.Type.OP);
        }
        return types;
    }
    public static Options from(java.util.Map<String, Permission.Type> types) {
        java.util.function.Function<String,Node> node = key -> new Node(key,types.get(key));
        return new Options(node.apply(P+"module"),new Guestmode(GUEST,types.get(GUEST),node.apply(BYPASS)),
                new Ipdetect(IP,types.get(IP),node.apply(NOTIFY),node.apply(BLACKLIST_BYPASS)),
                new Interactivechat(INTERACTIVE,types.get(INTERACTIVE),node.apply(CHAT_ITEM),node.apply(CHAT_LOCATION),
                        node.apply(CHAT_INVENTORY),node.apply(CHAT_ENDER),node.apply(CHAT_CURSOR),node.apply(CHAT_BLOCK_INVENTORY),node.apply(CHAT_VIEW)),
                new Command(P+"command",types.get(P+"command"),node.apply(COMMAND_ACCESS),node.apply(VERIFY),
                        new Action(IPCHECK,types.get(IPCHECK),node.apply(IPCHECK_COOLDOWN)),
                        new Action(RELOAD,types.get(RELOAD),node.apply(RELOAD_COOLDOWN))));
    }
    public static void register(PermissionRegistry registry, Options options) {
        var g=options.guestmode(); var i=options.ipdetect(); var c=options.command();
        registry.register(P+"module",options.module().type());
        registry.register(GUEST,g.type()); registry.register(BYPASS,g.bypass().type());
        registry.register(IP,i.type()); registry.register(NOTIFY,i.notification().type());
        registry.register(BLACKLIST_BYPASS,i.blacklistBypass().type());
        var chat=options.interactivechat();
        registry.register(INTERACTIVE,chat.type()); registry.register(CHAT_ITEM,chat.item().type());
        registry.register(CHAT_LOCATION,chat.location().type()); registry.register(CHAT_INVENTORY,chat.inventory().type());
        registry.register(CHAT_ENDER,chat.enderchest().type()); registry.register(CHAT_CURSOR,chat.cursor().type());
        registry.register(CHAT_BLOCK_INVENTORY,chat.blockinventory().type()); registry.register(CHAT_VIEW,chat.view().type());
        registry.register(P+"command",c.type()); registry.register(COMMAND_ACCESS,c.access().type());
        registry.register(VERIFY,c.verify().type()); registry.register(IPCHECK,c.ipcheck().type());
        registry.register(IPCHECK_COOLDOWN,c.ipcheck().cooldownBypass().type());
        registry.register(RELOAD,c.reload().type()); registry.register(RELOAD_COOLDOWN,c.reload().cooldownBypass().type());
    }
    private Permissions() {}
}
