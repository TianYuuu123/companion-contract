package com.playermaid.menu;

import com.playermaid.compat.maidspell.MaidSpellCompat;
import com.playermaid.favorability.FavorabilityManager;
import com.playermaid.relation.MaidRelationManager;
import com.playermaid.task.PlayerMaidTask;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

/**
 * Shared base menu for player-maid screens (main inventory and bauble tabs),
 * handling live maid stats synchronization, remote Ender Pocket access, master inventory slots,
 * and validity checks.
 */
public abstract class AbstractPlayerMaidMenu extends AbstractContainerMenu {

    public static final double MAX_INTERACT_DISTANCE = 8.0D;
    public static final double MAX_INTERACT_DISTANCE_SQR = MAX_INTERACT_DISTANCE * MAX_INTERACT_DISTANCE;

    private static final int DATA_HEALTH_X10 = 0;
    private static final int DATA_MAX_HEALTH_X10 = 1;
    private static final int DATA_FOOD_LEVEL = 2;
    private static final int DATA_ARMOR_VALUE = 3;
    private static final int DATA_TASK_ORDINAL = 4;
    private static final int DATA_FAVORABILITY = 5;
    private static final int DATA_COUNT = 6;

    public record ExtraMenuData(int entityId, String maidName, String masterName, boolean selfContract) {
    }

    @Nullable
    protected final Player maidPlayer;
    protected final int maidEntityId;
    private final String fallbackMaidName;
    private final String fallbackMasterName;
    private final boolean fallbackSelfContract;
    private final ContainerData syncedStats;

    protected AbstractPlayerMaidMenu(MenuType<?> menuType, int containerId, @Nullable Player maidPlayer) {
        this(
                menuType,
                containerId,
                maidPlayer,
                maidPlayer != null ? maidPlayer.getId() : -1,
                maidPlayer != null ? maidPlayer.getGameProfile().getName() : "-",
                maidPlayer != null ? MaidRelationManager.getRelation(maidPlayer).masterName() : "-",
                maidPlayer != null && MaidRelationManager.isSelfContract(maidPlayer)
        );
    }

    protected AbstractPlayerMaidMenu(
            MenuType<?> menuType,
            int containerId,
            @Nullable Player maidPlayer,
            ExtraMenuData extra
    ) {
        this(menuType, containerId, maidPlayer, extra.entityId(), extra.maidName(), extra.masterName(), extra.selfContract());
    }

    private AbstractPlayerMaidMenu(
            MenuType<?> menuType,
            int containerId,
            @Nullable Player maidPlayer,
            int maidEntityId,
            String fallbackMaidName,
            String fallbackMasterName,
            boolean fallbackSelfContract
    ) {
        super(menuType, containerId);
        this.maidPlayer = maidPlayer;
        this.maidEntityId = maidEntityId;
        this.fallbackMaidName = (fallbackMaidName == null || fallbackMaidName.isEmpty()) ? "-" : fallbackMaidName;
        this.fallbackMasterName = (fallbackMasterName == null || fallbackMasterName.isEmpty()) ? "-" : fallbackMasterName;
        this.fallbackSelfContract = fallbackSelfContract;

        if (maidPlayer != null && !maidPlayer.level().isClientSide()) {
            this.syncedStats = new ContainerData() {
                @Override
                public int get(int index) {
                    return switch (index) {
                        case DATA_HEALTH_X10 -> Math.round(maidPlayer.getHealth() * 10.0F);
                        case DATA_MAX_HEALTH_X10 -> Math.round(maidPlayer.getMaxHealth() * 10.0F);
                        case DATA_FOOD_LEVEL -> maidPlayer.getFoodData().getFoodLevel();
                        case DATA_ARMOR_VALUE -> maidPlayer.getArmorValue();
                        case DATA_TASK_ORDINAL -> MaidRelationManager.getRelation(maidPlayer).task().ordinal();
                        case DATA_FAVORABILITY -> MaidRelationManager.getRelation(maidPlayer).favorability();
                        default -> 0;
                    };
                }

                @Override
                public void set(int index, int value) {
                    // Server authoritative; read directly from maidPlayer
                }

                @Override
                public int getCount() {
                    return DATA_COUNT;
                }
            };
        } else {
            this.syncedStats = new SimpleContainerData(DATA_COUNT);
            if (maidPlayer != null) {
                this.syncedStats.set(DATA_HEALTH_X10, Math.round(maidPlayer.getHealth() * 10.0F));
                this.syncedStats.set(DATA_MAX_HEALTH_X10, Math.round(maidPlayer.getMaxHealth() * 10.0F));
                this.syncedStats.set(DATA_FOOD_LEVEL, maidPlayer.getFoodData().getFoodLevel());
                this.syncedStats.set(DATA_ARMOR_VALUE, maidPlayer.getArmorValue());
                this.syncedStats.set(DATA_TASK_ORDINAL, MaidRelationManager.getRelation(maidPlayer).task().ordinal());
                this.syncedStats.set(DATA_FAVORABILITY, MaidRelationManager.getRelation(maidPlayer).favorability());
            }
        }
        this.addDataSlots(this.syncedStats);
    }

