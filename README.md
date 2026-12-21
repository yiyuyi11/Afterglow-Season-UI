# Afterglow Season UI

Minecraft 1.21.1 · NeoForge 21.1.268 · ApricityUI 1.3.2

霜穹协议的跨服任务、积分兑换和 AUI 界面试验版。联机任务与采购读取赛季中枢，原稿预览的操作不结算。测试配置仅适用于同一主机的回环网络。

[部署、构建和功能说明](season/README.md) · [客户端 UI](release/client) · [两端通用协议](release/common)

安装时在 season 目录运行中枢脚本。客户端另装 ApricityUI，服务端无需 UI 模组。默认按 M 打开终端雷达，V 切换默认开启的实机 HUD，I 和 F6 分别打开联机任务和采购，按住左 Alt 呼出指针。这些按键都可在控制设置的 Afterglow 分类中修改，界面提示随绑定变化。游戏中按 Esc 打开终端，终端首页按 P 或点右上电源键打开系统菜单，可保存退出或断开连接；Shift+Esc 或 F3+Esc 仍是原版暂停。Esc 退出预览。

## 验证

在仓库根目录运行以下命令。

    python -B season/test/ui_assets.py release/client/afterglow-ui-0.1.0.jar
    python -B season/test/aui_css.py
    python -B season/test/ledger.py

预编译资源位于 season/assets。导入工具需要自备设计稿和 playwright-core。Java 构建需要 NeoForge 开发类路径，航空学双服测试还需要外部游戏环境。仓库不包含游戏实例、玩家存档、账户信息或密钥。
