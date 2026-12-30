package cn.furina.recipetree.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Soft dependency on AE2 (appliedenergistics2).
 *
 * <p>Reads the ME network that a nearby cable / machine is attached to and can pull items out of
 * it. Everything is reflective, so the mod builds and runs without AE2 installed.
 *
 * <p>Verified against AE2 1.21.1 sources:
 * {@code GridHelper.getExposedNode(Level, BlockPos, Direction) -> IGridNode},
 * {@code IGridNode.getGrid() -> IGrid}, {@code IGrid.getService(Class)}, 
 * {@code IStorageService.getInventory() -> MEStorage}, {@code MEStorage.getAvailableStacks()},
 * {@code MEStorage.extract(AEKey, long, Actionable, IActionSource)},
 * {@code AEItemKey.of(ItemStack)}, {@code IActionSource.ofPlayer(Player)}.
 */
public final class Ae2Compat {

    public static final String MODID = "ae2";

    private static boolean looked;
    private static boolean usable;

    private static Method getExposedNode;
    private static Method getGrid;
    private static Method getService;
    private static Method getInventory;
    private static Method getAvailableStacks;
    private static Method extract;
    private static Method insert;
    private static Method itemKeyOf;
    private static Method actionSourceOfPlayer;
    private static Object actionableModulate;
    private static Class<?> storageServiceClass;

    private Ae2Compat() {
    }

    private static synchronized boolean ready() {
        if (looked) {
            return usable;
        }
        looked = true;
        try {
            Class<?> gridHelper = Class.forName("appeng.api.networking.GridHelper");
            getExposedNode = gridHelper.getMethod("getExposedNode", Level.class, BlockPos.class, Direction.class);

            Class<?> gridNode = Class.forName("appeng.api.networking.IGridNode");
            getGrid = gridNode.getMethod("getGrid");

            Class<?> grid = Class.forName("appeng.api.networking.IGrid");
            getService = grid.getMethod("getService", Class.class);

            storageServiceClass = Class.forName("appeng.api.networking.storage.IStorageService");
            getInventory = storageServiceClass.getMethod("getInventory");

            Class<?> meStorage = Class.forName("appeng.api.storage.MEStorage");
            getAvailableStacks = meStorage.getMethod("getAvailableStacks");
            insert = meStorage.getMethod("insert",
                    Class.forName("appeng.api.stacks.AEKey"), long.class,
                    Class.forName("appeng.api.config.Actionable"),
                    Class.forName("appeng.api.networking.security.IActionSource"));
            extract = meStorage.getMethod("extract",
                    Class.forName("appeng.api.stacks.AEKey"), long.class,
                    Class.forName("appeng.api.config.Actionable"),
                    Class.forName("appeng.api.networking.security.IActionSource"));

            Class<?> itemKey = Class.forName("appeng.api.stacks.AEItemKey");
            itemKeyOf = itemKey.getMethod("of", ItemStack.class);

            Class<?> actionSource = Class.forName("appeng.api.networking.security.IActionSource");
            actionSourceOfPlayer = actionSource.getMethod("ofPlayer", Player.class);

            for (Object constant : Class.forName("appeng.api.config.Actionable").getEnumConstants()) {
                if ("MODULATE".equals(((Enum<?>) constant).name())) {
                    actionableModulate = constant;
                }
            }
            usable = actionableModulate != null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            usable = false;
        }
        return usable;
    }

