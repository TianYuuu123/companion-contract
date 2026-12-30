package com.playermaid.item;

import com.playermaid.PlayerMaidMod;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Netherite-tier armor materials for the 3 Companion Contract bespoke armor sets (1.20.1 Forge).
 */
public enum ModArmorMaterials implements ArmorMaterial {

    CONTRACT_MASTER(
            PlayerMaidMod.MODID + ":contract_master",
            37,
            new int[]{3, 6, 8, 3}, // boots, leggings, chestplate, helmet (total 20)
            16,
            SoundEvents.ARMOR_EQUIP_NETHERITE,
            3.0F,
            0.1F,
            () -> Ingredient.of(Items.NETHERITE_INGOT)
    ),
    OATH_MAID(
            PlayerMaidMod.MODID + ":oath_maid",
            37,
            new int[]{3, 6, 8, 3}, // boots, leggings, chestplate, helmet (total 20)
            18,
            SoundEvents.ARMOR_EQUIP_NETHERITE,
            3.0F,
            0.1F,
            () -> Ingredient.of(Items.NETHERITE_INGOT)
    ),
    WATER_MIRROR(
            PlayerMaidMod.MODID + ":water_mirror",
            37,
            new int[]{4, 7, 9, 4}, // boots, leggings, chestplate, helmet (total 24, +4 over netherite)
            18,
            SoundEvents.ARMOR_EQUIP_NETHERITE,
            3.0F,
            0.1F,
            () -> Ingredient.of(Items.NETHERITE_INGOT)
    );

    private static final Map<ArmorItem.Type, Integer> DURABILITY_PER_SLOT = createSlotMap(13, 15, 16, 11);

    private final String name;
    private final int durabilityMultiplier;
    private final Map<ArmorItem.Type, Integer> defenseForType;
    private final int enchantmentValue;
    private final SoundEvent equipSound;
    private final float toughness;
    private final float knockbackResistance;
    private final Supplier<Ingredient> repairIngredient;

    ModArmorMaterials(
            String name,
            int durabilityMultiplier,
            int[] defenseBySlot,
            int enchantmentValue,
            SoundEvent equipSound,
            float toughness,
            float knockbackResistance,
            Supplier<Ingredient> repairIngredient
    ) {
        this.name = name;
        this.durabilityMultiplier = durabilityMultiplier;
        this.defenseForType = createSlotMap(defenseBySlot[0], defenseBySlot[1], defenseBySlot[2], defenseBySlot[3]);
        this.enchantmentValue = enchantmentValue;
        this.equipSound = equipSound;
        this.toughness = toughness;
        this.knockbackResistance = knockbackResistance;
        this.repairIngredient = repairIngredient;
    }

    private static Map<ArmorItem.Type, Integer> createSlotMap(int boots, int leggings, int chestplate, int helmet) {
        EnumMap<ArmorItem.Type, Integer> map = new EnumMap<>(ArmorItem.Type.class);
        map.put(ArmorItem.Type.BOOTS, boots);
        map.put(ArmorItem.Type.LEGGINGS, leggings);
        map.put(ArmorItem.Type.CHESTPLATE, chestplate);
        map.put(ArmorItem.Type.HELMET, helmet);
        return map;
    }

    @Override
    public int getDurabilityForType(ArmorItem.Type type) {
        return DURABILITY_PER_SLOT.getOrDefault(type, 11) * this.durabilityMultiplier;
    }

    @Override
    public int getDefenseForType(ArmorItem.Type type) {
        return this.defenseForType.getOrDefault(type, 0);
    }

    @Override
    public int getEnchantmentValue() {
        return this.enchantmentValue;
    }

    @Override
    public SoundEvent getEquipSound() {
        return this.equipSound;
    }

    @Override
    public Ingredient getRepairIngredient() {
        return this.repairIngredient.get();
    }

    @Override
    public String getName() {
        return this.name;
    }

    @Override
    public float getToughness() {
        return this.toughness;
    }

    @Override
    public float getKnockbackResistance() {
        return this.knockbackResistance;
    }
}
