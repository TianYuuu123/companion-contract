package com.playermaid.item;

import com.playermaid.PlayerMaidMod;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, PlayerMaidMod.MODID);

    public static final RegistryObject<ForcedContractItem> FORCED_CONTRACT = ITEMS.register(
            "forced_contract",
            () -> new ForcedContractItem(new Item.Properties().stacksTo(16).rarity(Rarity.RARE))
    );

    public static final RegistryObject<ReleaseContractItem> RELEASE_CONTRACT = ITEMS.register(
            "release_contract",
            () -> new ReleaseContractItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<MaidRosterItem> MAID_ROSTER = ITEMS.register(
            "maid_roster",
            () -> new MaidRosterItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<TeatimeDiaryItem> TEATIME_DIARY = ITEMS.register(
            "teatime_diary",
            () -> new TeatimeDiaryItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON))
    );

    public static final RegistryObject<StarWishEmaItem> STAR_WISH_EMA = ITEMS.register(
            "star_wish_ema",
            () -> new StarWishEmaItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON))
    );

    // ==================== Master Set (4 pieces) ====================

    public static final RegistryObject<CompanionArmorItem> CONTRACT_MASTER_HELMET = ITEMS.register(
            "contract_master_helmet",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.CONTRACT_MASTER, ArmorItem.Type.HELMET, CompanionArmorSet.CONTRACT_MASTER, false
            )
    );

    public static final RegistryObject<CompanionArmorItem> CONTRACT_MASTER_CHESTPLATE = ITEMS.register(
            "contract_master_chestplate",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.CONTRACT_MASTER, ArmorItem.Type.CHESTPLATE, CompanionArmorSet.CONTRACT_MASTER, false
            )
    );

    public static final RegistryObject<CompanionArmorItem> CONTRACT_MASTER_LEGGINGS = ITEMS.register(
            "contract_master_leggings",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.CONTRACT_MASTER, ArmorItem.Type.LEGGINGS, CompanionArmorSet.CONTRACT_MASTER, false
            )
    );

    public static final RegistryObject<CompanionArmorItem> CONTRACT_MASTER_BOOTS = ITEMS.register(
            "contract_master_boots",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.CONTRACT_MASTER, ArmorItem.Type.BOOTS, CompanionArmorSet.CONTRACT_MASTER, false
            )
    );

    // ==================== Oath Maid Set (5 pieces: headband + cat-ear helmet) ====================

    public static final RegistryObject<CompanionArmorItem> OATH_MAID_HELMET = ITEMS.register(
            "oath_maid_helmet",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.OATH_MAID, ArmorItem.Type.HELMET, CompanionArmorSet.OATH_MAID, false
            )
    );

    public static final RegistryObject<CompanionArmorItem> OATH_MAID_CAT_HELMET = ITEMS.register(
            "oath_maid_cat_helmet",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.OATH_MAID, ArmorItem.Type.HELMET, CompanionArmorSet.OATH_MAID, true
            )
    );

    public static final RegistryObject<CompanionArmorItem> OATH_MAID_CHESTPLATE = ITEMS.register(
            "oath_maid_chestplate",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.OATH_MAID, ArmorItem.Type.CHESTPLATE, CompanionArmorSet.OATH_MAID, false
            )
    );

    public static final RegistryObject<CompanionArmorItem> OATH_MAID_LEGGINGS = ITEMS.register(
            "oath_maid_leggings",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.OATH_MAID, ArmorItem.Type.LEGGINGS, CompanionArmorSet.OATH_MAID, false
            )
    );

    public static final RegistryObject<CompanionArmorItem> OATH_MAID_BOOTS = ITEMS.register(
            "oath_maid_boots",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.OATH_MAID, ArmorItem.Type.BOOTS, CompanionArmorSet.OATH_MAID, false
            )
    );

    // ==================== Water Mirror Self-Contract Set (5 pieces: headband + cat-ear helmet) ====================

    public static final RegistryObject<CompanionArmorItem> WATER_MIRROR_HELMET = ITEMS.register(
            "water_mirror_helmet",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.WATER_MIRROR, ArmorItem.Type.HELMET, CompanionArmorSet.WATER_MIRROR, false
            )
    );

    public static final RegistryObject<CompanionArmorItem> WATER_MIRROR_CAT_HELMET = ITEMS.register(
            "water_mirror_cat_helmet",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.WATER_MIRROR, ArmorItem.Type.HELMET, CompanionArmorSet.WATER_MIRROR, true
            )
    );

    public static final RegistryObject<CompanionArmorItem> WATER_MIRROR_CHESTPLATE = ITEMS.register(
            "water_mirror_chestplate",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.WATER_MIRROR, ArmorItem.Type.CHESTPLATE, CompanionArmorSet.WATER_MIRROR, false
            )
    );

    public static final RegistryObject<CompanionArmorItem> WATER_MIRROR_LEGGINGS = ITEMS.register(
            "water_mirror_leggings",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.WATER_MIRROR, ArmorItem.Type.LEGGINGS, CompanionArmorSet.WATER_MIRROR, false
            )
    );

    public static final RegistryObject<CompanionArmorItem> WATER_MIRROR_BOOTS = ITEMS.register(
            "water_mirror_boots",
            () -> new CompanionArmorItem(
                    ModArmorMaterials.WATER_MIRROR, ArmorItem.Type.BOOTS, CompanionArmorSet.WATER_MIRROR, false
            )
    );

    private ModItems() {
    }
}
