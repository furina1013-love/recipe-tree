# Handover / verification checklist

This tree was written without running a Gradle build (by request). Everything below was
cross-checked against the actual jars, not from memory:

- JEI 15.75.0.244 (1.20.1) and 19.76.1.484 (1.21.1): `IModPlugin`, `IAdvancedRegistration#addRecipeButtonFactory`,
  `IRecipeButtonControllerFactory`, `IIconButtonController`, `IButtonState`, `IJeiRuntime#getBookmarkManager`,
  `IBookmarkManager#add(RecipeType, R)`, `IRecipeManager#createRecipeLookup/createRecipeLayoutDrawable/addRecipes`,
  `IRecipeTransferManager#getRecipeTransferHandler`, `IRecipeCategory` (no version-specific overrides used).
- Forge 1.20.1-47.3.0: `ScreenEvent.Render.Post` / `MouseButtonPressed.Pre`, `TickEvent.ClientTickEvent.phase`,
  `SimpleChannel` + `NetworkRegistry.ChannelBuilder`, `ForgeConfigSpec#isLoaded`.
- NeoForge 21.1.x: `ScreenEvent.Render.Post`, `ClientTickEvent.Post`, `RegisterPayloadHandlersEvent`,
  `PayloadRegistrar`, `Capabilities.ItemHandler.BLOCK`, `ModConfigSpec`.

## Still needs an in-game pass

1. JEI side-button layout: our button uses JEI's factory, so it should sit in JEI's button row;
   confirm the icon and click routing on both versions.
2. Bookmark page: `TreeRecipeCategory` is registered as a JEI category and each tree is pushed with
   `IRecipeManager#addRecipes` + `IBookmarkManager#add`. Confirm bookmarks persist across restarts
   (JEI serialises recipe bookmarks by recipe id — our `TreeRecipeRef` has no registry id, so a
   restart may drop tree bookmarks; the trees themselves are safe in `trees.json`).
3. Bookmark-area button: currently drawn at the bottom-left of the screen (`x=4, height-24`).
   If JEI's bookmark toggle lives elsewhere, move it to the bounds returned by
   `IJeiGuiRuntime#getBookmarkToggleButton` (1.21.1 only) or expose an x/y offset config.
4. Machine flow: `CraftExecutor` waits 3 ticks after a transfer, then quick-moves a matching
   result slot. Machines with delayed processing (furnace-like) need a longer poll loop;
   `machineTimeoutSeconds` is reserved for that.
5. 精妙操作 = Sophisticated Item Actions (modid `sophisticateditemactions`) is integrated
   reflectively: `ItemTransferHandler#restockRecipeItems(Player, ResourceLocation, boolean)` for
   crafting/anvil/stonecutting/smithing recipes. Its reach is `INTERACTION_RANGE = 10`, a
   compile-time constant, so the config knob cannot rewrite it; `extractRange == 10` delegates to
   SIA, any other value uses our own scanner with the requested radius.

6. Reusable ingredients: detected through the crafting remainder (`Item.getCraftingRemainingItem` /
   `ItemStack#getCraftingRemainingItem` on Forge). JEI transfers may still consume them for
   recipes that do not declare a remainder; add a recipe-level whitelist if a pack needs it.

## JEI version floor

The recipe-page button uses `IAdvancedRegistration#addRecipeButtonFactory` and the
`IIconButtonController` family. I checked JEI 15.20.0.106 and 19.21.0.243: **neither has that API**;
it only exists in the current builds (15.75.x / 19.76.x). The dependency range is therefore pinned
to `[15.75.0,)` and `[19.76.0,)`. A fallback (overlay button drawn over JEI's recipe screen) would be
needed to support older JEI.

## Not implemented on purpose (v0.1)

- Server-authoritative tree storage and multi-player sharing.
- NBT/component-sensitive item identity: trees store `registry id + count`.
- Automated crafting without an open container screen (by design: no background automation).
