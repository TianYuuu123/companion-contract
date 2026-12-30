package com.playermaid.item;

import com.playermaid.PlayerMaidMod;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;

/**
 * The three bespoke 3D armor sets in Touhou Little Maid: Companion Contract.
 */
public enum CompanionArmorSet {
    CONTRACT_MASTER(
            "contract_master",
            ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "textures/models/armor/contract_master_armor.png"),
            ChatFormatting.GOLD
    ),
    OATH_MAID(
            "oath_maid",
            ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "textures/models/armor/oath_maid_armor.png"),
            ChatFormatting.LIGHT_PURPLE
    ),
    WATER_MIRROR(
            "water_mirror",
            ResourceLocation.fromNamespaceAndPath(PlayerMaidMod.MODID, "textures/models/armor/water_mirror_armor.png"),
            ChatFormatting.AQUA
    );

    private final String id;
    private final ResourceLocation textureLocation;
    private final ChatFormatting accentColor;

    CompanionArmorSet(String id, ResourceLocation textureLocation, ChatFormatting accentColor) {
        this.id = id;
        this.textureLocation = textureLocation;
        this.accentColor = accentColor;
    }

    public String getId() {
        return this.id;
    }

    public ResourceLocation getTextureLocation() {
        return this.textureLocation;
    }

    public ChatFormatting getAccentColor() {
        return this.accentColor;
    }

    public String getSetNameKey() {
        return "tooltip.companion_contract.armor.set." + this.id;
    }

    public String getIdentityRequirementKey() {
        return "tooltip.companion_contract.armor.identity." + this.id;
    }

    public String getTwoPieceBonusKey() {
        return "tooltip.companion_contract.armor.bonus." + this.id + ".2";
    }

    public String getFourPieceBonusKey() {
        return "tooltip.companion_contract.armor.bonus." + this.id + ".4";
    }
}