    /** The ME network reachable from a block around the player, or {@code null}. */
    private static Object network(Level level, BlockPos pos) {
        try {
            Object node = getExposedNode.invoke(null, level, pos, Direction.UP);
            if (node == null) {
                node = getExposedNode.invoke(null, level, pos, null);
            }
            if (node == null) {
                return null;
            }
            Object grid = getGrid.invoke(node);
            if (grid == null) {
                return null;
            }
            Object service = getService.invoke(grid, storageServiceClass);
            if (service == null) {
                return null;
            }
            return getInventory.invoke(service);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static Object cachedStorage;
    private static Level cachedLevel;
    private static BlockPos cachedCenter;
    private static int cachedRange = -1;
    private static long cachedAt = Long.MIN_VALUE;

    /**
     * Storage of the network around {@code center}, cached briefly: the cube scan below is far
     * too expensive to repeat for every requested item.
     */
    private static Object storage(Level level, BlockPos center, int range) {
        long now = level.getGameTime();
        if (cachedStorage != null && cachedLevel == level && cachedRange == range
                && cachedCenter != null && cachedCenter.distSqr(center) <= 16 && now - cachedAt < 40) {
            return cachedStorage;
        }
        Object found = null;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-range, -range, -range),
                center.offset(range, range, range))) {
            found = network(level, pos.immutable());
            if (found != null) {
                break;
            }
        }
        if (found != null) {
            cachedStorage = found;
            cachedLevel = level;
            cachedCenter = center.immutable();
            cachedRange = range;
            cachedAt = now;
        }
        return found;
    }

    /** Counts how many of each requested item exist in the ME network around the player. */
    public static Map<String, Integer> counts(Level level, BlockPos center, int range, java.util.List<String> ids) {
        Map<String, Integer> result = new HashMap<>();
        if (!ready() || ids == null || ids.isEmpty()) {
            return result;
        }
        Object storage = storage(level, center, range);
        if (storage == null) {
            return result;
        }
        try {
            Object counter = getAvailableStacks.invoke(storage);
            if (!(counter instanceof Iterable<?> entries)) {
                return result;
            }
            for (Object entry : entries) {
                if (!(entry instanceof Map.Entry<?, ?> pair)) {
                    continue;
                }
                String id = itemIdOf(pair.getKey());
                if (id == null || !ids.contains(id)) {
                    continue;
                }
                long amount = ((Number) pair.getValue()).longValue();
                result.merge(id, (int) Math.min(Integer.MAX_VALUE, amount), Integer::sum);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return result;
        }
        return result;
    }

    /** Pulls {@code count} of the item out of the ME network into the player inventory. */
    public static int take(Player player, Level level, BlockPos center, int range, String itemId, int count) {
        if (!ready() || player == null || count <= 0) {
            return 0;
        }
        Object storage = storage(level, center, range);
        if (storage == null) {
            return 0;
        }
        ItemStack stack = cn.furina.recipetree.platform.Platform.get().stack(itemId, 1);
        if (stack.isEmpty()) {
            return 0;
        }
        stack.setCount(1);
        int taken = 0;
        while (taken < count) {
            // never pull out more than the inventory can hold: that is what used to spit
            // the overflow onto the ground
            int room = roomFor(player, stack);
            if (room <= 0) {
                break;
            }
            try {
                Object key = itemKeyOf.invoke(null, stack);
                Object source = actionSourceOfPlayer.invoke(null, player);
                long want = Math.min(count - taken, room);
                long got = (Long) extract.invoke(storage, key, want, actionableModulate, source);
                if (got <= 0) {
                    break;
                }
                ItemStack out = stack.copy();
                out.setCount((int) got);
                if (!player.getInventory().add(out) && !out.isEmpty()) {
                    // Inventory.add keeps what fit and leaves the rest in the stack: put exactly
                    // that remainder back into the network, never on the ground
                    try {
                        insert.invoke(storage, key, (long) out.getCount(), actionableModulate, source);
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    }
                }
                taken += (int) got - out.getCount();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                break;
            }
        }
        return taken;
    }

    /** Free slots in the player inventory for this item, in items. */
    private static int roomFor(Player player, ItemStack sample) {
        int room = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack slot = player.getInventory().getItem(i);
            if (slot.isEmpty()) {
                room += sample.getMaxStackSize();
            } else if (slot.getItem() == sample.getItem()) {
                // same item type: 1.20.1 and 1.21.1 disagree on how to compare components,
                // and the worst case here is one extra slot of room
                room += Math.max(0, slot.getMaxStackSize() - slot.getCount());
            }
            if (room >= 4096) {
                return room;
            }
        }
        return room;
    }

    private static String itemIdOf(Object aeKey) {
        try {
            Method getItem = aeKey.getClass().getMethod("getItem");
            Object item = getItem.invoke(aeKey);
            if (item instanceof net.minecraft.world.item.Item it) {
                return BuiltInRegistries.ITEM.getKey(it).toString();
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        return null;
    }
}
