# 赛季主视觉配置 · Minecraft 1.21.1

把示例 Afterglow-Art.zip 放入服务端世界的 datapacks 目录，执行 /reload，重新打开终端获取配置。需同时更新 season-protocol 和 afterglow-ui。

服务端读取 data/afterglow/season/backgrounds.json。多个包提供该文件时采用优先级最高的完整文件。

```json
{
  "activity": "verdigris.jpg",
  "a2": "gloam.jpg"
}
```

活动按 a1 到 a4 对应从上至下四个页签，单项优先于 activity，缺图时回退到活动默认图。通行证头图改由赛季目录 catalog.json 的 passArt 指定，这里的 pass 字段已不再生效。内置可选 verdigris.jpg、gloam.jpg、cinnabar.jpg。

## 自定义图片

例如将 activity 改为 season/winter.png，并通过客户端资源包提供 assets/apricityui/apricity/afterglow/season/winter.png。路径只允许小写英文、数字、下划线、短横线和目录分隔符 /，包含扩展名最多 128 个字符，支持 png、jpg、jpeg。服务端只传相对路径。资源包可用服务器资源包机制分发，数据包本身不会下发贴图。

活动背景推荐 16 比 9，左侧放页签、右侧放任务，主体放在画面水平 30% 至 55% 的位置。通行证按约 4.5 比 1 构图，左侧留白渐变过渡到等级与经验区。两页文字由 AUI 提供，图片中无需加入文字。
