package cn.furina.recipetree.forge;

import cn.furina.recipetree.RecipeTree;
import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.client.TreeScreen;
import cn.furina.recipetree.client.UiTextures;
import cn.furina.recipetree.craft.CraftExecutor;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Draws the recipe-tree button near the JEI bookmark area and opens the editor on click. */
@Mod.EventBusSubscriber(modid = RecipeTree.MODID, value = Dist.CLIENT)
public final class ForgeClientEvents {

    private static final int SIZE = 16;

    private ForgeClientEvents() {
    }

    private static int buttonX() {
        return 4;
    }

    private static int buttonY(Screen screen) {
        return screen.height - 24;
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Post event) {
        if (!Platform.Holder.ready() || !Platform.get().config().showBookmarkButton) {
            return;
        }
        Screen screen = event.getScreen();
        if (screen instanceof TreeScreen) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int x = buttonX();
        int y = buttonY(screen);
        graphics.blit(UiTextures.TREE_BUTTON, x, y, 0, 0, SIZE, SIZE, SIZE, SIZE);
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();
        if (mouseX >= x && mouseX < x + SIZE && mouseY >= y && mouseY < y + SIZE) {
            graphics.renderTooltip(Minecraft.getInstance().font,
                    Component.translatable("recipetree.button.bookmark"), mouseX, mouseY);
        }
    }

    @SubscribeEvent
    public static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!Platform.Holder.ready() || !Platform.get().config().showBookmarkButton) {
            return;
        }
        Screen screen = event.getScreen();
        if (screen instanceof TreeScreen || event.getButton() != 0) {
            return;
        }
        int x = buttonX();
        int y = buttonY(screen);
        if (event.getMouseX() >= x && event.getMouseX() < x + SIZE && event.getMouseY() >= y && event.getMouseY() < y + SIZE) {
            TreeClient.get().requestOpenActive();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Platform.Holder.ready()) {
            return;
        }
        CraftExecutor.tick();
        if (TreeClient.get().takeOpenRequest()) {
            Minecraft.getInstance().setScreen(new TreeScreen(TreeClient.get().activeTree()));
        }
    }
}
