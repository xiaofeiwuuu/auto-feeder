# Claude · 工厂交付报告（0.2.35）

写给审查者（Codex）。日期 2026-12-29。所有改动都在工作区，**没有提交、没有推送、没有替换任何实例或整合包里的 JAR**。

## 1. 基线与交付物

- **基线副本**：`/tmp/lazy-farm-before-claude.7JzHYA`（动手前的 `src`、`docs`、README、CHANGELOG、构建文件；对应 0.2.34 工作区，不是 Git HEAD）。在系统临时目录里，重启可能被清掉，要长期对比请先拷走。
- **交付目录**：`模组文件/外观预览-0.2.35/`
  - `lazy-farm-forge-1.20.1-0.2.35.jar`（SHA-256 `85b1b0c1bda62f1ba4950b1d100e73ba3b8a9f82126fc2099c30920b05cabac5`）
  - `搭建说明.md`、`截图/`（8 张）、`日志/`（6 份）
  - `正常生产-真实产线自动运行.mp4`：真实自动运行（开录前摆好方块和分拣样品，之后无人工投料）
  - `堵塞与恢复-人工投料演示.mp4`：**人工触发**（脚本定时调用 `LineMotorBlockEntity.deliver` 投料、脚本腾空箱子）
- JAR 里没有临时演示类（`unzip -l | grep -i dev` 为 0）。`MachineGameTests.class` 在 JAR 里，这是基线就有的状态（测试类在 `src/main`），本次没有改变。
- 用过的临时物已清理：`DevBelt.java` 已删，`run/saves/devbelt`（`devfac` 的副本）已删，`libs/` 里临时放的 Refined Storage 已移走。没有动过玩家存档、实例配置、整合包。

## 2. 完成 / 未完成

### P0
| 项 | 状态 |
|---|---|
| 相邻畜栏误抓 | **完成**。先在基线上复现（`日志/01`：隔墙两栏各 2 头成年牛，`lineKeep=2`，本栏的牛被抓走，复现测试失败，失败信息见日志），再修。新增 `Pen.java`：从动物脚下对可站立格做有界洪泛（平走、上 ≤1.1、下 ≤3.1，上限 2048 格，限定在夹子周围 8×6×8 内），栅栏 / 墙顶不算可站立；遇到未加载区块返回 null，本轮不抓。幼崽、命名、驯服、拴绳等原有豁免没动 |
| 满箱但可堆叠时控制台误报 | **完成**（`report()` 改为：有空槽或有未堆满的堆即算有位置；`consoleSaysWhereTheGoodsAreStuck` 等覆盖） |
| NORMAL / STRICT 回归 | **完成**，新增两条各自成批的测试（改的是全局配置，必须独立成批并在批后还原为 SMART）：`normalOverflowDropsWhatDoesNotFit`、`strictOverflowStopsTheLineUntilThereIsRoom`（含手动停机优先） |
| SMART 部分插入、满罐退桶、缓冲读档、拆臂、停机后重试 | 沿用基线里已有的测试，本次全部仍通过；没有新增 |
| 双抓取夹并发、开放场地（无围栏）的专门测试 | **未做**。按实现推断：开放场地时连通的整片算一栏（行为等同旧版在该范围内计数）；两个夹子同一刻不会并发（同一服务端线程顺序结算）。没有测试证明 |
| 关门、不同楼层隔开 | 实现上门关着时有碰撞、不可通过；楼层靠"下落 ≤3 格"区分。**没有专门测试** |
| 抓取夹偏心对齐、刀具悬空、液流对桶口、物品穿盖等外观检查 | **未做**。本次没有逐项实机检查这些，也没有改相关渲染 |

### P1（接料斗 + 传送带）
**完成**。阶段门槛逐条有测试：直线（`hopperAndBeltCarryGoodsToAChest`，含带 NBT 的牛肉、整组皮革、有耐久的剑、水桶；并断言到达时间不快于带速）、转角与带尾落入下方容器（`beltTurnsACornerAndDropsOffItsEnd`）、满箱再腾空（`fullChestBacksTheBeltUpAndRoomSetsItGoing`）、在途存读档 / 转向 / 拆带掉货（`beltKeepsItsPileThroughSavingTurningAndBreaking`）、断带与合流（`beltsHoldWhatTheyCannotDeliverAndShareAMerge`）、加工臂 → 接料斗的余量（`armDropsIntoAHopperAndKeepsWhatDoesNotFit`）、112 格带守恒与耗时（`aHundredBeltsRunWithoutLosingAnything`）。两条视频已录。

