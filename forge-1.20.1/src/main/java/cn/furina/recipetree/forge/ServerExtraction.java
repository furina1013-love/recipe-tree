package cn.furina.recipetree.forge;

import cn.furina.recipetree.compat.SiaHandlers;
import cn.furina.recipetree.config.TreeConfig;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Server side: extracts every requested item, nearest containers first. */
public final class ServerExtraction {

    private static final Map<java.util.UUID, Cache> CACHE = new HashMap<>();

    private record Cache(List<BlockPos> positions, long time) {
    }

    private ServerExtraction() {
    }

    /** Inserts as much of {@code stack} as possible into nearby containers; returns the rest. */
    private static ItemStack stash(ServerPlayer player, ItemStack stack, List<BlockPos> positions) {
        ItemStack rest = stack;
        for (BlockPos pos : positions) {
            if (rest.isEmpty()) {
                break;
            }
            var blockEntity = player.level().getBlockEntity(pos);
            if (blockEntity == null) {
                continue;
            }
            IItemHandler handler = blockEntity.getCapability(ForgeCapabilities.ITEM_HANDLER, net.minecraft.core.Direction.UP).orElse(null);
            if (handler == null) {
                continue;
            }
            for (int slot = 0; slot < handler.getSlots() && !rest.isEmpty(); slot++) {
                rest = handler.insertItem(slot, rest, false);
            }
        }
        return rest;
    }

