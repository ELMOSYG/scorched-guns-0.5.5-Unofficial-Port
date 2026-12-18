1.2.5 更新

修复
- Fancy Tab Sections 蓝图分类：把 `kiln_gun` 从深暗（Deep Dark）分类移到边疆（Frontier）分类。边疆蓝图页面把 `kiln_gun` 列为 lore-only 条目（`BlueprintScreen.LORE_ONLY_ITEMS`，没有枪械台配方），之前按“Sculk 袭击掉落”推断归到深暗是错的。
  - 边疆：10 → 11 把（现在含 kiln_gun）。
  - 深暗：5 → 4 把（whispers、echoes_2、sculk_resonator、forlorn_hope）。
- 重新按枪械台配方的 `blueprint` 原料 + 蓝图页面的 lore-only 条目核对枪械页全部 140 把枪：现为 0 处不一致。另外 5 把没有普通进度文件映射的枪（scrapper → 锈岭、iron_javelin → 联邦、raygun → 末地、blasphemy / super_shotgun → 猪灵）本来就与蓝图页面一致，未改。
