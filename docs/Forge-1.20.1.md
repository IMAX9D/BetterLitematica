# BetterLitematica · Forge 1.20.1

适用于 0.5.0。使用 Minecraft Java 版 1.20.1、Java 17 和 [Forge 1.20.1](https://files.minecraftforge.net/net/minecraftforge/forge/index_1.20.1.html)。支持范围从 47.2.0 到 47.x，本轮进入世界验证使用 47.4.28。

## 安装与试用

1. 在启动器里打开目标 Forge 实例的游戏目录。使用版本隔离时，以该实例的 `mods` 文件夹为准。
2. 移出旧版 BetterLitematica，将 `betterlitematica-forge-1.20.1-0.5.0.jar` 放入 `mods`。只需这一个文件。无需 Fabric API、Connector、MaLiLib 或另装 MixinExtras。不要混装 BetterLitematica 的 Fabric 客户端或 Fabric 协作端。
3. 进入世界，按 **Z + X → 加载投影**。可将已有的 `.litematic` 放在 `schematics` 中。选中投影后打开 **施工计划 → 开始预检 → 开始导航**。
4. 先跟随屏边箭头转身，找到菱形标出的待建方块。青绿色双箭头指向推荐站位，走近后看地面圆环。按 **M + V** 校验，点击错误行可以逐处定位。
5. 导航默认不启动打印。允许施工时，用 **M + B** 检查打印配置，按 **Caps Lock** 启动或暂停，按 **Ctrl + Caps Lock** 停止。完整操作见[施工计划](施工计划.md)。

![Forge 实机画面。屋檐上的菱形与方框标出目标，青绿色双箭头指向站位](images/forge-guide.png)

截图使用 Embeddium 0.3.31、Oculus 1.8.0 和 Complementary Unbound r5.6.1。另在装有 ModernFix 5.25.1、FerriteCore 6.0.1、JEI 15.20.0.112 的实例中测试了 Photon v1.2a。以上均为可选项目，未随模组打包。

## 多人施工

- 只有客户端安装时，投影、预检、备料、导航、校验和分工码仍可用。打印前请确认服务器规则。
- 使用合作打印时，Forge 服务端与客户端放同一个 Forge JAR。集成服务器已包含协作功能。独立服务端注册协作通道和落点复核，界面、渲染和打印由客户端负责。
- 对齐同一份投影，在 **施工计划 → 多人分工 → 合作打印** 加入。看到队友名字后各自按 **Caps Lock**。详见[整图合作与手动分区](施工计划.md#多人施工)。

## 从源码构建

构建使用完整 JDK 25 和仓库固定的 Gradle 9.6.0，模组运行使用 Java 17。先安装一次对应的 Forge 客户端。构建路径指向包含 `libraries` 的 Minecraft 根目录，支持与游戏实例目录分开。构建只读取本地运行库。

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

## 0.5.0 验证

使用 Forge 47.4.28 在本机测试世界进入施工计划，预检「林间驿站」匹配 555 / 929，单人打印后达到 604 / 929。手动分区为 498 和 431 个目标。两台 Forge 客户端通过集成服加入整图合作，两端均能看到对方并共同施工。独立 Forge 服和公网延迟环境未做完整联机测试。
