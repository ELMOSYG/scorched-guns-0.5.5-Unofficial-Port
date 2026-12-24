# 添加联动 mod 前的检查清单

写给以后往整合包里加联动 mod（KubeJS / Create 附属 / 配方与标签类）的人。
每一条都来自**实际踩过的坑**，不是理论。目标是：**在装进去之前**就判断出会不会崩、会不会互相覆盖。

环境基线（2026-10 时点）：MC 1.21.1 + NeoForge 21.1.248/21.1.250，服务端与客户端各一份实例。

---

## 0. 先分清"能编译"和"能加载"

这两件事经常被混为一谈：

- **能编译**：`gradlew build` 过 —— 只说明 API 签名对得上。
- **能加载**：mod 构造期（`constructMod`）和资源/数据加载期不抛异常 —— 这才是会崩的地方。

**加载期崩溃占绝大多数"加了 mod 就开不起来"**，而且很多**不会生成 crash-report**（见第 3 节）。
所以流程必须是：**先看日志，再看崩溃报告**。

---

## 1. 装之前：三分钟静态排查

### 1.1 查重复的"插件来源"

KubeJS 系（也包括其他带 SPI/插件发现的库）最典型的崩法是**同一个东西被注册两次**。
把 jar 当 zip 打开，列插件/服务声明：

```powershell
# 列出所有带 services 声明和 KubeJS 插件的 jar
python - <<'PY'
import glob, os, zipfile
for p in glob.glob(r"<mods>\*.jar"):
    try: z = zipfile.ZipFile(p)
    except Exception: continue
    for n in z.namelist():
        if "services" in n or n.endswith("kubejs.plugins.txt"):
            print(os.path.basename(p), "->", n)
PY
```

**判断规则**：同一个 mod 的"本体"和"附属"如果**都提供**同一类插件/包装器注册，就要怀疑重复注册。
实例里 `kubejs-create` 与 KubeJS 7.2 内置 Create 支持就属于这一类。

### 1.2 查同一个类被谁引用/注册

崩溃信息里出现 `X already exists!` / `X is already registered` 时，用下面的办法**定位所有注册者**，
而不是猜（`tools/` 里有同类脚本 `_kubejs_wrapper_collision.py` 可作为模板）：

```python
# 在若干 jar 里找：哪些 class 引用了目标类，且调用了注册 API
NEEDLE = b"com/simibubi/create/content/processing/recipe/ProcessingOutput"
for name in zf.namelist():
    data = zf.read(name)
    if NEEDLE in data and (b"TypeWrappers" in data or b"register" in data):
        print(name)
```

**这一步的价值**：能区分"两边各注册一次"（简单重复）和"同一处被跑了两遍"（重入/双重发现）。
**这两种的修法完全不同**。

### 1.3 查数据/资源路径冲突

如果新 mod 和已有的某个 mod **写同一个 `data/<ns>/...` 路径**，就要当心：

> **mod 的数据包之间是同优先级，加载顺序不保证**（NeoForge 从无序的 `LinkedHashMap` 遍历）。
> "把文件放在同一路径覆盖别人" **不可靠** —— 本项目已实测失败一次（覆盖 `createbigcannons:gunpowder_pinch`，游戏内 JEI 证明没生效）。

**可靠的做法只有三种**：
1. **游戏数据包**（`world/datapacks` 或 `config/openloader/data/`）—— 玩家数据包优先级**高于** mod 资源；
2. **KubeJS 按 id 删/加** —— 它在所有数据包加载**之后**执行，但**只能删，加配方受版本限制**（见 2.2）；
3. 让目标 mod 自己支持（标签、config）。

---

## 2. 四类"加联动 mod 就崩"的实际形态

### 2.1 构造期重复注册（会直接开不起来）

**真实案例**：

```
java.lang.IllegalArgumentException: Wrapper for class
  com.simibubi.create.content.processing.recipe.ProcessingOutput already exists!
    at rhino TypeWrappers.register(TypeWrappers.java:21)
    at kubejs_create KubeJSCreatePlugin.registerTypeWrappers(KubeJSCreatePlugin.java:61)
```

