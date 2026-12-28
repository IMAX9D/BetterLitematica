# BetterLitematica

Minecraft 的投影、校验和施工工具。提供 Fabric 和原生 Forge 两种版本。按 **Z + X** 打开主菜单，加载建筑投影、调整摆放，再根据材料清单分层建造。

[Forge 版本与安装](docs/Forge.md) · [下载已发布版本](https://github.com/IMAX9D/BetterLitematica/releases) · [施工计划操作指南](docs/施工计划.md) · [版本清单](targets.json) · [源码与构建](docs/PROJECT_MAP.md)

> **0.5.2 · Forge 全版本区块优化**
> 新增 Minecraft 26.4 和 26.4.1。全部 31 个 Forge 版本已接入区块构建与上传优化，修复了部分版本进世界或重载区块时的崩溃。与 Embeddium、Rubidium 或 Oculus 一起使用时，自动让出区块渲染。详见[渲染兼容说明](docs/Forge.md#区块渲染与兼容性)。
>
> 两个人可以从同一面墙开始打印。加载并对齐同一份投影，打开 **施工计划 → 多人分工 → 合作打印**，看到队友名字后各自按 **Caps Lock**。支持 [33 个 Fabric 版本](targets.json) 和 [31 个 Forge 版本](forge-matrix/targets.json)。

![生存模式施工导航，菱形指向待建方块，青绿色双箭头指向推荐站位](docs/images/guide.png)

## 安装

1. 按 [游戏版本清单](targets.json) 选择对应的 Java。**Fabric** 需要 Fabric Loader、Fabric API 与相同游戏版本的客户端包。**Forge** 只装匹配的 Forge 包，构建所用加载器见 [Forge 清单](forge-matrix/targets.json)。原有目标中 Minecraft 1.20.5 和 1.21.2 没有官方 Forge 发行版。
2. 把对应的 **一个客户端 JAR** 放入游戏实例的 `mods`，先移出旧版同名模组。不要把整个下载压缩包放进去。
3. 进入世界，按 **Z + X → 加载投影**。可以从实例的 `schematics` 目录选取文件，或用文件选择器导入。支持 `.litematic`、`.schem`、`.schematic` 和结构 `.nbt`。
4. 在投影配置中调整位置、旋转和镜像。启用投影后，在主菜单左侧选中它。

## 从第一次预检到收尾

| 想做的事 | 入口 |
| --- | --- |
| 从大量文件中找建筑 | 加载投影 → 缩略图，点选小图查看右侧可旋转预览 |
| 找出放不下的位置 | 施工计划 → 开始预检，点击非零分类定位 |
| 只带下一段材料 | 施工计划 → 分区备料 → 范围选下一段 → 复制缺料清单 |
| 多人分工 | 施工计划 → 多人分工 → 合作打印。需要固定范围时展开「手动分区」 |
| 优先放支撑 | 打印机 → 策略 → 智能施工顺序 → 保存并返回 |
| 接着建下一段 | 施工计划 → 开始导航，跟随箭头和菱形。按 Caps Lock 单独启动或暂停施工 |
| 逐处修复错误 | M + V → 开始，点击错误行定位，修复后自动查找下一处同类错误 |
| 移动投影和打印徽章 | 设置与快捷键 → 显示 → 图标位置，拖动 X / Y 滑块预览 |

![曜石主题的施工预检，显示所在区、进度和受阻分类](docs/images/overview.png)

预检、导航和加入合作都不会主动开启打印或拆除。屏外箭头指示转向，屏内菱形标出目标，走近后直接高亮方块。青绿色双箭头和圆环标出推荐站位，移动由玩家控制。坐标和文字指路可在「设置与快捷键 → 显示 → 导航详情」中打开。多人服务器请先核对服规。

**联机打印**　每台打印机提交附近的待建方块，服务器把重叠目标优先交给有料的队友。暂停或离开后，其他人可接手未完成的目标。加入合作不会自动开始打印或拆除。详见[打印与落点校验](docs/施工计划.md#联机打印与落点校验)。

**安装协作组件**　局域网房主使用客户端包即可。独立 Fabric 服务器安装对应游戏版本的 `betterlitematica-crew-server-<游戏版本>-0.5.2.jar` 和 Fabric API。Forge 客户端与服务器共用同一个 Forge 包。普通服务器仍可通过「手动分区」和分工码协作。详见[多人施工](docs/施工计划.md#多人施工)。

## 默认快捷键

| 按键 | 功能 | 按键 | 功能 |
| --- | --- | --- | --- |
| Z + X | 主菜单 | Tab | 快捷轮盘 |
| M + P | 摆放列表 | M + R | 总渲染 |
| M + L | 材料清单 | M + V | 投影校验 |
| M + S | 选区 | M + C | 设置与快捷键 |
| M + B | 打印机 | Caps Lock | 开始或暂停施工 |
| Ctrl + Caps Lock | 停止打印 | Page Up / Page Down | 分层上移 / 下移 |
| M + T | 工具开关 | M + E | 简单放置 |

可在「设置与快捷键 → 快捷键」调整绑定。「施工计划」「下一个导航目标」「停止导航或定位」默认留空，方便避开整合包已有按键。

## 兼容性

- Forge 可搭配 Embeddium 和 Oculus，Fabric 可搭配 Sodium。加载光影后，请检查投影可见性和高亮效果。
- Fabric 版与 Litematica 共存时接管其投影渲染、输入和简易放置，与 litematica-printer 共存时接管其打印和快捷键。施工期间还会接管 Tweakeroo 中发生冲突的放置、自动点击和换物品功能。
- 使用打印前确认施工模式、分层和破坏选项。自动收尾会标记多余方块，清理行为仍由打印机模式控制。

## 开发

构建需要 JDK 25 或更新版本。脚本使用固定版本的 Gradle。Windows 下按所用加载器选择命令。

```powershell
# 全套客户端与协作组件，只保留一个 ZIP。省略 --forge-all 时只打包 Fabric。
python scripts/bundle.py --forge-all

# Forge，目录内需有已安装的 1.20.1 Forge 客户端运行库
./scripts/build-forge.ps1 -ForgeHome 'D:\MC\.minecraft'

# Fabric
./scripts/build.ps1 :fabric-1.20.1:build
./scripts/build.ps1 :fabric-1.20.1:constructionTest
```

单独构建的 Forge 1.20.1 成品位于 `fabric-1.20.1/build/forge/libs/`，详见[构建说明](docs/Forge.md#从源码构建)。

Fabric 在 Linux 或 macOS 可运行 `bash scripts/build.sh :fabric-1.20.1:build`。客户端在 `fabric-1.20.1/build/libs/`，可选协作服务端在 `fabric-1.20.1/build/server/`。批量构建与适配说明见[项目结构](docs/PROJECT_MAP.md)。

维护者 IMAX9D。Claude 和 GPT（Codex）参与开发。

在「设置与快捷键 → 显示 → 图标位置」拖动 X / Y，可以预览并保存投影和打印状态图标的位置。
