
## Modular Golems（傀儡装配）：能持枪射击，但没有专门的枪械 AI

人形傀儡可以拿枪、可以开火，走的是本模组给普通枪手怪物的原生枪械 AI。问题只出在节奏上：自动武器也会打三发左右停一下，再继续。

原因是傀儡的远程攻击还是它自己的 `RangedAttackGoal` 那一套，调用 `MobGunFire` 时按“一次远程攻击”计，不会进入玩家的连发/换弹流程；这是预期内的表现，不算坏档。

优先级：低。当前状态可用，等有空做傀儡专用 AI（或给它挂一个 `GuardGunAttackGoal` 那样的 goal）时再处理；在那之前不建议单独为它打补丁，容易和傀儡自身的战斗目标打架。

对外的统一回复（英文）：

> Modular Golems currently uses the vanilla gunner AI, which behaves as intended. I may add dedicated
> compatibility for it in a later update.

中文：

> 目前它使用的是原生枪手 AI，按预期运行，后续我可能会考虑添加相关联动。
