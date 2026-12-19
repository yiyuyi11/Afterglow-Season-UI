# 霜穹协议 · 赛季数据包

适用于 Minecraft 1.21.1 NeoForge 的 Afterglow 测试环境。先备份世界。示例会实际发放物品，每名玩家初始有 1200 积分。

## 安装与更新

1. 保留原有 AUI 和整合包依赖。客户端替换 client 中的 UI 和 common 中的协议模组。独立服务端只替换 common 中的协议模组。删除重复版本后启动。
2. 将 datapacks/FrostDome-01.zip 原样放入对应世界的 datapacks 文件夹。可在世界加载后用 /reload 加载，再用 /datapack list 核查。按 M 进入终端。通行证、寻访、采购中心共用本世界的赛季积分。
3. 修改时可解压为文件夹，确保 pack.mcmeta 位于该文件夹根目录，移走旧 ZIP。编辑 data/afterglow/season/catalog.json 并执行 /reload。相同路径只取优先级最高的完整文件。玩家可用页面的同步按钮或 /agseason 刷新进度。
4. 数据包缺失或加载失败时三个页面停止交易，检查服务端日志中的 Cannot load。关闭数据包不会清除玩家进度。

## 配置

- 顶层 id 为赛季存档键，限 1–40 个小写英文字母、数字、下划线或短横线。name 为名称。可改 subtitle、description、passTitle、storeTitle、headhuntTitle、currency 和 passArt。startPoints 范围 0–1000000，仅首次建档生效。xpStep 为每级所需经验，范围 1–100000。
- 以下四个数组都要保留至少一项。数组顺序控制展示顺序。每项需要 name 与全局唯一的 id，id 规则同赛季，最多 32 位。已上线的 ID 不要挪给别的商品或任务，否则会继承领取记录。换赛季用新的顶层 id。精简后的 JSON 上限 23500 个 UTF-16 单元。
- missions 最多 12 项，按 group 分组，最多 8 组、每组 4 项。stat 使用已注册的自定义统计 ID，如 minecraft:play_time 单位为游戏刻，minecraft:walk_one_cm 单位为厘米。target 为 1–10000000，xp 和 points 各为 1–100000。统计取玩家本世界累计值，换季不会重置原版统计。每项每季一次。
- rewards 最多 20 项。level 为 1–1000，同级可以放多个奖励，每项只能领取一次。检查总经验能否达到最高奖励等级。
- offers 最多 20 项，按 group 分为至多 9 组。price 为每份 1–1000000，limit 为每人每季 1–10000 次。description 为详情，detail 为大图。
- pools 最多 6 个。可填写 subtitle、description、background、art。price 为单次 1–100000。每池 items 有 1–8 项，每项包含 name、item、count 和 weight，权重为 1–100000。公示概率等于单项权重除以总权重。十连独立抽取十次，费用为单次的十倍，无保底。保留最近六次订单。
- rewards、offers 和池内 items 的 item 使用已注册物品 ID，count 为正整数，不超过 64 或物品单组上限。背包不足时余量掉落在脚边。暂不支持物品组件或任意命令。
- 奖励、商品和池内物品可指定 icon。奖励、商品和池子可指定 #RRGGBB 格式的 accent。图片字段填相对路径，如 season01/sky.png。新增图片放在客户端资源包 assets/apricityui/apricity/afterglow/ 下，使用小写字母、数字、下划线或短横线命名，支持 png、jpg、jpeg，路径最多 128 位。数据包不会下发图片文件。更换资源后重新打开页面。
- 快捷键为通行证 Tab 切组，采购 Q/E 切组、左右选择、回车确认，寻访 W/S 切池、I 查看概率、H 查看记录、1 单抽、0 十连。Esc 取消或返回。

## 存档范围

服务端检查赛季、玩家版本号、余额、限购与领取条件。数据保存在玩家持久化标签 PlayerPersisted 下的 ag_season_<id>。此包采用单世界账本，不与跨服中枢合并。正式开放前请在副本里调整初始积分和奖励。
