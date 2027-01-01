package cn.furina.recipetree.neoforge;

import cn.furina.recipetree.RecipeTree;
import cn.furina.recipetree.craft.ServerCrafter;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Runs the server-side craft job (no crafting menu needed) once per server tick. */
@EventBusSubscriber(modid = RecipeTree.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class NeoServerEvents {

    private NeoServerEvents() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        ServerCrafter.tick(event.getServer());
    }
}
