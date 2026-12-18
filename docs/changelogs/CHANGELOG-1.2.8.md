1.2.8 更新

- 修复 Viventrum 的原版（非 GeoLib）头盔渲染两次：`ViventrumRenderer.renderVanillaHelmet` 之前同时画了
  `PLAYER_OUTER_ARMOR.head` 和 `PLAYER_INNER_ARMOR.head` 两个模型（都用 `_layer_1` 贴图），所以外盔一层、
  内盔一层叠在一起。现在只渲染一次外盔模型 `helmetOuterModel.renderToBuffer(...)`（含 `hat` 部件），
  与原版 `HumanoidArmorLayer` 对 HEAD 的做法一致（原版只有 LEGS 才用内盔模型 `PLAYER_INNER_ARMOR`）。
- 保留原有 `renderGeoHelmet`（GeoLib 头盔）与 `BlockItem` 头颅路径不变；没有改头盔贴图/缩放/位置参数
  （`scale 1.05`、`translate(0, 0.1, 0)`）。
- 来源：官方 0.5.5 的 ViventrumRenderer 只画了一次 `PLAYER_INNER_ARMOR`；移植版为了修“头盔看起来空心”
  补画外层时没有把内层去掉，才变成两层。本次改成只画外层一次。
