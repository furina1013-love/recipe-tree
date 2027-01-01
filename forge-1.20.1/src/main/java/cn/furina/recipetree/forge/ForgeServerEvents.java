package cn.furina.recipetree.forge;

import cn.furina.recipetree.RecipeTree;
import cn.furina.recipetree.craft.ServerCrafter;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Runs the server-side craft job (no crafting menu needed) once per server tick. */
@Mod.EventBusSubscriber(modid = RecipeTree.MODID)
public final class ForgeServerEvents {

    private ForgeServerEvents() {
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            ServerCrafter.tick(event.getServer());
        }
    }
}