**结论**：`TypeWrappers` 对同一个类只能注册一次。**光看两个 jar 不够** —— 当时扫出来的结果是
**只有 `kubejs-create` 注册它、KubeJS 本体一个都没注册**，说明这不是"两边各一次"，
而是 **`registerTypeWrappers` 被跑了两遍**（双重发现或重入）。

**排查顺序**：
1. 数日志里 `Looking for KubeJS plugins...` 出现**几次**；
2. 查 `mods/` 是否有**重复版本**的同一 mod（或某个整合包 jar **内嵌**了它）；
3. 查是否有 `/reload`、世界重载之类的第二次脚本加载。

**处置（按性价比）**：
1. 移除/禁用那个重复注册的附属 mod（**可逆**，先备份）；
2. 升级/降级到**配套版本**（原版 mod 与附属版本必须成对，KubeJS 7.x 配 `kubejs-create` 3.x 就是典型不配套）；
3. 不要靠"改一次 jar 就能开"这种偶然状态 —— 那只是让注册跑了一遍（见 2.4）。

### 2.2 附属 mod 的脚本 API 与本体版本不匹配（能开，但脚本报错）

**真实案例**（游戏内 KubeJS 报错界面）：

```
Failed to create a 'create:mixing' recipe from args [NativeArray, NativeArray]:
  Constructor for create:mixing with 2 arguments not found!
TypeError: Cannot find function heated in object create:kjs/...{create:mixing}
```

**要点**：`kubejs-create` 不在时，**KubeJS 本体自带一套 Create 配方 schema**，它的参数形状和
`.heated()` 支持跟老版 `kubejs-create` **不一样**。照着旧文档写就会这样报错。

**处置**：**别猜参数**。两条路：
1. **加配方改走数据包**（写目标 mod 的原版配方 JSON，版本无关，最稳）；
2. 确认附属 mod 与本体**配套版本**后再用脚本 API。

> **推论**：加配方用数据包、删配方用 KubeJS —— 这个分工在本项目里被验证是稳的。

### 2.3 只会在"第二次"出现的崩溃（本次最难的一类）

**现象**（玩家原话）：*"客户端能正常运行，服务端在替换一次 mod 后可以正常开启，重启后再次崩溃。"*

**解释**：注册冲突依赖 **JVM 内静态状态**。第一次加载/单次加载能过，**再来一次就撞**。
所以"换掉某个 jar 就能开" **不是修好了**，只是这次只跑了一遍。

**处置**：**不要以"能开一次"作为验收标准**。验收标准是：**连续重启两次都能开**，
且日志里没有 `already exists` / `already registered`。

### 2.4 服务端与客户端实例不同步（本次反复误导排查）

**真实案例**：服务器跑 `scguns-0.5.5.4.2`，而开发工作区停在 `0.5.5.3`；
`kubejs-create` 在客户端实例里**已被移走**，服务端那边却还在。

**后果**：按工作区源码做的判断，**可能完全不适用于服务器**。

**规则**：
- 判断"玩家实例上跑的 mod 行为"时，**只依据那份 jar 的内容**（解包读 JSON/class），**不要依据工作区源码**；
- 工作区源码只用于改我们自己的 mod；
- 记录版本差异（见第 4 节"版本对账"）。

---

## 3. 崩溃现场该怎么找（顺序很重要）

1. **服务端/客户端 `logs/latest.log`** —— 绝大多数加载期崩溃**在这里**，而且**可能没有 crash-report**；
2. `crash-reports/*.txt` —— 有就看 `Description:` 行。**注意**：本项目 `crash-reports/` 里最新 8 份
   **全是同一个无关崩溃**（`Mod 'iris' failed while registering config options` / Sodium 的
   `ConfigLoaderForge.getModMetadata` NPE），**不要**把它当成"我们刚改的东西崩了"；
3. 搜关键字：`already exists`、`already registered`、`Failed to create`、`TypeError`、
   被怀疑 mod 的包名；
4. 判断"这次崩溃属于谁"**之前**，先确认它**是不是**本次改动引起的（时间戳 + 触发动作）。

---

## 4. 每次加联动 mod 的固定动作（照抄即可）

