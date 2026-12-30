package cn.furina.recipetree.compat;

import cn.furina.recipetree.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Server-side extraction through Sophisticated Item Actions storage adapters, but with <b>our</b>
 * radius instead of SIA's inlined INTERACTION_RANGE = 10.
 *
 * <p>SIA's registry exposes canUseBlockHandler(player, pos, handler, action, range) — the range is
 * a parameter there, so passing our own value is supported. Chests, Sophisticated Storage/Backpacks,
 * AE2/RS terminals and Create vaults therefore work at any configured distance.
 * Everything is reflective so the mod builds and runs without SIA.
 */
public final class SiaHandlers {

    private static final String PKG = "net.p3pp3rf1y.sophisticateditemactions.common.";
    private static volatile boolean initialised;
    private static volatile boolean usable;

    @Nullable
    private static Method getBlockHandlerFor;
    @Nullable
    private static Method canUseBlockHandler;
    @Nullable
    private static Method getRestockHandler;
    @Nullable
    private static Method extractItem;
    @Nullable
    private static Object restockAction;

    private SiaHandlers() {
    }

    public static boolean available() {
        if (!initialised) {
            init();
        }
        return usable;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static synchronized void init() {
        if (initialised) {
            return;
        }
        initialised = true;
        try {
            Class<?> registry = Class.forName(PKG + "ItemActionHandlerRegistry");
            Class<?> blockHandler = Class.forName(PKG + "IBlockItemActionHandler");
            Class<?> action = Class.forName(PKG + "IBlockItemActionHandler$Action");
            Class<?> restockHandler = Class.forName(PKG + "IRestockHandler");
            restockAction = Enum.valueOf((Class<? extends Enum>) action, "RESTOCK");
            getBlockHandlerFor = registry.getMethod("getBlockHandlerFor", Level.class, BlockPos.class, BlockEntity.class, action);
            canUseBlockHandler = registry.getMethod("canUseBlockHandler", net.minecraft.world.entity.player.Player.class,
                    BlockPos.class, blockHandler, action, int.class);
            getRestockHandler = blockHandler.getMethod("getRestockHandler", ServerPlayer.class, BlockPos.class);
            extractItem = restockHandler.getMethod("extractItem", ItemStack.class);
            usable = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            usable = false;
        }
    }

    /** Pulls up to {@code count} of the item out of SIA-compatible storages within {@code range}. */
    public static int extract(ServerPlayer player, String itemId, int count, int range) {
        if (!available() || count <= 0) {
            return 0;
        }
        int remaining = count;
        BlockPos center = player.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Level level = player.level();
        for (int dx = -range; dx <= range && remaining > 0; dx++) {
            for (int dy = -range; dy <= range && remaining > 0; dy++) {
                for (int dz = -range; dz <= range && remaining > 0; dz++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!level.hasChunkAt(cursor)) {
                        continue;
                    }
                    BlockEntity blockEntity = level.getBlockEntity(cursor);
                    if (blockEntity == null) {
                        continue;
                    }
                    remaining -= extractFrom(player, level, cursor.immutable(), blockEntity, itemId, remaining, range);
                }
            }
        }
        return count - remaining;
    }

    private static int extractFrom(ServerPlayer player, Level level, BlockPos pos, BlockEntity blockEntity,
                                   String itemId, int remaining, int range) {
        try {
            Object handler = ((Optional<?>) getBlockHandlerFor.invoke(null, level, pos, blockEntity, restockAction)).orElse(null);
            if (handler == null) {
                return 0;
            }
            if (!((Boolean) canUseBlockHandler.invoke(null, player, pos, handler, restockAction, range))) {
                return 0;
            }
            Object restock = ((Optional<?>) getRestockHandler.invoke(handler, player, pos)).orElse(null);
            if (restock == null) {
                return 0;
            }
            int taken = 0;
            for (int guard = 0; guard < 8 && remaining > 0; guard++) {
                ItemStack probe = Platform.get().stack(itemId, 1);
                if (probe.isEmpty()) {
                    break;
                }
                int ask = Math.min(remaining, probe.getMaxStackSize());
                ItemStack extracted = (ItemStack) extractItem.invoke(restock, probe.copyWithCount(ask));
                if (extracted == null || extracted.isEmpty()) {
                    break;
                }
                give(player, extracted);
                taken += extracted.getCount();
                remaining -= extracted.getCount();
            }
            return taken;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return 0;
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            ItemStack left = Platform.get().stash(player, stack);
            if (!left.isEmpty()) {
                player.drop(left, false);
            }
        }
    }

    /** Guarded wrapper used by the loader-side scan. */
    public static int tryExtract(ServerPlayer player, String itemId, int count, int range) {
        try {
            return extract(player, itemId, count, range);
        } catch (RuntimeException | LinkageError e) {
            return 0;
        }
    }
}
