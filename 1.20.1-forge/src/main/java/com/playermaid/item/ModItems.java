package com.playermaid.item;

import com.playermaid.PlayerMaidMod;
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

    private ModItems() {
    }
}
