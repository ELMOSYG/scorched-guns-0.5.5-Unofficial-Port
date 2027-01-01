# Scorched Guns 0.5.5 → MC 1.21.1 / NeoForge 移植：交接文档

> 写给接手这个工作的下一个人（或 AI）。先读这一份，再看 `PORTING_STATUS.md`（简版状态）与 `build-logs/`（编译历史）。
> 基线：`git log -1` 见本文件所在的提交（`docs:` 开头那个）；文中数字都用 §9 末尾的命令核对过。

---

## 1. 任务与硬约束

| 项 | 值 |
|---|---|
| 目标 | 把 **Scorched Guns 0.5.5（MC 1.20.1 / Forge 47.x）** 移植到 **MC 1.21.1 + NeoForge 21.1.249** |
| 代码基准 | **只有** 0.5.5 的 1.20.1 release jar（`需要移植的mod/ScorchedGuns-0.5.5-1.20.1.jar`，19,173,074 B） |
| 反编译产物 | `E:\mod\SG2-1.21\.sg055_deobf`（994 个 .java，已用 TSRG 把 SRG 名还原为官方名，可读） |
| 已核验 | jar 内 **994 个外类** 与反编译产物 **双向差集为 0**，确认基准就是 0.5.5 |
| **禁止** | ① GitHub 上的 `Scorched-Guns-1.20.1-master` 实为 **0.4.7**，不可当基准；② `E:\mod\SG2-1.21\ScorchedGunsNeoforge-main` 是**现存 0.4.7 底子的 NeoForge 移植**，只能当 API 对照读物，不得搬代码 |
| Java | `D:\jdk-21.0.3`（必须显式设 `JAVA_HOME`，PATH 上是 Java 8） |
| 完成标准 | `gradlew build` 通过，产出可加载的 Scorched Guns 1.21.1 NeoForge jar |

## 2. 当前进度（最重要的一行）

**编译错误 0 个**（初始结构性基线 3487 → 接手时 496 → 0），989 个源文件全部通过。
**`gradlew clean build` 通过**，产出 `build/libs/scguns-0.5.5.1.jar`（18.5 MB；版本号见 §73）。
**专用服务器实测加载成功**：`Done (3.947s)! For help, type "help"`，无 mod 相关 ERROR/FATAL，
战利品表 0 解析失败。证据日志：`build-logs/server-final.txt`、`build-logs/build-final.txt`。

JEI 的 8 个界面类**已并入编译**（`build.gradle` 里那 8 行 `exclude` 已删除）。它们只需要两处
改动：`getAllRecipesFor` 现返回 `List<RecipeHolder<T>>`、接口默认方法必须写成
`IRecipeCategory.super.draw(...)`（见 `tools/port_rewrite44.py`；`build-logs/JEI19_NOTES.md`
有完整的 JEI 19 API 核对记录）。

**客户端已由用户实测多轮**（NeoForge 21.1.250）。实测暴露了 4 类 `runServer` 测不到的问题，
已逐个修复（详见 §10.1、§10.8）：

| 轮到 | 症状 | 根因 |
|---|---|---|
| 1 | 启动崩 | `RangeFinderItem` / `LaserSightItem`：`@EventBusSubscriber` 同时挂在**外层类**和**内部 handler 类**上，外层那个没有 handler → 新增 `tools/audit_subscribers.py` |
| 2 | 启动崩 | `ModelOverrides.register(model)` 注册了没有 handler 的 model 实例 → 旧版 `audit_bus_registrations.py` **静默跳过变量实参**，已加固 |
| 3 | 读护甲崩 | `ArmorMaterial` 在 1.21.1 是 built-in registry，移植按 1.21.2 写成了数据包 → §10.1 |
| 4 | 掉东西就崩 / 视觉 | `EntityTickEvent` 对所有实体触发却强转成 LivingEntity（§已修）；**20 处 `setCanceled(true)` 被丢**（§10.8），其中第一人称手部渲染未取消正好表现为"枪画两遍 + 多一条手臂" |

客户端侧的机械性加载失败现在由 **7 项静态审计**覆盖（见 §6.5），全部为 0。
**遗留的非阻塞偏差见 §10。**

## 3. 环境与构建（踩过的坑都在这里）

```powershell
cd E:\mod\scgun-0.5.5-1.21.1-neoforge
$env:JAVA_HOME='D:\jdk-21.0.3'
cmd /c "gradlew.bat compileJava --console=plain > build-logs\compile-NN.txt 2>&1"
```

- **必须用 `cmd /c` 重定向**。用 PowerShell 管道（`| Tee-Object`）会把日志按控制台宽度**折行并加前缀**，导致解析器全废。
- **Gradle**：wrapper 指向 `https://mirrors.tencent.com/gradle/gradle-8.8-bin.zip`。官方 `services.gradle.org` 在本机 JDK 的 `HttpsURLConnection` 下 **TLS 证书校验失败**（下载卡在 0 字节）。用户级 `~/.gradle` 里已有 gradle-8.8 与 NeoForge 21.1.249 缓存，可直接离线复用。
- **网络**：`maven.neoforged.net` 的目录列表会被拒，但**具体 artifact 可下载**（HTTP 200）；`repo1.maven.org`、`services.gradle.org` 正常。
- **javac 输出英文**：`gradle.properties` 里 `-Duser.language=en`，否则错误信息是乱码，脚本无法分类。
- **判断"这一轮是否真有进展"**：只看错误数不够，**必须看 `error kinds`**。若出现 `')' expected` / `illegal character` / `reached end of file` 等**语法类**错误，说明有编排事故，错误数会**虚假暴跌**（本会话发生过 4 次，见 §7 前四行）。

## 4. 工程结构

```
src/main/java/top/ribs/scguns/     当前 988 个 .java（反编译导入 994：删了附魔类等 16 个、
                                   新增兼容层 10+ 个；另 8 个 JEI 界面类在源里但不参与编译）
src/main/resources/                6404 个文件（`convert_resources.py` 转换 6374 + 生成器产出约 30）
libs/                              13 个 jar（3 必需 + 10 联动，见下）
tools/                             59 个脚本（见 §6）
build-logs/                        108 份逐轮编译日志（最新 = compile-109.txt，可回溯每一轮）
PORTING_STATUS.md                  简版状态
HANDOFF.md                         本文件
```

**依赖声明**（`build.gradle`）：
- 必需：`framework-neoforge-1.21.1-0.13.11`、`geckolib-neoforge-1.21.1-4.9.3`、`curios-neoforge-9.5.1+1.21.1`（`implementation files(...)`）
- 联动 10 个：JEI 19.27.0.340 / Create 6.0.10 / Create New Age 1.2.0 / Create Aeronautics 1.3.2 / Create Ore Excavation 1.6.8 / Immersive Engineering 12.4.2-194 / Mekanism 10.7.19.85 / Sable 2.0.5 / Prometheus 1.2.5 / Cobweb 1.4.0 —— 以 **`compileOnly` + `localRuntime`** 接入（可选依赖，不进发布依赖表）
- **还没接进去但已经有 jar**（在 `准备的前置/` 里，可以从容补）：`soul-fire-d-neoforge-1.21-6.1.0.jar`、`[农夫乐事] FarmersDelight-1.21.1-1.3.4.jar`。接入方式与上面 10 个一样（记得去掉中文文件名前缀，Gradle 的 fileTree 处理不了）。

## 5. 关键设计决定（**不要轻易推翻**）

### 5.1 NBT → DataComponents（`util/NbtHelper.java`）
1.21 删除了 `ItemStack.getOrCreateTag/getTag/setTag`。移植用 **`DataComponents.CUSTOM_DATA`** 承载原 NBT，**完整保留 NBT 键名**（`AmmoCount`/`PrevAmmoCount`/`HeatLevel`/`RechargeCounter`/`IsShooting`…——下游 mod 依赖这些名字）。
`getTag/getOrCreateTag` 返回**实时 tag（`CustomData#getUnsafe()`）**，以维持 1.20.1 的"就地修改"语义。**全局替换规则**把调用点改成了 `NbtHelper.*`（当前 `NbtHelper.` 共 **188 处引用**，见 §9 的统计命令）。

### 5.2 Framework 网络（`network/FrameworkMessageBridge.java` + `PacketHandler.java`）
0.5.5 的网络基于 MrCrayfish Framework。Framework 0.13 用 `StreamCodec` 取代了 `PlayMessage` 基类：
- **49 个消息类原样保留**（`network/message/` 下 22 个 C2S + 27 个 S2C），桥接层用反射把它们的 `decode(FriendlyByteBuf)/encode(X, FriendlyByteBuf)/handle(X, MessageContext)` 适配成 `(StreamCodec, BiConsumer)` 注册三元组。
- `PacketHandler` 由 `tools/gen_packet_handler.py` **生成**（49 条，方向按类名 C2S/S2C 推断）。改消息类后重跑该脚本。
- Framework 0.13 移除了 `registerLoginData` → 登录时改发 `S2CMessageUpdateGuns`（见 `NetworkGunManager.onPlayerLogin`）。
- Framework 的 `MessageContext.getPlayer()` 返回 **`Optional<Player>`**。

### 5.3 能力系统（`init/ModCapabilities.java` + `util/Caps.java`）
Forge 的 `ICapabilityProvider`/`LazyOptional` 全部消失。做法：
- 方块实体保留可空的 `getCapability(Object cap, Direction side)`（参数用 `Object` 是为了让原来的 `cap == Capabilities.X` 比较继续编译），由 `ModCapabilities` 按能力类型注册。
- 物品的匿名 `initCapabilities` → `createEnergyStorage(ItemStack)` 工厂 + `registerItem`。
- 调用点折叠成 `Caps.energyStored/ifPresent/of(...)`。

### 5.4 附魔改为数据驱动
1.21 附魔是**数据包注册项**。产物：
- `init/ModEnchantments.java` 现在是 15 个 **`ResourceKey<Enchantment>`** 常量（原来的 `DeferredRegister` 已删）。
- `data/scguns/enchantment/*.json` 由 `tools/gen_enchantments.py` 从原附魔类提取（rarity/槽位/最高等级/费用公式/互斥）；`#scguns:enchantable/guns`(141 项) 与 `bayonets` 标签同时生成。
- 原 `enchantment/` 包下 17 个类里 **16 个已删除**（附魔变成 JSON）；仅 `CorrodedEnchantment` 保留为**纯静态行为类**（含它的 `LivingIncomingDamageEvent` 钩子）。
- `util/ScEnchants.java`：1.21 的 `Enchantments.X` 是 `ResourceKey`，而 Forge 的 `getDamageBonus`/`getKnockbackBonus`/`getFireAspect`/`getSweepingDamageRatio`/`hasBindingCurse` 全被删除 → 按 **1.20.1 原公式**重建，等级直接从 `ENCHANTMENTS` 组件读（无需 registry access）。

### 5.5 其它已落地的结构性迁移
- **护甲材质** → `data/scguns/armor_material/*.json`（7 个）+ `ModArmorMaterials` 改为 `DeferredHolder<ArmorMaterial, ArmorMaterial>`；生成器 `tools/gen_armor_materials.py`。
- **唱片** → `data/scguns/jukebox_song/*.json` + `Item.Properties.jukeboxPlayable(...)`（`RecordItem` 已删）。
- **配方序列化器** → `common/recipe/LegacyRecipeCodec`（把 `MapLike` 转成 `JsonObject` 喂给**原有 `fromJson`**）+ `ScRecipeSerializer`，6 个序列化器改成 `extends ScRecipeSerializer<X>`。
- **配方输入** → `common/recipe/ContainerRecipeInput`（把机器的 `Container` 包成 1.21 的 `RecipeInput`）。
- **配方条件** → 4 个 `scguns:*_mod_loaded` 自定义条件（其类已在移植中删除）统一改写为 NeoForge 内建的 `neoforge:mod_loaded` + `modid`；数据包条件现已**全部可解析**（`tools/fix_conditions.py` + `tools/survey_conditions.py`）。
- **tick 事件** → `TickEvent.{Client,Player,Level,Server}TickEvent` + `Phase` 判断被折叠成 `.Pre/.Post`（`ClientTickEvent` 在 `client.event` 包）。
- **MobType / DistExecutor / ToolAction / Rarity.create / RenderUtils 等被删的 API** → `util/MobType`、`util/DistHelper`、`CombatHelper`、`util/Constants`（自定义稀有度映射到原版四档，仅有 tooltip 颜色差异）等兼容实现。

### 5.6 主动降级/放弃的兼容（**恢复入口都在 `compat/`**）

| 项 | 现状 | 恢复方式 |
|---|---|---|
| **JEI 界面** | 8 个类已从 git 恢复但**被 `build.gradle` 的 `exclude` 排除出编译**（本体优先） | 移除那 8 行 exclude → 按 JEI 19 迁移（`IRecipeCategory`/`IDrawable`/`RecipeIngredientRole` 包与注册方式都变了，`getAllRecipesFor` 返回 `RecipeHolder`） |
| `soul_fire_d`（灵魂火） | `setSoulFireOnEntity` 与 `FakeSoulFireBlock` 降级为普通点燃；`SoulFiredModCondition` 已删 | **jar 其实已经有了**：`准备的前置/soul-fire-d-neoforge-1.21-6.1.0.jar`（还没放进 `libs/`）。接进去后恢复 `FireManager` 分支 |
| `controllable`（手柄） | `ControllerHandler` 已改为桩（`init/isAiming/isShooting` 恒 false），`GunButtonBindings` 已删 | 加依赖 + 按 1.21 API 重写绑定 |
| `shouldersurfing` | 改成**全反射**（连 `Perspective` 枚举都 `Class.forName` 解析），**无需 jar** | 已可用，不必恢复 |
| `sculkhorde` | `SculkHordeEvents` 已删、注册调用已去 | 加依赖后恢复 |
| `valkyrienskies` | `ProjectileEntity` 的 `RaycastUtilsKt.clipIncludeShips` 分支桩化为原版 `world.clip` | 同上 |
| `Create` 背包罐 | **已接真实 `BacktankUtil`**（有 jar） | — |
| `farmersdelight`（农夫乐事） | 只剩配方 JSON 的 `neoforge:mod_loaded` 条件；`FarmersDelightModCondition` 已删 | **jar 其实已经有了**：`准备的前置/[农夫乐事] FarmersDelight-1.21.1-1.3.4.jar`（还没放进 `libs/`）。这个 mod 没有专门的 helper 类，接上去即可 |
| **4 个自定义配方条件** | `compat/{Create,FarmersDelight,IE,SoulFired}ModCondition` **已删**，原本都是 `ModList.get().isLoaded("<modid>")` | **已用 `tools/fix_conditions.py` 把全部改成 `neoforge:mod_loaded` + `modid`（语义等价、无损）**；重跑 `convert_resources.py` 后必须再跑一次它 |
| `backpacked`、`playerrevive`、`guardvillagers` | 仍缺 jar（`BackpackHelper`/`PlayerReviveHelper` 等已桩化） | 拿到 1.21.1 jar 丢进 `准备的前置/`，用同样的 `compileOnly + localRuntime` 接入 |

> `tools/survey_conditions.py` 可以随时核对数据包条件是否全部可解析（当前：`neoforge:mod_loaded` 428 + `neoforge:not` 6，**没有需要自定义序列化器的了**）。

### 5.7 已记录的语义偏差（可接受，写在这里以免被误当 bug）
- **配方 id**：1.21 的 `Recipe` 不再持有 id（由 `RecipeHolder` 承载），而数据包路径不再把 id 交给序列化器 → 经 codec 构造的配方拿到**占位 id**（`scguns:unknown`）。蓝图保存那块若要用真实 id，需改读 `RecipeHolder.id()`。
- **护甲耐久**：1.21 的 `ArmorMaterial` 只有单一 `durability` 基数（分部位倍率固定为原版 13/15/16/11），与 0.5.5 的 `BASE_DURABILITY{8,12,12,9}` 略有差异。
- **自定义稀有度**：11 个自定义稀有度映射到原版四档（`Constants.java` 有注释对照表），仅 tooltip 颜色不同。
- **paxel**：`ToolAction` 已删，当前的斧/铲交互行为需补 `DataComponents.TOOL`（`Tool.Rule`）才会生效。
- **燃料**：1.21.1 没有可查询的燃料表（`FuelValues` 是 1.21.2 才加的）→ `util/ScFuels` 先问 NeoForge 的 item 钩子，再回退到内置的原版燃料表 + 标签判定。
- **唱片比较器**：原代码给第三个唱片传了 20（超出 0–15），已按 15 夹紧。

## 6. 工具链（`tools/`，59 个文件）

### 6.1 一次性/生成器（改数据后重跑）
| 脚本 | 用途 |
|---|---|
| `convert_resources.py` | 从 **0.5.5 jar** 重放资源：`recipes→recipe`、`tags/items→tags/item`、`structures→structure`、`loot_tables→loot_table`、`forge→neoforge`、`data/forge/tags→data/c/tags`，配方 `result.item→result.id`，`forge:→neoforge:` 条件名。**⚠️ 跑完它之后必须再跑 `fix_conditions.py`**（它会把已删的自定义条件名重新写回来） |
| `fix_conditions.py` | 把 `scguns:{create,farmersdelight,ie,soul_fired}_mod_loaded` 换成 `neoforge:mod_loaded` + `modid`（4 个 `*ModCondition` 类已在移植中删除，留着这些条件会导致配方**加载失败**）。幂等 |
| `survey_conditions.py` | 扫描全部数据包，列出**需要自定义序列化器的条件类型**（期望输出 `(none - good)`）。只统计带 `type` 的加载条件，不会把战利品表的 `condition` 谓词算进来 |
| `gen_packet_handler.py` | 由 `network/message/` 生成 `PacketHandler` |
| `gen_enchantments.py` | 生成 15 个附魔 JSON + 附魔物品标签 |
| `gen_armor_materials.py` | 生成 7 个护甲材质 JSON 并重写 `ModArmorMaterials` |
| `fix_thirdparty_imports.py` | 按依赖 jar 的**真实类表**重映射 GeckoLib/Framework/Curios 导入（GeckoLib 4.6 去掉了 `core` 层级） |

### 6.2 日志分析器（每轮都用）
```powershell
python tools\analyze_errors.py build-logs\compile-109.txt --top 10        # 文件/类别排行
python tools\analyze_errors.py build-logs\compile-109.txt --symbols 20    # 缺失 API 排行
python tools\show_errors.py  build-logs\compile-109.txt "<正则>" 5 --file <文件名片段>
```
两个脚本都会**自动识别 UTF-16 日志**；`show_errors` 的匹配范围包含错误行**后面的上下文行**（`symbol:`/`location:` 都在那里）。

### 6.3 `port_rewrite*.py`（41 个，**幂等**，可重复运行）
这是本移植的主力：每轮"写规则 → 跑 → 编译 → 看日志 → 补规则/回滚"。
⚠️ 它们**都有 AUTHORED 白名单**（跳过 `util/NbtHelper`、`Caps`、`ScEnchants`、`network/*`、`init/ModCapabilities` 等我手写的文件），否则会把兼容层自己的 javadoc 也重写掉——**加新脚本时务必照抄这个白名单**。
⚠️ 新增规则后请**至少跑两次**验证幂等（第二次应为 0 改动）。

### 6.4 定点修复脚本
`repair_tooltips.py`、`repair_level_location.py`、`repair_recipe_holder.py` —— 都是"某次替换模板写错后的一次性回滚器"，可作模板参考。

### 6.5 加载期静态审计（编译通过之后才用得上，**都是 0 才算干净**）
编译清零并不意味着能加载：NeoForge 21.1 的加载期检查比 Forge 严格得多，本移植有 10 类问题
**只在实跑时才炸**。这七个脚本把这些检查变成静态可跑，避免"一次崩溃只暴露一个"的循环：

| 脚本 | 查什么 | 对应崩溃信息 |
|---|---|---|
| `audit_subscribers.py` | `@EventBusSubscriber` 注解所在的那个类**自己**有没有 handler、是否 static；并标出只跑客户端的 | `class X has no @SubscribeEvent methods, but register was called anyway`（`RangeFinderItem` 就是这类：注解同时挂在**外层类**和**内部 handler 类**上，按文件 grep 查不出来） |
| `audit_bus_registrations.py` | 显式 `EVENT_BUS.register(...)`：无 handler / static-instance 不符 / 重复注册；**实参是变量时反解其声明类型，解不出来一律报错而不是跳过** | 同上；`Expected @SubscribeEvent method ... to NOT be static`（`ModelOverrides.register(model)` 就是被旧版脚本静默跳过的） |
| `audit_dist_safety.py` | 客户端类型（`net.minecraft.client.*`）出现在会被专用服务器扫描的方法签名里 | `Attempted to load class net/minecraft/client/Minecraft for invalid dist DEDICATED_SERVER` |
| `audit_abstract_events.py` | 监听**抽象**事件类（须改成 `.Pre`/`.Post`） | `Cannot register listeners for abstract class ...` |
| `audit_unsafe_casts.py` | 对 `event.getX()` 的强制转换没有 `instanceof` 守卫 | `ClassCastException: ItemEntity cannot be cast to LivingEntity`（`EntityTickEvent` 对**所有**实体触发，不能当成 Player/LivingEntity） |
| `audit_mixins.py` | 15 个 mixin 的 `@Mixin` 目标与 0.5.5 是否一致、`method=` 注入点在 1.21.1 源码里是否还存在 | 客户端启动期 mixin 注入失败 |
| `fix_loot_functions.py` | 战利品函数 id 是否仍存在于 1.21.1（`--write` 可修） | 数据包解析失败 → 该实体**完全不掉落** |

另外几个本轮新增且常用的：
- `javac_check.py` —— 用 JDK 21 javac 直接编译全部源文件，**秒级**（gradle 一轮要几十秒到几分钟）。
- `round.py` / `dump_errors.py` / `group_errors.py` / `root_causes.py` —— 编译轮的日志汇总、按目录分组、按符号找跨包根因。
- `verify_message_shapes.py` —— 静态验证 48 个网络消息类都满足 `FrameworkMessageBridge` 的反射契约
  （它每类只解析一次，不满足就在启动时抛异常）。

> **专用服务器通过 ≠ 客户端通过**。客户端独有的崩溃源（`value = {Dist.CLIENT}` 的订阅者、
> mixin、渲染/模型注册）在 `runServer` 里根本不会执行——`RangeFinderItem` 就是这么漏过去的。
> 改动客户端相关代码后，**至少要重跑 `audit_subscribers.py` 与 `audit_mixins.py`**。

## 7. 血泪教训（**强烈建议先读这一节再动手**）

这个会话里**每一次错误数异常暴跌都对应一次编排事故**：

| 事故 | 症状 | 根因 | 教训 |
|---|---|---|---|
| 误删 16 个界面的 `render` | 错误数 576 → 42 | 规则按**方法签名**匹配，而 `AbstractSelectionList.render` 与 `AbstractContainerScreen.render` 签名相同 | **按签名删除方法前，先确认目标类的继承链**；删除类成员永远优先用"平衡括号 + 类上下文"，不要用裸签名 |
| 替换串里写了 `\1` 却没用 `re.sub` | 16 个文件被写入字面量 `\1`，编译中断（错误数 168） | 手工拼接替换串时误用正则反向引用 | 自写的替换函数用 **`@N`/`@A` 这类自定义占位符**，不要用 `\1` |
| `LevelLocation.create(...)` 模板多一个 `)` | 16 处调用提前闭合 | 模板把参数列表也闭合了 | 改调用形态时，模板要么保留原参数列表，要么用平衡括号显式重建 |
| 又一个 `\1` 字面量（recipe holder） | 14 个文件 | 同上 | 同上 |
| 签名凭记忆写错（`appendHoverText` 的 `Consumer` vs `List`） | 19 处返工 | 1.21.1 实际仍是 `List<Component>`，只把 `Level` 换成 `Item.TooltipContext` | **改签名前先 `javap`**：`javap -cp build/moddev/artifacts/neoforge-21.1.249-merged.jar <类>`，这是本机的 API 真值来源 |
| 幂等性缺失 | 第二次运行规则时自伤（如 `Caps.ifPresent(Caps, ...)`、`RegistryRegistryFriendlyByteBuf`） | 规则匹配到了自己刚生成的文本 | 每加一条规则，**跑两次**确认第二次 0 改动 |

其它实战要点：
- **PowerShell 里的内联 python 极容易因引号/转义出错**（本会话踩了 5 次以上）。**写脚本文件再执行**，不要用 here-string 传正则。
- 反编译产物里有**反编译痕迹**需要清理：record 里的 `super();`、多余的 `@NotNull`、`Mode.QUAADS` 拼写、裸 `List` 强转（导致 lambda 目标类型退化成 `Object`）。
- **级联错误**很常见：先找"基类/接口改名"这类根因（例：`AbstractGlassBlock→TransparentBlock` 一处改动清掉 20 个错误），不要逐个修调用点。
- 有些 API 是**混合**的：`SoundEvents` 只有唱片相关常量是 `Holder<SoundEvent>`，`Attributes`/`MobEffects` 则全部是 Holder。**别一刀切加 `.value()`**（本会话因此把 940 涨到 962，回滚后按编译日志逐点加才对）。

## 8. 下一步（建议顺序）

编译与加载这两关已经过了（见 §2）。按价值排序：

1. **客户端启动冒烟测试**（唯一没做过的验证）：`build/libs/scguns-0.5.5.1.jar` 连同
   `libs/` 里的三个必需依赖（`framework-neoforge-1.21.1-0.13.11`、`geckolib-neoforge-1.21.1-4.9.3`、
   `curios-neoforge-9.5.1+1.21.1`）放进客户端 `mods/`。重点看：mixin 是否注入、GeckoLib 模型是否加载、
   JEI 的 6 个分类是否出现、HUD 是否正常。**注意**：客户端与专用服务器的注册路径不同，
   有三处重复事件注册（§10.4）在客户端会更明显。
2. 接上 `准备的前置/` 里现成的两个 jar：`soul-fire-d-neoforge-1.21-6.1.0.jar`、
   `FarmersDelight-1.21.1-1.3.4.jar`（去掉中文前缀放进 `libs/` 即自动生效，`build.gradle` 的
   fileTree 会接上），然后恢复 `FireManager` 的灵魂火分支（§5.6）。
3. 收 §10 的偏差项，尤其 **§10.1 护甲贴图**（8 种护甲现在都会显示紫黑格）与
   **§10.2 抢夺加成丢失**（3 种弹药的玩法缺失）。
4. 玩法回归：开火/装填/热度、蓝图、护甲、附魔、机器配方、炮塔、外骨骼（注意 §5.7 的语义偏差）。

### 8.1 这一轮"从 496 到 0"是怎么做的（可复用的方法论）

- **别逐个修调用点，先找根因**。496 个错误里最高频的符号只占 11 个，所以用了 11 个并行
  子代理按**目录切分**（互不重叠）分头清，每个都拿到 API 真值路径与设计约束。
- **关键字面 API 真值**：`.refs/nf-src` 是解出来的 NeoForge 21.1.249 **源码**（7106 个 .java），
  比 `javap` 猜签名可靠得多。提取方式见 §9。
- **"能不能编译"之外还有"能不能加载"**。编译清零后，专用服务器实测又暴露了 7 类
  **编译期看不出来**的 1.21 严格化问题（§10.5 列出了全部）。这类问题必须靠实跑或静态审计发现，
  不要以为编译通过就结束了。
- **写规则脚本要带自测**。本轮 6 个 `port_rewrite4x.py` 里有两个的自测当场抓出了规则自身的 bug
  （捕获组用错、注释里出现 `@SubscribeEvent` 导致 import 删不掉），避免了静默改坏上百个文件。

## 9. 每轮的验证清单

### 9.0 开发环境本身的两个坑（2026-09-27 实测，省下几轮开服时间 ✓）

* **`libs/prometheus-*.jar` 会把实体创建整个搞崩** ✓：dev 世界里它抛
  `ClassCastException: <任意实体> cannot be cast to ...FireTypeSynched` ✓（ItemEntity / Pillager / Guard 全都中招 ✓）
  ⇒ `summon` 直接抛异常 ✓、事件处理器被中断 ✓（本轮探针就是这样"什么都没输出"的 ✓）。
  绕法：`gradlew runServer -PnoIntegrationRuntime=true` ✓（这条会**排除 libs 里所有集成 mod** ✓），
  需要测的 mod（如 `guardvillagers`）临时放进 **`run/mods/`** ✓ —— 那里是 dev 的普通 mods 目录 ✓，
  且**已经有一个 `scg2_maid_compat-*.jar`** ✓（早前会话放的 ✓，别重复放同名 mod ✓）。
  ⚠️ 记得**用完删掉** ✓：libs 与 run/mods 同时存在同一个 mod = 重复加载 ⇒ 崩 ✓。
* 用上面这套（`-PnoIntegrationRuntime` + `run/mods`）时**偶发** `MixinApplyError: curios.neoforge.mixins.json:MixinLivingEntity` ✗
  一次 ✓（同一套参数上一次是好的 ✓）⇒ 属 dev 环境的抖动 ✓，重跑一次即可 ✓，与本 mod 无关 ✓。

### 9.1 测试靶：**无限时长的抗性提升 5**（玩家给的配方，2026-09-26 实测确认 ✓）

要"打不死、但又能被打"的靶子时**不要用 `Invulnerable:1b`** ✗ —— `LivingEntity.canBeSeenAsEnemy()` 会拒绝无敌生物 ✓
⇒ **任何 mob 都不会把它当目标** ✓（本轮就因此白跑了两趟探针 ✓）。用**抗性提升 5（amplifier 4，100% 减伤）+ 无限时长** ✓：

```
summon minecraft:pillager ~ ~ ~ {NoAI:1b,Silent:1b,PersistenceRequired:1b,active_effects:[{id:"minecraft:resistance",amplifier:4,duration:-1,show_particles:0b,show_icon:0b}]}
```

实测三条同时成立 ✓（`[SCGUNS-TD]` 探针，读完即删 ✓）：

```
dummy summoned: health=24 effects=[effect.minecraft.resistance x 5, Duration: infinite, Particles: false, Show Icon: false]
canBeSeenAsEnemy=true                       ← 关键：仍是"敌人"，守卫/怪物会正常锁定它 ✓
1000 damage: hurt()=true health 24 -> 24    ← 伤害流程真的走了、被 100% 减伤吃掉 ⇒ 免疫但不无敌 ✓
```

* `duration:-1` = **无限** ✓；`amplifier` 从 0 起算 ✓ ⇒ 等级 5 = `amplifier:4` ✓。
* `NoAI:1b` 只影响它自己不动 ✓（要它反击就去掉 ✓）；`Silent:1b` 少刷屏 ✓。
* 好处：**伤害事件链仍然会触发** ✓（`hurt()` 返回 true ✓）⇒ 测"受伤/减伤/友伤拦截"这类逻辑时靶子是活的 ✓；
  而 `Invulnerable` 连 `hurt` 都不进 ✗，测不出东西 ✓。
* 引申：给目标加血用 **`minecraft:generic.max_health`** ✓（1.21.1 就是这个名字 ✓；写成 `minecraft:max_health` 会被
  `Ignoring unknown attribute` 静默忽略、血还是 20 ✗ —— 本轮踩过 ✓）。

**秒级全量编译**（比 gradle 快一个数量级，本轮迭代的主力）：

```powershell
python tools\javac_check.py           # 用 JDK 21 javac 直接编译全部 989 个文件
# 依赖 build-logs\compile-classpath.txt，由下面这条一次性生成：
$env:JAVA_HOME='D:\jdk-21.0.3'
cmd /c "gradlew.bat printCompileClasspath --console=plain"
```

**四项静态审计**（都应为 0；它们覆盖的是编译通过但*加载*会崩的问题）：

```powershell
python tools\audit_bus_registrations.py   # 事件总线注册：无 handler / static-instance 不符 / 重复注册
python tools\audit_dist_safety.py         # 客户端类型泄漏进服务端会被扫描的方法签名
python tools\audit_abstract_events.py     # 监听抽象事件类（须改 Pre/Post）
python tools\fix_loot_functions.py        # 战利品函数 id 体检（1.21 删掉了 looting_enchant / set_nbt）
```

**出 jar 与实测加载**：

```powershell
cmd /c "gradlew.bat clean build --console=plain > build-logs\build-NN.txt 2>&1"
cmd /c "gradlew.bat runServer --console=plain > build-logs\server-NN.txt 2>&1"   # 需 run\eula.txt
# 判定：日志出现 "Done (…)! For help, type" = 通过；
#       并确认 "Couldn't parse element" 计数为 0、无 scguns 相关 ERROR/FATAL。
# ⚠️ runServer 会一直挂着：先确认上一轮的服务端进程已退出（否则 run\logs\latest.log 被占用，
#    下一次启动会在启动阶段报 IOException）。
```

**规则脚本一律要求幂等**（再跑一次为 0 改动），且**新增脚本必须带 `--selftest`**。

文档里所有数字都可自证，交接时若对不上就用这组命令刷新：

```powershell
python tools\javac_check.py | Select-Object -First 5              # 编译错误数 + 文件数
python tools\analyze_errors.py build-logs\compile-109.txt --top 0  # 接手时的基线（496）
(Get-ChildItem src\main\java -Recurse -File -Filter *.java).Count  # 源码数（989）
(Get-ChildItem src\main\resources -Recurse -File).Count            # 资源数（6405）
(Get-ChildItem tools -File).Count                                  # 工具数
```

**API 真值优先用源码**（比 javap 更完整，解包命令一次性）：

```powershell
Copy-Item build\moddev\artifacts\neoforge-21.1.249-sources.jar .refs\nf-src.zip -Force
Expand-Archive -Path .refs\nf-src.zip -DestinationPath .refs\nf-src -Force
# 之后直接读 .refs\nf-src\net\minecraft\...\X.java；.refs/ 已加入 .gitignore
javap -cp build\moddev\artifacts\neoforge-21.1.249-merged.jar net.minecraft.world.item.Item
# 全量类名表缓存在 build-logs\jarclasses.txt
```

## 10. 已知偏差与遗留问题（编译/加载都过了，但这些还没做）

按影响排序。**每一条都注明了是"0.5.5 本来就有的"还是"移植造成的"**，别误当成新 bug。

### 10.1 护甲材质原本**根本没注册**（已修）— 移植造成，判断错了版本
**1.21.1 的 `ArmorMaterial` 仍是 built-in registry**（`BuiltInRegistries.ARMOR_MATERIAL =
registerSimple(Registries.ARMOR_MATERIAL, ArmorMaterials::bootstrap)`），**数据驱动是 1.21.2 才有**。
移植按 1.21.2 的做法写成 `DeferredHolder.create(Registries.ARMOR_MATERIAL, id)`（**永不绑定**）
＋ `data/scguns/armor_material/*.json`（1.21.1 **从不读**），于是任何读取都抛
`NullPointerException: Trying to access unbound value: ... scguns:treated_brass`。

已按 1.21.1 正确做法重写 `init/ModArmorMaterials.java`：真 `DeferredRegister` + 在
`ScorchedGuns` 里注册；数值取自 0.5.5 枚举，**按槽位显式传参**（顺序是
`HELMET, CHESTPLATE, LEGGINGS, BOOTS`，即 `ArmorItem.Type` 的 ordinal 序；这是本轮
用"胸甲 ≥ 护腿"这一原版恒定规律 + 原版 `BASE_DURABILITY` 比值两条证据定的，
参照工程用的是转置映射，会把 3 套的护腿画得比胸甲厚）。失效的 8 个 JSON 已删除。

顺带修了耐久：**1.21.1 的 `ArmorItem` 不再从材质取耐久**，必须
`Properties.durability(type.getDurability(factor))`（原版写法），移植用 `new Properties()`
导致护甲耐久为 0。`tools/port_rewrite49.py` 给 35 处护甲物品补上了。

> **护甲贴图不用动**：1.21.1 的 `ArmorMaterial.Layer.resolveTexture()` 生成的是
> `textures/models/armor/<name>_layer_1.png` / `_layer_2.png`（`textures/entity/equipment/...`
> 是 1.21.2 的路径）。而本 mod 的护甲由自己的 GeckoLib 渲染器绘制，贴图放在
> `assets/scguns/textures/armor/*.png` —— **与参照工程 1.21.1 移植完全一致**，保持原样。

### 10.2 三种弹药的抢夺加成丢失（玩法缺失）— API 移除，移植无法保留
0.5.5 里 `BeowulfProjectileEntity`（+3）、`GibbsRoundProjectileEntity`（+4）、
`TurretProjectileEntity`（+4，仅 gibbs 弹）各有一个 `@SubscribeEvent onLootingLevel(LootingLevelEvent)`。
**NeoForge 21.1.249 没有 `LootingLevelEvent`**，且它的 `LivingDropsEvent` 已不再携带可修改的
looting level（javadoc 里还写着 `#lootingLevel`，但字段已删）。
处理：`tools/port_rewrite47.py` 删掉了悬空的注册（保留注册会让加载崩），
**加成本身没有恢复**。要恢复需改用全局战利品修饰器（global loot modifier）。

### 10.3 画作 `the_collective` 的贴图是 0 字节 — **0.5.5 本来就有**
`assets/scguns/textures/painting/the_collective.png` 是**空文件**（0 字节），
已核对 0.5.5 原 jar：**原版就是这个样子**。本轮只修了尺寸单位问题：
1.21 的 `PaintingVariant` width/height 是**方块数**且限制 1..16，而 0.5.5 的 JSON 写的是
`64/32`（像素），会让整个 registry 加载失败（本轮实测崩在
`Value must be within range [1;16]: 32`）。已改为 `4/2`（贴图本就该是 64×32 px）。

### 10.4 三处重复的事件注册（处理器会跑多次）— **0.5.5 本来就有**
`audit_bus_registrations.py` 会列出：
- `PlayerModelHandler` 在 `ClientHandler` 里注册了**两次**（0.5.5 原码同样两行）；
- `BulletTrailRenderingHandler` / `HUDRenderHandler` 在 `ScorchedGuns` 与 `ClientHandler` 各注册一次
  （且两者还带 `@EventBusSubscriber(value = Dist.CLIENT)` 自动注册）。
NeoForge 不报错，且**与 0.5.5 行为一致**，所以本轮刻意保留未改。若客户端实测发现 HUD/模型
重复绘制，就从这里入手。

### 10.5 容器类方块实体没有注册 `ItemHandler.BLOCK` — 移植造成（福雷行为差异）
`init/ModCapabilities` 没有给 `AMMO_MODULE` / `AMMO_BOX` / `SHELL_CATCHER_MODULE`
（都是 `RandomizableContainerBlockEntity`）注册物品能力。Forge 会自动为任何 `Container`
方块实体暴露 `ITEM_HANDLER`，NeoForge 只认显式注册，**所以漏斗/管道拉不走弹药箱里的东西**。
代码内路径已被 `Caps.itemHandler(...)` 的 `Container` 回退覆盖，但外部（漏斗、其他 mod）不行。
补法（这三个类**没有** `getCapability(Object, Direction)`，不能用那个泛型助手）：
```java
event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
        ModBlockEntities.AMMO_BOX.get(), (container, side) -> new InvWrapper(container));
```

### 10.6 客户端未做启动冒烟测试 — 验证空白
无显示环境。已用 §6.5 的三项审计覆盖客户端侧的机械性失败，但 mixin 注入、GeckoLib 渲染、
JEI 分类实际注册**只能在客户端实测确认**。

### 10.7 其它已知语义偏差
见 §5.7（配方 id、稀有度、paxel、燃料、唱片比较器）与
`world/ViventrumEntity`、`TheMerchantEntity` 的存档格式变化（其 worker 报告里有细节：
旧版 `Offers` NBT 与 `buy` 为 `ItemStack` 的老存档不再可读，会回退到重新初始化交易）。
护甲耐久已在 §10.1 修复（1.21.1 改为由物品自身 `Properties.durability` 提供）。

**另有 1 处"按玩家要求有意偏离 0.5.5"**：Sulfurhead 原本只受玩家伤害，玩家要求去掉
（§23.5），现与普通怪物一致 —— 这不是移植漏洞，回滚方法写在同节。

### 10.8 20 处 `event.setCanceled(true)` 被丢（已修）— 移植造成，**影响面很大**
0.5.5 全树有 **24** 处 `setCanceled(true)`，移植版一度只剩 **2** 处（`GunMobFriendlyFire` 的），
即 **20 处事件取消被某个重写脚本删掉了**。取消丢失意味着原本被抑制的行为全部恢复：

- `GunEventBus`(10)：枪快损坏 / `reload_stop` 动画中 / 正在装填 / 举盾且单手持枪 /
  `DrawnTick < 15`（抽枪未完成）/ 能量枪没电 / 空气枪没气 / 水下枪型不符 /
  枪损到 `maxDamage-1` / 卡壳判定 —— **这些本该阻止开火的判定全部失效**。
- `ShootingHandler`(4)：持枪攻击/单手+副手剑/副手分支/对着可交互方块开镜时的输入取消。
- `CrosshairHandler`(2)：ADS 时与自定义准心时抑制原版准心。
- `ExoSuitFlightHandler`(2)：落地保护窗口内、以及喷气背包下降时的摔落伤害取消。
- `GunRenderingHandler`(2)：**第一人称手部渲染未取消** —— 用户实测表现为
  "枪渲染两次 + 多出一条模型手臂"（原版会额外画出玩家手臂与手持物品）。

处理：以 0.5.5 逐处恢复（含原有的 `return;`），核验过每个事件在 1.21.1 中确实
`implements ICancellableEvent`。现在计数 22 = 18 恢复 + 2 本就在 + 2 无关。
**两处不改**：`DishesEventHandler` / `RockPickupEventHandler` 的 `ItemEntityPickupEvent.Pre`
在 1.21.1 **不是**可取消事件，只有 `setCanPickup(TriState.FALSE)`，移植写法正确。

### 10.9 `ItemRenderer#render` 的分派规则，以及那个 `NONE` 回退渲染

> **修订记录**：本节最初把"GUI 里多出手臂 / 枪画两遍"归因于下面这个 `NONE` 回退渲染。
> 后续实测与源码核对证明**归因错误**，已改正。真正的两处原因见 §10.9.2。保留本节是因为
> 其中关于 `ItemRenderer` 分派规则的事实是验证过的，而且 §10.9.3 的隐患仍然存在。

#### 10.9.1 已验证的机制

`GunRenderingHandler.renderGun` 结尾（与 0.5.5 逐字一致）会调

```java
Minecraft.getInstance().getItemRenderer().render(stack, ItemDisplayContext.NONE, false, poseStack, ...);
```

**1.21.1 的 `ItemRenderer#render` 只在 `!model.isCustomRenderer()` 时才自己画模型；否则直接把
绘制交给该物品的 BEWLR，并且原样传下去同一个 display 上下文**：

- `.refs/nf-src/.../entity/ItemRenderer.java` 第 125 行 `if (!p_model.isCustomRenderer() && ...)`，
  第 155-157 行 `else { IClientItemExtensions.of(itemStack).getCustomRenderer().renderByItem(itemStack, displayContext, ...); }`
- 枪械物品模型是 `"parent": "builtin/entity"`，而 `BuiltInModel.isCustomRenderer()` **恒为 true**
  （`.refs/nf-src/.../model/BuiltInModel.java` 第 51 行）。

所以"BEWLR 会被带着 `NONE` 调用"这一句本身是事实。

#### 10.9.2 但它不是那两个症状的原因（原结论已推翻）

物品栏（GUI）里那条路径**根本不经过 `renderGun`**：动画枪的 BEWLR 是 GeckoLib 的
`AnimatedGunRenderer`（`item/animated/AnimatedGunItem.java` 第 1047-1053 行
`getCustomRenderer()`），不是 `GunItemStackRenderer`。而 `AnimatedGunRenderer.renderByItem`
**从不调用 `renderGun`/`renderWeapon`/`ItemRenderer.render`**（全文只用到
`getItemRenderer().getModel(...)`），因此 GUI 只是
`render(GUI) → renderByItem(GUI)` 一次，没有二次进入。`GunItemStackRenderer` 只服务于
非动画的 `GunItem`。

用户实测的三个症状真正的原因是：

1. **枪渲染两次**：`GunRenderingHandler.onRenderOverlay` 丢了两处 `event.setCanceled(true)`
   —— 见 §10.8。原版那条手部渲染没被取消，于是原版手臂 + 手持物品又画了一遍。
2. **物品栏里多出一条手臂 / 手臂不是玩家皮肤 / 未安装的配件照样渲染**：
   `AnimatedGunRenderer.renderRecursively` 的形参仍是 0.5.5 时代的
   `float red, float green, float blue, float alpha`，而 GeckoLib 4.6+ 把这个钩子改成了
   单个 `int renderColor`。**签名不匹配 → 这个 `@Override` 静默失效 → 整个方法成了死代码**，
   GeckoLib 的默认实现接管：枪模型自带的 `left_arm`/`right_arm` 骨骼在**所有** display 上下文
   都被画出来（GUI 里那条多余手臂），骨骼可见性判断（含配件骨骼与 arm 骨骼的隐藏）全部失效，
   而唯一会画玩家皮肤手臂的 `renderPlayerArms` 也从不执行。

`javac` 无法发现第 2 类问题（签名漂移不是编译错误），所以**凡是"本该覆写父类/接口"的方法
都必须带 `@Override`**，让编译器来保证。这是本轮最有价值的教训。

#### 10.9.3 保留 `NONE` 回退渲染的理由与遗留隐患

**保留**：对动画枪来说 `renderGun` 里第二个 `if`
（`!(stack.getItem() instanceof AnimatedGunItem) || display != 第三人称…`）在第一人称为真，
于是 `render(NONE)` → `renderByItem(NONE)` → `AnimatedGunRenderer` 把 `NONE` + 第一人称相机
映射成 `FIRST_PERSON_RIGHT_HAND` → 画出枪。**这是第一人称唯一画出枪的路径**
（同一个 `onRenderOverlay` 已经把原版那遍取消了），且参照工程
`E:\mod\SG2-1.21\ScorchedGunsNeoforge-main` 在同一位置的写法完全一致。删掉它第一人称就没枪了。

**隐患（当前不可达）**：若某个附属模组注册一个**非动画**的 `new GunItem(...)`，它的 BEWLR 是
`GunItemStackRenderer`，于是会
`renderByItem(NONE) → renderWeapon(NONE) → renderGun(NONE) → render(NONE) → renderByItem(NONE) → …`
**无限递归 → StackOverflowError**。本仓库当前**不可达**：全源码树 `new GunItem(` 匹配数为 0
（0.5.5 与本移植注册的枪全是 `AnimatedGunItem`），`GunItem` 虽不是抽象类但无人直接实例化。
真要修就在 `renderGun` 里加一个重入标志（进入时置位、绘制完清位，标志为真时直接 return）。

---

# 11. 数据层（`data/**/*.json`）—— 编译和服务端启动都查不出来的一整层

这一节是**新发现的一整类缺陷**：`gradlew build` 通过、`runServer` 打出 `Done`、
所有静态审计为 0，但**数据文件在加载时被静默丢弃**或**条件判断整个失效**。
入口是服务端日志里的 `Parsing error loading recipe <id>` 行——

> **每轮都要数这一行。** 它不是警告，是一条数据条目被丢掉。
> `python tools\group_recipe_errors.py build-logs\server-NN.txt` 分组，`tools\list_recipe_errors.py` 逐条列出。

本轮把 **206 条被拒 → 30 条**（剩下 30 条全是可选跨模组配方，另见 §11.5）。

## 11.1 `"conditions"` 这个键名在 1.21.1 **根本不生效**（影响最大，已修）

**432 处**条件判断全部是空转的。NeoForge 读取条件用的字面键是 `neoforge:conditions`：

- `ConditionalOps.DEFAULT_CONDITIONS_KEY = "neoforge:conditions"`
  （`.refs/nf-src/.../common/conditions/ConditionalOps.java:54`），
  `ConditionalDecoder` 就是拿这个键去 `inputMap.get(...)`（同文件 205 行）。
- `RecipeManager` **先**解 `Recipe.CONDITIONAL_CODEC`、**再**解配方本体
  （`.refs/nf-src/.../world/item/crafting/RecipeManager.java:60`），条件不满足就
  `Skipping loading recipe ... as its conditions were not met`（67 行）静默跳过。

本移植**全部**写成 `"conditions"`（1925 个数据文件里 708 个含该键），于是
"仅当加载了 create / mekanism / createoreexcavation / immersiveengineering 时才注册"
这类门禁**一条都没生效**：模组不在时配方照样解析、引用不存在的物品、然后报错。

**反例证据**：`data/scguns/recipe/create/charging/charged_amethyst_shard.json` 明明写了
`conditions: [{mod_loaded: createaddition}]`，日志里仍然报
`Unknown registry key ... createaddition:charging`——说明该条件没有被读取。

**判据（关键，别搞反）**：只把**数组元素全都带 `"type"` 键**的 `conditions`改名。
原版战利品条件用的是 `"condition"`（如 `{"condition": "neoforge:loot_table_id"}`），
**必须保持 `"conditions"` 不变**。全树 432 个是前者、198 个是后者，**0 个混用**。

脚本：`tools/fix_data_1211.py`（含 `--selftest`）。参照工程用 `neoforge:conditions` 419 处，可交叉验证。

## 11.2 标签目录是 1.20.1 的 `tags/items` + `tags/blocks`（已修）

1.21 的物品/方块标签目录是**单数** `tags/item`、`tags/block`：

- `Registries.elementsDirPath()` 返回 `"tags/" + prefixNamespace(key.location())`
  （`.refs/nf-src/.../core/registries/Registries.java:256`），物品注册表 key 是 `minecraft:item`。

本移植 `data/c/tags/items/**` 与 `data/c/tags/blocks/**` 是 **1.20.1 Forge 的布局**，
于是**自己定义的整套 `c:` 约定标签一个都没加载**。已 `git mv` 到单数目录。
（注意 `tags/worldgen/biome` 本来就是对的；`scguns/tags/item`、`minecraft/tags/item` 等也本来就是单数。）

## 11.3 `neoforge:` 标签命名空间在 1.21 已经不存在（已修，105 处）

NeoForge 21.1.249 提供 **243 个 `data/c/tags/item/...`**，`data/neoforge/tags/item/` 只有 **2 个**；
Mekanism 提供 164 个 `c:`、**0 个 `neoforge:`**。即约定命名空间已从 `neoforge:`/`forge:` 变成 `c:`。

本移植配方里 105 处写 `neoforge:dusts/...`、`neoforge:ingots/...` 等，**指向没人定义的标签**：
这类配方**能加载、但永远做不出来**（材料为空），服务端日志**一声不响**。

脚本 `tools/fix_tag_refs.py`（含 `--selftest`），表是**逐条核对过的**，不是无脑换前缀——
有两条连路径也改了：`neoforge:cobblestone/normal` → `c:cobblestones/normal`、
`.../deepslate` → `c:cobblestones/deepslate`。脚本会把**任何未映射的遗留引用**报出来并非零退出，
所以不会漏。`minecraft:` 标签是原版标签，**不要动**。

## 11.4 Create 6 改了两个字段名（已修，164 个文件）

| 旧 (Create 5 / 1.20.1) | 新 (Create 6 / 1.21.1) |
|---|---|
| `acceptMirrored` | `accept_mirrored` |
| `transitionalItem` | `transitional_item` |
| `result`/`results`/`transitional_item` 里的 `{"item": …}` | `{"id": …}` |

`key`/`ingredient`/`ingredients` 里的 `{"item": …}` 是**材料编解码器**，**保持 `item`**。

**这 138 个 `create:mechanical_crafting` 就是全部枪械的制作配方**，26 个
`create:sequenced_assembly` 是弹药生产线——本轮修好的正是这条主线。

另：`create:filling` 的流体材料要写成
`{"type": "neoforge:single", "amount": n, "fluid": "…"}`（原来少了 `type`）。

## 11.5 还没修完的 30 条：全是**可选跨模组**配方

都是 1.21 的模组改了自家 JSON 字段名，需要按各模组 jar 反推 schema，与本移植无关：

| 类别 | 条数 | 症状 |
|---|---|---|
| Mekanism 10.7 | 15 | 要 `chemical_input` / `item_input` / `per_tick_usage` / `extra_input`，物品栈要 `id` |
| CreateOreExcavation 1.6.8 | 8 | `ore_vein_type` 要 `amountMultiplierMax`/`Min` + `finite`；`drilling` 要 `veinId`（现在是 `vein_id`） |
| ImmersiveEngineering 12.4.2 | 7 | `result.base_ingredient` → 要 `basePredicate` |

（8 条 CreateOreExcavation 在 `data/createoreexcavation/recipe/...`，不在 `scguns` 命名空间下。）

这些配方**只在这些模组装了的时候才有意义**；修好 §11.1 之后，模组不在时它们会被正确跳过，
不再刷错误日志。**注意**：这 3 个模组在用户的测试实例里都装了，所以这 30 条会真实出现。

## 11.6 一条真实的内容 bug：`jr_wristbreaker` 定义了没用到的键

Create 6 把"`key` 里定义了但 `pattern` 里没用到"从警告升级成**报错**：
`Key defines symbols that aren't used in pattern: {C}`。该配方于是整条被丢弃。
处理：删掉没用到的 `C`（`minecraft:planks`）——**不改动 pattern，即不改变配方语义**。
（**参照工程有同样的 bug**，说明这处不能拿它当依据。`category` 则相反：见下。）

## 11.7 `category` 的值**不用改**——别被 `misc` 误导

参照工程把 `category` 都写成 `misc`，但 1.21.1 的 `CraftingBookCategory` 只有
`building/redstone/equipment/misc`（`.refs/nf-src/.../CraftingBookCategory.java:12-15`），
而本移植有 `ammo`(13) / `throwable`(9) / `dirt`(2) 这些"非法"值，**却没有任何报错**。
原因：`CODEC = StringRepresentable.fromEnum(...)`，`EnumCodec` 有
`byName(name, defaultValue)` 这种**宽容查找**（`StringRepresentable.java:84`），未知值回落到默认。

**结论**：这是查出来的**假阳性**，不要去"修"。只有顺路改的那两个
`organic_compost_guano*.json`（它们的条件本来也写错了模组，见 §11.8）顺手改成 `misc`。

## 11.8 条件写错模组、以及 `neoforge:single`

- `organic_compost_guano.json` / `_2.json`：材料与产物都来自 **farmersdelight**，
  条件却写成 `modid: create`。已改为 `farmersdelight`（参照工程一致）。
- `create/diamond_steel_filling.json`：条件只门禁 `create`，却用
  `create_enchantment_industry:experience` 流体。已**追加第二个条件**
  （条件数组是"全部满足"，可以并列），并把流体改成 `neoforge:single` 写法。

## 11.9 这一节新增的工具（都在 `tools/`，可重复运行）

| 工具 | 作用 |
|---|---|
| `group_recipe_errors.py` | 把服务端日志的拒收条目**按原因分组** |
| `list_recipe_errors.py` | 逐条打印 `<id> <错误摘要>` |
| `fix_data_1211.py` | §11.1 + §11.4 的迁移（幂等，`--selftest`） |
| `fix_tag_refs.py` | §11.3 的标签重映射（幂等，`--selftest`，未映射即非零退出） |
| `scan_data_latent.py` | 扫 `category` 与遗留标签命名空间（找**日志看不见**的） |
| `scan_tag_namespaces.py` | 标签"引用了但没人定义"的全量比对 |
| `c_tags.py` | 列出各 jar 实际提供的 `c:` 标签，用来查现代名称 |
| `_probe_roundtrip.py` | 一次性探针：确认 JSON 往返是否保格式（370/387 保真，可放心做结构化改写） |

## 11.10 标签加载失败（已修，6 个坏标签 / 4 个根因）

服务端日志里 `Couldn't load tag <tag> as it is missing following references:` 意味着
**整个标签没加载**——依赖它的配方材料/附魔表/modd 兼容项都会静默失效。
`tools/list_tag_failures.py` 按根因分组（一条缺失引用常常连带打坏好几个标签）。

| 根因 | 后果 | 修法 |
|---|---|---|
| `scguns:anthralite_knife` | 打坏 `c:tools`、`c:tools/knives`、`farmersdelight:tools/knives`，再连带打坏 IE 的 `immersiveengineering:toolbox/tools` | 该物品**只在装了 FarmersDelight 时才注册**（`ModItems.registerItems()` 里 `if (ScorchedGuns.farmersDelightLoaded)` + 反射构造），所以引用要写成 `{"id": …, "required": false}` |
| `#c:glass`（在**方块**标签里） | 打坏 `scguns:fragile` | 1.21 约定里没有 `c:glass` 方块标签；方块侧是 **`c:glass_blocks`**（`c:glass_panes` 本来就有） |
| `minecraft:grass` | 打坏 `scguns:weak_compost` | 1.20.5 起物品已改名，1.21 是 **`minecraft:short_grass`**（`javap Items` 可见，`GRASS` 常量已不存在） |

**通用教训**：凡是**条件注册**的物品（`farmersDelightLoaded` / `createIronWorksLoaded` 分支里的
`ANTHRALITE_KNIFE` / `ANTHRALITE_HAMMER` / `ANTHRALITE_PAXEL`），在标签/配方里引用都必须
`required: false`，否则模组缺失时会打坏整个标签。

---

# 12. 「本该覆写但签名漂移」——编译器和六个审计都查不出来的第二类 bug

§10.9 那个 `renderRecursively` 不是孤例：**同一类 bug 还有 17 处**，而且其中 14 处
让**所有物品的 tooltip 都不显示**。

## 12.1 判据

`javac` **不会**报错，因为签名不匹配的方法只是一个**普通重载**——合法、能编译、永远不被调用。
唯一的编译期证明是 `@Override`。

新增审计 **`tools/audit_override_drift.py`**（含 `--selftest`）：
它**解析 `.class` 字节码**（自带常量池解析器，不依赖源码），沿父类链 + 接口闭包找
**同名同参数个数但描述符不同**的方法；`@Override` 是 `SOURCE` 保留、字节码里没有，
所以从源码文本读。

## 12.2 查出来的 17 处（已修）

| 家族 | 数量 | 我们的签名 | 1.21.1 的签名 | 后果 |
|---|---|---|---|---|
| `appendHoverText` | **19 个文件**（审计只报 14 个"根"，见下） | `(ItemStack, TooltipContext, TooltipFlag, List<Component>)` | `(ItemStack, TooltipContext, List<Component>, TooltipFlag)` | **所有物品 tooltip 完全不显示** |
| `getCloneItemStack` | 3 | `(BlockGetter, BlockPos, BlockState)` | `(LevelReader, BlockPos, BlockState)` | `LevelReader extends BlockGetter`，方向反了无法覆写 → 掉的是原版 Clone 物品而不是硫磺粉 |

两个签名都用 `javap` 对着 `build/moddev/artifacts/neoforge-21.1.249-merged.jar` 核对过。

**为什么审计只报 14 个而实际要改 19 个**：子类（`EnergyGunItem extends GunItem`、
`AnimatedEnergyGunItem`…）声明的是**和父类一模一样的错签名**，所以它**确实覆写**了父类那个
错方法（`@Override` 合法），看上去干净。**只有漂移家族的"根"会被报出来。**
所以修的时候必须**顺着继承链把整个家族一起改**，否则改完父类、子类就变成新的孤儿。

脚本：**`tools/fix_override_drift.py`**（幂等，`--selftest`）。它同时给这些方法补上
`@Override`——**这是本轮最有价值的产出：以后同类漂移会变成编译错误，而不是静默失效。**
改完 `javac_check` 仍为 0 错误，这本身就证明了新加的全部 `@Override` 都是真覆写。

## 12.3 剩下 276 处 "erasure-only"

这些是**真的在覆写**、只是没写 `@Override` 的方法（泛型父类擦除，javac 会自动生成 bridge，
已用 `javap` 确认）。审计单独分桶、不影响退出码。**它们是同一类风险的温床**：
哪天父类签名变了，这 276 个方法会和 `renderRecursively` 一样静默失效。
建议后续逐批补 `@Override`（编译器会替你验证每一次）。

## 12.4 写这类重写脚本的教训（本轮踩过）

第一版 `fix_override_drift.py` 把整行**用正则分组拼回去**，结果**吃掉了行尾的 ` {` 和行首缩进**，
一次改坏 19 个文件、`javac` 报 214 个错。正确做法是**只替换匹配区间**：
`line[:m.start()] + 改写 + line[m.end():]`。

同一版还做了两处过度动作，都已收敛：
- 把**全仓 226 个未被引用的 import** 一起删了（能编译过，但把一次定点修复变成了不可审阅的大 diff）
  → 改成**只允许删本工具自己弄失效的那几个**（`DROPPABLE_IMPORTS`）。
- 把 `BlockGetter` 的 import **改名**成 `LevelReader`，但文件别处还在用 `BlockGetter` → 改坏。
  → 改成 `ensure_import()`（缺就补）+ `normalize_imports()`（只删确实失效的、并去重）。

**selftest 一开始没抓住这些**，因为断言太弱（只断言顺序对不对，没断言行尾 `{`、缩进、
以及"行数没变"）。补上这三条断言后才真正兜住。**改写脚本的 selftest 必须断言"没被改动的地方"。**

---

# 13. 枪手 AI 崩溃 / 生物不带武器 / 没有持枪动画

用户实测报告的三件事，根因是三个**互相独立**的问题，其中两个是**继承自 0.5.5 的老 bug**。

## 13.1 崩溃：`GunAttackGoal` 读了不存在的 NBT

崩溃报告（`crash-2026-09-22_16.58.35-server.txt`，"Ticking entity"，实体是**原版掠夺者**）：

```
NullPointerException: Cannot invoke "CompoundTag.getInt(String)" because the return value of
"top.ribs.scguns.util.NbtHelper.getTag(ItemStack)" is null
    at top.ribs.scguns.entity.ai.GunAttackGoal.tick(GunAttackGoal.java:173)
```

**链路**：

1. `RaidManager.createModifiedGun()` 给袭击者发枪，里面有这么一行（**0.5.5 逐字相同**）：
   ```java
   if (gun instanceof GunItem gunItem && NbtHelper.getTag(gunStack) != null) { ... putInt("AmmoCount", ...) }
   ```
   而 `gunStack` 是**刚 new 出来的** `ItemStack`，**永远没有** custom data → 判断恒为假 →
   `AmmoCount` **从来没被写入过**。（0.5.5 是 `gunStack.getTag() != null`，同一个错误。）
2. 掠夺者拿着这把"没有 NBT 的枪"，`GunAttackGoal.tick()` 直接 `NbtHelper.getTag(heldItem).getInt("AmmoCount")`
   → `getTag` 返回 null → **NPE → 服务端崩**。

**修法（两处，纵深防御）**：

- `RaidManager.createModifiedGun`：改用 `NbtHelper.getOrCreateTag(gunStack)`，不再用 `!= null` 把唯一该做的初始化挡掉。
- `GunAttackGoal`：新增 `getAmmoCount(ItemStack)`，**没有 NBT 就当作 0**（于是走到换弹分支，正是想要的行为）；
  3 处读（tick 的两处 + 条件判断）和 1 处写（`consumeAmmo`）都改用它 / `getOrCreateTag`。
- `EntityEquipmentConfig.EquipmentEntry.createItemStack`：**装备配置发出来的枪也补上 `AmmoCount`**（满弹匣）。
  0.5.5 只有**创造模式物品栏**会初始化 `AmmoCount`，装备配置这条路完全没管。

## 13.2 生物不带武器：`finalizeSpawn` 的签名多了一个参数，**整个方法从没被执行过**

这才是"scgun 的生物不会自带武器"的根因，而且它是 §12 那类 bug 的**第二个家族**。

1.20.1 Forge 的签名是 5 个参数（末尾多了个 `@Nullable CompoundTag pDataTag`）：

```java
public SpawnGroupData finalizeSpawn(ServerLevelAccessor, DifficultyInstance, MobSpawnType,
                                    @Nullable SpawnGroupData, @Nullable CompoundTag)   // ours (5)
public SpawnGroupData finalizeSpawn(ServerLevelAccessor, DifficultyInstance, MobSpawnType,
                                    SpawnGroupData)                                     // 1.21.1 (4)
```

参数个数不同 → **不是覆写**，只是一个普通重载 → 原版从不调用它 →
里面的 `EntityEquipmentConfig.equipEntity(this, "scguns:xxx")` **一次都没跑过** →
**所有 gunner 类生物都不带武器**。参数个数不同，所以 §12 原来的审计规则（同参数个数）
**看不到它**——这就是给审计加 ARITY-MISMATCH 桶的原因（见 §12，规则：**父类参数表是我们参数表的真前缀**，
即"Forge 回调参数被删掉"的指纹）。

**受影响 10 个实体**（`Adjudicator / Blunderer / CogKnight / CogMinion / Dissident / Finforcer /
Hornlin / Subjugator / SupplyScamp / ZombifiedHornlin`）。`testTag` 参数在方法体里**从未被使用**，
所以直接删掉即可。脚本 `tools/fix_arity_drift.py`（幂等，`--selftest`）。

**注意**：`HornlinEntity` / `ZombifiedHornlinEntity` 传的 id 是 `"hornlin"` / `"zombified_hornlin"`（无命名空间），
而 `data/scguns/entity/equipment/` 里**只有 6 个配置**（adjudicator/blunderer/cog_knight/cog_minion/finforcer/subjugator）。
查过 0.5.5 原始 jar：**它也正好只有这 6 个**，两个 id 也一样。所以这两只**在 0.5.5 就没有装备配置**，
`equipEntity` 是个空操作 —— **属于继承行为，不是移植回归，故意不擅自补内容**。

## 13.3 持枪动画：**不要抄参照工程**（第一版抄错了，已回退）

> **修订记录**：本节最初按参照工程的做法给 mixin 加了"非玩家分支"，用户实测后指出
> **那正是参照工程的写法，也就是没有动画**，要求用 0.5.5 的做法。已回退。教训记在下面。

### 13.3.1 生物：0.5.5 的持枪动画 = **原版物品层 + 模型自身的举枪姿势**

0.5.5 的 `ItemInHandLayerMixin` 整段逻辑**只对玩家生效**（`entity.getType() == EntityType.PLAYER`）。
所以生物走的是**原版** `ItemInHandLayer.renderArmWithItem`：

- 枪由它自己的渲染器（GeckoLib `AnimatedGunRenderer`）按**物品模型的第三人称变换**画出来 —— 这就是那份
  "通用"的持枪表现；
- 手臂姿势由**生物模型自己的 `setupAnim`** 摆（`AdjudicatorModel` 等 9 个模型里都有
  `entity.getMainHandItem().getItem() instanceof GunItem` 分支；原版人形还有三套 mixin，见 13.3.3）。

参照工程（0.4.7 底子）在非玩家分支里改成：取消原版 → `translateToHand` + 硬编码旋转
（`-90° X`、`180° Y`、`translate(±1/16, 0.125, -0.625)`）→ `renderWeapon`。
实测**看起来就是没有动画**。这是两个不同版本的设计差异，**不要互相抄**。

**结论：这条路径保持 0.5.5 原样（player-only）。** 上一轮"生物没动画"的真正原因是**它们身上根本没有枪**
（`finalizeSpawn` 从不执行，见 13.2），而不是缺姿势代码。

### 13.3.2 玩家第三人称：0.5.5 有个"站着不动就不摆姿势"的提前返回

`PlayerModelMixin`（与 0.5.5 **逐字一致**，只有 1.21 的机械改名）里有：

```java
if (player.isLocalPlayer() && animationPos == 0.0F) { 把两只手臂清零; return; }
```

`setupAnim` 的**第二个参数就是 `limbSwing`**（已核对 1.21.1 字节码：`LivingEntityRenderer` 把
`WalkAnimationState.position(partialTick)` 传进去），玩家站住不动时它**恰好是 0.0F** →
手臂被清零并 `return` → 下面的 `heldAnimation().applyPlayerModelRotation(...)` 根本不执行 →
**第三人称看起来就是"普通地拿着物品"**。而按 F5 站着看，正是最常见的观察方式。

**修法**：把该提前返回**限定在第一人称**（第一人称下屏幕上不是玩家模型的手臂，这个清零才有意义），
第三人称无论如何都套用持枪姿势。这是**有意偏离 0.5.5 的一处**，理由如上。

### 13.3.3 手臂姿势 mixin 的注入目标（已验证存在）

| mixin | 注入目标（1.21.1 实际描述符） |
|---|---|
| `MixinHumanoidModel` | `setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V` ✅ |
| `MixinIllagerModel` | `setupAnim(Lnet/minecraft/world/entity/monster/AbstractIllager;FFFFF)V` ✅ |
| `MixinAbstractZombieModel` | `setupAnim(Lnet/minecraft/world/entity/monster/Monster;FFFFF)V` ✅ |

用 `tools/probe_setupanim.py` 打印真实描述符核对过（`javap` 打的是泛型形式，会看错）。
`@Shadow` 的字段（`rightArm/leftArm/head/crouching`、`arms`）在 1.21.1 里也都还在。
注意 `PlayerItemInHandLayer` **覆写**了 `renderArmWithItem`，但它内部 `invokespecial` 调了
`super`（字节码偏移 54），所以注入在父类 HEAD 的 mixin **对玩家仍然生效**。

### 13.3.4 顺带确认：枪械在第三人称一定能画出来

`renderGun` 对**动画枪**在第三人称会**直接 return**（我们与参照工程在这里等价，德摩根展开后相同），
所以必须有 `ModelOverrides` 兜住。`tools/audit_gun_render_paths.py` 的结论：

- **141 把枪全部是 `Animated*GunItem`**（`AnimatedAirGunItem` / `AnimatedDiamondSteelGunItem` /
  `AnimatedUnderWaterGunItem` / `AnimatedSculkGunItem` / `AnimatedDualWieldGunItem` /
  `AnimatedScorchedGunItem` …），**并且 141 把全部注册了 `ModelOverrides`**；因此第三人称一定画得出来。
- **因此也不存在**"非动画 `GunItem` 无限递归"的风险：那需要 BEWLR 是 `GunItemStackRenderer`，
  而它只挂在 `GunItem`（非 `Animated*`）上，本仓库一把都没有。

## 13.4 顺带修好的另外两个 arity 家族

同一个脚本一起处理（全部由 `@Override` + javac 证明）：

- **`checkAndPerformAttack`（10 个近战 goal）**：1.20.1 是 `(LivingEntity, double 距离平方)`，
  1.21.1 只有 `(LivingEntity)`。所以**这些自定义近战攻击从来没触发过**。
  修法：删掉 `double`，在方法体开头补 `double pDistToEnemySqr = this.mob.distanceToSqr(pEnemy);`
  （与原参数同值），其余代码一字未动。
- **`renderToBuffer`（17 个实体模型）**：1.20.1 末尾是 4 个 RGBA float，1.21.1 是
  `renderToBuffer(PoseStack, VertexConsumer, int, int, int color)`。改成 5 参数后
  有 **3 个调用点**（`SulfurheadGelLayer`、`SulfurheadRenderer`、`TraumaUnitRenderer` 的"引爆闪白"层）
  需要把 RGBA 转成打包色：`FastColor.ARGB32.colorFromFloat(alpha, red, green, blue)`，颜色值原样保留。
  （这 3 个调用点证明那 17 个方法并非全部死代码——`HierarchicalModel` 自己也会实现 5 参数版，
  所以另外 14 个此前确实没有生效。）
- **`getEyeHeight(Pose, EntityDimensions)`（2 个引爆桶实体）**：1.21.1 **根本没有这个钩子**
  （`Entity.getEyeHeight(Pose)` 和 `getEyeHeight()` 都是 `final`）。眼睛高度现在属于
  `EntityDimensions`，所以改成覆写 `getDimensions(Pose)`：
  `return super.getDimensions(pose).withEyeHeight(0.15F);`（只改眼高，**不动碰撞箱**）。

## 13.5 新增/更新的工具

| 工具 | 作用 |
|---|---|
| `audit_override_drift.py`（扩展） | 新增 **ARITY-MISMATCH** 桶：父类参数表是我们参数表的真前缀 → 判定为"Forge 回调参数被删"（§13.2/§13.4 共 39 处） |
| `drift_table.py` | 把该审计的输出按方法名分组，打印 ours/super 与全部文件行号 |
| `fix_arity_drift.py` | 修上述 4 个家族（幂等，`--selftest`） |
| `probe_setupanim.py` | 打印模型类里 `setupAnim` 的**真实描述符**，用来验证 mixin 注入目标是否还存在 |
| `audit_gun_render_paths.py` | 查"哪些枪在第三人称画不出来 / 哪些会无限递归"（靠 `extends` 链判定动画枪，**不能用子串匹配**：`AnimatedAirGunItem` 里并没有 "AnimatedGunItem" 这个子串） |
| `diff_vs_055.py` | 把 0.5.5 反编译与移植版**逐行对比**（归一化 1.21 的机械改名），用来找被静默删掉的行——例如"少了 `heldItem.setTag(tag)`"这类 |
| `compare_trees.py` | 逐包对比文件集合，找**被丢掉的类** |
| `rcon_mob_equipment.py` | 起真实专用服务器，RCON 召唤生物并读回 `HandItems`，**实机验证生物装备与 `AmmoCount`** |

---

# 14. 客户端界面与时间：三类"1.21 改了契约但能编译"的 bug

## 14.1 界面背景被渲染两次 → **模糊效果盖住内容**（已修，21 个界面）

1.20.1 的 `Screen.render` **不**调用 `renderBackground`，界面必须自己调；多调一次只是把背景重画一遍，**看不出来**。
1.21.1 的 `Screen.render` **自己会调**（`.refs/nf-src/.../gui/screens/Screen.java:132-138`），而且
`renderBackground` 现在还多跑一个**模糊后处理**（同文件 382 行 → `GameRenderer.processBlurEffect`）。

于是 `this.renderBackground(...)` + `super.render(...)` 的写法在 1.21 里会把**两者之间画的东西全部模糊掉**：
面板、物品、文字都糊了，而之后画的按钮是清晰的 —— 用户截图里"蓝图页面被模糊盖住、
底部两个按钮却很清楚"就是这个。

**修法分两种**（vanilla 自己的实现就是答案）：

- **普通 `Screen`**（只有 `BlueprintScreen`）：`super.render` 就是 `Screen.render`。
  vanilla 的 `AbstractContainerScreen.render` 注释写着 "replicate the super method's implementation
  to insert the event between background and widgets" —— 照做：自己调一次 `renderBackground`，
  然后**直接遍历 `this.renderables`**，不要调 `super.render`。
- **`AbstractContainerScreen`**（其余 20 个）：`super.render` 是 `AbstractContainerScreen.render`，
  它**已经**调了 `renderBackground`（并通过自己的覆写调用 `renderBg`）；这些界面的自定义内容都画在
  `super.render` **之后**，所以那行显式调用是多余的，**删掉**即可。

脚本：`tools/fix_double_background.py`（幂等，`--selftest`，按基类分流）。
审计：`tools/audit_double_background.py`（必须 0）。

## 14.2 配件界面没有枪械模型（已修）

`AttachmentScreen` 里 0.5.5 是这么写的：

```java
PoseStack modelStack = RenderSystem.getModelViewStack();   // 1.20.1 有
modelStack.pushPose();
modelStack.mulPoseMatrix(pGuiGraphics.pose().last().pose());
RenderSystem.applyModelViewMatrix();
... renderWeapon(..., new PoseStack(), ...)                 // 注意是**新建的空** PoseStack
```

1.20.1 的着色器从 RenderSystem 的 model-view 矩阵栈取值，所以"把 GUI 的位姿压进去 +
传一个空 `PoseStack`"是能工作的。**1.21 删除了 `getModelViewStack()`**（移植时这几行被删），
而且 1.21 的矩阵是**跟着每次 draw 传入的 `PoseStack` 走**的 —— 传空栈就等于**没有任何变换**，
枪被画到别处（被 scissor 裁掉），界面里自然看不到枪。

**修法**：把 `pGuiGraphics.pose()` 直接传给 `renderWeapon`（这条链上的变换本来就已经压在它上面），
顺带删掉两处已经无意义的 `applyModelViewMatrix()`。这类"1.20.1 靠全局矩阵、1.21 靠参数"的差异
**能编译、能运行、只是画不出来**，属于最难查的一类。

## 14.3 后坐力：1.20.1 有**两个**不同的时间量，移植时合并成了一个（已修）

| 1.20.1 | 含义 | 1.21.1 对应 |
|---|---|---|
| `Minecraft#getFrameTime()` | 插值系数，0..1 | `getTimer().getGameTimeDeltaPartialTick(false)` ✅ |
| `Minecraft#getDeltaFrameTime()` | **本帧流逝的游戏刻数**（20fps 时约 1.0） | **`getTimer().getGameTimeDeltaTicks()`** |

移植时把**两者都**映射成了 partial tick。0.5.5 里只有 4 处用后者：

- `RecoilHandler` / `GunRecoilHandler` 的**镜头后坐力回复**：
  `recoilAmount = cameraRecoil * delta * 0.15F` —— 用 partial tick（与真实帧时间无关、
  且随帧率乱跳）会让回复速度完全错掉，于是"上抬"和"回复"互相打架。
- `PlayerModelMixin` 里战斧持握动画的 `delta`。
- `GunItemStackRenderer` 传给 `renderWeapon` 的最后一个参数。

4 处已改为 `getGameTimeDeltaTicks()`（= 1.20.1 `deltaTickTime`，语义一致）。
审计：`tools/audit_time_delta.py`（必须 0；它会**先去掉注释**再数，免得注释里提到方法名就算通过）。

## 14.4 重复的事件注册（已修 2 处）

同一处理器注册两次 → 每个 `@SubscribeEvent` 每事件跑两遍。0.5.5 就有，Forge 容忍：

- `HUDRenderHandler`：`ClientHandler.registerClientHandlers` **和** `ScorchedGuns` 各注册一次
  → HUD 画两遍。
- `PlayerModelHandler`：`ClientHandler` 里注册两次 → `applyPlayerPreRender` 与近战手臂变换各跑两遍。

审计：`tools/audit_duplicate_registrations.py`（必须 0）。

## 14.5 玩家第三人称持枪姿势：**仍在查**（已加临时诊断）

已确认的事实：

- `ItemInHandLayerMixin` 的玩家分支**确实在跑**（上一轮加的非玩家分支生效过，证明注入有效；
  且 `PlayerItemInHandLayer` 虽覆写了 `renderArmWithItem`，字节码里 `invokespecial` 调了 `super`）。
- 姿势数据完整（`GripType` 12 种都指向真实 Pose 类；`TwoHandedPose.forwardPose` 的角度值都在）。
- 代码与 0.5.5 **逐字一致**（只有 1.21 机械改名），用户实测所用的 jar（17:30 安装、17:33 启动）
  **包含**把"站立不动就清零手臂"限定到第一人称的改动。

也就是说静态可查的地方全都对，但实测仍不对 —— 因此加了**临时诊断**：
`client/render/PoseDiagnostics.java`（每 key 只打一次、整局最多 40 行，前缀 `[SCGUNS-POSE]`），
在 `ItemInHandLayerMixin` 与 `PlayerModelMixin` 各打一行，报告本分支是否执行、
相机类型、`limbSwing`、`aimProgress`、gripType 与当前 `rightArm.xRot`。
**定位完请一并删除这个类与两处调用。**

---

# 15. 【已定位的真凶】`MixinPlugin` 把**全部 15 个 mixin** 关掉了

上一节那些"静态全对但实测不对"的怪事，根因在这里，而且**一个原因解释了全部**：
**这个 mod 的 mixin 从来没有生效过。**

## 15.1 机制

`scguns.mixins.json` 里写着 `"plugin": "top.ribs.scguns.mixin.MixinPlugin"`。
0.5.5 的插件是这么写的（移植时逐字保留）：

```java
public void onLoad(String mixinPackage) {
   try {
      Class.forName("com.mrcrayfish.framework.FrameworkForge", false, this.getClass().getClassLoader());
      this.isFrameworkInstalled = true;
   } catch (Exception e) {
      this.isFrameworkInstalled = false;
   }
}
public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
   return this.isFrameworkInstalled;          // ← 全部 mixin 的生死开关
}
```

**`com.mrcrayfish.framework.FrameworkForge` 是 1.20.1 Forge 版 Framework 的类名。**
NeoForge 版换成了 **`FrameworkNeoForge`**（已在实例的
`framework-neoforge-1.21.1-0.13.11.jar` 里核对：`FrameworkForge` **不存在**）。
于是 `Class.forName` 必然抛异常 → `isFrameworkInstalled = false` →
**`shouldApplyMixin` 对每一个 mixin 都返回 false → 15 个 mixin 全部被跳过。**

而**被跳过的 mixin 在普通日志级别下什么都不打**，所以完全无声。

## 15.2 一个原因解释了此前所有症状

| 症状 | 失效的 mixin |
|---|---|
| 生物没有持枪动画（手臂不摆） | `MixinHumanoidModel` / `MixinIllagerModel` / `MixinAbstractZombieModel` |
| 玩家第三人称持枪=普通持物姿势 | `ItemInHandLayerMixin`（枪不再走枪械渲染器）+ `PlayerModelMixin`（手臂不摆） |
| 别的 | `VehiclePoseMixin`、`GameRendererMixin`、`MinecraftMixin`、`MouseHandlerMixin`、`LevelRendererMixin`、`MixinVindicatorRenderer`，以及 **4 个 common mixin**（`EndPortalBlockMixin`/`ItemRarityMixin`/`LivingEntityMixin`/`SittingPhaseMixin`）也全部没生效 |

**顺带一个方法论教训**：上一轮我加了"非玩家分支"后，**从用户的描述里推断"它生效了"**，
并把这个推断当成"注入有效"的证据写进了文档。那一步是错的 —— 用户并没有对比过前后差异。
**没有实测证据就不要把"看起来变了"当成验证。** 这一轮 `PlayerModelMixin` 那条同理：
静态核了一整圈（注入目标存在、姿势数据完整、与 0.5.5 逐字一致、jar 里确实有新代码），
**唯独没查"这个 mixin 有没有被加载"**，而它就在 `MixinPlugin` 里。

## 15.3 修法与审计

`MixinPlugin` 现在：

- 探测候选数组 `{FrameworkNeoForge, FrameworkForge}`（旧名保留作回退，两个平台都能用）；
- **`shouldApplyMixin` 恒返回 `true`**。理由：**本包内没有任何 mixin 引用 Framework**
  （全包搜索 "mrcrayfish"/"framework" 只命中探测那一行），所以这个开关唯一的作用就是
  "在探测失败时把全部功能关掉"，没有任何收益。探测结果只用来**打一条 WARN**，
  把这类失败从"无声"变成"看得见"。

新增审计 **`tools/audit_mixin_plugin_gate.py`**（已用"临时回退到 0.5.5 写法"验证过它**确实会报错**）：

1. 插件里探测的类名（含候选数组里的字面量）**必须至少有一个能在依赖 jar 里找到** ——
   全部找不到 ⇒ 这个门永远为假 ⇒ 整份 config 都会被跳过；
2. `shouldApplyMixin` **不允许**返回一个门字段，除非真有 mixin 用到那个依赖。

## 15.4 复现验证

```powershell
python tools\audit_mixin_plugin_gate.py
# 修好后：0 problem(s)
# 把 MixinPlugin 临时改回 0.5.5 写法：2 problem(s)，exit 1
```

打包后的字节码也核过：`shouldApplyMixin` 就是 `iconst_1; ireturn`。

## 15.5 关掉开关后**立刻暴露**的第二个 bug：`EndPortalBlockMixin` 注入点已不存在（已修）

mixin 一生效，`runServer` 立刻**启动失败**（`> Task :runServer FAILED`，没有 `Done`）：

```
InjectionError: Critical injection failure:
Callback method beforeChangeDimension(BlockState, Level, BlockPos, Entity, ...)
```

原因：0.5.5 的注入点在 `EndPortalBlock#entityInside` 里 `Entity#changeDimension(ServerLevel)`
这条指令上。**1.21 把 `entityInside` 里的这条调用删掉了**（现在只做
`entity.setInsidePortal(this, pos)`，真正的穿越移到
`EndPortalBlock#getPortalDestination(ServerLevel, Entity, BlockPos)`，由 `Entity#handlePortal` 调用）。
注入点不存在 + `defaultRequire = 1` ⇒ **启动期硬失败**，而不是静默失效。

**注意**：`Entity#changeDimension` 在 1.21 **仍然存在**，只是参数从 `ServerLevel` 换成了
`DimensionTransition` —— 所以**只比对方法名的检查查不出来**，必须比对**参数类型**。

修法：把注入改到 `getPortalDestination` 的 HEAD，回调签名
`(ServerLevel level, Entity entityIn, BlockPos pos, CallbackInfoReturnable<DimensionTransition> cir)`；
`level.dimension() == Level.END` 与原 `worldIn.dimension() == Level.END` 语义相同。

## 15.6 `audit_mixins.py` 补上"注入点目标"检查（并已证明能抓住上面这个 bug）

原审计只检查 `method = "xxx"` 里的方法名，**完全不看 `@At(target = "L...;name(desc)ret")`**，
所以它当时报"0 missing injection point(s)"，而实际有一个注入点是死的。现在它：

1. 解析每个 `@At` 的 `target`，取出 owner / 方法名 / **参数类型序列**；
2. **沿继承链**找该方法（`this.addLayer(...)` 这类调用点不算声明，继承的方法也算数）；
3. 参数类型对不上 ⇒ 报 `BROKEN`。

两个实现要点（都踩过）：

- **类声明的 `extends` 不能用正则抓**：`class MobRenderer<T extends Mob, M extends EntityModel<T>> extends LivingEntityRenderer`
  里有嵌套泛型和类型参数自带的 `extends`。改成扫描类头直到 `{`，取其中**最后一个** `extends`。
- **参数类型取"第一个标识符"**，不是倒数第二个：`RenderLayer<T, M> layer` 取倒数第二个会得到 `M`。

**证明**：把 `EndPortalBlockMixin` 临时改回 0.5.5 的注入点，审计立刻报

```
BROKEN .../EndPortalBlockMixin.java  @At target Lnet/minecraft/world/entity/Entity;changeDimension(Lnet/minecraft/server/level/ServerLevel;)Lnet/minecraft/world/entity/Entity;
        no method changeDimension with those parameter types
1 missing injection point(s)   exit 1
```

改回修复版后 0 problem(s)。

## 15.7 这一轮的教训汇总

1. **`MixinPlugin.shouldApplyMixin` 是全局开关**：一个探测类名写错，就有 15 个 mixin 静默失效。
   现在它恒为 `true`，探测只用来打 WARN。
2. **"静态审计 0" 不等于"功能生效"**：审计要检查**注入点目标**、**回调签名**、**插件门禁**，
   不能只检查 `method =` 的名字。
3. **不要把用户的描述当验证**：上一轮我从用户措辞推断"非玩家分支生效了"，
   并据此写进文档当作证据 —— 那是错的。要实机证据（这次是 `runServer` 的
   `Mixing ... from scguns.mixins.json into ...` 日志行）。

## 15.8 开关一开，**连查出 4 个会崩客户端的 mixin bug**（全部已修）

因为 15 个 mixin 之前从来没生效，它们里的错误也从来没被执行过 —— 关掉 `MixinPlugin` 的门之后
`runServer` 立刻炸，随后靠新审计又找出 3 个**只会在客户端炸**的。四个都是
"注入点/回调签名与 1.20.1 不同 → `defaultRequire = 1` ⇒ 启动即硬失败"：

| mixin | 问题 | 修法 |
|---|---|---|
| `common.EndPortalBlockMixin` | 注入点 `Entity#changeDimension(ServerLevel)` 在 1.21 的 `entityInside` 里已不存在（穿越移到 `getPortalDestination`） | 改注入 `getPortalDestination` HEAD，回调改 `(ServerLevel, Entity, BlockPos, CallbackInfoReturnable<DimensionTransition>)` |
| `client.GameRendererMixin` | 回调声明的是 1.20.1 的 `render(float, long, boolean)`；1.21 是 `render(DeltaTracker, boolean)` | 回调改 `(DeltaTracker, boolean, CallbackInfo)` |
| `client.LevelRendererMixin` | 同上：`renderLevel` 少了 `PoseStack`/`long`，多了 `Matrix4f` | 回调改 `(DeltaTracker, boolean, Camera, GameRenderer, LightTexture, Matrix4f, Matrix4f, CallbackInfo)`；注入点 `checkPoseStack` ordinal 0 **仍存在**，且那里 level 的 `PoseStack` 恰好是单位矩阵（`checkPoseStack` 刚断言过），所以传 `new PoseStack()` 等价 |
| `client.MinecraftMixin` | 用 `locals = LocalCapture.CAPTURE_FAILHARD` 捕获一个 **1.21 已不存在的 `InteractionHand[]` 局部变量** | 改成 `@Redirect` 掉 `ItemInHandRenderer#itemUsed` 调用 —— 回调签名来自**被重定向的方法**（receiver + 参数），完全不依赖局部变量表 |
| `client.MouseHandlerMixin` | `method = {"turnPlayer()V"}` 这个描述符在 1.21 不存在（现在是 `turnPlayer(double)`） | 改成只写方法名 `"turnPlayer"`（`opcode=57` 的 DSTORE 有 7 个，`ordinal=2` 仍有效） |

**关于 `MinecraftMixin` 的语义差异**：原做法 `ci.cancel()` 会跳过 `startUseItem` 里那条调用**之后**的
所有代码；`@Redirect` 只跳过 `itemUsed` 本身，之后可能的挥臂仍会发生。若实测发现枪有异常挥臂，
再回来处理。

## 15.9 `audit_mixins.py` 现在还检查这些（都验证过能抓住对应 bug）

| 检查 | 抓的是 |
|---|---|
| `@Mixin(X.class)` 目标漂移 | 目标被改名 |
| `method = "name"` 名字存在 | EndPortalBlock 那类 |
| **`method = "name(desc)ret"` 里的描述符必须匹配某个真实重载** | `turnPlayer()V` 那类（1.21 变成 `turnPlayer(double)`） |
| **`@At` 的 `target = "L...;name(desc)ret"` 必须能在目标类（含继承链）里找到同参方法** | `changeDimension(ServerLevel)` 那类 |
| **`@Inject` 回调参数必须等于目标方法参数 + 末尾的 `CallbackInfo`** | `GameRendererMixin`/`LevelRendererMixin` 那类 |
| `@Redirect`/`@ModifyArg`/`@ModifyVariable` 与 `locals = LocalCapture` 的回调**不按上面的规则判**（它们的签名来自被重定向成员或额外声明捕获的局部变量），**因此不在自动检查范围内 —— 手工复核** | 本地捕获漂移 |

最后一行是**已知盲区**：`MinecraftMixin` 那个 bug 正是落在这里，最后是靠**去读真实字节码的
`LocalVariableTable`**（`tools/probe_startuseitem_locals.py`）才确认的。**遇到 `locals =` 或
`@ModifyVariable`/`@ModifyArg` 一定要手工核对，别指望审计。**

# 16. 第三轮实测反馈：进度全缺 / 蓝图描述缺失 / 配件不同步

三个症状，两个根因，都属于**"1.21 组件化之后语义变了，但代码照样编译、照样跑"**那一类。

## 16.1 进度界面里完全没有 scguns 标签页：`DisplayInfo.icon` 用的是 `ItemStack.STRICT_CODEC`

* 1.20.1 的进度写 `"icon": {"item": "scguns:m3_carabine"}`。
* 1.21.1 的 `DisplayInfo` 用 **`ItemStack.STRICT_CODEC`**（`javap -c net.minecraft.advancements.DisplayInfo`
  的 `lambda$static$0` 里能看到 `Field net/minecraft/world/item/ItemStack.STRICT_CODEC` + `Codec.fieldOf("icon")`），
  字段是 **`id`**（`count`/`components` 可选），**根本没有 `item`**；
  `ItemStack` 自己的 codec 里也只有 `id`/`count`/`components`（javap 可查），所以 `item` 必然让 `DisplayInfo` 解析失败。
* 规模：`data/scguns/advancement/` 下 **115 份全部**用了 `item`。

### ⚠️ 这个失败的**症状很反直觉**：进度不会消失，而是**静默失去 display**

用 `tools/probe_advancement_icon.py`（写 `build/resources/main` 里的进度 → RCON `/reload` → 数日志）
实测出来的（**四种点都试了**）：

| 改法 | `Loaded N advancements` | 是否报错 |
|---|---|---|
| `icon: {"item": ...}`（0.5.5 写法） | 3644（**没变**） | 无 |
| `icon: {"id": "scguns:不存在的物品"}` | 3644 | 无 |
| `icon: {}` / `icon: 5` / `"display": 5` / 删掉 `title` | 3644 | 无 |
| 删掉 `criteria` / `criteria: {}` / `parent` 指向不存在的进度 | **3529** | `Couldn't load advancements: [...]` |
| 把整个 `advancement` 目录移走 | **3529** | — |

（3644 − 3529 = **115**，正好就是我们的文件 ⇒ 这个日志计数确实包含它们。）

结论：**`display` 解析失败不会让进度被丢弃**，1.21 会把这个进度装进树里，只是 `display` 变成了空
⇒ 在进度界面里**完全看不见**，root 没有 display 就**连标签页都不出现**。这正好是玩家看到的现象。
`criteria`/`parent` 这类"硬字段"失败才会真正丢弃。

**所以：只用"被丢弃数"来体检进度是查不出问题的**（HANDOFF 全局规则："审计 0 ≠ 功能生效" 的又一例）。
只有客户端能最终确认；服务端侧能拿到的最强证据就是下面这套探针。

* 修法：`tools/fix_advancement_icons.py --apply`（对每份文件的那个 `icon` 对象做**单行手术式替换**，
  其余字节不变 —— 这些文件不是 `sort_keys` 转储：有 `parent` 的会把 `parent` 放最前）。
* 校验：`tools/analyze_advancements.py` → `problems: 0`。它现在按**会静默失败的字段**来查：

  | 检查 | 为什么 |
  |---|---|
  | icon 必须有 `id`、不能有 `item`、键只能是 `id`/`count`/`components` | 直接决定 `DisplayInfo` 能不能解析 |
  | display 必须有 `title` 和 `description` | 少一个就静默无 display |
  | display 键只能是 `icon`/`title`/`description`/`background`/`frame`/`show_toast`/`announce_to_chat`/`hidden` | 防止 1.20.1 的残留键 |
  | `frame` ∈ `task`/`goal`/`challenge` | 同上 |
  | 114 个被引用的物品 id 全部能在 `models/item` / `lang` / `data/scguns/guns` / `blockstates` 里找到 | `Holder` 允许**未绑定的**名字（写错物品 id 也不报错），只能自己查 |

同一层顺带核对过、**确认没问题**的（别再去改）：

| 检查 | 结果 |
|---|---|
| `Advancement` codec 字段 | `parent`/`display`/`rewards`/`criteria`/`requirements`/`sends_telemetry_event`：我们全对得上 |
| `InventoryChangeTrigger.TriggerInstance` 的 `items` | 是 `optionalFieldOf("items", List.of())` ⇒ `root.json` 里的空 `"conditions": {}` **合法** |
| `ItemPredicate` 字段 | 只有 `items`/`count`/`components`/`predicates` —— 1.20.1 的 `tag`/`nbt` 已不存在；扫过全部 115 份，**一处都没用** |
| 目录名 | 1.21 是**单数** `advancement/`（原版 jar 里就是 `data/minecraft/advancement/...`），我们用对了 |
| 触发器等 | 115 个 criterion 全是 `minecraft:inventory_changed`（1.21.1 存在） |

## 16.2 蓝图界面枪械描述变成"未发现"：`Item.toString()` 换了语义

| | `Item.toString()` 返回 |
|---|---|
| 1.20.1 | `BuiltInRegistries.ITEM.getKey(this).getPath()` → `musket` |
| 1.21.1 | `BuiltInRegistries.ITEM.wrapAsHolder(this).getRegisteredName()` → `scguns:musket` |

`BlueprintScreen.renderGunInfo` 里写的是
`resultItem.getItem().toString().replace("item.scguns.", "")` —— 那句 `replace` 在 1.20.1 本来就是空转
（返回值已经是 path），所以 key = `scguns.desc.musket`；1.21 之后 key 变成 `scguns.desc.scguns:musket`，
查不到 ⇒ 回落 `scguns.desc.unknown`（"Knowledge of this weapon is not yet discovered"）。
**修法**：直接 `BuiltInRegistries.ITEM.getKey(item).getPath()`。

同一家族的另一处：`AttachmentRenderer.renderForBone` 把 `toString()` 当**正则**用
（`bone.getName().matches(itemStack.getItem().toString())`），1.21 的 `scguns:` 前缀让它永不匹配 → 同样改用 path。

**规则**：全项目**不要再依赖 `Item#toString()`/`Block#toString()`**（`tools/` 里 grep `getItem().toString()`）。
剩下 3 处 `.contains("cogloader")` 之类的**恰好仍然成立**（`scguns:cogloader` 含 `cogloader`），
以及 4 处 `getPouchId()` 返回 `toString()` 当 NBT 键 —— 读写两端用的是同一个函数，
自洽，所以**没改**（改了反而会让老存档的 pouch 数据读不到）。

## 16.3 配件装上后不同步（要丢出去再捡回来）：`ItemStack.copy()` 在 1.21 是**浅拷贝组件**

这是本轮最重要的一条：**它不是一个单点 bug，而是一个通用陷阱**。证据链全部来自官方 jar 字节码：

1. `ItemStack.copy()` → `this.components.copy()` → **`PatchedDataComponentMap.copy()`**：新实例
   **共享同一个 patch map**（只是把 `copyOnWrite` 置 true），所以 `Optional<CustomData>` 和里面的
   `CompoundTag` **是同一个对象**。
2. `AbstractContainerMenu.synchronizeSlotToRemote`：只有 `ItemStack.matches(remoteSlots.get(i), stack)`
   为 **false** 才发包。
3. `ItemStack.matches` → `isSameItemSameComponents` → `Objects.equals(a.components, b.components)`，
   而 `CustomData.equals` 是**按 tag 内容**比较。

⇒ **原地修改共享 tag**：服务端和它的 `remoteSlots` 影子看到的是同一份数据，比较恒等 ⇒ **永远不发包**。
服务端有、客户端没有；把物品丢出再捡回来会走整栈下发，所以"捡回来就同步了"。
**1.20.1 不会这样**：那时 `ItemStack.copy()` 做的是 `tag.copy()` 深拷贝。

同一个机制还影响 `ServerEntity` 的"上次发过的装备"（别的玩家看到你手里的枪），一起修好了。

**修法（新的项目规则，写进 `NbtHelper` 的类注释）**：

* `NbtHelper.getTag(stack)` —— **只读**（返回活 tag，可为 null，零拷贝，渲染/tick 循环里随便用）。
* `NbtHelper.getOrCreateTag(stack)` —— **先脱钩再交付**：`stack.set(CUSTOM_DATA, CustomData.of(tag))`
  会复制 tag 并把 patch 从旧副本上拆下来，所以之后对返回值的原地写**能被 `ItemStack.matches` 看见**。
  代价是每次调用一次 tag 拷贝 ⇒ **只读路径别用它**。
* `NbtHelper.getTagForWrite(stack)` —— 语义与 `getTag` 完全一致（没有 tag 时返回 null，
  所以 0.5.5 那些 `if (tag != null)` 判空分支的含义不变），但交付的是私有副本。

已改的写点：

| 位置 | 问题 |
|---|---|
| `MeleeAttackHandler`、`ReloadTracker` ×5、`ServerPlayHandler` ×2、`GunEventBus`、`AmmoBoxItem`、`GunnerMobSpawner`、`C2SMessageClearBlueprintRecipe` | 共 14 处"透过 `getTag` 原地写" ⇒ 改成 `getTagForWrite` |
| `GunEventBus.postShoot` | `getOrCreateTag` 的局部变量跨过了 `Gun.getAmmoCount()`（它内部会再次脱钩）⇒ 拆成各自重新取 |
| `AnimatedGunItem` 粒子回调 | 那行"取了结果又丢掉"的 `getOrCreateTag(heldStack);` 会把上面的局部变量弄成陈旧引用 ⇒ 删掉（它本来就是死语句） |

新审计 **`tools/audit_nbt_write_alias.py`**（退出码非 0 即有隐患），并且**自测过**：
`git stash push -- src/main/java` 之后跑 → **14 条**；改完再跑 → **0 条**。
它按**花括号作用域**判断局部变量的存活区间（所以同名变量在 `if`/`else` 两个分支里不会互相误报）。

## 16.4 这一轮新增的工具

| 工具 | 用途 |
|---|---|
| `tools/fix_advancement_icons.py` | 进度 `icon.item` → `icon.id`（默认 dry-run，`--apply` 才写） |
| `tools/analyze_advancements.py` | 进度 JSON 体检：icon 形状、display 必需字段、legacy 键、父链、翻译键、item id 存在性 |
| `tools/probe_advancement_icon.py` | 改 `build/resources/main` 里的进度 → RCON `/reload` → 数日志，用来实测"什么样的进度会被丢弃" |
| `tools/rcon_cmd.py` | 通用 RCON 命令执行器（`python tools/rcon_cmd.py "reload"`） |
| `tools/audit_nbt_write_alias.py` | ★ 组件别名写审计（必须 0） |
| `tools/scan_nbt_aliasing.py`、`tools/scan_nbt_reentrancy.py` | 写审计之前的人工排查脚本（保留备查） |

# 17. 第四轮实测反馈：外骨骼界面一打开就"崩溃"

## 17.1 症状与日志

玩家的日志里直接给了答案（`logs/latest.log`）：

```
io.netty.handler.codec.EncoderException: Failed to encode packet 'serverbound/minecraft:custom_payload'
Caused by: io.netty.handler.codec.EncoderException: Empty ItemStack not allowed
    at net.minecraft.world.item.ItemStack$2.encode(ItemStack.java:167)
    at top.ribs.scguns.network.message.C2SMessageSaveExoSuitUpgrades.encode(...:39)
```

## 17.2 根因：1.20.1 的 `writeItem` 允许空栈，1.21 的 `STREAM_CODEC` 不允许

1.20.1 用 `FriendlyByteBuf#writeItem(ItemStack)`，写 `ItemStack.EMPTY` 完全正常（就是 count=0）。
1.21 换成了 `ItemStack.STREAM_CODEC`，它**明确拒绝空栈**——
`ItemStack.OPTIONAL_STREAM_CODEC` 才是"允许空栈"的那个（两者线格式一致，只是空栈时写一个 0 标记）。

外骨骼界面正好踩中：`ExoSuitMenu.saveUpgradesToServer()` 把 4 个升级槽**整组**发出去（空的也发），
只要有一个空格就 100% 必炸。而且这个异常发生在 **netty 编码器里**，不是普通异常：
玩家看到的不是"报错弹窗"，而是**连接直接断掉 = 崩溃**。

触发点：`onContentsChanged`（槽位变化）、`onTake`、`removed`（关界面）都会发；打开界面时
`loadUpgradesFromArmor()` 把已装的升级塞进槽位 → 触发 `onContentsChanged` → 发包 → 炸。

## 17.3 修法（把这一整类都堵掉）

`tools/fix_item_stream_codec.py --apply`：把本模组里 **11 个文件 22 处** `ItemStack.STREAM_CODEC` /
`LIST_STREAM_CODEC` 全部换成 `OPTIONAL_`（encode/decode 成对替换，两端都是我们自己的代码，
线格式一致，所以安全）：

| 文件 | 为什么可能为空 |
|---|---|
| `C2SMessageSaveExoSuitUpgrades` | ★ 4 个升级槽整组发送，空的也发（**本次崩溃**） |
| `S2CMessageBulletTrail` | `ProjectileEntity.item` 字段初值就是 `ItemStack.EMPTY`，没被赋值的弹射物就是空栈 |
| `ThrowableItemEntity`（spawn data） | `/summon` 出来的投掷物没有 item 数据 |
| `S2CMessageMeleeAttack` | 手上前一刻/后一刻可能已经不是枪 |
| `S2CShowTotemAnimationMessage` | 目前调用点必定非空，但没必要留这个雷 |
| 6 个自定义配方（`GunBenchRecipe` 等）的 `streamCodec` | 配方 result 来自 JSON，第三方数据包可以写 `minecraft:air` |

新审计 **`tools/audit_item_stream_codec.py`**：任何 `ItemStack.STREAM_CODEC` /
`LIST_STREAM_CODEC` 直接判失败（本模组一律用 OPTIONAL）。**自测过**：
把改动 stash 掉 → 22 条；改完 → 0 条。

**为什么这个替换一定安全（字节码证据）**：`ItemStack$2`（即 `STREAM_CODEC`）的反编译结果是

```java
decode(buf)          -> ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)      // 直接委托
encode(buf, stack)   -> { if (stack.isEmpty()) throw new EncoderException("Empty ItemStack not allowed");
                          ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack); }
```

也就是说**严格版 = OPTIONAL 版 + 一句空栈检查**，线格式完全一样，连 decode 都是同一个实现。
所以两边都换、或只换一边，都不会改变协议。

## 17.4 教训（写进全局规则）

* **1.20.1 的缓冲区读取器几乎全是"宽容"的，1.21 换成 codec 后很多变成"严格"的**。
  已知的一对：`writeItem`/`readItem` → `ItemStack.STREAM_CODEC`（严格）vs `OPTIONAL_STREAM_CODEC`（宽容）。
  同类还要留意：`writeNbt`→`readNbt`（还在）、`writeItemStack` 系列已不存在。
* **编解码器里抛异常 = 玩家掉线，而不是一条错误日志**。看到"打开某个界面就崩溃/掉线"，
  第一反应应该去 `logs/latest.log` 找 `Failed to encode packet`，而不是去查界面渲染代码。

# 18. 收尾：临时诊断已按约定删除

第四轮实测确认"持枪姿势"正常后，`client/render/PoseDiagnostics.java`（前缀 `[SCGUNS-POSE]`）
和它的两处调用（`ItemInHandLayerMixin`、`PlayerModelMixin`）已删除，两个文件现在与 0.5.5
的结构逐行一致（只保留 1.21 的机械改写）。删除脚本 `tools/remove_pose_diagnostics.py`
按**内容**定位待删行并逐行校验，避免行号漂移误删；`tools/verify_installed_jar.py`
现在反过来断言**这个 class 不在产物里**。

`ItemInHandLayerMixin` 的注释里仍保留着"为什么不做生物分支"的说明（§15.2 / §13），
那是设计决策，不是诊断代码，别一起删掉。

# 19. 把 Farmer's Delight 与 Soul Fire'd 两个前置接进 `libs/`

`libs/` 里的 jar 会被 `build.gradle` 的 `fileTree('libs')` **自动**收进
`compileOnly` + `localRuntime`（三个必需依赖 framework/geckolib/curios 单独 `implementation`），
所以"接入"只需把 `准备的前置/` 里那两个 jar 复制过来（注意 PowerShell：文件名带 `[]` 时
必须用 `-LiteralPath`，否则 `[农夫乐事]` 会被当成通配符，复制静默失败）：

```
准备的前置/soul-fire-d-neoforge-1.21-6.1.0.jar              -> libs/soul-fire-d-neoforge-1.21-6.1.0.jar
准备的前置/[农夫乐事] FarmersDelight-1.21.1-1.3.4.jar        -> libs/FarmersDelight-1.21.1-1.3.4.jar
```

接进来**立刻暴露了一个会崩游戏的真 bug**——这正是之前没接进来时查不到的那类问题。

## 19.1 `ANTHRALITE_KNIFE` 在装了农夫乐事时必崩：`KnifeItem` 构造器改签名了

0.5.5 用反射建这把刀，写死了 1.20.1 的构造器：

```java
knifeItemClass.getConstructor(Tier.class, float.class, float.class, Properties.class);
... newInstance(ModTiers.ANTHRALITE, 0.5F, -2.0F, new Properties());
```

而 Farmer's Delight 1.21.1-1.3.4 的 `KnifeItem` **只有** `(Tier, Properties)`（javap 可查），
并且攻击力/攻速改从 properties 走——他们自己的注册就是这么做的：

```java
// FD ModItems.knifeItem(Tier tier):
new Item.Properties().attributes(KnifeItem.createAttributes(tier, 0.5F, -2.0F))
// KnifeItem.createAttributes 是继承自原版 DiggerItem 的 public static
```

于是老代码在**物品注册阶段**（也就是启动时）抛 `NoSuchMethodException` →
`RuntimeException("Failed to create ANTHRALITE_KNIFE")` → **装了农夫乐事就启动崩**。
修法：改用 `(Tier, Properties)`，攻击力/攻速用原版
`DiggerItem.createAttributes(ModTiers.ANTHRALITE, 0.5F, -2.0F)` 塞进 properties
（就是 0.5.5 当年传的那两个数），仍保留反射（农夫乐事是可选依赖，没有它时
`KnifeItem` 绝不能被解析）。

**实机验证**（`tools/rcon_item_exists.py`，靠"召唤带该物品的掉落物再读回"判断注册与否——
未知 id 不会让数据包加载报错，日志里看不出来）：

```
scguns:anthralite_knife     REGISTERED   (Anthralite Knife)      <- 显示名正确，说明 lang/model 也对上了
farmersdelight:iron_knife   REGISTERED   （对照组：FD 确实加载了）
minecraft:iron_ingot        REGISTERED   （对照组：探针本身有效）
scguns:definitely_not_an_item  MISSING   （对照组：假 id 会被认出来）
```

## 19.2 灵魂火兼容：API 搬到了 Prometheus

0.5.5 调的是 `it.crystalnest.soul_fire_d.api.FireManager.setOnFire(entity, seconds, SOUL_FIRE_TYPE)`。
Soul Fire'd 的 **1.21 重写版把这个 API 整个搬到了 Prometheus**：

* `soul_fire_d` 6.1.0 的 jar 里**没有** `api.FireManager`（只有 13 个类）；
* 它的 `it.crystalnest.soul_fire_d.fire.FireRegistry` 静态初始化里
  `SOUL_FIRE_TYPE = it.crystalnest.prometheus.api.FireManager.SOUL_FIRE_TYPE`，
  并用 `FireManager.fireBuilder(...)` 注册（灵魂火焰粒子、亮度 10、伤害 2.0）；
* `it.crystalnest.prometheus.api.FireManager` 有 **同名同签名** 的
  `setOnFire(Entity, float, ResourceLocation)`；
* Prometheus 是 soul_fire_d 的**必需前置**，所以"先判断 soul_fire_d 再调 Prometheus"是安全的。

所以 `ScorchedGuns.setSoulFireOnEntity` 与 `FakeSoulFireBlock.entityInside` 现在恢复成
0.5.5 的结构（`if (soulFiredLoaded) { try { FireManager.setOnFire(...) } catch { 普通火 } }`），
只把包名换成 Prometheus。**实机验证**（`tools/rcon_soul_fire_check.py`）：把铁傀儡丢进
`scguns:fake_soul_fire`，3 秒后 Health 100 → 88、Fire 160（8 秒）、
实体上带 Prometheus 的火类型 `FireType = "minecraft:soul"`。
（保留说明：Prometheus 自己也会给火方块"打类型"，所以严格说不能 100% 归因于我们这次显式调用；
但玩法结果与 0.5.5 一致。）

## 19.3 "可选依赖在运行时不解析"这条**实测过**

新代码直接 `import it.crystalnest.prometheus.api.FireManager`（0.5.5 也是直接引用），
所以必须确认：**没装这些模组时不会 `NoClassDefFoundError`**。做法是临时把
`build.gradle` 的 `localRuntime` 过滤掉 prometheus / soul-fire-d / FarmersDelight（`compileOnly` 不动，
否则编译都过不去），跑一次 `runServer`：

```
Done (3.932s)!   ERROR/FATAL = 0   三个模组均未加载（"Found valid mod file" 0 条）
```

只有一条无害的 `ClassNotFoundException: org.jetbrains.annotations.ApiStatus$ScheduledForRemoval`
（其他模组的 mixin 探针，一直存在）。验证完 `git checkout -- build.gradle` 还原。
**结论：反射 + 标志位守卫的写法，对没装这些模组的玩家是安全的。**

## 19.4 顺手记住的两个 RCON 实机测试环境事实

1. **没有玩家在线时，普通区块"加载但不 tick 实体"**：召唤出的实体 Age 恒为 0、不下落，
   于是 `entityInside`、火伤、AI 全都观察不到。先 `/forceload add <cx> <cz>` 才有实体 tick
   （`tools/rcon_tick_probe.py` 就是用来确认这件事的）。
2. **`BlockState#entityInside` 只在实体"移动"时调用**（1.21 把它挂在 `Entity#move` →
   `tryCheckInsideBlocks` 上），所以静止不动的实体站在火里不会触发；测试要让实体**穿过**火方块。

## 19.5 顺带核实、**不需要修**的一处

0.5.5 还注册过一个自定义配方条件 `scguns:soul_fired_mod_loaded`
（`compat/SoulFiredModCondition`）。我把 0.5.5 原始 jar 里所有 JSON 扫了一遍：
**没有任何配方用它**（0 个文件），是死代码，所以本移植没有实现它，数据层也没有引用。

# 20. Sable 物理结构（sub-level）不兼容：射线检测绕过了 `BlockGetter#clip`

## 20.1 症状与根因

玩家反馈"当前不兼容 sable 物理结构"。根因是**射线检测的实现方式**：

* 0.5.5 对物理结构只有**一处**兼容代码：`ProjectileEntity.rayTraceBlocks` 里
  `if (valkyrienSkiesLoaded) return RaycastUtilsKt.clipIncludeShips(world, context);`
  —— 用 VS 的"带船的射线"替换自己那套逐格遍历。
* 本移植把它降级成了死代码：Valkyrien Skies 没有 1.21.1 版本，于是保留逐格遍历
  （`performRayTrace`），注释写着 "plain vanilla clip"。
* 但 **Sable 不往主世界加方块**：它把方块搬进 sub-level，并且**替换 `BlockGetter#clip`**
  （`dev.ryanhcode.sable.mixin.clip_overwrite.BlockGetterMixin`，原版遍历留作 `originalClip`）。
  javap 已确认 **`net.minecraft.world.level.Level` 没有覆写 `clip`**，所以 `Level`/`ServerLevel`
  继承的就是被 Sable 换掉的那个接口默认实现。
* 我们的逐格遍历直接 `world.getBlockState(blockPos)` —— **只看主世界** ⇒ 子弹穿过物理结构。

## 20.2 修法：把方块射线交回 `Level#clip`（与 0.5.5 对 VS 的做法同构）

```java
// ScorchedGuns
public static boolean sableLoaded;               // ModList.get().isLoaded("sable")
public static boolean physicsStructuresLoaded;   // sableLoaded || valkyrienSkiesLoaded

// ProjectileEntity.rayTraceBlocks
if (ScorchedGuns.physicsStructuresLoaded) {
   return world.clip(context);   // Sable 的实现先打 sub-level，再回落到原版遍历
}
return performRayTrace(...);     // 否则保持 0.5.5 的逐格遍历
```

与 0.5.5 的 VS 分支一样，这个模式下 `ignorePredicate`（忽略树叶）**不生效**，保持原样。

**这条也是给未来的通则**：物理模组只会替换 `clip`，不会往主世界加方块；所以任何
"自己做逐格遍历"的代码天然不兼容。全项目目前只有 `ProjectileEntity` 这一处是逐格遍历
（其余 20+ 处 `level.clip(...)` 调用点自动受益）。

## 20.3 验证

静态证据（javap）：Sable `BlockGetterMixin` 提供 `clip(ClipContext)` 默认实现 + `originalClip`；
`Level` 不覆写 `clip`。`tools/verify_installed_jar.py` 新增 3 条（`ScorchedGuns` 探测 `sable`、
暴露 `physicsStructuresLoaded`、`ProjectileEntity` 引用它）→ 39/39。

实机探测 `tools/rcon_sable_clip_check.py`（**部分成功**）：

* 对照组：空中水平射出的原版箭**继续飞**（`(15,125,0)` → `(-9.3, 90.5, 0)`，`inGround=false`）✓
  —— 探针有效；
* 生成 Sable 平台（`/sable spawn platform 5`）后，读到一支箭 `inGround=true` 停在
  **(7, 129, 7)**，而 `/execute if block 7 129 7 minecraft:air` → **Test passed**，
  即那里主世界是空气 ⇒ 箭只能停在被 Sable 搬走的方块上 ⇒
  **服务端 `Level#clip` 确实能打到 sub-level** ✓（正是我们现在委托的调用）。

**没能做到**：把平台挪到受控位置做"有/无结构"的对照射击——Sable 的 sub-level 参数语法没试出来
（`/sable spawn platform <size>` 可用，但 `/sable sub_level get @e` 一直 `Incorrect argument`；
`SubLevelSelectorType` 的字符是 e/i/n/r/v/l/t，解析器却要别的形式）。
**最终确认请玩家在客户端朝 Sable 结构打一发。**

## 20.4 顺带记录的环境事实

* **RCON 的命令源在 (0,0,0)**（不是世界出生点地面）。按命令源定位的指令（如
  `/sable spawn platform 5`）必须写成 `/execute positioned <x> <y> <z> run ...`。
* Sable sub-level 里的实体**不在主世界实体列表**里，`@e` 选择器看不到，
  用 `data get entity @e[...]` 判断"结构里的实体"不可靠。

## 20.5 已知限制（**没有**动，避免臆造）

* 本模组弹射物继承 `Entity` 而**不是原版 `Projectile`**（0.5.5 的设计），所以 Sable 针对
  `Projectile` 的 `ProjectileMixin`（开火前清零射手速度等）对它们不生效。若要让弹射物
  完全跟随物理结构运动，需另做——Sable 提供 `api.SubLevelHelper`
  （`pushEntityLocal`/`popEntityLocal`/`getVelocityRelativeToAir`）与
  `api.entity.EntitySubLevelUtil`（`kickEntity` 等）作为入口。
* `PenetratorBlockEntity` 这类"按主世界方块位置工作"的机器同样只看主世界，
  放在物理结构上不会作用于结构内方块。同类问题，与本轮反馈无关，未动。

# 21. 物理结构上的炮塔"只能朝一个方向打"：坐标系混用（**可修，已修**）

## 21.1 根因

玩家反馈：装在物理结构上的炮塔**能识别到敌人**，但**只能朝固定方向射击**。根因是**两套坐标系混用**：

* Sable 把方块搬进 sub-level（"plot"），所以**方块实体**的 `worldPosition` / `getBlockPos()`
  是**结构自身坐标系**（plot 坐标）；
* 而**实体**（玩家/怪）在 `level` 里报的是**世界坐标**；
* 炮塔的瞄准数学是 `dx = smoothedTargetX - (worldPosition.getX() + 0.5)`（两个类各 4 处），
  等于拿"世界坐标 − 结构坐标"⇒ 差值被整条结构的位移主导，**目标怎么动，算出来的角度几乎不变**
  ⇒ 表现就是"锁定敌人但只朝一个方向打"。
* 同一处还把 plot 坐标当世界坐标用：散布/枪口位置、开火音效、击中电弧粒子、
  muzzle flash 发包用的 chunk，全都会跑到结构在 plot 里的那个"影子位置"。

## 21.2 修法：加一个坐标系转换工具，把射线/发射/特效都搬回世界坐标

新增 `top.ribs.scguns.util.PhysicsStructureHelper`（**只有入口暴露 vanilla 类型**，
调用方不需要碰 Sable 的类型）：

```java
Vec3 toWorld(Level, BlockPos localPos, Vec3 localPoint);   // 结构坐标 -> 世界，不在结构里则 null
Vec3 toLocal(Level, BlockPos localPos, Vec3 worldPoint);   // 世界 -> 结构坐标，同上
```

实现用的是 Sable 的**官方 API**：`SubLevelContainer.getContainer(level)` →（`inBounds` 守卫）
→ `getPlot(new ChunkPos(pos))` → `plot.getSubLevel()` → `subLevel.logicalPose()`，
再调 `Pose3dc.transformPosition` / `transformPositionInverse`（companion 库，见 21.3）。

改的点（`tools/patch_turret_frames.py`，两个炮塔类各 9 处，脚本**幂等**、逐条断言锚点唯一）：

| 位置 | 改法 |
|---|---|
| `findTarget` 里保存 `smoothedTarget*` 的地方（**只此一处**） | 先把预测点转成炮塔自身坐标再存 ⇒ 后面所有 yaw/pitch/距离计算自动同框 |
| `hasLineOfSight` 的起点 | 用转换后的**世界**坐标（射线本来就在世界里） |
| `fire()` 的 `muzzlePos` | 局部枪口 → **世界**（弹药、弹道、muzzle flash、音效都用它） |
| 开火音效 | 从 `worldPosition`（plot）改为世界枪口位置 |
| 被电击时的电弧粒子 + 音效 | 同样转成世界坐标（否则特效出现在结构在 plot 里的影子处） |
| muzzle flash 的 `sendToTrackingChunk` | 按**世界**位置的 chunk 发（plot chunk 没有任何玩家在跟踪） |

## 21.3 编译期细节：Sable 的 API 库是 jar-in-jar

`dev.ryanhcode.sable.companion.*`（`Pose3d`、`SubLevelAccess`…）**不在 sable 的 jar 里**，
它在 `META-INF/jarjar/sable-companion-common-1.21.1-1.6.0.jar`（NeoForge 运行时会加载，
但 Gradle 不会自动放进编译类路径）。做法：

```
python tools/extract_jarjar.py libs/sable-neoforge-1.21.1-2.0.5.jar libs-compile
# -> libs-compile/sable-companion-common-1.21.1-1.6.0.jar（纳入版本库，35 KB）
```

`build.gradle` 里只加 **`compileOnly`**：

```groovy
compileOnly files('libs-compile/sable-companion-common-1.21.1-1.6.0.jar')
```

刻意**不加 `localRuntime`**：开发运行时由 Sable 自己的 jarjar 提供这些类，避免同一个类被加载两次。

（另一个坑：`tools/javap_class.py` / `javap_methods.py` 是为此写的——Windows shell 会把
`$` 和长 `-cp` 弄坏，导致 `javap 'a.b.Outer$Inner'` 报 "class not found"。）

## 21.4 验证

* 静态：`javap` 确认 `SubLevel.logicalPose()` 返回 `Pose3d`，`Pose3dc` 提供
  `transformPosition`/`transformPositionInverse`/`transformNormal`；`SubLevelContainer` 提供
  `getContainer`/`inBounds`/`getPlot`；`LevelPlot.getSubLevel()`。
* 产物：`tools/verify_installed_jar.py` 新增 3 条（helper 类在包里、两个炮塔类引用它）→ **42/42**。
* 代码：`javac` 0 错误、`gradlew build` 成功、14 个审计全 0。
* **实机部分需要玩家确认**：把炮塔装在物理结构上，看它是否随目标转动、弹道是否从炮口射出。
  （服务端 RCON 无法在一次会话里可靠地"组装一个含炮塔的 sub-level + 放一个目标"，
  这一条留给客户端。）

## 21.5 同一类问题还没动的地方（都属于"效果落在 plot 影子位置"）

`AmmoModuleBlockEntity` / `ShellCatcherModuleBlockEntity` 的粒子锚点、
`PolarGeneratorBlockEntity` 等方块实体的音效、`PenetratorBlockEntity` 的掘进，
以及各种 `level.playSound(null, this.worldPosition, ...)`。它们**不影响玩法判定**，
按"不做臆造"的原则没有一起改；将来若要收拾，套 `PhysicsStructureHelper.toWorld` 即可。

# 22. 子弹打中物理结构会把它推动/打滚（新功能）

## 22.1 需求与最终做法：**以"拳头的力"为单位**

玩家提出"射弹命中物理结构也许可以让这个结构滚动"，随后又给了**最好的校准参照**：
"**玩家空手左键物理结构产生的力是最好的**"。

于是去读 Sable 自己的出拳代码（`net.minecraft...ServerboundPunchSubLevelPacket.handle`），
它的冲量是：

```java
// Sable 原版逻辑（反编译）
double scale     = player.getAttribute(SableAttributes.PUNCH_STRENGTH).getValue();   // 默认 1.0
double strength  = punchCurve(normalMass) * SableConfig.SUB_LEVEL_PUNCH_STRENGTH_MULTIPLIER.getAsDouble();
double normalMass = 1.0 / massData.getInverseNormalMass(point, normal);
impulse = direction * (scale * strength);
```

* `punchCurve(double mass)` 是 **public static**（在 `ServerboundPunchSubLevelPacket` 里）——
  一条**随质量次线性增长**的曲线，这正是"打小船和打大船手感都合理"的原因；
* `SableAttributes.PUNCH_STRENGTH` 默认 **1.0**；
* 于是本模组的实现变成：**冲量 = punchCurve(法向质量) × Sable 的拳力系数 × 本次射击相当于几拳**，
  配置项 `gameplay.physicsStructureImpulse` 的单位就是**拳**（1.0 = 每 10 点伤害一拳）：

```java
// ProjectileEntity / TurretProjectileEntity
double punches = config * damage / 10.0;      // 10 伤害的步枪 = 正好一拳
PhysicsStructureHelper.applyShotImpulse(level, hitVec, deltaMovement, punches);
```

**数值感（把 punchCurve 复原后算的，拳力系数 k≈2.1 由 §22.6 实测反推）**：

| 结构质量 | 一拳的冲量 | 一拳带来的速度变化 |
|---|---|---|
| 5 kg | 6.76 | 1.35 m/s |
| 25 kg | 18.1 | 0.72 m/s |
| 242 kg（测试平台） | 62.3 | 0.26 m/s |
| 5000 kg（大船） | 293.8 | 0.059 m/s |

## 22.2 上一版为什么会让结构"直接消失"（教训）

上一版把 **`damage × 系数` 直接当冲量**丢给刚体——这个数**与刚体的质量模型毫无关系**，
也完全没参考 Sable 的手感曲线；同时**没有任何上界**。玩家实测：打上去结构**直接不见了**。

现在有三层保护，全部写成"速度"再换算回冲量（`PhysicsStructureHelper`）：

1. **质量曲线**：用 Sable 自己的 `punchCurve`，重结构本来就不动；
2. **单次上限**：一次命中最多给结构 **2 m/s**（常量 `MAX_SPEED_GAIN_PER_HIT`），
   所以霰弹一次 8 颗、跳弹连续命中都不会把结构"弹飞"；
3. **总速度上限**：`gameplay.physicsStructureMaxSpeed`（默认 **4** 格/秒，见 §22.6 的实测依据），
   超过就不再加速——**连射也不可能把结构推出世界**。

另外：`mass <= 0`（静态子级）直接跳过；所有输入做有限性检查（NaN 会让物理引擎彻底崩坏）；
命中点必须落在结构自身包围盒内（于是力臂、也就是旋转量，被结构尺寸天然限制住）；
调用点再包一层 `try/catch`，**物理兼容出问题绝不能让开枪本身崩掉**。

## 22.3 关键坑：**进入结构的弹丸会被 Sable 搬进结构的坐标系**

第一次实测时诊断日志打出的命中点是 `(20481037, 128.9, 20485128)` —— plot 坐标：

* 弹丸**飞进结构**的那一刻被 Sable 收进该结构的坐标系，于是
  `position()` / `HitResult.getLocation()` / `getDeltaMovement()` 全变成 **plot 空间**；
* 而 `RigidBodyHandle.applyImpulseAtPoint` 要的是**世界**坐标 ⇒ 直接用会打在几十万格之外。
* `PhysicsStructureHelper.applyShotImpulse` 因此先做帧转换：点用 `transformPosition`、
  **方向用 `transformNormal`**（方向不能带平移），不在结构里时按世界坐标原样使用。

> 与 §21 的炮塔问题是同一主题的两面：结构内方块实体是 plot 坐标、结构外实体是世界坐标、
> **进入**结构的弹丸又是 plot 坐标。写结构相关代码前先问"我这个坐标是哪一帧的"。
>
> **而且有两个坐标要各自检查**（§22.7 的教训）：Sable 的管线同时要"质量查询用的点"
> 和"施力用的点"，两个都得是**结构局部**坐标；只改对其中一个，症状分别是"完全没效果"
> （质量查询错 ⇒ 冲量 ≈1e-11）和"结构被扔上天"（施力点错 ⇒ 力臂 2.9e7 格）。


## 22.4 验证到什么程度

`tools/rcon_sable_impulse_check.py`（全服务端，不需要玩家）：用
`/sable storage find_all_sub_levels` 读所有子级位置、`/sable info <uuid>` 读质量/线速度角速度、
`/summon scguns:basic_turret`（实体 id 是 `basic_turret`，不是 `turret_projectile`）发射炮弹，
并用原版箭做对照。**炮弹用 `TurretDamage 10`** —— 配置单位就是"每 10 伤害一拳"，
所以这才是"一拳"的参照；早先测试用的 500 伤害等于 50 拳，只能证明"离谱的冲量确实能把东西打飞"。

* ✅ **命中确实到达刚体**：诊断日志 `applying strength=32.335 magnitude=32.335 punches=1.0`
  —— `magnitude == strength`，说明**三层上限一个都没削减**，送进物理管线的就是
  Sable 出拳时那个数（同一次命中的 `normalMass=70.82`，位置靠边，所以比正面命中小）；
* ✅ **量级等于 Sable 自己的出拳冲量**（见 §22.1 表 + §22.6 的反推）；
* ✅ **调用路径与出拳完全相同**（`javap -c` 核对）：`RigidBodyHandle.applyImpulseAtPoint`
  → `PhysicsPipeline.applyImpulse(body, point, impulse)`，和
  `ServerboundPunchSubLevelPacket.handle` 走的是同一个接口方法；
* ⚠️ **仍未能观察到结构真的位移**：专用服务器上这些命令生成的平台**根本不参与模拟**
  （对照组的 6 支原版箭同样让它"位移 0.000 格"）。所以"打上去会不会滚"依旧请玩家在
  **有玩家在旁的真实机械**上确认——玩家在场时 Sable 才会真正推进该刚体。

## 22.5 顺带记下的 Sable 命令/API 用法（省得再摸）

```
/sable storage find_all_sub_levels     # 所有子级：uuid、世界位置、世界包围盒
/sable info <uuid>                    # 位置、朝向、质量、线速度、角速度
/sable forceload add <uuid>           # 加载票据（要求结构已加载）
/sable spawn platform 5               # 生成 5x5 测试平台（落在世界出生点，不是命令源）
/sable physics impulse <sub_level> linear <x> <y> <z>
```

只用到的公开 API：`SubLevelContainer.getContainer/inBounds/getPlot`、`LevelPlot.getSubLevel`、
`SubLevel.logicalPose`、`Pose3d.transformPosition/transformPositionInverse/transformNormal`、
`ServerSubLevel.getMassTracker`、`MassData.getMass/getInverseNormalMass`、
`RigidBodyHandle.of(ServerSubLevel).applyImpulseAtPoint(point, force)`（**参数顺序是"点、力"**，
用 `javap -l` 的 LocalVariableTable 核对过）、`ServerboundPunchSubLevelPacket.punchCurve`、
`SableConfig.SUB_LEVEL_PUNCH_STRENGTH_MULTIPLIER`。

## 22.6 玩家反馈"没有效果"的**真正**根因：法向质量算在了错误的坐标系（已实测）

上一版（`.bak-punchframe`）虽然已经改成"以拳为单位"，但 `getInverseNormalMass` 收到的是
**世界坐标**的点与法向，而 Sable 要的是**结构自身坐标系**（它的出拳处理器先调
`transformPositionInverse` / `transformNormalInverse` 再查质量）。结果不是报错，而是**静默失效**：

同一次命中，两个坐标系各算一遍（临时诊断，已删除）：

```
localInv=0.014120  localNormalMass=70.82   worldInv=3.411e11  mass=242.0
applying strength=32.335 magnitude=32.335 punches=1.0
```

| 传入的坐标系 | `getInverseNormalMass` | 法向质量 | `punchCurve` 后的冲量 |
|---|---|---|---|
| 结构局部（**现在**） | 0.01412 | 70.82 | **32.335**（= 一拳，正是玩家认可的力度） |
| 世界（**上一版**） | 3.41e11 | 2.9e-12 | ≈ **1e-11**，等于零 |

也就是说上一版打上去的冲量是 `1e-11` 量级——玩家看到的"完全没效果"就是这个；
上一轮我把"结构消失"归因于冲量过大，其实那一版真正的毛病是**太小**（`punchScale` 之外
还有一个坐标系错误），这点必须写下来，免得再犯同样的归因错误。

反推 Sable 的拳力系数（两处独立数据互相印证）：

* 质量 242、正面命中：`punchCurve(241.94) × k = 62.255`（50 拳 → 3112.75）；
* 质量 242、偏心命中：`punchCurve(70.82) × k = 32.335`（1 拳）；
* 我复原的曲线在这两点给出 29.65 / 15.40 ⇒ **k ≈ 2.1**（即
  `SableConfig.SUB_LEVEL_PUNCH_STRENGTH_MULTIPLIER` 的当前取值）。

于是**一拳带来的速度变化**（配置默认 `physicsStructureImpulse = 1.0`）：

| 结构质量 | 一拳冲量 | 速度变化 |
|---|---|---|
| 5 | 6.76 | 1.35 m/s |
| 70（偏心命中） | 32.3 | 0.46 m/s |
| 242（测试平台） | 62.3 | 0.26 m/s |
| 5000（大船） | 293.8 | 0.059 m/s |

连射时的总上限因此从 8 格/秒下调为 **4 格/秒**：30 发弹匣全中最多让 242 质量的平台
累积到 4 格/秒（0.26 × 30 = 7.7，被上限截住），既看得出来，也不会把它推出世界。

**验收这一步怎么自测的**：`tools/verify_installed_jar.py` 新增 4 项检查（§22.6 的坐标系、
`punchCurve`、拳力系数、速度上限），并用 `SCGUNS_JAR=` 指向修复前的旧 jar 跑了一遍——
旧 jar 在"impulse normal is converted into the structure frame"上**必须** FAIL
（实测 49/50），现在装着的 jar 50/50 通过。

## 22.7 玩家的第二次实测：结构被抛到 y=14022 —— **施力点也必须用结构局部坐标**

玩家截图（`/sable storage find_all_sub_levels`）里有两个结构停在
`269.9 / 14022.7 / -7238.6` 和 `410.1 / 1719.4 / 788.8`，也就是说刚被"修正过冲量"的版本
**仍然把结构扔上了天**。这次的原因和 §22.6 是同一个主题、**另一个参数**：

Sable 的出拳处理器把 **`localPosition` / `localDirection`**（`transformPositionInverse` /
`transformNormalInverse` 的结果）直接交给 `PhysicsPipeline.applyImpulse(body, point, impulse)`
——用 `javap -l` 的 LocalVariableTable 核对过这两个变量名。也就是说**管线读的是结构自身坐标**
（它就是 plot 坐标，数量级 2e7），不是世界坐标。§22.6 我只把**质量查询**改成了局部坐标，
**施力点却还在传世界坐标** ⇒ 线性冲量是对的，但**力臂错成了 2e7 格**：

```
leverLocal=4.94  leverWorld=2.897e7  size=15.10  strength=32.45 magnitude=32.45 mass=242 punches=1
```

| 传给管线的点 | 力臂 | 后果 |
|---|---|---|
| 结构局部（**现在**） | 4.94（结构尺寸 15.1 之内） | 扭矩被几何天然限制，ω 约 0.03 rad/s |
| 世界坐标（**上一版**） | 2.897e7（结构的 600 万倍） | 角冲量 ≈ r×p，而惯量只由结构本身决定 ⇒ ω 爆表、解算器发散 ⇒ 抛到 y=14022 |

这也解释了**最早那次"结构直接消失"**：只要力臂是错的，线性冲量再小也压不住自旋。
三个"速度上限"（单次 2 m/s、总 4 m/s）**只管线速度、管不了角速度**，所以挡不住这种爆炸——
这一点必须在文档里留着：**给刚体施力时，"力臂属于哪一帧"和"力有多大"一样重要。**

修法：`applyPunchAt` 现在把命中的世界点/法向用
`pose.transformPositionInverse` / `transformNormalInverse` 转成局部坐标再交给
`handle.applyImpulseAtPoint(localPoint, localNormal.normalize().mul(magnitude))`，
与出拳处理器逐参数一致（含方向向量本身也用局部系）。

**玩家世界里的善后**：那两个结构还在存储里，Sable 自带命令可以处理（`javap` 看到字面量）：

```
/sable sub_level remove <uuid>          # 删掉被扔飞的结构（截图里 y=14022、y=1719 那两个）
/sable sub_level teleport <targets> <x> <y> <z> [angle]   # 或者拖回来继续用
/sable sub_level get name <sub_level> / set name / clear name
```

**这一步的验收自测**：新增源码审计 `tools/audit_physics_impulse_frame.py`——
一旦 `applyImpulseAtPoint` 的第一个参数不是 `local*`、或第二个参数不是局部值、
或 `getInverseNormalMass` 没吃到局部点，就报错。用 `git show 86a2d1f:…PhysicsStructureHelper.java`
取出修复前的源码跑它，**必须**报 3 个问题（实测：`impulse point is 'worldPoint'…`），
当前源码 0 问题。临时诊断（`leverLocal/leverWorld`）已删除，jar 里 `SCGUNS-PHYS` 命中数为 0。

# 23. Sulfurhead：半透明"凝胶层"不显示（**全模型共有的 1.21.1 迁移漏洞**）

## 23.1 症状与结论

玩家报："sulfurhead 设定里只能受到玩家伤害，半透明材质无法渲染。"

两句要分开看，结论也不一样：

* **"只能受到玩家伤害"——本来就实现了，而且是实测过的**（见 23.3）；
* **"半透明材质无法渲染"——真 bug，而且不止 sulfurhead**：**全部 21 个模型类、57 处调用**
  都把顶点颜色（连同 alpha）丢掉了（见 23.2）。

## 23.2 根因：1.21.1 改了模型渲染入口，移植只改了签名没改方法体

1.20.1 的入口是 `renderToBuffer(..., float red, float green, float blue, float alpha)`，
1.21.1 改成把颜色打包成一个 `int`：

```java
// 1.21.1
public void renderToBuffer(PoseStack, VertexConsumer, int packedLight, int packedOverlay, int color)
public void ModelPart.render(PoseStack, VertexConsumer, int packedLight, int packedOverlay, int color)  // 新增五参版
```

移植时签名跟着改了 ✓，方法体却是照抄旧的**四参** `render(...)`：
`part.render(poseStack, vertexConsumer, packedLight, packedOverlay)` —— **颜色参数直接丢掉**。
丢掉的后果不是报错，而是"按纯白 + 完全不透明"渲染：

* `SulfurheadGelLayer` 传的是 `colorFromFloat(0.4F, 1F, 1F, 0.3F)`（alpha 0.4 的半透明外壳），
  模型把它丢掉 ⇒ 外壳变成**不透明的白色**，玩家看到的就是"半透明材质没渲染"；
* `SulfurheadPrimeOverlayLayer`（引爆闪烁）同样丢色 ⇒ 闪烁颜色不对；
* 影响面是**所有**有分层/染色的模型（21 个类、57 处），只是硫磺头最明显。

修法：`tools/patch_model_vertex_color.py` 逐个找到带 `int color` 的 `renderToBuffer` 方法体，
把里面每处四参 `render(...)` 改成五参并补上 `color`（57 处 / 21 个文件）。

**先排除掉的两个"看起来更可疑"的假设**（都做了证据，省得以后再查一遍）：

* **纹理本身没坏**：`tools/compare_textures.py` 把原版 0.5.5 jar 里的 1080 张 PNG 与移植资源
  逐张比对（大小 + sha256）⇒ **1079 张完全一致**，唯一差异是早已记录的 0 字节
  `painting/the_collective.png`；`sulfurhead.png`(5786B) 与 `sulfurhead_gel.png`(292B) 都是**逐字节相同** ✓；
* **渲染代码抄得没错**：`tools/diff_against_055.py` 逐行比对 0.5.5 与移植的
  `SulfurheadRenderer/GelLayer/Model/Entity` ⇒ 差异只有 `new ResourceLocation(...)`→
  `fromNamespaceAndPath(...)` 与颜色 API 的换算，**唯一实质差异就是这个丢色的方法体** ✓
  （参考移植 `ScorchedGunsNeoforge-main` 的凝胶层写法也与我们的修法一致 ✓）。

## 23.3 "只能受到玩家伤害"：0.5.5 的做法本来就在，而且实测有效

0.5.5 与参考移植的做法一致：

```java
public boolean hurt(DamageSource source, float amount) {
   if (!this.level().isClientSide && !(source.getEntity() instanceof Player)) return false;
   return super.hurt(source, amount);
}
```

**为什么这条能挡住枪以外的伤害**：子弹的 `DamageSource` 是
`new DamageSource(holder, directEntity = 弹丸, causingEntity = 射手)`（`ModDamageTypes.Sources.projectile`），
所以 `getEntity()` 返回的是**射手**——玩家开枪时就是 `Player` ✓，而爆炸、火焰、怪物攻击、
掉出世界等都拿不到 Player ⇒ 一律 `false` ✓（连它自己引爆的爆炸也伤不到它 ✓）。

**实测**（`tools/rcon_sulfurhead_damage_check.py`，专用服务器 + RCON，用原版僵尸做对照）：

```
start: sulfurhead 30.0 hp, zombie 20.0 hp
after 3 non-player damage sources: sulfurhead 30.0 hp (-0.0), zombie 11.1 hp (-8.9)
RESULT: the sulfurhead ignores non-player damage, the control zombie does not
```

对照组证明"这个测试确实能测到伤害"，30.0 → 30.0 才是有效结论。
唯一没法在专用服务器上验证的是**正面情形**（玩家本人/玩家的子弹打上去应当掉血）——
不能 `/summon` 玩家；但这条走的就是 `super.hurt`，且 `getEntity()` 是玩家 ✓。

## 23.4 这一步的验收自测

* 新增 `tools/audit_model_vertex_color.py`：只要某个 `renderToBuffer(..., int color)` 的方法体里
  还留着四参 `part.render(...)` 就报错。**自测**：用 `git show HEAD:` 取出打补丁前的 21 个模型
  跑它 ⇒ 实测 **57 个问题**；打补丁后 ⇒ **0 问题**（23 个模型、57 处调用全部通过）；
* `tools/verify_installed_jar.py` 新增 4 项（五参 part render 存在、四参 descriptor **不再被引用**、
  凝胶层仍是 `entityTranslucent`），并**用旧 jar 自测**：旧的装好的 jar 实测 **54/57**，
  三项"passes the vertex colour to its parts"必须 FAIL ✓，新 jar **57/57** ✓。
  > 注意踩过的坑：一开始用"某 descriptor 出现次数 ≥2"来判定，结果**新旧 jar 都通过**——
  > class 文件的常量池会去重，同一 UTF-8 项只存一份，出现 20 次也只算 1 次。
  > 改成"四参 descriptor **不再出现**"才真正能区分 ✓（"不能失败的检查等于没有检查"）。

## 23.5 按玩家要求去掉"只受玩家伤害"（**有意偏离 0.5.5**）

玩家明确要求："我想把 sulfurhead 只受玩家伤害的特性去掉"。删掉的就是这一段（0.5.5 原文）：

```java
public boolean hurt(DamageSource pSource, float pAmount) {
   if (!this.level().isClientSide && pSource.getEntity() instanceof Player) {
      return super.hurt(pSource, pAmount);
   } else {
      return !this.level().isClientSide && !(pSource.getEntity() instanceof Player) ? false : super.hurt(pSource, pAmount);
   }
}
```

删掉后走 `Mob.hurt`，与普通怪物一致。**回滚方法**：把上面的方法原样放回
`SulfurheadEntity`（`performRangedAttack` 之后、`registerGoals` 之前）即可；
同样的代码块也留在源码注释里（§23.5 位置）以免以后翻文档。

**副作用检查（确认没有连带伤害）**：这个怪并不会用 `level.explode` 自爆，它的"喷发"是
`spawnGasCloudAndDie()` —— 生成毒气云后 `this.discard()`，所以**不存在"被自己的爆炸打死"**的问题；
唯一的行为变化是 `HurtByTargetGoal` 现在会反击任何伤害它的来源（而不是只反击玩家），这正是
"与普通怪物一致"的含义。

**实测（`tools/rcon_sulfurhead_damage_check.py`，脚本语义已随本次改动反转）**：同一组
非玩家伤害源打硫磺头和对照僵尸，两者掉血应当接近：

```
after 3 non-player damage sources: sulfurhead 30.0 hp (-x.x), zombie 20.0 hp (-x.x)
RESULT: the sulfurhead now takes non-player damage like any other monster
```

（脚本内置"对照僵尸必须掉血"的断言：对照组不掉血就判定测试无效，而不是当成通过。）

**验收自测**：`verify_installed_jar.py` 新增 1 项 —— `SulfurheadEntity.class` 里
**不应再出现** `(Lnet/minecraft/world/damagesource/DamageSource;F)Z` 这个描述符
（该描述符只在声明/调用该重写时进常量池）。用**改动前**的 jar 跑它必须 FAIL（实测如此），
改动后通过 ✓。

# 24. 手榴弹右键直接爆炸 —— **1.21.1 改了 `getUseDuration` 的参数**（同类 bug 第 3 次）

## 24.1 症状与根因

玩家报："手榴弹类武器无法正常丢出，右键直接爆炸。"

1.21.1 把 `Item` 的这个方法**加了一个参数**：

```java
// 1.20.1
public int getUseDuration(ItemStack stack)
// 1.21.1（用 javap 核对过，1.21.1 只有这一个）
public int getUseDuration(ItemStack stack, LivingEntity entity)
```

移植沿用了 1.20.1 的一参签名 ⇒ **它不再重写任何东西**，变成一个没人调用的私有辅助方法，
而引擎拿到的是父类默认值 **0 tick**。于是 `startUsingItem` 下一 tick 就"用完"了，
直接进 `finishUsingItem` —— 那里面是 `grenade.onDeath()`，也就是**在手里炸** ✓✓，
而且**根本走不到 `releaseUsing`（投掷）那一步**，所以"丢不出去" ✓✓。

**为什么之前一直没被发现**：物品内部调用的是 `this.getUseDuration(stack)` ✓，
它解析到**本类自己的那个一参方法**（返回 `maxCookTime` ✓），所以引信计算、动画时长
看起来全都自洽 ✓，只有**引擎**看到的是 0 ✗ —— 典型的"编译通过、逻辑自成一体、就是不管用"。

## 24.2 受影响的不止手榴弹

全树 **16 处**同一个签名问题 ⇒ 所有"需要按住一会才生效"的物品都变成**瞬间完成**：

| 物品 | 原本的行为 | 之前实际 |
|---|---|---|
| `GrenadeItem` / `StunGrenade` / `GasGrenade` / `BeaconGrenade` / `ChokeBomb` / `NailBomb` / `SwarmBomb` / `HellfireBomb` / `MolotovCocktail` / `ThrowableShotball` | 右键**开始拉弦**，松手投掷，弦烧完在手里炸 | **右键立刻在手里炸**（玩家报的 bug） |
| `HealingBandageItem` / `ColdPackItem` / `AirCanisterItem` / `FuelAmmoItem` | 按住一段时间完成 | 瞬间完成 |
| `MetalDetectorItem` / `RangeFinderItem` | 按住扫描 | 瞬间扫描 |
| `GunItem` | `getGeneral().getRate() * 4`（枪的近战/使用动作时长） | 瞬间完成 |

**修法**（`tools/patch_get_use_duration.py`）：16 处改成两参签名 + **补上 `@Override`**，
并把 18 处内部调用改成传实体（`onUseTick` 传 `player`、`releaseUsing` 传 `entityLiving`）。
**补 `@Override` 本身就是验收**：签名只要再漂一次，javac 直接编译失败，
不会再出现"静默失效"（这次编译报的 18 个错就是这么发现的）。

## 24.3 防复发：`tools/audit_stale_overrides.py`

这是本移植**最贵的一类 bug**（已发生 3 次：`finalizeSpawn` 多一个 Forge 参数、
`getUseDuration` 多一个实体参数、`renderToBuffer` 颜色参数被丢），共同形态是
**"方法签名过期 ⇒ 编译通过 ⇒ 什么都没重写"**。所以写了一个通用检查：

1. 自己解析 class 文件（常量池 + 方法表 + 父类/接口 ✓，纯 Python，不需要 javap）✓；
2. 对每个模组类，沿**父类 + 接口**的祖先图（传递闭包 ✓）查找**同名但描述符不同**的方法
   ⇒ 命中即报 ✓；
3. 祖先信息**合并所有声明该类的 jar**（NeoForge 通过 `IBlockExtension` 之类的接口给原版类
   加了很多重载，只看单个 jar 会把合法重写全部误报 ✓）；
4. 判定规则（**先写了一版错的，这里记录教训**）：第一版用"同名但签名不同"就报，
   再用一个"基线文件"把 277 条现存命中记下来当作"已复核" ✓ —— 结果那个基线把**两个**
   `getDefaultAttributeModifiers(ItemStack)` 命中一起吸收了，而它们其实是
   **NeoForge `IItemExtension` 的默认方法**（1.21.1 确实存在 ✓，实测 `iron_bayonet` 属性正常 ✓）
   ⇒ 不是 bug ✓。**教训：不要用"把现状记成基线"当门禁**，那是把未知当成已知 ✓。
   现在的规则是"**任何祖先都没有这个精确签名**才算可疑"（同名+精确签名都查 ✓），
   并额外提供 `--prefix-only`：只列"参数表是另一个的前缀"的命中（也就是"API 多/少了一个参数"
   这种真正的过期形态 ✓，`getUseDuration(ItemStack)` vs `(ItemStack, LivingEntity)` ✓）。
   ⚠️ 它仍是**诊断工具**而不是门禁：实测 6 条可疑项逐条读代码后全部排除
   （`onDataPacket(2参)` 是委托给 3 参版的辅助重载 ✓、`getData()`/`getDirection(...)`/`getDamage()`
   是同名的模组方法 ✓、paxel/bayonet 那条是 NeoForge 接口默认方法 ✓）。
   真正的门禁是**编译期**：修好的方法一律加 `@Override`，签名再漂就直接编译失败 ✓。


**自测（关键）**：把改动前那个 jar 的 class 解出来再跑同一个检查
（解包命令：`python -c "import zipfile,pathlib; z=zipfile.ZipFile(r'<旧jar>'); out=pathlib.Path('build-logs/classes-before-use'); [ (out/n).parent.mkdir(parents=True, exist_ok=True) or (out/n).write_bytes(z.read(n)) for n in z.namelist() if n.startswith('top/ribs/scguns/') and n.endswith('.class') ]"`，
然后 `SCGUNS_CLASSES=build-logs/classes-before-use python tools/audit_stale_overrides.py` ✓）
⇒ 实测报出 **16 条 NEW**，而且每条都精确指向
`item/GrenadeItem#getUseDuration(Lnet/minecraft/world/item/ItemStack;)I vs
net/minecraft/world/item/Item(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)I`
✓✓ —— 也就是说这个工具**本来就能提前抓到这个 bug**；当前代码跑 ⇒ **0 new** ✓。
检查当前 6290 个方法与 995 个无法解析的祖先链（模组自身类在 classpath 上找不到，属正常 ✓）。

**验收**：`gradlew build` 成功（`@Override` 通过编译 = 签名正确 ✓）、18 项审计全清、
`verify_installed_jar` 新增 6 项（`GrenadeItem`/`MolotovCocktailItem`/`SwarmBombItem`/
`NailBombItem`/`GunItem`/`HealingBandageItem` 含两参描述符 ✓），用改动前的 jar 跑必须 FAIL
（实测 58/64）✓，装上后 64/64 ✓，`runServer` 到 `Done` 且之后 0 ERROR/FATAL ✓。

**未验证的部分**：真正的"右键投掷"需要玩家客户端（专用服务器不能 `/summon` 玩家）——
但机制上现在**引擎能看到 60 tick 的拉弦时间**（`GRENADE` 的 `maxCookTime` ✓），
投掷路径 `releaseUsing` 也才会被调用 ✓；`@Override` 让签名由编译器把关 ✓。

# 25. Anthralite 系列工具"没有属性" —— 1.21 把工具属性挪进了物品组件

## 25.1 症状与根因

玩家报："anthralite 系列工具没有属性。"

1.20.1 把攻击力/攻速**作为构造参数**交给工具类：

```java
new PickaxeItem(ModTiers.ANTHRALITE, 1, -2.8F, new Properties())   // 0.5.5
```

1.21 把这两个数字挪进了物品的 **`ATTRIBUTE_MODIFIERS` 组件**，工具类构造函数只收 `(Tier, Properties)`：

```java
new PickaxeItem(ModTiers.ANTHRALITE,
    new Properties().attributes(PickaxeItem.createAttributes(ModTiers.ANTHRALITE, 1, -2.8F)))   // 1.21.1
```

移植时**只删掉了两个数字、没有补 `.attributes(...)`** ⇒ 这 5 件工具**一条属性修饰符都没有**：
攻击力和攻速退回裸手水平（"没有属性" ✓），但挖掘等级/挖掘速度来自 `Tier` ⇒ 挖矿看起来还是正常的，
所以很容易被忽略。

**受影响的 5 件**（`ModItems` 里直接 `new` 原版工具类的那几件）：
`anthralite_pickaxe` / `anthralite_sword` / `anthralite_axe` / `anthralite_shovel` / `anthralite_hoe`。
模组自己的工具类（`WaraxeItem`、`CogMaceItem`、`AnthraliteHammerItem`）**早就改成属性组件了** ✓ ——
只有这几件"直接用原版类"的漏了 ✓。

## 25.2 数值（沿用 0.5.5，未改平衡）

| 物品 | 0.5.5 构造参数 | 现在的属性修饰符（实测） |
|---|---|---|
| `anthralite_pickaxe` | `(1, -2.8F)` | `attack_damage=3.50` `attack_speed=-2.80` |
| `anthralite_sword` | `(3, -2.4F)` | `attack_damage=5.50` `attack_speed=-2.40` |
| `anthralite_axe` | `(5.0F, -3.0F)` | `attack_damage=7.50` `attack_speed=-3.00` |
| `anthralite_shovel` | `(1.5F, -3.0F)` | `attack_damage=4.00` `attack_speed=-3.00` |
| `anthralite_hoe` | `(-3, -3.0F)` | `attack_damage=-0.50` `attack_speed=-3.00` |

（表里是**修饰符本身**；实际伤害还要加上玩家的 1 点基础，例如剑 = 1 + 5.5 = 6.5，
与 0.5.5 的 `1 + 3 + 2.5(ANTHRALITE 的 tier 加成)` 完全一致 ✓）

## 25.3 怎么"量"出来的（不靠肉眼）

临时加了一个 **GAME 总线**上的 `ServerStartedEvent` 诊断，用战斗同一套查询
（`ItemStack#forEachModifier(EquipmentSlotGroup.MAINHAND, …)`）把每件工具的有效属性打出来：

```
[SCGUNS-ATTR] scguns:anthralite_pickaxe -> attack_damage=3.50 ADD_VALUE  attack_speed=-2.80 ADD_VALUE
[SCGUNS-ATTR] scguns:anthralite_sword   -> attack_damage=5.50 ADD_VALUE  attack_speed=-2.40 ADD_VALUE
...（5 件全部有值；修之前这里会是 `<NO ATTRIBUTES>`）
```

> 踩坑记录：第一次把诊断放进 `ModCommonEventBus`（`@EventBusSubscriber(bus = Bus.MOD)`），
> 结果**一行日志都没有**——`ServerStartedEvent` 是 **GAME 总线**事件，MOD 总线的订阅者根本不会收到 ✓。
> 第二次终于跑起来，却在 `ANTHRALITE_PAXEL` 上**空指针崩服**——因为
> `anthralite_paxel` / `anthralite_knife` 是**条件注册**的（分别要求 Create: Iron Works 与 Farmer's Delight），
> 字段在没装那个模组时是 **null** ✓。诊断最终只覆盖必然存在的物品 ✓，临时类已删除
> （jar 里 `SCGUNS-ATTR` 命中数为 0 ✓）。

**顺带确认了两件本来担心的事**：

* `AnthralitePaxelItem` / `BayonetItem` 用的是 `getDefaultAttributeModifiers(ItemStack)` 重写
  （NeoForge 的 `IItemExtension` 默认方法 ✓，1.21.1 确实存在 ✓）——实测 `scguns:iron_bayonet`
  打出了 `attack_damage=1.50` ✓ ⇒ **这条路径是生效的** ✓，两者都没问题（它们的数字也与 0.5.5 一致 ✓）；
* `anthralite_paxel` 只在装了 Create: Iron Works 时才注册 ✓ ——玩家若没装这个模组，
  "paxel 没属性"根本不是 bug（它不存在 ✓）。

## 25.4 防复发 + 验收

* 新增 `tools/audit_item_attributes.py`：扫描 `ModItems.java` 的每个 `REGISTER.register(...)`，
  凡是 `new PickaxeItem/AxeItem/ShovelItem/HoeItem/SwordItem(...)` 而整段里没有 `.attributes(`
  的一律报错 ✓。**自测**：用 `git show HEAD:…ModItems.java`（补丁前）跑 ⇒ 实测报 **5 条**
  （pickaxe/sword/axe/shovel/hoe ✓），当前源码 ⇒ **0 条** ✓；
* `verify_installed_jar.py` 新增 1 项：`ModItems.class` 里必须出现
  `(Lnet/minecraft/world/item/Tier;IF)Lnet/minecraft/world/item/component/ItemAttributeModifiers;`
  （即 `(Tier, int, float)` 形式的 `createAttributes` ✓）。**自测**：改动前的 jar 该项 **FAIL**
  （实测 65/66）✓，新 jar 66/66 ✓。
  > 同一位置本来还想加一个 `(Tier;FF)` 的检查，实测**新旧 jar 都通过** ⇒ 因为刀（knife）早就用了
  > 那个 helper ⇒ 这种"不可能失败的检查"直接删掉，不留在门禁里充数 ✓。

# 26. 施力点改为**射手（玩家）所在位置**——与 Sable 出拳完全同构

## 26.1 玩家指出的问题

玩家报："射弹推动物理结构不会计算玩家的位置。"

核对 Sable 出拳的字节码（`javap -c -l ServerboundPunchSubLevelPacket.handle`）后确认玩家说得对：

```
320: pose.transformPositionInverse(player.position())   →  局部变量 17  = localPosition
329: pose.transformNormalInverse(direction)             →  局部变量 18  = localDirection
342: computeStrengthScalar(subLevel, localPosition, localDirection)      ← 质量也在玩家位置查
358: aload 17 (localPosition)  ← 施力点
377: PhysicsPipeline.applyImpulse(body, localPosition, localDirection * 强度)
```

**出拳并不是"打在哪个方块就在哪里施力"** —— 它是把力施加在**玩家自己所站的位置**（并沿玩家视线方向），
质量查询用的也是这个点 ✓。而我们的射弹用的是**命中点** ✗，所以结果与玩家站位无关 ✓。

玩家选择的口径：**完全照出拳**（一律用玩家位置，含质量查询）✓ ——本节即按此实现。

## 26.2 改法

* `PhysicsStructureHelper.applyShotImpulse(level, hitPoint, forcePoint, direction, punches)`：
  `hitPoint` 只用来**找到结构**（射手通常在结构外，不能拿它当判定点 ✓），
  `forcePoint` 用来**查质量 + 施力** ✓（世界坐标，内部统一转成结构局部坐标 ✓，与出拳逐参数一致 ✓）；
* `ProjectileEntity` 传 `this.shooter.position()` ✓（射手是玩家时就是玩家位置 ✓；射手为空
  ——发射器、炮塔、丢失射手的弹丸——则由 helper 回退到命中点 ✓）；
  `TurretProjectileEntity` 传 `getOwner()` 的位置 ✓（炮塔弹丸现在没有 owner ⇒ 回退命中点 ✓）；
* **新增自旋上限** `gameplay.physicsStructureMaxSpin`（默认 3.0 rad/s）+ 单次上限
  `MAX_SPIN_GAIN_PER_HIT = 1.5 rad/s` ✓：因为"施力点在射手处"意味着**远距离射击的力臂可以很长**，
  这是出拳从不遇到的问题（拳头只够 5 格 ✓）。诱发角速度用 Sable 自己的**惯量张量**精确算出
  （`MassData.getInverseInertiaTensor` ✓），超限就把冲量按比例缩小 ✓ —— 也就是说
  **正常出拳距离内这个上限根本不介入**（实测见 26.3 ✓）。

## 26.3 实测（专用服务器，无玩家 ⇒ 用临时命令替代"玩家站位"）

发射器/炮塔弹丸没有 owner、命令生成的弹丸不保存 shooter ✓，所以专门加了一个临时命令
`/scgunsphysdebug <命中点> <施力点>`（GAME 总线注册 ✓，用完已删除、jar 里无残留 ✓），
分别用"出拳距离 5 格"和"200 格外"两种施力点各打一发：

```
lever=5.07    spinPerImpulse=1.247e-4  allowedSpin=1.5  strength=61.94  beforeSpin=61.94  afterSpin=61.94  mass=242
lever=199.82  spinPerImpulse=1.484e-4  allowedSpin=1.5  strength=61.77  beforeSpin=61.77  afterSpin=61.77  mass=242
```

* ✅ **施力点确实换成了传入的点**：力臂 5.07 / 199.82 正是两个施力点到结构的距离 ✓
  （改之前永远是命中点 ⇒ 力臂会是个位数 ✗）；
* ✅ **出拳距离内与出拳完全一致**：`beforeSpin == afterSpin == 61.94` ⇒ 自旋上限一点没削 ✓；
* ✅ **强度对施力点不敏感**：5 格 61.94 / 200 格 61.77 ✓（Sable 的法向质量基本只看法向 ✓）；
* ⚠️ **实测自旋比预想小得多**：200 格力臂算下来也只有 `61.77 × 1.484e-4 ≈ 0.0092 rad/s`
  （5 格时 0.0077 rad/s ✓）⇒ Sable 报出来的惯量比"按结构尺寸估算"大得多，
  所以**这个自旋上限在常规情况下永远不会介入** ✓。它留着只作为兜底（极端小的结构才可能触发 ✓），
  文档如实记录，不吹成"保护了你" ✓。
* 反过来这也解释了 §22.7 的事故量级：当年力臂是 **2.9e7** ✗ ⇒
  ω ≈ 2.9e7 × 32 × 1.2e-4 ≈ **1.1e5 rad/s** ⇒ 解算器直接炸 ✓✓ 与"飞上天"完全吻合 ✓。

## 26.4 验收

* `tools/audit_physics_impulse_frame.py` 已同步（施力点/法向仍必须是**结构局部**值 ✓，
  并接受由 `localNormal` 归一化而来的 `unitImpulse` ✓）⇒ **0 problem** ✓
  （该审计拿修复前的源码跑会报 3 条 ✓，见 §22.7 ✓）；
* `gradlew build` 成功、jar 里 `SCGUNS-PHYS` 与 `PhysicsDebugCommand` 命中数均为 0 ✓、
  `verify_installed_jar` 66/66 ✓、`runServer` 到 `Done` 且之后 0 ERROR/FATAL ✓；
* **未验证**：真正的"玩家开枪"路径（专用服务器没有玩家，弹丸也不持久化 shooter ✓）——
  但该路径只多了一句 `this.shooter.position()` ✓，其余数学与本次实测完全相同 ✓。

# 27. 打物理结构**底部**没反应 —— 命中瞬间 `getDeltaMovement()` 已被清零

## 27.1 症状与实测定位

玩家报："射击物理结构的底部没有反应。"

先按"复现优先"做：写了个脚本把**所有**遗留测试平台列出来、清洗世界、只留一个新平台 ✓，
然后分别打**侧面**（对照）、**底部慢速**、**底部快速**，并在 `applyPunchAt` 里临时打印
"候选结构数 / 命中点 / 包围盒 / 被哪一步拒绝" ✓。结果一句话就见底了：

```
[SCGUNS-PHYS] rejected: direction 5.000013228676376E-5 too short
```

`applyShotImpulse` 里有一条输入检查：飞行方向长度 ≤ 1e-4 就直接返回 ✗。而这次命中的
`getDeltaMovement()` 只有 **5e-5** —— 几乎为零 ✓ ⇒ **整发子弹被直接丢弃** ✓✓ ⇒ 底部没反应 ✓。

**为什么会是零**：Sable 会把飞进子级的弹丸**搬进该结构自己的坐标系** ✓（§22.3 已记录），
而这次转移**把速度也一起清掉了** ✗ —— 弹丸穿过结构边界的那个瞬间正是它的速度被抹掉的时刻 ✓，
所以从下方打（要穿过底面边界 ✓）尤其容易撞上这个 ✗。

## 27.2 修法：给方向加一条回退链

`applyShotImpulse` 现在用 `flightDirection(...)` 依次尝试：

1. **弹丸自身的 `getDeltaMovement()`** ✓（长度平方 > 1e-8 才算有效 ✓）—— 常规情况 ✓；
2. **命中面的反向法向** ✓（`-blockHitResult.getDirection().getNormal()` ✓，由调用方传入 ✓）——
   子级底面被击中时面法向朝下 ⇒ 反向即"向上"，正是这发的飞行方向 ✓✓；
3. **射手位置 → 命中点** ✓（helper 内部的最后兜底 ✓，与 §26 的"力在射手处"模型一致 ✓）；
4. 三者都不成立才放弃（此时也确实无从判断方向 ✓）。

两个调用点（`ProjectileEntity.onHit` ✓ / `TurretProjectileEntity.onHitBlock` ✓）都按这条链取方向 ✓。

## 27.3 验证

修好后再跑同一个脚本：**`rejected ... too short` 那行消失了** ✓，两次底部命中的
`[SCGUNS-PHYS] lookup` 都正常打出候选结构并进入施力流程 ✓（对比修复前：同一发直接被丢弃 ✓）。
（临时诊断已全部删除 ✓，jar 里 `SCGUNS-PHYS` 命中数为 0 ✓，`audit_physics_impulse_frame` 0 problem ✓。）

## 27.4 顺带纠正一条我给过的错误建议

§26 末尾我让玩家用 `/sable sub_level remove <uuid>` 清理被扔飞的结构 —— **实测这条不成立** ✗：
`remove` 收的是**选择器**（`SubLevelSelectorType`：ALL/NEAREST/RANDOM/VIEWED/LATEST/TRACKING/INSIDE ✓），
直接给 uuid 会得到 `Incorrect argument for command` ✓；而 `/sable info <uuid>` ✓ 是能收 uuid 的 ✓
（两者参数类型不同 ✓）。我试了 `@all` / `@ALL` / `@a` / `#all` / `all` / `nearest` / `*` 等写法都不被接受 ✓，
**确切的选择器写法请在客户端里用 Tab 补全确认** ✓（语言文件只给了显示名，没给语法 ✓）。
本节的测试脚本因此改为"列出所有子级并逐个尝试删除" ✓，并在删不掉时明确打印仍然存在的 uuid ✓，
不会静默假装清理成功 ✓。

# 28. 闪光弹"没有给予玩家 debuff" —— **服务端实测是给了**，问题在别处

## 28.1 实测结论（先摆证据）

写了一个可在专用服务器上跑的检查（`tools/rcon_stun_grenade_check.py` ✓）：召唤一只僵尸，
在它上方引爆一颗闪光弹，读僵尸的 `active_effects` ✓：

```
start: zombie effects before: [(), []]
Summoned new Thrown Stun Grenade
   grenade still present: False
   zombie effects after:  [('scguns:deafened',), ['185']]
RESULT: the stun grenade does apply its effect server-side
```

⇒ **`onDeath()` 里的判据逻辑、`ScEffects.holder(...)` 包装、`addEffect(...)` 全都是通的** ✓
（僵尸拿到 `scguns:deafened`，185 tick ✓ 与配置的 280 相符，差值是引爆到我读数据之间的时间 ✓）。

> 顺带发现：这些投掷物在 `registerBasic` 里带 **`.noSummon()`** ✓（0.5.5 同样如此 ✓），
> 所以 `/summon scguns:throwable_stun_grenade` 会回 `Can't summon entity of type ...` ✗ ——
> 我一开始把这个当成"实体没注册"✗，其实是我探针错了 ✓。上面的脚本就是**临时**把
> `.noSummon()` 注释掉、跑完再还原得到的 ✓（已还原 ✓，脚本 docstring 里记了这一步 ✓）。

## 28.2 玩家会得到什么（以及为什么"看起来没有"）

| 效果 | 判据 | 玩家能感知到的部分 | 在哪实现 |
|---|---|---|---|
| `scguns:deafened` | **360°**（配置 `angleEffect=360` ✓）、半径 15 ✓ | 声音被压低 + 耳鸣声 | 客户端 `SoundHandler` ✓ / `StunRingingSound` ✓ |
| `scguns:blinded` | **必须朝向闪光**（锥角 170°⇒半角 85° ✓）+ 视线不被挡住（`raytraceOpaqueBlocks=true` ✓） | 屏幕白色/闪光遮罩 | 客户端 `GameRendererMixin` ✓ |

**两个效果都用 `new MobEffectInstance(..., ambient=false, visible=false)`** ✓ —— 即**没有 HUD 图标** ✓
（0.5.5 与移植版完全一致 ✓，不是移植引入的差异 ✓）。所以"给了 debuff 但玩家感觉不到"是**设计如此**：
玩家能感知到的是**遮罩和声音** ✓，而不是状态栏图标 ✓。

其余都核对过、与 0.5.5 逐行一致 ✓：`ThrowableStunGrenadeEntity.onDeath()` ✓、
`GameRendererMixin`（注入目标是 1.21.1 的 `GameRenderer.render(DeltaTracker, boolean)` ✓，
`audit_mixins` 报 0 drift ✓）、`SoundHandler` / `StunRingingSound`（`getEffect(Holder)` ✓ 1.21.1 正确写法 ✓）、
判据默认值（半径 15 / 角度 170 / 360 ✓）与 0.5.5 的 `Config` **无差异** ✓。

## 28.3 最可能被忽略的两个前提

1. **闪光弹之前根本扔不出去** ✗ —— §24 的 `getUseDuration` 签名过期会让物品"右键即用完"✓
   （`finishUsingItem` ⇒ `onDeath()` ⇒ 在手里炸 ✗）。该问题在 `26f1074` 已修 ✓，
   **如果玩家测的是那之前的 jar，症状就完全对得上** ✓；
2. **`blinded` 要求朝向闪光** ✓ —— 背对或扭头时只会有 `deafened`（声音变化很轻 ✓），
   容易被当成"没给 debuff" ✓。

## 28.4 我没有验证到的部分（说清楚）

* **客户端可见/可听的两处**（遮罩 ✓、压低音量/耳鸣 ✓）**无法在专用服务器上验证** ✗ ——
  需要玩家在有客户端的实机确认 ✓；
* 因此这一轮**没有改任何代码** ✓：现有证据不支持"移植漏了什么" ✗，
  改动反而可能掩盖真实原因 ✗。若玩家希望状态栏**显示**这两个效果，
  把 `MobEffectInstance` 的 `visible` 改成 `true` 即可（一行 ✓，但这是**有意偏离 0.5.5** ✓，
  要做请先说 ✓ —— 两个效果的 `getColor()` 都是 0（黑）✓，图标底色也会需要一起调 ✓）。

## 28.5 后续：玩家确认是**遮罩没出现** —— 已改用 GUI 图层（真正修好了）

§28.4 里我请玩家确认症状，回答是"**扔出去后屏幕完全没变化（没有白光/遮罩）**" ✓。
于是把客户端那条路走通并**实机验证**了：

### 28.5.1 先把服务端排除干净

把 `noSummon()` 临时去掉后做了两次对照（`tools/rcon_stun_grenade_check.py` ✓）：

```
（背对闪光）zombie effects: [('scguns:deafened',), ['185']]                    ← 只有 deafened
（朝向闪光）zombie effects: [('scguns:blinded','scguns:deafened'), ['88','165']] ← 两个都有 ✓
```

⇒ `blinded` 的判据（85° 锥角 + 视线）在服务端**完全正常** ✓，缺的是玩家*看到*的东西 ✓。

### 28.5.2 旧做法为什么看不见

0.5.5 的遮罩在 `mixin/client/GameRendererMixin` 里：注入 `GameRenderer.render` 的
第一个 `ProfilerFiller.popPush` 之后 ✓，然后

```java
GuiGraphics pGuiGraphics = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
pGuiGraphics.fill(0, 0, window.getScreenWidth(), window.getScreenHeight(), argb);
```

**注意：它自建了一个 `GuiGraphics` 却从不 `flush()`** ✗ ——
1.21.1 的 `GuiGraphics.fill` 只是把顶点写进 `BufferSource` ✓，必须 `flush()` 才会提交 ✓
（原版每帧由 GUI 流程替它 flush ✓，而这个"野"对象没有任何人替它提交 ✓）⇒ 画了等于没画 ✓。

我把这条**注入点**也查了字节码 ✓：1.21.1 的 `GameRenderer.render(DeltaTracker, boolean)` 里
`renderLevel` 在偏移 **244** ✓，第一个 `popPush` 在 **455**（即之后）✓
—— 所以"被世界盖住"这个猜想**不成立** ✗（我一开始猜错了 ✓，如实记录 ✓），
真正的问题就是**没有提交** ✓。

### 28.5.3 改法：1.21.1 官方做法——GUI 图层

删掉 `GameRendererMixin`（连同 `scguns.mixins.json` 里的条目 ✓），新增：

`client/handler/BlindnessOverlay.java` ✓

```java
@EventBusSubscriber(modid = "scguns", bus = Bus.MOD, value = Dist.CLIENT)
public final class BlindnessOverlay {
    @SubscribeEvent
    public static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(LAYER_ID, BlindnessOverlay::render);   // 一定画在世界和 HUD 之上
    }
    // render(GuiGraphics, DeltaTracker)：效果存在时用 0.5.5 同一套淡出公式 fill 整个画面
}
```

优点：用**当帧原版的 `GuiGraphics`** ✓（由原版负责 flush ✓，不存在"没人提交"的问题 ✓），
并且 `registerAboveAll` 保证在最上层 ✓，不再依赖"注入到某个原版方法的第几个 popPush"这种脆弱假设 ✓。
淡出公式与两个配置项（`alphaFadeThreshold` / `alphaOverlay`）与 0.5.5 **完全一致** ✓。

### 28.5.4 实机验证（有截图）

专用服务器上跑不起来客户端遮罩 ✓，所以真的开了 dev 客户端并让它直接连进 dev 服务器 ✓
（临时在 `build.gradle` 的 `runs.client` 里加 `programArgument '--quickPlayMultiplayer' 127.0.0.1:25565` ✓，
验证完已还原 ✓；`tools/run_client_quickplay.cmd` 与 `tools/screenshot_window.ps1` 留作复用 ✓）：

* 客户端日志：`Setting user: Dev` ✓ → 服务器日志：`Dev joined the game` ✓（真的进服了 ✓）；
* RCON：`effect give Dev scguns:blinded 600` ⇒ `Dev has the following entity data: [{duration: 12000, ..., id: "scguns:blinded"}]` ✓；
* 截图对照（`build-logs/shot-before.png` / `shot-after.png` ✓）：**效果生效后整个游戏窗口被白光罩住** ✓✓
  —— 修复前同样的操作屏幕上**没有任何变化** ✗（玩家报的症状 ✓）。

**这一节是本次会话里唯一"看到画面"的验证** ✓：客户端可见的东西只有真的开客户端才能确认 ✓。
（顺带发现：`/effect give` 给出的效果带 `show_icon: 1b` ✓，而模组自己施加时是 `visible=false` ✓
—— 这是两条不同的路径 ✓，模组那条**不显示图标**是 0.5.5 原有设计 ✓。）

# 29. 玩家："闪光弹爆炸后 debuff 完全没有被施加" —— **移植自己写错了 `ignoreExplosion`**（已确认并修正）

> **先纠正我在本节前一版里的错误结论**：我曾写"0.5.5 也是跳过创造玩家的，这是上游问题，属有意偏离" ✗。
> 玩家当即指出"我在 1.20.1 测的时候创造模式是有效的" ✓ —— **玩家是对的** ✓，我错了 ✓。
> 我当时唯一的依据是移植版 `ExplosionHelper` 里的一句**注释** ✓（声称复刻了 1.20.1 行为 ✓），
> 没有去核对真正的 1.20.1 ✓ —— 这正是本项目反复踩的坑：**把注释/推测当证据** ✗。
> 下面的 29.1 是事后用**真 1.20.1 运行时 jar** 逐条核对出来的结论 ✓。

## 29.1 真 1.20.1 到底做了什么（javap 实证）

机器上正好有玩家的 1.20.1 Forge 实例 ✓，直接查它的运行时 jar
（`libraries/net/minecraftforge/forge/1.20.1-47.2.21/forge-1.20.1-47.2.21-client.jar` ✓）：

1. 0.5.5 的**字节码**里，`ThrowableStunGrenadeEntity` 的循环调用的是
   `net/minecraft/world/entity/LivingEntity.m_6128_:()Z` ✓（在 0.5.5 jar 上用 `javap -c` 看到 ✓）；
2. `m_6128_` 在 1.20.1 里**声明于 `Entity`**，方法体是**字面上的 `return false`** ✓：
   ```
   public boolean m_6128_();
     Code:
      0: iconst_0
      1: ireturn
   ```
3. 整个 jar 里只有 **3 个类**提到 `m_6128_`：`Entity`（声明）、`ArmorStand`（重写，体为 `isMarker()`）、
   `Explosion`（调用）✓ —— **`Player` 没有重写它** ✗✗。

⇒ 1.20.1 里 `if (!entity.ignoreExplosion())` 对**任何玩家**都等价于 `if (true)` ✓✓ ——
**创造模式与旁观玩家一样会被闪光弹影响** ✓，与玩家的记忆完全一致 ✓。

**结论**：这不是"0.5.5 上游问题" ✓，而是**移植自己引入的 bug** ✗：
移植把 `Entity#ignoreExplosion()` 改写成 `ExplosionHelper.ignoresExplosion(...)` 时，
凭想象写成了"无敌/旁观玩家返回 true" ✗（1.20.1 根本没有这个语义 ✓）⇒
**创造模式玩家被整段跳过** ✗ ⇒ 玩家"完全没有被施加" ✓。

## 29.2 实测（真玩家，创造 vs 生存）

`tools/rcon_stun_player_check.py` ✓：dev 客户端连进 dev 服务器 ✓，切换游戏模式 ✓，
在玩家旁 1.5 格引爆闪光弹 ✓，读 `active_effects` ✓：

```
（修复前）
survival after: [('scguns:deafened','205'), ('scguns:blinded','137')]
creative after: []                                                        ← 空 ✗

（把 helper 改成忠实实现后，同一个脚本、同一客户端、最终构建）
survival after: [('scguns:deafened','204'), ('scguns:blinded','135')]
creative after: [('scguns:deafened','205'), ('scguns:blinded','136')]     ← 正常 ✓✓
```

## 29.3 修正后的改法（**不是**偏离 0.5.5，而是**恢复** 0.5.5）

不再改调用点 ✓（上一版临时加的 `isSpectator()` 判断已撤销 ✓ ✓），而是把 helper 本身改成 1.20.1 的忠实实现 ✓：

```java
public static boolean ignoresExplosion(Entity entity) {
    return entity instanceof ArmorStand armorStand && armorStand.isMarker();
}
```

即：**只有 marker 盔甲架被跳过** ✓（这正是 1.20.1 的唯一重写 ✓），玩家一律照常 ✓。
这一处是**共享** helper ✓ ⇒ 6 个调用点（CustomExplosion / RocketExplosion / BouncyGrenadeRound /
HeGrenadeRound / ProjectileExplosion / 闪光弹 ✓）同时恢复成 0.5.5 的语义 ✓✓
—— 爆炸**伤害**那几处本来也不会有可见差异 ✓（无敌玩家的 `hurt` 依旧返回 false ✓），
但语义是与 0.5.5 一致的 ✓。

## 29.4 教训（写在这里，避免再犯）

* **注释不是证据** ✓：`ExplosionHelper` 的旧注释把"1.20.1 会让无敌玩家免疫"说得像事实 ✓，
  我据此下了"上游问题"的结论 ✗ —— 正确的做法是**直接查 1.20.1 的字节码** ✓（这次做了 ✓，5 分钟 ✓）；
* **玩家的实测记忆优先级高于我的推断** ✓：玩家说 1.20.1 有效 ✓ ⇒ 应该先去验证 ✓，而不是先解释 ✓；
* 附带好处：以后凡遇到"1.20.1 应该是这样"的假设 ✓，机器上有现成的 1.20.1 Forge 运行时 jar ✓，
  `javap` 一下就能定论 ✓（本次就是这么做掉的 ✓）。


**未验证**：真正"玩家自己右键扔出去"的完整链路（需要手动操作 ✓）——但这轮已经用*真玩家*验证了
"实体在玩家旁边爆炸 ⇒ 玩家拿到 debuff ⇒ 屏幕变白"这条主链路 ✓✓。

# 30. 玩家报的三个问题：工作方块无法交互（**已修**）/ 附魔台无法附魔枪械 / 村民附魔书交易

玩家一次报了三个 ✓。这一节记录**每一个的证据与当前状态** ✓ —— 第 1 个已修复并上闸门 ✓，
另外两个我**已经查到什么、还差什么**都写清楚 ✓，不拿"想当然"当结论 ✓。

## 30.1 工作方块无法交互 —— **已修**（1.21.1 把 `use` 拆成了两个钩子）

**根因** ✓：1.21.1 把 `BlockBehaviour` 的交互入口拆成两个（对**原版 1.21.1 jar 与 NeoForge 合并 jar
都做过 `javap`** ✓）：

```java
protected ItemInteractionResult useItemOn(ItemStack, BlockState, Level, BlockPos, Player, InteractionHand, BlockHitResult)
protected InteractionResult    useWithoutItem(BlockState, Level, BlockPos, Player, BlockHitResult)
```

**1.20.1 的 `use(BlockState, Level, BlockPos, Player, InteractionHand, BlockHitResult)` 已不存在** ✗。
移植里有 **14 个方块**照 0.5.5 原样重写它 ✓，而它**没有 `@Override`** ✓ ⇒ 编译通过 ✓，
却只是一个**谁都不会调用的新方法** ✗ ⇒ **右键毫无反应** ✓✓ —— 正是"mod 的工作方块无法交互" ✓。
受影响：**枪械工作台 / 研磨机（含通电）/ 机械压床（含通电）/ 极光发电机 / 采矿单元 / 纪念碑 /
充能紫水晶继电器 / 高级堆肥桶 / 酸性坩埚 / 鸟粪蜡烛 / 沙袋** ✓。

**修法**（`tools/patch_block_use.py` ✓，14 处）：

* 方法体**不看手持物品**的 9 个 ⇒ 改成 `useWithoutItem(...)` ✓（去掉 `InteractionHand` 参数 ✓）；
* **需要看手持物品**的 5 个（堆肥桶 / 鸟粪蜡烛 / 采矿单元 / 沙袋 / 酸性坩埚 ✓）
  ⇒ 改成 `useItemOn(ItemStack stack, ...)` ✓（`player.getItemInHand(hand)` 换成新的 `stack` 参数 ✓，
  返回值按表映射成 `ItemInteractionResult.*` ✓；堆肥桶的私有辅助 `extractProduce` 也一并改返回类型 ✓）；
* **两者都补 `@Override`** ✓✓ —— 签名再漂就**编译失败** ✓，不会再"编译通过但没人调用" ✓
  （本次就靠它验收 ✓：14 个 `@Override` 全部通过编译 ⇒ 签名确实对上了 ✓）。

**验收** ✓：`verify_installed_jar.py` 新增 **15 项**（8 空手钩子 + 4 物品钩子 + 3 条"旧 `use` 描述符
**不再出现**" ✓），**用修复前的 jar 自测**：旧 jar **65/80**（那 15 项必须 FAIL ✓），新 jar **80/80** ✓。
`gradlew build` 成功 ✓、12 项审计全清 ✓、`runServer` 到 `Done` 且之后 0 ERROR/FATAL ✓。

> 这是本项目第四次栽在同一坑上 ✓（`finalizeSpawn` ✓、`getUseDuration` ✓、`renderToBuffer` 颜色 ✓、现在 `use` ✓）
> —— 共同形态都是"**签名过期 ⇒ 编译通过 ⇒ 什么都没重写**" ✓。
> 现有 `audit_stale_overrides.py` 抓不到这一类 ✗（它只比对**同名不同签名** ✓，而 `use` 是**方法名整个消失** ✗）⇒
> 待办见 §30.4 ✓。

## 30.2 附魔台无法附魔枪械 —— 数据侧实测是**通的**，症状还需确认

已查清（**实测**，非推测 ✓）：

* 附魔数据链完整 ✓：`data/scguns/tags/item/enchantable/guns.json` 存在且列了 ~150 把枪 ✓，
  模组附魔 JSON 用 `"supported_items": "#scguns:enchantable/guns"` ✓，服务端无
  `Parsing error` / `Couldn't load tag` 报错 ✓；
* **`/enchant` 直接验证** ✓（僵尸手持 `scguns:gale`）：
  ```
  /enchant @e[type=zombie,limit=1] scguns:accelerator
     → Applied enchantment Hyper Velocity I to Zombie's item      ✓ 成功
  /enchant @e[type=zombie,limit=1] minecraft:unbreaking
     → Gale cannot support that enchantment                        （设计如此：枪只吃模组附魔）
  ```
  物品随后确实是 `{minecraft:enchantments:{levels:{"scguns:accelerator":1}}}` ✓；
* 即 `isEnchantable`（`getMaxStackSize(stack)==1` ✓，枪 `stacksTo(1)` ⇒ true ✓）、
  `getEnchantmentValue()=13` ✓、附魔与物品的匹配 ✓ **都没问题** ✓。

**未查清** ✗：附魔台**界面里显示了什么** ✓ —— 附魔台三选项由**客户端驱动** ✓，专用服务器测不出来 ✓。
需要玩家补一句 ✓：**三个槽位全空（连等级数字都没有）** ✗ 还是**有选项但没有模组附魔/点了没反应** ✗？
（工具现成：`tools/run_client_quickplay.cmd` + `tools/screenshot_window.ps1` ✓，可以像 §29 那样开真客户端截图 ✓。）

## 30.3 村民不能正常交易附魔书 —— 已排除一条，还差关键信息

已排除（静态 + 实测 ✓）：

* 模组枪匠交易是**追加**的 ✓（`ModEvents.addCustomTrades` 只 `add` ✓，**没有清空/替换**原版交易 ✓）
  ⇒ 原版图书管理员的附魔书交易**不该**被模组破坏 ✓；
* 模组交易里**根本没有附魔书** ✗：枪匠 1~5 级全是零件/枪械/材料/照明弹 ✓（0.5.5 与移植一致 ✓，
  两棵树都搜不到 `EnchantedBookItem` / `createForEnchantment` / `ENCHANTED_BOOK` ✓）；
  `data/scguns/entity/merchant_trades.json`（模组商人 NPC）里也没有 `enchanted_book` ✓。

⇒ 需要玩家确认具体是哪一个 ✓：(甲) 原版**图书管理员**坏了 ✗；(乙) 模组**商人 NPC** 某条交易 ✗；
(丙) 其实想说"枪匠**应该**卖枪械附魔书"（新功能 ✗，0.5.5 也没有 ✓）。

> 顺带记录一条**已知移植偏差** ✓（§10.7 提过 ✓）：`MerchantTradeConfig.parseItemStack` 只支持
> `{item, count}` ✓（`new ItemStack(item, count)` ✓），**无法表达 1.21 的组件** ✗ ⇒ 交易 JSON 里写附魔物品
> 会出来**白板物品** ✗。0.5.5 是 NBT 时代 ✓，那条路径当年能带 NBT ✓。若玩家确认是 (乙) ✓，
> 这就是根因 ✓，修法是用 `ItemStack.CODEC` 解析整份物品 JSON ✓。

## 30.4 待办（下一轮）

1. 给 `audit_stale_overrides.py` 加"**方法名在祖先链里完全不存在**"的检查 ✓（本次 14 处本该被它抓到 ✓）；
2. 按玩家答复处理 30.2 / 30.3 ✓。

# 32. 蓝图"设置配方"全部变成高斯步枪 —— **移植给所有配方塞了同一个占位 id**

玩家报："蓝图界面的设置配方选项有bug，**所有枪械的激活配方全部变为了高斯步枪**" ✓。

## 32.1 根因（有实测证据）

移植的新基类 `common/recipe/ScRecipeSerializer.java` 里有这么一段 ✓：

```java
/** Stand-in for the id the codec based path can no longer provide. */
public static final ResourceLocation UNKNOWN_ID = ResourceLocation.fromNamespaceAndPath("scguns", "unknown");
...
json -> fromJson(UNKNOWN_ID, json)             // 1.21 的 codec 路径拿不到 id，于是全部用占位符
buffer -> fromNetwork(UNKNOWN_ID, buffer)
```

1.21 把"配方 id"从 `Recipe` 挪到了 `RecipeHolder` ✓，移植为了少改代码就统一塞了一个占位 id ✗ ⇒
**146 个枪械工作台配方的 `recipe.getId()` 全是 `scguns:unknown`** ✗（实测 ✓）：

```
[SCGUNS-RECIPEID] gun bench recipes: 146
[SCGUNS-RECIPEID] holderId=scguns:guns/gauss_rifle_from_gun_bench recipeValueId=scguns:unknown result=Gauss Rifle
[SCGUNS-RECIPEID] holderId=scguns:guns/blunderbuss_from_gun_bench recipeValueId=scguns:unknown result=Blunderbuss
[SCGUNS-RECIPEID] recipes whose own id is the placeholder: 146/146
```

而蓝图界面两处**都按 `recipe.getId()` 做事** ✗：

* 点"设置"时发送/保存的 id = `scguns:unknown` ✗；
* 显示"当前激活配方"时用 `filter(r -> r.getId().equals(recipeId)).findFirst()` ✗ ——
  所有配方 id 相同 ⇒ **永远命中列表里的第一条** ✗，而第一条正好是
  **`scguns:guns/gauss_rifle_from_gun_bench`（Gauss Rifle）** ✓✓（上面日志第一行就是它 ✓）。

⇒ **每张蓝图、每个枪械的"激活配方"都显示成高斯步枪** ✓✓ —— 与玩家描述完全一致 ✓。

## 32.2 修法：id 一律取自 `RecipeHolder`

1.21 的正确做法就是用 holder ✓ —— 改动都在 `client/screen/BlueprintScreen.java` ✓：

* `DisplayEntry` 增加 `final ResourceLocation id` 字段（由 `RecipeHolder.id()` 提供 ✓，
  lore-only 的展示条目为 null ✓）；
* `loadAvailableEntries()` **不再 `map(RecipeHolder::value)`** ✓（这一步正是把 id 丢掉的原因 ✓），
  直接保留 holder 列表 ✓（1.21 的 `getAllRecipesFor` 本来返回 `List<RecipeHolder<T>>` ✓，反而更简单 ✓）；
* 判断"哪一条是当前激活"改用 `entry.id.equals(activeRecipeId)` ✓；
* "设置"时发送/保存 `entry.id` ✓（`saveActiveRecipe` 形参也从 `GunBenchRecipe` 改成 `ResourceLocation` ✓）；
* `getActiveRecipeName()` 改成 `level.getRecipeManager().byKey(recipeId)` ✓（按 id 精确取 ✓，
  不再"遍历 + 第一条" ✓）。

## 32.3 验证与遗留

* ✅ **根因已实测**（上面那段日志 ✓，用临时 `ServerStartedEvent` 诊断打出 holder id 与 recipe value id ✓，
  诊断已删除、jar 内无残留 ✓）；
* ✅ 修复后**编译通过** ✓（`@Override`/类型层面都由 javac 保证 ✓）、`verify_installed_jar` **82/82** ✓、
  `runServer` 到 `Done` 且之后 0 ERROR/FATAL ✓；
* ⚠️ **界面本身需要玩家确认** ✗：蓝图界面是纯客户端 ✓，无客户端时连屏幕都开不起来 ✓ ——
  请玩家再进一次蓝图界面点"设置配方" ✓，激活配方应当显示成**那把枪自己** ✓；
* 📌 **写进待办的一般性教训** ✓：`ScRecipeSerializer.UNKNOWN_ID` 是个**地雷** ✓ ——
  凡是拿 `recipe.getId()` 当键的代码在这个移植里**都是错的** ✗（本次已把仅有的两处改掉 ✓，
  其余 `getRecipeFor(...).map(RecipeHolder::value)` 之类只用 value 的调用点不受影响 ✓）。

# 33. 把玩家的汉化资源包内置进 mod（`zh_cn.json`）

玩家说："我在资源包界面放了一个汉化资源包，我认为可以把这个资源包的 lang 文件内置进去" ✓ ——
于是把那份包里的语言文件**原样**装进 mod ✓，这样**不需要启用资源包**就能显示中文 ✓。

## 33.1 做法与核对

* 来源 ✓：玩家的资源包 `…\versions\1.21.1-NeoForge_21.1.250\resourcepacks\Scorched Guns_v0.5.5-汉化v1.3.zip`
  里的 `assets/scguns/lang/zh_cn.json` ✓；
* 落地 ✓：**逐字节**写入 `src/main/resources/assets/scguns/lang/zh_cn.json` ✓
  （118,567 字节 ✓、1794 条 ✓）—— 只取 lang ✓，包里的 `pack.png`(639 KB) 不需要 ✓；
* 覆盖率实测 ✓：**en_us 的 1784 条键 100% 都有中文** ✓（缺 0 条 ✓），另外多出 10 条
  `subtitle.scguns.*`（`jam`/`flyby`/`jetpack`/`loop`/`rack`/`slap`/`silenced_fire`/`fire_2`/
  `distant_fire`/`fire.silenced` ✓）。这 10 条**0.5.5 的 en_us 里也没有** ✓，
  代码里也没有字面量引用 ✗，但 `sounds.json` 里确实存在 `bullet.flyby1`、`item.airgun.fire_2`、
  `item.*.silenced_fire` 这类声音 ✓ ⇒ 属于"译者提前补的条目" ✓，留着无害 ✓
  （若想让英文端也有对应文本，补 en_us 一行即可 ✓，本次**没动 en_us** ✓ 以保持与 0.5.5 一致 ✓）；
* 顺带核对 ✓：**移植的 `en_us.json` 与 0.5.5 的 en_us 键集完全一致** ✓（1784 / 1784 ✓，
  既没丢也没多 ✓）—— 这条以前没验过 ✓，现在有了 ✓。

## 33.2 新增审计 `/ 验收`

* 新增 `tools/audit_lang_keys.py` ✓（**报告型** ✓，不算门禁：翻译不全本来就是合法状态 ✓）——
  逐文件对比 en_us ✓。实测结果 ✓：

  ```
  file             keys  missing      extra coverage
  en_us.json       1784        0          0   100.0%
  zh_cn.json       1794        0         10   100.0%     ← 内置的汉化
  uk_ua.json       1335      449          0    74.8%
  ko_kr.json        971      815          2    54.3%
  vi_vn.json        891      898          5    49.7%
  ru_ru.json        471     1317          4    26.2%
  ```
  ⇒ 内置的 zh_cn 现在是**最完整**的语言文件 ✓；
* `verify_installed_jar.py` 新增 2 项打包检查 ✓：jar 里必须有
  `assets/scguns/lang/zh_cn.json` 且含 `"item.scguns.musket"` ✓、并且**含中文字符字节** ✓
  （第二项故意不查键名 ✓，避免"文件在就行"的假通过 ✓）。**自测** ✓：旧 jar 实测 **82/84**
  （这两项必须 FAIL ✓），新 jar **84/84** ✓；
* `gradlew build` 成功 ✓、`runServer` 到 `Done` 且之后无真实报错 ✓。

## 33.3 玩家侧说明

资源包现在**可以关掉** ✓（同样的字符串已经在 mod 里 ✓）；留着也无害 ✓
（资源包只是覆盖同名键 ✓，内容一致 ✓）。

# 34. 补上 en_us 缺的 10 条字幕 —— **顺带发现整个字幕前缀都是错的**

玩家："en_us 缺失的十条字幕也补上" ✓ —— 已补 ✓，但核对时发现**更深的问题** ✓，一并记录 ✓。

## 34.1 按玩家要求补的 10 条（已做）

在 `en_us.json` 里、现有 `subtitle.scguns.*` 块之后**逐行插入** ✓（只 +10 行 ✓，不动其它任何字符 ✓）：

| key | 英文（本次所写） | 汉化包里的中文 |
|---|---|---|
| `subtitle.scguns.distant_fire` | Distant Gunfire | 远处枪声 |
| `subtitle.scguns.fire.silenced` | Silenced Gunshot | 消音枪声 |
| `subtitle.scguns.fire_2` | Gunshot | 枪声 |
| `subtitle.scguns.flyby` | Bullet Flyby | 子弹飞掠 |
| `subtitle.scguns.jam` | Gun Jam | 卡壳 |
| `subtitle.scguns.jetpack` | Jetpack | 喷气背包 |
| `subtitle.scguns.loop` | Looping Sound | 循环音 |
| `subtitle.scguns.rack` | Gun Racked | 上膛 |
| `subtitle.scguns.silenced_fire` | Silenced Gunshot | 消音枪声 |
| `subtitle.scguns.slap` | Magazine Slap | 拍击声 |

补完后 **en_us 与 zh_cn 的键集完全一致** ✓（都是 1794 条 ✓，`audit_lang_keys.py` 实测两边
missing/extra 都为 0 ✓）。

## 34.2 但真正的问题：**这些键客户端根本不会查**

1.21.1 的 `SoundEvent` **已经不再携带字幕组件** ✗（`javap net.minecraft.sounds.SoundEvent`：
只有 `createVariableRangeEvent` / `createFixedRangeEvent` / `getLocation` / `getRange` ✓，
**没有 `getSubtitle`** ✓）。原版字幕键的拼法是：

```
subtitles.<命名空间>.<声音路径>          ← 注意有 "s"
```

（对照原版 `en_us.json`：`subtitles.entity.zombie_horse.ambient` ✓ 等 ✓）
而本模组（0.5.5 与移植版都一样 ✓）用的是 **`subtitle.scguns.*`（没有 s）** ✗，
且 `ModSounds.register(...)` 用的是单参 `createVariableRangeEvent` ✓ ⇒ **没有任何地方会去查
`subtitle.scguns.*`** ✗。

`tools/audit_lang_keys.py` 因此新增一段实测报告 ✓（从 `sounds.json` 反推客户端真正要查的键 ✓）：

```
subtitles the client asks for (103 sound events):
  present: 0   missing: 103
   missing: subtitles.scguns.entity.praetor.hurt
   missing: subtitles.scguns.entity.praetor.die
   ...
  legacy 'subtitle.*' keys in the reference (46) - never looked up by the client
```

⇒ **103 个声音事件、103 条字幕键，一条都不存在** ✗✓✓ —— 也就是说**这个模组的字幕从来没显示过**
（玩家看到的会是原始键名，或干脆没有字幕 ✓）。这不是移植引入的 ✓（0.5.5 同样如此 ✓），
但它是玩家"字幕缺失"的真正原因 ✓。

**修法（需要玩家拍板 ✓，因为它涉及 103 条英文文案）** ✓：
按原版拼法补 `subtitles.scguns.<声音路径>` ✓ —— 其中 46 条可以从现有 `subtitle.scguns.*`
**机械对应**过来（例如 `subtitle.scguns.praetor.hurt` → `subtitles.scguns.entity.praetor.hurt` ✓），
剩下的按声音名生成 ✓（例：`subtitles.scguns.bullet.flyby1` → "Bullet Flyby" ✓、
`subtitles.scguns.item.mag_in.mag_in` → "Magazine In" ✓）。中文侧同理可用汉化包里的 46 条映射 ✓，
其余留英文 ✓。**本次没有擅自加这 103 条** ✗ —— 等玩家确认要不要做、以及英文措辞的口径 ✓。




# 31. 玩家补充信息后定位：附魔台"受限" + 图书管理员不卖 scguns 附魔书 —— **同一个根因，缺的是标签**

玩家补充 ✓："附魔台**显示附魔功能受限**" ✓、"**图书管理员**疑似无法交易 scgun 的附魔书" ✓ ——
这两句把 §30.2 / §30.3 一次性解释清楚了 ✓。

## 31.1 根因：1.21 用**标签**决定"哪些附魔能出现在附魔台/村民交易里"，移植一个标签都没带

从原版 1.21.1 jar 里直接读出这些**数据文件** ✓（不是猜 ✓）：

```
data/minecraft/tags/enchantment/in_enchanting_table.json  →  { "values": ["#minecraft:non_treasure"] }
data/minecraft/tags/enchantment/tradeable.json            →  { "values": ["#minecraft:non_treasure", ...] }
```

* **附魔台**只会提供 `#minecraft:in_enchanting_table` 里的附魔 ✓；
* **图书管理员**只从 `#minecraft:tradeable` 里抽附魔做附魔书 ✓（且本机 `/datapack list` 实测
  **`trade_rebalance` 数据包是关闭的** ✓ ⇒ 走的是代码路径 `VillagerTrades.EnchantBookForEmeralds` ✓，
  读的就是 `#tradeable` ✓✓）；
* 而这两个标签都建立在 **`#minecraft:non_treasure`** 之上 ✓。

**移植只带了 `data/scguns/enchantment/*.json`（15 个附魔定义 ✓），一个 `data/minecraft/tags/enchantment/` 都没有** ✗
（本次专门查过 ✓）⇒ 模组的 15 个附魔**不在任何标签里** ✗ ⇒
**附魔台不提供它们** ✗（玩家看到的"附魔功能受限" ✓）**且图书管理员永不进它们的货** ✗✓✓ ——
两个症状同一个原因 ✓✓。

**0.5.5 为什么没这问题** ✓：1.20.1 没有这些标签 ✓，Forge 的 `Enchantment#isDiscoverable()` /
`isTradeable()` **默认就是 true**（只有 treasure / curse 才排除 ✓），而模组的附魔类只设了
`Rarity`（COMMON~VERY_RARE ✓，已核对 ✓）⇒ 当年**既能在附魔台出现、也能被村民交易** ✓✓。
1.21 把这份语义**搬进了标签** ✓ ⇒ 移植必须自己声明 ✓。

## 31.2 修法（一个新文件，尽量小）

`src/main/resources/data/minecraft/tags/enchantment/non_treasure.json` ✓：

```json
{ "replace": false, "values": [ "scguns:accelerator", ... 共 15 个 ... ] }
```

只加这一个文件 ✓ —— 因为 `in_enchanting_table` ✓ / `tradeable` ✓ / `on_random_loot` ✓ /
`on_traded_equipment` ✓ / `on_mob_spawn_equipment` ✓ 在原版里**都引用 `#non_treasure`** ✓，
所以一处即可把这四项一起恢复成 0.5.5 的语义 ✓✓（"可发现 + 可交易" ✓）。
`replace: false` ⇒ **与原生标签合并**（不是覆盖 ✓），原版附魔不受影响 ✓。

## 31.3 验证到什么程度

* ✅ **打包检查** ✓：`verify_installed_jar.py` 新增 2 项（`data/minecraft/tags/enchantment/non_treasure.json`
  存在且包含 `scguns:accelerator` 与 `scguns:waterproof` ✓）—— 旧 jar 实测 **80/82**（这两项 FAIL ✓），
  新 jar **82/82** ✓；
* ✅ **数据包层面** ✓：`/datapack list` 确认 `trade_rebalance` **未启用** ✓（所以图书管理员确实读 `#tradeable` ✓）；
  服务端启动无任何 `Parsing error` / `Couldn't load tag` ✓（标签加载正常 ✓）；
* ✅ 附魔**本身**可作用于枪械 ✓：`/enchant … scguns:accelerator` → `Applied enchantment Hyper Velocity I` ✓（§30.2 ✓）；
* ⚠️ **没能直接验证"附魔台界面上出现模组附魔"** ✗：附魔台要玩家把枪放进槽位 ✗，
  无客户端时连菜单都建不起来 ✓（试过 servr 侧读 `EnchantmentMenu` ✗ 不可行 ✓）。
  **请玩家在游戏里放一把枪 + 书架试一下** ✓（对玩家来说是两秒钟的事 ✓）；
* ⚠️ 顺带记录一条**测试环境事实** ✓：命令生成的村民**不会**正常生成全部交易 ✗
  （`level:5` 只给"大师级"那一条 ✓、`level:1` 干脆为空 ✓、放到讲台旁也不会自动就职 ✓）
  ⇒ **村民交易无法在专用服务器上验证** ✓，只能靠玩家 ✓（这条写在这里，免得下次又白试一遍 ✓）。




# 35. 玩家报"敌怪身上的枪械不会携带 Gun Rust 附魔" —— **实测：附魔在，移植也没错；但这条附魔对怪物本来就没有任何作用**

玩家原话：**"敌怪身上的枪械貌似不会携带 Curse of Gun Rust 附魔"**。查完的结论分三层，
每层都有实测 ✓ —— **本次没有改任何代码** ✗（因为没有可修的东西 ✓）。

## 35.1 第一层：附魔**确实**被施加了（实测，不是读代码）

用 `tools/rcon_mob_gun_curse_check.py` 在专用服务器上反复召唤枪手（每次都是全新的一次 85% 掷骰 ✓），
读它们**手里那件物品**的 `HandItems` NBT ✓：

```
scguns:krauser      [{components: {"minecraft:enchantments": {levels: {"scguns:gun_rust": 1}},
                                   "minecraft:damage": 468,
                                   "minecraft:custom_data": {AmmoCount: 13}}, ...}]
scguns:soul_drummer 同样带 scguns:gun_rust: 1
```

而且附魔走的是**原版组件** `minecraft:enchantments` ✓（不是自定义组件 ✓ —— 也就是说原版附魔系统
认得它 ✓）。汇总：**15 把枪里 12 把带咒 ✓**（配置的掷骰率就是 85% ✓，二项分布完全吻合 ✓）。

**注意一个坑（我一开始就被它骗了 ✓）**：这些怪物**同时也会掷出近战武器和盔甲** ✗ ——
adjudicator 的 6 条 mainhand 配置里 4 条是枪、2 条是近战 ✓，cog_knight 更是 6 条里 5 条近战 ✓，
blunderer 拿的是 `war_axe`（永远不带咒 ✓，因为它不是 `GunItem` ✓）。
**所以"看到怪拿着枪没附魔"最常见的原因，是那件东西根本不是枪** ✓。
判定是不是枪有个可靠标志：枪的 NBT 里有 `minecraft:custom_data: {AmmoCount: N}` ✓，
近战武器没有 ✓（`tools/rcon_mob_gun_curse_check.py` 现在就按这个判 ✓）。

## 35.2 第二层：施加附魔的代码与 0.5.5 **逐行一致**（三处调用点全对上了）

`GunCurseUtil.applyCurseIfRoll` 在两棵树里的调用点是**完全相同的三处** ✓：

| 调用点 | 0.5.5 | 移植 | 说明 |
|---|---|---|---|
| `EntityEquipmentConfig`（JSON 装备表） | :140 | :142 | 只对 `EquipmentSlot.MAINHAND` 且 `instanceof GunItem` 掷骰 ✓ |
| `GunnerMobSpawner`（主题枪手） | :163 | :167 | 语句顺序、`setItemSlot` 位置都相同 ✓ |
| `GunnerMobSpawner`（进度枪手） | :259 | :263 | 同上 ✓ |

顺带排掉一条**看着像漏了**的路径 ✓：`RaidManager` 给首领/喽啰发枪时（`:498` / `:673`）
**不**掷咒 ✗ —— 但 0.5.5 也一样不掷 ✗（两棵树这段代码逐行相同 ✓）⇒ **不是移植引入的** ✓。
另外确认所有枪类都 `extends GunItem` ✓（`AnimatedGunItem extends GunItem` ✓、
`EnergyGunItem extends GunItem` ✓、`UnderwaterGunItem`/`NonUnderwaterGunItem` 同理 ✓）
⇒ `instanceof GunItem` 这道门槛不会漏掉某一类枪 ✓。

## 35.3 第三层（真正的答案）：**这条咒对怪物不产生任何效果 —— 0.5.5 也是**

能查到的"咒生效"的地方**全模组只有一处** ✓：`GunEventBus` 里玩家开火时算 `jamChance`
（`0.1 + level*0.05`，耐久 >80% 再 +0.025 ✓），命中就卡壳 + 冷却 ✓。而它所在的类事件是：

```java
public class GunFireEvent extends PlayerEvent      // ← 0.5.5 就是 PlayerEvent
```

⇒ 这个事件只由**玩家的开火路径**投递 ✓（`ShootingHandler:301` 客户端、
`ServerPlayHandler:78` 服务端 ✓），怪物 AI 走的是 `GunAttackGoal` ✓，**根本不经过这里** ✗。
`isCursed()` / `removeCurse()` 两棵树里都是**死代码** ✓（全仓库没有任何调用点 ✓）。

⇒ **结论：带咒的怪物枪和不带咒的怪物枪，行为完全一样** ✓；这不是移植缺陷 ✓，
是 0.5.5 的原始设计 ✓（`GunFireEvent extends PlayerEvent` 这一条就是铁证 ✓）。
如果玩家想要"怪物也会卡壳"，那是一个**新功能**（有意偏离 0.5.5），需要玩家明确要求 ✓。

## 35.4 两条会误导排查的测试环境事实（已实测，记下来）

1. **`/kill` 永远不会让怪物掉装备** ✓ —— 我一开始用 `/kill` 打了 30 只 adjudicator，
   结果**主手 0/30 掉落** ✓，差点当成 bug ✓。查 1.21.1 原版字节码才明白 ✗：
   装备掉落不在 `LivingEntity.dropEquipment()`（它是空方法 ✓）里，而在
   **`Mob.dropCustomDeathLoot(level, source, hitByPlayer)`** 里 ✓，并且有这样一道门 ✓：

   ```
   147: iload_3            // hitByPlayer
   148: ifne  156           // 是玩家杀的 → 继续
   151: iload 10           // 否则只有 chance > 1.0（必掉）才继续
   153: ifeq  242
   ```

   ⇒ **不是玩家杀的（`/kill`、摔死、岩浆、别的怪打死）就不掉装备** ✓，
   而 `hitByPlayer` 来自 `lastHurtByPlayerTime` ✓（只有玩家造成伤害才会设 ✓）。
   所以**装备掉落必须在有玩家的情况下测** ✓ —— 专用服务器上没有玩家 ⇒ 这条只能靠玩家验证 ✓。
   （战利品表掉落不受影响 ✓：`advanced_round` / `gunpowder` / `brass_mask` 照掉 ✓，
   这也是为什么"看着有掉落、就是没有枪"这个假象很逼真 ✓。）
2. **怪手里的带咒枪不会有附魔光效** ✓：`GunItem.isFoil(ItemStack)` 直接 `return false` ✗
   （0.5.5 :305 与移植版逐字相同 ✓，只是移植版**缺 `@Override`** ✓ ——
   1.21.1 的 `Item.isFoil(ItemStack)` 仍在 ✓、`ItemStack.hasFoil()` 也确实会调它 ✓
   （`javap` 核过 ✓），所以**这个重写是生效的** ✓，不是签名漂移 ✓）。
   ⇒ 靠"看有没有光效"判断怪物枪有没有咒，是**判断不出来**的 ✓。

## 35.5 工具改进与遗留

- `tools/rcon_mob_gun_curse_check.py` **重写** ✓：旧版把"名字里带 `scguns:`"当枪 ✗，
  于是把近战武器也算进分母 ✓，输出过误导性的 "3/4 带咒" ✓。现在按 `AmmoCount` 判定 ✓、
  打印每个召唤物拿着什么 ✓，并且**只在真正失败时返回 1** ✓（没有枪可查也算 FAIL ✓、
  非枪物品带咒也算 FAIL ✓）。实跑：`18 summons, 5 guns, 5/5 cursed` ✓ exit 0 ✓。
- **待玩家确认**：本次是按"附魔确实在"结案的 ✓，所以没动代码 ✓。
  如果玩家看到的其实是**行为**（怪物开枪从不卡壳 ✓）⇒ 需要玩家拍板要不要加"怪物卡壳"这个新功能 ✓。




# 36. 内置女仆兼容（Touhou Little Maid）—— **以嵌套 jar 形式随主 jar 一起分发**

玩家要求：把 1.20.1 的 Scorched Guns 女仆兼容（`E:\mod\SCG2_TLM\forge-1.20.1-47.4.10-mdk`，
玩家自制，1.20.1 那版比现存的 1.21 移植版功能更全）内置进这个移植。玩家选择的做法是
**B：作为嵌套 jar（jar-in-jar）内置** —— 单文件分发，但兼容仍是**独立的 mod**（自己的 modid、
自己的 mixin 配置、自己的类加载器），对我们核心零风险 ✓。

## 36.1 先回答"为什么现存的 1.21 版用不了"（读元数据实测，不是猜）

`E:\mod\1.21_SCG2_TLM\MDK-1.21.1-ModDevGradle-main` 是对着**官方 SC2 1.2.5 / 1.5** 编的
（`libs/ScorchedGuns-1.2.5.jar.new`、`ScorchedGuns-1.5.jar` ✓），它的 `neoforge.mods.toml` 写死：

```
modId="scguns"  versionRange="[1.2.0,")
```

而本移植自报 **0.5.5**（`gradle.properties` 的 `mod_version`）⇒ **依赖不满足，NeoForge 直接不加载它**
✗ —— 这才是"用不了"的真因 ✓，与功能无关。对照玩家 1.20.1 的成品 jar：它写的是
`scguns >= [0.5.0,)` ✓ 正好匹配本移植 ⇒ **以 1.20.1 源码为基准、对着本移植重编**是正路 ✓。

## 36.2 移植量：**259 → 0**（每一档都有实测）

把 1.20.1 的 43 个源文件（7,756 行）直接对着本移植的 classpath 编译，得到基线：

| 阶段 | 错误数 | 手段 |
|---|---|---|
| 原始 1.20.1 源码 | **259** | `javac`（`tools/check_maid_compat.py` 的前身，见 `build-logs/maid-spike/`） |
| 机械改写 Forge→NeoForge（导入表 + 注册表 + 标识符，192 处） | 110 | `tools/port_rewrite_maid.py` |
| 补第二轮机械规则（`Registry#getValue`→`get`、`getOrCreateTag`→`NbtHelper`、`isSameItemSameTags`→`isSameItemSameComponents`、`@EventBusSubscriber`、`ToolActions`→`ItemAbilities`） | 52 | 同上 |
| Cloth Config 相关文件删除 + 入口重写 + 真 API 漂移 | **0** | 人工（并发交给两个子代理处理 6 个文件，都是 javap 核对后改的） |

机械改写里**每一条规则都在注释里写明理由**，`port_rewrite_maid.py` 顶部还列了 5 个"不是纯改名、
故意不自动改"的 API（`FMLJavaModLoadingContext` / `ToolActions` / `LivingHurtEvent` /
`TickEvent.PlayerTickEvent` / `LazyOptional`·`NonNullConsumer`）⇒ 留给编译器报出来再逐个看 ✓。

真漂移全部用本移植**已有的辅助类**解决（这是"移植同源"的红利 ✓）：
`NbtHelper.itemFromTag/tagFromItem`、`ScEnchants.level/getEnchantments/is/getDamageBonus`、
`Caps.ifPresent/map`、`ScEffects.holder`、`MobType.of`（1.21 删了 `LivingEntity#getMobType`）。

## 36.3 构建接线（两个工程，一个产物）

- `maid-compat/` 是**子工程**（`settings.gradle` 里 `include 'maid-compat'`），用 ModDevGradle，
  `neoForge { mods { scg2_maid_compat { sourceSet(...) } } }`，**不配 runs**（它只在主工程的
  runServer/runClient 里跑 ✓）。
- 编译依赖：`compileOnly files(rootProject.layout.buildDirectory.dir('classes/java/main'))`
  —— 故意指向**宿主编译产物目录而不是宿主 jar** ✓，因为宿主 jar 里会包含它（否则循环依赖 ✗）。
- 主工程 `build.gradle`：`jarJar(project(':maid-compat'))` ⇒ 产出
  `META-INF/jarjar/com.scg2tlm.scg2_maid_compat-neoforge-1.21.1-1.0.8.jar` + `metadata.json` ✓
  （已实测在 `build/libs/scguns-0.5.5.jar` 与**已安装的 jar** 里都存在 ✓）。
- 依赖声明：`scguns >= [0.5.0,)`（required ✓）、**`touhou_little_maid` 为 optional** ✓、
  `scgextra` / `bettercombat` 也是 optional ✓。

## 36.4 "没装车万女仆就完全不要加载" —— 三层守卫，两层实测

玩家明确要求这一点。做法（缺一不可 ✓）：

1. **依赖 optional**：写成 required 的话，没装 TLM 的人会直接卡在"缺少依赖"错误屏 ✗。
2. **入口守卫**：`ExampleMod` 构造函数第一行判 `ModList.get().isLoaded("touhou_little_maid")`，
   不在就 log 一行然后 `return` ✓；并且入口类本身**不出现任何 TLM 类型**（方法体里的引用不会被解析，
   因为 return 之前不会执行到 ✓）。
3. **整份 mixin 配置门控**：`MaidMixinPlugin implements IMixinConfigPlugin`，
   在 `onLoad` 里探测 TLM 是否**可加载**，`shouldApplyMixin` 直接返回该结果 ✓
   ⇒ 没装 TLM 时**一个 mixin 都不注入** ✓。
   注意：兼容的 17 个 mixin 里有 7 个直接注入 TLM 类，**注入我们自己类的那几个也在代码里引用
   `EntityMaid`**，所以必须整份关掉，不能只关 TLM 目标那部分 ✓。

另外把 6 个原先靠 `@EventBusSubscriber` 自动注册的类**改成启动时显式注册**（`NeoForge.EVENT_BUS.addListener(...)`）
✓ —— 注解扫描会**加载**被注解的类，没装 TLM 时那就是 NoClassDefFoundError ✗。

**实测（同一个 jar，只切换 `run/mods` 里有没有 TLM）：**

| | 有 TLM（`server-96-TLM.txt`） | 无 TLM（`server-95-noTLM.txt`） |
|---|---|---|
| 服务器 | `Done (1.143s)` ✓ | `Done (1.085s)` ✓ |
| 兼容日志 | `Touhou Little Maid detected - enabling ...` ✓ | `... not detected - skipping every maid compatibility mixin` + `... the compat is disabled` ✓ |
| 注入的 mixin | **9 个** ✓ | **0 个** ✓ |
| ERROR/FATAL | 0 ✓ | 0 ✓ |

外加一条长期保险：`tools/audit_tlm_isolation.py` 断言**宿主（`top.ribs.scguns` 源码 + 宿主 jar 里除嵌套 jar 外的全部条目）
零 TLM 引用** ✓（实测 0/0 ✓）—— 宿主一旦沾上 TLM，没装 TLM 的玩家就会 NoClassDefFoundError ✓。

## 36.5 移植时发现并修掉的问题（其中 3 个是 1.20.1 时代就存在的）

1. **`@EventBusSubscriber` 在 NeoForge 上更严**：`SCG2TLMConfig` 只是个配置 spec，却被注解了
   `@Mod.EventBusSubscriber` ⇒ NeoForge 的 `AutomaticEventSubscriber` 直接
   `IllegalArgumentException: class ... has no @SubscribeEvent methods, but register was called anyway`
   ⇒ **崩启动** ✓（Forge 1.20.1 会静默忽略 ✗）。去掉注解即可 ✓。这条只有真跑服务器才看得见 ✓。
2. **mixin 插件的探测方式本身会把游戏弄崩**（我自己第一版就踩了 ✓）：`Class.forName("...EntityMaid")`
   会连带解析父类链 → 触发加载 `LivingEntity` → geckolib 自己的 `LivingEntityMixin` 报
   `MixinTargetAlreadyLoadedException: ... target LivingEntity was loaded too early` ✗。
   改成**用 `ClassLoader.getResource("...EntityMaid.class")` 探测**（只看资源存在性、不加载类 ✓）
   ⇒ 同一场景通过 ✓。
3. **`ProjectileEntityMixin` 的 `@Redirect` 签名是错的**（1.20.1 源码里就错 ✓，而且**从来没生效过** ✓
   —— 玩家成品 1.0.8 的 jar 里这个类只有 `onHitEntity` 一个方法，重定向是后来才加的 ✓）。
   Mixin 报 `Found unexpected argument type ... ProjectileEntity at index 0, expected ...Level`，
   并把**正确签名**打了出来：`(Level, Entity, AABB, Predicate, Vec3, Vec3)` ✓ —— 尾参数必须是
   **目标方法自身的参数**（`findEntityOnPath(Vec3, Vec3)` ✓），不是弹体实例 ✓。照报错改成
   「被调用方实例 + 实参 + 目标方法参数」后通过 ✓。
4. **`EntityMaidShieldMixin` 还在用 SRG 名**：`method = "m_6469_"`（hurt）/ `"m_8119_"`（tick）
   ✗ —— 1.21.1 的 NeoForge 运行期是官方名，SRG 名已不存在 ✓（当时靠 `remap=false` 匹配得上 ✓）。
   改成 `hurt` / `tick`（javap 核对 TLM 的 `EntityMaid` 确实有这两个 ✓）。
5. **5 个进度的触发条件 id 是错的**：它们写 `touhou_little_maid:maid/tamed_maid` ✗，
   而 TLM 1.5.3 只注册了 **`touhou_little_maid:maid_event`** ✓（TLM 自己的进度就是这么写的 ✓，
   `InitTrigger` 字节码里就是 `"touhou_little_maid"` + `"maid_event"` ✓）⇒ 这 5 个进度
   **从来没弹出过** ✓（1.20.1 也一样 ✗）。改对之后实测 `advancement errors: 0` ✓（改之前是 5 条 ERROR ✓）。
6. **TLM 相关数据在没装 TLM 时会报错**（mixin 和入口都关了，但 data 照常加载 ✓）：
   - 5 个进度引用 TLM 的判据 ⇒ `Parsing error loading custom advancement ... Unknown registry key`；
   - `data/scgextra/tags/entity_type/factions/player.json` 里的 `touhou_little_maid:maid`
     ⇒ `Couldn't load tag ... as it is missing following references`。
   两条都**实测**修好：进度加 `neoforge:conditions: [{type: neoforge:mod_loaded, modid: touhou_little_maid}]` ✓
   （NeoForge 对进度**确实支持** conditions ✓ —— 这条是实测，我一开始因为测试用了**过期的 jar**
   误判成"不支持" ✗，见 §36.7）；标签那条把 `touhou_little_maid:maid` 写成
   `{"id": ..., "required": false}` ✓ ⇒ 无 TLM 时 0 条 ERROR ✓。

## 36.6 有意的取舍（两处，都需要玩家知情）

1. **Cloth Config 配置屏被删掉了** ✓：`SCG2TLMClothConfig` / `AddClothConfigEventListener`
   依赖 `me.shedaniel.clothconfig2` ✗ —— 玩家的实例里**没有装 Cloth Config**，TLM 的 jar 里
   也没有内嵌 ✓。所以配置屏去掉，配置项**照常工作**（`SCG2TLMConfig` 走 NeoForge 的
   `ModConfigSpec` ✓，落在 `config/scg2_maid_compat-common.toml` ✓），只是不能在游戏里点着改 ✓。
2. **`SulfurheadEntityMixin` 删掉了** ✓：它 `@Overwrite` 了 `SulfurheadEntity#hurt`，
   目的是"让非玩家来源（女仆的子弹）也能打硫磺头" ✓ —— 但玩家此前已要求**把这个限制整个去掉** ✓
   （HANDOFF §23.5）⇒ 宿主已经没有这个重写了 ⇒ mixin 的 `@Overwrite` 找不到目标 ⇒ **崩启动** ✓。
   删掉即正确（宿主行为已经覆盖了它的目的 ✓）。这条也说明：**宿主改过的行为，兼容侧要同步检查** ✓。

## 36.7 工具（本次新增，都可重复运行）

| 工具 | 作用 |
|---|---|
| `tools/port_rewrite_maid.py` | 机械改写（幂等，可反复跑）；顶部列出"故意不自动改"的 API ✓ |
| `tools/check_maid_compat.py [--tag X]` | 用 javac 直接编 maid-compat（秒级，不必过 Gradle）；`--tag` 让多人/多代理并行跑不互相踩 ✓ |
| `tools/check_maid_mixins.py` | 静态检查每个 mixin 的注入点/成员在目标类里是否存在（实测抓到 4 个问题 ✓） |
| `tools/audit_tlm_isolation.py` | 断言宿主零 TLM 引用（源码 + jar 字节 ✓） |

**踩过的坑（写下来免得下次再花时间）**：① `javac` 的 `@argfile` 会把 `\` 当转义字符 ⇒
类路径要写成正斜杠；② TLM 的 jar 文件名带空格（`[车万女仆] ...`）⇒ 直接用会解析失败，先复制成无空格名 ✓；
③ PowerShell 里 `[...]` 是**通配符** ⇒ 引用这个文件名必须用 `-LiteralPath` ✓
（我第一次 `Copy-Item` 静默失败，结果**测的是过期的 jar**，白跑了三轮 ✗）；④ 被 kill 的 job 里
`cmd`/`java` 可能还活着并**占着 Gradle 锁** ⇒ 下一次 `gradlew` 会一直不起来 ✓，要显式
`Stop-Process java,cmd` ✓。

## 36.8 未验证 / 待玩家确认

- **游戏内表现完全没验证** ✗（女仆拿枪、动画、医疗、盾牌、聊天气泡、阵营友伤都只能在客户端看 ✓）。
  已安装到玩家实例（`scguns-0.5.5.jar`，备份 `.bak-maid` ✓），mod 列表里应出现
  **Scorched Guns: Maid Compat 1.0.8** ✓。
- **能量枪回充的运行时风险**（子代理发现并如实上报 ✓）：`SC2GunCompat` 里给能量枪回充走的是
  `Capabilities.EnergyStorage.ITEM`，而 NeoForge 的物品能力**必须在 `RegisterCapabilitiesEvent` 里注册** ✗
  —— 供能的枪来自插件 mod（`top.ribs.scguns.common.item.gun.RechargeableEnergyGunItem`），
  那个 jar 不在 `libs/` 里，**无法验证它到底注册了没有** ✓。若没注册 ⇒ `stored` 恒为 0 ⇒
  女仆的能量枪不会回充 ✓（功能缺失，不崩 ✓）。需要玩家在游戏里试，或把插件 jar 给我看一下 ✓。
- 顺带确认：`data/scguns/guns/turnpike.json`（兼容往本模组命名空间里加的一把枪 ✓）与
  `assets/scg2_maid_compat/animation/melee.animation.json` 都随嵌套 jar 正常加载 ✓，没有冲突 ✓。




# 37. 枪锈诅咒（gun_rust）不是"诅咒类附魔" —— **1.21 把它变成了标签，我们一个都没带**

玩家原话：**"枪锈诅咒实际上是诅咒类附魔，当前是普通附魔"**。属实 ✓。

## 37.1 0.5.5 是怎么写的（实测）

`GunRustEnchantment` 重写了两个方法 ✓：

```java
public boolean isTreasureOnly() { return true; }
public boolean isCurse()        { return true; }
```

而且扫描整个 `top/ribs/scguns/enchantment` 包实测：**它是 15 个附魔里唯一带这两个标记的** ✓
（其余 14 个既不是诅咒也不是宝藏 ✓）。

## 37.2 1.21 没有这两个方法了 ⇒ 改成**标签**（字节码实测）

- `javap` 看 `net.minecraft.world.item.enchantment.Enchantment`：**没有 `isCurse()`、也没有
  `isTreasureOnly()`** ✗（两个方法都被删掉了）。
- 那"是不是诅咒"在 1.21 由什么决定？看 `Enchantment.getFullname` 的字节码 ✓：

  ```
  19: getstatic  net/minecraft/tags/EnchantmentTags.CURSE
  22: invokeinterface net/minecraft/core/Holder.is(TagKey)
  34: getstatic  net/minecraft/ChatFormatting.RED
  ```

  ⇒ **在 `#minecraft:curse` 里就是诅咒** ✓（名字显示为红色 ✓）。
- 砂轮也一样 ✓：`GrindstoneMenu.removeNonCursesFrom` 里就一句 `holder.is(EnchantmentTags.CURSE)` ✓
  ⇒ **只有诅咒不会被砂轮剥掉** ✓。

原版两个诅咒的写法印证了这点 ✓：`vanishing_curse.json` 带 `minecraft:prevent_equipment_drop`、
`binding_curse.json` 带 `minecraft:prevent_armor_change` ✓（那是**效果** ✓），而"是不是诅咒"这一层
由 `data/minecraft/tags/enchantment/curse.json` 列 `minecraft:binding_curse` / `minecraft:vanishing_curse` 决定 ✓。

## 37.3 我们之前只带了 `non_treasure.json` ⇒ 两个错

上一轮为了修"附魔台不提供 + 图书管理员不进货"，我们带了
`data/minecraft/tags/enchantment/non_treasure.json`（15 个全列 ✓）—— 这解决了那两个问题 ✓，
但顺带造成：

1. `gun_rust` **不是诅咒** ✗（名字不会红 ✓、砂轮可以把它剥掉 ✗）；
2. `gun_rust` 被列进了 **non_treasure** ✗ —— 而 0.5.5 明确 `isTreasureOnly() → true` ✓
   ⇒ 它本不该出现在**附魔台**里 ✓，也不该被**图书管理员**卖 ✓（这两处读的正是
   `#in_enchanting_table` / `#tradeable`，二者都由 `#non_treasure` 构成 ✓）。

## 37.4 修法（4 个标签文件，一处移动）

| 文件 | 内容 | 依据 |
|---|---|---|
| `data/minecraft/tags/enchantment/curse.json` | `scguns:gun_rust` | 0.5.5 `isCurse()=true` ✓；决定红色 + 砂轮不剥 ✓ |
| `data/minecraft/tags/enchantment/treasure.json` | `scguns:gun_rust` | 0.5.5 `isTreasureOnly()=true` ✓ |
| `data/minecraft/tags/enchantment/non_treasure.json` | **移除** `scguns:gun_rust` | 宝藏附魔不能同时算非宝藏 ✓（否则自相矛盾 ✓） |
| `data/minecraft/tags/enchantment/on_random_loot.json` | `scguns:gun_rust` | 对齐原版：诅咒**可以**出现在随机战利品里 ✓（`#on_random_loot` 里原版就列了两个诅咒 ✓），而移出 non_treasure 会让它掉出这个标签 ✗ |

全部 `"replace": false` ✓（与其它数据包合并、不覆盖原版 ✓）。

## 37.5 实测（运行期，不是读代码）

临时加了一个 `ServerStartedEvent` 诊断（打印每个 scguns 附魔在各标签里的归属 ✓，验证完**已删除** ✓），
服务器实测输出 ✓：

```
accelerator ... non_treasure=true  table=true  tradeable=true  loot=true      ← 其余 14 个都是这样 ✓
gun_rust       curse=true  treasure=true  non_treasure=false  table=false  tradeable=false  loot=true
total=15   vanilla curse tag=3        ← 绑定诅咒 + 消失诅咒 + 我们的 gun_rust ✓
```

⇒ `gun_rust` 现在**确实是诅咒** ✓、**不再进附魔台/图书管理员** ✓（对上 0.5.5 的宝藏标记 ✓）、
**仍会出现在随机战利品** ✓；其余 14 个附魔的归属**完全没有变化** ✓（玩家上一轮修好的"附魔台能附魔枪械 +
图书管理员卖书"没有被破坏 ✓）。

对玩家的可见变化：枪锈的名字**变红** ✓、**砂轮剥不掉它** ✓（这两条正是"诅咒"的语义 ✓）、
附魔台不再提供它 ✓、图书管理员不再卖它 ✓；怪物枪上的 85% 掷咒**完全不受影响** ✓（那条走的是
`GunCurseUtil` 自己的掷骰 ✓，与标签无关 ✓）。

## 37.6 新增打包检查 + 一次自己的失误（记下来）

`tools/verify_installed_jar.py` 新增 4 项（第 3 项是**反向**检查 ✓，因为"没重复列"才是对的 ✓）：

```
gun rust is in the vanilla curse tag             OK
gun rust is treasure-only, as in 0.5.5           OK
gun rust is not also in non_treasure             OK
gun rust can still appear on random loot         OK
```

**自测**：拿修复前的 jar（`scguns-0.5.5.jar.bak-gunrustcurse`）跑同一套检查 ⇒ **4 项全 FAIL、84/88** ✓，
换新 jar ⇒ **88/88** ✓ —— 新检查确实能失败，不是摆设 ✓。

**我这次的失误（值得写下来）**：做运行期验证时，我把临时诊断类放在
`src/main/java/top/ribs/scguns/debug/` ✗ —— 这个包**本来就有东西** ✗（`Debug.java`、`IDebugWidget.java`、
`client/screen/EditorScreen.java` 等 8 个文件 ✓），而验证完我用 `Remove-Item -Recurse` 删目录 ⇒
**把原有 8 个文件一起删了** ✗，下一次编译立刻报
`package top.ribs.scguns.debug does not exist`（`ClientHandler` / `Gun` 都在用 ✓）。
`git checkout -- src` 已完整恢复 ✓。教训两条：① 临时文件**不要**放进已存在的包 ✓；
② 删目录前先看里面有什么 ✓。顺带第二个坑：`git checkout -- src` 会连**本次未提交的改动**一起还原 ✗
（`non_treasure.json` 那处编辑就是这么丢的 ✓，重新改了一次 ✓）—— 恢复范围要看着用 ✓。




# 38. 环境坑（**最贵的一条**）：DSH 后台是被 `cmd.exe` 拉起来的 —— 绝对不要 mass-kill `cmd`

玩家报告："dsh 后台报错，报错后就动不了了"。查清了 ✓，**是我自己的命令把 DSH 干掉的** ✗。

## 38.1 症状与现场还原（全部来自会话记录与会话日志，不是猜）

会话记录（`~/.dsh/sessions/<proj>/<sid>/session.jsonl.zstd`，这个格式是**一串独立 zstd 帧** ✓，
用 Node 24 的 `zlib.zstdDecompressSync` 逐帧解就能读 ✓）里，两次事件长得完全一样：

```
16:02:20  tool/call    pwsh  ← 命令开头是  Get-Process java,cmd | Stop-Process -Force ...
16:02:20  tool/result  id="interrupted-tool-result-…"   ← 同一毫秒就被取消（不是超时）
16:02:20  turn/end     reason={"kind":"interrupted"}
   …  约 8 分钟：记录里**什么都没有**（这就是玩家感觉到的"动不了"）…
16:20:46  session/end-seed        ← 会话被**从磁盘重新加载**（Session 构造时追加的种子标记 ✓）
16:20:55  agent/inbox/spliced     玩家："继续"
16:20:57  turn/start   turn=50
```

时间戳能对上：**DSH 后端进程（`node.exe`）的启动时间是 16:20:06** ✓ —— 也就是它死于 16:12:15、
在 16:20 才被重新拉起来 ✓。（另一次 16:02:20 同样 ✓。）

两个名字要认清楚 ✓：
- `turn/end {"kind":"interrupted"}` 与 `interrupted-tool-result-…` 是**会话修复**写出来的 ✓
  （`packages/core/session/src/repair.ts`：日志里有一个没闭合的 turn 时，补一个 interrupted 收尾 ✓）
  ⇒ 看到它就意味着 **DSH 是在工具执行途中被终止的** ✗，而不是工具自己失败 ✓。
- `session/end-seed` 表示**历史被重新加载** ✓（`packages/core/session/src/index.ts`：构造 Session 时
  从 seed 恢复就追加这个标记 ✓）⇒ 它出现＝DSH 重启过 ✓。

`{kind:"aborted", reason:{kind:"user"}}`（15:45 那次）是另一条路 ✓：那是玩家按了停止 ✓。
14:37 那次 `assistant/chunk finish={"kind":"error", …maximum context length…}`（1,048,576 上限、
请求了 1,049,479 ✓）**DSH 自己处理得很好** ✓：立刻 `compaction/prune` → 生成摘要 → 注入 checkpoint →
`compaction/end` → 继续跑 ✓（就是本次对话开头那段"compacted summary" ✓）。

## 38.2 根因（进程链实测）

`Get-CimInstance Win32_Process` 拉出来的父子链 ✓：

```
explorer.exe#8976
 └─ cmd.exe#11820        ← "cmd /c E:\deepseek\start-dsh.bat"   （玩家双击的启动脚本）
     └─ node.exe#10556   ← pnpm dsh web
         └─ cmd.exe#15620
             └─ node.exe#17268
                 └─ cmd.exe#4412    ← ★ DSH 后端的**直接父进程**
                     └─ node.exe#8140   ← ★ DSH 后端
                         └─ powershell.exe  ← 我执行命令用的 shell
```

⇒ DSH 是被一串 `cmd.exe` 夹着拉起来的 ✓，而我的命令 `Get-Process java,cmd | Stop-Process -Force`
**把这些 cmd 一起杀了** ⇒ 后端及其父 cmd 被终止 ⇒ DSH 死 ✓✓✓。
我当时以为"我只杀 java 和 cmd，我的 shell 是 powershell，所以安全" ✗ —— 我的直系里确实没有 cmd ✓，
但**DSH 上游有** ✗。

后果（当时看像玄学，现在全解释得通）：工具调用没有持久化结果（前端显示 "interrupted"）✓、
后台 job 全丢 ✓、排队的 `gradlew runServer` 永远起不来（Gradle 锁还在）✓、
两次"工具调用被中断、结果未知" ✓。

## 38.3 以后的规矩（写死在这里）

1. **绝不** `Stop-Process cmd` / `taskkill /im cmd.exe` / 任何按名字杀全体的写法 ✓。
2. 要杀开发服务器，**按命令行精确匹配** ✓（这条已经在用 ✓）：
   ```powershell
   Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
     Where-Object { $_.CommandLine -match 'devlaunch' } |
     ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
   ```
   顺带：`GradleDaemon` 那种 java **不用杀** ✓（杀了只会让下次构建变慢 ✓）。
3. 需要"清场重来"时，只杀自己起的东西（job id / 明确 pid）✓，并先 `Get-CimInstance`
   看清楚它的父子链再动手 ✓。
4. 另一条（同一类）：被 kill 的 job 里 `cmd`/`java` 可能还活着并占着 Gradle 锁 ✓
   ⇒ 下一次 `gradlew` 会一直不起来 ✓（见 §36.7 ④）✓。




# 39. 枪械工作台支持原版配方书

玩家想法："让工作方块支持 Minecraft 的配方书机制"，确认范围后**先只做枪械工作台（GunBench）** ✓。

## 39.1 1.21 的配方书是怎么回事（全部实测）

| 事实 | 依据 |
|---|---|
| `RecipeBookMenu` 是**抽象类**（不是接口），要 8 个抽象方法 | `javap` ✓：`fillCraftSlotsStackedContents`/`clearCraftingContent`/`recipeMatches`/`getResultSlotIndex`/`getGridWidth`/`getGridHeight`/`getSize`/`getRecipeBookType`/`shouldMoveToInventory` ✓ |
| 默认 `handlePlacement` 走 `ServerPlaceRecipe` | 字节码里 `ServerPlaceRecipe.recipeClicked(...)` ✓，它用 `getSlot(i)`/`getSize()`/`getGridWidth()` 寻址 ✓ |
| **`RecipeBookType` 与 `RecipeBookCategories` 都是可扩展枚举** | 都是 `IExtensibleEnum` ✓，NeoForge 通过 `META-INF/enumextensions.json` 加常量 ✓ |
| 扩展常量的获取方式 | 代码里**不能直接引用**（编译期不存在 ✗）⇒ 用 `RecipeBookType.valueOf("…")` ✓（Farmer's Delight 就是这么写的，字节码实测 ✓） |
| `RecipeBookCategories` 的构造是 `(Supplier<List<ItemStack>>)` | `javap` ✓ ⇒ 扩展条目要用 `EnumProxy<RecipeBookCategories>` 提供图标 ✓（`EnumProxy(Class, Object...)` ✓） |
| 自定义配方怎么进分类 | NeoForge 的 `RegisterRecipeBookCategoriesEvent#registerRecipeCategoryFinder(RecipeType, fn)` ✓ —— 原版 `ClientRecipeBook` 只认 `CraftingRecipe`/`AbstractCookingRecipe` ✓，没有这个钩子我们的配方会被归到"未分类"✗ |
| 客户端模板 | `.refs/nf-src` 里有**真正的 1.21.1 源码** ✓，`CraftingScreen` 就是模板（`implements RecipeUpdateListener` + `RecipeBookComponent` + 位置偏移 + 输入转发 ✓） |

## 39.2 做法

| 文件 | 作用 |
|---|---|
| `src/main/resources/META-INF/enumextensions.json` | 加 `RecipeBookType.SCGUNS_GUN_BENCH`、`RecipeBookCategories.SCGUNS_GUN_BENCH_{SEARCH,MISC}` ✓（后者用 `EnumProxy` 提供图标 ✓） |
| `client/recipebook/ScgunsRecipeBookCategories` | 两个 `EnumProxy` 字段 + `init()` 里 `valueOf` 取常量 ✓（**客户端**，因为 `RecipeBookCategories` 只存在于客户端 ✓） |
| `common/recipe/ScgunsRecipeBookTypes` | **通用**（服务端也要 ✓）：懒加载 `RecipeBookType.valueOf("SCGUNS_GUN_BENCH")` ✓（懒，避免类初始化早于枚举扩展 ✗） |
| `client/recipebook/GunBenchRecipeBookCategories` | 事件处理器：`registerBookCategories` + `registerAggregateCategory`（搜索页聚合 ✓）+ `registerRecipeCategoryFinder` ✓，由 `ClientHandler.registerClientHandlers` 在 dist 判断下注册 ✓ |
| `GunBenchMenu` | 改成 `extends RecipeBookMenu<ContainerRecipeInput, GunBenchRecipe>` ✓，实现 8 个方法 + 自定义 `handlePlacement` ✓ |
| `GunBenchScreen` | 照 `CraftingScreen` 接上 `RecipeBookComponent`（开关按钮、书打开时面板右移、ghost recipe、输入转发、`RecipeUpdateListener` ✓） |
| `tools/gen_gun_bench_unlocks.py` | 生成 146 条解锁进度 ✓ |

**网格设计**：工作台有 10 个"带类型限制"的模块槽 + 蓝图槽 + 输出槽 ✓。因为 `GunBenchRecipe.matches` 是**按下标**比较 `container.getItem(i)` 与 `recipeItems.get(i)` ✓，而 `ServerPlaceRecipe` 是 `getSlot(i)` 寻址 ✓ ⇒ 声明 `getGridWidth()=1`、`getGridHeight()=10`、`getSize()=10` 就正好把"配方第 i 个原料 ↔ 菜单第 i 个槽"对上 ✓。蓝图不在网格里 ⇒ 由我们自己的 `handlePlacement` 在 `super` 之后放入 ✓（并在这一轮**抑制工作台自身的 auto-craft** ✓，否则它会按蓝图里存的*旧*配方把刚填好的槽清掉重填 ✗）。

**顺带修掉 0.5.5 的一个真 bug**：`GunBenchMenu` 把蓝图槽 **addSlot 了两次** ✓（两个菜单槽共享容器 11、同一坐标 ✓）⇒ 连带 `quickMoveStack` 里的范围 `11..12` 实际指向**输出槽** ✗（shift+左键把蓝图往输出槽塞 ✓ 失败后落进模块槽 ✓）。现在只加一次，并改用 `MENU_SLOT_BLUEPRINT` 常量 ✓。

## 39.3 解锁数据（否则面板是空的）

配方书**只显示已解锁的配方** ✗，而这个模组原本**没有任何 `data/scguns/advancement/recipes/**`** ✗ ⇒ 就算界面接好也是空的 ✓。
`tools/gen_gun_bench_unlocks.py` 为 146 个 gun_bench 配方各生成一条进度 ✓，触发条件是**玩家拥有该配方对应的蓝图**（`minecraft:inventory_changed` ✓）—— 正好贴合模组"蓝图分级"的进度设计 ✓（拿到铜蓝图 ⇒ 解锁全部铜级配方 ✓）；蓝图不是具体物品的 4 条用 `minecraft:tick` 兜底 ✓。

## 39.4 验证到什么程度

- ✅ `gradlew build` 通过 ✓；20 个审计 0 失败 ✓（含 dist 安全检查：新代码没有把客户端类型漏进通用签名 ✓）。
- ✅ 专用服务器实测：`Done`、**146 条解锁进度零解析错误** ✓、配方零解析错误 ✓、无 ERROR/FATAL ✓。
- ❌ **界面本身没法 headless 验证** ✗：书的开关、页签、ghost recipe 位置、点击后一键填充 —— 都要玩家在游戏里看 ✓（和蓝图界面同一条限制 ✓）。已知需要盯的点：`GunBenchScreen` 的书打开时面板右移是否与自定义贴图对齐 ✓；ghost recipe 是否落在 10 个模块槽上 ✓。

## 39.5 首版把玩家的游戏**搞崩了** —— 原因、兜底、当前进度（**功能仍不可用**）

**症状**：装上新 jar 后客户端启动即崩 ✓：

```
Scorched Guns (scguns) encountered an error while dispatching RegisterRecipeBookCategoriesEvent
java.lang.IllegalArgumentException: No enum constant net.minecraft.client.RecipeBookCategories.SCGUNS_GUN_BENCH_SEARCH
```

`RegisterRecipeBookCategoriesEvent` 里抛异常会被 NeoForge 当成"mod 加载失败" ⇒ 直接崩 ✗。**枚举扩展没生效** ✓。

### 已确证的事实（逐条有实测）

| 结论 | 证据 |
|---|---|
| 扩展**文件本身没问题** | 与 Farmer's Delight 的 `META-INF/enumextensions.json` **结构逐字段一致** ✓（都能解析 ✓、无 BOM ✓、路径都正确 ✓） |
| 我们的扩展**根本没被读** | 把文件**故意改成非法 JSON** 再跑 ⇒ **毫无报错** ✓ ⇒ 不是"条目不合法"，是"文件没被读" ✓ |
| **dev 环境测不出来** | dev 运行里我们的 mod 是**目录式** mod（日志 `Found valid mod file main with {scguns}` ✓），FD 是 **jar** ✓ 且它的扩展**在 dev 里生效** ✓（探针实测 `constants=[..., FARMERSDELIGHT_COOKING]` ✓）⇒ 枚举扩展只从 **jar** 里读 ✓ |
| 玩家客户端（jar）里**分类条目**没生效 | 崩在 `valueOf("SCGUNS_GUN_BENCH_SEARCH")` ✓（就是带 `EnumProxy` 参数的两条 ✓）；**无参数**的 `RecipeBookType` 那半是否生效**尚未测到** ✗（崩在它之后 ✓） |
| 移动代理类不管用 | 先把 `EnumProxy` 从 `client` 包挪到 `common` 包（照 FD 的做法 ✓）⇒ **仍然不生效** ✗ ⇒ 不是包的位置问题 ✓ |
| **真正的原因：`mods.toml` 少一行声明** | FD 的 `neoforge.mods.toml` 里有 **`enumExtensions="META-INF/enumextensions.json"`** ✓，我们没有 ✗ ⇒ **NeoForge 不会自动扫描这个文件** ✓ ⇒ 整个文件被静默忽略 ✓（完美解释"写坏 JSON 也毫无报错" ✓） |

### 修法（一行）

`src/main/templates/META-INF/neoforge.mods.toml` 的 `[[mods]]` 段里加 ✓：

```toml
enumExtensions="META-INF/enumextensions.json"
```

**实测生效** ✓（临时服务端探针 ✓，跑完已删 ✓）：

```
SCGUNS-ENUMPROBE recipeBookTypes=[CRAFTING, FURNACE, BLAST_FURNACE, SMOKER, FARMERSDELIGHT_COOKING, SCGUNS_GUN_BENCH]
                                                                                          ↑ 我们的类型出现了 ✓
```

⇒ 顺带**推翻我前一条推断** ✗：不是"目录式 mod 读不到"（dev 运行下同样生效 ✓），就是少了声明 ✓。
**我在这里绕了很久**（试过改 JSON 内容、故意写坏、挪包、比对字节 ✗），教训是：**先去看能工作的同类 mod 的 `mods.toml`，而不是先怀疑打包** ✓。

### 已做的兜底（**这类崩溃不会再发生**）

1. `ScgunsRecipeBookCategories.init()` 与 `ScgunsRecipeBookTypes.gunBench()` 全部 **try/catch** ✓：
   取不到常量就记 WARN 并跳过注册 ✓（类型回退 `RecipeBookType.CRAFTING` ✓）—— **绝不在事件里抛异常** ✓。
2. 客户端启动打一条 **INFO 诊断** `SCGUNS-RECIPEBOOK type=... book=enabled|disabled(...)` ✓
   —— 这是唯一能在真实（jar）客户端里判定扩展是否生效的手段 ✓。
3. 已重新安装到玩家实例 ✓ 且 `verify_installed_jar` **88/88** ✓（游戏可正常启动 ✓）。

### 下一步：需要一次客户端启动（带诊断的 jar 已装好）

看 `latest.log`（`D:\MCJAVA\.minecraft\versions\1.21.1-NeoForge_21.1.250\logs\latest.log`）里的 `SCGUNS-RECIPEBOOK` 行 ✓：
- `type=SCGUNS_GUN_BENCH book=enabled` ⇒ 生效 ✓ ⇒ 接着验界面（开关、页签、ghost recipe、一键填充 ✓）；
- `type=CRAFTING book=disabled(...)` ⇒ 客户端侧的分类仍是没生效 ✗ ⇒ 那时才需要再查客户端那一半 ✓。

**状态**：`mods.toml` 的声明已补齐并**在服务端实测生效** ✓（`SCGUNS_GUN_BENCH` 出现在枚举里 ✓）；
客户端分类那半的最终确认仍需一次客户端启动 ✓（但我已经把它做成"缺了就退化成没有配方书" ✓，
**不会再出现"配方书里显示原版工作台配方"这种误导** ✗ ✓）。

## 39.6 玩家实测后报的两个问题（都已修）

玩家截图确认 **配方书能开、页签是我们自己的、点击后 ghost 投影也出现了** ✓，同时报了两个问题 ✓：

### ① 书里只有 2 条配方（应为 11 条铜级的）

**根因**：我生成的解锁进度用 `minecraft:inventory_changed` ✓（写法本身正确 ✓，与原版
`adventure/salvage_sherd.json` 的形状一致 ✓）—— 但该判据**只在背包"发生变化"时触发** ✗
⇒ **玩家早在这些数据存在之前就拿着铜蓝图了** ✗ ⇒ 永远不会触发 ✓。
显示的 2 条恰好是**没有蓝图、用 `minecraft:tick` 兜底**的那几条 ✓（146 条里有 4 条无蓝图 ✓）✓。

**修法**：登录时扫一遍背包 ✓，把"玩家已持有的蓝图所对应的 gun bench 配方"直接
`player.awardRecipes(...)` 解锁 ✓（`GunProgressionEventHandler.awardBenchRecipesForHeldBlueprints` ✓）。
新拿到的蓝图仍走进度那条路 ✓（拾取 ⇒ `inventory_changed` ⇒ 立即解锁 ✓）。

### ② ghost 投影错位一格

**根因**：原版 `RecipeBookComponent.setupGhostRecipe` 把**结果**画在 `slots.get(0)` ✓，而
`PlaceRecipe.placeRecipe` 的槽位**从 0 开始计数**、并在经过 `outputSlot` 时跳一格 ✓
⇒ 原版假定 **输出槽就是菜单第 0 槽** ✓（`CraftingMenu` 正是如此 ✓）。
我们的菜单当时是"模块 0..9 / 蓝图 10 / 输出 11" ✗ ⇒ **整个投影错一格** ✓（结果落在第一个模块槽上 ✓）。

**修法**：把菜单槽序改成 **0 = 输出**、**1..10 = 十个模块槽（＝网格，按配方原料顺序）**、
**11 = 蓝图** ✓，与 `placeRecipe` 的计数方式完全对齐 ✓（并同步 `MENU_SLOT_*`、`getResultSlotIndex()`、
`shouldMoveToInventory()`、shift 左键的范围 ✓）。这样**不需要**自定义 `RecipeBookComponent` 子类 ✓，
用原版逻辑就能落准 ✓。

**验证**：build ✓、20 审计 0 失败 ✓、`verify_installed_jar` **88/88** ✓、已装入玩家实例 ✓；
效果仍需玩家在游戏内确认 ✓（书里配方条数、投影是否严丝合缝、点击是否一键填充 ✓）。




# 40. 枪械等级提示：默认不提示 + 措辞没说明后果

玩家两轮反馈：① "枪械等级进度不够明显，不会提示玩家当前可能会出现的敌人装备和袭击"；② 补充 **"不够明显的原因是他不在聊天栏提示"** ✓。

## 40.1 根因（实测，两件事）

1. **开关默认是 `false`** ✗：`Config.CLIENT.display.showProgressionMessages` 定义时 `.define("showProgressionMessages", false)` ✓
   —— 而且**0.5.5 也是 false** ✓（比对反编译源码 ✓）⇒ 不是移植改坏的，是原设计里"要玩家自己去开" ✓。
   发送逻辑整个被这个开关包着 ✓（`if ((Boolean)Config.CLIENT.display.showProgressionMessages.get())` ✓）⇒ 默认状态下**一条都不发** ✓，玩家自然"没在聊天栏看到" ✓✓。
2. **措辞只说解锁、不说后果** ✗：三条消息是
   `"Gun Tier Unlocked: %s"` / `"Enemies can now spawn with:"` / `"These Raids will now target you:"` ✓
   —— 第二、三条是"悬空冒号 + 后面拼接列表" ✓，而且分隔符在代码里硬编码 `", "` ✗（中文里该用顿号 ✓）。

## 40.2 改动

| 项 | 前 | 后 |
|---|---|---|
| 默认值 | `false` ✗ | **`true`** ✓（**有意偏离 0.5.5**，源码注释里写明原因 ✓） |
| 解锁提示 | `Gun Tier Unlocked: %s` | EN `You obtained a [%s]-tier gun!` / ZH `你获得了【%s】的枪械！` ✓ |
| 后果提示 | `Enemies can now spawn with:` + 列表（两条消息） | **合并成一句**：EN `[%s] enemies and raids may now appear!` / ZH `现在可能会出现【%s】的敌人和袭击！` ✓（就是玩家给的句式 ✓） |
| 袭击细节 | `These Raids will now target you:` | EN `Raids that may now target you: %s` / ZH `现在可能针对你的袭击：%s` ✓（袭击名作为参数放进句子里 ✓） |
| 分隔符 | 代码硬编码 `", "` ✗ | 新键 `progression.scguns.list_separator`（EN `, ` / ZH `、`）✓ |
| 醒目度 | 只有聊天文字 | 追加 `SoundEvents.PLAYER_LEVELUP` 提示音 ✓ |
| 触发面 | 拾取 / 原版合成 / 登录 / 工作台取出 | **新增"容器关闭"** ✓（`PlayerContainerEvent.Close` ✓）⇒ 从**箱子/战利品袋/村民交易**拿到更高等级的枪也会触发 ✓（0.5.5 只盯拾取和原版合成 ✓，所以"在结构里捡到好枪"是静默的 ✗） |

`progression.scguns.enemies_can_spawn` 这个键已无人使用 ⇒ 两个语言文件里都删掉 ✓。

## 40.3 一次自己造成的问题（记下来）

我第一版改文案时用 `json.load` + `json.dumps(sort_keys=True)` 重写了语言文件 ✗ ⇒ **en_us.json 整个重排，diff 变成 3459 行** ✗（还破坏了"en_us 与 0.5.5 键集一致、zh_cn 逐字节来自玩家汉化包"这两个性质 ✓）。
`git checkout -- src/main/resources/assets/scguns/lang/` 还原后改成**逐行替换**（每处断言只匹配一行 + 写回后 `json.loads` 复查 ✓）⇒ 现在 diff 只有 en_us/zh_cn **各 7 行**、`Config.java` **3 行** ✓。
**教训**：语言文件只做行级替换，永远不要 re-serialize ✓。

## 40.4 验证边界

- ✅ 构建通过 ✓、`audit_lang_keys`：两个语言文件 **1795/1795 键完全对齐、missing/extra 全 0** ✓（新增两个键、删掉一个旧键都同步到位 ✓）。
- ❌ 提示的实际显示（聊天栏那一行、金色粗体、音效）**只能在客户端看** ✗ —— 需要玩家进游戏确认 ✓。




# 41. 等级进度可以用指令查询（普通玩家查自己 + 管理员的 info）

玩家："如果这个进度可以通过指令查询就好了"。**其实已经有** `/scguns progression check <player>` ✓ ——
但它有三个问题，所以玩家根本用不上 ✓：

1. **要求权限 2（OP）** ✗ ⇒ 普通玩家查不了 ✓；
2. **必须带玩家参数** ✗ ⇒ 连"查自己"都得输入完整命令 ✓；
3. 输出是**硬编码英文** ✗（`Component.literal("Gun Tier: ")` ✓）⇒ 中文客户端看到的还是英文 ✓。

## 41.1 改动

| 命令 | 权限 | 说明 |
|---|---|---|
| `/scguns progression check` | **无门槛** ✓ | 查**自己** ✓（控制台执行会提示 `commands.scguns.requires_player` ✓） |
| `/scguns progression check <player>` | 2 ✓ | 查别人（保持原样 ✓） |
| `/scguns progression info <tier>` | **无门槛** ✓ | **新增** ✓：某等级**会带来什么**（`Tab` 可补全等级 id ✓），控制台也能用 ✓ |
| `/scguns progression set / clear` | 2 ✓ | 不动 ✓ |

输出全部改成**可翻译组件** ✓，给的就是玩家想看的信息（敌人等级 + 可能针对你的袭击 ✓）；袭击显示**名字**而不是配置 id ✓；
分隔符复用 §40 新增的 `progression.scguns.list_separator`（中文顿号 ✓）。
新增 7 个键、删掉 2 个已无人用的旧键（`commands.scguns.progression.check` / `check_none` ✓）；
语言文件仍是**逐行**改的 ✓（en_us / zh_cn 各 9 行 diff ✓ —— §40.3 的教训照做 ✓）。

## 41.2 实测（RCON，控制台身份）

```
/scguns progression info frontier
    Tier Frontier (level 2) brings:
    Enemies that may now appear: Antique
    Raids that may now target you: Antique Raid, Frontier Raid
/scguns progression info copper
    Tier Copper (level 3) brings:
    Enemies that may now appear: Frontier, Antique
    Raids that may now target you: Antique Raid, Frontier Raid, Copper Raid
/scguns progression info diamond_steel     → 4 个敌人等级 + 10 个袭击 ✓
/scguns progression info bogus_tier        → Invalid tier: bogus_tier ✓
/scguns progression check                  → Requires Player ✓（控制台没有玩家 ✓）
```

`check` 的"查自己"分支需要真玩家 ⇒ **只能在游戏内确认** ✗（`check <player>` 与 `info` 都已实测 ✓）。

## 41.3 顺带：`verify_installed_jar` 有一项检查过宽，已修正

第 9 项（`advancement icons use "id"`）原本要求**所有** scguns 进度都有可解析的 `display.icon` ✗ ——
但**没有 display 段的进度是合法的** ✓：原版 `data/minecraft/advancement/recipes/**` 的 **1277 条**全是
"只有 criteria/requirements/rewards" ✓（§39 之前本模组没有这类文件，所以这个假设一直没被暴露 ✓）。
改成：**没有 display 的跳过** ✓；有 display 的仍然要求 `icon` 存在、且必须是 `id` 形式（不能是 1.20.1 的 `item` ✓）。
现在输出 `advancement icons use "id" (261 files, 146 recipe unlocks have no display) OK` ✓、**88/88** ✓；
同一项在旧 jar 上是 `115 files, 0 recipe unlocks have no display` ✓ ⇒ 有 display 的那些仍在受检 ✓。

## 41.4 又一次自己踩的坑（同一类，务必记住）

改 `ModCommands.java` 时我用 `Set-Content -Encoding UTF8` 走 shell 写文件 ✗ ⇒
① Windows PowerShell 5.1 的 `-Encoding UTF8` **会写 BOM** ✗ ⇒ javac 直接报
`error: illegal character: '\ufeff'` ✓；② 文件的**行尾被整体改成 CRLF** ✓。
（这次侥幸**没有**损坏内容 —— 该文件恰好是**纯 ASCII** ✓（实测非 ASCII 字符数 = 0 ✓），
所以没出现 §40.3 那种中文乱码 ✓。）
处理：`git checkout --` 还原后**用 edit 工具**重做三处修改 ✓。
**规矩**：改仓库里的源码/数据文件一律用 `edit`/`write` 工具 ✓；shell 只在读写临时文件时用 ✓。




# 42. 玩家："悬停的枪械配方左上角有一个原版工作台的图标" + "枪械工作台只有 9 把枪的配方"

两句话，两个不同的根因 ✓ —— 一个是**移植真的漏了一个方法** ✓（已修 ✓），
另一个**还不能靠推断结案** ✓（已给出可测量的诊断手段 ✓，理由见 42.3）。

## 42.1 "原版工作台图标" —— 根因：`Recipe#getToastSymbol()` 的默认返回值就是原版工作台

**实测（读 1.21.1 源码）** ✓：

```java
// net/minecraft/world/item/crafting/Recipe.java:62
default ItemStack getToastSymbol() {
    return new ItemStack(Blocks.CRAFTING_TABLE);      // ← 原版默认 = 工作台
}
```

全仓库里**只有两处**会用这个图标 ✓（`grep getToastSymbol` 实测 ✓）：
`RecipeToast.java:48` ✓、以及各原版配方类自己的重写 ✓（`SmeltingRecipe` / `BlastingRecipe` /
`SmokingRecipe` / `CampfireCookingRecipe` / `StonecutterRecipe` / `SmithingRecipe` ✓）——

```
SmeltingRecipe     → 熔炉
BlastingRecipe     → 高炉
SmokingRecipe      → 烟熏炉
StonecutterRecipe  → 切石机
⋮
GunBenchRecipe     → （没有重写）⇒ 原版工作台 ✗✗
```

⇒ **玩家看到的"原版工作台图标"是配方解锁提示（`RecipeToast`）里画的那一格** ✓✓ ——
提示框的布局正是"**左边本站台图标 + 右边成品**" ✓ ⇒ 玩家描述成"枪械配方图标**左上角**有一个
原版工作台的图标"完全对得上 ✓（也解释了他上一轮说的"**右上角**解锁的配方都是原版工作台的图标" ✓
—— 那两次说的是同一个东西 ✓，我当时归因到"进度图标"上是错的 ✗，见 42.4）。

**修法**（`client/screen/GunBenchRecipe.java` 新增 4 行 ✓）：

```java
@Override
public ItemStack getToastSymbol() {
   return new ItemStack(ModBlocks.GUN_BENCH.get());
}
```

**顺带修的另一处同类混淆** ✓：分类标签页的图标 ✓。原来搜索页图标用的是**枪械工作台方块**
（`ModBlocks.GUN_BENCH` ✓）——工作台方块的贴图本身就是一张工作台台面 ✓，玩家自然会读成
"原版工作台" ✗。原版自己的搜索页用的是**指南针** ✓（`CRAFTING_SEARCH(new ItemStack(Items.COMPASS))` ✓，
实测 ✓）⇒ 改成指南针 ✓，与"这一页只是搜索"的语义一致 ✓，且不可能被误认成任何工作台 ✓。

> 附带确认：**原版的分类图标里根本没有工作台** ✓（实测：`COMPASS` / `BRICKS` / `REDSTONE` /
> `IRON_AXE` / `LAVA_BUCKET` ✓）⇒ 玩家看到的那个工作台图标**只能来自模组侧** ✓，
> 这条排除了"书里显示的是原版配方"的可能 ✓（见 42.3）。

## 42.2 顺手核实：客户端书里画的就是**已解锁**的枪械工作台配方（三条链，全是读源码实测）

"只有 N 条"这类问题必须先确定"书里到底按什么过滤" ✓，逐条查清 ✓：

1. **书用哪些分类** ✓：`RecipeBookMenu#getRecipeBookCategories()` 是**默认方法** ✓
   （`RecipeBookMenu.java:46` ✓），返回 `RecipeBookCategories.getCategories(getRecipeBookType())` ✓；
   我们的类型不是原版那四个 ⇒ 走 `default → RecipeBookManager.getCustomCategoriesOrEmpty(type)` ✓
   = `GunBenchRecipeBookCategories` 里注册的 `[SEARCH, MISC]` ✓。
2. **哪些配方进这些分类** ✓：`registerRecipeCategoryFinder(GunBenchRecipe.Type.INSTANCE, holder -> misc)` ✓
   ⇒ **只有 `scguns:gun_bench` 类型的配方** ✓ —— 原版合成配方进不来 ✓✓
   （这条正是"书里会不会显示原版工作台配方"的答案：**不会** ✓）。
3. **显示时按什么过滤** ✓：`ClientRecipeBook.setupCollections(recipeManager.getOrderedRecipes(), …)` ✓
   先装入**全部**配方 ✓，然后 `RecipeCollection#updateKnownRecipes(book)` ✓、
   `RecipeBookComponent.updateCollections` 里 `removeIf(c -> !c.hasKnownRecipes())` ✓
   ⇒ **只画玩家已解锁的** ✓✓。

⇒ **`9` 这个数字 = 该玩家当前已解锁的枪械工作台配方条数** ✓，不是"模组只有 9 条配方" ✓
（模组共 **146** 条 ✓，实测 ✓）。

## 42.3 但"9"到底对不对 —— 离线读存档实测，**结论是"玩家那台机器的 jar 里根本没有解锁动作生效"**

新增工具 `tools/inspect_player_recipebook.py` ✓（只读 gzip NBT ✓，纯标准库 ✓）：
直接读 `saves/<world>/playerdata/<uuid>.dat` 里的 `recipeBook.recipes` ✓，
再和 `data/scguns/recipe/**` 的 146 条比对 ✓，按蓝图分组打印 ✓。实测三份存档：

| 存档 | 已知配方总数 | 其中 scguns | 枪械工作台已解锁 | 身上带的蓝图 |
|---|---|---|---|---|
| `新的世界`（9/22 20:08） | 3113 | **0** | **0 / 146** | 无 |
| `新的世界 (1)`（9/23 22:20） | 0 | 0 | **0 / 146** | `antique_blueprint` ×1 |
| `新的世界 (2)`（9/23 22:23） | 0 | 0 | **0 / 146** | `copper_blueprint` ×1 |

⇒ 玩家 22:16 那次启动用的是 **22:05 构建的 jar** ✓（文件时间实测 ✓），
而 22:20 / 22:23 两次保存时**一条 scguns 配方都没解锁** ✗ —— 即使当时身上就带着蓝图 ✓。
两条解锁路径当时都应该已经生效 ✓：

* 数据驱动的解锁进度（146 条 `inventory_changed` ✓，见 §39 ✓）；
* 登录时扫描背包发放（`awardBenchRecipesForHeldBlueprints`，§39.6 ✓）。

两条都没落地 ⇒ **那台机器上跑的很可能是不含这两处改动的构建** ✗（存档时间与 jar 构建时间的对应
关系我无法从磁盘进一步确认 ✓ —— 22:05 的 jar 里有没有这两处，需要装新 jar 后再测一次才能定论 ✓）。
**这一条我没有下结论** ✗：我不把"肯定是旧 jar"当成事实写 ✓（这正是本项目反复强调的：**证据到哪说到哪** ✓）。

**顺带**：既然存档里明明白白写着"玩家手里有铜蓝图、却 0 条解锁" ✓，`awardBenchRecipesForHeldBlueprints`
不该只扫 `inventory.items` ✓（主背包 36 格 ✓）而漏掉副手 ✓ —— 已顺手补上 `player.getOffhandItem()` ✓
（一行，零风险 ✓）。

## 42.4 我上一轮的错误（记下来）

§41 那一轮我把玩家说的"右上角解锁的配方都是原版工作台的图标"理解成"**进度图标**不对" ✗，
于是去改 `advancement` 的 `display.icon` ✓ —— 方向错了 ✗。玩家说的其实是
**`RecipeToast`（配方解锁提示）里画的那个站点图标** ✓（见 42.1 ✓）。
正确做法本该是**先问清楚"右上角那个图标出现在什么框里"** ✗，或者直接 `grep getToastSymbol` ✓
（一条 grep 就能定位 ✓）。教训与 §35.4 / §29.4 同一条：**玩家的观察是对的，我的归因要先找证据** ✓。

## 42.5 本轮新增的诊断（都是为了让下一轮不用猜）

1. **`/scguns recipebook`**（无权限要求 ✓，查自己 ✓；`/scguns recipebook <player>` 需要 OP ✓）
   —— 服务端真值 ✓：已解锁 / 总数 ✓、按蓝图分组的 `已解锁/总数` ✓、以及"带蓝图即解锁"的提示 ✓。
   实现放在**独立类** `init/ModRecipeBookCommand.java` ✓（第二次 `dispatcher.register` ✓ ——
   Brigadier 会把两个 `scguns` 根节点**合并** ✓，这样就不必去动 `ModCommands` 里那串深嵌套的 builder ✓，
   上一次正是在那里因为缩进/括号对不上而 edit 失败 ✓）。
2. **打开枪械工作台时打一行日志** ✓（`scguns-recipebook` 标签 ✓）：

   ```
   SCGUNS-RECIPEBOOK display type=SCGUNS_GUN_BENCH tabs=[SCGUNS_GUN_BENCH_SEARCH=11 SCGUNS_GUN_BENCH_MISC=11] unlocked=11
   ```

   —— 这是**客户端**真值 ✓，与 `/scguns recipebook` 的**服务端**真值对照 ✓，
   两边不一致就说明是同步/解锁链路的问题 ✓，一致则说明"少"是解锁数量本身 ✓。

## 42.6 验收状态

* `gradlew build` 成功 ✓（含新增 4 处：toast 图标 ✓ / 搜索页图标 ✓ / 副手扫描 ✓ / 诊断命令与日志 ✓）；
* 语言文件：新增 6 个键，**en_us 与 zh_cn 逐行各加一份** ✓（`audit_lang_keys.py` 的键集对齐是门禁 ✓）；
* **未验证** ✗：`getToastSymbol` 的实际画面 ✓（纯客户端 ✓，只能由玩家看 ✓）、
  `/scguns recipebook` 的聊天输出 ✓（需要真玩家 ✓ —— 命令本身由 `runServer` 启动即可确认无解析错误 ✓）。

## 42.7 玩家实测后**真正的根因**：`isIncomplete()` 把 137 条配方整条丢掉了（已修）

玩家给了两张截图 ✓：`/scguns recipebook` 显示 **146/146 全解锁（全绿）** ✓，
而配方书里**仍然只有 9 把枪** ✗ ⇒ 上一节"9 = 解锁数量"的解释**被实测否掉了** ✗
（这正是我上一节不肯下结论的那部分 ✓，好在留了诊断 ✓）。

### 证据链（三份独立数据，全部吻合到个位数）

1. **客户端日志**（新加的诊断行 ✓，玩家那一轮的 `latest.log` 实测 ✓）：

   ```
   22:38:53  SCGUNS-RECIPEBOOK display ... tabs=[..._SEARCH=5 ..._MISC=5] unlocked=10
   22:39:06  SCGUNS-RECIPEBOOK display ... tabs=[..._SEARCH=9 ..._MISC=9] unlocked=18
   ```
   ⇒ **客户端书里只有 9 条** ✓（SEARCH 是 MISC 的聚合页 ⇒ 同一批被数了两遍 ⇒ 真实是 9 ✓，
   已顺手把日志改成按**集合身份**去重 ✓）。
2. **服务端**：`/scguns recipebook` = **146/146** ✓ ⇒ 解锁链路完全正常 ✓（上一轮的登录扫描/进度都生效 ✓）。
3. **读原版源码**：`ClientRecipeBook.categorizeAndGroupRecipes` 的第一道门就是

   ```java
   if (!recipe.isSpecial() && !recipe.isIncomplete()) { ... }     // 不满足 ⇒ 连分类都不进
   ```
   而 `Recipe#isIncomplete()` 的**默认实现**是：
   ```java
   return nonnulllist.isEmpty() || nonnulllist.stream().anyMatch(Ingredient::hasNoItems);
   //                                   ^^^ 只要有【任意一个】空原料槽 ⇒ 判定为"配方不完整"
   ```
4. **数据侧复算**（`data/scguns/recipe/**` 直接统计 ✓）：146 条枪械工作台配方里，
   **十个槽位全部填满的正好 9 条** ✓✓ —— 名单是
   `big_bore / callwell / echoes_2 / gattaler / scratches / shellurker / terra_incognita / thunderhead / weevil` ✓，
   其余 **137 条**都留有空槽（枪只用得到其中几个模块 ✓）。

⇒ **玩家第一次报的"配方书界面只有 `scguns:big_bore` 和 `scguns:callwell` 的配方"就是这 9 条的前两条** ✓✓✓
—— 这个现象从第一版起就存在 ✓，一直被"解锁"这条线盖住了 ✓（两个 bug 叠在一起 ✓）。

### 修法：像原版 `ShapedRecipe` 那样忽略"故意留空"的槽位

`ShapedRecipe.java:88` 早就为重载图案里的空格做过同样的事 ✓：

```java
public boolean isIncomplete() {
    return nonnulllist.isEmpty()
        || nonnulllist.stream().filter(i -> !i.isEmpty()).anyMatch(Ingredient::hasNoItems);
}   //                                     ^^^ 只看【非空】的槽位
```

`GunBenchRecipe` 现在照抄这一条语义 ✓：空槽是**版式的一部分** ✓，不是数据缺失 ✓；
而"某个非空槽位的原料解析成了 0 物品"（例如标签写空 ✓）**仍然**算不完整 ✓ —— 与原版一致 ✓。

### 顺带

* `verify_installed_jar` 新增 **2 项**（`isIncomplete` 与 `hasNoItems` 出现在打包类里 ✓）；
* 这一条也说明：**配方书的"少"不一定是解锁问题** ✓ —— 先看 `isIncomplete/isSpecial` 这两道**在分类之前**的门 ✓，
  再谈解锁 ✓（顺序反了就会像我上一轮那样得出错误结论 ✓）。

## 42.8 玩家："工作台的蓝图的空位应该也要投影" —— 蓝图不是"配方原料"，所以 ghost 与自动放置都够不着它（已修）

### 根因：ghost 与自动放置**只**由 `getIngredients()` 驱动

原版那块代码一共三处，全部只看原料列表 ✓（都读过源码 ✓）：

```java
// RecipeBookComponent.java:545
public void setupGhostRecipe(RecipeHolder<?> recipe, List<Slot> slots) {
   this.ghostRecipe.addIngredient(Ingredient.of(resultItem), slots.get(0).x, slots.get(0).y);   // 输出
   this.placeRecipe(this.menu.getGridWidth(), this.menu.getGridHeight(),
                    this.menu.getResultSlotIndex(), recipe, recipe.value().getIngredients().iterator(), 0);
}

// RecipeBookComponent.java:554  ← ghost 画在哪
public void addItemToSlot(Ingredient item, int p_slot, int maxAmount, int x, int y) {
   if (!item.isEmpty()) { Slot slot = this.menu.slots.get(p_slot); this.ghostRecipe.addIngredient(item, slot.x, slot.y); }
}

// PlaceRecipe.java:9  ← 网格下标 → 菜单槽位
int k1 = 0;
for (int k = 0; k < height; k++) {
   if (k1 == outputSlot) k1++;                       // 跳过输出槽
   ... this.addItemToSlot(ingredients.next(), k1, ...); k1++;
}
```

而我们的蓝图是 `GunBenchRecipe` 的**独立字段**（`blueprint` ✓），**不在** `getIngredients()` 里 ✗，
再加上网格声明的是 `1 x 10` ⇒ 迭代器只有 10 个原料 ✓、`k1` 最多走到 **10** ✓
⇒ **第 11 槽（蓝图槽）永远拿不到 ghost，也永远不被自动放置** ✗✓ —— 正是玩家看到的现象 ✓。

（顺带解释了一个旧现象 ✓：`ServerPlaceRecipe` 用 `gridWidth*gridHeight + 1` 遍历槽位 ✓，
即 `10 + 1 = 11` ⇒ 它只管到 **菜单槽 0..10**（输出 + 十个模块）✓，蓝图槽同样漏在外面 ✓。）

### 修法：把蓝图当作**配方的第 11 个输入**

这是最贴合原版模型的做法 ✓ —— 蓝图本来就是工作台的一个真实输入 ✓：

| 改动 | 位置 |
|---|---|
| `getIngredients()` 返回**10 个模块 + 蓝图**（蓝图 index=10 ✓） | `GunBenchRecipe`（构造时拼好 `inputs` ✓，新增 `getModuleIngredients()` 保留 10 个模块 ✓） |
| 网格声明 `1 x 11`、`getSize() = 11` | `GunBenchMenu`（`GRID_SIZE + 1` ✓） |
| 上机网络格式**不变**（仍写 10 + 蓝图 ✓，改用 `getModuleIngredients()` ✓） | `GunBenchRecipe.Serializer#toNetwork` |

于是：index 10 → `k1 = 11` → **菜单槽 11 = 蓝图槽** ✓✓（`PlaceRecipe` 跳过输出槽的那一步是关键 ✓），
`ServerPlaceRecipe` 遍历 `11 + 1 = 12` 槽 ✓ = 工作站自己的槽数 ✓，**客户端 ghost 与服务端自动放置同时覆盖蓝图** ✓✓。

### 连带修掉的三处（都是"原料下标 ≠ 容器/菜单下标"）

1. **`GunBenchMenu.consumeIngredients`** ✗：它用 `container.getItem(i)` 配 `getIngredients().get(i)` ✓ ——
   容器里 **index 10 是输出槽、11 是蓝图** ✓，所以第 11 个原料会去扣**输出槽**的东西 ✗ ⇒
   改用 `getModuleIngredients()` ✓（`attemptAutoCrafting` 同理 ✓）；
2. **`GunBenchTransferInfo.getRecipeSlots`（JEI "+" 转移）有一处**移植以前就存在**的 off-by-one** ✗：
   它用**原料下标**当**菜单槽下标**（`container.getSlot(i)` ✓ 而 i=0 指的是**输出槽** ✗）
   ⇒ 转移目标整体错一格、且漏掉最后一个模块槽 ✗ ⇒ 改成 `MENU_SLOT_GRID_START + i` ✓ + 蓝图用 `MENU_SLOT_BLUEPRINT` ✓；
3. **`GunBenchCategory`（JEI 展示）**本来就手写了蓝图那一格 ✓（`slotX[10]` ✓），
   若继续用 `getIngredients()` 会把蓝图**加两次到同一格** ✗ ⇒ 改用 `getModuleIngredients()` ✓。

### 验证

* 新增 `tools/check_gun_bench_layout.py` ✓：**照抄** `PlaceRecipe.placeRecipe` 的算法（我读过的那 58 行 ✓），
  用 `GunBenchMenu`/`GunBenchRecipe` 里**真实的常量**跑一遍 ✓，并断言三条不变量 ✓（蓝图 index → 蓝图槽 ✓、
  第一个模块 → `MENU_SLOT_GRID_START` ✓、`gridHeight + 1 == 蓝图槽 + 1` ✓）。实跑输出 ✓：

  ```
  bench: 10 attachment slots, output at menu slot 0, blueprint at menu slot 11
  grid:  1 x 11 inputs, so ServerPlaceRecipe walks 11 + 1 = 12 slots
  ghost: ingredient index -> menu slot [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11]
  OK: a book click projects and fills every attachment slot and the blueprint slot
  ```

  ⚠️ **这条是"照着原版算法做的算术验证"** ✓，**不是**客户端实录 ✗ —— ghost 究竟画在哪，仍然只能由玩家看 ✓（如实说明 ✓）；
* `verify_installed_jar` 新增 **1 项**（`getModuleIngredients` 出现在打包类里 ⇒ 输入列表确实被拆成"网格 + 蓝图" ✓）：
  上一个 jar **97/98** ✓、新 jar **98/98** ✓；
* build ✓、`audit_dist_safety` / `audit_unsafe_casts` / `audit_override_drift` / `audit_subscribers` 0 失败 ✓。

# 43. 玩家："四种炮塔可以通过 `scguns:turret_platform` 解锁配方书"

玩家指出四座炮塔（`auto_turret` / `basic_turret` / `shotgun_turret` / `sniper_turret` ✓）在配方书里
应当由 **`scguns:turret_platform`** 解锁 ✓。查完发现：**这四条是 146 条里唯一"没有蓝图"的** ✓，
而它们当时挂的是 **`minecraft:tick` 兜底** ✗（§39 生成器写的 ✓）—— 也就是说
**玩家一进世界就白得四条炮塔配方** ✗，平台本身在解锁上毫无作用 ✗（与玩家直觉冲突 ✓）。

## 43.1 关键事实：平台本来就是这四条的"钥匙物品"

读配方数据（`data/scguns/recipe/guns/*_turret_from_gun_bench.json` ✓）：
四条配方**都把 `scguns:turret_platform` 放在 `gun_grip` 这个原料位** ✓（作者当年的写法 ✓），
即**平台是它们的必需材料** ✓，语义上就等于"炮塔的蓝图" ✓✓ —— 所以玩家要求的是对的 ✓：

```
auto_turret_from_gun_bench:   gun_grip = scguns:turret_platform
basic_turret_from_gun_bench:  gun_grip = scguns:turret_platform
shotgun_turret_from_gun_bench:gun_grip = scguns:turret_platform
sniper_turret_from_gun_bench: gun_grip = scguns:turret_platform
```

（顺带核实：`turret_platform` 在 Java 侧**只出现在创造模式物品栏** ✓，没有任何代码引用 ✓ ⇒
它纯粹是数据里的钥匙物品 ✓。）

## 43.2 改动：把"钥匙物品"的定义收成一处，三处共用

原来"什么解锁这条配方"这件事在**三个地方各写一遍**（生成器 ✓、登录扫描 ✓、诊断命令 ✓），
而且互相不一致 ✗：登录扫描**直接跳过没有蓝图的配方** ✗ ⇒ 那四条只能靠 tick 兜底 ✓。
现在新增 `common/recipe/GunBenchUnlockKeys` ✓：

```java
/** 钥匙物品：有蓝图就用蓝图，没有蓝图的（＝四座炮塔）用炮塔平台。 */
public static ItemStack keyFor(GunBenchRecipe recipe) { ... }
public static boolean matches(GunBenchRecipe recipe, ItemStack carried) { ... }
```

* **数据**（`tools/gen_gun_bench_unlocks.py` 重新生成 ✓）：四条炮塔的解锁条件由
  `minecraft:tick` 改成 `minecraft:inventory_changed` + `items: [scguns:turret_platform]` ✓
  —— 与其余 142 条"持有蓝图即解锁"的形状**完全一致** ✓。脚本现在还会打印**按钥匙分组的条数** ✓
  （实测：`treated_brass 21 / diamond_steel 21 / iron 18 / antique 12 / wrecker 12 / copper 11 /
  frontier 10 / scorched 10 / ocean 7 / end 6 / piglin 6 / deep_dark 4 / exo_suit 4 /
  **turret_platform 4**` ✓，合计 146 ✓）。`git diff` 实测**只动了这 4 个文件** ✓；
* **登录扫描**（`GunProgressionEventHandler`）：不再跳过无蓝图配方 ✓，改用 `GunBenchUnlockKeys.matches` ✓
  ⇒ 已经带着平台的老玩家**一登录就补上** ✓（与蓝图的行为一致 ✓）；
* **诊断命令**（`/scguns recipebook`）：分组键也改成"钥匙物品" ✓ ⇒ 那四条现在显示在
  **炮塔平台**这一行 ✓，而不是以前含混的"无需蓝图" ✓（该语言键已无用，两个语言文件里一并删掉 ✓）。

## 43.3 验收

* 新增 2 项打包检查 ✓（**不依赖截图** ✓）：
  1. `data/scguns/advancement/recipes/**` 里**没有任何**解锁进度带 `minecraft:tick` ✓
     （实测 146 条 ✓）—— 也就是"没有任何配方会自己解锁" ✓；
  2. 四个炮塔进度**都存在且都引用 `scguns:turret_platform`** ✓。
  自测 ✓：上一个 jar **98/100（两项全 FAIL ✓）**，新 jar **100/100** ✓；
* build ✓、`runServer` 到 `Done` 且 0 ERROR/FATAL ✓、进度/配方零解析错误 ✓；
* **未验证** ✗：游戏内"拿到平台才解锁"这条链路 ✓ —— 需要玩家在**没有**这四条解锁的状态下试 ✓。
  注意：**解锁是存在玩家存档里的** ✓，所以你现有存档里那四条仍然是已解锁状态 ✓，
  想看新逻辑要么开新世界 ✓，要么先 `/recipe take @s scguns:guns/auto_turret_from_gun_bench`
  （四条各来一次 ✓）再把平台丢出背包测试 ✓。

# 44. 玩家："四个炮塔单出个按钮，外骨骼蓝图的四种护甲也单独出个按钮"

配方书原来只有两个页签 ✓（搜索页 + 一个把 146 条全装进去的通用页 ✓）—— 找炮塔或外骨骼得翻页 ✓。
现在按玩家要求拆出两个独立页签 ✓：**炮塔** ✓、**外骨骼** ✓，其余 138 条仍在通用页 ✓。

## 44.1 分类规则：按"产出什么"分，而不是按配方 id 或文件目录

新增 `common/recipe/GunBenchBookTabs` ✓（**common** 包 ✓、不含任何客户端类型 ✓）：

```java
public enum Tab { GUNS, TURRETS, EXO_SUIT }

public static Tab of(GunBenchRecipe recipe) {
   Item item = recipe.getResultItem(RegistryAccess.EMPTY).getItem();
   if (item instanceof BlockItem b && isTurretBlock(b)) return Tab.TURRETS;
   if (item instanceof ExoSuitItem)               return Tab.EXO_SUIT;
   return Tab.GUNS;
}
```

* **外骨骼**用类型判断 ✓（`top.ribs.scguns.item.animated.ExoSuitItem` ✓，四条护甲都是它 ✓）；
* **炮塔**无法用类型判断 ✗ —— 四个炮塔方块类**都直接继承 `BaseEntityBlock`** ✓（实测：
  `AutoTurretBlock` / `BasicTurretBlock` / `ShotgunTurretBlock` / `SniperTurretBlock` ✓，
  **没有共同基类** ✓）⇒ 只能按**方块身份**列四家 ✓；这一点在注释里写明 ✓，
  并由打包检查兜住"炮塔落错页"这种漂移 ✓；
* 放在 **common** 是关键 ✓：客户端用它生成 `RecipeBookCategories` ✓，而
  `/scguns recipebook` 用**同一份代码**在服务端汇报分组 ✓ ⇒ 两边不可能各说各话 ✓。

## 44.2 客户端接线（第 2、3 个枚举扩展分类）

按 §39.5 的教训 ✓，新增分类必须同时改**两处** ✓：

1. `META-INF/enumextensions.json` 增加
   `SCGUNS_GUN_BENCH_TURRET`（图标＝`ModBlocks.BASIC_TURRET` ✓）与
   `SCGUNS_GUN_BENCH_EXO_SUIT`（图标＝`ModItems.EXO_SUIT_CHESTPLATE` ✓，与原版"装备页用装备代表"一致 ✓），
   参数类仍是 `ScgunsRecipeBookEnumParameters#PROXY_TURRET` / `#PROXY_EXO_SUIT` ✓；
2. `ScgunsRecipeBookCategories` 用 `valueOf` 取新常量 ✓（取不到时**整体降级** ✓，绝不半残 ✓）；
3. `GunBenchRecipeBookCategories` 注册 `[搜索, 通用, 炮塔, 外骨骼]` ✓（搜索页聚合后三个 ✓），
   分类器 `registerRecipeCategoryFinder` 改成按 `GunBenchBookTabs.of(...)` 分流 ✓
   （两个新页签若取不到 ⇒ 退回通用页 ✓，**不会**因为多一个页签就整本书不显示 ✓）；
4. 启动日志现在打印四个分类各自是否解析成功 ✓：
   `SCGUNS-RECIPEBOOK type=SCGUNS_GUN_BENCH tabs=[search=ok misc=ok turret=ok exo_suit=ok] book=enabled` ✓。

## 44.3 实测（临时探针，已删除）

页签是纯客户端 ✓，但**分类本身是 common 代码** ✓ ⇒ 用专用服务器就能量出"客户端页签里会有什么" ✓。
临时加了一个 `ServerStartedEvent` 探针（跑完已删除 ✓，并由打包检查确保不再进 jar ✓），实测 ✓：

```
[SCGUNS-TABS] GUNS     = 138 -> guns/gauss_rifle… guns/bruiser… （其余全部）
[SCGUNS-TABS] TURRETS  =   4 -> shotgun_turret / sniper_turret / basic_turret / auto_turret
[SCGUNS-TABS] EXO_SUIT =   4 -> exo_suit_helmet / leggings / boots / chestplate
```

⇒ 138 + 4 + 4 = **146** ✓，三个页签的分组**完全正确** ✓（这是用真的分类代码跑出来的 ✓，不是复算数据 ✓）。

## 44.4 验收

* `verify_installed_jar` 新增 **9 项** ✓：两个新分类在 `enumextensions.json` 里 ✓、
  客户端确实按名字解析它们 ✓、`/scguns recipebook` 的分页行语言键在包里 ✓、
  炮塔页 4 条 / 外骨骼页 4 条（从打包的配方数据复算 ✓）、**临时探针不在 jar 里** ✓
  以及原有的两项 ✓。自测 ✓：上一个 jar **105/109（4 项 FAIL ✓）**、新 jar **109/109** ✓；
* build ✓（`--rerun-tasks` 强制重编 ✓，`installed jar is byte-identical to build/libs/...` ✓）、
  10 项相关审计 0 失败 ✓、语言文件 en_us / zh_cn 各 **1806** 条全对齐 ✓；
* **未验证** ✗：页签**画出来的样子**（图标、顺序、点击切换 ✓）—— 纯客户端 ✓，需要玩家看 ✓。
  不过有一个日志层证据可用 ✓：打开工作台时若四个分类都解析成功 ✓，会打出上面那行 `tabs=[...ok...]` ✓；
  若新分类没生效 ✓，日志会直接显示 `turret=missing` ✓（而不是静默变成"少两个页签"✓）。

# 45. 玩家实测日志里的三个真 bug（一个直接崩游戏）+ 我自己那条误导性日志

玩家贴了 `latest.log` ✓，里面除了页签那行 ✓，还藏着三条互不相关的错误 ✓ —— **全部是移植引入的** ✓，
全部已修 **并在专用服务器上实测复现/验证** ✓（脚本：`tools/rcon_verify_section45.py` ✓）。

## 45.1 【崩溃】硫磺中毒 + 火焰伤害 ⇒ `ClassCastException`（已修，已实测）

玩家的崩溃报告 ✓：

```
java.lang.ClassCastException: class DeferredHolder cannot be cast to class
    top.ribs.scguns.effect.SulfurPoisoningEffect
  at SulfurPoisoningEffect.getFireDamageMultiplier(SulfurPoisoningEffect.java:122)
  at SulfurPoisoningEventHandler.onLivingHurt(SulfurPoisoningEventHandler.java:28)
  ...
Caused by: Ticking entity / zombie  →  MinecraftServer 崩溃退出
```

**根因**：1.21.1 的 `MobEffectInstance#getEffect()` 返回的是 **`Holder<MobEffect>`** ✓（1.20.1 返回 `MobEffect` ✗），
而移植照 0.5.5 原样写了 `(SulfurPoisoningEffect) effect.getEffect()` ✗ ⇒ 强转的是 **Holder** ⇒ 抛异常 ✓。
这个异常发生在 **受伤事件**里 ✓ ⇒ 被 `MinecraftServer` 当成"Ticking entity"⇒ **整个游戏崩掉** ✓
（触发条件很普通：**身上有硫磺中毒的实体被火焰伤害打到** ✓）。

**修法**（`SulfurPoisoningEffect` ✓）：`effect.getEffect().value() instanceof SulfurPoisoningEffect` ✓
—— 用 `value()` 取真实效果 ✓，再加 `instanceof` 兜底 ✓（万一 holder 里是别的效果也只是返回 1.0 而不是崩 ✓）。

**实测** ✓（`tools/rcon_verify_section45.py` ✓）：先确认了处理器的触发条件 ✓
（`hasFireVulnerability` ✓ + 伤害类型必须是 `IN_FIRE`/`ON_FIRE`/`LAVA`/`HOT_FLOOR` ✓ —— 所以测试用 `in_fire` ✓
正好走进第 122 行 ✓）：

```
> effect give @e[type=minecraft:zombie,limit=1] scguns:sulfur_poisoning 200 0
Applied effect Sulfur Poisoning to Zombie
> damage @e[type=minecraft:zombie,limit=1] 3 minecraft:in_fire
Applied 3.0 damage to Zombie
sulfur poisoning damage: no ClassCastException        ← 修好后
```

> 同类写法全仓库只此一处 ✓（grep `getEffect()` 实测 ✓；`FuelAmmoItem`/`HealingBandageItem` 早就是
> `.value()` ✓ —— 也就是说这是**移植时漏改的孤例** ✓）。

## 45.2 【存档丢东西】枪械工作台每次保存都抛异常 ⇒ 里面的东西**从未被保存**（已修，已实测）

```
ERROR [minecraft/LevelChunk]: A BlockEntity type ...GunBenchBlockEntity has thrown an exception
    trying to write state. It will not persist
java.lang.IllegalStateException: Cannot encode empty ItemStack
  at ItemStack.save(ItemStack.java:400)
  at GunBenchBlockEntity.saveAdditional(GunBenchBlockEntity.java:59)
```

**根因**：`GunBenchBlockEntity.saveAdditional` 对**全部 12 个槽位无条件**调用 `ItemStack.save` ✗，
而 1.21 的 `save` 对**空栈**会抛 `Cannot encode empty ItemStack` ✗ —— 工作台**必然有空槽** ✓
⇒ **每一次区块保存都抛异常** ✗ ⇒ 实体被丢弃 ⇒ **工作台里的东西存不下来** ✓（而且只在日志里静默丢 ✓）。

**修法**：空槽直接 `continue` ✓（读的那侧本来就把"没有这个 tag"当空 ✓，所以跳过即可 ✓）。
**证据**：模组自己的 `SupplyScampEntity.addAdditionalSaveData`（:735 ✓）**早就有这个空栈判断** ✓
—— 说明这是移植工作台时**漏掉的一道守卫** ✓，不是 0.5.5 的行为 ✓。

**实测** ✓：`setblock` 放一个工作台 → `data merge block ... {Item0:{id:"minecraft:stone",count:1}}`
→ `save-all flush` ✓：

```
bench save: no empty-stack error        ← 修好后（修前就是上面那段 ERROR）
```

**顺带**：这解释了玩家之前可能遇到的"工作台里的东西消失" ✓ —— 若曾发生 ✓，根因就是这条 ✓。

## 45.3 【画不出来 + 刷屏】枪械冷却条用了 1.21.1 已删除的贴图，而且从不提交（已修）

```
WARN [TextureManager]: Failed to load texture: minecraft:textures/gui/icons.png
java.io.FileNotFoundException: minecraft:textures/gui/icons.png
  at GunRenderingHandler.renderCooldownIndicator(GunRenderingHandler.java:221)
```

两个问题叠在一起 ✓（都是本项目踩过的老坑 ✓）：

1. **`textures/gui/icons.png` 在 1.21.1 里不存在** ✗（1.20.2 起 GUI 图标改成图谱 sprite ✓）
   ⇒ 每帧/每 tick 抛 `FileNotFoundException` 刷日志 ✓，冷却条**永远画不出来** ✗；
2. 它还**自建了一个 `GuiGraphics` 却从不 `flush()`** ✗ —— 与 §28.5 的闪光弹遮罩**同一个坑** ✓
   （`fill`/`blit` 只是写进 BufferSource ✓，没人提交就等于没画 ✓）；
3. 而且它被 **`handleClientTick`（每 tick ✓）和 `handleRenderTick`（每帧 ✓）各调一次** ✗
   ⇒ 刷屏更严重 ✓。

**修法**：删掉该方法与两处调用 ✓，改成 **GUI 图层** `client/handler/GunCooldownOverlay` ✓
（`RegisterGuiLayersEvent.registerAboveAll` ✓ —— 与 §28.5.3 修闪光弹遮罩的同一套做法 ✓），
贴图改用**原版现成的 `hud/crosshair_attack_indicator_background` / `_progress`** ✓
（原版画的就是同样的 16×4 条 ✓，用九参 `blitSprite` 支持按进度裁宽 ✓，位置与缩放沿用 0.5.5 ✓）。
顺带删掉已死的 `GUI_ICONS_LOCATION` 常量与 4 个不再使用的 import ✓（`git diff` 实测 4 增 41 删 ✓）。

**验证** ✓：新增 2 项打包检查 —— `GunRenderingHandler` **不再引用** `textures/gui/icons.png` ✓
且 `GunCooldownOverlay` 引用了原版 HUD sprite ✓：上一个 jar **109/111（两项 FAIL ✓）**、新 jar **111/111** ✓。
⚠️ **画面本身仍需玩家确认** ✗（纯客户端 ✓）。

## 45.4 我自己的错：那条页签日志**误导了玩家**（已修）

玩家日志里：

```
tabs=[SCGUNS_GUN_BENCH_SEARCH=146 SCGUNS_GUN_BENCH_MISC=0 SCGUNS_GUN_BENCH_TURRET=0 SCGUNS_GUN_BENCH_EXO_SUIT=0]
```

看起来"全都跑到搜索页、另外三页是空的" ✗ —— **但这是我这行日志写错了** ✗，不是页签坏了 ✓。
原因：`ClientRecipeBook` 用**聚合页的成员**去填聚合页 ✓ ⇒ `SEARCH` 里装的就是 MISC+炮塔+外骨骼的**全部集合** ✓；
我按 `all()` 的顺序（搜索页在前 ✓）逐个累加并**跨页去重** ✗ ⇒ 搜索页先把 146 个集合全数掉 ✓，
后面三个页签就都变成 0 ✗。

**反过来的证据**：`SEARCH=146` 恰恰说明三个分组页**一共装着 146 条** ✓（聚合页就是按成员 flatMap 出来的 ✓）
⇒ **页签是正常的** ✓。

**修法**：日志**跳过聚合页** ✓（`GunBenchRecipeBookCategories.isAggregate(...)` ✓），只报三个真实分组 ✓。
下一次打开工作台应当看到 `MISC=138 TURRET=4 EXO_SUIT=4` ✓。

**教训**（写进本节）：诊断输出本身也要有"它测的到底是什么"的断言 ✓ —— 我这次是拿一个**会自我抵消**的统计
去汇报 ✓，差点让玩家以为页签没做对 ✓。同类错误本节之前的 §42.7 也犯过一次（"9 = 解锁数量"✗）✓。

# 46. 女仆兼容：空闲补弹"没有敌人就立刻换弹" → 改成**无敌人 5 秒后**（玩家指出这是上游原有问题）

玩家原话：**"空闲换弹在没有敌人后立即触发，应该在没有敌人的五秒后触发换弹，这个是 mod 原先就有的问题"** ✓
—— 也就是**上游（玩家自己 1.20.1 的附属）就有的 bug** ✓，不是这次移植改坏的 ✓（本节照做修复 ✓）。

## 46.1 为什么原来是"立刻"

`MaidSC2GunIdleReloadTask` 的内存要求是 `ATTACK_TARGET = VALUE_ABSENT` ✓
—— 也就是说**这个行为只要在运行，就代表"当前没有敌人"** ✓；而它的 `tick()` 里一旦
`shouldIdleReload(...)` 成立就**直接 `beginReload`** ✗ ⇒ **目标一消失就开始换弹** ✓
（打死后女仆转身就拉栓 ✓，看起来像"人还没倒下她就在装弹" ✓）。

## 46.2 修法：数"本行为自己运行了多少刻"，就等于"敌人离开多久"

```java
private int idleTicks = 0;                       // 本行为本轮运行的刻数 = 无敌人时长

// tick(): 未在换弹时
idleTicks++;
if (!shouldIdleReload(maid, gun)) return;
if (idleTicks < SCG2TLMConfig.IDLE_RELOAD_DELAY.get()) return;   // ← 新增的等待
if (checkCooldown > 0) { ... }

// stop(): 敌人出现 / 坐下 / 换枪等都会走到这里
idleTicks = 0;                                   // ← 重新计时
```

三点值得说明 ✓：

* **为什么用"运行刻数"而不是时间戳** ✓：本行为只在没有目标时运行 ✓ ⇒ 它运行了多少刻**就是**敌人离开了多久 ✓，
  不需要另外维护"最后见到敌人的时刻"✓，也不会出现"时间戳被别的路径改写"的漂移 ✓；
* **敌人回来怎么办** ✓：任何战斗行为优先级都高于它 ✓ ⇒ 抢占 ⇒ 立刻 `stop()` ⇒ `idleTicks = 0` ✓
  ⇒ **等待重新开始** ✓（"无敌人**连续** 5 秒"✓，不是累计 ✓）；
* **换弹中途被打断** ✓：`canStillUse` 里"正在换弹就继续"这条**仍然优先于等待** ✓
  ⇒ 已在进行的换弹不会被这个等待卡住 ✓（换弹进度与 §36 的共享状态机不变 ✓）。

配置项新增在 `reload` 段 ✓（`SCG2TLMConfig` ✓）：

```toml
# How long a maid must have NO enemy before the idle reload above starts, in ticks (20 = 1 second).
idle_reload_delay_ticks = 100      # 0..1200，默认 100 = 5 秒；0 = 恢复上游"立刻换弹"的行为
```

## 46.3 验收

* 女仆兼容单独编译 ✓（`tools/check_maid_compat.py`：**41 个源文件、0 error** ✓）、
  mixin 引用检查 ✓（34 处、0 问题 ✓）、宿主零 TLM 引用 ✓；
* 主工程 `gradlew build` ✓（兼容以嵌套 jar 打包 ✓）；
* `verify_installed_jar` 新增 **2 项**（**读嵌套 jar 内部** ✓：配置键 `idle_reload_delay_ticks` ✓
  与行为类里对 `IDLE_RELOAD_DELAY` 的引用 ✓）—— 上一个 jar **111/113（两项 FAIL ✓）**、新 jar **113/113** ✓；
* **未验证** ✗：**实际计时**（需要"女仆拿枪 + 打完最后一只敌人"这种局面 ✓，专用服务器上没有可指挥的女仆 ✓）。
  请玩家看两点 ✓：① 打完最后一只敌人后应当**约 5 秒**才开始换弹 ✓（而不是立刻 ✓）；
  ② 这 5 秒内若又冒出敌人 ✓，等待应当**重新计时** ✓（不会一有空档就换弹 ✓）。
  想改时长就调 `config/scg2_maid_compat-common.toml` 的 `idle_reload_delay_ticks` ✓。

> 说明：这条是**上游 bug** ✓，本移植只是把它一起修了 ✓。若要把修复同步回 1.20.1 的源码 ✓，
> 改动与这里完全一致 ✓（`MaidSC2GunIdleReloadTask` 加一个计数 + 一个配置项 ✓）。

# 47. 女仆兼容的 Cloth Config 配置界面**补回来了**（玩家要求）

§36.6 里记了一处**有意的取舍** ✓：移植时把 `SCG2TLMClothConfig` / `AddClothConfigEventListener`
**整个删掉** ✗ —— 理由是当时 `me.shedaniel.clothconfig2` 既不在依赖里、也不在玩家实例里 ✗
（配置项本身照常生效 ✓，只是不能在游戏里点着改 ✓，只能编辑 `config/scg2_maid_compat-common.toml` ✓）。

现在玩家的 mod 列表里**已经有 Cloth Config 了** ✓（`cloth-config-15.0.140-neoforge.jar` ✓，
就在他贴的崩溃报告 mod list 里 ✓）⇒ 玩家要求补回来 ✓，已完成 ✓。

## 47.1 用 TLM 自己的钩子，比当年那个 Forge 专有类更好

上游 1.20.1 是用 Forge 的 `ModLoadingContext.registerExtensionPoint(ConfigScreenHandler...)` 注册**独立配置屏** ✗
—— 那个类在 NeoForge 上**不存在** ✓，也正是移植脚本把它删掉的原因（`port_rewrite_maid.py:56` 记着
`net.minecraftforge.client.ConfigScreenHandler → None, Cloth Config screen, dropped` ✓）。

但上游其实**还有第二条路** ✓：TLM 自己的事件 `AddClothConfigEvent` ✓ ——
TLM 会把**它的**配置屏的 `ConfigBuilder` / `ConfigEntryBuilder` 交给订阅者 ✓，
让附属把条目**加进 TLM 的设置界面**里 ✓。这比单独注册一个屏更好 ✓（玩家的入口不变 ✓）。

**实测确认这条路还在** ✓（`javap` ✓）：

```
public class com.github.tartaricacid.touhoulittlemaid.api.event.client.AddClothConfigEvent
        extends net.neoforged.bus.api.Event {
    public me.shedaniel.clothconfig2.api.ConfigBuilder getRoot();
    public me.shedaniel.clothconfig2.api.ConfigEntryBuilder getEntryBuilder();
}
```

以及它**发在哪个总线** ✓（`javap -c` 反汇编 TLM 的 `compat.cloth.MenuIntegration` ✓）：

```
65: getstatic  Field net/neoforged/neoforge/common/NeoForge.EVENT_BUS:Lnet/neoforged/bus/api/IEventBus;
77: invokeinterface IEventBus.post:(Lnet/neoforged/bus/api/Event;)...
```

⇒ 用 `NeoForge.EVENT_BUS.addListener(...)` 即可 ✓ —— 正是本兼容**既有的注册风格** ✓
（§36.4 定下的规矩：不用 `@EventBusSubscriber` ✓，避免注解扫描在不该加载时把类加载起来 ✓）。

顺带核实 ✓：TLM **没有** shade Cloth Config（jar 里 0 个 `clothconfig2` 条目 ✓），
它的 `neoforge.mods.toml` 也**没有**声明 `cloth_config` 依赖 ✓ ⇒ "装了 TLM 就一定有 Cloth Config"**不成立** ✗
⇒ 这道守卫必须由我们自己做 ✓（详见 47.3 ✓）。

## 47.2 改动

| 文件 | 内容 |
|---|---|
| `client/SCG2TLMClothConfig.java` | 从 1.20.1 上游**原样**取回 ✓（270 行、覆盖 112 处配置项 ✓），只改了 **2 处** Forge 引用 ✓：`ForgeRegistries.SOUND_EVENTS.containsKey` → `BuiltInRegistries.SOUND_EVENT.containsKey` ✓（音效 id 校验 ✓） |
| `client/SCG2TLMClothConfigListener.java` | 新增 ✓：把事件转给上面的屏 ✓；**没有任何注解** ✓，只在 TLM+Cloth 都在时才被引用到 ✓ |
| `ExampleMod.java` | 客户端分支里加守卫注册 ✓：`if (ModList.get().isLoaded("cloth_config")) NeoForge.EVENT_BUS.addListener(SCG2TLMClothConfigListener::onAddClothConfig);` ✓，否则打一行 INFO 说明"配置仍在 toml 里" ✓；新增常量 `CLOTH_CONFIG_MODID` ✓ |
| `neoforge.mods.toml`（兼容） | 新增 **optional / side=CLIENT** 的 `cloth_config` 依赖 ✓（**不能**写成 required ✗ —— 没装 Cloth Config 的玩家会直接卡在缺依赖界面 ✓） |
| `maid-compat/libs/` | 放入 `cloth-config-15.0.140-neoforge.jar` ✓ 供编译（`compileOnly fileTree('libs')` 本来就覆盖整个 libs ✓，无需改 build.gradle ✓；与既有的 TLM jar 同样处理 ✓，两者都被 git 跟踪 ✓） |

**顺带补齐两个漏掉的配置项** ✓：上游那份屏写于 1.20.1，而本移植后来加了两个选项 ✗ ——
`FOLLOW_LEASH_RADIUS`（跟随牵引半径 ✓）与今天刚加的 `IDLE_RELOAD_DELAY`（空闲补弹延迟 ✓）
⇒ 已补上条目 ✓（位置分别在"目标与跟丢"与"换弹"分类里 ✓）。
新增工具 `tools/check_maid_config_screen.py` ✓ 专门盯这件事 ✓（实测：**39 个配置项 / 39 个都被界面覆盖 / 0 遗漏** ✓）。

## 47.3 三道守卫（缺一不可）

1. **TLM 守卫**（既有 ✓）：没装 TLM 时 `ExampleMod` 直接 return ✓ ⇒ 连 `AddClothConfigEvent` 这个类型都不会被解析 ✓；
2. **Cloth Config 守卫**（本次新增 ✓）：没装 Cloth Config 时**不注册监听器** ✓，
   `SCG2TLMClothConfig` / `...Listener` 两个类**都不会被加载** ✓（它们的方法签名直接引用 Cloth Config 类型 ✓
   ⇒ 一旦加载就是 `NoClassDefFoundError` ✓）；
3. **依赖声明 optional** ✓：写成 required 会让没装 Cloth Config 的玩家**开不了游戏** ✗。

## 47.4 验收

* 女仆兼容单独编译 ✓（`tools/check_maid_compat.py`：**43 个源文件、0 error** ✓ ——
  也就是说取回的 270 行屏**直接**就能对着 Cloth Config 15 与我们的配置编译 ✓，无需改动逻辑 ✓）；
* 配置项覆盖 ✓：`tools/check_maid_config_screen.py` ⇒ **0 遗漏** ✓、且没有引用已不存在的选项 ✓；
* mixin 检查 ✓（34 处、0 问题 ✓）、宿主零 TLM 引用 ✓、本兼容 0 阻塞注册 ✓；
* 主工程 `gradlew build` ✓（兼容仍以嵌套 jar 打包 ✓）；
* `verify_installed_jar` 新增 **2 项**（**读嵌套 jar 内部** ✓：两个 Cloth 类都在 ✓、
  且嵌套 jar 的 `neoforge.mods.toml` 里 `cloth_config` 是 optional ✓）—— 上一个 jar **113/115（两项 FAIL ✓）**、新 jar **115/115** ✓；
* **未验证** ✗：**界面本身**（纯客户端 ✓，而且需要 TLM + Cloth Config 同时存在 ✓）。
  请玩家看一处即可 ✓：打开 TLM 的设置界面（女仆的配置屏 ✓）⇒ 应当多出一个 **"赤焦枪械：女仆兼容"** 分类 ✓，
  里面是战斗 / 换弹 / 索敌范围 / 目标与跟丢 / 联动 / 盾牌 等子分类 ✓；改完点保存即写入 toml ✓。

# 48. **撤回 §45.3**：冷却指示器在 0.5.5 里根本不会显示 —— 我"修好"了一个本来就该是死的功能

玩家原话：**"枪械开火多出来一个冷却指示器？这个可以去掉吗？"** ✓ 以及
**"实际上在 0.5.5 原版内不显示这个东西"** ✓ —— 玩家是对的 ✓，我 §45.3 做错了 ✗。

## 48.1 我错在哪

§45.3 里我看到 `renderCooldownIndicator` 有两个毛病（用了 1.21.1 已删除的 `textures/gui/icons.png` ✗、
自建 `GuiGraphics` 从不 flush ✗），就把它当成"移植漏修的 bug" ✗，**改成 GUI 图层 + 原版 sprite** ✓
—— 结果让一个**在 0.5.5 里从未显示过**的功能**显示了出来** ✗✗。这不是修 bug ✓，而是**引入了偏离** ✗。

## 48.2 实测证据（三条，独立）

1. **玩家的实机记忆** ✓：0.5.5 里不显示 ✓（本项目一贯的规矩：玩家的观察优先于我的推断 ✓）；
2. **直接反汇编真正的 0.5.5 jar** ✓（`D:\MCJAVA\.minecraft\versions\1.20.1-Forge_47.4.21\mods\ScorchedGuns-0.5.5-1.20.1.jar` ✓）：

   ```
   javap -p -c ... top.ribs.scguns.client.handler.GunRenderingHandler | grep flush
   → 0 处
   ```

   整个类里**没有任何 `flush()` 调用** ✓ —— 而它画冷却条用的是
   `new GuiGraphics(mc, mc.renderBuffers().bufferSource())` ✓：
   `blit` 只把顶点写进 BufferSource ✓，**必须有人提交才会显示** ✓ ——
   这一帧里没有任何人提交这个"野" `GuiGraphics` ✓ ⇒ **画了等于没画** ✓✓
   （与 §28.5 闪光弹遮罩**同一个坑** ✓ —— 那次是真的坏在大版本升级上 ✓，这次 0.5.5 就已经是坏的 ✓）；
3. **贴图不是 1.20.1 的原因** ✓：`textures/gui/icons.png` 在 1.20.1 **存在** ✓（1.20.2 才改成图谱 sprite ✓）
   ⇒ 当年不显示**只**因为没提交 ✓，不是因为贴图 ✗。

> 附注：参考移植（SC2 **1.5**，1.21）里这个指示器是**能显示的** ✓（它改用了 `blitSprite` ✓）
> —— 但我们的基准是 **0.5.5** ✓，所以这边保持**不显示** ✓。

## 48.3 改动（删掉，而不是"修好"）

* 删除 `client/handler/GunCooldownOverlay`（§45.3 新建的那个 ✓）；
* 删除 `GunRenderingHandler` 里的 `handleRenderTick` 与其 `RenderFrameEvent.Post` 监听 ✓
  —— 它的**唯一职责**就是这个指示器 ✓（其余守卫条件也随之成为死代码 ✓），
  连带清掉 `CameraType` / `RenderFrameEvent` / `GrenadeItem` 三个已无引用的 import ✓；
* `Config.cooldownIndicator` 的配置键**保留** ✓（0.5.5 就有这个键 ✓，删掉会破坏既有配置文件 ✓），
  但注释改成如实说明：**这个键在 0.5.5 里也是无效的** ✓（那边同样画不出来 ✓），本移植同样不绘制 ✓；
* 玩家实例的 `config/scguns-client.toml` 里我已经把它设成 `false` ✓（现在其实无所谓了 ✓）。

## 48.4 验收与教训

* `verify_installed_jar`：把 §45.3 那两项**换掉** ✓ —— 现在是
  **"冷却指示器不再随包发布"** ✓（`GunCooldownOverlay.class` 必须不存在 ✓）与
  **"不再引用已删除的 icons 贴图"** ✓（防止那条刷屏路径回来 ✓）；
  自测 ✓：带着 overlay 的那个 jar **114/115（新检查 FAIL ✓）**、新 jar **115/115** ✓；
* `gradlew build` ✓；其余门禁不变 ✓；
* **教训（写进本节）**：**"坏掉的功能"不一定是 bug** ✓ —— 上游可能本来就坏着 ✓，
  而"修好它"会**改变玩家看到的行为** ✗。以后遇到"这段代码显然不工作"的情况 ✓，
  先问一句"**0.5.5 里它是工作的吗**" ✓（这次一条 `javap | grep flush` 就能回答 ✓），
  再决定是修还是保持原样 ✓。这与 §42.7 / §45.4 是同一类错误：**没先验证基准就动手** ✗。

# 49. 【流程】游戏运行中替换 mod jar 会让客户端崩溃 —— **是我干的**，已加守卫

玩家报"游戏又崩溃了" ✓，崩溃报告是：

```
java.lang.NoClassDefFoundError: top/ribs/scguns/event/ArmorRenderHandler$1
  at ArmorRenderHandler.hideSecondLayerForSlot(ArmorRenderHandler.java:92)   ← switch (EquipmentSlot) 的合成类
Caused by: java.lang.ClassNotFoundException: top.ribs.scguns.event.ArmorRenderHandler$1
```

**不是 mod 的问题** ✗ —— 那个类**确实在已安装的 jar 里** ✓（实测 `ArmorRenderHandler$1.class` 存在于
实例的 `scguns-0.5.5.jar` ✓）。时间线说明一切 ✓：

| 时间 | 事件 |
|---|---|
| 23:31:36 | 客户端启动（ModLauncher 开始加载，jar 被打开） |
| **23:37:39** | **我在游戏运行中把 `scguns-0.5.5.jar` 覆盖成新构建** ✗ |
| 23:38:04 | 崩溃（相距 25 秒） |

原因：JVM 打开 zip 时缓存的是**旧文件的条目偏移** ✓，文件被就地替换后，按旧偏移去读新文件 ⇒
拿到的是别的数据/找不到条目 ⇒ `NoClassDefFoundError` ✓（这次是随机命中 `$1` 那个合成类 ✓，
换一次可能命中别的类 ✓）。**重启即可恢复** ✓，不会复现 ✓。

**规矩（已写进工具）** ✓：新增 `tools/install_jar.py` ✓ —— 安装前先查有没有 java 进程占着实例目录或 dev 环境 ✓，
**有就拒绝安装**并打印是哪个进程 ✓（`--check` 只检查 ✓、`--force` 才强行装 ✓），
安装时自动把旧 jar 备份成带时间戳的 `.bak-HHMMSS` ✓。以后一律走这个脚本 ✓，
不再手写 `Copy-Item` ✓（§36.7 记过一次"测到过期 jar、白跑三轮" ✓，这次是更严重的版本 ✓）。

> 顺带：玩家说的"**硫磺雾气的 bug 有点多**"与这次崩溃**无关** ✓（崩溃栈里没有任何雾气代码 ✓）。
> 我已按 §35/§45 的老办法把这条链逐个与 0.5.5 对比 ✓：
> `SulfurGasCloudEntity.tick()` **逐行一致** ✓（数值、顺序全同 ✓）、`GasExplosion` / 两个粒子类**完全相同** ✓，
> 其余差异（`SulfurGasCloud` +6/-4 ✓、`ExoSuitGasMaskHandler` +8/-9 ✓、`GasGrenadeItem` +4/-3 ✓）
> **全部是正确的 1.21 改写** ✓（`Blocks.GRASS→SHORT_GRASS` ✓、`EnchantmentHelper→ScEnchants` ✓、
> `hurtAndBreak` 新签名 ✓、Forge→NeoForge 事件 ✓、`getUseDuration(LivingEntity)` ✓）⇒ **没有发现逻辑漂移** ✓。
> 具体症状需要玩家点名 ✓（下一步）。

# 50. 枪械附魔：**互不冲突** + **能把剑的附魔（腐蚀）附到枪上** —— 两条都修好了（"能附什么""互相冲不冲突"在 1.21 是数据）

玩家报了两件事 ✓：**① 枪械附魔之间不会冲突** ✓；**② 枪械能附出剑的附魔（腐蚀）** ✓。
两条都能在 0.5.5 源码里查到确切规则 ✓，而**移植把它们全丢了** ✗ —— 因为 1.21 把这两件事从 Java 挪进了数据 ✗。

## 50.1 0.5.5 的真实规则（逐条读出来的）

```java
// GunEnchantment：同 type 即互斥
protected boolean checkCompatibility(Enchantment other) {
   return other instanceof GunEnchantment ? ((GunEnchantment)other).type != this.type
                                          : super.checkCompatibility(other);
}
public static enum Type { WEAPON, AMMO, PROJECTILE, RELOAD }
```

| 冲突组 | 成员（从每个类的 `super(...)` 里读出来） |
|---|---|
| `WEAPON` | banzai, elemental_pop, gun_rust, lightweight |
| `AMMO` | reclaimed, shell_catcher |
| `PROJECTILE` | accelerator, collateral, heavy_shot, hot_barrel, puncturing, waterproof |
| `RELOAD` | quick_hands, trigger_finger |

"能附到哪类物品"由 `EnchantmentTypes` 的 7 个类别决定 ✓，其中三条是**带否定条件**的 ✓：

```java
GUN                      = item instanceof GunItem
BAYONET                  = item instanceof BayonetItem
TRIGGER_FINGER_COMPATIBLE= GunItem 且 不在 #scguns:single_shot
SHELL_CATCHER_COMPATIBLE = GunItem 且 不在 #scguns:does_not_eject_casings
COLLATERAL_COMPATIBLE    = GunItem 且 不在 #scguns:non_collateral
WATER_PROOF_COMPATIBLE   = GunItem
SEMI_AUTO_GUN            = （0.5.5 里没有任何附魔用它 ⇒ 死代码）
```

而 `CorrodedEnchantment`（腐蚀）用的是**原版 `EnchantmentCategory.WEAPON`** ✓（剑/斧近战 ✓，
并且 `!(other instanceof DamageEnchantment)` ⇒ 与锋利/亡灵杀手等互斥 ✓）—— **不是**枪 ✓。

## 50.2 移植丢掉了什么（实测）

* 15 个附魔 JSON 里 **`exclusive_set` 全部缺失** ✗（只有 corroded 有原版的伤害互斥 ✓）⇒ 所有枪械附魔随便叠 ✓；
* `corroded.json` 的 `supported_items` 被写成了 **`#scguns:enchantable/guns`** ✗ ⇒ **枪能附腐蚀** ✓（玩家的报告 ✓）；
* 三个带否定条件的类别被一律写成了"所有枪" ✗ ⇒ `trigger_finger` 能附到单发枪（火枪等 9 把）✗、
  `shell_catcher` 能附到不抛壳的 15 把 ✗、`collateral` 能附到 `#non_collateral` 的 6 把 ✗。

## 50.3 修法：把 0.5.5 的两套规则都变成数据

1. **互斥**：生成 `data/scguns/tags/enchantment/exclusive_set/{weapon,ammo,projectile,reload}.json` ✓
   （每组成员**含自己** ✓ —— 与原版 `minecraft:exclusive_set/damage` 的写法一致 ✓，这样互斥才是双向的 ✓），
   每个枪械附魔的 JSON 写上 `"exclusive_set": "#scguns:exclusive_set/<type>"` ✓；
2. **类别**：`corroded` → `#minecraft:enchantable/sharp_weapon` ✓（**不用** `weapon` ✓，
   因为后者还含重锤 ✓，而 0.5.5 的时代没有重锤 ✓）；三条否定类别在数据里**无法表达"除了"** ✗
   ⇒ 生成物化标签 `scguns:enchantable/{trigger_finger,shell_catcher,collateral}` ✓
   （实测 **132 / 126 / 135** 个成员 ✓，= 141 把枪减去对应标签 ✓）；
3. `tools/gen_enchantments.py` 同步改造 ✓：源目录指向 **0.5.5 参考树** ✓（本仓库只留了
   `CorrodedEnchantment` ✓，其余定义已变成数据 ✓），解析 `GunEnchantment.Type.X` ✓、补全类别映射 ✓、
   生成上面两类标签 ✓。**顺带修掉生成器自己的一个坑** ✗：`ModEnchantments` 改成 `ResourceKey` 注册后 ✓
   旧的 `register("x", C::new)` 正则再也匹配不到 ✓ ⇒ 它会**自己编 id** ✓，于是写出了
   `water_proof.json` ✓ 和真正的 `waterproof.json` **并存** ✗（实测发现 ✓，已删除多余文件 ✓，
   现在改成读 `ResourceKey<Enchantment> NAME = key("id")` ✓）。

## 50.4 验收（**运行期实证**，不是读 JSON）

新增 `tools/rcon_verify_enchant_conflicts.py` ✓：给僵尸手里塞一把枪 ✓ 再用 `/enchant` 试 ✓（实测输出 ✓）：

```
gun refuses corroded (melee only)                  OK   Gale cannot support that enchantment
gun accepts heavy_shot (PROJECTILE)                OK   Applied enchantment Heavy Shot I to Zombie's item
accelerator refused with heavy_shot (same group)   OK   Gale cannot support that enchantment
quick_hands accepted with heavy_shot (other group) OK   Applied enchantment Swift Reloader I to Zombie's item
musket refuses trigger_finger (#single_shot)       OK   Musket cannot support that enchantment
a normal gun accepts trigger_finger                OK   Applied enchantment Lead Finger I to Zombie's item
sword accepts corroded                             OK   Applied enchantment Corroded I to Zombie's item
7/7 checks passed
```

> 注意原版那条"拒绝"提示的原文是 `commands.enchant.failed.incompatible` = **"%s cannot support that
> enchantment"** ✓（在 1.21.1 的 en_us.json 里核对过 ✓）—— 也就是说"冲突"和"不该支持"共用同一句话 ✓。
> 第 3 条（accelerator）与第 4 条（quick_hands）是**同一把枪、同一次测试**里两种结果 ✓
> ⇒ 触发它的只能是**互斥组** ✓，不可能是别的 ✓。

`verify_installed_jar` 新增 **9 项**（corroded 不再支持枪 ✓、四个互斥组标签在包里 ✓、
每个枪械附魔都声明了互斥组 ✓、三个收窄标签在包里 ✓）：上一个 jar **115/124（9 项全 FAIL ✓）**、新 jar **124/124** ✓。

**未验证** ✗：**附魔台/铁砧/村民**界面里的实际候选（纯客户端 ✓ —— 但底层判据就是上面这些数据 ✓，
而它们已被运行期验证过 ✓）。

# 51. 0.5.5 的战利品注入**完全没生效**（废弃矿井/地牢开不出古典系列武器）—— 文件放错了命名空间

玩家报：**0.5.5 的战利品没有被注入到原版战利品表里**（例：废弃矿井、地牢应当出现古典系列武器）✓。
查完发现注入文件**一直都在** ✓，只是**放错了目录** ✗ ⇒ NeoForge **从来不读** ✓。

## 51.1 根因：全局战利品修饰器**只有一个合法路径**

NeoForge 21.1 的 `LootModifierManager.prepare` 里写死了一个位置 ✓（`javap -c` 实测 ✓）：

```
16: ldc  String neoforge
18: ldc  String loot_modifiers/global_loot_modifiers.json
20: invokestatic ResourceLocation.fromNamespaceAndPath:(...)   ← 即 data/neoforge/loot_modifiers/...
28: invokeinterface ResourceManager.getResourceStack:(...)     ← 所有数据包的同名文件会【合并】
```

而移植把它放在 **`data/scguns/loot_modifiers/global_loot_modifiers.json`** ✗ —— 命名空间是模组自己 ✓，
不是 `neoforge` ✓ ⇒ **整个列表无人读取** ✓ ⇒ `add_loot_dungeon` / `add_loot_mineshaft` 等 14 条修饰器
**一条都没生效** ✓✓（受伤的不止结构箱子 ✓：`pebbles_from_gravel` ✓、`shulker_core_from_shulker` ✓ 同样是死的 ✓）。

> 顺带核实：参考移植（SC2 1.5，1.21）里 `neoforge/` 与 `forge/` **两份都有** ✓；
> 但 NeoForge 21.1 只读 `neoforge/` ✓（上面那条实测）⇒ **我们只放一份** ✓ ——
> 放两份若都被读到就会**双倍注入** ✗，所以这一点必须只信实测 ✓。

## 51.2 改动

* 新增 `data/neoforge/loot_modifiers/global_loot_modifiers.json` ✓（内容与原文件完全一致：14 条 ✓）；
* 删除 `data/scguns/loot_modifiers/global_loot_modifiers.json` ✓（死文件，留着只会误导 ✓）；
* 其余什么都没动 ✓ —— 14 个修饰器定义本身（`scguns:add_loot_table` 类型、`neoforge:loot_table_id` 条件 ✓）
  以及 `scguns:chests/scguns_dungeon` / `scguns_mineshaft` 这些**自定义战利品表**本来就是对的 ✓。

## 51.3 验收（**运行期实证**）

新增 `tools/rcon_verify_loot_injection.py` ✓：把原版地牢箱子表**在世界里开 30 次** ✓，
再问游戏"地上有没有这几样东西" ✓（单次读回全部掉落物会撑爆一条 RCON 响应 ✗，所以改用精确断言 ✓）：

```
30 chests rolled into the world, 395 stacks dropped
  injected items present: ['scguns:flintlock_pistol', 'scguns:longarm',
                           'scguns:powder_and_ball', 'scguns:grapeshot']
RESULT: loot injection is live
```

⇒ **古典系列（燧发手枪、长管）确实从地牢里掉出来了** ✓✓ —— 正是玩家说缺失的那批 ✓。
（更早一次单开箱的原始回显里也直接看到过 `scguns:grapeshot` / `scguns:powder_and_ball` ✓。）

`verify_installed_jar` 新增 **2 项**（列表必须位于 `neoforge` 命名空间 ✓、且**不得**留在模组自己的命名空间 ✓）：
上一个 jar **123/126（两项 FAIL ✓）**、新 jar **126/126** ✓。

**未验证** ✗：其它结构（要塞/古城/堡垒/埋藏的宝藏等）—— 它们用的是同一套修饰器机制 ✓
（只差 `loot_table_id` 条件不同 ✓），地牢这条通了就说明机制通了 ✓，但各表的**具体掉落**没有逐个人工开箱 ✓。

# 52. 汉化是否"和英文对不上"：做了一次**值层面**的比对（结论：没发现问题，但范围要说清）

玩家要求检查汉化的描述是否与英文原文对不上 ✓。§33 当初只验过**键**（1806 条全对齐 ✓），
**从没验过值** ✗ —— 所以这次新增 `tools/audit_lang_values.py` ✓，专查"翻译贴错 key"这类问题 ✓。

## 52.1 能机械判定的四类，全部干净 ✓

| 检查 | 结果 |
|---|---|
| **格式占位符**（`%s` / `%d` / `%1$s`）逐一比对 | **0 处不一致** ✓✓ —— 这是"整段贴错位置"最直接的证据 ✓ |
| 数字 | 仅 3 处不同 ✓，逐条看过**都是中文写成"两/四"** ✓（`It won 2 world wars` → `两次世界大战的赢家` ✓、`4 barrel` → `四管` ✓） |
| 命名空间 id（`scguns:item.gauss.reload` 这类必须原样保留） | **0 条丢失** ✓ |
| 长度异常 | 1 条 ✓（`Collects empty bullet casings for recycling` → `回收空弹壳` ✓ 忠实简译 ✓） |

另外统计 ✓：**14 条与英文完全相同** ✓、**18 条不含任何汉字** ✓ —— 逐条看过 ✓，
**全是专有名词 / 格式串 / 玩笑** ✓（枪名 `Auvtomag` / `MAK MKII` ✓、音乐唱片作者 `KryoX - …` ✓、
`%s` / `°` / `+ %s` ✓、以及 `ammo_pouch.fullness` 的 `yerp` → `:)` ✓）。
⇒ **没有"漏翻译"的条目** ✓，也**没有整段错位** ✓。

## 52.2 第二条检查：关键词 —— 结论是"这条不可靠"，写清楚免得下次又指望它

"语义是否对得上"没法机械判定 ✓，我试了最接近的办法：英文提到 `tick`/伤害/半径/弹药/换弹… 时 ✓，
中文里应当出现对应词 ✓。它给出 **39 条候选** ✓，我**逐条读过** ✓ —— **全部是误报** ✓，例如：

* `Stun Grenade` → `闪光弹` ✓（命名选择 ✓，物品本身就是闪光弹 ✓）；
* `Craft Blank Mold` → `空白模具` ✓（成就标题省掉动词 ✓，中文习惯如此 ✓）；
* `Range Finder` → `测距仪` ✓；`Speed Mag` → `速装弹匣` ✓；
* `Increases damage, But lowers fire rate and shot speed.` → `增加伤害，但降低射速和弹速` ✓（完全忠实 ✓）。

这条启发式一开始还更糟 ✗：`range` 命中了 `**O**range`（没加词边界 ✓）、`Block` 没算上"块" ✓
（已修 ✓，但即便修完噪音仍然大 ✓）⇒ 工具里明确标注为 **review aid，不是门禁** ✓。

## 52.3 边界（如实说明）

* **能确定的**：不存在整段错位 ✓、不存在漏翻译 ✓、占位符/数字/id 这些"机械可判定"的部分全部正确 ✓；
* **不能确定的**：1806 条中文的**措辞与语义**是否逐条忠实 ✓ —— 这需要人读 ✓，
  启发式做不到（本轮 39 条候选全误报就是证明 ✗）。
  ⇒ 玩家若在游戏里看到**具体某一条**不对劲 ✓，给出那条的**位置或键名**即可 ✓，
  我会逐条核对并**在中英两个文件同步修正** ✓（两边都改是为了保持 §33 定下的键集对齐 ✓）。

# 53. 附魔描述 vs 实际效果：做了一遍逐条比对（结论：**没有发现不符**，但把方法与盲区写清楚）

玩家怀疑"附魔描述与当前效果不符" ✓。新增 `tools/check_enchantment_effects.py` ✓：
把 15 条描述（中英）列出来 ✓，再统计它在 **0.5.5 参考树**与**本移植**里**各自被哪里读取** ✓
—— 描述承诺了、但没有任何代码去读的效果 ✗，就会在这里暴露 ✓。

## 53.1 第一次跑出来 3 条"移植从不读取" —— **是我搜索的盲区，不是真问题**

`gun_rust` / `reclaimed` / `trigger_finger` 第一次都报"port uses it in 0 place(s)" ✗。原因 ✓：
我只按**类名**搜 ✓，而移植的 `ModEnchantments` 改用 `ResourceKey` 之后 ✓ **不再 import 那些类** ✗，
效果是从**常量**取的 ✓（`ScEnchants.level(weapon, ModEnchantments.RECLAIMED)` ✓）。
改成同时搜 **类名 / 常量名 / 注册 id** 三种写法后 ✓ ⇒ **0 个附魔"移植没人读"** ✓✓。

> 这条本身值得记下来 ✓：**"搜不到"往往是搜索方式的问题** ✓，不是代码的问题 ✓ ——
> 今天第二次栽在同类事情上（§52 的 `range` 命中 `Orange` 也是 ✓）。

## 53.2 逐条核对结果

引用数普遍比 0.5.5 少 1–2 处 ✓，逐条看过**全部是"少了 import 与 `register(..., X::new)` 那一行"** ✓
（移植不再有这些类 ✓），**没有一个调用点丢失** ✓。抽查两条最可疑的 ✓：

| 附魔 | 0.5.5 调用点 | 移植调用点 | 结论 |
|---|---|---|---|
| `trigger_finger` | `GunEnchantmentHelper:113` | `:118` | 同一处 ✓ |
| `collateral` | `BearPackShell:63` / `OsborneSlug:68` / `ProjectileEntity:454,655` | `:66` / `:71` / `:463,714` | **四处全在** ✓ |

并逐条核对了"描述承诺的具体效果"在代码里的实现 ✓：

* `trigger_finger`「增加开火速度」✓ → `1.0F - 0.12F × 等级` 作为**射速修正** ✓（`GunEnchantmentHelper:163`）✓；
* `waterproof`「减少水中开火的武器损耗 **且** 增加水下伤害」✓ → **两个都在** ✓：
  水下伤害 `×1.15`（`:241`）✓、水下开火损耗减免（`GunEventBus:442-449`，25% 判定）✓；
* `heavy_shot`「增加伤害，但降低射速与弹速」✓ → 伤害 helper ✓ + 同一处 rate 修正里**降低射速** ✓
  （`heavyShotModifier` 与 trigger_finger 相乘 ✓，方向相反 ✓ 与描述一致 ✓）；
* `collateral`「子弹穿透多个实体」✓ → `remainingPenetrations = 3 + 等级` / `2 + 等级` ✓；
* `puncturing`「暴击/穿甲↑、基础伤害↓」✓、`accelerator`「伤害与弹速↑、耐久损耗↑」✓、
  `hot_barrel`「进度条叠伤害与射速、大幅增加后坐与散布」✓、`corroded`「对自动机加伤、对非自动机中毒」✓
  —— 调用点均在位 ✓。

## 53.3 唯一"看起来不符"的地方，其实**0.5.5 也是**

`gun_rust`「枪械将频繁卡壳」✓ —— §35 已经查实 ✓：卡壳判定只走
`GunFireEvent extends PlayerEvent` ✓ ⇒ **怪物拿的带咒枪不会卡壳** ✗。
但这是 **0.5.5 的原设计** ✓（两棵树逐行相同 ✓），不是移植改的 ✓，
所以描述**不需要改** ✓（要改就是"给怪物也加卡壳"这种**新功能** ✓，需玩家拍板 ✓）。

## 53.4 边界

* **已核实**：15 个附魔的效果**都仍被读取** ✓、调用点与 0.5.5 一一对应 ✓、
  上面 8 条描述的具体数值/方向与代码一致 ✓；
* **未逐条核实**：剩下 7 条（banzai / elemental_pop / lightweight / quick_hands / reclaimed /
  shell_catcher / gun_rust 的数值细节 ✓）—— 它们的**调用点都在** ✓，但我没有逐个读公式 ✓。
  玩家若指某一条"感觉和描述不一致" ✓，点名即可 ✓，我会把那条的公式与文案一起核对 ✓。

# 54. 玩家点名 `puncturing`（神枪手）：描述说"降低基础伤害"，代码里**这一条从来没实现过**（已修文案）

玩家报：**神枪手附魔实际上不会降低伤害，但描述里写了** ✓ —— 玩家是对的 ✓，而且**0.5.5 就是这样** ✓。

## 54.1 实测（两棵树并排读）

```java
// 0.5.5 GunEnchantmentHelper:230 与 本移植 :235 —— 逐字相同
public static float getPuncturingDamageReduction(ItemStack weapon, LivingEntity target, float damage) {
   return damage;      // ← 原样返回，什么都没做
}
```

`return damage;` ✓ —— 所以"**but decreases base damage**"这条**在 0.5.5 里就是假的** ✗✓，
移植只是忠实照搬 ✓（**不是**移植改坏的 ✓）。

它描述的**另外两条都真的在** ✓：

| 描述里的承诺 | 实现 |
|---|---|
| Increases chance of critical hits ✓ | `getPuncturingChance` → `GunModifierHelper:293 chance += ...` ✓ |
| improves armor penetration ✓ | `getPuncturingArmorBypass` = `5.0F × 等级` ✓（4 处调用 ✓） |

**描述还漏了两条真实效果** ✗（0.5.5 与移植都如此 ✓）：
同一个 rate 修正里的 `1 + 0.06 × 等级` ✓（与 `trigger_finger` 的 `1 - 0.12 × 等级` 同一个乘数 ✓），
以及后坐力 `+0.1 × 等级` ✓。

## 54.2 修法：改**文案**，不动代码

按本项目一贯原则（**行为对齐 0.5.5** ✓），把假的那半句删掉 ✓：

* EN：`Increases chance of critical hits, improves armor penetration but decreases base damage`
  → `Increases chance of critical hits and improves armor penetration` ✓
* ZH：`增加暴击几率，提高穿甲但降低基础伤害` → `增加暴击几率，提高穿甲` ✓

两个文件**同步改** ✓（保持 §33 的键集对齐 ✓），`audit_lang_keys` 仍是 **1806/1806、缺 0 多 0** ✓；
`audit_lang_values` 复跑：**格式占位符 0 处不一致** ✓。

## 54.3 留给玩家的两个选择（都不做，等指示）

1. **让代码去实现那条描述** ✓（即真的降低基础伤害 ✓）—— 这是**玩法改动** ✗、
   偏离 0.5.5 ✓，要做请明确说 ✓（做法就是在 `getPuncturingDamageReduction` 里按等级返回 `damage * (1 - k×level)` ✓）；
2. **把漏掉的两条效果写进描述** ✓（如"并略微降低射速、增加后坐力" ✓）—— 也是文案改动 ✓，说一声即可 ✓。

**验收**：`gradlew build` ✓、`verify_installed_jar` **126/126** ✓、已用带守卫的安装脚本装好 ✓
（本版之前的 jar 备份为 `.bak-123758` ✓）。

## 54.4 追查版本史：玩家猜"这机制曾经存在、后来被删" —— 实测是**反过来**的

玩家说：神枪手的降伤害机制"**曾经可能存在过，后来被删除了**" ✓ —— 这个可以直接查证 ✓：
机器上有 **0.5.5 / 1.2.5 / 1.5 / 1.5.2** 四个版本 ✓，新增 `tools/trace_puncturing_versions.py` ✓
逐个反汇编那个方法 ✓ 并从**同一个 jar** 里读出它的描述文案 ✓：

| 版本 | `getPuncturingDamageReduction` 的实现 | 描述文案 |
|---|---|---|
| **0.5.5**（本移植基准 ✓） | `return damage;` ⇒ **空实现（2 条字节码）** ✗ | 已写"but decreases base damage" ✓ |
| **1.2.5** | **在计算（25 条字节码）** ✓ | 同样文案 ✓ |
| **1.5 / 1.5.2** | 同 1.2.5 ✓ | 同样文案 ✓ |

⇒ **机制不是被删除，而是 0.5.5 时还没实现、1.2.5 之后才补上** ✓✓ ——
也就是说 0.5.5 的描述属于"**提前写好**"✗（写在了实现前面 ✓）。

**1.5 的官方公式**（读参考移植源码 ✓）：

```java
public static float getPuncturingDamageReduction(ItemStack weapon, LivingEntity target, float damage) {
   int puncturingLevel = EnchantmentHelper.getItemEnchantmentLevel(ModEnchantments.PUNCTURING, weapon);
   if (puncturingLevel > 0) {
      if (target == null || target.getArmorValue() < 10) {      // 只对护甲 < 10 的目标生效
         float reductionPercent = 0.05f * puncturingLevel;      // 每级 -5%
         return damage * (1.0f - reductionPercent);
      }
   }
   return damage;
}
```

1.5 还多一个 `getPuncturingDamageReductionForTooltip` ✓ —— 他们特意让**提示框也显示降后的伤害** ✓。

**这就成了一个明确的选择题**（本轮**没有**擅自实现 ✓，因为那是玩法改动、偏离 0.5.5 基准 ✓）：

* **(A) 保持现状** ✓：行为 = 0.5.5（不降伤害）✓ + 文案已改对 ✓；
* **(B) 按 1.5 补上机制** ✓：把上面的公式搬进本移植 ✓（并按 1.5 一起补 tooltip 那一份 ✓），
  文案再改回"并降低基础伤害" ✓ —— 这属于**向更新版对齐**而非偏离游戏本体 ✓，玩家的原意多半是这个 ✓。

（玩家点头就做 (B) ✓；实现工作量很小 ✓，且 1.5 的公式就是现成的 ✓。）

## 54.5 更正 54.4：**1.2.5 / 1.5 / 1.5.2 都是 1.21.1 的移植版**，不是更新的原版（玩家指出 ✓）

玩家指出："1.5 版本实际上是 1.21.1 的移植版" ✓ —— **按元数据实测，玩家是对的** ✓，我又一次按文件名推断 ✗：

| 文件 | 读出来的真实身份 |
|---|---|
| `ScorchedGuns-0.5.5-1.20.1.jar` | 只有 `META-INF/mods.toml`（legacy Forge 格式 ✓）、**没有** `neoforge.mods.toml` ⇒ **1.20.1 原版** ✓ |
| `ScorchedGuns-1.2.5.jar` | `neoforge=[21.1.228,)`、`minecraft=[1.21.1,1.22)`、有 `neoforge.mods.toml` ⇒ **1.21.1 NeoForge 移植** ✗ |
| `ScorchedGuns-1.5.jar`（SG2-1.21） | 同上 ⇒ **1.21.1 移植** ✗ |
| `ScorchedGuns-1.5.2.jar` | 同上 ⇒ **1.21.1 移植** ✗ |

⇒ 54.4 的**事实**仍然成立 ✓（0.5.5 是空实现 ✓、这几个 1.21.1 版本实现了 ✓），
但**结论的措辞要改** ✗：不能再说"机制在更新的官方版本里被补上" ✗ ——
准确说法是"**1.21.1 的移植版（1.2.5 / 1.5 / 1.5.2）实现了它**" ✓。

**这对选择 (A)/(B) 的意义** ✓：

* 本项目的移植基准是 **0.5.5（1.20.1）** ✓ ⇒ 现状 (A) 是"忠实 0.5.5" ✓；
* 而 **(B) 现在是"向 1.21.1 参考移植对齐"** ✓ —— 那个参考移植正是本项目一路上参照的对象 ✓
  （§36 的女仆兼容、§42 的配方书排布等都参考过它 ✓），所以 (B) 并非"引入新玩法" ✗，
  而是"与同一目标版本的另一份移植保持一致" ✓。

**教训（又一次）**：**文件名不是证据** ✗ —— 版本号相同（1.5）的 jar 可能是**另一个 MC 版本的移植** ✓。
凡是判断"某个行为属于原版还是移植" ✓，都要**读 jar 里的元数据** ✓（这次一条 `neoforge.mods.toml` 的存在与否就定了 ✓）。

# 55. `scguns:supply_crate` 破坏不出弹药 —— **1.21 物品谓词改了写法，旧写法被静默忽略**（影响 28 张表）

玩家报"supply_crate 不能正常破坏出弹药" ✓。**复现且定位** ✓：

```
> loot spawn 0 99 0 mine 0 100 0            ← 先用原版 /loot 直接评估这张表（空手）
Dropped 1 [Supply Crate] from loot table scguns:blocks/supply_crate     ← 掉的是箱子本身 ✗
```

## 55.1 根因：1.20.5 把物品谓词里的附魔挪进了组件式谓词

0.5.5（1.20.1）的写法 ✓：

```json
"condition": "minecraft:match_tool",
"predicate": { "enchantments": [ { "enchantment": "minecraft:silk_touch", "levels": {"min": 1} } ] }
```

1.21.1 的写法 ✓（从原版 `data/minecraft/loot_table/blocks/stone.json` 里抄的 ✓）：

```json
"condition": "minecraft:match_tool",
"predicate": { "predicates": { "minecraft:enchantments": [ ... ] } }
```

**关键**：Mojang 的 codec **忽略未知字段** ✗ ⇒ 旧写法**不报错** ✓、
但解析成**空谓词** ✓ —— 而**空谓词匹配一切** ✓✓ ⇒ 那些"精准采集"分支**永远成立** ✓：

* `supply_crate`：永远掉**箱子本身** ✗ ⇒ 玩家说的"破坏不出弹药" ✓；
* **另外 27 张表**（矿石 + 20 种硝化玻璃）✓：矿石**空手就掉矿石方块** ✗（等于白送精准采集 ✓）、
  玻璃**空手也掉自己** ✗ —— 全是同一个根因 ✓✓。

实测对照（`/loot ... mine` ✓，同一张表两种工具 ✓）：

| 工具 | 修复前 | 修复后 |
|---|---|---|
| 空手 | `Dropped 1 [Supply Crate]` ✗ | `Copper Flare ×2 / Advanced Round ×4 / Microjet ×4` ✓ |
| 空手挖矿 | 掉矿石方块 ✗ | `Raw Anthralite` ✓ |
| 精准采集镐 | — | `Anthralite Ore` ✓ |

## 55.2 顺带修掉：一个用了 1.21 已删除条件类型的战利品修饰器

开机日志里一直有这条 ✓（**它不是新问题，之前没人查** ✗）：

```
WARN LootModifierManager: Could not decode GlobalLootModifier with json id
     scguns:shulker_core_from_shulker - error: Unknown registry key ... minecraft:random_chance_with_looting
```

`random_chance_with_looting` 在 1.21 已被移除 ✗ ⇒ 那条"潜影贝掉 shulker_core"（5% + 每级抢夺 +2%）
**从来没生效过** ✓。改成 1.21 的替代品 ✓（字段名从源码核实 ✓）：

```json
{ "condition": "minecraft:random_chance_with_enchanted_bonus",
  "unenchanted_chance": 0.05,
  "enchanted_chance": { "type": "minecraft:linear", "base": 0.05, "per_level_above_first": 0.02 },
  "enchantment": "minecraft:looting" }
```

`/reload` 后该警告消失 ✓（日志里只剩修复前那次启动的那条 ✓）。

## 55.3 改动与验收

* `tools/fix_loot_item_predicates.py` ✓（**28 张表**，逐表只改谓词那几行 ✓ —— `git diff` 实测 28 文件、+287/−229 ✓，
  没有整文件重排 ✓）；`shulker_core_from_shulker.json` 手工改 ✓；
* **实测**（dev 服务器 + `/loot ... mine`，见 55.1 的对照表 ✓）：箱子掉弹药 ✓、矿石按工具区分 ✓；
* `verify_installed_jar` 新增 **2 项**（包里**不得**再有旧谓词写法 ✓、**不得**再用已删除的条件类型 ✓）：
  修好前 **126/128（两项 FAIL ✓）**、新 jar **128/128** ✓；
* ⚠️ **安装脚本第一次拒绝了** ✓ —— 因为**我自己的 dev 服务器**还在跑 ✓（正是 §49 的守卫在起作用 ✓，
  不是玩家客户端 ✓）。停掉 dev 服务器后安装成功 ✓。

**未验证** ✗：20 种硝化玻璃的表只做了同一模式的静态修复 ✓，没有逐个开箱 ✓（模式与矿石完全一致 ✓）。

# 56. 战利品里的盔甲**没有附魔** —— 1.21 的"可附魔"改由原版物品标签决定，我们一个标签都没带

玩家报"战利品表内出现的盔甲没有附魔，武器可能也存在这个问题" ✓。**护甲这条成立 ✓，武器那条不成立 ✓**
（下面都有实测 ✓）。

## 56.1 根因

战利品表里用了 `minecraft:enchant_with_levels`（**10 处** ✓）与 `minecraft:enchant_randomly`（**26 处** ✓）。
1.21 的这个函数是 `EnchantmentHelper.enchantItem(randomsource, stack, levels, registryAccess, options)` ✓，
`options` 为空时从**与该物品兼容**的附魔里挑 ✓（`only_compatible` 默认 true ✓）。
而"兼容"在 1.21 = **物品在原版 `#minecraft:enchantable/*` 标签里** ✓。

* 0.5.5（1.20.1）用的是 `EnchantmentCategory`：**任何 `ArmorItem` 都算 `ARMOR`** ✓ ⇒ 模组护甲**能附魔** ✓；
* 移植**一个 `data/minecraft/tags/item/enchantable/*` 都没有** ✗（实测：`data/minecraft/tags/item/` 下
  只有 swords/axes/hoes/pickaxes/shovels/music_discs/… ✓，**没有 enchantable 目录** ✗）
  ⇒ 函数找不到任何兼容附魔 ⇒ **掉出来的是白板** ✓✓ —— 正是玩家看到的 ✓。

**武器那条不成立** ✓（实测）：移植带了 `data/minecraft/tags/item/swords.json` = `scguns:anthralite_sword` ✓，
而 1.21 的 `#minecraft:enchantable/sword` 就是 `#minecraft:swords` ✓ ⇒ 模组唯一的近战武器**本来就可附魔** ✓。

## 56.2 改动：补 8 个标签（生成器产出，便于物品变动后重跑）

`tools/gen_enchantable_tags.py` ✓ 从 `ModItems` 里按类名识别护甲 ✓、按后缀分槽位 ✓，写出：

| 标签 | 件数 |
|---|---|
| `enchantable/armor` | 37 ✓ |
| `enchantable/head_armor` | 12 ✓（头盔/面具/呼吸器 ✓） |
| `enchantable/chest_armor` | 9 ✓ |
| `enchantable/leg_armor` | 8 ✓ |
| `enchantable/foot_armor` | 8 ✓ |
| `enchantable/durability` / `equippable` / `vanishing` | 各 37 ✓（耐久/绑定诅咒/消失诅咒 ✓） |

全部 `"replace": false` ✓ ⇒ 与原版标签**合并**而不是覆盖 ✓。

> 注意**没有**给枪加这些标签 ✓ —— 枪在 0.5.5 里也不吃原版附魔 ✓（§30.2 实测 `/enchant … unbreaking` 被拒 ✓），
> 枪只走模组自己的附魔 ✓。这次改的**只是护甲** ✓，即"恢复 1.20.1 的护甲可附魔" ✓。

## 56.3 验收（运行期实证）

```
> loot spawn 0 99 0 loot scguns:raids/copper_boss
Dropped 4 items
Scrap Helmet has the following entity data: {components:
    {"minecraft:enchantments": {levels: {"minecraft:unbreaking": 3}}}, count: 1, id: "scguns:scrap_helmet"}
```

⇒ 修复后**掉出来的护甲带上了附魔** ✓✓（修复前同一张表掉的是白板 ✓）。

`verify_installed_jar` 新增 **8 项**（每个标签里的 `scguns:*` 条目数下限 ✓）：
上一个 jar **126/136** ✓（8 项新检查 + §55 的 2 项一起 FAIL ✓）、新 jar **136/136** ✓。

**顺带说明一个可见后果** ✗：护甲既然回到了原版可附魔集合 ✓，**附魔台**现在也会给模组护甲提供这些附魔 ✓
（这正是 0.5.5 的行为 ✓）。附魔台界面本身是纯客户端 ✓ ⇒ 需要玩家在游戏里确认一眼 ✓。

# 57. 枪械/配件的原版附魔 + 配件吃经验修补（玩家定规则：**只有配件自己带经验修补才修**）

玩家先问了两件事 ✓：**枪械现在能吃耐久/经验修补吗** ✓、**装在枪上的配件吃不到经验修补** ✓；
并对上一轮我的顾虑做了更正 ✓：**经验修补是宝藏附魔、附魔台拿不到** ✓（所以不存在"附魔台刷出经验修补"✓）、
**耐久可以** ✓。两条我都实测过 ✓：

* 原版标签实测：`enchantment/treasure` 含 mending ✓、`non_treasure` 不含 ✓、`in_enchanting_table` 不含 ✓；
* 1.20.1 的 `EnchantmentCategory.BREAKABLE.canEnchant` **只调 `Item.canBeDepleted()`** ✓（javap 实测 ✓，没有类别限制 ✓）
  ⇒ 当年**任何有耐久的物品**（枪 ✓、配件 ✓）都能附耐久/经验修补 ✓ ⇒ **移植把它弄丢了** ✗（与 §56 同一个根因 ✓）。

## 57.1 配件为什么吃不到经验修补（机制，非猜测）

原版修 XP 的位置是 `ExperienceOrb.repairPlayerItems` ✓：

```java
Optional<EnchantedItemInUse> optional = EnchantmentHelper.getRandomItemWith(
        EnchantmentEffectComponents.REPAIR_WITH_XP, player, ItemStack::isDamaged);   // ← 只找【背包/装备】
int i = EnchantmentHelper.modifyDurabilityToRepairFromXp(level, itemstack, (int)(value * itemstack.getXpRepairRatio()));
```

而配件存在**枪自己的标签里** ✓（`Attachments.<类型>` ✓，`Gun.getAttachment` 用 `NbtHelper.itemFromTag` 读回 ✓）
—— 它**根本不是一件背包物品** ✗ ⇒ 原版**结构上永远看不到它** ✓✓ —— 这就是那个痛点的真因 ✓。

## 57.2 改动

**(a) 恢复"有耐久的物品可附魔"** ✓：生成器现在还会收集**注册时写了 `durability(...)` 的物品** ✓
（枪 ✓ / 配件 ✓ / 工具模具 ✓，实测 **218 件** ✓），写进 `#minecraft:enchantable/durability` 与 `vanishing` ✓
（共 220 条 ✓）。这样配件**才可能带上经验修补** ✓，也是 (b) 的前提 ✓。

**(b) 新增 `AttachmentMendingHandler`** ✓：挂在 **`PlayerXpEvent.PickupXp`** 上 ✓
（该事件在 `ExperienceOrb.playerTouch` 顶部、**原版修理之前**发出 ✓），对**手持枪的配件**逐个检查 ✓：

* **只有配件自己带 `minecraft:mending` 才修** ✓ —— 玩家选的规则 3 ✓（枪上的经验修补**不**惠及配件 ✓）；
* 修理量用**原版同一个公式** ✓（`modifyDurabilityToRepairFromXp(xp * getXpRepairRatio())` ✓），
  减去耐久上限后写回枪的标签 ✓（`NbtHelper.tagFromItem` + `Attachments.<类型>` ✓）；
* **不扣经验球的经验** ✓：完全不碰原版流程 ⇒ 枪自己的经验修补照旧 ✓。
  （改成"共用一个经验池"需要接管经验球拾取 ✗，那是更大的行为改动 ✓ —— 玩家要就说 ✓。）

## 57.3 实测

```
> item replace … weapon.mainhand with scguns:unbreaking … (枪)
Applied enchantment Unbreaking I to Zombie's item        ← 修复前是 "cannot support that enchantment" ✗

> item replace … weapon.mainhand with scguns:long_scope … (配件)
Applied enchantment Mending to Zombie's item             ← 配件现在能带经验修补 ✓（规则 3 的前提 ✓）
Applied enchantment Unbreaking I to Zombie's item        ✓
```

`verify_installed_jar` 新增 **4 项**（durability 标签条数 ✓、枪在 ✓、配件在 ✓、处理器在 ✓）：
上一版 **128/140** ✓、新 jar **140/140** ✓。

**未验证** ✗：**真正"捡经验球 → 配件耐久被修"** 那一步 —— 需要真玩家捡球 ✓（专用服务器没有玩家 ✓，
我在这一轮里也没能构造出来 ✓）。请玩家验：给枪装上**带经验修补**的配件 ✓、把配件耐久打掉一些 ✓、
再捡几颗经验球 ✓ ⇒ 配件耐久应当回升 ✓（同时枪的耐久照旧由原版处理 ✓）。

# 58. **带附魔的配件一装上就消失** —— `ItemStack.CODEC` 没有注册表访问权，编码失败被静默吞掉（根因实测）

玩家报：**带附魔的配件安装到枪上后直接消失** ✓，并给了三条关键信息 ✓：
**① 两边都没了**（枪上没有、背包里也没回来 ✓ = 那个栈被销毁了 ✓）；
**② 只有带附魔的才会** ✓；**③ 放进去立即消失** ✓。

## 58.1 根因（临时探针实测，非推断）

`NbtHelper.tagFromItem` 是安装路径用的转换器 ✓：

```java
public static CompoundTag tagFromItem(ItemStack stack) {
   return (CompoundTag) ItemStack.CODEC.encodeStart(NbtOps.INSTANCE, stack)
           .result()                       // ← 编码失败时是 empty
           .filter(t -> t instanceof CompoundTag)
           .orElseGet(CompoundTag::new);   // ← 于是【静默】返回空标签
}
```

临时探针（`ServerStartedEvent` ✓，读完后已删除 ✓）直接把两种情况都编码了一遍 ✓：

```
[SCGUNS-PROBE] Long Scope enchanted=false  encodeOk=true   helperTagSize=2  roundTripEmpty=false
[SCGUNS-PROBE] Long Scope enchanted=true   encodeOk=false  helperTagSize=0  roundTripEmpty=true
     encodeError = DataResult.Error['Can't access registry ResourceKey[minecraft:root / minecraft:enchantment]']
```

⇒ **带附魔的栈编码直接失败** ✗，原因是 **`NbtOps.INSTANCE` 没有注册表访问权** ✗ ——
1.21 的附魔是按**注册表引用**编码的 ✓，没有 `RegistryOps` 就拿不到 ✓。
⇒ `tagFromItem` 把失败**静默**变成 `{}` ✗ ⇒ `AttachmentContainer.slotsChanged` 把 `Attachments.<类型>` 写成空标签 ✗
⇒ 读回来是空栈 ⇒ **枪上没有、背包里也没有** ✓✓ —— 三条症状一次全解释 ✓。

**这不是"带附魔才有的新 bug"** ✓：这段代码用 **`NbtOps` 而非 `RegistryOps`** ✗ 从一开始就是错的 ✗；
只是 §57 之前配件**不可能**带附魔 ✓，所以它从来没有被触发过 ✓（本质是**潜伏已久的静默数据丢失** ✓）。

## 58.2 修法（下一步，尚未实现）

1. **转换器要带注册表** ✓：`tagFromItem` / `itemFromTag` 改成用
   `RegistryOps.create(NbtOps.INSTANCE, provider)` ✓（编码与解码**都需要** ✓ —— 解码带附魔的配件同理会失败 ✗）；
2. **provider 从哪来** ✓：这两个 helper 的调用点很多（`Gun.getAttachment` ✓、方块实体 ✓、菜单 ✓、服务端包处理 ✓），
   短期用一个**静态持有者**（服务端在 `ServerStartedEvent` 时写入 ✓、客户端在登录/进世界时写入 ✓）并在 helper 内部取用 ✓，
   同时保留旧签名（未初始化时退回 `NbtOps` ✓）；长期应把 provider 参数显式传到调用点 ✓；
3. **绝不能再静默** ✗：编码失败时必须**打错误日志**（现在是一声不响地丢东西 ✗），
   并且**不覆盖**已有的 `Attachments` 标签 ✓（失败时保持原样，宁可不动也不要销毁 ✓）。

**验收计划**：修好后用同一个探针复测（`enchanted=true` 时 `encodeOk=true`、`roundTripEmpty=false` ✓），
再用 RCON 走一遍"把带附魔的配件装进枪"的往返 ✓（若需要玩家端操作 ✓ 则给出步骤 ✓），
并加门禁检查（helper 里必须出现 `RegistryOps` ✓、且不得再有 `.orElseGet(CompoundTag::new)` 这种静默兜底 ✓）。

## 58.3 已按 58.2 实现并实测（玩家："直接修"）

| 改动 | 内容 |
|---|---|
| `util/NbtHelper` | 新增 **`volatile HolderLookup.Provider registryAccess`** ✓ + `setRegistryAccess/hasRegistryAccess` ✓ + `ops()` ✓：有 provider 时用 **`RegistryOps.create(NbtOps.INSTANCE, provider)`** ✓，没有则退回 `NbtOps`（与旧行为一致 ✓）；`itemFromTag` 解码失败会 **ERROR 日志** ✓；`tagFromItem` 编码失败同样 ERROR 并注明"调用方不得用空标签覆盖既有数据" ✓ |
| `event/RegistryAccessListener`（新） | `LevelEvent.Load` ✓（客户端/服务端都会触发 ✓，客户端的 level 带着连接的注册表 ✓）+ `ServerStartedEvent` ✓ ⇒ 覆盖单人/专用服务器/客户端连服三种情形 ✓；**故意不在卸载时清空** ✓（注册表在本会话内是静态的 ✓） |
| `client/screen/AttachmentContainer.slotsChanged` | 安装路径改为：**某个非空配件编码失败就整块放弃** ✓（保持枪上的 `Attachments` 原样 ✓ + 日志 ✓），不再写入空标签把配件抹掉 ✓ |

**复测（同一个探针，读完已删除 ✓）**：

```
修复前  Long Scope enchanted=true  helperTagSize=0  roundTripEmpty=TRUE   ← 配件被销毁 ✗
修复后  Long Scope enchanted=true  providerSet=TRUE  helperTagSize=3  roundTripEmpty=false  roundTripEnchanted=TRUE ✓✓
```

⇒ **带附魔的配件现在能完整往返** ✓，且 `providerSet=true` 说明**监听器确实在服务端把注册表访问权写进去了** ✓
（不是探针自己塞的 ✓）。打包核对 ✓：探针不在 jar 里 ✓、`RegistryAccessListener` 在 ✓、
`NbtHelper.class` 里出现 `RegistryOps` ✓；`verify_installed_jar` **140/140** ✓、已安装 ✓
（上一版备份 `.bak-141412` ✓）。

> 备注：这条修的是**通用隐患**（`NbtHelper` 的编解码）✓ —— 凡是用它做物品↔标签转换的地方（枪 ✓、
> 配件 ✓、方块实体 ✓、服务端包 ✓）此前都在**没有注册表**的情况下工作 ✗，
> 只是"没附魔/没引用注册表的组件"才碰巧成功 ✓。现在这些路径都拿到注册表了 ✓。

# 59. 装带附魔的配件 → 玩家**掉线**（`container_set_content` 编码失败）—— §58 的修法把注册表访问权交给了错误的一方（实测根因）

## 59.1 现象（玩家原话 + 日志现场）

玩家报：`Internal Exception: io.netty.handler.codec.EncoderException: Failed to encode packet
'clientbound/minecraft:container_set_content'`。

日志现场（玩家实例 `logs/latest.log` 第 2026–2103 行，14:17:27）：

```
[14:17:27.643] [Server thread/ERROR] [scguns-nbt/]: Could not encode 0 minecraft:air (with registry access); …
[14:17:27.645] [Netty Server IO #2/ERROR] [net.minecraft.network.Connection/]: Exception caught in connection
io.netty.handler.codec.EncoderException: Failed to encode packet 'clientbound/minecraft:container_set_content'
	at …IdDispatchCodec.encode(IdDispatchCodec.java:55)
	at …ClientboundContainerSetContentPacket.write(ClientboundContainerSetContentPacket.java:41)
Caused by: java.lang.IllegalArgumentException: Can't find id for
   'Reference{ResourceKey[minecraft:enchantment / minecraft:mending]=Enchantment 经验修补}' in map net.minecraft.core.Registry$1@…
	at …core.IdMap.getIdOrThrow(IdMap.java:27)
	at …network.codec.ByteBufCodecs$25.encode(ByteBufCodecs.java:479)
	at …core.component.DataComponentPatch$1.encodeComponent(DataComponentPatch.java:127)
	at …world.item.ItemStack$1.encode(ItemStack.java:151)
[14:17:27.718] [Server thread/INFO] [minecraft/MinecraftServer/]: Stopping server
[14:17:28.027] [Render thread/WARN] [ClientCommonPacketListenerImpl/]: Client disconnected with reason: Internal Exception: …
```

同一个日志里既有 `Server thread` 也有 `Render thread` ✓ ⇒ 玩家当时在**单人**（集成服）✓。

## 59.2 根因（为什么 `minecraft:mending` 找不到 id）

`IdMap.getIdOrThrow` 查的是**网络 id 表**，它只认识**用来发包的那个注册表实例**里的对象 ✓。抛错说明物品栈里那个 `minecraft:mending` 的
holder **不属于发包方那份附魔注册表实例** ✓。

单人下客户端与集成服在同一个 JVM ✓，但**附魔注册表是两份实例**（客户端那份是从登录包重建出来的）✓（**推定**：错误信息只说明"holder 不在该
实例的 id 表里" ✓，结合代码，能造成这一点的只有客户端那一份 ✓）。

§58 我写的是「**任何** `LevelEvent.Load` 都 `setRegistryAccess(level.registryAccess())`」✗ ⇒ 单人的加载顺序是"服务端 level → 客户端
level" ✓ ⇒ **最后写入的成了客户端那份** ✗ ⇒ 服务端在服务端线程上用 `NbtHelper.itemFromTag` 解码物品时，拿到的是**客户端注册表的 holder** ✗
⇒ 这个 holder 被放进枪的 NBT（`Attachments.<type>` ✓）⇒ 服务端把容器内容发给客户端时
`IdMap.getIdOrThrow` 失败 ✗ ⇒ **掉线** ✓。

⇒ 与"配件带附魔"本身无关 ✓：是**我把注册表访问权交给了错误的一方** ✗ —— 上一轮的修法引入了更严重的回归 ✓（玩家看到的是掉线，不是丢物品 ✓）。

## 59.3 修法（按"谁在场"决定归属）

`RegistryAccessListener` 三条规则（`src/main/java/top/ribs/scguns/event/RegistryAccessListener.java`）：

1. `ServerLevel` 加载 / `ServerStartedEvent` ⇒ `serverOwnsRegistryAccess = true` 且**无条件**写服务端注册表 ✓ —— 存储与发包的一方永远赢 ✓；
2. 非服务端 level（客户端）加载 ⇒ **只有**在 `!serverOwnsRegistryAccess` 时才写自己那份 ✓ —— 这正是"专用服 + 外部客户端"：那个 JVM 里没有服务端，客户端那份就是唯一的一份 ✓；
3. `ServerStoppedEvent` ⇒ `serverOwnsRegistryAccess = false` ✓（此事件触发时存档已写完 ✓）—— 同一个 JVM 里"先单人、后连专用服"时，客户端会刷新成自己那份 ✓，不会留着已死服务端的 holder ✗→✓。

`grep` 实测：`NbtHelper.setRegistryAccess` 的调用点**只有 3 处** ✓，全在上面这个类里 ✓。

## 59.4 实测（无头端到端，走的正是出错的那条编解码路径）

枪架方块实体（`GunShelfBlockEntity`）存展示物品**正好**走 `NbtHelper.tagFromItem`/`itemFromTag` ✓（`grep` 实测 ✓），直接拿它做往返：

```
setblock 0 100 0 scguns:gun_shelf
data merge block 0 100 0 {DisplayedItem:{id:"scguns:long_scope",count:1,
     components:{"minecraft:enchantments":{levels:{"minecraft:mending":1}}}}}
  → Modified block data of 0, 100, 0
data get block 0 100 0 DisplayedItem
  → {components: {"minecraft:enchantments": {levels: {"minecraft:mending": 1}}}, count: 1, id: "scguns:long_scope"}
save-all → （干净退出，区块落盘并卸载）→ 重新 runServer
data get block 0 100 0
  → {x:0,y:100,z:0,id:"scguns:gun_shelf",DisplayedItem:{components:{"minecraft:enchantments":
     {levels:{"minecraft:mending":1}}},count:1,id:"scguns:long_scope"}}
```

⇒ **存盘 → 区块卸载 → 重新加载**之后附魔仍在 ✓（`load` 用服务端 provider 解码 ✓、`saveAdditional` 再编码 ✓）。
对照组是 §58 的探针实测：**没有** provider 时 `roundTripEmpty=true`（附魔全丢，变成 `{}`）✓。

> 命令行备注：Windows PowerShell 5.1 会把**传给原生 exe 的参数里的双引号吃掉** ✗，带 `"minecraft:mending"` 的 SNBT 没法内联传参 ✓ ⇒
> `tools/rcon_cmd.py` 新增 `--file <路径>` ✓（从文件逐行读命令，绕过 shell ✓）。

打包与门禁：`gradlew build` ✓、21 个审计全过 ✓、`verify_installed_jar` **140/140** ✓、已安装到玩家实例 ✓（上一版备份
`.bak-142126`、`.bak-142853` ✓ —— **注意**：`142126` 那次装的还是"只过滤客户端 level"的中间版本 ✗，
与本节代码一致的最终版是 `142853` ✓）；本次服务端 `run/logs/latest.log` 过滤第三方噪声后 **0 条 ERROR/FATAL** ✓。

## 59.5 顺手修掉的日志噪声（§58 自己引入的）

`tagFromItem(ItemStack.EMPTY)` 之前会打 ERROR ✗ —— 但空栈在 `ItemStack.CODEC` 里**本来就不可编码**（它拒绝
`minecraft:air` 和 `[1;99]` 之外的 count ✓），这是正常输入 ✓。现在空栈直接返回空 tag 且**不记日志** ✓；非空栈编码失败仍然 ERROR ✓
（这条日志本身没丢 ✓：`AttachmentContainer` 的"编码失败就别覆盖旧数据"守卫还在 ✓）。

## 59.6 边界（未验证）

- **真机客户端链路我无法无头复现** ✗：触发条件就是"客户端那份注册表覆盖了服务端那份" ✗ ⇒ **请再进一次游戏复测**：
  「带附魔的配件 → 装到枪上」应**不再掉线** ✓。这条是本次修复的最终验收 ✓。
- 「单人下客户端与服务端是两份附魔注册表实例」是**推定** ✓（依据见 59.2），没有直接打印两个实例来对照 ✗。
- 规则 2（专用服 + 外部客户端各用自己那份）**没实测过外部客户端** ✗，只做了源码级核对 ✓。
- 枪架往返只覆盖 `NbtHelper` 的编解码 ✓，不覆盖 `AttachmentContainer` 的菜单逻辑 ✓。

# 60. 配件开火**不掉耐久** —— 0.5.5 打在了"副本"上（源码对比 + 探针实测），已修

## 60.1 玩家报告

"配件在枪械开火时没有正常消耗耐久"。

## 60.2 根因（实测）

`GunEventBus.damageAttachments`（0.5.5 原文，我们此前逐字移植 ✓）：

```java
ItemStack scopeStack = Gun.getAttachment(IAttachment.Type.SCOPE, stack);
…
scopeStack.hurtAndBreak(1, player, null);
```

而 `Gun.getAttachment` 是**从枪的 tag 里解码出一个新栈** ✓（0.5.5：`ItemStack.of(attachment.getCompound(type.getTagKey()))` ✓；
我们 1.21.1：`NbtHelper.itemFromTag(attachment.getCompound(type.getTagKey()))` ✓）⇒ `hurtAndBreak` 打在**副本**上 ✗，副本用完即丢 ✗
⇒ 枪 NBT 里的配件**永远是 0 耐久消耗** ✓。

连带后果 ✓：那个"到 `maxDamage-1` 就 `removeAttachment` + 播放 `ITEM_BREAK`"的分支**永远进不去** ✗（`currentDamage` 恒为 0 ✓）
⇒ 配件既不磨损、也不会断掉 ✓ —— 即 0.5.5 里这段是**死代码** ✓。

证据（`grep` 实测）：0.5.5 全树里写 `Attachments` 的地方**只有两处** ✓ —— `AttachmentContainer`（安装界面 ✓）与
`Gun.Modules.Attachments.serializeNBT`（那是枪数据，不是物品 ✓）⇒ **没有任何写回路径** ✓。
旁证 ✓：参考 1.21.1 移植版已经修了同一处 ✓ —— `GunEventBus.java` 第 507–526 行新增
`Gun.setAttachment(gunStack, type, attachmentStack, player.registryAccess())` ✓ 并在磨损分支调用 ✓（它同时把 `==` 放宽为 `>=` ✓）。

⇒ 这属于"**0.5.5 本身就坏了**、上游已经修过"的情形 ✓（§48 那条教训的反面：坏掉的功能确实是 bug，但要先证明原版也坏 ✗→✓ 后才动手 ✓）。

## 60.3 改动

1. `Gun.setAttachment(ItemStack gun, IAttachment.Type type, ItemStack attachment, HolderLookup.Provider provider)` ✓
   - tag 走 `NbtHelper.getOrCreateTag(gun)` ✓ —— 必须是**独属于这个栈**的 tag ✓，因为 `ItemStack.matches` 是按值比较组件 ✓，
     直接改 live tag 客户端看不见 ✗（NbtHelper 类注释里那条规则 ✓）；
   - 编码走 `NbtHelper.tagFromItem(attachment, provider)` ✓ —— 显式传 `player.registryAccess()` ✓：tag 里存的是**引用** ✓，
     谁解码谁解析 ✓，两侧都正确 ✓，也少依赖 §59 那个静态 provider ✓；
   - **编码失败就不写** ✓（保留原配件 ✓，§58/§59 的守卫 ✓）。
2. `GunEventBus.damageAttachments` 改为按类型调用 `damageAttachment(...)` ✓（结构同参考版 ✓），保留 0.5.5 的 `ITEM_BREAK` 音效 ✓；
   `hurtAndBreak` 只在**不会跨过 maxDamage** 时调用 ✓（"断掉"由我们播声 + 摘除 ✓，不让 `hurtAndBreak` 自己决定销毁 ✓）；
   摘除用 `type.getTagKey()` ✓（0.5.5 是硬编码 `"Scope"`/`"Under_Barrel"` ✓）。
3. `Gun.removeAttachment` 改用 `NbtHelper.getTagForWrite` ✓ —— 0.5.5 直接改 live tag ✗ ⇒ 摘除不一定被同步 ✗
   （"配件要丢掉再捡起来才消失"那一类 bug ✓）。**摘除与磨损必须在同一版里修** ✓，否则修好磨损会换来一个"断了但看不见断"的新问题 ✗。
4. `AttachmentMendingHandler` 的写回改为复用 `Gun.setAttachment` ✓（顺带获得同一个编码失败守卫 ✓）。
5. `NbtHelper` 新增**显式注册表访问权**重载 ✓：`tagFromItem(ItemStack, HolderLookup.Provider)` /
   `itemFromTag(CompoundTag, HolderLookup.Provider)` ✓（原无参版本保留 ✓，语义不变 ✓）。

## 60.4 实测（临时探针 + FakePlayer，已删除）

开火触发需要玩家 ✗，所以用 `FakePlayerFactory.getMinecraft(level)` 直接驱动
`GunEventBus.damageAttachments` ✓；每次读回都重新执行 `Gun.getAttachment`（**从枪的 NBT 解码** ✓）—— 能读回就等于真的写进去了 ✓：

```
PROBE gun=scguns:flintlock_pistol instabuild=false
PROBE candidate scguns:long_scope maxDamage=1600 damageable=true
PROBE installed scguns:long_scope as Scope -> equipped=true damage=0
PROBE after shot 1 damage=1 equipped=true
PROBE after shot 2 damage=2 equipped=true
PROBE after shot 3 damage=3 equipped=true
PROBE before break shot damage=1599 maxDamage=1600
PROBE after break shot equipped=false attachment=0 minecraft:air
```

⇒ 每发 **-1** ✓、耐久**持久化** ✓、到 `maxDamage-1` 后再挨一发就**断掉并摘下** ✓。
（同批测得候选配件耐久 ✓：`long_scope` 1600 ✓ / `extended_barrel` 700 ✓ / `wooden_stock` 1550 ✓ /
`extended_mag` 1700 ✓ / `iron_bayonet` 256 ✓ —— 也就是说长瞄具要约 **1600 发**才会断 ✓，掉耐久很慢是设计如此 ✓。）

门禁：`build` ✓、21 个审计全过 ✓、`verify_installed_jar` **145/145** ✓（新增五项：`Gun.setAttachment` 存在 ✓、
磨损路径调用它 ✓、按 `getTagKey` 摘除 ✓、编解码有显式注册表重载 ✓、写回用 `getOrCreateTag`（可同步）✓）、
探针类**不在 jar 里**（实测 0 个 `TempAttachment*` ✓）、已安装 ✓（备份 `.bak-143716` ✓）。

## 60.5 边界（未验证）

- **真机开火链路没实测** ✗（`ServerPlayHandler.handleWeaponDamage` → 服务端 ✓）：探针直接调的正是同一个方法 ✓，
  但没走"扣扳机 → 客户端发包 → 服务端开火"那条路 ✓。**请实弹打几百发看配件耐久是否下降** ✓（长瞄具 1600 点 ≈ 1600 发 ✓）。
- **近战路径**（`MeleeAttackHandler.damageGunAndAttachments`，枪托砸人 ✓）同样受益 ✓，未实测 ✗。
- **客户端显示同步**未验证 ✗：写入特意走 `getOrCreateTag` ✓ 就是为了能被 `ItemStack.matches` 看到 ✓，
  但"枪拿在手上时配件耐久是否实时刷新"仍需真机 ✓。
- `grep` 只找到这一处配件磨损代码 ✓；**不能排除** 0.5.5 还有别的途径让配件掉耐久 ✗（本轮未找到 ✓）。

# 61. "经验修补不修枪/配件" —— 实测矩阵：三条路径是好的 ✓、sculk 枪那条**真的坏了**（已修 ✓）、`/xp add` 那条是原版行为 ✓

## 61.1 玩家报告

"在附魔经验修补后，拾取经验并不能正常修补枪械和配件"。

## 61.2 实测矩阵（FakePlayer + 真 `ExperienceOrb`，走完整 `playerTouch → PickupXp` 链路）

| | 场景 | 结果 |
|---|---|---|
| A | 普通枪（`flintlock_pistol`）**自身有 Mending** + 经验球 | 100 → **80** ✓（走**原版** `ExperienceOrb.repairPlayerItems` ✓）|
| B | 枪无 Mending、**配件自身有 Mending** + 经验球 | 200 → **180** ✓（走 `AttachmentMendingHandler` ✓，正好等于原版公式 `modifyDurabilityToRepairFromXp(10 × ratio 1.0)` = 20 ✓）|
| C | **sculk 枪**（`scguns:sculk_resonator`，无附魔，0.5.5 自带 XP 修复）+ 经验球 | 修前 100 → **100** ✗ ⇒ **真 bug** ✓；修复后 100 → **90** ✓（球值 10 → **0** ✓，即确实扣掉 10 点经验 ✓）|
| D | 创造模式 + 经验球 | 100 → **80** ✓（创造**不**阻止原版修补 ✓）|
| E | `/xp add` 式（直接 `giveExperiencePoints`，**没有球**） | 100 → **100** ✗ = **原版行为** ✓（原版 Mending 只在**经验球被拾取**时触发 ✓）|

⇒ 也就是说：**A/B/D 本来就是好的** ✓，"枪+配件都不修"的现场只可能来自 C（枪是 sculk 系 ✓）、E（经验不是用球给的 ✓），
或者**测试用的 jar/步骤不对** ✓（比如 §60 之前配件根本不掉耐久、或 §59 之前带附魔配件装不上去 ✓）。

## 61.3 根因（C）

0.5.5 的 `event/GunXpHandler.java` 声明的是 `@EventBusSubscriber(modid = "scguns", value = {Dist.CLIENT})` ✗ ——
参考 1.21.1 移植版**也是** `value = Dist.CLIENT` ✓ ⇒ 这是**上游一直存在的缺陷** ✓。后果 ✓：

- 这个类只在**客户端**执行 ✗ ⇒ 它改的是客户端那份枪的副本 ✗（下一次同步就被覆盖 ✓）；
- 它改的 `orb.value` 在客户端毫无意义 ✗（经验值是服务端数据 ✓）。

⇒ sculk 枪的"拾球修枪"从来没真正生效过 ✓（实测 C ✓）。同一个类里那段配件修复循环（0.5.5 第 43–56 行 ✓）
也是同一个原因失效 ✓ —— 这正是玩家此前描述的"原先就有的痛点" ✓，那段现在由服务端的 `AttachmentMendingHandler` 负责 ✓（实测 B ✓）。

## 61.4 改动（`src/main/java/top/ribs/scguns/event/GunXpHandler.java`）

1. 去掉 `value = {Dist.CLIENT}` ✗ ⇒ **两侧注册** ✓，并在方法开头 `if (player.level().isClientSide) return;` ✓
   ⇒ 修改发生在**物品所属的那一侧** ✓（单人里集成服就是服务端 ✓，所以单人同样生效 ✓；这一点很关键：不能用
   `Dist.DEDICATED_SERVER` ✗，那会把单人排除掉 ✓）。
2. 删掉那段**失效的**配件循环 ✗（改由 `AttachmentMendingHandler` 负责 ✓ —— 那里有配件必需的写回 ✓，
   以及玩家选的"配件需自带 Mending"规则 ✓）。
3. 保留 0.5.5 的数值与语义 ✓：`repairAmount = min((int)(xp × 2 × 0.5), damage)` ✓、扣掉的经验写回 `orb.value` ✓、
   **只对 sculk 系枪生效** ✓（普通枪交给原版 Mending ✓）。

> 记录但不擅自改的平衡项 ✓：0.5.5 里 sculk 枪按"1 点经验 = 1 点耐久"结算 ✓，而配件与**原版**是"1 点经验 = 2 点耐久" ✓
> （0.5.5 配件那段写的是 `remainingXp -= repairAmount / 2` ✓）。数值保持 0.5.5 原样 ✓。

## 61.5 门禁

`build` ✓、21 个审计全过 ✓、`verify_installed_jar` **147/147** ✓（新增两项：`GunXpHandler` 不再引用 `Dist` ✓、
改为按 `isClientSide` 守卫 ✓）、探针类不在 jar 里 ✓、已安装 ✓（备份 `.bak-145847` ✓）。

## 61.6 边界（未验证 / 待玩家定）

- **真机（真人）拾球**未实测 ✗：探针走的是同一条 `ExperienceOrb.playerTouch → PickupXp` ✓，但拾取者是 FakePlayer ✓。
- **`/xp add` 不会修**（E ✓）是**原版行为** ✓（原版 Mending 只响应经验球 ✓）。要不要让本模组的枪/配件在"直接加经验"
  时也修 —— 这是**偏离原版**的改动 ✗，**未做** ✓，等玩家表态 ✓。
- **配件只认主手/副手那把手上的枪** ✓（0.5.5 也只认主手 ✓）：枪放在背包但没拿在手上时不会修 ✓（是否扩到整个背包未定 ✓）。
- 配件的 Mending 必须**在配件自己身上** ✓（玩家早先选的规则 3 ✓）；只给枪附 Mending 不会修配件 ✓。
- 客户端显示同步（耐久与经验条刷新）仍未在真机验证 ✗。

# 62. "经验修补不生效"第二轮排查：**141 把枪逐把实测全过** —— 缺的是玩家侧现场数据

## 62.1 玩家补充信息

- 用的是 **iron 蓝图（Federal Blueprint）**出的枪 ✓（该蓝图对应的枪共 18 把：`brawler` `crusader` `defender_pistol`
  `combat_shotgun` `iron_spear` `iron_javeline` `gyrojet_pistol` `greaser_smg` `m3_marksman` `m3_carabine`
  `mk43_rifle` `rocket_rifle` `pulsar` `trenchur` `triquetra` `ultra_knight_hawk` `venturi` `auvtomag` ✓）；
- **枪和配件都附了经验修补** ✓，但"拾取经验不生效" ✗；
- 玩家决定：`/xp add` 这类**没有经验球**的加经验**保持原版不修** ✓⇒ 本轮**不动** ✓；
- 玩家实例配置已核对 ✓：`config/scguns-common.toml` 中 `enableGunDamage = true` ✓、`enableAttachmentDamage = true` ✓
  （文件 mtime 2026-09-23 ✓）⇒ 配置不是原因 ✓。

## 62.2 逐把枪实测（临时探针，已删除；FakePlayer + 真经验球）

对**每一个注册的 `GunItem`** 依次做三件事 ✓：① `GunEventBus.damageGun`（开火磨损 ✓）；
② 附 Mending 后拾球（原版修补 ✓）；③ 装一个带 Mending 的 `long_scope` 后拾球（本模组修补 ✓）。

```
SUMMARY guns=141 wear=141 mend=141 attachmentMend=141/141
GUN scguns:mk43_rifle    max=800  wear 100->101  mend 101->81  attachment 100->80
GUN scguns:crusader      max=256  wear 100->101  mend 101->81  attachment 100->80
GUN scguns:ultra_knight_hawk max=21 wear 19->20  mend 20->0    attachment 100->80
GUN scguns:sculk_resonator max=1100 wear 100->101 mend 101->91  attachment 100->80   ← 走自己的经验修复，设计如此
```

⇒ **141 把全部通过** ✓✓✓：开火磨损 ✓、原版 Mending 修枪 ✓、配件 Mending 修配件 ✓、sculk 自修 ✓，在开发环境里逐把成立 ✓。
⇒ 玩家看到的"不生效"**不可能**由这四条路径本身解释 ✗。

## 62.3 时间线核对（玩家实例日志 + jar 时间戳）

- 玩家那次会话：**14:40:10 → 14:43:27** ✓（`logs/latest.log` ✓）；
- 当时实例里的 jar 是 **14:37:16** 安装的那版 ✓ ⇒ 已含 §59（注册表访问权 ✓）、§60（配件磨损 + 写回 ✓）、
  以及 §57 的配件修补 handler ✓；
- **14:58:18** 安装的才是 §61（sculk 修复 ✓）—— 他那把不是 sculk 枪 ✓，所以 §61 与本例无关 ✓。

## 62.4 下一步需要玩家侧现场数据（我无法无头复现 ✗）

请拿枪在手、**先开几枪把耐久打下去**，然后执行：

```
/data get entity @s SelectedItem
```

逐项确认 ✓：
- `components."minecraft:enchantments".levels` 里有没有 `"minecraft:mending"` ✓；
- `damage` 是不是 **> 0** ✓（若为 0 ⇒ 没有东西需要修 ✓，不是修补失效 ✓ —— 这是目前最可能的一种 ✓）；
- `components."minecraft:custom_data".Attachments.Scope.components...` 里的 `damage` 是不是 **> 0** ✓。

## 62.5 边界（未验证）

- **真人拾球链路**仍未实测 ✗（探针用 FakePlayer ✓，但走的是同一条 `ExperienceOrb.playerTouch → PickupXp` ✓）。
- **客户端耐久显示是否实时刷新**未验证 ✗ —— 如果服务端修了而界面没动 ✓，看起来同样像"不生效" ✓。
- 未排查玩家整合包内其它模组是否改写了 Mending 行为 ✗（该实例还有 IE / Create / Mekanism / 高级 AE / TLM 等 ✓）。
- 配件的 Mending 必须在**配件自己身上** ✓（规则 3 ✓）；`/xp add` 不修是**原版行为** ✓（玩家已确认保持 ✓）。

# 63. 换弹后**再也开不了镜** —— 卡住的 `InCriticalReloadPhase` / `ReloadState`（读码 + 探针实测，与 0.5.5 同源）

## 63.1 玩家报告

"换弹后会一直取消开镜状态，导致不能正常瞄准"。

## 63.2 根因：客户端有四个"一票否决"，而且它自己解不开

`client/handler/AimingHandler.java`：

- `isAiming()` 第 216 行：`ModSyncedDataKeys.RELOADING` 为 true ⇒ 返回 false ✓；
- `isAiming()` 第 233 行：物品 NBT `scguns:ReloadState` **非空且不是 `"NONE"`** ⇒ 返回 false ✓；
- `onClientTick()` 第 131 行：`InCriticalReloadPhase` 为 true 且换弹类型非 MANUAL ⇒ **每 tick 把 aiming 强制置 false** ✓（这就是"一直取消"的观感来源 ✓）；
- 而 `onClientTick()` 第 108 行：清理逻辑**只在** `!isReloading && !inCriticalPhase` 时执行 ✓ ⇒ 一旦卡住，它永远清理不了自己 ✓（**自锁** ✓）。

两条把状态留下的路径（`common/ReloadTracker.java`）：

1. **换弹结束分支**（弹匣满 / 没子弹，第 436–444 行）：清了 `IsReloading` ✓、写下 `ReloadState="STOPPING"` ✓，却**没有**清 `InCriticalReloadPhase` ✗；
2. **else 分支**（当前没在换弹，第 447–453 行）：只清 `IsReloading` ✗，完全不管 phase ✗。

⇒ 只要换弹**不是**经由 `C2SMessageGunLoaded` 结束的（那条路会清 phase ✓，见其第 51/67 行 ✓）—— 例如动画没走到装填点、被打断、切枪、
弹匣因其它原因变满 —— `InCriticalReloadPhase` 就**永久**留下 ✓ ⇒ 客户端每 tick 取消开镜 ✓ ⇒ 玩家再也开不了镜 ✓✓。

**`grep` 对比 0.5.5**：`ReloadTracker` 这两处与 0.5.5 **逐字相同** ✓（含第 442 行 `STOPPING` 那段 ✓）⇒ 属**上游一直存在的缺陷** ✓，
不是本次移植引入的 ✓。

## 63.3 修法（三处，全部在服务端 = 权威侧）

1. `ReloadTracker` 换弹结束分支：补 `tag.remove("InCriticalReloadPhase")` ✓。
2. `ReloadTracker` else 分支：**无条件**清 `InCriticalReloadPhase` ✓。依据：**没有任何代码路径会给 MANUAL 枪设这个标记** ✓
   （`C2SMessageReload` 第 60 行 ✓ 与 `ReloadHandler` 第 284 行 ✓ 都带 `!= MANUAL` 守卫 ✓）⇒ 没换弹时它必然是残留 ✓。
   这一条同时**自愈**已经写进存档的坏状态 ✓。
3. 新增**陈旧停止态看门狗** ✓：`scguns:ReloadState` 非 NONE ✓ 且 `IsPlayingReloadStop`/`ShouldStopAfterLoop` 仍在 ✓、
   同时没有任何换弹在跑 ✓ ⇒ 连续 **100 tick（5 秒）** 后清掉 `ReloadState`/`IsPlayingReloadStop`/`ShouldStopAfterLoop`/
   `StopAfterLoopTime`/`IsReloading`/`InCriticalReloadPhase` ✓，并打一条 **WARN** ✓（便于日后定位剩余源头 ✓）。
   5 秒远大于停止动画（约 1 秒 ✓）⇒ 不会误杀正常动画 ✓。

> 为什么三处都必须在**服务端**：客户端读的 `RELOADING` 是服务端同步过来的 ✓，物品 NBT 也以服务端为准 ✓
> ⇒ 只有服务端清掉才会同步到客户端 ✓（§59 的教训：客户端自己的修改会被同步覆盖 ✓）。

## 63.4 实测（临时探针 + 真 `PlayerTickEvent.Pre`，驱动模组自己的 `ReloadTracker.onPlayerTick`；探针已删除）

```
mk43_rifle      stuck-before: critical=true  isReloading=true
mk43_rifle      after-3-ticks: critical=false isReloading=false          ← 3 tick 内自愈 ✓
mk43_rifle      stop@50:  reloadState='STOPPING' playingStop=true        ← 50 tick 时仍在 ✓（不误杀动画 ✓）
WARN [scguns-reload]: Clearing a reload state that outlived its reload: item=scguns:mk43_rifle state=STOPPING after 100 ticks
mk43_rifle      stop@110: reloadState='' playingStop=false               ← 看门狗清掉 ✓
```

同一探针在 `flintlock_pistol` ✓ 与 `venturi`（**MANUAL** 换弹 ✓）上结论完全相同 ✓。
第一轮实测还发现 `venturi` 最初**仍被卡住** ✗ ⇒ 去掉 `!= MANUAL` 守卫后三把全过 ✓（这条修正本身就是被实测逼出来的 ✓）。

门禁：`build` ✓、21 个审计全过 ✓、`verify_installed_jar` **149/149** ✓（新增两项：`ReloadTracker` 会清 phase ✓、
陈旧停止态会被清理并记日志 ✓）、探针不在 jar 里 ✓、已安装 ✓（备份 `.bak-153517` ✓）。

## 63.5 边界（未验证 / 需要玩家）

- **真人客户端链路没实测** ✗：修的是"阻塞开镜的那两个标记不再残留" ✓（客户端读的正是它们 ✓），
  但"换弹后立刻再开镜的手感"必须真机确认 ✓。
- 若**仍然**出现 ✓：日志里会出现 `[scguns-reload] Clearing a reload state that outlived its reload: …` ✓
  （说明是看门狗兜住的 ✓）—— 把它发我 ✓，按 `state=`/`item=` 就能定位剩下的写入者 ✓。
- 未验证"换弹过程中**故意**不能开镜"是否仍然保持 ✓（那是设计行为 ✓；本次只清**没有换弹在跑**时的残留 ✓）。
- 未排查其它模组是否也写同一批自定义 NBT 键 ✗（概率极低 ✓）。

# 64. 开镜不改变鼠标灵敏度 —— 移植时注入点从"参数"退化成了"猜一个局部变量"

## 64.1 玩家报告

"开镜后不会修改鼠标灵敏度"。

## 64.2 事实（直接读 1.21.1 原版源码 `.refs/nf-src/net/minecraft/client/MouseHandler.java`）

```java
298: private void turnPlayer(double movementTime) {
299:    var event = ClientHooks.getTurnPlayerValues(options.sensitivity().get(), options.smoothCamera);
300:    double d2 = event.getMouseSensitivity() * 0.6F + 0.2F;
301:    double d3 = d2 * d2 * d2;
302:    double d4 = d3 * 8.0;
...
329:    this.minecraft.player.turn(d0, d1 * (double)i);   // ← 灵敏度最终就是在这行被用掉的
```

⇒ 1.21.1 的 `turnPlayer` **带一个 double 参数** ✓（1.20.1 是无参 ✓），而真正决定"转多少"的是第 329 行
`player.turn(...)` 的**两个实参** ✓。

## 64.3 根因

- 0.5.5：`@ModifyVariable(method = "turnPlayer()V", at = @At(value = "STORE", opcode = 57), ordinal = 2)` ✓；
- 我们的移植版：把 method 名字改成了 `turnPlayer` ✓（这一步是对的 ✓），但 **`ordinal = 2` 原样留着** ✗ ——
  这个 ordinal 是按"第 N 个 double 局部变量/存储"数的 ✓，而我们文件里的注释自己也只写着"有 7 个 DSTORE，**所以 ordinal 2 存在**" ✓
  —— 只是"存在"✓，**从没验证过它是不是那个会被用掉的量** ✗。1.21.1 这个方法里有 `d2/d3/d4/d5/d6/d0/d1` 一堆 double ✓
  （源码 300–319 行 ✓），改中哪个都不保证作用到第 329 行 ✓ ⇒ 注入确实生效 ✓、客户端也照常启动 ✓，
  但**灵敏度看起来毫无变化** ✓ —— 正是玩家看到的现象 ✓。
- 参考 1.21.1 移植版（同一个 MC / NeoForge 版本 ✓）用的是 `@ModifyArg` 打在第 329 行**调用点的两个实参**上 ✓ ——
  也就是最终真被用掉的那两个值 ✓。

## 64.4 改动（`src/main/java/top/ribs/scguns/mixin/client/MouseHandlerMixin.java`）

- 两个 `@ModifyArg` ✓：`method = "turnPlayer(D)V"` +
  `at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V")` ✓，
  `index = 0`（yaw ✓）与 `index = 1`（pitch ✓，注意它带 invertY 的 `* i` ✓）；
- 乘数抽成 `scguns$getAimingSensitivityMultiplier()` ✓，**数值照 0.5.5 原样** ✓：
  `(1 - (1 - aimDownSightSensitivity) * progress) * clamp(modifier^0.25, 0.5, 1)` ✓（有 zoom 模块时 ✓）。

## 64.5 验证（能无头测的都测了）

- `tools/audit_mixins.py` 会把 `@At` 目标**解析到 `.refs/nf-src` 里真正的 1.21.1 源码** ✓（`check_at_target` ✓，
  解析不到就报 `BROKEN`/`UNRES` ✓）⇒ 改完后仍是 **0 target drift / 0 missing injection point / 0 unresolved target** ✓✓
  —— 也就是说"`turnPlayer(D)V` 里有一个 `LocalPlayer.turn(DD)V` 调用"这件事被 1.21.1 源码证实了 ✓（64.2 引的就是它 ✓）。
- `build` ✓、21 个审计全过 ✓、`verify_installed_jar` **149/149** ✓、已安装 ✓（备份 `.bak-154333` ✓）。

## 64.6 边界与"怎么一眼看出有没有生效"

- **真机手感无法无头验证** ✗：这是纯客户端 mixin ✓，只能由玩家确认 ✓。
- 配置默认 `aimDownSightSensitivity = 0.75` ✓（玩家实例里也是 0.75 ✓，见 `config/scguns-client.toml` ✓）
  ⇒ 满开镜时灵敏度只降 **25%** ✓，本来就**很轻微** ✗。要一眼看出效果 ✓：把它调到 **0.2~0.3** ✓ 再对比开镜前后 ✓。
- 配置注释给出的位置是 `Options > Controls > Mouse Settings > ADS Sensitivity` ✓（本模组自己的设置界面 ✓）。
- 未验证：装了瞄具（有 zoom 模块 ✓）时 `additionalAdsSensitivity` 的 `clamp(…, 0.5, 1)` 区间是否体感合理 ✓
  （数值照 0.5.5 ✓，未改 ✓）。

# 65. 充能枪"不能开火" + 单发装填"装满还一直装" —— 实测到什么、查出什么、还缺什么

## 65.1 玩家报告（两条）

1. "充能射击模式的枪械无法正常开火"；
2. "单发装填类武器在换弹时会一直装弹，即使弹容已经装满了"。

## 65.2 先把"数据/服务端"这一半测干净（临时探针 + FakePlayer，已删除）

充能枪（`FireMode.PULSE` ✓）共 **7 把** ✓：`gale` `gauss_rifle` `hullbreaker` `nervepinch` `pyroclastic_flow`
`teslock_rifle` `venturi` ✓。单发装填（`ReloadType.single_item` ✓）共 **11 把** ✓：`basker` `blasphemy`
`cr4k_mining_laser` `flayed_god` `inquisitor` `laser_musket` `minksy` `pyroclastic_flow` `shard_culler`
`spitfire` `waltz_conversion` ✓。

```
PULSE scguns:gale          fireMode=true fireTimer=23 hasAmmo=false canShoot=true projectile=scguns:hardened_bullet
PULSE scguns:gauss_rifle   fireMode=true fireTimer=25 hasAmmo=false canShoot=true projectile=scguns:energy_cell
PULSE scguns:venturi       fireMode=true fireTimer=20 hasAmmo=false canShoot=true projectile=scguns:buckshot
PULSE scguns:teslock_rifle fireMode=true fireTimer=20 hasAmmo=false canShoot=true projectile=scguns:shock_cell

SINGLE scguns:basker   reloadItem=scguns:blaze_fuel   capacity=15 ammo=-1 full=false
SINGLE scguns:basker   load#1 -> ammo=15 full=true   ← 一次装填就装满 ✓（"单发装填"= 每次消耗 **1 个**装填物 ✓
SINGLE scguns:spitfire reloadItem=scguns:blaze_fuel   capacity=32 … 一次到 32 ✓  而不是 1 发 ✓）
```

⇒ 结论（服务端这一半是干净的 ✓）：
- **充能枪的数据没问题** ✓：`fireMode` ✓ 与 `fireTimer`（充能时长 20–25 tick ✓）都在 ✓（`venturi.json` 里就是
  `fireMode: "scguns:pulse"` + `fireTimer: 20` ✓）；客户端 `canFire()` 的充能门槛是 `ChargeProgress > 0` ✓
  （`ShootingHandler.canFire` ✓ / `ChargeHandler` ✓，且**创造模式直接放行** ✓）。
- **单发装填在服务端不会"装满还装"** ✓：`ReloadTracker.reloadItem` 是
  `if (currentAmmo < maxAmmo) { AmmoCount = maxAmmo; 消耗 1 个装填物; }` ✓ ⇒ **装满时什么都不做** ✓
  （既不涨弹也不消耗物品 ✓）✓。⇒ 玩家看到的"一直装"不是服务端在装 ✗，而是**客户端**那边的循环/动画状态没收住 ✓。

## 65.3 查出的一个真不一致（已修）

`ReloadTracker.isWeaponFull` ✓、`reloadItem`/`increaseMagAmmo`/`increaseAmmo` ✓、服务端开火 ✓、
`AnimatedGunItem` 的换弹状态机 ✓、HUD ✓、物品提示 ✓、按住换弹键的判断 ✓ —— **全部**用
`GunModifierHelper.getModifiedAmmoCapacity(...)`（"被改装后的"弹容 ✓）；**只有**客户端自动换弹那处用的是数据里的原始值 ✗：

```java
// client/handler/ShootingHandler.java:375（修前）
int maxAmmo = gun.getReloads().getMaxAmmo();      // ← 原始弹容，与其它 20+ 处不一致
```

⇒ 一旦两者不相等（有模块/附件改了弹容 ✓），客户端与服务端对"满了没有"的判断就会不一致 ✓，而
**自动换弹循环永远不会认为弹匣已满 ⇒ 一直装** ✓（`if (hasAmmoAvailable && !isReloading && currentAmmo < maxAmmo)` ✓）。
已改成 `GunModifierHelper.getModifiedAmmoCapacity(heldItem, gun)` ✓，与服务端及其它所有判断统一 ✓。
（`grep` 对比：0.5.5 同一行也是 `getReloads().getMaxAmmo()` ✓ ⇒ 属**上游**的不一致 ✓，不是移植引入 ✓。）

门禁：`build` ✓、21 个审计全过 ✓、`verify_installed_jar` **149/149** ✓、探针不在 jar 里 ✓、已安装 ✓（备份 `.bak-155850` ✓）。

## 65.4 还缺什么（**未修**，需要玩家给一个关键现象）

两条症状的主体都在**客户端** ✗（我无法无头运行客户端 ✓；FakePlayer 只能覆盖服务端那一半 ✓）⇒ 不猜着改 ✗
（§48 的教训：没测到就动手，容易"修"掉一个本来正常的东西 ✗）。需要玩家回答：

1. **充能枪**：按住开火键时，HUD 上那条**充能条**会不会涨 ✓（`HUDRenderHandler.renderChargeBarHUD` ✓）？
   - 完全不涨 ⇒ 卡在充能阶段 ✓（`ShootingHandler` 476–496 行的 PULSE 分支 ✓ / `ChargeHandler.updateChargeTime` ✓）；
   - 会涨、但松手没反应 ⇒ 卡在 `fire()` 的充能门槛 ✓（`canFire` ✓）；
   - 会涨、松手也开火、只是没伤害 ⇒ 那是 `ChargeProgress` 的服务端同步 ✓（`C2SMessageChargeSync` ✓）。
2. **单发装填**：装满之后到底是哪种"一直装" ✓？HUD 弹数一直显示满 ✓ / 装填物被持续消耗 ✗（服务端实测不会 ✓）/
   只是循环动画一直在播 ✓。另外：**是不是装了改弹容的模块或附件**（那正好命中 65.3 那条 ✓）✓。

## 65.5 边界

- 服务端结论来自 FakePlayer 探针 ✓（走的是模组自己的 `ReloadTracker.reloadItem` ✓ / `isWeaponFull` ✓）；
  **客户端链路未实测** ✗。
- 65.3 的修复是"把不一致改一致" ✓，**没有**实测复现"装满还装" ✗ ⇒ 可能不是玩家这一例的根因 ✓（等 65.4 的回答 ✓）。
- 未排查"充能枪在创造模式下"的表现 ✓（`canFire` 在创造直接放行 ✓）。

# 66. 手动装填（温妮）装满了不收尾 → 上膛动画不播、所有枪都在"装弹"（两处根因，实测已修）

## 66.1 玩家第二轮报告（已锁定具体枪）

"我使用**温妮步枪**在装填满弹药后，装弹动画没有正常被上膛动画接替（其他物品栏内的枪械也进入了单发装填的动画）"。

上一轮我加的临时客户端诊断（`scguns-gunprobe`，已删除）正好记下了现场 ✓：
```
RELOAD-START path=KEY ammo=0 capacity=8 reloadType=ReloadType[id=scguns:manual]
```
⇒ **温妮的装填类型是 MANUAL** ✓（不是 `single_item` ✓）⇒ 走 `ReloadTracker` 的手动装填收尾 + `AnimatedGunItem` 的 MANUAL 状态机 ✓；
而客户端动画看的是**玩家级**的 `RELOADING` ✓ ⇒ 它卡住就"所有枪都在装弹" ✓✓。

## 66.2 根因一：收尾的 100ms 宽限期写进物品 tag 后**读不回来**（实测）

```java
if (!tag.getBoolean("scguns:ShouldStopAfterLoop")) { tag.putBoolean(…, true); return; }
long stopTime = tag.getLong("scguns:StopAfterLoopTime");
if (stopTime == 0L) { tag.putLong("scguns:StopAfterLoopTime", System.currentTimeMillis()); return; }
if (System.currentTimeMillis() - stopTime < 100L) { return; }
```

FakePlayer 探针（先把弹匣装满并置 `ShouldStopAfterLoop=true`）逐 tick 打印：

```
TICK full=true noAmmo=false animated=true stopAfterLoop=true stopTime=0 …
```

⇒ `StopAfterLoopTime` **每一 tick 都是 0** ✓ —— 刚写进去、下一 tick 读回来就没了 ⇒ `stopTime == 0L` 永远成立 ⇒
**收尾代码不可达** ✓ ⇒ `RELOADING` 永远 true ✓ ⇒ 手动装填循环不停、上膛（stop）动画不播 ✓、其它枪也一起"在装弹" ✓。

**修法**：把这个宽限期从物品 tag 挪进 tracker **内存**（`pendingManualStopSince` ✓），不再依赖会丢的 tag 键 ✓。

> 测量教训（记一笔）✓：第一次改完"看起来没生效" ✓ —— 实际是我的探针在**几毫秒内**连发 20 次 `PlayerTickEvent.Pre` ✗，
> 100ms 的宽限期不可能过去 ✓。改成每 tick `Thread.sleep(15)` 后 ✓，收尾立刻出现（`TICK completing reload, clearing RELOADING` ✓）。

## 66.3 根因二：装填中把枪换掉/收起来 ⇒ `RELOADING` 永久卡住（实测）

"武器变了就换 tracker"的判断被 `!isActivelyReloading` 挡住 ✗：

```java
if (!isActivelyReloading && (tracker.slot != currentSlot || currentWeapon.isEmpty() || …)) { … }
```

⇒ 装填进行中切枪时**不换 tracker** ✗ ⇒ tracker 拿着**旧枪**的 `stack`/`gun` ✓，却用 `player.getMainHandItem()`（**新**物品 ✗）
算 `isWeaponFull`/`hasNoAmmo` ✓ ⇒ 既不满也没断弹 ⇒ 永远收不了尾 ✓；而"手上完全不是枪"时更彻底 ✗：整个
`if (heldItem.getItem() instanceof GunItem …)` 块被跳过 ✗ ⇒ 连分支都进不去 ✓。实测（修前）：

```
B after switching held=scguns:flintlock_pistol syncedReloading=true   ← 卡住
C empty hand held=minecraft:air syncedReloading=true                  ← 卡住
```

**修法**：① 武器变了（槽位/物品类别不同 ✓ 或手上为空 ✓）⇒ 调 `endReload(player, tracker)`：`RELOADING=false` ✓、
给**旧枪**清 `IsReloading`/`InCriticalReloadPhase`/`ShouldStopAfterLoop`/`StopAfterLoopTime` 并置
`ReloadState=STOPPING`+`IsPlayingReloadStop`（交给它的状态机正常收尾 ✓）、清掉内存宽限期 ✓；
② 手上不是枪时走同一个 `endReload` ✓（新增 `else` ✓）。

## 66.4 实测（临时探针 + FakePlayer + 真实 `PlayerTickEvent.Pre`，共三次；探针已全部删除）

```
A 装满弹匣   → TICK completing reload, clearing RELOADING ; 20 tick 后 syncedReloading=false ✓
B 换成另一把枪 → 40 tick 后 syncedReloading=false ✓
C 手上空     → 20 tick 后 syncedReloading=false ✓
```

门禁：`build` ✓、21 个审计全过 ✓、`verify_installed_jar` **151/151** ✓（新增两项：内存宽限期 ✓、`endReload` 存在 ✓）、
探针与诊断日志**全部删除**（`grep` 0 命中 ✓）、jar 内无 `Temp*Probe` ✓、已安装 ✓（备份 `.bak-163526` ✓）。

## 66.5 边界（未验证）

- **真机动画没实测** ✗：客户端"装弹动画 → 上膛动画"的接替必须由玩家确认 ✓（服务端侧的 `RELOADING` 与各项标记已实测会正常收尾 ✓）。
- "装填中途切枪"我选择**直接把这次装填结束掉** ✓ —— 合理，但属行为决定 ✓，未与 0.5.5 的意图逐条对齐 ✗。
- 温妮之外的其它手动/单发枪未逐把过一遍 ✗（逻辑共用 ✓，与 §65 的 11 把 `single_item` 清单可一起复测 ✓）。
- §65 的弹容一致性修复仍在 ✓ 未回退 ✓；两条报告可能重叠 ✓，请一并复测 ✓。

# 67. 对照其它移植版：装填收尾的真正根因是 **tag 写回没生效**（上游用 `setCustomData` 显式写回）

## 67.1 玩家建议

"看看其他移植版是怎么做的，可以查看相关代码" ✓ —— 于是把磁盘上现成的移植版逐个对照 ✓（都在 `E:\mod\SG2-1.21\` ✓）：

| 树 | MC / 加载器 | `ReloadTracker` 关键差异 |
|---|---|---|
| `ScorchedGunsNeoforge-main` | 1.21.1 / NeoForge 21.1.228 | 549 行 ✓ **没有** `isActivelyReloading` ✓、**没有** `ShouldStopAfterLoop`/`StopAfterLoopTime` ✓ |
| `ScorchedGuns-NeoForge-New` | 1.21.1 / NeoForge 21.1.228 | 535 行 ✓ 与 0.5.5 相同：有 `isActivelyReloading` 守卫 ✓ |
| `Scorched-Guns-1.20.1-master` | 1.20.1 / Forge | 535 行 ✓ 同上（0.5.5 原样 ✓） |
| 我们的移植 | 1.21.1 / NeoForge 21.1.250 | 现在 642 行 ✓ |

## 67.2 对照得到的三条结论

1. **"切枪/收枪就结束这次装填"** ✓：`ScorchedGunsNeoforge-main` 第 400–417 行在槽位或物品变了时直接
   `RELOADING=false` + `clearReloadData(tracker.stack)` + 清标记 + `STOPPING` + `S2CMessageStopReload` + `return` ✓
   —— 与 §66 的 `endReload(...)` **意图完全一致** ✓（我们的还多覆盖"手上完全不是枪"✓）。
2. **它把 0.5.5 的 100ms 收尾等待整个去掉了** ✓（第 431–442 行直接收尾 ✓）⇒ 那段
   `ShouldStopAfterLoop`/`StopAfterLoopTime` 舞蹈在新版里不存在 ✓ —— 与 §66 实测到的"**那个 tag 键写进物品后读不回来**"吻合 ✓。
3. **它对每次 tag 改动都显式写回** ✓：`getOrCreateCustomData(...)` 取 ✓ → 改 ✓ → `setCustomData(stack, tag)` 写回 ✓
   （见其第 228 / 245 / 267 / 289 行 ✓）—— **这正是我们缺的一环** ✓。

## 67.3 由此定位的**真正根因**（已修 + 实测）

`ReloadTracker.onPlayerTick` 改完 tag **没有写回** ✗（依赖 `NbtHelper.getOrCreateTag` 返回"就是该组件实例" ✓，
但实测那些写入**到不了物品** ✗）。临时探针（温妮装满 → 20 次真实 tick，每 tick `sleep(15ms)`）：

```
修前  before:      syncedReloading=true  reloadState=''          isPlayingStop=false isReloading=true
      after 20:    syncedReloading=true  reloadState=''          isPlayingStop=false isReloading=true  ← 收尾状态根本没进物品
修后  after 20:    syncedReloading=false reloadState='STOPPING'  isPlayingStop=true  isReloading=false ✓✓
```

⇒ 玩家看到的"**装弹动画不被上膛动画接替**"就是这条 ✓：收尾时写的 `ReloadState=STOPPING` + `IsPlayingReloadStop=true`
从来没到物品上 ✗ ⇒ 客户端的手动状态机看不到"该上膛了" ✓。现在两处写入都补了显式写回 ✓
（`NbtHelper.setTag(holder, tag)` ✓，等价上游的 `setCustomData` ✓）：`ShouldStopAfterLoop` 那处 ✓ 与收尾那处 ✓。

## 67.4 我们与其它移植版的差异（有意保留）

1. **§65 弹容一致** ✓：三个移植版在客户端自动换弹里都用**原始**弹容 ✗ —— 这是真 bug ✓：`GunModifiers.PLUS_P_MAG` 把弹容
   **×0.5** ✓（`GunModifiers.java` 第 224 行 ✓），而服务端按**改装后**弹容灌满 ✓ ⇒ 客户端"永远没满" ✗ ⇒ 自动换弹无限循环 ✓
   （正是 §65 描述的现象 ✓）。保留我们的修法 ✓。
2. **§66 收尾宽限期** ✓：上游新版直接删掉了 ✓；我们保留但改成**内存**计时 ✓（不依赖会丢的 tag 键 ✓，语义仍贴 0.5.5 ✓）。
3. **§66 "手上不是枪也收尾"** ✓：我们用 `else` 覆盖 ✓（上游靠另一条早退路径 ✓）。

## 67.5 门禁

`build` ✓、21 个审计全过 ✓、`verify_installed_jar` **152/152** ✓（新增：`ReloadTracker` 会写回 tag ✓）、
临时探针**已删除** ✓（`Temp*.java` 计数 0 ✓）、已安装 ✓（备份 `.bak-164613` ✓）。

## 67.6 边界与教训

- **真机动画仍需玩家确认** ✓：服务端已实测把 `STOPPING`/`IsPlayingReloadStop` 写进物品 ✓ 且 `RELOADING` 归零 ✓。
- `NbtHelper.getOrCreateTag` 为什么"写了不生效"**没查到机制层面** ✗ —— 只确定现象（实测 ✓）与上游的对策（显式写回 ✓）。
  记一条规矩 ✓：**这类 tag 改动一律显式写回** ✓（`NbtHelper.setTag(stack, tag)` ✓），别指望"拿到的一定是组件里那个实例" ✓。

# 68. "背包里的其它枪也进装填动画" —— 收尾时把 STOPPING **留在被收起来的枪上**（实测已修）

## 68.1 玩家第三轮报告

"背包内的其他枪械也会进入装填动画的bug还是没有修复"。

## 68.2 根因：§66 的 `endReload` 写错了方向

§66 我给"枪离开手"写的 `endReload` 是照抄**正常收尾**的写法 ✓：给那把**被收起来的**枪设
`scguns:ReloadState=STOPPING` + `scguns:IsPlayingReloadStop=true` ✗。但枪既然不在手上 ✓，
它的状态机（`AnimatedGunItem` 的手动装填机 ✓）**根本不会运行** ✗ ⇒ 这两个标记就一直挂着 ✓
⇒ 之后玩家再拿出/看到这把枪时 ✓，它就照着 `ReloadState` 播装弹/收尾动画 ✓✓ —— 正是"背包里的其它枪也进装填动画" ✓✓。

对照上游 ✓：`ScorchedGunsNeoforge-main` 在同样情形下走的是 `clearReloadData(tracker.stack)` ✓ —— **清掉**旧枪的装填数据 ✓，
而不是给它留状态 ✓。方向搞反了 ✓。

## 68.3 改动

1. `ReloadTracker.endReload(...)` ✓：把 `putString(ReloadState, "STOPPING")` + `putBoolean(IsPlayingReloadStop, true)`
   换成**清空**（`IsReloading` / `scguns:IsReloading` / `InCriticalReloadPhase` / `scguns:ShouldStopAfterLoop` /
   `scguns:StopAfterLoopTime` / `scguns:ReloadState` / `scguns:IsPlayingReloadStop` / `InReloadLoop` /
   `LastReloadStateChange`）✓，并显式写回 ✓。
2. **自愈**（顺带修好已经被写坏的存档 ✓）：`AnimatedGunItem.inventoryTick` 里，当这把枪**不在选中槽**且客户端不成立时 ✓
   清掉它的装填残留 ✓（新方法 `clearStaleReloadState(stack)` ✓）。
   - 判"在不在手上"必须用**槽位**（`slot == player.getInventory().selected` ✓）：原先那句用
     `GeoItem.getId(mainHand) == GeoItem.getId(stack)` ✗ —— 两把**都还没分配 GeckoLibID** 的枪 id 都是 0 ✓
     ⇒ 会把背包里的枪误判成"正握在手里" ✗ ⇒ 自愈从来不触发 ✓（实测发现 ✓）。
   - 该方法**单独成一个方法** ✓：取 tag → 改 → 写回必须不跨着别的局部 tag 变量 ✓，
     否则写回会把那个局部变量作废、它后面的写入全部丢失 ✓ —— `audit_nbt_write_alias.py` 正是抓这个 ✓
     （它当场抓到了我第一版 ✓：`AnimatedGunItem.java:136 局部 tag 在 157 行 setTag 之后仍被使用` ✓，
     **这条是审计替我发现的真问题** ✓，谢谢它 ✓）。

## 68.4 实测（临时探针 + FakePlayer，已删除）

```
A 装填中把枪移到另一格、选另一把枪 → 该枪（非选中槽）inventoryTick 后：
     isReloading=false  reloadState=''  isPlayingStop=false  （syncedReloading=false ✓）
B 旧存档遗留（IsReloading + STOPPING + IsPlayingReloadStop + InCriticalReloadPhase）→ 全部清空 ✓
C 对照：把枪**握在手里**装填中（ReloadState=LOADING）→ **保持不动** ✓（自愈不会误伤正常装填 ✓）
```

门禁：`build` ✓、21 个审计全过 ✓（含 `audit_nbt_write_alias` ✓）、`verify_installed_jar` **153/153**
（新增"非选中槽的枪会清理装填状态" ✓）、临时探针 0 个 ✓、已安装 ✓（备份 `.bak-170244` ✓）。

## 68.5 边界（未验证 / 需玩家）

- **真机动画仍要玩家确认** ✓（服务端侧已实测：离开手的枪不再带装填状态 ✓，握着装填的枪不受影响 ✓）。
- 躺在**箱子**里的枪不会跑 `inventoryTick` ✗（那不是玩家背包 ✓）⇒ 旧存档里箱子中的枪仍带旧标记 ✓；
  取到背包（非选中槽 ✓）或握在手里后 ✓ 会由自愈/客户端状态机清掉 ✓，但"从箱子直接拿到**选中槽**"这一条
  我没实测 ✗ —— 若真机上仍见到某把枪一拿出来就播装弹动画 ✓，把那把枪先放进背包另一格再拿 ✓ 即会自愈 ✓，也请告诉我 ✓。
- `endReload` 里的清空写入是否真的生效 ✗：实测显示"切枪后立刻"那把枪**还带着** `IsReloading` ✓（写回又没落地 ✓），
  真正把它清掉的是**自愈** ✓ ⇒ 结论不变（结果正确 ✓），但 §67 那条"写回不落地"的现象依然存在 ✓，未查到机制 ✗。

# 69. 【换弹动画的真凶】背包里的枪**真的**在换弹 —— GeckoLib 4.6 换了 id 的存放位置，移植写了个没人读的键

玩家第四轮反馈：**"换弹时背包里其他的枪械也会进行换弹"** + 追加提示 **"背包里的其他枪械是真的在换弹"** ✓
—— §66/§67/§68 三轮都在治"装填状态残留"（服务端 ✓），但**这一条与那些无关** ✗：
它从头到尾是**客户端**的"哪把枪在手上"判断错了 ✓，而且**移植自己引入** ✗（0.5.5 不会 ✓）。

## 69.1 根因：`GeoItem.getId()` 在 GeckoLib 4.6 里读的是**数据组件**，我们写的是**NBT 键**

移植沿用 0.5.5 的写法给枪分配 GeckoLib 的 animatable id ✓（`AnimatedGunItem.inventoryTick`）：

```java
if (!nbtCompound.contains("GeckoLibID", 99) && world instanceof ServerLevel) {
   nbtCompound.putLong("GeckoLibID", AnimatableIdCache.getFreeId((ServerLevel)world));   // 0.5.5 的写法 ✗
}
```

而 GeckoLib 4.6 已经把它搬到了一个**数据组件**里 ✓。`javap -c software.bernie.geckolib.animatable.GeoItem`：

```
public static long getId(ItemStack);          // 读 STACK_ANIMATABLE_ID_COMPONENT（组件）
    ... orElse(Long.valueOf(9223372036854775807L))   // ← 组件缺失时回落到 Long.MAX_VALUE
public static long getOrAssignId(ItemStack, ServerLevel);   // 4.6 指定的分配入口
```

并且 **`GeckoLibID` 这个字符串在 GeckoLib 4.9.3 的 jar 里出现 0 次** ✓
（`tools/probe_geckolib_anim_id.py` 实测 ✓）⇒ **我们写的那一行从来没有任何东西读过** ✗
⇒ 全游戏**每一把枪**的 `GeoItem.getId(...)` 都是 `Long.MAX_VALUE` ✓✓。

后果（两步，一步比一步致命）：

1. **`handlePlayerSpecificLogic` 用 id 判断"这把枪是不是在手上"** ✗：
   ```java
   if (GeoItem.getId(player.getMainHandItem()) != id) { handleItemNotHeld(...); } else { /* 手持逻辑 */ }
   ```
   `MAX_VALUE != MAX_VALUE` 恒为 **false** ⇒ **背包里每一把枪都走"手持"分支** ✗✓
   ⇒ 而手持分支读的是**玩家级**的 `ModSyncedDataKeys.RELOADING` ✓（§63 的教训：这个键描述的是"玩家在换弹" ✗）
   ⇒ **玩家换弹时，背包里每一把枪都在跑换弹状态机** ✓✓。
2. **每把枪都有一个"controller"** ✓：`handleReloadingState` → `animationController.tryTriggerAnimation("reload"/"carbine_reload")` ✓；
   而 **triggered 动画会绕过 `predicate`** ✓（`javap -c AnimationController.handleAnimationState`：`triggeredAnimation != null`
   就直接 `setAnimation` 并返回 `CONTINUE` ✓，根本不问谓词 ✓）
   ⇒ 这些枪**被画到哪就播到哪** ✓ —— 背包 GUI 里的枪就是真的在演换弹动画 ✓✓。
3. 同一个 id 还意味着**同型号的所有枪共用一个 `AnimatableManager`/controller** ✓
   （`ContextBasedAnimatableInstanceCache.getManagerForId(long)` 是 `Long2ObjectMap` 按 id 取 ✓，
   我们用的 `SingletonAnimatableInstanceCache` 同理 ✓）⇒ 手持那把的动画状态会**串**给背包里同型号的那把 ✓。

## 69.2 实测（专用服务器 + FakePlayer，探针已删除）

临时探针（`ServerStartedEvent` ✓，读完已删 ✓）在装有枪的 FakePlayer 背包上直接驱动 `inventoryTick`：

```
[SCGUNS-ANIMID] MAX_VALUE=9223372036854775807
[SCGUNS-ANIMID] fresh   A=9223372036854775807 B=9223372036854775807 C=9223372036854775807   ← 修复前的真实取值
[SCGUNS-ANIMID] ticked  A=9 B=10 C=11                                                        ← 修复后：每把枪不同 ✓
[SCGUNS-ANIMID] direct getOrAssignId=11 now=11
[SCGUNS-ANIMID] patch={minecraft:custom_data=>{WasHeldLastTick:1b}, geckolib:stack_animatable_id=>11}
[SCGUNS-ANIMID] distinct=true noneAreMax=true
```

⇒ **id 真的被分配了、而且每把枪不同** ✓（组件名实测为 `geckolib:stack_animatable_id` ✓）；
组件本身在 GeckoLib 里是 `.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG)` ✓
（`javap -c GeckoLibConstants.lambda$static$0` ✓）⇒ **会同步到客户端** ✓，
这也解释了 GeckoLib 为什么要用两个 mixin 让 `ItemStack` 比较**忽略**这个 id ✓
（`ItemStackMixin.geckolib$skipGeckolibIdOnCompare` / `LivingEntityMixin.geckolib$allowLazyStackIdParity` ✓：
id 值一模一样地在两端存在 ✓，不忽略就会把自己搞成"永远不同步" ✓——正是 §16 那个坑 ✓）。

> 环境事实（记下来，省得再摸一次）：**`FakePlayer.tick()` 是空实现** ✗
> （`javap -p net.neoforged.neoforge.common.util.FakePlayer` → 它覆写了 `tick()` ✓）。
> 第一次探针用 `player.tick()` 驱动，结果什么都没发生、差点被误读成"API 不生效" ✗；
> 改成**直接调 `stack.inventoryTick(level, player, slot, selected)`** ✓ 才拿到读数 ✓（§60.4 也是这么做的 ✓）。

## 69.3 修法（四处，全部在 `item/animated/AnimatedGunItem`）

| # | 改动 | 理由 |
|---|---|---|
| 1 | 用 **`GeoItem.getOrAssignId(stack, serverLevel)`** 取代那行死 NBT 写入 ✓ | 这是 GeckoLib 4.6 指定的入口 ✓；它自己检查组件是否存在、按需分配 ✓（实测见 69.2 ✓） |
| 2 | `inventoryTick` 里按**格子**算"在不在手上" ✓：`selected \|\| mainHand == stack \|\| offHand == stack` ✓，并把 `inHands` / `justLeftHands` 传下去 ✓ | id 不能回答这个问题 ✗（组件缺失时所有枪同号 ✓；客户端也可能还没拿到 ✓） |
| 3 | `handlePlayerSpecificLogic` 改成 **`if (!inHands)`** 分流 ✓ | 背包里的枪回到 `handleItemNotHeld` ✓，不再跑手持状态机 ✓ |
| 4 | `handleReloadStateSynchronization` 里 **`if (!inHands)` 先清掉残留再 return** ✓ | 玩家级 `RELOADING` 只描述手上那把枪 ✓；以前它把 `scguns:IsReloading` 写进**每一把**枪 ✓（那些幻影标记是背包枪"看起来在装填"的燃料 ✓） |
| 5 | `handleItemNotHeld` 的**动画重置**改成只在"这一 tick 刚离手"时执行 ✓（`justLeftHands` ✓） | 0.5.5 每 tick 无条件 `forceAnimationReset()` ✓；在"还没有 id"的窗口里 ✓ 那会**打断手上那把同型号枪**的动画 ✗（自己给自己造的新 bug ✓，靠这条堵掉 ✓） |

顺带的好处 ✓：`drawTick`（**实例字段** ✓，同型号所有枪共享 ✓）以前被背包里每一把枪各加一次 ✓（13 把枪 = 13 倍速抽枪动画 ✓），
现在只有手上那把会加 ✓。

## 69.4 防复发

* 新增审计 **`tools/audit_gun_animation_identity.py`** ✓（含 `--selftest` ✓）：要求 ① 出现 `GeoItem.getOrAssignId(` ✓、
  ② 不出现 `"GeckoLibID"` / `AnimatableIdCache.getFreeId` ✓、③ `inventoryTick` 用槽位算手持 ✓、
  ④ `handlePlayerSpecificLogic` 按 `inHands` 分流且**不再**用 `GeoItem.getId(...) !=` ✓、
  ⑤ `handleReloadStateSynchronization` 有 `!inHands` 守卫 ✓、⑥ `handleItemNotHeld` 有 `justLeftHands` 门 ✓，
  并扫全树不得再出现那个死键 ✓。
  **自测** ✓：对 `git show HEAD:` 的修复前源码跑 ⇒ **7 条问题全部命中** ✓（`selftest OK` ✓）；当前源码 **0** ✓。
* `verify_installed_jar` 新增 **4 项** ✓（`getOrAssignId` 在包里 ✓、死键不在包里 ✓、
  `handleItemNotHeld` 的**新描述符**（多一个 `Z` ✓）在包里 ✓、全树无其它地方写死键 ✓）。
  **自测** ✓：对修复前的 jar（`.bak-173518` ✓）跑 ⇒ **那 4 项全 FAIL（153/157）** ✓，新 jar **157/157** ✓。
  （第一版我写的第 3 项是"类里出现 `WasHeldLastTick`" ✗ —— §68 早就引入过这个字符串 ⇒ **新旧 jar 都通过** ✗，
  按 §23.4/§25.4 的规矩**换成能失败的那一项**（新方法描述符 ✓）✓。）
* 新增两个只读探针工具（复用价值）：`tools/probe_geckolib_anim_id.py`（列出 GeckoLib 里 id 的读写者 ✓）、
  `tools/scan_jar_refs.py <jar> <字符串...>`（扫任意 jar 的常量池 ✓）。

## 69.5 验收与边界

* `javac` 0 错误 ✓、`gradlew build` 成功 ✓、**21 个审计全 0** ✓、
  `verify_installed_jar` **157/157** ✓、临时探针**已删除**（`tmpprobe` 包已整个移除 ✓，`src` 下 0 个 `*Probe` ✓）、
  已安装 ✓（上一版备份 `.bak-173518` ✓）。
* **已实测** ✓：id 分配（69.2 的读数 ✓）、每把枪不同 ✓、组件进物品 ✓、全部门禁自测 ✓、
  服务端启动 `Done (1.101s)` ✓。
* **未实测（需玩家客户端）** ✗：**换弹时背包里的枪不再跟着演动画** ✓ —— 这是纯客户端的表现 ✓，
  必须真机确认 ✓。判据很明确 ✓：**只换弹手上那把枪** ✓，背包里同型号与不同型号的枪都应保持静止 ✓；
  另外顺带可看两处曾经被这个 bug 影响的：**抽枪动画速度**（以前同型号枪越多越快 ✓）与
  **扔在地上的枪**（以前也会走手持分支 ✓，因为 id 全都相同 ✓）。
* 与前三轮的关系 ✓：§66（手动装填收尾）、§67（tag 写回）、§68（离开选中槽清状态）修的是**服务端状态** ✓，
  本条修的是**客户端"谁在手上"** ✓，两者互相独立 ✓ —— 也就是说**这一条才是玩家看到的那个动画** ✓；
  三轮的服务端修复仍然有效、必须保留 ✓。

# 70. 把 NeoForge 前置版本从 21.1.249 降到 **21.1.150**（并因此修掉一个"老版本必崩"的真 bug）

玩家要求："neoforge 的前置版本可以放低点，因为很多人没有去更新 neoforge 版本" ✓。

## 70.1 最低能低到哪：**21.1.150 是硬极限**（不是我们说了算）

我们声明的 `neoforge` 范围只是**一半** ✓ —— NeoForge 会**逐个检查每个 mod** 自己的范围 ✓，
任何一个必需依赖不满足，游戏在加载阶段就拒绝 ✗。`tools/check_neoforge_floors.py`（新工具 ✓）读每个 jar 的元数据实测：

| 必需依赖 | 自己声明的 neoforge 范围 | 类型 |
|---|---|---|
| **geckolib 4.9.3** | **`[21.1.150,)`** | required |
| framework 0.13.11 | `[21.1,)` | required |
| curios 9.5.1 | `[21.1.60,)` | required |

⇒ **21.1.150 就是下限** ✓：再低 NeoForge 会拒绝加载 GeckoLib ✗，本 mod 无论声明什么都跑不起来 ✓。
（装了才生效的联动模组门槛更高 ✓，但那是**它们自己**的要求 ✓：Create 6.0.10 `21.1.219` ✓、
Sable / Create Aeronautics `21.1.228` ✓、FarmersDelight `21.1.219` ✓、Create New Age `21.1.209` ✓、
Mekanism `21.1.194` ✓、IE `21.1.164` ✓。）

**改动只有一行** ✓：`gradle.properties` 的 `neo_version_range` `[21.1.249,)` → **`[21.1.150,)`** ✓
（这一行会原样进 jar 的 `neoforge.mods.toml` ✓）。`neo_version`（dev/编译目标）**保持 21.1.249** ✓ ——
dev 运行要加载那些联动模组，而它们不接受更老的 NeoForge ✓（另加了 `-PnoIntegrationRuntime` 开关 ✓，见 70.4 ✓）。

## 70.2 降版本**当场抓出一个真 bug**：`ModCapabilities` 挂错了总线（老 NeoForge 必崩）

专用服务器第一次在 21.1.150 上起就炸在加载阶段 ✓：

```
FATAL AutomaticEventSubscriber: Failed to register class Ltop/ribs/scguns/init/ModCapabilities;
Caused by: java.lang.IllegalArgumentException: IModBusEvent events are not allowed on the common
           NeoForge bus! Use a mod bus instead.        (neoforge@21.1.150)
```

根因是**新旧 FML 对"谁负责选总线"的分工不同** ✓（两边字节码都核过 ✓）：

| FML | `AutomaticEventSubscriber` 的做法 |
|---|---|
| **4.0.38**（NeoForge 21.1.150） | 读注解上的 `bus`（默认 **GAME** ✓），把**整个类**注册到那一个总线 ✓ ⇒ 类里只要有 `IModBusEvent` 监听器就**硬失败** ✗ |
| **4.0.44**（NeoForge 21.1.249） | 按**每个监听器的事件类型**分别路由 ✓（`Subscribing ... to the mod event bus of mod {}` ✓、甚至 `Found mix of game bus and mod bus listeners in @EventBusSubscriber class {}, registering them separately` ✓） |

而 `RegisterCapabilitiesEvent` 在**两个版本里都是** `implements IModBusEvent` ✓（`javap` 核对 ✓），
`ModCapabilities` 却写的是 `@EventBusSubscriber(modid = "scguns")`（默认 GAME ✗）⇒
**新版本自动兜住、老版本直接崩** ✓✓ —— 这类问题只有真的在低版本上跑才会暴露 ✓，这正是本次降版本的价值 ✓。

**修法**：`bus = EventBusSubscriber.Bus.MOD` ✓（一行 + 注释说明为什么不能省 ✓）。

**防复发**：新增审计 **`tools/audit_subscriber_bus.py`** ✓ —— 解析每个 `@EventBusSubscriber`
（含默认 bus ✓、`value = Dist...` ✓）与它**自己类里**的 `@SubscribeEvent` 方法 ✓，
把事件类型在 NeoForge 合并 jar 里**沿继承链**解析成"是不是 `IModBusEvent`" ✓（自带最小 class 解析器 ✓），
两边不一致就报错 ✓。实测：**84 个订阅类里只报出 `ModCapabilities` 一条** ✓（修复后 0 ✓）。

> 写它的两个坑（都踩了 ✓）：① 索引 jar 时用 lambda 延迟读字节 → zip 已关闭 ⇒ **所有 NeoForge 事件类型都变成 None** ✗
> ⇒ 改成**立即读取** ✓；② 嵌套事件（`ModelEvent.ModifyBakingResult` ✓、`PlayerXpEvent.PickupXp` ✓）
> 在 class 文件里是 `Outer$Inner` ⇒ 必须同时按**内层简单名**建索引 ✓；
> 另外生命周期事件在 FancyModLoader 的 jar 里 ✓ ⇒ 从 `build-logs/compile-classpath.txt` 把 jar 补进索引 ✓。

## 70.3 验证（**编译与启动都在 21.1.150 上真跑过**）

新工具 **`tools/check_neoforge_api_floor.py`** ✓ 把三件事串起来，可重复运行：

1. 读 `neo_version_range` 的**下限** ✓，并断言它**不低于**必需依赖自己的下限 ✓
   （否则就是给了一个做不到的承诺 ✓）；
2. `gradlew compileJava -Pneo_version=<floor>` ✓ ⇒ **整套源码（含女仆兼容）对着 21.1.150 编译成功** ✓
   （`BUILD SUCCESSFUL` ✓，产物 `build/moddev/artifacts/neoforge-21.1.150-merged.jar` ✓）；
3. `--run`：在该版本上启专用服务器 ✓ ⇒ 实测 **`Done (0.958s)! For help, type "help"`** ✓、
   `scguns.mixins.json` 的 3 个 common mixin **注入成功** ✓、能力注册通过 ✓、无 mod 相关 ERROR/FATAL ✓。

⇒ **这份源码确实能在 NeoForge 21.1.150 上加载并运行** ✓（不是只把数字改小 ✓）。

## 70.4 两个环境坑（都让 floor 运行白跑过）

1. **dev 运行加载的是 `run/mods/scg2_maid_compat-neoforge-1.21.1-1.0.8.jar`** ✓ —— 女仆兼容不是源集 mod ✓，
   那个**拷贝**才是 dev 里被加载的东西 ✓，而 `gradlew build` **不会刷新它** ✗。
   它一直写着 `[21.1.249,)` ✓ ⇒ floor 运行**连续 3 次**都报
   `Mod scg2_maid_compat requires neoforge 21.1.249 or above` ✗（我一度误判成"源集资源陈旧" ✗，
   删 `maid-compat/build/{resources,generated}` 无用 ✓ —— 那是另一个副本 ✓）。
   现在 `--run` 会**先刷新那个拷贝** ✓（并打印刷新前后的范围 ✓）。
2. **新增可复用开关 `-PnoIntegrationRuntime`** ✓：让联动模组**不进 dev 运行** ✓ ——
   它们自己的 NeoForge 门槛比 floor 高 ✓，在 21.1.150 上加载不了 ✓
   （这正是"只装必需前置的玩家"的真实情形 ✓）。

## 70.5 验收与边界

* `javac` 0 错误 ✓、`gradlew build` ✓、**22 个审计全 0** ✓（新增 `audit_subscriber_bus` ✓）、
  `verify_installed_jar` **160/160** ✓（新增 3 项：host 声明的 floor ✓、**嵌套女仆 jar** 的 floor ✓、
  `ModCapabilities` 命名了 MOD 总线 ✓）。**自测** ✓：对上一版 jar（`.bak-182549` ✓）跑 ⇒
  **这 3 项全 FAIL（157/160）** ✓。已安装到实例 ✓。
* **floor 运行里的两类 ERROR 都不是本 mod 的** ✗（如实记录，免得被当成回归 ✓）：
  1. `ChunkSerializer ... Recoverable errors` 与 `immersiveengineering:wire_network` attachment ✓ ——
     这个 dev 世界是在**装了联动模组**时存的 ✓，本次故意不带联动 ⇒ 读旧区块自然缺内容 ✓；
  2. `Parsing error loading recipe scguns:mech_press/depleted_diamond_steel`（及 `powered_...` ✓）——
     它们引用 `create:experience_nugget` 却**没有 `neoforge:conditions`** ✓。**已核对 0.5.5 原始 jar：原版就是如此** ✓
     ⇒ 只有"没装 Create"的玩家会看到这两行 ✓（配方被丢掉 ✓，而它本来就是 Create 专属配方 ✓）。
     **没有擅自改** ✗：补法就是加 `neoforge:conditions: [{"type":"neoforge:mod_loaded","modid":"create"}]` ✓，
     但 `convert_resources.py` 重放资源时会覆盖这类手工数据修正 ✓（§6.1 的既有注意事项 ✓），
     要做就得同时把它写进修复脚本 ✓ —— 等玩家拍板 ✓。
* **未验证** ✗：**低版本客户端**（21.1.150 客户端）没实机跑过 ✓ —— 本次只验证了专用服务器的加载与启动 ✓；
  客户端侧（渲染、客户端 mixin、JEI）建议玩家拿一个 21.1.150 的实例试一次 ✓。
* 顺带把范围写清楚 ✓：如果玩家的 NeoForge **低于 21.1.150** ✓，游戏会在加载 GeckoLib 时就停下 ✓，
  这不是我们能绕过的 ✗（除非改用更老的 GeckoLib ✓，而那会丢掉本移植依赖的 4.6+ API ✓）。

# 71. 公开发布：GitHub（已推送）+ CurseForge（文案已备好）

目标仓库 `https://github.com/ELMOSYG/scorched-guns-0.5.5-Unofficial-Port`（玩家已创建、初始为空）✓。

## 71.1 公开前查出来的三件事（新工具 `tools/prepublish_audit.py`）

| 问题 | 实测 | 处理 |
|---|---|---|
| **第三方 jar 被 git 跟踪** ✗ | `libs/` **97.1 MB**（Create Aeronautics 31.6 / Create 18.2 / IE 13.6 / Sable 12.4 / Mekanism 11.4 / JEI …）、`maid-compat/libs/` **24.4 MB**（TLM 23.3 / Cloth Config）、`libs-compile/` 35 KB，**另加上游的 `ScorchedGuns-0.5.5-1.20.1.jar`** | 全部排除 ✓（它们是别人的作品、多数 ARR，公开分发会踩线 ✗） |
| `build-logs/` **559 个文件 / 115 MB** | 其中绝大多数是逐轮编译日志 | 只公开 **6 个**（`WORKER_BRIEF.md`、`JEI19_NOTES.md`、`build-final.txt`、`server-final.txt`、`floor-compile.txt`、`floor-server.txt`，共 **1.8 MB** ✓） |
| `tools/rcon_*.py` **13 处硬编码 RCON 密码** | 那只是本地 dev 世界的密码（`run/server.properties` 不入库） | 改成 `os.environ.get("SCGUNS_RCON_PASSWORD", …)` ✓（`tools/harden_rcon_password.py` ✓，`--selftest` 对 `git show HEAD:` 实测命中、且**幂等** ✓） |

公开树审计复跑 ⇒ **只剩 gradle-wrapper 一个 jar、无凭据、无 >5 MB 文件** ✓。

## 71.2 授权与署名（`LICENSE` + `NOTICE`）

* **上游是 GPL-3.0** ✓（0.5.5 jar 的 `mods.toml` 里 `license="GNU GPLv3"` ✓，authors=`ribs` ✓，
  credits=`MrCrayfish, Ribs` ✓）⇒ 本移植**沿用同一许可** ✓：`LICENSE` 放 GPLv3 全文（35,149 字节，
  取自 gnu.org ✓）。
* `NOTICE` 逐条写明 ✓：上游内容与其许可 ✓；**音效 CC0**（上游 jar 内
  `assets/scguns/sounds/SOUND-LICENSE.txt` ✓）；`zh_cn.json` 来自社区汉化包（**署名待玩家填** ✗）；
  女仆兼容（`scg2_maid_compat`）作者 ✓；第三方依赖**不随仓库分发** ✓ 及其各自的许可与获取方式 ✓；
  Mojang mappings 的许可 ✓。
* `README.md` 重写 ✓（英文为主 + 中文简版）：这是什么 ✓ / 要求（MC 1.21.1、**NeoForge ≥21.1.150**、
  Framework 0.13.11+、GeckoLib 4.9.3+、Curios 9.5.1+ ✓）/ 安装 ✓ / 从源码构建 ✓ /
  移植文档指引 ✓ / 已知限制 ✓ / 授权与"非官方、与原作者无关"免责 ✓。

## 71.3 分支与推送

* 玩家选择**单一初始提交** ✓：`git checkout --orphan main` → 按新 `.gitignore` 重新 `add` ✓
  （排除 `libs/*.jar`、`maid-compat/libs/*.jar`、`libs-compile/*.jar`、`准备的前置/`、`需要移植的mod/` ✓，
  `build-logs` 用白名单只留 6 个 ✓）⇒ **7827 个文件 / 41.2 MB** ✓（原 8406 个 / 275.9 MB ✓）。
* 已推送 ✓ `origin/main` = **`dbf4beb`** ✓（`git push -u origin main` ✓，`credential.helper=manager` ✓）。
* **本地 `master` 保留全部历史** ✓ —— HANDOFF 里引用的提交哈希（如 §42.7 的 `86a2d1f` ✓）仍然可在本地查 ✓；
  公开的 `main` 是单提交 ✓。**以后开发走 `main`** ✓（jar 已被 ignore ✓，构建不受影响 ✓）。
* 三个"要自己放哪些 jar"的说明 ✓：`libs/README.md`、`maid-compat/libs/README.md`、`libs-compile/README.md` ✓。
* **MDK 残留清理** ✓（推送后在公开树里发现的 ✓）：删掉 `MDK-1.21.1-ModDevGradle-main.zip`（模板压缩包 ✓）；
  `TEMPLATE_LICENSE.txt` **保留** ✓ 并写进 `NOTICE` 第 6 节 —— 它讲的是 MDK 骨架的 **MIT 许可**
  （Copyright (c) 2023 NeoForged project ✓，只覆盖模板文件本身 ✓）；
  **`build.yml` 换掉** ✗ —— MDK 自带的 CI 是 `./gradlew build` ✓，而公开仓库里**没有依赖 jar** ✗
  ⇒ 每次推送必然是红叉 ✗。新增 `.github/workflows/checks.yml` ✓ 只跑**不需要 jar/编译产物/`.refs`** 的那 19 个工具 ✓
  （实测本地全过 ✓）：15 个审计 + `survey_conditions` + `fix_loot_functions` + `analyze_advancements` +
  `prepublish_audit` ✓。需要 `build/classes`、`.refs/` 或依赖 jar 的审计（`audit_stale_overrides`、
  `audit_subscriber_bus`、`audit_mixins`、`audit_override_drift`、`audit_mixin_plugin_gate`、
  `audit_tlm_isolation`、`audit_abstract_events`、`audit_double_background`）**只在本地跑** ✓ ——
  这一点在 workflow 文件头和 README 里都写明了 ✓。

## 71.4 CurseForge

**项目已由玩家创建** ✓：**Scorched Guns 2 0.5.5 Unofficial port** ✓
（<https://www.curseforge.com/minecraft/mc-mods/scorched-guns-2-0-5-5-unofficial-port> ✓，slug
`scorched-guns-2-0-5-5-unofficial-port` ✓，项目 id **1709719** ✓，建于 2026-09-24 ✓）。
页面上的标题 / 简介 / 描述**都已填好** ✓ —— 描述就是 `CURSEFORGE.md` 里那份 **HTML 块**（逐字符一致 ✓，
用公共 API `api.cfwidget.com` 复核过 ✓）。
`CURSEFORGE.md` ✓ 里保留着可再次粘贴的：字段表 ✓ / **必需依赖关系表**（Framework、GeckoLib、Curios 设为
required ✓，其余可选 ✓）/ 描述全文（Markdown 与 HTML 两版 ✓）/ 首版更新日志 ✓ / 上传前检查清单 ✓，
以及一节**"页面现状"** ✓（记录已做与待做 ✓）。

⚠️ **待玩家补两件事** ✓：
1. **换掉那个文件** ✗ —— 页面上现在是 `scguns-0.5.5.jar`（**19,393,354 字节** ✓），那是**在 §72（niami 射击）
   与 §73（版本号 0.5.5.1）之前**构建的 ✓ ⇒ 要用 `build/libs/scguns-0.5.5.1.jar`（**19,392,915 字节** ✓，
   版本 `0.5.5.1` ✓）作为**新文件**上传 ✓（CurseForge 的文件不可覆盖 ✓，字节数是最快的区分办法 ✓），
   再把旧文件退下/删除 ✓。
2. **确认许可设成 GPL-3.0** ✓（公共 API 看不到该字段 ✓，上游是 GPL-3.0 ✓ ⇒ 必须一致 ✓），
   并把 Framework / GeckoLib / Curios 设为 **Required** 关系 ✓（同样无法从 API 侧确认 ✓）。


## 71.5 待玩家确认的一处

`NOTICE` 里汉化包的署名目前是占位文字 ✓ —— 给一个**译者名字或资源包链接**即可替换 ✓
（或明确说"就写社区汉化"也行 ✓）。

# 72. `scguns:niami` 打不出去 —— 1.21 的箭要求"发射它的那把武器"，而移植传了**空物品**

玩家报告："**scguns:niami 无法正常射击**" ✓。

## 72.1 复现（FakePlayer + `ServerPlayHandler.handleShoot`，专用服务器）

先核对数据 ✓：`data/scguns/guns/niami.json` 与 0.5.5 **逐字一致** ✓（41 个字段全同 ✓）；
它是那把**射箭的枪** ✓（`"firesArrows": true`、`projectile.item = minecraft:arrow`、弹药也是箭 ✓、
`weaponType: special`、`fireMode: semi_automatic` ✓）⇒ 问题在代码 ✓。

于是按项目的"复现优先"写探针 ✓（临时类 + `FakePlayer` ✓，`NbtHelper` 塞 `AmmoCount=6` ✓，
直接调 `ServerPlayHandler.handleShoot(new C2SMessageShoot(player), player)` ✓）：

```
[SCGUNS-NIAMI] scguns:niami fireMode=semi_automatic reloadType=mag_fed firesArrows=true ammo=6 hasAmmo=true
[SCGUNS-NIAMI] scguns:niami THREW java.lang.IllegalArgumentException: Invalid weapon firing an arrow
```

## 72.2 根因：`AbstractArrow` 的 weapon 参数不能是空栈

1.21 的 `AbstractArrow`（源码实测 `.refs/nf-src/.../AbstractArrow.java:97-100` ✓）：

```java
if (firedFromWeapon != null && level instanceof ServerLevel serverlevel) {
   if (firedFromWeapon.isEmpty()) {
      throw new IllegalArgumentException("Invalid weapon firing an arrow");
   }
```

0.5.5 调的是 **`new Arrow(world, player)`** ✓（1.20.1 那个"没有 weapon"的构造器 ✓），
移植为适配 1.21 改成了 `new Arrow(world, player, new ItemStack(Items.ARROW), ItemStack.EMPTY)` ✗
—— 第 4 个参数正是 weapon ✓，**空栈在服务端直接抛异常** ✗。而它抛在 `getArrow` 里 ✓
⇒ `handleShoot` 从 `for (i < count)` 循环那里就断了 ✗ ⇒ **这一发什么都不会发生** ✓
（没有箭、不扣弹药、没有枪声 ✓）⇒ 玩家看到的正是"无法正常射击" ✓✓。
（**单人同样中招** ✓：集成服的 level 也是 `ServerLevel` ✓。）

## 72.3 修法：传 **`null`**（这才是 0.5.5 的语义）

该参数是 **`@Nullable ItemStack firedFromWeapon`** ✓（`Arrow` 的两个构造器都标了 ✓），
传 null 时整段校验与附魔钩子都被跳过 ✓ —— 与 0.5.5"没有 weapon"完全一致 ✓。

```java
Arrow arrow = new Arrow(world, player, new ItemStack(Items.ARROW), null);
```

> **改了又改的一次（记下来）** ✓：我第一版传的是**枪本身**（"发射它的就是这把枪"，听起来更对 ✓），
> 并且已经实测通过 ✓。但顺手核源码时发现 **`AbstractArrow` 会把 weapon 存进箭的存档** ✓
> （`compound.put("weapon", this.firedFromWeapon.save(...))` ✓）⇒ 每支箭都会**带一份整枪（含配件）的拷贝** ✗
> ⇒ 改成 `null` ✓ 并**重新实跑验证** ✓。教训：**"参数能不能传"和"传了会存下来什么"是两件事** ✓。

## 72.4 同一探针顺带暴露：服务端**根本没有 animation controller**（3 处 NPE）

`AnimatedGunItem.registerControllers` 只在客户端执行 ✓（`FMLEnvironment.dist == Dist.CLIENT` ✓）
⇒ 服务端 `getManagerForId(id).getAnimationControllers().get("controller")` **恒为 null** ✗，
而三处**服务端可达**的代码直接调用它 ✓（对照用的 `mk43_rifle` 就是这么暴露出来的 ✓）：

| 位置 | 后果 |
|---|---|
| **`GunFireEvent$Post` 的构造函数** | 它在 `handleShoot` 末尾 `new GunFireEvent.Post(...)` ✓ ⇒ **事件还没投递就抛** ✗ ⇒ `Post` 的**所有监听器都不执行** ✗ ⇒ 服务端每开一枪都少掉击退 / 热管 / 枪灯 / 抛壳 / 卡壳音效 ✓，异常还会从 `handleShoot` 逃出去 ✓ |
| `GunEventBus.postShoot` | 同样没有 dist 守卫 ✗（它后半段的玩法逻辑因此永远跑不到 ✓） |
| `ReloadTracker` 装填完成分支 | 它是 `!isClientSide` 的**服务端** tick 处理器 ✓ ⇒ 专用服务器上"装填完成"会 NPE ✓ |

三处都补了 `!= null` 守卫 ✓（客户端行为一字不变 ✓）：动画只在有 controller 时触发 ✓，
玩法部分照常执行 ✓。

## 72.5 防复发 + 验证

* 新增审计 **`tools/audit_server_fire_paths.py`** ✓（含 `--selftest` ✓）：
  ① `new Arrow(...)` 参数不足 4 个、或第 4 个是 `ItemStack.EMPTY` ⇒ 报错 ✓；
  ② 除 `client/**` 与 `@OnlyIn(Dist.CLIENT)` 方法外 ✓，任何取 controller 的地方必须在后面的代码里
  **守卫同名变量** ✓（要求 `if (x != null)` / `if (x == null) return` ✓）。
  **自测** ✓：对 `git show HEAD:` 的修复前源码跑 ⇒ **4 处全部命中**（1 个空 weapon + 3 个未守卫 ✓）；
  当前源码 **0** ✓。已加入 CI 的静态检查列表 ✓。
  > 这条审计的第一版**误报了刚修好的三处** ✗：我把"守卫窗口"设成 300 字符，而守卫前有一段注释 ✓
  > 正好把它挤出去 ✓（差 5 个字符 ✓）⇒ 改成**先剥注释 + 按变量名精确匹配** ✓。
  > 教训：**启发式审计也要先在自己刚改过的代码上跑一遍** ✓。
* 实测（专用服务器 + FakePlayer，探针读完即删 ✓）：

```
修复前  scguns:niami THREW IllegalArgumentException: Invalid weapon firing an arrow
        scguns:mk43_rifle(对照) THREW NullPointerException: animationController is null
修复后  scguns:niami            -> arrows spawned=1   ammo 6 -> 5   （Arrow@x,y,z ✓）
        scguns:mk43_rifle(对照)  -> 开枪成功、弹药 6 -> 5、**无异常** ✓
```

* 门禁：`javac` 0 错误 ✓、`gradlew build` ✓、**24 个审计全 0** ✓、`verify_installed_jar` **160/160** ✓、
  探针已删除 ✓（`tmpprobe` 包整个移除 ✓）、已安装 ✓（上一版备份 `.bak-213733` ✓）。
  - 又踩一次 §9 的坑 ✓：**上一轮 dev 服务器还在跑时，下一次 `runServer` 会在启动阶段失败**
    （`Unable to delete file run\logs\latest.log` ✓）⇒ 跑完必须按 `devlaunch` 精确杀 java 进程 ✓。
* **边界**：**客户端表现仍要玩家确认** ✓ —— "能射出箭"是服务端实测 ✓；
  拉弓音效 / 持枪动画 / 箭的命中表现在客户端 ✓。另外这个 bug 与 §65 的"充能枪不能开火"**无关** ✗
  （那是 PULSE 枪 ✓，niami 是 `semi_automatic` ✓），§65.4 的问题依然待玩家给现象 ✓。

# 73. 版本号从 `0.5.5` 改为 **`0.5.5.1`**（移植自己的版本号）

玩家要求：产出的 jar 版本号改成 **0.5.5.1** ✓。

## 73.1 改法与影响面

`gradle.properties` 的 `mod_version` 是**一处真相** ✓：它同时决定
① jar 文件名（`build.gradle` 的 `archivesName = mod_id` + `version` ⇒ `build/libs/scguns-<v>.jar` ✓）、
② `neoforge.mods.toml` 里的 `version="..."` ✓（模组列表里显示的版本 ✓）。
⇒ 只改一行 ✓，clean build 后产物为 **`build/libs/scguns-0.5.5.1.jar`**（18.49 MB ✓）。

> 语义说明 ✓：**内容版本仍是上游的 0.5.5** ✓，`0.5.5.1` 是**本移植自己的发布号** ✓
> （`gradle.properties` 里已写明这一点 ✓）。女仆兼容声明的 `scguns >= [0.5.0,)` 仍然满足 ✓，无需改动 ✓。

## 73.2 工具里的硬编码文件名（这次一并改成"按版本发现"）

之前有 4 个工具写死了 `build/libs/scguns-0.5.5.jar` ✗ —— 版本一动就全失效 ✓，所以这次不只是改名，
而是**改成按 glob 找最新产物** ✓（以后升版本不用再改工具 ✓）：

| 工具 | 现在的做法 |
|---|---|
| `tools/install_jar.py` | 取 `build/libs/scguns-*.jar` 里最新的那个 ✓，并**校验它声明的版本等于 `mod_version`** ✓ |
| `tools/verify_installed_jar.py` | 按 `mods/scguns-*.jar`（排除 `.bak-*`）找已安装的 ✓、按 `build/libs/scguns-*.jar` 找产物 ✓；新增一项检查 **"包内版本 == mod_version"** ✓ |
| `tools/audit_tlm_isolation.py` | 同上按 glob 取产物 ✓ |
| `tools/probe_tag_ids.py` | 同上 ✓ |

## 73.3 一个必须处理的坑：实例里不能同时有两份

版本号进了文件名 ⇒ 新 jar 不会覆盖旧 jar ✗ ⇒ `mods/` 里会同时躺着 `scguns-0.5.5.jar` 与
`scguns-0.5.5.1.jar` ✓ ⇒ **同一个 mod id 出现两次 = 加载报错** ✗。
所以 `install_jar.py` 现在会：**把所有旧的 `scguns-*.jar` 备份成 `.bak-HHMMSS` 后删除** ✓，再放新的 ✓。实测输出：

```
installing scguns-0.5.5.1.jar (declared version 0.5.5.1)
removed the old copy scguns-0.5.5.jar (kept as scguns-0.5.5.jar.bak-214132) - two mod jars with one mod id would not load
installed scguns-0.5.5.1.jar (19392915 bytes)
```

## 73.4 验收

* `gradlew clean build` ✓ ⇒ `build/libs/` 里**只有** `scguns-0.5.5.1.jar` ✓。
* `install_jar.py` ✓ 装入实例 ✓，旧 jar 已备份并移除 ✓（实例里现在只有一份 ✓）。
* `verify_installed_jar.py` **161/161** ✓（新增的第 33 项：包内版本 == `mod_version` ✓）。
* **文档同步** ✓：README（安装与构建命令 ✓）、`CURSEFORGE.md`（上传文件与清单 ✓）、`PORTING_STATUS.md` ✓、
  §2 与 §9 的可执行命令 ✓。
  ⚠️ **§69 之前的历史段落里仍会看到 `scguns-0.5.5.jar`** ✓ —— 那是**当时的真实文件名** ✓（例如 §49 那次
  "游戏运行中覆盖 jar"的事故 ✓），**不要按它去找文件** ✓。

# 74. 袭击系统"不抗卸载"：玩家一死，血条消失、战利品也拿不到

玩家报告：**"scgun 自带的袭击系统不抗卸载，只要玩家死了袭击 boss 的血条自动消失，也拿不到战利品"** ✓。

## 74.1 根因：**"看不见 boss" 被当成了 "boss 已死"**

`ActiveRaid` 找 boss 用的是 `level.getEntity(uuid)` ✓ —— 它对**区块未加载**的实体返回 **null** ✓，
与"实体已死"**是同一个返回值** ✗。而 0.5.5（以及本移植到这一轮之前 ✓）在 `tick()` 里写的是：

```java
LivingEntity boss = this.getBoss();
if (boss != null && boss.isAlive()) { ...更新血条 / 刷小怪... }
else { this.endRaid(this.bossConfirmed); }     // ← bossConfirmed 此时通常已经是 true
```

`validateBoss()` 一旦确认过 boss，`bossConfirmed` 就**永久为 true** ✓ ⇒ 这个 `else` 实际走的是
**`endRaid(true)` = "袭击已被击败"** ✗。触发条件正好就是"卸载" ✓：玩家死亡后重生到远处 / 被传送 /
单纯走开 ⇒ boss 所在区块卸载 ⇒ `getBoss()` 返回 null ⇒ **下一 tick 袭击被判定为胜利结束** ✗✓。

一条链解释两个症状 ✓：

1. `endRaid(true)` 第一件事就是 `bossBar.setVisible(false)` + `removeAllPlayers()` ✓ ⇒ **血条消失** ✓；
2. 它只对**附近 64 格**广播 "Raid Defeated!" ✓ ⇒ 玩家在远处 ⇒ **什么都没看到** ✓；
3. `RaidManager.tickActiveRaids` 会把 `isActive()==false` 的袭击从 `activeRaids` **和存档**里移除 ✓；
4. 而**袭击专属战利品**只在 `RaidManager.onEntityDeath` 里、**且该袭击仍在 `activeRaids` 中**时才掉落 ✓
   （`bossData.specialLootTable()` ✓）⇒ 玩家回来杀掉 boss **只剩普通掉落** ⇒ **拿不到战利品** ✓✓。

即：**boss 还活着、还在世上**（`setPersistenceRequired()` ✓，`endRaid(true)` 也不会 discard 它 ✓），
但袭击已经被"提前结算" ✗ —— 这就是玩家说的"不抗卸载" ✓。

## 74.2 顺带发现的第二处同类问题 + 一个泄漏

* `validateBoss()`（**确认 boss 之前**的阶段 ✓）用 `ticksSinceLoad >= 600`（30 秒 ✓）⇒ 袭击若是
  **从存档恢复**的（`restore()` 把 `bossConfirmed` 置回 false ✓）而玩家当时在远处 ✓，boss 同样解析不到
  ⇒ **30 秒后袭击被判失败** ✗ —— 同一个"卸载即失败"的错误 ✓。
* 那条等待路径**强制加载了区块却从不解除** ✗（`setChunkForced(x, z, true)` 之后没人 unforce ✓）
  ⇒ 袭击结束后该区块**永久保持加载** ✓。

## 74.3 修法（把三种状态分开）

| 状态 | 判定 | 处理 |
|---|---|---|
| 已加载且存活 ✓ | `boss != null && boss.isAlive()` | 正常：更新血条 / 刷小怪 ✓；记录 `lastKnownBossPos` ✓、**解除强制区块** ✓、清零"看不见"计数 ✓ |
| 已加载但已死 ✓ | `boss != null`（`!isAlive`） | **真的**被击败（漏了死亡事件的极端情况 ✓）⇒ `endRaid(true)` ✓ |
| **解析不到** ✓ | `boss == null` | **不是失败** ✗ ⇒ 计数 +1、**把 boss 上次所在区块强制加载**回来 ✓、袭击（含血条与战利品表）**继续存在** ✓；只有连续 `BOSS_LOST_GRACE_TICKS = 6000`（**5 分钟** ✓）仍找不到才 `endRaid(false)` 并广播新键 `raid.scguns.boss_lost` ✓ |

配套 ✓：`endRaid()` 现在**一定** `releaseForcedChunk()` ✓（消灭永久强制加载的泄漏 ✓）；
`validateBoss()` 的等待改用同一个 5 分钟上限 ✓（恢复存档的袭击不再 30 秒被丢 ✓）；
`restore()` 显式清空 `lastKnownBossPos` / `forcedChunkPos`（运行期状态，不入存档 ✓）。

> 依据 ✓：这是**上游 0.5.5 就有的设计缺陷** ✓（0.5.5 的 `ActiveRaid.java:162` 逐字相同 ✓，
> 已用反编译源核对 ✓），不是移植引入 ✓；但它直接把玩法毁掉（打完拿不到东西 ✓），
> 所以按玩家报告修掉 ✓，并记为**有意偏离 0.5.5** ✓。

## 74.4 实测（调度型探针：起袭击 → 模拟卸载 → 再让 boss 真死）

临时探针 ✓（`ServerTickEvent.Post` 驱动的状态机 ✓，跑完已删 ✓）在专用服务器上做了两件事：

```
[SCGUNS-RAID] A started: active=true confirmed=true boss=Sheriff Tibias barVisible=true
[SCGUNS-RAID] A: boss made unresolvable (simulated unload) -> unresolvable
[SCGUNS-RAID] A after 200 ticks unloaded: active=true tracked=true barVisible=true
                 -> SURVIVED THE UNLOAD          ← 修复后 ✓（修复前这里会是 active=false、tracked=false）
[SCGUNS-RAID] B started: active=true boss=Colonel Jil
[SCGUNS-RAID] B: items near boss before the kill = 0
[SCGUNS-RAID] B after the boss died: active=false tracked=false itemsNear=3
                 -> RAID ENDED AS DEFEATED       ← 真死仍然正常结算 ✓
[SCGUNS-RAID]    dropped: 28x scguns:grapeshot
[SCGUNS-RAID]    dropped: 30x scguns:powder_and_ball
[SCGUNS-RAID]    dropped: 1x scguns:antique_flare   ← 专属战利品表仍然掉 ✓
```

**"卸载"是怎么模拟的** ✓：`boss.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK)` ✓ ——
这正是**区块卸载时引擎对实体做的事** ✓（不是 kill ✓、不是 discard ✓），所以 `level.getEntity` 立刻返回
null ✓ 而 boss 并没有死 ✓，与玩家遇到的场景等价 ✓。

## 74.5 防复发 + 验收

* 新增审计 **`tools/audit_raid_unload_safety.py`** ✓（含 `--selftest` ✓）：禁止
  `endRaid(this.bossConfirmed)` ✓；要求"解析不到"分支里有 `keepBossChunkLoaded` ✓ 与
  `BOSS_LOST_GRACE_TICKS` ✓；要求 `tick()` 能区分"已加载但已死" ✓；要求 `endRaid()` 释放强制区块 ✓、
  `onBossResolved()` 清理丢失状态 ✓。
  **自测** ✓：对 `git show HEAD:` 的修复前源码跑 ⇒ **8 条全部命中** ✓；当前源码 **0** ✓；已加入 CI ✓。
* 语言文件 ✓：新增 `raid.scguns.boss_lost`（EN/ZH 两边都加 ✓，`audit_lang_keys` 实测
  **1807/1807、missing/extra 全 0** ✓）。
* 门禁 ✓：`javac` 0 错误 ✓、`gradlew build` ✓、**25 个审计全 0** ✓、`verify_installed_jar` **161/161** ✓、
  探针已删除 ✓、已安装 ✓（上一版备份 `.bak-201801` ✓）。
* **边界**：这是**服务端**行为，已实测 ✓；血条在**客户端**的显示时机 ✓ 建议玩家实机再确认一次 ✓
  （现在应当是：玩家死了血条**留在屏幕上** ✓，回来继续打，或 5 分钟后才提示找不到首领 ✓）。
  另注 ✓：**B 组**用 `boss.kill()` 验证的是"真死仍结算战利品" ✓，而玩家那次"拿不到战利品"是 A 种情况
  （袭击被提前结束 ✓）—— 两条路径现在都正确 ✓。

# 75. 袭击"有时候刷在洞穴层"：0.5.5 的洞穴搜索**从 -5 开始**（优先放到玩家脚下的洞里）

玩家报告：**"袭击有时候会刷在地下（也就是洞穴层）"** ✓。

## 75.1 根因：两个错在同一个地方 —— 用 `playerY < 50` 猜"玩家在地下"

0.5.5（本移植逐字相同 ✓，`ActiveRaid`/`RaidManager` 都核对过 ✓）的 `findRaidSpawnLocation`：

```java
int playerY = (int)center.y;
boolean isUnderground = playerY < 50;          // ← 用 Y 猜"是否在地下"
...
if (isUnderground) groundPos = findNearestValidCaveSpawn(level, pos, playerY);
else               groundPos = level.getHeightmapPos(MOTION_BLOCKING_NO_LEAVES, pos);
```

而那个洞穴搜索是：

```java
for (int yOffset = -5; yOffset <= 5; yOffset++) { ... }   // ← 从"玩家脚下 5 格"开始往上试
```

两个错叠在一起 ✓：

1. **`playerY < 50` 不是"在地下"** ✗ —— 站在**露天**低处（峡谷底、深谷、下潜到海里 ✓）的玩家也会被判成"地下" ✓；
2. **洞穴搜索的起点是 -5** ✗ —— 它**优先**选玩家**脚下 5 格**的位置 ✓，而 y&lt;50 的地层里到处是洞穴 ✓
   ⇒ 玩家明明站在地面上 ✓ 袭击却被塞进脚下的洞里 ✓✓ —— 这正是玩家看到的"有时候刷在洞穴层" ✓。

反方向的错同样存在 ✓：**浅层洞穴**（y&gt;50）里的玩家会被判成"地表" ✓ ⇒ 袭击刷在**头顶的地表** ✓。

## 75.2 修法：不猜了 —— **先按玩家自己的 Y 找，再退回到该列的地面**

```java
private Vec3 findRaidSpawnLocation(ServerLevel level, Vec3 center) { ... findSpawnAtPlayerLevel(level, column, playerY) ... }

private BlockPos findSpawnAtPlayerLevel(ServerLevel level, BlockPos column, int playerY) {
   // 1) 玩家自己那一层（0 偏移先试）
   // 2) 依次 ±1..±SPAWN_Y_WINDOW（8 格）
   // 3) 最后才用该列的地面高度，且要求 |groundY - playerY| <= SPAWN_Y_WINDOW
}
```

* 站在**地表**的玩家 ✓：他自己的 Y 就是地面 ✓ ⇒ 落点与玩家同层 ✓（不再"往脚下 5 格" ✗）；
* 站在**峡谷底/露天低处**的玩家 ✓：他自己的 Y 就是峡谷底 ✓ ⇒ **不再被放进洞穴** ✓✓；
* 在**洞穴里**的玩家 ✓：他自己的 Y 就是洞穴层 ✓ ⇒ 袭击照旧在他身边 ✓（0.5.5 的本意 ✓）；
* 在**浅层洞穴**的玩家 ✓：落点跟着他 ✓（不再跑回地表 ✓）；
* 站在**山体/峡谷壁**旁边的玩家 ✓：地面高度会被 8 格窗口**排除** ✓ ⇒ 不会把袭击放到头顶的崖顶/山顶 ✓；
* 全部候选都不合格时（15 次尝试 ✓）仍然返回 null ✓ = 不开袭击 ✓（与 0.5.5 相同 ✓）。

## 75.3 实测（专用服务器 + FakePlayer，探针读完即删）

```
[SCGUNS-SPAWN] standing spot 0, 74, -4   heightmap here = 71   canSeeSky=true
[SCGUNS-SPAWN] player feet y=74.0
[SCGUNS-SPAWN] raid spawn centre y=73.0   player y=74   delta=-1.0
                 -> ON THE PLAYER'S LEVEL ✓
                 (0.5.5 would have picked y=69 first: its cave search started at -5)
[SCGUNS-SPAWN] spawn block below=grass_block   at spawn=air
```

⇒ 落点就在玩家那一层 ✓、脚下是草方块 ✓、落点是空气 ✓。
（探针同时打印了"0.5.5 会先试 y=69" ✓ —— 这就是老代码把袭击塞进洞穴的机制 ✓。）

## 75.4 防复发 + 验收

* 新增审计 **`tools/audit_raid_spawn_level.py`** ✓（含 `--selftest` ✓）：禁止 `playerY < 50` 这种
  "用 Y 猜地下"的判据 ✓、禁止 `findNearestValidCaveSpawn` / `yOffset = -5` 回归 ✓、
  要求存在 `findSpawnAtPlayerLevel` ✓（先试玩家自己那层 ✓）、要求 `SPAWN_Y_WINDOW` 有界 ✓、
  要求地面高度回退被窗口夹住 ✓。
  **自测** ✓：对 `git show HEAD:`（本轮之前的源码 ✓）跑 ⇒ **6 条全部命中** ✓；当前源码 **0** ✓。
  > 第一版又踩了同一个坑 ✗：`playerY < 50` 出现在**我自己的注释**里 ✓，于是审计把**当前源码**也报成问题 ✗
  > ⇒ 加 `strip_comments()` ✓（审计**只允许读代码，不读注释** ✓）。已加入 CI ✓。
* 门禁 ✓：`javac` 0 错误 ✓、`gradlew build` ✓、**26 个审计全 0** ✓、`verify_installed_jar` **161/161** ✓、
  探针已删除 ✓、已安装 ✓（上一版备份 `.bak-202642` ✓）。
* **边界**：这是**服务端落点**行为 ✓（已实测 ✓）。若玩家希望"袭击永远不上地下"（哪怕自己正在挖矿 ✓），
  那是一次**玩法选择** ✓：可以在 `Config.COMMON.raids` 加一个开关 ✓（例如 `raidsForceSurfaceSpawn` ✓），
  默认仍保持"跟着玩家" ✓ —— 等玩家拍板 ✓。

# 76. 袭击**只在地表刷**（玩家拍板：洞穴层 = 刷在玩家找不到的地方，必须去掉）

玩家补充说明 ✓：**"scgun 的袭击机制问题就是他会到处乱刷，洞穴层的问题就是他会刷在玩家找不到的地方，
所以应该只在地表层刷新"** ✓。

## 76.1 规则（§75 的"跟着玩家"改成"只在地表"）

| 情形 | 现在的落点 |
|---|---|
| 玩家在地表 ✓ | 附近**地表** ✓ |
| 玩家在峡谷底 / 露天低处 ✓ | 该列自己的地面（= 峡谷底）✓ |
| **玩家在洞穴里挖矿** ✓ | **仍然刷在地表** ✓（就在他上方 25–40 格处 ✓，他上去就能找到 ✓✓）|
| 玩家在浅层洞穴（y&gt;50）✓ | **地表** ✓（不再跟着他进洞 ✓）|
| **下界**（有天花板 ✓）| 例外：那里 `hasCeiling()` 为真 ✓ ⇒ 该维度的"地表"是**基岩顶** ✗ ⇒ 仍然按**玩家自己那层**（= 下界地面）✓ |
| 候选点被**树冠/悬垂/屋顶**遮住 ✓ | **拒绝** ✓（`canSeeSky` ✓ —— 玩家看不见的地方不刷 ✓）|

实现要点 ✓（`findRaidSpawnLocation`）：

```java
boolean surfaceOnly = !level.dimensionType().hasCeiling();      // 下界例外
BlockPos candidate = surfaceOnly ? this.findSurfaceSpawn(level, column)
                                : this.findSpawnAtPlayerLevel(level, column, playerY);

private BlockPos findSurfaceSpawn(ServerLevel level, BlockPos column) {
   BlockPos ground = level.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES, column);
   return this.isStandableSpawn(level, ground) && level.canSeeSky(ground) ? ground : null;
}
```

**为什么高度图不会指进洞穴** ✓：洞穴的**天花板本身就是阻挡移动的方块** ✓ ⇒ 该列的"最高阻挡方块"在洞穴之上 ✓
⇒ 高度图给出的位置一定在**地表之上** ✓ —— 这正是"只在地表"能一行代码做到的原因 ✓
（旧的洞穴搜索是在**人为地**往下找 ✓，删掉它即可 ✓）。

## 76.2 实测（专用服务器 + FakePlayer，探针读完即删）

```
[SCGUNS-SURFACE] reference surface spot 0,71,0 (heightmap=71)
case 1: player on the surface (y=71):  spawn y=70.0  heightmap=70  canSeeSky=true  below=grass_block  -> ON THE SURFACE ✓
case 2: player deep underground (y=30): spawn y=70.0  heightmap=70  canSeeSky=true  below=grass_block  -> ON THE SURFACE ✓
```

⇒ **玩家在 y=30 挖矿时，袭击落在 y=70 的地表** ✓（他那一列的高度图是 71 ✓）—— 不再是洞穴里的某个角落 ✓✓。

## 76.3 顺带修掉门禁自身的一个隐患：`--selftest` 用 `HEAD` 作对照会"随提交失效"

这一轮跑 `audit_server_fire_paths --selftest` 时发现它**报 FAIL** ✗ —— 因为它拿 `HEAD` 当"修复前源码" ✓，
而 §72 的修复**已经提交** ✓ ⇒ 它在新源码里当然找不到旧 bug ✓ ⇒ 自测自动变成空转 ✗
（更糟的是：它此前**通过**过 ✓，所以没人会注意到它坏了 ✓）。
**规矩（已写进各个 selftest 的注释 ✓）**：**`--selftest` 必须对着"曾经有该 bug 的那个固定提交"跑** ✓，
不能用 `HEAD` ✓。4 个 selftest 已按此钉死 ✓：

| 审计 | 对照提交 |
|---|---|
| `audit_gun_animation_identity` | `cdab0ec`（§68） |
| `audit_server_fire_paths` | `a70bcb3`（§72 之前） |
| `audit_raid_unload_safety` | `9ce181e`（§74 之前） |
| `audit_raid_spawn_level` | `e9d8e03`（§75，仍按玩家那层） |

四个复跑 ✓：`--selftest` 全部命中 ✓、正式检查全部 0 ✓。

## 76.4 验收

* `javac` 0 错误 ✓、`gradlew build` ✓、**26 个审计全 0** ✓、`verify_installed_jar` **161/161** ✓、
  探针已删除 ✓、已安装 ✓（上一版备份 `.bak-203422` ✓）。
* `audit_raid_spawn_level.py` 已改为检查"**只在地表**"（要求 `findSurfaceSpawn` + `canSeeSky` +
  `dimensionType().hasCeiling()` 例外 ✓；仍禁止 `playerY < 50` / `findNearestValidCaveSpawn` / `yOffset = -5` ✓）。
* **边界** ✓：玩家在**很深的地下**时，袭击会出现在他正上方的地表 ✓ —— 他需要爬上去打 ✓
  （这正是玩家要的"能找到" ✓）；`raidTimeoutMinutes` 仍然兜底 ✓（打不完会超时结束 ✓）。
  若还想更贴脸，可以把候选半径从 25–40 格调小 ✓，说一声即可 ✓。

# 77. **玩家在地下时，自然袭击不再生成**（手动不受影响）

玩家要求：**"我想让玩家在地下时不自然刷新袭击"** ✓。

## 77.1 改了什么

「自然刷新」= 夜里那套自动袭击 ✓（`checkForNightlyRaidSpawn`：黄昏 13000 掷骰排期 ✓、午夜 18000 起事 ✓）。
现在在**起事那一刻**先看目标玩家是否在地下 ✓：

```java
if (isUnderground(level, player.position())) {
   saveData.removeScheduledRaid(dimension);   // 今晚不来了；明晚重新掷骰
   return;
}
```

* **为什么在 18000 判、而不在 13000 判** ✓：从黄昏到午夜玩家可能已经下矿 ✓，要看**起事时**他在哪 ✓。
* **手动途径不受影响** ✓：**袭击信号弹**（`RaidFlareEntity` ✓）与**指令** ✓ 照旧 ✓ —— 那是玩家主动要的 ✓。
* **排期被丢弃** ✓（不是"留着等他上来" ✓）⇒ 他今晚在地下就真的不来 ✓；明晚重新掷骰 ✓。

## 77.2 判据：`isUnderground`（低于该列地面 8 格以上）

```java
public static boolean isUnderground(ServerLevel level, Vec3 position) {
   int surfaceY = level.getHeightmapPos(Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(position)).getY();
   return position.y < (double)(surfaceY - UNDERGROUND_MARGIN);   // UNDERGROUND_MARGIN = 8
}
```

> **我第一版写错了，记录一下** ✗：最初写的是"低于该列地面 **且** 看不见天空（`!canSeeSky`）" ✓ ——
> 听起来更严谨 ✓，但**站在地表房子里**的玩家会因为屋顶把高度图抬高 ⇒ 被误判成"地下" ✗
> ⇒ 那样他**整晚待在屋里就永远等不到自然袭击** ✗（树下的玩家同理 ✓）。
> 改成**只比高度、留 8 格余量** ✓：地表 / 屋内 / 树下 / 海面游泳 / 浅坑（≤8 格）都不算地下 ✓，
> 真正下矿（几十格深）才算 ✓ —— 与 §76 落点搜索用的是同一个 8 格窗口 ✓，两边语义一致 ✓。

## 77.3 实测（专用服务器探针，读完即删）

```
[SCGUNS-UG] surface spot 0,71,0   heightmap=71
on the surface                     y= 71.0  underground=false  ✓
indoors on the surface (roof 3 up) y= 71.0  underground=false  ✓   ← 就是上面那个修正点
5 blocks below the ground          y= 66.0  underground=false  ✓
40 blocks below the ground         y= 31.0  underground=true   ✓   ← 自然袭击不会生成
```

## 77.4 防复发 + 验收

* 审计 **`tools/audit_raid_spawn_level.py`** 扩展 ✓：要求午夜分支**必须**先调 `isUnderground(` ✓；
  要求 `isUnderground` 用 `getHeightmapPos` ✓ **且带 `UNDERGROUND_MARGIN`** ✓
  （防止退回"屋里也算地下"那个错误 ✓）。
  **自测** ✓：对固定提交 `e9d8e03`（§76）跑 ⇒ 现在报 **5 条** ✓（含新增的两条 ✓）；当前源码 **0** ✓。
* 门禁 ✓：`javac` 0 错误 ✓、`gradlew build` ✓、**26 个审计全 0** ✓、`verify_installed_jar` **161/161** ✓、
  探针已删除 ✓、已安装 ✓（上一版备份 `.bak-203859` ✓）。
* **未验证** ✓：**真实"午夜自动袭击"链路**需要在有真人玩家的服务器上等一个游戏夜 ✓
  （专用服务器上 `scheduleRaidForTonight` 需要 `level.players()` 里有玩家 ✓，FakePlayer 不算 ✓）
  ⇒ 判据本身已实测 ✓、接线由审计把关 ✓，最终请玩家在游戏里过一夜确认 ✓。
  想快速自测：把 `nightlyRaidChance` 调到 `1.0` ✓，在地下挖矿等到午夜 ⇒ 应当**不刷** ✓；
  上来在地表过一夜 ⇒ 应当刷 ✓。

# 78. 归纳：袭击落点**只在地表**、自然刷新**只在海平面以上**（与幻翼**刻意不同**）

玩家连续三轮把规则定死了 ✓：**"地下袭击刷新机制也许应该删除"** ✓ +
**"玩家低于海平面不自然刷新袭击，和幻翼一致"** ✓ + **"玩家头顶有方块也可以自然刷新，需要和幻翼的机制做差异化"** ✓。
本节是这三条要求的最终形态 ✓，并**取代 §77 的自造判据** ✗。

## 78.1 最终规则

| 项 | 规则 | 依据 |
|---|---|---|
| **落点** | **只在地表**：该列自己的地面高度（`MOTION_BLOCKING_NO_LEAVES` ✓），必须可站立 **且** `canSeeSky` ✓。**没有任何维度例外** ✓ | §76 + 本轮"删除地下机制" ✓ |
| **自然刷新** | **只按高度判**：`playerY >= level.getSeaLevel()` ✓ —— 低于海平面（挖矿/洞穴/潜水）不刷 ✓；海平面及以上**照常刷，哪怕头顶有方块** ✓ | 幻翼规则的"海平面那一半" ✓ |
| **与幻翼的差异** | 幻翼还要求 `canSeeSky` ✓（`PlayerSpawnPhantomsEvent:78` ✓），**我们不要这一条** ✓ | 玩家明确要求 ✓ |
| **手动** | 信号弹 / 指令照常 ✓；若**落点找不到**（例如下界——那里"地面"是基岩顶且没有天空光 ✓）⇒ 不开袭击，但**给玩家一行提示** ✓（新语言键 `raid.scguns.no_surface` ✓） | 本轮 ✓ |

## 78.2 这一轮删掉的"地下机制"（残留清零）

| 删除项 | 原因 |
|---|---|
| `findSpawnAtPlayerLevel`（按玩家那一层找落点 ✓）| 它就是"地下刷新机制"的最后一块 ✓ —— 只剩它还能把袭击放到非地表 ✓ |
| `SPAWN_Y_WINDOW = 8`（配合上一条的竖向窗口 ✓）| 随之无用 ✓ |
| `hasCeiling()` 维度例外 ✓ | 下界"地面"是基岩顶 ✓，放上去等于**玩家找不到** ✗ ⇒ 改为**拒绝**并提示 ✓ |

现在全类**只剩一条落点路径** ✓：`findRaidSpawnLocation → findSurfaceSpawn` ✓（`findHenchmanSpawnPos` 也改用它 ✓，
小怪同样落在地表露天处 ✓）。`grep` 可证：`playerY <`、`findNearestValidCaveSpawn`、`yOffset = -5`、
`findSpawnAtPlayerLevel`、`SPAWN_Y_WINDOW`、`hasCeiling` **全部为 0** ✓。

> **§77 的判据已被取代** ✗：那一版是"低于该列地面 8 格以上算地下" ✓ —— 自造、且会把**站在地表房子里**的
> 玩家（屋顶抬高高度图 ✓）判成地下 ✗。现在这一版**不看高度图、只看海平面** ✓，没有这个副作用 ✓
> （实测确认：地表屋内 `naturalRaid=true` ✓）。

## 78.3 `canSeeSky` 到底是什么（本轮顺带查清，避免以后再误会）

`BlockAndTintGetter:22` ✓：

```java
default boolean canSeeSky(BlockPos pos) { return this.getBrightness(LightLayer.SKY, pos) >= this.getMaxLightLevel(); }
```

⇒ 它是 **skylight == 15** 的判定 ✓，**不是**"头顶有没有方块" ✗。所以：

* **落点**用它 ✓ 是恰当的：要求**满天空光**= 露天 ✓（洞穴/屋里/下界都不满足 ✓，下界 `LightLayer.SKY` 恒 0 ✓）；
* **门禁**不能用它 ✗ —— 那会把"屋里/树下"也一起否掉 ✓（这正是玩家要求差异化的那一点 ✓）。

## 78.4 实测（专用服务器探针，读完即删）

```
[SCGUNS-SEA] sea level=63   surface spot 0,71,0
on the surface          y=71  naturalRaid=true   ✓
indoors on the surface  y=71  naturalRaid=true   ✓   ← 头顶有方块也照常刷（与幻翼的差异）
deep underground (y=31) y=31  naturalRaid=false  ✓
just under sea level    y=62  naturalRaid=false  ✓
exactly at sea level    y=63  naturalRaid=true   ✓   （与原版一致，用 >=）
```

## 78.5 防复发 + 验收

* 审计 **`tools/audit_raid_spawn_level.py`** 已重写为最终形态 ✓：禁止 `playerY < 50` / 洞穴搜索 / `yOffset = -5` ✓；
  要求落点只用 `findSurfaceSpawn`（含 `canSeeSky` + `isStandableSpawn` ✓）且**落点里不得出现 `hasCeiling`** ✓；
  禁止 `findSpawnAtPlayerLevel` / `SPAWN_Y_WINDOW` 回归 ✓；要求午夜分支必须调 `canGetNaturalRaid` ✓、
  而 `canGetNaturalRaid` 必须用 `getSeaLevel` ✓ 且**不得出现 `canSeeSky`** ✓（防止退回幻翼式 ✓）。
  **自测** ✓：对固定提交 `e9d8e03`（§75）跑 ⇒ 命中 **5 条** ✓；当前源码 **0** ✓；已在 CI 里 ✓。
* 语言文件 ✓：新增 `raid.scguns.no_surface`（EN/ZH ✓，`audit_lang_keys` **1808/1808 对齐** ✓）。
* 门禁 ✓：`javac` 0 错误 ✓、`gradlew build` ✓、**26 个审计全 0** ✓、`verify_installed_jar` **161/161** ✓、
  探针已删除 ✓、已安装 ✓（上一版备份 `.bak-204827` ✓）。
* **未验证** ✓：真实午夜链路仍需真人玩家过一夜 ✓（同 §77 ✓）。快速自测：`nightlyRaidChance = 1.0`，
  在海平面以上过夜（**屋里也行** ✓）应当刷 ✓；下到 y&lt;63 过夜应当不刷 ✓。

# 79. 自然袭击"当场可测"：`/scguns raid check`（**诊断**，不是触发器）

玩家反馈 ✓：**"这个不好测试，因为自然刷新的袭击在提示后要等很久才会来"** ✓。

## 79.1 原来为什么没法测

自然袭击是一条**又长又静默**的链路 ✓：黄昏 `13000` 抽签（`nightlyRaidChance` ✓）⇒ 提示
`raid.scguns.warning` ✓ ⇒ 到 `18000` 才真正开刷 —— 中间 **5000 刻 ≈ 4 分 10 秒**真实时间 ✓。
而**六种失败全是静默的** ✓：抽签没过 ✓、目标玩家是创造/旁观（`scheduleRaidForTonight` 只挑非创造非旁观 ✓）、
`raidLevel == 0` ✓、海平面门不过 ✓、地面找不到露天落点 ✓、本维度已有袭击 ✓。
从外部看**一模一样** ✗ —— 今晚没刷 ✗，而且过完夜也不知道卡在哪一步 ✓。

## 79.2 做法：报告调度器**同一批**判断，而不是再写一套

`/scguns raid check`（**不需要权限** ✓，但只能查自己 ✓）把调度器用的**同一批方法**的返回值直接打出来 ✓：

| 报告行 | 调用的**真**方法 |
|---|---|
| 海平面门 `PASS/FAIL` ✓ | `RaidManager.canGetNaturalRaid(level, pos)` ✓ |
| 露天落点坐标 ✓ | `RaidManager.findRaidSpawnLocation(level, pos)` ✓（真搜索 ⇒ §78 那种"下界门过了但没地方刷"也能当场看见 ✓）|
| 今晚排没排上、排在谁头上 ✓ | `RaidSaveData.getScheduledRaid(dimension)` ✓ |
| 突袭等级 / 该等级可用的袭击 ✓ | `PlayerGunProgression.get(...).getCurrentRaidLevel()` + `RaidConfig.getRaidsForLevel(...)` ✓ |
| 创造/旁观提示 ✓ | `scheduleRaidForTonight` 的筛选条件 ✓（**最容易白等一晚的坑** ✓）|

刻意**不做成"一键触发"** ✓：`/scguns raid start`、`startnext` 已经是触发器 ✓，再添一个只会变成
**第二条会走偏的路径** ✗；而且触发器回答不了"是**哪一步**把我挡了" ✗。
所以新增的审计里有一条硬规定：报告函数**不得调用** `startRaid/scheduleRaid/endRaid/surrenderRaid` ✓。

## 79.3 改动

* `RaidManager.findRaidSpawnLocation`：`private` → `public` ✓（并补 `@Nullable` ✓，它本来就会返回 `null` ✓）；
  **判定逻辑一字未改** ✓ —— 只多了一段"这是给诊断命令用的"注释 ✓。
* `ModCommands`：新增 `raid check` 子命令 + `executeRaidCheck` ✓（含注释约 90 行 ✓）。
* 语言：**15 条** `commands.scguns.raid.check.*` ✓（EN/ZH 各 **1823** key，**100% 对齐** ✓）。
* **顺带查出一条"陈旧配置"** ✓（**本轮只记录、不改行为** ✓）：`minDaysBetweenRaids`（默认 2 ✓）
  **从来没被任何代码读过** ✗ —— `RaidSaveData.canScheduleRaid/setLastRaidDay/getLastRaidDay`
  全是死代码 ✓（`setLastRaidDay` 无任何调用点 ✓），所以"最少间隔 N 天"目前**完全无效** ✓，
  实际只有概率抽取 + 海平面门在起作用 ✓。（上游 0.5.5 即如此 ✓，不是移植引入的 ✗。）
  已直接写进报告 ✓，免得玩家以为是自己配置写错 ✓。**是否要按玩家意愿把它接上，留给玩家决定** ✓。
  > **§80 已按玩家要求接上** ✓ ⇒ 本节这句"从未生效 ✓ / 完全无效 ✓"的描述**被 §80 取代** ✗；
  > 本节保留原样只为记录"当时查出的事实" ✓。

## 79.4 快速测试流程（正式收录 ✓）

前提：**生存模式** ✓（创造/旁观**永远不会**被抽中 ✗）、`raidLevel != 0` ✓（`/scguns progression check` 可查 ✓）。

```
/time set 12000      # 先退到黄昏之前，确保一定会穿过 13000 那个 20 刻窗口
/time set 13000      # 抽签 + 发警告（默认只有 20% 概率通过；没抽中就看 raid check 的提示重来）
/scguns raid check   # 当场看到：门过没过、落点在哪、今晚排没排上、排给谁
/time set 17995      # 5 刻后即 18000 ⇒ 袭击当场开始（原来是再等 4 分多钟）
```

* 验证"地下不刷" ✓：站到 **y &lt; 63**（海平面 ✓）后重复 `13000 → 17995` ✓ ⇒ `raid check` 门 **FAIL** ✓、
  且**不刷** ✓（当晚排期被丢弃 ✓，明晚重新抽签 ✓）。
* 验证"屋里有方块照样刷" ✓：在室内（y 仍 ≥ 63 ✓）走同一流程 ⇒ 照常刷 ✓（与幻翼的差异点 ✓，§78 ✓）。
* 验证"落点只在地表" ✓：`raid check` 给出的坐标**就是**袭击真正会用的落点 ✓（同一条 `findSurfaceSpawn` ✓），
  不必先开一次袭击再跑过去看 ✓。

## 79.5 实测（专用服务器 + 假玩家探针，读完即删 ✓）

专用服务器上**没有玩家** ⇒ 用 NeoForge 的 `FakePlayerFactory.getMinecraft(level)` 造一个假玩家当命令源 ✓，
在 `ServerStartedEvent` 里把 `/scguns raid check` 跑四遍（地表 / y=31 / 创造 / 已排期 ✓），
让输出以服务器的 `[minecraft/MinecraftServer]:` 反馈落进日志 ✓ —— **15 条键全部正常渲染 ✓，
没有原始 key ✗，没有 `TranslatableFormatException` ✗** ✓：

```
=== Raid check: minecraft:overworld ===
Nightly raids enabled: true (chance 20% per night)
Raid already active in this dimension: false
Day 7, time 1171
Note: the nightly scheduler never enforces minDaysBetweenRaids (2); only the chance roll and the sea-level gate decide
Raid level for [Minecraft]: 1, raids at that level: Antique Raid, Frontier Raid
Natural raid gate for [Minecraft]: PASS (y 71, sea level 63)
Surface spawn within 40 blocks: 35 63 -1
Nothing scheduled for tonight: the dusk roll failed (chance 20%) or has not happened yet
Fast test: /time set 12000, then /time set 13000 for the roll and the warning, then /time set 17995 - the raid starts within 5 ticks

--- underground (y=31) ---
Natural raid gate for [Minecraft]: FAIL - below sea level (y 31 < 63), tonight's raid is dropped. A roof overhead does not matter, only the sea level does
Surface spawn within 40 blocks: 20 56 -33

--- creative mode ---
Natural raid gate for [Minecraft]: PASS (y 71, sea level 63)
[Minecraft] is in creative mode, and the scheduler never picks such a player - switch to survival to test a natural raid

--- scheduled for tonight (antique) ---
Natural raid gate for [Minecraft]: PASS (y 71, sea level 63)
Surface spawn within 40 blocks: -20 78 -15
Scheduled for tonight: antique, target 41c82c87-7afb-4024-ba57-13d2c99cae77, day 7
```

值得记下的三点 ✓：① 落点每次都不一样 ✓（真的是随机搜索 ✓），且**可以低于海平面** ✓
（例如 `20 56 -33`：那一列的地表本来就在 56 ✓ —— 门管的是**玩家**高度 ✓，落点管的是**那一列的地面** ✓，
两者互不干涉 ✓）；② `raidLevel=1` 的袭击名是**翻译过的** ✓（`Antique Raid, Frontier Raid` ✓ —— 走的是
`raid.scguns.<id>` ✓）；③ 假玩家不在玩家列表里 ✓ ⇒ 排期那行按设计**回退打印 UUID** ✓（真人玩家则显示名字 ✓）。

## 79.6 防复发 + 验收

* 审计 **`tools/audit_raid_check_command.py`** ✓（新增）：要求 raid 节点下确有 `check` 子命令 ✓
  （**不能**被 `/scguns progression check` 顶替 ✓ —— 审计第一版正是被它骗过的 ✗）、
  `executeRaidCheck` 必须调用上面那批真方法 ✓、**不得调用** `startRaid/scheduleRaid/endRaid/surrenderRaid` ✓、
  15 条语言键 **EN/ZH 都在且 `%s` 数量一致** ✓、**每个调用点的实参个数 == 该键的占位符个数** ✓
  （少参会抛 `TranslatableFormatException` ✓，而多参只是静默忽略 ✓）。
  **自测** ✓：对固定提交 `1bd9f60`（§78）跑 ⇒ 命中 **3 条** ✓（无 `check` 子命令 ✓ / 无 `executeRaidCheck` ✓ /
  `findRaidSpawnLocation` 仍非 public ✓）；当前源码 **0** ✓；已加入 CI ✓。
* 审计**自己**踩的两个坑（记下来 ✓）：① `%s%%` 里的**字面百分号**被第一版当成占位符 ✓ ⇒ 改为逐字符扫描 ✓；
  ② 用"向后找 `(`"定位实参 ⇒ 抓到的是 `dimension.toString()` 的括号 ✓，实参被算成 0 个 ✓ ⇒ 改为
  **向前找**（key 本身是第一个实参 ✓）。两处都修好后才归零 ✓。
* `verify_installed_jar` ✓：新增 4 条 ✓（命令随包发出 ✓、两种语言都有 ✓、快速测试文案在 ✓）+
  1 条"探针**不得**随包发出" ✓ ⇒ **166/166** ✓。
* 门禁 ✓：`javac` 0 错误 ✓（999 文件 ✓，探针已删 ✓）、`gradlew build` ✓、**27 个审计全 0** ✓、
  语言键 **1823/1823** ✓、已安装 ✓（`19397734` 字节 ✓，上一版备份 `.bak-211833` ✓，与 `build/libs` 逐字节一致 ✓）。
* **未验证** ✓：真人在客户端里敲 `/scguns raid check` 看到的样子（颜色/排版 ✓）—— 文本内容已由上面的
  实测逐行确认 ✓，剩下的只是玩家自己的观感 ✓。

# 80. 补上 `minDaysBetweenRaids` —— 一个 0.5.5 以来就是"装饰品"的配置

玩家反馈 ✓：**"minDaysBetweenRaids 居然没有被调用吗，那就补上这个配置"** ✓。
这正是 §79 顺带查出、当时只记录未改的那一条 ✓ —— **§79 里"从未生效/完全无效"的说法在本节被取代** ✓。

## 80.1 事实复核（先把"是不是真的没人读"钉死）

`grep` 全仓 ✓：`minDaysBetweenRaids` 只在 `Config.java` 出现 ✓；
`RaidSaveData.canScheduleRaid / setLastRaidDay / getLastRaidDay` **没有任何调用点** ✓
⇒ 自 0.5.5 起这个选项对行为**没有任何影响** ✓（`/scguns raid check` 当时还把它打印成"未生效" ✓）。
顺带确认同组的另外三个选项**都有人读** ✓：`raidsEnabled` / `nightlyRaidChance` 在 `RaidManager` ✓、
`raidTimeoutMinutes` 在 `ActiveRaid` ✓ ⇒ **只有它一个是死的** ✓。

## 80.2 语义：按配置**自己的注释**实现，而不是按那行死代码

配置里写的是 ✓：`0 = 每晚都行` ✓、`1 = 隔一晚` ✓、`2 及以上 = 更稀` ✓。
而死代码用的是 `>=` ✓ ⇒ `0` 与 `1` 会**完全一样**（都是每晚 ✓），与它自己的注释直接矛盾 ✓ ——
**这本身就证明它从来没被跑过** ✓。现在按注释实现（严格 `>` ✓），方法上直接写了这张表 ✓：

| `minDaysBetweenRaids` | 第 7 天刷过之后 | 下次允许 | 效果 |
|---|---|---|---|
| 0 | 7 | 8 | 每晚 |
| 1 | 7 | 9 | 隔一晚 |
| 2（默认） | 7 | 10 | 空两晚 |

## 80.3 接线（只有两处）

1. **黄昏抽签之前判定** ✓（`checkForNightlyRaidSpawn`，`raidsEnabled` 之后 ✓）：冷却中直接 `return` ✓
   ⇒ 连抽签都不发生 ✓，自然也不会发警告 ✓。
2. **自然袭击**真正开始**时记录当天** ✓（18000 分支里 `startRaid` 之后 ✓，且**必须** `hasActiveRaid()` 为真 ✓）：
   这样"门不过 / 找不到落点 / 播种失败"的那一晚**不算数** ✓ —— 否则玩家会莫名其妙多等两晚 ✗。
3. **手动不受影响** ✓（`startRaid` 里**没有**任何冷却判断 ✓）：信号弹与 `/scguns raid start` 是玩家主动要的 ✓，
   审计里专门有一条守着这点 ✓。

## 80.4 实测（专用服务器探针，读完即删 ✓）

真值表走**真方法 + 真配置值** ✓，且用**一次性实例** ✓，不碰开发存档 ✓：

```
config minDaysBetweenRaids = 2
minDays=0 lastRaid=never            currentDay=7 -> allowed=true  nextAllowed=-999
minDays=0 lastRaid=7                currentDay=7 -> allowed=false nextAllowed=8     ← 每晚
minDays=0 lastRaid=6                currentDay=7 -> allowed=true  nextAllowed=7
minDays=1 lastRaid=7                currentDay=7 -> allowed=false nextAllowed=9     ← 隔一晚
minDays=1 lastRaid=6                currentDay=7 -> allowed=false nextAllowed=8
minDays=2 lastRaid=7                currentDay=7 -> allowed=false nextAllowed=10    ← 空两晚（默认值）
minDays=2 lastRaid=6                currentDay=7 -> allowed=false nextAllowed=9
minDays=2 lastRaid=5                currentDay=7 -> allowed=false nextAllowed=8
minDays=2 lastRaid=4                currentDay=7 -> allowed=true  nextAllowed=7
nbt round trip: saved=42 reloaded=42 hasLastRaidDay=true
                allowedOnDay43=false allowedOnDay44=false allowedOnDay45=true
```

* 表与配置注释**逐格吻合** ✓（0/1/2 ⇒ 8/9/10 ✓）；`never`（`-1000` 哨兵）始终允许 ✓。
* **存档往返也测了** ✓：冷却**能挺过重启** ✓ —— 这条很关键 ✓，读不回来的话冷却等于没有 ✗。
* 整条"真实夜晚链路"仍需真人玩家 ✓（`scheduleRaidForTonight` 只从 `level.players()` 里挑人 ✓，
  专用服务器上的假玩家不算 ✓，同 §77/§78 的说明 ✓）。
* 想连测两晚：把 `minDaysBetweenRaids` 设为 `0` ✓（已写进 `raid check` 的快速测试文案 ✓）。

## 80.5 防复发 + 验收

* 审计 **`tools/audit_raid_cooldown.py`** ✓（新增）：要求黄昏路径调 `canScheduleRaid` ✓ 且由
  `minDaysBetweenRaids` 驱动 ✓；要求"真正开始才记当天"且**必须有 `hasActiveRaid()` 守卫** ✓；
  要求算术是严格 `>`（出现 `>=` 直接失败 ✓）；要求手动路径 `startRaid` **不得**碰冷却 ✓；
  要求诊断命令用**同一个** `canScheduleRaid` ✓（否则报告会说"可以抽签"而调度器还在冷却 ✓）；
  再加一条**通用防呆** ✓：`Config.Raids` 的每个选项都必须被"真正会作用于它"的代码读到 ✓
  —— `Config.java`（只声明）与 `ModCommands.java`（只打印）**不算** ✓。
  **自测** ✓：对固定提交 `c6519dc`（§79）跑 ⇒ 命中 **6 条** ✓（黄昏不查冷却 ✓ / 不由该选项驱动 ✓ /
  不记当天 ✓ / 用了 `>=` ✓ / 报告没调 `canScheduleRaid` ✓ / 该选项没有任何"真正读它"的地方 ✓）；
  当前源码 **0** ✓；已加入 CI ✓。
* `/scguns raid check` ✓：`cooldown_unused`（"从未生效"）换成三条真实状态 ✓
  （`cooldown_never` / `cooldown_allowed` / `cooldown_waiting` ✓，都带"上次第几天、下次第几天" ✓）；
  `not_scheduled` 补上"或仍在冷却中" ✓；`howto` 补上"想每晚都测就把 `minDaysBetweenRaids` 设 0" ✓。
* 门禁 ✓：`javac` 0 错误 ✓（999 文件 ✓，探针已删 ✓）、`gradlew build` ✓、**28 个审计全 0** ✓、
  `verify_installed_jar` **168/168** ✓（新增 2 条：`RaidManager.class` 里必须有 `canScheduleRaid` ✓ 与
  `setLastRaidDay` ✓ —— 存档往返与接线因此也只剩"字节码里有没有"这一层可查 ✓）、
  语言键 **1825/1825** ✓、已安装 ✓（`19398550` 字节 ✓，上一版备份 `.bak-213047` ✓）。

# 81. 枪手 AI"不换弹"——两个真凶：服务端读客户端配置（**崩服**）+ 野生枪手的枪**从来没装弹**

玩家反馈 ✓：**"枪手 ai 不会进行换弹（1.20.1 的本体是有的）"** ✓。

## 81.1 真凶 A：服务端读 `Config.CLIENT` ⇒ 抛异常 ⇒ **扣弹那一行永远执行不到**（且服务端当场崩）

先复现 ✓（专用服务器 + 持枪僵尸探针，修复前 ✓）：

```
java.lang.IllegalStateException: Cannot get config value before config is loaded.
  at ModConfigSpec$ConfigValue.get(ModConfigSpec.java:1222)
  at top.ribs.scguns.entity.ai.AIGunEvent.performGunAttack(AIGunEvent.java:122)
  at top.ribs.scguns.entity.ai.GunAttackGoal.shoot(GunAttackGoal.java:363)
  at top.ribs.scguns.entity.ai.GunAttackGoal.tick(GunAttackGoal.java:321)
  at net.minecraft.world.entity.ai.goal.GoalSelector.tickRunningGoals
  ⇒ net.minecraft.ReportedException: Ticking entity ⇒ 服务器关停
```

* `AIGunEvent:122` 读的是 **`Config.CLIENT.display.fireLights`**（**客户端**配置 ✓）；
* 专用服务器**从不加载** `scguns-client.toml` ✓，而 NeoForge 把"未加载就 `.get()`"写成了
  `Preconditions.checkState(loadedConfig != null, "Cannot get config value before config is loaded.")` ✓；
* 这一行在 `consumeAmmo`（`GunAttackGoal:367` ✓）**之前** ✓ ⇒ **弹匣永远不减** ✓ ⇒
  `getAmmoCount(...) > 0` 恒成立 ✓ ⇒ **AI 永远进不了换弹分支** ✓ —— 与玩家描述**逐字吻合** ✓；
  同时每一次开枪都让**服务端崩溃** ✓。
* **为什么 1.20.1 没事** ✓：Forge 的 `ConfigValue.get()` 在未加载时**返回默认值** ✓，NeoForge 21.1 才改成抛异常 ✓
  ⇒ 这是**迁移引入**的 ✗，不是上游原样 ✓。
* 探针实测（修复前 ✓）：`ammo=3` 从头到尾不动 ✓、`reloading=false` ✓、t≈80 崩服 ✓。

## 81.2 真凶 B：野生枪手的枪**从来就没有 `AmmoCount`**（0.5.5 的死守卫，§13 漏改一个文件）

`GunnerMobSpawner.createModifiedGun` ✓：

```java
if (gun instanceof GunItem gunItem && NbtHelper.getTagForWrite(gunStack) != null) { ... putInt("AmmoCount", ...) }
```

`getTagForWrite` 对**刚 `new` 出来的** `ItemStack` 返回 `null` ✓（移植版自己的规则：没有 `custom_data` 就没有"可写的
tag" ✓）⇒ 守卫**恒假** ✓ ⇒ 预填**从未执行** ✓ ⇒ 掠夺者/卫道士/猪灵等**野生枪手**手里的枪**连 `custom_data` 都没有** ✓
⇒ `getAmmoCount` 读到 **0** ✓ ⇒ 它们拿到目标后**第一个动作是原地换弹**而不是开火 ✓，枪上也没有任何弹药数据 ✓
（物品提示、以及"靠 `custom_data.AmmoCount` 判断是不是枪"的检查都会跟着错 ✓）。

* **git / 兄弟路径对照** ✓：§13 那次修的是**同一模式的另外两处** ✓（`RaidManager.createModifiedGun` ✓、
  `EntityEquipmentConfig` ✓），**只漏了这一个文件** ✓；后来 §16.3 把 `getTag(` 机械改名成 `getTagForWrite(` ✓，
  把恒假守卫**原样保留** ✓ ⇒ 死代码又活了一轮 ✓。
* **上游 0.5.5（1.20.1 jar）里是同一个恒假守卫** ✓ ⇒ 上游在 1.20.1 上等价于"枪手第一次锁定目标就 NPE 崩服" ✓
  （正是 §13 记下的那份崩溃报告 ✓）。所以"1.20.1 本体有换弹"很可能指的是**另一条更新的上游线** ✓
  （那条线用 `refillCurrentWeapon()` ✓）——我们要修的是**我们自己这条线** ✓。

## 81.3 修复

1. `Config` 新增 **`clientOr(ConfigValue<T>)`** ✓：客户端配置**已加载**就返回真值 ✓，否则返回该选项的
   **默认值** ✓ —— 正是 Forge 当年的行为 ✓。**服务端可达的 `Config.CLIENT` 读取全部改走它** ✓：
   `AIGunEvent`（崩服那处 ✓）、`TemporaryLightManager` ✓、`GunProgressionEventHandler` ✓、
   `ProjectileEntity.onLavaImpact` ✓ / `onWaterImpact` ✓、`LightningProjectileEntity` ✓、`SulfurGasCloud` ×3 ✓；
   `client/` 包内的读取**保持原样** ✓（只在客户端跑 ✓）。
2. **顺手拆掉三处"临时补丁"** ✓：`TemporaryLightManager` 与 `ProjectileEntity.onWaterImpact` 以前各自
   `catch (IllegalStateException)` 兜底 ✓ —— 正是这种**逐处打补丁**让另外六处一直没被发现 ✓（已写成审计规则 ✓）。
   现在统一走 `clientOr` ✓（`TemporaryLightManager` 的语义从"服务端直接关掉火焰光照"变成"用默认值" ✓，
   与"默认开着"的客户端一致 ✓）。
3. `GunnerMobSpawner.createModifiedGun` 删掉恒假守卫 ✓，改用 `NbtHelper.getOrCreateTag(gunStack)` ✓
   —— 与 `RaidManager` / `EntityEquipmentConfig` **完全同形** ✓。

## 81.4 实测（同一探针、同一专用服务器，修复前后对比 ✓）

修复前 ✓：`ammo=3` 永远不动 ✓、`reloading=false` ✓、t≈80 `Ticking entity` 崩服 ✓。
修复后 ✓：

```
t=110 ammo=2                            ← 开始扣弹（修复前永远是 3）
t=120 ammo=1
t=220 RELOAD STARTED ammo=0 reloadTick=15
t=230 ammo=0 reloading=true reloadTick=5
t=236 RELOAD ENDED ammo=12              ← 补满 = maxAmmo
t=240..390 ammo=12 reloading=false      ← 恢复射击，整条链路闭合
wild gunner: tags=[GunAttackAssigned, AI_SMART, ThematicGunner, MobGunner] item=scguns:pax ammo=2 customData={AmmoCount:2}
```

* 打空 → 换弹（15 刻 = 该枪 `reloadTimer` ✓）→ 补满 → 继续射击 ✓：**换弹在专用服务器上确实工作** ✓。
* 野生枪手那行 ✓：修复前枪上**没有** `custom_data` ✓，修复后 `customData={AmmoCount:2}` ✓
  —— 这正是"看着不像在换弹"的另一半 ✓。
* `GunAttackGoal` 与 0.5.5 的差异只剩 NBT 访问那几行 ✓（`tools/diff_vs_055.py entity/ai` ✓）⇒
  **AI 的换弹逻辑本身一直是好的** ✓，坏的是它**前面**的两处 ✓。
* 顺带确认 ✓：`maxAmmo` 全部 ≥ 1 ✓（141 把枪 ✓）⇒ 不存在"补 0 ⇒ 永远 ≤ 0 ⇒ 死循环"的形状 ✓；
  `reloadTimer` 6–125 刻 ✓（多数 20–60 ✓）⇒ 有些枪换弹极快 ✓，看起来像"没停过" ✓。
* 若玩家说的"枪手"其实指**女仆** ✓（整合里带 maid compat ✓），那走的是另一套换弹 ✓
  （`SC2GunCompat` / `MaidSC2GunShootTask` 自己的 `ReloadTick` ✓），需要单独排查 ✓ —— 先按上面两处修完让玩家复看 ✓。

## 81.5 防复发 + 验收

* 审计 **`tools/audit_client_config_side.py`** ✓（新增）：`client/` 包之外的 `Config.CLIENT` 读取**必须**走
  `Config.clientOr(` ✓；并且**禁止** `catch (IllegalStateException` 这种局部兜底 ✓（它就是另外六处的掩体 ✓）；
  扫描前先剥离注释 ✓（第一版审计把我自己"解释已删除的 catch"的注释也判成了 catch ✓ —— 又踩了一次注释坑 ✓）。
  **自测** ✓：对固定提交 `d950b34`（§80）跑 ⇒ 命中 **13 条** ✓（`AIGunEvent` ✓ / `ProjectileEntity` 两处 ✓ /
  `SulfurGasCloud` ×3 ✓ / `GunProgressionEventHandler` ✓ / `LightningProjectileEntity` ✓ /
  `TemporaryLightManager` 两处 ✓ + 两处 catch ✓ + 缺 `clientOr` ✓）；当前源码 **0** ✓；已加入 CI ✓。
* `verify_installed_jar` ✓：新增 4 条 ✓（`GunnerMobSpawner.class` 必须含 `getOrCreateTag` ✓ 且**不得**再含
  `getTagForWrite` ✓、`Config.class` 必须含 `clientOr` ✓、`AIGunEvent.class` 必须用它 ✓）⇒ **172/172** ✓。
* 门禁 ✓：`javac` 0 错误 ✓（999 文件 ✓，探针已删 ✓）、`gradlew build` ✓、**29 个审计全 0** ✓、
  语言键 **1825/1825** ✓、已安装 ✓（`19398807` 字节 ✓，上一版备份 `.bak-214429` ✓）。
* **未验证** ✓：玩家在自己存档里看到的枪手换弹观感 ✓（换弹链路本身已在专用服务器上实测闭合 ✓）。

# 82. 警卫村民（Guard Villagers）兼容：警卫持枪、会打、**不打自己人**（可选前置，**不装也照跑**）

玩家要求 ✓：**"可以做下警卫村民的兼容"** ✓，并给了 1.20.1 的独立兼容 mod
`E:\mod\SCG2_TLM\guard_guns` ✓（同作者 ✓），还提示"其他 1.21.1 的 scgun 移植也有" ✓。

## 82.1 两份参考（都读了，各自取长）

| 参考 | 做法 | 本轮取舍 |
|---|---|---|
| 玩家 1.20.1 的 `guard_guns`（**独立 mod** ✓，modid `guard_scg_guns` ✓）| **覆盖 GV 的战利品表** `guardvillagers:entities/guard_armor` ✓ 给 25% 概率塞 SCG 枪 ✓；mixin 进 **SCG 自己的** `GunnerMobSpawner.hasGunAttackGoal` ✓ 加警卫专用 AI ✓；`LivingHurtEvent`/`LivingKnockBackEvent` + `Projectile.canHitEntity` mixin ✓ 防友伤 ✓ | "警卫专用 AI" ✓ 与"两层防友伤"✓ 全采纳 ✓ |
| 新版上游 1.21.1（`ScorchedGunsNeoforge-main` ✓）| `gunner_mobs.json` 加 `guardvillagers:guard` ✓ + `GunnerMobSpawner` **按实体 id** 识别警卫 ✓；`GuardGunAIMixin`/`GuardMeleeGoalMixin`/`GuardKickGoalMixin`/`GuardGunnerEquipmentMixin` ✓ 等一堆 mixin ✓ | **数据驱动**这条采纳 ✓（枪种/概率/掉率都在玩家已经会改的那张 JSON 里 ✓），**mixin 一律不要** ✓ |

> **本轮最大的设计决定：零 mixin** ✓。mixins 进别的 mod 的类要 `@Pseudo` + `remap=false` + 门禁 ✓，
> 对方一改类名/方法名就崩 ✗；而"持枪、会打、不打自己人"这三件事**主机自己的代码 + 实体 id 判断**都能做到 ✓
> （§82.3 的第四轮实测证明：**优先级**可以完全替代上游那个 `GuardMeleeGoalMixin` ✓）。

## 82.2 实现（4 个新类 + 3 个钩子 + 1 条数据 + 1 个配置）

* **`compat/guardvillagers/GuardVillagersCompat`** ✓：主机**唯一**随便调用的那个类 ✓，判断方式只有
  `BuiltInRegistries.ENTITY_TYPE.getKey(...)` 与 `guardvillagers:guard` 比字符串 ✓ ——
  **不引用任何 Guard 类** ✓。Java 的类解析发生在指令**首次执行**时 ✓，所以没装 GV 的服务器
  **加载它、调用它都安全** ✓。它另外负责"**每只警卫只抽一次签**"的记忆 ✓（`WeakHashMap` ✓，
  否则"join + 前 2 刻 + 装备变更"三处重试会把 30% 的概率变成必然 ✗）。
* **`compat/guardvillagers/GuardFriendlyRules`** ✓：**全仓唯一**提到 `tallestegg.guardvillagers` 类的文件 ✓
  （`guard.isOwner(...)` / `instanceof Guard` ✓），且只在**确认是警卫之后**才被调用 ✓
  ⇒ 没装 GV 时它永远不会被加载 ✓（审计把这条钉死了 ✓）。
* **`compat/guardvillagers/GuardGunAttackGoal`** ✓：搬玩家 1.20.1 那份 AI ✓（按枪的 `idealRange` 走位 ✓、
  太近就后退 ✓、按 `rate` 节流 ✓、打空后换弹但**上限 40 刻** ✓、开枪前先看**射线里有没有自己人** ✓，
  有就让位 ✓）。落地改动：4 处 1.20.1 的 NBT 访问换成 `NbtHelper` ✓；上游那个
  `RangedCrossbowAttackPassiveGoal.friendlyInLineOfSight` 在 2.4.10 里已不在原处 ✓ ⇒ 换成自己实现 ✓
  （**于是这个类也不依赖 GV 任何东西** ✓）。
* **`compat/guardvillagers/GuardVillagersEvents`** ✓：`LivingIncomingDamageEvent` ✓
  （NeoForge 把 Forge 的 `LivingHurtEvent` 换成了它 ✓）+ `LivingKnockBackEvent` ✓
  ⇒ 警卫对村民/铁傀儡/其他警卫的**伤害与击退一并取消** ✓。**这只是兜底** ✓ —— 真正拦子弹的是下面那条 ✓。
* **`mixin/common/compat/guardvillagers/GuardProjectileHitMixin`** ✓：**友伤防护的真正开关** ✓ ——
  注入 `ProjectileEntity.getHitResult` 的 `HEAD` ✓，命中放行判定为友军就 `setReturnValue(null)` ✓
  ⇒ 子弹**直接穿过去** ✓，伤害 ✓、破盾 ✓、`impactEffect` ✓、元素爆裂**一并跳过** ✓。
  **为什么必须挂在这里**（玩家指出原兼容 mod 的友伤机制没用之后，对着女仆兼容的注释 + 本仓代码逐条核对 ✓）：
  | 层 | 为什么在**本 mod** 的子弹上无效 |
  |---|---|
  | 原版 `Projectile.canHitEntity` ✓（原 1.20.1 兼容 mod 用的就是这个 ✓）| 本 mod 的 `ProjectileEntity` **不是**原版 `Projectile` ✓，它用自己的 `PROJECTILE_TARGETS` 谓词找目标 ✓ ⇒ 那个 mixin 一辈子看不到它的一发子弹 ✗ |
  | 基类 `onHitEntity` ✓ | **二十多个子类覆盖了它且不调 `super`** ✓（高级弹/火箭/等离子/FireRound/OsborneSlug/Beowulf/BrassBolt/Gibbs/Krahg/MicroJet/Ramrod/SculkCell/Shotball/BearPackShell/Lightning… ✓）⇒ 挂基类等于漏掉几乎所有特殊弹 ✗ |
  | `findEntityOnPath` / `findEntitiesOnPath` ✓ | 多数子弹走基类版本 ✓，但 **`LightningProjectileEntity`（覆盖了两个 ✓）与 `ShotballProjectileEntity`（自己调 `getHitResult` ✓）** 走自己的路 ✗ —— 本轮第一版就是这么写的 ✓，正是漏了这两类 ✓ |
  | **`getHitResult`** ✓ | 上面**所有**路径最终都调它 ✓（全仓 6 处调用点：基类 2 ✓、`LightningProjectileEntity` 3 ✓、`Shotball` 1 ✓），且**没有任何子弹类覆盖它** ✓ ⇒ 唯一真正的漏斗 ✓ |
  这个 mixin 打的是**本 mod 自己的类** ✓ 且只问 `GuardVillagersCompat` ✓（非警卫恒 false ✓）
  ⇒ **不需要任何 mixin 门禁** ✓、没装 GV 时也安全 ✓、也仍然不提及 GV 的任何类 ✓（审计里的"唯一提及 GV 类"规则依旧成立 ✓）。
* **三个钩子**（都在 `GunnerMobSpawner` ✓，**没有 mixin** ✓）：`onEntityJoinWorld` ✓、
  `onLivingUpdate`（`tickCount < 2` ✓）、`onLivingEquipmentChange` ✓。
* **数据** ✓：`gunner_mobs.json` 新增 **`guardvillagers:guard`** 条目 ✓（`spawn_chance` 1.0 ✓、
  `weapon_drop_chance` 0.03 ✓、8 把枪 ✓、`armor: []` —— 警卫的甲由 GV 自己给 ✓）。
* **配置** ✓：`common.compat.guard_gun_accuracy`（默认 **3.5** ✓，取自玩家 1.20.1 那份配置 ✓）。
* **`neoforge.mods.toml`** ✓：`guardvillagers` 声明为 **optional** ✓（这条是审计逼出来的 ✓ —— 第一版没写 ✓）。

> **为什么不用"覆盖战利品表塞枪"** ✓：那是**整表替换** GV 自己的装备表 ✓，GV 以后改装备逻辑就悄悄失效 ✗，
> 而且绕过本 mod 自己的枪手配置 ✓；走 `gunner_mobs.json` 则是玩家**已经在改**的那张表 ✓。

## 82.3 实测（专用服务器 + 假玩家/村民探针，读完即删 ✓）——四轮才走通，过程本身就是证据 ✓

* **第一轮 ✗**：警卫**拿到了枪** ✓（`hand=scguns:winnie ammo=1` ✓），但 **20 刻后变成铁剑** ✗
  ⇒ **GV 是在实体 join 之后才装自己的武器** ✓ ⇒ 只挂 join 钩子必然被覆盖 ✓。
* **第二轮 ✗**：改成"join + 前 2 刻 + 装备变更"三处重试 ✓（抽签只记一次 ✓）⇒ 枪**保住了** ✓
  （`t=1 HAND -> scguns:callwell` ✓），但 **`shots=0`，500 刻一枪没开** ✗。
* **第三轮 ✓（把目标列表打出来，这一步是关键 ✓）**：
  ```
  goal p=3 running=true  GuardMeleeGoal        ← GV 自己的近战目标在跑
  goal p=3 running=false GuardGunAttackGoal    ← 同优先级 + 同 MOVE|LOOK 旗标 ⇒ 永远起不来
  ```
  ⇒ 上游那个 `GuardMeleeGoalMixin` 就是为此存在的 ✓；而**改成优先级 2 就能完全替代它** ✓（数字越小越优先 ✓）。
* **第四轮 ✓（最终，同一探针 ✓）**：
  ```
  t=1 HAND -> scguns:callwell                      ← 枪保住了（join 之后被 GV 覆盖，又抢回来）
  after 40 ticks: hasGuardGunGoal=true
  gun: maxAmmo=2 reloadTimer=30 rate=2 idealRange=12.0
  goal p=2 running=true   GuardGunAttackGoal       ← 起来了
  goal p=3 running=false  GuardMeleeGoal           ← 被压住（持枪不近战，正是想要的）
  friendly-shot: guard->villager=true  guard->player=false
  SUMMARY shots=15 refills=7 villagerHealth=20.0 (started 20.0)
  ```
  * 15 发 / **7 次补弹** ✓（这把 `callwell` 弹匣只有 2 发 ✓ ⇒ 打空→换弹→补满的循环真的在转 ✓）；
  * 村民**全程 20 血** ✓，而且当时它就在"警卫—目标"的连线上 ✓（警卫停在 x=6 ✓，村民 x=5.5 ✓，目标 x=0.5 ✓）。
* **友伤机制单独验了（A/B，决定性 ✓）**：玩家指出"原兼容 mod 那个友伤消除机制其实没用 ✓，
  能用的是女仆兼容那套 ✓" ⇒ 改完机制后专门写探针**直接测那个漏斗** ✓，而不是"看村民掉不掉血" ✓
  （后者可能是**空转**：子弹根本没打到那条线上时也显示 20 血 ✓）：
  ```
  ray from (10.5, 71.6, 0.5) to (0.5, 72.0, 0.5), villager at (4.69, 71.0, 0.5)
  guard's shot -> villager: null                （预期：不命中）✓
  guard's shot -> target:   hit at (0.8, 71.99, 0.5)   （预期：命中 ⇒ 没有一刀切 ✓）
  other's shot -> villager: hit at (4.99, 71.83, 0.5)  （预期：命中 ⇒ 拦截是"警卫专属" ✓）
  ```
  **同一条射线、同一个村民，只换弹体主人** ✓ ⇒ 三条结论同时成立：拦得住 ✓、不误拦 ✓、只拦警卫 ✓；
  日志里也能看到 `GuardProjectileHitMixin` 确实被 Mixin 应用到了 `ProjectileEntity` ✓。
* **不装 Guard Villagers 也验了** ✓：`gradlew runServer -PnoIntegrationRuntime=true` ⇒
  `guardvillagers loaded=false` ✓、**没有 `NoClassDefFoundError`** ✓、服务器正常起 ✓、而且普通枪手照常 ✓
  （`wild gunner: hand=scguns:winnie_millend ammo=2 tags=[GunAttackAssigned, AI_COWARD, ThematicGunner,
  MobGunner]` ✓ —— 顺带复验了 §81 的修复 ✓）。
* **再拿玩家实际装的 2.4.12 验了一遍** ✓（第一轮用的是 libs 里的 2.4.10 ✓）：同一探针、同一四轮结论 ✓
  ⇒ `shots=16 refills=8` ✓、`GuardGunAttackGoal p=2 running=true` ✓、村民全程 20 血 ✓。
  2.4.12 的 `Guard.registerGoals` 里多了一个 `ModCompat$UseMusketGoal`（**p=3** ✓，且只有装了那个"滑膛枪"
  mod 才会注册 ✓ —— 本次运行的目标列表里根本没有它 ✓），而我们的目标在 **p=2** ✓ ⇒ 不会被它抢 ✓。
  两个版本都实测通过 ✓ ⇒ `mods.toml` 里 `[2.4.10,)` 这个下限是**有依据**的 ✓；
  `libs/` 里现在放的是 **2.4.12** ✓（与玩家一致 ✓）。

## 82.4 顺带修掉的一条死配置（同 §80 那种 ✓）

`gunner_mobs.json` 的 **`weapon_drop_chance` 一直被解析、从来没被用过** ✓（全仓只有解析处 + record 字段 ✓）
⇒ 主题枪手掉枪率一直等于原版 mob 默认值 ✓，配置里写多少都一样 ✗。现在在 `equipThematicGun` 里接上 ✓
（**精英仍固定 0.0 不掉落** ✓，与 `EliteGunner` 的原意一致 ✓）。

## 82.5 防复发 + 验收

* 审计 **`tools/audit_guard_compat.py`** ✓（新增）：**只有 `GuardFriendlyRules` 可以出现
  `tallestegg.guardvillagers`** ✓（这条就是"没装 GV 也能跑"的核心保证 ✓）；4 个 compat 类必须在 ✓；
  `GuardVillagersCompat` 必须继续用**实体 id** 判断 ✓、必须有 `isFriendlyShot` ✓ 与守卫式间接调用 ✓；
  `gunner_mobs.json` 必须有 `guardvillagers:guard` ✓ 且**常量与 JSON key 必须一致** ✓（不一致 = 静默不生效 ✓）；
  三个钩子必须真的调到位 ✓；`hasGunAttackGoal` 必须把 `GuardGunAttackGoal` 算进去 ✓（否则警卫会被塞上敌对 AI ✓）；
  **枪手目标必须加在优先级 2** ✓（加在 3 就被 GV 的近战目标压死 ✓ —— 这条正是实测逼出来的 ✓）；
  友伤两层必须在 ✓；精度必须可配置 ✓；`mods.toml` 必须声明 optional ✓。
  **自测** ✓：对固定提交 `8863bb4`（§81）跑 ⇒ 命中 **13 条** ✓；当前源码 **0** ✓；已加入 CI ✓。
* `verify_installed_jar` ✓：新增 **7 条** ✓（4 个类随包 ✓、`guardvillagers:guard` 在数据文件里 ✓、
  装备钩子在字节码里 ✓、弹道过滤在字节码里 ✓）⇒ **179/179** ✓。
* 门禁 ✓：`javac` 0 错误 ✓（1003 文件 ✓，探针已删 ✓）、`gradlew build` ✓、**30 个审计全 0** ✓、
  语言键 **1825/1825** ✓、已安装 ✓（`19409981` 字节 ✓，上一版备份 `.bak-221646` ✓）。
* `libs/README.md` 已把 `guardvillagers-1.21.1-*.jar` 记进"可选集成"✓（**只编译不随包** ✓，
  与其它前置一致 ✓）；dev 环境里"不装 GV"用 `-PnoIntegrationRuntime=true` 就能复现 ✓。
## 82.6 玩家验收提出的两条：持枪率 100% + 射速不正常（都已修 + 实测）

玩家反馈 ✓：**"警卫的持枪率是 100%"** ✓、**"警卫的枪械射速不正常"** ✓。两条都是真的 ✓，原因如下 ✓。

### 82.6.1 持枪率：`spawn_chance` 当时被照抄成 1.0
新版上游那份 JSON 里警卫就是 `1.0` ✓（本轮直接抄了过来 ✓）⇒ 人手一把 ✓。
现在改成 **0.25** ✓（= 玩家自己那份 1.20.1 兼容的 25% ✓），并且**每只警卫只抽一次签** ✓（§82.2 的记忆 ✓）。
**实测（6 次开服、共 240 只警卫）** ✓：8/40 ✓、9/40 ✓、10/40 ✓、6/40 ✓、14/40 ✓、10/40 ✓
⇒ **57/240 = 23.8%** ✓（240 样本下与 25% 相差不到 1 个标准差 ✓）。单次 40 只时 15%–35% 都属正常波动 ✓。

### 82.6.2 射速：直接用了 `rate` 当"两发间隔"，等于把半自动当全自动
`gunner_mobs.json` 里那 8 把枪的 `fireMode` **全是 `semi_automatic`** ✓，而 `rate` 是**扳机间隔** ✓：

| 枪 | rate（刻） | 弹匣 | 换弹（刻） | 旧实现 ⇒ 实际射速 |
|---|---|---|---|---|
| `scguns:callwell` | **2** | 2 | 30 | **每 2 刻一发 = 每秒 10 发** ✗ |
| `scguns:winnie` | 11 | 8 | 22 | 每 11 刻一发 ✓ |
| `scguns:pax` | 9 | 6 | 18 | 每 9 刻一发 ✓ |
| `scguns:saketini_ironport` | 27 | 6 | 70 | 每 27 刻一发 ✓ |

而且旧实现**绕过了 mob 自己的节奏机制** ✓：不看 `mobFireRateMultiplier` ✓（服务器把枪手调慢，警卫完全不受影响 ✗）、
没有**点射/间歇** ✓（`GunAttackGoal` 是"打 1–2 发、歇 40–80 刻" ✓，警卫却是持续连射 ✗）、
换弹还被**夹到 10–40 刻** ✓（慢枪换弹比同行快 ✓、快枪反而慢 ✓）。
现在**整套节奏照 `GunAttackGoal`** ✓：间隔 = `rate × mobFireRateMultiplier` ✓、
点射数 = `1 + rand(2 + ai_difficulty/2)` ✓、间歇 = `40+rand(40)` 刻 × `mobBurstDelayMultiplier` ✓、
换弹 = 该枪自己的 `reloadTimer` ✓；`ai_difficulty` 也从 JSON 传进目标 ✓（警卫是 1 ✓）。

**实测（1 只警卫 + 一只 4000 血、NoAI 的掠夺者，1200 刻）** ✓：
```
枪 scguns:pax（rate=9）     射击刻: 97 108 193 205 269 ⇒ 间隔 11 85 12 64
                             点射内 11–12 刻（≈ rate + 抖动）✓ 点射间 64–85 刻（= 间歇）✓
枪 scguns:winnie_millend（rate=14）  间隔 15 ✓（≈ rate）✓
目标状态线: attack=14 bursts=0 interval=6 reset=55 reload=false ammo=6 dist=8.0 see=true ally=false
```
* 也就是说：**点射 1–2 发、每发间隔≈该枪 rate、两轮之间歇 2–4 秒、打空后按该枪自己的换弹时间补弹** ✓
  —— 与 mod 自己那些枪手（`GunAttackGoal`）**同一套数字** ✓。
* 想调：`mobFireRateMultiplier`（全局枪手快慢 ✓ 警卫同样吃 ✓）、警卫条目里的 `ai_difficulty`
  （越大点射越长、间歇越短 ✓）、以及 `spawn_chance`/`weapons` ✓。
* **本轮探针踩的坑（记下来 ✓）**：① 用无敌目标试射 ⇒ 警卫**根本不认目标** ✗（`canBeSeenAsEnemy()` 拒绝无敌生物 ✓）
  ⇒ **改用玩家给的"无限时长抗性提升 5"靶子 ✓，配方与实测见 §9.1** ✓；
  ② 40 只警卫一起打 ⇒ 目标秒没 ✓（属性名写错 `minecraft:max_health` 被忽略、血量仍是 20 ✗，
  1.21.1 要用 `minecraft:generic.max_health` ✓）；③ `String.formatted` 绑到了 `+` 的右半段 ✓
  ⇒ 命令带着 `%d` 发给服务器 ⇒ 目标压根没生成 ✓；④ 只剩 1 只警卫 + 1 只厚血掠夺者之后才量到真数字 ✓。

## 82.7 玩家指出：**SCG 的枪手 AI 接替了警卫自己的 AI**（已修 + 实测 ✓）

玩家反馈 ✓：**"问题可能在于 scgun 的枪手 ai 接替了警卫的 ai"** ✓ —— 完全正确 ✓，而且有两处：

1. **枪手目标 `setFlags(MOVE|LOOK)` 把警卫自己的目标全锁死了** ✓。`GoalSelector` 的规则是：
   正在运行的目标若占用了某个旗标 ✓，**别的需要该旗标的目标就无法启动** ✓。所以只要警卫"有目标 + 手上有枪"，
   我们这个目标就一直占着 MOVE 与 LOOK ✓ ⇒ Guard Villagers 自己的 **近战 ✓ / 巡逻回检查点 ✓ / 回村 ✓ /
   跟进英雄 ✓ / 开门 ✓ / 闲逛 ✓ / 看玩家** 全部**永远不会运行** ✓ —— 第一版探针的目标列表正好拍下了这一幕 ✓：
   `GuardGunAttackGoal(p=2,RUNNING)` 而 `GuardMeleeGoal(p=3,-)`、`WalkBackToCheckPointGoal(p=3,-)`、
   `MoveBackToVillageGoal(p=4,-)`、`GolemRandomStrollInVillageGoal(p=5,-)`、`WaterAvoidingRandomStrollGoal(p=8,-)`
   全是 `-` ✓✗。
2. **`extendFollowRange()` 把警卫的跟随范围从 ~20 拉到了 64 格** ✓（那是给主题枪手/袭击怪用的 ✗）⇒
   持枪警卫会**追出村子半个地图** ✗ —— 而警卫的职责是守村 ✓。

### 82.7.1 修法：枪手目标只负责"瞄和打"，**移动全部还给警卫**
* `GuardGunAttackGoal` **不再 `setFlags(...)`** ✓ —— 与 mod 自己的 `GunAttackGoal` 一样 ✓（它也不占旗标 ✓）；
  既不需要抢占优先级 ✓（第一版之所以要 p=2 是因为要压住同旗标的近战目标 ✓，现在不占旗标就没有冲突 ✓）。
* **目标里不再碰导航/移动** ✓：删掉了"逼近/保持理想射程/太近后退/给友军让位"这些**侵略者式走位** ✓
  （它们会和警卫自己的目标抢 navigation ✓，实测表现为原地抖动 ✓）；也去掉了 `stop()` 里的 `getNavigation().stop()` ✓。
  现在它只做三件事：**瞄准 ✓（`setLookControl`）、按 mob 节奏开火 ✓、打空后换弹 ✓**。
* **`equipGuardGun` 不再 `extendFollowRange`，改为 `resetFollowRange`** ✓（顺带把旧版本留在警卫身上的修饰符清掉 ✓）。
* **节奏状态不再在 `start()` 里清零** ✓ —— 这是本轮实测抓到的第二个坑 ✓：警卫自己的目标现在会跑 ✓，
  它们有时会短暂清掉/切换目标 ⇒ 我们的目标被停一下再启 ✓；而 `start()` 一重置 `attackTime`，
  倒计时就永远走不完 ✓ ⇒ **一枪都打不出来** ✓（实测：`dist=1.1`、`ammo=8`、`shots=0` 持续 400 刻 ✓✗）。
  这些计数属于目标实例本身 ✓（`GoalSelector` 复用同一个实例 ✓）⇒ 不清零就能跨重启继续 ✓。
* 顺带删掉了不再被调用的 `friendlyInLineOfSight()` 与 `seeTime`/`repathTime` ✓（友军保护由弹道漏斗负责 ✓，
  不需要走位 ✓）。

### 82.7.2 实测（专用服务器 ✓，靶子用 §9.1 的"无限抗性提升 5"掠夺者 ✓）
```
armed guard at (5,71,2), follow range=19              ← 警卫自己的范围（不再是 64）✓
t=80  hand=scguns:callwell ammo=1 dist=11.1
RUNNING goals: RaiseShieldGoal(p=0) GuardMeleeGoal(p=3) FollowShieldGuards(p=6) GuardGunAttackGoal(p=2)
t=200 ammo=0 dist=3.6 shots=1                          ← 边走边打 ✓
t=320 ammo=0 dist=3.3 shots=3                          ← 打空→换弹(30 刻)→再打 ✓
SUMMARY fired 3 times in 400 ticks; gaps: 115 5
```
* **`GuardMeleeGoal` 与 `GuardGunAttackGoal` 同时 RUNNING** ✓ —— 这就是"没有接替"的直接证据 ✓
  （修复前这一对不可能同时出现 ✓，目标列表里那条 `-` 就是证据 ✓）。
* `follow range` 三次采样 19/20/22 ✓，**再也没有 64** ✓。
* 开枪照旧 ✓（3 发 / 400 刻 ✓；那发间隔 115 刻是它自己的目标短暂切换所致 ✓，现在不会因此卡死 ✓）。

### 82.7.3 防复发 + 验收
* 审计 `tools/audit_guard_compat.py` ✓ 新增两条硬规则：**警卫枪手目标不得 `setFlags(`** ✓、
  **不得出现 `getNavigation(`/`getMoveControl(`** ✓（"移动归警卫" ✓）；另加
  "`equipGuardGun` 必须 `resetFollowRange`" ✓（防止又给它 64 格 ✓）。`--selftest` 仍然 ✓ 通过 ✓。
* `verify_installed_jar` ✓ 新增 1 条：打包后的 `GuardGunAttackGoal.class` **不得含 `setFlags`** ✓ ⇒ **182/182** ✓。
* 门禁 ✓：`javac` 0 ✓（1004 文件 ✓，探针已删 ✓）、`build` ✓、**30 个审计全 0** ✓、
  已安装 ✓（`19411416` 字节 ✓，上一版备份 `.bak-233508` ✓）。
* **未验证** ✗：真人在游戏里看"持枪警卫是否还会正常巡逻/回村/开门" ✓（目标共生已在专用服务器上直接读到 ✓）。

## 82.8 开火逻辑改成"女仆兼容那套"：一条共用的 mob 开火管线（玩家建议 ✓）

玩家建议 ✓：**"开火逻辑我认为可以使用类似女仆兼容的方式"** ✓ —— 采纳 ✓。女仆兼容那份
`SC2GunCompat.performGunAttack` 之所以存在，是因为**女仆也永远不经过玩家的开火路径** ✓（那条路由客户端封包驱动 ✓），
所以它把玩家路径做的一切都手工补了一遍 ✓；警卫这边同样是"不经玩家路径的持枪 mob" ✓ ⇒ 直接把这套搬成**主机里的共用管线** ✓
`src/main/java/top/ribs/scguns/entity/ai/MobGunFire.java` ✓。

### 82.8.1 旧版警卫自己那套漏了什么（逐条对照女仆兼容的注释 ✓）

| 项 | 女仆兼容怎么做的 ✓ | 旧版警卫（自己手写）✗ |
|---|---|---|
| **射速链** | `GunEnchantmentHelper.getRate(stack, gun)` —— 它内部**先算三个射速附魔**（Trigger Finger / Heavy Shot / Puncturing ✓）**再走配件** ✓，所以调它一个就够 ✓；注释里专门写了"**不要**改用 `GunModifierHelper.getModifiedRate`，那个只看配件" ✓ | 直接用 `general.getRate()` ✓ ⇒ **射速附魔和配件全都不生效** ✗ |
| **扣弹规则** | 照抄 `ServerPlayHandler.consumeAmmo(ServerPlayer, ItemStack)`：先看 `IgnoreAmmo` ✓，再按**幽灵弹**（`scguns:reclaimed`）等级掷骰（`level == 0 \|\| nextInt(4 - clamp(level,1,2)) != 0` ✓）| 无条件 `AmmoCount - 1` ✓ ⇒ **幽灵弹 / IgnoreAmmo 对 mob 完全无效** ✗ |
| **开火音效** | 消音枪用 `getSilencedFire()` ✓、附魔枪用 `getEnchantedFire()` ✓，都没有才退回 `getFire()` ✓ | 永远播 `getFire()` ✓ |
| **抛壳** | `ejectsCasing() && !ejectDuringReload()` 才抛 ✓ | 无 ✓ |
| **弹匣容量** | `GunModifierHelper.getModifiedAmmoCapacity`（含**弹匣配件** ✓）| `reloads.getMaxAmmo()` ✓ ⇒ 扩容弹匣对 mob 无效 ✗ |
| **动作** | 转向目标 ✓、`swing(MAIN_HAND)` ✓、`setLastHurtByMob` + `setTarget(shooter)` ✓（让被打的怪回头 ✓）| 转向 ✓、威胁 ✓，无挥手 ✗ |

> 能量枪那半（`HeatLevel` / `RechargeCounter`）**不在本仓** ✓：女仆兼容那两段是反射进 `scguns_cnc` 那个附属 mod 的类 ✓，
> 我们这边 `IEnergyGun` 只是个空接口 ✓、全仓没有任何地方写 `HeatLevel` ✓ ⇒ 无可移植之物 ✓（记在这里免得以后又找一遍 ✓）。

### 82.8.2 落地

* 新增 **`entity/ai/MobGunFire`** ✓：`fireInterval(stack, gun)`（射速链 × `mobFireRateMultiplier` ✓）、
  `magazineSize(stack, gun)`（含弹匣配件 ✓）、`fire(shooter, target, stack, accuracy)`（转向 ✓ 挥手 ✓ 弹丸 ✓
  威胁 ✓ 音效 ✓ 扣弹规则 ✓ 抛壳 ✓）✓。
* `GuardGunAttackGoal` 改成只做"何时开火" ✓（节奏/点射/换弹 ✓），**开火本身全部交给管线** ✓；
  自己的 `fire()`/`fireInterval()`/`rotateToFace()` 全删 ✓（还有一处"弹匣打空"判定改成**从管线结果读当前弹药** ✓
  —— 因为现在可能没扣弹 ✓，`ammo - 1` 那种算法不成立了 ✓）。
* **没有**改动 `GunAttackGoal`（本体枪手/袭击怪的 AI ✓）⇒ 袭击怪的行为维持 0.5.5 原样 ✓；
  想让它也走同一条管线只是两行的事 ✓（要就说 ✓）。

### 82.8.3 实测（专用服务器，A/B ✓）
```
gun=scguns:callwell_conversion rawRate=15 enchantedRate=15 interval=15 triggerFinger=0
after Trigger Finger 2:        rawRate=15 enchantedRate=11 interval=11 triggerFinger=2
shots=2 ammo=3 (IgnoreAmmo 打开：打了 2 发，弹药一发没少)
```
* **射速链** ✓：基础 `rate` 不变（15 ✓），但**附魔后**的 rate 15 → **11** ✓（15 × (1 − 0.12×2) = 11.4 → 11 ✓），
  `MobGunFire.fireInterval` 同步变成 11 ✓ ⇒ 旧版那个"永远 15"的行为确实被修掉了 ✓。
* **扣弹规则** ✓：`IgnoreAmmo` 打开时**开了枪但弹药不减** ✓（旧版必然 -1 ✓）。
* 探针踩的坑（记下来 ✓）：① 用 `sort=nearest` 指定 `/enchant` 目标 ⇒ 命中了**另一只**警卫 ✓ ⇒ 改用标记 tag ✓；
  ② `Trigger Finger` 的 `max_level` 是 **2** ✓，写 3 会被命令拒绝（日志原话 "higher than the maximum level of 2" ✓）；
  ③ 随机选到的枪 `rate=2` ✓，附魔系数 0.76 四舍五入后**还是 2** ✗ ⇒ A/B 必须用高 rate 的枪（`callwell_conversion` = 15 ✓）。

### 82.8.4 防复发 + 验收
* 审计 `tools/audit_guard_compat.py` ✓ 新增规则：警卫目标**必须**经 `MobGunFire.fire(`/`fireInterval(` ✓、
  **不得**自己 `performGunAttack` 或写 `AmmoCount - 1` ✓；`MobGunFire` 必须保留
  射速链 ✓ / `mobFireRateMultiplier` ✓ / `IgnoreAmmo` ✓ / `RECLAIMED` ✓ / `ejectsCasing` ✓ / `isSilencedFire` ✓
  （缺哪条报哪条 ✓，删掉文件也会报 ✓ —— 已用"抽掉文件再跑"验证过这条规则能失败 ✓）。
* `verify_installed_jar` ✓ 新增 4 条：管线类随包 ✓、警卫目标引用它 ✓、管线里有 `IgnoreAmmo` ✓ 与 `GunEnchantmentHelper` ✓
  ⇒ **186/186** ✓。
* 门禁 ✓：`javac` 0 ✓（1005 文件 ✓，探针已删 ✓）、`build` ✓、**30 个审计全 0** ✓、
  已安装 ✓（`19413980` 字节 ✓，上一版备份 `.bak-235937` ✓）。

## 82.9 警卫改用**本体枪手 AI**（玩家："自己的枪手 ai 从来没有被调用，警卫只会在近战时随机开枪" ✓）

玩家反馈 ✓：**"自己的枪手 ai 从来没有被调用"** ✓ + **"警卫只会在近战时随机开枪"** ✓ —— 两条都成立 ✓，
而且第二条正是 §82.7 那次"把移动还给警卫"的**直接后果** ✓（当时我也点明过这个取舍 ✓）：
警卫自己的 AI **只会往近战里冲** ✓（`GuardMeleeGoal` 就是 `MeleeAttackGoal` ✓），
于是持枪警卫冲到贴脸、路上偶尔放两枪 ✓ = 玩家看到的样子 ✓。

### 82.9.1 结论：**改用 `GunAttackGoal`**（本体那套），不再自己写
| | 自己写的警卫目标 ✗ | 本体 `GunAttackGoal` ✓ |
|---|---|---|
| 占不占旗标 | 第一版占 MOVE\|LOOK ⇒ **接替了警卫自己的 AI** ✗（§82.7）| **不占任何旗标** ✓ ⇒ 警卫的巡逻/回村/开门/闲逛照常 ✓ |
| 战斗走位 | 第二版**完全不控移动** ⇒ 只能靠警卫自己冲近战 ✗ | **按枪的 `idealRange` 逼近** ✓、太近就后退 ✓、`TACTICAL` 找掩体 ✓、`COWARD` 惊惶 ✓、点射/间歇 ✓ |
| 射速链/扣弹/音效 | 手写 ✗ | `MobGunFire`（§82.8 ✓）✓ |
| 与其它枪手一致性 | 两套实现 ✓ 永远有分叉风险 ✗ | **同一套** ✓ |

落地：`GuardGunAttackGoal` 现在只有 **15 行** ✓ —— `extends GunAttackGoal<PathfinderMob>` ✓，
只做两件事：选性格（`AIType.TACTICAL` ✓）与把准度设成配置里的 `common.compat.guard_gun_accuracy` ✓
（`accuracyModifier` 是 `protected` ✓，子类可直接改 ✓）。自己的节奏/换弹/走位代码**全部删除** ✓。

### 82.9.2 还差一块：持枪时**不近战**
`GunAttackGoal` 在枪的理想射程上打 ✓，但 `GuardMeleeGoal` 只要"有活的目标"就会跑 ✓，
两边都调 navigation ⇒ 近战那条**每刻都赢** ✗ ⇒ 又会冲进去 ✗。所以新增**唯一一处改动 GV 行为**的 mixin ✓：
`mixin/common/compat/guardvillagers/GuardMeleeGoalMixin` ✓ —— `@Pseudo` 打进
`Guard$GuardMeleeGoal.canUse` ✓，**只在警卫手上是 `GunItem` 时**返回 false ✓（枪一丢，近战立刻回来 ✓），
其余 GV 目标一概不动 ✓。这是上游 1.21.1 那条线的做法（`GuardMeleeGoalMixin`）✓。
* 这个 mixin 点到了 GV 的类名 ✓ ⇒ **必须在 `MixinPlugin` 里门禁** ✓（没有 GV 就跳过 ✓）：
  `shouldApplyMixin` 里按 `top.ribs.scguns.mixin.common.compat.guardvillagers.` 前缀返回
  `isGuardVillagersInstalled` ✓，**其它一律 true** ✓（§8.7 那次"门禁把全部 mixin 关掉"的教训 ✓）。
* **踩坑（记下来 ✓）**：第一版把探测放在 `acceptTargets` 里 ✓ ⇒ Mixin 读门禁时**它还没跑** ✗ ⇒
  守卫 mixin **静默没被应用** ✗（探针里 `GuardMeleeGoal(p=3)` 照样 RUNNING ✓ 就是证据 ✓）。
  已改成在 `onLoad` 里探测 ✓ + 在 `shouldApplyMixin` 里**兜底重探一次** ✓（不依赖调用顺序 ✓）。
* `tools/audit_mixin_plugin_gate.py` 也顺势升级 ✓：以前只认"全局门禁" ✓，现在能识别**按前缀收窄的门禁** ✓，
  并要求该前缀下**确有 mixin 引用被门禁的前置** ✓（否则报错 ✓）——本轮实测输出：
  `shouldApplyMixin returns the gate field 'isGuardVillagersInstalled' for the prefix '...guardvillagers.'`
  + `mixins that reference the gated dependency: GuardMeleeGoalMixin.java, GuardProjectileHitMixin.java` ✓。

### 82.9.3 验收与**未验证**（说清楚 ✓）
* 已改动的代码本身通过全部门禁 ✓：`javac` 0 ✓（1006 文件 ✓，探针已删 ✓）、**30 个审计全 0** ✓、
  `verify_installed_jar` **189/189** ✓（新增：`GunAttackGoal.class` 不得含 `setFlags` ✓、
  必须引用 `MobGunFire` ✓、守卫近战 mixin 随包且列在 mixin 配置里 ✓）、已安装 ✓（`19411182` 字节 ✓，备份 `.bak-002750` ✓）。
* 审计规则也跟着改 ✓：警卫目标**必须 `extends GunAttackGoal`** ✓ 且必须覆盖 `accuracyModifier` ✓；
  `GunAttackGoal` **必须**走 `MobGunFire` ✓、**不得**自己 `performGunAttack`/扣弹 ✓、**不得** `setFlags` ✓；
  近战 mixin 必须存在 ✓ 且在 mixin 配置里 ✓。
* **实测到什么程度** ✓：干净环境（`-PnoIntegrationRuntime=true` + `run/mods` 放 GV ✓）里跑到过
  `guard armed with scguns:saketini: idealRange=30.0 minRange=3.0 followRange=19` ✓、
  `GuardGunAttackGoal(p=2)` RUNNING ✓、**距离稳定在 6.8 格**（不再贴脸 ✓）、有开火 ✓；
  但"近战被正确抑制"这一条**没跑完** ✗（那一轮 mixin 还没生效 ✓，修好门禁顺序后 dev 环境
  又撞上 prometheus / Curios 那两个坑 ✗，见 §9.0 ✓）。
  ⇒ **请玩家进游戏看一眼**：持枪警卫应当在**枪的射程上**开火、不再贴脸（枪一丢就会恢复近战 ✓）
  危险 ✓；若仍冲近战，就是近战 mixin 没生效 ✓，把 `logs/latest.log` 给我 ✓。

* **未验证** ✓：真人存档里警卫的自然刷新与手感 ✓（装备/AI/友伤/节奏都已在专用服务器上实测 ✓）；
  以及"**警卫该不该近战**" ✓ —— 本轮选择"持枪时由枪手目标压住近战" ✓（上游是 mixin 禁掉 ✓）；
  玩家若想要枪托近战 ✓，把优先级 2 改回 3 并去掉压制即可 ✓。


## 82.10 玩家报"geckolib 注入失败？"——真凶是 mixin **准备阶段就加载了 `LivingEntity`**（已修 ✓，已实测 ✓）

### 82.10.1 现象：崩溃报告指着 GeckoLib，其实与 GeckoLib 无关
* 崩溃信息：`MixinTargetAlreadyLoadedException: target net.minecraft.world.entity.LivingEntity was loaded too early`
  ✓（`LivingEntity` 一旦在 mixin **准备**阶段被加载 ✓，之后**任何**往它注入的 mixin 都会失败 ✓，
  所以报告里的"肇事 mod"往往是**下一个**受害者 ✓ —— 第一次怪 GeckoLib ✓，第二次怪 Curios ✓）。
* 关键认知 ✓：**`@Shadow` 字段与 `@Shadow` 方法签名里的类型，是在 mixin 准备阶段解析的** ✓。
  只要某个 mixin `@Shadow protected PathfinderMob mob;` ✓，`PathfinderMob → LivingEntity` 就被提前加载 ✓，
  与这个 mixin 自己注不注入无关 ✓；而**方法体里**的类型引用是惰性的 ✓，不触发提前加载 ✓。

### 82.10.2 两个真凶
1. `mixin/common/compat/guardvillagers/GuardMeleeGoalMixin.java` 里有 `@Shadow protected PathfinderMob mob` ✗。
2. `mixin/MixinPlugin.java` 用 `Class.forName("tallestegg.guardvillagers.common.entities.Guard")` 探测前置 ✗
   —— `Guard extends PathfinderMob` ✓，于是准备阶段又把 `LivingEntity` 拉了起来 ✗。

### 82.10.3 修法
* 近战 mixin 改成**纯反射** ✓：`findMobField` 沿父类链找 `mob` 字段 ✓、`readMainHand` 调 `getMainHandItem` ✓，
  一个实体类型的 `@Shadow` 都不留 ✓。
* `MixinPlugin` 改成查 `net.neoforged.fml.loading.LoadingModList.isModLoaded("guardvillagers")` ✓
  （`onLoad` 探一次 ✓ + `shouldApplyMixin` 里懒重探 ✓），**失败即放行**（fail open ✓）。
  仍然只 gate `top.ribs.scguns.mixin.common.compat.guardvillagers.` 前缀 ✓（不得把整个 mixin 配置 gate 掉 ✓，见 §9 那条 0.5.5 回归 ✓）。
* 审计补齐 ✓：`audit_mixins.py` 新增"`@Shadow` 字段的类型不得是实体类"✓（按父类链与已知实体类名判断 ✓，
  且**去注释**后匹配 ✓ —— 上一轮就是被注释里的 `@Shadow` 示例坑出假阳性 ✓）。

### 82.10.4 实测与另一个崩溃
* 实测 ✓：启动无 FATAL ✓，两个警卫 mixin 都 `Mixing ... into` ✓，服务器到 `Done` ✓。
* 玩家给的另一个崩溃 `crash-2026-09-27_00.03.19-client.txt` **与本 mod 无关** ✓：是 Iris/Sodium
  （`Mod with id iris not found in ModList`）✓。


## 82.11 霰弹枪卡顿第一刀：**逐颗弹丸的内联 `tick()`**（已修 ✓；但"卡顿已解决"这句本轮**不能**说 ✓）

### 82.11.1 定位
* 两条开火路径都在**循环里**对每颗弹丸调 `projectileEntity.tick()` ✗：
  玩家路径 `ServerPlayHandler.fireProjectiles` ✓、mob 路径 `AIGunEvent.performGunAttack` ✓。
* 一次 `scguns:boomstick`（26 颗 ✓）就是**26 次完整弹丸 tick**（方块/实体射线 ✓、碰撞 ✓、命中效果 ✓）
  全塞在封包处理里 ✓ ⇒ 只影响**多弹丸**武器 ✓ ⇒ 玩家说的"**只有霰弹枪卡**" ✓ 完全对得上 ✓。

### 82.11.2 修法
* 删掉两处内联 `tick()` ✓：弹丸在**下一个游戏刻**由关卡正常 tick ✓（晚一刻，游戏内看不出来 ✓）。

### 82.11.3 冷/热测量：**必须说清楚这次数据的分量** ✓
* **冷**测量 ✓（首调用 ✓，类加载占大头 ✓）：boomstick 41 ms → 33 ms ✓；分解 factory 0.02 / create 1.2 /
  setWeapon 0.02 / setDamage 0.2 / spawn 0.6 / tick 4.0（ms）✓ —— 但**分解合计只有 9.7 ms ✓，总耗时 32.7 ms ✓**，
  差额全在"第一次跑这段代码"上 ✓。
* **热**测量那次写错了 ✗：清的是 `player.getCooldowns()` ✗ 而不是 `ShootTracker` ✗，
  8 发里 7 发被冷却拦掉 ✓ ⇒ `avg 0.01 ms` ✓ **无意义** ✗。
* ⇒ 所以 §82.11 能声称的只有"**逐颗内联 tick 已删除**" ✓；**不能**声称"卡顿已解决" ✓。

### 82.11.4 顺手排除掉的一条（读代码 ✓，非测量）
* 每颗弹丸的生成包里**不含枪械物品** ✓：`ProjectileEntity.defineSynchedData` 是**空的** ✓；
  `S2CMessageBulletTrail.encode` 每次开火只写**一次** `ItemStack` ✓（每颗只写 28 字节 ✓）。
  ⇒ 网络侧**不是**按弹丸数线性膨胀 ✓，不是卡顿主因 ✓。


## 82.12 卡顿的真凶之一：弹道拖尾**每帧画三遍**，而且每颗弹丸**各刷一次批次**（已修 ✓，门禁全绿 ✓，实测**交给玩家** ✓）

### 82.12.1 先说证据链：玩家给的 spark 链接**已经失效** ✗
* `https://spark.lucko.me/HixBGLnvA4?raw=1` → **`err: 404 - Not Found`** ✓（这是 spark 自己数据端的回复 ✓）；
  `bytebin.lucko.me/HixBGLnvA4` → 404 ✓。
* 之前那个 `http=200` 的 HTML **什么都不能证明** ✗：它只是 SPA 外壳 ✓ —— 随便编一个 id
  （`ZZZZZZZZZZ`）返回**一模一样**的 5713 字节 ✓。
* ⇒ 本轮**不靠**那份 profile ✓，改为**读代码 + 补审计** ✓（结论见下 ✓，全是结构性的、可复算的 ✓）。

### 82.12.2 三处缺陷叠加，且**都按"每颗弹丸"放大**（所以只有霰弹枪卡 ✓）
1. **重复注册** ✗：`ScorchedGuns:198` 与 `ClientHandler:425` 各 `register(BulletTrailRenderingHandler.get())` 一次 ✓
   ⇒ NeoForge 每个 `@SubscribeEvent` **一次注册执行一次** ✓ ⇒ `onClientTick` 每客户端刻跑**两遍** ✓
   ⇒ 每条拖尾 `age++` 与 `position += motion` 各跑两遍 ✓ ⇒ **拖尾寿命只有配置值的一半** ✗、
   而且"拖尾跟着弹丸飞"的观感也会偏 ✓。
2. **两个渲染 hook** ✗：同一个处理器**还**订阅了 `RenderLevelStageEvent.AFTER_PARTICLES` ✓，
   而 `mixin/client/LevelRendererMixin` **也**直接调 `render()` ✓ ⇒ 每条拖尾每帧画 **2 遍** ✓；
   叠加第 1 条 ⇒ 每帧 **3 遍** ✗。
3. **逐条拖尾的重建与刷批** ✗：`render()` 循环里对每条拖尾都
   ① 新建 `RenderType.energySwirl(...)` ✓（`RenderType.create` 每次都 new 一个 `CompositeType` ✓
   和整套 `CompositeState`/state shard ✓，**没有缓存** ✓，见 `.refs/nf-src` 的 `RenderType.java:914` ✓）、
   ② `String.format` + `ResourceLocation.parse` 拼纹理路径 ✓、③ **在循环内** `endBatch()` ✓
   ⇒ 每帧 26 次绘制调用 ✓ + 26 个新建 RenderType/BufferBuilder ✓；乘上前两条 ⇒ 每帧 **78 次** ✗。
* 对照 ✓：隔壁 `TurretBulletTrailRenderingHandler` **从不**逐条刷批次 ✓（整帧一次 ✓）
  ⇒ 炮塔拖尾这条路本来就是对的 ✓ —— 这本身就是"弹道拖尾写法是历史遗留"的旁证 ✓。

### 82.12.3 "两个 hook 画在不同坐标空间"？—— **不是** ✓（这条必须查证，否则删错 hook 会改观感）
* 读 `.refs/nf-src/net/minecraft/client/renderer/LevelRenderer.java` ✓：
  关卡 PoseStack 就是 `new PoseStack()` ✓（第 **1006** 行 ✓），相机**位移**是**逐实体减掉**的 ✓
  （`renderEntity(entity, d0, d1, d2, ...)` ✓），`renderLevel` 里**没有任何** `posestack.mulPose` ✓；
  `dispatchRenderStage` 各阶段传的也是**同一个** stack ✓（1052 / 1124 / 1192 / 1210 行 ✓）。
* ⇒ mixin 里那个 `new PoseStack()` 与事件里拿到的栈**等价** ✓（mixin 的注释本来就断言了这点 ✓，现在有源码证据 ✓）
  ⇒ 事件那两遍**纯属重复** ✓，删掉**不改变观感** ✓。

### 82.12.4 修法
* **只留一个渲染 hook** ✓：保留 `LevelRendererMixin` ✓（它本来就是画对的那一个 ✓），删掉 `onRenderLevelStage` ✓。
* 删掉 `ScorchedGuns` 里那次**重复注册** ✓（保留 `ClientHandler.setup()` 那次 ✓）。
* 按**弹丸实体类型**缓存纹理 `ResourceLocation` 与 `RenderType` ✓（`RenderType.energySwirl` 对同一纹理是纯函数 ✓）
  ⇒ 一次霰弹的 26 条拖尾**共用同一个** RenderType ✓ ⇒ **同一个 buffer** ✓。
* `endBatch()` 从循环内**移到循环外** ✓（整帧一次 ✓）⇒ 26 颗：**每帧 1 次**绘制调用 ✓、**1 个** RenderType ✓。
* 炮塔拖尾 ✓：纹理是常量 ✓ ⇒ 提升为 `static final RenderType` ✓（`GunRenderType` 早就是这种写法 ✓，是本病历里的既有约定 ✓）。

### 82.12.5 防复发：审计缺口才是这次漏掉的**真正原因** ✓
* `tools/audit_bus_registrations.py` ✓：重复注册以前只是**打印提示** ✓、**退出码 0** ✓
  ⇒ 改成**阻断** ✓（计入 `problems` ✓）。
* `tools/audit_duplicate_registrations.py` ✓：只认 `new X()` / `X.class` ✗，**不认识 `X.get()`** ✗
  —— 而 `X.get()` 正是本 mod 到处都是的单例写法 ✓ ⇒ 补上 ✓、重复即**失败** ✓、并加 `--selftest`
  （对 `5b53ff4` **必须**失败 ✓）。
* **新增** `tools/audit_trail_render.py` ✓，规则：
  ① 每条拖尾渲染器**只能有一个** hook ✓（事件与 mixin 不得并存 ✓，也不得"一个都没有" ✓）；
  ② 同一处理器**不得**注册多次 ✓；③ `endBatch()` **不得**出现在"逐条拖尾循环之内"✓
  **或它所调用的方法里** ✓（会跟三层调用 ✓ —— 本轮的真凶恰恰不在循环文本里 ✓，而在被调用的 `renderBulletTrail` 里 ✓）；
  ④ 任何 `render*` 方法里**不得**新建 RenderType ✓；⑤ `getTexture` **必须**走缓存 ✓。
  `--selftest` 对 `5b53ff4` 报 **6 条** ✓（含"两个 hook 并存"✓、"注册 2 次"✓、"循环内刷批"✓、"每次新建 RenderType"✓、"纹理没缓存"✓）。
* 写这条审计时**自己踩的坑** ✓（记下来，同类审计都要防 ✓）：一开始用 `/\*.*?\*/` 去注释 ✗，
  而 `ScorchedGuns` 的注释里有个资源 glob `.../*.json` ✓ ⇒ 正则把 `/*` 当块注释起始 ✓，
  **吞掉了后面一百行** ✓（包括要检查的那行注册 ✓）⇒ 审计对真问题视而不见 ✓。
  修法 ✓：一次扫描同时处理**行注释 / 块注释 / 字符串字面量** ✓（保留长度与行号 ✓）。

### 82.12.6 验收
* **31 个审计全 0** ✓（新增 1 个 ✓：`audit_trail_render.py` ✓）；`verify_installed_jar` **189/189** ✓；
  已安装 ✓（`19412068` 字节 ✓，备份 `.bak-201538` ✓）。
* 结构上的算术是**确定的、可复算的** ✓：3 遍 → **1 遍** ✓；26 次刷批 → **1 次** ✓；
  26 个 RenderType → **1 个** ✓；拖尾寿命从"一半"回到**配置值** ✓。

### 82.12.7 **未实测**（说清楚 ✓，并说明为什么）✗
* 帧时间数字**这一轮没拿到** ✗。为它准备的临时探针 ✓（`debug/TrailProbe` ✓：在"旧写法 = 逐条新建 + 逐条刷批"
  与"新写法 = 语义相同的缓存 + 整帧一次刷批"之间**自动交替** ✓，统计"有拖尾的那些帧"的平均/最大毫秒与拖尾数 ✓）
  必须**客户端真的进世界并挨一发霰弹** ✓，而两次尝试都在"客户端刚进服后 5 秒内"被外部关掉 ✗
  （客户端日志 `Stopping!` ✓、服务器 `BUILD SUCCESSFUL` ✓，两个 JVM 同时退出 ✓），拿不到可用样本 ✓。
  探针**已删除** ✓、**未进入发布 jar** ✓（`build.gradle` 里为验证加的两行 `programArgument` 也已还原 ✓，
  `git diff build.gradle` 为**空** ✓）。
* **玩家决定：这类实测玩家自己上手** ✓（"测试这类东西直接让我自己上手测试" ✓）
  ⇒ 本轮**改为交给玩家验收** ✓，需要看的只有两件事 ✓：
  1. **霰弹枪开火还卡不卡** ✓（`boomstick` / `callwell` 这类多弹丸枪 ✓；对比上一版 ✓）。
  2. **弹道拖尾仍然正常显示** ✓ —— 保留的 hook 本来就是**之前就在画**的那一个 ✓，
     几何体、矩阵、纹理一字未改 ✓，所以这条是低风险 ✓；顺带能看到"拖尾活得比原来久" ✓
     （原来被双份 tick 折半 ✓）。
* **仍未解决 / 待办** ✓（不在本节范围内 ✓）：炮塔在**不装 Sable** 时崩溃 ✗（§82.13 待办 ✓）、
  警卫 AI 套用 1.21.1 移植版那条 ✓；若霰弹枪仍卡 ✓，请给一份**新的** spark 链接 ✓
  （旧链接的 payload 已 404 ✓）或本地 `.sparkprofile` ✓。


## 82.13 玩家实测反馈：**拖尾"很挡视野"，之前是好的**（已修 ✓，旋钮已交给玩家 ✓）

### 82.13.1 根因：旧的"好看"是 §82.12 那个 bug 的副产物 ✓（这条必须讲清楚 ✓）
* §82.12 删掉了重复注册 ⇒ 拖尾从"**每客户端刻走两格**"变成"每刻走一格" ✓。两件事同时改变 ✓：
  1. **存活时间**：`age` 也从每刻 +2 变成 +1 ✓ ⇒ 以前实际只活 `life/2` ✓，现在活满 `life` ✓。
  2. **位置**：以前每刻走两格 ⇒ 光束跑到弹丸**前方 2 倍距离**处 ✓（常常已经埋进墙里/飞出视野 ✓），
     现在**贴着弹丸**走 ✓（这才是设计意图 ✓）。
* 于是"以前不挡视野"= 光束**跑过头 + 半寿命** ✓ —— 是 bug 造成的观感 ✓，不是修出来的问题 ✓。
  但**位置修正是对的**（拖尾就该跟着弹丸 ✓），所以本轮**不恢复错位** ✓，改为**把观感做成可调** ✓，
  并把默认值设回玩家习惯的时长 ✓。

### 82.13.2 数值（可复算 ✓，霰弹枪为什么最明显 ✓）
* `scguns:boomstick`：`projectileAmount 26` ✓、`life 25` ✓、`speed 5.0` ✓、`trailThickness 0.5` ✓。
* 渲染器：`speedFactor = max(1, speed*0.4) = 2` ✓ ⇒ `size = 30 * 0.5 * 2 = 30`（局部单位 ✓）
  ⇒ 光束长 `(1+30+1) * 0.05625 ≈ **1.8 格**` ✓、截面约 0.11 格 ✓。
* ⇒ 一发 = **26 条 1.8 格光束** ✓；存活 12.5 tick（旧 ✓）→ 25 tick（§82.12 后 ✓）
  ⇒ 同一时刻屏幕上的光束数量**接近翻倍** ✓（开火间隔 `rate 7` ✓）；`callwell` 是 18 颗 / `life 45` ✓ 更久 ✓。

### 82.13.3 修法：两个客户端旋钮 ✓（默认值 = 玩家习惯的时长 ✓）
* 新增 `Config.CLIENT.display.bulletTrailLifeMultiplier` ✓（默认 **1.0** ✓，范围 0.05–2.0 ✓）——
  见 §82.13.6：真正解决"挡视野"的是打开火延迟，所以这条恢复成"活满 `life`" ✓。
* 新增 `Config.CLIENT.display.bulletTrailLengthMultiplier` ✓（默认 **1.0** ✓，范围 0.1–4.0 ✓）——
  渲染器按它缩放光束长度 ✓（`size *= 倍率` ✓）。
* 两处都在**纯客户端**路径上 ✓，用 `Config.clientOr(...)` 读取 ✓（沿用 §81 的规矩 ✓，
  `audit_client_config_side.py` 保持 0 问题 ✓）。
* **顺带查清一条死配置** ✓：每把枪 JSON 里的 `trailLengthMultiplier`（`boomstick` 写的是 `2.0` ✓）
  **从来没被渲染器读过** ✓ —— `BulletTrail`/消息里存了 ✓、`BulletTrailRenderingHandler` 里一次都没用 ✓。
  本轮**没有**把它接上 ✓：接上会让光束变 **2 倍长** ✓，与玩家诉求正好相反 ✓。
  可用的旋钮是新加的客户端倍率 ✓。

### 82.13.4 玩家怎么调（已交付 ✓）
* 配置文件：实例的 `config/scguns-client.toml` ✓ 的 `[display]` 段 ✓：
  `bulletTrailRenderDelay`（默认 **1** ✓，见 §82.13.6 ✓）、
  `bulletTrailLifeMultiplier`（默认 1.0 ✓）、`bulletTrailLengthMultiplier`（嫌光束太长 → `0.5` ✓）。
* 改完重启游戏生效 ✓。

### 82.13.5 验收
* **31 个审计全 0** ✓（含 `audit_client_config_side.py` ✓）；`verify_installed_jar` **194/194** ✓
  （新增 5 条 ✓：渲染器仍用 `energySwirl` ✓、渲染器**不再**订阅 `RenderLevelStageEvent` ✓、
  配置项存在于 `Config$Display` ✓、接收端折算 `life` ✓、渲染端缩放长度 ✓）；
  `javac` 0 ✓、`build` ✓、已安装 ✓（`19412769` 字节 ✓，备份 `.bak-202613` ✓）。

### 82.13.6 玩家给出真正的规则：**开火后 10 tick 不渲染拖尾** ✓（这才是病根 ✓）
* 玩家第二次反馈把方向说清楚了 ✓："**拖尾直接在玩家背后出现，直接从玩家摄像头穿过去**" ✓。
  结合渲染几何 ✓（光束是从拖尾位置沿弹丸方向**向后**延伸 `1+size` 个局部单位 ✓）：
  ⇒ 弹丸还在枪口时 ✓，这条挂在它**后面**的光束正好落在**玩家自己的摄像头**上 ✓
  ⇒ 于是它横穿屏幕 ✓ —— 这正是"挡视野" ✓。
* **为什么以前没这问题** ✓：§82.12 之前的重复注册让拖尾每刻走两格 ✓，开火后**第一帧**光束就已被甩到 10 格外 ✓
  （`boomstick` speed 5 ✓）⇒ 你根本没机会看到它 ✓。位置修正后它老老实实跟着弹丸 ✓，于是这段被暴露出来 ✓。
* **修法（按玩家规则 ✓）**：新增 `Config.CLIENT.display.bulletTrailRenderDelay` ✓（范围 0–40 ✓）；
  `renderBulletTrail` 在 `trail.getAge() < 延迟` 时**直接不画** ✓（`age` 就是从收到开火封包起算的客户端刻数 ✓）。
* **默认值由玩家实测选定 ✓**：第一版取 **10** ✓（保守 ✓），玩家进游戏实测后给出结论 ✓：
  "**拖尾延迟渲染 1tick 是最合适的**" ✓ ⇒ 默认改为 **1** ✓ ——
  只盖住"开火那一帧"（光束正好压在摄像头上那一下 ✓），不再把弹丸还在你面前的那段时间也一起藏掉 ✓。
* **一个必须处理的边界** ✓：有 **两把枪的拖尾寿命短于这个延迟** ✗ ——
  `inquisitor`（`life 8` ✓）、`spitfire`（`life 10` ✓）⇒ 硬套 10 tick 会把它们的拖尾**整个抹掉** ✗。
  所以 `renderDelay()` 会夹一下 ✓：`min(配置值, max(0, maxAge - 4))` ✓ ——
  拖尾**至少保留 4 个可见刻** ✓（`inquisitor` → 延迟 4 ✓，`spitfire` → 6 ✓，`boomstick` → 10 ✓）。
  为此给 `BulletTrail` 加了 `getMaxAge()` ✓。
* **炮塔拖尾不加延迟** ✓：摄像头不在炮塔枪口上 ✓，它的光束永远不会穿过玩家摄像头 ✓（`TurretBulletTrailRenderingHandler` 未改 ✓）。
* 延迟值每帧只读一次 ✓（`render()` 里读好后传下去 ✓），不是每条拖尾读一次 ✓。
* **验收（本节）** ✓：**31 个审计全 0** ✓；`verify_installed_jar` **197/197** ✓
  （本节新增 4 条 ✓：`bulletTrailRenderDelay` 是客户端配置项 ✓、渲染器引用它 ✓、
  `BulletTrail` 暴露 `getMaxAge` ✓）；`javac` 0 ✓、`build` ✓、
  已安装 ✓（`19413256` 字节 ✓，备份 `.bak-204155` ✓，默认 1 tick 那版 ✓）。
* **玩家实测结论（已落地 ✓）**：延迟 **1 tick** 最合适 ✓ —— 这是玩家自己试出来的值 ✓，
  以后要改动它就是**重新决策** ✓，不是随手调参 ✓。
* **仍未做**（等玩家决定 ✓）：若还嫌多 ✓，可选"只给多弹丸枪的前几颗弹丸画拖尾" ✓（26 条 → 3~5 条 ✓）。


## 82.14 警卫 AI：套用"之前的 1.21.1 移植版"（玩家指定 ✓；客户端持枪动画**不做** ✓）

### 82.14.1 参照物与逐条对齐 ✓
* 玩家指的参照版 ✓：`E:\mod\SG2-1.21\ScorchedGunsNeoforge-main` ✓（它的警卫兼容共 7 个文件 ✓）。
* 对齐结果 ✓：

| 参照版 | 我们（§82 起） | 本轮处理 |
|---|---|---|
| `GuardGunAIMixin`：`performRangedAttack` 持枪时取消 ✓ | 缺 ✗ | **移植** ✓（`GuardRangedAttackMixin`） |
| `GuardGunnerEquipmentMixin`：`Mob.canReplaceCurrentItem` 允许枪替换非枪 ✓ | 缺 ✗ | **移植** ✓（`GuardEquipmentMixin`，**收窄到警卫** ✓） |
| `GuardKickGoalMixin`：持枪也能踹 ✓ | 缺 ✗ | **移植但修正** ✓（见 §82.14.3 ✓） |
| `GuardGunAIMixin`：`registerGoals` TAIL 里加目标 ✓ | 我们在装备时加 ✓ | **不加** ✓（见 §82.14.2 ✓），改为在 `reassessWeaponGoal` 里给警卫分流 ✓ |
| 它自己那套 `GuardGunAttackGoal`（独立 239 行） ✓ | 我们的 `GuardGunAttackGoal extends GunAttackGoal`（15 行） ✓ | **不换** ✓（见 §82.14.2 ✓） |
| 客户端 `GuardModelGunPoseMixin` / `GuardEntityHandleEventMixin` / `GuardAnimationHandler` ✓ | 无 ✓ | **不做** ✓ —— 玩家明确："客户端持枪动画不用做，那个动画是有问题的" ✓ |

### 82.14.2 为什么**不**用它那套 AI 类（三条都是我们刚修过的坑 ✓）
* 它的构造器里 `this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK))` ✓ —— 这正是 §82.7 的病根 ✓：
  枪手目标一旦占住 MOVE|LOOK ✓，GV 自己的近战/巡逻/回村/开门/闲逛目标全部**无法启动** ✓。
* 它的 `fireGun` 里对每颗弹丸 `projectile.tick()` ✓ —— 这正是 §82.11 的病根 ✓（一发 26 颗 = 26 次完整 tick ✓）。
* 它的射速是 `getFireRate = max(1, rate / 50)` ✓ —— 这正是 §82.6 的病根 ✓（把 0.20.1 的"毫秒"当 tick 用 ✓）。
* 所以本轮只搬**行为**（上面三条 ✓），AI 仍是我们那条：警卫用**本体 `GunAttackGoal`** ✓ + 共用开火管线 `MobGunFire` ✓ + 不占旗标 ✓（§82.8/§82.9 ✓，也是玩家当时要的 ✓）。
* `registerGoals` 注入**也没照搬** ✓：我们的目标在**构造时**要拿到枪的物品栈 ✓（用来取这把枪的 idealRange ✓）。
  照搬会在警卫**还没枪**时构造它 ✓ ⇒ 射程被钉死在默认的 15/8 ✓，而且 `hasGunAttackGoal` 之后会认为
  "已有目标"✓ 而**拒绝**装正确的那一个 ✗。改为 ✓：`reassessWeaponGoal` 里给警卫分流 ✓ ——
  用**手里那把真枪**构造 `GuardGunAttackGoal` ✓，并且用 `resetFollowRange` 而**不是** `extendFollowRange` ✓
  （否则被命令/别的 mod 发枪的警卫会拿到掠夺者的 64 格追击范围 ✓，跑到村外去 ✓，§82 的老问题 ✓）。

### 82.14.3 踹击：参照版的写法会**刷踹** ✗，已按 GV 原逻辑重写 ✓
* 反编译 GV ✓ `Guard$KickGoal.canUse` 的实际条件 ✓（逐条核对字节码 ✓）：
  `target != null` ✓ && `distanceTo(target) <= 2.5` ✓ &&
  **`getMainHandItem().getItem().useOnRelease(...)` == true** ✓ && `!isBlocking()` ✓ && `kickCoolDown == 0` ✓。
* 第三条是关键 ✓：`Item.useOnRelease` 对**弩**和**三叉戟**为 true ✓ —— GV 的"踹"本来就是"拿着弩被贴脸就踹" ✓。
  **枪既不是弩也不是三叉戟** ✓ ⇒ 持枪警卫**永远踹不了** ✗ ⇒ 参照版那个 mixin 确实必要 ✓（我们缺 ✓）。
* 但参照版是直接把整个判断**替换**成 `!isBlocking()` ✓ ⇒ 把 `kickCoolDown == 0` 一起丢了 ✗
  ⇒ 只要目标待在 2.5 格内，警卫**每刻都能踹** ✗ —— 比原问题更糟 ✓。
* 我们的写法 ✓：只放宽"手里是弩"这一条 ✓，GV 的其余四条**逐条保留** ✓（含冷却 ✓）。
  冷却字段读不到时（别的 GV 版本改了名 ✓）⇒ **不动** ✓，把决定权还给 GV ✓（fail-safe ✓）。

### 82.14.4 装备：参照版改了**全游戏所有 mob** ✗，我们收窄到警卫 ✓
* 它的 `GuardGunnerEquipmentMixin` 打在 `Mob.class` 上且**没有任何实体判断** ✓
  ⇒ 为了一个可选 mod 的警卫 ✓，把**所有 mob** 的换装规则都改了 ✓。
* 我们保留 `@Mixin(Mob.class)` ✓（已核实 ✓：GV 的 `Guard` **覆写了 `setItemSlot`** ✓ 但**没有覆写
  `canReplaceCurrentItem`** ✓ ⇒ 注入在 `Mob` 上对警卫同样生效 ✓），但加了 `GuardVillagersCompat.isGuard` 判断 ✓。
* 另外它不是必需的 ✓（§82 本来就有"被 GV 换掉就补回来"的钩子 ✓），但让**枪赢下装备判定**更省事 ✓，
  也是玩家看到的样子 ✓（枪根本不会被换走 ✓）。

### 82.14.5 顺手补掉的一个**审计缺口** ✓（这才是这条规则一直没被发现的原因 ✓）
* `audit_mixins.py` 里"回调参数必须与目标方法匹配"的检查 ✓ 用的是 `(\w+)` 取方法名 ✓ ——
  而本项目的注入方法名一律是 **`scguns$Something`** ✓ ⇒ `\w` **不匹配 `$`** ✗
  ⇒ 这条检查**从来没有真正匹配过任何一个注入方法** ✗（静默空转 ✓）。已改为 `[\w$]+` ✓。
* 新增规则 ✓（把 §82.10 的教训推广到**外部目标**的 mixin ✓）：`@Mixin(targets = "...")` 的注入方法
  **签名里不得出现实体类型** ✓（`CallbackInfo` 之外不要写 `LivingEntity`/`Mob`/... ✓），因为签名和
  `@Shadow` 字段一样是在 mixin **准备阶段**解析的 ✓。**做了反向验证** ✓：故意把
  `GuardRangedAttackMixin` 的注入方法改成带 `LivingEntity` 参数 ✓ ⇒ 审计报 BROKEN 并退出 1 ✓；
  改回 ⇒ 0 ✓。

### 82.14.6 踩到的坑（记进 §9.0 ✓）
* 反向验证时用 PowerShell `[System.IO.File]::WriteAllText($p, $text, [Text.Encoding]::UTF8)` 还原文件 ✓
  ⇒ **PowerShell 的 UTF8 编码默认写 BOM** ✗ ⇒ 编译报 `illegal character: '\ufeff'` ✓、
  `BUILD FAILED` ✓ —— 而且当时的 `verify_installed_jar` 拿的是**旧 jar** ✓（install 在 build 失败后仍跑了 ✓），
  于是新加的检查报 FAIL ✓，看起来像"功能没生效" ✓，其实是文件被 BOM 毒了 ✓。
  已剥离 BOM ✓ 并全仓扫描确认无残留 ✓。**教训：改 Java 源文件用 `edit`/`write` 工具，别用 PowerShell 写回** ✓。

### 82.14.7 验收与**未实测** ✓
* **31 个审计全 0** ✓（`audit_guard_compat.py` 新增 12 条规则 ✓、`audit_mixins.py` 新增外部签名规则 ✓）；
  `verify_installed_jar` **204/204** ✓（新增 7 条 ✓：三个新 mixin 随包 ✓ 且列在 mixin 配置里 ✓、
  踹击 mixin 必须含 `kickCoolDown` ✓、装备 mixin 必须含 `isGuard` ✓、兼容类必须有 `isHoldingGun` ✓）；
  `javac` 0 ✓、`build` ✓、已安装 ✓（`19417719` 字节 ✓，备份 `.bak-205020` ✓）。
* **未实测** ✗（交给玩家 ✓，按玩家的意思这类实测自己上手 ✓）：请重点看四条 ✓ ——
  ① 持枪警卫**不再出现弩的射击/装填**动作 ✓；② 贴脸（≤2.5 格）时会**踹** ✓ 且有节奏（不是每刻 ✓）；
  ③ 枪**不会被 GV 自己的装备换走** ✓（或最多一瞬间就回来 ✓）；
  ④ 用命令给警卫发枪时 ✓ 它用**枪的射程**打 ✓、**不会**跑出村子老远 ✓。


## 82.15 玩家推翻 §82.9：**独立警卫 AI 要移植**（玩家："scgun 自带的枪手 ai 智商很低" ✓）

### 82.15.1 为什么"智商低"——那不是代码笨，是**它不许动** ✓
* §82.9 把警卫切到本体 `GunAttackGoal` ✓（当时玩家要的是"自己的枪手 ai 从来没被调用" ✓），
  并按 §82.7 把那套 AI 的 `MOVE|LOOK` 旗标**去掉** ✓、把移动交还给 GV ✓。
* 后果 ✓：`GunAttackGoal` **内部的**接近/后撤/找掩体全靠 `getNavigation()` ✓，而不占旗标 ⇒
  GV 自己的目标（巡逻 ✓、回村 ✓、闲逛 ✓）与它**共用**同一个 navigation ✓ 并且把那一次移动**抢走** ✓
  ⇒ 警卫**该退不退、该压不进** ✓ 站在哪儿就在哪儿开枪 ✓ —— 玩家看到的"智商低" ✓ 正是这个 ✓。
* 结论 ✓：**要自己走位的战斗 AI，就必须占住移动** ✓ —— 香草自己的 `MeleeAttackGoal` 也是如此 ✓
  （GV 的 `GuardMeleeGoal` 就是 extends 它 ✓）。所以本轮**有意**恢复 `MOVE|LOOK` ✓，
  但**只在有目标、且手里是枪时才占用** ✓：目标一没、枪一丢，这个目标立刻结束 ✓，
  警卫的巡逻/回村/开门/闲逛**立刻恢复** ✓。

### 82.15.2 移植的决策逻辑（来自参照版 ✓）
* **卡射程** ✓：进到**这把枪自己的 `idealAttackRange`** 就停下 ✓（参照版是写死的 15 格 ✓ ——
  霰弹枪和精确步枪不该同一个交战距离 ✓，这条我们改了 ✓）。
* **退近身** ✓：`distanceSqr < 36`（6 格）就 `LandRandomPos.getPosAway(10, 7, target)` 往后退 ✓。
* **瞄准门限** ✓：`seeTime >= 5` 才开火 ✓（视野一断就清零 ✓）。
* **不打穿友军** ✓：`allyInLineOfFire` 用**我们自己的** `GuardVillagersCompat.isFriendlyShot` ✓
  （§82 已验证的女仆兼容那套友伤规则 ✓）——参照版是硬编码"村民 + 铁傀儡" ✓，会与投射物闸门**不一致** ✓。
  发现友军在射线上 ⇒ **不开火** ✓ + 侧移一步 ✓ + 压 10 刻 ✓。
* **难度** ✓：`aimTicks = clamp(9 - difficulty, 5, 8)` ✓ —— 越强的警卫出枪越快 ✓（`ai_difficulty` 不再是死配置 ✓）。
* **换弹** ✓：照旧逻辑补回来 ✓（弹匣空 → 按枪的 `reloadTimer` 上弹 ✓ + 上弹/上膛音 ✓）——
  **这条必须留** ✓：不留就变成"打空一梭子站着不动" ✓，正是 §81 玩家报的那个问题 ✓。

### 82.15.3 参照版里**仍然坚决不搬**的三条 ✓（都是我们刚修完的坑 ✓）
* `projectile.tick()` 逐颗内联 ✓ ⇒ §82.11 的霰弹枪卡顿 ✓；本轮的 AI 一次也不 tick ✓。
* 射速 `rate / 50` ✓ ⇒ §82.6 的"射速不正常" ✓；本轮一律走 `MobGunFire.fireInterval` ✓。
* 自己扣弹/自己放音效 ✓ ⇒ §82.8 的四条规则 ✓；本轮一律走 `MobGunFire.fire` ✓。
  审计把这两条**明令禁止** ✓（见下 ✓）。

### 82.15.4 审计随决策一起改 ✓（旧规则编码的是旧结论 ✓）
* `audit_guard_compat.py` 原来三条规则（"不得 `setFlags`"✓、"不得用 navigation"✓、
  "必须 extends `GunAttackGoal`"✓）**编码的是 §82.7/82.9 的结论** ✓ ⇒ 本轮改成**新不变量** ✓：
  必须占 `MOVE`（`setFlags` ✓）且必须自己 `getNavigation` ✓（否则又会变成"不许动" ✓）；
  必须**是独立 `Goal`** ✓ 且**不得**再 extends `GunAttackGoal` ✓；
  必须走 `MobGunFire.fire` + `fireInterval` ✓、必须读 `getIdealAttackRange` ✓、必须能换弹（`AmmoCount` ✓）、
  必须查线路上是否有友军（`isFriendlyShot` ✓）；
  **禁止** `.tick()` 内联 ✓、**禁止** `/ 50` ✓、**禁止**自己 `performGunAttack`/`consumeAmmo` ✓。
* `verify_installed_jar.py` 里"警卫目标必须是本体枪手 AI 的子类"那条 ✓ 换成 5 条**行为**检查 ✓
  （走共用管线 ✓、读枪的射程 ✓、会换弹 ✓、会走位（`LandRandomPos` ✓）、不打穿友军 ✓）。
* 两条既有约束**保持** ✓：警卫**不得** `extendFollowRange` ✓（§82 的 64 格追村外问题 ✓）、
  持枪时近战 mixin 仍然压制 ✓（§82.9 ✓）。

### 82.15.5 验收与**未实测** ✓
* **31 个审计全 0** ✓；`verify_installed_jar` **208/208** ✓（新增 4 条净增 ✓）；
  `javac` 0 ✓、`build` ✓、已安装 ✓（`19421712` 字节 ✓，备份 `.bak-205454` ✓）。
* **未实测** ✗（交给玩家 ✓）：请重点看 ——
  ① 警卫**会走位**了 ✓（压到枪的射程、被贴脸会后退 ✓，不再站着挨打 ✓）；
  ② 打空一梭子会**上弹** ✓（有上弹/上膛音 ✓）；
  ③ 有村民挡在射线上时**不开火** ✓、绕开再打 ✓；
  ④ 拿到枪的警卫**不会**追到村外 ✓（跟随范围没被放宽 ✓）；
  ⑤ 没有目标时警卫照常巡逻/回村 ✓（枪手目标一停，GV 的目标立刻回来 ✓）。
* **仍未做**：炮塔在不装 Sable 时崩溃（隔离 `PhysicsStructureHelper` 的 11 处 `dev.ryanhcode.sable.*` 引用）。


## 82.16 玩家报"拿走警卫的枪会**再刷一把**"（已修 ✓）

### 82.16.1 现象与根因 ✓
* 玩家 ✓："警卫的枪械刷新有问题：不是警卫刷新时自带的，如果**拿走**警卫的武器又会**刷新出一把来**" ✓。
* 根因就是 §82 那条"补枪"钩子**开得太宽** ✓：
  `GunnerMobSpawner.onLivingEquipmentChange` 里 ✓ 只要主手变成**非枪** ✓ 就调 `equipGuardGun` ✓
  —— 它当初是为了"GV 在警卫 join 之后才把自己的剑/弩装上去"那一次 ✓（探针 ✓：join 时是枪 ✓、20 tick 后变成铁剑 ✓）。
  但"玩家把枪拿走"在事件层面**长得一模一样** ✓（主手变成非枪 ✓，只是变成了**空**）✓ ⇒ 每次都会补一把 ✓
  ⇒ 等于无限发枪机 ✗。

### 82.16.2 修法：两道闸门 ✓
* **闸门一（在事件里 ✓）**：只有**替换物非空**才算"被 GV 换掉" ✓ —— `event.getTo().isEmpty()` 时不补 ✓。
  空手 = 枪被拿走了 ✓（玩家 ✓、漏斗 ✓、展示框 ✓）⇒ 补枪在这里停下 ✓。
* **闸门二（在兼容类里 ✓）**：`GUARD_REARM_WINDOW_TICKS = 100` ✓（5 秒 ✓）—— 只在**生成窗口内**才补 ✓，
  并要求 `isAlive()` ✓。窗口长度的依据是 §82 的实测（GV 的装备在 join 后约 20 tick 落地 ✓），100 tick 是安全余量 ✓。
  生成之后很久被换掉/被玩家塞一把剑的警卫 ✓ **保持玩家留下的状态** ✓。
* 于是现在能补枪的路径只剩三条 ✓，且**全都在生成期** ✓：
  `onEntityJoinWorld` ✓、`onLivingUpdate` 的 `tickCount < 2` ✓、装备变化（非空 + 100 tick 内 ✓）。
* 语义结果 ✓：枪是"**生成时自带**"的东西 ✓；拿走就是拿走 ✓；被 GV 自己覆盖时仍然会补回来 ✓。

### 82.16.2b 同源的第三个洞：**区块重载**也会补枪 ✓（一起修 ✓）
* 警卫的补枪走的是 **join 事件** ✓，而 `EntityJoinLevelEvent` 在**区块重新加载**时同样会触发 ✓
  （实体是新实例 ✓、`GUARD_GUN_ROLLS` 里那次掷骰记录已经没了 ✓）⇒ 拿走枪 → 走远 → 回来 ✓
  ⇒ 有可能**又掷一次骰子**并凭空多出一把 ✓（同一个"发枪机"症状的另一种触发方式 ✓）。
* 修法 ✓：`onEntityJoinWorld` 里加 `event.loadedFromDisk()` 判断 ✓ —— **只有真正新生成**的实体才发枪 ✓；
  重载只保留**必须**做的那件事：手里是枪 ⇒ `reassessWeaponGoal` ✓（因为 AI 目标**不随实体存盘** ✓，
  重载后必须重新装 ✓，这一条对任何枪手 mob 都必要 ✓），否则只 `resetFollowRange` ✓。
* 于是全部发枪路径只剩**生成期**三条 ✓：`onEntityJoinWorld`（非重载 ✓）、`onLivingUpdate` 的 `tickCount < 2` ✓、
  装备变化（替换物非空 + 100 tick 内 ✓）✓。拿走枪后即使**卸载再加载区块**也不会再出现 ✓。

### 82.16.3 防复发 + 验收 ✓
* `audit_guard_compat.py` 新增两条 ✓：装备变化钩子**必须**检查"替换物为空" ✓；
  `rearmReplacedGuardGun` **必须**含 `tickCount` 窗口判断 ✓（否则又会变成无限发枪机 ✓）；
  再加一条 ✓：join 钩子**必须**含 `loadedFromDisk()` ✓（否则区块重载又会发枪 ✓）。
* `verify_installed_jar` **211/211** ✓（新增 3 条 ✓：`GunnerMobSpawner` 必须引用 `getTo` ✓ 与
  `loadedFromDisk` ✓、兼容类必须含 `GUARD_REARM_WINDOW_TICKS` ✓）；**31 个审计全 0** ✓、`javac` 0 ✓、`build` ✓、
  已安装 ✓（`19421950` 字节 ✓，备份 `.bak-210304` ✓）。
* **未实测** ✓（交给玩家 ✓）：① 生成时该带枪的警卫照旧带枪 ✓（持枪率仍是数据文件里的 25% ✓）；
  ② **拿走枪之后不会再冒出新的** ✓（本条就是玩家报的 ✓）；③ 用命令给警卫发把剑、或生成后很久再动它的装备 ✓
  ⇒ 保持你留下的样子 ✓。


## 82.17 警卫持枪动画：**试过、已按玩家决定回退** ✓（§82.17/§82.18 的代码全部撤掉 ✓）

### 82.17.1 做了什么、为什么回退 ✓
* 玩家提议"警卫和玩家骨骼一致，理论上可以用玩家的持枪动画" ✓ ⇒ 本轮先按这个思路做了一版 ✓：
  把玩家的姿势入口 `IHeldAnimation.applyPlayerModelRotation` 从 `Player` 放宽到 `LivingEntity` ✓、
  新增客户端 mixin `GuardModelGunPoseMixin` 注入 GV 的 `GuardModel.setupAnim(Guard, ...)` ✓、
  并把身体侧转抽成 `WeaponPose.applyBodyTwist` 供两条路径共用 ✓（详见下面）
* 玩家进游戏实测后判定**观感不理想** ✓ ⇒ 按要求**全部回退** ✓：
  姿势入口恢复 `Player` ✓、`GuardModelGunPoseMixin` 删除 ✓、`MixinPlugin` 的客户端前缀与
  `scguns.mixins.json` 的 client 条目撤销 ✓、`WeaponPose.applyBodyTwist` 与相关审计/校验规则一并撤掉 ✓。
  保留的只有**与动画无关**的审计改进 ✓：`audit_mixin_plugin_gate` 改用 `findall` 逐个前缀检查 ✓、
  并把 `isModLoaded("...")` 的 mod id 纳入"mixin 是否真的用了被门禁前置"的判据 ✓
  （此前那条检查实际是靠注释里的 "loading" 一词命中的 ✓ = 等于没检查 ✓）。

### 82.17.2 留下的两条结论 ✓（**要再做时的起点就在这里** ✓）
* **参照版那套警卫姿势为什么怪** ✓（玩家的诊断 ✓，已用代码证实 ✓）：
  玩家的"侧身"来自姿势数据自己的 `renderYawOffset` ✓（双手姿势 25° ✓、火箭筒 35° ✓、机枪 45° ✓），
  由 `WeaponPose.applyPlayerPreRender` 写进 `yBodyRot / yBodyRotO` ✓；而参照版的手写姿势
  **只摆手臂、从不碰 `yBodyRot`** ✗ ⇒ 躯干朝走路方向 ✓、手臂却按"已经侧过身"的躯干摆 ✓ ⇒ 看着不对 ✓。
  附带查清 ✓：那 9 个姿势类里各有一份**硬编码**的同值写法 ✓，属于 `Config.CLIENT.display.oldAnimations`
  的**遗留分支** ✓（默认路径走 `super` 的数据驱动值 ✓）—— 所以改动画前先看那个开关 ✓。
* **为什么通用 mob 姿势对警卫从来不起作用** ✓：`MixinHumanoidModel` 注入的是
  `HumanoidModel.setupAnim(LivingEntity, ...)` ✓，而 GV 的 `GuardModel extends HumanoidModel<Guard>`
  **自己覆写了 `setupAnim(Guard, ...)`** ✓（桥接方法覆盖了 `LivingEntity` 那个 ✓）⇒ 覆写优先 ✓ ⇒
  通用姿势从不执行 ✓。**任何**想给警卫加姿势的方案都必须直接注入 GV 的 `GuardModel` ✓。
* 另有一条不变 ✓：枪在手里的**物品摆放**对 mob 保持原版是**有意**的 ✓
  （`ItemInHandLayerMixin` 的注释：上一版手工给 mob 摆枪"看起来不像在持枪" ✓，已删 ✓）。

### 82.17.3 现在的状态 ✓
* **31 个审计全 0** ✓、`verify_installed_jar` **211/211** ✓、`javac` 0 ✓、`build` ✓、
  已安装 ✓（见下 ✓）。警卫侧保留的是 §82.14 起的那套：**独立警卫 AI** ✓、装备规则 ✓、踹击 ✓、防友伤闸门 ✓
  —— 一言以蔽之 ✓："**AI 用移植版那套 ✓，客户端持枪动画不做 ✓**" ✓。


## 82.19 玩家报"持枪警卫的移动速度过快"（已修 ✓）

### 82.19.1 根因：§82.15 移植的 AI **自己走位**，而它用的速度是属性满速 ✓
* §82.15 那套独立警卫 AI 自己负责走位 ✓，它的两个速度常数是**参照版带来的 1.0（接近 ✓）与 1.2（后撤 ✓）**
  —— `moveTo(target, speed)` 里的 speed 是**移动速度属性的倍率** ✓，所以 1.0 = 满速 ✓。
* 而 **GV 自己**怎么走 ✓：反编译 `Guard$GuardMeleeGoal` 的常量是 **0.6** 与 **0.65** ✓
  ⇒ 持枪警卫比同一个警卫拿剑时快约 **1.7 倍** ✓ —— 这就是玩家看到的"过快" ✓。
* **为什么是 §82.15 引入的** ✓：在那之前，枪手目标**不占旗标** ✓（§82.7 ✓），实际移动由 GV 自己的目标驱动 ✓
  ⇒ 步速当然是 GV 的 ✓；§82.15 把移动判给枪手 AI 之后 ✗，步速就跟着参照版的 1.0/1.2 走了 ✓。
* 顺带排除 ✓：本 mod **从没**给警卫加过移速属性修正 ✓（`git log -S MOVEMENT_SPEED` 在枪手/警卫相关文件上为空 ✓）
  ⇒ 不是**残留的永久修饰符**（那种会存进 NBT ✓、代码删了也还在 ✓，§82 的跟随范围就是这一类 ✓）。

### 82.19.2 修法：用 GV 自己的数字 ✓ + 一个倍率旋钮 ✓
* `GuardGunAttackGoal`：`APPROACH_SPEED = 0.6` ✓（= GV 近战目标的接近值 ✓）、
  `RETREAT_SPEED = 0.65` ✓（= GV 的另一个走路常数 ✓，后撤与侧移都用它 ✓）。
  注释里写清"这两个数来自 GV 自己" ✓，免得下次又被换回 1.0 ✓。
* 新增 `common.compat.guard_gun_move_speed` ✓（默认 **1.0** ✓，范围 0.25–2.0 ✓）：在 GV 的基准步速上**再乘一个倍率** ✓
  —— 玩家一直自己进游戏试手感 ✓，这样嫌慢/嫌快都不用重编译 ✓。
* 三处 `moveTo` 全部走 `moveSpeed(base)` 包装 ✓（每 tick 一次配置读取 ✓，与其它数值读取同一量级 ✓）。

### 82.19.3 审计 + 一个**子串陷阱** ✓（记下来 ✓）
* 新增两条规则 ✓：接近速度**必须**是 `0.6` ✓、移动**必须**受 `guard_gun_move_speed` 缩放 ✓。
* **第一版规则写错了** ✗：用的是 `"0.6" not in goal` ✓ —— 而文件里还有 `0.65` ✓
  ⇒ 子串命中 ⇒ 反向验证（把 `1.0` 放回去）**没有触发** ✗（差点留下一条永远为真的规则 ✓）。
  改成精确匹配 `APPROACH_SPEED\s*=\s*0\.6` ✓ 后双向都生效 ✓（放回 1.0 ⇒ 报错并退出 1 ✓；改回 0.6 ⇒ 0 ✓）。
  **教训**：数值规则不要用"包含"判断 ✓，小数常量之间天然互为子串 ✓。

### 82.19.4 验收与**未实测** ✓
* **31 个审计全 0** ✓；`verify_installed_jar` **213/213** ✓（新增 2 条 ✓：AI 必须引用 `guardGunMoveSpeed` ✓、
  `Config$Compat` 必须定义 `guard_gun_move_speed` ✓）；`javac` 0 ✓、`build` ✓、
  已安装 ✓（`19422432` 字节 ✓，备份 `.bak-213840` ✓）。
* **未实测** ✓（交给玩家 ✓）：① 持枪警卫的步速应与**拿剑的警卫一致** ✓、不再像在冲刺 ✓；
  ② 嫌慢/嫌快就调 `common.compat.guard_gun_move_speed` ✓（0.25–2.0 ✓，改完重启 ✓）。


## 82.20 玩家报"区块重载时警卫的物品仍被换成枪"（§82.16 没堵干净 ✓，已修 ✓）

### 82.20.1 根因：**`tickCount` 不落盘** ⇒ "生成窗口"每次重载都重开 ✓
* §82.16 只堵了 **join 事件**那一条（`loadedFromDisk()` ✓），但警卫还有**第二条**补枪路径 ✗：
  `GunnerMobSpawner.onLivingUpdate` 里的 `mob.tickCount < 2` ✓ —— 它本意是"生成后的最初两刻" ✓。
* 而 **`Entity.tickCount` 根本不写进 NBT** ✓（vanilla 只拿它算水晶音效 ✓，已核对 `.refs` 源码 ✓）
  ⇒ **区块重载后它从 0 重新开始** ✓ ⇒ 那条"最初两刻"的路径其实等于"**每次区块加载**" ✗
  ⇒ 警卫一被重新加载就补枪 ✓：**空手就塞一把** ✓、**手里是剑就换掉** ✓ —— 正是玩家描述的 ✓。
* 同一原因还影响 §82.16 的第二道闸门 ✓：`rearmReplacedGuardGun` 当时用 `mob.tickCount > 100` 量窗口 ✗
  ⇒ 重载后窗口同样重开 ✓（GV 重载后重新装自己的装备时会触发 ✓）。
* **会存盘的是 `getPersistentData()`** ✓（NeoForge 把 `NeoForgeData` 写进实体 NBT ✓，源码里
  `compound.put("NeoForgeData", persistentData.copy())` ✓ / 读回在 1882 行 ✓）—— 这就是该放状态的地方 ✓。

### 82.20.2 修法：把掷骰结果放进**会存盘**的实体数据 ✓
1. `getPersistentData()` 里存三个键 ✓：`ScgunsGunRolled` ✓（是否已掷骰）、`ScgunsGunArmed` ✓（是否中签）、
   `ScgunsGunRolledAt` ✓（掷骰时的 `level.getGameTime()` ✓）。静态 `WeakHashMap` **删除** ✓
   （换存档/重启就丢 ✗，正是漏掉的那一环 ✓）。
2. `equipGuardGun` 对**已掷骰**的警卫**直接 no-op** ✓ —— 枪是生成期属性 ✓：拿走就是拿走 ✓，重载不还 ✓；
   没中签的就保持 GV 给它的装备 ✓。
3. `rearmReplacedGuardGun` 的窗口改成与**存盘的掷骰时刻**比较 ✓（`getGameTime() - rolledAt <= 100` ✓）
   ⇒ 重载后早已过期 ✓ ⇒ 不再补 ✓；生成期那 5 秒内 GV 覆盖时仍会补回来 ✓（§82 的原意 ✓）。
4. **删掉** `onLivingUpdate` 里 `tickCount < 2` 的补枪路径 ✓（它就是重载时重跑的那条 ✓）。
   生成期由两条覆盖 ✓：join（非重载 ✓）+ 装备变化（替换物非空且在窗口内 ✓）。

### 82.20.3 审计 + 验证 ✓
* `audit_guard_compat.py` 新增三条 ✓：① 兼容类**必须**把掷骰存进 `getPersistentData` ✓；
  ② `rearmReplacedGuardGun` **必须**用存盘时间（`getGameTime`）且**不得**出现 `tickCount` ✓；
  ③ 每 tick 钩子**不得**调用 `equipGuardGun` ✓。
  **反向验证** ✓：把 `tickCount < 2` 那条补枪路径放回去 ⇒ 审计报
  "the per-tick hook arms guards again" 并退出 1 ✓；删掉 ⇒ 0 ✓。
* `verify_installed_jar` **215/215** ✓（新增 2 条 ✓：兼容类必须引用 `getPersistentData` ✓ 与
  `ScgunsGunRolled` ✓）；**31 个审计全 0** ✓；`javac` 0 ✓、`build` ✓、
  已安装 ✓（`19422496` 字节 ✓，备份 `.bak-132807` ✓）。
* **顺带发现** ✓：安装时 mods 目录里还有一个**多余的 `scguns-0.5.5.2.jar`** ✓ —— 同 mod id 两份不会加载 ✓，
  安装脚本已把它移走并备份 ✓。**如果你之前跑的是那份 jar** ✓，那么你现在跑的才是本仓库构建的这份 ✓。

### 82.20.4 **未实测** ✓（交给玩家 ✓）
* ① 拿走警卫的枪 ⇒ 走远再回来（**区块重载**）⇒ 手上依旧没有枪 ✓；
* ② 手里是剑 / 空手的警卫重载后**不会**被换成枪 ✓；
* ③ 刚生成的警卫照旧按数据文件的 25% 概率持枪 ✓，且生成后 5 秒内被 GV 覆盖时会补回来 ✓；
* ④ **旧存档里的警卫** ✓：它们的存档里还没有那三个键 ✓ ⇒ 下次被加载时**只会掷一次骰** ✓
  （中签的补枪 / 没中签的保持原样 ✓），此后不再重复 ✓。


## 82.21 玩家报"Create 联动配方有问题：硫磺碎块在石磨磨不出硫磺粉"（已修 ✓）

### 82.21.1 先澄清一个命名坑 ✓
* `item.scguns.sulfur_chunk` 的 **zh_cn 名就是"硫磺块"** ✓（和方块 `block.scguns.sulfur_block` 同名 ✗）⇒ 玩家说的"硫磺碎块"指的就是这个**物品** ✓，对应配方 `create/sulfur_chunk_from_milling.json` ✓（它**存在**、也在 jar 里 ✓、**且没有任何解析错误** ✓）——所以问题不在"缺配方" ✗，而在**参数被静默忽略** ✓。

### 82.21.2 根因：Create 6.0 的参数名换了，而"未识别的键不报错" ✓
* Create 6.0（1.21.1）读的是**蛇形**：`processing_time` ✓、`heat_requirement` ✓；移植版留的是 1.20.1 时代的**驼峰** `processingTime` ✗、`heatRequirement` ✗。未知键**被直接忽略** ✓（日志里那条配方确实没有任何错误 ✓）。
* **石磨为什么彻底不出货** ✓（字节码证据 ✓）：`processing_time` 缺失 ⇒ 时长取默认 **0** ✓；而 `MillstoneBlockEntity.tick` 是
  `if (timer <= 0) 跳过递减分支` ✓，而产出就在那个分支里（`MillingRecipe.rollResults` ✓）
  ⇒ **0 时长的配方永远走不到产出那一步** ✓✓ = "磨不出来" ✓。
* 同一原因：**"超热"要求失效** ✓（`heat_requirement` 被忽略 ⇒ 搅拌机在任何温度都能做 ✓）。
* Create Addition 1.7.1 的 `charging` schema 也变了 ✓（`energy` + `ingredients` + `max_charge_rate` + `results` ✓），我们写的
  `input`/`result`/`maxChargeRate` ✗ ⇒ 那 6 条配方**解析直接失败** ✓（玩家日志里正是 6 条
  `No key max_charge_rate ... ; No key results ...` ✓）⇒ 能量核心在 Create Addition 里根本没法充能 ✓。

### 82.21.3 修法 ✓
1. **167 个 Create 系配方**：`processingTime` → `processing_time` ✓、`heatRequirement` → `heat_requirement` ✓
   （脚本只改 `type` 以 `create:` 开头的文件 ✓ —— 我们自己的配方类型（`scguns:macerating` 等 ✓）有自己的 codec ✓ 保持原样 ✓）。
2. **6 条 `createaddition:charging`** 按 1.7.1 的 schema 重写 ✓（`ingredients`/`results`/`max_charge_rate` ✓）。
3. **两条原版配方**（`minecraft:smelting` / `minecraft:blasting`）原本被 `create` 条件卡着 ✗ ⇒ 去掉条件 ✓
   （否则不装 Create 的玩家会凭空少两条配方 ✓）。

### 82.21.4 新增审计 `tools/audit_create_recipes.py`（第 32 个 ✓）
* ① 非原版类型的配方**必须**门禁在"拥有该类型的那个 mod"上 ✓（缺了会被静默丢弃 ✓、写错了会解析报错 ✓）；
  ② **不得出现驼峰键** ✓（这一族 schema 全是蛇形 ✓）；
  ③ 我们用的键若在**该 mod 自己的所有配方里从未出现** ⇒ **阻断** ✓（这就是 `processingTime` 这类"静默忽略"的探测器 ✓）；
  ④ 与**同类型**自带配方的差异只作**汇总提示** ✓（这一族共用一套 schema ✓；例如 mixing 用 `results.chance` 是合法的 ✓ —— 已核对
  `BasinRecipe` 确实调用 `rollResults` ✓）。
* **反向验证** ✓：把 `processingTime` 种回硫磺磨粉配方 ⇒ 审计报 BROKEN 并退出 1 ✓；改回 ⇒ 0 ✓。
* `verify_installed_jar` **217/217** ✓（新增 2 条 ✓：随包的硫磺磨粉配方必须用 `processing_time` ✓ 且不得出现 `processingTime` ✓）。

### 82.21.5 顺带发现（已记录 ✓，等玩家决定 ✓）
* `block.scguns.sulfur`（硫磺**层**方块）**缺 lang 键** ✗ ⇒ 游戏里会显示原始翻译键 ✓；它的掉落是硫磺粉 ✓（按层数 1–8 ✓）。
* `item.scguns.sulfur_chunk` 的中文名与方块 `sulfur_block` **同名**"硫磺块" ✗ ⇒ 容易混淆 ✓（玩家这次就是靠"碎块"来区分的 ✓）。

### 82.21.6 验收与**未实测** ✓
* **32 个审计全 0** ✓、`verify_installed_jar` **217/217** ✓、`javac` 0 ✓、`build` ✓、
  已安装 ✓（见下 ✓）。
* **未实测** ✓（交给玩家 ✓）：① 石磨把**硫磺碎块**磨成 3 硫磺粉 ✓（+5% 额外粉 ✓ +5% 黄染料 ✓、时长 100 ✓）；
  ② 搅拌机的"超热"配方现在**真的要求超热** ✓；③ Create Addition 的充能配方可用 ✓；
  ④ 不装 Create 时那两条烧炼配方仍然存在 ✓。

---

## 82.22 刺刀冲锋动画不播放：客户端读了**只有服务端会写**的静态字段 ✓

### 82.22.1 复现与现象 ✓
* 玩家（**在服务器上玩** ✓）："刺刀冲锋的动画没有正常播放" ✓。
* 关键词是**动画**（不是"冲不动" ✗）：`bayonet`/`banzai` 的**位移**是在服务端判定并执行的 ✓（`C2SMessageMeleeAttack` ✓），
  所以人在冲 ✓ —— 只有**客户端那一半**（姿势/进度）没动 ✗。

### 82.22.2 根因：静态字段跨不过线 ✓
* 冲锋状态由**服务端**决定 ✓：`MeleeAttackHandler.startBanzai(...)` ✓（入口是 `C2SMessageMeleeAttack` ✓），
  结果写进 **`static` 的 `MeleeAttackHandler.isBanzai`** ✗。
* 而客户端**直接读这个静态字段** ✗：
  * `client/handler/GunRenderingHandler.updateMelee()` ✓ —— 用 `isBanzaiActive()` 推 `banzaiProgress` / `sprintToBanzaiProgress` ✓
    ⇒ 进而决定 `applyBanzaiTransforms` ✓；
  * `item/animated/AnimatedGunItem` ✓（约 409 行 ✓）—— 决定播不播冲锋动画 ✓。
* **一个 JVM 里的静态字段不是"同步过的状态"** ✗：单人存档时客户端和集成服务端**同一个 JVM** ✓ ⇒ 看起来一切正常 ✓；
  在服务器上 ✗ 客户端那份**永远是 false** ✓ ⇒ 进度恒为 0 ✓ ⇒ **冲锋动画一次都不播** ✓✓。
  （和 §82.x 那族"静态字段写服务端、客户端看不见"是同一个坑 ✓；本次是第二个实例 ✓。）
* **排除法** ✓：0.5.5 原始资源里**根本没有** melee/bayonet 的 GeckoLib 动画 ✗（只有 3 把枪的模型带 `melee` ✓、
  2 把带 `bayonet` ✓，且 `usesCustomMeleeAnimation: true` 恰好只有那 3 把 ✓）⇒ 普通枪走的是**姿势变换**这条路 ✓，
  所以"没有动画资源"✗ 不是原因 ✓；`ClientMeleeAttackHandler`/`MeleeAttackHandler` 相对 0.5.5 的 diff 里
  **也没有丢调用** ✗ ⇒ 不是移植时删掉的 ✓，是**一直如此、只在服务器上暴露** ✓。

### 82.22.3 修法：走本 mod 已有的同步数据键 ✓
* `ModSyncedDataKeys` 新增 **`BANZAI`** ✓（`scguns:banzai` ✓、Boolean ✓、PLAYER ✓、`.resetOnDeath()` ✓），
  并在 `ScorchedGuns` 里 **`FrameworkAPI.registerSyncedDataKey(...)`** ✓（和 `AIMING`/`RELOADING`/`MELEE` 同一处 ✓）。
* `MeleeAttackHandler` 新增 **`isBanzaiCharging(Player)`** ✓ = `Boolean.TRUE.equals(ModSyncedDataKeys.BANZAI.getValue(player))` ✓；
  `startBanzai`/`stopBanzai` 里同步地写这个键 ✓（**服务端**写 ✓，Framework 负责发给客户端 ✓）。
* 两个**客户端**读点改成 `isBanzaiCharging(...)` ✓（`GunRenderingHandler:242` ✓、`AnimatedGunItem:409` ✓）。
* **保留**读 `isBanzaiActive()` 的三处 ✓（它们本来就是服务端调用方 ✓）：`network/message/C2SMessageMeleeAttack` ✓、
  `event/GunEventBus` ✓（物品换掉时停冲 ✓）、以及 `MeleeAttackHandler` 自己 ✓。
* 没有改动画本身 ✗（§82.17/§82.18 的持枪动画仍然按玩家要求**保持回退** ✓）——这次只修**状态怎么过线** ✓。

### 82.22.4 新增审计 `tools/audit_synced_state.py`（第 33 个 ✓）
* 这一族（"客户端读了只有服务端会写的状态" ✗）会复发 ✓，所以给它一个专门的审计 ✓，三条规则 ✓：
  ① 除**服务端调用方白名单**（`C2SMessageMeleeAttack` ✓、`GunEventBus` ✓、`MeleeAttackHandler` 自身 ✓）之外，
  **任何文件都不得**调用 `MeleeAttackHandler.isBanzaiActive()` ✓；
  ② 客户端两个读点**必须**用 `isBanzaiCharging(` ✓（少了就退回"只有单人能看" ✗）；
  ③ `ModSyncedDataKeys` **必须**定义 `BANZAI` ✓ 且 `ScorchedGuns` **必须**注册它 ✓（**注册漏了 ⇒ 值永远不发送 ⇒ 静静退回默认值** ✗，
  这一条是最容易漏、最难从现象看出来的 ✓）。
* **注释剥离用状态机** ✓（上一轮踩过：`/* ... */` 朴素正则会被注释里的 `.../*.json` 这种路径骗到、吞掉上百行真代码 ✗）；
  本次第一版只剥 `//` ✗ ⇒ 被 `ModSyncedDataKeys` 的 javadoc（里面提到了 `isBanzaiActive()` ✓）**误报** ✓ ⇒ 改成状态机后归零 ✓。
* **反向验证** ✓（三条各来一次 ✓）：把 `AnimatedGunItem` 改回 `isBanzaiActive()` ⇒ 报 2 条 ✓；
  把键名改成 `banzaiX` ⇒ 报"没有 BANZAI 键" ✓；注释掉注册 ⇒ 报"没有注册" ✓；全部还原 ⇒ 0 ✓。

### 82.22.5 验收与**未实测** ✓
* **33 个审计全 0** ✓（新增 `audit_synced_state.py` ✓）、`javac` 0 错误 ✓（1009 文件 ✓）、`build` ✓、
  `verify_installed_jar` **222/222** ✓（新增 5 条 ✓：键在 ✓、注册在 ✓、`isBanzaiCharging` 在 ✓、
  两个客户端读点都在 ✓）、已安装 ✓。
* **未实测** ✓（交给玩家 ✓）：在**服务器**上拿带刺刀的枪冲锋 ✓ —— 期望**能看到**冲锋姿势/动画 ✓
  （单人存档本来就正常 ✓，所以请务必在服务器上验 ✓）。

### 82.22.6 顺带核对的几处（避免"修一个坑、埋一个坑" ✓，证据来自 `javap -c` ✓）
* **键不会落盘** ✓：Framework 的 `SyncedDataKey$Builder` 里持久化是**显式**的 `saveToFile()` ✓
  （构造里默认 `save = false` ✓、`putfield` 常量是 `iconst_0` ✓）而**我们没调用它** ✓（和 `AIMING`/`RELOADING`/`MELEE` 一致 ✓）
  ⇒ 存档/重连**不会**把玩家"卡在冲锋姿势" ✓。
* **跨玩家克隆不会带上旧值** ✓：`resetOnDeath()` 的字节码就是 **`persistent = false`** ✓（不是另一个开关 ✓），
  而 `SyncedEntityData.onPlayerClone` 只在 `wasDeath == false || key.persistent()` 时才搬运旧值 ✓
  ⇒ 死亡 ✓ **以及切维度**（也是克隆 ✓）都会回到默认 `false` ✓，不会出现"客户端一直冲锋" ✓。
* **默认同步模式是 `ALL`** ✓（构造里 `putfield syncMode = SyncMode.ALL` ✓）⇒ 一次变化发给**自己 + 正在追踪你的人** ✓
  ⇒ 别的玩家现在也能看见你在冲锋 ✓（这是修对之后顺带的正确行为 ✓，不是新加的机制 ✓）。
* **不会留下脏键** ✓：`C2SMessageMeleeAttack` 是**全局开关** ✓（`if (isBanzaiActive()) stopBanzai();` ✓），
  第二个玩家按下走的是 `stopBanzai()` ✓ ⇒ 清掉的是**被跟踪那一位**的键 ✓；死亡/不再疾跑也会清 ✓
  （另有上面那条 `persistent = false` 兜底 ✓）。**原始设计的限制**（**未改** ✗、也**不是本次引入** ✗）：
  `isBanzai` / `banzaiPlayer` 是**全局单槽** ⇒ 同一时刻只支持**一个**玩家冲锋 ✓（第二个人按下等于替第一个人取消 ✓）。

---

## 82.23 刺刀冲锋被"疾跑丢失"打断：冲锋的维持条件本身是自相矛盾的 ✓

### 82.23.1 玩家的报告 ✓
* "刺刀冲锋可能被疾跑打断，但是刺刀冲锋就是依赖疾跑的" ✓ —— 冲锋**靠疾跑**起手 ✓，却**又**因为疾跑丢失被打断 ✗，
  这是自相矛盾 ✓。**不是移植引入的** ✓：0.5.5 原文**一模一样** ✗（下面 82.23.2 的 zip 原文对照 ✓）。

### 82.23.2 根因①：维持条件用了**疾跑标志**，而这个标志在冲锋过程中必掉 ✓
* 冲锋的维持检查是 `!player.isSprinting() → stopBanzai()` ✓（`handleBanzaiMode` ✓ + 50ms 调度任务 ✓）。
* **原版会在这些情况下把疾跑标志丢掉** ✓（`LocalPlayer.aiStep` 原文 ✓）：
  ```java
  boolean flag7 = !this.input.hasForwardImpulse() || !this.hasEnoughFoodToStartSprinting();
  boolean flag8 = flag7
      || this.horizontalCollision && !this.minorHorizontalCollision   // ← 撞到方块
      || this.isInWater() && !this.isUnderWater()
      || (this.isInFluidType(...) && !this.canStartSwimming());
  ```
  ⇒ ① **撞墙/撞方块** ✗（**冲锋本来就是往东西上撞** ✓）、② **水里** ✗、③ **饥饿值 ≤ 6** ✗
  （`hasEnoughFoodToStartSprinting` ✓，也就是**冲得越久越会断** ✗）、④ 松开 W ✗。
* 另外**双点 W 疾跑**的玩家 ✗：`sprintTriggerTime = 7` ✓ ⇒ 标志一丢，**必须重新双点**才能再疾跑 ✓
  （不是"按住就能恢复" ✓）。
* ⇒ 结论 ✓：**冲锋自己的玩法（撞上去）就会杀掉冲锋** ✗。

### 82.23.3 根因②：0.5.5 自己写的"撞击宽限期"是**死代码** ✗（决定性 ✗）
* 作者显然**知道**这个问题 ✓：撞击分支里有 `KnockbackGracePeriod` ✓（撞墙被弹开后 **5 tick** 内不检查疾跑 ✓）。
* 但**检查顺序反了** ✗：50ms 调度任务先做
  `if (!player.isSprinting()) stopBanzai();` ✓，**然后才**调用 `handleBanzaiMode` ✓
  ⇒ 宽限期所在的那段代码**永远不会被执行到** ✓（撞墙那一瞬间疾跑已掉 ✓ ⇒ 调度任务当场停冲 ✓）。
* ⇒ 实机效果 ✓：**撞到任何东西 ⇒ 冲锋立刻结束** ✓，而"被弹开 + 宽限 5 tick 继续冲"的设计一次都没生效过 ✗。
* 顺带（同一路径 ✓）：调度任务是**每次起冲都新开一个** ✓、**从不取消** ✗ ⇒ 冲 N 次就有 N 个任务每 50ms
  一起调 `handleBanzaiMode` ✗（重复撞墙判定/重复扫描目标 ✓）。

### 82.23.4 修法 ✓：**疾跑管起手，跑动管维持** ✓
1. **调度任务不再检查疾跑** ✓：只负责"死了/没了就停" ✓ + 调用 `handleBanzaiMode` ✓（**决定权只留一处** ✓）。
   `if (player.isSprinting())` **起手条件保留** ✓ —— 玩家说的"冲锋依赖疾跑"就是这个 ✓。
2. `handleBanzaiMode` 的**顺序**改为：**先**撞击判定 ✓（它是冲锋自己的反应、也是掉疾跑的元凶 ✓），
   **再**维持判定 ✓。宽限期从 5 tick 提到 **10 tick** ✓（0.5.5 的 5 tick 短于"0.3 击退的滞空 ~6 tick" ✓ 加上
   原版 **7 tick** 的 `sprintTriggerTime` ✓）。
3. **维持规则换成"还在不在往前跑"** ✓（新增 `keepCharging` ✓）：
   * 还在疾跑 ✓ ⇒ 继续 ✓；
   * 疾跑标志丢了 **但**仍在向前跑（`horizontalForwardSpeed > 0.1` ✓）⇒ **宽限 20 tick** ✓（撞一下、下水、被弹一下都不会断 ✓）；
   * **向前速度归零**（真的停下来了 ✓）⇒ 立刻结束 ✓；
   * 20 tick 内疾跑一直没回来（饥饿见底 ✓、一直在水里 ✓）⇒ 结束 ✓（**饥饿仍是天然时长上限** ✓，不会变成无限冲锋 ✗）。
   * 速度按**水平视线方向投影**算 ✓，先归一化水平分量 ✓ ⇒ **看着地面冲锋不会把投影压小** ✓。
4. 顺手恢复 0.5.5 的写法 ✓：`KNOCKBACK_GRACE_PERIOD_TICKS`/`WALL_COLLISION_COOLDOWN_TICKS`/
   `BANZAI_DAMAGE_COOLDOWN_TICKS`/`BANZAI_AOE_RADIUS`/`WALL_CHECK_DISTANCE` ✓ —— 移植版在 `handleBanzaiMode`
   里把这些**常量退化成了字面量** ✗（`"KnockbackGracePeriod"`、`+ 5L`、`+ 20L`、`+ 25L`、`findTargetsInArea(player, 1.5)` ✓）。
5. 任务不再堆积 ✓：起冲前 **cancel 上一个** ✓、冲锋结束后**自我取消** ✓（`self[0].cancel(false)` ✓）。

### 82.23.5 新增审计 `tools/audit_banzai_charge.py`（第 34 个 ✓）
* 六条硬规则 ✓：① 调度任务里**不得**再出现 `isSprinting` ✓（但**起手条件必须在** ✓）；
  ② `handleBanzaiMode` **必须**用 `keepCharging(` ✓、且**不得**再出现裸 `!player.isSprinting()` ✓；
  ③ **撞击判定必须在维持判定之前** ✓（顺序错 = 宽限期又成死代码 ✗，这条专门守住本次的根因 ✓）；
  ④ `KNOCKBACK_GRACE_PERIOD_TICKS` **必须 > 7** ✓（原版 `sprintTriggerTime` ✓）；
  ⑤ 四个 tag 字面量**只允许各出现一次**（即常量声明处 ✓）；⑥ 任务**必须**被 cancel ✓（不堆积 ✓）。
* **注释剥离仍是状态机** ✓；**反向验证 6/6 全部被抓 ✓**（含第一次"顺序"对照写错、只把分支禁用没换位置的教训 ✓ —— 对照本身也得是对的 ✓）；
  还原后 0 ✓。
* `verify_installed_jar` **225/225** ✓（新增 3 条 ✓：`BANZAI_SPRINT_LOST_TOLERANCE_TICKS` ✓、
  `BANZAI_MIN_FORWARD_SPEED` ✓、`C2SMessageMeleeAttack` 里的 `banzaiTask` ✓ —— 字段名会进 class 文件 ✓，
  所以这能证明新逻辑真的**打进了 jar** ✓）。

### 82.23.6 验收与**未实测** ✓
* **34 个审计全 0** ✓（新增 `audit_banzai_charge.py` ✓）、`javac` 0 错误 ✓（1009 文件 ✓）、`build` ✓、
  `verify_installed_jar` **225/225** ✓、已安装 ✓（探针脚本已删 ✓）。
* **未实测** ✓（交给玩家 ✓）：① 带刺刀疾跑冲锋撞**墙/方块** ⇒ 冲锋**不该**立刻断 ✓（应被弹开并继续 ✓）；
  ② 冲锋中把饥饿耗到 6 以下 ⇒ 约 1 秒后**应该**断 ✓（这是保留的天然上限 ✓）；
  ③ 松开 W 停下 ⇒ **立刻**断 ✓；④ 连冲多次 ⇒ 伤害节奏不变 ✓（不再是 2 倍/3 倍频 ✓）。

---

## 82.24 物品栏 / JEI / EMI 里的枪械渲染：先核对"是不是被移植修好了"，再砍掉确实存在的每帧开销 ✓

### 82.24.1 玩家的观察 ✓
* "在 1.21.1 移植版中，EMI 和 JEI 或者物品栏的枪械渲染导致严重掉帧的问题可能被修复了" ✓。

### 82.24.2 核对结果：**没有证据指向"某处代码改动"** ✓（诚实结论 ✓）
* **GUI 里那条路径到底是哪一条** ✓（沿用 §10.9 的结论 ✓）：枪的物品模型是 `"parent": "builtin/entity"` ✓、
  `BuiltInModel.isCustomRenderer()` **恒真** ✓ ⇒ `ItemRenderer` 把绘制**直接交给 BEWLR** ✓
  = 动画枪的 GeckoLib `AnimatedGunRenderer` ✓（**不经过** `GunRenderingHandler.renderGun` ✓）。
* **GeckoLib 自己有没有 GUI 快路径** ✓：有 ✓ —— `GeoItemRenderer.renderByItem` 里
  `if (displayContext == GUI) renderInGui(...)` ✓。**但这不是移植带来的差异** ✗：我把 1.20.1 用的
  GeckoLib **4.8.4** 和 1.21.1 用的 **4.9.3** 各自 `javap -c` 出来逐条对照 ✓ —— 两个 `renderInGui`
  **结构完全一致** ✓（`setupLightingForGuiRender` ✓ → 取 `BufferSource` ✓ → `getTextureLocation` ✓ →
  `getFoilBufferDirect` ✓ → `pushPose` ✓ → `defaultRender(partialTick = 0)` ✓ → `endBatch` ✓ →
  `enableDepthTest` ✓ → `popPose` ✓）⇒ "新版 GeckoLib 修好了" **不成立** ✗。
* **0.5.5 与移植版在这条路径上的每帧工作也基本一样** ✓：`getModifiedGun` 的 `WeakHashMap` 缓存
  **0.5.5 就有** ✓（不是移植加的 ✓）；"GUI 里不画玩家手臂"的 `currentDisplayContext != GUI` 守卫
  **0.5.5 也有** ✓（第 315 行 ✓）。
* ⇒ 所以**不能说**"是移植的某个改动修好了它" ✗。**最初我猜是环境差异（以为这套整合只有 JEI）✗ —— 这条更正掉 ✓**：
  查了玩家实例的 `mods/` ✓，**EMI 1.1.24 与 JEI 19.57 都装着** ✓（`emi-1.1.24+1.21.1+neoforge.jar` ✓、
  `jei-1.21.1-neoforge-19.57.0.447.jar` ✓）⇒ "只装了 JEI" 不成立 ✗，**结论只能是"没有证据"** ✓，
  要真下结论必须实测 ✓（见 82.24.6 的探针提议 ✓ —— 本节**不**声称"掉帧已解决" ✓）。
  而 82.24.3 那部分是**客观存在**的每帧浪费 ✓（与"是谁修好的"无关 ✓），已修 ✓。

### 82.24.3 顺手查出的**真开销** ✓（本轮修掉 ✓）
* `AnimatedGunRenderer.renderByItem` 在**GUI 分支之前**做了四件 GUI **根本不用**的事 ✓（**每个可见枪械、每一帧** ✓）：
  1. `client.getItemRenderer().getModel(...)` ✓ —— 1.21.1 里它是
     `ItemModelShaper.getItemModel` + **`ItemOverrides.resolve`** ✓（`.refs/nf-src/.../ItemRenderer.java` 第 213-225 行 ✓）；
  2. `calculateBlockLight` + `player.level().getBrightness(LightLayer.SKY, BlockPos.containing(player.getEyePosition(...)))` ✓
     —— 玩家眼睛位置的世界光照查询 ✓，而 GUI 分支下一行就把 `packedLight` 覆盖成 `LightTexture.pack(12, 12)` ✓；
  3. `NbtHelper.getTag(stack)`（`Model` 覆盖用 ✓，GUI 里同样用不上 ✓）；
  4. `Objects.requireNonNull(client.player)` ✓（GUI 渲染其实**不需要**活着的玩家 ✓）。
  JEI/EMI/物品栏一屏可以同时显示**几十把**枪 ✓ ⇒ 这些都是"每格每帧"的纯浪费 ✓。
* **修法** ✓：`renderByItem` 在设好 `currentDisplayContext`/`currentRenderStack`/`bufferSource` 三个字段之后
  **立刻**从 GUI 快路径返回 ✓（新增 `renderGuiItem` ✓，它只做 `super.renderByItem(..., LightTexture.pack(12, 12), ...)` ✓）；
  第一人称用的 `getModel`/transform 读取与 `localPlayer` 也**挪进**了第一人称分支 ✓（它们本来只在那里被用 ✓）。
  **行为不变** ✓：GUI 之前也只用 `pack(12, 12)` ✓、也从不用那几个值 ✓。

### 82.24.4 顺带修：三个"真覆写"却**没有 `@Override`** ✗（就是 §10.9.2 那类静默失效 ✓）
* `AnimatedGunRenderer.renderByItem` ✓、`GunItemStackRenderer.renderByItem` ✓、`ExoSuitRenderer.renderRecursively` ✓
  **都没有** `@Override` ✗ ⇒ 加上 ✓，**javac 编译通过 = 编译器替我们证明它们确实是覆写** ✓；
  以后 GeckoLib 再改签名就是**编译错误**而不是"方法悄悄变死代码" ✓（§10.9.2 的教训 ✓）。
* 注意 `audit_override_drift.py` **看不到这一类** ✗：它的规则是"同名但签名**漂移**才算问题" ✓，
  而**完全匹配**却没写 `@Override` 的情况它会直接跳过 ✓（源码里带 `@Override` 的还会被排除 ✓）
  ⇒ 这条规则需要独立审计 ✓（见下 ✓）。

### 82.24.5 新增审计 `tools/audit_gui_render_cost.py`（第 35 个 ✓）
* 三条规则 ✓：① `renderByItem` **必须**在碰 `getModel(`/`calculateBlockLight(`/`getModifiedGun(`/
  `NbtHelper.getTag(`/`Objects.requireNonNull(` **之前**从 GUI 分支返回 ✓（按方法体内的**位置**判定 ✓，
  注释先被状态机剥掉 ✓）；② GUI 分支**必须**仍然画枪 ✓（要调 `renderGuiItem` ✓，且它必须
  `super.renderByItem` + `LightTexture.pack(12, 12)` ✓ —— 是快路径 ✓ **不是**"跳过不画" ✗）；
  ③ 我们自己的 **GeckoLib 渲染钩子**（`renderByItem`/`renderRecursively`/`actuallyRender`/`defaultRender`/
  `preRender`/`postRender`/`addRenderData` ✓）**必须**带 `@Override` ✓（mixin 豁免 ✓ —— 它们是注入目标 ✓ 从不标注 ✓）。
* **反向验证 4/4 全部被抓 ✓**（模型读取挪到 GUI 判定之前 ✓、取消 GUI 分支 ✓、GUI 分支不画 ✓、摘掉 `@Override` ✓）；
  还原后 0 ✓。
* `verify_installed_jar` **226/226** ✓（新增 1 条 ✓：`AnimatedGunRenderer.class` 里必须有 `renderGuiItem` ✓ ——
  方法名会进 class 文件 ✓ ⇒ 证明 GUI 快路径真的打进了 jar ✓）。

### 82.24.6 验收与**未实测** ✓
* **35 个审计全 0** ✓（新增 `audit_gui_render_cost.py` ✓）、`javac` 0 错误 ✓（1009 文件 ✓）、`build` ✓、
  `verify_installed_jar` **226/226** ✓、已安装 ✓（探针脚本已删 ✓）。
* **未实测** ✓：手感/画面**应当完全不变** ✓（GUI 里枪的亮度、模型、动画都走同一条 GeckoLib 路径 ✓）；
  唯一可能被察觉的是**帧率** ✓。
* **要真正测出数字** ✓（等玩家发话 ✓）：可以在 `renderGuiItem` 与 `super.renderByItem` 前后各取一次
  `System.nanoTime()` ✓，每 100 tick 打一行"本窗口平均每帧枪械 GUI 渲染次数 / 总耗时 ms" ✓（临时探针 ✓，
  测完删除 ✓）。玩家只要打开一次**装了枪的 JEI/EMI 页面**并把那几行发回来 ✓，就能知道这条路径到底占多少帧时间 ✓。

---

## 82.25 装了 Better Combat / 铁魔法后：攻击完再切枪，手臂渲染错乱 ✓

> **本节的做法已被 §82.26 取代 ✓**（原因见 §82.26.2 ✓）：这里针对 Player Animator 写的四类状态去"擦干净" ✗，
> 而 §82.26 改成**自己烘焙、自己持有一份手臂模型** ✓ ⇒ 从根上不借别人的动画模型 ✓。
> 下面保留作为**根因分析**（"动画库写的东西比旋转多"这一条仍然成立 ✓），但 `PlayerAnimatorCompat` 已删除 ✗。

### 82.25.1 玩家报告 ✓
* "scgun 本体就存在的 bug：装 bettercombat 后，用 BC 的攻击模块攻击后再切到枪械 ⇒ 玩家手臂渲染就会错乱 ✓
  （铁魔法也可能存在这个 bug ✓）" ✓。
* 现状核对 ✓：玩家实例里 **Better Combat 没装** ✗（我把 `mods/` 全列了一遍 ✓），但**铁魔法 `irons_spellbooks-1.21.1-3.16.3` 装了** ✓，
  而且**两者共用的动画库 `player-animation-lib-2.0.4` 也装了** ✓ ⇒ 用铁魔法**现在就能复现/验证** ✓。

### 82.25.2 机制（字节码证据 ✓）：动画库写的东西比"旋转"多得多 ✓
* `player-animation-lib`（Player Animator）的 `AnimationApplier.updatePart(String, ModelPart)` ✓ 对模型部件写了四类东西 ✓：
  ① `x/y/z`（位置 ✓）② `xRot/yRot/zRot`（旋转 ✓）③ **`xScale/yScale/zScale`（缩放 ✓）** ④ 经 bendylib 的
  **逐 cuboid bend** ✓（`IBendHelper.bend(ModelPart, float side, float amount)` ✓）。全部来自 `javap -c` ✓。
* 而**我们的枪械手臂渲染**（`AnimatedGunRenderer.renderRightArm/renderLeftArm` ✓）是直接对
  **同一个共享 `PlayerModel`** 调 `ModelPart.render` ✓，当时只重置了 **位置 + 旋转** ✗ ⇒
  **③ 缩放和 ④ bend 会原样泄漏到我们画的手臂上** ✓✓（拉伸/弯折 ✓ = "错乱" ✓）。
* 为什么"攻击之后"才出现 ✓：动画库是给**共享模型**摆姿势 ✓，而**第一人称下本地玩家的模型不会重跑 `setupAnim`** ✗
  ⇒ 上一次 BC/铁魔法攻击动画留下的姿势**没人清** ✓，一直留到我们下一次画手臂 ✓✓。
* 根因一句话 ✓：**枪的手臂是"借用"了别的模组正在动画化的那个模型实例，却只擦了它写的四类状态里的两类** ✓。

### 82.25.3 修法 ✓
* 新增 `resetArmPose(ModelPart part, GeoBone bone)` ✓ = **`part.resetPose()`** ✓（恢复到烘焙姿势 ✓ ⇒ **含 scale = 1** ✓，
  这正是 `setPos`/`setRotation` 覆盖不到的那一类 ✓）+ `setPos(pivot)` ✓ + **`PlayerAnimatorCompat.resetBend(part)`** ✓。
  四个部件（右臂/右袖/左臂/左袖 ✓）**全部**走这条路 ✓。
* **`bend(part, 0, 0)` 为什么等于"清除"** ✓：`BendHelper.bend` 的字节码里 `Math.abs(amount) < 1.0E-4` 走的是
  **另一个分支** ✓（对 cuboid 调**无参** consumer = 还原 ✓）⇒ 传 0 就是还原 ✓（库里没有单独的 reset 方法 ✓）。
* **兼容隔离** ✓（新 `client/compat/PlayerAnimatorCompat` ✓）：先查 mod id `playeranimator` ✓（`ModList.get().isLoaded` ✓）；
  反射**只解析一次并缓存** `INSTANCE`/`Method` ✓（这段代码**每帧每条手臂**都会跑 ✓，绝不能每帧 `Class.forName` ✗）；
  失败只记**一次**日志并置 `unusable` ✓（不再重试、不再刷屏 ✓）；**渲染器里不出现任何 `dev.kosmx` 类型** ✓
  —— 否则没装动画库的客户端会直接崩 ✗（§82.10 的教训 ✓）。
* **没有动第三人称** ✓：那里手臂由原版实体渲染器画 ✓，动画库摆的姿势**本来就该生效** ✓。

### 82.25.4 新增审计 `tools/audit_arm_render_reset.py`（第 36 个 ✓）
* 三条规则 ✓：① 四个被画的部件（含袖子 ✓）**必须**在 `render` 之前经过 `resetArmPose` ✓；
  ② `resetArmPose` **必须**同时含 `resetPose()` ✓、`setPos(` ✓、`PlayerAnimatorCompat.resetBend(` ✓
  （少任何一个都会漏掉一类状态 ✓）；③ 兼容类**必须**查 mod id ✓、反射 `Method` **必须**是静态缓存字段 ✓、
  且渲染器里**不得**出现 `dev.kosmx` ✓。
* **反向验证 6/6 全部被抓 ✓**。其中一条**第一次是漏报** ✗：对照把 `resetBend` 里的 `!isLoaded()` 去掉 ✓，
  但审计当时允许用 `unusable` **替代** mod 检查 ✗ ⇒ **审计自己的规则写松了** ✓ ⇒ 收紧为"必须出现 `isLoaded()`" ✓。
  **教训：反向验证不只是验代码，也在验审计规则本身** ✓。
* `verify_installed_jar` **228/228** ✓（新增 2 条 ✓：`AnimatedGunRenderer` 里有 `resetArmPose` ✓、
  `PlayerAnimatorCompat` 里有 `dev.kosmx...IBendHelper`（证明隔离真的打进了 jar ✓）。

### 82.25.5 验收与**未实测** ✓
* **36 个审计全 0** ✓（新增 `audit_arm_render_reset.py` ✓）、`javac` 0 错误 ✓（1010 文件 ✓）、`build` ✓、
  `verify_installed_jar` **228/228** ✓、已安装 ✓（探针脚本已删 ✓）。
* **未实测** ✓（交给玩家 ✓）：① **铁魔法**施法（用会摆手臂的法术 ✓）后切换/拿出枪械 ⇒ 手臂应是**正常**姿势 ✓
  （现在就能测 ✓ 两个前置都在 ✓）；② 装 BC 后攻击再切枪 ✓；③ 顺带看**没装任何动画模组**时手臂是否与以前完全一样 ✓
  （应当完全一样 ✓：`resetPose()` 在无动画时得到的就是烘焙姿势 ✓）。
* **如果还是不对** ✓（下一步的抓手 ✓，我暂时不猜着改 ✗）：动画库对第一人称还有一条**独立的**通路 ——
  `FirstPersonMode`（`NONE`/`VANILLA`/`THIRD_PERSON_MODEL`/`DISABLED` ✓）配 `firstPerson.ItemInHandRendererMixin` ✓：
  它会在动画期间**取消原版手部渲染**并/或**用第三人称模型画整个人** ✓（BC 的挥砍就是这么做的 ✓）。
  也就是说"动画**播放期间**枪可能整把不见 / 手臂重叠"是**另一条**通路 ✗，需要用
  `setFirstPersonMode(DISABLED)` 这类 API 级处理 ✓ —— 等你确认现象属于哪一种再动 ✓。

---

## 82.26 第三次同类报告（资源包）：**别再借别人的动画模型** —— 改为自己烘焙一份 ✓（取代 82.25 的做法 ✓）

### 82.26.1 玩家补充 ✓
* "在安装 fresh move 这类修改玩家第三人称动画的 mod 时，第一人称持枪的手臂也会渲染错误" ✓
  + **更正**：这个 **是资源包** ✗（不是 mod ✓）。
* 资源包要改**实体模型/动画**，在 1.21.1 上得靠 **EMF（Entity Model Features）/ OptiFine 那一套** ✓；
  它改的模型/动画**同样绑在渲染器持有的那个 `PlayerModel` 实例**上 ✓ ⇒ 和 BC / 铁魔法（Player Animator ✓）
  **撞的是同一个实例** ✓✓ —— 所以症状一模一样 ✓。

### 82.26.2 为什么 82.25 的做法**在原理上不可能完整** ✗
* 82.25 是"**逐个动画系统**去把它写脏的状态擦干净" ✓：位置/旋转/缩放 ✓ + 反射清 bend ✓。
  但这条路**枚举不完** ✗：
  ① 每个动画系统有自己的私有状态 ✓（EMF/资源包的状态我们**根本不知道** ✓）；
  ② 只要它从 **`ModelPart.render` 这类钩子**里写 ✓，**改字段根本擦不到** ✗（bendylib 就是这种 ✓，
     只是它恰好有 API 能清 ✓；别人没有就完蛋 ✗）；
  ③ 每加一个模组/资源包就要再查一遍它的实现 ✗ —— 这**不是**工程做法 ✗。
* **真正的问题是借用** ✓：`renderPlayerArms` 原来取的是
  `client.getEntityRenderDispatcher().getRenderer(client.player).getModel()` ✗ ——
  这正是**全游戏所有玩家动画功能都在动画化的那个实例** ✓✓。
  配合"第一人称下本地玩家不会重跑 `setupAnim`" ✓ ⇒ 上一次攻击/走路的姿势**原封不动**留在手臂上 ✓ = 错乱 ✓。

### 82.26.3 修法 ✓：**自己烘焙、自己持有** ✓
* 新增 `armModel(AbstractClientPlayer)` ✓：按皮肤选层 ✓，**与原版 `PlayerRenderer` 的选法逐字一致** ✓
  （`javap -c` 核对 ✓：`new PlayerModel<>(bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim)` ✓，
  皮肤变体读 `player.getSkin().model() == PlayerSkin.Model.SLIM` ✓），**两种变体各缓存一份** ✓（懒烘焙 ✓）。
* 只有我们持有这两个实例 ✓ ⇒ **外部没有任何引用** ✓ ⇒ 谁也动画不到它 ✓✓ ——
  这不是"修好某一个模组" ✓，而是"**这一整类 bug 不再存在**" ✓。
* 顺带说明两点 ✓：
  ① 资源包改的**几何**照旧生效 ✓（我们用的是 `bakeLayer` ✓ ⇒ 拿到的是当前资源包/EMF 的模型 ✓），
     只有**动画**到不了我们这里 ✓ —— 这正是想要的 ✓（枪的姿势由我们决定 ✓）；
  ② **瘦皮肤（Alex/slim）必须仍然变窄** ✓ ⇒ 所以层与 `slim` 标志都按原版规则选 ✓，
     这一条**请务必实测** ✓（这是本次新引入的选择逻辑 ✓）。
* 据此**删掉** `client/compat/PlayerAnimatorCompat` 与那次反射调用 ✓（§82.25 的定向补丁被本节取代 ✓）；
  `resetArmPose` 保留 ✓（`resetPose()` + `setPos(pivot)` ✓）作为防御 ✓ —— 万一将来这份模型被复用 ✓。
* **第三人称不动** ✓：那里资源包/动画库的姿势**本来就该生效** ✓。

### 82.26.4 审计更新 ✓（仍为第 36 个 `tools/audit_arm_render_reset.py` ✓）
* 规则换成 4 条 ✓：① 四个部件（两臂 + 两袖 ✓）必须 reset 后才 render ✓；
  ② reset 必须是"烘焙姿势 + 枪的轴心" ✓；③ **手臂模型必须是自己烘焙的** ✓ —— 必须出现 `bakeLayer(` ✓、
  `ModelLayers.PLAYER`/`PLAYER_SLIM` ✓、皮肤变体判断 ✓、`armModel(` 访问器 ✓，且 `renderPlayerArms` 必须用它 ✓；
  **并且不得**再出现 `getEntityRenderDispatcher(` / `.getModel()` ✗（把"借用"这条路直接堵死 ✓）；
  ④ 渲染器里**不得**出现任何动画库类型（`dev.kosmx` ✗）✓。
* **反向验证 7/7 全部被抓 ✓**：去掉 `resetPose` ✓、少 reset 一只袖子 ✓、**退回借用渲染器模型** ✓、
  去掉 slim 变体 ✓、去掉 slim 层 ✓、`renderPlayerArms` 不用自己的模型 ✓、写进动画库类型 ✓；还原后 0 ✓。
* `verify_installed_jar` **229/229** ✓（新增 2 条 ✓：`AnimatedGunRenderer` 里有 `bakeLayer` ✓、
  **不得**有 `getEntityRenderDispatcher` ✓ —— 后者是**反向检查** ✓，能证明"不再借用"真的打进了 jar ✓）。

### 82.26.5 验收与**未实测** ✓
* **36 个审计全 0** ✓、`javac` 0 错误 ✓（1009 文件 ✓，兼容类已删 ✓）、`build` ✓、
  `verify_installed_jar` **229/229** ✓、已安装 ✓（探针脚本已删 ✓）。
* **未实测** ✓（交给玩家 ✓）：① 装那个**资源包**（+ EMF ✓）后切枪 ✓ 手臂应正常 ✓；
  ② BC 攻击后切枪 ✓；③ 铁魔法施法后切枪 ✓；④ **瘦皮肤**（Alex/slim ✓）手臂应**仍然是细的** ✓；
  ⑤ 什么动画模组/资源包都不装时 ✓ 手臂应与以前**完全一致** ✓。
* **仍未动的另一条通路** ✓：动画库/资源包可能在**动画播放期间**自己画一套第一人称模型 ✓
  （PlayerAnimator 的 `FirstPersonMode` / EMF 的同类行为 ✓）⇒ 那时可能看到**两套手臂 / 枪不见** ✗ ——
  这是**独立**问题 ✓（不是"姿势泄漏" ✗），需要 API 级处理 ✓，等你确认现象再动 ✓。

---

## 82.27 命中 / 爆头音效改动：**试过、已按玩家决定全部回退** ✓

### 82.27.1 做了什么、为什么回退 ✓
* 玩家提出"scgun 自带的命中音效和爆头音效反馈不够强" ✓ ⇒ 本轮做了一版 ✓：
  ① 给**普通命中生物**补上声音 ✓（0.5.5 原本 `return null` = 完全无声 ✓）；
  ② 爆头改成"`entity.arrow.hit_player` 1.2 **+ 叠一层**确认音" ✓；
  ③ 每个类别独立的音效 id 与音量 config ✓（共 8 个新键 ✓）；
  ④ **每 tick 每类去重** ✓（霰弹枪一枪 26 个命中包 ⇒ 不然 26 个 UI 音一起响 ✓）；
  ⑤ 之后玩家提供了 `E:\音效素材\Hitmarker.ogg` ✓ ⇒ 作为爆头确认音接入 ✓（新资源 + `sounds.json` + `ModSounds.HITMARKER` ✓）。
* 玩家实测后判定**"没什么用"** ✓ ⇒ 按要求**全部回退** ✓：
  `src/` 与 `src/main/resources/` 现在与改动前的 `e8d1306` **逐字节一致** ✓；
  新增的 `tools/audit_hit_feedback.py` 删除 ✓、`verify_installed_jar` 的那 7 条检查撤销 ✓、
  `Config` 的 8 个新键撤销 ✓、`sounds.json`/`ModSounds`/`.ogg` 全部撤销 ✓。
  （`Hitmarker.ogg` **没有被删除** ✓ —— 我只是复制进过仓库 ✓，原文件仍在 `E:\音效素材\` ✓。）

### 82.27.2 留下的结论 ✓（**要再做时的起点就在这里** ✓，都是与"改不改"无关的事实 ✓）
1. **0.5.5 的普通命中本来就完全没有声音** ✓（`getHitSound(...)` 对"非暴击非爆头"直接 `return null` ✓）
   ⇒ 当时玩家感觉"反馈弱"**有客观依据** ✓；爆头用的是 `entity.player.attack.knockback` ✓（**挥空**声 ✓），
   音量全部写死 1.0 ✗、没有任何可调项 ✓。
2. **霰弹枪是"每颗弹丸一个命中包"** ✓ ⇒ **任何**"每次命中播一个音/闪一次标记"的改动**都必须按 tick 去重** ✓，
   否则一枪最多 26 个 UI 音同时播 = 糊成噪声 ✓。这条与音效本身无关 ✓，是通用结论 ✓。
3. **命中包只发给射手** ✓（`PacketHandler...sendToPlayer(() -> (ServerPlayer)this.shooter, ...)` ✓）
   ⇒ 射手上的**本地**反馈（音效 / HUD）是安全的 ✓，不会打扰别人 ✓。
4. **`scguns:item.ping.ping` 不能用** ✓：玩家指出那是**亿宏的换弹音效** ✓ ⇒ 既是借来的素材 ✗、
   听感也是"换弹"而不是"打中" ✗。以后想加命中提示音**别拿它** ✓。
5. **`Hitmarker.ogg` 可用性已核实** ✓（脚本解析容器与识别头 ✓，不是看扩展名 ✓）：
   Ogg Vorbis ✓、**单声道** ✓、**48000 Hz** ✓、**0.106 秒** ✓ ⇒ 以后要用可以直接复制进
   `assets/scguns/sounds/` ✓ 并在 `sounds.json` 里登记 ✓（示例写法见本次回退前的提交 `c66e5c1` ✓）。
6. **审计规则自己也会写错** ✓：这一次 9 条反向对照里有 **2 条是"规则写太松"** ✗
   （只查"有没有提到音效名" ⇒ 把开关改成 `false` 也能蒙混 ✓；只查 config **字段名** ⇒
   `define` 的键被改名、玩家丢了旋钮也发现不了 ✓），还有 **1 条误报** ✗（被禁的素材 id 写在我的**注释字符串**里 ✓，
   而规则查的是整份文件 ✓）⇒ **反向验证同时也在验规则** ✓，规则会有假阳性也有假阴性 ✓。
7. **"默认音效 id 必须真的存在"这条检查已随回退撤掉** ✓（`minecraft:` 视为原版 ✓；
   `scguns:` 必须在 `sounds.json` 有条目 ✓ 且 `.ogg` 真在磁盘上 ✓；其它命名空间直接报错 ✓）——
   如果以后再往 config 里加音效 id ✓，**值得把这条重新加回来** ✓（它正好能挡住"拿别人的素材当默认值" ✓）。

---

## 82.28 命中音效真正的问题：**被枪声掩蔽**（玩家自己找到的原因 ✓）——本轮按这个原因重做 ✓

### 82.28.1 玩家给的原因 ✓（这才是根因 ✓）
* "实际上爆头的音效被枪声盖过去了，所以听起来没有反馈" ✓。
* ⇒ **§82.27 那一版失败的原因清楚了** ✓：它只是**加声音、加音量键、加去重** ✗，
  但**没有处理"同一刻响的枪声"** ✗ —— 声音本来就在播 ✓，只是**听不见** ✓。
  这解释了当时的结论"没什么用" ✓：反馈的瓶颈不在"有没有音效" ✗，而在**可听性** ✓。

### 82.28.2 量化 ✓（掩蔽为什么必然发生 ✓，两处测量 ✓）
* **枪声长度** ✓（脚本解析 45 个 `item/*/fire.ogg` 的 Ogg 页 granule ✓）：**中位数 1.000 秒** ✓、
  平均 1.258 秒 ✓、**卡宾 3.767 秒** ✗、火箭筒 4.920 秒 ✗、最短的 0.377 秒 ✓。
* **枪声响度** ✓：`GunModifierHelper.getFireSoundVolume` **从 1.0 起** ✓（只有配件 modifier 能改 ✓、
  上限 clamp 到 16 ✓），而射手听到的那一发是 `Attenuation.NONE` 的本地播放 ✓ ⇒
  **枪声就是 1.0** ✓ —— 也就是说旧代码那个命中音**也是 1.0** ✓，**响度并不吃亏** ✗，
  吃的是"**时长 + 频谱**"✗：短促点击被 1~4 秒的宽带枪声**时间掩蔽** + **频率掩蔽**掉 ✓。
* ⇒ **"延迟"救不了它** ✓（枪声太长 ✓：延迟到 3 tick 之后仍在枪声里 ✗），
  所以**主要手段必须是"抬高音调"** ✓（把能量搬到枪声频段之上 ✓）+ **提高音量** ✓（不能只是"相等" ✓），
  延迟只是**次要**手段 ✓（躲开起爆瞬间的瞬态 ✓）。

### 82.28.3 修法 ✓（只针对"可听性" ✓，不是重做反馈系统 ✓）
1. **不再在收包当刻播** ✓：`handleProjectileHitEntity` 改为 `scheduleHitSound(...)` ✓ ——
   命中包与开火是**同一 tick** ✓，这就是问题本身 ✓。
2. **新增一个每 tick 排空的队列** ✓（`pendingHitSounds` ✓ + `ClientPlayHandler.tickHitSounds()` ✓，
   由既有的 `ClientHandler.onClientTick` 驱动 ✓）：记录 `dueTick` ✓、**有上限 8** ✓（tick 卡住也不会无限增长 ✓）、
   无 level 时清空 ✓。
3. **三个 config 键** ✓（都在 `sounds` 段 ✓，注释写明"为什么不是 1.0" ✓）：
   `hitSoundDelayTicks` 默认 **3** ✓、`hitSoundVolume` 默认 **2.0**（0–8 ✓）、`hitSoundPitch` 默认 **1.8**（0.5–2.0 ✓）
   + 0.1 的随机音调抖动 ✓（避免连发听起来是同一个被裁的采样 ✓）。
4. **用玩家给的 `scguns:hit.hitmarker`** ✓ 作为 `headshotSound` 默认值 ✓（0.106 秒的短点击 ✓ =
   这种场景的正确素材 ✓）✓；`getHitSound` 的降级回落仍是原版音 ✓（配置写错不会无声 ✓）。
5. **没有**重新引入"给普通命中补声音/每类独立音量/叠层" ✗（那些是 §82.27 被回退的内容 ✓）——
   本轮只动"让它被听见" ✓；普通命中在 0.5.5 本来就无声 ✓，这一点保持不变 ✓。

### 82.28.4 新增审计 `tools/audit_hit_masking.py`（第 37 个 ✓）
* 四条规则 ✓：① 命中音**必须**经 `scheduleHitSound` 排队 ✓、`handleProjectileHitEntity` 里**不得**直接 `play` ✓；
  ② 队列**必须**每 tick 被排空 ✓（有 `dueTick` 比较 ✓、无 level 清空 ✓）且**上限必须是小的具体数字** ✓
  （不是"有字段就行" ✓）；③ 三个默认值**必须**越过失衡点 ✓（延迟 ≥ 1 ✓、音量 ≥ 1.5 ✓、音调 ≥ 1.5 ✓）；
  ④ 配置里的命中音**必须真的存在** ✓（沿用 §82.27 那条 ✓：`scguns:` 必须在 `sounds.json` ✓ 且 `.ogg` 在磁盘 ✓；
  其它命名空间报错 ✓）。
* **反向验证 11/11 全部被抓 ✓**，但过程里又踩了两次坑 ✓：
  ① 第一版对照脚本**用了 LF** ✗ 而这三个文件在磁盘上是 **CRLF** ✗ ⇒ 4 条对照**根本没生效** ✓
  （"SETUP FAILED"）⇒ 那几条规则其实是**未经验证**的 ✓；改成不含换行的模式后全部生效 ✓。
  **教训：对照必须确认自己真的改到了文件** ✓（这次脚本会打印 SETUP FAILED ✓ 才没有默默放过 ✓）。
  ② "队列上限"那条规则**只查字段名存在** ✗ ⇒ 把值改成 `Integer.MAX_VALUE` 也能过 ✓ ⇒
  改成**解析数值并要求 ≤ 64** ✓。**又一次：规则比代码更容易写松** ✓。

### 82.28.5 验收与**未实测** ✓
* **37 个审计全 0** ✓、`javac` 0 错误 ✓（1009 文件 ✓）、`build` ✓、`verify_installed_jar` **236/236** ✓
  （新增 7 条 ✓：队列 ✓、排空 ✓、两个 anti-masking 配置键 ✓、素材文件 ✓、`sounds.json` ✓、事件注册 ✓）、已安装 ✓。
* **未实测** ✓（交给玩家 ✓）：① 爆头时那个点击**应该能听出来了** ✓（原来是被枪声盖住 ✓）；
  ② 若还是偏弱 ⇒ **先加 `hitSoundPitch`（最高 2.0 ✓）** ✓，这是对付频率掩蔽最有效的一档 ✓；
  ③ 若觉得延迟明显 ⇒ 把 `hitSoundDelayTicks` 降到 1–2 ✓（0 = 立即 ✓，也就是回到被掩蔽的状态 ✓）；
  ④ 想让它更响 ⇒ `hitSoundVolume` 往上调（0–8 ✓）✓；⑤ 把 `headshotSound` 换回原版音也行 ✓（`minecraft:` 开头 ✓）。

---

## 82.29 枪械等级解锁提示：**"袭击"字样去掉** + 等级列表漏掉本级（玩家报的文案 bug ✓）

### 82.29.1 玩家报告 ✓
* 玩家贴图：解锁【边疆】后第二行却写"现在可能会出现【古典】的敌人和袭击！" ✓；
  随后又明确要求：**"袭击字眼应该去掉"** ✓（`你获得了【铁】的枪械！现在可能会出现【铜、边疆、古典】的敌人和袭击！` ✓）。

### 82.29.2 根因（**一行文案 + 一个玩法 bug，同一个原因** ✓）
* `GunTier.getAvailableMobTiers()` 只返回 `previousTierIds` ✓（**不含自己** ✗）——
  而 `GunTiers` 里 `FRONTIER.addPreviousTier("antique")` ✓ ⇒ 解锁【边疆】时列表 = **[古典]** ✗ ⇒
  文案说【古典】✗；**更严重的是**：`GunnerMobSpawner.equipProgressionGun` **用的就是这个列表** ✓
  ⇒ **边疆枪手永远不可能被装备边疆枪械** ✗✗（最新一级永久不可达 ✗）。
  旁证 ✓：`equipProgressionGun` 的权重是"前段常见 / 尾段罕见" ✓ ⇒ 设计上**最新一级应该是稀有尾段** ✓，
  而当前列表里根本没有它 ✗。
* "袭击"为什么错 ✓：突袭**不是按枪械等级绑定的** ✓（`raid_level` 绑定 ✓，且突袭有自己那一行 ✓）⇒
  "【铜】的袭击"**不存在** ✗ —— 这句话把等级名（描述枪手的枪 ✓）和突袭混在一起了 ✓✓。
* 第三行原来还会**重复** ✓：`getRaidsForLevel(tier.raidLevel)` 是"≤该等级的全部突袭" ✗ ⇒
  边疆与古典的 `raidLevel` 都是 1 ✓ ⇒ 解锁边疆时把古典那次已经公布过的两条又列一遍 ✗。

### 82.29.3 修法 ✓
1. `GunTier.getAvailableMobTiers()` **补上自己** ✓（`level > 0` 时 `tiers.add(this)` ✓，`none`（0 级）不入列 ✓）；
   **放在最后** ✓ —— 权重按位置取值 ✓ ⇒ 最新一级保持"稀有" ✓。
2. 新增 `getAvailableMobTiersNewestFirst()` ✓（按 `level` **降序** ✓）**专供文案** ✓ ——
   不依赖 `GunTiers` 的书写顺序（今天恰好是新→旧 ✓，但文案不该依赖这个 ✓）。
3. 文案键 `progression.scguns.enemies_and_raids_can_spawn` ✗ **改名** ✓ 为
   `progression.scguns.enemies_can_spawn` ✓（名字里不再承诺突袭 ✓），两个语言文件同步 ✓：
   EN `[%s] enemies may now appear!` ✓ / ZH `现在可能会出现【%s】的敌人！` ✓（**去掉"和袭击"** ✓）。
4. `sendRaidUnlockedMessage` 改成**只报本级新增** ✓：以"上一级们的最高 `raidLevel`"为下界 ✓，
   只列 `level > previousRaidLevel` 的突袭 ✓；**没有新增就整行不出现** ✓。
5. 语言文件**逐行替换** ✓（不 re-serialize ✓ —— §40.3 的教训 ✓），改后 `audit_lang_keys` 仍 **1825/1825 键对齐** ✓。

### 82.29.4 修复后的实际输出 ✓（脚本按真实表+语言文件模拟 ✓，非手写 ✓）
```
解锁【古典】  你获得了【古典】的枪械！ / 现在可能会出现【古典】的敌人！ / 现在可能针对你的袭击：古典突袭、边疆突袭
解锁【边疆】  你获得了【边疆】的枪械！ / 现在可能会出现【边疆、古典】的敌人！ / （本级无新突袭 ⇒ 该行不出现）
解锁【锈岭】  你获得了【锈岭】的枪械！ / 现在可能会出现【锈岭、边疆、古典】的敌人！ / 现在可能针对你的袭击：锈岭突袭
解锁【联邦】  你获得了【联邦】的枪械！ / 现在可能会出现【联邦、锈岭、边疆、古典】的敌人！ / 现在可能针对你的袭击：联邦突袭、海洋突袭、扫荡者突袭
```
* 玩家那两行的两个问题都消失 ✓：**新解锁的等级排在最前** ✓、**"袭击"不再出现** ✓；
  突袭行也变成"本级真正新增的那些" ✓（边疆那档不再重复 ✓、锈岭那档只报锈岭突袭 ✓）。
* 这个模拟脚本**已提升为常驻工具** ✓：`python tools/show_progression_messages.py` ✓（直接读 `GunTiers` 表 + `raids/*.json` + 语言文件 ✓，
  以后改文案不用进游戏就能核对 ✓）。

### 82.29.7 等级名与突袭名对齐阵营（玩家后续要求 ✓）
* 玩家："进度提示的**铜**在文案内应该改为**锈岭**、**铁**在文案内改为**联邦**" ✓。
* 依据 ✓（**等级名与突袭 Boss 名本来就自相矛盾** ✓）：`raid.scguns.copper.name` 已经是"召唤**锈岭**集体" ✓
  （EN `Summons the Rust Ridge Collective` ✓）、`raid.scguns.iron.name` 是"召唤**联邦**军备联合会" ✓
  （EN `Summons the Federal Armaments Consortium` ✓）⇒ 阵营名一直是锈岭/联邦 ✓，
  只有**等级名**（`gun_tier.scguns.copper`=`铜` ✗、`iron`=`铁` ✗）和**突袭标题**（`raid.scguns.copper`=`铜突袭` ✗）没跟上 ✓。
* 改动 ✓（**只改 zh_cn，逐行替换** ✓ 不 re-serialize ✓）：
  `gun_tier.scguns.copper` 铜 → **锈岭** ✓、`gun_tier.scguns.iron` 铁 → **联邦** ✓、
  `raid.scguns.copper` 铜突袭 → **锈岭突袭** ✓、`raid.scguns.iron` 铁突袭 → **联邦突袭** ✓
  （突袭标题一并改 ✓ —— 否则会出现"【锈岭】的敌人 … 铜突袭"这种同一段文字里两名并存 ✗）；
  Boss 那两个 `.name` 键**本来就是阵营名** ✓ 不用动 ✓。改后 `audit_lang_keys` 仍 **1825/1825 键对齐** ✓。
* **影响面** ✓：这几个键同时被**解锁消息**与 `/scguns … progression` **指令输出**使用 ✓
  ⇒ 两处一起改名 ✓（这是想要的 ✓，若只想改消息、指令保留旧名 ✗，需要另加一套显示键 ✓，说一声即可 ✓）。
* **en_us 没动** ✓（仍是 `Copper` / `Iron` / `Copper Raid` / `Iron Raid` ✓）——
  英文那边其实有同样的不一致（`Copper Raid` 对 `Rust Ridge Collective` ✗）✓，要改的话给我英文用词即可 ✓（我不猜 ✓）。
* 顺手修正一次自己的错 ✓：第一版改名脚本把键名拼接写错 ✗ ⇒ 生成的 JSON 坏掉 ✓（`json` 报 line 398 ✗）⇒
  `git checkout` 还原后改成**整对 `"键": "值"` 替换并断言唯一匹配** ✓。**教训：语言文件改动必须先能解析回来再算完成** ✓。


### 82.29.5 新增审计 `tools/audit_progression_messages.py`（第 38 个 ✓）
* 四条规则 ✓：① `getAvailableMobTiers` **必须**含自己 ✓ 且**必须**有 `level > 0` 守卫 ✓
  （否则 0 级 `none` 会被塞给生成器 ✓）；② 文案**必须**用 `getAvailableMobTiersNewestFirst()` ✓ 且该方法**必须**按等级降序 ✓；
  ③ 敌人句子的**键名与文本都不许出现突袭字样** ✓（`raid`/`袭击` ✓ —— 正是玩家这次的诉求 ✓）；
  ④ 突袭行**必须**用上一级的最高 `raidLevel` 做下界 ✓、**必须**在没有新增时跳过 ✓。
* **反向验证 8/8 全部被抓 ✓**；其中一次是**规则自己写松** ✓：最初只检查 `previousRaidLevel` **这个名字出现过** ✗
  ⇒ 把它赋成常量 `-999` 也能过 ✓（那等于"全部突袭都算新" ✗ = 又回到重复的老 bug ✓）⇒
  改成**必须**匹配 `previousRaidLevel = Math.max(..., ...getRaidLevel())` ✓。**（同类教训第三次 ✓：规则比代码更难写对 ✓。）**
* `verify_installed_jar` **239/239** ✓（新增 3 条 ✓：`GunTier` 里有 `getAvailableMobTiersNewestFirst` ✓、
  随包 `en_us.json` 里有 `enemies_can_spawn` ✓、**两个语言文件里都不再有** `enemies_and_raids_can_spawn` ✓）。

### 82.29.6 验收与**未实测** ✓
* **38 个审计全 0** ✓、`javac` 0 错误 ✓（1009 文件 ✓）、`build` ✓、`verify_installed_jar` **239/239** ✓、已安装 ✓。
* **未实测** ✓（交给玩家 ✓）：① 再解锁一级看第二行 ✓（新等级在最前、**没有"袭击"二字** ✓）；
  ② **新增的行为改动** ✓：枪手**现在真的会拿最新等级的枪** ✓（以前永远不会 ✓）⇒
  若你觉得"敌人不该立刻跟上玩家的等级" ✓，说一声即可改回"只到上一级" ✓（一行 ✓）；③ 突袭行只在真有新增时出现 ✓。

---

## 82.30 下界硫磺矿石"破坏掉本体"：掉落表**根本没加载** ✓（1.20.1 字段名没跟上 + 缺 `type` ✓）

### 82.30.1 玩家报告 ✓
* "下界硫磺矿石改坏了，破坏直接掉本体" ✓。

### 82.30.2 根因 ✓（掉落表在、JSON 也是合法 ✓，但**编解码器解析失败** ⇒ 等同于没有这张表 ✓）
* `data/scguns/loot_table/blocks/nether_sulfur_ore.json` **存在且是合法 JSON** ✓ ⇒ 单看文件完全正常 ✓；
  但它里面的附魔谓词写的是 **`"enchantment"`（单数）** ✗ —— 1.21 的正确字段是 **`"enchantments"`** ✓
  （原版 `loot_table/blocks/diamond_ore.json` 逐字对照 ✓：`"minecraft:enchantments": [ { "enchantments": "minecraft:silk_touch", … } ]` ✓）。
  MC 用**严格 codec** 解析掉落表 ✓ ⇒ 一个未知字段就让**整张表解析失败** ✗ ⇒ 表等于不存在 ✓ ⇒
  方块退回"掉自己" ✓✓ —— 这就是玩家看到的现象 ✓。
* **同一个错误出现在 28 个文件 / 29 处谓词** ✓（硫磺三种矿 ✓、晶碳矿 ✓、各种硝石玻璃 ✓、富磷矿 ✓、补给箱 ✓、
  硫磺喷口 ✓、地热喷口 ✓ …）⇒ 只有玩家挖到的那一种被注意到 ✓。
* **反向提醒** ✓：`"enchantment"`（单数）在 `minecraft:apply_bonus` 和 `minecraft:enchanted_count_increase`
  里**是正确的** ✓（前者由原版 `deepslate_redstone_ore.json` 证实 ✓，后者由函数 codec 的字节码证实 ✓：
  `fieldOf("enchantment")` ✓）⇒ **整词批量替换会把 25 处 fortune 和 18 处 looting 一起改坏** ✗✗。
  所以必须**结构化**判断"这个 `enchantment` 在不在附魔谓词里" ✓（本轮就是这么做的 ✓）。
* 第二类 ✓：**10 张突袭 Boss 掉落表** 用了 1.20.1 的 `"treasure": true` ✗（`enchant_with_levels` 函数 ✓）——
  1.21 改成 `"options": "#minecraft:on_random_loot"` ✓（原版随机战利品表就是这么写的 ✓；
  该标签内容 = non_treasure + 两种诅咒 + 冰霜行者 + 经验修补 ✓ = 正是 `treasure:true` 当年允许的集合 ✓）。
* 第三类 ✓（**顺带查出来的、玩家还没遇到的** ✓）：**11 张箱子掉落表没有顶层 `type`** ✗
  （原版所有箱子表都是 `"type": "minecraft:chest"` ✓）⇒ 它们**也从来没加载过** ✗ ⇒
  被 `data/scguns/loot_modifiers/add_loot_*.json` 注入到原版箱子（远古城市 ✓、堡垒 ✓、埋藏宝藏 ✓、地牢 ✓、
  废弃矿井 ✓、要塞 ✓、末地城 ✓、Tinker 宝库 ✓…）的**枪械战利品一直是空的** ✗✓。
  **0.5.5 原版同样缺 `type`** ✓ ⇒ 这是**本体就有的 bug** ✓ 不是移植引入 ✓；本轮一并补上 ✓。

### 82.30.3 修法 ✓（逐行替换 ✓ 保留格式 ✓；改完立刻全量重新解析 ✓）
1. 28 个文件 / 29 处附魔谓词：`"enchantment": "minecraft:silk_touch"` → **`"enchantments"`** ✓
   （**按文件断言"文本出现次数 == 结构化遍历次数"** ✓ —— 否则宁可不改 ✓）。
2. 10 张 Boss 表：`"treasure": true` → **`"options": "#minecraft:on_random_loot"`** ✓。
3. 11 张箱子表：补上顶层 **`"type": "minecraft:chest"`** ✓（与原版写法一致 ✓）。
4. **`bonusMultiplier` 保持不变** ✓ —— 我先怀疑它是旧字段 ✗，但原版 `deepslate_redstone_ore.json` 证明
   它在 1.21.1 **仍然正确** ✓（21 处原样保留 ✓）。**差点改错，靠原版数据挡住了** ✓。

### 82.30.4 新增审计 `tools/audit_loot_tables.py`（第 39 个 ✓）
* 五条规则 ✓：① 每张表**必须是合法 JSON** ✓；② **不得**在附魔谓词里用单数 `enchantment` ✓（结构化判断 ✓）；
  ③ mod 用到的**每个键都必须出现在原版掉落表里** ✓（从 `client-extra` jar 的 1178 张原版表提取 94 个键 ✓）——
  这条**不需要记住字段名** ✓，任何"被改名/被删除"的字段都会被抓 ✓（`treasure` 正是这样被抓的 ✓）；
  ④ 表里引用的每个 `scguns:` 物品 **必须真的注册过** ✓（扫 `ModItems`/`ModBlocks` ✓）；
  ⑤ **必须有顶层 `type`** ✓ 且取值是原版用过的 ✓。
* **反向验证 7/7 全部被抓 ✓**：把谓词改回单数（= 玩家报的那个 bug ✓）、写一个原版没有的键 ✓、
  引用不存在的物品 ✓、`type` 用原版没见过的值 ✓、删掉 `type` ✓、把 `treasure` 写回 Boss 表 ✓、
  真的弄坏 JSON（删右花括号 ✓）。
* 过程中**两次是自己写松/写偏** ✗✓：① 首版规则只匹配 `register("id")` ✗ ⇒ `registerBurnable(` 注册的三个方块
  被误报 ✗ ⇒ 改成匹配**任意 `register*` 帮助函数** ✓；② 首版 `type` 规则用**首个正则匹配** ✗ ⇒ 抓到的是池内条目的
  `"minecraft:item"` ✗ ⇒ 十张箱子表被误报 ✓ ⇒ 改成读**解析后的顶层 `type`** ✓。
  **规则必须用解析后的结构，而不是"文件里第一个长这样的字符串"** ✓。
* `verify_installed_jar` **243/243** ✓（新增 4 条 ✓：报的那张矿表用 `enchantments` ✓、箱子表有 `type` ✓、
  **随包的掉落表里不得再出现单数谓词** ✓、**不得再出现 `treasure`** ✓ —— 后两条是**全树反向检查** ✓）。

### 82.30.5 验收与**未实测** ✓
* **39 个审计全 0** ✓、`javac` 0 错误 ✓（1009 文件 ✓）、`build` ✓、`verify_installed_jar` **243/243** ✓、已安装 ✓。
* **未实测** ✓（交给玩家 ✓）：① **下界硫磺矿石**破坏应掉 **2–3 个硫磺碎块** ✓（精准采集则掉本体 ✓ —— 这次是**该掉的时候才掉** ✓）；
  ② 同理 **硫磺矿 / 深板岩硫磺矿 / 晶碳矿 / 硝石玻璃 / 富磷矿** 等 28 张表都恢复了 ✓；
  ③ **地牢/要塞/远古城市/埋藏宝藏/末地城/矿井等箱子应该开始出现枪械战利品** ✓（以前一直是空的 ✓）；
  ④ 突袭 Boss 掉落被附魔的装备时不再整张表失效 ✓（30 级随机附魔 + 随机战利品附魔池 ✓）。

---

## 82.31 枪手生物的枪"满耐久" ✓（玩家纠正了我的方向 ✓；顺带修了审计工具的一个静默漏报隐患 ✓）

### 82.31.1 玩家的两次报告 ✓（第二次是纠正 ✓）
* 先："枪手生物手持的枪械都是满耐久的" ✓；
* 再（**纠正** ✓）："stop，**刷怪蛋放出来的**枪手生物枪械是满耐久的，**其他的貌似是有的**" ✓。
* ⇒ 我原本要做的"给所有生物枪加磨损"是**过度推广** ✗（会覆盖已经正确的路径 ✗）⇒ 按纠正缩小范围 ✓。

### 82.31.2 两条装配路径 ✓（这解释了玩家看到的差异 ✓）
* **JSON 路径** ✓：`data/scguns/entity/equipment/*.json` ✓ 给 mod **自己**的生物
  （`adjudicator` ✓、`blunderer` ✓、`cog_knight` ✓、`cog_minion` ✓、`finforcer` ✓、`subjugator` ✓ …）配了枪 ✓，
  并且**写了耐久范围 `min_durability: 0.2` / `max_durability: 0.6`** ✓ ⇒ `EntityEquipmentConfig` 会**按比例扣耐久** ✓
  ⇒ 这些生物手里的枪**是旧的** ✓✓ —— 玩家说的"其他的貌似是有的"就是它们 ✓。
* **代码路径** ✓：主题枪手 ✓ / 进度枪手 ✓ / 警卫（GV 兼容 ✓）三条都走 `GunnerMobSpawner.createModifiedGun` ✓，
  它只填 `AmmoCount` ✓、**从不设耐久** ✗ ⇒ 出来的枪全新 ✓✓ —— 刷怪蛋放出来的枪手正是这条 ✓。
* 另一条证据 ✓：**生物开火不磨损枪械** ✗（`MobGunFire`/`GunAttackGoal` 路径里没有任何 `hurtAndBreak` ✓）
  ⇒ 也就是说代码路径的枪**永远不会**变旧 ✓，玩家看到的"满耐久"就是这个 ✓。

### 82.31.3 修法 ✓（只动代码路径 ✓；JSON 路径保持原样 ✓）
* 新增 `MobGunDurability.roll(ItemStack, RandomSource)` ✓：按 `Config.COMMON.gunnerMobs.mobGunMinDurability`/
  `mobGunMaxDurability`（**默认 0.2 / 0.6** ✓ = 与 `entity/equipment/*.json` 同一套数值 ✓）随机取剩余耐久比例 ✓，
  `Mth.clamp` 保证不超过上限 ✓、不可损坏物品直接跳过 ✓、`min`/`max` 顺序写反也能容错 ✓。
* 调用点**只有一处** ✓ —— `GunnerMobSpawner.createModifiedGun` ✓：它正好是主题枪手 ✓、进度枪手 ✓、
  警卫三条路径**共用的**那一个 ✓（前面几轮反复提到"这个模式有三份拷贝" ✓，这是第三份 ✓）✓。
* **JSON 路径故意不调用** ✓：那些文件每条装备自带范围 ✓，再滚一次会把它覆盖掉 ✗ ⇒ 审计里专门有一条规则守这个 ✓。

### 82.31.4 顺带修：**审计工具自己的静默漏报** ✓（本轮最值得记的一条 ✓）
* 症状 ✓：新审计初版报"Config 里没有 `mobGunMinDurability`" ✗ —— 而那个配置项**就在文件里** ✓。
* 原因 ✓：我这次写的配置注释里含 **`data/scguns/entity/equipment/*.json`** ✓ —— 这个 `/*` 在**字符串字面量**里 ✓，
  但我的注释剥离器**不认识字符串** ✗ ⇒ 把 `/*` 当成块注释开头 ✓ ⇒ **把后面的代码整段删掉** ✓ ⇒
  规则于是看不到配置项 ✓ = **假阴性**（审计最不该有的失败方式 ✓）。
* 同类修复 ✓：全仓扫了一遍 ✓ ——
  ① 6 个审计用的是同一种状态机剥离器 ✓ ⇒ 机械替换为**认识字符串**的版本 ✓
  （`audit_arm_render_reset` ✓、`audit_banzai_charge` ✓、`audit_gui_render_cost` ✓、`audit_hit_masking` ✓、
  `audit_progression_messages` ✓、`audit_synced_state` ✓）；
  ② 另外 3 个用的是**正则**剥离器 ✗（`re.sub(r"/\*.*?\*/", …)` ✓）⇒ 危险形态是"字符串里的 `/*` + 后面某处的 `*/`" ✗
  （会吞掉两者之间的全部内容 ✓）⇒ `audit_client_config_side` ✓、`audit_guard_compat` ✓、`audit_raid_cooldown` ✓
  也一并替换 ✓。
* 替换后**全部 40 个审计仍然全 0** ✓（说明这三处目前恰好没被抓到 ✓，但隐患已经消除 ✓）；
  `audit_override_drift` 用的是 `code_only` ✓（本来就清字符串 ✓）不受影响 ✓。
* **教训** ✓：**字符串字面量里的 `/*` 与注释是两回事** ✓ —— 剥离注释必须认识字符串 ✓，
  否则审计会"看不到代码"而给出假阴性 ✓；而假阴性比报错危险得多 ✓。

### 82.31.5 新增审计 `tools/audit_mob_gun_durability.py`（第 40 个 ✓）
* 四条规则 ✓：① 两个耐久比例必须是 config 选项 ✓ 且默认值必须是**小于 1 的分数** ✓（默认 1.0 = 又回到满耐久 ✗ = 玩家报的 bug ✓）；
  ② `roll` 必须**跳过不可损坏物品** ✓、必须**读两个 config 键** ✓（只读一个是把另一端写死 ✗）、必须 `clamp` ✓；
  ③ **代码路径必须真的调用它** ✓；④ **JSON 路径不得调用** ✓（否则覆盖那些文件自己的范围 ✓）。
* **反向验证 6/6 全部被抓 ✓**（含"把默认上限改回 1.0"= 复现玩家报的 bug ✓、"JSON 路径重复滚一次" ✓）。
  其中一条**第一次漏报** ✗：规则原本只查 `Config.COMMON` 出现过 ✓ ⇒ 把其中一端写死成常量也能过 ✓ ⇒
  改成**两个键都必须出现在 `roll` 里** ✓（**同类教训第四次** ✓）。
* `verify_installed_jar` **247/247** ✓（新增 4 条 ✓：两个配置键 ✓、`MobGunDurability` 随包 ✓、
  `GunnerMobSpawner` 里**确实引用了它** ✓）。

### 82.31.6 验收与**未实测** ✓
* **40 个审计全 0** ✓、`javac` 0 错误 ✓（1010 文件 ✓）、`build` ✓、`verify_installed_jar` **247/247** ✓、已安装 ✓。
* **未实测** ✓（交给玩家 ✓）：① **刷怪蛋放出的枪手**手里的枪应是**旧的** ✓（20%–60% 剩余耐久 ✓）；
  ② mod 自己的生物（`adjudicator` 等）**保持原样** ✓（仍是 JSON 配的 0.2–0.6 ✓，没被叠加两次 ✓）；
  ③ 想调比例 ⇒ `mobGunMinDurability` / `mobGunMaxDurability` ✓（**设成 1.0/1.0 就等于回到满耐久** ✓）。
* **没动、等你发话的一处** ✓：**突袭 Boss / 随从**的武器走的是 `RaidManager.createModifiedGun` ✓（同样没有耐久 ✗ ✓）——
  本轮**按你的纠正只改了枪手路径** ✓；如果你也想让 Boss 的枪是旧的 ✓（它们的枪是掉落里最好的 ✓，这条对平衡影响最大 ✓），说一声 ✓（一处调用 ✓）。

---

## 82.32 刺刀冲锋有了自己的配置区 ✓（玩家要求：机制改动放进这个配置项 ✓）

### 82.32.1 玩家要求 ✓
* "我认为 scgun 自带的刺刀冲锋机制做的不好，做个配置选项，后面我会把对刺刀冲锋的机制更改放进这个配置项里" ✓。
* ⇒ 做法 ✓：把它**所有**写死的参数都搬成 `Config.COMMON.bayonetCharge` 下的选项 ✓，
  并在代码里**改为读这个区** ✓（否则旋钮是摆设 ✗）✓ —— 此后改机制就是改这个区 ✓。

### 82.32.2 搬进配置区的参数 ✓（默认值 = 代码原来写死的值 ✓）
| 选项 | 默认 | 原本写死在哪 |
| --- | --- | --- |
| `enabled` | true | **新增**：关掉后近战键改为普通刺刀捅击 ✓（不是变成空键 ✗） |
| `requireSprintToStart` | true | 起手要求疾跑 ✓（起手之后由下面那条容错接管 ✓） |
| `damageRadius` / `hitRadius` | 1.5 / 2.5 | 找目标的半径 / 实际触及 ✓ |
| `damageIntervalTicks` | 25 | 两次伤害之间的间隔 ✓ |
| `damageScalingLevel1/2/3` | **0.0**（原 3.0/5.5/7.0） | 速度伤害倍率 ✓（见 82.33：机制改为"枪械当前近战伤害" ⇒ 默认不再乘速度 ✓） |
| `knockbackGraceTicks` | 10 | 撞墙被弹开后的宽限 ✓（必须 > 原版 7 tick ✓） |
| `sprintLossToleranceTicks` | 20 | 疾跑标志丢失的容忍时间 ✓ |
| `minimumForwardSpeed` | 0.1 | "还在跑"的判定阈值 ✓ |
| `wallImpactEnabled` / `wallImpactCooldownTicks` | true / 20 | 撞墙反弹这整套 ✓ |
| `wallCheckDistance` / `wallCheckSpreadDegrees` | 1.0 / 30 | 撞墙检测的距离与扇形 ✓（30 度正好复现原来的 0/±10/±20/±30 射线 ✓） |
| `executeEnabled` / `executeHealthThreshold` | true / 15 | 处决开关与血量阈值 ✓（见 82.33 ✓） |
| `knockPlayerBackOnHit` / `endChargeOnHit` | true / true | 命中弹开玩家 ✓、命中是否结束冲锋 ✓（见 82.33 ✓） |
* 只保留 3 个**存档 tag 名**为常量 ✓（`KnockbackGracePeriod` 等 ✓ —— 它们不是可调项 ✓，改了会让旧存档里的状态读不到 ✓）。

### 82.32.3 顺带修掉两条**过时**的门禁检查 ✓
* `verify_installed_jar` 里有两条在 `MeleeAttackHandler.class` 里找 `BANZAI_SPRINT_LOST_TOLERANCE_TICKS` /
  `BANZAI_MIN_FORWARD_SPEED` ✗ —— 这两个常量已经变成配置项 ✓ ⇒ 字段名现在在 `Config$BayonetCharge` 上 ✓
  ⇒ 两条检查改指向配置类 ✓（**门禁的"字段名检查"必须跟着搬家 ✓**，否则改完机制门禁就红 ✓）。

---

## 82.33 刺刀冲锋机制重做：**单体 + 枪械当前近战伤害 + 命中弹开玩家 + 残血敌对生物处决** ✓（玩家指定 ✓）

### 82.33.1 玩家指定的机制 ✓
* "刺刀冲锋改为**单体伤害** ✓，如果刺到敌人造成**枪械当前的近战伤害** ✓，并把**玩家弹开** ✓，
  如果刺到的生物是**敌对生物**且**血量低于 15** 则**直接处决** ✓"。
* 参考对象 ✓：你想借鉴 **1.21.11+ 的长矛** ✓ —— 你随后把 **`spear-backport-neoforge-1.8.0`** 放进了实例 ✓，
  我用它当**权威参照**反查了原版机制 ✓：`KineticWeapon`（`hitboxMargin` / `contactCooldownTicks` / `delayTicks` /
  `forwardMovement` / `damageMultiplier` ✓）、`PiercingWeapon.stab`（穿刺 ✓、可选击退/下马 ✓）、
  `AttackRange`（min/max 触及 ✓）、`SpearUser`（穿刺冷却 + "刺中过几个" ✓）✓ —— 你给的机制与它同一族 ✓，
  本轮先**严格按你写的那四条**落地 ✓。

### 82.33.2 实现 ✓
1. **单体** ✓：`handleBanzaiMode` 的伤害分支不再遍历 `findTargetsInArea(...)` ✗ ⇒ 改为
   `findChargeTarget(player)` ✓（**正前方** ✓、`damageRadius` 内 ✓、`hitRadius` 触及内 ✓ 的**最近一个** ✓；
   背后的不刺 ✓）+ `stabWithBayonet(player, target)` ✓。
   `performMeleeAttackOnTarget` 的 AoE 分支整个删除 ✓（它只剩普通捅击这一个用途 ✓）。
2. **伤害 = 枪械当前近战伤害** ✓：新增 `meleeDamageOf(...)` ✓ —— 与普通捅击**完全相同**的算法 ✓
   （`ATTACK_DAMAGE` + 配件附加伤害 + 刺刀附魔伤害 + `gun.getGeneral().getMeleeDamage()` ✓）✓；
   速度倍率 `damageScalingLevel*` **默认改成 0.0** ✓ ⇒ 默认就是"枪械当前近战伤害" ✓；
   想留一点速度加成，把对应等级调 >0 即可 ✓（审计专门守住"默认必须是 0.0" ✓）。
3. **命中把玩家弹开** ✓：复用撞墙那套 `knockPlayerBack(player)` ✓（沿视线反向推 + 0.3 上抛 + `hurtMarked` ✓）
   ⇒ 刺中就等于把冲锋的动量还回去 ✓；由 `knockPlayerBackOnHit` 控制 ✓（默认开 ✓）。
4. **处决** ✓：`isExecutionTarget(target)` = `executeEnabled` ✓ 且 `target instanceof Enemy` ✓
   （原版的敌对生物标记 ✓ ⇒ **mod 生物也覆盖** ✓）且 `getHealth() < executeHealthThreshold`（默认 **15** ✓）✓；
   处决用 `target.hurt(playerAttack(player), Float.MAX_VALUE)` ✓ —— **不用 `kill()`** ✓：
   这样**战利品、经验、击杀归属都记在玩家头上** ✓（`kill()` 会丢掉归属 ✗）。
5. **命中是否结束冲锋** ✓ 由 `endChargeOnHit` 控制（默认结束 ✓）：刺中即消耗这次冲锋 ✓
   ⇒ 一次冲锋 = 一次突刺 ✓（想连续突刺就把它关掉 ✓）。

### 82.33.3 审计 `tools/audit_banzai_charge.py` 扩到"机制 + 旋钮"两层 ✓
* 原有规则保留 ✓（ticker 不得再查疾跑 ✓、撞墙判定必须在维持判定之前 ✓、tag 只能用常量 ✓、
  两个默认值必须满足外部约束 ✓：`knockbackGraceTicks > 7` ✓、`0 < minimumForwardSpeed < 0.2` ✓）。
* 新增：① `handleBanzaiMode` **必须**调 `stabWithBayonet` ✓ 且**不得**再出现 `performMeleeAttackOnTarget` ✓
  或遍历目标 ✗（**防止 AoE 悄悄回来** ✓）；② 这一版 19 个选项**每一个都必须在 `MeleeAttackHandler` 里被读到** ✓；
  ③ `damageScalingLevel*` 默认**必须**是 0.0 ✓；④ 处决**必须**检查 `instanceof Enemy` ✓ 且走两个配置项 ✓；
  ⑤ 处决**必须**是"压倒性伤害"而不是普通伤害 ✓；⑥ 弹开与结束冲锋**必须**在各自的开关后面 ✓。
* 规则作用域也修过一次 ✓：初版把 `instanceof Enemy` / 两个处决配置查在 `stabWithBayonet` 里 ✗，
  而它们在 `isExecutionTarget` 里 ✓ ⇒ 改为查对应方法 ✓（**规则要查"逻辑真正所在的方法"** ✓）。
* **反向验证 9/9 全部被抓 ✓**：把 AoE 循环放回去 ✓、改回旧区域攻击 ✓、处决丢掉敌对检查 ✓、
  丢掉阈值配置 ✓、处决退化成普通伤害 ✓、弹开脱离开关 ✓、速度倍率默认改回 3.0 ✓、
  选项改名后无人读取 ✓、关掉总开关后不再被读取 ✓。
* `verify_installed_jar` **256/256** ✓（新增 4 条 ✓：`stabWithBayonet` ✓、`isExecutionTarget` ✓、
  `executeHealthThreshold` ✓、`endChargeOnHit` ✓；另修好 2 条搬家的旧检查 ✓）。

### 82.33.4 验收与**未实测** ✓
* **40 个审计全 0** ✓、`javac` 0 错误 ✓（1010 文件 ✓）、`build` ✓、`verify_installed_jar` **256/256** ✓、已安装 ✓。
* **未实测** ✓（交给玩家 ✓）：① 冲锋撞到敌人 ⇒ **只伤那一个** ✓（周围不再被波及 ✓）；
  ② 伤害应等于同枪普通捅击 ✓（`damageScalingLevel*` 默认 0 ✓）；
  ③ 命中后**玩家被弹开** ✓；④ **敌对**生物血量 < 15 ⇒ **一刀处决** ✓（掉落/经验/击杀归属仍是玩家的 ✓；
  非敌对（村民/宠物 ✓）**不会**被处决 ✓）；⑤ 一次冲锋只刺一次 ✓（想连刺把 `endChargeOnHit` 关掉 ✓）。
* **可调项** ✓：`executeHealthThreshold`（15 ✓）、`knockPlayerBackOnHit` ✓、`endChargeOnHit` ✓、
  `damageScalingLevel1/2/3`（>0 = 恢复速度加成 ✓）、`enabled`（关掉后近战键仍是普通捅击 ✓）。
* **还没做的** ✓（长矛里其余部分 ✓，等你点名 ✓）：`spear-backport` 还有**蓄力/前冲位移**（`KineticWeapon.forwardMovement` ✓）、
  **穿刺冷却**（`SpearUser.isInPiercingCooldown` ✓）、**下马**（`dismounts` ✓）、**触及 min/max**（`AttackRange` ✓）、
  **按住蓄力的输入模型**（现在是按键切换 ✓ 不是长按 ✓）—— 这些都能直接加进 `bayonet_charge` ✓。

### 82.33.5 补充（玩家要求 ✓）：**新机制改为可选、默认关闭，原机制保留** ✓（见 §82.34 ✓）
* 玩家："把这个做成一个可选项，**默认关闭** ✓，**原先的刺刀冲锋机制留着** ✓" ✓ ⇒ 见下一节 ✓。

---

## 82.34 两套机制并存：原区域冲锋是**默认**，单体突刺是**选项** ✓

### 82.34.1 玩家要求 ✓
* "把这个做成一个可选项，默认关闭，原先的刺刀冲锋机制留着" ✓。
* ⇒ 不再"替换"✓ 而是"**并存 + 开关**"✓：
  * **默认（`singleTargetStab = false`）** ✓ = **0.5.5 原机制** ✓：每次判定对 `hitRadius` 内**所有**目标造成伤害 ✓，
    伤害按**玩家速度**缩放 ✓（`damageScalingLevel1/2/3` ✓ = **3.0 / 5.5 / 7.0** ✓，本轮已从 0.0 **恢复** ✓，
    因为它们是原机制的一部分 ✓）；没有命中弹开 ✓、没有处决 ✓、命中也不结束冲锋 ✓。
  * **开启（`singleTargetStab = true`）** ✓ = §82.33 的单体突刺 ✓：单体 ✓、枪械当前近战伤害（**不乘速度** ✓）、
    命中把玩家弹开 ✓、敌对且血量 < 15 处决 ✓、命中结束冲锋 ✓。
* 实现 ✓：`handleBanzaiMode` 的伤害分支按 `isSingleTargetStab()` 分岔 ✓
  ⇒ 走 `stabWithBayonet(...)` ✓ 或走 **`areaSweep(...)`** ✓（原逻辑原样搬进这个方法 ✓：
  区域扫描 ✓ + 速度倍率 ✓ + 每个目标粒子/击退/附魔效果 ✓，**不含**弹开与处决 ✓）。
  突刺那条**不再调用** `getBanzaiDamageMultiplier` ✓（否则就不是"枪械当前近战伤害"了 ✓）。
* 配置注释写明 ✓：`singleTargetStab` 的说明直接列出两种模式各做什么 ✓，
  且 `executeEnabled`/`executeHealthThreshold`/`knockPlayerBackOnHit`/`endChargeOnHit` 都标注"**只在 `singleTargetStab` 模式下生效**" ✓
  ⇒ 默认关掉时它们**不改变**原机制 ✓。

### 82.34.2 审计同步调整 ✓（第 40 个 ✓）
* 规则随之改变 ✓：① `singleTargetStab` 默认**必须**是 `false` ✓（"原机制才是交付的那套" ✓）；
  ② `handleBanzaiMode` **必须**同时引用 `isSingleTargetStab()` ✓、`stabWithBayonet(` ✓ 与 `areaSweep(` ✓（**两条路都必须在 ✓**）；
  ③ **`areaSweep` 必须**保留速度倍率 ✓（那是原机制的一部分 ✓）；④ **`stabWithBayonet` 不得**出现速度倍率 ✓；
  ⑤ `damageScalingLevel*` 默认**必须 > 0** ✓（本轮把上一节那条"必须 0.0"的规则**反向**过来 ✓ —— 规则是跟着机制走的 ✓）；
  ⑥ `handleBanzaiMode` 自身**不得**出现目标遍历 ✗（循环必须待在 `areaSweep` 里 ✓）；
  ⑦ 处决/弹开/结束冲锋仍必须在各自开关后 ✓ 且检查 `instanceof Enemy` ✓、用压倒性伤害 ✓。
* **反向验证 7/7 全部被抓 ✓**：把新机制改成默认 ✓、删掉原区域逻辑 ✓、开关不被读取 ✓、
  区域逻辑丢掉速度倍率 ✓、突刺又乘速度 ✓、把区域循环搬回 `handleBanzaiMode` ✓、速度倍率默认改回 0 ✓。
* `verify_installed_jar` **259/259** ✓（新增 3 条 ✓：`singleTargetStab` ✓、`areaSweep` ✓、`isSingleTargetStab` ✓）。

### 82.34.3 验收与**未实测** ✓
* **40 个审计全 0** ✓、`javac` 0 错误 ✓（1010 文件 ✓）、`build` ✓、`verify_installed_jar` **259/259** ✓、已安装 ✓。
* **未实测** ✓（交给玩家 ✓）：① **默认状态下**手感应与改之前**完全一致** ✓（区域伤害 + 速度倍率 ✓；
  唯一保留的是 §82.23 的"疾跑丢失容错"✓ 那是修 bug ✓ 不是机制 ✓）；
  ② 把 `singleTargetStab` 打开 ⇒ §82.33 的单体突刺 ✓；③ 打开后 `execute*`/`knockPlayerBackOnHit`/`endChargeOnHit` 才会生效 ✓。

---

# 83. 玩家报的三件事：Create 配方 0 tick / 没装 Sable 进存档崩 / 敌人枪械等级跟着玩家涨

三条互不相关，但撞上了同一类判断错误：**"方法里有个 mod 标志位的判断"和"0.5.5 是什么样"都不能靠读代码想当然**，
三条都要靠外部真值才能定 —— Create 的字节码、JVM 的链接期行为、0.5.5 的反编译产物。

## 83.1 Create 联动配方"全是 0 tick"：真正的 0 tick 只有 14 条，而**加错了会丢 45 条配方**

### 83.1.1 机制（全部 `javap` 实测，不是推断）

Create 6 用**一个**共享 codec 读这个字段，默认值是 **0**：

    ProcessingRecipeParams.CODEC  ->  Codec.INT.optionalFieldOf("processing_time", 0)

`ProcessingRecipe#getProcessingDuration()` 原样返回该字段，**没有任何机器会夹紧它**
⇒ 没写就是真的 0 tick。

**但同一份代码还会校验它**（这是第一版漏掉的一半）：

    ProcessingRecipe#validate  ->  if (processingDuration > 0 && !canSpecifyDuration())
                                    problems.add("Recipe specified a duration. Durations have no
                                                   impact on this type of recipe.")

`canSpecifyDuration()` 默认 `false`，只在**三处**被覆写：`AbstractCrushingRecipe`、
`processing/basin/BasinRecipe`、`kinetics/saw/CuttingRecipe`。所以：

| 类型 | 接受 `processing_time`？ | 原因（class 继承链） |
|---|---|---|
| `create:crushing` | **是** | `CrushingRecipe extends AbstractCrushingRecipe` |
| `create:milling` | **是** | `MillingRecipe extends AbstractCrushingRecipe` |
| `create:mixing` | **是** | `MixingRecipe extends BasinRecipe` |
| `create:compacting` | **是** | `CompactingRecipe extends BasinRecipe` |
| `create:cutting` | **是** | `CuttingRecipe` 自己覆写 |
| `create:pressing` | 否 | `extends StandardProcessingRecipe`（默认 false） |
| `create:filling` | 否 | 同上 |
| `create:splashing` | 否 | 同上 |
| `create:deploying` | 否 | `ItemApplicationRecipe extends ProcessingRecipe`（没覆写） |
| `create:mechanical_crafting` | **字段已被 Create 6 删除** | 见 83.1.4 |

### 83.1.2 我第一版写错了 218 个文件，`runServer` 立刻抓出来

第一版只查了 `mechanical_crafting` 与 `sequenced_assembly` 两个类型，得出"218 个文件缺字段"，
给**所有**处理类型都补了值。跑一次 `runServer` 就炸了 **45 条**：

    Parsing error loading recipe scguns:create/deploying/empty_cell
      JsonParseException: Recipe specified a duration. Durations have no impact on this type of recipe.

16 条 `create:deploying` + 26 条 `create:sequenced_assembly`（每个含 deploying/pressing 步骤）
+ 3 条 `create:splashing`。还有 1 条 `create:filling` **没报** —— 它被 `create_enchantment_industry`
条件门禁着，本机没装那个 mod，所以**只有玩家装了 Create AEI 才会看到这条配方消失**（§11.8 修过它的条件）。

⇒ **教训：这条数据不能靠"哪个类型看起来该有时长"来填，要按 class 继承链判**，
而继承链在 jar 里，不在 JSON 里。

### 83.1.3 真正的 0 tick 只有 14 条，而且**不是移植造成的**

逐类型点数（`tools/audit_create_processing_time.py` 现在会打印这张表）：

| 类型 | 数量 | 原本有没有 `processing_time` |
|---|---|---|
| `create:crushing` | 150 | **全都有**（250/350/400/150/100） |
| `create:milling` | 7 | **全都有**（20/100） |
| `create:mixing` | 15 | **14 条没有** ← 唯一真正的 0 tick |
| `create:cutting`（seq 步骤） | 2 | 都有（50） |
| `create:deploying` / `pressing` / `filling` / `splashing` | 64/30/1/3 | 不能有，给了就被丢 |

`create:mixing` 那 14 条是**火药 / 硝化火药 / 铜与钢的两种 blend / 铁的两种 blend / soul_soil / peal** 等，
即**所有"搅拌"工序**。0.5.5 的 jar 里同样一个都没有 ⇒ **0.5.5 就是 0 tick**，不是移植回归，
但玩家要求修，就修。

### 83.1.4 `create:mechanical_crafting`（138 条 = 全 mod 的枪）**根本没有这个字段**

Create 6 把它删了：`MechanicalCraftingRecipe` 现在只是 `ShapedRecipe` 的薄壳，codec 只读 `accept_mirrored`；
工作台的时长在运行期由网格大小算出来（`MechanicalCrafterBlockEntity#tick`：
网格格数 × 16 + 0.5 的转速单位）。**所以那 138 条枪械配方无从可改，也不需要改。**

### 83.1.5 改动与工具

* `tools/fix_create_processing_time.py`（幂等，`--selftest`）：**加**到接受该字段的类型、
  **删掉**在拒绝该字段的类型上的值。手术式单行插入/删除，不 re-serialize（§16.1/§40.3 的教训）。
  最终 diff = **14 个文件 +14 行**。
* 取值：Create 6 自己的众数（crushing 122/168 用 350、milling 205/241 用 50、cutting 30/35 用 50），
  mixing 100 —— 而**我们自己数据里本来就有的两个值**（`nitro_powder_mixing.json` = 100、
  两个 cutting 步骤 = 50）与该表一致，这是"表没错"的一个旁证。
* 新增审计 **`tools/audit_create_processing_time.py`**（第 41 个）：**不信任任何硬编码表**，
  自己解析 `libs/create-*.jar` 的 class 文件头（常量池 → `super_class` 字段）沿继承链找
  `canSpecifyDuration` 的三个根，再回头检查我们的数据。Create 升级若移动了覆写，审计会失败，
  而不是安静地丢一批配方。
  **反向验证 2/2**：去掉 mixing 的时长 → 报 `has no processing_time => 0 ticks`；
  给 deploying 加时长 → 报 `which Create rejects`。

### 83.1.6 验收

* **42 个审计全 0**、`javac` 0 错误（1011 文件）、`build`、`verify_installed_jar` **259/259**。
* **专用服务器实测**：`Done (1.093s)!`、**`Parsing error loading recipe` = 0**、
  `Couldn't load tag` = 0、**ERROR/FATAL = 0**。
* **未实测**（纯手感）：搅拌 100 tick（5 秒）是否合意 ⇒ 觉得慢就改
  `fix_create_processing_time.py` 的 `ACCEPTS["create:mixing"]`，重跑即可（表里只有这一处）。

## 83.2 没装 Sable 时进存档就崩：**方法里的守卫挡不住链接期的校验**

### 83.2.1 症状与根因（用最小 JVM 实验**证明**，不是推理）

玩家报"缺失 Sable 时进入存档会导致游戏崩溃"。`PhysicsStructureHelper` 里每个方法都有
`if (!ScorchedGuns.physicsStructuresLoaded) return null;` ⇒ 看起来是安全的。

**但 JVM 链接一个类时会校验它的每一个方法**，而类型检查校验器必须解析它要判断可赋值性的那些类型：

    // PhysicsStructureHelper（改之前）
    private static Pose3dc poseAt(Level level, BlockPos pos) {   // 返回 Sable 的接口 Pose3dc
        if (!ScorchedGuns.physicsStructuresLoaded || level == null) { return null; }
        ...
        return subLevel.logicalPose();      // 表达式类型是 Sable 的 Pose3d（实现类）
    }

`areturn` 时校验器要判断 `Pose3d` 能否赋给 `Pose3dc` ⇒ **必须加载这两个类**。
所以 `PhysicsStructureHelper` **被链接**的那一刻（也就是炮塔第一次 tick 调它时，
因为 `toWorld` 是无条件调用的）就抛：

    java.lang.NoClassDefFoundError: dev/ryanhcode/sable/companion/math/Pose3dc
      Caused by: Could not initialize class top.ribs.scguns.util.PhysicsStructureHelper

**守卫根本没机会执行** —— 类在第一个方法跑之前就已经死了。

最小实验（两个等效的 class 文件，依赖缺席）：

| 形状 | 缺依赖时的结果 |
|---|---|
| 方法返回接口、值由实现它的类算出，**同一个类里** | `NoClassDefFoundError: p/I`，包在 "Could not initialize class" 里 |
| 同样的代码，但经**嵌套 holder**、守卫先 return | 正常打印，**不崩** |

⇒ **规律：可选模组的类型不能出现在"会被无条件链接的类"的签名里**（返回类型/参数/字段）。
只出现在 `instanceof` 里是安全的（校验器推迟到那条指令）；只作为调用的中间值也安全
（局部变量被赋成产出表达式的类型，两边同名，不需要解析）。
本仓库里这三类的正例分别是 `GuardFriendlyRules`（`instanceof Guard`）与
`AirSourceHelper`（`BacktankUtil`，返回基本类型与 `List<ItemStack>`）。

### 83.2.2 改法：把 Sable 的调用整体搬进一个**只有守卫后才链接**的类

* 新增 `compat/SablePhysicsBridge.java`：**唯一**允许出现 `dev.ryanhcode.*` 的类，逻辑整体搬过来。
* `util/PhysicsStructureHelper.java` 现在**只含 vanilla 类型**，每个公开方法先判守卫，
  再经一个**嵌套 holder** 取桥：

        private static final class Sable {
            static final SablePhysicsBridge BRIDGE = SablePhysicsBridge.INSTANCE;
        }

  嵌套类是独立的类，因此**独立校验**；只有守卫放行后第一次读 `BRIDGE` 才会链接桥。

### 83.2.3 新增审计 **`tools/audit_optional_api_refs.py`**（第 42 个）

1. 可选模组的包（`dev.ryanhcode` / `com.simibubi` / `tallestegg` / `it.crystalnest` /
   `org.antarcticgardens` / `me.shedaniel`）出现在**签名**（返回/参数/字段）里时，
   所在类必须是登记过的 bridge；局部变量**不算**（理由见上）。
2. bridge 只准碰自己那一个模组（两个模组是独立安装的，需要各自的守卫）。
3. bridge 的每个引用者都必须看得见 `ScorchedGuns.*` 守卫。
4. **字节码层**：产物 jar 里，可选包出现在**描述符**（`Ldev/ryanhcode/...;`）里的类只能是 bridge。
   区分描述符与普通方法体引用，靠的就是那个 `L` 前缀 —— 正好是 JVM 校验器自己的区分方式。
* **反向验证**：对着**改之前的旧 jar** 跑，它准确报出
  `PhysicsStructureHelper.class has dev/ryanhcode in a field or method descriptor`；
  改完重建后 **0 problem**（jar 里 `dev/ryanhcode` 只剩 1 个 class 文件，即桥）。
* 顺带修正了 `compat/guardvillagers/GuardFriendlyRules` 的类注释：它写着
  "Java resolves a class when the instruction naming it first executes" —— **这句话就是本轮这个 bug 的由来**，
  它对 `instanceof` 成立，对签名不成立。已改成上面那条准确表述。

### 83.2.4 验收

* `javac` 0、`build`、**42 个审计全 0**、`verify_installed_jar` **259/259**。
* **未实测**：需要玩家在**没装 Sable** 的实例里进一个**有炮塔的存档**（炮塔是触发点）。
  §19.3 那套"临时把 `localRuntime` 过滤掉再跑一次"的办法可以复用，但要注意炮塔要真的存在。

## 83.3 刷新的敌人枪械等级"错误地跟着玩家同步"

### 83.3.1 玩家原话

"刷新的敌人枪械阶段错误的与玩家进行了同步，例如现在只有古典枪械阶段，那么就不应该刷新出带枪械的敌人。"

### 83.3.2 根因：**§82.29 的一次修复顺带改了生成器**

§82.29 修的是"解锁【边疆】后第二行却写【古典】的敌人"这行**文案**，做法是让
`GunTier.getAvailableMobTiers()` **把本级也加进去**。
但 `GunnerMobSpawner.equipProgressionGun` 与 `onSpecialSpawn` **读的是同一个列表**
⇒ **敌人立刻就拿到了玩家刚解锁的那一级枪**。§82.29.6 当时其实已经预警过：

> "新增的行为改动：枪手**现在真的会拿最新等级的枪**（以前永远不会）
> 若你觉得'敌人不该立刻跟上玩家的等级'，说一声即可改回'只到上一级'（一行）"

**本轮就是那句"说一声"。**

### 83.3.3 0.5.5 的语义（对着反编译产物逐行核对）

    // 0.5.5 GunTier.getAvailableMobTiers()
    for (String id : this.previousTierIds) { ... tiers.add(tier); }
    return tiers;                       // 只有"更低的等级"，不含自己

`GunTiers` 里 `ANTIQUE` 的 `previousTierIds` 是**空的**
⇒ **玩家只有古典阶段时，列表为空 ⇒ `hasValidTiers` 为假 ⇒ 一只带枪的敌人都不刷**
⇒ **与玩家举的例子完全一致**。0.5.5 的设计就是**敌人慢玩家一级**。

### 83.3.4 改法：两个问题，两个方法（不要再合并）

| 方法 | 语义 | 谁在用 |
|---|---|---|
| `getAvailableMobTiers()` | **只含更低的等级**（0.5.5 原样） | `GunnerMobSpawner`（2 处）、`/scguns progression check`、`/scguns progression info` |
| `getUnlockedTiersNewestFirst()`（新） | 含本级，`level > 0` 守卫，按 level 降序 | 只有解锁提示那一行 |

指令输出跟着**生成器**而不是文案，因为那两条命令的标签就是"会出现什么敌人"，
必须和实际行为一致 —— 否则玩家按提示核对时会发现对不上。

### 83.3.5 审计 `tools/audit_progression_messages.py` 已改成双向（第 38 个，规则重写）

规则从"必须含自己"翻成"生成器那份**不许**含自己 + 文案那份**必须**含自己"，
并新增两条把调用点钉住：`GunnerMobSpawner` 必须读前者、**不许**读后者；
两条 `/progression` 指令也不许读后者。

* **反向验证 3/3 全部被抓**：把生成器改读 `getUnlockedTiersNewestFirst` → 2 条报错；
  把 `tiers.add(this)` 塞回 `getAvailableMobTiers` → 1 条报错。
* `tools/show_progression_messages.py` 的模拟输出与 §82.29.4 记录**逐字一致**
  ⇒ 文案侧没有回归（这正是不能简单"回退 §82.29"的原因）。

### 83.3.6 玩家确认过、因此**保持 0.5.5 原样**的两条带枪路径

按玩家决定，这两条**不动**（它们与玩家等级无关，是 0.5.5 的设计）：

* `data/scguns/entity/gunner_mobs.json`（掠夺者固定拿边疆枪 `pax`/`winnie`、猪灵拿猪灵枪 `freyr`……）
* `data/scguns/entity/equipment/*.json`（6 个本模组生物，`equipment_chance` 1.0，钻石钢级）

⇒ 所以"古典阶段仍然可能有掠夺者拿着边疆枪"是**预期行为**，不是回归。
若要一并按等级门禁，说一声即可（`onSpecialSpawn` 的 `else` 分支已经握着 `availableTiers`）。

### 83.3.7 验收

* **42 个审计全 0**、`javac` 0、`build`、`verify_installed_jar` **259/259**。
* **未实测**（需玩家）：① 古典阶段 ⇒ **不再刷出带枪手**；
  ② 边疆阶段 ⇒ 只出现拿古典枪的手；③ 解锁提示仍然写【边疆、古典】且没有"袭击"二字。

## 83.4 这一轮的三条通用教训

1. **"方法里有 mod 标志位判断"不等于安全** —— 只对 `instanceof` 和调用的中间值成立；
   出现在**签名**里就必须搬进单独的类（83.2）。这条以前被写反过，还写进了注释。
2. **"给数据补一个字段"必须先查对方代码真的会读它** —— Create 会**主动拒绝**它不认的字段，
   补错方向的代价是丢配方而不是变慢（83.1）。判据在 jar 里，不在 JSON 里。
3. **修文案时改到了共享的列表** —— 同一个 getter 同时喂给"显示"和"行为"时，
   修一边就会动另一边。拆成两个方法，并让审计钉住各自的调用点（83.3）。

## 83.5 本轮的环境坑（又一条 `cmd` 的坑，省得下轮再踩）

在 git-bash 里跑 gradle，**`cmd /c` 会被 MSYS 改写成路径**，于是命令没按预期执行：

* `cmd /c "gradlew.bat ..."` ⇒ 打印 Windows 横幅、`:clean` 任务根本没跑、
  产物时间戳还是前一天的，而 gradle 仍打印 `BUILD SUCCESSFUL` ⇒ **一个"成功"的假构建**。
* 正确写法是 **`cmd //c "gradlew.bat ..."`**（双斜杠），并且 `JAVA_HOME` 要用正斜杠或先 `export`：
  `export PATH="/d/jdk-21.0.3/bin:$PATH"`（`export JAVA_HOME='D:\jdk-21.0.3'` 里的反斜杠会被 bash 吃掉）。

⇒ 判定依据不能只有 `BUILD SUCCESSFUL`，**要看 `:clean` 有没有出现、产物时间戳有没有更新**
（本轮就是靠这个发现"构建没生效"的）。

---

## 83.6 备份 jar 改放 `mods/备份文件/`（玩家提出：直接堆在 mods 里污染 mod 列表）

玩家要求："后续把备份文件都放进 `D:\MCJAVA\.minecraft\versions\1.21.1-NeoForge_21.1.250\mods\备份文件`，
直接放在 mod 文件夹会污染 mod 列表。"

### 83.6.1 先查清"放子文件夹安不安全"，而不是假定

用 `javap` 读 NeoForge 自己的加载器（`fancymodloader/loader-4.0.44.jar` 里的
`net/neoforged/fml/loading/ModDirTransformerDiscoverer`）：

* `ModDirTransformerDiscoverer#scan` 调的是 **`Files.walk(modsDir, 1, ...)`** —— **深度 1**，
  即只看 mods 根目录和它的**直接子项**；子文件夹里的内容**根本不会被访问** ⇒ 放子文件夹安全 ✓
* 过滤条件是 `Files.isRegularFile(...) && name.endsWith(".jar")` ⇒
  `scguns-0.5.5.1.jar.bak-165917` **结尾不是 `.jar`**，**从来就没被加载过**。

⇒ **所以这些备份对游戏无害，污染的是"看"的那一方**：启动器把整个 mods 目录列出来，
34 个几乎一样的 19 MB jar 把真正在用的那一个埋掉了。玩家的判断是对的，只是原因在启动器而不在加载器。

### 83.6.2 改动

* `tools/install_jar.py`：备份写到 `MODS / "备份文件"`；
  `installed_jars()` 改为"只认**根目录**下以 `.jar` 结尾的 scguns jar"（更严，且不再依赖名字里有没有 `.bak-`）；
  新增 `loose_backups()` / `tidy_backups()` 与 `--tidy`：**自愈式** —— 把历史上遗留在根目录的备份搬进子文件夹，
  并在每次安装**开始时**先跑一次，于是旧版本写下的备份不会在安装期间还留在根目录。
  同名冲突时改名为 `....dup-HHMMSS` 而**不覆盖**，备份永不丢失。
* **实际搬运**：玩家已自己建好子文件夹并搬走了 113 个，只剩本轮我生成的那 1 个；
  `--tidy` 搬完（根目录 0 个），随后**真跑了一次完整安装**做端到端验证 ⇒
  `replaced ... (kept as 备份文件/scguns-0.5.5.1.jar.bak-170711)`，根目录只剩一个生效 jar。
* 幂等：连跑两次 `--tidy`，第二次输出 `no loose backups in mods/` ✓。

### 83.6.3 顺带记一个事实（供以后参考）

`mods/备份文件/` 现有 **116 个备份、约 2.1 GB**，绝大多数是内容完全相同的 19 MB jar。
它们不占加载时间也不影响游戏，但占磁盘。**没有删任何一个** —— 删除存档级产物需要你点头；
若要清理，建议只保留最近 3 个（或按日期保留每周一个），说一声即可。

### 83.6.4 验收

* `install_jar.py --check` 确认无游戏进程 ✓；`--tidy` 与完整安装各跑通 ✓（§49 的守卫仍然生效）；
* 安装后的 jar 与 `build/libs` **SHA 一致**（`98a3db20864131e8`）✓、`verify_installed_jar` **267/267** ✓。

---

## 83.7 玩家截图报"文案 bug"：第二行宣称了永远不会出现的敌人

### 83.7.1 截图里的三行

```
你获得了【古典】的枪械！
现在可能会出现【古典】的敌人！          ← 假的
现在可能针对你的袭击：古典突袭、边疆突袭
```

### 83.7.2 根因：§82.29 建立在**已被玩家否定**的前提上

§82.29 修的是文案，但它的诊断是"最新一级**永久不可达**" ⇒ 判定这是 bug ⇒ 把
`getAvailableMobTiers()` 改成**含自己**，文案与生成器一起变了。
§83.3 里玩家已把生成器**改回 0.5.5 语义**（敌人慢玩家一级），**文案却留在了那个错的前提上**：

`ANTIQUE.previousTierIds` 是**空的** ⇒ `getAvailableMobTiers()` 返回空 ⇒
`hasValidTiers` 为假 ⇒ **一只带枪的敌人都不刷**；而文案那一行取的是"含自己"的那份 ⇒
在古典阶段宣称会出现【古典】敌人。**提示与生成器说的不是一回事。**

### 83.7.3 修法：文案**就是**生成器那份列表，只是为句子排个序

`getAvailableMobTiersNewestFirst()` 改为**不含本级**，只做按 level 降序。
于是这一行只列出**枪手现在真能拿到的枪**，且列表为空时**整行不出现**：

```
解锁【古典】  你获得了【古典】的枪械！ / （本层级还没有任何能带枪的敌人 ⇒ 这一行不出现）/ 现在可能针对你的袭击：古典突袭、边疆突袭
解锁【边疆】  你获得了【边疆】的枪械！ / 现在可能会出现【古典】的敌人！ / （本层级没有新突袭 ⇒ 这一行不出现）
解锁【锈岭】  你获得了【锈岭】的枪械！ / 现在可能会出现【边疆、古典】的敌人！ / 现在可能针对你的袭击：锈岭突袭
```

（`show_progression_messages.py` 同步更新；它是**照着代码写**的模拟器，所以两者必须一致。）

⇒ 附带结论：**§83.3 那个"两个列表"的拆分其实只差一个排序**。
当年拆它是因为以为"生成器要旧的、文案要新的"；现在两边是同一份数据，
拆开的唯一理由是**生成器按位置加权**（`equipProgressionGun` 取前段常见），排序会打乱这个权重。

### 83.7.4 审计 `audit_progression_messages.py` 规则重写

* 文案那份**不许**出现 `tiers.add(this)`（否则又回到"宣称永远不会出现的敌人"）；
* 文案那份**必须**由 `getAvailableMobTiers()` 派生（不许自建集合，否则与生成器可能各说各话）；
* 文案必须读**排序后**那份，且**不许**直接读未排序的那份（未排序只是"碰巧"新→旧）；
* 那一行**必须**有空列表守卫（古典阶段是空的 ⇒ 必须整行不出现，而不是打印空括号）；
* 生成器**必须**读未排序那份、且**不许**读排序那份（排序会打乱位置权重）。
* **反向验证 3/3 全部被抓** ✓：把 `tiers.add(this)` 塞回去 ✓ / 让生成器读排序版 ✓ / 去掉空列表守卫 ✓。

### 83.7.5 排查"其它同类文案"：**第三行是对的**，指令输出经核对也一致

玩家要求"调查一下其他相同文案是否有相同的错误"，逐条核对的结果：

* **突袭行是真的** —— `RaidManager:353-356` 随机挑一名玩家 → 读其 `getCurrentRaidLevel()` →
  用**同一个** `getRaidsForLevel(playerRaidLevel)` 选择。古典那两条 `raid_level` 都是 1，
  确实在此刻**首次**可用（`antique_raid` 与 `frontier_raid` 同为 level 1，而古典/边疆的 `raidLevel` 也都是 1）。
  古典解锁两条 level-1 突袭 ⇒ 第三行**不假**。玩家阅后确认："其他文案没有错误"，故未改动。
* `commands.scguns.progression.check.*`（`/scguns progression`）读的是**同一批**方法与同一个
  `getRaidsForLevel`，且空列表会打印 `commands.scguns.progression.none`（"无"）而不是空括号 ⇒ 一致。
* advancement **零处**提及等级/敌人/袭击；**客户端代码零处**引用等级文案；`gun_tier.scguns.*` 是纯名字。
* 顺带发现 4 个**无人使用**的遗留键：`progression.scguns.mob_tier_enabled` / `tier_set` /
  `tier_cleared` / `reset`（后两个与 `commands.scguns.progression.set`/`cleared` 重复）。
  其中 `mob_tier_enabled` 的措辞反而是**对的**（"敌人现在可生成携带 %s 等级武器" ——
  说的是"携带哪一级枪"，而现有两句把这点丢了）。**未删**，玩家未要求。

### 83.7.6 玩家追问"获取蓝图可能没有算进提示内" —— 属实，但按玩家决定**不改**

* **事实**：13 张蓝图里 12 张能对上等级（只有 `exo_suit_blueprint` 无等级），
  而 **`*_gun_tier` 标签里一张蓝图都没有**（0.5.5 的 jar 里同样是 0 张 ⇒ **不是移植回归**）。
  标签只被 `PlayerGunProgression.checkAndUpdateFromItem` 一处读取
  ⇒ 加蓝图本可**纯数据**完成、零副作用，但那样提示会说"你获得了【铜】的**枪械**"而玩家拿到的是蓝图。
* 蓝图才是那个等级**真正的里程碑**：它解锁工作台配方（`awardBenchRecipesForHeldBlueprints` + `*_blueprint` 进度）。
* **玩家决定：保持 0.5.5 行为，不改。** ⇒ 记在这里，免得下一个人重新"发现"它。

### 83.7.7 顺带更正我自己的一条**错误**结论

同一轮我曾报告"从箱子/漏斗/管道取枪不计入，要等重登或开工作台" —— **这是错的**。
`GunProgressionEventHandler.onContainerClose` **早就存在**，监听 `PlayerContainerEvent.Close`，
其 javadoc 明写这是为补 0.5.5"只监听拾取与合成"的缺口而加的。
错因：我的 grep 只搜了 `InventoryEvent|ItemPickupEvent`，没搜 `PlayerContainerEvent`，于是漏看了它。

⇒ 真实的触发点是 5 个（**4 个事件 + 1 个界面**），全都实测过源码：

| 触发 | 事件 | 是否提示 |
|---|---|---|
| 捡起地上的物品 | `ItemEntityPickupEvent.Pre` | 是 |
| 合成 | `PlayerEvent.ItemCraftedEvent` | 是 |
| 关闭箱子/战利品袋/村民交易 | `PlayerContainerEvent.Close` | 是 |
| 登录 | `PlayerEvent.PlayerLoggedInEvent` | **否**（刻意：重连不刷屏） |
| 打开枪械工作台 | `GunBenchMenu` 客户端 | 是 |
| 管理员指令 | `/scguns progression set` | 是 |

仍**未**覆盖（**已知且刻意**）：`/give`、创造模式拖拽、管道/模组自动化（机械动力的手 +
物流传送带）—— 那类入包没有事件，只能靠 tick 轮询背包，代价与收益不成比例，故不做。
⇒ **教训（第四次同类）："某处没有处理 X 事件"这类结论，必须把该包/该版本**实际存在的事件类名**列全再断言**，
否则就是把"我没搜到"当成"不存在"。**

---

## 83.8 F3+B 看不到 mod 的爆头判定盒（玩家报："scgun 携带的头部碰撞箱没有正常显示"）

### 83.8.1 这不是"没画出来"，而是**从来没画过**

mod 判断爆头用的是**自己的一套盒子**：`IHeadshotBox`（`interfaces/IHeadshotBox.java`），
按实体类型在 `BoundingBoxManager` 的静态块里注册（玩家、僵尸、骷髅、掠夺者、村民…… 各一个），
另有 `DynamicHeadshotBox` 兜底未注册的生物。命中判定在
`ProjectileEntity:577-598`：射线先与**爆头盒**求交，若交点距身体命中点 < 0.5 就判为爆头，
伤害乘 `headShotDamageMultiplier`。

而 F3+B 画的只有 `Entity#getBoundingBox()`（`EntityRenderDispatcher.renderHitbox`，
`javap -s` 核对描述符：
`(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/entity/Entity;FFFF)V`）
⇒ **真正决定爆头的那���小盒子从来不在屏幕上**。要调爆头范围只能读源码算数字。

**不是移植回归**：0.5.5 与本移植中引用 `IHeadshotBox`/`getHeadshotBoxes` 的文件集合**完全一致**（各 5 个，
都是 `BoundingBoxManager` + `headshot/*` + `ProjectileEntity` + `IHeadshotBox`），0.5.5 同样没有渲染器。

### 83.8.2 修法：挂在**原版自己的 F3+B 那一趟**上

新增 `client/handler/HeadshotBoxDebugRenderer` + `mixin/client/EntityRenderDispatcherMixin`，
`@Inject(method = "renderHitbox", at = @At("TAIL"))`。

选这个点而不是"关卡渲染事件"，理由有三：
1. **跟随按键自动开关** —— 原版只在 F3+B 打开时才调它，不需要自己判标志位、也不需要额外事件；
2. **关闭时零开销**；
3. **不会像曳光弹那样被画两遍**（§82.12 的教训：两个订阅 + 重复注册 = 每条曳光弹画三次）。
   §83.8.1 也确认了 1.21.1 里 `RenderLevelStageEvent` 已不存在、`CollisionBoxRenderer` 只画**方块**碰撞形状，
   实体盒确实在 `EntityRenderDispatcher` 里。

**坐标系必须照抄命中判定**：`IHeadshotBox` 返回的是**实体局部**盒，命中判定用
`move(boundingBox.getCenter().x, boundingBox.minY, boundingBox.getCenter().z)` 把它锚到世界；
本渲染器**复制同一个 move**，再减去实体位置转成 `renderHitbox` 所在的空间。
⇒ **两处一旦不一致，调试视图画的就是一个不存在的盒子** —— 比不画更糟，因为它看起来很权威。
所以 `verify_installed_jar` 会检查渲染器里同时出现 `getCenter` 与 `renderLineBox`。

颜色用**红色**以区别于原版的白色盒；**刻意不受 `enableHeadShots` 开关约束** —— 这是调试视图，
而"要不要开爆头"正是你想看这个盒子的时候。若要改成跟随开关，说一声即可（一个条件）。

### 83.8.3 过程中我踩了两个坑，**都是编译期看不见、只在客户端加载 mixin 时才炸**的

1. **`@Inject` 进 `private static` 方法，注入器也必须是 `static`**。我第一版写成实例方法，
   `javac` 通过、`build` 通过、专用服务器也通过（客户端专属的 mixin 服务器根本不会应用）
   ⇒ 只能在**玩家客户端**上炸。已改为 `static`，并在 javadoc 里记下原因。
2. **`@Mixin` 目标写成全限定名，审计就看不见这个文件**。仓库惯例是"import + 简单名"
   （`LevelRendererMixin` 等 10 个都是），`audit_mixins.py` 靠 import 表把简单名解析成全限定名；
   写全限定名会静默跳过**全部** mixin 检查。已改为惯例写法。

⇒ 两条都补进了 `tools/audit_mixins.py`（**第 42 个审计规则组**）：

* **新增规则**：`@Inject` 注入器的 `static` 必须与目标方法一致（双向）。
  从 `.refs/nf-src` 读目标的 `static`，不靠猜。
* **顺带修掉一个既有漏洞**：参数检查原本在"最后一个参数不是 `CallbackInfo`"时**直接 `continue`**，
  那是给 `locals = LocalCapture` 留的口子 —— 但普通 `@Inject` 后面多挂一个参数会**整条被跳过**。
  现在只有 `args` 里真的出现 `LocalCapture` 才跳过，否则**明确报错**。
  （本仓库目前没有任何 `LocalCapture` 注入器，所以收窄后不会误报。）

* **反向验证 2/2** ✓：把注入器改回实例方法 ⇒ 报
  `@Inject callback into EntityRenderDispatcher.renderHitbox is an instance method but the target is static` ✓；
  给回调多挂一个 `float` ⇒ 报 `ends with float, not a CallbackInfo, and the injection captures no locals` ✓。
  （第二条例子正是**先漏报、修好规则后才报出来的**——留在这里是因为"审计自己漏过一次"比"审计没修过"更值得记。）

### 83.8.4 `verify_installed_jar` 新增 4 条（**273/273**）

渲染器与 mixin 都要打进 jar ✓、mixin 必须挂 `renderHitbox` ✓、
渲染器必须含 `getCenter`+`renderLineBox`（即照抄了命中判定的锚点）✓、
随包的 `scguns.mixins.json` 必须登记 `client.EntityRenderDispatcherMixin` ✓。
**反向验证**：把渲染器从 jar 里删掉重跑 ⇒ 2 条立即 FAIL ✓。

### 83.8.5 验收

* `javac` 0（1013 文件）、`build` ✓、**42 审计 + 12 selftest 全 0**、
  服务器 `Done` 且 `Parsing error loading recipe` 0 / tag 0 / **ERROR·FATAL 0** /
  **`Mixin apply failed`·`InvalidInjectionException` 0** ✓、`verify_installed_jar` **273/273** ✓（已装进实例）。
* **未实测**（只能玩家在客户端看）：F3+B 时每个生物身上多出一个**红色**小盒，
  且与爆头判定范围一致（打那个位置会爆头）。**请重点确认它画在你以为的位置** ——
  若玩家/僵尸的盒子位置明显不对，说明 `move(centerX, minY, centerZ)` 这个锚点在 1.21.1 与
  0.5.5 的语义不同（那会是**爆头判定本身**的 bug，而不只是显示问题），需要单独查。

---

## 83.9 玩家："1.20.1 0.5.5 中的爆头碰撞箱是紫色的" —— 改色 + 更正我 §83.8 的一处结论

### 83.9.1 先照做：改成紫色

`HeadshotBoxDebugRenderer` 的颜色常量由 `RED/GREEN/BLUE` 改名为 `COLOUR_R/G/B`（旧名在改成紫色后
就成了误导），值取 `0.7F / 0.0F / 1.0F` —— 比经典 `purple` 亮一档，在暗色地形上也看得清。
`verify_installed_jar` 新增一条钉住这三个常量名（**274/274**）：颜色错了和没画出来一样，
都不会在日志里留痕。要换深浅就是改那三行。

### 83.9.2 但"0.5.5 画过紫盒"这件事我**查不到依据**，而且证据指向相反

上一轮我断言过"0.5.5 从来没画过"，玩家说它是紫的，于是重新查了一遍，这次**绕开反编译**、
直接扫 jar 本体（1449 个 class 的常量池）：

* **更正一个我自己的查法错误** ✓：第一次扫的是 `renderLineBox` / `renderVoxelShape` 两个**映射名**，
  得到 0 处 —— **但那一刻的结论是无效的**：0.5.5 与 SCG Extra 的 jar 里**方法名是 SRG**，
  `LevelRenderer.renderLineBox` 在字节码里叫 **`m_109646_`**（`javap` 实测 SCG Extra 的
  `EntityHeadBoxDebug` 正是 `invokestatic LevelRenderer.m_109646_`）。用映射名去扫这种 jar
  **必然扫空**，而"扫空了"被我当成了"不存在"。
  ⇒ **教训（第五次同类）**：扫 jar 常量池找某个方法时，**必须先确认那个 jar 用的是映射名还是 SRG 名**，
  否则"0 处"只说明字符串找错了。
* 用 **`m_109646_`**（正确的名字）重扫 0.5.5 全 jar ⇒ **仍是 0 处** ⇒ 结论成立。
  （有效证据一直是那条**源码**扫描：816 个文件里零处线框绘制，与 jar 无关。）
* 又把 `E:/mod/Scorched-Guns-1.20.1-master.zip`（1.20.1 分支**源码**，816 个 java 文件）也扫了一遍：
  同样 **0 处**。⇒ **1.20.1 上任何一个 Scorched Guns 版本都没画过这个盒子**。
* 0.5.5 jar 里的 `BoundingBoxManager` 用 `javap` 看过，方法与移植版**完全一致**，没有绘制方法。

⇒ 所以你当时看到的紫色盒子**不是 Scorched Guns 画的**。它只可能是：
① 1.20.1 原版 F3+B 自己画的某个元素（**这一条我查不了**：手头没有 1.20.1 的 MC，只有 1.21.1 的
`.refs/nf-src`，而颜色是硬编码常量、版本间改过，**不猜**）；或
② 那个 0.5.5 实例里**另一个 mod** 画的（例如某个碰撞箱查看器）。
如果你还记得是哪个，或它出现在什么位置（下界？骑乘时？），我可以再查一轮。

**同时更正 §83.8.1 的一处措辞**：那里我写"查 `RenderLevelStageEvent|renderLineBox|LevelRenderer|
renderShape` 只找到 BeamHandler 与 BulletTrailRenderingHandler" —— 结论正确，但那次搜索确实**窄**，
只搜了源码里的类名，没有先扫 jar。**顺序应该是"先扫 jar 的常量池，再看反编译"**，
因为反编译可能不完整（本次实测该 816 文件的源码是完整的，但那是运气好，不是保证）。

### 83.9.3 顺带查实：0.5.5 有一个移植版**没有**的 mixin，但**不是**丢失的功能

0.5.5 的 `scguns.mixins.json` 客户端列表里有 **`client.GameRendererMixin`**，移植版没有 ——
我一开始以为紫盒就是它画的，读完发现**不是**：它画的是 `BLINDED` 效果的全屏渐隐
（`GuiGraphics.fill(0,0,w,h, alpha<<24 | 0xFFFFFF)`，配 `Config.SERVER.alphaFadeThreshold` /
`alphaOverlay`）。

那它在移植版里去哪了 ⇒ **等价重构，不是丢失**：已挪到
`client/handler/BlindnessOverlay.java`，用 `RegisterGuiLayersEvent.registerLayers` 注册，
同样的两个配置项、同样的 `fill` 调用、同样按 `effect.getDuration() / alphaFadeThreshold` 算百分比。
1.21.1 的 `GameRenderer#render` 也早已不是那个签名，原样搬是搬不动的。

⇒ `audit_mixins.py` 的"目标漂移"检查只比对**已存在**的 mixin 的 `@Mixin` 目标，
**不检查 0.5.5 的 mixin 集合是否被完整覆盖** —— 所以"少了一个 mixin"它看不见。
本轮靠人工比对 `scguns.mixins.json` 才注意到。**待办**：给审计加一条"0.5.5 有、这里没有"的
清单检查（需要人工确认每一项是"等价重构"还是"真丢失"，所以**先记在文档里，不自动改代码**）。

### 83.9.4 验收

* javac 0（1013）、`build` ✓、**42 审计 + 12 selftest 全 0**、**`verify_installed_jar` 274/274** ✓
  （已装进实例），服务器侧本轮未重跑（纯客户端显示改动，且上一轮已 `Done` 且无 mixin 失败）。
* **未实测**：客户端 F3+B 下盒子的**具体紫色深浅**是否合意（一个常量，改一行）。

### 83.9.5 玩家猜对了：**紫盒是 SCG Extra 画的**

玩家："紫色碰撞箱可能是 scg extra 画的？" —— **就是它。**

`net/zincstudios/scgextra/debug/EntityHeadBoxDebug.class`（jar：
`SCG2_TLM/forge-1.20.1-47.4.10-mdk/libs/scgextra-forge-3.1.1.jar`，527 个类）里：

* `getHeadBB(LivingEntity)` 调的是 **`BoundingBoxManager.getHeadshotBoxes(type)`** ——
  与本移植的命中判定**同一个** `IHeadshotBox`；
* `renderHeadShotBox` 调 **`LevelRenderer.m_109646_`**（即 `renderLineBox`），
  颜色常量**实测为 `0.8f, 0.0f, 1.0f` + alpha 1.0** ⇒ **紫色**；
* 还有一个 `renderWeakPointBoxes`，读 `WeakPointBoxManager.getWeakPointBoxesList`，
  颜色是**更暗的 `0.6f, 0.0f, 1.0f`**。

⇒ 本渲染器的 `COLOUR_R` 已从 0.7 改成 **0.8**，与 SCG Extra **逐值相同**，
两边的盒子看上去完全一致（否则装上 SCG Extra 时会出现"两个盒子颜色不同"的怪事）。

**顺带一个移植缺口（目前不可操作，但记下）**：SCG Extra 的**第二套盒子系统**
`WeakPointBoxManager` / `WeakPointBox`（并在 `AsgharianEntities`、`COGEntities`、
`FACEntities`、`NeutralEntities`、`RRCEntities`、`WhalerEntities`、`WreckersEntities`
里给 40 多个实体注册）**在 Scorched Guns 里根本没有对应物**，本移植也没有
⇒ **若将来在 1.21.1 上装 SCG Extra，弱点盒不会被本 mod 的爆头判定使用，
而 §83.8 的 F3+B 视图也不会画出它**（本渲染器只读 `IHeadshotBox`）。
SCG Extra 是 1.20.1 Forge 附属 mod、当前 1.21.1 实例里也没有，所以**本轮不动**。

### 83.9.6 两次查法错误的记录（本轮真正的收获）

**① 用映射名去扫 SRG jar（§83.9.2 已改写）**：`renderLineBox` 在这些 jar 里叫 `m_109646_`，
所以第一次的"0 处"是**字符串找错了**，不是"不存在"。用对的名字重扫，结论才站得住。
⇒ **教训（第五次同类）**：扫 jar 常量池找某个方法时，**必须先确认那个 jar 用的是映射名还是 SRG 名**，
否则"0 处"只说明字符串找错了。

**② 只搜了 RaidPlus，没搜本体**：我先查 `E:/mod/SCG-extra-raid-fix`（**空目录**）与
`E:/mod/SCGExtra_RaidPlus`（Raid Plus 附属 mod，0 处），
**没去查 SCG Extra 本体** —— 而本体在 `E:/mod/SCG2_TLM/` 下
（`temp_extract/scgextra_decomp` 只有 44 个文件的局部反编译，**也不够**）。
真正定位靠的是按 API 特征（谁引用了 `WeakPointBoxManager` / `getHeadshotBoxes`）
在全盘 `libs/*.jar` 里找引用者。

⇒ **"这个 API 被谁引用"比"我以为的目录在哪"更靠得住。**
这与前五次是同一个错误的第六个变体：**先定搜索面，再下结论**。
本轮两次都栽在同一件事上，值得单独记。

---

## 83.10 玩家报两条：光束命中后**随机方向**击退 / 全自动光束挖方块**没有破坏纹理**

两条都是"读 mod 喂给它的**原版**代码"才查出来的，不是 mod 自己的逻辑写错。

### 83.10.1 随机方向击退：1.21 的伤害来源**没有位置**

`BeamWeaponHandler:152`（改前）：

```java
DamageSource damageSource = ModDamageTypes.Sources.projectile(player.server.registryAccess(), null, player);
```

0.5.5 传的是**一模一样**的三参数调用（已对过反编译产物第 146 行）⇒ **不是 mod 改坏的**。

链子全在 1.21.1 原版侧：

1. `DamageSource#getSourcePosition()`（`DamageSource.java:120-126`）**只看 direct 实体，从不看 causing**：

   ```java
   if (this.damageSourcePosition != null) return this.damageSourcePosition;
   else return this.directEntity != null ? this.directEntity.position() : null;
   ```

   光束是 hitscan，**没有射弹实体**；direct 传 `null` ⇒ **来源位置为 null**（causing 那个 `player` 被完全忽略）。

2. `LivingEntity#hurt`（1241-1253）据此填击退方向：

   ```java
   if (source.getDirectEntity() instanceof Projectile p) { ...直接用射弹方向 }
   else if (source.getSourcePosition() != null) { d0 = sourcePos.x - this.getX(); ... }
   this.knockback(0.4F, d0, d1);        // 两个分支都没进 ⇒ d0 = d1 = 0.0
   ```

3. `LivingEntity#knockback`（1540-1543）把**近乎零的向量换成随机方向**：

   ```java
   while (x * x + z * z < 1.0E-5F) {
       x = (Math.random() - Math.random()) * 0.01;
       z = (Math.random() - Math.random()) * 0.01;
   }
   ```

⇒ **"随机方向"是原版对一个没有来源位置的伤害来源的既定行为**，mod 只是没给它位置。
全 mod **只有这一处**这样构造伤害来源：另外 20 处射弹全都传 `this`（`AdvancedRound`/`Gibbs`/
`Plasma`/`Shotball`/`Lightning`…）。**未核实**：1.20.1 的 `getSourcePosition()` 是否也只看 direct
（本地没有 1.20.1 的 MC，本仓库的 1.20.1 侧只有 mod 自身源码）⇒ **不猜**，
但无论 1.20.1 是什么行为，现在这样一定是对的。

**改法**：`ModDamageTypes.Sources` 新增带位置的工厂 + `BulletDamageSource` 新增转发 4 参构造
（`DamageSource` 有 `protected (Holder, Entity, Entity, Vec3)` 可用），调用处传
**`entityHitResult.getLocation()`**（命中点）。用命中点而不是射手位置：命中点在生物**近侧**，
`命中点 - 生物位置` 即指向射手 ⇒ 击退方向正确；顺带也修了 `indicateDamage` 的受击倾斜方向
（它用同一对参数）。

### 83.10.2 没有破坏纹理：**只有"挖得快的那把"会这样**

先把能挖的枪全找出来（数据实测，只有 3 把，全是 `fireMode: scguns:beam`）：

| 枪 | miningSpeed | 石头(1.5)每 tick 进度 | 表现 |
|---|---|---|---|
| `cr4k_mining_laser` | **14.0** | 0.933 ⇒ **第 1 tick 阶段就 9** | 几乎看不见 |
| `flayed_god` | 1.0 | 0.067 | 15 tick，正常 |
| `shard_culler` | 1.0 | 0.067 | 15 tick，正常 |

进度公式 `progressIncrement = miningSpeed / (hardness * 10.0F)`，完成条件 `progress >= 1.0F`。
**泥土**(0.5) 时 `cr4k_mining_laser` 是 `14/5 = 2.8` ⇒ **第 1 tick 就 ≥1.0**，于是同一个 tick 里
先发 `destroyBlockProgress(…, 9)`、再发 `-1` 清除、紧接着破坏方块 ⇒ **裂纹一帧都没渲染**。
慢的那两把石头要 15 tick，所以一直正常 ⇒ 这就是"只有全自动/快的那把没有纹理"的原因。

**先排除掉几个看似可疑、实则无关的点**（都查过）：
* `BeamHandlerCommon` 与 0.5.5 **只差 API 重命名**（`getEnchantmentLevel`→`ScEnchants.level`、
  `new ResourceLocation`→`fromNamespaceAndPath`），挖掘进度逻辑**逐字相同** ⇒ 不是移植回归；
* 阶段已用 `Math.min(…, 9)` 夹住，**不会**碰到 1.21.1 新增的
  `LevelRenderer#destroyBlockProgress` 把 `progress >= 10` 当作移除的规则；
* `lastStage` 初值 `-1` ⇒ 首帧就会发包；
* `breakerId` 是假的（`nextBreakerId++`）**无妨**：1.21.1 的 `ServerLevel#destroyBlockProgress`
  过滤条件是"同世界 ∧ 离方块 8 格内 ∧ `player.getId() != breakerId`"，假 id 只是让所有人都收到；
* 客户端渲染路径**没有**"仅限挖掘者"的门禁。

**改法**：破坏方块的前提加上"阶段 9 已经发出过"，即
`if (progress.progress >= 1.0F && progress.lastStage >= 9)`。
阶段 9 本来就是**上一个 tick**算出来的，所以客户端有整整一帧能渲染它。
**挖掘速度完全不变**（只延后一 tick）。
另一种做法是把阶段增量也匀速化，但那是**改平衡**，不是修 bug，故未采用。

### 83.10.3 新增审计 **`tools/audit_beam_knockback_and_crack.py`**（第 43 个）

钉住：hitscan 伤害来源必须带位置、必须用命中点、`ModDamageTypes` 必须有带位置的工厂与转发构造、
挖掘不得同 tick 清进度+破坏、阶段必须仍夹在 9。
另打印 3 把挖掘枪的速度表，`>= 2.0` 的会提示"一 tick 延迟在这里是必要的"。

* **反向验证 2/2** ✓：退回三参数调用 → 报 `passes a null direct entity and no source position` ✓；
  去掉 `&& lastStage >= 9` → 报 `can clear the crack and break the block in the same tick` ✓。
* **这条审计自己被返工了三次**才真正抓得住（都记在提交信息里）：
  ① 参数正则被 `registryAccess()` 的嵌套括号截断；
  ② 括号计数起点已在调用括号之后，深度差一层；
  ③ 修好提取后仍不报 —— 因为我把 **direct 实体当成了第 1 个参数，实际是第 2 个**
  （第 1 个是 `RegistryAccess`）。
  ⇒ 前两次"反向验证通过"是**假通过**，与 §83.2 那个静态注入器、
  §83.9 那个映射名/SRG 名属于同一类：**验证脚本自身出错时的表现，和"检查通过"一模一样。**

### 83.10.4 验收

* **43 审计 + 12 selftest 全 0**、`javac` 0（1013）、`build` ✓、
  服务器 `Done` 且配方/标签错误 0、ERROR/FATAL 0、mixin 0 ✓。
* **未实测**（只能玩家在客户端/游戏里看）：① 光束命中后生物沿射线方向飞出；
  ② `cr4k_mining_laser` 挖方块能看到裂纹（哪怕只有一帧）；
  ③ 挖掘速度与改前一致（不应有任何可感差异）。

### 83.10.5 修正：上一轮的"延后一 tick"**根本没生效**（玩家报告仍然没有纹理）

玩家反馈仍然没有破坏纹理，并建议"查看其他移植版是怎么做的"。

**其他移植版的答案：都没解决过。** `ScorchedGuns-NeoForge-New` 与 `ScorchedGunsNeoforge-main`
的阶段逻辑与 0.5.5、与本移植**逐字相同**（同样的 `Math.min(…, 9)`、同样的"变化才发包"、
同样的 `progress >= 1.0` 即破坏）⇒ 没有可抄的答案。

**而我自己的修复是无效的**，原因很蠢：**测错了变量**。

```java
int newStage = Math.min((int)(progress.progress * 10.0F), 9);
if (newStage != progress.lastStage) {
   progress.lastStage = newStage;            // ← 在这里被设成 9
   ...serverLevel.destroyBlockProgress(progress.breakerId, pos, newStage);
}
if (progress.progress >= 1.0F && progress.lastStage >= 9) {   // ← 在这里被测
```

快的枪**第一个 tick 阶段就是 9** ⇒ 到破坏判断时 `lastStage` 已经是 9 ⇒ 条件立刻成立
⇒ **延后从未发生**。现在破坏判断改用 `stageBeforeUpdate`（在赋值**之前**捕获的阶段），
方块于是比"阶段 9 发出"晚一 tick 消失 —— 正好是客户端需要的那一帧，且挖掘速度不变。

**审计当时也放过了这个坏版本**，因为它只检查"文本里有没有 `lastStage >= 9`"。
现在它检查三件事：阶段被捕获了、捕获发生在赋值**之前**、破坏判断用的是被捕获的那个名字。
**反向验证 2/2**：

```
BROKEN the stage is not captured before the update, so the break test reads a lastStage that was
        just assigned 9 and the one-tick deferral never happens
BROKEN the stage is captured *after* lastStage is assigned, which is the exact bug of the first fix
```

⇒ **这是本项目第七次"我自己的验证工具和'检查通过'长得一模一样"**（§83.2 静态注入器、
§83.9 映射名/SRG 名、§83.10 里参数提取错了三次、以及这次"测试通过但行为没变"）。
**要带走的规律**：问"正确的构造在不在"的检查，**抓不住"构造在但做错事"**；
所以检查必须问到**顺序与时序**。

顺带查实两点：① 1.21.1 客户端渲染路径**会画**裂纹（`LevelRenderer` 遍历
`destructionProgress`、取该位置最高阶段、调 `renderBreakingTexture`）⇒ 客户端**没有**过滤；
② `enableBeamMining` 默认 true 且三把枪都设了 `enableMining` ⇒ 路径**确实走到**
（我上一轮对那次 grep 的读法是错的，此处更正）。

**另记一处与 0.5.5 的偏差（本轮不动）**：0.5.5 只给 `cr4k_mining_laser` 与 `shard_culler`
设 `enableMining`，本移植与两个移植版**额外给 `flayed_god` 也设了**（其唯一区别是
`miningSpeed` 1.0）。`flayed_god` 该不该能挖属于内容决策，**保持现状并记录**。

---

## 83.11 换弹系统阶段 1：`AmmoCount` 收进 `util/GunAmmo`

> 完整分析在 [`docs/reload-system.md`](reload-system.md)（这份文档的 §8 是阶段 1 的记录）。HANDOFF 只记
> 索引级的结论，因为换弹系统的细节（三套状态、四个写入者）比这一节能容纳的多。

### 83.11.1 做了什么

- 新增 `util/GunAmmo`：`get` / `has` / `hasCustomData` / `set` / `setOrCreate`。**`"AmmoCount"` 字面量
  现在只出现在这个类里**（21 个文件改成调用它）。
- 读路径不再 `getOrCreateTag`：`Gun.getAmmoCount`（渲染循环里每帧都调）、`GunAttackGoal.getAmmoCount`、
  `ReloadTracker.isWeaponFull`（每 tick）。这类调用原来每次都会**复制 tag 并重装组件**，而且会让
  调用方手里的 tag 脱钩。
- 写路径统一为"复制 → 改 → 写回"，并保留 0.5.5 的 `tag != null` 守卫（`set` 返回 false 时调用方不
  吞弹药）；创造页/生物装备那类"必须给弹匣"的路径用 `setOrCreate`。

### 83.11.2 顺手修掉的两处陈旧 tag（reload-system.md 第 4 节缺陷 3 的实例）

| 位置 | 原来的后果 |
|---|---|
| `C2SMessageGunLoaded` | `tag` 在 `increaseMagAmmo/reloadItem/increaseAmmo` **之前**取 ⇒ ① `S2CMessageUpdateAmmo` 发的是**换弹前**的弹数；② 三条 `remove("IsReloading"/"scguns:IsReloading"/"InCriticalReloadPhase")` 写进孤儿。现在写完弹匣后重新取 tag |
| `ReloadTracker.loaded` | `increaseAmmo` 之后 `tag.remove("IsReloading")` 同样写进孤儿。抽出 `clearIsReloading(stack)`，每次重新取 tag + `setTag`。影响很小：`RELOADING` 已 false，下一 tick 本来也会清 |

### 83.11.3 **故意没动**的（阶段 3 的议题）

- `AnimatedGunItem.handleReloadingState`（约 810 行）的 `getOrCreateTag` 保留：它今天的副作用
  （脱钩）恰好让客户端 MANUAL 状态机写不进物品，因此不与服务端争 `scguns:ReloadState`。注释已写在源码里。
- 清除时机、`ReloadState`/`IsPlayingReloadStop` 语义：未改。
- **顺带发现一个死分支**：`C2SMessageReload` 第 73 行 `remove("scguns:IsReloading")`、第 77 行又读它
  ⇒ `IsPlayingReloadStop`/`STOPPING` 分支恒不成立。状态机顺序问题，留阶段 3。

### 83.11.4 防复发

| 工具 | 查什么 |
|---|---|
| `tools/audit_ammo_writer.py`（`--selftest`） | 键字面量只能在 `GunAmmo.java`；两个读访问器必须委托 `GunAmmo.get`；`set` 必须保留守卫并经 `NbtHelper.setInt` 写回 |
| `verify_installed_jar`（5 项新/改） | **字节码层**：`AmmoCount` 的常量池条目只在 `GunAmmo.class`（用的是 `0x01`+长度`0x09` 的条目本身，因为 `getAmmoCount` 含 `AmmoCount` 子串，裸搜会把调用方全算上）；`Gun`/`ReloadTracker`/`ServerPlayHandler`/`C2SMessageGunLoaded`/`EquipmentEntry`/`GunnerMobSpawner` 都引用它 |

**反向验证**：上一版 jar **289/296**（7 项 FAIL，全是这批新/改检查），新 jar **296/296**；
`audit_ammo_writer.py --selftest` 在标签 `backup-reloadstate-20261115` 上报出 13 处字面量 + 2 处未委托。

### 83.11.5 验收（含运行时）

- `javac` 0（1037 文件）、`gradlew build` ✓、60 个审计（2 个失败与本轮无关：`audit_scguns_tags` 的
  `scguns:ghost`、`audit_menu_spectator_guard` 的 `GunBenchBlockEntity`）、10 个 `--selftest` 全过、
  `verify_installed_jar` **297/297**、已装入实例（备份 `.bak-130634`）。
- **运行时实测通过**（NeoForge **21.1.264** 专用服务端，离线安装：玩家给的
  `neoforge-21.1.264-installer-fat.jar` 内嵌 MC server.jar + 全部 libraries ⇒
  `--installServer` 不需要网络）：干净启动 `Done (4.049s)!`、**ERROR/FATAL 0**、
  `Couldn't parse element` 0、配方 0、标签 0、mixin 失败 0；探针版 jar 上 `[SCGUNS-AMMO]`
  **17/17 全 ok**，含 `ItemStack.matches sees the write`（副本看不到新值、原栈看到）。
  探针随后删除，产物核对无该类。
- 静态依据（与实测一致）：`GunAmmo.set` → `NbtHelper.setInt`（`getTag → copy → put → setTag`）；
  `setTag` 经 `CustomData.of`（**复制**）安装，`PatchedDataComponentMap.set` 拿**原型**（null）比较后
  必然装入新实例 ⇒ 写必然脱钩、`ItemStack.matches` 必然看见。
- **仍未做**：客户端手感（开枪数字 −1 / R 装填 HUD 立变 / G 卸载回包）；以及装 Guard Villagers 时
  那张战利品表仍然加载（本机没有 GV）。

### 83.11.6 下一步

阶段 2（`handleUnload` 先扣弹匣再发物品）**已由原子写结构性满足**，不需要再动。
下一步是阶段 3：谁有权清换弹状态（`C2SMessageReload` 死分支、客户端 MANUAL 状态机、两个 NBT 键收敛）。
**先读 `reload-system.md` §8.3，别顺手"修好"那个 `getOrCreateTag`。**

---

## 83.12 干净服务端冒出的一条战利品表错误：GV 表没加条件

第一次用上面的 21.1.264 专用服务端起服时，日志里只有两条 ERROR，其中一条是 mod 的：

```
Couldn't parse element ResourceKey[minecraft:root / minecraft:loot_table]:guardvillagers:entities/guard_armor
  - Unknown registry key ... guardvillagers:slot
```

`data/guardvillagers/loot_table/entities/guard_armor.json` 是 §82 做 GV 联动时**我们自己加的**文件
（0.5.5 的 jar 里没有），它把本 mod 的枪塞进警卫的装备池，并用了 GV 自己的战利品函数
`guardvillagers:slot`。**没装 GV 时那个函数类型不存在** ⇒ 整张表解析失败、每次加载一条 ERROR。

- 不是移植回归（0.5.5 没这个文件），是移植新增内容漏了条件。
- 修法：文件头加 `"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "guardvillagers"}]`。
  **支持性已核实**：`javap`/常量池扫描显示 `net/minecraft/world/level/storage/loot/LootTable.class`
  引用了 `ConditionalOps` ⇒ 战利品表确实走条件解码。实测同一台服务器上该 ERROR **消失**，
  且干净启动的其余项仍为 0。
- 防复发：`verify_installed_jar` 新增一项（该文件必须含 `neoforge:mod_loaded`）。
  **反向验证**：上一版 jar 在这一项 FAIL（296/297），新 jar **297/297**。
- 为什么以前没发现：dev 的 `libs/` 里 **有** guardvillagers（compileOnly+localRuntime），
  所以那张表总是能解析；只有"没装 GV 的干净服"才会暴露。
- **未验**：装了 GV 时这张表仍然正常加载（本机没有 GV；条件为真时行为与加条件前等价）。

---

## 83.13 卸载打断换弹 → 免费上膛 + 无限弹壳（玩家实测报告，已修）

> 玩家："callwell 在装填时按卸载弹药键清空弹药后继续装填，装满子弹后仍然继续装填，然后因为枪械是
> 换弹时弹出弹壳的，导致可以无限刷弹壳。"
> 完整分析在 [`docs/reload-system.md`](reload-system.md) §9。

### 83.13.1 复现（真协议、真处理器、FakePlayer，21.1.264 专用服务端）

探针按客户端实际发送顺序调用四个 `C2SMessage*`，并驱动真的 `ReloadTracker.onPlayerTick`：

```
after unload:     ammo=0 reloading=false shells=8 casings=0
loop 1:           ammo=1 ... shells=7        ← 没有换弹了，还在上膛
loop 2:           ammo=2 ... shells=6
loop 10:          ammo=2（满）... casings=3  ← 满弹后每轮仍产出弹壳
```

### 83.13.2 三个信任漏洞

| # | 位置 | 问题 |
|---|---|---|
| 1 | `C2SMessageGunLoaded` | 动画关键帧"loaded"，**不看有没有换弹在跑**就上膛 ⇒ 卸载后客户端循环继续发它，弹匣被免费填满（旧版就有） |
| 2 | `C2SMessageEjectCasing` | 同样是关键帧，**不看换弹、也不看是否开过枪**就发弹壳 ⇒ 无限弹壳 |
| 3 | `AnimatedGunItem.handleMainAnimationLogic` | 服务端对卸载的回应是**清掉**状态而不是置 STOPPING，客户端所有分支都不命中 ⇒ `reload_loop` 永远播，每轮重新触发 1、2 |

### 83.13.3 修法

- **上膛要有运行中的换弹**：`if (!Boolean.TRUE.equals(ModSyncedDataKeys.RELOADING.getValue(player))) return;`
- **弹壳要有"欠账"**：新增 `util/SpentRounds`（键 `ScgunsSpentRounds`）。开火 +1
  （`ServerPlayHandler.consumeAmmo`），换弹弹出 −1（`C2SMessageEjectCasing`，且要求正在换弹 +
  `ejectDuringReload`）。40% 掷骰只决定捡不捡得到 ⇒ 每次**尝试**都扣 1。
  ⇒ 弹壳数 ≤ 实际开火数；装填/卸载同一批子弹不再产壳。
  **不用持久标记**（上一轮 `ScgunsUnloadedMag` 的教训：标记清不掉会永久静音之后的正常换弹）；
  计数器**自限**，残留也只能换出开过的那些枪对应的壳。
- **客户端释放过期动画**：`handleMainAnimationLogic` 最后加一个 `else`（没有换弹在跑、但换弹动画还在播）
  ⇒ `cleanupAllReloadTags` + `controller.stop()` + 回 `idle`。正常换弹走不到（`isReloading` 为真时提前 return）。

### 83.13.4 修复后同一套探针

```
1 unload mid-reload:    ammo=0 spent=0 reloading=false
1 after 10 stale loops: ammo=0 spent=0 casings=0     ← 修前 ammo 1→2、casings 3
2 after 2 shots:        ammo=0 spent=2
2 after reload loops:   ammo=2 spent=0 casings=1     ← 合法换弹正常
3 repeat after unload:  ammo=2 spent=0 casings=1     ← 再玩一次"卸载+装填"：0 个新壳
```

### 83.13.5 门禁

- 新审计 `tools/audit_reload_trust.py`（`--selftest`）：上膛前的早退必须**只否换弹标志**
  （旧版那种 `current >= maxAmmo && !RELOADING` 不算守卫）、弹壳包必须查换弹 + `SpentRounds.take`、
  开火必须 `SpentRounds.add`、客户端必须释放过期动画。**selftest 在 `backup-reloadstate-20261115`
  上报出 5 条**（含"上膛不看换弹"那条 —— 第一版规则太弱漏了它，改成"整条条件就是取反"才抓住）。
- `verify_installed_jar` 新增 5 项：`SpentRounds.class` 在产物里、`C2SMessageGunLoaded` 读同步标志
  （旧版只写）、`C2SMessageEjectCasing` 引用 `SpentRounds` + `ModSyncedDataKeys`、
  `ServerPlayHandler` 引用 `SpentRounds`。**反向验证**：上一版 jar **296/302**（5 项 FAIL），新 jar **302/302**。
- `javac` 0（1038 文件）、61 个审计（2 个既有无关失败）、已装入实例（备份 `.bak-132638`）。

### 83.13.6 未验 / 边界

- **客户端那一半没跑过**（无显示环境）：需要玩家确认"卸载后动画立刻回 idle、不再循环"。
  服务端两条已在真服上用探针验证。
- 弹壳仍会在**开火数**范围内产生（每发一颗，设计如此）。若想"换弹完全不产壳"，那是内容改动。
- `MobGunFire.consumeAmmo` 没加计数：生物的枪不走客户端换弹关键帧，没有可消费的地方。
- 卸载仍**不**在服务端强制结束换弹（客户端按 G 会先发 `C2SMessageReload(false)`）；即使哪天漏发，
  换弹会继续跑但**拿不到弹壳**，不再是漏洞。

---

## 83.14 MANUAL 换弹结束后没有平滑衔接到 `reload_stop`（玩家报告，已修）

> 玩家："单发装填枪械在换弹完成后没有平滑衔接到 reload_stop 动画。"
> 澄清后确认指 **MANUAL**（callwell 那种逐发压弹）；`SINGLE_ITEM` 是激光/喷火那种一次灌满的。
> 细节在 [`docs/reload-system.md`](reload-system.md) §10。

### 83.14.1 服务端是对的（探针实测）

```
shell 1 loaded:    ammo=1 reloading=true  state=-        playingStop=false
shell 2 loaded:    ammo=2 reloading=true  state=-        playingStop=false shouldStop=true
after full tick 1: ammo=2 reloading=true  state=-        playingStop=false shouldStop=true
after full tick 2: ammo=2 reloading=false state=STOPPING playingStop=true
```

满弹后服务端按时写 `STOPPING`/`IsPlayingReloadStop` 并发 `S2CMessageStopReload`。问题在客户端。

### 83.14.2 两个事实拼出根因

1. `callwell.reload_loop` 是 **`"loop": true`**（0.6667 s/循环）⇒ 没有"自然结束"可等，原来
   `handleStopReload` 直接 `controller.stop()` + 触发 `reload_stop` ⇒ **在动作中途硬切**。
2. 客户端 MANUAL 状态机的状态写入**全是孤儿**：`clientInventoryTick` 取了一次 tag，
   `handleReloadingState` 里又 `getOrCreateTag` 一次，探针实测证明会让前一个 tag 脱钩
   （`first == second: false`、写入不落地）⇒ 它自带的"等循环播完再转 STOPPING"
   （`PendingStopTransition`）**从来没生效过**。

### 83.14.3 修法：抄开火打断那条路径（**线索来自玩家**）

> 玩家第三次反馈："**开火键打断换弹动画倒是可以流畅衔接到 reload_stop**，但装填完毕衔接的仍然是 idle。"
> 这一句直接定位了问题 —— 两条路径并排看，差别只有一个。

开火打断（`GunEventBus#preShoot`，客户端）：
`tag.putBoolean("scguns:ReloadComplete", true); animationController.tryTriggerAnimation("reload_stop");`
—— **没有 `stop()`**。
而 `handleStopReload` 原来是 `controller.stop()` **然后** `tryTriggerAnimation`。
`GunAnimations.RELOAD_STOP` 是 `reload_stop`(PLAY_ONCE)`.thenLoop("idle")` 的链：**触发它就是完整过渡**，
先 `stop()` 等于把"从哪个姿势过渡过去"抹掉。

v4 = 把开火那条路径抄进 `handleStopReload`（设 `ReloadComplete`、`tryTriggerAnimation`、**不 `stop()`**），
并把 v1–v3 的"延后到循环边界"机器**整体删除**：

| 版本 | 玩家实测 | 根因 |
|---|---|---|
| v1 | 直接回 idle | 待处理标记写在**物品 NBT**，被服务端槽位同步整段覆盖 |
| v2 | ~10 tick idle 后接 stop | 标记在客户端内存，但切动画挂在分支链末尾，`handleAnimationStateFixes` 先播了 idle |
| v3 | 仍然接 idle | 只是把判定提前；**没意识到根因是 `stop()`** |
| **v4** | 待验 | `stop()` 抹掉过渡起点 |

**教训（写给下一个人）**：同一功能有两条路径时，先**对比两条路径的差异**，别自己另造状态机；
玩家一句"另一条路是好的"比任何静态分析都值钱。

### 83.14.4 验收与未验

- `audit_reload_trust.py` 新增规则：`handleStopReload` 里**不许**出现 `.stop()`、必须直接触发停止片段；
  selftest 在 `backup-reloadstate-20261115` 上报出 **6 条**。
- `verify_installed_jar` 2 项：`ClientPlayHandler` 含 `ReloadComplete`、`AnimatedGunItem` **不含**
  `pendingReloadStop`（防止退回被否掉的延后机制）⇒ 上一版（v3）**303/304**（1 项 FAIL），
  新 jar **304/304**；`javac` 0（1038）、61 审计（2 个既有无关失败）、已安装（备份 `.bak-143831`）。
- **视觉只能玩家看**：确认"逐发压满 → 直接接 `reload_stop` → 回 idle，全程无 idle 插播"。
- **客户端 MANUAL 状态机仍然是死的**（83.14.2 第 2 条）。要修 `reload_start → reload_loop` 的过渡，
  需把那个 `getOrCreateTag` 改只读并处理"两个写入者"，属高风险项，**没人报之前不要动**。

---

## 83.15 客户端卡在启动界面：Framework 的客户端服务在资源重载线程里解析不到（玩家报告，已绕开）

> 玩家："卡在启动阶段"，附 `logs/latest.log`。日志里**没有** scguns 的报错。

### 83.15.1 日志里的真实死因

```
[14:41:17.275] [Render thread/INFO] [Minecraft]: Caught error loading resourcepacks, removing all selected resourcepacks
java.util.concurrent.CompletionException: java.lang.ExceptionInInitializerError
  at framework/openmodel...OpenModelDeserializer.readBlockElement(OpenModelDeserializer.java:71)
Caused by: java.lang.NullPointerException: Failed to load service for
           com.mrcrayfish.framework.platform.services.IClientHelper
  at framework/platform/Services.lambda$load$0(Services.java:22)      ← Optional.orElseThrow
[14:41:19.028] [Render thread/ERROR] [fml.ModLoader]: Cowardly refusing to send event
           dev.engine_room.flywheel.api.event.EndClientResourceReloadEvent to a broken mod state
```

链路：模型反序列化（**ForkJoinPool worker**）→ Framework 懒加载 `IClientHelper` → 找不到 provider →
`ExceptionInInitializerError` → 整个模型加载失败 → 客户端**丢掉所有资源包并重载第二遍** →
NeoForge 把状态标记为 broken、拒绝发送"资源重载结束"事件 ⇒ **加载界面永远不结束**。

### 83.15.2 机制与"为什么是偶发"

`Services.load` 的实现（`javap -c` 核对）就是：

```java
ServiceLoader.load(serviceClass).findFirst()
   .orElseThrow(() -> new NullPointerException("Failed to load service for " + ...));
```

`ServiceLoader.load` 用**当前线程的 context class loader**。主线程的 TCCL 是能看见 mod jar 的转换加载器；
**ForkJoinPool worker 的 TCCL 不是**，于是查出来是空的。Framework 的 jar 和 service 文件都完好
（只有一份 framework、`META-INF/services/...IClientHelper → NeoForgeClientHelper` 存在），所以这不是坏 jar。

**偶发证明**：对比同一实例最近 5 次启动 ——

| 启动 | 重复注册错误 | broken mod state | `Failed to load service` |
|---|---|---|---|
| 14:07 / 14:16 / 14:29 / 14:40（前四次） | 各 17 条 | 0 | 0 |
| **本次（14:40→14:42）** | 17 条 | **1** | **1** |

同一批 mod、同样的 17 条重复注册（那是 blueprint / createbigcannons / create_dragons_plus 的既有噪音，
每次都有，**不是**本次的触发点），唯一新出现的就是 Framework 的服务解析失败 ⇒ 谁先在 worker 线程上
触发 `ClientServices.<clinit>`，谁就中招。

### 83.15.3 绕开方式（在我们的 mod 里做，因为 Framework 是必需依赖）

`ClientHandler.onClientSetup`（客户端、主线程、**第一次资源重载之前**）里摸一下
`com.mrcrayfish.framework.platform.ClientServices.CLIENT`，把 `IClientHelper` 的解析固定在主线程：

```java
private static void pinFrameworkClientService() {
   try {
      Object clientService = com.mrcrayfish.framework.platform.ClientServices.CLIENT;
      if (clientService == null) { LOGGER.warn(...); }
   } catch (Throwable failure) {
      LOGGER.warn("Could not resolve Framework's client service early; ...", failure);
   }
}
```

之后无论哪个线程访问，都是读这个已初始化的静态字段，不再各自去 `ServiceLoader`。
`NeoForgeClientHelper` 的静态初始化只是建一个 `BlockElement.Deserializer`，在 client setup 阶段加载无副作用。
整段包在 `try/catch` 里：以后 Framework 改了字段名，最坏也只是**回到偶发**，不会把客户端弄崩。

### 83.15.4 门禁

`verify_installed_jar` 新增 1 项：`ClientHandler.class` 必须引用
`com/mrcrayfish/framework/platform/ClientServices`。**反向验证**：上一版 jar **303/305**（该项 FAIL），
新 jar **305/305**；`javac` 0（1038 文件）、61 审计（2 个既有无关失败）、已安装（备份 `.bak-144614`）。

### 83.15.5 顺带记录（不是我们修的）

- 那些 17 条重复注册（`blueprint:slabfish_head`、`createbigcannons` 的 loader contraption、
  `create_dragons_plus` 的 `create:potion` 流体）在**每一次**启动里都有，属于这几个 mod 的版本冲突噪音；
  它们不是本次卡住的原因，但真要追查其它问题，先把这几对版本对齐会更干净。
- 这次还看到 `Access transformer file accesstransformer.cfg provided by mod irisflw does not exist!`、
  `Invalid path in pack: farmers_spell:.../blood _chuanchuan.png`、`Brightness 16.0 outside of range`
  —— 都是别人的 mod/资源包问题，与本 mod 无关。

### 83.15.6 补：这是**我们自己的前置**，所以由我们兜（并留下可验证的痕迹）

Framework 不是"别人的 mod"：本 mod 的网络、同步数据键（`ModSyncedDataKeys`）、注册都走它，它起不来我们
也起不来 ⇒ 这个启动失败等于我们的 mod 坏掉，不能只写一句"不是我们的问题"。

- 已把主线程预解析放在 `onClientSetup` 的**最前面**，并加了一行 INFO 面包屑：

  ```
  [scguns] Framework client service resolved on the main thread (NeoForgeClientHelper);
  a later lookup by a resource-reload worker would have come back empty on Framework 0.13.11
  ```

  这样下次若还卡住，**从玩家自己的日志就能判断**这层有没有跑起来：
  - 有这行 + 仍有 `Failed to load service` ⇒ 说明"TCCL 竞态"的判断是错的，需要换方案
    （下一步是把 `Services.load` 用 mixin 改成"用服务接口自己的类加载器再查一次"，这样可以彻底
    不依赖线程顺序，但要给别人的前置加 mixin，风险更高，所以在拿到证据前不动）；
  - 没有这行 ⇒ 客户端 setup 之前就出事了，问题在别处。
- 真修复仍然在 Framework 侧（0.13.11 的懒加载实现）。本机网络拿不到新版本，无法确认 0.13.12+
  是否已改；如果玩家能更新 Framework，那是首选，我们这层只是桥。

---

## 83.16 换弹收尾（第五版）：等待阶段要继续播装填动画，停止片段必须有人**启动**且不许被切

> 玩家："装填完成后直接进入 idle 动画，没有任何衔接动画"；随后补充："**原作是完成换弹后的等待阶段
> 还在播装填动画**，现在完成装填后直接播 idle，所以会卡。"

### 83.16.1 三处断点（读代码定位，不是猜）

1. **`handleReloadStateSynchronization` 只在 tag 里还留着 `scguns:IsReloading` 时才把状态推成
   `STOPPING`**（`!serverReloading && currentReloading`）。但服务端结束换弹时**是同一次写入**把
   `IsReloading` 删掉、才写 `STOPPING` 的 —— 客户端看到的是"已经没了"，那条分支永不成立。
   于是状态停在 `LOADING`（就是玩家说的"等待阶段"），没有任何人接手。
2. **`case STOPPING` 只会"收拾"**：它的判断是"停止片段已经在播、且控制器已停 ⇒ 清理并回 idle"。
   它**从来不去启动**那段停止动画。而 `handleReloadStateSynchronization` 会在 50 ms 后把
   `STOPPING`/`IsPlayingReloadStop` 清掉（`finishReloadTransition`），窗口一过就再没有机会。
3. **`handleMainAnimationLogic` 会把放出来的停止片段切掉**：`isPlayingInspectOrReloadAnimations`
   这个名字是反的（内部全是 `!isPlaying(...)`，意思是"这些都没在播"），而且**不包含** `reload_stop`。
   于是停止片段一开播，那个 `else if` 立刻 `tryTriggerAnimation("idle")`；又因为它是
   `thenLoop("idle")` 的链，等于刚起头就被掐断 —— 玩家看到的"没有衔接动画"。

### 83.16.2 第五版的改动

| 位置 | 改动 |
|---|---|
| `handleReloadStateSynchronization` | 新增 `midReload = state ∈ {STARTING, LOADING}`；服务端结束换弹时，即使 `IsReloading` 已被删，也把状态推成 `STOPPING` + `IsPlayingReloadStop`（等待阶段由客户端状态机持有，必须由它交接） |
| `case STOPPING` | 若 `IsPlayingReloadStop` 为真而停止片段还没在播 ⇒ **启动它**（`tryTriggerAnimation`，**不** `stop()`），然后 `break`；"片段已播完 ⇒ 清理 + idle"的原逻辑保留在后面 |
| `handleMainAnimationLogic` | 新增分支：`isPlayingStopAnimation(...)` 为真时**什么都不做**，只把速度归 1，让片段自己走完（它的链会接 idle） |
| 辅助 | 新增 `isPlayingStopAnimation(controller)`，判 `reload_stop` / `carbine_reload_stop` |

这样时间线回到原作：最后一发压完 → **循环继续播**（等待阶段）→ 服务端结束 → `reload_stop` 完整播完
→ idle。

### 83.16.3 诊断（临时，确认后删）

两条 `[SCGUNS-STOP]` INFO，用来看下一次走的是哪条路：

- `starting the stop clip from STOPPING (the reload ended and nothing had played it)` —— 说明是 83.16.1
  第 2 条那条路接管的收尾；
- `releasing a reload animation that outlived its reload (cut to idle)` —— 说明又掉进了"无主循环"的
  释放分支（卸载那条路，或状态没接上）。

### 83.16.4 门禁

`javac` 0（1038 文件）、61 审计（2 个既有无关失败）、`verify_installed_jar` **305/305**、
已安装（备份 `.bak-150549`）。**视觉仍需玩家确认**。

### 83.16.5 仍未做（下一轮）

`../MCJAVA` 客户端日志（2026-11-15 14:58）里还有 1080 条我们自己的编码错误：
`scguns-nbt: Could not encode 2147483647 <ammo>`。根因是创造模式弹药箱用 `Integer.MAX_VALUE`
当"无限"哨兵（`AmmoBoxItem.getContents`），而 1.21 的 `ItemStack.CODEC` 只接受 1..99；
`ReloadTracker.updateAmmoPouchContents` 每次换弹都会把这些虚拟物品重新编码一遍（40 种弹药 × 每次）。
同一机制还会在创造弹药箱被销毁时把 `MAX_VALUE` 的物品实体丢进世界。修法：虚拟内容不参与序列化
（跳过创造箱），并让 `getContents` 给创造箱返回 count=1（它表达的是"有哪些弹药"，不是"有多少"）。

---

## 83.17 对照原作（反编译 0.5.5）：换弹收尾的真实机制，并把移植版改回去

> 玩家："还是会卡一下，看看原作是什么机制。"
> 方法：`需要移植的mod/ScorchedGuns-0.5.5-1.20.1.jar` 用 Vineflower 1.10.1 反编译
> （脚本 `build/extract_orig055.py`、`build/extract_orig055b.py`，产物在 `build/orig055/src*`），
> 逐方法与移植版对照。

### 83.17.1 原作的三段机制（服务端 → 包 → 客户端）

**服务端 `ReloadTracker`**（与原作一致，移植版没跑偏）：

```java
if (weaponFull || hasNoAmmo) {
   if (animated && reloadType == MANUAL) {
      if (!tag.getBoolean("scguns:ShouldStopAfterLoop")) { tag.putBoolean(..., true); return; }
      long stopTime = tag.getLong("scguns:StopAfterLoopTime");
      if (stopTime == 0L) { tag.putLong(..., now); return; }
      if (now - stopTime < 100L) return;         // ← 100 ms 宽限：玩家记住的"等待阶段"
   }
   RELOADING = false; remove IsReloading; remove scguns:IsReloading;
   tag.putString("scguns:ReloadState", "STOPPING");
   tag.putBoolean("scguns:IsPlayingReloadStop", true);
   sendToPlayer(new S2CMessageStopReload());
}
```

**客户端 `ClientPlayHandler.handleStopReload`** —— 原作是**自己写状态、自己 `stop()`、自己触发**：

```java
tag.putString("scguns:ReloadState", "STOPPING");
tag.putBoolean("scguns:IsPlayingReloadStop", true);
tag.remove("InReloadLoop");
tag.remove("scguns:IsReloading");
ModSyncedDataKeys.RELOADING.setValue(player, false);
controller.stop();
controller.setAnimationSpeed(1.0);
controller.tryTriggerAnimation(isInCarbineMode ? "carbine_reload_stop" : "reload_stop");
```

**为什么原作不会被切掉**：`isPlayingCriticalAnimations` 里有两行把停止片段排除在外
（`!isPlaying("reload_stop") && !isPlaying("carbine_reload_stop")`）⇒ 停止片段播放期间
`handleMainAnimationLogic` 整个 idle 分支都不执行；片段自己的注册链
（`RELOAD_STOP = reload_stop(PLAY_ONCE) thenLoop idle`）负责接回 idle。

**"等待阶段还在播装填动画"就是**：服务端 100 ms 宽限期间 `RELOADING` 仍为真、tag 里 `IsReloading` 还在
⇒ 客户端的 `isReloading` 为真 ⇒ 一直走 `handleReloadingState` 的循环；宽限结束、包到达后才 `stop()` +
`reload_stop`。

### 83.17.2 移植版这几轮错在哪

| 轮次 | 做了什么 | 与原作的关系 |
|---|---|---|
| v1–v3 | 自创"延后到循环边界"的机制（NBT 标记 / 客户端内存 / tick 开头判定） | **原作没有这套东西**，全是绕路 |
| v4 | 去掉 `stop()` 与状态写入，照抄开火打断路径 | 开火路径本来就不写状态，但**收尾路径要写** |
| v5 | 让状态机在 `STOPPING` 时"启动"片段、加 `isPlayingStopAnimation` 分支 | 原作在包里启动；`isPlayingCriticalAnimations` 已含排除项 |
| **v6（本版）** | **`handleStopReload` 逐字还原原作；删掉 v5 的 `midReload` 分支、`case STOPPING` 启动块、`isPlayingStopAnimation` 分支与两条诊断** | 与原作一一对应 |

### 83.17.3 顺带修正了一条**错误的审计规则**

`audit_reload_trust.py` 在 v4 里加过一条"`handleStopReload` 里**不许**出现 `.stop()`"的规则 —— 那是我
基于错误结论写的，原作用的就是 `stop()`。已改成对照原作的三条：必须写 `STOPPING`、必须写
`IsPlayingReloadStop`、必须触发停止片段。selftest 在 `backup-reloadstate-20261115` 上从 6 条变为 5 条
（那条规则在旧标签上也成立，所以不再算问题）。

### 83.17.4 门禁

`javac` 0（1038 文件）、61 审计（2 个既有无关失败，`audit_reload_trust` 已恢复通过）、
`verify_installed_jar` **305/305**、已安装（备份 `.bak-151539`）。

### 83.17.5 若仍有"卡一下"

现在已经和原作逐行对齐，剩下的差异只可能在引擎层：

- 原作 GeckoLib 4.4.x（1.20.1）vs 移植版 **4.9.3**（1.21.1）：`stop()` + `tryTriggerAnimation` 的过渡
  插值行为可能不同；
- 服务端 100 ms 宽限 + `Thread.sleep` 级别的 tick 对齐差异（原作 20 TPS 同样存在）。

下一步若还要更平滑，只能改**表现层**（例如保留 `stop()` 但在触发前把速度归零一帧），
但那已经偏离原作，属于设计选择，不再是移植正确性问题。

---

## 83.18 手动装填的"每 tick 重开"根因：状态机的写入全部写进了被丢弃的 tag

> 玩家："这个问题出在所有手动装填的枪械上"；并附客户端日志。
> 这一轮只加了 `[SCGUNS-RS]` 观测，日志直接给出了答案。

### 83.18.1 日志形态（决定性）

```
[15:25:06.923] [SCGUNS-RS] NONE -> STARTING (reload_start), ammo=0
[15:25:06.967] [SCGUNS-RS] NONE -> STARTING (reload_start), ammo=0
[15:25:07.018] [SCGUNS-RS] NONE -> STARTING (reload_start), ammo=0    ← 同一秒内 ~65 次
...
[15:25:07.865] [SCGUNS-RS] NONE -> STARTING (reload_start), ammo=1
```

- **同一状态每 tick 迁移一次**（间隔 ≈50 ms），`ammo` 不变；
- **一次 `STARTING -> LOADING` 都没有**；
- 每次 `state=` 读回来的还是 `NONE`/空。

⇒ 状态机把 `STARTING` 写进 tag 之后，**下一 tick 读回来的仍是 NONE**，于是永远重开 `reload_start`，
进不了 `reload_loop`。表现就是"所有手动枪装填动画一直重来/卡一下"。

### 83.18.2 根因：tick 内的第二次 `getOrCreateTag` 把参数 tag 变成孤儿

`AnimatedGunItem.handleReloadingState(CompoundTag nbt, ...)` 里原本有这么一段：

```java
// 旧注释：故意用"写形状"的取法，让这个客户端状态机写不进服务端那批键
CompoundTag tag = NbtHelper.getOrCreateTag(stack);
int currentAmmo = GunAmmo.get(tag);
```

1.21 的 `PatchedDataComponentMap.set` **每次都会装一个新的实例**；这里再取一次 tag，就把方法参数
`nbt`（调用方 `clientInventoryTick` 持有的那一个）**顶掉、变成孤儿**。
而下面 `switch` 里所有写入都是 `nbt.putString(...)` ⇒ **全部写进被丢弃的 compound**，
读 `nbt.getString("scguns:ReloadState")` 自然还是空的。

这条"故意"的写法是早前为了压住"客户端状态机与服务端争写 `ReloadState`"而加的（`docs/reload-system.md`
§8.3 的取舍）。现在有证据说明：**它压住的不只是争写，还压死了整个状态机**。

### 83.18.3 修法

`handleReloadingState` 改为直接用调用方传进来的活 tag：

```java
int currentAmmo = GunAmmo.get(nbt);   // 不再 getOrCreateTag(stack)
```

这也是 **0.5.5 的写法**（原作此处就是 `stack.getOrCreateTag()` 一个句柄用到底），所以属于"回到原作"，
而不是新设计。

### 83.18.4 新增审计规则（防复发）

`audit_nbt_write_alias.py` 增加一条：**方法参数里已经有 `CompoundTag nbt/nbtCompound/tag` 时，
方法体内不得再 `NbtHelper.getOrCreateTag/getTagForWrite/getTag(...)`** —— 因为那次取法会把参数顶掉。

- 反向验证：`backup-reloadstate-20261115` 的旧文件上该规则**命中 10+ 处**；
- 当前工作区：**0 命中**（0.5.5 语义 + 我们的 NbtHelper 封装都满足）。

### 83.18.5 门禁

`javac` 0（1038 文件）、61 审计（2 个既有无关失败）、`verify_installed_jar` **305/305**、
已安装（备份 `.bak-152826`）。`[SCGUNS-RS]` 追踪暂时保留，用于确认下一次日志里
`STARTING -> LOADING` 出现一次、且不再有重复的 `NONE -> STARTING`。

### 83.19 状态机每装一发就被槽位同步清空（10 tick idle 的可能来源）

83.18 修好"写入被丢弃"之后，客户端追踪暴露了第二个问题：

```
[15:32:52.461] state=STARTING                       ← 最后一段 reload_start 开播
[15:32:53.010] state=STOPPING                       ← 0.55 s 后才到收尾
```

而且整轮换弹里 **一次 `STARTING -> LOADING` 都没有**，每装一发都是
`state=`(空) → `NONE -> STARTING`：状态机每发都从零重来，`reload_loop` 永远进不去。

**原因**：服务端每压一发就往物品自定义数据里写 `AmmoCount`，1.21 的槽位同步会把**整个
custom-data 组件**发给客户端；而服务端正常换弹期间**从不写** `scguns:ReloadState`（只在结束时写
`STOPPING`）。于是客户端每发的写入都会被下一次同步**整段覆盖**，`ReloadState` 键消失，
`handleReloadStateSynchronization` 里 `if (!contains(...)) putString(NONE)` 又把它设回 `NONE`
⇒ 机器重头开始。

**修法（客户端内存镜像）**：新增 `CLIENT_RELOAD_STATE`（按 `GeoItem.getId(stack)` 索引）：

- 每次同步处理器读到 `STARTING`/`LOADING` 就记到镜像里；读到 `STOPPING`/`NONE` 就删掉（表示这一轮结束）；
- 需要补 `NONE` 的地方改为**优先用镜像里的进度**，只有镜像里没有（或空）才退回 `NONE`。

这样同步冲掉 tag 里的状态后，下一 tick 会从镜像恢复，机器得以继续 `STARTING -> LOADING`。
镜像只覆盖客户端状态机自己的键，不碰 `AmmoCount` / `RELOADING`，所以不影响 83.11–83.14 的反刷逻辑。

**门禁**：`javac` 0（1038）、61 审计（2 个既有无关失败）、`verify_installed_jar` **305/305**、
已安装（备份 `.bak-153552`）。`[SCGUNS-RS]` 追踪仍在，下一次日志用于确认
`STARTING -> LOADING` 出现、以及那 10 tick idle 落在收尾片段之前还是之后。

---

## 83.21 决定：换弹系统回到未改动版本（玩家裁决，已完成）

> 玩家："再改这个就是纯负收益了，建议备份后撤回至未改动版本"，并给出未改动的 jar。

### 83.21.1 已执行

| 步骤 | 结果 |
|---|---|
| 保留实验线 | git tag **`reload-experiments-20261115`**（= `02ec77e5`，含状态机修复、活 tag 修复、全部追踪） |
| 保留实验版 jar | `mods/备份文件/scguns-experimental-reload-20261115.jar`（19,582,676 B，与实验线最后一次构建一致） |
| 安装未改动版本 | 用玩家提供的 `桌面\scguns-1.1.0hotfix.jar`（19,576,122 B，SHA `E04C2E7F…42EA`）覆盖实例 jar，哈希已核对一致 |
| 旧实例 jar | 覆盖前的内容已另存为 `scguns-experimental-reload-20261115.jar`；更早的各版仍在 `备份文件/*.bak-*` |

**确认它是未改动版本**：jar 内 **没有** `GunAmmo`/`SpentRounds`（本轮之前的基线）、没有
`[SCGUNS-RS]`/`[SCGUNS-ANIM]` 追踪字符串、`ClientHandler` 里没有 Framework 预解析；`mods.toml`
版本仍是 `1.5.0+1.1.0hotfix`。

### 83.21.2 反悔路径（要回到实验版）

```powershell
# jar
Copy-Item 'D:\MCJAVA\.minecraft\versions\1.21.1-NeoForge_21.1.250\mods\备份文件\scguns-experimental-reload-20261115.jar' `
          'D:\MCJAVA\.minecraft\versions\1.21.1-NeoForge_21.1.250\mods\scguns-1.1.0hotfix.jar' -Force
# 源码
git checkout reload-experiments-20261115
```

### 83.21.3 已知后果（写清楚，避免以后误判）

未改动版本里**没有**本轮的这些修复：

- `90eed5ef` 的**活 tag 修复**（`handleReloadingState` 不再二次 `getOrCreateTag`）—— 这是唯一一个
  有"日志级证据"的真 bug：手动枪的状态机每 tick 重开 `reload_start`（15:25 日志 `NONE -> STARTING`
  连刷 65 次）。回到基线后**这个问题会回来**。
- 83.11–83.14 的反刷守卫（`C2SMessageGunLoaded` 的 `RELOADING` 检查、`SpentRounds` 弹壳记账）——
  基线里没有，创造/异常场景下"卸载后继续压弹"的行为回到旧逻辑。
- Framework 客户端服务预解析（`c1f6d19e`）—— 基线里没有，启动偶发卡在 `Failed to load service` 的
  概率回到原样。
- 换弹收尾的原作对齐（`5dba87cd`）与全部追踪/状态镜像。

如果以后只想拿回**那一个**有证据的修复，最小改动是 `90eed5ef` 这一行：
`int currentAmmo = GunAmmo.get(nbt);`（删掉二次 `NbtHelper.getOrCreateTag(stack)`），
其余全部不动。

### 83.21.4 门禁说明

`verify_installed_jar.py` 现在对实例 jar 报 **291/305**，这是**预期**的：那 14 项断言的是本轮
（未改动版本之后）才存在的约束（`GunAmmo`、`SpentRounds`、追踪、Framework 预解析等），
不是基线 jar 的缺陷。要跑绿需要装回实验版。

## §85 造价调查：Scorched Guns vs TaCZ（"scguns 更贵"的传闻核查）

**结论：传闻在净材料上不成立；贵的是"门票"（蓝图/模具/压机/晶碳），不是枪本身，也不是弹药。**

方法：直接读本仓库的 `data/scguns/recipe/**` 与玩家机器上的 TaCZ 默认枪包
（`...\1.20.1-Forge_47.3.22\tacz\tacz_default_gun\data\tacz\recipes\**`），
复算工具 `tools/gun_cost_report.py`，完整对照见 **`docs/gun-cost-vs-tacz.md`**。
按玩家要求排除 `scorched_blueprint`（毕业档）。

要点：

1. **单把枪**：非毕业档 scguns 每把 **3–15 铁 + 3–11 晶碳**；TaCZ 同角色 **16–320 铁**
   （手枪 16、MP5 36、AK 38、M14 类 64、AWP 200、M107 320），中高档还要金/钻石/青金石/下界合金。
2. **蓝图不消耗**：`GunBenchMenu.consumeIngredients()` 只减容器槽 0–9 的十个模块位，
   蓝图在槽 11 —— 一张蓝图是**一次性门票**（掉落/信物解锁，复制配方 4 碎片 + 4 纸 + 1 信物）。
3. **一次性投入**：枪械工作台（1 铁 + 2 木板 + 1 燧石）、冲压机（1 铁块 + 2 铁 + 熔炉）、
   每个 `blank_mold` 5 晶碳；TaCZ 只需一张制造台（3 原木 + 2 铁 + 1 铁块）。
4. **弹药同量级**：scguns 标准铜弹 ≈ 0.1 铜 + 0.167 火药 + 0.1 铁/发；
   TaCZ 7.62x39 ≈ 0.43 铜 + 0.086 火药/发 —— 铜便宜约 4 倍、火药贵约 2 倍。
5. 传闻的可能来源：把**档位门票**（尤其毕业档信物）摊进了单枪成本，或只比较了高消费弹药场景。

**这是一次只读调查，没有改动任何配方或代码。**

---

# 86. 女仆兼容：枪手模式退出时的状态清理（2026-12-20）

> 玩家：「关于女仆兼容附属的枪手工作模式我不再建议直接覆盖原有的女仆 ai 逻辑，问题出在使用枪手工作模式一次后再切换到弓弩模式会冲到敌人脸上射击」。

## 86.1 结论：不要再覆盖 TLM 的弓 / 弩走位任务

`MaidAttackStrafingTaskMixin` 曾无条件取消 TLM 共用的 `MaidAttackStrafingTask#tick`，后来改成只在
`SC2GunCompat.isSC2Gun(maid.getMainHandItem())` 时接管；又试过把 `getDefaultProjectileRange()` 改成
`maid.searchRadius()`。这些都是直接改 TLM 弓 / 弩的 AI，后者还会放大 4 / 1.6 的阈值。**本次已把
`MaidAttackStrafingTaskMixin` 整个删除（含 `scg2_maid_compat.mixins.json` 的注册）**；不再覆盖
TLM 的走位逻辑，也不改弓 / 弩的任何阈值。

## 86.2 真正的根因：枪手任务留下的状态会被下一份脑继承

TLM 1.5.3 的 `EntityMaid#refreshBrain` 用 `brain.copyWithoutBehaviors()` 建新脑，**脑内记忆会原样
复制**。枪手任务（`scg2_maid_compat:gun_attack`）写的 `ATTACK_TARGET` / `WALK_TARGET` /
`LOOK_TARGET` / `CANT_REACH_WALK_TARGET_SINCE` 以及交战时临时扩大的工作范围
（`SC2GunShootTask` 的 restriction 租约）如果不清理，就会被弓 / 弩任务的脑继承：
弓 / 弩兵绕过 TLM 的 `StartAttacking` 重新索敌，沿用枪手锁定的敌人与交战范围，于是切回弓 / 弩后
直接往敌人脸上走。复现条件：枪手先锁定目标，再切回弓 / 弩，而脑内还留着 `ATTACK_TARGET`。

## 86.3 修法（只清枪手自己的状态）

| 位置 | 改动 |
|---|---|
| `compat/GunnerTaskLifecycle.java`（新） | 每个服务端 tick 在 `EntityMaid#tick` 的 HEAD 记录当前任务 UID；如果上一 tick 是 `TaskSC2GunAttack.UID`、这一 tick 不是，调用一次退出清理（并 `Sc2NativeAi.detach`） |
| `MaidSC2GunShootTask.onLeaveGunnerTask`（新） | 归还 restriction（按持久化原值，租约计数清零）；清枪手私有的换弹 / 目标 / 补搜 / 开火计时状态；清 `ATTACK_TARGET`、`WALK_TARGET`、`LOOK_TARGET`、`CANT_REACH_WALK_TARGET_SINCE`；停 navigation / strafe；去掉枪上的 `scg2tlm:` 临时标记；清空同步 task data |
| `EntityMaidShieldMixin` | 在 `EntityMaid#tick` 的 HEAD 调 `GunnerTaskLifecycle.observe(maid)`；TAIL 的原生 AI 维护保持不变 |
| `MaidAttackStrafingTaskMixin.java` / `scg2_maid_compat.mixins.json` | 删除文件与注册；弓 / 弩完全走 TLM 原版 |

清理发生在**新任务开始后的第一个 AI tick 之前**（HEAD）：弓 / 弩看到的是干净的脑，由 TLM 自己重新索敌
和决定走位，不接管弓 / 弩 AI。

## 86.4 验证

* `maid-compat` 单独编译（`gradlew :maid-compat:jar`）通过；`tools/check_maid_mixins.py` 不再包含已删的
  `MaidAttackStrafingTaskMixin`。
* 专用服务器（TLM 1.5.3、跟随模式、假主人）：枪手对 18 格外的抗性靶开火后切到弩任务，退出清理使
  `ATTACK_TARGET` 不被继承（`lease=null`、工作范围回到原值），弩女仆由 TLM 重新索敌并和主人保持
  **约 11~12 格**绕行射击；全新弩女仆保持约 **10.5~12 格**，两者一致，不再贴脸。
* 弓 / 弩的 `MaidAttackStrafingTask`、`MaidRangedWalkToTarget`、`BowItem` / `CrossbowItem` 阈值均未改。
* 文档同步：`docs/maid-compat-sync-1.20.1.md` §1.1 已改写为上述新结论；1.20.1 侧仍待按同样思路回移。

---

# 87. 女仆独立枪械伤害倍率（2026-12-20）

> 玩家要求：女仆默认不吃 SC2 本体的非玩家 0.5× 伤害减益；给女仆加入独立的枪械伤害倍率系统，
> 避免女仆过强，默认建议 **0.75×**。

## 87.1 配置与公式

在 **`config/scguns-common.toml` 的 `[gameplay]`** 新增：

```toml
maidGunDamageMultiplier = 0.75
```

- 默认 **0.75**，范围 `0.01 ~ 100.0`；`1.0` = 枪械数据里的原伤害。
- 这是女仆**独立**的倍率：女仆枪械伤害 **不再乘** 难度对应的非玩家系数（普通难度 0.5×）和
  `mobGunDamageMultiplier`。
- 普通怪物 / 警卫 / 炮塔的公式不变，仍是 `难度系数 × mobGunDamageMultiplier`。
- 只缩放枪械射击伤害（弹丸 + 光束）；刺刀 / 枪托近战不走这条链路，保持原值。

## 87.2 实现

| 位置 | 改动 |
|---|---|
| `Config.Gameplay` | 新字段 `maidGunDamageMultiplier`，默认 `0.75`，位于 `mobGunDamageMultiplier` 旁 |
| `AIGunEvent.getGunDamageMultiplier(Mob)`（新 helper） | `BloodCompat.isMaid(shooter.getType())` ⇒ 读 `maidGunDamageMultiplier`；其余射手仍走原难度 × 怪物配置。弹丸路径（写入 `AIDamageScale`、缩放附加伤害）与 `performBeamAttack` 共用 |
| `MaidProjectileHandler.onEntityJoinLevel` | **删除了把 `AIDamageScale` 强行改回 `1.0` 的旧逻辑**；现在保留 `AIGunEvent` 按女仆倍率写进来的值，不再吃 0.5× 非玩家减益 |

## 87.3 实测（专用服务器，TLM 1.5.3）

用 `AmmoCount:1` 的枪只开一枪，靶子是满血 24 的普通掠夺者（无抗性、无护甲）：

| 枪 | 枪械数据伤害 | 预期（×0.75） | 实测掉血 |
|---|---:|---:|---:|
| `scguns:flintlock_pistol` | 10.0 | 7.5 | 24.0 → **16.5**（−7.5） |
| `scguns:laser_musket`（光束） | 15.0 | 11.25 | 24.0 → **12.75**（−11.25） |

启动后生成的 `run/config/scguns-common.toml` 确认 `maidGunDamageMultiplier = 0.75`；
上述掉血既不是旧的 1.0×（−10 / −15），也不是普通难度 0.5×（−5 / −7.5）。

## 87.4 构建 / 安装

`gradlew build` 通过。最终 jar 已重新安装到玩家的 `1.21.1-NeoForge_21.1.265/mods/scguns-1.2.3.jar`，
旧版备份为 `scguns-1.2.3.jar.bak-20261220-1802`。

---

# 88. 女仆 / 警卫村民接入 Goety 联动的 burst 节奏（2026-12-20）

> 玩家：「加入诡厄巫法联动mod的burst机制（自动武器不再泼水），警卫村民联动建议也同时加入」。
> 参考实现：`E:\mod\scguns-goety-compat\...\ServantGunAttackGoal.java`（1.1.0）的
> `burstSizeFor` / `burstPauseFor` / `tickGunAttack`。

## 88.1 共用规则（`top.ribs.scguns.common.GunBurstPolicy`，新）

| 枪型 | 一轮弹数 | 一轮打完后的停顿 |
|---|---|---|
| 非 BURST（AUTOMATIC / SEMI_AUTO / PULSE / 光束等） | 随机 **3–8 发** | 随机 **10–20 tick**（均值 15） |
| BURST（`fireMode == scguns:burst`，含 BEAM_BURST 同一 id） | 枪自身 `burstAmount`（正数时；否则回退 3–8） | `burstCooldown` **+ 随机 10–20 tick**（正数时；否则回退 10–20） |

每发间隔仍用枪自己的 `fireInterval`（rate、射速附魔 / 配件、`mobFireRateMultiplier`）。本节最初照
Goety 联动让停顿与 fireInterval 同时递减（取较大值）；**§90 已按玩家反馈改为冷却结束后才开始计停顿**，
低射速半自动武器也吃得到 burst 停顿。中途弹匣打空
 → 先走原本的换弹流程，换好后继续打完这一轮剩余的弹数；新目标 / 新 goal 重新开始一轮。

## 88.2 接入位置

| 位置 | 改动 |
|---|---|
| `GunBurstPolicy.java`（新，主 mod common） | 两个兼容层共用同一份 3–8 / 10–20 与 BURST 规则，避免数值漂移 |
| `SC2GunCompat.performGunAttack`（女仆） | 替换原来只对 `burstAmount > 1` 的简单计数；`scg2tlm:burst_shot` 现在存**本轮剩余发数**；一轮结束返回 `max(rate, pause)`。线列步兵（`isLineInfantryGun`）仍走自己的齐射节奏，不套 burst |
| `MaidSC2GunShootTask` | 新 goal `start()` 清 `burst_shot`；目标 UUID 改变时也清；退出枪手任务时既有的 `onLeaveGunnerTask` 已清。换弹不清 `burst_shot`，所以换弹后接着打本轮剩余弹数 |
| `GuardGunAttackGoal`（警卫村民） | 增加 `burstRemaining` / `burstPauseTicks` / `lastBurstTarget`；在 `MobGunFire.fire` 成功后扣本轮余弹，打完后写入随机停顿；start/stop/换目标重置。换弹不清本轮余弹，换好后继续。 |

## 88.3 实测与边界

* 专用服务器（TLM 1.5.3）用 **`scguns:basker`**（AUTOMATIC，rate 3，每发 2 弹丸，`AmmoCount:200`），
  靶子加抗性 IV 使 24 血可以活过多轮。7 秒 RCON 轮询（25ms）采到每组 2 个伤害事件（= 1 发），
  分轮为 **7、8、4、3、4 发**的短点射，轮间停顿约 **11–19 tick**，与 3–8 / 10–20 tick 的规则一致；
  未再出现自动枪连续按住扳机不放的“泼水”曲线。
* `gradlew build` 通过（主 mod + 嵌套的 maid-compat 1.2.5 一起重编）。
* 警卫村民：`GuardGunAttackGoal` 共用同一 helper 并已编译；专用服务器的守卫人形靶能开枪，但本次
  未能稳定采到完整 burst 曲线（守卫目标保持不稳定），**未把这条当作已实测**；建议玩家进游戏拿
  自动枪守卫打一波观察（预期同 3–8 发 + 停顿）。

---

# 89. 女仆 burst 改为可配置；恢复非玩家爆头 / 暴击（2026-12-20）

> 玩家：「女仆的 burst 机制建议改为可配置选项（每次连发间隔过长），恢复生物爆头和暴击系统，但可以作为可配置选项关闭」。

## 89.1 女仆 burst 配置（`config/scg2_maid_compat-common.toml`，`[combat]`）

```toml
gun_burst_enabled = true
gun_burst_min_shots = 3
gun_burst_max_shots = 8
gun_burst_min_pause_ticks = 4    # 原来 Goety 默认 10
gun_burst_max_pause_ticks = 8    # 原来 Goety 默认 20
```

- **默认停顿从 10–20 tick 降到 4–8 tick**（0.2–0.4 秒），自动武器不再“打一小轮站半天”。
- 非 BURST 枪：每轮随机 `min_shots..max_shots` 发，打完后停 `min_pause..max_pause` tick；
  每发间隔仍由枪的 rate/附魔/配件/`mobFireRateMultiplier` 决定。**停顿从最后一发的正常冷却结束后
  才开始计时**：最后一发到下一轮首发 = `fireInterval + pause`（不是 `max`，低射速半自动枪也生效）。
- BURST / BEAM_BURST 枪：弹出照旧用枪自带的 `burstAmount` 与 `burstCooldown`；配置的
  `min_pause..max_pause` 是**追加**到 `burstCooldown` 上的随机额外停顿（同样从 10–20 降到 4–8）；
  一轮结束后的总间隔 = `fireInterval + burstCooldown + 随机额外停顿`。
- `gun_burst_enabled = false`：非 BURST 枪恢复连续按 rate 射击；BURST 枪恢复旧的女仆逻辑
  （仅用枪自带 `burstAmount` / `burstCooldown`，`max(burstCooldown, rate*2)`），不再附加随机停顿。
- 配置界面的 Combat 组同步加入了 5 个入口，中英文语言键齐全；`tools/check_maid_config_screen.py`
  检查 **47/47** 个配置项都有界面入口。守卫村民的 burst 仍用 helper 默认 10–20 tick（本次只开放女仆配置）。
- 实现：`GunBurstPolicy` 增加带 `min/max` 的重载；`SC2GunCompat.performGunAttack` 从
  `SCG2TLMConfig` 读取开关与范围；`SCG2TLMConfig` / `SCG2TLMClothConfig` / 两个 lang 文件加项。

**实测**（专用服务器 TLM 1.5.3，`scguns:basker` AUTOMATIC，rate 3，双弹丸，抗性 IV 靶）：
7 秒 25ms 轮询观察到短点射 **6、7、6、5… 发**，轮间停顿约 **4–7 tick**（旧默认是 10–20 tick）。
配置生成文件确认五个键的默认值就是上面这组数值。

## 89.2 非玩家爆头 / 暴击恢复（`config/scguns-common.toml`，`[gameplay]`）

```toml
mobGunCrits = true       # 默认开：非玩家射手也掷枪的暴击率
mobGunHeadshots = true   # 默认开：非玩家射手也能爆头（仍需 enableHeadShots = true）
```

- **撤销 1.2.2 的“只限玩家”硬编码**：
  - `ProjectileEntity.getCriticalDamage`：`shooter` 不是玩家时，只有 `mobGunCrits = false` 才直接返回原伤害；
  - `ProjectileEntity.getHitResult` 的爆头判定：`shooter instanceof Player || mobGunHeadshots`（且仍要求
    `enableHeadShots` 与 `LivingEntity`），子类自己那套 `if (headshot) ...` 乘区随之恢复。
- 因此按 0.5.5 原行为，**暴击 × 爆头仍会叠乘**（例如 1.5 × 1.25 = 1.875×）。
- 把任一项设 `false` 即可单独关闭对应系统；`enableHeadShots = false` 仍是爆头的总闸。
- 说明：非玩家的 beam 路径（`AIGunEvent.performBeamAttack`）没有暴击/爆头判定，这是既有的独立路径，
  本次没有给它新加；恢复的是 1.2.2 之前所有 `ProjectileEntity` 派生弹丸共用的系统。

**验证**：两条限制已改为配置门禁，生成配置中 `mobGunCrits = true`、`mobGunHeadshots = true`；
`gradlew build`（主 mod + 嵌套 maid compat）通过。未单独做暴击/爆头概率的统计采样。

---

# 90. burst 停顿改为「射击冷却结束后才计时」（2026-12-20）

> 玩家：「这个机制貌似是从开火时开始计算的，在一些低射速半自动武器上没有任何影响，建议等每发射击冷却结束再开始计算」。

## 90.1 根因与修法

* 旧实现：女仆 `SC2GunCompat.performGunAttack` 在一轮弹打完时返回 `max(rate, pause)`；警卫
  `GuardGunAttackGoal` 则在开火同刻同时设置 `timeUntilShoot = fireInterval` 与 `burstPauseTicks = pause`，
  两个计时器并行递减。两者效果一样：**停顿从最后这发开火时就开始了**。低射速半自动枪的 `rate`
  本来就 ≥ 4–8 tick 的停顿（例如 17 tick），所以 `max` 的结果仍是 rate，停顿完全看不见。
* 现在：**最后一发的 `fireInterval` 正常冷却跑完后，再等 `pause`**；总间隔 = `fireInterval + pause`。
  - 女仆：`SC2GunCompat.performGunAttack` 的 BURST 结束返回 `rate + pause`（非 BURST 与 BURST 都是；
    BURST 的 `pause = burstCooldown + 额外随机`，即 `rate + burstCooldown + extra`）。
  - 警卫：`GuardGunAttackGoal.tryToFire` 在成功开火时先算 `interval = MobGunFire.fireInterval(...)`；
    本轮结束时把 `GunBurstPolicy.pauseAfterBurst(...)` **加到 interval 上**再写入 `timeUntilShoot`；
    删除并行的 `burstPauseTicks` 字段。两者共用 `GunBurstPolicy`（其 Javadoc 也写明返回的是额外停顿）。
* `gun_burst_enabled = false` 的旧逻辑、线列步兵、以及未配置的 guards 默认值不改；本次只改“有效区间”
  的起算点。配置项和默认值不变（3–8 发；4–8 tick；BURST 的 burstCooldown 另加）。

## 90.2 实测

专用服务器 TLM 1.5.3，**低速半自动 `scguns:longarm`**（`semi_automatic`，rate 17，单发弹丸，抗性 IV 靶）：

* 点射内相邻两发间隔约 **0.833–0.862 秒**（= 17 tick 的 fireInterval）；
* 一轮结束后的间隔出现 **1.121 / 1.147 / 1.247 秒**（≈ **22–25 tick** = 17 + 4–8 tick 停顿）——修复前
  这些位置只会是 17 tick（因为 pause 被 max 吃掉）。低速半自动现在确实能吃到 burst 停顿。
* 同一轮里靶子的掉血值出现 0.975 与 1.219（= 0.975 × 1.25）交替，也顺带证明 **非玩家爆头 1.25× 已恢复**。
  暴击概率没有在这轮统计到可确认的样本（`mobGunCrits` 代码门禁已按 §89.2 配置）。
* `gradlew build` 通过；主 mod 与嵌套 maid-compat 1.2.5 已一起重编。

---

# 91. Goety 联动附加模组也修复 burst 起算点（2026-12-20）

> 玩家：「诡厄巫法的联动mod也需要修复这个问题，或者把burst机制加入mod本体」。

外部工程 `E:\mod\scguns-goety-compat`（不是本仓库的 git 工作树）里，`ServantGunAttackGoal` 也有一模一样的
并行计时：`tickGunAttack` 顶部同时递减 `fireCooldown` 和 `burstPauseTicks`，最后一发只设
`fireCooldown = fireInterval`、`burstPauseTicks = burstPauseFor(...)`。低射速半自动枪同样会把
10–20 tick 停顿吞掉（取较大值）。

**修法（只改附加模组，不改主 mod 的 API）**：

* 删除 `burstPauseTicks` 字段及所有引用；一轮结束时把停顿**加到这一发的 fireInterval 之后**：
  `interval = max(1, MobGunFire.fireInterval(...)); ... interval += burstPauseFor(...); fireCooldown = interval;`
  即总间隔 = `fireInterval + burstPauseFor(...)`（BURST 枪的 `burstPauseFor` = 枪自带 `burstCooldown` + 10–20）。
* `ServantGunAttackGoal` 的 burst 规则（3–8 发；10–20 tick；BURST 自带弹数/冷却）本身不改，所以 1.1.0
  附加模组的其它行为不变；README 的第 16–17 行同步改为「正常冷却结束之后才计停顿」。
* 更新源码：`ServantGunAttackGoal.java`、`README.md`（`E:\mod\dist\...README.md` 也同步了）。

**构建 / 安装**：

```powershell
$env:JAVA_HOME='D:\jdk-21.0.3'
E:\mod\gradle-9.2.1\bin\gradle.bat -p E:\mod\scguns-goety-compat clean build --offline --console=plain --no-daemon
```

`BUILD SUCCESSFUL`；新 jar（40,586 B，SHA-256 `E82DBFBBBF584760CDACD02CDA42434E0C1F20939F232AC11286F48271648A9D`）
已覆盖到玩家 `1.21.1-NeoForge_21.1.265\mods\scguns_goety_compat-1.1.0.jar`（旧版备份
`scguns_goety_compat-1.1.0.jar.bak-20261220-1845`）并复制到 `E:\mod\dist\`。反编译/字节码检查确认
`ServantGunAttackGoal.class` 已不含旧的 `burstPauseTicks` 字段。**未在本机 Goety 世界做仆从实机计时**
（没有该世界/仆从场景），但改的是与女仆相同的已验证起算点逻辑。

---

# 92. 撕裂 / 硫中毒伤害恢复受保护附魔与抗性影响（2026-12-20）

> 玩家：「能否让撕裂和硫中毒 debuff 可以受到保护附魔或者魔法抗性影响」。

## 92.1 根因

0.5.5 原版两个 debuff 调用的是 **`entity.damageSources().magic()`**。移植为了自定义死亡消息，把伤害换成了
`scguns:lacerated` / `scguns:sulfur_poison` 两个独立伤害类型，并在 `data/minecraft/tags/damage_type/`
里同时对它们写了三个 bypass 标签：

* `bypasses_armor.json` ✓（保留：魔法伤害不走护甲，跟 0.5.5 一样）
* `bypasses_enchantments.json` ✗（使 Protection 附魔无效）
* `bypasses_resistance.json` ✗（使抗性提升 / Resistance 无效）

此外它们没有进入 NeoForge 的 `#neoforge:is_magic`，按该约定识别魔法伤害的魔法抗性逻辑也认不出来。

## 92.2 修法（纯数据标签）

* **删除** `src/main/resources/data/minecraft/tags/damage_type/bypasses_enchantments.json` 和
  `bypasses_resistance.json`（这两个文件原本只有这两条 scguns 条目，删掉后不再给 vanilla 标签添加它们）。
* **保留** `bypasses_armor.json` 的 `scguns:lacerated` / `scguns:sulfur_poison`：仍然无视护甲点数。
* 新增 `src/main/resources/data/neoforge/tags/damage_type/is_magic.json`（`replace: false`），把两个类型加入
  `#neoforge:is_magic`。这样按 NeoForge 魔法伤害约定工作的魔法抗性也能生效；自定义死亡消息不变。

## 92.3 实测（专用服务器，`/damage` 同一伤害源走完整 hurt 管线，10 点伤害）

| 测试对象 | `scguns:lacerated` 后血量 | `scguns:sulfur_poison` 后血量 |
|---|---:|---:|
| 普通僵尸（无甲无抗性） | 10.0（−10.0 ✓） | 10.0（−10.0 ✓） |
| 全套 Protection IV 钻石甲（16 EPF = 64%） | **16.4（−3.6 ✓）** | **16.4（−3.6 ✓）** |
| Resistance II（40%） | **14.0（−6.0 ✓）** | **14.0（−6.0 ✓）** |

无甲对照组仍吃满 10 点，说明 `bypasses_armor` 保留、护甲点数仍然无效；两种减免都生效。
`gradlew build` 通过，资源已重新打进主 jar。

---

# 93. Cloth 配置描述换行 + 客户端枪械音量（2026-12-20）

> 玩家截图：`gun_burst_enabled` 的说明整段横跨屏幕；「配置描述没有正常分行，其他描述也有相同问题，
> 再添加一个 scgun 本体客户端枪械音量配置，当前的枪声有点吵」。

## 93.1 换行

Cloth Config 的 `Component.translatable(...)` tooltip 不会按窗口宽度自动折行，**必须由文本自己带 `\n`**。
`SCG2TLMClothConfig` 里原有的 `Component.literal(\"...\\n...\")` 已带换行（所以那些正常）；问题在
`scg2_maid_compat` 的 `zh_cn.json` / `en_us.json` 中通过 `Component.translatable` 读取的长 tooltip
没有换行。已给所有较长的可翻译 tooltip 按语义加入 `\n`，包括：

* 新增的 `gun_burst_enabled.tooltip`（3 行）、`gun_burst_min_pause_ticks.tooltip`
* 既有的 `text_4`、`text_18`、`tick_3`、`text_22`、`tick_4`、`text_31`、`scg`、`scg_2`、`text_55`、
  `scg_extra_player_scg_extra`、`gunattackgoal_sc`（中英对应项都改）
* 本就有换行的 `hurt_range_bonus.tooltip` / `hide_gun_hit_particles.tooltip` / `scg_extra_n` 保持不动。

检查结果：屏幕用到的可翻译 tooltip 中，中文 >45 字、英文 >75 字符仍为单行的条目为 **0**；两个语言
JSON 均可正常解析。配置项总数仍是 47/47 项覆盖（`check_maid_config_screen.py`）。

## 93.2 SC2 客户端枪械音量

在 **`config/scguns-client.toml` 的 `[client.sounds]`** 新增（`Config.Sounds`）：

```toml
gunSoundVolume = 0.7   # 0.0 ~ 2.0，1.0 = 原音量，0.0 = 静音
```

* 仅客户端生效：`ClientPlayHandler.handleMessageGunSound` 在创建声音实例前把 `S2CMessageGunSound`
  的音量乘上该值。
* 覆盖两类播放路径：玩家自己的枪（`SimpleSoundInstance`，`Attenuation.NONE`）和其他射手 / 附近枪声
  （`GunShotSound`）。所有经该封包的开火 / 预开火 / 换弹枪声（玩家、其他玩家、怪物）一起变轻。
* 默认 **0.7**（比当前小 30%）；想更安静可设 0.4–0.5，想恢复原样设 1.0。代码通过
  `Config.clientOr(...)` 读取，专用服务器不加载该客户端配置也不会报错。

`gradlew build` 通过；已确认最终主 jar 的 `Config$Sounds` 与 `ClientPlayHandler` 都带
`gunSoundVolume`。本项只做编译 / 字节码确认，未在客户端扬声器上实听。

---

# 94. 女仆兼容 1.3.0 并入 scgun 1.2.3 更新日志（2026-12-20）

* `maid-compat/build.gradle` 的 `version`：**1.2.5 → 1.3.0**；嵌套 jar 相应变成
  `com.scg2tlm.scg2_maid_compat-neoforge-1.21.1-1.3.0.jar`。
* `docs/changelogs/CHANGELOG-1.2.3.md` 与 `CHANGELOG-1.2.3-en.md` 已补入本轮改动（保持简短、不写具体故障
  场景）：女仆兼容 1.3.0、独立枪械伤害倍率、客户端枪械音量 `gunSoundVolume`、通用点射机制（女仆与警卫
  村民；女仆可配置）、生物爆头/暴击恢复（可配置关闭）、撕裂/硫中毒受保护附魔与抗性影响、配置说明换行。
* **不写来源**：点射在更新日志里只作为通用机制描述，不提及 Goety；对应把女仆配置的
  `gun_burst_enabled.tooltip`（中英）、`SCG2TLMConfig` 注释、`GunBurstPolicy` / `GuardGunAttackGoal`
  的代码注释里的“Goety”改成中性描述。外部 `scguns-goety-compat` 工程与文档未改。
* `docs/maid-compat-sync-1.20.1.md` 的当前内置版本同步改为 1.3.0。

---

# 95. 撤回 Viventrum 指南的错误改动（2026-12-20）

> 玩家：「Viventrum 指南页面能否恢复旧版内容，之前修改的不正确，这个指南是放出包裹后才能获得的」。

上一轮（提交 `0d800bb5`）加入了指南第 6 页「获取与驯服」、改动第 1/3 页措辞，并给 Viventrum Package
加了 `已驯服` tooltip；按玩家要求**全部恢复旧版**：

* `data/scguns/guides/viventrum.json`：删去 `info.scguns.viventrum_guide.page6`，指南恢复 5 页。
* `zh_cn.json` / `en_us.json`：删除 page6 与 `tooltip.scguns.viventrum_package.tamed`；page1 恢复
  `Diamond` / `钻石`，page3 恢复 `Sitting → Patrolling → Following` / `坐下 → 巡逻 → 跟随`。
* `ViventrumPackageItem.appendHoverText`：删除额外加的 tamed tooltip 行（只留原来的 `info.scguns.mob_guide`）。
* `CHANGELOG-1.2.3.md` / `-en.md`：删除这条 Viventrum 指南新增说明，不再写进 1.2.3 日志。
* **未改** `ViventrumPackageItem.use`：用包裹放出已驯服 Viventrum 后，仍由
  `MobGuideHelper.createGuideBook(...)` 发放指南（指南只能通过使用包裹获得）。

已重编并安装；安装后的 1.2.3 jar 确认指南只有 page1–page5，page6/tamed tooltip 的语言键均不存在。
SHA-256 `A59332F0ADFB4F9123ED4D0CD6DB2EEDA4ABD6F6293D34570FBA24B0A17B8153`；旧版备份
`scguns-1.2.3.jar.bak-20261220-1920`。

---

# 96. 1.2.3 更新日志去掉反引号（2026-12-20）

玩家反馈截图：CurseForge 会把 Markdown 行内代码（如 `fancytabsections`）挪到每段末尾，导致句子读不通。
已将 `CHANGELOG-1.2.3.md` 与 `CHANGELOG-1.2.3-en.md` 中全部反引号去掉（标识符保留为普通文本），
两份日志现均为 0 个反引号；正文内容不变。历史版本日志未批量改，仅当前 1.2.3 发行说明。

补充：玩家指出「女仆兼容」和 scgun 本体的客户端枪械音量无关。1.2.3 中英文日志已把客户端枪械音量
拆成单独一条，女仆兼容条目只保留女仆自身的枪械伤害倍率与配置界面换行。

---

# 97. Goety 兼容模组改为 GPL-3.0 并上传 GitHub（2026-12-20）

* 外部工程 `E:\mod\scguns-goety-compat` 的 `LICENSE` 换成与主 mod 完全相同的 GNU GPL v3 文本
  （SHA-256 `3972DC9744F6499F0F9B2DBF76696F2AE7AD8AF9B23DDE66D6AF86C9DFB36986`）；
  原 MIT 许可（含 Emi / GoodCarnival386 版权行）完整保留为 `LICENSE-MIT`。
* `gradle.properties`：`mod_license=GPL-3.0-or-later`；重新构建后 jar 内
  `META-INF/neoforge.mods.toml` 为 `license="GPL-3.0-or-later"`。
* README 增加许可证说明（GPL-3.0-or-later + MIT 原声明位置），构建说明改为通用的
  `gradlew build`，`CURSEFORGE.md` 的中英文环境列表都加上 GNU GPL 3.0。
* 新增 `.gitignore`（忽略 build/.gradle/日志/本地发行副本与 `libs/*.jar`）与 `libs/README.md`；
  仓库不复述 20MB/98MB 的 compileOnly Goety/scguns jar。
* 已初始化 git、提交 `9c7d638`（main，34 个文件）并推送到
  <https://github.com/ELMOSYG/Scorched-Guns-x-Goety-Compat>；远端 license API 识别为 GPL-3.0。
  重编的 `scguns_goety_compat-1.1.0.jar` 也已覆盖到玩家 mods 与 `E:\mod\dist`。

---

# 98. 新附属：Goety 对村民的敌意行为计入 Ambush 村民声望（2026-12-21）

新工程 `E:\mod\goety-ambush-compat`（mod id `goety_ambush_compat`，1.0.0，GPL-3.0-or-later）。
Ambush 的声望是数据驱动的，但只监听原版 kill/trade/raid 等信号，识别不了 Goety 的转换/拘禁/袭击；
所以这部分不能靠数据包区分来源，只能做附属 mod。

## 98.1 覆盖的 Goety 行为

| 行为 | Mixin 入口 | 触发条件 |
|---|---|---|
| 仪式把村民 / 流浪商人转化为新刌民、蹂躏者、女巫仆从、术士仆从等 | `ConvertRitual.finish` HEAD | 原 `altar.getConvertEntity` 是 `AbstractVillager`，且施法者是 `ServerPlayer` |
| 不祥镣铐把村民 / 流浪商人变成囚犯 | `OminousShacklesItem.interactLivingEntity` 的 `ItemStack.shrink` 调用前 | 只走成功路径（目标消失、已 setHasOminousShackles）|
| 吹袭击号角成功让附近袭击者仆从发起村庄袭击 | `RaidingHorn.finishUsingItem` 的 `SEHelper.addCooldown(...)` 调用前 | 只在 `i > 0` 的真实发起分支 |

每次调用 `FactionReputation.recordActivity(player, ReputationActivity.START_VILLAGE_RAID)`。这是 Ambush 的
public API，直接复用其已有的 `start_village_raid` 活动：当前仅 `ambush:villager` 配了 **-10**；
数据包改 `villager.json` 的 `standing.activities.rewards.start_village_raid` 也会同步改变本附属的惩罚。
不会改其它阵营。

## 98.2 文件 / 构建 / 验证

* 源码 `E:\mod\goety-ambush-compat\src\main\java\top\ribs\goetyambushcompat\`：
  `VillagerReputationAccess`（调用 Ambush public API）、三个 Mixin、Mixin plugin（goety/ambush 同时存在才应用）。
  依赖 `libs/goety-3.2.4.jar` 与 `libs/ambush-1.1.10-hotfix.jar`（compileOnly，不打包）。
* `gradle.bat -p ... build --offline`（Gradle 9.2.1）BUILD SUCCESSFUL；产物
  `goety_ambush_compat-1.0.0.jar`（6970 B，SHA-256 `6F59A8740F6177976B4ADE9F052B9AEEE1BC459927E7A7A4701CB569EA964DFE`）。
* 专用服务器烟测（仅 Goety 3.2.4 + Ambush 1.1.10-hotfix + Curios + GeckoLib + 新附属）启动到 Done，
  日志确认三个 Mixin 均成功注入 (ConvertRitualMixin / OminousShacklesItemMixin / RaidingHornMixin)，
  无 apply 错误。**未做带真实玩家的转换/拘禁/吹号实机路径测试**（无客户端玩家）；需后续在游戏里验证数值。
* 已复制到玩家 mods 与 `E:\mod\dist`。

---

# 99. 原生枪手 AI 重做设计记录（仅记录，未实现，2026-12-21）

玩家给出了下一轮枪手 AI 重做的方向，已单独整理到
[`docs/gunner-ai-redesign.md`](gunner-ai-redesign.md)：

* 持枪 / 装填套用原版弩的持握与上弦姿态，**做左右手镜像**，解决持枪手臂不动的问题。
* 三档行为：僵尸类（低智商）只近距离射击、不走位；原版猪灵（普通）的后撤；骷髅（高智商）的走位。
* 加入自研 burst 系统，形成持续的点射循环，解决生物只开几枪就停下来的问题；可复用 `GunBurstPolicy`。
* 需处理旧 Goal 抢占 MOVE/LOOK 的冲突；现有 5 个 AIType 如何映射到新三档待定。
* **补充约束（同日）**：生物若本来就有自己的移动/走位逻辑，绝不替换它，只替换攻击行为；三档走位只给没有
  自己走位逻辑的本体枪手用。攻击 Goal 不设 MOVE/LOOK flag、不调用 navigation/moveControl、不直接改朝向，
  原 Target Goal 和走位继续由生物自己管；用实体类型标签或附属注册接口显式区分，不靠猜 Goal 列表。
* 具体目标是 **Goety 的使徒 / 灾厄教父**：
  - 使徒的 `ApostleBowGoal` 把 MOVE/LOOK 走位与弓蓄力攻击绑在同一个 Goal，`HaveBow()` 不认枪；拿枪后该 Goal
    不运行，必须改它的攻击分支而不是加新的 GunAttackGoal。
  - 灾厄教父的 `MinisterRangedGoal` 也自己占 MOVE/LOOK，`performRangedAttack` 按 `hasStaff()` 发 MagicBolt /
    IllBomb，不看枪；只能在原有远程 Goal 内把「主手持枪时」改成枪攻击，保留其距离控制、施法与警戒行为。
  - 灾厄教父法杖破碎后会自然拾取地面武器（`HuntingIllagerEntity` 开启 `setCanPickUpLoot(true)`；`hasStaff`
    时主手会被清空/丢出）。因此用「法杖破碎 → 捡到枪」作为天然进枪路径，只改 `MinisterRangedGoal` 的攻击分支，
    并阻止 `GunnerMobSpawner.onLivingEquipmentChange` 额外挂通用 `GunAttackGoal`。
  - 二者不在默认 `#scguns:gunner` 名单，也不会自然持枪。灾厄教父用法杖破碎后的拾枪入口，使徒的获得方式待定。
* **校正（同日）**：现有 Goety 仆从兼容不是“保留原 Goety goal”的范例。`ServantGunAttackGoal` 自己
  `setFlags(MOVE,LOOK)`，并在 `tickBowMovement` / `tickCrossbowMovement` / `tickBackawayMovement` 里重写了
  接近、侧移和后撤（模仿 Goety 原 goal 的参数/节奏）；它没有删除原 goal，只是原 goal 在持枪时不可用。
  所以它是一套自己写的替换 AI，不是纯攻击层。

**本轮只写文档，没有改代码、没有构建安装。**

---

# 100. COG 小兵潜在卡服记录（2026-12-21，未确认）

玩家 Spark 截图（scguns 1.1.5+1.2.3）：Server thread 2.48%，其中 **CogMinionEntity.tick 0.69%**
（约 server thread 的 28%）。主要子树是 `Monster.aiStep` 0.58% → `LivingEntity.aiStep` 0.55% →
`LivingEntity.travel` 0.36% → `handleRelativeFrictionAndCalculateMovement` 0.32% → `Entity.move` 0.29%。
同图：`ProjectileEntity.tick` 0.41%、`BatGlowberryGoal.canUse` 0.36%、`MobGunFire.fire` 0.20%、
`SulfurheadEntity.tick` 0.15%、`TraumaUnitEntity.tick` 0.12%。

已核对 `CogMinionEntity.tick`：服务端只有攻击倒计时/一次命中（动画只在客户端），无自定义 travel、无
每 tick 范围搜索；截图主要是原版移动物理成本。暂判断更像是 **Cog 小兵数量多** 而非单个 tick 有热点。
可能来源：`cog_minion_biome_modifier` 对 `#c:is_general` 权重 34、每组 1；`treated_brass_raid` 的
henchman（权重5）；结构里的 cog_minion spawner。尚未统计数量，未改代码、未复现。

附带：`BatGlowberryGoal.canUse` 0.36% 单独热点，每 20 次随机检查会做 17³ `findNearbyGlowBerry`
方块搜索，蝙蝠多时也值得关注。详细记录见 `docs/known-issues.md` 对应条目。

---

# 101. 撤销结构 / 命令生成生物的枪手豁免（2026-12-21）

> 玩家：当前不会替换结构内的原有生物武器，但 Goety 结构里的灾厄村民全是原版武器，打起来太简单；
> 已经有不替换 mod 武器的机制了，建议去掉结构豁免。

* 删除 `GunnerMobSpawner.onSpecialSpawn` 开头针对 `MobSpawnType.STRUCTURE` / `COMMAND` 的 early return
  （原条件 `!GunMobValues.armStructureSpawns`）。
* 删除 `Config.GunnerMobs.armStructureSpawns` 配置项、`GunMobValues.armStructureSpawns` 字段与对应 init 赋值。
* 保留 `REINFORCEMENT` 的 early return（僵尸增援仍然不会变成枪手），也保留
  `replaceVanillaWeapons`（默认只替换原版命名空间武器）、`replaceExistingWeapons=false`
  （默认不替换其他模组武器）、`replaceExistingArmor=false` 与守卫村民的既有逻辑。
* 效果：结构/命令生成的 `#scguns:gunner` 生物（包括 Goety 结构的掠夺者/卫道士）重新参与枪手判定；
  它们手里的原版弩/斧会被换枪，其他 mod 的武器不会被替换。
* 已同步：`docs/known-issues.md` 的「持枪生物换装会覆盖原本武器」现状、`docs/proposals.md` §5.1 旧说明、
  1.2.3 中英文更新日志（新增一条「结构或命令生成的生物重新参与枪手判定…」）。
* `gradlew build` 通过；新 jar 为 19,627,854 B，SHA-256
  `71833F7A8F1669A1AD17B40E8A70C6DC49609D9BF540D35425256FBB0B6FA5DD`；备份
  `scguns-1.2.3.jar.bak-20261221-2315`。已确认 class 里无 `armStructureSpawns`、GunnerMobSpawner 无
  STRUCTURE 分支。未做实机结构刷怪测试。

---

# 102. 原生枪手 AI 重做（2026-12-21）

> 玩家：可以开始修改枪手ai了，这次影响会很大。按 `docs/gunner-ai-redesign.md` 的方向落实原生枪手
> 的弩姿态、三档走位和新 burst 循环；Goety 使徒/灾厄教父的专属「只换攻击」仍未做。

* **动画**：新增 `client/util/MobGunAnimation`，所有原有 mob 枪姿态 mixin
  （Humanoid/AbstractZombie/Illager）以及 Hornlin 两个模型改为调用原版
  `AnimationUtils.animateCrossbowHold/Charge`，按 `getMainArm()` 处理左撇子。新增
  `MixinPiglinModel` + mixins.json 注册（PiglinModel 在 super 后会重写手臂，必须尾插）。
  `GunAttackGoal` 换弹开始 `startUsingItem(MAIN_HAND)`，结束/停止 stop，并用 use 状态驱动
  CROSSBOW_CHARGE；枪 useDuration 比 reloadTimer 短时 reload tick 内自动续上。Goety 命名空间仍跳过通用姿态。
* **三档**：新增 `GunnerArchetype`，按类型而非旧 AIType 决定走位：
  - LOW（Zombie 系，ZombifiedPiglin 除外）：接近到 min(枪 idealRange, 10 格) 后停住射击，不侧移不后撤；
  - HIGH（AbstractSkeleton）：原版 RangedBowAttackGoal 的距离/侧移；
  - NORMAL（猪灵/僵尸猪灵及默认）：5 格内 `moveControl.strafe(-0.75,0)` 后撤，大于 idealRange 才接近。
  `GunAttackGoal` 现在 `setFlags(MOVE, LOOK)`，删除旧 TACTICAL 掩体/随机侧移分支；旧 AIType 还用于
  准确率与 COWARD 恐慌。
* **自动挂载保护**：`GunnerMobSpawner.reassessWeaponGoal` 在 Guard 分支后只对
  `#scguns:gunner` 类型添加通用 `GunAttackGoal`；其他 PathfinderMob 拿到枪也不会被强行替换 AI。
  SC2 自己怪物/Raid boss 的显式 `new GunAttackGoal` 仍照旧。Goety 专有走位仍不在本轮。
* **burst**：去掉旧 burstAmount/burstTimer/ResetTimer/IntervalTimer。新状态机继续用旧字段名
  `remainingBursts` + `attackTime`（当前轮余弹 / 距下一发冷却），以兼容 SCExtra 4.1.0.2 的
  `GunAttackGoalAccessor` 与继承类。每轮大小 `GunBurstPolicy.nextBurstSize`，每发延迟
  `MobGunFire.fireInterval`，最后一发结束后额外加 `pauseAfterBurst * mobBurstDelayMultiplier`；
  冷却完条件满足自动下一轮，reload/stop 重置。旧的 `mobFireRateMultiplier` 现在也由
  MobGunFire.fireInterval 实际读取。
* **测试**：`gradlew compileJava` 和 `gradlew build` 成功。专用服务器 RCON 测试（world/run 已从
  `build/gunner-ai-test-backup` 恢复）：`scguns:basker` 僵尸从 12 格接近静止村民到约 9.4 格后停住，
  约 1.8 s 首次开火，记录到 8、6、5…… 发的连续轮次，轮间约 0.70–0.75 s，12 s 后仍继续；
  测试期间无新异常。未实测骷髅/猪灵走位（缺玩家目标），也未做实机客户端弩姿态/左撇子目视验收。
* **SCExtra 启动崩溃修复（23:39 玩家日志）**：最初装的 8D55 构建删除了 `GunAttackGoal` 的
  `attackTime` / `remainingBursts` 字段。SCExtra 4.1.0.2 的 `GunAttackGoalAccessor` 按字段名
  读取 `remainingBursts`、`attackTime`、`aimingStabilityTimer`、`isReloading`，启动时 Mixin
  InvalidAccessorException → 整个 mod state broken（随后 VanillaBackport 的 config tick 异常只是
  次生崩溃）。已在同一个新状态机上恢复这两个字段名；`AnimatedGunAttackGoal`/`ScrapGuardAttackGoal`
  直接引用 `attackTime`，`GunnerEntity` 读 `aimingStabilityTimer`，现已全部满足。
* **PiglinModel Mixin 二次启动崩溃修复（23:46 玩家日志）**：`MixinPiglinModel` 对
  `PiglinModel` 用 `@Shadow rightArm`，但这些字段声明在父类 `HumanoidModel`，Mixin 不查找继承字段
  → `InvalidMixinException @Shadow field rightArm was not located`。已把该 mixin 类改成
  `extends HumanoidModel<Mob>` 直接使用继承字段（与 MixinAbstractZombieModel 同做法）。
* **实机启动验证**：修完后用 PCL 的 `LatestLaunch.bat` 启动实际模组包，窗口到主菜单并进入单人新世界
  (`新的世界`)；最新 `latest.log` 无 FATAL / Mixin apply 失败 / scguns 异常（其他模组另有 Options
  亮度越界警告，与本模组无关）。
* **产物**：`build/libs/scguns-1.2.3.jar`，19,628,360 B，SHA-256
  `4A194013402929CF4CE4B2F8AB18C884B2FB15FB562626FB5CF715BDA710A4AC`；
  已装入 mods（已替换掉崩溃版 CBC；`scguns-1.2.3.jar.bak-20261221-2351` 是 CBC 备份）。
  详细设计状态已同步 `docs/gunner-ai-redesign.md` 和 1.2.3 中英文更新日志。未提交 GitHub。

---

# 103. 枪手换弹中继续走位/瞄准 + 原生枪手点射收紧（2026-12-22）

> 玩家：换弹期间没有后撤和走位行为，而且不会朝向玩家；普通枪械连发次数建议改为固定 2 到 3 次，
> 然后间隔再加 10 tick。

* `GunAttackGoal.tick` 调整顺序：`updateMovement` 和 `lookAt(target, 30, 30)` 在 `handleReload`
  之前执行。只要 canSeeTarget 就每 tick lookAt（不再只限 inRange）；handleReload 删掉开头/每 tick 的
  `navigation.stop()`，也不再在开始换弹时清空 `strafingTime`。HIGH 换弹继续骷髅侧移，NORMAL 换弹
  继续 5 格后撤/超距接近，LOW 仍照其三档规则。换弹结束后 aimingStabilityTimer 归零，重新瞄准。
* 原生 `GunAttackGoal` 改用 `GunBurstPolicy` 的可配置重载：普通（非 BURST）枪
  `nextBurstSize(gun, random, 2, 3)`，每轮 2–3 发；最后一发正常 fireInterval 之后加
  `pauseAfterBurst(gun, random, 20, 30)`（再乘现有 mobBurstDelayMultiplier），即比之前 10–20
  多 10 tick。BURST 枪保留自身 burstAmount/burstCooldown，但额外停顿也走 20–30。
  改的是原生枪手；`GunBurstPolicy` 默认常量仍是 3–8/10–20，Guard Villagers 未动；女仆仍走自己的
  `gun_burst_min_shots/...` 配置（默认 3–8 / 4–8 tick）。若玩家也要统一再改。
* 服务端 RCON 复核：basker 僵尸（target 静止村民 500 HP/抗性 IV）改成 2–3 发轮次后，血量事件约每
  1.0 s 重新一轮（之前约 0.70–0.75 s），12 s 后还在继续，无异常（日志
  `build-logs/gunner-ai-reload-move-probe.txt`）。
* 换弹走位实测：`scguns:basker` 骷髅 AmmoCount=1（reloadTimer=30 tick≈1.5 s），约 0.72 s 第一次命中后，
  1.5 s 换弹窗口内 x 2.64→3.80→3.68→3.38→3.12 持续变化；1.24 s 把铁傀儡目标从 +X 瞬移到 +Z，
  yRot 270°→328°→379°→约 0–9°，说明换弹期间仍侧移并转向目标
  （日志 `build-logs/gunner-ai-reload-move-skeleton-probe.txt`）。测试后 run 已从
  `build/gunner-ai-test2-backup` 恢复；没有测试猪灵后撤目标（未构造）。
* `gradlew compileJava` / `gradlew build` 均通过。最终 jar 19,628,464 B，SHA-256
  `9581A7547DC22951AAA00E37A5612DA41A123EB186E84E6078F6CC1CDAF9DC5A`；已装 mods，备份
  `scguns-1.2.3.jar.bak-20261222-0004`（上一版 4A19）。已同步 `gunner-ai-redesign.md`、
  1.2.3 中英文更新日志。未提交 GitHub。

---

# 104. 枪手 AI 游玩反馈修正（2026-12-22，桌面测试结果 6 条）

> 玩家给了 `SCGUN新ai测试结果.txt`：逐发装填空窗太小、普通 AI 换弹后撤、僵尸不朝向、
> 旧逃跑仍在、SCExtra RRC 失 AI、低伤盾牌无音效/不掉耐久。部分由上一轮改过，以下为核实后修正。

* **逐发装填是 MANUAL，不是 SINGLE_ITEM**（玩家纠错：`SINGLE_ITEM` 是激光/喷火那种一个换弹物品
  就灌满弹匣的枪）：上一版把 +30 加在 SINGLE_ITEM 上，且 mob 的 MANUAL 换弹只等一次
  reloadTimer 就把 AmmoCount 写满，导致“只算一次上弹时间”。已改正：
  `GunAttackGoal.handleReload` 对 MANUAL 每轮只加 `reloadAmount`（至少1）发，每轮重新等
  `reloadTimer`，并保持 `isReloading` 直到满弹（tick 条件为 `isReloading || ammo<=0`，
  中间 ammo>0 也不能提前恢复射击）；MANUAL 每装入一发但弹匣未满时 `playMagInSound()` 播一次
  `ModSounds.MAG_IN`。最后一发装满不播 MAG_IN，原 `finishReload` 的 ITEM_PISTOL_COCK 上膛音
  保持不变；MAG_FED/SINGLE_ITEM 不改、不播 MAG_IN。玩家随后要求删除 30 tick 完成延迟：
  现满弹立即 finishReload（cock 音、stopUsing、清 aim），只剩原 MIN_AIM_TIME 10 tick 瞄准。
  SINGLE_ITEM 与 MAG_FED 恢复单次换满、没有额外30。玩家换弹时间不变。
* **普通档后撤**：`BACK_AWAY_SPEED=0.375`（原 0.75 的一半）；`isReloading` 时
  updatePiglinMovement 只按 > idealRange 决定接近/站定，绝不 strafe 后撤。HIGH 骷髅换弹中
  继续侧移；LOW 仍按原规则。上一轮“换弹中继续走位”对 NORMAL 的回撤行为被本修正否定。
* **回头朝向**：原来只调 `Mob.lookAt(target,30,30)` 只改 body 的 yRot/xRot，yHeadRot 在
  LookControl.tick 里会回落，所以僵尸只在 `MobGunFire.rotateToFace` 那一 tick 短暂转头。
  现在每 tick 同时 `getLookControl().setLookAt(target,30,30)` 和 `lookAt(...)`（只要目标可见）。
* **删除旧逃跑**：整段 `isPanicked/panickTimer` 分支（COWARD 低血/受击、BLINDED/DEAFENED、
  `DefaultRandomPos` + speedModifier*1.5 随机跑到远处）已删除；`AIType` 现在只用于准确率。
  `isPanicked/panickTimer` 两个旧 protected 字段仅留作 ABI，不读不写。`shoot` 里 BLINDED 50%
  不开枪保留。
* **SCExtra RRC 失 AI**：上一轮把 `reassessWeaponGoal` 自身按 `#scguns:gunner` 拒了，但
  SCExtra 的 GunnerEntity.finalizeSpawn 是唯一显式调用者（RRC 的 ScrapGuard/Gargoyle 自己加
  AnimatedGunAttackGoal；CopperKnight/Oppressor/Scout/Tallman 等依赖它）；拒绝后它们全部无枪 AI。
  现在 `reassessWeaponGoal` 恢复无门槛；只在自动回调（LivingEquipmentChange、tick<2、
  EntityJoinLevel）用 `hasGunnerAiOptIn` 限定：GUNNER 类型 / guard / 带 `GunAttackAssigned`。
  显式调用 reassess 会写 GunAttackAssigned，join 时先记 wasAssigned 再清旧标记后重评，保证
  模块加载后的模组枪手也能续上。无标记的普通 PathfinderMob 拿枪仍不被自动强挂。
* **低伤盾牌**：`ProjectileEntity.ProjectileHelper.handleShieldHit` 的 `projectileDamage < 3`
  早退现在先 `shield.hurtAndBreak(1, living, slot)` + SHIELD_BLOCK 音效，盾碎则 stopUsingItem；
  不追加 0.5 反伤、不掷盾牌击落概率。该低伤反馈移到非玩家 `gunsBreakMobShields` gate 之前，
  所以玩家盾牌和 mob 盾牌都会响且掉 1 耐久；真正 ≥3 的 12 耐久/0.5 反伤/disable
  仍走原来的玩家或开启 gunsBreakMobShields 的路径。
* 实测：`gradlew compileJava` / `gradlew build` 成功；最终 jar 19,628,722 B，SHA-256
  `E4BE17FBF0E0572F7329CC6AFD63B98C71D316DECC4346904F985C7CC96C8960`。服务端 RCON 测试
  （bruiser=MANUAL，reloadTimer=10, maxAmmo=4, reloadAmount=1；骷髅 AmmoCount=1→铁傀儡）：
  ammo 1→0 @0.512 s，随后 @1.126=1、@1.638=2、@2.201=3、@2.764=4（每轮10 tick），
  该次探针时还带 30 tick 完成延迟，第一发 @4.807 s；其后按玩家反馈删除该延迟，现满弹立即
  finishReload，仅 MIN_AIM_TIME 10 tick 瞄准；日志
  `build-logs/gunner-ai-manual-reload-probe3.txt`。上一版 basker/SINGLE_ITEM 的
  `gunner-ai-feedback2-*` 时间不能代表逐发装填（已废弃）。已用 PCL LatestLaunch.bat 实启到主菜单，
  latest.log 无 FATAL/Mixin/scguns 异常（实际启动是在 064D 上做的，最终 3C3E 只把低伤盾牌反馈
  的 gate 顺序前移）；未用真实玩家操作验证 yHeadRot 可视、低伤盾牌 1 耐久、
  NORMAL 后撤半速或 SCExtra RRC 实战（代码/静态核对）。测试后 run 从 gunner-ai-test2-backup 恢复。
* 已安装至 mods；上一版 7193 备份 `scguns-1.2.3.jar.bak-20261222-1431`（更早的 F3CA 备份为
  `scguns-1.2.3.jar.bak-20261222-1429`）。已同步
  `gunner-ai-redesign.md` 与 1.2.3 中英文日志。未提交 GitHub。

## 104.1 13:57「数据包损坏」/ pack.mcmeta invalid LOC header

同一份 `latest.log` 只有一次 `Setting user` (13:23)，13:57 的 `Failed to read pack.mcmeta ...
ZipException: invalid LOC header` 来自**那次已经运行的会话**；13:26 最终 jar 3C3E 是在该会话仍
运行时覆盖安装的，旧 JVM 的 ZipFS 索引与新 jar 布局对不上。jar 本身未损坏：`zipfile.testzip()`
返回 None、`pack.mcmeta` 可读、SHA-256 与 build/libs 一致。完全关闭游戏（结束 java 进程）后重新
启动即可，无需删除存档或数据包。以后换 jar 必须先完全退出该客户端。


---

# 105. 枪手 AI 回滚 + opt-in 分流（2026-12-22 15:00，玩家反馈后）

> 玩家：新的 agent 直接替换原有枪手 AI，导致 SCG-extra 的 RRC 生物动画缺失（后撤播放行走动画、
> 不会持枪），SCgun 本体的持枪生物丢失 AI 且只会近战。玩家想法：**保留原来的 AI，新 AI 只替换指定好的生物。**

* **根因**：12-21/22 的全局 `GunAttackGoal` 重写把所有原有枪手 AI（SCguns 本体 mobs、Raid、SCextra RRC
  的 `AnimatedGunAttackGoal`/`ScrapGuardAttackGoal` 子类）一起替换；新状态机语义与原
  `GunAttackGoal` 不同（aimingStabilityTimer/attackTime/burst）；并且 12-22 自动回调 opt-in
  (`hasGunnerAiOptIn`) 导致 Raid / 重载后的 SCguns 持枪生物不再重新挂回 goal（只近战）。
* **修复（当前工作树）**：
  * `src/main/java/top/ribs/scguns/entity/ai/GunAttackGoal.java`：**git checkout HEAD 回滚为原版 AI**。
  * 新 AI 独立为 `src/main/java/top/ribs/scguns/entity/ai/ArchetypeGunAttackGoal.java`（复制自 12-22
    三档实现，不继承旧 `GunAttackGoal`；`GunnerArchetype` 保留）。
  * 新白名单实体标签：`ModTags.Entities.NEW_GUNNER_AI` → `data/scguns/tags/entity_type/new_gunner_ai.json`。
    默认仅原版三家族：zombie/zombie_villager/husk/drowned、skeleton/stray/wither_skeleton、
    piglin/piglin_brute/zombified_piglin。**不包含** vindicator/pillager、scguns 本体、RRC、其他 mod 枪手。
  * `GunnerMobSpawner`：删除 `hasGunnerAiOptIn` 与自动回调门槛，恢复所有持枪 PathfinderMob 在
    join/equipment/tick<2 调用 `reassessWeaponGoal`（旧行为，修复 Raid/重载丢 AI）；
    `reassessWeaponGoal` / `equipProgressionGun` 改走 `createGunnerGoal`：白名单 tag → 新
    `ArchetypeGunAttackGoal`，否则 → 原版 `GunAttackGoal`；`hasGunAttackGoal` 同时识别新旧 goal。
  * 未动：动画 helper/mixin、GunBurstPolicy、MANUAL 装填、GunnerArchetype、Maid/Goety 兼容；
    `RaidManager` / SCguns 本体怪 registerGoals 的显式 `new GunAttackGoal` 现在都是原版 AI。
  * 文档：`docs/gunner-ai-redesign.md` 增 §6；`CHANGELOG-1.2.3.md` 条目已改。
* **构建/验证**：`gradlew build` 成功；jar 19,637,228 B，SHA-256
  `A714F1D145A3096AF27AD344C3B6A2F89C626E667C59EC1D8627E42C500B8186`（前16 `A714F1D145A3096A`）。
  已覆盖客户端 mods / `E:\Server\mods` / `E:\mod\dist`。15:02 用 PCL LatestLaunch 启动并进入世界
  （Java PID 2332），无 FATAL / InvalidMixin / InvalidAccessor / scguns 异常。
  **未做真实 RRC/SCguns 战斗目视回归**，待用户测试。
* 如何指定新 AI 生物：数据包增删 `scguns:new_gunner_ai` 标签（默认见上）。不要恢复全局替换。


---

# 106. 枪手 AI 实验放弃 / 回滚至 AI 改动前（2026-12-22 15:16）

> 玩家：“AI 不生效，枪械类敌人实现比较困难，备份并撤销至未变动状态。”

* **决定**：放弃整个原生枪手 AI 重做（#101 结构豁免移除之后的 #102–#105 AI 改动全部不保留），
  回到 AI 改动前的备份构建。`#101`（移除结构/命令生成生物枪手豁免）也随 A593 回退掉；
  当前 A593 的 `GunnerMobSpawner` 仍带 `armStructureSpawns=true` 旧行为。
* **备份**：`E:\modackups\gunner-ai-abandoned-20261222-1515\`
  - `scguns-1.2.3-A714F1D1-gunner-ai-split.jar`（A714F1D145A3096A，19,637,228 B，最后的 split AI 构建）
  - `scguns_goety_compat-1.1.0-345C4437.jar`（当前 Goety）
  - `source-diff-vs-HEAD.patch`（当前工作树全部已跟踪改动，297 KB）
  - `untracked-files.zip`（30 个未跟踪文件，112 KB，含 ArchetypeGunAttackGoal/GunnerArchetype/MobGunAnimation/GunBurstPolicy/MixinPiglinModel/gunner-ai-redesign.md/datapacks/tools）
  - `git-status.txt`、`HANDOFF-before-revert.md`、`MODPACK-NOTES-before-revert.md`、`README.txt`
  - `restored-pre-ai-scguns-1.2.3-A59332F0.jar`（恢复用的 AI 前 jar）
* **已恢复的运行时**（client mods / `E:\Server\mods` / `E:\mod\dist` / `build\libs\scguns-1.2.3.jar` 四处一致）：
  - `scguns-1.2.3.jar` **19,628,195 B**，SHA-256 前16 **`A59332F0ADFB4F91`**（完整 SHA-256 `A59332F0ADFB4F9123ED4D0CD6DB2EEDA4ABD6F6293D34570FBA24B0A17B8153`；源文件 `D:\MCJAVA\.minecraft\versions\1.21.1-NeoForge_21.1.265\scguns-1.2.3.jar.bak-20261221-2315`，mtime 12-20 19:19）。
  - 内容验证：无 `ArchetypeGunAttackGoal` / `GunnerArchetype`；`GunAttackGoal` 含 `burstIntervalTimer`/`panickTimer`
    原版 AI；内嵌 `maid_compat 1.3.0` (`fbe7940c3ab90d0c`)；`GunnerMobSpawner` 仍含 `armStructureSpawns`。
  - Goety compat 保持 `345C44378DBDF05A`（12-20 19:48，未改动）；maid 保持 A593 的 1.3.0。
* **启动验证**：PCL `LatestLaunch.bat`，Java PID 18864（15:17 启动），加载资源/主菜单阶段无
  `FATAL`/`InvalidMixin`/`NoSuchMethod`/scguns/Goety 错误；仅 Veil(anvilcraft) shader、Realms 等其他模组
  既有报错。未做游戏内测试。
* **重要：源码工作树仍是 A714 实验版！** 没有找到 AI 前的完整源码快照（只有 jar 备份）；当前 `src/` 仍含
  原版 GunAttackGoal + ArchetypeGunAttackGoal + new_gunner_ai tag + 新动画/MobGunAnimation 等 A714 源码。
  `build/libs` 已被手动放回 A593。**先不要直接 `gradlew build`**，否则会重建 A714 实验 jar（等决定是否 git reset /
  恢复源码）。要恢复 A714 实验：把备份的 A714 jar 复制回 mods/build/libs；源码用 `source-diff-vs-HEAD.patch` +
  `untracked-files.zip` 在 HEAD 上恢复。若要源码回到 git HEAD（真正未改动提交状态）会丢失 12-20 后所有未提交改动，
  需玩家确认。
* 相关：`docs/gunner-ai-redesign.md` 顶部已加“已放弃/回滚”警示；`E:\mod\HANDOFF.md` 顶部已更新；备份 README
  见备份目录 `README.txt`。


### 附：GitHub 远端核对（2026-12-22 15:30）
- `git ls-remote origin` 实测：远端 `refs/heads/main` / tag `v1.2.2` = **fb5f05da6834d8ee23cb2cb84de3d08ce243d5fa**（2026-12-16 18:06，“Fix 1.2.2: use projectile's own damage for shield 3-point threshold”）。
- 本地 `HEAD` = **ffb5a22fe10849b23f38535cbe808c9e1f32344b**（2026-12-19 11:26，1.2.3 的最后提交），比 GitHub 多 **16 个未推送 commit**（1.2.3 的 Fancy Tab、Viventrum、GeckoLib、macerator 等修复）。
- 12-20 之后的所有工作（包括 A593 的 1.2.3 后续改动、maid 1.3.0、Goety 之外改动、AI 实验）都**未提交**；GitHub 上既没有 A593 对应源码，也没有 AI 实验代码。
- 因此 fb5f05d 只能当“更早的 1.2.2 干净基线”参考；若把源码重置到 fb5f05d 会丢失本地 1.2.3 的 16 个 commit 以及 12-20 后全部未提交修正，与当前运行时 A593 不匹配。若要源码回到已提交基线，应选本地 `ffb5a22f`（1.2.3），但仍缺 12-20 的未提交改动（maid 1.3.0 等），需要先确认。
- 远端 16 个本地 commit 从未 push；如需推送/重置需玩家明确指示。


---

# 107. 另一 agent 源码回滚核对 + 部署 27481E9A（2026-12-22 22:07）

- 玩家 22:01：“刚刚我让别的 agent 回滚了源码，可以看一下”。
- 核对：源码在 15:36–15:38 被回滚到 AI 改动前：
  - 已删除 `ArchetypeGunAttackGoal.java`、`GunnerArchetype.java`、`client/util/MobGunAnimation.java`、
    `mixin/client/MixinPiglinModel.java`、`data/scguns/tags/entity_type/new_gunner_ai.json`（以及 `ModTags.NEW_GUNNER_AI`、
    GunnerMobSpawner 的 opt-in/createGunnerGoal/Archetype 引用）；`GunAttackGoal.java` 为原版（`burstIntervalTimer`/
    `panickTimer`，14:59 我们回滚的版本）；`GunnerMobSpawner` 恢复直接 `new GunAttackGoal` + 原 join/equip reassess，
    且 `armStructureSpawns`/结构豁免旧行为也恢复（#101 回退）；动画 mixin/Hornlin 模型/ProjectileEntity/GunBurstPolicy
    也已还原到 AI 前版本。全树搜 `ArchetypeGunAttackGoal|GunnerArchetype|new_gunner_ai|MobGunAnimation|MixinPiglinModel`
    0 命中。
  - 另一 agent 的日志：`build-logs/rollback-source-compile.txt`（BUILD SUCCESSFUL 31s）、
    `build-logs/rollback-source-build.txt`（BUILD SUCCESSFUL 21s）。
  - 回滚源码构建：`build/libs/scguns-1.2.3.jar` **19,628,203 B**，SHA-256 前16 **`27481E9A15B78670`**，15:38:36。
- **与 A59332 的差异核对**（A593 vs 2748）：8660 entries 完全相同，仅 8 个 entry 内容有差：
  `GunnerMobSpawner.class`、`MixinHumanoidModel.class`（javap -c 完全一致，仅调试/行号元数据）、
  `ProjectileEntity$1/$2/$3`、`HeGrenadeRoundEntity$1`、`MicroJetEntity$1`（匿名内部类调试元数据）、
  内嵌 maid jar（90 entries 内容 0 差异，仅重打包时间戳/顺序导致 sha 变；同 1.3.0）；
  `GunAttackGoal.class`/`GunBurstPolicy.class` 字节完全一致。结论：**2748 与 A593 行为等价**，只是由回滚源码重建。
- 我已把 **2748** 部署到 client mods / `E:\Server\mods` / `E:\mod\dist`（`build\libs` 本来就是它）；四处现在统一
  `27481E9A15B78670`。A59332 备份仍在 backup 目录；A714 实验备份未动。
- 启动验证：22:03 首次启动在资源加载阶段被关闭（日志 `Stopping!` → shutdown CME，无 scguns/mixin 错误，属手动/窗口关闭）；
  22:06 重新启动 Java PID 21488，到 22:07 资源/shader 加载阶段无 `FATAL`/`InvalidMixin`/`NoSuchMethod`/scguns/Goety 错误
  （仅 Veil/anvilcraft shader、GeckoLib 其他模型动画、Realms 等既有噪声）。**未做战斗目视测试**。
- 现在源码与 jar 一致，可以正常 `gradlew build`。`docs/gunner-ai-redesign.md` 与 `docs/HANDOFF.md` #102–#106 仍作为
  历史记录保留（其中 AI 设计已废弃）；`docs/changelogs/CHANGELOG-1.2.3*.md` 里 AI 条目是回滚前改的、没随源码一起
  还原（源文件历史），如要发版需按当前无 AI 状态改回（A593/2748 jar 内不含 docs 文本）。


---

# 108. Goety x Sable Compat：爆炸卡顿 + 瞄准坐标 + Blink 传送世界坐标（2026-12-23 19:46）

> 玩家 12-22：“goety 貌似没有对 sable 进行兼容，法术打在物理结构上会非常卡顿”
> 玩家 12-23：“goety 没有正确的对 sable 结构进行坐标转换，传送类法术对准物理结构会直接传送到上千万格以外”

## 新建独立 addon `E:\mod\goety-sable-compat`（mod id `goety_sable_compat`, 1.0.0）
不是 scguns_goety_compat 的一部分；编译依赖 goety-3.2.4.jar（compileOnly），Sable 用反射（无编译依赖）；只有 goety+sable 都加载时 mixin 才应用（GoetySableMixinPlugin）。

### 22:19–22:23 第一版（我）：爆炸暴露计算卡顿
- `ExplosionSeenPercentMixin`（vanilla Explosion.getSeenPercent，覆盖 Looting/FungusExplosion）+ `SpellExplosionSeenPercentMixin`（Goety SpellExplosion.getSeenPercent）：Sable 加载时不再对每个实体做 3D voxel clip 网格（最多 100+ 次 level.clip / 实体；Sable clip 每次线性扫描所有 sublevel 并 raycast），改用 3 条 main-level DDA 采样（中心/下 1/4/上 1/4），0..1 暴露度；不经过 Sable clip。
- `IllBombExplosionMixin`：IllBomb 是 Goety 唯一直接调 vanilla Level.explode 的法术（ExplosionInteraction.NONE）；Sable 的 ExplosionMixin 对每个爆炸 ray step 查所有 sublevel 并可能逐块施加刚体冲量。Sable 加载时改用 Goety `ExplosionUtil.lootExplode(... KEEP, REGULAR)`（LootingExplosion 重写了 explode，不走 Sable 的 per-block hook，且 getSeenPercent 走快速路径）。无 Sable 时原始 explode。
- `FMLCommonSetupEvent` 预加载 Goety 工具类，尽早暴露目标改名/mixin 失败（只对 Sable 加载时）。

### 12-22 23:01–23:15 另一个 agent 加入的 raycast 坐标修复（已并入源码）
- 问题：Sable `@Overwrite BlockGetter.clip` 对 sublevel 命中返回 plot 坐标（~20,480,000）未转回世界；Goety 直接拿 hit location/BlockPos → 瞄准/传送/爆炸到千万格外，并 force-load 那些区块 → 卡死/崩。
- 新 `SableRaycastCompat`（反射 Sable：`ClipContextExtension.sable$setDoNotProject(true)` + `Sable.HELPER.projectOutOfSubLevel(Level, Vec3)`）与 `GoetyClipRedirect.clip`（markNoProject → level.clip → post project）。
- 大量 `@Redirect` 到 Goety 的 `level.clip` 调用点：ISpellRaycastMixin、MobUtilRaycastMixin、BlockFinderRaycastMixin、SpellRaycastMixin（FireBreath/FrostBreath/Illuminate/Blink）、ProjectileRaycastMixin、MiscRaycastMixin 等（见 README 表）。
- 该 agent 23:15 改了 `ProjectileRaycastMixin.PlayerDetectorMixin` 为 `interface`（之前是 class → @Mixin target type mismatch `PlayerDetector is an interface`，导致 23:06/12-23 13:35 启动 FATAL）；但**未重新 build**；客户端 jar 被改名为 `.disabled`。12-23 16:02 的当前会话未加载 addon。

### 12-23 19:40–19:46 本轮修复/补全（我）
1. **重新构建**（源已含 PlayerDetector interface 修复）：BUILD SUCCESSFUL；`PlayerDetectorMixin` 正常混入（debug.log 确认）。
2. **Blink 传送坐标修复**（用户新反馈）：
   - 根因：`BlinkSpell.findTeleportLocation` 首先调 `MobUtil.rayTrace(Entity, double, boolean)` → `Entity.pick` → `level.clip`。其它 agent 的 MobUtil redirect 列表只有 `rayTrace(Entity)` 等 5 个，**漏了 `(Entity,double,boolean)` 重载**；Sable 返回 plot 坐标 → `pos`/`bbImpact` 在 ~20,480,000 → 传送过去。
   - `MobUtilRaycastMixin` 新增 `@Inject RETURN` on `rayTrace(Lnet/minecraft/world/entity/Entity;DZ)Lnet/minecraft/world/phys/BlockHitResult;`：`SableRaycastCompat.projectHit(entity.level(), hit)` 将 pick 命中投影回世界（同时覆盖 IgniteSpell/TunnelSpell）。
   - `SpellRaycastMixin$Blink` 的 3 个 `ServerLevel.clip` redirect 改为 `GoetyClipRedirect.clipWorld`（新 helper：**不** markNoProject，先用 Sable 正常 clip 得到真实结构命中，再 `projectHit` 把 plot 坐标转成世界坐标）。这样 Blink 对准船体时能落在船上（ledge/floor 探测也基于世界坐标 & Sable 结构）。
   - `GoetyClipRedirect.clipWorld` 新方法；其它非传送 clip 仍走 `clip`（markNoProject，绕过 sublevel，避免额外扫描，坐标即世界主层）。
   - 保留 SableFastExplosion 的快速爆炸暴露 & IllBomb 替换；无 Sable 时全部原样。
   - `FMLCommonSetupEvent` warmup 追加加载 `MobUtil`, `BlockFinder`, `PlayerDetector`（验证 mixin 目标）。
3. 构建/部署：`goety_sable_compat-1.0.0.jar` **40,380 B**，SHA-256 `D6A500B98F2A5101434A27E46A092EA0A5DA01B90F0AF213CD1E2D516109BD86`（前16 `D6A500B98F2A5101`）；已装 client mods（移除 `.disabled`）/ E:\Server\mods / E:\mod\dist；README 同步 `E:\mod\dist\goety_sable_compat-1.0.0-README.md`。
4. 启动验证：19:44 启动 PID 2504；debug.log 确认 `ISpellRaycastMixin`、`SpellRaycastMixin$Blink`、`SpellExplosionSeenPercentMixin`、`MobUtilRaycastMixin`、`BlockFinderRaycastMixin`、`ProjectileRaycastMixin$PlayerDetectorMixin`、`ExplosionSeenPercentMixin`、`IllBombExplosionMixin` 等混入；无 FATAL/InvalidMixin/NoSuchMethod/NoClassDefFound；19:45–19:46 到主菜单/资源加载阶段（Java PID 2504）。**未在 Sable 船上实机施法/Blink 回归**，需玩家测试；如果 Blink 仍异常，取 latest.log + 法术名 + spark。
- 源码：`E:\mod\goety-sable-compat`（README 含全部表 & 构建）；注意事项：`projectHit` 只转 location 并重建 BlockPos，未旋转命中方向（对 Blink 无影响；若某法术用方向放置需再改）；`markNoProject` 的普通 raycast 仍不感知 Sable 结构（除 ISpell/Blink/MobUtil.rayTrace(Entity,double,boolean) 外）。


### 12-23 19:48 崩溃修复（玩家贴 latest.log）：GoetyClipRedirect 放错 mixin 包 → IllegalClassLoadError
- 19:48 玩家进世界后触发：`IllegalClassLoadError: top.ribs.goetysablecompat.mixin.GoetyClipRedirect is in a defined mixin package top.ribs.goetysablecompat.mixin.* owned by goety_sable_compat.mixins.json and cannot be referenced directly`（Rendering entity in world / Ticking entity，server+client 双 crash）。
- 根因：另一 agent 把 helper `GoetyClipRedirect` 放在 `mixin` 包；mixin config 拥有整个包，被混入代码直接引用时 Mixin 拒绝类加载。启动时因为未执行到 redirect 不触发，进世界施法/实体 tick 才炸。
- 修复：把 `GoetyClipRedirect.java` 移到根包 `top.ribs.goetysablecompat`（`src/main/java/top/ribs/goetysablecompat/GoetyClipRedirect.java`），5 个引用它的 mixin 文件加 import；mixin 包内只剩真正的 mixin 类 + plugin。重新 build。
- 新 jar：**40,386 B / SHA-256 `F1FEDA3530F1004AF3F3768B39B7D910391896B03924407DDA1D3A26A268DA8B`**（前16 `F1FEDA3530F1004A`），client/server/dist 一致；README 同步。
- 已启动验证（19:49 PID 17136 到主菜单/资源加载；无 FATAL/InvalidMixin/IllegalClassLoadError/NoSuchMethod）；尚未再进世界实测。
- 同份 log 的 `ItemStack is missing item capability` 来自 Goety `CSwapFocusTwoPacket.swapFocus`（SoulUsingItemHandler.get）——Goety 自身的换聚晶包错误，与本 addon 无关，也不是这次崩溃的原因。


### 12-23 20:04 Blink「穿透结构」修复：SummonPosition 把目标挖到主世界地面以下
- 玩家反馈：修完崩溃后，瞬闪聚晶不再传送到千万格外，而是**直接不识别 Sable 结构 / 穿透结构**。
- 根因：BlinkSpell.findTeleportLocation 已能返回投影后的世界坐标（船面），但 `enderTeleportEvent` 随后调用
  `BlockFinder.SummonPosition(player, target)`：该方法在主世界 `level.getBlockState` 里从目标 y 向下找
  `blocksMotion()` 的实心块。Sable 船的方块不在主层，主层一路是空气 → 一直挖到船下方的地面（或世界底），
  然后 `player.teleportTo(groundY)` → 看起来像穿过船掉到下面。
- 修复：新增 `mixin/BlockFinderSummonPositionMixin`（注册进 mixins.json），@Inject HEAD SummonPosition(Level, Entity,
  double,double,double)：当 `SableRaycastCompat.isAboveSableStructure` 为 true（同一段从 y+1.5 到 y-4 的下行 clip：
  主层-only clip vs Sable clip；Sable 命中在更高处/或主层 MISS）时直接返回 `BlockPos.containing(x,y,z)`，保留船面位置；
  普通地面/无 Sable 回调原逻辑。命中时日志：`Goety x Sable Compat: SummonPosition kept on Sable structure at (...)`。
- 文件：`src/main/java/top/ribs/goetysablecompat/SableRaycastCompat.java` 增 `isAboveSableStructure`；
  `src/main/java/top/ribs/goetysablecompat/mixin/BlockFinderSummonPositionMixin.java` 新增；
  `src/main/resources/goety_sable_compat.mixins.json` 增条目。
- 构建：**42,577 B / SHA-256 `D741B772BAE08F06C6359E567E523894F9F16EBEEADC7E7DDC718284AA97773C`**（前16 `D741B772BAE08F06`）；已覆盖 client/server/dist + README。
- 当前游戏 PID 17136 仍加载旧 F1FEDA35，需要完全重启才会用 D741B772；尚未在 Sable 船上再实测。若仍穿透，看 latest.log
  有无 `SummonPosition kept on Sable structure`：若有则目标位置对但还有什么覆盖；若没有则 findTeleportLocation 没拿到船面（继续查）。


### 12-23 20:12 召唤类聚晶「召唤到结构下方世界空间」修复（8A1DD719）
- 玩家反馈：召唤类聚晶直接在物理结构下方的世界空间召唤，而不是玩家所在的 Sable 结构。
- 根因：召唤法术先 `BlockFinder.SummonRadius` → 位置已在船面；随后统一调用 `MobUtil.moveDownToGround(servant)`。
  该函数内部 `MobUtil.rayTrace(entity)`（private，从实体向 minBuildHeight 的 clip）被我们的 MobUtilRaycastMixin redirect 到 `GoetyClipRedirect.clip`（markNoProject，仅主层）→ 穿过船体命中主世界地面 → setPos 到地面 y+1.0625，即船下世界空间。
  另外 SummonRadius 的随机候选只检查主层 noCollision（船上为空），可能选到船体边缘外的位置。
- 修复：
  1. `MobUtilRaycastMixin` 拆成两个 @Redirect：`rayTrace(Entity)` + `rayTraceToAir(Entity,int)` → `GoetyClipRedirect.clipWorld`（Sable 正常命中并投影回世界）；`canPositionBeSeen`/`hasVisualLineOfSight`/`hasLineOfSight` 仍走 `clip`（markNoProject 快路径）。`moveDownToGround` 现在命中船面并 setPos 到世界船面 y。
  2. 新增 `BlockFinderSummonRadiusMixin`：HEAD of `SummonRadius(BlockPos,Entity,Level,int attempts,int radius)`；Sable 加载时用 `SableRaycastCompat.findSummonPosOnStructure` 只选“下方确实有 Sable 结构”的随机候选（保持 Goety 的 attempts/radius、noCollision、containsAnyLiquid、distToCenterSqr 限制；另 caster 原位置兜底），避免选到船外；找不到则 fall through 原逻辑。`SummonPositionMixin` 仍保留（Blink/Overgrowth 用）。
- 构建：**44,506 B / SHA-256 `8A1DD7191CEA98249758210649B0527A079EF90A255EA7E83CDBD907FB75AB07`**（前16 `8A1DD7191CEA9824`）；已替换 client/server/dist + README。
- 20:13 启动 PID 5104：debug 确认 MobUtilRaycastMixin、BlockFinderSummonPositionMixin、BlockFinderSummonRadiusMixin 的 @Inject 都应用；无 FATAL/InvalidMixin/IllegalClassLoadError；到资源加载。尚未在船上实测召唤（等玩家测）。


### 12-23 20:29 仆从过远传送失效 + 地面生成法术（雷暴/撕咬等）落到船下修复（6765A9E4）
- 玩家反馈：仆从过远传送在 Sable 结构上不生效；大多数在地面生成的法术同上（例：雷暴聚晶、撕咬聚晶）。
- 根因：
  1. `Summoned$FollowOwnerGoal.isTeleportFriendlyBlock` 用 `WalkNodeEvaluator.getPathTypeStatic`（仅主层）→ 船上主层是空气，永远非 WALKABLE → 仆从过远不传送。
  2. `IOwned.teleportTowards` / `RaiderServant.teleportTowards` 用 vanilla `LivingEntity.randomTeleport`，内部按主层 getBlockState 向下找地 → 穿船到船下主世界地面。
  3. `WandUtil.spawnFangs`（撕咬聚晶）、`createMasterFang`（Fang Line/Round）、`spawnSpikes` 自己的主层 `isFaceSturdy` 向下循环 → 船上找不到地面 → 不生成（撕咬聚晶无效）。
  4. `MobUtil.moveDownToGround`（雷暴聚晶 trap、FlameStrike、IceBouquet、召唤等）已被改 clipWorld，但雷暴等随机偏移 ±16 的 x/z 大多在船体之外 → 仍命中主世界地面。
- 修复（新增 4 个 mixin + helpers）：
  * `SableRaycastCompat.sableSurfaceY(level,entity,x,z,maxY,minY)`：main-level-only clip 对比 Sable clip+project，返回 Sable 表面 Y（仅主世界地面时返回 null，回退原逻辑）。
  * `isSableTeleportFriendlyBlock`：pos 主层空气、无碰撞、Sable 地面在脚下 1 格内 → true。
  * `SummonedFollowOwnerTeleportMixin`：@Inject HEAD `isTeleportFriendlyBlock(BlockPos)Z`，Sable friendly → true（原逻辑保留）。
  * `LivingEntityRandomTeleportMixin`：@Inject HEAD `LivingEntity.randomTeleport(DDDZ)Z`；仅 `(this instanceof IOwned)` 且 trueOwner 站在 Sable 结构上时，用 `findSableGroundNear(x, owner.y, z, radius 12)` 贴回 Sable 表面，检查 noCollision/liquid 后 teleportTo；否则原版。
  * `WandUtilGroundMixin`：HEAD `spawnFangs(...IIIZI)V`、`createMasterFang(...IIIZI)V`、`spawnSpikes(...SpellStat;)V`；用 sableSurfaceY 找到船面后创建 Fangs / MasterFangs / Spike（replicate spike 的 enchant 逻辑）；否则原逻辑。
  * `MobUtilMoveDownToGroundMixin`：HEAD `MobUtil.moveDownToGround(Entity)`；direct sableSurfaceY 或（owner on structure→radius 16，否则 4）用 `SableRaycastCompat.findSableGroundNear`（反射 getAllIntersecting + SubLevel.boundingBox+BoundingBox3d，把散落 x/z clamp 进结构包围盒再找表面）；成功则 setPos + broadcast + cancel；否则原逻辑。
  * `SableRaycastCompat.findSableGroundNear` + `ensureStructureIndex`：反射 Sable companion `BoundingBox3d` 构造、`ActiveSableCompanion.getAllIntersecting(Level, BoundingBox3dc)`、`SubLevel.boundingBox()` 及 min/max；失败降级 null 并写一次性警告。
  * `FMLCommonSetupEvent` warmup 增 `WandUtil`、`Summoned$FollowOwnerGoal`。
- 构建：**54,272 B / SHA-256 `6765A9E44E61784236C397E13B5CD0C1DA7C8E226D52B3E1D2089F2843355C64`**（前16 `6765A9E44E617842`）；client/server/dist 已替换，README 同步。
- 20:29 启动 PID 21176：debug 确认 LivingEntityRandomTeleportMixin、SummonedFollowOwnerTeleportMixin、WandUtilGroundMixin、MobUtilMoveDownToGroundMixin、BlockFinderSummonRadiusMixin 全混入；无 FATAL/InvalidMixin/IllegalClassLoadError；到资源加载/主菜单。尚未实机测。
- 未覆盖：TeethSpell（牙之聚晶）自身主层向上循环未改；其它不走 moveDownToGround/SummonRadius 的自定义地面循环如果仍失效再按具体法术补。


---

### 2026-12-23 23:04 记录（未改代码）：枪声恐惧反馈可加“流汗”粒子
- CurseForge 评论（附近 mob 被无伤击退）确认是 `GunEffectsHandler` 的枪声恐惧：未消音 20 格内 `Animal`/`fleeing_from_guns`/`fleeingEntities`(村民) 被 `knockback`（0.8/0.4/0.2），无伤害；消音不触发；冷却 250ms、25 个最近。
- 主人建议：给被恐惧影响的 mob 加 **sweat 粒子** 增强反馈，现在看起来有点怪。**仅记录，未改代码**；详见 `docs/proposals.md` 第 6 节。
- 边界：`shouldEntityFlee` 未排除 `isPlayersAlly`（仅仇恨路径排除），Goety/Iron's 动物类召唤物可能被主人枪声击退，候选后续修。


---

# 109. 光束武器爆头与命中反馈修复（2026-12-23 23:24）

> 玩家：扩容/幽灵弹的事先不动；“目前的光束武器的爆头机制和命中反馈缺失了”。

## 根因
1. **爆头判定是死代码**：`BeamWeaponHandler.calculateBeamDamage` 用的是
   `hitResult instanceof ExtendedEntityRayTraceResult && isHeadshot()`，但光束的实际命中类型是
   `BeamHandlerCommon.BeamMiningManager.ExtendedEntityHitResult`（内部类，无 headshot 字段）。
   因此 `headShotDamageMultiplier` 永远不会被光束触发。
2. **命中反馈只发了暴击**：`handleEntityDamage` 只在 `isBeamCritical(...)` 为真时发
   `S2CMessageProjectileHitEntity`（type 2）；普通命中不发，所以没 hitmarker；爆头即使成立也没有
   通知客户端，所以 headshot 音效/hitmarker 都没有。
3. 顺带：暴击在 `calculateBeamDamage` 里滚一次 `getBeamCriticalDamage`，反馈又用 `isBeamCritical`
   独立滚一次；两次结果可能不一致（伤害暴击但反馈普通，或相反）。

## 修法
- `BeamHandlerCommon.BeamMiningManager.ExtendedEntityHitResult` 增加 `headshot` 字段/`isHeadshot()`/
  `setHeadshot()`。
- `BeamHandlerCommon` 新增 `createEntityHitResult(...)`，在两处实体命中创建时调用：
  用 **和弹丸相同的一套爆头判定**：`BoundingBoxManager.getHeadshotBoxes(entity.getType())` 的 head box，
  `move(bodyBox.getCenter().x, bodyBox.minY, bodyBox.getCenter().z)`；player 未蹲时 +0.0625 高度；
  `headBox.clip(rayStart, rayEnd)`，miss 时按 `growBoundingBoxAmount` 水平 expand 再试；
  `headDistance - bodyDistance < 0.5` 才算爆头；命中时返回 head 位置的新 `ExtendedEntityHitResult` + headshot=true。
  受 `enableHeadShots` 与 `(shooter instanceof Player || mobGunHeadshots)` 门控。
- `BeamWeaponHandler.handleEntityDamage`：
  - `headshot = hitResult instanceof ExtendedEntityHitResult e && e.isHeadshot()`；
  - `critical` 只滚一次（`isBeamCritical`），传给 `calculateBeamDamage(..., critical, headshot)`；
    `calculateBeamDamage` 用这个布尔乘 crit，headshot 用 `headShotDamageMultiplier`；
    删除死掉的 `getBeamCriticalDamage` 及 `ExtendedEntityRayTraceResult` import。
  - `damaged` 后**每次都**发 `S2CMessageProjectileHitEntity`，`hitType = critical ? 2 : (headshot ? 1 : 0)`，
    与 `ProjectileEntity` 的 type 约定一致。`ClientPlayHandler.handleProjectileHitEntity` 已有逻辑：
    `playHitMarker(critical || headshot)` + `getHitSound(critical, headshot, player)`；因此普通命中也有
    hitmarker，爆头有爆头音效+crit 样式 hitmarker，暴击/爆头伤害叠乘且与反馈一致。
- 未改：AI 光束 `AIGunEvent.performBeamAttack` 是独立路径，仍无暴击/爆头判定（HANDOFF 89.2 已记录）；
  `BeamMiningManager` 的玻璃穿透/物理/弹药逻辑不变；扩容/幽灵弹数值未动。
- 未做 Sable 帧转换的 beam 爆头特判：弹丸 headshot 有 `PhysicsStructureHelper` 帧逻辑；光束沿用
  `getBeamHitResult` 现有世界坐标 rayTrace，head box 按实体 `getBoundingBox()` 世界框计算。
  若 Sable 结构上的光束爆头仍不触发，需单独把 frame 数学接进来。

## 构建 / 部署
- `scguns-1.2.3.jar`：**19,629,403 B**，SHA-256 `5556E35CE744D96093A14A2D88D5C263C2FE73C35A83EBE963CE765CD12108A3`
  （前16 `5556E35CE744D960`）；`gradlew build --offline` BUILD SUCCESSFUL。
- 已复制 client mods / E:\Server\mods / E:\mod\dist；旧 2748 备份在
  `E:\mod\backups\beam-headshot-20261223\scguns-1.2.3-pre-beam-headshot.jar`。
- 当前客户端 PID 10920 仍在运行旧 jar；**必须完全重启**才能加载新 jar。尚未实机打光束验证
  （需看：普通命中出 hitmarker；爆头出 crit 样式 marker + 爆头音效且伤害 ×1.25；暴击与伤害一致）。


---

# 110. 枪声不随距离衰减（怪物/守卫/女仆/枪手）修复（2026-12-23 23:36）

> 玩家：“枪声音效不会随着距离减小”。

## 根因
- 玩家自己/旁听玩家枪声走 `S2CMessageGunSound` → `ClientPlayHandler.handleMessageGunSound` → `GunShotSound`
  （`Attenuation.NONE` + 手动按 `gunShotMaxDistance=100` 距离平方衰减），本来是有距离衰减的。
- **怪物枪声**走 `entity/ai/MobGunFire.playFireSound`（`MobGunFire.fire` 被 GunAttackGoal / GuardGunAttackGoal /
  女仆等调用）：原来 `float volume = mobGunfireVolume - 0.5F`（默认 8 → 7.5），再
  `level.playSound(..., SoundEvent.createVariableRangeEvent(sound), SoundSource.HOSTILE, 7.5F, pitch)`。
  - 原版 `SoundEngine`：`f1 = max(volume,1) * sound.getAttenuationDistance()`（默认 16）⇒ 衰减距离 **120 格**；
    `channel.setVolume(volume * categoryVolume)`，7.5 的增益直到约 104 格都 >1.0。
  - 所以近处/远处都又响又远，耳朵里就是“不会随距离减小”。这不是枪声 ogg 的问题，也不是玩家枪声 packet 的问题。
- 原版 `mix` 里 `SoundSource.HOSTILE` 在 packet 里被 `ClientPlayHandler` 硬编码成 `PLAYERS`（以前只有玩家走 packet，没暴露）。

## 修法
- `MobGunFire.playFireSound`：不再 `level.playSound(variableRangeEvent, volume 7.5)`；
  改为向 `gunShotMaxDistance` 范围内玩家发送 `S2CMessageGunSound`：
  - volume = `clamp(mobGunfireVolume / 8.0F, 0, 1.25)`（默认 8 → 1.0；仍是响度倍率，不是衰减距离）；
  - category = `SoundSource.HOSTILE`；shooterId = 怪物 id；muzzle=false，reload=false；
  - radius = `GunModifierHelper.getModifiedFireSoundRadius(stack, Config.SERVER.gunShotMaxDistance)`（消音器/配件仍可缩范围）。
- `ClientPlayHandler.handleMessageGunSound`：`SimpleSoundInstance` / `GunShotSound` 的 SoundSource 由硬编码
  `SoundSource.PLAYERS` 改为 `message.getCategory()`；玩家枪仍 PLAYERS，怪物枪保持 HOSTILE（“敌对生物”音量滑块照旧生效）。
- 这样怪物枪声和玩家枪声共用 `GunShotSound` 的距离衰减曲线（0 格 1.0、50 格 0.25、100 格 0，另乘客户端 gunSoundVolume）。
- 未改：玩家自己的开火分支（`Attenuation.NONE` relative 自听，无需距离衰减）；`playerGunfireVolume` 仍未被使用（既有）；
  TurretBlockEntity/EnemyTurretBlockEntity 仍用原版 0.7 音量的固定音效（16 格内线性衰减）；`AIGunEvent` 光束仍无声；
  gun 音效 ogg 资源与 sounds.json 未动。

## 构建 / 部署
- `scguns-1.2.3.jar`：**19,630,156 B**，SHA-256 `BB6ACD44250058A142B6342522D988915181A8FEFC693773FC65D13BA8DB438E`
  （前16 `BB6ACD44250058A1`）；`gradlew build --offline` BUILD SUCCESSFUL。
- 已复制 client mods / E:\Server\mods / E:\mod\dist；上一版光束爆头 jar `5556E35C` 备份在
  `E:\mod\backups\beam-headshot-20261223\scguns-1.2.3-beam-headshot-5556E35C.jar`。
- 客户端还需完全重启；未实机试听（验证：站在不同距离听持枪怪物/守卫/女仆/枪手，近远音量应有明显差别）。


---

# 111. 创造模式搜索中文“枪”出现重复枪械物品：Jecharacters 已知 bug + 配置规避（2026-12-24 00:05）

> 玩家反馈：在创造模式搜索“枪”的相关词条时，搜索页会出现多个重复的枪械物品。

## 定位：不是 scguns 注册/创造标签重复
- `ModCreativeModeTabs`：`SCORCHED_GUNS_TAB` 140 条全唯一（140 个 `ModItems` 常量，逐条 `addItemWithFullAmmo` 一次）；
  `SCORCHED_ITEMS_TAB` 299 条全唯一；两页无交叉；`SCORCHED_BLOCKS_TAB` 只有方块。
- 原版 `CreativeModeTabs.SEARCH` 用 `ItemStackLinkedSet.createTypeAndComponentsSet()` 跨页去重；`FullTextSearchTree`
  的 contents 就是 search tab 的去重集合。`scguns:scorched_guns_tab` 里每把枪只有一份 full-ammo 栈。
- 没有改 scguns 代码 / jar（当前仍是 BB6ACD44）；其他 mod/脚本也没有往创造标签添加 scguns 枪（扫了 scgextra/scgunsww1/goety compat/KubeJS）。

## 根因：通用拼音搜索 (JustEnoughCharacters) 4.5.30 的 search-tree 替换
- 已装：`mods\[通用拼音搜索] jecharacters-1.21.1-neoforge-4.5.30.jar`。
- Jecharacters 的 coremod `targets.json` 的 `suffix` 目标钩了：
  - `net.minecraft.client.searchtree.SearchTree:plainText(Ljava/util/List;Ljava/util/function/Function;)Lnet/minecraft/client/searchtree/SearchTree;`
  - `dev.emi.emi.search.EmiSearch:bake()V`
  - 它把原版 `SuffixArray` 换成 `FakeTree`/`FakeTree2` + PinIn `TreeSearcher`。
- 原版 `SearchTree.plainText` 会把**同一物品的每一行 tooltip** 当作独立 key `add(item, line)`；中文“枪”会同时命中
  一把枪的**名称 + 多条 tooltip/描述**，Jecharacters `FakeTree.put` 每行都 `objects.add(item)`，PinIn 返回每个
  `put` 的下标，**没有去重** ⇒ 同一把枪在搜索结果中出现多份（英文词通常只命中一行，所以看不出问题）。
  这与上游 issue #190 描述一致（中文搜索导致物品出现多次、可堆叠物品变多个独立物品）：
  https://github.com/Towdium/JustEnoughCharacters/issues/190 （open）。
  5.1.0 的 `FakeTree`/`PhonIn TreeSearcher` 仍是 `ArrayList` 逐次 add、`SearcherResults.collect` 不去重 → 仅升级 5.1.0 不是修复。
- `latest.log` 23:48 还出现 EMI 搜索线程 NPE：`PinIn Accelerator.get ... data is null`（经 `FakeArray.search`），
  说明该版本 Jecharacters 的 EMI search hook 在本环境也已损坏。

## 规避（只改客户端配置，不删 mod、不重编 scguns）
- 文件：`D:\MCJAVA\.minecraft\versions\1.21.1-NeoForge_21.1.265\config\jecharacters-extra.json`
- 备份：同目录 `jecharacters-extra.json.bak-20261224-before-search-fix`
- `removals` 加入 3 条 target（Jecharacters `ConfigurableTransformer.init` 会跳过这些 target，`JechClassTransformer` 便不再
  转换对应方法）：
  - `net.minecraft.client.searchtree.SearchTree:plainText(Ljava/util/List;Ljava/util/function/Function;)Lnet/minecraft/client/searchtree/SearchTree;`
  - `net.minecraft.class_1129:plainText(Ljava/util/List;Ljava/util/function/Function;)Lnet/minecraft/class_1129;`（intermediary 对应项）
  - `dev.emi.emi.search.EmiSearch:bake()V`
- 效果：创造模式搜索与 EMI 搜索回到原版 `SuffixArray`，**中文精确词（如“枪”）和英文仍可搜，且原版按物品去重**；
  代价：**创造模式 / EMI 的拼音搜索被关掉**（“qiang”/首字母不再匹配），其他 Jecharacters 钩子不动。
- 需要**完全重启客户端**才生效；服务端没有装 Jecharacters。
- 未实机验证；验证：重启后创造模式搜“枪”应每个物品只出现一次（不同枪各一次）；搜英文枪名正常。
- 若不想要这个取舍：把 jecharacters jar 整个移除/改名也可彻底避开（失去所有拼音搜索）；或等上游修复 #190。


---

# 112. Goety x Sable Compat：箭矢命中朝向/卡顿 + 原版 TNT 爆炸卡死（2026-12-24 11:30）

---

## 详情

新增两类 vanilla 侧修复（都只在 Sable 加载时生效；`GoetySableMixinPlugin` 仍要求 Goety+Sable 同时存在）：

### 1. 箭矢/TNT 等投射物命中 Sable：世界坐标 + 世界朝向
- 根因在 Sable 2.0.6 自身：`BlockGetterMixin.clip` 返回 sub-level plot-local 命中点（约 x/z=20,480,000）和 local 面朝向；
  vanilla `AbstractArrow.tick` 直接 `level.clip`，随后 Sable 自己的 `AbstractArrowMixin` 把箭移到 plot 本地坐标、
  用 local 位移算朝向；结构移动/箭卡住时出现方向不对 + 反复 tick 卡顿（上游 #1650 / #792 / #635；2.0.7 的 mixin 代码未变）。
  旧版 compat 没处理 vanilla 箭；`LightProjectileMixin` 之前走 `markNoProject`，Goety 光箭反而穿过了 Sable。
- 新 `VanillaProjectileRaycastMixin`：
  - `AbstractArrow.tick` 的 `level.clip` 与 `ProjectileUtil.getHitResult` 的 `level.clip` 都改走
    `GoetyClipRedirect.clipWorld`（Sable 真实命中 → 投影回世界）。
  - `SableRaycastCompat.projectHit` 现在同时把命中面的 local normal 用 `getContaining(...)+logicalPose().transformNormal(Vec3)`
    转成世界朝向（`Direction.getNearest`）；`BlockHitResult` 的 location/direction/blockPos 都是世界空间。
  - 世界命中后，Sable `AbstractArrowMixin` 里的 `getContaining(level, blockHitResult.getLocation())` 返回 null，走它自己的
    fallback：箭留在世界坐标，命中位置/朝向正确；不再有 plot 本地箭的卡顿循环。
  - `ProjectileRaycastMixin$LightProjectileMixin` 从 `clip` 改为 `clipWorld`（Goety LightProjectile 也能命中结构并投影）。
  - 覆盖：AbstractArrow 系（箭、药箭、光灵箭、三叉戟、Goety 的各类 Arrow 子类；`LightProjectile` 用自身 tick 的 hook）、
    以及 ProjectileUtil 系（雪球/蛋/末影珍珠/药水/火球等）。
- 代价：箭命中后留在世界位置，**不再跟随移动中的 Sable 结构**，也不再给结构施加 Sable 的箭矢冲量
  （Sable 自带的 local-arrow 分支被跳过）；换取正确朝向且不再卡顿。

### 2. 原版 TNT 爆炸绕过 Sable 的逐空气方块 sub-level 扫描
- 根因在 Sable `mixin.explosion.ExplosionMixin`：注入 vanilla `Explosion.explode`，对爆炸范围内**每个空气方块**
  调 `Sable.HELPER.getAllIntersecting(level, BoundingBox3d(blockpos))`、遍历 sub-level，并把
  `blockpos/blockstate/fluidstate` 改成局部坐标状态；TNT 在结构旁爆炸时产生海量查询，还会摸到 plot 存储。
  旧 compat 的 `ExplosionSeenPercentMixin` 只替换了 `getSeenPercent` 的 100 射线网格，没绕过 `explode` 循环；
  `IllBombExplosionMixin` 也只覆盖了 Goety IllBomb。
- 新 `SableTntExplosion` + `VanillaTntExplosionMixin`：重定向 `PrimedTnt.explode` 对 9 参 `Level.explode` 的调用。
  当 Sable 加载且 `damageCalculator == null` 时，先用 `projectOutOfSubLevel` 把爆心投影到世界（即使 TNT 存储在 sub-level plot 中，也按船的世界位置爆炸）：
  - 用 `TntExplosion extends Explosion`（复制 vanilla 1.21.1 `explode()` 全文并去掉 Sable 注入；默认 `ExplosionDamageCalculator`、`getDefaultDamageSource`，所以 TNT 仍会伤害点燃者/宠物）；
  - BlockInteraction 按 vanilla `RULE_TNT_EXPLOSION_DROP_DECAY` 选 `DESTROY_WITH_DECAY`/`DESTROY`；
  - `explode()` → `finalizeExplosion(false)`（服务端破坏/掉落）→ 给 64 格内玩家发原版 `ClientboundExplodePacket`
    （用 TntExplosion 自己的 toBlow/hitPlayers/particle/sound getter，保留 TNT 大爆炸粒子、音效和击退）。
  - 完全绕过 `Explosion.explode`，因此不会触发 Sable 的逐空气方块查询。TNT 在主世界仍正常破坏/伤害/击退/掉落。
- 代价/边界：所有非 USED_PORTAL 的原版 TNT 都不再对 Sable 结构施加冲量或破坏结构方块：TNT 在船上也按船的世界位置爆炸（不破坏船体，但不会卡死）；仅带 `USED_PORTAL` damage calculator 的 TNT 保留 Sable 原路径。`MinecartTNT` 及其他爆炸源（苦力怕、床、水晶等）仍走 Sable 原 `ExplosionMixin`。

### 构建 / 部署（2026-12-24 11:30）
- `goety_sable_compat-1.0.0.jar`：**64,683 B**，SHA-256
  `23D4172A350CA98DA5A69459C5F503994BC16466104684D6398B2D461BF89486`（前16 `23D4172A350CA98D`）。
- 已复制 client mods / `E:\Server\mods` / `E:\mod\dist`；旧 6765A9E4 备份在
  `E:\mod\backups\goety-sable-20261224\goety_sable_compat-1.0.0-pre-arrow-tnt-6765A9E4.jar`。
- 未实机重启验证（mixin target 已对照 1.21.1 编译字节码核对）；需完全重启客户端+服务端（单人重启一次即可）。
- 验证：① 朝 Sable 船不同角度射箭/三叉戟/雪球：命中位置与朝向正确，不出现拖影/轨迹循环/卡顿；移动船时箭留在世界。
  ② 地面靠近 Sable 结构引爆 TNT：主世界正常破坏，不卡死/不加载远 plot 结构；TNT 在船上仍走原路径。


---

# 113. CACB（Create-Aeronautics: Compatibility + Bug fixes / fucksable 1.8.0）评估（2026-12-24 11:40）

> 玩家发来 https://modrinth.com/mod/cacb 问是否能修；并且已把 `fuck-sable-1.8.0.jar` 放进客户端 mods（11:36）。

## 是什么 / 现状
- Modrinth `cacb`，mod id **`fucksable`**，标题 Create-Aeronautics: Compatibility + Bug fixes，MIT，Sable 必选，客户端 optional / 服务端 required，最新 release **1.8.0（2026-11-02）**，203,063 B，SHA-256
  `7104AD0D3823B02EA047C7043103987476DCBE3230CE323BF2C68D11781BC13D`。1.8.0 changelog 明确适配 **Sable 2.0.6**（本包正是 2.0.6）。
- 玩家已放客户端 `mods\fuck-sable-1.8.0.jar`；它不在 `E:\Server\mods`。我已把同一个 jar 复制到 `E:\Server\mods` 与 `E:\mod\dist`（server required）。当前客户端 PID 20632 是 11:33 启动的，早于 11:36 安装，所以**还没加载 CACB**，需重启。
- 当前客户端 11:33 启动的日志里没有 goety_sable_compat 23D4172A 的 mixin 错误（新箭头/TNT mixin 已过启动期）。

## 它不能替代我们刚做的箭头/TNT修复
- 检查了 `fucksable-1.8.0.jar` 的 `fucksable.mixins.json` 与 66 个 class：**没有** `AbstractArrow`、`ProjectileUtil`、`PrimedTnt`、`Explosion` 的 mixin；没有箭头/投射物方向修复，也没有绕过 Sable `ExplosionMixin` 的逐空气方块 `getAllIntersecting` 循环。因此：
  - 箭矢方向/卡顿 → 仍靠 `goety_sable_compat` 23D4172A 的 `VanillaProjectileRaycastMixin` + 世界坐标/朝向投影；
  - 原版 TNT 逐方块扫描卡死 → 仍靠 23D4172A 的 `VanillaTntExplosionMixin` + `SableTntExplosion`。
- 唯一相关的是 **`clip-ray-length-guard`**（默认开）：HEAD 注入 `BlockGetter.clip`，长度 >1024 格的射线直接返回 miss，防的是“Sable 只投影了 sub-level 内的一端 → 射线长到几百万格，在 BlockGetter.traverseBlocks 卡死”。它是对其他 mod 长射线的兜底，不是方向修复；与我们 `clipWorld`（世界→世界短射线）不冲突。
- 两者 mixin 目标不重叠：CACB 的 43 个 common + 3 client mixin 不碰 Explosion / SpellExplosion / IllBomb / Goety 类 / PrimedTnt / ProjectileUtil / AbstractArrow；CACB 注入 `BlockGetter.clip` 但 goety-sable-compat 不 mixin BlockGetter。CACB 配置 `priority: 1500`（Sable BlockGetterMixin 1100）按作者设计应与 Sable 2.0.6 共存。

## 它确实值得装：主要修复项（默认开启的）
- `async-save`（子结构保存改异步 IO，避免存档卡服务器）、`panic-guard`（Rust 原生 panic 前保护，防 JVM 被杀）、`write-flush`（写头前刷盘防存档损坏）、`corrupted-cleanup`（清理损坏 holding chunk 指针）、`plot-holder-guard`（plot chunk holder 不存在时跳过 block update 防崩）、`sublevel-entity-guard`（异常 AABB 导致 SubLevelInclusiveLevelEntityGetter 无限循环卡服）、`clip-ray-length-guard`（>1024 格射线直接 miss）、`block-destroy-coordinate-guard`（整数极限坐标的 setBlock/destroyBlock 导致大量区块加载/卡死）、`entity-lookup-remove-guard`、`player-position-guard`、`light-engine-bounds-guard`、`physics-ticket-guard`、`sublevel-load-log-spam-fix`、`udp-invalid-packet-guard`、`frogport-extract-limit`、`copycats-lift-compat`（包内有 Copycats）、`carryon-compat`（包内有 Carry On）等。可减轻其他 Sable 卡死/崩溃/存档损坏问题。
- 可选联动：Carry On、Copycats 已装会启用；Aeronautics/Simulated（包内是 create-aeronautics-bundled 的 createpropulsion/Simulated 2.1）按 CACB 的 requiredMods 自动判断（日志里没看到 `simulated` 这个 modid，若 id 不匹配其 Simulated 专属修复可能自动 disabled；以 `/fucksable` 列表为准）；scalablelux/vista/effortless/CTT 本包没装，相关修复自动跳过。

## 注意事项 / 代价
- **`sublevel-volume-limit` 默认开**：`SubLevelAssemblyHelper.assembleBlocks` HEAD 数方块，超过 **8192 格（约 16×16×32）** 就返回 null，拒绝组装（只影响新组装，不是装载）。如果大飞船组装失败，执行 `/fucksable sublevel-volume-limit off` 或改 `config/fucksable/config.json`。
- `world-height-override` 默认关（实验性，别开）；`aeronautics-slime-bearfix` 默认关（依赖 bug 的玩法）。
- CACB 1.8.0 适配 Sable 2.0.6；**不要把 Sable 升 2.0.7**（2.0.7 也没修箭头/爆炸，而且 CACB 适配目标会变）。
- 客户端当前未重启，`config/fucksable/config.json` 还没生成；重启后用 `/fucksable` 查看各项实际启用状态（缺 mod 的自动 disabled）。


---

# 114. 撤销箭矢/投射物世界坐标更改（保留原版 TNT 修复）（2026-12-24 11:42）

> 玩家：“撤销更改，现在箭矢会浮空在世界里”。

- 23D4172A 把 `AbstractArrow.tick` / `ProjectileUtil.getHitResult` 的 `level.clip` 改成 `clipWorld`，并把 `projectHit` 的方向投影到世界。效果是命中点/朝向正确，但箭**留在世界位置**（不跟随结构、不落地），玩家实测浮空，不可接受。
- 已撤销箭矢/投射物相关更改：
  - 删除 `mixin/VanillaProjectileRaycastMixin.java`，`goety_sable_compat.mixins.json` 移除两条嵌套 mixin；
  - `ProjectileRaycastMixin$LightProjectileMixin` 从 `clipWorld` 改回 `GoetyClipRedirect.clip`（markNoProject 主层 clip）；
  - `SableRaycastCompat.projectHit` 移除命中面方向投影（`getContaining`/`logicalPose`/`directionAvailable` 字段及 `projectDirection`），恢复原 `new BlockHitResult(vec, hit.getDirection(), ...)`；
  - 保留 `SableRaycastCompat.projectPosition(Level, Vec3)` 供 TNT 投影爆心。
- **保留** `VanillaTntExplosionMixin` + `SableTntExplosion`（原版 TNT 绕过 Sable `ExplosionMixin`；此前无负面反馈）；**保留** CACB `fuck-sable-1.8.0.jar`（client/server/dist）。
- 结果：箭矢恢复 Sable 原行为（重新贴合结构，不浮空；Sable #1650/#792 的方向/卡顿可能复现）。要同时修复需另做“保留 Sable local-arrow 贴合、正确转换朝向/速度”的方案，不能用世界命中。
- 最终 jar：`goety_sable_compat-1.0.0.jar` **61,651 B**，SHA-256
  `083BC4208E1443665B6C5922967CD76D0FB7AC971B54B7A8FA3C069542E01716`（前16 `083BC4208E144366`）；
  已换 client / server / dist；上一版 23D4172A 备份 `E:\mod\backups\goety-sable-20261224\goety_sable_compat-1.0.0-arrow-tnt-23D4172A.jar`。当前无 Minecraft 进程；下次启动生效，未实机验证（应不再浮空）。


---

# 115. goety_sable_compat 回滚到 6765A9E4（撤销 TNT 与箭矢全部更改）（2026-12-24 11:45）

---

## 详情

玩家：“TNT修复也撤销，我怀疑是服务端的特有bug”。

- 已把 `goety_sable_compat` **完全回滚到 2026-12-23 20:29 的 6765A9E4 版本**（`goety_sable_compat-1.0.0.jar` 54,272 B，SHA-256
  `6765A9E44E61784236C397E13B5CD0C1DA7C8E226D52B3E1D2089F2843355C64`，前16 `6765A9E44E617842`）：
  - 删除 `VanillaTntExplosionMixin`、`SableTntExplosion`、`VanillaProjectileRaycastMixin`；
  - `goety_sable_compat.mixins.json` 移除 `VanillaTntExplosionMixin` 与两条 projectile mixin；
  - `ProjectileRaycastMixin$LightProjectileMixin` 恢复 `clip`；`SableRaycastCompat` 移除 `projectPosition` 及之前的 `projectDirection`/`getContaining`/`logicalPose` 字段；
  - 源码 48 个 class 内容与 6765A9E4 备份逐项一致（只有 mixins.json 缩进不同）；直接部署 6765A9E4 原 jar。
- **保留**：CACB `fuck-sable-1.8.0.jar`（client / `E:\Server\mods` / `E:\mod\dist`），因为它不是这次回滚对象；它服务端 required，并可能对“服务端特有”的 Sable 卡死/实体查询等问题有帮助。若要连 CACB 也移除，请告知。
- 当前无运行中的 Minecraft。下次启动加载 6765A9E4（无箭头/TNT 自定义钩子）+ CACB（若保留）。
- 现在箭矢与 TNT 都恢复 `goety_sable_compat` 旧行为：箭矢贴合 Sable 结构（Sable 原生方向/卡顿可能复现）；TNT 走 Sable 原生 `ExplosionMixin`。
- 备份：083BC420 在 `goety_sable_compat-1.0.0-arrow-only-reverted-083BC420.jar`，23D4172A 在 `goety_sable_compat-1.0.0-arrow-tnt-23D4172A.jar`，都在 `E:\mod\backups\goety-sable-20261224\`。
- 若“服务端特有 TNT 卡死”仍复现：先确认 `E:\Server\mods\fuck-sable-1.8.0.jar` 已生效（`/fucksable`；`clip-ray-length-guard` 等），再抓服务端 `latest.log`/spark（卡死前后）；需要看是否 dedicated server 上某个 mod 触发的 `getAllIntersecting`/长射线，而不是 integrated server 走同一路径。未实机验证。


---

# 116. Ambush 敌人载具清理残留 / Xaero 小地图“残留物理结构”（2026-12-24 14:00）

> 玩家：“我怀疑 ambush 的敌人载具超时清理机制不太正常，疑似有残留，xaero 小地图上能看到残留的物理结构但无法 tp 出来”。

## 关键发现：服务端 Ambush 1.1.10，客户端 1.2.0
- 客户端 `mods/ambush-1.2.0.jar`：4,050,548 B，SHA-256 `0E076D1A6087133CDD060F2C855E9766F951B11BF01EAAE83EC320DB667480D7`。
- **`E:\Server\mods` 还是 `ambush-1.1.10.jar`**（3,838,024 B，`A391A2D447E58230...`）——服务端清理逻辑是旧版，客户端版本高没用。
- Ambush 1.2.0（2026-12-22）changelog 明确：
  - **Fixed `/ambush clear` leaving AMBUSH ships behind in unloaded chunks.**
  - **Fixed errors associated with removing stored ships.**
  - Improved compatibility with Sable 2.0.7（我们仍是 2.0.6，兼容）。
- 反编译对比确认 1.2.0 新增 `StoredShipSweep` + `sweepOrphanedSubLevels`：
  - 周期性孤儿扫描已加载的 AMBUSH-stamped sublevel：`ambush_action_id` 存在但 journal 里无记录 → `removeFragmentSubLevel` 移除（captured 船受保护：`encounterOwner` 遇 `ambush_captured` 返回 null）；
  - `drainRequestedOrphanSweep`（在 `/ambush clear` 清完记录后）用 grace=0 调 `StoredShipSweep`，扫描 Sable 磁盘/holding 存储里带 `ambush_action_id` 但 journal 没记录的已存储子结构，恢复进容器后清掉。1.1.10 没有这套 stored 清理，所以 `/ambush clear` 会留下**未加载区块里的船**。
- 已把 `E:\Server\mods\ambush-1.1.10.jar` 备份到 `E:\mod\backups\ambush-20261224\ambush-1.1.10.jar`，并替换成客户端同款 **1.2.0**（`E:\Server\mods\ambush-1.2.0.jar`，另放 `E:\mod\dist\ambush-1.2.0.jar`）。服务端需重启，现有 1.1.10 留下的 stored 残留需在 1.2.0 下跑一次 **`/ambush clear`** 触发 orphan/stored sweep（该命令清所有活动遭遇，OP 执行；captured 船不参加 orphan sweep）。
- 依赖核对：server 有 create 6.0.10、createbigcannons 5.11.7、create-aeronautics-bundled 1.3.3（aeronautics/simulated 1.3.x）、sable 2.0.6；无 Manned Cannons（1.2.0 要求的 Manned Cannons 2.0.2 不适用）；无 goety_ambush_compat 在服务器（仅 dist，不影响）。

## 为什么小地图能看到但 TP 不到
- 客户端 `SableXaeroMaps` 对 **out of tracking range / parked** 的 Sable sublevel 会保留最后一张图并继续画成 **frozen**（日志：`left tracking while parked; holding its map image at ...`、`[worldmap] sub-level ... drawn frozen (out of tracking range)`；很多条）。这只是地图缓存/冻结图，不代表该坐标真有可交互方块；sublevel 被真正移除时它会记录 `no longer in the level; dropping its map image`（13:55-13:56 日志确实有）。
- 所以：小地图上的残影**可能**是 1.1.10 清理留下的已存储/停泊 sublevel（真残留，但未加载，所以 /tp 到图上位置看不到），也可能只是 SableXaeroMaps 的 frozen 缓存。以服务端日志/`/ambush` 为准；更新服务端 + `/ambush clear` 后，重新进世界/重启客户端应让被移除的去重。

## 仍疑似存在的 Ambush 上游问题（未改代码；提醒）
- 反编译 1.2.0 的 `UnattendedShipPolicy` 与 1.1.10 基本一样：`ready()` 用 `ConvoyRuntime.hullBounds(level, entry)`；船体不在加载容器（parked/unloaded）时 `ownedSubLevel` 返回 null → `hullBounds=null` → `nearby(null,...)` 直接返回 true → `unattendedSince=-1`，而且 `SableShipRuntimeAdapter` 的 missing-body 分支在 `UnattendedShipPolicy.ready` 之前就 return；意味着**卸载/停泊状态下的船不会走 unattended 超时 / cleanupAt 超时**。这能解释“超时清理不正常/残留在远处”；1.2.0 主要靠 orphan sweep（已加载）+ `/ambush clear`（stored）补，不是 unattended 自身修好。是否上报 Ambush 作者可选。
- 当前没有对 Ambush 写 mixin/改代码；只升级了服务端 jar。

## 验证建议
1. 上传/保留 `ambush-1.2.0.jar` 到真正运行的服务端，重启；客户端已是 1.2.0。
2. 进服后先 `/ambush clear`（1.2.0），观察服务端日志是否出现 orphan/stored removal 相关告警/调试（`Removed orphaned AMBUSH sub-level` 需 debug 开）/以客户端地图上 frozen 结构是否消失为准；可能需要重新登录刷新 SableXaeroMaps。
3. 若仍有残留且小地图还显示，抓服务端日志（Ambush 的 `Removed orphaned...`、`orphan ship scan`、`ship cleanup`、`sub-level ...`）与 `/ambush admin inspect`；如只是 Xaero 缓存，重启客户端/重新连接后应清。
- 未实机验证（远端/第三方服不在本地运行；`E:\Server` 改完未启动）。


---

# 117. Spark 服务端 profile 分析（2026-12-24 14:00:52，86.3s / 1251 ticks / ~14.6 TPS）（2026-12-24 14:15）

- 文件：`C:\Users\len\Downloads\profile-2026-12-24_14.00.52.sparkprofile`（6,481,949 B，SHA-256 `40BF7820A508CB886AAE163AF740704684D19819CB823676AD490883B8EF2F30`）；存档 `E:\mod\spark-reports\`；报告 `spark-report-2026-12-24_14.00.52.md`；本地分析 `SparkAnalyze4.java`/`SparkAnalyze5.java`、`analyze4-1400.txt`/`analyze5-1400.txt`。
- 平台 SERVER NeoForge 21.1.262；elapsed 86.307s，ticks 1251，busy 85,528ms (99%)，均 68.37ms/tick ≈ **14.6 TPS**；两窗口 59,996+25,532ms。采集在 13:54:48 `/ambush clear` 之后。
- **Ambush 不是这份 profile 的卡顿源**：top-level 归因 684ms (0.8%)；聊天栏 13:54:48 的 `Checking loaded and stored ships` 只存在于 Ambush 1.2.0 → 线上服务器已是 1.2.0（本地 E:\Server 旧 1.1.10 只是旧副本，上一轮已备份并升 1.2.0）。
- **CACB 1.8.0 已在线**：`dev.fucksable` guard 80ms incl/12ms self、safeTicketUpdate 40ms、FixRegistry 52ms；13:45-46 拦截超大 AABB 1.36E7，14:06:31 拦截 1264 格长射线；开销小，别关。
- **最大可操作热点：Goety Prisoner 挖矿视线扫描 8,056ms (9.4%)**：`Prisoner.tick` → `BlockFinder.canSeeBlock` 6,896 → `GoetyClipRedirect.clip` 6,696 → `BlockGetter.clip` 5,968 → `originalClip`/`traverseBlocks` 5,856/5,844 → Sable originalClip lambda 5,136。`prisonerMiningSeeBlocks=true, range=4` → 512 块 × 6 方向 = 3,072 短射线/轮/囚徒；canSeeBlock 限 128 格 → CACB >1024 guard 不介入。**建议服务端 config/goety/goety-mobs.toml 设 `prisonerMiningSeeBlocks=false`（或 range 4→2 / 关 prisonerMining），重启；预计省 6.5–8s/86s ≈ +1.5–2 TPS。** compat 的 markNoProject 412ms/projectHit 316ms/resolve 372ms 是小头；大头是 6s vanilla traverse。
- **第二热点 AnvilCraft**：`FallingSpectralBlockEntity.tick` 3,964ms → EventBus onLand 3,756 → `AnvilEventListener.handleNeoAnvilRecipe` 3,744 → `FishTankRecipes.trigger` 3,052 → `ItemBatchPlan.separate` 2,468；像大量光谱下落方块 + 鱼缸配方。停/减相关装置，或报 AnvilCraft。
- **Villager**：5,516ms tick / customServerAiStep 3,968；Brain startEachNonRunningBehavior 4,116 / tryStart 2,392；POI/hash 查询；减少村民/工作站。`Mob.serverAiStep` 12,508ms，GoalSelector.tick 6,512ms（NearestAttackableTarget 1,372、AvoidEntity 816、Mowzie 780、Goety SummonTarget 356…）。
- **Chunk**：tickChunks 10,120ms：NaturalSpawner.spawnForChunk 4,568、ServerLevel.tickChunk 1,836、Sable anyPlayerCloseEnoughForSpawning 1,528 self（总 1,556）、createState 704；可降 simulation-distance 10→6–8。**Block entities** 7,956ms：SmartBlockEntityTicker 1,908、getBlockState 932、AnvilCraft MagneticChute 504/Chute 408/SimpleChute 328/Heliostats 300、Goety OminousPyre 388/WindBlower 188、Hopper 152 等。
- **Sable** top-level 23.44s (27.4%) 含 Goety originalClip 5.14s；其余 ~18.3s：tickPlotContainer 2.94s、anyPlayer 1.53s、collideRedirect 多节点 4–5s、SubLevelInclusiveLevelEntityGetter、trackSubLevelEntities 0.33等。没看到爆炸/getAllIntersecting/TNT/箭矢热点；GoetyClipRedirect 的 6.7s 全是 Prisoner 短射线。
- 完整报告见 `E:\mod\spark-reports\spark-report-2026-12-24_14.00.52.md`。


---

# 118. Goety 随从堆多了卡顿：优化方案 + AnvilCraft 取舍（2026-12-24 14:40）

> 玩家：“其实我是不想安装铁砧工艺的，因为它的性能表现确实比较差，但服务器玩家想要” / “我发现 goety 的随从堆多了会非常卡顿，有没有什么优化方案 继续”。

## 交付
- `E:\mod\dist\goety-performance-tuning.md`：基于 14:00 profile 的 Goety 配置优化表 + AnvilCraft 取舍建议。
- `E:\mod\dist\goety-performance-patch.py`：改服务端 config/goety 的脚本（备份 *.bak-goetyperf；已在 client 配置副本上测试，36 个键，无实际改线上配置）。
- 没动真实 client/server 配置；由服主在服务端 config 目录执行/手改后重启。

## Goety 结论（profile: goety top-level 16.87s/86.3s = 19.7%）
- **Prisoner 8.06s**（最大单点）：`prisonerMiningSeeBlocks=true, prisonerMiningRange=4` → `(2*4)^3=512` 块 × 6 方向 = 3072 条短射线/轮/囚徒；`BlockFinder.canSeeBlock` 6.90s → `GoetyClipRedirect.clip` 6.70s → `BlockGetter.traverseBlocks` 5.84s。改服务端 goety-mobs.toml：`prisonerMiningSeeBlocks=false`（推荐）/`prisonerMiningRange=2` / `prisonerMining=false`；预计 -6.5~8s/86s。
- **随从区块加载**：goety-mobs.toml 默认 6 个 true：`stayingServantChunkLoad`, `guardingServantChunkLoad`, `followingServantChunkLoad`, `blackBeastChunkLoad`, `illagerServantChunkLoadMark`, `illagerServantChunkLoadRaid` → 全 false（保留 `servantTeleport=true`）；减少常驻区块/区块 tick。
- **Goety 只有 per-type 上限，没有全局总数上限**；默认 zombie/skeleton 32、phantom/vanguard/blackguard/blaze/breeze 16、watchling/blastling/snareling/carrion/flameConstruct/spider 32… 全类型理论总和很大；goety-spells.toml 的推荐 caps 表见 tuning.md（zombie/skeleton 6；16 类→3/2；32 类→4；8 类→2；boundIllager 3；同时可选调大 summonDown）。降低 caps 不会自动移除已有超额仆从；重启生效。Neollager 来自 OminousDecree，不在 caps 表，需单独看生成量。
- 1.21.1 没有现成 Goety 优化 mod：Goety Optimization 仅 Forge 1.20.1（mcmod 33096）；Bons and Furious 1.21.1 端口没有 Goety servant 修复（其 Goety 控制只在 1.20.1 Forge）。
- 若配置后仍不够：建议我做小型服务端 addon（全局 owner 上限 24–32 + 对超额/非战斗随从隔 tick 跳过 GoalSelector 的 AI 节流 + `/goetyperf cull`）；需要 Goety mixin 与实测，先做零代码层。

## AnvilCraft 取舍
- profile 中 anvilcraft 顶层 12.77s（14.9%），但可拆：`FallingSpectralBlockEntity.tick` 3.96s → onLand → `AnvilEventListener.handleNeoAnvilRecipe` 3.74s → `FishTankRecipes.trigger` 3.05s → `ItemBatchPlan.separate` 2.47s（Giant Anvil Shock/动态建筑光谱方块落地 + 鱼缸配方）；另有 AnvilCraft 磁性溜槽/溜槽/SimpleChute/Heliostats 合计约 1.5s、与村民/其他共享负载。不是整个 AnvilCraft 都不可用。
- 建议：不二选一。先拿 Goety 6–8s；让玩家减少/限制 Fish Tank、Giant Anvil 光谱阵列、大量溜槽；再抓新 profile。AnvilCraft 全卸乐观只省 ~10–13s/86s（且玩家不满）。如仍太重，可后续写只针对 FishTankRecipes/FallingSpectralBlockEntity 的节流 mixin（需实测），或和玩家协商限制特定机器。
- 修改后需新 profile 验证（尤其 Goety caps/chunk load 的效果）。


### 2026-12-24 14:50：Goety 随从 AI 机制补充分析（回应“原作者 AI 机制本身卡”）
- profile：Goety frame self 1.31s (1.53%)，但 Prisoner.tick 8.06s（canSeeBlock 6.90s，range 4 = 每囚徒 512 块×6 方向=3072 短射线/轮）；Goety self 小但驱动大量 vanilla AI：Mob.serverAiStep 12.51s、GoalSelector.tick 6.51s（canUse 5.29s：NearestAttackableTarget 1.37、AvoidEntity 0.82、Mowzie 0.78、Goety SummonTarget 0.36）、travel 11.01s、Brain 4.87s（villager 3.97）。
- Goety 给 illager 随从挂了很多 goal：AbstractIllagerServant 的 food/chest/throw/breed/attack-target 等；Prisoner +10 余个（PutLootChest/GetPickChest/TakeFoodChest/Mining/Follow/ReturnGuard/Wander/LookAt）；Neollager 又加 Loom/Avoid/Wander/LookAt。GoalSelector 每 tick 对全部未运行 goal 调 canUse（可能查实体/owner/箱子/视线）→ N 仆从 × 目标数 × 查询。
- 结论：Prisoner 算法 bug + 每随从完整多层 goal/Brain/寻路/碰撞 + 数量放大；Sable entity getter/collision 再放大。配置层先砍数量/扫描；可做 server-side addon：全局 owner cap + 仅对超额随从节流 GoalSelector.canUse（保留 running goal/nav/teleport）+ /goetyperf cull，尚未实现，等新 profile 后再决定。
- tuning.md 已追加第 7 节。


---

# 120. Prisoner 找不到矿石 → 每 tick 重扫的根因与 1.0.1 修复（2026-12-24 15:10）

> 玩家：“具体问题是囚犯一直找不到矿石，然后重复扫描行为，导致循环卡顿”。

## 根因（已从 Goety 3.2.4 源码/字节码确认）
`Prisoner.tick`（`E:\mod\upstream\goety-analysis\ally\...\Prisoner.java`）：
- 635 行：`if (this.blockPosList.isEmpty() || this.updateList > 0)` → 执行 `(2*range)^3` 三重扫描，每块最多 6 个方向 `BlockFinder.canSeeBlock`。
- 找完一块也没有时，722 行只做 `this.noBlockTick = 100; this.mineTimes = 0;`；**第 635 行条件从不检查 noBlockTick**（它只在 PrisonerPutLootChestGoal 的 canUse 里被读，609-611 只是递减）。
- 结果：`blockPosList` 始终空 → **每一 tick 都重新扫描整片 512 块 × 6 方向 = 每囚徒每 tick 最多 3,072 条短射线**；`noBlockTick=100` 形同虚设。
- 另外挖完一次设置 `updateList=5`，之后 5 个 tick 条件都 true → 连续重扫 5 次；`handleGameEvent` 设 updateList=5 也一样。
- 这解释了 14:00 profile 里的 `Prisoner.tick` 8.056 s → `BlockFinder.canSeeBlock` 6.896 s → `GoetyClipRedirect.clip` 6.696 s → traverseBlocks 5.844 s。
- **confirm**：`javap -c` 显示 `tick()` 第一个 `List.isEmpty`（ordinal 0）在字节码 525，紧接着 `getfield updateList` 判断，就是 635 行条件；之前的 `blockPosList.isEmpty` 无其他调用。

## 已实现并部署：goety_sable_compat 1.0.1（PrisonerScanMixin）
- 源码新增 `src/main/java/top/ribs/goetysablecompat/mixin/PrisonerScanMixin.java`；注册到 `goety_sable_compat.mixins.json` 首位。
- 逻辑：`@Redirect` `Prisoner.tick` 的第一个 `List.isEmpty()`：
  - 如果 `noBlockTick > 0` 或距上次扫描 < `40 ticks`（2 秒）：清 `updateList=0` 并返回 false → 跳过扫描；
  - 否则记录本次扫描 tick，按原逻辑返回 empty → 扫描。
  - 效果：无矿时由每 tick 重扫 → 至少间隔 **100 ticks（5 s，沿用原 noBlockTick）**；任何两次完整扫描之间至少 40 ticks；不再有 updateList=5 的五连扫。保留挖矿/视线检查行为（不再需要为性能关 `prisonerMiningSeeBlocks`）。
- 版本：`mod_version 1.0.0 → 1.0.1`；jar **`goety_sable_compat-1.0.1.jar` 55,455 B，SHA-256 `17D7578657575F2A04E60B34381CB575EF21AAC7E934D2502D277068F6501966`**（比 6765 多 1183 B，仅新增此 mixin；其余 mixin 不变）。
- 已部署：`E:\mod\goety-sable-compat\build\libs\goety_sable_compat-1.0.1.jar`、`E:\mod\dist\goety_sable_compat-1.0.1.jar`、客户端 mods（移除 1.0.0 后放 1.0.1）、`E:\Server\mods`（移除 1.0.0 后放 1.0.1）。旧 1.0.0 备份：`E:\mod\backups\goety-sable-20261224\goety_sable_compat-1.0.0-pre-prisonerfix-6765A9E4.jar`（54,272 B / 6765A9E4）；dist 仍保留 1.0.0。
- **未实测运行**：只完成 Gradle 编译 + 构建 + 字节码/注解检查（`BUILD SUCCESSFUL`；jar 内有 PrisonerScanMixin.class 和 1.0.1 mods.toml）；未在真正服务器启动验证；需要服务端/客户端重启（或上传到线上服）后看 `latest.log` 无 mixin 错误；若 mixin 报错，回滚 1.0.0 并改用配置兜底：`prisonerMiningSeeBlocks=false`（或 `prisonerMining=false`）。
- **线上服务器是远程的**：本地/ E:\Server 部署不会自动同步；需要把 `goety_sable_compat-1.0.1.jar` 上传到真正的服务端 mods，并建议客户端也同步到 1.0.1（旧 1.0.0 与新服务端版本最好一致）。
- 备注：当前 client PID 仍在运行未重启；替换磁盘 jar 后下次重启生效。

## 后续验证
1. 服务端重启后，找无矿的 Prisoner 观察：不再每 tick 6.9 s；`noBlockTick` 100 生效（5 s 一扫）；挖完不再五连扫。
2. 再抓 Spark profile 看 Goety 是否降到 ~1–2 s 级别；如果仍高，再做 caps/chunk-load 配置层（见 tuning.md）或全局 cap + AI 节流 addon。
3. 如果不装 1.0.1：`prisonerMining=false` 可完全消掉 8.06 s；`prisonerMiningSeeBlocks=false` 只能去掉射线（仍每 tick 512 次 getBlockState），不能修根因。


---

# 121. 炮塔敌对模块锁定玩家 Goety 随从 — 已修（2026-12-24 16:00）

> 玩家：“scgun移植版的炮塔索敌行为貌似一些问题，敌对模块会锁定玩家的goety随从”。

## 原因（不是移植引入，上游 0.5.5 也如此）
- `TurretBlockEntity.findTarget` 的目标 predicate 只有 `!this.isOwner(entity)`（`isOwner` = UUID 等于炮台主人）以及 hostile module 的 `entity.getType().getCategory() == MobCategory.MONSTER || TURRET_ENEMY_WHITELIST`。
- Goety 的 `Owned`（Summoned / RaiderServant / Prisoner / AbstractIllagerServant 等）虽然实现 `OwnableEntity`，但实体类型仍是 `MobCategory.MONSTER`。因此炮台主人之外的自己随从，以及同队随从，都会被 `HostileTurretTargetingBlock`（或 Universal 模块）当成敌对怪物锁定。
- 上游 0.5.5 的 `TurretBlockEntity` predicate 也是同样逻辑，所以这是继承的上游缺陷，不是移植版新增；但在移植版修复即可，无需 Goety 依赖（用 vanilla `OwnableEntity`）。
- `ShockCoilBlockEntity` 的 HOSTILE 模式此前是 `entity instanceof Monster`，同样会电玩家随从（没有 owner 字段）。

## 已修改（scguns-1.2.3，不升 port_version）
1. `TurretBlockEntity`（auto/basic/shotgun/sniper 全继承）：
   - 新增 `isOwnerOrAlly(LivingEntity)`：沿 `OwnableEntity.getOwner()` 链最多 8 层找到根 owner；若根 UUID == 炮台主人 → 保护；否则若主人在线用 `owner.isAlliedTo(current) || current.isAlliedTo(owner)`，主人离线则用 `ownerName` 查 scoreboard team 与 root 的 team 比较。覆盖 Goety Owned / Summoned / RaiderServant / Prisoner，及 vanilla TamableAnimal / 其他 OwnableEntity 宠物。
   - `findTarget` predicate 末尾加 `!isOwnerOrAlly(entity)`；并加 `!(isHostileTargetingModule && GunAllyHelper.isPlayerOwned(entity))` → **敌对模块不锁定任何玩家拥有的 Goety 随从**（别的玩家的也不打）；Universal 仍只保护主人+同队（其他玩家的随从仍可被 Universal 打）。
   - `isTargetValid()` 加 `!isOwnerOrAlly(target)`，防止目标中途变为己方/同队后继续锁定。
   - 仍然保留原有 `isOwner`、TeamLog/EnemyLog、blacklist、hostile MONSTER/TURRET_ENEMY_WHITELIST 过滤；isOwnerOrAlly 放在最后便宜过滤之后，避免对每个候选实体都走 owner 链。
2. `GunAllyHelper` 新增 `isPlayerOwned(Entity)`：只走 `OwnableEntity` 链（不反射 `getSummoner`，避免热路径抛异常），供 ShockCoil 用。
3. `ShockCoilBlockEntity.getTargetPredicate` HOSTILE 改为 `entity instanceof Monster && !GunAllyHelper.isPlayerOwned(entity)`（ALL 模式仍 all，未改；PLAYER 只打玩家）。默认无模块时是 HOSTILE → 默认电圈也不会电玩家随从。

## 构建 / 部署
- 构建成功：`gradlew build --offline` → `build/libs/scguns-1.2.3.jar` **19,631,126 B，SHA-256 `B87CB29EB3DADD52D109B5F4B2FF09E5CB1FBD37D880E82ED0D130666414DA9A`**。
- 已部署 client mods / `E:\Server\mods` / `E:\mod\dist`（同名替换，port_version 仍 1.2.3）；旧 jar 备份：`E:\mod\backups\turret-ally-20261224\scguns-1.2.3-pre-turret-ally-BB6ACD44.jar`（19,630,156 B / BB6ACD44）。
- 自检：javap 确认 `TurretBlockEntity` 有 `isOwnerOrAlly` 并在 predicate / isTargetValid 调用、`GunAllyHelper.isPlayerOwned` 在 `TurretBlockEntity` 和 `ShockCoilBlockEntity` 有调用；`verify_installed_jar.py` 仍 292/305（旧 jar 同样 292/305，既有基线，非本次回归）。
- **未实机测试**：Gradle 编译 + 字节码检查通过；远程线上服需上传新 `scguns-1.2.3.jar`，客户端也换新（当前运行中客户端需重启）。如果线上服务端未同步，还是旧索敌逻辑。
- 回滚：把 backup 的 BB6ACD44 放回 mods 即可。

## 验证建议
1. 在炮台旁放 `Hostile Turret Targeting Module`，召唤 Goety 随从（zombie/skeleton/Prisoner/illager）；炮台不应再锁定它们；野生僵尸/苦力怕仍应正常锁定。
2. Universal 模块：自己/同队随从不应被锁定；其他玩家随从按原规则（可以再确认是否需要也全部排除）。
3. ShockCoil 默认/HOSTILE 模式：不应电自己 Goety 随从；普通僵尸应正常被电。
4. 若炮台曾锁定过随从，放下新 jar 重启后，已有 target 在下一次 findTarget/isTargetValid 会清掉。


---

# 122. 炮塔索敌兼容 FTB Teams：同队玩家互不锁敌（2026-12-24 16:20）

> 玩家：“建议与FTB团队mod进行兼容，当多个玩家在同一个队伍时不锁敌”。

## 背景
- 上一轮 `TurretBlockEntity.isOwnerOrAlly` 保护了炮台主人和同 **vanilla scoreboard team** 的玩家/随从，但 FTB Teams 的队伍是它自己的 `TeamManager` 数据（PartyTeam），**不会自动反映到原版 scoreboard team**，所以 FTB 同队玩家仍可能被炮塔锁定（尤其是对方玩家本身，及对方 Goety 随从被 Universal/敌对模块锁定）。
- 服务器实际装的是 `[FTB 团队] ftb-teams-neoforge-2101.1.12.jar`（mod id `ftbteams`，依赖 ftb-library 2101.1.41）。

## 已实现（scguns-1.2.3，仍不升 port_version）
- 新增可选 compat 类 `src/main/java/top/ribs/scguns/compat/ftbteams/FTBTeamsCompat.java`：
  - `isLoaded()` = `ModList.get().isLoaded("ftbteams")`；
  - `arePlayersInSameTeam(UUID first, UUID second)`：先判 `FTBTeamsAPI.api().isManagerLoaded()`，然后调用 `FTBTeamsAPI.api().getManager().arePlayersInSameTeam(first, second)`；异常时返回 false（可选兼容绝不能破坏炮塔 tick）。
  - `arePlayersInSameTeam` 比较的是 **effective team**：同一 FTB party 的所有成员共享 PartyTeam id → true；两个不同 solo 玩家各自 PlayerTeam → false；同一玩家 → true。
  - FTB 的“同盟队伍”不算（用户要求同队；只比较 team id）。
- `TurretBlockEntity.isOwnerOrAlly`：在沿 `OwnableEntity.getOwner()` 链解析出根 owner 后：
  ```
  if (current instanceof Player && ModList.get().isLoaded("ftbteams")
          && FTBTeamsCompat.arePlayersInSameTeam(this.ownerUUID, current.getUUID())) return true;
  ```
  随后照旧做 vanilla `isAlliedTo` / scoreboard team 检查。于是：
  - 所有 4 种炮塔（共用 TurretBlockEntity）保护 FTB 同队玩家 + 其 Goety 随从（OwnableEntity 根玩家解析）；
  - Hostile 模块仍然额外排除所有玩家拥有的随从（上一轮）；这次同队玩家本身的 Universal/Player 目标也不再被锁定；
  - ShockCoil 无 owner 概念，HOSTILE 已排除所有 player-owned，本轮无需额外 FTB 处理。
- 可选依赖/懒加载：`ModList.get().isLoaded("ftbteams")` 为 true 才首次加载 `FTBTeamsCompat`（照 GuardVillagersCompat 的类加载隔离写法）；`mods.toml` **没有**硬性 ftbteams 依赖，FTB 不在时炮塔仍可运行（只走 vanilla 同队保护）。
- 构建：把 `ftb-teams-neoforge-2101.1.12.jar` + `ftb-library-neoforge-2101.1.41.jar` 复制到 `libs/` 供 compileOnly（integrationLibs 文件树；不会打进 scguns jar）。源码新增 FTBTeamsCompat.java，`TurretBlockEntity.java` 增加 FTB 检查；`GunAllyHelper` 动的是上一轮 player-owned 检查。

## 新构建 / 部署
- `build/libs/scguns-1.2.3.jar`：**19,632,370 B，SHA-256 `DA31AD2A931FDD3E304B8ED41816733017DBE84B88BF56202FACDDBFCAFB35C8`**。
- 已替换 client mods / `E:\Server\mods` / `E:\mod\dist`。
- 备份：
  - 上一版（无 FTB）`E:\mod\backups\turret-ally-20261224\scguns-1.2.3-turret-ally-v1-B87CB29E.jar`（B87CB29E…）；
  - 最初版 `...\scguns-1.2.3-pre-turret-ally-BB6ACD44.jar`（BB6ACD44…）。
- 构建成功；javap 确认 `FTBTeamsCompat` class 存在、`TurretBlockEntity` 调用 `FTBTeamsCompat.arePlayersInSameTeam`；jar 里无 FTB 类被打包（compileOnly）；未实机验证。远程线上服需上传新 jar，客户端同步并重启。
- 自检注意：FTB 同队保护依赖目标随从能通过 `OwnableEntity.getOwner()` 解析回玩家（在线玩家正常）；若玩家离线导致 Goety `getOwner()` 返回 null，则 FTB team 查不到该 root，可能仍按原规则；TeamLog/EnemyLog 仍可兜底。
- 验证：两个玩家加入同一 FTB 队伍（`/ftbteams party create` 或团队界面），玩家 A 的炮塔 hostile/universal 模块旁放玩家 B 的 Goety 随从/玩家 B 本人；应不锁定。不同 FTB 队伍（或退出队伍）应仍按原规则锁定 B（敌对模块只打玩家拥有的随从全部保护；Universal/Player 模块打 B 本人）。


---

# 123. FTB Teams 同队保护同步到枪械射弹 / 爆炸射弹 / 炮塔弹 / 光束（2026-12-24 16:40）

> 玩家：“枪械射弹和爆炸射弹建议也同步一下”。

## 范围与实现
FTB 同队保护此前只在炮塔**选目标**（`TurretBlockEntity.isOwnerOrAlly`）里；本轮把它加到实际伤害/命中层：

### 公共 helper（`GunAllyHelper`）
- 新增 `rootPlayer(Entity)`：沿 `Projectile.getOwner()` / `OwnableEntity.getOwner()` 最多 8 层解析根玩家（Goety 随从、原版宠物、枪手弹丸均可）。
- 新增 `isFtbTeammate(Entity shooter, Entity target)`：两个**不同**根玩家处于同一 FTB effective team 时 true；`ModList.isLoaded("ftbteams")` + `FTBTeamsCompat.arePlayersInSameTeam`（只算同队，不算 FTB 同盟队伍）。同玩家不算 teammate（自己的宠物/随从走原 `isFriendly` / 原项目规则）。
- 新增 `isFtbTeammate(UUID ownerId, Entity target)`：owner 不在线时用于炮塔弹的 owner UUID。
- `isFriendly(...)` 开头也调用 `isFtbTeammate` → 连锁闪电（`LightningProjectileEntity`）同步支持 FTB 同队。
- 性能：只有 FTB Teams 已加载才调用 FTB API；非 Ownable 的普通实体在 `rootPlayer` 里很快返回 null。

### 枪械射弹 / 光束
- **所有 `ProjectileEntity` 子类**：在 `ProjectileEntity.getHitResult(Entity,Vec3,Vec3)` 开头（server only）加 `if (GunAllyHelper.isFtbTeammate(this.shooter, entity)) return null;`。`getHitResult` 是所有默认/自定义 `findEntityOnPath` / `findEntitiesOnPath` 的公共漏斗（`GuardProjectileHitMixin` 也注明），所以 FTB 同队玩家及其 Goety 随从会被**穿过**：不伤害、不消耗穿透、不阻挡后续弹道。涵盖普通子弹、炮塔弹（自己类另做）、各类特殊弹、Shatter 直击等。
- **光束武器**：`BeamWeaponHandler.handleEntityDamage` 在原有 `canHarmPlayer` 后加 `if (GunAllyHelper.isFtbTeammate(player, hitEntity)) return;`（hitscan 无 projectile，直接按发射玩家判定）。
- **炮塔弹 `TurretProjectileEntity`**（AbstractArrow，不走 ProjectileEntity.getHitResult）：
  - `TurretBlockEntity.fireSingleProjectile/fireCluster` 新增 `assignTurretOwner(projectile)`：设置 `TurretOwnerUUID`；玩家在线时同时 `projectile.setOwner(ServerPlayer)`（之前炮塔弹没有 owner，伤害源 owner=null；现在有正确归属）。
  - `TurretProjectileEntity` 新增 `isTurretAlly(Entity)`（owner 本身 + FTB 同队玩家/其随从；owner 离线用 UUID 判 FTB），override `canHitEntity` 过滤，`onHitEntity` 顶部兜底 discard，`traceShrapnelRay` 的过滤谓词加 `!isTurretAlly`；`TurretOwnerUUID` 写入 NBT。
  - 结果：炮塔弹/破片不会伤到炮台主人和 FTB 同队玩家的随从/本人。

### 爆炸射弹
- `world/ProjectileExplosion.explode()`（基础爆炸类 + `createExplosion`/`createFireExplosion`/`createSoulFireExplosion` 的匿名子类）：实体循环最前 `isFtbTeammate(this.exploder, entity)` → `continue`（不伤害、不击退）；新增 `protected getExploder()` 供子类使用。
- `effect/RocketExplosion.explode()`（火箭 / 投掷物）：同样 `isFtbTeammate(this.getExploder(), entity)` skip；继承的 `ProjectileExplosion` 循环不执行（override）。`ProjectileEntity.createRocketExplosion` → `RocketExplosion`（火箭/地雷/ThrowableGrenade 等）。
- `effect/CustomExplosion`：NONE 分支手动循环最前 skip；KEEP/DESTROY 分支走 vanilla `Explosion.explode()`，通过新增 `teammateAwareCalculator(source)` 覆盖 `shouldDamageEntity`（false）、`getKnockbackMultiplier`（0）、`getEntityDamageAmount`（0）→ 对 FTB 同队零伤害/零击退；其它实体委托原 `EntityBasedExplosionDamageCalculator`。同时 HeGrenade 的 block-only `CustomExplosion` 也不会再伤队友。
- `effect/PlasmaExplosion.finalizeExplosion()` 手动循环加 skip（等离子溅射）。
- 手动爆炸/溅射循环逐类加 `isFtbTeammate` skip：`HeGrenadeRoundEntity.applyExplosionDamage`、`BouncyGrenadeRoundEntity.applyExplosionDamage`、`FireGrenadeRoundEntity.applyFireDamageAndPlacement`（燃烧伤害/点燃）、`BlazeRodProjectileEntity.triggerMiniExplosion`、`PlasmaProjectileEntity.applySplashDamage`、`ShotballProjectileEntity.applySplashKnockback`、`ShatterRoundProjectileEntity.isValidShrapnelTarget`（破片）、`ProjectileEntity.createFireExplosion/createSoulFireExplosion` 的燃烧循环。
- 说明：**毒气弹云**（`GasGrenadeRoundEntity`/`SulfurGasCloudEntity`）没有 shooter 归属字段，本轮未做 FTB 过滤（要做得给 gas cloud 加 owner，范围更大）；其它 mod 的爆炸也不在本轮范围。

## 构建 / 部署
- `build/libs/scguns-1.2.3.jar`：**19,636,018 B，SHA-256 `3DA94B87D9B5D84FB532F0F878F95D702A1B51538AF7AAE66D732AD23329F8F3`**。
- 已替换 client mods / `E:\Server\mods` / `E:\mod\dist`。`port_version` 仍 1.2.3。
- 备份（`backups\turret-ally-20261224\`）：上一版 FTB 炮塔 `scguns-1.2.3-turret-ally-ftb-v2-DA31AD2A.jar`（DA31AD2A）；v1 B87CB29E；原始 BB6ACD44。
- 编译成功；jar 字节码扫描确认 `isFtbTeammate` 出现在 16 个类（含 `ProjectileEntity`、`ProjectileExplosion`、`RocketExplosion`、`CustomExplosion(+$1)`、`PlasmaExplosion`、He/Bouncy/Fire grenade、BlazeRod、PlasmaProjectile、Shotball、Shatter、TurretProjectile、BeamWeaponHandler、GunAllyHelper）；`TurretProjectileEntity` 有 `isTurretAlly`/`canHitEntity`，`CustomExplosion` 有 `teammateAwareCalculator`；未实机验证。远程线上服需上传新 jar，客户端同步并重启。
- 注意：`ProjectileEntity` 的 FTB 穿越在 server-only（客户端仍可能显示旧命中预测，但服务端无伤害）；炮塔弹的 owner 现场在线时指向玩家，旧存档里已飞行的旧弹无 owner/UUID → 只能按旧规则；新弹都有。FTB 同队判定依赖根玩家解析（OwnableEntity.getOwner）；离线 owner 的 Goety 随从可能解析不到，TeamLog 仍可兜底。

## 验证建议
1. 同一 FTB 队伍的 A/B：A 用普通子弹/霰射/光束打 B 及其 Goety 随从 → 应无伤害；A 打野生僵尸 → 正常伤害；B 退出队伍 → 恢复伤害。
2. A 用火箭、HE、燃烧弹、等离子、普通榴弹、Shatter 破片、炮塔弹在 B 及其随从旁边炸 → B/随从无伤害（炮塔弹破片同样）；野生怪仍受伤。
3. 炮塔主人自己站在炮塔前 → 新炮塔弹不应再伤主人；FTB 队友及其随从也不受伤。
4. 连锁闪电、电弧类：同队目标不再被链到（`isFriendly` 已加 FTB）。


---

# 124. scguns 1.2.5 更新日志 / 版本发布 / 部署（2026-12-24 16:20）

> 玩家：“写一下更新日志，这些都属于 1.2.5 的改动”；“部署完成后需要把源码同步至 github”。

- 版本：`port_version 1.2.3 → 1.2.5`；`mod_version 1.5.0+1.2.3 → 1.5.0+1.2.5`；compat_version 仍 1.5.0。
- 新更新日志：`docs/changelogs/CHANGELOG-1.2.5.md`、`CHANGELOG-1.2.5-en.md`，包含本轮炮塔/Goety 随从保护、FTB Teams 同队兼容、射弹/爆炸/炮塔弹/光束同步；`CHANGELOG-1.2.3(.md/-en.md)` 中移除了本轮新增条目（1.2.3 保留原有 1.2.3 内容）。
- `libs/README.md` 增补 `ftb-teams-neoforge-*` / `ftb-library-neoforge-*` 的 compileOnly 说明（测试版本 2101.1.12 / 2101.1.41）；jars 仍受 .gitignore 约束不入库。
- 构建：`gradlew build --offline` 成功；**`build/libs/scguns-1.2.5.jar` 19,636,018 B，SHA-256 `3BB2149666BE46484C6D78F1BDF54BF2323550AC5DD2512B339E247837F32758`**（manifest version 1.5.0+1.2.5）。
- 部署：client mods、`E:\Server\mods`、`E:\mod\dist` 已移除 `scguns-1.2.3.jar`，安装 `scguns-1.2.5.jar`。1.2.3 最终版（3DA94B87）备份：`E:\mod\backups\turret-ally-20261224\scguns-1.2.3-final-turret-ally-ftb-3DA94B87.jar`；更早备份仍保留。
- 源码同步 GitHub：commit/push 到 `origin main`（https://github.com/ELMOSYG/scorched-guns-0.5.5-Unofficial-Port），包含工作区所有当前源码/文档/工具改动、1.2.5 changelog 与版本号；安装日志 `neoforge-*.jar.log` 已加入 .gitignore，不作为源码提交。
- 先前已说明的未实机验证限制仍适用；远程线上服需上传 `scguns-1.2.5.jar`，客户端同步并重启。


---

# 125. 1.2.5 更新日志补漏：光束爆头/反馈、非玩家枪声衰减及其他未列改动（2026-12-24 16:35）

> 玩家：“非玩家生物枪声音效减小和激光武器爆头缺失和反馈修复，建议检查一下还有没有其他的改动没写”。

对 `ffb5a22f..e108630a` 全部源码/handler 差异与 HANDOFF #86–#124 逐项核对，补入 1.2.5 的遗漏条目：
1. **#109 光束武器爆头与命中反馈**：`ExtendedEntityHitResult.headshot` + `createEntityHitResult` 与弹丸同套 head box 判定；`calculateBeamDamage` 使用 headshot 倍率；暴击只掷一次；每次 `damaged` 都发 `S2CMessageProjectileHitEntity`（type 0/1/2，普通命中也有 hitmarker，爆头有爆头音效+crit marker）。非玩家光束爆头受 `mobGunHeadshots`/`enableHeadShots` 控制。AI 光束独立路径仍无爆头/暴击（原 HANDOFF #109 已注）。
2. **#110 非玩家枪声距离衰减**：`MobGunFire.playFireSound` 从 `Level.playSound(volume 7.5, HOSTILE)` 改为 `S2CMessageGunSound`，volume=`mobGunfireVolume/8`（默认 8→1.0x），category=HOSTILE，radius 按消音器/配件修改的 `gunShotMaxDistance`；`ClientPlayHandler` 使用 `message.getCategory()` 与 `gunSoundVolume`，怪物/守卫/女仆/枪手与玩家共用 `GunShotSound` 距离曲线。
3. **Osborne 弹对非玩家禁用**：`MobGunFire.isOsborneRound`（big_bore / ultra_knight_hawk / whizzbanger）在 `MobGunFire.fire`、`GuardGunAttackGoal.canUse`、`GuardVillagersCompat.isGuardGunUser`、`GunnerMobSpawner.assignGun`、`GuardEquipmentMixin` 全部拦住非玩家枪手；玩家路径正常。1.2.3 日志未写。
4. **非玩家光束伤害倍率统一**：`AIGunEvent.getGunDamageMultiplier` — 女仆走 `maidGunDamageMultiplier`（默认 0.75），其它非玩家走 difficulty × `mobGunDamageMultiplier`；修掉警卫/掠夺者光束按玩家全额伤害、高于同枪子弹的问题。1.2.3 日志只写了女仆伤害倍率。
5. **连锁闪电友伤**：`LightningProjectileEntity` 各搜索/跳转循环与 `GunAllyHelper.isFriendly`（射手/同主人宠物与 Goety 随从/同队/Guard Villagers/同类 Monster·Tamable）已加，1.2.3/1.2.5 日志此前均未写。
6. **Goety 人形随从持枪姿势**：`MixinHumanoidModel` 对 `goety:` 命名空间实体直接 return，不再叠加 SCguns 通用持枪摆臂（交给 Goety 兼容模组）；避免手臂重叠。此前日志未写。
7. **Viventrum 指南恢复（#95）**：移除错误的“获取与驯服”页、包裹提示，并恢复 page3 行为顺序“坐下 → 巡逻 → 跟随”；1.2.3 日志未提。
- 已核对：`mobGunHeadshots`/`mobGunCrits`、`maidGunDamageMultiplier`、`gunSoundVolume`、burst 节奏、女仆 1.3.0、结构/命令枪手、GeckoLib 修复、macerator、模型/结构池/音效、撕裂/硫中毒伤害标签等均已在 1.2.3 日志中，无需重复。`bypasses_*` 标签删除/改名属“撕裂/硫中毒受保护与抗性影响”的同项。`GunMobValues` 仅缩进；guard 装备变更为 Osborne 禁配（已纳入第 3 条）。
- 更新 `CHANGELOG-1.2.5.md` / `CHANGELOG-1.2.5-en.md`（追加上述条目，中文 11 条 + 说明，英文对应）；只改文档，jar 不变（`scguns-1.2.5.jar` 仍是 19,636,018 B / `3BB21496…`，client/E:\Server\mods/dist 已部署）。下一步 commit/push 文档到 GitHub。


---

# 126. 炮塔友方检测在服务器"不生效" / 幽灵弹药：客户端也在模拟开火 + owner 解析不足（2026-12-24 18:10）

> 玩家：“在服务器的炮塔友方检测不生效，带有敌对目标模块的炮塔会尝试攻击仆从，但是没有开火音效，也无法造成伤害，弹药会出现幽灵物品”。

## 根因
- `AutoTurretBlock` / `BasicTurretBlock` 的 `getTicker` 无条件返回 `TurretBlockEntity::tick` → **客户端也执行整套 turret tick**（`findTarget`、`updateYaw/Pitch`、`fireWeapon`）。
- 服务器侧 `isOwnerOrAlly` 生效后，对 FTB 同队随从不再开火；但 **客户端无法正确判定友方**：
  - `FTBTeamsCompat.arePlayersInSameTeam` 只读 `FTBTeamsAPI.api().isManagerLoaded()`（服务端 manager；远程客户端没有），未走 `getClientManager()` 的客户端队伍快照；
  - `TurretBlockEntity.isOwnerOrAlly` / `GunAllyHelper.rootPlayer` 依赖 `OwnableEntity.getOwner()`；远程客户端上 Goety `Owned.getTrueOwner()` 用客户端实体 id 查 owner，owner 不在客户端实体追踪范围内时返回 null → 找不到根玩家/队伍；
  - 服务器 `setOwner` 只写字段没有 `setChanged()`，放置瞬间客户端可能未及时拿到 OwnerUUID。
- 结果：**客户端仍锁定仆从 → `fireWeapon` 在客户端执行**：`level.playSound(null, …)` 在 ClientLevel 的语义下不发声（客户端只播本地 player 的声音）；客户端 `findAndConsumeAmmo` 消耗客户端同步的弹药副本（与服务器不一致）并客户端本地生成幽灵弹/幽灵物品。服务器判定友方、不开火 → 无伤害、无开火音效。整体就是客户端预测与服务端不一致。

## 修法（1.2.5 重打包，版本号不变）
1. `TurretBlockEntity.tick`：`fireWeapon` 加 `!this.level.isClientSide` 门控；`fireWeapon` 开头再加客户端 return。客户端仍执行 `findTarget/updateYaw/updatePitch` 仅用于瞄准显示，**不再消耗弹药/生成子弹/本地开火**。开火音效、子弹与伤害只由服务端决定。
2. `GunAllyHelper`：新增 `resolveRootOwnerId(Entity)`：`Projectile.getOwner()` / `OwnableEntity.getOwner()` 链，owner 实体不在时通过 `getOwnerId()`（Goety） / `getOwnerUUID()`（原版可驯服）反射拿到 UUID；`isFtbTeammate` 与 `isPlayerOwned` 均改用 UUID 解析；`isPlayerOwned` 还支持 FTB Teams known-player（在线/离线）识别，修复 owner 不在实体追踪范围/离线时 hostile 模块友方过滤失效。
3. `FTBTeamsCompat`：`arePlayersInSameTeam` 服务端走 `TeamManager`，远程客户端走 `getClientManager()` + `KnownClientPlayer.teamId()` 比较（含 isValid / teamId 非空检查）；新增 `isKnownPlayer(UUID)`（server `getKnownPlayerTeams().containsKey` / client `getKnownPlayer().isPresent`）。
4. `TurretBlockEntity.isOwnerOrAlly`：循环后增加 `resolveRootOwnerId` 对比 ownerUUID / FTB 同队；vanilla team 检查从仅 ServerLevel 扩展到客户端（`level.getPlayerByUUID` + `level.getScoreboard().getPlayersTeam`），根玩家不在时用 ownerId 找实体；客户端/服务端一致。
5. `TurretBlockEntity.setOwner` 末尾 `setChanged()` → `sendBlockUpdated`，保证 OwnerUUID/OwnerName 同步给客户端，客户端瞄准模拟用同一套 owner/队检测。
- 仍未改：毒气云无 shooter 归属；其他 mod 爆炸不在范围；无实机验证。

## 构建 / 部署
- 重打包 `build/libs/scguns-1.2.5.jar`：**19,637,267 B，SHA-256 `75168032D11CD1ABE93D4287C8950455E4AE0BBD36800C7E73003B872E06C47A`**（版本仍 1.5.0+1.2.5；比 3BB21496 多 1,249 B）。
- 已替换 client mods / `E:\Server\mods` / `E:\mod\dist`；旧 1.2.5（3BB21496）备份：`E:\mod\backups\turret-clientfix-20261224\scguns-1.2.5-pre-turret-clientsync-3BB21496.jar`。
- 编译成功；字节码确认 `TurretBlockEntity` 有 isClientSide 门控/resolveRootOwnerId、`FTBTeamsCompat` 有 `isClientManagerLoaded/getClientManager/getKnownPlayerTeams`、`GunAllyHelper` 有 `getOwnerId/getOwnerUUID/getPlayerByUUID`。**未实机验证**；远程服务端必须重新上传本 jar 并重启，客户端也要用新 jar 重启（旧服务端/旧客户端仍会复现）。
- 验证：FTB 同队 A/B，A 炮塔（敌对模块）旁放 B 的 Goety 随从 / 普通僵尸 —— 随从不应被瞄准/开火，僵尸正常被瞄准开火；弹药不减少/不出现幽灵物品；A 用普通攻击/光束/爆炸仍正常。若仍出现，先确认服务端日志/模组列表实际加载的是新 hash 的 1.2.5，而不是旧 3BB21496。


---

# 127. 服务端 Ambush 事件日志：scguns-nbt 空气物品槽解析报错 + Sable 加载票据 Pointer null（2026-12-24 22:30）

## 日志时间线
- 22:26:25 Ambush 命令 `ambush:_pillager_plane_skeleton_gunships_skirmish`，22:26:34–22:29:09 多艘 Sable 船 assembled。
- 22:26:29–22:30:19 Sable 反复 `Pointer is null for Sub-level loading ticket. This shouldn't happen- we won't be able to load the sub-level in on the next world load.`（约 28 次）；22:26:35 Ambush `Microstructure cleanup waiting ... reason=swivel_source ... children=1`。
- 22:26:41–22:29:38 `服务器负载过高` 警告。
- 22:30:19 保存 sub-levels；22:30:29–30 多个 `Worker-Main` 打印约 25 条 `scguns-nbt: Could not decode an item stack (with registry access); treating it as empty: Item must not be minecraft:air`。
- 22:31:56 `lithostitched: No starting jigsaw scgextra:rrc_warship_back found`；spark 统计超时。

## scguns-nbt 空气槽报错（已修；1.2.5 重新打包）
- 根因：`NbtHelper.itemFromTag` 之前以为 `ItemStack.OPTIONAL_CODEC` 会接受显式 `{id:"minecraft:air"}`，其实 `ExtraCodecs.optionalEmptyMap(ItemStack.CODEC)` 只把**缺失/空 map** 变 optional；显式 air id 仍进入严格 `ITEM_NON_AIR_CODEC`，报 `Item must not be minecraft:air`。`itemFromTag` 本身已经以 EMPTY 返回，但每个槽都打 ERROR。
- 触发数据：Sable/Ambush 船模板 / 旧容器数据里显式空气槽（或 count 0）；不是配置清理、也不是 Sable 自身。`itemFromTag` 的调用方包括 GunBench/GunShelf/MineUnit/SupplyScamp/AmmoBox/Gun 等。
- 修法：`NbtHelper.itemFromTag` 解码前调用新增 `isEmptyStackTag(tag)`：`id == "minecraft:air"`、`count <= 0`、或 legacy `Count <= 0`（`count` 缺失时）直接返回 `ItemStack.EMPTY`，不记日志；错误信息仍含 `minecraft:air` 的兜底也静默返回空。真实解码错误继续 `LOGGER.error`。doc 注释同步修正。
- 重打包 `build/libs/scguns-1.2.5.jar`：**19,637,489 B，SHA-256 `13F62FF0CE14105E50FC7820BB180F0928EFC0861A178C3632BBF3FE2967E8A1`**（版本仍 1.5.0+1.2.5；只多 222 B）。
- 旧 75168032 备份：`E:\mod\backups\scguns-nbt-air-20261224\scguns-1.2.5-pre-nbtair-75168032.jar` 与 `scguns-1.2.5hotfix-pre-nbtair-75168032.jar`。
- 已替换：`E:\mod\dist\scguns-1.2.5.jar`、`E:\mod\dist\scguns-1.2.5hotfix.jar`、`E:\Server\mods\scguns-1.2.5.jar`、客户端 `mods\scguns-1.2.5hotfix.jar`。**远程服务端需要上传新 jar 并重启**（当前线上仍是旧 75168032 时仍会报这些 scguns-nbt 错误）。
- 未实机验证；编译成功。运行后 22:30 类型的 scguns-nbt 报错应消失，且旧显式 air 槽仍按空槽处理；真正损坏的 NBT 仍会打印。

## 其它问题（非 scguns；只记录，未改）
- **Sable Pointer null**：来源 `SubLevelTicketsSavedData.save`（Sable 2.0.6）：tickets 保存时 `ServerSubLevel.getLastSerializationPointer()` 为 null，跳过 pointer 字段并报错 → 该 sub-level 下次世界加载时无法加载。由 Ambush 动态组船/清理期间创建票据触发，属于 Sable/Ambush 兼容问题；建议把带时间线的日志反馈给两者。`Microstructure cleanup waiting ... swivel_source ... children=1` 与 Ambush 清理等待一致，可能相关。
- **服务器负载过高**：本次没有新的 Spark profile，无法确认热点；按 18:54–18:55 的客户端 17 次 stall 和 17:04 的 Spark（17.3 s/35 s 在 AnvilCraft `DeflectionRingBlockEntity.findFirstRing`），Ambush 骷髅/炮舰齐射时很可能再次命中同一 deflection-ring DDA 路径。需要服务器端 `/spark` 采样或新 profile 才能确认；若热点不同再单独查。
- `lithostitched: No starting jigsaw scgextra:rrc_warship_back`：`scgextra` 结构池缺少起始模板（内容/版本问题）；`AttributeMap` 的 `forge:entity_gravity` / `forge:step_height_addition` 是旧属性名；均非 scguns。


---

# 128. 光束命中 Sable 物理结构触发 `Aborting entity get for abnormally large AABB`（2026-12-24 22:40，已修 1.2.5 重打包）

## 日志栈
- 22:40:17 Server thread ERROR [Sable]: `Aborting entity get for abnormally large AABB: AABB[1139.847,128.259,-658.514] -> [2.0481033677952867E7,255.916,2.051172675E7]`
- 调用链：`SubLevelInclusiveLevelEntityGetter.get`（AABB.getSize()>100000 时 abort）← `Level.getEntities` ← **scguns `ServerPlayHandler.rayTraceEntities:300`** ← `BeamHandlerCommon$BeamMiningManager.getBeamHitResult:93` ← `BeamWeaponHandler.handleBeamWeapon:65` ← `ServerPlayHandler.handleShoot:103`。
- 典型的 Sable 局部 frame（plot 起点约 20,480,000）与主世界坐标（1139,-658）混用；不是客户端/Sable 故障。

## 根因
- Sable 2.0.6 `BlockGetterMixin.clip` 对 sub-level 的命中返回 `BlockHitResult` 的 location/blockPos 都在 **sub-level 局部 plot 坐标**（~2.048E7），`BeamMiningManager.getBeamHitResult` 却把 `currentPos`（世界坐标）与 `blockHit.getLocation()`（局部坐标）传给 `ServerPlayHandler.rayTraceEntities`；`new AABB(start,end).inflate(1)` 变成 20M 格，Sable 的实体 getter 按设计 abort（size>100000）并打印 ERROR。
- 另外 `rayTraceEntities` 只用世界射线与 `entity.getBoundingBox().clip(start,end)` 比较，而 Sable 实体框在实体自己的 frame；`createEntityHitResult` 的爆头盒同样使用世界射线 + 局部框；即使 AABB 不炸，光束对 Sable 实体也打不中，且返回的局部命中点会导致光束终点/粒子位置错乱。

## 修法（scguns）
1. `BeamHandlerCommon.BeamMiningManager.getBeamHitResult`：每次 `world.clip` 后调用 `projectBlockHitToWorld(world, blockHit)` —— 用 `PhysicsStructureHelper.projectHitToWorld`（Sable `projectOutOfSubLevel`）把命中 location 投影到世界坐标，保留原 blockPos（用于 getBlockState / 采矿，blockPos 在 plot 里仍可访问）；glass 穿透循环的 `currentPos` 也回到世界坐标；最终 `ExtendedBlockHitResult` 的 location 为世界坐标（beam 终点/impact 特效正确）。
2. `ServerPlayHandler.rayTraceEntities`：删除无效的 normalize 行；对每个候选实体取 `PhysicsStructureHelper.frameOf(entity)`，如与世界 beam 起点 frame 不同则 `betweenFrames` 把射线转到目标 frame 再 clip；命中后 `projectHitToWorld` 转回世界坐标用于距离/返回 `EntityHitResult`。`getEntities` 的搜索 AABB 仍用世界坐标（Sable getter 会转进各 sub-level 查实体）。
3. `BeamHandlerCommon.createEntityHitResult`：爆头/身体盒计算按目标 Sable frame 转换 rayStart/rayEnd，local body/head 命中再 project 回世界坐标；main-level 实体过程不变。
- 未改 Sable 代码；未做运行时实机验证。编译 `compileJava` 通过。

## 构建/部署
- 新 `build/libs/scguns-1.2.5.jar`：**19,638,668 B，SHA-256 `27BD24001D9C8A309F1AD6C3DA50F9C1BA40AC49A7EC099A4FB1BD277DEB798C`**（版本仍 1.5.0+1.2.5）。
- 旧 13F62FF0 备份：`E:\mod\backups\scguns-beam-sable-20261224\scguns-1.2.5-pre-beam-sable-13F62FF0.jar`。
- 已替换 `E:\mod\dist\scguns-1.2.5.jar`、`E:\mod\dist\scguns-1.2.5hotfix.jar`、`E:\Server\mods\scguns-1.2.5.jar`、客户端 `mods\scguns-1.2.5hotfix.jar`。**远程服务器需上传新 jar 并重启**。
- 验证点：对着 Sable 船体射光束（非玻璃方块）不再出 `Aborting entity get for abnormally large AABB`；光束的终点/impact 位置在命中点（不是 20M 坐标）；对着 Sable 船上的实体射光束能正常判定命中，爆头 box 与主世界一致。


---

# 129. 光束命中 Sable 结构内坐垫上的 Shulker → 极远区块生成/卡死（2026-12-25 13:47）

## 玩家报告
“从物理结构外命中物理结构内部的坐垫上的敌人会直接开始加载极远处的区块导致游戏崩溃……这个是光束类武器的bug”。
- 13:47:03 `lithostitched`: `Couldn't find template pool reference: minecraft: (Jigsaw block location: 20479367, 16, 20487490)` —— 20,479,367/20,487,490 正是 Sable plot 局部坐标（≈20.48M）。
- 13:47:20 `lithostitched`: `No starting jigsaw scgextra:rrc_warship_back found in start pool scgextra:rrc_warship`；spark 超时。说明主世界 worldgen 正在 Sable plot 坐标处被触发，加载/生成极远区块。

## 根因链
1. Ambush 末地船（`_ender_hoverplatform_ship.json`、`_end_patrol_cannon_ship.json` 等）在 `create:*_seat` 坐垫上生成 `minecraft:shulker` 乘员（`seat: true, crew: true`；Ambush 还把 `minecraft:shulker` 加入 `sable:retain_in_sub_level`，所以它是 plot 局部坐标的居民）。
2. 光束命中该 Shulker：`BeamWeaponHandler.handleEntityDamage` 的 `ModDamageTypes.Sources.projectile(..., directEntity=null, player, player.position())` 没有直接实体（不是 `AbstractArrow`）。原版 `Shulker.hurt` 的封闭免疫只对 `source.getDirectEntity() instanceof AbstractArrow` 生效，于是光束能伤害 Shulker；当血量 <50% 且有 1/4 概率（`Shulker.hurt` 第 447–448 行）就调用 `teleportSomewhere()`。光束高频重复伤害（`invulnerableTime=0`）让其很快触发。
3. `Shulker.teleportSomewhere()` 以 `this.blockPosition()`（Sable plot 局部坐标约 20.48M）为中心，`level.isEmptyBlock/noCollision/findAttachableSurface` 做方块/碰撞查询 → 这些 Level 查询在尚未加载的 plot 区块触发**普通世界生成**；`lithostitched` 在 20.48M 生成 `scgextra:rrc_warship` 等结构 → 级联加载远区块/卡死。
4. Ambush 自带 `SeatedShulkerTeleportMixin`（只在带 `ambush_owned`+`ambush_ship_seated_crew`、仍为 passenger 且 `occupiedSubLevel` 非空时阻止）；对非 Ambush 标签、已脱离座位但仍处于 plot frame 的 Shulker 不覆盖，所以 scguns 侧再加不依赖标签/frame 的守卫。

## 修法
- 新增 `top.ribs.scguns.mixin.common.ShulkerSableTeleportGuardMixin`（注册到 `scguns.mixins.json` mixins）：
  - `@Inject(method="teleportSomewhere", at=HEAD, cancellable=true)`
  - 若 `ScorchedGuns.physicsStructuresLoaded` 且 `PhysicsStructureHelper.frameOf(self) != null` 或 `frameOf(self.getVehicle()) != null` → `cir.setReturnValue(false)`，不执行局部坐标传送搜索。
  - 主世界 Shulker 完全不受影响；只禁止 Sable frame（含乘坐 Sable 载具）中的 Shulker 的 `teleportSomewhere`。
- 不改光束伤害/命中逻辑；Shulker 仍会正常受伤、死亡。
- 未实机验证；`compileJava` 成功；下一次构建会加载该 mixin（MixinPlugin 对所有非 guardvillagers 前缀返回 true）。

## 构建/部署
- 新 `build/libs/scguns-1.2.5.jar`：**19,639,816 B，SHA-256 `EA959F76DDD685F0AEEC5A0DE68B969BA1C081797850CFA2393D1CD2014D9F99`**（版本仍 1.5.0+1.2.5）。
- 旧 27BD2400 备份：`E:\mod\backups\scguns-shulker-seat-20261225\scguns-1.2.5-pre-shulker-seat-27BD2400.jar`。
- 已替换 `E:\mod\dist\scguns-1.2.5.jar` / `scguns-1.2.5hotfix.jar`、`E:\Server\mods\scguns-1.2.5.jar`、客户端 `mods\scguns-1.2.5hotfix.jar`。**远程服务器需上传并重启**。
- 验证点：对 Ambush 末地船/自己 Sable 船坐垫上的 Shulker 射光束：能正常造成伤害/击杀；不再在日志看到 20,479,xxx 20,487,xxx 的 `lithostitched`/结构生成或极远区块加载；主世界 Shulker 仍会正常传送（无 Sable 时行为不变）。


---

# 129.1 更正（2026-12-25 14:00）：命中的是掠夺者，不是潜影贝

玩家明确：**当时命中的生物是掠夺者（Pillager），不是潜影贝**；单人存档测试正常，服务器测试崩溃。#129 的 Shulker 推断不适用于本次 Pillager 案例；`ShulkerSableTeleportGuardMixin` 仅作为通用的 Sable Shulker 防护保留（不撤销），真正修复见 #130。

---

# 130. 光束命中 Sable 坐垫上的掠夺者 → 掠夺者寻路/随机漫步在 plot 局部坐标加载远区块（2026-12-25 14:07）

## 现象/证据
- 玩家：从 Sable 物理结构外光束命中结构内 Create 坐垫上的**掠夺者**后，开始加载极远处区块导致服务器崩溃；单人正常，服务器崩溃。
- 13:47:03 `lithostitched`: `Couldn't find template pool reference: minecraft: (Jigsaw block location: 20479367, 16, 20487490)`（Sable plot 局部坐标 ~20.48M）；13:47:20 `No starting jigsaw scgextra:rrc_warship_back...`；spark 超时。→ 主世界世界生成在 plot 坐标被触发。

## 根因（掠夺者被光束命中后的原版 AI）
1. 光束 `handleEntityDamage` 伤害坐垫上的掠夺者；掠夺者 `hurt` 后立刻将玩家设为目标（HurtByTargetGoal，`GunEffectsHandler` 也会 aggro）。
2. 掠夺者的原版 `RangedCrossbowAttackGoal.tick`（`PathNavigation`）：目标在攻击距离外/尚未看清时调用 `this.mob.getNavigation().moveTo(livingentity, speed)` → `PathNavigation.createPath(Entity)` → `createPath(Set<BlockPos>,...)` → `new PathNavigationRegion(level, blockpos±followRange)`；`blockpos = this.mob.blockPosition()` 对 Sable 居民是 **plot 局部坐标 ~20.48M**，region 查询未加载的主世界 chunk → 普通 worldgen/lithostitched 结构生成 → 级联加载远区块/崩溃。
3. 同时 `RandomStrollGoal.canUse()` → `DefaultRandomPos.getPos()` 在 `noActionTime` 因受伤重置后会采样局部坐标附近的方块（`GoalUtils.hasMalus` 等），同样可能触发远区块读取。
4. Ambush 自家乘员有 `AirshipCrewNavigationMixin`（`usesShipFrame` + `mob.isPassenger()` 返回 null），但普通/非 Ambush 标签的坐垫掠夺者没有；本次 scguns 侧加通用 Sable 乘客守卫（不依赖 Ambush 标签）。
5. 单人“正常”可能只是没有在 plot 坐标生成到 lithostitched 结构（`scgextra:rrc_warship`）或世界生成不同；服务器世界在该区域触发结构生成而崩溃。根本仍是局部坐标的寻路/方块采样。

## 修法（scguns 侧）
- 新增 `SablePassengerPathGuardMixin`（`@Mixin(PathNavigation.class)`）：注入 `createPath(Set;IZIF)` HEAD；若 `mob.isPassenger()` 且 `mob` 或 `vehicle` 在 Sable frame（`PhysicsStructureHelper.frameOf`）→ `cir.setReturnValue(null)`，不创建 PathNavigationRegion/路径。
- 新增 `SablePassengerStrollGuardMixin`（`@Mixin(RandomStrollGoal.class)`）：注入 `canUse` HEAD；同条件 → 返回 false，避免 `DefaultRandomPos` 局部方块采样。
- 条件只针对 **Sable frame 内的乘客**；非乘客、Sable 甲板船员（Ambush 自己的 `AirshipCrewNavigationMixin` 仍可处理）和主世界生物不受影响。`ShulkerSableTeleportGuardMixin` (#129) 保留为补充防护。
- 未改光束伤害/命中；掠夺者仍正常受伤/死亡/被光束命中。
- 编译 `compileJava` 成功；未实机验证。

## 构建/部署
- 新 `build/libs/scguns-1.2.5.jar`：**19,642,273 B，SHA-256 `03DCB0076169CEE4909E161480D00DF59C8DFC5D7A5276E2E4F23EB40D6604DE`**（版本仍 1.5.0+1.2.5）。
- 旧 EA959F76 备份：`E:\mod\backups\scguns-pillager-path-20261225\scguns-1.2.5-pre-pillager-path-EA959F76.jar`。
- 已替换 `E:\mod\dist\scguns-1.2.5.jar` / `scguns-1.2.5hotfix.jar`、`E:\Server\mods\scguns-1.2.5.jar`、客户端 `mods\scguns-1.2.5hotfix.jar`。**远程服务器需上传新 jar 并重启**。
- 验证点：对 Ambush/自己 Sable 船上坐垫的掠夺者射光束：掠夺者正常受伤/死亡；不再在日志出现 20,479,xxx / 20,487,xxx 的 lithostitched/结构生成或极远区块加载；主世界普通掠怒者/其他非乘客生物 AI 不变。


# 131. 未安装 Sable 时电击线圈（ShockCoil）仍然崩溃（2026-12-27 13:34，已归入 1.2.6）

## 现象 / 玩家疑问
- 玩家：敌方炮塔在未安装 Sable 时会崩溃；但这个 bug 不是很久以前就修过了吗？
- 确认：炮塔（EnemyTurret/Turret）走的 `PhysicsStructureHelper` 旧修复还在，确实不会再因 Sable 类型崩溃；但 **ShockCoilBlockEntity（电击线圈，默认 HOSTILE 目标模式）** 在后续改动里绕过了那层保护。

## 根因
1. 早期 Sable 崩溃（提交 8c481efa，09-29）的原因是 `PhysicsStructureHelper` 的方法签名直接出现 `dev.ryanhcode.sable...Pose3dc`，类链接时即使方法内有 guard 也会在验证阶段 `NoClassDefFoundError`。修复：把所有 Sable API 调用移入 `compat/SablePhysicsBridge`，`PhysicsStructureHelper` 只通过嵌套 `private static final class Sable { static final SablePhysicsBridge BRIDGE = ...; }` 在 `ScorchedGuns.physicsStructuresLoaded` 为 true 之后访问；类注释明确要求“任何其他类不得直接引用 SablePhysicsBridge”。
2. 但 11-13 的 ShockCoil 改动（46d45bc1 `Send shock coil arcs and sound in world space, not plot coordinates`、1437e473 `Skip the shock coil search entirely when no player is nearby`）在 `ShockCoilBlockEntity` 里直接写了 4 处 `top.ribs.scguns.compat.SablePhysicsBridge.toWorld(...)`（serverTick 的玩家距离门、zapTarget 的声源位置、spawnLightningArc 的起点/终点），完全没有 `ScorchedGuns.physicsStructuresLoaded` 守卫。未装 Sable 时，通电线圈的 `serverTick` 执行到这里就会链接 `SablePhysicsBridge` 并抛 `NoClassDefFoundError`（缺 `dev/ryanhcode/sable/...`）。
3. `tools/audit_optional_api_refs.py` 本应拦住它，但 bridge referrer 扫描用 `pathlib.Path(key).name`（“SablePhysicsBridge.java”）而不是类名（“SablePhysicsBridge”），所以从未找到任何调用者，一直报 0 problems；这就是 11 月引入后没被发现的原因。

## 修复（scguns 1.2.5 热修，版本号保持 1.5.0+1.2.5）
- `ShockCoilBlockEntity` 的 4 处 direct `SablePhysicsBridge.toWorld` 全部改成 `PhysicsStructureHelper.toWorld`（导入 helper）；该 helper 在未装 Sable 时直接返回 null，调用方已有 `!= null ? ... : original` 回退。字节码确认 ShockCoil 只引用 `PhysicsStructureHelper.toWorld`。
- 修复 `tools/audit_optional_api_refs.py`：
  - `referrers` 的 bridge 名称改用 `Path.stem`，`referrers` 跳过 bridge 自身文件；
  - 跳过 import/注释行；允许 `PhysicsStructureHelper` 嵌套持有类里那一行 `static final SablePhysicsBridge BRIDGE = SablePhysicsBridge.INSTANCE;`（BRIDGE_HOLDER_LINES）；
  - selftest 新增“无守卫、全限定直连 SablePhysicsBridge 的调用必须被找到且判定为未守卫”；
  - 修后 `audit_optional_api_refs.py` = 0 problems，`--selftest` = 0 failures；对旧版 ShockCoil（HEAD 版）运行 referrer 检查可正确报出 4 行 unguarded direct call。
- 验证：`gradlew build --offline` BUILD SUCCESSFUL；`javap -c` ShockCoil 4 处均 invokestatic PhysicsStructureHelper.toWorld；audit 0 problems。

## 构建 / 部署
- 新 `build/libs/scguns-1.2.5.jar`：**19,642,270 B**，SHA-256 **`8304B0D91958E5A1FC7774D85317D3507FC5230C6323D6B88A4DFD0B63E41E5E`**（版本仍 1.5.0+1.2.5）。
- 旧 03DCB007... 备份：`E:\mod\backups\scguns-shockcoil-nosable-20261227\scguns-1.2.5-pre-shockcoil-sable-03DCB007.jar`。
- 已替换客户端 `mods\scguns-1.2.5hotfix.jar`、`E:\Server\mods\scguns-1.2.5.jar`、`E:\mod\dist\scguns-1.2.5.jar`、`E:\mod\dist\scguns-1.2.5hotfix.jar`。**远程服务器需上传重启**。
- 未实机：建议在**未安装 Sable** 的客户端/服务器放一个通电的 ShockCoil，确认不再在第一次 serverTick 崩溃；装了 Sable 的场景行为不变（仍走 helper 转换成世界坐标）。


# 132. 电击子弹命中 Sable 结构敌人 → 远处区块加载/冻结（2026-12-27 13:39，已归入 1.2.6）

## 现象
- 玩家：电击子弹（Shock Cell → `LightningProjectileEntity`）命中 Sable 结构上的敌人时，也会加载远处区块导致冻结；与电击线圈同类。

## 根因（同一个 plot-local 坐标混用，三个入口）
1. **路径实体查询绕过 Sable 修复**：`ProjectileEntity` 已有 `entitySearchBox()`（把进入 Sable frame 的子弹 bbox 投影到世界坐标）；但 `LightningProjectileEntity` 重写了 `findEntityOnPath`、`findEntitiesOnPath`、`findCustomEntitiesOnPath`，仍用旧写法 `this.level().getEntities(this, this.getBoundingBox().expandTowards(...).inflate(1.0), ...)`。子弹进入结构 frame 后 `getBoundingBox()` 是 plot 局部坐标（~20,480,000），`getEntities` 用它在远处加载/生成区块。
2. **`findNextTarget` 的直接查询**：`this.level().getEntitiesOfClass(LivingEntity.class, currentTarget.getBoundingBox().inflate(10.0))`。若目标是 Sable sub-level 居民（例如 retain_in_sub_level 的 Shulker/船员），`currentTarget.getBoundingBox()` 是 plot 局部坐标；±10 格的实体查询触发远处 plot 周边区块/世界生成 → 服务器冻结。
3. **电弧和粒子用局部坐标发送**：`spawnLightningArc` / `spawnLightningParticles` 把 `currentTarget`/`this.position()` 的局部坐标直接交给 `ServerLevel.sendParticles(ELECTRIC_SPARK, ...)`；客户端为这些坐标加载远处区块或特效出现在 plot 处（ShockCoil 46d45bc1 修过完全相同的问题）。另外 `bounceToNextTarget` 的 `nextTarget.position().subtract(this.position())`、`setPos` 与 `spawnLightningArc(previousPosition, ...)` 也在跨 frame 混用。
4. 与 #131 一样：这些代码没有走 `SablePhysicsBridge`，不受可选 API 审计约束；问题是坐标值，不是类加载。

## 修复（`LightningProjectileEntity`）
- 三个重写的实体路径查询全部改用基类的 `entitySearchBox()`（世界空间查询，含 `expandTowards(delta).inflate(1)` 以及 Sable frame 投影）。
- `findNextTarget`：先把 `currentTarget.getBoundingBox().inflate(10)` 通过 `PhysicsStructureHelper.frameBoxToWorld(frameOf(currentTarget), box)` 转成世界空间，再 `getEntitiesOfClass`；主世界实体（frame null）保持不变。
- 新增 `scguns$toWorldPoint(Vec3)`（`frameAt(level, point)` → `framePointToWorld`，主世界/null 原样返回）与 `scguns$entityCenterWorld(Entity)`（`frameOf(entity)` → `framePointToWorld`）。
  - `spawnLightningArc` 入口把 start/end 转世界坐标，射手距离判断也用世界坐标中心；粒子发送使用世界坐标。
  - `spawnLightningParticles` 入口转世界坐标（覆盖 creeper、onHitBlock、onExpired）。
  - `bounceToNextTarget`：`targetCenterWorld` 世界坐标；用 `betweenFrames(targetCenterWorld, null, projectileFrame)` 把目标转到子弹当前 frame 做 direction/setPos；电弧、递归 onHitEntity 的 hitVec 使用世界坐标；`previousPosition` 经 `toWorldPoint` 转世界坐标。
- 未改伤害/友伤/命中判定逻辑；未直接引用 Sable 类型（全走 `PhysicsStructureHelper`）。

## 验证
- `gradlew build --offline` BUILD SUCCESSFUL；`gradlew compileJava --offline` 成功。
- 新 `build/libs/scguns-1.2.5.jar`：**19,642,768 B**，SHA-256 **`8F9EC956C822C72882E4C0B5C97696354BD94D513ECC96421367C327CAB052CA`**（版本仍 1.5.0+1.2.5）。
- `grep` LightningProjectileEntity：3 处路径查询均为 `this.entitySearchBox()`；唯一 `getEntitiesOfClass` 前已 `frameBoxToWorld`；所有 `sendParticles` 前经 `toWorldPoint`。
- `tools/audit_optional_api_refs.py` = 0 problems（含上次修复的 bridge referrer 检查）；`--selftest` 0 failures。
- 旧 `8304B0D9...` 备份：`E:\mod\backups\scguns-shockbullet-sable-20261227\scguns-1.2.5-pre-shockbullet-sable-8304B0D9.jar`。
- 已替换客户端 `mods\scguns-1.2.5hotfix.jar`、`E:\Server\mods\scguns-1.2.5.jar`、`E:\mod\dist\scguns-1.2.5.jar`、`E:\mod\dist\scguns-1.2.5hotfix.jar`；远程服务器需上传重启。
- 未实机验证；建议在 Sable 船上用 Shock Cell 打船上的敌人（含 Shulker/船员），确认不再出现 20,480,xxx 区块加载/冻结和错误位置的电弧粒子，连锁到附近敌人仍正常。


# 133. 发布 scguns 1.2.6：全部 Sable 修复归入 1.2.6（2026-12-27 13:42）

## 玩家要求
- “关于 sable 的修复都是 1.2.6 的更新内容，推进一下。”
- 按玩家明确批准，把 `port_version` 从 1.2.5 提到 **1.2.6**（`compat_version` 保持 1.5.0）。

## 版本 / 文档调整
- `gradle.properties`：`port_version=1.2.6`、`mod_version=1.5.0+1.2.6`、`compat_version=1.5.0`；替换旧的“1.2.5 后不再擅自 bump”注释为 2026-12-27 玩家批准。
- 新建 `docs/changelogs/CHANGELOG-1.2.6.md` / `CHANGELOG-1.2.6-en.md`，**从 1.2.5 说明中移出全部 5 条 Sable 修复**：
  1. 光束命中 Sable 坐垫上的掠夺者 → 寻路 plot 局部坐标远区块生成/服务器卡死（SablePassengerPathGuardMixin / StrollGuard）；
  2. 光束命中 Sable 坐垫上的 Shulker → teleportSomewhere 远区块生成（ShulkerSableTeleportGuardMixin）；
  3. 光束命中 Sable 物理结构 → 局部 BlockHitResult 与 world start 混用导致 `Aborting entity get for abnormally large AABB`（beam raycast frame 投影）；
  4. 未装 Sable 时电击线圈直接调用 SablePhysicsBridge → NoClassDefFoundError（#131；改回 PhysicsStructureHelper；审计脚本 referrer 修复 + selftest）；
  5. 电击子弹 LightningProjectileEntity 命中 Sable 结构敌人 → 子弹/目标 bbox plot 局部坐标查询 + 电弧粒子局部坐标 + 弹跳 frame 混用导致远区块加载/冻结（#132）。
- `CHANGELOG-1.2.5.md` / `-en.md` 只保留非 Sable 条目（air-slot NBT、炮塔客户端开火、光束爆头、音效、Osborne、伤害倍率、连锁闪电友伤、Goety 持枪姿势、Viventrum 说明、炮塔索敌、FTB Teams 等）。
- `README.md` 的版本 / 安装示例从旧的 1.1.0 更新为 `1.2.6`（`scguns-1.2.6.jar`）。

## 构建 / 验证
- `gradlew build --offline` BUILD SUCCESSFUL。
- 新 **`build/libs/scguns-1.2.6.jar`**：**19,642,768 B**，SHA-256 **`C494FB34009821876144F97EB64C40EC7390750450BEFC43935C8892C8A0A4D0`**。
- jar 内 `META-INF/neoforge.mods.toml` 的 `version="1.5.0+1.2.6"` 已核对；`README` 示例同步。
- `tools/audit_optional_api_refs.py` = **0 problems**（对 1.2.6 jar）；`--selftest` 已于前一提交验证 0 failures。
- 1.2.6 代码与上一份 1.2.5 临时构建（8F9EC956）相同，只是版本元数据/文档变为正式 1.2.6；未改代码逻辑。

## 部署
- 客户端：移除 `scguns-1.2.5hotfix.jar`，安装 `D:\MCJAVA\.minecraft\versions\1.21.1-NeoForge_21.1.265\mods\scguns-1.2.6.jar`。
- 服务端：移除 `E:\Server\mods\scguns-1.2.5.jar`，安装 `E:\Server\mods\scguns-1.2.6.jar`；**远程服务器仍需上传 1.2.6 并重启**。
- 分发：`E:\mod\dist\scguns-1.2.6.jar`。
- 旧 1.2.5 临时包（8F9EC956）备份：`E:\mod\backups\scguns-1.2.6-release-20261227\scguns-1.2.5-pre-release-8F9EC956.jar`。
- 未实机验证 1.2.6；1.2.6 所载 Sable 修复的实机验证点见 #131/#132。


## 1.2.6 CurseForge 更新日志精简（2026-12-27 13:44）
- 玩家反馈：1.2.6 的更新日志条目太长，尤其 `Sable: Aborting entity get for abnormally large AABB` 这种词条 CurseForge 会放到最后；要求尽量简短。
- `CHANGELOG-1.2.6.md` / `-en.md` 改为 4 条短句：光束 Sable 坐垫（掠夺者/Shulker）远区块、未装 Sable 电击线圈崩溃、电击子弹 Sable 敌人远区块、光束命中 Sable 异常 AABB（仅留引号内原错误名，不再用长 inline code/实现细节）；技术细节保留在 HANDOFF #131/#132 与源码注释。
- jar 不变（C494FB34...，文档变更不需要重建/重新部署）。


# 134. 1.2.7：弹药切换动画/抛射物修复（GitHub issue #12）与 Guard Villagers 枪械渲染优化（#13）（2026-12-31 19:50）

## #12 弹药切换（Ammo swapping doesn't play animations and sometimes doesn't swap ammo types entirely）

复现条件来自报告者提供的 AsYasya 霰弹枪 JSON（winchester / combat_winchester 的 projectile→slug/shell 互换，allowAmmoChange=true）和视频；未在本机实机复现。

根因（多处同一“1.21 组件副本/缓存定义不一致”问题叠加）：
1. `Gun.getProjectile(ItemStack)` 是读路径却调用了 `NbtHelper.getOrCreateTag(gunStack)`：每次调用都会 `CustomData.of(tag)` 重新安装一个副本，导致调用方此前持有的可写 tag 脱钩。`C2SMessageSwapAmmo` 在写完 `CurrentAmmoTypeIndex` 后调用 `Gun.findAmmo(..., modifiedGun.getProjectile(heldItem).getItem())`，随后才写 `IsReloading` / `scguns:IsReloading` / `IsManualReload` / `scguns:ReloadState` / `InCriticalReloadPhase`，这些标记全部写进已脱钩的旧 tag，永远没有到达物品。服务端仍发了 `S2CMessageReload(true)`，但客户端 `ClientPlayHandler.handleReloadState(true)` 只设置 synced RELOADING，不写 IsReloading；真正驱动 `AnimatedGunItem` 换弹动画的是物品 NBT 里的标记，于是换弹/弹药切换动画不播放。
2. `C2SMessageSwapAmmo` 原先还调用 `modifiedGun.getGeneral().setCurrentAmmoTypeIndex(nextIndex)`。当枪 stack 没有 per-stack `Gun` tag 时，`getModifiedGun` 直接返回共享的 stock `this.gun`，这一步把全局定义（以及其他同款枪）的当前弹药类型也改掉了，造成“显示已切换但某些枪/后续枪仍用旧抛射物/类型不同步”。
3. `ReloadTracker` 在构造时缓存 `this.gun`（含当时的 CurrentAmmoTypeIndex）；判断换枪只看 slot + item class，弹药类型改变不算换枪。换弹途中/换弹后切弹药，旧 tracker 会继续用旧 `gun.getProjectile()` 找弹药、装填，导致换弹使用旧弹药类型或卡住。
4. 发射路径混用两种主角：`ServerPlayHandler` 的弹丸数量、`ProjectileEntity` 的引力/散布/暴击/弹丸数、`ReloadHandler` 和 `ShootingHandler` 的弹药检查有些用 stack 的 `getProjectile(heldItem)`，有些用无参 `modifiedGun.getProjectile()`（读缓存 Gun 对象的 index）。两者不一致时会出现“实体/物品换成新抛射物，但 pellet 数、散布、引力等仍是旧抛射物”的现象。

修复（提交 eb1f2336）：
- `Gun.getProjectile(ItemStack)`、`Gun.getFireTimer` 改为只读 `NbtHelper.getTag`（null 安全）；读路径不再重装 CustomData，不再脱钩调用方的可写 tag，也不再每帧复制 tag。
- `C2SMessageSwapAmmo`：不再修改共享 `modifiedGun` 的 index（只写 stack NBT）；写完 index 后正常使用 stack-specific `getProjectile(heldItem)`；写 reload 标记前用 `NbtHelper.getTagForWrite(heldItem)` 重新取当前可写 tag。弹药切换时立即把 `RELOADING` 和换弹标记写入，并按 `ReloadType` 写入 MANUAL 或 critical 标记。
- `ReloadTracker.isAmmoTypeChanged`：比较 `tracker.gun` 与当前 stack 的 `CurrentAmmoTypeIndex`；Pre tick 中同枪同槽仅弹药类型变化时**只丢弃旧 tracker 并重建**（不调用 `endReload`，否则会清掉刚设置的 RELOADING/IsReloading 标记而取消换弹）；Post tick 也把该变化视为 weaponChanged 以跳过旧类型装填一 tick。武器/槽位真正变化仍走 endReload 清状态。
- 发射路径统一使用 stack-specific 抛射物：`ServerPlayHandler.handleShoot/fireProjectiles` 的 pellet count、spread、arrow 判断；`ProjectileEntity` 构造函数与后续 tick 的 gravity/spread/alwaysSpread/projectileAmount/crit 改用 `this.projectile`（构造函数中已经由 `modifiedGun.getProjectile(weapon)` 解析出）；`ReloadHandler` / `ShootingHandler` 的弹药检查改用 `gun.getProjectile(stack)` / `getProjectile(heldItem)`。

未实机验证。建议验证：
- 新枪第一次按换弹药键：立即出现换弹/切换动画（若背包有对应弹药），聊天提示的弹种与实际发射一致；
- 有旧 ReloadTracker 时切换（换弹中途切、换弹完成后切）：弹药不重复/不吞，换弹使用新弹种；
- winchester / combat_winchester 两组互换：pellet 数、散布、引力、暴击和音效随弹种变化；
- 普通换弹、手动换弹、空弹仓换弹仍正常。

## #13 Guard Villagers 枪械渲染开销（Guard Villagers gun render is heavy on the client）

根因：守卫的六把枪（longarm / fencer_carabine / musket / saketini / winnie / repeating_musket）都是 AnimatedGunItem。对非玩家实体，原版 ItemInHandLayer 会走 IClientItemExtensions 的 GeckoLib `AnimatedGunRenderer`（完整骨骼、动画控制器、逐骨可见性、附件、玩家专属光照等）每守卫每帧渲染一次；报告者在 ItemInHandLayer 观察到最重的耗时。守卫枪械全部已在 `ModelOverrides` 注册了玩家第三人称同款静态 `IOverrideModel`，但守卫分支没有使用它们。

修复：
- `ItemInHandLayerMixin` 新增守卫分支：`GuardVillagersCompat.isGuard(entity) && stack.getItem() instanceof GunItem && ModelOverrides.hasModel(stack)` 时取消原版 ItemInHandLayer，改走 `GunRenderingHandler.renderWeapon(entity, stack, display, ...)` 的静态覆盖模型路径（与玩家第三人称一致）；手部位置复用原版的 translateToHand + XP(-90) / YP(180) + 物品平移，跳过仅适用于玩家的 grip/Aim 变换。
- 新客户端配置 `Config.CLIENT.display.guardGunUseOverrideModels`（scguns-client.toml，default true）：true 用静态模型（默认，性能优先）；false 恢复 GeckoLib 完整动画模型。仅守卫受影响；其他 mob 和没有 override 的枪仍走原路径。
- 静态模型与完整 GeckoLib 动画在守卫手中的外观/朝向可能略有差异；如不喜欢可把 guardGunUseOverrideModels 设为 false。未实机测量帧耗时，不能保证 6s 降到具体数值。

## 1.2.7 构建/部署

- `gradle.properties`：`port_version=1.2.7`、`mod_version=1.5.0+1.2.7`、`compat_version=1.5.0`；README 版本/示例同步；`docs/changelogs/CHANGELOG-1.2.7.md` / `-en.md`（短句、无 backtick）。
- 构建：`gradle build --offline` 成功；`build/libs/scguns-1.2.7.jar` **19,643,809 B**，SHA-256 **F3F0C2181390BF9BB296AE309DEA34A956F8513B97EC531634B27B8692AB5014**；jar 内 `META-INF/neoforge.mods.toml` version = `1.5.0+1.2.7`。
- 部署：当前客户端 `D:\MCJAVA\.minecraft\versions\个人游玩客户端\mods\scguns-1.2.7.jar`（已移除旧 scguns-1.2.6.jar）；旧实例 .265 同步；`E:\Server\mods\scguns-1.2.7.jar`；`E:\mod\dist\scguns-1.2.7.jar` + CHANGELOG-1.2.7(-en).md。
- 旧 1.2.6 备份：`E:\mod\backups\scguns-1.2.7-release-20261231\scguns-1.2.6-pre-1.2.7.jar`（C494FB34）。
- 工具：`tools/install_jar.py` / `tools/verify_installed_jar.py` 的客户端路径改为 个人游玩客户端；install_jar 的 GAME_DIR_MARKER 也改为 个人游玩客户端。
- `tools/verify_installed_jar.py` 在本包上 292/305（余下 13 条为既有 ammo-writer/旧检查基线，与本次改动无关）；未实机验证。
- 提交：`eb1f2336` on main（已 push）。远程服务器仍需上传 1.2.7 并重启。


# 135. 1.2.8：生物持枪渲染优化通用化、蝙蝠粪自然衰减、创造模式弹药盒日志刷屏与日志降噪（2026-12-31 20:00）

玩家追加反馈：
- “枪械渲染开销问题可能并不止 Guard Villagers 存在，实际上这个是通用的，只要生物持枪就会存在。”
- “蝙蝠粪的方块形式会一直存在于世界内，挂机久了会导致矿洞内全是蝙蝠粪。”
- “创造模式弹药盒在后台日志会刷屏。”

## 1) 生物持枪渲染优化通用化

- 1.2.7 只拦截了 Guard Villagers 守卫；所有非玩家生物的 ItemInHandLayer 仍会走 AnimatedGunItem 的 GeckoLib 完整渲染器。
- 统计：ModItems 注册的 141 把枪全部是 Animated*GunItem，且 141 把全部在 ClientHandler 有 `ModelOverrides.register` 静态 IOverrideModel（已用脚本按注册块核对，141/141）。因此把 ItemInHandLayerMixin 的守卫分支改成：**任意非玩家实体** + stack 为 GunItem + ModelOverrides.hasModel(stack) + 配置开关 → 取消原版 ItemInHandLayer，走 `GunRenderingHandler.renderWeapon(entity, stack, display, ...)` 的静态第三人称覆盖模型路径（与玩家第三人称同款）。保留原版 translateToHand / 旋转 / 位移手部摆放。
- 配置项从 `guardGunUseOverrideModels` 改名为 **`mobGunUseOverrideModels`**（客户端 scguns-client.toml，default true）；1.2.7 生成过的旧键不再读取，需要关闭请写新键。无静态 override 的 addon 枪仍回退 GeckoLib 原路径。
- 覆盖范围：所有使用 ItemInHandLayer 的生物（Guard Villagers、scguns 自身枪手、原版僵尸/卫道士/掠夺者等持有枪械时）。未实测每种生物的模型朝向；静态模型与 GeckoLib 动画在 mob 手中的姿势可能不同。

## 2) 蝙蝠粪方块自然衰减

- 根因：bat_guano_layer 是 SnowLayerBlock 子类，`GuanoItemEventHandler` 把落地蝙蝠粪转成 1→8 层，`BatPoopEvent` 只阻止蝙蝠正下方已满 8 层时继续掉，但**已放置的方块没有任何衰减/清理逻辑**；挂机时层数不断累积。
- 修复：`BatGuanoLayerBlock.randomTick` 现在按 `Config.COMMON.gameplay.guanoDecayChance`（默认 0.25，0..1；0 关闭）掷骰；成功时层数 -1，最后 1 层直接移除方块。ModBlocks 的 BAT_GUANO_LAYER 注册改为 `Properties.ofLegacyCopy(Blocks.SAND).randomTicks()` 以启用随机 tick。
- 默认 0.25 + 原版 randomTickSpeed 3：每个方块随机 tick 平均约 68 秒一次，约 4–5 分钟掉一层；8 层挂机约半小时清空（未加载/不随机 tick 的区块不会衰减）。已有世界的存量方块也会随加载后的随机 tick 慢慢消失。
- 仍保留：蝙蝠掉落概率、饱食加成、雪层式堆叠；想完全关闭衰减设 guanoDecayChance=0。

## 3) 创造模式弹药盒日志刷屏

- 根因：`AmmoBoxItem.getContents(CreativeAmmoBoxItem)` 为“无限弹药”返回**所有弹药种类、count=Integer.MAX_VALUE** 的虚拟 ItemStack。`ReloadTracker.shrinkFromAmmoPool` 在背包/Curios 循环里遍历到创造盒时，先 shrink 虚拟 stack，然后调用 `updateAmmoPouchContents`，对整份 contents 逐个执行 `NbtHelper.tagFromItem(stack)` —— ItemStack.CODEC 的 count 上限为 99，每个 MAX 计数 stack 都编码失败，`scguns-nbt` 记录 “Could not encode ...” ERROR；每次换弹对所有弹药种类刷一遍。`AmmoBoxItem.add` / `ExoSuitAmmoHelper.shrinkAmmoInExoSuit` 也会把 MAX counts 写进创造盒的 Items 列表或触发同类编码失败。
- 修复：
  - `ReloadTracker.shrinkFromAmmoPool` 的两个重载、Curios 与背包循环都跳过 CreativeAmmoBoxItem（创造盒无限来源，不参与消耗/NBT 更新）；
  - `ReloadTracker.updateAmmoPouchContents` 对 CreativeAmmoBoxItem 直接 return；
  - `AmmoBoxItem.add` 对 CreativeAmmoBoxItem 返回 0（与 `CreativeAmmoBoxItem.add` 的既有语义一致；防止任何调用方把 Items 序列化进去）；
  - `ExoSuitAmmoHelper.shrinkAmmoInExoSuit` 的外骨骼弹药袋循环跳过 CreativeAmmoBoxItem。
  - 创造盒不计入消耗，弹药保持无限；不再写 Items，也不再触发 tagFromItem 的编码 ERROR。

## 4) 其他日志降噪（CAMERA BONE MISS / SCGUNS-HIT）

- `PropertyHelper.getCameraBone` 的 `CAMERA BONE MISS/HIT` 是 INFO 级，而相机骨骼缓存 TTL 只有 1 秒，瞄准 niami/repeating_musket 等无相机骨骼的枪时每秒重复一行（本次日志里 niami 约每秒一条）。新增 `CAMERA_BONE_REPORTED` Set：每个 gun id 每会话只记录一次 HIT 或 MISS，仍保持 1s TTL 以支持资源重载。
- `ProjectileEntity` 的 `SCGUNS-HIT` / `SCGUNS-BLOOD-SRC` 之前只由 `LOGGER.isDebugEnabled()` 控制；用户 debug 日志开启时每命中一次就写一条（debug.log 里数千条）。新增 `Config.COMMON.gameplay.hitDebugLog`（default false，scguns-common.toml），只有显式打开且 debug 开启时才写这两条命中诊断。`bloodDebugLog`（客户端，默认 false）控制的 SCGUNS-BLOOD 诊断不变。

## 1.2.8 构建/部署

- 版本：port_version=1.2.8，mod_version=1.5.0+1.2.8；README 同步；`docs/changelogs/CHANGELOG-1.2.8.md` / `-en.md`。
- 构建：`gradle build --offline` 成功；`build/libs/scguns-1.2.8.jar` **19,644,748 B**，SHA-256 **EC173FE9F9E0BF179CF428BD803A59171AC2EA48CD2B46E176DAF997F43A0A26**；jar 内 neoforge.mods.toml version = 1.5.0+1.2.8。
- 部署：当前客户端 `D:\MCJAVA\.minecraft\versions\个人游玩客户端\mods\scguns-1.2.8.jar`（已移除 1.2.7）；旧 .265 同步；`E:\Server\mods\scguns-1.2.8.jar`；`E:\mod\dist\scguns-1.2.8.jar` + CHANGELOG-1.2.8(-en).md。部署时用户客户端正在运行（PID 23052，19:49 启动），磁盘文件已替换成功，**必须重启客户端才会加载 1.2.8**。
- 旧 1.2.7 备份：`E:\mod\backups\scguns-1.2.8-release-20261231\scguns-1.2.7-pre-1.2.8.jar`。
- 提交：`e114ac5d`（1.2.8 修复；首次 push 遇 GitHub 502，重试成功） + 本 HANDOFF 文档提交；远程服务器仍需上传 1.2.8 并重启。
- 未实机验证：生物静态模型朝向、蝙蝠粪衰减速度、创造盒换弹日志、1.2.7 的弹药切换修复都待实机确认。


# 136. 1.2.9：枪械进度可改为只检测玩家获取的蓝图（blueprintOnlyProgression，默认开启）（2026-12-31 20:35）

玩家请求：枪械进度建议只检测玩家获取的蓝图，而不是检测枪械，保护前期体验，并作为可选配置。

- 新增 common 配置 `Config.COMMON.gameplay.blueprintOnlyProgression`（scguns-common.toml，**default true**）。
  - true（默认）：`PlayerGunProgression.checkAndUpdateFromItem` 只接受与枪械等级同名的 BlueprintItem（含 GlintedBlueprintItem）：antique -> antique_blueprint、frontier -> frontier_blueprint、copper -> copper_blueprint、iron -> iron_blueprint、wrecker -> wrecker_blueprint、ocean -> ocean_blueprint、diamond_steel -> diamond_steel_blueprint、treated_brass -> treated_brass_blueprint、piglin -> piglin_blueprint、deep_dark -> deep_dark_blueprint、end -> end_blueprint、scorched -> scorched_blueprint。12 个有 tagName 的层级全部有对应蓝图，已核对 ModItems 注册；exo_suit_blueprint 无对应枪械等级，不参与；blueprint_scrap 非 BlueprintItem，不参与。
  - 匹配方式：要求 item instanceof BlueprintItem，且注册 id 的 path 等于 tier.getId() + "_blueprint"（不限制 namespace，方便按同规则扩展的 addon 蓝图；但必须是 BlueprintItem 子类）。
  - false：恢复原逻辑，使用 tier 的 `isInTierTag`（_gun_tier 物品标签，标签里是枪械）。
- 检测入口不变：拾取 ItemEntityPickupEvent.Pre、合成 ItemCraftedEvent、关闭容器 PlayerContainerEvent.Close、登录 PlayerLoggedInEvent、GunBenchMenu 的 checkAndUpdateFromItem；全部走 checkAndUpdateFromItem，所以模式切换对所有入口一致生效。
- 顺带修复：`GunProgressionEventHandler.updateFromInventory` 现在也检查副手（此前只遍历 inventory.items，和 HANDOFF 42.3 的蓝图配方解锁漏副手同类）；登录与关闭容器时副手蓝图也能提升等级。
- 已有 `PlayerGunProgression` 保存的 tier 不会因为改为蓝图模式而回退/清除；只是后续升级不再由枪械触发。命令（/scguns progression）与怪物/突袭的 tier 读取逻辑不变，因此既存玩家仍可继续正常游戏。
- 注意默认值：按玩家“建议只检测蓝图”的请求设为 true。若想保持旧行为，改 scguns-common.toml 的 blueprintOnlyProgression=false。玩家已在线时改配置后，下一次拾取/合成/关闭容器/登录会按新规则处理；不会主动扫描所有背包（除登录/容器关闭）。

构建/部署：
- 版本 port_version=1.2.9 / mod_version=1.5.0+1.2.9；README、`docs/changelogs/CHANGELOG-1.2.9.md` / `-en.md` 已更新。
- `build/libs/scguns-1.2.9.jar` **19,645,620 B**，SHA-256 **2E3C9D44A0555BBFC24A79834747A4F5C92D6F50DC86C9D6ABA5289BDB6C7BD9**；neoforge.mods.toml version=1.5.0+1.2.9。
- 已部署：当前客户端 个人游玩客户端\mods\scguns-1.2.9.jar（移除 1.2.8）、旧 .265、E:\Server\mods、E:\mod\dist（+CHANGELOG-1.2.9(-en).md）。部署时客户端正在运行（PID 19932），需重启后加载 1.2.9。
- 旧 1.2.8 备份：`E:\mod\backups\scguns-1.2.9-release-20261231\scguns-1.2.8-pre-1.2.9.jar`。
- 提交 f4d60efd（已 push）。远程服务器仍需上传 1.2.9 并重启。
- 未实机验证。验证点：默认开启时拾取/合成高 tier 枪不再升阶；拾取/合成对应蓝图会升阶；关闭容器/登录会扫描主背包与副手蓝图；设 false 后恢复枪械升阶。


# 137. 1.2.10 + compat 1.1.5：Gyrojet 火箭手枪加入生物持枪黑名单（2026-12-31 20:50）

玩家请求：“把 Gyrojet 火箭手枪加入生物持枪黑名单内，这个武器经常出现误伤的情况。”

- 涉及物品：`scguns:gyrojet_pistol`（MicroJetEntity 微型火箭，爆炸会误伤）。
- scguns 修改：
  1. `data/scguns/tags/item/entity_blacklisted_gun.json` 追加 `scguns:gyrojet_pistol`（原来的 34 个条目保留）。该标签在 scguns 本体原本只有声明、没有任何消费者；实际消费者是 scguns_goety_compat 的近战随从黑名单。
  2. `TieredWeaponConfig` 的 `getWeaponsForTier / getRandomWeaponForTier / hasTierWeapons` 现在按 `#scguns:entity_blacklisted_gun` 过滤。Gyrojet 原本在 `entity/tier_weapons.json` 的 IRON 等级武器池里（第 34 行），所以进度枪手此前会抽到它；过滤后不会再被分到。当前 tier_weapons 中只有 Gyrojet 命中该标签，其他等级池数量不变。
  3. 未对 `RaidManager` 的 raid 武器池 / EliteTierConfig 做过滤：raid 配置里本身有多个 entity_blacklisted_gun 枪（如 locust、prima_materia、rat_king_and_queen 等，属于 Boss 特殊武器），不能一刀切；也没有在 `MobGunFire.fire` 加全局标签拦截（会禁用 raid boss 的黑名单武器）。副作用：升级前已经生成并持有 Gyrojet 的进度枪手仍会继续使用（没有对已有实体强制换枪）；新生成/新装备的枪手不再拿 Gyrojet。
- compat 修改（版本仍 1.1.5，jar 重建）：
  - `GoetyServantGuns.isSupportedGunFor` 把 `#scguns:entity_blacklisted_gun` 检查移到 `isMeleeGunServant` 分支之前，并用既有配置 `melee_servants_respect_entity_gun_blacklist` 控制（默认 true，键名保留历史 melee_ 名字）。因此**远程与近战**持枪 Goety 随从都会拒绝黑名单枪（不只是近战）；即使玩家已有带 Gyrojet 的远程/近战随从，isSupportedGunFor 返回 false 后 goal/holdingGun/目标锁等都会停用该枪。config=false 时随从忽略该标签（能量/空气/奥斯本枪仍始终拒绝）。
  - Config.java 注释、README 相关句子、CHANGELOG/CURSEFORGE 补充说明更新。
- 未实机验证。验证：重启客户端/服务器后 `/give` Gyrojet 给 Goety 远程/近战随从应被拒绝（默认配置下）；进度枪手生成时不应再出现 Gyrojet；`/reload` 后 entity_blacklisted_gun 新标签生效需重启或数据重载；把 melee_servants_respect_entity_gun_blacklist 设 false 则随从可再次接受该标签枪（但 scguns 进度枪手仍不会抽到黑名单枪）。

构建/部署：
- scguns 1.2.10：`build/libs/scguns-1.2.10.jar` **19,646,117 B**，SHA-256 **5F725E5B4FAB6E44D9025A46661CA0977D0D5F143260DC46B1E641BC57CE2FA8**；commit 173db23e；README/CHANGELOG-1.2.10(-en).md 更新。
- compat 1.1.5 重建：`build/libs/scguns_goety_compat-1.1.5.jar` **84,397 B**，SHA-256 **AD1D85820BCA379468889F5EB97BADC8D532093CF9E6A6D86084A710D2F57E12**；commit 6f69988。
- 已部署到当前客户端 个人游玩客户端、旧 .265、E:\Server\mods、E:\mod\dist：scguns-1.2.10.jar + scguns_goety_compat-1.1.5.jar（并同步 dist 文档）。旧 scguns 1.2.9 与旧 compat 1.1.5（D5A12D18）备份在 `E:\mod\backups\gyrojet-mob-blacklist-20261231`。部署时客户端可能仍在运行，**重启后生效**；远程服务器需同时上传 scguns 1.2.10 与 compat 1.1.5 并重启。


# 138. 澄清并纠正 entity_blacklisted_gun 语义：只限制自然生成枪手敌人，Goety/女仆等玩家给予的随从不受限（2026-12-31 20:55）

玩家澄清：“#scguns:entity_blacklisted_gun 这个标签是用来给自然生成的枪手敌人进行限制的，而 goety 和女仆这一类都是玩家给予的，所以不需要限制。”

- compat 1.1.5（同版本再次重建）：
  - 移除 `GoetyServantGuns.isSupportedGunFor` 里对 `#scguns:entity_blacklisted_gun` 的所有检查（包括此前仅近战的检查；之前 138 节/6f69988 的全随从限制是误解，已撤销）。
  - 删除配置 `MELEE_SERVANTS_RESPECT_ENTITY_GUN_BLACKLIST`（键 `melee_servants_respect_entity_gun_blacklist`）及其默认定义；用户旧 config 里残留该键会被忽略。README/CHANGELOG/CURSEFORGE 中提到“近战/全随从拒绝 entity_blacklisted_gun”的当前版本描述已清理，并新增“标签只限自然生成枪手敌人，Goety/女仆不受限”的说明。
  - Goety 随从仍拒绝 energy/air/Osborne 枪（原逻辑），仍拒绝 heavy_weapon（仅近战白名单），但不再受 entity_blacklisted_gun 影响；Gyrojet 可由玩家给 Goety 远程/近战随从。
  - 新 jar：**84,048 B**，SHA-256 **51A9AA79C6CD12856A35BFC41F94ED633476C2F09711B32F7FC1BBCCE4BBC7B1**；commit **407e6c4**；旧 AD1D8582 备份于 `E:\mod\backups\entity-blacklist-semantics-20261231\scguns_goety_compat-1.1.5-all-servant-blacklist-AD1D8582.jar`。
- scguns 1.2.11：
  - 保留 Gyrojet 在 `entity_blacklisted_gun` 标签中；标签只用于自然生成枪手武器池。
  - 新增 `ModTags.Items.isEntityBlacklistedGun(Item)`；`TieredWeaponConfig`（进度枪手）、`GunnerMobConfig.MobGunnerData.getRandomWeapon`（主题/武装枪手）与 `EliteTierConfig.EliteData`（精英枪手）均过滤该标签。1.2.10 只过滤了 TieredWeaponConfig；现在覆盖全部 scguns 自然枪手生成池。
  - 没有在 MobGunFire.fire / GunnerMobSpawner.reassessWeaponGoal 加全局拦截，也没有过滤 Raid 武器池：玩家给的 Goety/女仆枪和 raid boss 黑名单武器（locust/prima_materia 等）不受影响；GunnerMobSpawner 的通用 onLivingEquipmentChange/reassess 是给所有持枪 mob（含玩家给随从）的，不应用该标签。
  - 新 jar：**19,646,923 B**，SHA-256 **6645C177E3BC4234655C9D52F129544E540A830616B59F1450C436E28AD83A15**；commit **68debaa2**；旧 1.2.10 备份于 `E:\mod\backups\entity-blacklist-semantics-20261231\scguns-1.2.10-pre-1.2.11.jar`。
  - 部署：当前客户端、.265、E:\Server\mods、E:\mod\dist 已更新 scguns-1.2.11.jar + compat-1.1.5.jar（51A9AA79）；客户端若运行中需重启；远程服需上传这两个 jar 并重启。
- 未实机验证。验证：默认下自然生成枪手（进度/主题/精英）不再出现 Gyrojet 或其他黑名单枪；Goety 远程/近战随从可接受/使用玩家给的 Gyrojet（仍排除 energy/air/Osborne；近战还排除 heavy 及非允许类型）；maid 不受限。


# 139. Spartan Weaponry Unofficial 1.2.4-hudfix1：投掷武器弹药 HUD 文字被 Tetra 弄碎（2027-01-01 18:05）

玩家反馈：斯巴达的武器非官方版（spartan_weaponry_unofficial 1.2.4）投掷武器的弹药文字有破碎/部分完全不显示；截图里白色字被切成几块。玩家先怀疑 Sodium/Tetra，后禁用 Tetra 7.0.0 后恢复正常，判断 Tetra 导致（“Tetra 修改字体系统”）。

根因（源码分析，未实机复测）：
- 不是 Tetra 修改字体系统，而是 **Spartan 的 HUD 自己重置了渲染矩阵的 Z**，和 Tetra 的 HUD 图层发生 z-fighting。
- Spartan `client/gui/HudCrosshairThrowingWeapon.render` 在画弹药 `String.format("%d/%d", ammo, maxAmmo)` 前调用 `guiPose.setIdentity()`，把交叉准星图层当前的 Z 深度清零。调用 `setIdentity()` 之前画的两个交叉准星 blit 用当前 pose，正常显示；调用后文字在 Z=0。
- Tetra `ClientSetup.registerGuiOverlays` 用 `event.registerBelowAll(...)` 注册 `AbilitiesGuiLayer`（effects/gui）等多个 HUD 图层，z=0；它的 `ChargeBarGui / ComboPointGui / RevengeGui / FocusGui` 位于屏幕中心附近（center+17..23 等），即使不可见/半透明也可能在深度缓冲留下几何。Spartan 文字被重置到 z=0 后与这些几何同深度，出现逐像素 z-fighting，表现为部分像素/整块文字消失；Tetra 在下方图层，所以禁用 Tetra 后正常。Sodium 0.8.15 不是直接原因（但不同渲染器/驱动下 z-fight 表现可能不同）。
- 注意 `HudQuiverAmmo` 用的是 `poseStack.translate(0,0,200)`，所以箭袋弹药 HUD 没事；Spartan 投掷弹药 HUD 是唯一用 `setIdentity()` 的。

修复（本地 fork：`E:\mod\SpartanWeaponry-NeoForge`，源 tag `1.21.1-1.2.4`）：
- 将 `HudCrosshairThrowingWeapon.java` 里
  `guiPose.pushPose(); guiPose.setIdentity(); ... drawString ...; guiPose.popPose();`
  改为 `guiPose.pushPose(); guiPose.translate(0.0f, 0.0f, 200.0f); ... drawString ...; guiPose.popPose();`（保留当前图层 Z 并再抬高 200，与 HudQuiverAmmo 一致）。
- 只重编译这个 class（javac，classpath：NeoForge 1.21.1 compiled jar + 原 Spartan jar + joml 1.10.5 + mergetool API），替换原 jar 内 class；保留原 jar 的 `META-INF/neoforge.mods.toml` 版本 **1.2.4**（不破坏多人服务器版本匹配；仅客户端 HUD 修复）。
- 产物：`E:\mod\dist\spartan_weaponry_unofficial-1.2.4-hudfix1-1.21.1.jar`（**2,903,447 B**，SHA-256 **7EC5AAE389810E1ADECD75A8C1678A9846F48300CCF3360D8C0D23A7A2BA517F**）。
- 已部署：当前客户端 `个人游玩客户端\mods\[斯巴达的武器：非官方版] spartan_weaponry_unofficial-1.2.4-hudfix1-1.21.1.jar`（旧 1.2.4 移除）、旧 .265、E:\Server\mods、E:\mod\dist；原 1.2.4 备份 `E:\mod\backups\spartan-ammo-hud-fix-20270101\spartan_weaponry_unofficial-1.2.4-original.jar`。
- Tetra 7.0.0 已从 `tetra-1.21.1-7.0.0.jar.disabled` 恢复为 `.jar`（玩家此前禁用它做排查）；客户端当时未运行。请启动游戏后确认投掷武器弹药文字正常；若仍异常，可先禁用 Tetra 对照，再检查是否另有 HUD 图层。
- 未实机验证；只改了客户端 HUD 类，服务端原版 1.2.4 可继续用。
