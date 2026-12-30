package cn.furina.recipetree.compat;

import cn.furina.recipetree.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Soft dependency on AE2 auto-crafting: hands a finished item to the ME network and lets AE2 plan
 * the whole chain, so sub-levels that have recipes get crafted too.
 *
 * <p>The request runs on the server. AE2 only creates grid nodes server-side
 * ({@code ManagedGridNode.create} checks {@code !level.isClientSide()}) and its own terminal sends
 * a menu action to the server before calling {@code submitJob}, so a client-side call can never
 * place an order.
 *
 * <p>Everything is reflective and every failure is swallowed, so the mod runs without AE2 and a
 * broken signature only costs the feature.
 *
 * <p>Verified against AE2 1.21.1 sources:
 * {@code ICraftingService.beginCraftingCalculation(Level, ICraftingSimulationRequester, AEKey, long,
 * CalculationStrategy) -> Future<ICraftingPlan>},
 * {@code ICraftingService.submitJob(ICraftingPlan, ICraftingRequester, ICraftingCPU, boolean,
 * IActionSource) -> ICraftingSubmitResult}, {@code ICraftingSubmitResult.successful()},
 * {@code ICraftingPlan.missingItems()}, {@code ICraftingSimulationRequester#getActionSource()}.
 */
public final class Ae2CraftingCompat {

    private static final long CALCULATION_TIMEOUT_SECONDS = 30L;
    private static final long MAX_AMOUNT = 1_000_000L;

    private static boolean looked;
    private static boolean usable;

    private static Method getExposedNode;
    private static Method getGrid;
    private static Method getService;
    private static Method itemKeyOf;
    private static Method actionSourceOfPlayer;
    private static Method beginCalculation;
    private static Method submitJob;
    private static Method submitSuccessful;
    private static Method missingItems;
    private static Class<?> craftingServiceClass;
    private static Class<?> simulationRequesterClass;
    private static Object calculationStrategy;

    private Ae2CraftingCompat() {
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

            craftingServiceClass = Class.forName("appeng.api.networking.crafting.ICraftingService");
            simulationRequesterClass = Class.forName("appeng.api.networking.crafting.ICraftingSimulationRequester");
            Class<?> planClass = Class.forName("appeng.api.networking.crafting.ICraftingPlan");
            Class<?> strategyClass = Class.forName("appeng.api.networking.crafting.CalculationStrategy");
            Class<?> actionSourceClass = Class.forName("appeng.api.networking.security.IActionSource");
            Class<?> keyClass = Class.forName("appeng.api.stacks.AEKey");
            Class<?> requesterClass = Class.forName("appeng.api.networking.crafting.ICraftingRequester");
            Class<?> cpuClass = Class.forName("appeng.api.networking.crafting.ICraftingCPU");

            for (Object constant : strategyClass.getEnumConstants()) {
                if (constant instanceof Enum<?> value && value.name().contains("REPORT")) {
                    calculationStrategy = constant;
                }
            }

            beginCalculation = craftingServiceClass.getMethod("beginCraftingCalculation", Level.class,
                    simulationRequesterClass, keyClass, long.class, strategyClass);
            submitJob = craftingServiceClass.getMethod("submitJob", planClass, requesterClass, cpuClass,
                    boolean.class, actionSourceClass);
            submitSuccessful = Class.forName("appeng.api.networking.crafting.ICraftingSubmitResult")
                    .getMethod("successful");
            missingItems = planClass.getMethod("missingItems");

            Class<?> itemKey = Class.forName("appeng.api.stacks.AEItemKey");
            itemKeyOf = itemKey.getMethod("of", ItemStack.class);
            actionSourceOfPlayer = actionSourceClass.getMethod("ofPlayer",
                    net.minecraft.world.entity.player.Player.class);

            usable = calculationStrategy != null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            usable = false;
        }
        return usable;
    }

    public static boolean available() {
        return ready();
    }

    private static Object grid(Level level, BlockPos center, int range) {
        try {
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-range, -range, -range),
                    center.offset(range, range, range))) {
                Object node = getExposedNode.invoke(null, level, pos.immutable(), Direction.UP);
                if (node == null) {
                    node = getExposedNode.invoke(null, level, pos.immutable(), null);
                }
                if (node == null) {
                    continue;
                }
                Object grid = getGrid.invoke(node);
                if (grid != null) {
                    return grid;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        return null;
    }

    /** Server side: asks the ME network around the player to craft this item, whole chain included. */
    public static void request(ServerPlayer player, String itemId, int amount) {
        if (!ready()) {
            tell(player, "recipetree.msg.no_ae2");
            return;
        }
        if (player == null || itemId == null || itemId.isEmpty() || amount <= 0) {
            return;
        }
        ItemStack stack = Platform.get().stack(itemId, 1);
        if (stack.isEmpty()) {
            return;
        }
        Level level = player.level();
        Object grid = grid(level, player.blockPosition(), Platform.get().config().extractRange);
        if (grid == null) {
            tell(player, "recipetree.msg.ae2_none");
            return;
        }
        try {
            Object service = getService.invoke(grid, craftingServiceClass);
            Object key = itemKeyOf.invoke(null, stack);
            Object source = actionSourceOfPlayer.invoke(null, player);
            if (service == null || key == null || source == null) {
                tell(player, "recipetree.msg.ae2_none");
                return;
            }
            Object requester = simulationRequester(source);
            Object future = beginCalculation.invoke(service, level, requester, key,
                    Math.min(amount, MAX_AMOUNT), calculationStrategy);
            if (!(future instanceof Future<?> pending)) {
                tell(player, "recipetree.msg.ae2_none");
                return;
            }
            ItemStack shown = stack.copy();
            int count = amount;
            Thread thread = new Thread(() -> {
                try {
                    Object plan = pending.get(CALCULATION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    var server = player.getServer();
                    if (server != null) {
                        server.execute(() -> submit(player, service, source, plan, shown, count));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception | LinkageError e) {
                    cn.furina.recipetree.debug.DebugLog.log("ae2 calculation failed " + e);
                }
            }, "recipetree-ae2-req");
            thread.setDaemon(true);
            thread.start();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            tell(player, "recipetree.msg.ae2_none");
        }
    }

    private static void submit(ServerPlayer player, Object service, Object source, Object plan,
                               ItemStack stack, int amount) {
        try {
            if (plan == null) {
                tell(player, "recipetree.msg.ae2_none");
                return;
            }
            int missing = countEntries(missingItems.invoke(plan));
            if (missing > 0) {
                player.displayClientMessage(Component.translatable("recipetree.msg.ae2_no_plan",
                        stack.getHoverName(), missing), false);
                return;
            }
            Object result = submitJob.invoke(service, plan, null, null, true, source);
            boolean ok = result != null && Boolean.TRUE.equals(submitSuccessful.invoke(result));
            if (ok) {
                player.displayClientMessage(Component.translatable("recipetree.msg.ae2_submitted",
                        stack.getHoverName(), amount), false);
            } else {
                tell(player, "recipetree.msg.ae2_rejected");
            }
            cn.furina.recipetree.debug.DebugLog.log("ae2 submit " + (ok ? "OK" : "FAILED"));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            cn.furina.recipetree.debug.DebugLog.log("ae2 submit error " + e.getClass().getSimpleName());
            tell(player, "recipetree.msg.ae2_rejected");
        }
    }

    private static int countEntries(Object counter) {
        if (counter instanceof Iterable<?> entries) {
            int n = 0;
            for (Object ignored : entries) {
                n++;
            }
            return n;
        }
        if (counter instanceof java.util.Map<?, ?> map) {
            return map.size();
        }
        return 0;
    }

    private static Object simulationRequester(Object source) {
        InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
            case "getActionSource" -> source;
            case "getGridNode" -> null;
            case "toString" -> "recipetree-requester";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == (args == null || args.length == 0 ? null : args[0]);
            default -> null;
        };
        return Proxy.newProxyInstance(simulationRequesterClass.getClassLoader(),
                new Class<?>[]{simulationRequesterClass}, handler);
    }

    private static void tell(ServerPlayer player, String key) {
        if (player != null) {
            player.displayClientMessage(Component.translatable(key), false);
        }
    }
}
