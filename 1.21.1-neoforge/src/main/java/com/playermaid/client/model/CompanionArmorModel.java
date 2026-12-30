package com.playermaid.client.model;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Native {@link HumanoidModel} wrapper for Companion Contract's Blockbench 3D armor sets.
 * Controls visibility of fine-grained child parts per {@link EquipmentSlot} so pieces can be
 * mixed and matched freely without overlapping or clipping across slots.
 */
public class CompanionArmorModel extends HumanoidModel<LivingEntity> {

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

    public CompanionArmorModel(ModelPart root, boolean hasCatEarPart) {
        super(root);
        this.helmetPart = this.head.getChild("helmet_part");
        this.helmetCatPart = hasCatEarPart ? this.head.getChild("helmet_cat_part") : null;
        this.chestPart = this.body.getChild("chest_part");
        this.legsWaistPart = this.body.getChild("legs_waist_part");
        this.rightArmPart = this.rightArm.getChild("right_arm_part");
        this.leftArmPart = this.leftArm.getChild("left_arm_part");
        this.rightLegPart = this.rightLeg.getChild("right_leg_part");
        this.rightBootPart = this.rightLeg.getChild("right_boot_part");
        this.leftLegPart = this.leftLeg.getChild("left_leg_part");
        this.leftBootPart = this.leftLeg.getChild("left_boot_part");
    }

    public void configureForSlot(EquipmentSlot slot, boolean catEarVariant) {
        this.hat.visible = false;
        this.helmetPart.visible = (slot == EquipmentSlot.HEAD && !catEarVariant);
        if (this.helmetCatPart != null) {
            this.helmetCatPart.visible = (slot == EquipmentSlot.HEAD && catEarVariant);
        }
        this.chestPart.visible = (slot == EquipmentSlot.CHEST);
        this.legsWaistPart.visible = (slot == EquipmentSlot.LEGS);
        this.rightArmPart.visible = (slot == EquipmentSlot.CHEST);
        this.leftArmPart.visible = (slot == EquipmentSlot.CHEST);
        this.rightLegPart.visible = (slot == EquipmentSlot.LEGS);
        this.leftLegPart.visible = (slot == EquipmentSlot.LEGS);
        this.rightBootPart.visible = (slot == EquipmentSlot.FEET);
        this.leftBootPart.visible = (slot == EquipmentSlot.FEET);
    }
}
