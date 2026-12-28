# BetterLitematica · Forge 0.5.2

[构建版本清单](../forge-matrix/targets.json) 包含 31 个 Forge 目标。与 [Fabric 清单](../targets.json) 相比，Minecraft 1.20.5 和 1.21.2 没有对应的 [Forge 官方发行版](https://files.minecraftforge.net/net/minecraftforge/forge/)。请勿跨游戏版本混装。

| Minecraft | Java | 选包 |
| --- | --- | --- |
| 1.18.1 至 1.20.4 | 17 | Forge 目录中带完整游戏版本号的 JAR |
| 1.20.6 至 1.21.11，跳过 1.21.2 | 21 | 同上 |
| 26.1、26.1.1、26.1.2、26.2、26.3、26.4、26.4.1 | 25 | 同上 |

## 安装与试用

1. 在启动器里打开目标 Forge 实例的游戏目录。使用版本隔离时，以该实例的 `mods` 文件夹为准。
2. 移出旧版 BetterLitematica，将 `betterlitematica-forge-<游戏版本>-0.5.2.jar` 放入 `mods`。只需这一个文件。无需 Fabric API、Connector、MaLiLib 或另装 MixinExtras。不要混装 BetterLitematica 的 Fabric 客户端或 Fabric 协作端。
3. 进入世界，按 **Z + X → 加载投影**。可将已有的 `.litematic` 放在 `schematics` 中。选中投影后打开 **施工计划 → 开始预检 → 开始导航**。
4. 先跟随屏边箭头转身，找到菱形标出的待建方块。青绿色双箭头指向推荐站位，走近后看地面圆环。按 **M + V** 校验，点击错误行可以逐处定位。
5. 导航默认不启动打印。允许施工时，用 **M + B** 检查打印配置，按 **Caps Lock** 启动或暂停，按 **Ctrl + Caps Lock** 停止。完整操作见[施工计划](施工计划.md)。

![Forge 实机画面。屋檐上的菱形与方框标出目标，青绿色双箭头指向站位](images/forge-guide.png)

1.20.1 的历史截图使用 Embeddium 0.3.31、Oculus 1.8.0 和 Complementary Unbound r5.6.1。另在装有 ModernFix 5.25.1、FerriteCore 6.0.1、JEI 15.20.0.112 的实例中测试了 Photon v1.2a。以上均为可选项目，未随模组打包。

## 多人施工

- 只有客户端安装时，投影、预检、备料、导航、校验和分工码仍可用。打印前请确认服务器规则。
- 使用合作打印时，Forge 服务端与客户端放同一个 Forge JAR。集成服务器已包含协作功能。独立服务端注册协作通道和落点复核，界面、渲染和打印由客户端负责。
- 对齐同一份投影，在 **施工计划 → 多人分工 → 合作打印** 加入。看到队友名字后各自按 **Caps Lock**。详见[整图合作与手动分区](施工计划.md#多人施工)。

## 区块渲染与兼容性

31 个 Forge 版本均默认启用区块可见性筛选、独立构建线程、过期任务检查和分帧上传。1.18.1 至 1.20.6 还处理了 Forge 新增的任务创建入口。每次重建或重排半透明方块只记录一次任务所属的区块和版本，避免重建时读取空记录或上传过期结果。

检测到 Embeddium、Rubidium、Oculus、Sodium、Iris、Canvas、VulkanMod 或 OptiFabric 时，整组区块优化自动停用。投影、预检、导航和合作打印仍可使用。遇到其他渲染模组冲突时，可在该实例的 JVM 参数中添加 `-Dbetterlitematica.disableTerrainOptimizations=true` 后重启。移除该参数即可恢复自动判断。

### 进入世界时找不到游戏类

在 Forge 1.21.9 的进世界测试中，声音线程在读取游戏文件时被中断，随后多个游戏类无法加载。0.5.2 会在受影响的 Forge 版本中唤醒等待退出的声音线程，让当前读取完成。此修复与区块优化开关独立，无需替换启动器的加载库或更改音频设置。

## 从源码构建

全版本构建需要完整 JDK 25、Python 3.9+、curl 和仓库固定的 Gradle。运行下列命令会下载各版本的 Forge 安装器并校验 SHA-256，读取其中的依赖表和官方映射，按对应版本转换类名、方法名、混入和访问权限。构建不会启动安装器或改写游戏实例。

```sh
python scripts/bundle.py --forge-all
```

默认在 `build/distributions/` 保留一个 ZIP。可用 `--output-dir` 改变输出位置。构建结束后删除本轮临时目录，Gradle 公用缓存可复用。安装包内的 `SHA256SUMS.txt` 列出各 JAR 的校验值。

### 单独构建 1.20.1

已有 Forge 1.20.1 运行库时，仍可用专用脚本。路径指向包含 `libraries` 的 Minecraft 根目录。这里的 `forgeCheck` 还会检查本机 Forge 补丁后的游戏字节码。

```powershell
./scripts/build-forge.ps1 -ForgeHome 'D:\MC\.minecraft'
```

默认选取已安装的最高兼容版本。可传入 `-ForgeVersion 47.4.28` 指定版本，或用 `FORGE_HOME` 提供根目录。依赖缓存齐全时可用 `-Offline`。若 MixinExtras 无法从 Maven 获取，可传入 `-MixinExtras` 指向原版 `mixinextras-forge-0.5.0.jar`，构建会核对 SHA-256。

```sh
bash scripts/build.sh "-PforgeHome=$HOME/.minecraft" -PforgeVersion=47.4.28 :fabric-1.20.1:forgeCheck
```

产物位于 `fabric-1.20.1/build/forge/libs/`。任务挂在 1.20.1 的共享工程下，独立输出 Forge 文件。原有 Fabric 构建和全版本脚本不要求安装 Forge。

- `forgeSources` 复用 1.20.1 和跨版本共享源码，应用 `forge-1.20.1/src/main` 的平台适配。共享代码的 Java 包名保留 `dev.betterlitematica.fabric`。
- `forgeRemap` 按官方混淆名连接 Yarn 与本机安装时生成的 MCP 映射，转换类、成员、Mixin 和访问权限。映射、游戏代码及 Forge 运行库不会打包。
- `forgeJar` 运行施工检查，打包 Forge 入口、协作通道、资源和内嵌的 MixinExtras。依赖说明见[第三方说明](../THIRD_PARTY_NOTICES.md)。
- `forgeCheck` 在此基础上检查最终 JAR 的加载器元数据、Java 版本、运行时依赖和游戏成员引用。它使用 Forge 修改后的客户端和原版 SRG 字节码，无法代替实际进游戏测试。

## 验证与边界

- **构建检查**　逐个检查加载器元数据、混入文件、Java 字节码版本以及 Minecraft 和 Forge 的方法与字段引用。构建还会逐版比对区块优化源码和成品中的混入清单，检查兼容性开关和注入要求。资源包版本字段取自对应 Forge 发行包，兼顾客户端和服务端的读取要求。Forge 包不要求 Fabric Loader 或 Fabric API。
- **游戏实测**　对 31 个目标分别启动 Forge，使用隔离测试世界和 12 格石头投影。检查进入世界、加载、整图合作确认、空区预检和打印后的匹配数。
- **双人实测**　1.19.2、1.20.1、1.20.4、1.21.9、1.21.11、26.3、26.4 和 26.4.1 在本机集成服连接第二个客户端。两人站在同一可施工范围内，打印期间同时重载区块，各放置 6 次，最终两边均匹配 12 / 12。26.4 另测了一人超出施工距离，另一人独自完成 12 格。此前 1.20.1 的双人测试使用「林间驿站」，合计新增 112 个匹配方块。
- **渲染**　在远处的 30 个区块段放置 120 格染色玻璃，连续两次重载区块并切换玻璃颜色。检查客户端收到的方块状态、可见区块段和专用线程的完成任务数。
- **渲染模组共存**　1.18.2 和 1.19.4 搭配 Rubidium，1.19.2 和 1.20.1 搭配 Embeddium 与 Oculus，1.20.2 搭配 Embeddium。检查区块优化自动停用、重载和打印。1.19.2 和 1.20.1 还分别启用了 Photon v1.2a 复测。1.20.1 在游戏结束绘制后释放界面和投影纹理，避免 Oculus 在最后一帧使用已释放的纹理。
- **手动关闭**　1.18.1、1.20.4、1.21.9、1.21.11、26.3、26.4 和 26.4.1 验证了关闭区块优化后仍能重载和打印。
- **声音线程**　1.20.3、1.20.4、1.20.6、1.21、1.21.6、1.21.7 和 1.21.9 各验证四轮任务执行和线程退出。1.21.9 还进行了多次独立启动并检查中断异常。
- **新版界面**　26.4 和 26.4.1 检查投影画面、曜石与瓷白主题、菜单点击和返回游戏。26.4 另测水方块投影。
- **未覆盖**　没有对每个版本逐一做公网双人、独立服长时间运行、光影或大型整合包兼容测试。
