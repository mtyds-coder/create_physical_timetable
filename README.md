# 机械动力：物理时刻表 (Create Physical Timetable)

让 **SimuRail（机械动力：铁道模拟）的物理列车** 也能跑 **机械动力原生的列车时刻表**。

物理列车（Sable 子世界 + 物理转向架）原本只能靠遥控器、红石、电脑手动开，接不上 Create 的
「车站 + 时刻表 + 自动发车」那套。这个模组补上这一环。

| 项目 | 值 |
|---|---|
| mod id | `create_physical_timetable` |
| 显示名 | 机械动力：物理时刻表 |
| 版本 | 0.4.0 |
| MC / 加载器 | 1.21.1 / NeoForge 21.1.x |
| 依赖 | Create `[6.0.10,6.1.0)`、SimuRail `[0.1.6,0.2)`、Sable `[2.0.6,)` |

---

## 玩法

### 1. 造车
用 SimuRail 的**物理转向架**（Physics Bogey）把车身装成一辆物理列车，确保车上至少有一个
**动力转向架**（不是 Unpowered，且应力不为 0）。

### 2. 装终端
把 **列车调度终端**（`create_physical_timetable:dispatch_terminal`）放在车上。合成：

```
黄铜板  黄铜机壳  黄铜板
黄铜机壳 时钟     黄铜机壳
黄铜板  黄铜机壳  黄铜板
```

方块必须**在物理载具上**（子世界内）；放在地面上会显示「未安装在物理载具上」。

### 3. 给时刻表（两种方式，任选）

- **原生时刻表**：手里拿一个机械动力的「列车时刻表」，右键终端 → 塞进去。
  终端会读其中的「前往站点」目标 + 「等待」时间。潜行空手右键可取回。
- **内置列表**：空手右键打开界面，底部输入站名 + 停站秒数，点「添加停靠点」。
  站名支持精确、`东*` 通配、`/正则/` 三种写法。

两种都在时，**原生时刻表优先**。

### 4. 发车
界面右侧点「开车」。终端会：

1. 按站名在 72 格内找 Create **车站方块**，取它的轨道锚点算距离；
2. 用 `v = √(2·a·d)` 反推目标速度，接近站点自动剥车；
3. 停稳（距离 ≤2.5 格 且 速度 ≤0.035 格/tick）→ 按设定停站时长停靠；
4. 停靠结束 → 下一个停靠点；「循环」开启时回到第一个。

方向默认**自动**判断（车头朝向与站点方向做点积）。如果车头方向跟你想的相反，
把「方向」切成「正向 / 反向」即可。越站或方向反了会自动刹停并提示。

### 5. 道岔（0.2.0 新增）

物理转向架在岔口是**按 `steerValue` 选边**的（`PhysicsBogeyAxle`：0 直行 / 负左 / 正右），
不看道岔方块状态。所以终端会：

1. **先把路线算出来**：在 Create 的 `TrackGraph` 上跑一次 A*（`TrackPathfinder`），
   得到「列车所在轨道节点 → 车站轨道节点」的节点序列。用的是
   `graph.locateNode` + `getConnectionsFrom` + `TrackEdge.getLength()`，
   **不需要 Create 的 Train 对象**。启发函数用两点直线距离，搜索上限 1200 次扩展，每 40 tick 重算。
2. 在车头前方 40 格内找最近的「活跃」道岔方块（横向偏移 ≤8 格、方向余弦 ≥0.2）；
3. 把它的可选项（直 / 左 / 右）逐个试探，读出每个出口节点的世界坐标；
4. **优先选「出现在 A* 路径里」的那一支**；路径不可用（没有轨道图 / 超出搜索上限）时，
   退化为「出口方向 vs 指向车站方向」的夹角比较；
5. 把对应的 `steerValue`（-1 / 0 / +1）写给全车转向架，**并把道岔方块也摆到同一支**，
   让闸口视觉和 Create 列车逻辑保持一致。

状态行会显示决策来源，例如 `道岔:左转(路径) 12格` —— 括号里 `路径` 表示走了图寻路，
`方向` 表示退化成贪心判定。靠这一眼就能判断这条线路有没有被正确识别。

如果发现列车在岔口拐反了，把界面里的 **「道岔相」** 从「正」切到「反」
（SIMURAIL 的 LEFT/RIGHT 约定与转向架 `trackLat` 是否同相，需要实机才能确认，
所以留了这个开关作为保险）。

### 6. 线缆控制模式（0.4.0 新增）

界面右侧的 **「控制：线缆 / 直接」** 切换：

