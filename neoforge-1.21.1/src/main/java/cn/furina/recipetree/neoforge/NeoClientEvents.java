package cn.furina.recipetree.neoforge;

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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = RecipeTree.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class NeoClientEvents {

    private static final int SIZE = 16;

    private NeoClientEvents() {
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
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Platform.Holder.ready()) {
            return;
        }
        CraftExecutor.tick();
        if (TreeClient.get().takeOpenRequest()) {
            Minecraft.getInstance().setScreen(new TreeScreen(TreeClient.get().activeTree()));
        }
    }
}
