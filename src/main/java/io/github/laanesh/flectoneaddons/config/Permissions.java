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
    public static final String COMMAND_ACCESS = P + "command.access";
    public static final String RELOAD = P + "command.reload";
    public static final String VERIFY = P + "command.verify";
    public static final String IPCHECK = P + "command.ipcheck";
    public static final String RELOAD_COOLDOWN = RELOAD + ".cooldown.bypass";
    public static final String IPCHECK_COOLDOWN = IPCHECK + ".cooldown.bypass";
    public record Options(java.util.Map<String, Permission.Type> types) {
        public Options { types = java.util.Map.copyOf(types); }
    }
    public static Options defaults() {
        var types = new java.util.LinkedHashMap<String,Permission.Type>();
        types.put(P + "module", Permission.Type.TRUE);
        types.put(GUEST, Permission.Type.TRUE);
        types.put(BYPASS, Permission.Type.FALSE);
        types.put(IP, Permission.Type.TRUE);
        types.put(NOTIFY, Permission.Type.OP);
        types.put(BLACKLIST_BYPASS, Permission.Type.FALSE);
        types.put(P + "command", Permission.Type.OP);
        types.put(COMMAND_ACCESS, Permission.Type.TRUE);
        for (String p : new String[]{RELOAD, VERIFY, IPCHECK, RELOAD_COOLDOWN, IPCHECK_COOLDOWN}) {
            types.put(p, Permission.Type.OP);
        }
        return new Options(types);
    }
    public static void register(PermissionRegistry registry, Options options) {
        defaults().types().forEach((node,type) -> registry.register(node,options.types().getOrDefault(node,type)));
    }
    private Permissions() {}
}
