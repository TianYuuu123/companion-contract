package com.playermaid.item;

import com.playermaid.PlayerMaidMod;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PlayerMaidMod.MODID);

    public static final DeferredItem<ForcedContractItem> FORCED_CONTRACT = ITEMS.register(
            "forced_contract",
            () -> new ForcedContractItem(new Item.Properties().stacksTo(16).rarity(Rarity.RARE))
    );

    public static final DeferredItem<ReleaseContractItem> RELEASE_CONTRACT = ITEMS.register(
            "release_contract",
            () -> new ReleaseContractItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<MaidRosterItem> MAID_ROSTER = ITEMS.register(
            "maid_roster",
            () -> new MaidRosterItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<TeatimeDiaryItem> TEATIME_DIARY = ITEMS.register(
            "teatime_diary",
            () -> new TeatimeDiaryItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON))
    );

    private ModItems() {
    }
}
