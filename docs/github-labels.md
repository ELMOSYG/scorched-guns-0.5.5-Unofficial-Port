# GitHub 标签方案

给 issues 用的最小可用集合。前缀分组比把颜色堆满更好用：`type` 用 GitHub 自带的、`area:` 表示模组系统、
`compat:` 表示联动的第三方 mod、`status` 表示处理进度。

## 1. 核心标签（先建这些，约 20 个）

| 标签 | 颜色 | 说明 |
|---|---|---|
| `bug` | `d73a4a` | 行为不符合预期 |
| `crash` | `b60205` | 直接崩溃 / 启动失败 |
| `enhancement` | `a2eeef` | 对现有功能的改进 |
| `addon` | `ededed` | 附属 / 第三方内容的问题 |
| `question` | `d876e3` | 用法、配置疑问 |
| `documentation` | `0075ca` | 文档、页面、翻译 |
| `needs-info` | `fbca04` | 缺版本、日志、复现步骤，等作者补充 |
| `needs-repro` | `f9d0c4` | 无法复现，需要稳定触发方式 |
| `confirmed` | `0e8a16` | 已在本机复现 |
| `in-progress` | `1d76db` | 正在处理 |
| `fixed-in-next` | `c2e0c6` | 已修，等下一版 |
| `wontfix` | `ffffff` | 不打算改（写清理由） |
| `priority: high` | `b60205` | 崩档、存档损坏、大范围不可玩 |
| `priority: medium` | `fbca04` | 影响体验但有绕法 |
| `priority: low` | `c5def5` | 边角问题、纯观感 |
| `area:guns` | `fef2c0` | 枪械、配件、数值 |
| `area:raids` | `fef2c0` | 袭击、COG、枪手怪 |
| `area:rendering` | `d4c5f9` | 模型、动画、粒子、光影 |
| `compat:sable` | `bfdadc` | Sable 物理结构相关 |
| `compat:create` | `bfdadc` | Create 及其附属的配方/产线 |
| `side:client` | `c2e0c6` | 只在客户端出现 |
| `side:server` | `c2e0c6` | 只在服务端出现 |

## 2. 按需再加的组

`area:` 细分：`area:ammo`、`area:turrets`、`area:machines`、`area:blueprints`、`area:exosuit`、
`area:networking`、`area:config`、`area:localization`、`area:performance`。

`compat:` 细分：`compat:jei`、`compat:maid`、`compat:guard-villagers`、`compat:spartan-shields`、
`compat:modular-golems`、`compat:ironslib`、`compat:shaders`（光影与 EMF）。

状态补充：`blocked`（`5319e7`，等上游或等别的 mod）、`duplicate`（`cfd3d7`）、`invalid`（`e4e669`）、
`good first issue`（`7057ff`）、`help wanted`（`008672`）。

## 3. 命名与颜色约定

- 前缀只用在**分组**上：`priority:`、`area:`、`compat:`、`side:`；类型标签保持 GitHub 默认名字，方便搜索。
- 说明控制在 80 字符以内，一句话说清「什么情况打这个标签」。
- 颜色按组分配：红=崩溃/高优先，黄=待补信息，绿=已确认/已修，蓝=进行中，紫=渲染，青=兼容，灰=附属。
- 一个 issue 建议只打 1 个类型 + 1 个 area + 1 个 priority；`compat:` 可以多个。

## 4. 一键创建

见 `tools/setup_github_labels.ps1`（需要先装 `gh` 并登录，`gh auth login`）。脚本对已存在的标签用
`--force` 覆盖颜色和描述，重复执行不会报错。

```powershell
pwsh tools/setup_github_labels.ps1                  # 核心标签
pwsh tools/setup_github_labels.ps1 -All             # 连按需组一起建
```

## 5. 当前状态

核心 22 个标签已于 2026-12-10 通过 `tools/setup_github_labels.ps1` 建在
ELMOSYG/scorched-guns-0.5.5-Unofficial-Port 上（另有一批按需组尚未创建，用 `-All` 补）。

仓库里原有的 `bugs`（红色、无描述）与新的 `bug` 重复，建议在网页的 Labels 页面删掉 `bugs`，issue 统一用 `bug`。
