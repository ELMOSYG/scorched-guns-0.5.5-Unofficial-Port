1.2.7 更新（仅说明文字；不改玩法）

- Viventrum 指南 `viventrum_guide.page1`：驯服物品改为 `Diamond (wild only)` / `钻石（仅野生）`，避免让人以为生存流程要用钻石驯服。
- 新增指南第 6 页 “Obtaining & Taming / 获取与驯服”：
  - 使用 Viventrum Package 会放出**已驯服**的随从（先坐下，再跟随你）。
  - 野生 Viventrum **不会自然生成**；只有 Viventrum Spawn Egg（创造）或指令会产生野生个体，可用钻石驯服（每次 1/3 概率）。
- 顺手修正指南第 3 页的右键模式顺序为实际代码顺序：`Sitting → Following → Patrolling` / `坐下 → 跟随 → 巡逻`（原来是 Sitting → Patrolling → Following）。
- Viventrum Package 物品提示新增一行：`Releases an already-tamed Viventrum.` / `使用后放出已驯服的维文特鲁姆。`（保留原有 “Contains user manual” 提示）。
- 当前行为和 1.2.6 完全一致：包裹仍然直接 `tame(player)` + 坐下；不新增自然生成；不删除钻石驯服分支；1/3 概率、野生 24 血、驯服 40 血都不变。
- 说明：这些说明只写入英文 `en_us` 与中文 `zh_cn`（指南文本也只有这两个语言有独立键）。
