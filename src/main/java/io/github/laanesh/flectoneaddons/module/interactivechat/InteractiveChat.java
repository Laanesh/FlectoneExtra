package io.github.laanesh.flectoneaddons.module.interactivechat;

import io.github.laanesh.flectoneaddons.config.Permissions;
import io.github.laanesh.flectoneaddons.config.Settings;
import io.github.laanesh.flectoneaddons.service.MessageService;
import net.flectone.pulse.FlectonePulse;
import net.flectone.pulse.annotation.Pulse;
import net.flectone.pulse.checker.PermissionChecker;
import net.flectone.pulse.constant.ModuleName;
import net.flectone.pulse.listener.PulseListener;
import net.flectone.pulse.model.entity.FPlayer;
import net.flectone.pulse.model.event.Event;
import net.flectone.pulse.model.event.message.MessagePrepareEvent;
import net.flectone.pulse.model.event.message.MessageSendEvent;
import net.flectone.pulse.model.event.message.context.StringMessageContext;
import net.flectone.pulse.model.value.Destination;
import net.flectone.pulse.platform.adapter.PlatformServerAdapter;
import net.flectone.pulse.serializer.ComponentSerializer;
import net.flectone.pulse.library.adventure.text.Component;
import net.flectone.pulse.library.adventure.text.TextComponent;
import net.flectone.pulse.library.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.Lootable;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.concurrent.*;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.function.Function;

