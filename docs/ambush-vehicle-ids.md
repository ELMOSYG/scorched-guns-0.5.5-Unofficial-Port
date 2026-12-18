# AMBUSH 载具 ID 速查（ambush 1.1.10-hotfix）

AMBUSH 没有为载具注册独立实体 ID；载具是 `data/ambush/ambush_ship_profiles/*.json` 定义的
Sable 结构，按 `placement` / `type` 分水上、空中、地面。"ship" 只是这一整类 profile 的目录名
（`ambush_ship_profiles`）、`ship_ai`、`ship_name` 等通用字段，**不表示水上**。

## 1. 载具类型（`/ambush admin vessel <type>`、`VesselTypes.NAMES`）

| 类型 ID | 含义 | 对应 profile `type` |
|---|---|---|
| `car` | 地面载具 | `sable_car` |
| `boat` | **水上载具** | `sable_boat` |
| `airship` | 飞艇 / 飞行器 | `sable_structure` |
| `structure` | 微型/普通结构 | `micro_structure` / `structure` |

没有 `ship` 这个类型。禁用/启用：`/ambush admin vessel boat disable` / `enable`。

## 2. 水上 ship profile（6 个，全部 `type: sable_boat`、`placement: water`）

| profile ID | 显示名 | 阵营 |
|---|---|---|
| `ambush:redsail_earliest` | Redsail Earliest | illager |
| `ambush:redsail_tiniest` | Redsail Tiniest | illager |
| `ambush:redsail_tiny` | Redsail Tiny | illager |
| `ambush:redsail_small` | Redsail Small | illager |
| `ambush:redsail_medium` | Redsail Medium | illager |
| `ambush:villager_artillery_boat` | Villager Artillery Boat | villager |

43 个 profile 的 `placement` 统计：water 6、air 27、surface 10。按 `ship` 名字筛选会误收大量飞艇，例如
`cast_iron_interceptor_ship`、`cast_iron_medium_ship`、`cast_iron_raider_ship`、`illager_patrol_airship`
（显示名 Illager Patrol Ship）、`redsail_airship_small`（显示名 Redsail Small Ship）、`skelly_twincannon`
等全是 `placement: air` / `type: sable_structure`。正确的过滤条件是 `placement == "water"` 或
`type == "sable_boat"`（即 `VesselTypes` 里的 `boat`）。

## 3. 含水上载具的 ambush 遭遇 ID（`/ambush <id>`）

文件在 `data/ambush/ambushes/_*.json`，内部 ID 带前导下划线（`ambush:_...`）；命令里可直接写短名。

纯水上（12 个）：
`_boat_evoker_tiny_broadside_boat`、`_cast_iron_frigate_boat`、`_illager_broadside_boat`、
`_pillager_fishing_boat`、`_pillager_forward_autocannon_boat`、`_redsail_earliest_boat`、
`_redsail_medium_boat`、`_redsail_signal_cutter_boat`、`_redsail_small_boat`、`_redsail_tiniest_boat`、
`_redsail_tiny_boat`、`_villager_artillery_boat`。

混合（含 boat，但同时各带 1 个 `ambush:redsail_airship_small` 飞艇成员；`VesselTypes.primary` 为
`{boat, airship}`）：
- `_redsail_boat_fleet`（Redsail Boat Fleet）—— 虽然叫 Boat Fleet，成员里有 `ambush:redsail_airship_small`
- `_redsail_artillery_battle`（Artillery Boat at Red Sail Sound）—— 同一支红帆船队 + 村民炮艇

所以：如果要"纯水上"的遭遇，从上面 12 个里选；如果按 `boat` 类型启用/禁用，则这 14 个都受 `boat` 开关影响。