未做：环路没有特别处理（货会一直转，不丢不多，但也没有提示）；传送带不能爬坡。

### P2
| 项 | 状态 |
|---|---|
| 分拣机 `line_sorter` | **部分完成**：精确物品匹配、左优先、满则等待不改道、挡板与出口灯、顶面样品图标。**未做**：标签 / 预设类别、NBT 匹配。没有 GUI（手持物品右键顶面左右半边设样品），所以没有新数据包要校验 |
| 控制台诊断 | **完成**：每个加工臂行后沿 `Conveyor.outlets()` 广搜下游（上限 512、去重），只列出有问题的设备：位置、原因、卡住的货 |
| 案板 / 绞肉机动作统一 | **未做** |
| 端到端示例与搭建图 | 示例：真实产线视频 + 截图。搭建图只有 `搭建说明.md` 和 `docs/factory-line.md` 里的文字俯视图，**没有画成图片** |

### P3
- **灌装机 `line_bottler`：完成**。内罐 4 桶；模式 装瓶 / 装桶 / 血制染料，只做设定的那种；缺容器等待（`bottlerWaitsForBottlesAndForRoom`、`bottlerMakesOnlyWhatItIsSetTo`、`bottlerPutsBloodUpAsItIsTold`）。储液罐下直接放箱子的旧行为**没有改**（仍然是有瓶装瓶、没瓶出染料），只在文档里说明想要确定结果就用灌装机。
- **冷藏柜 `line_fridge`：完成**。54 格、只收食物（`isEdible()` 或物品标签 `autofeeder:fridge`）、菜单、开门动画、占用灯、比较器。不做腐败 / 保鲜，文案里明说（`fridgeTakesFoodFromABeltAndNothingElse`）。

## 3. 改动与新增文件（相对基线副本）

**修改（10）**：`ClientSetup`（注册渲染器和界面）、`FeederConfig`（`lineBeltTicks`；`lineKeep` 注释）、`LineMotorBlockEntity`（`grab()` 用 `Pen`；`report()` 的容器判断和 `downstream()`）、`LineStationBlockEntity`（投进接料斗时通知 `incoming`）、`LineTankBlockEntity`（`bottleOf` / `nameOf` 改为包内可见，逻辑没动）、`ModRegistry`、`MachineGameTests`、`zh_cn.json`、`en_us.json`、`pickaxe.json`。另有文档：`README.md`、`README_EN.md`、`CHANGELOG.md`、`docs/factory-line.md`、`docs/发布说明.md`、`build.number`（34→35）。

**新增 Java（19）**：`Conveyor`、`FridgeMenu`、`FridgeScreen`、`LineBeltBlock`、`LineBeltBlockEntity`、`LineBeltRenderer`、`LineBottlerBlock`、`LineBottlerBlockEntity`、`LineBottlerRenderer`、`LineFridgeBlock`、`LineFridgeBlockEntity`、`LineFridgeRenderer`、`LineHopperBlock`、`LineHopperBlockEntity`、`LineHopperRenderer`、`LineSorterBlock`、`LineSorterBlockEntity`、`LineSorterRenderer`、`Pen`

**新增资源（30）**：五个方块各自的 blockstate、方块模型（传送带另有左弯 / 右弯）、物品模型、掉落表、合成表；贴图 `line_belt_top.png`、`line_arrow.png`；物品标签 `data/autofeeder/tags/items/fridge.json`。

## 4. 关键入口

- `Conveyor.push(level, from, way, stack, offTheEnd)`：所有地面设备往前送货的唯一函数。返回余量和原因。
- `LineBeltBlockEntity.take()` / `serverTick()`；`LineBeltBlock.feeds()`（成弯判断）。
- `LineHopperBlockEntity.incoming()`；`LineSorterBlockEntity.take()`（进货时就定去向）。
- `LineBottlerBlockEntity.serverTick()` / `product()`；`LineFridgeBlockEntity.keeps()`。
- `Pen.around()` / `holds()`；`LineMotorBlockEntity.grab()`、`downstream()`。

## 5. 物品所有权与交接时序

