package cn.furina.recipetree.forge;

import cn.furina.recipetree.RecipeTree;
import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.platform.Platform;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

@Mod(RecipeTree.MODID)
public final class RecipeTreeForge {

    public RecipeTreeForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, ForgeConfig.SPEC);
        modBus.addListener(ForgeConfig::onLoad);
        modBus.addListener(this::commonSetup);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            Platform.Holder.set(new ForgePlatform());
            ForgeNetwork.init();
            ForgeConfig.copy();
            TreeClient.get().init(FMLPaths.CONFIGDIR.get().resolve("recipetree").resolve("trees.json"));
        });
    }
}
