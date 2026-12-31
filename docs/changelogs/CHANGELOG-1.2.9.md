1.2.9 更新

变更
- 新增可选配置 blueprintOnlyProgression（默认开启）：枪械进度只由玩家获取的蓝图提升，不再因为拾取、合成或携带枪械本身而提升等级；设为 false 可恢复原来的枪械检测。
- 蓝图模式会按 antique→antique_blueprint、copper→copper_blueprint 等对应关系识别 12 个枪械等级（exo_suit_blueprint 不参与）；登录、关闭容器和合成时会检查主背包与副手的蓝图。已有进度不会回退。
