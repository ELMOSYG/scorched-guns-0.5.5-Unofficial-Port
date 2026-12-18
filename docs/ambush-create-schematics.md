# AMBUSH 载具 → Create 蓝图（直接可用）

结论：**不需要格式转换**。AMBUSH 的载具本来就是原版 `StructureTemplate` NBT（gzip、`size`/`palette`/`blocks`/`entities`/
`DataVersion`）；Create 6.0.10 的 `.nbt` 蓝图也用同一个格式：`SchematicExport.saveSchematic` 用
`StructureTemplate.save(...)` 写文件，`SchematicItem.loadSchematic` 从 `schematics/` 读 `.nbt` 后直接调用
`StructureTemplate.load(...)`。

## 已做的转换（其实是复制）

从 `ambush-1.1.10-hotfix.jar` 的 `data/ambush/structure/*.nbt` 全部 110 个模板（覆盖 980,307 字节）复制到客户端：

```
D:\MCJAVA\.minecraft\versions\1.21.1-NeoForge_21.1.265\schematics\ambush_<模板名>.nbt
```

（加 `ambush_` 前缀，避免与已有的 `平地.nbt` / `炼油厂.nbt` 混在一起。）

## 怎么在游戏里拿到蓝图

1. 拿一张 **Empty Schematic**（空蓝图）和 **Schematic Table**（蓝图台）——Create 6.0.10。
2. 放下蓝图台，打开界面，把空蓝图放进左边槽。
3. 在名字列表里滚动选择 `ambush_<模板>.nbt`（列表读取的是 `schematics` 根目录下的 `.nbt`，不递归子目录），
   确认后就会得到一张写好的 **Schematic**（机械动力蓝图）。之后可用蓝图加农炮 / 直接放置等方式使用。
4. 多人服：客户端放进 `schematics/` 后照常在蓝图台选择并上传；服务端会存到 `schematics/uploaded/<owner>/`。

> 没在本次会话里真的打开游戏 UI 试读（都是文件/源码级核对）；格式、路径、读取函数已逐项核对，应该会直接出现在蓝图台列表里。
> 若列表里没出现，重启一次游戏再开蓝图台；若载入报错请把报错发我。

## 水上载具对应模板

6 个 water profile 的 `template`（均已复制成 `ambush_<name>.nbt`）：

| profile | 模板文件 |
|---|---|
| `ambush:redsail_earliest` | `ambush_redsail_earliest.nbt` |
| `ambush:redsail_medium` | `ambush_redsail_medium.nbt` |
| `ambush:redsail_small` | `ambush_redsail_small.nbt` |
| `ambush:redsail_tiniest` | `ambush_redsail_tiniest.nbt` |
| `ambush:redsail_tiny` | `ambush_redsail_tiny.nbt` |
| `ambush:villager_artillery_boat` | `ambush_villager_artillery_boat.nbt` |

含 boat 的遭遇还用到的其它模板：`ambush_cast_iron_frigate.nbt`、`ambush_evokertinybroadsideboat.nbt`、
`ambush_illager_broadside_boat.nbt`、`ambush_pillagerfishingboat1_1_4.nbt`、
`ambush_tinyautocannonpillagermotorboat.nbt`；红帆船队里的 `ambush_redsail_airship_small.nbt` 是飞艇成员。

## 注意

- **蓝图只是静态建筑**：Create 蓝图会放回方块、方块实体和（模板里带的）实体；它**不会**重建 AMBUSH 的 Sable 子层、
  航行 AI、自动索敌/开火与整套装配逻辑。想在生存里当"AMBUSH 船"开，仍需用 Sable / Aeronautics 的装配工具
  把建筑重新变成物理结构，或直接让 AMBUSH 自己刷船。
- 模板的 palette 涉及这些命名空间：`aeronautics`、`create`、`createbigcannons`、`minecraft`、`offroad`、`simulated`。
  你和要拿蓝图去建的人都需要装对应的 mod；只拿蓝图文件给别人、缺 mod 时方块会缺。
- 110 个模板是全部载具（水上/飞艇/地面及变体）；蓝图台列表会变长，不想要的删掉对应 `ambush_*.nbt` 即可。
- 模板本身没有 `structure_void`，没有需要额外清洗的方块；实体的 NBT 也原样保留（船员、座位等）。