    public static void writeExtraData(RegistryFriendlyByteBuf buf, Player maid) {
        buf.writeVarInt(maid.getId());
        buf.writeUtf(maid.getGameProfile().getName());
        buf.writeUtf(MaidRelationManager.getRelation(maid).masterName());
        buf.writeBoolean(MaidRelationManager.isSelfContract(maid));
    }

    protected static ExtraMenuData readExtraData(RegistryFriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        String maidName = buf.readUtf();
        String masterName = buf.readUtf();
        boolean selfContract = buf.readBoolean();
        return new ExtraMenuData(entityId, maidName, masterName, selfContract);
    }

    @Nullable
    protected static Player resolveMaid(Player viewer, int entityId) {
        Entity entity = viewer.level().getEntity(entityId);
        return entity instanceof Player player ? player : null;
    }

    protected void addMasterInventorySlots(Inventory masterInventory) {
        // Master main inventory (27 slots, 9x3, matches maid_gui_main.png)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(masterInventory, 9 + row * 9 + col, 88 + col * 18, 174 + row * 18));
            }
        }
        // Master hotbar (9 slots, 9x1, matches maid_gui_main.png)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(masterInventory, col, 88 + col * 18, 232));
        }
    }

    @Nullable
    public Player getMaidPlayer() {
        return this.maidPlayer;
    }

    public int getMaidEntityId() {
        return this.maidPlayer != null ? this.maidPlayer.getId() : this.maidEntityId;
    }

    public String getMaidDisplayName() {
        return this.maidPlayer != null ? this.maidPlayer.getGameProfile().getName() : this.fallbackMaidName;
    }

    public String getMasterDisplayName() {
        if (this.maidPlayer != null) {
            String masterName = MaidRelationManager.getRelation(this.maidPlayer).masterName();
            if (!masterName.isEmpty()) {
                return masterName;
            }
        }
        return this.fallbackMasterName;
    }

    public boolean isSelfContract() {
        if (this.maidPlayer != null) {
            return MaidRelationManager.isSelfContract(this.maidPlayer);
        }
        return this.fallbackSelfContract;
    }

    public PlayerMaidTask getMaidTask() {
        if (this.maidPlayer != null) {
            return MaidRelationManager.getRelation(this.maidPlayer).task();
        }
        return PlayerMaidTask.byOrdinal(this.syncedStats.get(DATA_TASK_ORDINAL));
    }

    public float getMaidHealth() {
        return this.syncedStats.get(DATA_HEALTH_X10) / 10.0F;
    }

    public float getMaidMaxHealth() {
        return Math.max(1.0F, this.syncedStats.get(DATA_MAX_HEALTH_X10) / 10.0F);
    }

    public int getMaidFoodLevel() {
        return this.syncedStats.get(DATA_FOOD_LEVEL);
    }

    public int getMaidArmorValue() {
        return this.syncedStats.get(DATA_ARMOR_VALUE);
    }

    public int getMaidFavorability() {
        if (this.maidPlayer != null && !this.maidPlayer.level().isClientSide()) {
            return MaidRelationManager.getRelation(this.maidPlayer).favorability();
        }
        return this.syncedStats.get(DATA_FAVORABILITY);
    }

    public int getMaidFavorabilityLevel() {
        return FavorabilityManager.getLevel(this.getMaidFavorability());
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.maidPlayer == null || !this.maidPlayer.isAlive()) {
            return false;
        }
        if (this.maidPlayer instanceof ServerPlayer serverMaid) {
            if (serverMaid.hasDisconnected()) {
                return false;
            }
            MinecraftServer server = serverMaid.getServer();
            if (server == null || server.getPlayerList().getPlayer(serverMaid.getUUID()) != serverMaid) {
                return false;
            }
        }
        // Allow a player maid to view their own bauble screen
        if (this.maidPlayer.getUUID().equals(player.getUUID())) {
            return MaidRelationManager.getRelation(this.maidPlayer).hasMaster();
        }
        if (!MaidRelationManager.isSuperiorMaster(player, this.maidPlayer)) {
            return false;
        }
        // Ender Pocket bauble allows unrestricted distance and cross-dimension remote access
        if (MaidSpellCompat.canRemoteOpenInventory(player, this.maidPlayer)) {
            return true;
        }
        if (this.maidPlayer.level() != player.level()) {
            return false;
        }
        return player.distanceToSqr(this.maidPlayer) <= MAX_INTERACT_DISTANCE_SQR;
    }
}
