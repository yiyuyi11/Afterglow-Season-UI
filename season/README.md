# 霜穹协议 · 联合试航

Minecraft 1.21.1 / NeoForge 21.1.268 / Java 21 / Python 3.11+。这是同一主机、两份独立存档的试验版。航空学服使用 Afterglow、Cosmonautics、Create、航空学及其依赖。生电服只需 NeoForge 和本桥接模组。两个服共用赛季规则与玩家 UUID，不共享地图、背包、飞船、实体或 NBT。

## 本机部署

1. 解压发行包。在解压目录运行 `python -B init_nodes.py`。它创建本机 state 目录、SQLite 账本和两份独立的连接配置。目录含密钥，请勿打包、提交或发给客户端。
2. 把 state/srv-aero/config/season-node.json 放到航空学服务端的 config 下，另一份 srv-tech 同名文件放到生电服务端的 config 下。各自只复制自己的文件。配置中 mirror 默认关闭。明确告知玩家并与本服聊天管理策略核对后才启用公屏转发。
3. 用 common/season-protocol-0.1.1.jar 替换两服和客户端的旧桥接模组。客户端另外安装 client/afterglow-ui-0.1.0.jar 和 ApricityUI 1.3.2。不要把这两个客户端 UI 模组装进服务端。旧版中枢也要同步替换 hub.py，保留原来的 state。请确保两服使用可信的统一 UUID，正常部署使用在线验证。两服端口需不同。
4. 在解压目录运行 `python -B hub.py` 并保持进程运行，再启动游戏服。仅绑定 127.0.0.1 的 28478 端口。服务器日志出现 Season connected 后即可试用。不需要对外放行中枢端口。程序不会自动打开防火墙或启动游戏服。
5. 退出时先正常停止游戏服，再停止中枢。备份整个 state 和两服的 season-outbox。不要让多个中枢共用账本。

## 游玩与联动

- 按 O 或输入 `/season` 打开任务，F6 打开采购中心，ESC 关闭。Q/E 切换上方分类，上下键选择任务或货架。每页最多五个任务。任务追踪在当前客户端会话内生效，返回世界后显示任务名称。兑换页先选择兑换，再确认扣款。同步按钮可重新读取中枢账本。在航空学服从 rocketnautics:deep_space 切回主世界，在生电服由同一 UUID 的玩家合成红石中继器，一共奖励 600 分。航空学服玩家手工合成四个 create:cogwheel 另加 100 分。合成只统计玩家合成事件，机械动力自动生产线不计。
- `/season buy` 直接花费 400 分解锁唯一称号「跨界领航员」。称号显示在赛季摘要里。无物品发放、无现金或抽卡。请先查余额。
- `/season chat 文本` 向另一服发普通文本。该独立命令需要在正式部署前接入服内禁言与权限；普通公屏镜像监听未取消的聊天事件，默认关闭。不会解析聊天中的指令。两服共享每 UUID 五秒三条的限额。
- 独立 Afterglow UI 直接调用 ApricityScreen，界面文件在 assets/apricityui/apricity/afterglow/terminal.html。任务完成通知使用 season.html。可用客户端资源包覆盖。进度通过 season_protocol:snapshot 单向下发，界面没有修改积分的权限。未安装 UI 的客户端只有简短文字反馈。
- optional/kubejs/server_scripts/relay.js 是可选的生电服铜制中继器配方。另需安装匹配版本的 KubeJS 及其依赖。未在此轮实装，不是核心依赖。

## 编辑赛季

