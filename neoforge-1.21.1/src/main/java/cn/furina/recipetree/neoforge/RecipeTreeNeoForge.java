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
        upgradeConfigFile();
        cn.furina.recipetree.debug.DebugLog.setup(
                net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get(), false);
        container.registerConfig(ModConfig.Type.COMMON, NeoConfig.SPEC);
        modBus.addListener(NeoConfig::onLoad);
        modBus.addListener(NeoNetwork::register);
        modBus.addListener(this::commonSetup);
    }


    /** Old configs are backed up so the new schema is generated with fresh comments. */
    private static void upgradeConfigFile() {
        java.nio.file.Path file = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get()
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
            Platform.Holder.set(new NeoPlatform());
            NeoConfig.copy();
            TreeClient.get().init(FMLPaths.CONFIGDIR.get().resolve("recipetree").resolve("trees.json"));
        });
    }
}
