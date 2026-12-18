1.2.3 更新

新增
- 可选客户端联动：安装 Fancy Tab Sections（`fancytabsections` ≥ 6.2.1）后，Scorched Guns 创造模式枪械页的 140 把枪会按蓝图流派分为 12 个可折叠分类：古典 12、边疆 10、锈岭 11、联邦 18、巨鲸 7、扫荡 12、阿斯加里安 21、COG 21、猪灵 7、深暗 5、末地 6、赤焦 10。每把枪仍保留满弹匣 NBT，与原平铺列表一致。
- 分类标题直接复用现有蓝图物品名，并显示对应蓝图图标；FTS 自带的索引跳转/折叠功能可用。
- 分类顺序沿用原标签页中各蓝图流派的先后；分类内枪械保持原有顺序。

说明
- Fancy Tab Sections 是可选前置，声明为客户端可选依赖。没装 FTS 时保持原来的平铺列表不变；服务端不需要 FTS（注册带 `isLoaded("fancytabsections") && Dist.CLIENT` 保护）。
- FTS 的机制是：给某个标签页注册 section 后会替换其整个 display-items 生成器，所以 `FancyTabSectionsCompat` 重新登记了全部 140 把枪。除了 134 把在枪械台进度文件里写明蓝图的枪之外，另外 6 把没有对应进度文件的枪按配方/标签/袭击数据归类：scrapper → 锈岭，iron_javelin → 联邦，raygun → 末地，super_shotgun → 猪灵，blasphemy → 猪灵，kiln_gun → 深暗（Sculk 袭击掉落，无蓝图配方）。
  - 修正（1.2.5）：kiln_gun 属于边疆，不是深暗；边疆蓝图页面把它列为 lore-only 条目。详见 CHANGELOG-1.2.5。边疆 11 / 深暗 4。
- ExoSuit 蓝图解锁的是护甲而不是枪，因此没有 ExoSuit 枪械分类。