中枢读取 pack/data/season_protocol。season/season_manifest.json 设置 UTC 窗口、编号、名称、限购称号及价格。quest/*.json 定义多目标任务。目标按 id 分开累计，全部达标立即结算。allowed_servers 可用 srv-aero、srv-tech 或 *。事件包括 reentry 目标维度、craft 产物、guardian 带 afterglow:guardian 标记的 Boss 实体类型。示例任务见 joint.json 和 industry.json。现阶段只支持 protocol_point 一种积分。

这里的 pack 是中枢托管的数据包目录，子服从中枢接收过滤条件。编辑后重启中枢，不用在多个世界分别部署。不能仅靠 Minecraft 的 /reload 更新赛季。换季必须更换 season_id，并同步更新双方 config 中的 season 字段、重启两服。保留旧数据以供审计。不要在同一赛季内复用旧任务 ID 变更目标或替换称号。

## 可靠性边界

- SQLite 事务中按节点和 tx 去重，进度有上限，完成记录只奖励一次。重试同一 tx 不重复支付。断开期间只有任务排队，聊天不补发，兑换失败时先查余额。任务队列从游戏线程异步落盘，未落盘时进程被强杀、超过 1024 个内存事件或磁盘已满仍可能丢失。中枢按接收时间判断赛季，过期事件保存为 .held 供核查。
- 同机 HTTP 与节点令牌，约 450 ms 轮询，短期消息只驻内存。只适用于可信试验环境。正式跨主机需增加 TLS、鉴权防重放、审计、持久消息、容量治理和统一身份验证，禁止直接把当前监听改成公网。
- 再入依据维度变更，指令传送也可能满足；上线前应改为 Afterglow 服务端确认的真实跨界航程。测试服上的合成与再入由独立测试驱动注入，驱动不随发行 jar 分发。
- 未实现跨服传送、动态副本、抽卡、邮件、完整任务 DAG、跨版本桥或生产运维集群。

## 开发复测

在项目根目录运行 `python -B season/test/ledger.py`。两服测试使用 test/two_nodes.py、test/Fixture.java、本地 NeoForge 开发类路径与预备好的测试模组，不能用在正式服。测试账户仅存在于临时环境。
构建时在项目根目录运行 `python -B season/build.py build/assist-cp.txt <ApricityUI 的 jar 路径>`，需要本地重映射的 NeoForge 开发类路径。UI 和桥接分别输出到 dist/Season。

## 样稿与联机

左下「样稿预览」加载研究包 MC_Season_UI_Suite.html 中的五个任务和三项商品，使用示例时间与 2400 积分，预览中的商品不实际购买。按 Esc 恢复联机页面，也可以点「同步」重新查询中枢。当前联机服只开放赛季兑换所的纪念称号，其余货架未开放。替换旧试验包时同步更新 hub.py、客户端 UI jar 和中枢 pack 中的任务描述，保留账本和密钥。不要把测试截图或资源包当成模组安装。

## 八页终端与游玩 HUD

客户端和服务端成功协商 season_protocol 后，K 打开雷达，J 切换常驻 HUD，U 打开科技教程，N 打开区块小队，F7 打开寻访，F8 打开活动，也可以从任务或采购页左下「终端雷达」进入。通过顶部预览栏切换活动、寻访、教程和小队，O 返回联机任务，F6 进入联机采购，Esc 退出预览，再按一次关闭。主界面左上实时显示维度和 X/Z，右侧为菜单图标提示。开启追踪后左侧增加任务名，打开菜单或 F1 时隐藏。HUD 不接管鼠标。按键冲突可在控制设置中改键。

雷达、活动、寻访、教程、领地小队用于预览。模拟领取、保底、权限、区块配额和频道筛选仅在本次打开终端期间有效。预览聊天来自设计稿，不会发到服务器。预览页的 HUD 入口直接返回游戏。教程为分步图文，未启动 Create Ponder。集结按钮仅切换页面，未接入邀请、传送、常加载、实际抽卡或物品发奖。关闭预览后，常驻 HUD 只使用联机任务。



## 原稿导入

原稿预览在 ApricityUI 内绘制。使用原稿的 render() 在 1280×720 排版，按元素导入矢量图、文字、计算样式、关键帧和转场。控件绑定使用 AUI 的事件接口。共 57 组页面状态。原稿预览使用示例数据，寻访结果为导入时生成的样例，不能用来结算。页面状态组合、字体、伪元素和 CSS 特效仍受运行时支持范围限制。联机任务和兑换保持独立，防止样稿操作改动真实账本。

如更换原稿，在安装有 playwright-core 的开发环境中用 node season/transfer.cjs MC_Season_UI_Suite.html build/season/ref 重新导出。Chrome 可执行路径可通过环境变量 CHROME 设置。运行原稿时需要能访问 HTML 引用的 Tailwind 脚本。游戏运行时无需 Chrome 或网络字体。将 original.json 放入 season/assets/apricityui/apricity/afterglow，更新 terminal.html 中的转场样式，依次运行 python -B season/filter_waves.py 和 python -B season/import_hud.py 后构建。运行 python -B season/test/ui_assets.py dist/Season/afterglow-ui-0.1.0.jar 检查模组资源。

## 曲线抗锯齿

重新导入后运行 python -B season/filter_waves.py，再构建客户端。保留曲线路径，对细线增加覆盖宽度并按原宽度补偿透明度，原始宽度存于 data-design-width。大画布按 1/4 布局尺寸交给 AUI 的 4 倍 SVG 栅格器，再按中心还原；预览按 1280×720 调校。

## 实机 HUD

进服自动叠加在游戏画面上，不打开菜单。J 切换显示，F1 和打开菜单时隐藏。H 展开 AUI 通讯栏，T 仍打开原版聊天。平时最近收到的消息显示 9 秒。O 打开任务，点击追踪后显示任务和目标进度。F9 与 F10 分别打开讨伐和副本雷达预览。

小地图只读取客户端已加载的地表区块，北向朝上，箭头跟随玩家朝向。无地表数据的区域留空。客户端每 15 秒通过 season hud 同步节点和任务进度。实机不显示预览导航、样例任务、假消息、模拟快捷栏和模拟世界事件。没有接入实时 Boss 或随机事件来源。

### HUD 交互

- 按住左 Alt 呼出指针，可点原稿的十个图标或左侧追踪任务。松开后恢复视角。点击通讯图标或按 H 进入编辑，Esc 或右上收起按钮退出编辑。正在输入时 H 是普通字符。
- 通讯栏提供全部、航空学、生电、小队、系统五个筛选项。回车或箭头发送。普通文字在全部和当前服使用原版聊天，是否转发取决于服务器 mirror 配置。选择另一服时走 season chat，最多 180 字符。小队使用本服原版队伍消息，系统频道只读。以 / 开头的内容由当前服务器按命令处理。T 仍可用来打开原版聊天和历史记录。
- 登录时不会自动打开指针或输入框。只有主动进入交互层时才接收鼠标。交互层和常驻层由同一份原稿生成。关闭游戏后不会保存聊天草稿。