    /** Public helper: puts a stack into nearby containers; returns what did not fit. */
    public static ItemStack stash(ServerPlayer player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) {
            return stack == null ? ItemStack.EMPTY : stack;
        }
        return stash(player, stack.copy(), cachedPositions(player, player.blockPosition(), ForgeConfig.TREE.extractRange));
    }

    public static void take(ServerPlayer player, String itemId, int count) {
        takeAll(player, Map.of(itemId, count));
    }

    public static void takeAll(ServerPlayer player, Map<String, Integer> requested) {
        TreeConfig config = ForgeConfig.TREE;
        int range = config.extractRange;
        Map<String, Integer> remaining = new HashMap<>();
        requested.forEach((id, count) -> {
            if (id != null && !id.isEmpty() && count > 0) {
                remaining.put(id, Math.min(count, 4096));
            }
        });

        cn.furina.recipetree.debug.DebugLog.log("take request " + remaining);
        for (Map.Entry<String, Integer> entry : new ArrayList<>(remaining.entrySet())) {
            int need = entry.getValue();
            if (need > 0 && config.useSophisticatedItemActions) {
                need -= SiaHandlers.tryExtract(player, entry.getKey(), need, range);
            }
            remaining.put(entry.getKey(), Math.max(0, need));
        }

        // ME network first: it is not a block inventory
        for (Map.Entry<String, Integer> entry : new ArrayList<>(remaining.entrySet())) {
            int need = entry.getValue();
            if (need <= 0) {
                continue;
            }
            int got = cn.furina.recipetree.compat.Ae2Compat.take(player, player.level(),
                    player.blockPosition(), config.extractRange, entry.getKey(), need);
            if (got > 0) {
                remaining.put(entry.getKey(), need - got);
                cn.furina.recipetree.debug.DebugLog.log("ME take " + entry.getKey() + " " + got + "/" + need);
            }
        }
        BlockPos center = player.blockPosition();
        long now = player.level().getGameTime();
        Cache cached = CACHE.get(player.getUUID());
        if (cached == null || now - cached.time > 200) {
            List<BlockPos> found = new ArrayList<>();
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int dx = -range; dx <= range; dx++) {
                for (int dy = -range; dy <= range; dy++) {
                    for (int dz = -range; dz <= range; dz++) {
                        cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                        if (!player.level().hasChunkAt(cursor)) {
                            continue;
                        }
                        if (player.level().getBlockEntity(cursor) != null) {
                            found.add(cursor.immutable());
                        }
                    }
                }
            }
            found.sort(Comparator.comparingDouble(pos -> pos.distSqr(center)));
            cached = new Cache(found, now);
            CACHE.put(player.getUUID(), cached);
        }
        List<BlockPos> positions = cached.positions;

        for (BlockPos pos : positions) {
            if (remaining.values().stream().noneMatch(v -> v > 0)) {
                break;
            }
            IItemHandler handler = player.level().getBlockEntity(pos)
                    .getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
            if (handler == null) {
                continue;
            }
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack inSlot = handler.getStackInSlot(slot);
                if (inSlot.isEmpty()) {
                    continue;
                }
                var key = ForgeRegistries.ITEMS.getKey(inSlot.getItem());
                if (key == null) {
                    continue;
                }
                int need = remaining.getOrDefault(key.toString(), 0);
                if (need <= 0) {
                    continue;
                }
                ItemStack extracted = handler.extractItem(slot, Math.min(need, inSlot.getCount()), false);
                if (!extracted.isEmpty()) {
                    remaining.put(key.toString(), need - extracted.getCount());
                    if (!player.getInventory().add(extracted)) {
                        // backpack full: put the rest into the nearest container that has room
                        ItemStack left = stash(player, extracted, positions);
                        if (!left.isEmpty()) {
                            player.drop(left, false);
                        }
                    }
                }
            }
        }
        logResult(requested, remaining);
    }

    /** Counts the requested items in the player inventory, worn containers and nearby storage. */
    public static Map<String, Integer> count(ServerPlayer player, java.util.List<String> ids) {
        Map<String, Integer> result = new HashMap<>();
        if (ids == null || ids.isEmpty()) {
            return result;
        }
        for (String id : ids) {
            if (id == null || id.isEmpty()) {
                continue;
            }
            int total = 0;
            for (ItemStack stack : player.getInventory().items) {
                if (!stack.isEmpty() && id.equals(Platform.get().itemId(stack.getItem()))) {
                    total += stack.getCount();
                }
            }
            result.put(id, total);
        }
        int range = ForgeConfig.TREE.extractRange;
        BlockPos center = player.blockPosition();
        List<BlockPos> positions = cachedPositions(player, center, range);
        for (BlockPos pos : positions) {
            if (result.values().stream().allMatch(v -> v > 0)) {
                break;
            }
            IItemHandler handler = player.level().getBlockEntity(pos)
                    .getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElse(null);
            if (handler == null) {
                continue;
            }
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (stack.isEmpty()) {
                    continue;
                }
                var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
                if (key == null || !result.containsKey(key.toString())) {
                    continue;
                }
                result.merge(key.toString(), stack.getCount(), Integer::sum);
            }
        }
        java.util.List<String> zero = new ArrayList<>();
        for (String id : ids) {
            if (id != null && !id.isEmpty() && result.getOrDefault(id, 0) <= 0) {
                zero.add(id);
            }
        }
        if (!zero.isEmpty()) {
            java.util.Map<String, Integer> me = cn.furina.recipetree.compat.Ae2Compat.counts(
                    player.level(), center, range, zero);
            me.forEach((id, amount) -> result.merge(id, amount, Integer::sum));
        }
        return result;
    }

    /** Cached list of block entities around the player, nearest first. */
    private static List<BlockPos> cachedPositions(ServerPlayer player, BlockPos center, int range) {
        long now = player.level().getGameTime();
        Cache cached = CACHE.get(player.getUUID());
        if (cached != null && now - cached.time <= 200) {
            return cached.positions;
        }
        List<BlockPos> found = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -range; dx <= range; dx++) {
            for (int dy = -range; dy <= range; dy++) {
                for (int dz = -range; dz <= range; dz++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!player.level().hasChunkAt(cursor)) {
                        continue;
                    }
                    if (player.level().getBlockEntity(cursor) != null) {
                        found.add(cursor.immutable());
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(center)));
        CACHE.put(player.getUUID(), new Cache(found, now));
        return found;
    }

    /** Logs what the take pass actually found, only in test mode. */
    static void logResult(Map<String, Integer> requested, Map<String, Integer> left) {
        if (!cn.furina.recipetree.debug.DebugLog.enabled()) {
            return;
        }
        StringBuilder sb = new StringBuilder("take result:");
        for (Map.Entry<String, Integer> entry : requested.entrySet()) {
            int lack = left.getOrDefault(entry.getKey(), 0);
            sb.append(' ').append(entry.getKey()).append(' ')
                    .append(entry.getValue() - lack).append('/').append(entry.getValue());
        }
        cn.furina.recipetree.debug.DebugLog.log(sb.toString());
    }
}
