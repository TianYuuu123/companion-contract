package com.playermaid.capability;

import com.playermaid.PlayerMaidMod;
import com.playermaid.favorability.FavorabilityManager;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Combined Forge Capability attached to every {@link Player} storing both
 * {@link MaidRelationData} and {@link MaidBaubleData}, preserved across death and dimension changes.
 */
public final class PlayerMaidCapability {

    public static final Capability<PlayerMaidCapability> CAPABILITY = CapabilityManager.get(new CapabilityToken<>() {
    });

    public static final ResourceLocation ID = new ResourceLocation(PlayerMaidMod.MODID, "player_maid_data");

    private static final String TAG_RELATION = "Relation";
    private static final String TAG_BAUBLES = "Baubles";

    private MaidRelationData relation = MaidRelationData.EMPTY;
    private final MaidBaubleData baubles = new MaidBaubleData();

    public MaidRelationData getRelation() {
        return this.relation;
    }

    public void setRelation(@Nullable MaidRelationData relation) {
        this.relation = relation == null ? MaidRelationData.EMPTY : relation;
    }

    public MaidBaubleData getBaubles() {
        return this.baubles;
    }

    public void copyFrom(PlayerMaidCapability other) {
        if (other == null) {
            return;
        }
        this.relation = other.relation;
        this.baubles.copyFrom(other.baubles);
    }

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.put(TAG_RELATION, this.relation.toNbt());
        tag.put(TAG_BAUBLES, this.baubles.toNbt());
        return tag;
    }

    public void deserializeNBT(CompoundTag tag) {
        if (tag == null) {
            this.relation = MaidRelationData.EMPTY;
            this.baubles.loadFromNbt(null);
            return;
        }
        this.relation = tag.contains(TAG_RELATION)
                ? MaidRelationData.fromNbt(tag.getCompound(TAG_RELATION))
                : MaidRelationData.EMPTY;
        this.baubles.loadFromNbt(tag.contains(TAG_BAUBLES) ? tag.getCompound(TAG_BAUBLES) : null);
    }

    // ==================== STATIC HELPERS ====================

    @Nullable
    public static PlayerMaidCapability get(@Nullable Player player) {
        if (player == null) {
            return null;
        }
        return player.getCapability(CAPABILITY).orElse(null);
    }

    public static MaidRelationData getRelation(@Nullable Player player) {
        PlayerMaidCapability cap = get(player);
        return cap != null ? cap.getRelation() : MaidRelationData.EMPTY;
    }

    public static void setRelation(@Nullable Player player, @Nullable MaidRelationData relation) {
        PlayerMaidCapability cap = get(player);
        if (cap != null) {
            cap.setRelation(relation);
        }
    }

    public static MaidBaubleData getBaubles(@Nullable Player player) {
        PlayerMaidCapability cap = get(player);
        return cap != null ? cap.getBaubles() : new MaidBaubleData();
    }

    // ==================== REGISTRATION & LIFECYCLE ====================

    public static void onRegisterCapabilities(RegisterCapabilitiesEvent event) {
        event.register(PlayerMaidCapability.class);
    }

    public static final class ForgeEvents {

        @SubscribeEvent
        public void onAttachCapabilities(AttachCapabilitiesEvent<Entity> event) {
            if (event.getObject() instanceof Player) {
                Provider provider = new Provider();
                event.addCapability(ID, provider);
                event.addListener(provider::invalidate);
            }
        }

        @SubscribeEvent
        public void onPlayerClone(PlayerEvent.Clone event) {
            Player original = event.getOriginal();
            Player clone = event.getEntity();
            original.reviveCaps();
            try {
                original.getCapability(CAPABILITY).ifPresent(oldCap ->
                        clone.getCapability(CAPABILITY).ifPresent(newCap -> newCap.copyFrom(oldCap))
                );
            } finally {
                original.invalidateCaps();
            }
            if (clone instanceof ServerPlayer serverClone) {
                FavorabilityManager.applyAttributes(serverClone);
            }
        }
    }

    public static final class Provider implements ICapabilitySerializable<CompoundTag> {

        private final PlayerMaidCapability backend = new PlayerMaidCapability();
        private LazyOptional<PlayerMaidCapability> optional = LazyOptional.of(() -> this.backend);

        @Override
        public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
            if (cap == CAPABILITY && !this.optional.isPresent()) {
                this.optional = LazyOptional.of(() -> this.backend);
            }
            return CAPABILITY.orEmpty(cap, this.optional);
        }

        @Override
        public CompoundTag serializeNBT() {
            return this.backend.serializeNBT();
        }

        @Override
        public void deserializeNBT(CompoundTag nbt) {
            this.backend.deserializeNBT(nbt);
        }

        public void invalidate() {
            this.optional.invalidate();
        }
    }
}
