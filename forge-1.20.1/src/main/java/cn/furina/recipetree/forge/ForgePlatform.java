package cn.furina.recipetree.forge;

import cn.furina.recipetree.config.TreeConfig;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/** Forge 1.20.1 implementation of the small loader surface shared code needs. */
public final class ForgePlatform implements Platform {

    @Override
    public ResourceLocation id(String namespace, String path) {
        return new ResourceLocation(namespace, path);
    }

    @Override
    public ResourceLocation parseId(String value) {
        return ResourceLocation.tryParse(value);
    }

    @Override
    public Item item(String id) {
        ResourceLocation location = parseId(id);
        return location == null ? null : ForgeRegistries.ITEMS.getValue(location);
    }

    @Override
    public String itemId(Item item) {
        ResourceLocation location = ForgeRegistries.ITEMS.getKey(item);
        return location == null ? "minecraft:air" : location.toString();
    }

    @Override
    public ItemStack stack(String itemId, int count) {
        Item item = item(itemId);
        return item == null ? ItemStack.EMPTY : new ItemStack(item, Math.max(1, count));
    }

    @Override
    public boolean isModLoaded(String modid) {
        return ModList.get().isLoaded(modid);
    }

    @Override
    public TreeConfig config() {
        return ForgeConfig.TREE;
    }

    @Override
    public boolean hasServerChannel() {
        var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
        if (connection == null || !ForgeNetwork.READY || ForgeNetwork.channel() == null) {
            return false;
        }
        try {
            return ForgeNetwork.channel().isRemotePresent(connection.getConnection());
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public void serverTake(net.minecraft.server.level.ServerPlayer player, java.util.Map<String, Integer> items) {
        ServerExtraction.takeAll(player, items);
    }

    @Override
    public boolean requestServerCraft(java.util.List<String> recipeIds, java.util.List<Integer> times) {
        return ForgeNetwork.sendServerCraft(recipeIds, times);
    }

    @Override
    public void requestAvailability(java.util.Set<String> itemIds) {
        ForgeNetwork.sendAvailabilityRequest(itemIds);
    }

    @Override
    public void requestTakeItems(java.util.Map<String, Integer> items) {
        ForgeNetwork.sendTakeRequest(items);
    }

    @Override
    public void requestTakeItems(String itemId, int count) {
        ForgeNetwork.sendTakeRequest(itemId, count);
    }

    @Override
    public int countExtra(net.minecraft.world.entity.player.Player player, String itemId) {
        int total = 0;
        for (net.minecraftforge.items.IItemHandler handler : handlers(player)) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty() && itemId.equals(itemId(stack.getItem()))) {
                    total += stack.getCount();
                }
            }
        }
        return total;
    }

    @Override
    public int extractExtra(net.minecraft.world.entity.player.Player player, String itemId, int count) {
        int remaining = count;
        for (net.minecraftforge.items.IItemHandler handler : handlers(player)) {
            if (remaining <= 0) {
                break;
            }
            for (int slot = 0; slot < handler.getSlots() && remaining > 0; slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (stack.isEmpty() || !itemId.equals(itemId(stack.getItem()))) {
                    continue;
                }
                ItemStack extracted = handler.extractItem(slot, remaining, false);
                if (!extracted.isEmpty()) {
                    remaining -= extracted.getCount();
                    player.getInventory().placeItemBackInInventory(extracted);
                }
            }
        }
        return count - remaining;
    }


    /** Curios equipped slots via reflection so the mod works with or without Curios. */
    private static net.minecraftforge.items.IItemHandler curiosHandler(net.minecraft.world.entity.player.Player player) {
        try {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            java.lang.reflect.Method getter = api.getMethod("getCuriosInventory", net.minecraft.world.entity.LivingEntity.class);
            Object result = getter.invoke(null, player);
            Object inventory = null;
            if (result instanceof java.util.Optional<?> optional) {
                inventory = optional.orElse(null);
            } else if (result != null) {
                try {
                    Object resolved = result.getClass().getMethod("resolve").invoke(result);
                    if (resolved instanceof java.util.Optional<?> optional) {
                        inventory = optional.orElse(null);
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }
            if (inventory == null) {
                return null;
            }
            Object equipped = inventory.getClass().getMethod("getEquippedCurios").invoke(inventory);
            return (net.minecraftforge.items.IItemHandler) equipped;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    /** Backpacks in the inventory plus the Curios slots. */
    private static java.util.List<net.minecraftforge.items.IItemHandler> handlers(net.minecraft.world.entity.player.Player player) {
        java.util.List<net.minecraftforge.items.IItemHandler> handlers = new java.util.ArrayList<>();
        net.minecraftforge.items.IItemHandler curios = curiosHandler(player);
        if (curios != null) {
            handlers.add(curios);
            for (int slot = 0; slot < curios.getSlots(); slot++) {
                ItemStack worn = curios.getStackInSlot(slot);
                if (!worn.isEmpty()) {
                    net.minecraftforge.items.IItemHandler inner = worn.getCapability(
                            net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).orElse(null);
                    if (inner != null) {
                        handlers.add(inner);
                    }
                }
            }
        }
        java.util.List<ItemStack> carriers = new java.util.ArrayList<>();
        carriers.addAll(player.getInventory().items);
        carriers.addAll(player.getInventory().armor);
        carriers.addAll(player.getInventory().offhand);
        for (ItemStack carrier : carriers) {
            net.minecraftforge.items.IItemHandler handler = carrier.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).orElse(null);
            if (handler != null) {
                handlers.add(handler);
            }
        }
        return handlers;
    }
    @Override
    public boolean placeRecipe(net.minecraft.world.inventory.AbstractContainerMenu menu, String recipeId, boolean maxItems) {
        if (recipeId == null || recipeId.isEmpty()) {
            return false;
        }
        ResourceLocation id = parseId(recipeId);
        net.minecraft.client.multiplayer.ClientPacketListener connection =
                net.minecraft.client.Minecraft.getInstance().getConnection();
        if (id == null || connection == null) {
            return false;
        }
        net.minecraft.world.level.Level level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        net.minecraft.world.item.crafting.Recipe<?> recipe = level.getRecipeManager().byKey(id).orElse(null);
        if (recipe == null) {
            return false;
        }
        connection.send(new net.minecraft.network.protocol.game.ServerboundPlaceRecipePacket(menu.containerId, recipe, maxItems));
        return true;
    }

    @Override
    public boolean hasCraftingRemainder(ItemStack stack) {
        return stack != null && !stack.isEmpty() && !stack.getCraftingRemainingItem().isEmpty();
    }
}
