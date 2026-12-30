package com.playermaid.client.model;

import com.playermaid.PlayerMaidMod;
import com.playermaid.item.CompanionArmorSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Unified 3D humanoid armor model wrapping the 3 Blockbench-exported armor geometries
 * (Contract Master, Oath Maid, Water Mirror), supporting per-slot visibility toggling
 * for mix-and-match armor pieces and headband / cat-ear helmet variants.
 */
public class CompanionArmorModel extends HumanoidModel<LivingEntity> {

    public static final ModelLayerLocation CONTRACT_MASTER_LAYER = new ModelLayerLocation(
            new ResourceLocation(PlayerMaidMod.MODID, "contract_master_armor"), "main"
    );
    public static final ModelLayerLocation OATH_MAID_LAYER = new ModelLayerLocation(
            new ResourceLocation(PlayerMaidMod.MODID, "oath_maid_armor"), "main"
    );
    public static final ModelLayerLocation WATER_MIRROR_LAYER = new ModelLayerLocation(
            new ResourceLocation(PlayerMaidMod.MODID, "water_mirror_armor"), "main"
    );

    private static final Map<CompanionArmorSet, CompanionArmorModel> BAKED_MODELS =
            new EnumMap<>(CompanionArmorSet.class);

    private final ModelPart helmetPart;
    @Nullable
    private final ModelPart helmetCatPart;
    private final ModelPart chestPart;
    private final ModelPart legsWaistPart;
    private final ModelPart rightArmPart;
    private final ModelPart leftArmPart;
    private final ModelPart rightLegPart;
    private final ModelPart rightBootPart;
    private final ModelPart leftLegPart;
    private final ModelPart leftBootPart;

    public CompanionArmorModel(ModelPart root) {
        super(root);
        this.helmetPart = this.head.getChild("helmet_part");
        this.helmetCatPart = this.head.hasChild("helmet_cat_part") ? this.head.getChild("helmet_cat_part") : null;
        this.chestPart = this.body.getChild("chest_part");
        this.legsWaistPart = this.body.getChild("legs_waist_part");
        this.rightArmPart = this.rightArm.getChild("right_arm_part");
        this.leftArmPart = this.leftArm.getChild("left_arm_part");
        this.rightLegPart = this.rightLeg.getChild("right_leg_part");
        this.rightBootPart = this.rightLeg.getChild("right_boot_part");
        this.leftLegPart = this.leftLeg.getChild("left_leg_part");
        this.leftBootPart = this.leftLeg.getChild("left_boot_part");
    }

    public static CompanionArmorModel getBakedModel(CompanionArmorSet set) {
        return BAKED_MODELS.computeIfAbsent(set, s -> {
            ModelLayerLocation layer = switch (s) {
                case CONTRACT_MASTER -> CONTRACT_MASTER_LAYER;
                case OATH_MAID -> OATH_MAID_LAYER;
                case WATER_MIRROR -> WATER_MIRROR_LAYER;
            };
            ModelPart root = Minecraft.getInstance().getEntityModels().bakeLayer(layer);
            return new CompanionArmorModel(root);
        });
    }

    public static void clearCache() {
        BAKED_MODELS.clear();
    }

    public void configureForSlot(EquipmentSlot slot, boolean catEarVariant) {
        this.setAllVisible(false);
        this.hat.visible = false;

        this.helmetPart.visible = false;
        if (this.helmetCatPart != null) {
            this.helmetCatPart.visible = false;
        }
        this.chestPart.visible = false;
        this.legsWaistPart.visible = false;
        this.rightArmPart.visible = false;
        this.leftArmPart.visible = false;
        this.rightLegPart.visible = false;
        this.rightBootPart.visible = false;
        this.leftLegPart.visible = false;
        this.leftBootPart.visible = false;

        switch (slot) {
            case HEAD -> {
                this.head.visible = true;
                if (catEarVariant && this.helmetCatPart != null) {
                    this.helmetCatPart.visible = true;
                } else {
                    this.helmetPart.visible = true;
                }
            }
            case CHEST -> {
                this.body.visible = true;
                this.chestPart.visible = true;
                this.rightArm.visible = true;
                this.rightArmPart.visible = true;
                this.leftArm.visible = true;
                this.leftArmPart.visible = true;
            }
            case LEGS -> {
                this.body.visible = true;
                this.legsWaistPart.visible = true;
                this.rightLeg.visible = true;
                this.rightLegPart.visible = true;
                this.leftLeg.visible = true;
                this.leftLegPart.visible = true;
            }
            case FEET -> {
                this.rightLeg.visible = true;
                this.rightBootPart.visible = true;
                this.leftLeg.visible = true;
                this.leftBootPart.visible = true;
            }
            default -> {
            }
        }
    }

    // ==================== 1. CONTRACT MASTER ARMOR GEOMETRY (128x128) ====================

