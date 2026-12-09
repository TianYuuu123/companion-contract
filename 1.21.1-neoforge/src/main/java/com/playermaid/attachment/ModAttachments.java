package com.playermaid.attachment;

import com.playermaid.PlayerMaidMod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public final class ModAttachments {

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, PlayerMaidMod.MODID);

    public static final Supplier<AttachmentType<MaidRelationData>> MAID_RELATION = ATTACHMENTS.register(
            "maid_relation",
            () -> AttachmentType.builder(() -> MaidRelationData.EMPTY)
                    .serialize(MaidRelationData.CODEC)
                    .copyOnDeath()
                    .sync(MaidRelationData.STREAM_CODEC)
                    .build()
    );

    public static final Supplier<AttachmentType<MaidBaubleData>> MAID_BAUBLES = ATTACHMENTS.register(
            "maid_baubles",
            () -> AttachmentType.builder(MaidBaubleData::new)
                    .serialize(MaidBaubleData.CODEC)
                    .copyOnDeath()
                    .build()
    );

    private ModAttachments() {
    }
}
