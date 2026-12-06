# Recipe Tree

**English** | [简体中文](README.zh-CN.md)

![build](https://github.com/furina1013-love/recipe-tree/actions/workflows/build.yml/badge.svg)

Forge 1.20.1 / NeoForge 1.21.1 build artifacts are produced by the included GitHub Actions workflow (.github/workflows/build.yml) and land in dist/ locally after download.

NEI-style recipe trees on top of JEI, for **Forge 1.20.1** and **NeoForge 1.21.1**.

Pick an item, press the tree button on its JEI recipe page, and Recipe Tree expands the whole
crafting chain: every step keeps the recipe you chose, can be re-arranged later, and is stored
in a bookmark-like page next to JEI's own bookmarks. Several trees can coexist.

## Features

- **Tree button on every JEI recipe page** (added through JEI's own `IRecipeButtonControllerFactory`,
  so it is laid out by JEI and never collides with buttons added by other mods).
  - Click: attach the shown recipe to the selected tree node.
  - Shift-click: start a new tree rooted at the recipe output.
- **Automatic single-recipe pick** (config `autoAddSingleRecipe`, default on), with recipe types
  such as `create:mechanical_crafting` ignored by default (`ignoredRecipeTypes`).
- **NEI-style tree editor**: pan by dragging, colour-coded node states (owned / craftable /
  missing / unresolved), left-click a node to choose a recipe on JEI's page, right-click to
  collapse/expand, Shift+right-click to detach a branch.
- **Bookmark integration**: every tree is registered as a JEI recipe category and added to the
  bookmark list, so it shows up in JEI's bookmark page like a normal bookmark.
- **Recipe-tree button near the JEI bookmark area** opens the editor.
- **Crafting table auto-crafting**: while a crafting table is open, craftable nodes of the active
  tree are placed and crafted through JEI's transfer handler.
- **Other machines**: Ctrl+left-click a node to queue it; when you open a machine screen that JEI
  can transfer into, ingredients are inserted, and the result is quick-moved into your inventory.
- **Take ingredients**: a second recipe-page button pulls missing ingredients from nearby
  containers (server-side extraction, radius = `extractRange`). Sneak+left-click on a tree node
  does the same for that node; Ctrl+left-click also queues crafting.
- **Confirm button** on every recipe page: applies the shown recipe and returns to the editor.
- **Craft button** in the tree queues every missing material (pulling them through the extraction
  channel / SIA adapters when needed) and returns to the world; open a crafting table or machine to
  let the queue run.
- Clicking a node always opens JEI for that item, so an already chosen recipe can be replaced.
- **Batch crafting**: pick some or all saved trees in the batch panel and set how many of each tree to craft; the mod re-expands each tree at that amount, pulls missing materials automatically and queues the jobs.
- **Duplicate ingredients of one recipe are merged**, a right-hand panel lists the total materials
  the tree still needs, and tabs show the root item with a coloured border.
- Config comments are bilingual (Chinese first).

## Layout

```
recipe_tree/
  common/              shared sources (JEI + Minecraft only, no loader classes)
  forge-1.20.1/        ForgeGradle 6 / Gradle 8.8 / Java 17
  neoforge-1.21.1/     ModDevGradle 2.0.144 / Gradle 9.2.1 / Java 21
  art/                 logo and banner
  docs/                design notes and handover checklist
```

## Building

The two loaders need different Gradle majors (8.8 vs 9.2.1), so they are two independent
projects that share `common/src/main/java` through a `srcDir` entry:

```bash
cd forge-1.20.1   && ./gradlew build     # build/libs/recipetree-0.1.0.jar
cd neoforge-1.21.1 && ./gradlew build    # build/libs/recipetree-0.1.0.jar
```

JEI is a required dependency (`side="CLIENT"` in the mod metadata): `15.75.0.244` for 1.20.1 and
`19.76.1.484` for 1.21.1 are the compile baselines; the declared ranges are `[15.75.0,)` and
`[19.76.0,)` — these are the first JEI builds that expose the recipe-page button API.

## Config (`config/recipetree-common.toml`)

| Key | Default | Meaning |
|---|---|---|
| `ignoredRecipeTypes` | `[create:mechanical_crafting]` | Never used for planning |
| `extractRange` | `10` | Radius for pulling items out of containers |
| `useSophisticatedItemActions` | `true` | Use 精妙操作 (SIA) restock when installed and range matches |
| `maxTreeDepth` | `16` | Tree expansion depth limit |
| `autoCraftAtCraftingTable` | `true` | Auto-craft at crafting tables |
| `autoMachineCrafting` | `true` | Insert/extract for other machines |
| `showRecipeTreeButton` | `true` | Recipe-page button |
| `showBookmarkButton` | `true` | Bookmark-area button |
| `preferOwnedIngredients` | `true` | Prefer ingredients you already own |
| `machineTimeoutSeconds` | `30` | Machine job timeout |

## Planning switches

`autoAddSingleRecipe`, `matchEquivalentIngredients` and `ignoreAutoAdaptedRecipes` are toggles in the
tree screen bottom bar (stored with the trees in `trees.json`), not in the config file.

## Notes

- Trees are stored client-side in `config/recipetree/trees.json` (per instance, not per world).
- The mod is client+server: the server half only handles the nearby-container extraction request.
- `common/` deliberately avoids every loader-specific API; `Platform` is the only bridge.
- **Sophisticated Item Actions (精妙操作)**: when SIA is installed and `extractRange == 10`
  (SIA's own reach), restocking is delegated to SIA's `ItemTransferHandler#restockRecipeItems`,
  so chests, Sophisticated Storage/Backpacks, AE2/RS terminals and Create vaults all work.
  For any other radius we call SIA's storage adapter registry directly (range is a parameter), so
  chests, Sophisticated Storage, AE2/RS terminals and Create vaults work at that distance too.
  SIA's own reach (INTERACTION_RANGE = 10) is a compile-time constant and is not edited.
  At extractRange = 10 we use SIA's restock directly (identical behaviour).
- **Ingredient equivalence** (`matchEquivalentIngredients`): every alternative of a recipe ingredient
  counts as the same material when checking the tree and when the crafting handler places items, so
  e.g. a chest can be crafted from oak + spruce + birch planks. Turning the option off pins each
  node to the exact item it was planned with.

MIT licensed. See `docs/HANDOFF.md` for what still needs an in-game test pass.
