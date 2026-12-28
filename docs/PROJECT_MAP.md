# 源码结构与构建

| 目录 | 职责 |
| --- | --- |
| core/ | 投影模型、坐标变换、编辑、施工队列和工作预算 |
| blueprint-io/ | NBT、投影格式、预览和磁盘缓存 |
| runtime/ | 后台加载、文件对话框、校验记录、图标和持久化 |
| fabric-1.20.1/ | Yarn 系列客户端基础目录 |
| forge-matrix/ | Forge 版本清单、共享源码适配、映射与打包检查 |
| forge-1.20.1/ | Forge 原生事件、渲染、联机适配、映射和成品检查 |
| fabric-official/ | 使用官方映射的客户端与渲染资源 |
| versions/ | 各游戏版本的适配文件，按 targets.json 中的顺序覆盖基础目录 |
| gradle/fabric-adapter.gradle | 源码合成、依赖、产物和检查任务 |

## 构建

构建使用完整的 JDK 25 或更新版本。Windows 设置 `JAVA_HOME` 后运行以下命令。Linux 或 macOS 可将 `./scripts/build.ps1` 替换为 `bash scripts/build.sh`。

```powershell
./scripts/build.ps1 :fabric-1.20.1:build
./scripts/build.ps1 :fabric-1.20.1:constructionTest
```

26.4 的渲染管线、纹理和输入适配放在 `versions/26.4/`。该目录的 `build.gradle` 在合并版本源码后替换有变化的 API 调用，找不到原调用会中止构建。26.4.1 复用同一套适配。

Forge 构建、依赖和成品验证见 [Forge 全版本](Forge.md#从源码构建)。下述批量构建只覆盖 Fabric。

Fabric 1.20.1 客户端产物位于 `fabric-1.20.1/build/libs/`，协作组件位于 `fabric-1.20.1/build/server/`。其他版本可将任务中的版本号替换为 [targets.json](../targets.json) 中的目标，产物在各自模块的 `build/libs/`。全版本构建命令为 `./scripts/build.ps1 -AllVersions` 或 `bash scripts/build.sh --all`。

### 只保留一个全版本包

使用 Python 3.9+ 和 JDK 25，默认只打包 Fabric。使用 `--forge-all` 可打包全部 31 个 Forge 目标。

```powershell
python scripts/bundle.py --forge-all
# 仅附加本地安装的 Forge 1.20.1 时使用下列命令
python scripts/bundle.py --forge-home 'D:\MC\.minecraft' --forge-version 47.4.28
```

可指定 `--output-dir`、`--offline` 和 `--mixin-extras`。脚本复用 Gradle 缓存，将中间文件放入本次专用临时目录。每个包检查版本、客户端或服务端入口类和 ZIP 完整性，随后写入带校验清单的压缩包。默认输出在 `build/distributions/`。失败不会替换上一个压缩包。单版本开发命令保持原样。离线构建需要提前备齐依赖。设置 `BL_FORGE_INPUTS` 可指定只读镜像目录，使用 `<游戏版本>/installer.jar`、`<游戏版本>/moj.txt`、`<游戏版本>/universal.jar` 和 `libs/<文件名>`。

## 施工计划与多人分工

Yarn 和官方映射分别使用两个基础目录。`fabric-common/` 提供共享的合作会话、导航绘制、服务端元数据和落点混入配置。`runtime/` 包含不依赖游戏类的施工规则和调度逻辑。各目标按 `targets.json` 列出的顺序应用 API 适配。

- `construction/WorkTiles` 负责切分世界区段，`WorkZones` 负责分工边界和分工码，`SupplyList` 负责材料增减和库存结算，`WorkOrder` 在不同施工阶段复用原有的材料队列。这些类只依赖 Java 和 core。
- `fabric/ConstructionPlan` 管理当前世界、投影、导航和校验定位。`ConstructionSurvey` 在客户端线程内按预算读世界，按段替换统计结果。只涉及单一子区域时按非空气位图遍历，重叠区域走原有摆放规则。
- `construction/GuideProjection` 将渲染相机的裁剪坐标映射到 HUD，处理正后方、屏幕边缘与垂直方向。`StandCoverage` 用行前缀和计算候选位置的覆盖格数，`fabric/StandAdvisor` 在客户端线程分批检查站位。`NavigationDisplay`、`NavigationInk` 和 `NavigationWorld` 分别处理镜头跟踪、屏幕符号和世界高亮。
- `fabric/ConstructionRules` 集中处理游戏方块依赖和材料差额。打印机在发现和执行时都检查负责区域，分工变化会暂停施工、清理原有队列。
- `runtime/VerificationLedger` 保留完整的分段错误记录。定位查询按距离下界选段，每读八段让出工作线程。采样上限不限制可定位的错误种类。
- `team/CrewBoard` 是整图方块分配与手动分区状态机。网络编码、集成服务端和专用服务端共用 `CrewPackets` 与 `CrewServer`。Gradle 从重映射后的客户端产物提取 `team/` 和单独的服务端元数据，避免携带客户端渲染、客户端混入或测试代码。
- `fabric/BrowserThumbnails` 将文件预览复用到列表中，一次只取一个可见文件，缓存最多 24 张小图。退出页面后取消请求并释放纹理。

## 回归检查

GitHub Actions 按 `targets.json` 分配游戏版本。各任务先构建 Fabric，使用 `forge-matrix/stage.gradle` 提供目标源码和类路径。列入 `forge-matrix/targets.json` 的版本还会在同一临时目录构建 Forge，并核对成品中的区块优化清单、混入与游戏成员引用。进入世界、多人打印和实际渲染需要在客户端另测。

`versions/1.20.1/src/test/java/` 下的检查由 `constructionTest` 在独立 JVM 中运行。1.20.1 的 `check` 和 `build` 已依赖此任务，CI 构建 1.20.1 时会一并执行。无需额外测试框架或显示设备。

覆盖旋转镜像、负坐标、分区边界、分工码拒绝不匹配的摆放、重叠与稀疏区域、材料扣减、堆叠、队列和冷却、校验记录查找、联机占用冲突与超时。真实游戏验证还应检查两种主题、分层切换、区块加载、施工反馈以及两个玩家同时打印、缺料和退出后的接手行为。
