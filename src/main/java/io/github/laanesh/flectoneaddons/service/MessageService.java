package io.github.laanesh.flectoneaddons.service;

import io.github.laanesh.flectoneaddons.config.Settings;
import net.flectone.pulse.FlectonePulse;
import net.flectone.pulse.config.AddonLocalization;
import net.flectone.pulse.constant.ModuleName;
import net.flectone.pulse.model.entity.FPlayer;
import net.flectone.pulse.model.event.message.context.MessageContext;
import net.flectone.pulse.model.value.Pair;
import net.flectone.pulse.model.value.Sound;
import net.flectone.pulse.pipeline.MessagePipeline;
import net.flectone.pulse.platform.sender.MessageSender;
import net.flectone.pulse.platform.sender.SoundPlayer;
import net.flectone.pulse.library.adventure.text.Component;
import java.util.Map;

public final class MessageService {
    private final AddonLocalization<Settings.Texts> texts;
    private final MessagePipeline pipeline;
    private final MessageSender sender;
    private final SoundPlayer sounds;
    public MessageService(FlectonePulse pulse, AddonLocalization<Settings.Texts> texts) {
        this.texts = texts;
        pipeline = pulse.get(MessagePipeline.class);
        sender = pulse.get(MessageSender.class);
        sounds = pulse.get(SoundPlayer.class);
    }
    public void send(FPlayer receiver, String key, Map<String, String> values) {
        if (receiver.isUnknown()) return;
        String template = texts.get(receiver).text(key);
        for (String name : values.keySet()) template = template.replace("{" + name + "}", "<fa_" + name + ">");
        MessageContext context = MessageContext.builder().module(ModuleName.ADDON)
                .sender(receiver).receiver(receiver).message(template).build();
        for (var entry : values.entrySet()) {
            context = context.addTagResolver(pipeline.resolver("fa_" + entry.getKey(), Component.text(entry.getValue())));
        }
        // Pulse's own component pipeline selects its ZeroMiniMessage engine when available.
        // Never serialize to legacy or inject player-supplied strings into the template.
        sender.sendMessage(receiver, pipeline.build(context), false);
    }
    public void send(FPlayer receiver, String key) { send(receiver, key, Map.of()); }
    /** Formats a trusted locale template using already-built components; user text is never parsed as markup. */
    public Component render(FPlayer receiver,String key,Map<String,Component> values) {
        String template=texts.get(receiver).text(key);
        MessageContext context=MessageContext.builder().module(ModuleName.ADDON).sender(receiver).receiver(receiver).message(template).build();
        for (var entry : values.entrySet()) context=context.addTagResolver(pipeline.resolver("fa_"+entry.getKey(),entry.getValue()));
        return pipeline.build(context);
    }
    public void sound(FPlayer receiver, Sound sound) {
        if (!receiver.isConsole() && sound != null && sound.enable()) {
            sounds.play(Pair.of(sound, null), receiver, receiver);
        }
    }
}
