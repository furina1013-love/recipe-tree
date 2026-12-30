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
        upgradeConfigFile();
        cn.furina.recipetree.debug.DebugLog.setup(
                net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get(), false);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, ForgeConfig.SPEC);
        modBus.addListener(ForgeConfig::onLoad);
        modBus.addListener(this::commonSetup);
    }


    /** Old configs are backed up so the new schema is generated with fresh comments. */
    private static void upgradeConfigFile() {
        java.nio.file.Path file = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get()
                .resolve("recipetree-common.toml");
        try {
            if (java.nio.file.Files.isRegularFile(file)) {
                String text = java.nio.file.Files.readString(file);
                if (!cn.furina.recipetree.config.TreeConfig.isCurrentConfig(text)) {
                    java.nio.file.Files.move(file, file.resolveSibling("recipetree-common.toml.bak"),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (Exception ignored) {
        }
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
