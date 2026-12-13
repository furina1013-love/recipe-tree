package cn.furina.recipetree.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Soft dependency on AE2 auto-crafting: hands the missing materials of a tree to the ME network
 * instead of placing them by hand.
 *
 * <p>Everything is reflective and every failure is swallowed, so the mod runs without AE2 and a
 * broken signature only costs the feature.
 *
 * <p>Verified against AE2 1.21.1 sources:
 * {@code ICraftingService.beginCraftingCalculation(Level, ICraftingSimulationRequester, AEKey, long,
 * CalculationStrategy) -> Future<ICraftingPlan>},
 * {@code ICraftingService.submitJob(ICraftingPlan, ICraftingRequester, ICraftingCPU, boolean,
 * IActionSource) -> ICraftingSubmitResult}, {@code ICraftingSimulationRequester#getActionSource()}.
 */
public final class Ae2CraftingCompat {

    public static final String MODID = "ae2";
    /** Do not block the client thread for longer than this. */
    private static final long TIMEOUT_MS = 10_000L;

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
    private static Class<?> craftingServiceClass;
    private static Class<?> simulationRequesterClass;
    private static Object calculationStrategy;

    /** Several orders can be in flight: AE2 calculates each one asynchronously. */
    private static final java.util.Deque<Pending> PENDING = new java.util.ArrayDeque<>();
    private static final int MAX_PENDING = 8;

    private record Pending(Future<?> future, Object service, Object source, long since) {
    }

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

            Class<?> itemKey = Class.forName("appeng.api.stacks.AEItemKey");
            itemKeyOf = itemKey.getMethod("of", ItemStack.class);
            actionSourceOfPlayer = actionSourceClass.getMethod("ofPlayer", Player.class);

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

    /**
     * Asks the ME network around the player to craft {@code amount} of this item. Returns false
     * when AE2 is missing, no network is in range, or the request could not be started.
     */
    public static boolean request(Player player, Level level, BlockPos center, int range, ItemStack stack, long amount) {
        if (!ready() || player == null || stack == null || stack.isEmpty() || amount <= 0) {
            return false;
        }
        Object grid = grid(level, center, range);
        if (grid == null) {
            return false;
        }
        try {
            Object service = getService.invoke(grid, craftingServiceClass);
            if (service == null) {
                return false;
            }
            Object key = itemKeyOf.invoke(null, stack);
            Object source = actionSourceOfPlayer.invoke(null, player);
            if (key == null || source == null) {
                return false;
            }
            Object requester = simulationRequester(source);
            Object future = beginCalculation.invoke(service, level, requester, key, amount, calculationStrategy);
            if (!(future instanceof Future<?> pendingFuture)) {
                return false;
            }
            while (PENDING.size() >= MAX_PENDING) {
                PENDING.pollFirst();
            }
            PENDING.addLast(new Pending(pendingFuture, service, source, System.currentTimeMillis()));
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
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

    /** Called from the client tick: submits every job whose calculation has finished. */
    public static void tick() {
        if (PENDING.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        java.util.Iterator<Pending> iterator = PENDING.iterator();
        while (iterator.hasNext()) {
            Pending pending = iterator.next();
            if (!pending.future().isDone()) {
                if (now - pending.since() > TIMEOUT_MS) {
                    iterator.remove();
                    cn.furina.recipetree.debug.DebugLog.log("ae2 crafting calculation timed out");
                }
                continue;
            }
            iterator.remove();
            submit(pending);
        }
    }

    private static void submit(Pending pending) {
        try {
            Object plan = pending.future().get(0, TimeUnit.MILLISECONDS);
            if (plan == null || pending.service() == null) {
                return;
            }
            Object result = submitJob.invoke(pending.service(), plan, null, null, true, pending.source());
            boolean ok = result != null && Boolean.TRUE.equals(submitSuccessful.invoke(result));
            cn.furina.recipetree.debug.DebugLog.log("ae2 submit " + (ok ? "OK" : "FAILED"));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            cn.furina.recipetree.debug.DebugLog.log("ae2 submit error " + e.getClass().getSimpleName());
        } catch (java.util.concurrent.ExecutionException e) {
            cn.furina.recipetree.debug.DebugLog.log("ae2 calculation failed " + e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.TimeoutException ignored) {
        }
    }
}
