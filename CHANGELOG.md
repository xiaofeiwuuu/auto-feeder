# 更新日志 / Changelog

## 0.2 — 改名为懒人农场 / Renamed to Lazy Farm

- 0.2.46：**孵化箱**（新方块，占地 2×2、一格高）——放进去的鸡蛋每个都孵出小鸡。一次同时孵 8 个，每个默认 5 分钟，其余排队（最多 64 个）；小鸡从敞开的正面出来。手放，或用漏斗、传送带接在放置时点的那一格，接在鸡窝集蛋机后面就是全自动；漏斗不会把蛋吸走。范围内的鸡达到上限（默认 24 只）或正面被挡住时，孵好的蛋留在壳里等。新配置 `incubatorSeconds`、`incubatorMaxChickens`。合成：木板 4、灯笼、玻璃 2、干草块、铜锭。 / Incubator (new block, 2x2 and one high): every egg put in hatches, eight at a time; fed by hand, hopper or belt; it waits while its front is blocked or enough chickens are around.
- 0.2.46：**食物槽里看得到放的是什么**——不再一律是一堆黄色干草：放胡萝卜就是胡萝卜，放种子就是种子，别的模组的食物也一样；放得越多摆得越多，几种混着放时每种都看得到。 / A trough shows the food that is in it, whatever it is, and more of it the more there is.
- 修正：兔子、小鸡这类很窄的小动物会整只钻进玻璃板、铁栏杆、栅栏、围墙所在的那一格，之后一直朝着外面原地跳，食物槽说它「被隔开」，监控台也领不走。现在它一钻进去就被放回自己那一侧的空地上。可用配置 `freeSmallAnimals` 关闭。 / Fixed: rabbits, chicks and other narrow animals slipped into the block of a glass pane, bars, fence or wall and hopped at it for good, out of reach of troughs and monitors; they are now put back on their own side. Config `freeSmallAnimals`.
- 0.2.46：**吊轨工位可以转向**——加工臂的机械臂不再固定在东侧：放下时自动装到吊轨侧面、朝你站的那一边；抓取夹、屠宰刀、电机的铭牌同样朝你。先放工位后接吊轨时，吊轨接到正面它会自己让到侧面。潜行空手右键（电机除外）或用产线扳手潜行右键，每次转 90 度。储液罐放下时龙头朝你，叠放跟着那一摞，扳手潜行右键整摞一起转。旧存档里的工位保持原来的朝向。 / Line stations can be turned: a tool arm is mounted beside the rail on the side you stand on, badges face you, tanks point a tap at you; sneak-use with an empty hand or the wrench turns them a quarter. Old saves keep what they had.
- 修正：手里拿着吊轨、电机、工位站着右键吊轨时，现在直接接着摆，不用再蹲下（以前会被当成查看线路，提示没闭环）；拿着吊轨点加工臂也不再被当成工具装进去。储液罐同样可以站着往上叠。 / Fixed: rails, motors and stations in the hand are put up against the line without sneaking, and tanks stack the same way.
- 修正：挤奶机、剪毛机、鸡窝这类多格机器，打的不是主格时会掉出两台，现在只掉一台。 / Fixed: breaking a machine of several cells by any cell but its home one dropped it twice.
- 0.2.45（未发布）：**按需生产**——流水线控制台多一页「订单」：拿着产物点「加订单」，设下限和上限；库存低于下限开始生产，到上限就不再抓新的，中间保持原状态，存档保留。库存数的是这条线下游的箱子、冷藏柜等容器（大箱只数一次），装了 Refined Storage 时连网络一起数；库存读不到时不当成零。一条线最多 4 张订单，全部够了才停抓。 / Orders on the console: a line works while a product is under its lower number and takes nothing new once all are at their upper one.
- 0.2.45（未发布）：**控制台区分急停和清线**——急停整条线原地停住；清线不再抓新的，把挂着的做完。两条吊轨共用的地面线，只有喂它的线都停了且自己没有红石信号才停。 / The console tells an emergency stop from clearing the line; a floor line shared by two lines stops only when both do.
- 0.2.45（未发布）：**牧场监控台更可靠**——指定的入口失效时这种动物暂停引导和抓取，不改走别处，入口恢复后自动继续；两台监控范围重叠时每只动物只归最近的一台；满仓、堵塞、停机、清线、订单已够时不再把动物往门口领，面板直接写「等：原因」，悬停看入口位置。开门只开被引导动物路上的那几扇，不碰铁门和被红石控制的门，拆掉监控台会把它开的门关上。 / The herd monitor waits when the grabber a kind was given is gone, shares nothing with a monitor beside it, leads nothing to a line that takes nothing, and says why.
- 修正：挤奶机、剪毛机这类站台机器叫动物时，刚好在半空中（在跳）的那只不再被当成「被栅栏隔开」而晾上半分钟。 / Fixed: an animal in mid-air was taken for fenced off and left alone for half a minute.
- 0.2.44：牧场监控台**自动开门**——范围内的栅栏门和门会为被引导的动物打开，走过去就关上；没被引导的动物不给开。面板底部多一个开关。 / The herd monitor opens fence gates and doors for the animals it leads, and shuts them behind.
- 0.2.43：牧场监控台可以**给每种动物指定入口**——面板每行多一个「入口」按钮，默认「最近」，点一下指定它去哪个抓取夹；指定后只有那个夹子抓这种动物。 / The herd monitor can give each kind a grabber of its own.
- 0.2.42：牧场监控台的引导距离从 14 格放到 64 格，并且领到抓取夹正下方的地面（可以比来路低），用来把开放牧场的动物沿通道领进厂房里的待宰栏。 / The herd monitor leads from up to 64 blocks, down to the floor right under the grabber.
- 0.2.41：**牧场监控台**（新方块）——每秒清点周围的动物，面板上逐种显示成年 / 幼崽数量；监控半径 8 / 16 / 24 / 32 格可调。范围内的抓取夹改听它的：按整个监控范围而不是各自那一栏来数，每种动物留几只单独设，也可以设成一只都不抓。开着「引导」时，多出来的成年动物会被领到最近的抓取夹下面。适合不分栏的散养牧场；没放监控台的产线行为不变。 / Herd monitor: counts the animals in a radius, lets you set how many of each kind to keep, and walks the spare ones under the grabbers in its range.
- 0.2.40：**准星信息面板变小**——长句自动换行，不再横跨整个屏幕盖住准星；灰色的操作说明平时收起，潜行时才显示（标题后有「潜行看操作」提示，装了 Jade 也一样）；界面缩放 4 以上时面板按小一到两档绘制；传送带等的停机提示缩成一句。 / The look-at panel wraps long lines, shows how-to-use lines only while sneaking, and draws smaller on large GUI scales.
- 0.2.39：**地面线默认不转，一个红石信号开整条线**——接料斗、传送带、分拣机、灌装机放下后不再自己转。一条连着的线上任意一格接到红石信号（旁边放个拉杆就行），整条线一起运转，撤掉信号整条停；没连上的线互不影响。接在吊轨加工臂下面的线不用另接，跟着控制台开停：拉下闸刀这条线下游的地面物流一起停住，货留在原位，开线后接着走。**升级注意**：旧存档里不接吊轨的独立带子线要补一个拉杆才会转；以前「红石信号 = 停」的用法反过来了。 / Floor lines stand still until a redstone signal at any one block runs the whole joined line; a line under an overhead line follows its console.
- 0.2.39：**接料斗缓存从 4 格加到 10 格**，一次出七八种产物的工位（取内脏、分割）不再把余料憋在加工臂上报警。旧存档里的接料斗自动变成 10 格，里面的货不动。 / The line hopper holds 10 piles instead of 4.
- 0.2.38：**接入案板和绞肉机**，保留上箱进料、下箱优先。新增产线扳手、样品模拟巡线、方向和故障标记、冷藏柜占用阈值、当日产量。调整斜向抓取、工具动作、液面、挡板、滚轴、飞轮和开门冷气；农场与工厂各自统一铭牌。机械音可用 `lineVolume` 调整。 / Inline Butchercraft machines, line wrench diagnostics, stock targets, daily production, mechanical animation, sound and trim.
- 0.2.37：**先试车，再开线**。木棍调上坡，右键试送一件；分拣机新增食物、肉、皮革、骨头四类，样品优先。入箱开盖、堵料挡板、冷藏柜侧口与外开门、灌装末滴动画。修正牛羊卡在储罐或剪毛机立柱旁、隔栏抓取、转向旧接口、低层和罐下报警、灌装机拆装与换模式。**升级提示：地面物流接垃圾桶前，手持废料右键桶顶登记；原版漏斗、管道和加工臂直投仍直接销毁。** / Ramps, single-item tests, category sorting, transfer animations and factory fixes. Register waste at the bin lid after upgrading floor lines.
- 0.2.36：**堵住的传送带会停转**——带尾的货送不出去超过半秒，这一格带面停下，腾开后自己恢复（后面空着的带照常转，货一格一格排上来）。分拣机的提示改成指明是**哪个出口**送不出去、为什么（以前写"前方没有能接收的方块"，其实说的是设了样品却没放容器的那一侧）。控制台面板出报告前会重新检查环线，刚搭完线就看也是准的。 / A belt whose stack cannot go on now stands still; the sorter names the outlet that is blocked; the console rescans the loop before it reports.
- **地面物流：接料斗、传送带、分拣机**（0.2.35，新方块）：加工臂下面放接料斗接住产物，传送带一格一堆把货带走（会自动成弯、并线让行、到头进容器、送不出去就停住不撒货），分拣机按样品把货分到左 / 右 / 前三个出口，出口满了就等、不改道。全程是服务端真实物品交接，存读档、区块卸载、断带重接、拆带都不丢不多。控制台面板会指出哪一段堵了、为什么、卡的是什么。新配置 `lineBeltTicks`（默认 10）。 / Line hopper, conveyor belt and sorter: real stacks handed on block by block; nothing lost or copied; the console says where goods are stuck.
- **灌装机**（0.2.35，新方块）：独立的灌装设备，放在储液罐下面进液；装瓶 / 装桶 / 血制红色染料三种模式，只做设定的那种，缺空容器时等待，不再出现"缺瓶就自动变染料"的隐含行为；先确认成品放得下才消耗液体和容器。储液罐下直接放箱子的老用法保留不变。 / Filling machine: bottles, buckets or dye from blood, only what it is set to.
- **冷藏柜**（0.2.35，新方块）：54 格食品仓，只收食物，可接在传送带末端；门上占用灯、比较器输出、送货开门动画。只做分类存储，不涉及腐败或保鲜。 / Cold store: food-only storage for the end of a line.
- 修正：**抓取夹不再把隔壁畜栏的动物算成自己栏里的**。以前它数的是周围 16 格内所有同种成年动物，相邻的栏会互相凑数，结果把自己栏里的抓到只剩一只甚至抓光。现在只数它所在的那个畜栏（按动物实际走得到的范围算，整栏都算）。 / Fixed: a grabber counted the animals of neighbouring pens as its own.
- 修正：控制台把"格子都占着但还能往上叠"的箱子报成已满。 / Fixed: the console called a chest full when its stacks still had room.
- **改名**：自动喂食槽 → **懒人农场 · Lazy Farm**，jar 文件名改为 `lazy-farm-forge-1.20.1-<版本>.jar`。模组 ID 仍是 `autofeeder`，旧存档不受影响。升级时要删掉旧的 `auto-feeder-forge-*.jar`。
- **版本号**：每次构建自动加一（0.2.1、0.2.2……），内容不同的 jar 不会再有相同的版本号。进入别人的世界时版本不一致会在聊天栏提示。
- **JEI 说明页**：每个方块和物品都有一页用法说明。
- **吊轨流水线工厂**：吊轨、吊轨电机、吊钩、抓取夹、屠宰刀、加工臂。自己盖厂房排工位，动物被夹起来倒挂在吊钩上沿环线一站站加工。装了屠宰工艺（Butchercraft）时走它的全套工序、出它的产物；没装时一步切完，掉落翻倍。
- 合成出的钓鱼机、剪毛机、挤奶机自带配方里的工具。
- 两个食物槽并排放置自动合并成长食物槽；长食物槽可以拆回两个食物槽。
- **流水线控制台**：2×2 占地的 L 型操作台（前面桌面带闸刀开关，后面两格高的大屏机柜）。闸刀开线 / 停线；面板列出整条线的问题和每个工位的状态；有问题时屏幕和顶灯变红、输出红石信号、蜂鸣报警。
- **储液罐**：每格 32 桶，可上下叠成高罐，玻璃窗看液面；放在放血工位下面接血。
- **食物槽改成动物自己走过来吃**：不再隔空喂食。该繁殖的一对（和要催熟的幼崽）被叫到槽边，站到槽旁才吃、才进入繁殖状态；走不到槽边的（被栅栏隔开）不喂，并提示。 / Animals now walk to the feed trough and eat there; ones that cannot reach it are not fed.
- **剪毛机、挤奶机改成站台模式**：都变成 2×2×2，左边站台、右边机器（龙门剪头 + 羊毛筐 / 玻璃奶罐 + 奶桶）。动物被一只只叫上站台处理，不再隔空剪毛挤奶；走不到站台的（被栅栏隔开）不处理。同一头牛挤过后 5 分钟内不再挤（`milkCooldownSeconds`）。筐里的羊毛、罐里的奶按存量显示。旧存档里已放的会在右边有空位时自动补齐。 / The shearer and the milker are now 2×2×2 with a stand: animals are called onto it one at a time; fenced-off animals are left alone; a milked cow waits 5 minutes (`milkCooldownSeconds`).
- **集蛋机改成鸡窝**：变成 2×2 占地、一格高的木头鸡窝：后面是带盖蛋箱，前面并排两个敞口稻草窝，箱里有蛋时窝里会摆出几颗（旧存档里已放的会自动变成新样子，右边要有空位）。快下蛋的母鸡会被叫到窝里，蹲一会儿把蛋下在窝里，蛋直接进机器；准星对着它显示下一个蛋大约多久后来。地上的蛋照常收。
- **自动绞肉机**（新方块，需屠宰工艺）：屠宰工艺的绞肉机要手摇，这台自己转。装绞肉头把碎肉绞成肉馅，装灌肠头把肉馅和肠衣灌成连串香肠，两个头都装就一步到位。
- **屠宰工艺中文补全**：屠宰工艺自带的中文只翻了一部分（鸡、兔、山羊相关物品、绞肉机、防护装备、进度等约 200 条是英文），懒人农场附带了这些条目的中文。
- **自动案板有了机械臂**：工具不再悬空自己剁，由一条装在后栏上的水平关节臂夹着来回拉切；闲置时收回后栏，其他工具挂在后栏上。
- 修正：吊钩上鸡和兔的屠体现在和其他动物一样头朝下；自动案板上的工具之前画在了背面。
- **自动案板**（新方块，需屠宰工艺）：自动完成屠宰工艺里要在屠夫案板上手动切的活——处理各种头、分割整鸡整兔、把肉切小。上方箱子进料，下方箱子出料，挂什么工具就收什么。
- **流水线能处理鸡和兔**（需屠宰工艺）：按屠宰工艺案板上的工序走——玻璃瓶放血、剪刀拔毛（鸡）或剥皮刀剥皮（兔）、穿肠刀取内脏。
- **一个工位连做同一种工具的多步**：一个装桶的加工臂一次停靠就能把牛的三次放血做完（桶够或有储液罐回收时），鸡的六次拔毛同理。
- 血瓶也能灌进储液罐或倒进垃圾桶，空瓶回到加工臂。
- **流水线制革**：线上有装剪刀的加工臂时，剥下的兽皮不再掉进桶里，而是自己挂上空吊钩再走一圈，经剥皮刀刮皮、剪刀裁皮，直接出皮革（牛 12、猪和山羊 8、羊 6）。没有剪刀工位时和以前一样掉兽皮。
- **流水线统一美术**：自绘贴图，深灰铆钉钢板、黄黑警示条、红黄绿指示灯、带刻度的储液罐玻璃；加工臂改成带肩、肘、腕关节的机械臂；每个工位有编号铭牌（和控制台里的顺序一致）和状态灯。
- **储液罐出口**：罐下放箱子自动装瓶或制成红色染料，放管道 / 储罐直接排走，放垃圾桶倒掉。
- **加工臂工具库**：正上方的箱子里放备件，工具坏了自动换，桶自动补；控制台显示备件数。
- **控制台面板按钮**：开线 / 停线、静音、切换线路（多条线时选要看的那条）。
- **放血的桶自动回收**：加工臂下方是流体储罐或垃圾桶时，血灌进储罐或倒掉，空桶回到加工臂。
- 流水线的联机同步瘦身：吊钩位置只发两个字节，整只动物的数据只在内容变化时发、并去掉了画面用不到的部分；渲染范围从无限远改为环线本身，64 格外的吊钩不画。
- **去掉了娃娃机和屠宰机**：它们只是通往工厂的过渡，现在由吊轨流水线取代。旧存档里的这两种方块会消失（里面的动物还在）。
- 机器界面、准星悬停信息、`/autofeeder config` 命令、机器扩容。

