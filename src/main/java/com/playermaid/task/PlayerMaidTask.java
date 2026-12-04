package com.playermaid.task;

import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.mojang.serialization.Codec;
import com.playermaid.compat.tacz.TaCZCompat;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Supplier;

/**
 * Complete task system for contracted player maids (strictly ordered; includes optional TaCZ gun task).
 */
public enum PlayerMaidTask implements StringRepresentable {
    // Idle (1)
    IDLE("idle", () -> Items.FEATHER),

    // Combat (6, including optional TaCZ gun task)
    ATTACK("attack", () -> Items.DIAMOND_SWORD),
    BOW_ATTACK("bow_attack", () -> Items.BOW),
    CROSSBOW_ATTACK("crossbow_attack", () -> Items.CROSSBOW),
    DANMAKU_ATTACK("danmaku_attack", () -> InitItems.HAKUREI_GOHEI.get()),
    TRIDENT_ATTACK("trident_attack", () -> Items.TRIDENT),
    GUN_ATTACK("gun_attack", () -> InitItems.TACZ_GUN_ICON.get()),

    // Farming & Gathering (7)
    FARM("farm", () -> Items.IRON_HOE),
    SUGAR_CANE("sugar_cane", () -> Items.SUGAR_CANE),
    MELON("melon", () -> Items.MELON_SLICE),
    COCOA("cocoa", () -> Items.COCOA_BEANS),
    HONEY("honey", () -> Items.HONEY_BOTTLE),
    GRASS("grass", () -> Items.SHORT_GRASS),
    SNOW("snow", () -> Items.SNOWBALL),

    // Support & Interaction (8)
    FEED("feed", () -> Items.COOKED_BEEF),
    SHEARS("shears", () -> Items.SHEARS),
    MILK("milk", () -> Items.MILK_BUCKET),
    TORCH("torch", () -> Items.TORCH),
    BREED("breed", () -> Items.WHEAT),
    FISHING("fishing", () -> Items.FISHING_ROD),
    EXTINGUISHING("extinguishing", () -> InitItems.EXTINGUISHER.get()),
    BOARD_GAMES("board_games", () -> InitItems.GOMOKU.get());

    public static final Codec<PlayerMaidTask> CODEC = StringRepresentable.fromEnum(PlayerMaidTask::values);

    public static final StreamCodec<ByteBuf, PlayerMaidTask> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(PlayerMaidTask::byOrdinal, Enum::ordinal);

    private final String serializedName;
    private final Supplier<Item> iconSupplier;

    PlayerMaidTask(String serializedName, Supplier<Item> iconSupplier) {
        this.serializedName = serializedName;
        this.iconSupplier = iconSupplier;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    public String getTranslationKey() {
        return "task.companion_contract." + this.serializedName;
    }

    public ItemStack getIcon() {
        return new ItemStack(this.iconSupplier.get());
    }

    public boolean isAvailable() {
        return this != GUN_ATTACK || TaCZCompat.isLoaded();
    }

    public static PlayerMaidTask byOrdinal(int ordinal) {
        PlayerMaidTask[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            return IDLE;
        }
        return values[ordinal];
    }

    public static PlayerMaidTask byName(String name) {
        if (name == null) {
            return IDLE;
        }
        for (PlayerMaidTask task : values()) {
            if (task.serializedName.equals(name)) {
                return task;
            }
        }
        return IDLE;
    }
}
