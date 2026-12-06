package cn.furina.recipetree.neoforge;

import cn.furina.recipetree.config.TreeConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/** Server side: extracts requested items from containers around the player. */
public final class ServerExtraction {

    private ServerExtraction() {
    }

    public static void take(ServerPlayer player, String itemId, int count) {
        TreeConfig config = NeoConfig.TREE;
        int remaining = Math.min(Math.max(1, count), 4096);
        int range = config.extractRange;
        remaining -= cn.furina.recipetree.platform.Platform.get().extractExtra(player, itemId, remaining);
        if (config.useSophisticatedItemActions) {
            remaining -= cn.furina.recipetree.compat.SiaHandlers.tryExtract(player, itemId, remaining, range);
        }
        if (remaining <= 0) {
            return;
        }
        BlockPos center = player.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        outer:
        for (int dx = -range; dx <= range; dx++) {
            for (int dy = -range; dy <= range; dy++) {
                for (int dz = -range; dz <= range; dz++) {
                    if (remaining <= 0) {
                        break outer;
                    }
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!player.level().hasChunkAt(cursor)) {
                        continue;
                    }
                    IItemHandler handler = player.level().getCapability(Capabilities.ItemHandler.BLOCK, cursor, null);
                    if (handler == null) {
                        continue;
                    }
                    for (int slot = 0; slot < handler.getSlots() && remaining > 0; slot++) {
                        ItemStack inSlot = handler.getStackInSlot(slot);
                        if (inSlot.isEmpty()) {
                            continue;
                        }
                        String key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(inSlot.getItem()).toString();
                        if (!key.equals(itemId)) {
                            continue;
                        }
                        ItemStack extracted = handler.extractItem(slot, remaining, false);
                        if (!extracted.isEmpty()) {
                            remaining -= extracted.getCount();
                            if (!player.getInventory().add(extracted)) {
                                player.drop(extracted, false);
                            }
                        }
                    }
                }
            }
        }
    }
}
