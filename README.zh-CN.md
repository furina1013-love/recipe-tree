# 配方树（Recipe Tree）

[English](README.md) | **简体中文**

![build](https://github.com/furina1013-love/recipe-tree/actions/workflows/build.yml/badge.svg)

在 JEI 之上实现 NEI 风格的配方树：选中一个物品，在 JEI 配方页按「配方树」按钮，整条合成链
就会被展开成可编辑的树；每个节点保留你亲手选的配方，可以同时存在多棵树，并像书签一样出现在
JEI 的书签页。支持 **Forge 1.20.1** 与 **NeoForge 1.21.1**。

## 功能

- **JEI 配方页按钮**：通过 JEI 官方的 `IRecipeButtonControllerFactory` 注册，按钮由 JEI 自行
  排版，不会和其它模组添加的按钮抢位置。
  - 左键：把当前配方挂到选中的树节点上。
  - Shift+左键：以该配方产出物为根新建一棵树。
- **唯一配方自动展开**（`autoAddSingleRecipe`，默认开），并可用 `ignoredRecipeTypes` 跳过
  自动适配类配方（默认含 `create:mechanical_crafting`）。
- **树编辑器（NEI 风格）**：拖拽平移；节点颜色表示 已拥有 / 可合成 / 缺料 / 未定配方；
  左键选节点去 JEI 挑配方，右键折叠展开，Shift+右键移除分支；右上角可预览选中节点的配方。
- **书签区入口**：每棵树在屏幕左下角书签旁都有独立图标（根物品 + 树颜色边框），点击直接打开对应树；同时仍会尝试注册为 JEI 书签分类。
- **书签旁的配方树按钮**：屏幕左下角一键打开编辑器。
- **工作台自动合成**：打开工作台时，按叶子优先顺序用 JEI 的传输接口放料并取出产物；放料失败时会自动通过取物通道（装了精妙操作则用它的存储适配器）把缺的材料补进背包再重试。
- **其它机器**：Ctrl+左键节点入队；打开 JEI 能传输的机器界面时自动放料，并轮询取出结果。
- **取材料**：配方页第二枚按钮 / 树上 Shift+左键 / Ctrl+左键；支持按配置半径从周围容器
  取料，装了「精妙操作」时复用它的存储适配器（详见下文）。
- **批量制作**：批量面板里勾选部分或全部树、设定每棵的份数，「开始制作」会按份数重新展开、自动取齐缺料并入队，打开工作台/机器即按份数制作；面板左下可取消，缺料/跳过会有提示。取料时会同时检查背包、护甲槽、副手、背包物品内部（精妙背包等）和 Curios 饰品栏。
- **默认配方记忆**：给某个产物选过的配方会记住（`trees.json` 的 `defaultRecipes`），下次展开优先用。
- **选材料**：节点右上角「+」打开材料框，按 JEI 里该原料槽的顺序列出可用替代物（越靠前优先级越高），点选后返回；已选的替代物在重新展开时会保留（相当于记忆选择）。
- **材料混搭**（`matchEquivalentIngredients`，默认开）：同一配方原料的可选物（如
  `#minecraft:planks` 的全部木板）视为同一种材料，判断与摆放都按合计处理。
- **合并重复原料**：同一配方里多个格子用到同一种材料时合并成一个节点，数量相加。
- **材料总量面板**：右侧列出整棵树真正需要收集的材料及数量（已拥有绿色、不足红色），每个物品外框使用该树的颜色，与页签/连线一致。
- 配置文件注释为中文优先（中英双语）。

## 安装与依赖

| 平台 | 版本 | 必需依赖 |
|---|---|---|
| Forge | 1.20.1（Forge 47.3.0 起） | JEI 15.75.0+ |
| NeoForge | 1.21.1（NeoForge 21.1.248） | JEI 19.76.0+ |

- 客户端必装 JEI；服务端装本模组即可（JEI 依赖声明为仅客户端）。
- 「精妙操作」（Sophisticated Item Actions，modid `sophisticateditemactions`）为可选软依赖。

## 操作速查

| 位置 | 操作 | 效果 |
|---|---|---|
| JEI 配方页 | 左键「配方树」 | 当前配方加到选中节点 |
| JEI 配方页 | Shift+左键「配方树」 | 新建一棵树 |
| JEI 配方页 | 左键「取材料」 | 取出该配方缺的材料 |
| JEI 配方页 | 左键「确定」 | 把当前配方挂到节点并返回配方树 |
| 屏幕左下角 | 左键树图标 | 打开/关闭树编辑器 |
| 树节点 | 左键 | 选中；未定配方时打开 JEI 选配方 |
| 树节点 | 右键 | 展开 / 折叠分支 |
| 树节点 | Shift+右键 | 从父节点移除 |
| 树节点 | Shift+左键 | 取该节点缺的材料 |
| 树节点 | Ctrl+左键 | 取料并排队，在已打开的机器里制作 |
| 顶部页签 | 左键 / X | 切换 / 关闭某棵树（带根物品图标与彩色边框） |
| 底部「材料」 | 左键 | 开关右侧所需材料总量面板 |
| 空白处拖拽 | — | 平移视图 |

## 配置（`config/recipetree-common.toml`）

| 键 | 默认 | 说明 |
|---|---|---|
| `ignoredRecipeTypes` | `[create:mechanical_crafting]` | 永不参与规划的配方类型 |
| `extractRange` | `10` | 取材料半径（也是 SIA 路径使用的半径） |
| `useSophisticatedItemActions` | `true` | 装了 SIA 时复用它的存储适配器 |
| `maxTreeDepth` | `16` | 树的最大深度 |
| `showRecipeTreeButton` | `true` | JEI 配方页按钮 |
| `showBookmarkButton` | `true` | 书签区按钮 |
| `preferOwnedIngredients` | `true` | 优先已拥有的材料 |
| `matchEquivalentIngredients` | `true` | 同标签材料视为可互换（木板混搭） |
| `machineTimeoutSeconds` | `30` | 机器等待超时 |
| `configVersion` | `2` | 配置结构版本（键变更时递增） |

## 规划开关（在配方树界面）

`唯一配方自动展开` / `材料混搭` / `忽略自动配方` 三个开关移到了树界面底部（存在
`trees.json`），不再在配置文件里。

## 与「精妙操作」（SIA）的联动

- `extractRange = 10`（SIA 自身半径）：直接调用 SIA 的 `restockRecipeItems`，与原生手感一致。
- `extractRange` 为其它值：服务端调用 SIA 的存储适配器
  （`ItemActionHandlerRegistry.canUseBlockHandler(..., range)` 的 range 是参数），因此箱子、
  精妙存储/背包、AE2/RS 终端、Create 物料库都能按配置距离取料；取不到的再用本模组的能力
  扫描兜底。SIA 自身的 10 是编译期常量，我们不修改它，只是在调用时传自己的半径。
- `useSophisticatedItemActions = false` 可强制只用本模组链路。

## 构建

两个加载器需要不同 Gradle 大版本（8.8 / 9.2.1），因此是两个独立工程，共享
`common/src/main/java`：

```bash
cd forge-1.20.1    && ./gradlew build     # build/libs/recipetree-0.1.0.jar
cd neoforge-1.21.1 && ./gradlew build     # build/libs/recipetree-0.1.0.jar
```

推送到 GitHub 后 `.github/workflows/build.yml` 会自动双端构建并上传产物；打 `v*` 标签时会
自动创建发行版并附带两个 jar。

## 目录

```
recipe_tree/
  common/              共享源码（只用两端一致的 MC/JEI API，不含加载器代码）
  forge-1.20.1/        ForgeGradle 6 / Gradle 8.8 / Java 17
  neoforge-1.21.1/     ModDevGradle 2.0.144 / Gradle 9.2.1 / Java 21
  art/                 logo 与 banner
  docs/                使用说明与交接清单
```

## 已知限制

- 树存在客户端 `config/recipetree/trees.json`，不区分存档/服务器。
- 物品按注册名 + 数量记忆，不区分 NBT/组件。
- 混搭只在配方本身接受该标签/配料时成立；硬编码单一物品的配方无法混。
- JEI 书签对自定义树的持久化可能随 JEI 实现变化；树本身不会丢。
- 自动合成只在对应界面打开时发生，不做后台挂机。

## 许可

MIT。详见 [LICENSE](LICENSE)。
