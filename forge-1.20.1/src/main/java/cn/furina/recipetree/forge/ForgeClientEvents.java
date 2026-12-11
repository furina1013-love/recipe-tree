package cn.furina.recipetree.forge;

import cn.furina.recipetree.RecipeTree;
import cn.furina.recipetree.client.BookmarkButton;
import cn.furina.recipetree.client.CraftHud;
import cn.furina.recipetree.client.TreeClient;
import cn.furina.recipetree.client.TreeScreen;
import cn.furina.recipetree.craft.CraftExecutor;
import cn.furina.recipetree.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Draws the recipe-tree button next to JEI's bookmark area and opens the editor on click. */
@Mod.EventBusSubscriber(modid = RecipeTree.MODID, value = Dist.CLIENT)
public final class ForgeClientEvents {

    private ForgeClientEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRender(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (screen instanceof TreeScreen) {
            return;
        }
        BookmarkButton.render(event.getGuiGraphics(), screen, event.getMouseX(), event.getMouseY());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        if (screen instanceof TreeScreen || event.getButton() != 0) {
            return;
        }
        if (BookmarkButton.click(screen, event.getMouseX(), event.getMouseY())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        if (Minecraft.getInstance().screen != null) {
            return;
        }
        CraftHud.render(event.getGuiGraphics(),
                Minecraft.getInstance().getWindow().getGuiScaledWidth(),
                Minecraft.getInstance().getWindow().getGuiScaledHeight());
    }

    @SubscribeEvent
    public static void onClosing(ScreenEvent.Closing event) {
        if (event.getScreen().getClass().getName().equals("mezz.jei.gui.recipes.RecipesGui")
                && TreeClient.get().consumeReturnToTree()) {
            TreeClient.get().requestOpenActive();
        }
    }

    private static boolean keyWasDown;

    /** K opens the tree editor without needing a keybind registration. */
    private static boolean openKeyPressed() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null) {
            keyWasDown = false;
            return false;
        }
        boolean down = org.lwjgl.glfw.GLFW.glfwGetKey(minecraft.getWindow().getWindow(),
                org.lwjgl.glfw.GLFW.GLFW_KEY_K) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        boolean pressed = down && !keyWasDown;
        keyWasDown = down;
        return pressed;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Platform.Holder.ready()) {
            return;
        }
        TreeClient.get().tick();
        CraftExecutor.tick();
        if (openKeyPressed()) {
            Minecraft.getInstance().setScreen(new TreeScreen(TreeClient.get().activeTree()));
            return;
        }
        if (TreeClient.get().takeOpenRequest()) {
            Minecraft.getInstance().setScreen(new TreeScreen(TreeClient.get().activeTree()));
        }
    }
}
