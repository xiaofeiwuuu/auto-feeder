# 更新日志 / Changelog

## 0.1.0 — 首个版本 / First release

适用于 Minecraft 1.20.1 + Forge 47.x，服务端和客户端都要安装。 / Minecraft 1.20.1, Forge 47.x, required on server and client.

**方块 / Blocks**
- 食物槽（1×1）、长食物槽（1×2）：动物自动繁殖，喂幼崽，收集经验，空手右键查看范围内动物统计。
  Feed trough (1×1) and long trough (1×2): breeding, baby feeding, XP collection, and an animal count on empty-hand click.
- 剪毛机、挤奶机、集蛋机（1×2，2 格高）：自动剪毛、挤奶、集蛋。 / Shearer, milker, egg collector (1×2, 2 high).
- 钓鱼机（2×2，3 格高；自己钓 25 秒一次，有人坐着 10 秒一次）：放鱼竿后在水边自动钓鱼，有鱼竿和没鱼竿两种外观；旁边有凳子和遮阳伞，右键凳子可以坐。 / Auto fisher (2×2, 3 high; 25 s on its own, 10 s while somebody sits) with a rod / no-rod model, plus a stool and parasol you can sit on.
- 推拉玻璃门（高款，4 宽 3 高）；固定玻璃板与原版玻璃板对齐，门板之间无缝；门前检测 2 格、门后 1 格。 / Tall sliding glass door (4 wide, 3 high); fixed panes line up with vanilla glass panes, no crack between leaves; front detection 2 blocks, back 1.
- 推拉玻璃门（4 宽 2 高）：无色透明玻璃，两侧固定玻璃，两扇门板在后面平滑滑开，自动开关。 / Sliding glass door (4 wide, 2 high): clear glass, fixed panes at the ends, two leaves slide behind them, opens and closes by itself.
- 卷帘门（3 宽 3 高）：门帘平滑卷起，自动开关，不会压到人。 / Roller shutter door (3 wide, 3 high): rolls up smoothly, opens and closes by itself, never comes down on anyone.
- 关门距离默认和开门距离相同，可用 `autoDoorCloseMargin` 加宽。 / Doors close at the same distance that opens them by default; `autoDoorCloseMargin` widens it.
- 自动门背面（屋里）只检测 1 格，小房子里门能关上。 / The back of an automatic door only reacts from 1 block, so it can close in a small house.
- 自动门、自动栅栏门：玩家走近自动开、走远自动关，仍可手动和红石控制。 / Automatic door and fence gate: open when a player is near, close when gone, still work by hand and redstone.
- 哑巴药：让生物闭嘴（右键单只、潜行右键恢复、长按喝下让周围所有生物闭嘴）；放进食物槽会自动对范围内的动物使用，一瓶管 8 只。 / Potion of Silence: right-click a creature to silence it, sneak to undo, drink to silence everything around you.
- 垃圾桶：右键打开背包界面，点物品销毁（左键整组、右键 1 个），有一格可取回最近销毁的；漏斗可往里塞。 / Trash can: a window with your inventory, click an item to destroy it, a slot to take the last one back, hoppers can feed it.
- 漏斗兼容；拆除时内容物掉落；产出带经验。 / Hopper support, contents drop on break, XP from output.

**动物 / Animals**
- 支持所有原版可繁殖动物；马、驴、骡只认金色食物；其他 mod 的动物可通过食物标签 `autofeeder:feed` 追加。
  All vanilla breedable animals; horses only on golden food; other mods through the `autofeeder:feed` tag.

**防卡服 / Safety**
- 同种数量上限、每轮喂食数量、间隔、范围、物种黑名单均可配置；幼崽只在还要长超过 300 秒时才喂。
  Per-species cap, per-round budget, interval, range, species blacklist; babies fed only while they still need > 300 s.
