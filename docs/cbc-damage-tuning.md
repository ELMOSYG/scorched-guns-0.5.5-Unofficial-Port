# Create Big Cannons 伤害调整（KubeJS 数据包覆写）

玩家反馈 CBC 的火炮/机炮数值有点夸张。CBC 的**实体伤害没有配置倍率**；`createbigcannons-server.toml`
只有弹丸对 Sable 物理结构的冲击力、方块破坏限制（`damageRestriction`）等，真正的伤害在数据包 JSON 里：

- 路径：`data/createbigcannons/munition_properties/projectiles/<entity>.json`
- 关键字段：`entity_damage`（直击实体伤害）、`entity_damaging_explosive_power`（爆炸对实体的强度）、
  `block_damaging_explosive_power`（爆炸破坏方块的强度；未改）
- 爆炸对实体：中心伤害约 `14 × power + 1`，半径约 `2 × power`（`CustomExplosion.CustomDamageCalculator`）。
  例如 HE shell 的 entity power 12 → 中心约 169、半径 24；改到 4 → 中心约 57、半径 8（和 TNT 同级）。

## 已应用的覆写（15 个文件）

文件放在客户端 `kubejs/data/createbigcannons/munition_properties/projectiles/` 与
`E:\Server\kubejs\data/...` 同名路径（KubeJS 的 `kubejs/data` 数据包；实测覆写生效）。

| 弹丸 entity | 用途 | entity_damage | entity 爆炸 power | block 爆炸 power |
|---|---|---:|---:|---:|
| `he_shell` | HE 榴弹 | 30 → 15 | 12 → 4 | 8（不变） |
| `ap_shell` | AP 穿甲弹 | 50 → 25 | 7 → 3 | 5（不变） |
| `ap_shot` | AP 实心弹 | 50 → 25 | — | — |
| `shot` | 实心弹 | 30 → 15 | — | — |
| `shrapnel_shell` | 霰弹（空爆） | 30 → 15 | 3 → 1.5 | 2（不变） |
| `drop_mortar_shell` | 迫击炮弹 | 20 → 10 | 6 → 2.5 | 2（不变） |
| `mortar_stone` | 迫击石 | 50 → 25 | 4 → 2 | 4（不变，改为分字段） |
| `fluid_shell` | 流体弹 | 30 → 15 | 3 → 1.5 | 2（不变） |
| `smoke_shell` | 烟雾弹直击 | 30 → 15 | — | — |
| `ap_autocannon` | AP 机炮弹 | 14 → 7 | — | — |
| `flak_autocannon` | 高射机炮弹 | 10 → 5 | 2.5 → 1 | 1（不变） |
| `machine_gun_bullet` | 机枪弹 | 8 → 4 | — | — |
| `flak_burst` | 高射破片 | 6 → 3 | — | — |
| `shrapnel_burst` | 霰弹破片 | 8 → 4 | — | — |
| `grapeshot_burst` | 葡萄弹弹丸 | 15 → 7.5 | — | — |

连带效果（未改数量字段，只把每颗伤害减半）：
- `shrapnel_shell` 的 50 颗破片：每颗 8 → 4（满命中最多 400 → 200）
- `flak_autocannon` 的 15 颗破片：6 → 3（满命中最多 90 → 45）
- `bag_of_grapeshot` 的 25 颗葡萄弹：15 → 7.5（满命中最多 375 → 187.5）

**未改**：`traffic_cone`（100，整活物品）、`bag_of_grapeshot`（只有 spread/count）、`fluid_blob_burst`（0）。
`penetration`、`toughness`、`ignores_entity_armor`、`knockback`、`block_damaging_explosive_power` 均保持原值；
只想减少对实体伤害、不改变拆方块的手感。若也要少拆方块，改对应 `block_damaging_explosive_power`
（或 CBC 配置 `[munitions] damageRestriction = "NO_DAMAGE"` / `"NO_EXPLOSIVE_DAMAGE"`）。

## 验证

临时服（1.2.4 + KubeJS + JEI，测试后删除临时脚本）里用 KubeJS 读取 CBC 已加载的
`CBCMunitionPropertiesHandlers`：
- `he_shell`: `entity_damage=15 entity_explosion=4 block_explosion=8`
- `ap_shell`: `entity_damage=25 entity_explosion=3 block_explosion=5`
- `ap_autocannon`: `entity_damage=7`
- `machine_gun_bullet`: `entity_damage=4`
- KubeJS 启动日志：`Validated 16 files in kubejs/data/`（原有 1 + 新增 15）。

## 调整 / 撤销

- 改某个弹丸：编辑对应 JSON 的 `entity_damage` / `entity_damaging_explosive_power`，然后
  **重启服务器/重进单人世界**（或 `/reload`；CBC 的属性会重新载入并同步客户端）。
- 撤销：删掉 `kubejs/data/createbigcannons/munition_properties/projectiles/` 下这 15 个文件并重启/`/reload`。
- 想整体再降/升一档，告诉我要乘的系数，我可以批量重算并保留原值表。
- 多人服必须由**服务端**提供这份 `kubejs/data`（客户端的数据包不能替服务端决定伤害）；
  该目录已同步到 `E:\Server\kubejs\data/`。