- **线缆（默认）**：不再改转向架的 `getSpeed()`，而是把目标速度/刹车换算成
  **DriveByWire** 的两条红石频道，从**终端方块自己的位置**写出去：
  - `动力` → 接航空学的 **模拟传动器**（`simulated:analog_transmission`，`输出 = 输入 × 16/(15−s)`，s=15 断开）
  - `刹车` → 接 SimuRail 转向架**顶面**（`controlMode = BRAKING`，`getBrakeStrength = (信号/15)²`）
  - 转向仍由终端直接接管 `getSteerValue`（线缆只有这两条频道）
  - 倒车：把 `getStressMultiplier` 取负来翻方向（线缆改不了转速符号）
  - 终端会从实测 RPM 反推模拟传动器的输入转速来标定档位
- **直接**：原来那套（终端改 `getSpeed`/`getBrakeStrength`/`getStressMultiplier`）

状态行会显示实时档位：`… · 线缆 动力3 刹车0`。
`drivebywire` 是可选依赖：没装时线缆模式什么都不做，请切回「直接」。

---

## 实现原理

物理转向架的牵引力是 SimuRail 自己算的：

```java
targetSpeed = getSpeed() * 0.25 * facingStep * stressSign
driveForce  = min(|targetSpeed - speed|, |targetSpeed|) * stress * driveForceFactor
```

所以这个模组不碰物理引擎、不碰动力网络，只做三处注入：

| 注入点 | 作用 |
|---|---|
| `KineticBlockEntity#getSpeed` @HEAD | 把被接管转向架的表观 RPM 换成终端下发的目标值 |
| `PhysicsBogeyBlockEntity#getBrakeStrength` @RETURN | 与红石/遥控/导航的刹车值取 max，不会抵消玩家的紧急制动 |
| `PhysicsBogeyBlockEntity#getStressMultiplier` @RETURN | 顶掉控制模式的应力倍率，用终端的牵引档位 |
| `PhysicsBogeyBlockEntity#getSteerValue` @HEAD | 岔口选边：换成终端算出来的 -1 / 0 / +1 |

混入的可控通道是 `ScheduleDriven` 接口（`physicalTimetable$setDrive/release`），
只对实现了它的物理转向架生效，普通 Create 列车、手动遥控、红石控制完全不受影响。

`rpm = 4 × 方向 × 目标速度(格/tick) × facingStep × stressSign` —— 把「目标速度」反解回去喂给 `getSpeed()`。

---

## 已知限制 / 待验证

- **运行时未验证**：本机连不上 `maven.neoforged.net`，`runServer` 冒烟测试跑不起来。
  编译通过、注入点已用 javap 逐个确认存在，但**没有在真实游戏里加载过**。
  首次上机若崩在启动阶段，崩溃报告会直接指出是哪个 mixin 的哪一行注入失败。
- **道岔寻路是贪心视线，不是最短路径**：只比较每个出口的出发方向与「指向车站」的夹角。
  铁路大体朝着车站走时够用；绕远、环线、需要先背离车站再折回的线路会选错。
  后续可换成 Create `TrackGraph` 上的 BFS/最短路。
- **距离是直线距离**：取终端世界坐标到车站轨道锚点的直线距离，不是沿轨道里程。急弯大站可能停偏。
- **内置时刻表上限 16 站**，界面一次显示 7 行。
- 未做 Ponder 教程、没有 JEI 分类页。

---

## 构建

```powershell
$env:JAVA_HOME="<你的 JDK 21 安装路径>"   # 必须是 JDK 21
cd <本仓库目录>
.\gradlew.bat build
# 产物：build/libs/create_physical_timetable-<version>.jar
```

`libs/` 里的 Create / SimuRail / Sable 是 `compileOnly`（不打进产物）；
`localRuntime` 那几行只为本地 `runServer` 冒烟测试准备。

工程结构：

```
src/main/java/com/mtycreate/physicaltimetable/
├── PhysicalTimetable.java            主类，注册与事件
├── PTBlocks.java / PTBlockEntities.java
├── block/DispatchTerminalBlock.java  方块与交互
├── blockentity/DispatchTerminalBlockEntity.java   调度核心（状态机 / 制动曲线 / 车站匹配）
├── drive/ScheduleDriven.java         转向架控制通道接口
├── mixin/KineticBlockEntityMixin.java       RPM 接管
├── mixin/PhysicsBogeyBlockEntityMixin.java  刹车 + 牵引接管
├── net/                              NeoForge payload（状态同步 + 界面操作）
├── client/                           终端界面
└── timetable/                        停靠点数据 + 站名匹配
```
