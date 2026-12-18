package com.playermaid.compat.tlm;

import com.github.tartaricacid.touhoulittlemaid.api.ILittleMaid;
import com.github.tartaricacid.touhoulittlemaid.api.LittleMaidExtension;
import com.github.tartaricacid.touhoulittlemaid.api.bauble.IMaidBauble;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import com.playermaid.item.ModItems;

/**
 * Touhou Little Maid extension registering {@link ModItems#TEATIME_DIARY} as a valid maid bauble.
 */
@LittleMaidExtension
public class CompanionLittleMaidExtension implements ILittleMaid {

    @Override
    public void bindMaidBauble(BaubleManager manager) {
        manager.bind(ModItems.TEATIME_DIARY.get(), new IMaidBauble() {
        });
    }
}