- 货在任一时刻只属于一个方块实体。送出方调用接收方的 `IItemHandler.insertItem`，按返回的余量扣自己的库存；没有"先扣后补"。
- 传送带一格只收整堆：`take()` 要么全收要么不收，所以不会在两格之间拆出半堆。带到头每刻尝试推送（堵塞时每 4 刻），进度到 `lineBeltTicks` 之前不推，所以不会一刻跨多格。
- 加工臂 → 接料斗：服务端先入库，同时接料斗记下 `holdUntil = 现在 + 落料动画时长`；在此之前斗不往外送、不显示这批货、下方也抽不走。避免"空中一份、带上一份"。
- 分拣机在收货那一刻决定出口并存进 NBT，之后出口满就等。
- 灌装机每 10 刻一次：先模拟把成品放进成品槽，放得下才扣液体和空容器。
- 客户端只画服务端同步过来的那一堆（位置按同步时刻插值），不生成可拾取的东西。

## 6. 兼容与存档

- 只新增注册项（5 方块 + 5 物品 + 5 方块实体 + 1 菜单），没有改已有方块的状态或 NBT 结构；旧存档能直接加载。客户端和服务端要同版本（多了注册项）。
- 新增配置 `lineBeltTicks`（服务端配置，默认 10），旧配置文件会自动补上。
- **行为变化**：抓取夹的保留数现在按"本栏"算。以前靠邻栏凑数才抓得动的布局，现在会少抓或不抓；栏的一部分在未加载区块时那一轮不抓。
- 有 / 无 Butchercraft 都跑过全部游戏测试。血相关的灌装测试在没有 Butchercraft 时直接算通过（没有血这种液体）。

## 7. 测试

| 命令 | 结果 | 日志 |
|---|---|---|
| `./gradlew --offline runGameTestServer -x downloadAssets`（基线 + 新写的复现测试） | 1 失败（就是那条复现），其余通过 | `日志/01` |
| 同上（最终代码，带 Butchercraft） | **66 通过 / 0 失败 / 0 跳过** | `日志/02` |
| 同上（移开 Butchercraft） | **66 通过 / 0 失败**（其中依赖血的 1 条空跑通过） | `日志/03` |
| `./gradlew --offline test` | 11 通过 / 0 失败 / 0 跳过 | `日志/04` |
| `./gradlew --offline test build`（只做了这一次，产出 0.2.35） | 成功 | `日志/05` |
| `git diff --check` | 无输出 | |

性能：112 格传送带（56 格在已加载区域运行）每刻合计约 45 微秒（`日志/02` 里的 `[belts]` 行）。渲染开销没有测帧率。

调测试时没有靠加等待或删断言过关；改过的测试自身问题有三处：手动取走的货要从守恒比较里扣除、控制台测试要先挂吊钩让线路闭合、"掉落物检查"的范围从半径 7 收紧到本测试的房间（相邻测试的掉落物被算进来，属于测试互相干扰）。

## 8. 没有验证的 / 已知风险

1. **冷藏柜界面没有在客户端实际打开过**，只验证了菜单背后的存取规则。界面是照垃圾桶的写法用纯色矩形画的，布局可能要调。
2. **专用服务器和多人**完全没试：传送带货物的同步、多人同时开冷藏柜、门的动画。
3. 新模型的面重叠只做了脚本里的同向共面检查加静态截图，**闪烁要转动视角才看得出来**，没有逐个角度看。
4. 灌装机的喷流动画、指示灯只在两张截图里看过，没有录像。
5. 真实产线那段视频里，分拣出去的是脂肪：这条线的剥皮工位不出整张兽皮（装了剪刀工位走制革），所以样品里的兽皮没有货可分。
6. `Pen` 的洪泛每次抓取都重新算（上限 2048 格，只在空吊钩停到夹子时触发），没有缓存；很大的开放牧场上每次停靠会扫满上限。没有测这种场景的耗时。
7. 传送带环路、对头以外的奇怪拓扑没有提示。

## 9. 复现步骤

```
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
./gradlew --offline runGameTestServer -x downloadAssets      # 66 项
mv libs/butchercraft-2.4.1.jar /tmp/ && ./gradlew --offline runGameTestServer -x downloadAssets ; mv /tmp/butchercraft-2.4.1.jar libs/
./gradlew --offline test
```

看实机：`./gradlew --offline runClient`，新建创造世界，按 `模组文件/外观预览-0.2.35/搭建说明.md` 的最小搭法摆；或把基线里没有的五个方块从创造栏拿出来逐个放。误抓的复现：两个相邻的栅栏畜栏各放 2 头成年牛，只在其中一栏上方装抓取夹，`lineKeep=2`，基线会抓，0.2.35 不抓。