Renamed to Lazy Farm (mod id unchanged). Every build has its own version number, and joining a world whose host has another build says so in chat. JEI "how to use" pages for everything. Crafted fishers, shearers and milkers come with the tool of their recipe. Two feed troughs side by side join into a long one. An overhead conveyor line to build a factory with: rail, motor, hooks, grabber, slaughter blade and tool arms; with Butchercraft it works carcasses through that mod's own steps. The claw machine and the butcher are gone, replaced by the line. Machine screens, look-at info, `/autofeeder config`.

## 0.1.0 — 首个版本 / First release

适用于 Minecraft 1.20.1 + Forge 47.x，服务端和客户端都要安装。 / Minecraft 1.20.1, Forge 47.x, required on server and client.

**方块 / Blocks**
- 食物槽（1×1）、长食物槽（1×2）：动物自动繁殖，喂幼崽，收集经验，空手右键查看范围内动物统计。
  Feed trough (1×1) and long trough (1×2): breeding, baby feeding, XP collection, and an animal count on empty-hand click.
- 剪毛机、挤奶机、集蛋机（1×2，2 格高）：自动剪毛、挤奶、集蛋。 / Shearer, milker, egg collector (1×2, 2 high).
- 钓鱼机（2×2，3 格高；自己钓 25 秒一次，有人坐着 10 秒一次）：放鱼竿后在水边自动钓鱼，有鱼竿和没鱼竿两种外观；旁边有凳子和遮阳伞，右键凳子可以坐。 / Auto fisher (2×2, 3 high; 25 s on its own, 10 s while somebody sits) with a rod / no-rod model, plus a stool and parasol you can sit on.
- 推拉玻璃门（高款，4 宽 3 高）；固定玻璃板与原版玻璃板对齐，门板之间无缝；门前检测 2 格、门后 1 格。 / Tall sliding glass door (4 wide, 3 high); fixed panes line up with vanilla glass panes, no crack between leaves; front detection 2 blocks, back 1.
- 推拉玻璃门（4 宽 2 高）：无色透明玻璃，两侧固定玻璃，两扇门板在后面平滑滑开，自动开关。 / Sliding glass door (4 wide, 2 high): clear glass, fixed panes at the ends, two leaves slide behind them, opens and closes by itself.
- 娃娃机（4×4×4）：玻璃柜养动物，爪子平滑抓取；娱乐模式手动、会失手，工厂模式自动、必成功、送到流水线出口并留种繁殖。 / Claw machine (4×4×4): animals in a glass cabinet, a smooth claw; play mode is manual and can miss, factory mode is automatic, never misses, delivers to a conveyor exit and keeps breeders.
- 卷帘门（3 宽 3 高）：门帘平滑卷起，自动开关，不会压到人。 / Roller shutter door (3 wide, 3 high): rolls up smoothly, opens and closes by itself, never comes down on anyone.
- 关门距离默认和开门距离相同，可用 `autoDoorCloseMargin` 加宽。 / Doors close at the same distance that opens them by default; `autoDoorCloseMargin` widens it.
- 自动门背面（屋里）只检测 1 格，小房子里门能关上。 / The back of an automatic door only reacts from 1 block, so it can close in a small house.
- 自动门、自动栅栏门：玩家走近自动开、走远自动关，仍可手动和红石控制。 / Automatic door and fence gate: open when a player is near, close when gone, still work by hand and redstone.
- 哑巴药：让生物闭嘴（右键单只、潜行右键恢复、长按喝下让周围所有生物闭嘴）；放进食物槽会自动对范围内的动物使用，一瓶管 8 只。 / Potion of Silence: right-click a creature to silence it, sneak to undo, drink to silence everything around you.
- 垃圾桶：右键打开背包界面，点物品销毁（左键整组、右键 1 个），有一格可取回最近销毁的；漏斗可往里塞。 / Trash can: a window with your inventory, click an item to destroy it, a slot to take the last one back, hoppers can feed it.
- 漏斗兼容；拆除时内容物掉落；产出带经验。 / Hopper support, contents drop on break, XP from output.
- 剪毛机、挤奶机、集蛋机有了界面：空手右键打开，分上（工具/容器）下（产物）两部分，可逐格拿放、Shift 点击、一键全部取出，格子多时分页；潜行 + 空手右键改为不开界面直接取走全部产物。 / The shearer, milker and egg collector have a window: empty hand opens it, tools on top and output below, slot-by-slot moves, Shift-click, "Take all", pages when there are many slots; sneak + empty hand now takes the whole output without opening it.
- 钓鱼机：鱼竿 1 根 → 9 根（坏了自动换下一根），产物 9 格 → 256 格；显示附近的水量，水不够或装满时说明原因。 / Auto fisher: 9 rods instead of 1 (the next takes over when one breaks), 256 output slots instead of 9; shows the water around and says why it stands still.
- 新增命令 `/autofeeder config`：管理员在游戏里查看和修改全部设置，立即生效并保存，不用碰服务器文件。 / New command `/autofeeder config`: operators read and change every setting in the game; applied at once and saved, no access to the server's files needed.
- 食物槽：准星对着就显示槽里的食物和范围内每种动物的可繁殖 / 求爱中 / 冷却中 / 幼崽数量，以及已达上限、没有它吃的食物等原因；某种动物连续喂 2 次都不生崽（被其他模组限制繁殖，或走不到一起）时暂停喂它 10 分钟并提示，不再白耗食物。 / Feed trough: look at it to see the food and, per species, how many are ready / in love / on cooldown / babies, and why it is not feeding (cap reached, nothing it eats); a species fed twice with no baby (another mod's breeding cap, or animals kept apart) is paused for 10 minutes with a notice instead of burning food.
- 剪毛机、挤奶机、集蛋机：准星对着机器就显示里面的情况（工具、耐久、附魔、各种产物数量、范围内的动物、是否已满），装了 Jade 时显示在 Jade 的信息框里；点任何一格、每次点击都有提示，空机器不再毫无反应。 / Shearer, milker, egg collector: look at one to see what is inside (tools, durability, enchantments, each product, animals in range, full or not), inside Jade's tooltip when Jade is installed; every block and every click answers, an idle machine no longer stays silent.
- 空手取产物、潜行取回工具时只拿背包装得下的，剩下的留在机器里并提示，不再掉一地；集蛋机也收其他模组标记为蛋（`forge:eggs`）的物品；挤奶机里放了灌不了的容器时不再卡住后面的空桶。 / Taking output or tools only moves what your inventory holds and leaves the rest in the machine, with a notice, instead of dropping it; the egg collector also takes other mods' items tagged `forge:eggs`; containers the milker cannot fill no longer block the buckets behind them.
- 挤奶机可装 8 组容器（128 个桶或 512 个玻璃瓶，原来 16 个桶），产出 128 格，装多少桶就能出多少桶奶；装了农夫乐事时可用玻璃瓶，每挤一只灌 4 瓶牛奶。剪毛机可装 32 把剪刀（原来 1 把），用坏自动换下一把，产出满了就停而不是把羊毛扔在地上。剪毛机、集蛋机的产出从 9 格加到 27 格；旧存档里的机器自动获得新格子，内容保留。 / The milker holds 8 stacks of containers (128 buckets or 512 glass bottles, was 16 buckets) with a 128-slot output, so every bucket loaded can come out as milk; with Farmer's Delight it fills 4 milk bottles per animal from glass bottles. The shearer holds 32 pairs of shears (was 1), moves on when one breaks, and stops when its output is full instead of dropping wool. Output of the shearer and egg collector goes from 9 to 27 slots; machines in existing worlds get the new slots and keep their contents.

**动物 / Animals**
- 支持所有原版可繁殖动物；马、驴、骡只认金色食物；其他 mod 的动物可通过食物标签 `autofeeder:feed` 追加。
  All vanilla breedable animals; horses only on golden food; other mods through the `autofeeder:feed` tag.

**防卡服 / Safety**
- 同种数量上限、每轮喂食数量、间隔、范围、物种黑名单均可配置；幼崽只在还要长超过 300 秒时才喂。
  Per-species cap, per-round budget, interval, range, species blacklist; babies fed only while they still need > 300 s.
