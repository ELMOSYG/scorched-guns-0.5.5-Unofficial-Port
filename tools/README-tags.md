# Tag 对照审计工具（HANDOFF §84）

1.20.1/Forge 的 tag 词表是 `forge:*`，1.21.1/NeoForge 换成了 `c:*`，**而且不是简单换前缀**：
`forge:glass` 在 1.21.1 叫 `c:glass_blocks`，`forge:gunpowder` 叫 `c:gunpowders`。这类错误
**不会报错**——一个没人定义的 tag 就是空 tag，于是配方材料静默变空。

这几个工具把"tag 名字对不对"变成可跑的检查。全部只读，可重复运行。

## 用法

```powershell
python tools\compare_tag_surface.py            # A 可达性 / B 改名 / C 内容
python tools\compare_tag_surface.py --check A  # 单跑一项
python tools\flatten_tags.py c:glass_blocks c:tools    # 看某个 tag 到底解析出哪些物品
python tools\tag_membership_diff.py            # 逐个 tag 比对 1.20.1 与 1.21.1 的解析结果
python tools\tag_membership_diff.py --selftest # 自测：制造一处丢失，必须报出来
python tools\audit_scguns_tags.py              # ModTags 声明的 scguns: tag 是否都真的发货
python tools\audit_tag_required.py             # 硬引用（缺 required:false）的 tag 条目
python tools\dump_tag_surfaces.py              # 刷新 build-logs/tags/*.txt 原始词表
```

## 数据来源（必须齐全，否则"查不到"会被误当"不存在"）

| 来源 | 说明 |
|---|---|
| `.refs/forge-1.20.1-47.4.10-universal.jar` | 1.20.1 的 Forge 词表。**gradle 缓存里的同一份 jar 会被子 python 进程间歇性读不到**，所以复制到工作区；工具会优先读 `.refs/`，缓存路径作兜底 |
| `.refs/vanilla-1.20.1-client-extra.jar` | **1.20.1 原版的 413 个 tag，只在 `forge_gradle/minecraft_repo/versions/1.20.1/client-extra.jar` 里**。缺了它，凡是引用 `#minecraft:` 子标签的 tag 都无法比较（第一版 check C 因此报出 7 条假的"内容变少"） |
| `.refs/neoforge-21.1.249-universal.jar` | 1.21.1 的 NeoForge 词表（`c:` + `neoforge:`） |
| `build/moddev/artifacts/neoforge-21.1.249-client-extra-aka-minecraft-resources.jar` | **原版 1.21.1 的 551 个 tag 只在这里**；`merged.jar` 里只有 NeoForge 自己那 12 个 `minecraft:` tag |
| `需要移植的mod/ScorchedGuns-0.5.5-1.20.1.jar` | 0.5.5 自己的 tag 树 |
| `src/main/resources` | 本移植当前发货的 tag 树 |
| `libs/*.jar` | 10 个联动 jar 提供的 tag（Create/IE/Mekanism/FD 等） |

## 判定规则

* **A 可达性**：每个"发货或引用"的 tag 必须由 NeoForge、原版、某个 `libs/` jar 或本模组自己定义；
  否则它只能是空的。`GHOST` = 谁也不定义。
* **B 改名**：`forge:`/`neoforge:` 的 tag，若精确同名不存在，但存在**同词干变体**
  （`c:gunpowders` 之于 `c:gunpowder`、`c:glass_blocks` 之于 `c:glass`），判为改名滑落。
* **C 内容**：把两侧各自的完整词表合起来（加载器 + 本模组），**递归展开 `#` 引用**后比较
  两侧解析出的物品集合。只报"少了东西"——多出来的条目是 NeoForge 的事，不是回归。
  唯一需要人工指定的改名表是 `STEM`（`glass`→`glass_blocks`、`gunpowder`→`gunpowders`），
  因为它是整套家族换了词干。
* **required**：只检查 item/block tag。其它注册表（enchantment/entity_type/painting_variant…）
  的 id **不是资源文件**，拿物品资源去比对会误报（第一版这样报出 60 条假警），故跳过并计数。

## 已知边界

* item id 的"存在性"用的是**有没有模型/blockstate 资源**（原版 client-extra + 本模组 + libs）。
  原版少数没有独立模型的物品列在 `ASSETLESS_VANILLA` 里；判断不了的宁可不报。
* 网络 jar 里的 `maven.neoforged.net` 版本升级后，`.refs/` 里的两个 jar 需要手工更新。