/** One snapshot per Pulse dispatch, only the delivered audience may open it. No live inventory is opened. */
public final class InteractiveChat implements PulseListener, Listener {
    public static final Pattern TOKENS = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}_\\\\])\\^(item|loc|loс|inv|ec|cursor)(?![\\p{L}\\p{N}_])");
    enum Kind { ITEM, LOCATION, INVENTORY, ENDER, CURSOR }
    private final JavaPlugin plugin;
    private final Settings.Interactive config;
    private final MessageService messages;
    private final PermissionChecker permission;
    private final PlatformServerAdapter platform;
    private final ComponentSerializer serializer;
    private final Map<UUID, Entry> entries=new LinkedHashMap<>();
    private final Map<UUID, Preview> previews=new HashMap<>();
    private final Set<UUID> viewers=ConcurrentHashMap.newKeySet();
    private volatile boolean active=true;
    private final long ttl;
    private final int limit;
    public InteractiveChat(FlectonePulse pulse, JavaPlugin plugin, Settings.Interactive config, MessageService messages) {
        this.plugin=plugin; this.config=config; this.messages=messages;
        this.permission=pulse.get(PermissionChecker.class); this.platform=pulse.get(PlatformServerAdapter.class);
        this.serializer=pulse.get(ComponentSerializer.class);
        ttl=TimeUnit.SECONDS.toNanos(Math.clamp(config.expireSeconds(),30,600));
        limit=Math.clamp(config.maxSnapshots(),16,256);
        Bukkit.getPluginManager().registerEvents(this,plugin);
    }

    static Kind kind(String token) {
        return switch(token.toLowerCase(Locale.ROOT)) {
            case "item" -> Kind.ITEM;
            case "loc","loс" -> Kind.LOCATION;
            case "inv" -> Kind.INVENTORY;
            case "ec" -> Kind.ENDER;
            default -> Kind.CURSOR;
        };
    }
    private boolean eligible(FPlayer sender,Kind kind) {
        if (!permission.check(sender,Permissions.INTERACTIVE)) return false;
        return switch(kind) {
            case ITEM -> config.item() && permission.check(sender,Permissions.CHAT_ITEM);
            case LOCATION -> config.location() && permission.check(sender,Permissions.CHAT_LOCATION);
            case INVENTORY -> config.inventory() && permission.check(sender,Permissions.CHAT_INVENTORY);
            case ENDER -> config.enderChest() && permission.check(sender,Permissions.CHAT_ENDER);
            case CURSOR -> config.cursor() && permission.check(sender,Permissions.CHAT_CURSOR);
        };
    }
    private static boolean chat(ModuleName module) {
        return module==ModuleName.MESSAGE_CHAT || module==ModuleName.COMMAND_TELL;
    }

    @Pulse(priority=Event.Priority.HIGHEST,ignoreCancelled=true)
    public void prepare(MessagePrepareEvent event) {
        if (!active || !chat(event.moduleName()) || event.eventMetadata().destination().type()!=Destination.Type.CHAT
                || !(event.messageContext() instanceof StringMessageContext context)
                || !(context.sender() instanceof FPlayer sender) || sender.isConsole() || sender.isUnknown()) return;
        EnumSet<Kind> kinds=EnumSet.noneOf(Kind.class);
        Matcher matcher=TOKENS.matcher(context.string());
        while(matcher.find()) {
            Kind kind=kind(matcher.group(1));
            if (eligible(sender,kind)) kinds.add(kind);
        }
        if(kinds.isEmpty()) return;
        UUID messageID=event.eventMetadata().uuid();
        synchronized(this) { prune(); if(entries.containsKey(messageID)) return; }
        Player player=Bukkit.getPlayer(sender.uuid());
        if(player==null) return;
        boolean blockInventory=config.blockInventory() && permission.check(sender,Permissions.CHAT_BLOCK_INVENTORY);
        // Bukkit inventory and block APIs must run on the owning thread. Chat dispatch is often async.
        Entry entry;
        try {
            if(Bukkit.isOwnedByCurrentRegion(player)) entry=capture(player,kinds,blockInventory);
            else {
                CompletableFuture<Entry> result=new CompletableFuture<>();
                var task=player.getScheduler().run(plugin,_->{
                    if(!active || result.isDone() || !player.isOnline()) { result.complete(null); return; }
                    try { result.complete(capture(player,kinds,blockInventory)); }
                    catch(RuntimeException ex) { result.completeExceptionally(ex); }
                },()->result.complete(null));
                if(task==null) return;
                try { entry=result.get(300,TimeUnit.MILLISECONDS); }
                catch(InterruptedException ex) { Thread.currentThread().interrupt(); result.cancel(false); return; }
                catch(ExecutionException | TimeoutException ex) { result.cancel(false); return; }
            }
        } catch(RuntimeException ex) { return; }
        if(entry==null || !active) return;
        synchronized(this) {
            if(!active || entries.containsKey(messageID)) return;
            prune();
            while(entries.size()>=limit) remove(entries.keySet().iterator().next());
            entries.put(messageID,entry);
            entry.attachments.values().forEach(a->{if(a.preview!=null) previews.put(a.preview.token,a.preview);});
        }
    }

    @Pulse(priority=Event.Priority.HIGH,ignoreCancelled=true)
    public MessageSendEvent send(MessageSendEvent event) {
        if(!active || !chat(event.moduleName()) || event.eventMetadata().destination().type()!=Destination.Type.CHAT) return event;
        Entry entry;
        synchronized(this) { prune(); entry=entries.get(event.eventMetadata().uuid()); }
        if(entry==null) return event;
        FPlayer receiver=event.messageContext().receiver();
        // Transform only rendered text, never hover contents or user-supplied MiniMessage.
        Component result=replace(event.message(),match->{
            Attachment a=entry.attachments.get(kind(match.group(1)));
            if(a==null) return null;
            return render(receiver,a);
        });
        return event.withMessage(result);
    }

    /** Recurses over displayed text only; leaves custom hover/click payloads untouched. */
    static Component replace(Component original, Function<MatchResult,Component> replacement) {
        List<Component> children=new ArrayList<>();
        if(original instanceof TextComponent text) {
            Matcher m=TOKENS.matcher(text.content()); int at=0;
            while(m.find()) {
                Component component=replacement.apply(m.toMatchResult());
                if(component==null) continue;
                if(at<m.start()) children.add(Component.text(text.content().substring(at,m.start())));
                children.add(component); at=m.end();
            }
            if(at>0) {
                if(at<text.content().length()) children.add(Component.text(text.content().substring(at)));
                original=text.content("");
            }
        }
        for(Component child:original.children()) children.add(replace(child,replacement));
        return original.children(children);
    }

    private Entry capture(Player p,EnumSet<Kind> kinds,boolean blockInventory) {
        Map<Kind,Attachment> map=new EnumMap<>(Kind.class);
        String owner=p.getName();
        for(Kind kind:kinds) {
            switch(kind) {
                case ITEM -> {
                    ItemStack item=p.getInventory().getItemInMainHand().clone();
                    Component name=item.getType().isAir()?null:platform.translateItemName(item,true);
                    if(name!=null && item.getAmount()>1) name=name.append(Component.text(" x"+item.getAmount()));
                    map.put(kind,new Attachment(kind,name,null,null,null));
                }
                case LOCATION -> {
                    Location loc=p.getLocation();
                    map.put(kind,new Attachment(kind,Component.text(coords(loc)),null,Component.text(loc.getWorld().getName()),null));
                }
                case INVENTORY -> {
                    Preview v=new Preview("chat_inventory_title",owner,null,null,p.getInventory().getContents(),45);
                    map.put(kind,new Attachment(kind,null,null,null,v));
                }
                case ENDER -> {
                    Preview v=new Preview("chat_ender_title",owner,null,null,p.getEnderChest().getContents(),27);
                    map.put(kind,new Attachment(kind,null,null,null,v));
                }
                case CURSOR -> {
                    Block block=p.getTargetBlockExact(Math.clamp(config.cursorRange(),1,5),FluidCollisionMode.NEVER);
                    if(block==null) { map.put(kind,new Attachment(kind,null,null,null,null)); break; }
                    Component label=Component.translatable("block.minecraft."+block.getType().name().toLowerCase(Locale.ROOT));
                    Component position=Component.text(coords(block.getLocation()));
                    Preview v=null;
                    // Locked containers or ungenerated loot are not copied (and no loot is generated).
                    if(blockInventory && Bukkit.isOwnedByCurrentRegion(block.getLocation())) {
                        BlockState state=block.getState();
                        if(state instanceof Container c && accessible(c)) {
                            ItemStack[] contents=c.getSnapshotInventory().getContents();
                            if(c instanceof Chest chest) {
                                Inventory live=chest.getInventory();
                                if(live.getHolder() instanceof DoubleChest doubleChest
                                        && doubleChest.getLeftSide() instanceof Container left
                                        && doubleChest.getRightSide() instanceof Container right
                                        && accessible(left) && accessible(right)) {
                                    contents=live.getContents();
                                }
                            }
                            v=new Preview("chat_block_title",owner,label,position,contents,contents.length);
                        } else if(!(state instanceof Container) && state instanceof InventoryHolder holder
                                && (!(state instanceof org.bukkit.block.Lockable lock) || !lock.isLocked())
                                && (!(state instanceof Lootable loot) || loot.getLootTable()==null)) {
                            ItemStack[] contents=holder.getInventory().getContents();
                            v=new Preview("chat_block_title",owner,label,position,contents,contents.length);
                        }
                    }
                    map.put(kind,new Attachment(kind,label,position,null,v));
                }
            }
        }
        return new Entry(System.nanoTime(),Map.copyOf(map));
    }
    private static boolean accessible(Container c) {
        return !c.isLocked() && (!(c instanceof Lootable loot) || loot.getLootTable()==null);
    }
    private static String coords(Location l) { return l.getBlockX()+" "+l.getBlockY()+" "+l.getBlockZ(); }

    private Component render(FPlayer receiver,Attachment a) {
        Map<String,Component> data=new HashMap<>();
        if(a.value!=null) data.put("value",a.value);
        if(a.position!=null) data.put("position",a.position);
        if(a.world!=null) data.put("world",a.world);
        Component component;
        switch(a.kind) {
            case ITEM -> {
                data.putIfAbsent("value",messages.render(receiver,"chat_empty_hand",Map.of()));
                component=messages.render(receiver,"chat_item",data);
            }
            case LOCATION -> component=messages.render(receiver,"chat_location",data)
                    .hoverEvent(messages.render(receiver,"chat_location_hover",data));
            case INVENTORY -> component=messages.render(receiver,"chat_inventory",data);
            case ENDER -> component=messages.render(receiver,"chat_ender_chest",data);
            case CURSOR -> {
                if(a.value==null) return messages.render(receiver,"chat_no_block",Map.of());
                component=messages.render(receiver,"chat_cursor",data).hoverEvent(messages.render(receiver,"chat_block_hover",data));
            }
            default -> throw new IllegalStateException();
        }
        Preview preview=a.preview;
        if(preview!=null && !receiver.isConsole() && !receiver.isUnknown() && permission.check(receiver,Permissions.CHAT_VIEW)) {
            synchronized(this) {
                if(!active || previews.get(preview.token)!=preview) return component;
                preview.audience.add(receiver.uuid());
            }
            Component hover=messages.render(receiver,"chat_view_hover",Map.of());
            if(a.kind==Kind.CURSOR) hover=messages.render(receiver,"chat_block_hover",data).append(Component.newline()).append(hover);
            component=component.hoverEvent(hover).clickEvent(ClickEvent.runCommand("/chatview "+preview.token));
        }
        return component;
    }

    public void open(FPlayer sender,String token) {
        if(!active || sender.isConsole() || sender.isUnknown() || !permission.check(sender,Permissions.CHAT_VIEW)) return;
        UUID id;
        try { id=UUID.fromString(token); } catch(IllegalArgumentException ex) { messages.send(sender,"chat_expired"); return; }
        Player p=Bukkit.getPlayer(sender.uuid());
        if(p==null) return;
        p.getScheduler().run(plugin,_->{
            Preview preview;
            synchronized(this) {
                prune(); preview=previews.get(id);
                if(!active || preview==null || !preview.audience.contains(sender.uuid())) { messages.send(sender,"chat_expired"); return; }
            }
            if(!permission.check(sender,Permissions.CHAT_VIEW)) return;
            try {
                Map<String,Component> args=new HashMap<>();
                args.put("player",Component.text(preview.owner));
                if(preview.label!=null) args.put("value",preview.label);
                if(preview.position!=null) args.put("position",preview.position);
                Component title=messages.render(sender,preview.title,args);
                var bukkitTitle=net.kyori.adventure.text.serializer.gson.GsonComponentSerializer.gson().deserialize(serializer.toJson(title));
                PreviewHolder holder=new PreviewHolder();
                Inventory snapshot=Bukkit.createInventory(holder,preview.size,bukkitTitle);
                holder.inventory=snapshot;
                snapshot.setContents(copy(preview.contents,preview.size));
                viewers.add(p.getUniqueId());
                p.openInventory(snapshot);
                if(p.getOpenInventory().getTopInventory()!=snapshot) viewers.remove(p.getUniqueId());
                else viewers.add(p.getUniqueId());
            } catch(RuntimeException ex) { messages.send(sender,"chat_unavailable"); }
        },null);
    }

    static final class PreviewHolder implements InventoryHolder {
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void click(InventoryClickEvent event) {
        if(event.getView().getTopInventory().getHolder() instanceof PreviewHolder) event.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void drag(InventoryDragEvent event) {
        if(event.getView().getTopInventory().getHolder() instanceof PreviewHolder) event.setCancelled(true);
    }
    @EventHandler
    public void close(InventoryCloseEvent event) {
        if(event.getInventory().getHolder() instanceof PreviewHolder) viewers.remove(event.getPlayer().getUniqueId());
    }
    public void shutdown() {
        active=false;
        synchronized(this) { entries.clear(); previews.clear(); }
        // Keep cancelling clicks until old windows have been closed on their owning threads.
        Set<UUID> current=Set.copyOf(viewers);
        if(current.isEmpty()) { HandlerList.unregisterAll(this); return; }
        var remaining=new java.util.concurrent.atomic.AtomicInteger(current.size());
        Runnable complete=()->{if(remaining.decrementAndGet()==0) HandlerList.unregisterAll(this);};
        for(UUID id:current) {
            Player p=Bukkit.getPlayer(id);
            if(p==null) { complete.run(); continue; }
            if(Bukkit.isOwnedByCurrentRegion(p)) {
                if(p.getOpenInventory().getTopInventory().getHolder() instanceof PreviewHolder) p.closeInventory();
                complete.run();
            } else {
                var task=p.getScheduler().run(plugin,_->{
                    try { if(p.getOpenInventory().getTopInventory().getHolder() instanceof PreviewHolder) p.closeInventory(); }
                    finally { complete.run(); }
                },complete);
                if(task==null) complete.run();
            }
        }
    }
    private synchronized void prune() {
        long now=System.nanoTime();
        var iterator=entries.entrySet().iterator();
        while(iterator.hasNext()) {
            Entry e=iterator.next().getValue();
            if(now-e.created>=ttl) { e.attachments.values().forEach(a->{if(a.preview!=null) previews.remove(a.preview.token);}); iterator.remove(); }
        }
    }
    private void remove(UUID id) {
        Entry e=entries.remove(id);
        if(e!=null) e.attachments.values().forEach(a->{if(a.preview!=null) previews.remove(a.preview.token);});
    }
    static ItemStack[] copy(ItemStack[] input,int size) {
        ItemStack[] result=new ItemStack[size];
        for(int i=0;i<Math.min(input.length,size);i++) if(input[i]!=null) result[i]=input[i].clone();
        return result;
    }
    private record Entry(long created,Map<Kind,Attachment> attachments) {}
    private record Attachment(Kind kind,Component value,Component position,Component world,Preview preview) {}
    private static final class Preview {
        final UUID token=UUID.randomUUID();
        final String title,owner;
        final Component label,position;
        final ItemStack[] contents;
        final int size;
        final Set<UUID> audience=new HashSet<>();
        Preview(String title,String owner,Component label,Component position,ItemStack[] contents,int size) {
            this.title=title;this.owner=owner;this.label=label;this.position=position;
            this.size=Math.clamp((size+8)/9*9,9,54); this.contents=copy(contents,this.size);
        }
    }
}
