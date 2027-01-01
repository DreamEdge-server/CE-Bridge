<p align="center">
  <img src="assets/craftengine/background.webp" width="100%" alt="青金色方块悬浮在连接两座空岛的石桥上">
</p>

<h1 align="center">
  <img src="assets/craftengine/icon.png" width="48" height="48" align="absmiddle" alt="">
  CE-Bridge
</h1>

<p align="center">
  <strong>用 JEI 查配方，用 Jade 识别自定义方块。</strong><br>
  <sub>CraftEngine items, recipes and block icons for JEI and Jade.</sub>
</p>

<p align="center">
  <a href="https://github.com/DreamEdge-server/CE-Bridge/releases/latest"><strong>下载最新版</strong></a> ·
  <a href="#版本对照">版本对照</a> ·
  <a href="#管理命令">管理命令</a> ·
  <a href="https://github.com/DreamEdge-server/CE-Bridge/issues">反馈问题</a>
</p>

## 快速安装

1. **服主**：在 Paper 服务端安装匹配版本的 [CraftEngine](https://craftengine.net/)，将 `CraftEngineClientBridge-*.jar` 放入 `plugins/`，重启服务器。
2. **玩家**：安装 Fabric Loader 和 Fabric API，将 `ceclientmod-*.jar` 放入游戏实例的 `mods/`。想查配方就装 JEI，想看方块信息就装 Jade，也可以两个都装。
3. **进服检查**：加载服务器资源包。在 JEI 打开自定义配方，检查每个格子的材料；用 Jade 指向自定义方块，查看它的名称和图标。

## 版本对照

下表链接指向 [1.2.1 · Build 28](https://github.com/DreamEdge-server/CE-Bridge/releases/tag/build-28) 的文件。按 **Minecraft 版本** 选同一行，服务端和客户端各装一份。注意 1.21.11 的客户端仍为 1.1.0。

| Minecraft | 服务端插件 | Fabric 模组 | Java |
| :-- | :-- | :-- | :--: |
| **26.3** | [插件 1.2.1](https://github.com/DreamEdge-server/CE-Bridge/releases/download/build-28/CraftEngineClientBridge-1.2.1-26.3.jar) | [模组 1.2.1](https://github.com/DreamEdge-server/CE-Bridge/releases/download/build-28/ceclientmod-26.3-1.2.1.jar) | 25 |
| **26.2** | [插件 1.2.1](https://github.com/DreamEdge-server/CE-Bridge/releases/download/build-28/CraftEngineClientBridge-1.2.1-26.2.jar) | [模组 1.2.1](https://github.com/DreamEdge-server/CE-Bridge/releases/download/build-28/ceclientmod-26.2-1.2.1.jar) | 25 |
| **1.21.11** | [插件 1.2.1](https://github.com/DreamEdge-server/CE-Bridge/releases/download/build-28/CraftEngineClientBridge-1.2.1-1.21.11.jar) | [模组 1.1.0](https://github.com/DreamEdge-server/CE-Bridge/releases/download/build-28/ceclientmod-1.21.11-1.1.0.jar) | 21 |

**Jade 的方块名称、图标增强和按坐标识别仅适用于 26.2 / 26.3。** 1.21.11 使用独立的旧版客户端，不适用于 1.21.6 等其他补丁版本。

<details>
<summary>构建时使用的依赖版本</summary>

| Minecraft | CraftEngine | Fabric Loader | Fabric API | JEI | Jade |
| :-- | :-- | :-- | :-- | :-- | :-- |
| 26.3 | 26.9.2 | 0.19.5 | 0.161.0+26.3 | 31.9.0.56 | 26.3.5 |
| 26.2 | 26.7.4 | 0.19.3 | 0.155.0+26.2 | 30.16.0.131 | 26.2.10 |
| 1.21.11 | 26.7.4 | 0.19.3 | 0.141.6+1.21.11 | 27.22.0.66 | 19.0.3 |

这些是编译基线，不代表所有组合都经过实机测试。使用 ASPaper 或 Folia 时，另请参阅[兼容性说明](docs/compatibility-matrix.md)和 [Folia 验证记录](docs/verification/2026-10-04-folia-support.md)。

</details>

## 游戏内效果

**JEI · 认准配方里的具体物品**  
两个 CraftEngine 物品即使共用一种原版材料，也能在物品列表、合成台和锻造台配方中显示各自的外观。盔甲纹饰的结果由输入动态决定，不显示为单一固定产物。

**Jade · 区分外观相同的方块**  
指向自定义方块时，Jade 显示对应物品的图标、名称和命名空间，隐藏音符盒音高等载体信息。按住 Shift 可查看完整的 CraftEngine ID。多个方块共用同一种树叶或屏障时，桥接会向服务端查询当前位置，避免把它们都认成同一个方块。

## 管理命令

需要 `ceclientbridge.admin` 权限，默认授予 OP。

| 命令 | 用途 |
| :-- | :-- |
| `/cebridge info` | 查看物品、方块和酿造数据的字节数。 |
| `/cebridge reload` | 请求重建桥接缓存，完成情况见服务端日志。 |
| `/cebridge resync` | 玩家执行时只重新同步自己；控制台执行时同步所有在线玩家。 |
| `/cebridge dump <物品ID>` | 对比服务端物品与发给客户端的物品，排查模型或名称不符。 |

**热重载后 JEI 仍显示旧配方？** 让玩家重新连接。JEI 在连接时注册精确配方，重新推送缓存不能移除已经注册的配方。

<details>
<summary>桥接原理与方块识别</summary>

CraftEngine 在发包时才为物品写入 `item_model`、自定义名称等组件。JEI 直接读取配方数据时看不到这一步转换。[服务端插件](server/) 还原客户端实际收到的物品外观，并补发原版配方数据。[Fabric 客户端](client/) 在 JEI 的合成台展示中替换材料图标，并为锻造台单独绘制四个槽位。

方块识别分两步：

1. 服务端从 `BlockItem.block()` 找到对应方块，记录分配的视觉状态以及 CraftEngine 发给客户端时重新映射的状态。没有独立 `block_item` 的方块（例如 Waystones 的 `*_active`）可从 `settings.item` 取得显示物品。
2. 两端都支持位置查询时，客户端通过 `block_probe` 发送准星所指的坐标，服务端通过 `block_info` 返回真实 ID 和物品外观。客户端按维度、坐标和视觉状态短时缓存结果。等待回复期间，只使用能唯一确定身份的状态映射。

家具实体与方块使用不同的显示逻辑，以上规则不代表所有家具类型都能替换图标。更多细节见[方块状态映射验证](docs/verification/2026-10-04-craftengine-state-remap.md)。

</details>

<details>
<summary>从源码构建与运行协议测试</summary>

用 JDK 21 启动 Gradle，26.2 / 26.3 目标另需 Java 25 工具链。以下命令从仓库根目录执行；Windows 下将 `./gradlew` 换成 `.\gradlew.bat`。

```sh
cd server
./gradlew clean shadowJar -Ptarget=26.3
cd ../client
./gradlew clean build -Ptarget=26.3
./gradlew -p ../protocol protocolTest handshakeTest
```

- **26.2**：将两条构建命令中的 `-Ptarget=26.3` 改为 `-Ptarget=26.2`。
- **1.21.11**：服务端使用 `-Ptarget=1.21.11`，客户端在 `client/` 下运行 `./gradlew -p ../client-legacy clean build`。
- **产物**：服务端在 `server/build/libs/`，客户端在 `client/build/libs/` 或 `client-legacy/build/libs/`。
- **自选依赖**：服务端可用 `-PcraftEngineJar=<路径>` 指定 CraftEngine JAR。跨版本切换构建目标时保留 `clean`，以免复用上次的产物。

</details>

## 许可

本项目代码采用 [MIT 许可证](LICENSE)。CraftEngine 是独立的第三方软件。[仓库内的开发依赖](server/libs/README.md)仅供编译，构建时校验 SHA-256，不会打进桥接插件或单独随 Release 分发。