    public static LayerDefinition createContractMasterLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        // Required by HumanoidModel constructor
        partdefinition.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);

        PartDefinition head = partdefinition.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));
        PartDefinition helmet_part = head.addOrReplaceChild("helmet_part", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));

        helmet_part.addOrReplaceChild("beret_feather_r1",
                CubeListBuilder.create().texOffs(120, 17).addBox(-0.6F, -4.0F, -0.4F, 1.0F, 4.0F, 2.0F, new CubeDeformation(-0.24F)),
                PartPose.offsetAndRotation(4.8F, -8.8F, -1.2F, -0.5934F, -0.1745F, 0.2443F));

        helmet_part.addOrReplaceChild("beret_ribbon_pin_r1",
                CubeListBuilder.create()
                        .texOffs(112, 20).addBox(4.1F, -2.0F, -2.2F, 1.0F, 2.0F, 3.0F, new CubeDeformation(-0.18F))
                        .texOffs(0, 0).addBox(-0.9F, -3.3F, -0.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.18F))
                        .texOffs(48, 12).addBox(-4.4F, -2.6F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(-0.12F))
                        .texOffs(56, 0).addBox(-5.4F, -2.2F, -5.0F, 10.0F, 2.0F, 10.0F, new CubeDeformation(-0.05F))
                        .texOffs(88, 11).addBox(-4.0F, -0.6F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(0.35F)),
                PartPose.offsetAndRotation(0.0F, -7.8F, 0.0F, 0.0F, 0.0F, -0.1745F));

        PartDefinition body = partdefinition.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition chest_part = body.addOrReplaceChild("chest_part",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F, new CubeDeformation(0.44F))
                        .texOffs(16, 25).addBox(-1.5F, 0.2F, -2.92F, 3.0F, 4.0F, 1.0F, new CubeDeformation(-0.18F))
                        .texOffs(24, 27).addBox(-2.5F, 0.0F, -2.98F, 5.0F, 2.0F, 1.0F, new CubeDeformation(-0.28F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        chest_part.addOrReplaceChild("short_tail_right_r1",
                CubeListBuilder.create().texOffs(86, 0).addBox(-1.5F, -0.2F, -0.15F, 3.0F, 6.0F, 1.0F, new CubeDeformation(-0.14F)),
                PartPose.offsetAndRotation(-2.1F, 11.4F, 2.1F, 0.1658F, 0.0698F, 0.0698F));

        chest_part.addOrReplaceChild("short_tail_left_r1",
                CubeListBuilder.create().texOffs(56, 0).addBox(-1.5F, -0.2F, -0.15F, 3.0F, 6.0F, 1.0F, new CubeDeformation(-0.14F)),
                PartPose.offsetAndRotation(2.1F, 11.4F, 2.1F, 0.1658F, -0.0698F, -0.0698F));

        chest_part.addOrReplaceChild("capelet_back_asymmetric_r1",
                CubeListBuilder.create().texOffs(79, 20).addBox(-4.5F, -0.1F, -0.12F, 9.0F, 7.0F, 1.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(0.0F, -0.1F, 2.2F, 0.2094F, 0.0F, 0.0F));

        chest_part.addOrReplaceChild("capelet_front_left_r1",
                CubeListBuilder.create().texOffs(120, 11).addBox(-2.65F, -0.2F, -0.52F, 3.0F, 5.0F, 1.0F, new CubeDeformation(-0.14F)),
                PartPose.offsetAndRotation(4.3F, 0.0F, -2.2F, -0.0698F, -0.1047F, -0.0873F));

        chest_part.addOrReplaceChild("shirt_collar_left_r1",
                CubeListBuilder.create().texOffs(41, 24).addBox(-0.4F, -2.0F, -1.6F, 1.0F, 2.0F, 3.0F, new CubeDeformation(-0.05F)),
                PartPose.offsetAndRotation(3.1F, 0.2F, 0.0F, 0.0F, 0.0F, 0.1396F));

        chest_part.addOrReplaceChild("shirt_collar_right_r1",
                CubeListBuilder.create().texOffs(117, 23).addBox(-0.6F, -2.0F, -1.6F, 1.0F, 2.0F, 3.0F, new CubeDeformation(-0.05F)),
                PartPose.offsetAndRotation(-3.1F, 0.2F, 0.0F, 0.0F, 0.0F, -0.1396F));

        chest_part.addOrReplaceChild("shirt_collar_back_r1",
                CubeListBuilder.create().texOffs(99, 26).addBox(-3.0F, -2.0F, -0.35F, 6.0F, 2.0F, 1.0F, new CubeDeformation(-0.02F)),
                PartPose.offsetAndRotation(0.0F, 0.2F, 2.1F, 0.1745F, 0.0F, 0.0F));

        PartDefinition legs_waist_part = body.addOrReplaceChild("legs_waist_part",
                CubeListBuilder.create().texOffs(72, 12).addBox(-4.0F, -1.4F, -2.0F, 8.0F, 2.0F, 4.0F, new CubeDeformation(0.5F)),
                PartPose.offset(0.0F, 12.0F, 0.0F));

        legs_waist_part.addOrReplaceChild("pocket_watch_chain_left_r1",
                CubeListBuilder.create().texOffs(112, 11).addBox(-0.45F, -0.4F, -1.5F, 1.0F, 4.0F, 3.0F, new CubeDeformation(-0.26F)),
                PartPose.offsetAndRotation(4.4F, 0.2F, 0.0F, 0.0F, 0.0F, 0.0873F));

        PartDefinition right_arm = partdefinition.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
        right_arm.addOrReplaceChild("right_arm_part",
                CubeListBuilder.create()
                        .texOffs(24, 0).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(0.4F))
                        .texOffs(46, 21).addBox(-3.0F, 7.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.5F))
                        .texOffs(28, 22).addBox(-3.0F, 9.0F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.43F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition left_arm = partdefinition.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
        left_arm.addOrReplaceChild("left_arm_part",
                CubeListBuilder.create()
                        .texOffs(40, 0).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(0.4F))
                        .texOffs(62, 21).addBox(-1.0F, 7.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.5F))
                        .texOffs(0, 25).addBox(-1.0F, 9.0F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.43F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition right_leg = partdefinition.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
        right_leg.addOrReplaceChild("right_leg_part",
                CubeListBuilder.create().texOffs(96, 0).addBox(-2.0F, -0.4F, -2.0F, 4.0F, 7.0F, 4.0F, new CubeDeformation(0.4F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        right_leg.addOrReplaceChild("right_boot_part",
                CubeListBuilder.create()
                        .texOffs(0, 16).addBox(-2.0F, 6.6F, -2.0F, 4.0F, 5.0F, 4.0F, new CubeDeformation(0.44F))
                        .texOffs(32, 16).addBox(-2.0F, 11.0F, -2.45F, 4.0F, 1.0F, 5.0F, new CubeDeformation(0.35F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition left_leg = partdefinition.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
        left_leg.addOrReplaceChild("left_leg_part",
                CubeListBuilder.create().texOffs(112, 0).addBox(-2.0F, -0.4F, -2.0F, 4.0F, 7.0F, 4.0F, new CubeDeformation(0.4F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        left_leg.addOrReplaceChild("left_boot_part",
                CubeListBuilder.create()
                        .texOffs(16, 16).addBox(-2.0F, 6.6F, -2.0F, 4.0F, 5.0F, 4.0F, new CubeDeformation(0.44F))
                        .texOffs(99, 20).addBox(-2.0F, 11.0F, -2.45F, 4.0F, 1.0F, 5.0F, new CubeDeformation(0.35F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    // ==================== 2. OATH MAID ARMOR GEOMETRY (128x128) ====================

    public static LayerDefinition createOathMaidLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        // Required by HumanoidModel constructor
        partdefinition.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);

        PartDefinition head = partdefinition.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition helmet_part = head.addOrReplaceChild("helmet_part",
                CubeListBuilder.create().texOffs(26, 29).addBox(-4.5F, -8.8F, -2.0F, 9.0F, 1.0F, 2.0F, new CubeDeformation(0.05F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        helmet_part.addOrReplaceChild("headband_ribbon_left_r1",
                CubeListBuilder.create().texOffs(97, 17).addBox(-0.5F, -0.6F, -0.9F, 1.0F, 3.0F, 2.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(4.45F, -6.8F, -1.0F, -0.1396F, 0.0F, 0.2304F));

        helmet_part.addOrReplaceChild("headband_bow_left_r1",
                CubeListBuilder.create().texOffs(20, 18).addBox(-0.5F, -1.3F, -1.2F, 1.0F, 2.0F, 3.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(4.35F, -7.5F, -1.0F, 0.0F, 0.0F, 0.2094F));

        helmet_part.addOrReplaceChild("headband_ribbon_right_r1",
                CubeListBuilder.create().texOffs(122, 7).addBox(-0.5F, -0.6F, -0.9F, 1.0F, 3.0F, 2.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(-4.45F, -6.8F, -1.0F, -0.1396F, 0.0F, -0.2304F));

        helmet_part.addOrReplaceChild("headband_bow_right_r1",
                CubeListBuilder.create().texOffs(63, 0).addBox(-0.5F, -1.3F, -1.2F, 1.0F, 2.0F, 3.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(-4.35F, -7.5F, -1.0F, 0.0F, 0.0F, -0.2094F));

        helmet_part.addOrReplaceChild("headband_lace_left_r1",
                CubeListBuilder.create().texOffs(52, 0).addBox(-0.2F, -1.7F, -0.35F, 3.0F, 2.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(2.9F, -8.2F, -2.0F, 0.1745F, 0.2094F, 0.4189F));

        helmet_part.addOrReplaceChild("headband_lace_right_r1",
                CubeListBuilder.create().texOffs(36, 0).addBox(-2.8F, -1.7F, -0.35F, 3.0F, 2.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(-2.9F, -8.2F, -2.0F, 0.1745F, -0.2094F, -0.4189F));

        helmet_part.addOrReplaceChild("headband_lace_center_r1",
                CubeListBuilder.create().texOffs(46, 26).addBox(-3.0F, -2.9F, -0.35F, 6.0F, 3.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(0.0F, -8.2F, -2.0F, 0.2094F, 0.0F, 0.0F));

        PartDefinition helmet_cat_part = head.addOrReplaceChild("helmet_cat_part",
                CubeListBuilder.create().texOffs(52, 56).addBox(-4.5F, -8.8F, -1.5F, 9.0F, 1.0F, 2.0F, new CubeDeformation(-0.04F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        helmet_cat_part.addOrReplaceChild("cat_ear_bow_left_r1",
                CubeListBuilder.create().texOffs(44, 56).addBox(-1.6F, -1.5F, -0.45F, 3.0F, 3.0F, 1.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(3.7F, -8.3F, -1.8F, 0.1396F, -0.384F, 0.2793F));

        helmet_cat_part.addOrReplaceChild("cat_ear_fluff_left_r1",
                CubeListBuilder.create()
                        .texOffs(18, 56).addBox(-0.8F, -1.4F, -1.45F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.22F))
                        .texOffs(36, 56).addBox(-1.1F, -3.6F, -0.9F, 2.0F, 2.0F, 2.0F, new CubeDeformation(-0.1F))
                        .texOffs(10, 56).addBox(-1.6F, -1.9F, -1.0F, 3.0F, 2.0F, 2.0F, new CubeDeformation(-0.04F)),
                PartPose.offsetAndRotation(2.8F, -8.1F, -0.5F, 0.1222F, -0.1745F, 0.2618F));

        helmet_cat_part.addOrReplaceChild("cat_ear_tip_left_r1",
                CubeListBuilder.create().texOffs(90, 56).addBox(-1.4F, -4.1F, -0.4F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.1F)),
                PartPose.offsetAndRotation(2.8F, -8.1F, -0.5F, 0.2094F, -0.1745F, 0.3316F));

        helmet_cat_part.addOrReplaceChild("cat_ear_bow_right_r1",
                CubeListBuilder.create().texOffs(28, 56).addBox(-1.4F, -1.5F, -0.45F, 3.0F, 3.0F, 1.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(-3.7F, -8.3F, -1.8F, 0.1396F, 0.384F, -0.2793F));

        helmet_cat_part.addOrReplaceChild("cat_ear_fluff_right_r1",
                CubeListBuilder.create()
                        .texOffs(8, 56).addBox(-0.2F, -1.4F, -1.45F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.22F))
                        .texOffs(20, 56).addBox(-0.9F, -3.6F, -0.9F, 2.0F, 2.0F, 2.0F, new CubeDeformation(-0.1F))
                        .texOffs(0, 56).addBox(-1.4F, -1.9F, -1.0F, 3.0F, 2.0F, 2.0F, new CubeDeformation(-0.04F)),
                PartPose.offsetAndRotation(-2.8F, -8.1F, -0.5F, 0.1222F, 0.1745F, -0.2618F));

        helmet_cat_part.addOrReplaceChild("cat_ear_tip_right_r1",
                CubeListBuilder.create().texOffs(84, 56).addBox(-0.6F, -4.1F, -0.4F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.1F)),
                PartPose.offsetAndRotation(-2.8F, -8.1F, -0.5F, 0.2094F, 0.1745F, -0.3316F));

        helmet_cat_part.addOrReplaceChild("cat_center_lace_r1",
                CubeListBuilder.create().texOffs(74, 56).addBox(-2.0F, -2.0F, -0.4F, 4.0F, 2.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(0.0F, -8.2F, -1.5F, 0.1745F, 0.0F, 0.0F));

        PartDefinition body = partdefinition.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition chest_part = body.addOrReplaceChild("chest_part",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F, new CubeDeformation(0.45F))
                        .texOffs(0, 30).addBox(-3.0F, 0.0F, -2.95F, 6.0F, 2.0F, 1.0F, new CubeDeformation(-0.14F))
                        .texOffs(20, 0).addBox(-1.0F, 10.0F, 2.2F, 2.0F, 2.0F, 2.0F, new CubeDeformation(-0.05F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        chest_part.addOrReplaceChild("back_bow_tail_left_r1",
                CubeListBuilder.create().texOffs(118, 0).addBox(-0.8F, -0.2F, -0.1F, 2.0F, 8.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(1.2F, 11.8F, 2.9F, 0.2793F, -0.1396F, -0.2094F));

        chest_part.addOrReplaceChild("back_bow_tail_right_r1",
                CubeListBuilder.create().texOffs(112, 0).addBox(-1.2F, -0.2F, -0.1F, 2.0F, 8.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(-1.2F, 11.8F, 2.9F, 0.2793F, 0.1396F, 0.2094F));

        chest_part.addOrReplaceChild("back_bow_lower_left_r1",
                CubeListBuilder.create().texOffs(96, 28).addBox(-0.1F, -1.2F, -0.15F, 5.0F, 3.0F, 1.0F, new CubeDeformation(-0.02F)),
                PartPose.offsetAndRotation(0.8F, 11.6F, 3.0F, 0.2793F, -0.5236F, 0.2443F));

        chest_part.addOrReplaceChild("back_bow_lower_right_r1",
                CubeListBuilder.create().texOffs(84, 28).addBox(-4.9F, -1.2F, -0.15F, 5.0F, 3.0F, 1.0F, new CubeDeformation(-0.02F)),
                PartPose.offsetAndRotation(-0.8F, 11.6F, 3.0F, 0.2793F, 0.5236F, -0.2443F));

        chest_part.addOrReplaceChild("back_bow_upper_left_r1",
                CubeListBuilder.create().texOffs(72, 28).addBox(-0.3F, -2.0F, -0.15F, 5.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F)),
                PartPose.offsetAndRotation(0.8F, 10.8F, 2.8F, 0.2094F, -0.4189F, -0.2443F));

        chest_part.addOrReplaceChild("back_bow_upper_right_r1",
                CubeListBuilder.create().texOffs(60, 28).addBox(-4.7F, -2.0F, -0.15F, 5.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F)),
                PartPose.offsetAndRotation(-0.8F, 10.8F, 2.8F, 0.2094F, 0.4189F, 0.2443F));

        chest_part.addOrReplaceChild("chest_ribbon_brooch_r1",
                CubeListBuilder.create().texOffs(108, 28).addBox(-2.0F, -1.0F, -0.35F, 4.0F, 3.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(0.0F, 1.6F, -3.0F, -0.2793F, 0.0F, 0.0F));

        chest_part.addOrReplaceChild("apron_frill_left_r1",
                CubeListBuilder.create().texOffs(40, 24).addBox(-0.4F, 0.0F, -0.27F, 2.0F, 4.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offsetAndRotation(2.4F, 2.4F, -2.35F, -0.4712F, -0.1745F, 0.0524F));

        chest_part.addOrReplaceChild("apron_frill_right_r1",
                CubeListBuilder.create().texOffs(83, 23).addBox(-1.6F, 0.0F, -0.27F, 2.0F, 4.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offsetAndRotation(-2.4F, 2.4F, -2.35F, -0.4712F, 0.1745F, -0.0524F));

        chest_part.addOrReplaceChild("apron_bib_waist_r1",
                CubeListBuilder.create().texOffs(16, 24).addBox(-2.5F, 0.0F, -0.22F, 5.0F, 5.0F, 1.0F, new CubeDeformation(-0.14F)),
                PartPose.offsetAndRotation(0.0F, 6.4F, -2.9F, 0.0698F, 0.0F, 0.0F));

        chest_part.addOrReplaceChild("apron_bib_bust_r1",
                CubeListBuilder.create()
                        .texOffs(28, 24).addBox(-2.5F, 0.0F, -0.27F, 5.0F, 4.0F, 1.0F, new CubeDeformation(-0.12F))
                        .texOffs(79, 17).addBox(-3.5F, 0.0F, 0.0F, 7.0F, 4.0F, 2.0F, new CubeDeformation(0.1F)),
                PartPose.offsetAndRotation(0.0F, 2.4F, -2.35F, -0.4712F, 0.0F, 0.0F));

        PartDefinition legs_waist_part = body.addOrReplaceChild("legs_waist_part",
                CubeListBuilder.create().texOffs(104, 16).addBox(-4.0F, -1.4F, -2.0F, 8.0F, 2.0F, 4.0F, new CubeDeformation(0.58F)),
                PartPose.offset(0.0F, 12.0F, 0.0F));

        legs_waist_part.addOrReplaceChild("apron_front_skirt_r1",
                CubeListBuilder.create().texOffs(108, 9).addBox(-3.0F, -0.2F, -0.7F, 6.0F, 6.0F, 1.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(0.0F, 0.0F, -2.4F, -0.2793F, 0.0F, 0.0F));

        PartDefinition right_arm = partdefinition.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
        right_arm.addOrReplaceChild("right_arm_part",
                CubeListBuilder.create()
                        .texOffs(80, 0).addBox(-3.0F, -2.3F, -2.0F, 4.0F, 5.0F, 4.0F, new CubeDeformation(0.72F))
                        .texOffs(43, 18).addBox(-3.0F, 2.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.6F))
                        .texOffs(55, 20).addBox(-3.0F, 7.2F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.46F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition left_arm = partdefinition.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
        left_arm.addOrReplaceChild("left_arm_part",
                CubeListBuilder.create()
                        .texOffs(96, 0).addBox(-1.0F, -2.3F, -2.0F, 4.0F, 5.0F, 4.0F, new CubeDeformation(0.72F))
                        .texOffs(67, 22).addBox(-1.0F, 2.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.6F))
                        .texOffs(93, 22).addBox(-1.0F, 7.2F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.46F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition right_leg = partdefinition.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
        PartDefinition right_leg_part = right_leg.addOrReplaceChild("right_leg_part",
                CubeListBuilder.create().texOffs(24, 0).addBox(-2.0F, -0.4F, -2.0F, 4.0F, 7.0F, 4.0F, new CubeDeformation(0.38F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        right_leg_part.addOrReplaceChild("petticoat_side_right_r1",
                CubeListBuilder.create().texOffs(48, 11).addBox(-0.65F, 4.7F, -2.5F, 1.0F, 2.0F, 5.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(-2.1F, -0.2F, 0.0F, 0.0F, 0.0F, 0.3412F));

        right_leg_part.addOrReplaceChild("petticoat_back_right_r1",
                CubeListBuilder.create().texOffs(48, 30).addBox(-2.7F, 4.7F, -0.45F, 5.0F, 2.0F, 1.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, 2.1F, 0.3142F, 0.0F, 0.0F));

        right_leg_part.addOrReplaceChild("petticoat_front_right_r1",
                CubeListBuilder.create().texOffs(14, 30).addBox(-2.7F, 4.7F, -0.55F, 5.0F, 2.0F, 1.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, -2.1F, -0.3142F, 0.0F, 0.0F));

        right_leg_part.addOrReplaceChild("skirt_side_right_r1",
                CubeListBuilder.create().texOffs(56, 0).addBox(-0.65F, -0.2F, -2.5F, 1.0F, 6.0F, 5.0F, new CubeDeformation(-0.02F)),
                PartPose.offsetAndRotation(-2.1F, -0.2F, 0.0F, 0.0F, 0.0F, 0.2967F));

        right_leg_part.addOrReplaceChild("skirt_back_right_r1",
                CubeListBuilder.create().texOffs(36, 11).addBox(-2.6F, -0.2F, -0.4F, 5.0F, 6.0F, 1.0F, new CubeDeformation(-0.05F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, 2.1F, 0.2618F, 0.0F, 0.0F));

        right_leg_part.addOrReplaceChild("skirt_front_right_r1",
                CubeListBuilder.create().texOffs(24, 11).addBox(-2.6F, -0.2F, -0.6F, 5.0F, 6.0F, 1.0F, new CubeDeformation(-0.05F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, -2.1F, -0.2618F, 0.0F, 0.0F));

        right_leg.addOrReplaceChild("right_boot_part",
                CubeListBuilder.create()
                        .texOffs(109, 22).addBox(-2.0F, 6.2F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.46F))
                        .texOffs(76, 9).addBox(-2.0F, 7.6F, -2.0F, 4.0F, 4.0F, 4.0F, new CubeDeformation(0.5F))
                        .texOffs(7, 18).addBox(-2.0F, 11.0F, -2.55F, 4.0F, 1.0F, 5.0F, new CubeDeformation(0.4F))
                        .texOffs(75, 0).addBox(-1.5F, 8.9F, -2.85F, 3.0F, 1.0F, 1.0F, new CubeDeformation(-0.14F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition left_leg = partdefinition.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
        PartDefinition left_leg_part = left_leg.addOrReplaceChild("left_leg_part",
                CubeListBuilder.create().texOffs(40, 0).addBox(-2.0F, -0.4F, -2.0F, 4.0F, 7.0F, 4.0F, new CubeDeformation(0.38F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        left_leg_part.addOrReplaceChild("petticoat_side_left_r1",
                CubeListBuilder.create().texOffs(67, 13).addBox(-0.35F, 4.7F, -2.5F, 1.0F, 2.0F, 5.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(2.1F, -0.2F, 0.0F, 0.0F, 0.0F, -0.3412F));

        left_leg_part.addOrReplaceChild("petticoat_back_left_r1",
                CubeListBuilder.create().texOffs(37, 32).addBox(-2.7F, 4.7F, -0.45F, 5.0F, 2.0F, 1.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, 2.1F, 0.3142F, 0.0F, 0.0F));

        left_leg_part.addOrReplaceChild("petticoat_front_left_r1",
                CubeListBuilder.create().texOffs(25, 32).addBox(-2.7F, 4.7F, -0.55F, 5.0F, 2.0F, 1.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, -2.1F, -0.3142F, 0.0F, 0.0F));

        left_leg_part.addOrReplaceChild("skirt_side_left_r1",
                CubeListBuilder.create().texOffs(68, 0).addBox(-0.35F, -0.2F, -2.5F, 1.0F, 6.0F, 5.0F, new CubeDeformation(-0.02F)),
                PartPose.offsetAndRotation(2.1F, -0.2F, 0.0F, 0.0F, 0.0F, -0.2967F));

        left_leg_part.addOrReplaceChild("skirt_back_left_r1",
                CubeListBuilder.create().texOffs(0, 16).addBox(-2.6F, -0.2F, -0.4F, 5.0F, 6.0F, 1.0F, new CubeDeformation(-0.05F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, 2.1F, 0.2618F, 0.0F, 0.0F));

        left_leg_part.addOrReplaceChild("skirt_front_left_r1",
                CubeListBuilder.create().texOffs(60, 11).addBox(-2.6F, -0.2F, -0.6F, 5.0F, 6.0F, 1.0F, new CubeDeformation(-0.05F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, -2.1F, -0.2618F, 0.0F, 0.0F));

        left_leg.addOrReplaceChild("left_boot_part",
                CubeListBuilder.create()
                        .texOffs(0, 24).addBox(-2.0F, 6.2F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.46F))
                        .texOffs(92, 9).addBox(-2.0F, 7.6F, -2.0F, 4.0F, 4.0F, 4.0F, new CubeDeformation(0.5F))
                        .texOffs(25, 18).addBox(-2.0F, 11.0F, -2.55F, 4.0F, 1.0F, 5.0F, new CubeDeformation(0.4F))
                        .texOffs(92, 0).addBox(-1.5F, 8.9F, -2.85F, 3.0F, 1.0F, 1.0F, new CubeDeformation(-0.14F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    // ==================== 3. WATER MIRROR ARMOR GEOMETRY (128x128) ====================

    public static LayerDefinition createWaterMirrorLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();

        // Required by HumanoidModel constructor
        partdefinition.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);

        PartDefinition head = partdefinition.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition helmet_part = head.addOrReplaceChild("helmet_part",
                CubeListBuilder.create().texOffs(46, 60).addBox(-4.5F, -8.8F, -2.0F, 9.0F, 1.0F, 2.0F, new CubeDeformation(0.05F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        helmet_part.addOrReplaceChild("wm_headband_ribbon_left_r1",
                CubeListBuilder.create().texOffs(42, 56).addBox(-0.5F, -0.6F, -0.9F, 1.0F, 3.0F, 2.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(4.45F, -6.8F, -1.0F, -0.1396F, 0.0F, 0.2304F));

        helmet_part.addOrReplaceChild("wm_headband_bow_left_r1",
                CubeListBuilder.create().texOffs(28, 56).addBox(-0.5F, -1.3F, -1.2F, 1.0F, 2.0F, 3.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(4.35F, -7.5F, -1.0F, 0.0F, 0.0F, 0.2094F));

        helmet_part.addOrReplaceChild("wm_headband_ribbon_right_r1",
                CubeListBuilder.create().texOffs(36, 56).addBox(-0.5F, -0.6F, -0.9F, 1.0F, 3.0F, 2.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(-4.45F, -6.8F, -1.0F, -0.1396F, 0.0F, -0.2304F));

        helmet_part.addOrReplaceChild("wm_headband_bow_right_r1",
                CubeListBuilder.create().texOffs(20, 56).addBox(-0.5F, -1.3F, -1.2F, 1.0F, 2.0F, 3.0F, new CubeDeformation(-0.12F)),
                PartPose.offsetAndRotation(-4.35F, -7.5F, -1.0F, 0.0F, 0.0F, -0.2094F));

        helmet_part.addOrReplaceChild("wm_headband_crescent_gem_r1",
                CubeListBuilder.create().texOffs(62, 56).addBox(-2.0F, -3.0F, -0.72F, 4.0F, 3.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offsetAndRotation(0.0F, -8.4F, -2.2F, 0.1745F, 0.0F, 0.0F));

        helmet_part.addOrReplaceChild("wm_headband_lace_left_r1",
                CubeListBuilder.create().texOffs(115, 59).addBox(-0.2F, -1.7F, -0.35F, 3.0F, 2.0F, 1.0F, new CubeDeformation(-0.15F)),
                PartPose.offsetAndRotation(2.9F, -8.2F, -2.0F, 0.1745F, 0.2094F, 0.4189F));

        helmet_part.addOrReplaceChild("wm_headband_lace_right_r1",
                CubeListBuilder.create().texOffs(116, 56).addBox(-2.8F, -1.7F, -0.35F, 3.0F, 2.0F, 1.0F, new CubeDeformation(-0.15F)),
                PartPose.offsetAndRotation(-2.9F, -8.2F, -2.0F, 0.1745F, -0.2094F, -0.4189F));

        helmet_part.addOrReplaceChild("wm_headband_lace_center_r1",
                CubeListBuilder.create().texOffs(48, 56).addBox(-3.0F, -2.9F, -0.35F, 6.0F, 3.0F, 1.0F, new CubeDeformation(-0.15F)),
                PartPose.offsetAndRotation(0.0F, -8.2F, -2.0F, 0.2094F, 0.0F, 0.0F));

        PartDefinition helmet_cat_part = head.addOrReplaceChild("helmet_cat_part",
                CubeListBuilder.create().texOffs(0, 76).addBox(-4.5F, -8.8F, -1.5F, 9.0F, 1.0F, 2.0F, new CubeDeformation(-0.04F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        helmet_cat_part.addOrReplaceChild("cat_ear_bow_left_r1",
                CubeListBuilder.create().texOffs(84, 76).addBox(-1.6F, -1.5F, -0.45F, 3.0F, 3.0F, 1.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(3.7F, -8.3F, -1.8F, 0.1396F, -0.384F, 0.2793F));

        helmet_cat_part.addOrReplaceChild("cat_ear_fluff_left_r1",
                CubeListBuilder.create()
                        .texOffs(70, 76).addBox(-0.8F, -1.4F, -1.45F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.22F))
                        .texOffs(72, 76).addBox(-1.1F, -3.6F, -0.9F, 2.0F, 2.0F, 2.0F, new CubeDeformation(-0.1F))
                        .texOffs(62, 76).addBox(-1.6F, -1.9F, -1.0F, 3.0F, 2.0F, 2.0F, new CubeDeformation(-0.04F)),
                PartPose.offsetAndRotation(2.8F, -8.1F, -0.5F, 0.1222F, -0.1745F, 0.2618F));

        helmet_cat_part.addOrReplaceChild("cat_ear_tip_left_r1",
                CubeListBuilder.create().texOffs(78, 76).addBox(-1.4F, -4.1F, -0.4F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.1F)),
                PartPose.offsetAndRotation(2.8F, -8.1F, -0.5F, 0.2094F, -0.1745F, 0.3316F));

        helmet_cat_part.addOrReplaceChild("cat_ear_bow_right_r1",
                CubeListBuilder.create().texOffs(54, 76).addBox(-1.4F, -1.5F, -0.45F, 3.0F, 3.0F, 1.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(-3.7F, -8.3F, -1.8F, 0.1396F, 0.384F, -0.2793F));

        helmet_cat_part.addOrReplaceChild("cat_ear_fluff_right_r1",
                CubeListBuilder.create()
                        .texOffs(40, 76).addBox(-0.2F, -1.4F, -1.45F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.22F))
                        .texOffs(42, 76).addBox(-0.9F, -3.6F, -0.9F, 2.0F, 2.0F, 2.0F, new CubeDeformation(-0.1F))
                        .texOffs(32, 76).addBox(-1.4F, -1.9F, -1.0F, 3.0F, 2.0F, 2.0F, new CubeDeformation(-0.04F)),
                PartPose.offsetAndRotation(-2.8F, -8.1F, -0.5F, 0.1222F, 0.1745F, -0.2618F));

        helmet_cat_part.addOrReplaceChild("cat_ear_tip_right_r1",
                CubeListBuilder.create().texOffs(48, 76).addBox(-0.6F, -4.1F, -0.4F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.1F)),
                PartPose.offsetAndRotation(-2.8F, -8.1F, -0.5F, 0.2094F, 0.1745F, -0.3316F));

        helmet_cat_part.addOrReplaceChild("cat_center_lace_r1",
                CubeListBuilder.create().texOffs(22, 76).addBox(-2.0F, -2.0F, -0.4F, 4.0F, 2.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(0.0F, -8.2F, -1.5F, 0.1745F, 0.0F, 0.0F));

        PartDefinition body = partdefinition.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition chest_part = body.addOrReplaceChild("chest_part",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F, new CubeDeformation(0.44F))
                        .texOffs(76, 12).addBox(-2.0F, 9.8F, 2.25F, 4.0F, 2.0F, 1.0F, new CubeDeformation(-0.08F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        chest_part.addOrReplaceChild("back_silk_streamer_left_r1",
                CubeListBuilder.create().texOffs(86, 0).addBox(-0.7F, -0.2F, -0.05F, 2.0F, 11.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offsetAndRotation(1.2F, 11.4F, 2.6F, 0.2618F, -0.1396F, -0.192F));

        chest_part.addOrReplaceChild("back_silk_streamer_right_r1",
                CubeListBuilder.create().texOffs(80, 0).addBox(-1.3F, -0.2F, -0.05F, 2.0F, 11.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offsetAndRotation(-1.2F, 11.4F, 2.6F, 0.2618F, 0.1396F, 0.192F));

        chest_part.addOrReplaceChild("back_mirror_wing_left_r1",
                CubeListBuilder.create().texOffs(0, 22).addBox(-0.2F, -3.0F, -0.05F, 5.0F, 4.0F, 1.0F, new CubeDeformation(-0.24F)),
                PartPose.offsetAndRotation(1.4F, 11.0F, 2.6F, 0.2443F, -0.4887F, -0.2443F));

        chest_part.addOrReplaceChild("back_mirror_wing_right_r1",
                CubeListBuilder.create().texOffs(32, 20).addBox(-4.8F, -3.0F, -0.05F, 5.0F, 4.0F, 1.0F, new CubeDeformation(-0.24F)),
                PartPose.offsetAndRotation(-1.4F, 11.0F, 2.6F, 0.2443F, 0.4887F, 0.2443F));

        chest_part.addOrReplaceChild("chest_mirror_brooch_r1",
                CubeListBuilder.create().texOffs(12, 25).addBox(-1.5F, -1.2F, -0.38F, 3.0F, 4.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offsetAndRotation(0.0F, 1.6F, -2.9F, -0.384F, 0.0F, 0.0F));

        chest_part.addOrReplaceChild("v_collar_back_r1",
                CubeListBuilder.create().texOffs(36, 25).addBox(-3.5F, -0.1F, -0.15F, 7.0F, 3.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(0.0F, 0.0F, 2.2F, 0.1396F, 0.0F, 0.0F));

        chest_part.addOrReplaceChild("v_collar_left_r1",
                CubeListBuilder.create().texOffs(120, 21).addBox(-2.2F, -0.2F, -0.55F, 3.0F, 4.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(2.8F, 0.0F, -2.4F, -0.2793F, -0.1047F, -0.384F));

        chest_part.addOrReplaceChild("v_collar_right_r1",
                CubeListBuilder.create().texOffs(120, 16).addBox(-0.8F, -0.2F, -0.55F, 3.0F, 4.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offsetAndRotation(-2.8F, 0.0F, -2.4F, -0.2793F, 0.1047F, 0.384F));

        chest_part.addOrReplaceChild("gown_bust_r1",
                CubeListBuilder.create().texOffs(46, 19).addBox(-3.5F, 0.0F, 0.0F, 7.0F, 4.0F, 2.0F, new CubeDeformation(0.1F)),
                PartPose.offsetAndRotation(0.0F, 2.4F, -2.35F, -0.4712F, 0.0F, 0.0F));

        body.addOrReplaceChild("legs_waist_part",
                CubeListBuilder.create()
                        .texOffs(0, 16).addBox(-4.0F, -1.4F, -2.0F, 8.0F, 2.0F, 4.0F, new CubeDeformation(0.54F))
                        .texOffs(104, 0).addBox(-1.0F, -1.4F, -2.85F, 2.0F, 2.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offset(0.0F, 12.0F, 0.0F));

        PartDefinition right_arm = partdefinition.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
        right_arm.addOrReplaceChild("right_arm_part",
                CubeListBuilder.create()
                        .texOffs(24, 0).addBox(-3.0F, -2.2F, -2.0F, 4.0F, 8.0F, 4.0F, new CubeDeformation(0.42F))
                        .texOffs(48, 12).addBox(-3.0F, 5.0F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.64F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition left_arm = partdefinition.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
        left_arm.addOrReplaceChild("left_arm_part",
                CubeListBuilder.create()
                        .texOffs(40, 0).addBox(-1.0F, -2.2F, -2.0F, 4.0F, 8.0F, 4.0F, new CubeDeformation(0.42F))
                        .texOffs(64, 12).addBox(-1.0F, 5.0F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.64F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition right_leg = partdefinition.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
        PartDefinition right_leg_part = right_leg.addOrReplaceChild("right_leg_part",
                CubeListBuilder.create().texOffs(92, 0).addBox(-2.0F, -0.4F, -2.0F, 4.0F, 7.0F, 4.0F, new CubeDeformation(0.36F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        right_leg_part.addOrReplaceChild("back_indigo_skirt_right_r1",
                CubeListBuilder.create().texOffs(24, 12).addBox(-2.65F, -0.1F, -0.35F, 5.0F, 7.0F, 1.0F, new CubeDeformation(-0.04F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, 2.1F, 0.2793F, 0.0F, 0.0F));

        right_leg_part.addOrReplaceChild("side_indigo_skirt_right_r1",
                CubeListBuilder.create().texOffs(56, 0).addBox(-0.65F, -0.3F, -2.5F, 1.0F, 7.0F, 5.0F, new CubeDeformation(-0.02F)),
                PartPose.offsetAndRotation(-2.1F, -0.2F, 0.0F, 0.0F, 0.0F, 0.2793F));

        right_leg_part.addOrReplaceChild("front_white_pleats_right_r1",
                CubeListBuilder.create().texOffs(64, 20).addBox(-2.65F, 0.0F, -0.55F, 5.0F, 5.0F, 1.0F, new CubeDeformation(-0.06F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, -2.1F, -0.2443F, 0.0F, 0.0F));

        right_leg.addOrReplaceChild("right_boot_part",
                CubeListBuilder.create()
                        .texOffs(88, 11).addBox(-2.0F, 6.6F, -2.0F, 4.0F, 5.0F, 4.0F, new CubeDeformation(0.44F))
                        .texOffs(104, 20).addBox(-2.0F, 6.5F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.56F))
                        .texOffs(75, 15).addBox(-2.0F, 11.0F, -2.45F, 4.0F, 1.0F, 5.0F, new CubeDeformation(0.36F))
                        .texOffs(36, 0).addBox(-2.75F, 7.2F, -1.0F, 1.0F, 2.0F, 2.0F, new CubeDeformation(-0.24F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        PartDefinition left_leg = partdefinition.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
        PartDefinition left_leg_part = left_leg.addOrReplaceChild("left_leg_part",
                CubeListBuilder.create().texOffs(108, 0).addBox(-2.0F, -0.4F, -2.0F, 4.0F, 7.0F, 4.0F, new CubeDeformation(0.36F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        left_leg_part.addOrReplaceChild("back_indigo_skirt_left_r1",
                CubeListBuilder.create().texOffs(36, 12).addBox(-2.65F, -0.1F, -0.35F, 5.0F, 7.0F, 1.0F, new CubeDeformation(-0.04F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, 2.1F, 0.2793F, 0.0F, 0.0F));

        left_leg_part.addOrReplaceChild("side_indigo_skirt_left_r1",
                CubeListBuilder.create().texOffs(68, 0).addBox(-0.35F, -0.3F, -2.5F, 1.0F, 7.0F, 5.0F, new CubeDeformation(-0.02F)),
                PartPose.offsetAndRotation(2.1F, -0.2F, 0.0F, 0.0F, 0.0F, -0.2793F));

        left_leg_part.addOrReplaceChild("front_white_pleats_left_r1",
                CubeListBuilder.create().texOffs(92, 20).addBox(-2.65F, 0.0F, -0.55F, 5.0F, 5.0F, 1.0F, new CubeDeformation(-0.06F)),
                PartPose.offsetAndRotation(0.0F, -0.2F, -2.1F, -0.2443F, 0.0F, 0.0F));

        left_leg.addOrReplaceChild("left_boot_part",
                CubeListBuilder.create()
                        .texOffs(104, 11).addBox(-2.0F, 6.6F, -2.0F, 4.0F, 5.0F, 4.0F, new CubeDeformation(0.44F))
                        .texOffs(76, 21).addBox(-2.0F, 6.5F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.56F))
                        .texOffs(19, 20).addBox(-2.0F, 11.0F, -2.45F, 4.0F, 1.0F, 5.0F, new CubeDeformation(0.36F))
                        .texOffs(52, 0).addBox(1.75F, 7.2F, -1.0F, 1.0F, 2.0F, 2.0F, new CubeDeformation(-0.24F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));

        return LayerDefinition.create(meshdefinition, 128, 128);
    }
}