**加之前**
- [ ] 记下当前实例的 **mod 清单与版本**（`mods/` 列表 + `logs/latest.log` 里的 Mod List 段）；
- [ ] 把要加的 jar 与**它的依赖**一起记录（版本必须成对：本体 ↔ 附属）；
- [ ] 跑 `python tools/preflight_integration_scan.py <mods目录>`，看四类发现：
      重名 mod id / KubeJS 插件来源 / 其它 SPI / 同路径数据文件；
- [ ] **确认同一个 mod id 在实例里只有一份**，包括子目录里的备份（见 1.4）；
- [ ] 备份 `mods/`（挪进 `mods/备份文件/` 而不是删）。

### 1.4 实例里同一个 mod id 只能有一份（含备份目录）

**真实案例**：本实例 `mods/` 下同时存在

```
scguns-1.0.3.jar              mod id = scguns
scgun移植\scguns-1.0.3.jar    同一个文件的一份拷贝
scgun移植\ScorchedGuns-1.5.jar
其他mod\ScorchedGuns-1.5.jar   另一份拷贝
```

**规则**：

1. **只加载 `mods/*.jar`（顶层），子目录里的 jar 不加载** —— 把备份挪进 `mods/备份文件/` 是有效的；
   但这依赖"加载器只看顶层"这一行为，**换启动器/换加载器就可能变**，所以仍然是隐患；
2. **同一个 mod id 在一个实例里出现两份（且都在会被扫描的位置）会直接崩** ——
   `Duplicate mods found` 之类的构造期错误；
3. 所以备份 jar **不要留在 `mods/` 树内**，挪到实例外或改成 `.jar.bak` 之类的非 jar 后缀；
4. **排查"加了新 mod 就崩"时，先确认不是旧版本残留在作怪** —— 这类残留经常被当成"新 mod 的锅"。

**加之后**
- [ ] 启动**两次**（第二次是关键，见 2.3），两次都要能进；
- [ ] 看 `logs/latest.log`：`Found plugin source ...` 有没有重复、有没有 `already exists`；
- [ ] 进游戏看 **KubeJS 报错界面**（如果有脚本）与 **JEI/EMI** 是否与预期一致；
- [ ] 用 `/datapack list` 确认数据包启用；
- [ ] 记录：加了什么、版本、结果、日志关键字。

**出问题时**
- [ ] 先按第 3 节找现场，**不要先怀疑我们自己的 mod**；
- [ ] 把结论写进本文档（或 `HANDOFF.md`），注明**证据**（日志行 / 反编译片段），不要只写结论。

---

## 5. 已经踩过的坑（速查表）

| 现象 | 真因 | 处置 |
|---|---|---|
| 开服即崩，`X already exists!` | 插件/包装器重复注册（可能同一处跑两遍） | 移除或升级那个**附属** mod；验收要连续重启两次 |
| 能开一次，重启又崩 | 静态注册状态重入 | 同上；"能开一次"不算修好 |
| 脚本红字 `Constructor ... not found` / `Cannot find function heated` | 附属 API 与本体版本不配套 | 加配方改走**数据包**；或换配套版本 |
| 同路径覆盖别的 mod 的配方没生效 | mod 数据包同优先级、顺序不保证 | 用**游戏数据包**或 KubeJS 删配方 |
| 加的配方在 JEI 里看不到 | 同上，或条件（`neoforge:conditions`）未满足 | 先 `/datapack list`，再查条件 |
| crash-report 里的崩溃跟本次改动无关 | 无关 mod 的既有崩溃（如 iris/sodium 配置 NPE） | 按时间戳与触发动作排除 |

---

## 6. 相关工具

- `tools/audit_itemstack_save_return.py` —— 查 `ItemStack#save` 返回值被丢弃（**会导致存档丢物品**，本项目踩过两次）；
- `tools/tag_membership_diff.py`（`--selftest`）、`tools/compare_tag_surface.py` —— 标签迁移审计；
- `tools/verify_installed_jar.py` —— 校验装进实例的 jar 内容；
- `tools/install_jar.py` —— 安装并备份（游戏在跑时会拒绝）。
