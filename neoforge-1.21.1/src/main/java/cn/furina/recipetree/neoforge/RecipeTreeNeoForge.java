package cn.furina.recipetree.neoforge;

import cn.furina.recipetree.RecipeTree;
import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.platform.Platform;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLPaths;

@Mod(RecipeTree.MODID)
public final class RecipeTreeNeoForge {

    public RecipeTreeNeoForge(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, NeoConfig.SPEC);
        modBus.addListener(NeoConfig::onLoad);
        modBus.addListener(NeoNetwork::register);
        modBus.addListener(this::commonSetup);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            Platform.Holder.set(new NeoPlatform());
            NeoConfig.copy();
            TreeClient.get().init(FMLPaths.CONFIGDIR.get().resolve("recipetree").resolve("trees.json"));
        });
    }
}
