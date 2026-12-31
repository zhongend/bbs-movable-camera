# BBS 可移动相机图层（Movable Camera Layer）

一个 BBS Mod（Minecraft 1.20.1，BBS 2.7）插件：新增一种**可以整体移动、旋转、可以绑定到「随预设一起打包的角色」**的相机图层，以及一套**插件自带的、跨存档可用的预设库（相机预设 / 角色镜头组 / 角色预设）**。

- 构建产物：`build/libs/bbs-movable-camera-1.5.0.jar`（丢进 `mods/` 即可，依赖 BBS 2.7-1.20.1；请删除旧的 1.4.x 及更早版本 jar，避免两个版本同时加载）
- 参考源码：`../reference/bbs-fs`（master / 1.20.4）与 `../reference/bbs-fs-1.20.1`（编译对齐的 1.20.1 分支）
- 仅使用 BBS 官方插件 API（`RegisterCameraClipsEvent`、`RegisterClipPanelsEvent`、`RegisterFilmToolsEvent`、`RegisterDashboardPanelsEvent`、`RegisterL10nEvent` 等），**没有修改 BBS 本身**。

> **v1.1 重要设计修正：角色参考 = 「角色镜头组」预设内的相对参考，而不是追踪器**
>
> - 角色参考关系不再依赖「影片里的某个回放 id」。相机图层引用角色时，**保存预设会把该角色强制打进同一个预设包**（`bind = 角色槽位`），应用时在目标存档里**由预设自己实例化角色**并把图层自动重绑到它。
> - 因此预设永远自包含、与存档无关：同一预设在 A 存档与 B 存档（无论放在哪、放几次）得到**完全相同的相机↔角色相对位置与取景**，不存在「目标存档里找一个人来追」的追踪器语义。
> - 旧的「未打包角色的纯相机引用预设」只作为 v1 兼容路径保留（应用时才需要手选回放），新捕获不会再产生这种预设。
>
> **v1.2 借鉴 BBS 原版角色预设（Replay Presets）**
>
> - 直接兼容 BBS 回放列表的预设格式 `{"replays": [replay.toData(), ...]}`（来自 `config/bbs/settings/presets/replays` 或右键「复制回放」的剪贴板数据）：把它们丢进 `imports/` 或递归复制整个 BBS 预设文件夹后点「导入」，会自动转成插件里的**角色预设**（原点移到首个角色起点，角色文件夹 `category` 随数据保留，子文件夹成为预设分类）。
> - 角色镜头组也可以**反向导出为 BBS 原版回放预设**（管理面板「导出为 BBS 角色预设」，`*.replay.json`），可放回 BBS 的 `presets/replays` 目录直接粘贴。
> - 借鉴 BBS「文件夹随回放走」的逻辑：应用角色镜头组时会把每个角色还原回它自己的 `category` 文件夹（`film.replayCategories.ensure`）；捕获对话框的分类字段会用参考角色所在文件夹预填；浏览器/管理面板新增**分类（文件夹）过滤器**与「角色预设」类型过滤。
>
> **v1.3 新增：多角色动态绑定 / 3D 根节点操纵器 / 相机轨迹可视化 / 预设依赖检查**
>
> - **多角色动态绑定**：相机图层新增「角色切换时间表」——基础绑定之后可插入任意数量的定时切换（切到另一个角色，或固定在当前世界位姿）。每次切换按 `O_new = E_new(T)⁻¹ ∘ A_world(T⁻)` 反算偏移，**切换瞬间镜头世界位置与朝向连续不跳**；相邻切换之间的时间段各自由对应角色驱动。
> - **3D 空间操纵器**：选中可移动相机图层后，预览视口中图层根节点（当前游标处的活动锚点）显示 Blender 风格的三轴箭头 + 三轴旋转环；直接拖动即可整体移动/旋转图层（或当前切换段），无需手输坐标。三轴移动用「鼠标射线与轴线的最近点」求解，三轴旋转用屏幕角度累积（可连续多圈），在实体参考模式下会自动换算回角色坐标系偏移。
> - **相机轨迹可视化**：在 3D 视口绘制采样轨迹（过去/未来双色）、每个关键帧位置（黄）、起点（绿）、终点（红）与当前游标处相机位置（洋红）；移动/旋转图层、拖动操纵器、编辑绑定切换时实时更新。
> - **预设依赖检查**：导入/应用/手动检查时分析角色数据、形态类型、模型及模型内部引用的贴图/声音/视频等资源与角色绑定槽位；缺失时弹出报告，逐项「重新绑定…」（替换资源链接，模型内部缺失则改绑模型）或为失效绑定选择新的打包角色槽位，也可选择「仍然应用」。

---

## v1.5 重大交互重构：城市天际线式放置舞台 + 预设栏迁入 BBS 设置

### 1. 第一性原理：把「挑选预设」与「提交到影片」彻底分开

预设的本质是「一组带相对关系的角色回放轨道 + 相机轨迹」。加载预设时，用户在拍的是当前手里的片子，贸然把整包角色和相机写进 `film` 再事后撤销/挪动既污染撤销栈又触发服务端同步。因此 v1.5 把加载拆成两个阶段：

1. **非提交放置阶段（Placement Stage）**：确认前**绝不修改目标影片的任何数据**（`film.replays` 与 `film.camera` 一个字节不动，不进撤销栈、不触发服务端 `RESTART`）。
2. **确认提交阶段（Confirm）**：只有点击 **「确认加载到影片」**（或回车，输入框内回车除外）才真正调用 v1.4 已验证的 `PresetUi.applyWithOptions` 写入影片（图层置顶、镜头视角、重建实体、一次 Ctrl+Z 完整撤销）；点击 **「取消（不加载）」**（或 `Esc`）直接销毁临时预览，影片保持原样。

### 2. 预设栏的新家：BBS 设置里的独立一栏（下部栏已全部移除）

- **移除了 Dashboard 下部任务栏的预设库面板**：删除了 `RegisterDashboardPanelsEvent` 面板注册与旧 `UIPresetManagerPanel` 类（代码引用全仓为 0），任务栏不再多出本插件面板。
- **移除了图层属性面板下部的预设调整按钮两排**：`UIMovableCameraClip` 锚点分组底部的「镜头与校准 / 视角切换 / 镜头预设 / 保存预设」两排按钮已移除，只保留图层自身的锚点、参考模式、轨迹/操纵器开关属性。
- **新增 BBS 官方设置模块**：通过官方 `RegisterSettingsEvent`（公共 `bbs-addon` 订阅，时机在事件发出前）注册独立的 `movablecamera` 设置模块（设置图标栏相机图标，悬停「可移动相机预设库」）。左侧单独开两栏：
  - **「预设库」栏（核心）**：通过官方 `RegisterValueWidgetsEvent` 自定义设置控件类型 `PresetLibraryValue`，把完整的预设库控件直接嵌入 BBS 设置右侧页面：搜索、短类型过滤、收藏过滤、两行卡片列表（原地高亮）、预检与统计行、**「放置预览加载…」**、**「大窗管理」**（打开宽幅预设浏览器，其加载按钮也统一走放置舞台）、保存当前图层/打包角色、名称保存、导入/BBS 导入/导出、副本/依赖/删除、**「校准当前选中图层」** 与底部两行常驻状态反馈。
  - **「放置与镜头」参数栏**：用 BBS 原生设置项并持久化到 BBS 设置目录的 `movablecamera.json`：确认加载后自动播放（默认开）、前方默认放置距离（默认 4 格）、鸟瞰视角俯角（默认 55°）、鸟瞰观察距离倍率（默认 1.0）、移动网格吸附步长（默认 0.25 格，设 0 关闭吸附自由微调）、捕获默认分类。
- **怎么打开这一栏**：在 BBS 面板（影片编辑器）按 **`Ctrl+Alt+S`**（BBS 自带「打开设置」快捷键，可改绑）或点右上角齿轮 → 在设置图标栏选相机图标 **「可移动相机预设库」** → 左侧选 **「预设库」** 一栏。也可以在代码里通过 `PresetLibrarySettingsOpener.openLibrarySection(context)` 直达该栏。

### 3. 城市天际线式放置控制界面：操作流程与交互

1. 在 BBS 设置「预设库」栏（或宽幅浏览器）选中预设 → 点 **「放置预览加载…」**（旧版未打包角色预设会先让你选目标回放再进入；依赖缺失先弹依赖修复报告）。
2. 自动关闭设置/浏览器浮层并切到影片编辑器（若还没打开任何影片，会明确提示并带你跳到「影片」面板先打开影片），随后进入放置预览态：
   - **鸟瞰视角（priority 500 的独立相机控制器）**：围绕整组内容中心斜俯看场景（默认俯角 55°，初始距离按角色与相机轨迹包围半径自适应），遮挡一切下层控制器干扰；退出时从全局 `CameraController` 移除即自动恢复原控制器与视角。
   - **看到的东西**：
     - **待放置角色模型**：临时独立 `previewFilm` + `StageFilmController`（`BaseFilmController` 子类，注册到 `BBSModClient.getFilms()` 走 BBS 原生每帧渲染）绘制 `StubEntity` 角色模型；`getActors()` 返回 `null`（**绝不驱动服务端演员实体**），且只跑关键帧姿态不跑 `applyClientActions`（预览过程不放声音/粒子/命令等副作用）。预览与真实落地共用 `ScenePresets.prepareReplays` 同一份纯数据变换，角色出现在哪、何时动，确认后就出现在哪、何时动。
     - **待放置镜头轨迹与朝向**：在 3D 世界通道画出每台相机的彩色轨迹线、绿起点/红终点、当前预览时刻白色相机位置块与朝向射线，方便从天上直接看镜头走位与构图方向。
     - **整体移动 Gizmo**：位于整组几何中心的红 X / 绿 Y / 蓝 Z 三轴箭头 + 黄色地面水平菱形框与中心方块。
3. **整体移动与视角操作**：
   - 拖动三轴箭头沿世界 X/Y/Z 平移；拖动黄色中心块/地面菱形在 **XZ 水平面**整体平移（射线与水平面求交求解）；按设置步长网格吸附。所有被放置角色模型与所有相机预览轨迹同步加上同一个位移增量（数学上角色帧与镜头世界位姿严格锁定，已有任意旋转组合下的 `kernelTest` 证明）。
   - 也可在卡片顶部 `X / Y / Z` 数字框直接输入放置点坐标；点 `玩家位置`、`镜头前方`（沿当前观察方向前方 4 格并自动贴地）、`贴地 Y`（向下射线碰撞面）、`重置位置`。
   - 视角：**右键拖动**旋转方位与俯角、**中键拖动**平移鸟瞰视野中心、**滚轮**缩放距离；`俯视/斜视` 在 86° 正上方俯视与默认斜俯视间切换，`视角回中` 把视线拉回组中心，`适配视野` 恢复最佳全景距离。
   - 预览动画 `暂停动画 / 播放动画`：让待放置角色按真实轨道动起来，同时当前时刻镜头标记沿轨迹移动，用来检查角色与镜头节奏是否配合。
4. **落地或退出**：点 **`确认加载到影片`**（或回车）→ 先移除全部临时预览模型与鸟瞰控制器 → 把最终 `placement` 写入影片并走完整后置生命周期 → 可选打开校准。点 **`取消（不加载）`**（或 `Esc`）→ 立即销毁预览模型并恢复原相机控制器，**目标影片 0 改动、撤销栈 0 记录**。若放置中途关闭 BBS 界面、切换了影片或卸载世界，每帧安全护栏会自动静默清理临时预览，绝不留孤儿模型或残留相机控制器。
5. **输入路由可靠性**：放置阶段的鼠标按下/松开与 `Esc` 统一走 `MovableCameraTool`（`FilmEditorTool` 钩子在 `UIFilmController` 里排最前，先于 BBS 的人物拾取与自带 gizmo）——HUD 卡片内点击显式转交卡片子控件（按钮与滑条正常响应），卡片外点击交给 Gizmo/视角拖拽，统一消费以阻断底层拾取抢鼠标。滚轮由预览子层原生接收缩放镜头视角。同时自审修掉了「已在 Dashboard 时重复调用 `UIScreen.open` 导致重开整个 Dashboard」的隐患（只在当前菜单不是该 Dashboard 时才打开）。

---

## 0. v1.4：架构职责、镜头控制机制、「镜头不动」根因修复、校准与新界面

### 0.1 插件职责与模块边界（第一性原理）

本插件只做一件事：**让一个相机图层拥有可独立搬运、可相对角色参考的刚体参考系，并把「图层 + 它参考的角色」作为自包含的相对坐标预设跨存档复用。** 不修改 BBS 本体，全部走 BBS 官方事件入口与公开/内部数据模型。

| 模块 | 职责 |
| --- | --- |
| `MovableCameraAddon`（公共入口 `bbs-addon`） | 在 BBS 公共初始化发出 `RegisterCameraClipsEvent` 时把 `movablecamera:movable_camera` 类型注册进 `factoryCameraClips`（必须放公共入口：`bbs-client-addon` 订阅晚于事件发出）。 |
| `MovableCameraClientAddon`（客户端入口 `bbs-client-addon`） | 注册语言、图层属性面板 `UIMovableCameraClip`、预览工具 `MovableCameraTool`（只画 3D 操纵器/轨迹，无悬浮按钮）、Dashboard 面板 `UIPresetManagerPanel`；给 `fromCamera(Camera)` 注入实时上下文提供者。 |
| `core`（纯 Java，零 BBS/MC 依赖） | `Rig`/`RigMath`（SE(3) 刚体群 `W(t) = Ref(t) ∘ Anchor ∘ Local(t)`）、`CurveFit`（自适应细分）、`OverlayMath`（辅助层门禁）、**`LensCalibration`**（校准问题码、运动跨度、SO(3) 夹角、角度解绕、误差/不变量复测模型）。 |
| `clip`（BBS 图层模型） | `MovableCameraClip extends KeyframeClip`（本地八通道 + 基础锚点/角色参考 + `segments` 动态绑定时间表）、`LensCalibrator`（把纯校准模型适配到图层与图层容器，依赖全部注入，可无界面测试）。 |
| `preset`（相对坐标载荷与存储） | `ScenePresets`（捕获/校验/预检反序列化/应用/槽位重绑/平移与循环轨道时间平移）、`PresetEntry`（元数据 + payload + schema 2 校验与 v1 迁移）、`PresetStore`（独立目录、历史、回收站、导入导出、BBS 互通）、`PresetPrecheck`（零 IO 结构/槽位/静态轨迹预检）、`PresetSort`（排序）、`PresetDependencies`（模型/资源/槽位依赖分析）。 |
| `client`（界面与渲染） | `PresetUi`（统一捕获、统一应用生命周期 `applyWithOptions`、过滤/排序/放置/分类/异常反馈助手）、`PresetListRow`（共用两行列表卡片）、`UIPresetBrowserOverlay`（应用向）、`UIPresetManagerPanel`（管理向）、`UICalibrationOverlay`（校准面板）、`AnchorGizmo`/`CameraTrajectory`/`WorldOverlayDraw`（3D 交互与可视化）。 |

### 0.2 BBS 2.7 镜头控制机制（实码核对结论）

画面镜头不是「图层在跑就会动」，必须同时满足 BBS 求值链的每一环：

1. `BBSModClient.getCameraController()` 按优先级选出当前控制器：影片编辑器的 `RunnerCameraController`（优先级 10）需在 `CameraController` 列表中（`UIFilmPanel.enterEditing` 挂上，面板切走 `leaveEditing` 移除）。
2. `RunnerCameraController.setup` 决定画面归谁管：
   - **`manual != null`（飞行模式 `setFlight(true)` 设置了 `runner.setManual(position)`）→ 直接用 `manual` 覆盖画面，图层完全被旁路**；
   - **POV 为 `CAMERA_MODE_FREE (1)`**：`apply(null, ...)` 只把结果写进 `runner.position`，**不写回玩家看到的 `camera`**；
   - **POV 为 `ORBIT / FIRST_PERSON / THIRD_PERSON`**：`apply` 之后立刻被 `UIFilmController.handleCamera` 的轨道/角色相机覆盖；
   - **只有 `POV = CAMERA_MODE_CAMERA (0)` 且非飞行时，`applyClip` 的结果才真正写到屏幕镜头上。**
3. `CameraWorkCameraController.apply` → `context.clips.getClips(ticks)`：筛 `isInside(tick)`（`[tick, tick+duration)` 左闭右开）并按 **`layer` 升序**依次 `apply`。`CameraClip.apply` 先看 `enabled`，再过 envelope 因子；非加性 `applyClip` 直接覆写 `position`，所以**高层级后写覆盖低层级**（BBS 新建影片默认 `IdleClip` 放在 **layer 8**）。
4. `MovableCameraClip.applyClip`：在本地时间 `t = relativeTick + transition` 求 `anchorWorldAt(t, ...)` 与本地键插值，合成 `W = Anchor_world(t) ∘ Local(t)`（加性模式叠加相对 0 帧增量，与 BBS `interpolate(0)-interpolate(t)` 约定一致）。

### 0.3 预设数据结构与预设应用流程（现状契约）

- **库文件**：`<config>/movable-camera/presets/<文件名主名>.json`；外层 `{format:"movablecamera_preset", schema:2, meta:{...}, payload:{...}}`。**v1.4 起文件名主名是权威 id**：非法文件名（中文/空格）或内嵌 id 与文件名不一致时在重载时自愈迁移并回写，保证多次重载 id 恒定、`save` 永远覆盖原文件不增生副本。手工复制 JSON 改个合法英文文件名即自然变成一条独立 id 的新预设。
- **payload 两种形态**：
  - 相机预设（`kind=camera`）：`{"camera": <图层 Map>, "reference": "world"}`，`anchor_pos=(0,0,0)`（旋转保留）、`tick=0`、本地键不动，世界段 `pos` 减原点。
  - 场景（`kind=scene`）：`{"replays": [...], "cameras": [{"clip": {...}, "bind": slot, "offset_tick": 0?}], "reference": "character"|"world", "time_origin": float}`；纯角色预设 `cameras=[]`。
- **统一应用流程 `PresetUi.applyWithOptions`（浏览器与管理面板共用同一入口）**：
  1. 前置校验（结构、`bind`/`slot` 槽位、旧版 `targetEntityId` 必填）→ `ScenePresets.apply` 内部**先对全部相机做预反序列化（preflight）**，失败在改影片前抛出，零半应用数据。
  2. **先停播**（若正在播放），`flushUndo()` 封存此前编辑；在 `preNotify(FLAG_UNMERGEABLE)` + `try/finally postNotify` 单次批处理内写入影片：实例化回放统一做空间平移与**纯 Map 时间平移（含关键帧、属性轨道、动作片段与 `KeyframeLoop` 循环块 `start/source_end/end`）**后一次 `replay.fromData`，并 `film.replayCategories.ensure(category)`；相机强制 `enabled=true`，**放置到所有时间窗重叠的相机图层之上**（用 `findFreeLayerAboveOverlap` 保证不被 layer 8 的默认 `IdleClip` 覆盖，同批多相机依次递增层号）。
  3. `runner.setWork(film.camera)`、刷新回放列表、确保 `runner` 挂在全局 `CameraController`；有相机时**退出飞行 `setFlight(false)`、切到镜头视角 `setPov(CAMERA_MODE_CAMERA)`**、游标设到首个镜头起点并 `restartActions()`（重建 `StubEntity` 并同步 `context.entities`）。
  4. 切到相机时间线，先 `cameraEditor.pickClip(primary)` 再 **`cameraEditor.clips.setSelected(primary)`**（关键：BBS `UIClip` 所有滑条/开关都走 `editMultiple`，而 `editMultiple` 遍历 `UIClips.selection`；只调 `pickClip` 会让右侧面板控件全部静默失效！），时间轴视野 `shiftInto` 对齐片段，`fillData()`，`undoHandler.submitUndo(true)` **提交为单个撤销项（Ctrl+Z 一次完整回滚）**，按「应用后自动播放」开关决定是否立即播放（默认开；「应用并校准…」路径强制停在起点不自动播放）。

### 0.4 「应用预设后镜头无法运动 / 无法交互」根因对照与修复

| 根因（BBS 源码证据） | 后果 | v1.4 修复 |
| --- | --- | --- |
| `addClip` 把捕获时清零的 `layer=0` 传给 `findFreeLayer`，落到 layer 8 默认 `IdleClip` 下方的 0..7 层空隙 | 图层升序求值时被高层 `IdleClip` 完全覆盖，播放/拖动镜头纹丝不动 | `findFreeLayerAboveOverlap` 放到时间窗重叠的所有相机图层之上 |
| 捕获原样带 `enabled=false` | 保存时禁用/后来禁用的图层，应用后依然禁用不跑 | 应用实例化强制 `enabled=true` |
| 应用不切 POV、不退出 `runner.manual` | 在自由/轨道/飞行视角下看到的一直不是图层运镜 | 相机预设统一 `setFlight(false)` + `setPov(CAMERA_MODE_CAMERA)` + 确保 runner 注册 |
| `applyClip` 用实时 `StubEntity.getX()`，而轨迹/操纵器用回放曲线 `curveFrames`；实时实体在运行态按 `cursor+1` 整数帧更新，且回放 `enabled=false` 时不在 `entities` 表 | 实际镜头与轨迹不一致、跳变，或查不到实体退化成把角色局部偏移当世界坐标（镜头掉到原点附近不动） | `applyClip` 与 `UIMovableCameraClip` 打键统一**回放曲线优先（按 `clip.tick + localTime` / `context.ticks + transition` 精确插值）**，找不到回放再回退实时实体；禁用回放也能提供参考帧 |
| 非加性空通道回退：求值用下层镜头反算的 `localBase`，而 `localPoseAt` 用 `0` | 部分通道没打键时轨迹画的和镜头走的不是一条曲线 | 非加性空通道统一本地 `0`（FOV 保持下层 FOV），`applyClip` 与 `cameraWorldAt` 数值严格一致 |
| `UIClipsPanel.pickClip` 不更新 `UIClips.selection`，而 `UIClipsPanel.editMultiple` 遍历 `getClipsFromSelection()` | 应用后右侧属性面板**启用开关、时长、层级、锚点 XYZ/旋转滑条全部点了没反应** | 应用后显式 `clips.setSelected(primary)`；`UIMovableCameraClip` 锚点滑条额外做选中表兜底直写 |
| `OverlayMath.allowOverlays` 把唯一能看运镜的 `CAMERA_MODE_CAMERA` 排除，其他视角又不驱动镜头 | 运镜可见与操纵器/轨迹可见互斥，用户觉得「调不了、没法交互」 | 镜头视角在暂停、非飞行、非录制下也显示轨迹与操纵器；轨道/自由检查视角额外画镜头朝向短线，方便从外部看镜头朝哪走；图层面板加「切到轨道检查 / 切到镜头视角」一键互切 |
| 角色参考的「镜头不动」并非全都能自动编出运动：单帧静态预设本身无关键帧变化 | 静态关键帧被当成故障反复折腾 | 预检 `PresetPrecheck` 与校准 `STATIC_PATH` 明确告知「预设本身为静态轨迹」，引导在摆好构图后「在游标处写入当前视口画面关键帧」或手动打键，绝不伪造随机运动 |
| 撤销未合并、时间平移漏 `KeyframeLoop`、循环切换段先改后 `preNotify` | Ctrl+Z 只撤一半；含循环块回放时间错位；撤销恢复不了删除的切换 | 单撤销封存、`preNotify` 提前到删除之前、`shiftReplayTimeMap` 同步平移循环块 |

### 0.5 校准功能（入口、状态反馈、结果应用）

**四个校准入口：**
1. 图层属性面板「锚点与角色参考」→ **`镜头与校准…`**（直接校准当前图层）与同排 **`切到轨道检查` / `切到镜头视角`** 视角互切按钮。
2. 预设浏览器底部 **`应用并校准…`**（应用后停在片段起点、不自动播放，直接关闭浏览器并打开该新图层的校准面板）。
3. 管理面板固定主操作栏 **`应用并校准`**（应用到当前影片后切过去打开校准面板）。
4. 管理面板固定主操作栏 **`校准当前图层`**（校准影片编辑器当前选中的可移动相机图层，不应用库里的新预设）。

**诊断与状态反馈（`LensCalibration` + `LensCalibrator.inspect`）：**
- 顶部固定状态横幅显示绿色「状态良好」或橙/红色「发现 N 项问题/提醒（M 项可自动修复）」，以及实时测量指标（位移跨度 m、角度跨度°、时长、当前层号）。测量跨度用样本两两最大距离 + SO(3) 旋转测地角（轨迹绕回起点不会被误判静态，yaw 跨 ±180° 或俯仰 ±90° 极点不会误判）。
- 诊断列表按严重度着色，每条两行：**问题是什么 + 为什么会导致镜头不动/不符预期、怎么修**（10 类：`LAYER_DISABLED` 未启用、`HIGHER_LAYER_OCCLUSION` 高层遮挡、`FLIGHT_MANUAL_OVERRIDE` 飞行接管、`BROKEN_BASE_BINDING` 基础角色参考失效、`BROKEN_SEGMENT_BINDING` 切换段引用失效、`ADDITIVE_MODE` 加性增量、`NON_CAMERA_POV` 非镜头视角、`CURSOR_OUTSIDE_CLIP` 游标在图层窗口外、`STATIC_PATH` 轨迹静止、`CHARACTER_TIME_MISALIGN` 角色关键帧与镜头时间窗重叠率低于 30%）。播放中打开校准会先自动暂停再诊断，保证测量稳定。

**校准结果应用（固定底部按钮，绝不藏进滚动区）：**
- **`一键推荐校准`**：只修安全的**状态阻断项**（启用图层、提升到无遮挡最高层、切镜头视角、退出飞行、游标移入片段起点、把失效角色绑定转为世界固定保留原偏移数值）。**绝不擅自移动锚点、不擅自打关键帧、不擅自平移影片共享角色轨道**。纯状态修复还做轨迹不变量复测（前后 33 点最大漂移 ≤ 0.05 格 / 0.5°）。
- **自定义勾选 + `应用所选校准`**：
  - 关闭加性模式；
  - 把图层起始帧移到游标（顺序在置顶计算之前，置顶按最终时间窗计算）；
  - 把参考帧（游标在片内取游标、片外夹到边界）锚点位置精确移动到目标 XYZ 而保持朝向（角色绑定用 `O_new = E(t)^-1 ∘ Target` 在角色系内精确解算）；
  - **在游标处写入当前视口画面关键帧**（精确烘焙当前构图到 `t_ref`；自动关闭加性保证绝对构图语义；`yaw`/`roll` 用 `unwrapAngleNear` 对齐邻近曲线值防 ±180° 反转；若带 `distance` 通道先反向扣除再写位置键）；
  - 平移基础参考角色轨道使角色最早关键帧与图层起点对齐（明确警示会影响该角色其他镜头，默认不勾选；平移带循环块同步移动）。
- **闭环复测与撤销**：每次应用后立即重新采样计算真实误差并常驻显示两行结果（执行了哪些改动 + 实测位置误差 m / 角度误差° 或轨迹最大漂移 + 复测剩余问题数）。目标位置容差 `1e-4` 格、目标姿态容差 `0.05°`。全部图层改动合并为一次撤销步，底部 **`撤销`** 按钮直接调影片编辑器撤销并重新检测。
- **异常拒绝（零部分写入）**：NaN/无穷大目标坐标、未勾选修复时的角色参考帧不可求、取不到视口位姿、角色无关键帧不可对齐时间、图层已被撤销/删除（不在 `film.camera` 中）→ 写前整体拒绝，原数据分毫不动，常驻红字提示具体原因。重复执行同一状态校准第二次 `changes` 为空（幂等）。
- **修复类容差说明**：「在游标写入关键帧」精确到目标点（误差约 1e-5 量级），但会按关键帧插值改变相邻段的曲线形状（正常关键帧编辑语义）；需要整条曲线不动地移动枢轴请用图层面板原有的「枢轴设到镜头(保持画面)」（`rebaseAnchor` + `CurveFit`）。

### 0.6 预设管理界面重构（浏览器与管理面板）

- **统一信息架构**：列表选择 → 看懂预检与详情 → 设置放置 → 应用 / 应用并校准。
  - 浏览器左右栏用 **44% / 56% 比例宽度**（BBS 会记住用户上次拖小的浮层尺寸，固定像素左栏在小尺寸下会挤没右栏，比例宽度不会）。
  - **主操作按钮、状态横幅、未保存标记全部固定在滚动区之外**：浏览器「应用到当前影片」「应用并校准…」「检查依赖」「关闭」固定在右下；管理面板两行固定操作栏（应用/校准组 + 保存/副本/导出/删除组）与两行状态横幅固定在顶部，滚动区只放统计、放置参数和编辑表单。
- **查看与选择效率**：
  - 共用 `PresetListRow` 两行卡片（第一行 `★ 名称`，第二行 `类型 · 时长 · 相机/角色或键数`；槽位错误副标题变橙红并标「需处理」）；点击行只原地更新高亮与颜色，不 `removeAll` 重建列表，滚动位置不跳。
  - 列表副标题对纯角色预设显示真实角色轨道时长与角色数（修复原先纯角色预设恒显示 `0.00s`、键数恒为 0）。
  - **类型过滤全宽**（原先 `UICirculate` 四格挤在左栏 62% 宽，每格 ~35px 文字全截断）；新增**排序**四档（默认：收藏优先再按最近更新；最近使用；最近更新；按名称）。
  - 分类过滤改成**弹出可搜索列表**（显示各分类含子项的数量；选项含「全部分类」「仅根目录」与各文件夹路径）；选父分类现在能筛出整个子树（修复原先 `categories()` 列出父路径、`search` 却只精确相等导致点父分类出空列表的问题）；根目录过滤仍只匹配根目录。
  - 新增**零 IO 即时预检横幅** `PresetPrecheck`：结构错误、槽位越界（与旧版未打包角色严格区分——旧版 `kind=camera` 的 `anchor_mode=1` 可选目标回放；场景槽位越界不能被目标回放参数修复，显示「槽位需修复」并引导打开依赖槽位改绑）、加性、静态镜头、纯角色预设，一目了然。
- **放置与交互细节**：
  - XYZ 输入框加 `forcedLabel`（显示 X / Y / Z，不再三个裸数字并排靠猜 tooltip）；快捷按钮提供 `当前镜头` / `玩家位置` / `镜头前方`（新增：水平朝镜头视线前方 4 格，角色根预设默认推荐，避免角色生成在玩家眼点里或地下）/ `归零`；点快捷按钮只 `setValue` 更新输入框，不销毁重建右侧详情。
  - 旧版未打包角色预设缺目标回放时，管理面板点「应用」直接弹出回放选择器，选完自动继续应用；影片内 0 回放时明确提示先建角色。
  - 导入新捕获/导入的预设时自动重置筛选条件，确保新项在列表中可见并被选中（不会出现「筛选为相机却存了镜头组，以为没保存上」）。
- **草稿保护与异常反馈**：
  - 管理面板编辑元数据实时显示琥珀色 `● 未保存修改` 标记并高亮「保存详情」；点其他行或「刷新」时若有未保存草稿弹出确认（取消/点 X 不丢草稿）；搜索过滤暂时隐藏当前编辑项时保留草稿并提示，绝不静默丢弃。程序化填充输入框用 `fillingForm` 守卫，不会误标脏。
  - 删除失败（文件占用/权限）不再误报「已删除」，而是明确提示「删除失败，预设仍保留在库中」；创建副本名称后缀本地化（`副本` / `Copy`），不再硬编码中文。
  - 导入返回**成功数 + 失败文件明细**（`文件名: 原因` 常驻状态栏第二行展示首条失败原因）；`imports/` 为空时打开目录并用引导文案说明「把 .json 放进去再点导入」；依赖检查队列回调传了刷新监听（浏览器旧版传 `null` 导致修完依赖详情不更新，已修）。
  - 所有应用失败除了 toast 外，还在固定横幅持久显示原因与恢复建议，并 `LOGGER.error` 记录完整异常堆栈。
  - 管理面板新增真正可用的「应用到当前影片」：未打开影片时弹确认一键跳去「影片」面板；已打开影片时先 `dashboard.setPanel(filmPanel)`（触发 `enterEditing` 把 `runner` 挂回全局相机控制器），再走统一 `PresetUi.applyWithOptions`（toast 使用切换前保存的菜单 `UIContext`，面板切换后仍能正常弹通知）。

## 1. 第一性原理：把「图层」定义成一个刚体位姿函数

普通关键帧相机（`KeyframeClip`）把 `x / y / z / yaw / pitch / roll / fov` 直接写在世界坐标里。于是「整段运镜」和「世界」绑死了：想把它挪个地方或转个方向，只能逐个改关键帧。这是坐标参考系选错了。

本插件把所有东西统一成刚体变换（SE(3) 的一个元素）：

- **`Rig`**：位置 `(x, y, z)` + 朝向 `(yaw, pitch, roll)`，角度约定与 BBS `Position` 完全一致。
  - 相机朝向基 `B = Ry(-yaw)·Rx(-pitch)·Rz(-roll)`（把相机局部向量变到世界），其转置就是 BBS `Camera.updateView()` 里的 `R = Rz(roll)·Rx(pitch)·Ry(yaw)`。
- **图层本地关键帧**：`L(t)`，只存在于图层自己的坐标系里（八个通道与普通关键帧图层完全相同）。
- **锚点**：`A`，图层本地坐标系在参考系里的位姿。
- **参考系**：`Ref(t)`。世界模式下 `Ref = I`；角色参考模式下 `Ref(t) = E(t)`，即参考角色的帧（脚底位置 + `角色yaw + 180°` 作为相机 yaw，俯仰可选跟随，`roll = 0`）。
- **相机世界位姿**：

```
W(t) = Ref(t) ∘ A ∘ L(t)
```

### 1.1 预设是「打包单位」：三种预设

| 预设类型（`kind`） | 内容 | 原点（放置点 P 落在哪） |
| --- | --- | --- |
| **相机预设** `camera` | 一个世界锚定的可移动相机图层 | 相机锚点位置 |
| **角色镜头组** `scene`（含相机） | 若干角色回放 + 若干相机图层；角色参考的相机以槽位 `bind` 指向包内角色 | 角色根：参考角色的起点（tick 0 位置）／世界根：相机锚点位置 |
| **角色预设** `scene`（`cameras = []`） | 仅若干角色回放 | 首个角色的起点（tick 0 位置） |

**不变量：一个角色参考的相机图层绝不会脱离它的角色单独成为预设。** `captureScene` 会自动把被引用的角色补进角色列表；浏览器里点「保存为相机预设」时如果当前图层是角色参考模式，也会自动转成「角色镜头组」并连同角色一起打包。

### 1.2 由此直接得到的全部操作（无特例）


| 操作 | 公式 | 说明 |
| --- | --- | --- |
| 默认等于普通关键帧图层 | `Ref=I`，`A=(相机起点, 0°)` | 新建图层时把锚点放在相机起点、旋转为 0，关键帧存 `相机 - 锚点`。纯平移与任何关键帧插值可交换，因此曲线与普通关键帧图层数值等价，但图层已经拥有自己的枢轴。 |
| 整体移动图层 | 只改 `A.pos` | 关键帧不动；相机朝向逐位不变，整条轨迹整体平移。 |
| 整体旋转图层 | 只改 `A.yaw/pitch/roll` | 整条轨迹绕枢轴做刚体旋转，任意两点距离保持。 |
| 在预览里打关键帧 | `L(t) = A(t)⁻¹ ∘ W(t)` | 世界视角看到哪，关键帧就按锚点反算回本地；加性模式的位置增量也会被锚点旋转反向转回本地。 |
| 启用角色参考（世界→角色，不跳画面） | `O = E(t)⁻¹ ∘ A_world(t)` | 切换参考模式或选择/更换参考角色时，在**当前游标帧**换算锚点，镜头画面保持不动，之后随角色运动。 |
| 更换参考角色（不跳画面） | `O' = E_new(t)⁻¹ ∘ (E_old(t) ∘ O)` | 同一套公式：保留当前帧的世界锚点位姿，换到新角色坐标系。 |
| 角色→世界（不跳画面） | `A_world = E(t) ∘ O` | 反向换算，游标帧画面不动，图层变为静态世界锚点。 |
| 枢轴重设到镜头（世界模式） | `L'(t) = A_new⁻¹ ∘ (A_old ∘ L(t))` | 「枢轴设到镜头(保持画面)」：全部采样在写键前完成；distance 先烘进位置再清空；弯曲/非对齐区段按 `CurveFit` 自适应补键（直线平移零加键），一次批处理通知完成改写。 |
| 角色参考的取景 | `O ∘ L(t)`（在角色帧内） | 同一组数字在任意存档、任意角色实例上走同一段求值代码。 |

### 1.3 数值精度说明（「100% 不变」到底是多少）

- **相机角度**：平移锚点 / 放置预设时锚点旋转不变，合成走纯平移快路径，角度**逐位（bit-for-bit）不变**。
- **预设在库里的相对数据**：相机本地键、锚点旋转、角色坐标系内偏移、角色关键帧相对预设原点的位置——捕获→保存→重载→再捕获后**逐位一致**。
- **角色/镜头相对位置**：`相对预设原点`、`相对参考角色` 的差值在 `1e-9` 格以内（双精度的 `(a + P) − P` 舍入，量级 1e-13 格；放置点为 `(0,0,0)` 时相对数据逐位一致）。
- **角色镜头组**：角色关键帧统一减去原点、应用时统一加放置点——纯平移与关键帧插值可交换，曲线形状逐位保持；相机绑定走槽位重绑，实体偏移与本地键**原样复制**。

这些结论都有纯 Java 自测覆盖（见第 5 节）。

### 1.4 借鉴 BBS 原版角色预设（Replay Presets）的对照

| BBS 原版做法（`UIReplayList` / `PresetManager.REPLAYS`） | 本插件的借鉴与对应实现 |
| --- | --- |
| 回放列表右键 → `presets`，把选中回放存成 `{"replays": [replay.toData(), ...]}`，放在 `config/bbs/settings/presets/replays/<文件夹>/<名字>.json` | `BbsReplayPresets.isBbsReplayPreset` 识别同一格式；`PresetStore.importFile` 把 BBS 回放预设导入为**角色预设**（`scene` + `cameras=[]`），并按 BBS 的文件夹层级映射为预设 `category` |
| 粘贴回放（`pasteReplay`）：`film.replays.addReplay()` + `fromData`，再把回放自己的 `category` 文件夹在影片里建出来（`film.replayCategories.ensure`） | `ScenePresets.applyScene` 同样把每个打包角色的 `category` 规范化并 `film.replayCategories.ensure`，角色回到 BBS 回放列表里自己的文件夹；捕获对话框的分类字段用参考角色的文件夹预填 |
| 预设按文件夹组织，浏览时进/出文件夹 | 浏览器与管理面板提供「分类（文件夹）」过滤器（读取 `PresetStore.categories()` 的父子路径），并新增「角色预设」类型过滤 |
| 回放预设的数据就是完整 `Replay.toData()`（形态/关键帧/属性轨道/动作/标签/文件夹） | 角色镜头组的 `replays` 数组即为同一份数据；导入导出纯数据树转换（不丢未知字段） |
| 预设可复制粘贴、跨影片复用 | 角色预设 / 角色镜头组应用时在原影片新建回放并重绑相机；`exports/` 导出本插件格式；另外可把打包角色**反向导出为 BBS 回放预设**（`*.replay.json`）带回 BBS 使用 |

---

## 2. 功能与使用
### 2.1 可移动相机图层（相机时间线里的新 Clip 类型）

在影片编辑器的相机时间线添加 Clip 菜单里选择 **「可移动相机图层」**。属性面板：

- **和普通关键帧图层完全相同的部分**：启用、标题、层级、起始帧、时长、包络、关键帧编辑（x/y/z/yaw/pitch/roll/fov/distance 曲线）、加性开关。
- **「锚点与角色参考」分组**：
  - 参考模式：`世界坐标` / `角色参考`（切换时自动换算锚点，**游标帧画面不跳**）
  - 锚点位置 X/Y/Z、锚点旋转 yaw/pitch/roll（世界模式下 = 图层在世界/世界参考系中的位姿；角色模式下 = 在角色坐标系内的常量偏移 O）
  - 角色模式下显示：**参考角色**按钮（打开影片回放列表；选谁就以谁为参考，并保留当前帧画面）、`跟随角色俯仰`
  - 按钮：`枢轴设到镜头(保持画面)`（世界模式）、`重置锚点`

**标准流程（制作一个围绕角色的镜头并做成可跨存档的预设）**
1. 在相机时间线上右键（或快捷键打开添加列表）→ 在类型列表底部选 **「可移动相机图层」** 新建图层，像普通关键帧图层一样飞镜头、打关键帧（默认世界模式，锚点在相机起点）。
2. 把参考模式切到 `角色参考`（镜头不动）。
3. 点「选择角色回放」选你的角色 → 镜头仍在当前游标帧原地不动，此后跟随该角色（想换参考角色随时再选，镜头在当前帧同样不跳）。
4. 在游标帧调整构图（或直接编辑关键帧/锚点偏移）。
5. 选中该图层，在右侧属性面板「锚点」分组底部点并排的 **「保存为相机预设」**：因为图层是角色参考模式，会**自动连同参考角色一起打包**成「角色镜头组」。
6. 打开任意其他存档的影片 → 选中（或新建）一个可移动相机图层 → 在图层面板点 **「镜头预设」** → 选中该预设 → 选放置点（放角色起点）→ 应用：角色与相机一起加入并自动重绑，相对构图与来源存档完全一致。

### 2.2 编辑器里的预设浏览器（v1.4 重构）

选中一个「可移动相机图层」后，右侧属性面板「锚点」分组底部两排按钮：
- 第一排：**「镜头与校准…」**（打开当前图层校准面板）与 **「切到轨道检查 / 切到镜头视角」**（视角互切，方便在“看镜头运动”与“外部环绕拖锚点”间无缝切换）。
- 第二排：**「镜头预设」**（打开预设浏览器，660×86% 比例尺寸）与 **「保存为相机预设」**（一键捕获，按共享打包规则存库）。

浏览器浮层结构：
- **左栏（浏览与选择）**：搜索框 → 全宽四档类型过滤（全部 / 相机预设 / 角色镜头组 / 角色预设）→ 分类选择按钮（弹可搜索分类列表，显示子树计数，支持父分类子树过滤与「仅根目录」）+ 收藏开关（`☆/★ 收藏`）→ 排序选择（默认 / 最近使用 / 最近更新 / 按名称）→ 结果计数 → 两行式预设卡片列表（原地高亮刷新）。底部固定：重置筛选与排序、导入 BBS 原版预设 + 刷新库、保存为相机预设 + 打包角色为组合预设…。
- **右栏**：
  - 顶部固定摘要：名称、类型/时长/相机与角色数、根类型与绑定角色名、**预检横幅**（结构/槽位/静态/旧版/纯角色/就绪 5 色状态）与依赖状态行。
  - 中部滚动区（只放配置与信息）：放置 XYZ（带 X/Y/Z 标签）、`当前镜头` `玩家位置` `镜头前方` `归零`、旧版目标回放绑定（仅 legacy 预设）、**「应用后自动播放」开关（默认开）**、应用规则说明（自动置顶/镜头视角、Ctrl+Z 单步撤销）、分类/描述/标签/时间统计。
  - 底部固定状态横幅（成功绿/警告橙/失败红，两行常驻显示结果或错误原因与建议）与固定按钮：**`应用到当前影片`**（成功后关闭浮层立即进入镜头视角并播放/停在起点，键盘与 3D 操纵立即可用）、**`应用并校准…`**（停在起点并直接打开校准面板）、`检查依赖`、`关闭`。

捕获：
- `保存为相机预设`：世界锚定图层 → 相机预设；角色参考图层 → 自动连同参考角色打包为角色镜头组（有切换段角色引用时一并自动收进包内）。
- `打包角色为组合预设…`：勾选一起打包的角色（参考角色锁定强制包含）填名称/分类/标签/描述 → 角色镜头组；未选中可移动图层时变为纯角色预设对话框。
- 新建/导入成功后自动清空筛选，保证刚存进来的预设立刻出现在列表里并处于选中态。

### 2.3 预设库管理面板（Dashboard 任务栏「可移动相机预设库」，v1.4 重构）

- **顶部全局栏**：库标题与筛选计数（`显示 M / 共 N 个`），右侧固定 `导入`（扫描 `imports/` 递归 `.json`，含子文件夹→分类、BBS `replays`/`clips` 格式；空目录时打开目录并给引导说明）、`BBS 导入`（直读 BBS `presets/replays` 与 `presets/clips` 不动原文件，失败项列出原因）、`刷新`（有未保存草稿先确认）、`目录`（打开插件库根目录，含 trash/history）。
- **左栏（272px）**：搜索、全宽类型过滤、分类弹选 + 收藏开关、排序、`显示/共数` 计数、两行卡片列表、底部固定「重置筛选与排序」。
- **右栏（固定顶部两行按钮 + 两行状态横幅，以下滚动）**：
  - 第一行：**`应用到当前影片`**（无打开影片时确认跳去「影片」面板；有影片时切到影片编辑器并完整执行应用生命周期）、**`应用并校准`**、**`校准当前图层`**（对编辑器当前选中的图层做校准）、`检查依赖`。
  - 第二行：`保存详情`（有未保存修改时变绿高亮）、`创建副本`（副本名后缀本地化）、`导出`、`导出BBS角色`（`*.replay.json`）、`删除`（确认后进 `trash/`，写盘失败如实报错不误报成功）。
  - 状态横幅：预检提示、保存/删除/导入/失败明细常驻可见（例如 `导入成功 N 个，X 个失败：文件名: 原因`）。导入后自动对所有新项做依赖检查，有问题按队列弹依赖报告（逐项重绑或改槽位）。
  - 滚动详情：概览与统计（镜头键数与角色轨道键数分开列出、时长含 `offset_tick` 与角色轨道跨度）、应用放置参数（XYZ + 四个快捷位 + 自动播放开关 + legacy 绑定）、元数据表单（名称/分类/标签/描述/收藏，实时 dirty 徽标与切换确认防丢稿）。

### 2.4 存储位置

```
<游戏目录>/config/movable-camera/          ← 插件自己的目录，不在任何存档内
  presets/<id>.json                        每个预设一个自包含文件
  presets/.history/<id>/<时间戳>.json      覆盖保存前的历史版本（最近 5 个）
  trash/<id>-<时间戳>.json                 删除的预设
  imports/                                 把导出的 .json 丢进来点「导入」；支持子文件夹（→ 预设分类）与 BBS 原版回放预设
  imports/imported/                        已导入的文件按原相对路径归档在这里
  exports/                                 点「导出」写到这里；「导出为 BBS 角色预设」写 *.replay.json
```

### 2.5 预设文件格式（schema 2）

```jsonc
{
  "format": "movablecamera_preset",
  "schema": 2,
  "meta": {
    "id": "p19b2...", "name": "过肩镜头", "description": "…", "category": "角色/过肩",
    "tags": ["角色", "过肩"], "favorite": true, "kind": "scene",   // "camera" | "scene"
    "created_at": 0, "updated_at": 0, "last_used_at": 0, "usage_count": 3,
    "source": "影片文件名"
  },
  "payload": {
    // ① 相机预设（kind = camera，仅世界锚定）：
    "camera": { "type": "movablecamera:movable_camera", "duration": 80,
                "anchor_mode": 0, "anchor_pos": {"x":0,"y":0,"z":0},
                "anchor_yaw": 30, "anchor_pitch": 0, "anchor_roll": 0,
                "x": {"keyframes":[…]}, "y": {…}, … },
    "reference": "world",

    // ② 角色镜头组 / 角色预设（kind = scene）：
    "replays": [ /* 角色回放数据，x/y/z 关键帧已减去预设原点；label 保留角色名 */ ],
    "cameras": [ { "clip": { /* 相机图层数据，anchor_entity=""，anchor_slot=bind */ }, "bind": 0 } ],
    "reference": "character"   // "character" = 原点为参考角色起点；"world" = 原点为相机锚点/首个角色起点
  }
}
```

**相对坐标契约（`ScenePresets`，schema 2）：**
- 原点 `root`：
  - 角色根（`reference=character`，主相机引用了包内角色）：`root = 参考角色 tick 0 的位置`；
  - 世界根：`root = 主相机锚点位置`；纯角色预设：`root = 首个角色 tick 0 的位置`。
- 捕获：所有打包角色的 `x/y/z` 关键帧统一 `-root`；世界锚定相机的 `anchor_pos` 归零（保留旋转）；角色参考相机保留角色坐标系内的 `anchor_pos`(O) 与本地键不动，`anchor_entity` 清空，`anchor_slot = bind = 角色槽位`。
- 应用：所有角色 `+P`；世界锚定相机 `anchor_pos + P`；`bind >= 0` 的相机把 `anchor_entity` 设为新建角色的 stable id、`anchor_slot = bind`。
- 全程只有**整条曲线的常量平移**（与任何插值可交换）与**槽位→新 id 的重绑**，没有任何按存档的坐标换算。

### 2.6 兼容 v1 预设

- v1 的 `scene`（`reference="replay"`）加载时自动迁移为 `reference="character"`。
- v1 的相机预设若 `anchor_mode=1`（未打包角色），保留为 legacy：详情提示「旧版未打包角色的预设：应用时需手选目标回放」，应用面板出现「绑定目标回放」按钮；应用后重新捕获就会自动升级为自包含的角色镜头组。

### 2.7 多角色动态绑定（角色切换时间表）

- **模型**：一个图层有一个「基础绑定」+ 一个按起始帧排序的切换列表 `segments`。第 i 个切换覆盖 `[start_i, start_{i+1})`，最后一个覆盖到图层结束；基础绑定在第一个切换之前生效。每个切换自带：`start`（图层内相对帧）、`mode`（世界固定 / 角色参考）、`entity`（影片内回放句柄；打包为预设后换成 `slot` 槽位）、`pos/yaw/pitch/roll`（参考系内偏移）、`followPitch`。
- **不跳画面**：在游标帧 T 点「在游标处切换角色…」选一个角色（或「世界固定」）时，先用**左极限** `A_world(T⁻)` 求切换前一刻的世界锚点，再算 `O_new = E_new(T)⁻¹ ∘ A_world(T⁻)`（世界固定则为 `O_new = A_world(T⁻)`）。切换帧两种绑定求值结果完全相同：位置、朝向连续；此后镜头随新角色运动（或冻结在原地）。再次在同帧切换会替换该切换；同一函数也保证切换段编辑里世界↔角色互换不跳。
- **时间表 UI**：Clip 面板新增「角色切换时间表」分组：`在游标处切换角色…`（列表含「世界固定」与全部回放）、`清除全部切换`、每个切换一行 `@起始帧 → 角色: 名称 / 世界固定`；点行打开「编辑绑定切换」浮层（起始帧、绑定方式、角色选择、跟随俯仰、偏移 XYZ/旋转、删除）。
- **预设与跨存档**：捕获角色镜头组会自动把所有被引用角色（基础 + 所有切换）补进 `replays`，每个切换把运行时 id 转成 `slot`；应用时按 `slot` 重新绑定到新实例化的角色。`needsEntity()` / `validateScene` 对切换槽位做同样校验，损坏的槽位会被依赖检查报告并可在报告中改绑。
- **关键帧 / 轨迹 / 操纵器**：`anchorWorldAt(t, leftLimit, frames)` 是唯一的活动绑定入口；打关键帧、轨迹采样、操纵器编辑、重设枢轴（`rebaseAnchor` 按每个关键帧所在时刻的活动绑定求值后清除时间表）都走它。

### 2.8 3D 空间操纵器（根节点 Gizmo）

- **显示条件**：相机时间线可见且选中了「可移动相机图层」（启用且勾选「显示根节点操纵器」），处于暂停且非飞行、非角色第一人称、非录制的预览态（含镜头视角）。位置 = 当前游标帧的活动锚点世界位姿（按回放曲线求参考帧，与实际镜头求值一致）。
- **三轴移动**（红 X / 绿 Y / 蓝 Z 箭头，约 72px 恒定屏幕长度）：按下后每帧用相机鼠标射线与轴线的最近点参数 `t`，平移增量 `(t_now − t_start)·axis`；轴与视线近乎平行时退化为屏幕投影法。
- **三轴旋转**（绕 X/Y/Z 的三环，约 52px 半径）：以屏幕中心角增量累积旋转角（可连续多圈），方向由投影环的旋向自动判定；结果为绕世界轴、过锚点自身位置的刚体旋转（`B' = R_axis(θ)·B`，欧拉分解回 BBS 角度）。
- **写回**：目标世界锚点 → 活动绑定偏移：角色参考 `Offset = E(t_cursor)⁻¹ ∘ target`；世界绑定 `Offset = target`（若目标角色回放已不存在，拖动时自动把该失效绑定转为世界固定使修改立即可用）。按下拖动前先 `flushUndo()` 封存旧编辑，松手 `markLastUndoNoMerging()` 合并为一次撤销。角色模式下仍写入该绑定的偏移，因此拖动的是「角色相对的取景」。拖动结束调用 `markLastUndoNoMerging()`，播放开始时自动取消拖动。

### 2.9 相机轨迹可视化

- 每帧从当前图层数据实时采样（每帧步长 1 tick，极长镜头上限 240 采样）：相机世界位姿 = `compose(anchorWorldAt(t), localPoseAt(t))`，与求值、轨迹、操纵器共用同一套函数，所以拖动锚点/操纵器/修改关键帧/增删切换都会即时反映。
- 标记：折线（游标之前灰蓝、之后青色）、关键帧 tick 处黄色点（8 个通道的键取并集）、起点绿点、终点红点、游标处当前相机位置洋红大点。绘制方式与 BBS 自身运动路径一致（相机相对坐标 + 朝向相机的带宽度条带 + 像素尺寸立方块，关闭深度测试）。
- 可在 Clip 面板用「显示相机轨迹（预览）」「显示根节点操纵器（预览）」两个**互相独立**的开关控制（关操纵器不再连带隐藏轨迹）。两者在暂停的非录制预览态绘制（**包括镜头视角 `CAMERA_MODE_CAMERA`**，暂停时拖锚点可直接看到取景变化）；播放中、角色第一人称、飞行、取戏录制与视频录制/导出（含预热）隐藏。在轨道/自由等非镜头视角下，轨迹末端还会绘制镜头朝向短线与十字方向标，便于从外部辨认预设镜头朝哪看。

### 2.10 预设依赖检查

- `PresetDependencies.analyze(entry)`（注入 `exists/textReader/formTypeKnown` 的纯函数重载可单测）检查：
  1. 结构：`replays` / `cameras` 列表、每个角色的 `form`；形态类型（`bbs:model` 等）是否已注册；
  2. 资源：递归扫描形态数据里形如 `namespace:path.ext` 的链接（模型、贴图、声音、视频、结构等）；存在的 `.json` 模型再读入文本、扫描其内部引用的贴图等（一层深度、去重、防循环）；
  3. 绑定：基础 `bind` 与每个角色切换 `slot` 是否指向包内角色槽位。
- **触发点**：管理器「导入」完成后自动检查全部新导入预设（有问题则通知并逐个弹出报告，可用「仍然应用/继续」处理下一个）；预设浏览器点「应用到当前影片」前检查，有问题先弹报告；管理面板详情新增「检查依赖」按钮随时手动检查。
- **修复方案**：`重新绑定…` 弹出预填原链接的输入框，通过 `replaceLink` 把 payload 中该链接（或模型内部缺失时改绑父模型链接）全部替换并保存重查；绑定槽位失效时列出所有打包角色槽位按钮（`绑定到角色 #k 名称`）调用 `reassignBinding` 一键改绑；纯数据损坏则明确显示无法自动修复；报告底部始终有「仍然应用」，不会把用户卡死。

---

## 3. 代码结构

```
movable-camera/
  build.gradle / gradle.properties / settings.gradle   Fabric Loom 1.15，MC 1.20.1，BBS 2.7-1.20.1（mod_version=1.5.0）
  src/main/java/com/movablecamera/
    MovableCameraAddon.java          公共入口（bbs-addon）：注册图层类型 + RegisterSettingsEvent 注册 BBS 设置模块
    core/                            纯 Java 内核（零 BBS/MC 依赖，kernelTest 直接测）
      Vec3.java  Rig.java  RigMath.java  CurveFit.java  OverlayMath.java  LensCalibration.java
      PlacementMath.java             放置数学：射线-轴参数、水平面交点、网格吸附、鸟瞰位姿、HUD 矩形与整组包围半径
    clip/
      MovableCameraClip.java         图层 Clip（本地键 + 锚点/角色参考 + 时间表；curveFirstLookup 统一曲线参考帧）
      AnchorSegment.java  AnchorSegments.java   动态绑定切换段与时间表（preNotify 在删改之前）
      LensCalibrator.java            校准适配执行器（注入容器/角色曲线/时间跨度/平移器；前置拒绝 + 闭环复测 + 幂等）
    preset/
      PresetKind.java  PresetEntry.java  ScenePresets.java（含 prepareReplays 预览/确认同源变换）  PresetStore.java
      PresetPrecheck.java  PresetSort.java         零 IO 预检与四档排序
      PresetLibraryValue.java  MovableCameraSettings.java   BBS 设置模块/栏位标记与持久化参数（双端安全）
      BbsReplayPresets.java  BbsClipPresets.java   BBS 原版回放/镜头预设互通
      PresetDependencies.java        依赖分析、重绑资源与改绑槽位
    client/                          客户端入口、UI 与 3D 渲染（bbs-client-addon）
      MovableCameraClientAddon.java  注册 Clip 面板/工具/语言/设置控件（UIValueMap）/预览层（不再注册下部面板）
      MCKeys.java  PresetSettingsLabels.java   全部文案 key（322 个，中英同步）与设置标签预热
      UIMovableCameraClip.java       图层属性面板（锚点、角色参考、显示开关；底部无预设调整栏）
      PresetUi.java  PresetListRow.java   确认后的 applyWithOptions 生命周期与共用两行卡片
      PlacementStage.java            非提交放置舞台：临时 previewFilm/StageFilmController、鸟瞰相机、3D 平移 Gizmo、确认/取消
      PlacementOverlayElement.java   预览上的非模态放置 HUD 卡片（设置 BBS 官方 RegisterPreviewOverlaysEvent）
      UIPresetLibrarySettingsView.java      嵌入 BBS 设置「预设库」栏的完整预设库控件（RegisterValueWidgetsEvent）
      PresetLibrarySettingsOpener.java      直达 BBS 设置本插件预设库栏的工具方法
      UIPresetBrowserOverlay.java    大窗预设浏览/捕获（其加载按钮统一进入放置舞台确认后才写影片）
      UICalibrationOverlay.java      校准面板（固定顶部健康指标、问题卡列表、校准参数、固定底部按钮与复测结果）
      UISceneCaptureOverlay.java  UIDependencyOverlay.java  UISegmentEditOverlay.java
      MovableCameraTool.java  AnchorGizmo.java  CameraTrajectory.java  WorldOverlayDraw.java
      MovableCameraStore.java
  src/main/resources/
    fabric.mod.json
    assets/movablecamera/assets/lang/{zh_cn,en_us}.json
  src/test/java/com/movablecamera/
    core/RigMathSelfTest.java        纯 Java 内核与 LensCalibration 自测（28 项）
    preset/PresetStoreSelfTest.java  存储/载荷/重绑/容器仲裁/校准闭环自测（31 项，真实磁盘与真实 Clips 求值）
  tools/check_keys.py                校验 MCKeys 与两份语言文件完全同步且零未用键
```

---

## 4. 构建与自测

环境：JDK 17+（本机 `C:\vf_work\setup\jdk-21.0.12.1+1`），以及本机 Maven 仓库里的 BBS 2.7-1.20.1（由 BBS 仓 `gradlew publishToMavenLocal` 发布）。

```bash
export JAVA_HOME=/c/vf_work/setup/jdk-21.0.12.1+1
./gradlew clean build storeTest   # clean + 编译 + remapJar + kernelTest(28) → build/libs/bbs-movable-camera-1.5.0.jar + storeTest(31)
./gradlew kernelTest             # 纯 Java 定位内核 / OverlayMath / LensCalibration（28 项）
./gradlew storeTest              # 存储/载荷/容器仲裁/校准闭环（31 项，真实磁盘 + 真实 Clips 求值路径）
python tools/check_keys.py       # 校验 MCKeys 与 zh_cn/en_us 完全同步（322 个 key，missing/extra/unused 均为 0）
```

若需严格保证构建缓存与临时文件全部在项目目录内（例如不允许写用户目录 `.gradle`），可额外设置：
`GRADLE_USER_HOME=<项目>/movable-camera/.gradle-home`、`TMP/TEMP/TMPDIR=<项目>/movable-camera/build/tmp`、`JAVA_TOOL_OPTIONS=-Djava.io.tmpdir=...`，并以 `--no-daemon --offline` 运行（`.gradle-home/` 已在 `.gitignore` 中忽略）。

---

## 5. 本轮反思后的修复与优化清单

**设计层（角色参考语义）**
1. 角色参考从「影片内追踪任意回放」改为**预设内相对参考**：角色参考的图层保存时强制连同参考角色打包（`captureCamera` 自动转角色镜头组、`captureScene` 自动补入并锁定参考角色）；应用时由预设实例化角色并自动重绑，不再需要目标存档里手选实体。
2. 新增**纯角色预设**（无相机），捕获对话框在未选中可移动图层时可用；`ScenePresets.captureCharacters` + 校验/应用支持 `cameras=[]`。
3. 场景坐标契约统一：角色根/世界根/纯角色都以 `tick 0` 的角色位置或相机锚点为原点，所有角色键 `-root` 存、`+P` 还原（纯平移、逐位保持曲线）。
4. `anchor_slot` 记录图层属于预设的哪个角色槽位，捕获/应用往返不依赖存档内 id；`ScenePresets` 对 `bind` 与 `anchor_mode` 做前置校验（角色参考必须指向包内槽位，世界相机忽略 bind），校验失败在进入批量编辑前抛出，避免 `preNotify/postNotify` 失衡。
5. 预设格式升级 schema 2，v1 自动迁移（`replay`→`character`），旧版未打包角色的相机预设保留 legacy 路径并明确提示。

**逻辑 bug 修复**
6. **切换参考模式跳画面**：原实现直接改 `anchor_mode`，锚点数值被重新解释导致镜头瞬移，且「吸附构图」此时是恒等操作无法修复。现改为坐标换算：世界→角色 `O = E(t)⁻¹∘A`、角色→世界 `A = E(t)∘O`、更换角色 `O' = E_new⁻¹∘E_old∘O`，全部在游标帧保持画面连续；选角色/换角色时同一套 `rebindToCharacter` 处理（包括先切模式后选角色的流程）。
7. **`rebaseAnchor` 采样污染**：原来边采样边改写关键帧，自动切线可能读取已被改写的邻居；改为两阶段（先对全部关键帧 tick 采样，再统一写回），并覆盖全部 6 个通道的 tick。
8. **角色参考下打关键帧的锚点回退**：编辑器实体表尚未就绪时，原来会退化成把偏移当世界锚点；现 `anchorForKeying` 在实时实体缺失时用回放曲线在游标帧求值。

**UI bug 修复**
9. 预设浏览器点击列表行后高亮不刷新 → 行点击走 `refreshList()` 重绘高亮。
10. 过滤/搜索后已选预设被隐藏但仍显示详情并可被误应用 → 浏览器与管理器都在列表变化时把选中项收敛到可见列表（自动选第一项或清空）。
11. 参考模式按钮的初始可见性在首次 `fillData` 前不正确 → 构造时按当前模式初始化。
12. 预设详情里统计文案改为走本地化标签并分行，避免半中半英与超宽溢出；角色根/世界根/参考角色槽位与名称均显示。
13. 选角色的浮层列表选择后不自动关闭 → 回调内 `picker.close()`。

**v1.2 借鉴 BBS 角色预设后的补充修复**
14. 浏览器浮层原本向长期存活的 `PresetStore` 注册监听器且依赖 `onClose` 反注册；若整个界面直接销毁（未触发 close）会泄漏旧浮层 → 移除监听器，改为捕获动作后显式 `refreshList()`（浮层是模态的，库不会被外部并发修改）。
15. 应用角色镜头组时补齐 BBS 的回放文件夹逻辑：`category` 规范化 + `film.replayCategories.ensure`，否则带文件夹的角色加入影片后可能不出现在回放文件夹树里。
16. 导入改为**递归**扫描 `imports/`：子文件夹映射为预设分类、已消费文件按相对路径归档，避免整目录拷贝 BBS 预设时丢子文件夹/重名覆盖。
17. 浏览器/管理面板类型过滤扩展为四档（全部 / 相机预设 / 角色镜头组 / 角色预设），并新增分类（文件夹）过滤器；纯角色预设应用后自动切到回放编辑器，确保用户立刻看到新加入的角色。
18. 导入 BBS 回放预设采用纯数据树改写（不实例化 `Replay`），不依赖 Minecraft 启动引导、不丢本插件不认识的字段，并可在无客户端环境下自测。

**v1.3 新功能的正确性要点**
19. **切换连续性**：新增 `dynamicBindingSwitchKeepsTheAnchorContinuous` 内核测试证明 `O_new = E_new(T)⁻¹∘A_world(T⁻)` 在切换帧给出完全相同的相机位姿；左极限语义（`activeAt(T, leftLimit=true)`）由 `anchorScheduleSegments` 覆盖，保证同帧重复切换/替换时仍按切换前状态求新偏移。
20. **角色范围内打键**：`anchorForKeying` 改为按关键帧所在时刻的活动绑定求锚点（实时实体优先、缺失时回退到回放曲线），不再只看基础绑定。
21. **重设枢轴与切换共存**：`rebaseAnchor` 对每个关键帧按其时刻的活动绑定求世界位姿再改写，并清空切换表（之后统一为世界锚点）；不会把多角色时间段错当成单一锚点。
22. **世界锚点切换段的相对坐标**：捕获/应用时世界固定切换段的 `pos` 与基础锚点、角色关键帧一样做 `-root/+P` 平移；角色参考切换段保持角色坐标系偏移不变并按 `slot` 重绑。
23. **操纵器**：移动用世界轴射线最近点（平行退化到屏幕投影）；旋转采用逐帧角度累积防跨越 ±180° 跳变，方向由投影环旋向判定；拖动期间切换段/基础绑定按游标所在的**活动绑定**回写偏移（`Offset = E(t)⁻¹∘Target`），播放开始时自动取消拖动。
24. **轨迹**：与求值共用 `anchorWorldAt`/`localPoseAt`，因此移动/旋转/切换/改键即时生效；每 tick 采样（上限 240），深度位于相机后方的段自动跳过。
25. **依赖检查**：模型内部缺失资源无法在预设内直接改写 → 修复目标自动指向父模型引用；列表替换采用原位替换；绑定改绑同步更新 `bind`/`anchor_slot`/段 `slot`/`mode` 并通过 `needsEntity()`/`validateScene` 复核。


**v1.3.1 正确性修复与镜头连续性（B 组）**
26. **辅助层不污染成片**：轨迹与操纵器不再出现在播放（含暂停播放预览）、镜头视角（`CAMERA_MODE_CAMERA`）、角色第一人称、飞行、取戏录制与视频录制/导出（含预热）中；`showGizmo` / `showPath` 完全解耦（v1.3.2 起悬浮按钮整体移入图层面板，预览区不再绘制按钮）；修正 `WorldOverlayDraw.depthOf` 的 JOML 行列（`m02/m12/m22`）。
27. **重设枢轴与 ValuePoint 通知正确性**：`rebaseAnchor` 将已烘焙的 `distance` 清空并用单次 `preNotify/postNotify(FLAG_UNMERGEABLE)` 事务包裹；`CurveFit` 对偏离线性的区段自适应细分（直线平移零加键），新键用 `insertInheriting` 保留邻近键插值样式。`ValuePoint` 修改统一 `new Point(...)` 后再 `set`，不再污染撤销前快照。`AnchorSegments.removeAt` 补全 `preNotify/sync/postNotify`。
28. **换角色不跳画面共用换算**：基础绑定与切换段统一走 `rebindBaseToCharacter` / `rebindSegmentToCharacter`（`O_new = E_new⁻¹ ∘ A_old`，缺失目标不改动原绑定）。切换段编辑浮层（B3）在游标处于该段生效区间时按**游标帧**求连续偏移（改完当下画面不跳），游标在段外时按切换起点 `start` 求（切换边界连续）。
29. **`fromCamera` 上下文与客户端钩子（B1）**：新增 `fromCamera(Camera, ClipContext)`、`(Camera, FrameLookup)`、`(Camera, float, FrameLookup)` 重载；BBS 原生 `UIClips` 调用的默认 `fromCamera(Camera)` 通过客户端注入的 `liveContextProvider`（`UIScreen.getCurrentMenu()` → 活跃 `UIFilmPanel.getRunner().getContext()`）拿到实时 `entities`，在角色参考下同样正确；无上下文环境（服务端/无界面）安全退回原行为。`MovableCameraClip` 本身零客户端类引用。
30. **其余边界收口**：场景捕获锁定全部 `referencedCharacterIds()`；空过滤清空选中与草稿；分类过滤存分类名字符串；依赖检查支持 `id` 空回退 `type`、嵌套子形态类型、`replaceLink` 仅限形态数据且跳过标题/标签、槽位改绑越界拦截；BBS 回放原点按 tick 排序后取 tick0；`PresetStore` 写盘成功才更新内存、历史备份防同毫秒撞名、监听器遍历副本；清理 CameraTrajectory.MAX_SAMPLES 与 9 个未用文案 key。

**v1.3.3 预设应用链路根因修复（第一性原理）**
31. **根因一：只写数据树、不重建 BBS 实体缓存**。BBS 的 `BaseFilmController` 用独立的 `entities` map（按回放 stable id 存 `StubEntity`）来驱动和渲染角色，每次 `updateEntities` 遇到 `entities.get(id) == null` 直接跳过；相机角色参考 `contextLookup` 读的也是相机上下文 `context.entities`（由 `UIFilmController.createEntities()` 一次性同步）。原 `ScenePresets.apply` 只往 `film.replays` / `film.camera` 塞数据，新角色既没有 `StubEntity`（不更新、不渲染），又让角色参考镜头查不到实体而退化成把偏移当世界位姿——这就是「角色没加载、镜头轨道和角度也不对」的主根因。现在统一由 `PresetUi.applyToEditor` 在应用后执行：停播 → 刷新回放列表行 → 设游标 → `filmPanel.restartActions()`（服务端 `RESTART` + `controller.createEntities()` 重建并同步 `context.entities`）→ `filmPanel.fillData()` → 切面板并选中新增 Clip / 回放。
32. **根因二：回放关键帧用影片绝对帧号、相机用图层相对帧号，时间轴错位**。角色键存在录制时的原始帧号（例如 200–260），应用后游标在 0 时角色会一直停在首键冻结 200 tick；而相机 `clip.tick` 被设为游标、立刻开始走，两者完全不同步。现在捕获写入 `time_origin`（镜头组取 `clip.tick`，纯角色取全包最早关键帧帧号），应用按 `r.shift(游标 - time_origin)` 用 BBS 原生方法整体平移回放的位置/姿态/属性轨道/动作片段帧号，使角色与相机从游标帧同步起播、相对时序（多角色错拍、动作配合）完全保留；旧的无 `time_origin` 预设自动按包内最早关键帧帧号对齐。
33. **根因三：默认放置点在世界原点 `(0,0,0)` 导致角色/枢轴出现在视野外**。预设存的是相对原点的偏移，默认 `P=(0,0,0)` 会把角色放到 `(0,0,0)`（常在地下或离片场很远）。浏览器打开时默认把放置点设为当前相机位置（仍可手动归零或改取玩家/相机位置）。
34. **BBS 原版预设互通补齐**：新增 `BbsClipPresets` 支持 `{"clips":[...]}`（BBS 时间轴右键 Presets 保存的格式）中的本插件世界锚定图层（单个→相机预设；多个→保留相对锚点间距与 `offset_tick` 起播帧偏移的多相机包；未打包角色的角色参考图层明确拒绝而非静默错位）；管理面板和浏览器都提供 **「导入 BBS 原版预设」**，直接读取 `config/bbs/settings/presets/replays` 与 `presets/clips`（不移动原文件、按来源去重、子目录映射分类），也可把 `{"clips":[...]}` 丢进 `imports/` 点导入。`importFile` 对非 `clips` 文件不再触发 `BBSMod` 类初始化（保持纯 JVM 自测可用）。
35. **序列化与自测补强**：捕获/应用的角色平移与相机重建统一走纯数据 Map 副本 + 注入 `IFactory` 一次反序列化出最终图层；新增 4 项端到端自测（相机预设写盘重载后轨道逐点平移 + 角度/FOV 精确恢复；基础 `bind` 与段 `slot` 独立重绑到不同新角色 id 及世界段平移、配合模拟实体表验证求值；`shiftReplayMap`/`packageTimeOrigin` 纯数据不变量；BBS 回放/镜头预设导入、去重、非本插件图层跳过与多相机 `offset_tick`）。`storeTest` 22→26 项全过。


**v1.3.2 图层类型注册入口与预设按钮归位**
31. **修复图层类型不进右键列表（根因）**：`RegisterCameraClipsEvent` 在 `BBSMod.onInitialize`（公共初始化）第 481 行就发出，而 `bbs-client-addon` 入口要到 `BBSModClient` 第 505 行才被 BBS 注册进事件总线——此前把 `onCameraClips` 写在客户端入口 `MovableCameraClientAddon` 里，订阅时事件早已发完，类型从未进入 `BBSMod.getFactoryCameraClips()`。现移到公共入口 `MovableCameraAddon.onCameraClips`（`Icons.CAMERA`、公共包），客户端右键列表底部出现「可移动相机图层」，服务端 clip 反序列化与 `ScenePresets.captureCamera` 的 `toData/fromData` 工厂往返也一并具备类型。
32. **悬浮按钮移除、并入图层功能面板**：删除 `MovableCameraTool` 的右上角 `镜头预设` 浮动按钮、`layoutButton` 和 UI `render` 绘制（`MovableCameraTool` 仅保留 Gizmo/轨迹世界渲染与交互）；`UIMovableCameraClip` 锚点分组底部新增一排两个并排按钮「镜头预设」（打开预设浏览器）和「保存为相机预设」（一键按共享规则捕获当前图层入库）。捕获逻辑抽为 `PresetUi.captureAndStore`，浏览器按钮与图层面板按钮共用。

---

## 6. 已验证 / 未验证（如实说明）

**已验证（本机实际执行）：**
- `./gradlew clean build` 与 `./gradlew build storeTest` 成功，产出 remap 后的插件 jar `build/libs/bbs-movable-camera-1.5.0.jar`（构建全程使用项目内隔离 `GRADLE_USER_HOME` 与 `build/tmp`）。
- `RigMathSelfTest` **28/28** 通过：v1.4 的 26 项全部保留通过 + v1.5 新增 2 项放置数学测试（射线-轴最近点、射线-地面交点、网格吸附、鸟瞰位姿直指目标与仰俯高度关系、HUD 卡片边界；任意旋转组合下整组平移 `delta` 时角色帧与镜头位姿严格同步锁定）。
- `PresetStoreSelfTest` **31/31** 通过：v1.4 的 30 项全部回归通过 + v1.5 新增 1 组同源回放准备测试（`prepareReplays` 空间/时间/循环块平移正确且不修改源 payload）。既有覆盖范围包括：
  1. **真实容器仲裁测试**：在 layer 8 放置覆盖 0..200 帧的 `KeyframeClip` 模拟 BBS 默认 `IdleClip`，捕获禁用状态源图层并应用 → 新图层位于更高层且启用，用 `CameraClipContext` 遍历 `target.getClips(tick)` 逐层求值，多 tick（含小数 `transition`）画面位姿与期望预设轨迹精确一致（不是 555 的 IdleClip 常量位姿）；非重叠高层图层不虚增层号；部分通道为空的图层 `applyClip` 与轨迹公式逐点一致。
  2. 纯 Map 时间平移覆盖关键帧、属性轨道 `tracks[].channel`、动作片段 tick 与 `KeyframeLoop` 的 `start/source_end/end`；`packageTimeOrigin` 计入属性轨道与动作 tick、`packageMaxTick` 计入属性最大 tick；负平移动作 tick 收敛到 0、循环块不丢。
  3. 非 ASCII 文件名与内嵌 id 不一致文件在 `reload` 自愈迁移，多次 `save`/重载后目录中只有 1 个 `.json` 且 id 恒定；父分类子树过滤、根目录过滤、副本本地化后缀生效。
  4. `PresetPrecheck`（静态判定、场景槽位越界 vs 旧版未打包角色严格区分）与 `PresetSort` 排序（不改原列表）；`LensCalibrator` 完整闭环（禁用+高层遮挡+失效角色绑定检测 → 推荐校准修复并真实 `Clips` 求值确认镜头恢复运动 → 第二次运行 `changes` 为空幂等；锚点 XYZ 对齐残差 ≤ 1e-4；NaN 目标与角色帧缺失拒绝且零部分写入；角色坐标系内位置对齐残差达标；yaw 348°~352° 曲线上烘焙 6° 构图自动解绕为 ~366° 不转大圈；**加性图层烘焙构图自动关闭加性并经真实 `applyClip` 验证输出精确等于目标位姿**；角色时间错位检测与对齐幂等）。
- `tools/check_keys.py`：`MCKeys` 与 `zh_cn.json` / `en_us.json` **322 个 key 完全对齐**（missing / extra / missing fields / unused fields 全为 0）。

**未验证（本机没有可启动渲染的 Minecraft 游戏客户端）：**
- 游戏内 UI 的真实像素渲染、字体宽度、不同 GUI 缩放（特别是 GUI scale auto=3 时 640×360 逻辑像素）下的滚动与点击手感、BBS 记住旧版窗口尺寸后的小窗体验（代码已做比例宽度与固定 CTA 防挤压，但未截图实测）。
- 真实服务端联机（BBS 服务端 `ActionState.RESTART`/`SEEK` 同步）与角色 `actor` 演员实体下的表现；无界面测试覆盖的是回放曲线与 `StubEntity`/容器求值路径，未启动真实服务端网络栈。
- 鼠标真实事件流拖动 3D 操纵器在镜头视角下的手感、飞行与镜头视角切换时的视觉跳跃体验。

**进游戏冒烟测试清单（v1.4 重点核对项）：**
1. **默认 IdleClip 遮挡场景**：新建影片（默认带 layer 8 `IdleClip`）→ 在当前游标打开一个带运动的相机预设点「应用到当前影片」→ 应立即切到镜头视角从片段起点播放、镜头明显按预设运动；看时间线，新图层应在比 8 更高的层。
2. **应用后右侧控件立即可交互**：应用后停在起点（关自动播放或点「应用并校准…」），在右侧改 `锚点 X/Y/Z`、切 `启用` 开关、改 `时长` → 数值应真正改变、画面/锚点即时响应（验证 `UIClips.selection` 同步）。按一次 `Ctrl+Z` → 整个预设（角色+相机）一次完整撤销消失，不会留下半截角色。
3. **非镜头视角应用**：先切到轨道（Orbit）或自由视角甚至开启飞行模式再应用预设 → 应自动退出飞行并回到镜头视角运镜。
4. **角色参考与轨迹一致**：应用含角色的镜头组 → 角色在游标起点与镜头同步开始运动；暂停时无论镜头视角还是点「切到轨道检查」，轨迹与镜头实际位置一致；拖动彩色三轴箭头/旋转环 → 镜头或构图立即跟随，松手后一次 Ctrl+Z 可撤销拖动。
5. **预检与静态预设提示**：找一个只有一帧键的图层保存为预设 → 浏览器选中它时顶部预检应显示橙色「静态预设，镜头不会移动」，而不是应用后无提示。
6. **旧版与损坏槽位区分**：对 v1 未打包角色相机预设，点「应用并校准…」会提示选目标回放；对槽位越界场景预设，显示「槽位需修复」并可用依赖浮层改绑槽位，不再出现手选目标回放也救不了的死循环。
7. **一键推荐校准**：手动把某图层 `enabled` 关掉、放到低层让 layer 8 的 IdleClip 覆盖它、切到轨道视角 → 打开「镜头与校准…」→ 列表应列出禁用/遮挡/非镜头视角问题 → 点「一键推荐校准」→ 顶部变绿、复测显示轨迹零漂移，切回起点播放镜头恢复运动；底部点「撤销」可回退这次校准。
8. **精确位置与构图校准**：勾选「把参考帧锚点位置移动到下方目标 XYZ」并填一组目标坐标 → 点「应用所选校准」→ 结果栏显示实测误差 ≤ 0.0001 格（通过）。再勾选「在游标处写入当前视口画面关键帧」→ 当前帧画面精确等于你摆好的视口画面。故意把目标 X 填异常（或删了参考角色不勾修复）→ 应弹拒绝原因且原数据不变。
9. **管理面板工作流**：在 Dashboard「可移动相机预设库」选中预设 → 直接点顶部「应用到当前影片」（自动切回影片编辑器并运镜）；改名称不点保存 → 顶部出现 `● 未保存修改` → 点另一行应弹确认，取消后草稿还在 → 点「保存详情」后草稿标记消失。
10. **分类与排序**：建 `运镜/环绕` 分类预设 → 分类选择器点父目录 `运镜` 能同时看到父分类与子分类下预设；切换「最近使用 / 最近更新 / 按名称」顺序正确；在「相机」筛选下捕获一个角色镜头组 → 筛选自动重置且新预设被选中高亮。
11. **导入异常反馈**：往 `imports/` 放 1 个正常预设和 1 个改坏的 `.json` → 点「导入」→ 状态栏显示成功 1 个及失败文件名与原因，不整批失败也不静默吞错。
12. **BBS 原版预设互通**：「BBS 导入」导入 `presets/replays` 与 `presets/clips` 中的预设并应用；从本插件导出 `*.replay.json` 放回 BBS 回放预设目录可用 BBS 原生 Presets 粘贴。
13. **既有功能回归**：飞镜头打关键帧 → 切角色参考（选角色，游标帧不跳）→ 保存为相机预设（自动打包为角色镜头组）→ 跨存档应用；动态切换时间表连续性与依赖检查修复流程。

---

## 7. 设计取舍与已知限制

- **加性模式**：本插件里加性贡献 = 本地关键帧 `interpolate(0) - interpolate(t)`（与 BBS `KeyframeClip` 及其 `insertAdditiveKeyframe` 存储约定一致），位置增量先按锚点基旋转再叠加到下层相机；预设会保留源图层的加性标志，需要独立复现运镜时可在校准中勾选「关闭加性模式」或先关加性再保存。在加性图层上执行「写入当前构图关键帧」会自动关闭加性以保证绝对构图精确。
- **枢轴重设（`rebaseAnchor`）**：在基准采样时刻精确，直线平移与无变形的曲线零加键；弯曲或非对齐参考变换下由 `CurveFit` 在容差（默认位置 0.01 格、姿态角 0.2°，样本上限 2048）内自适应补键，并非无限密离散。UI 的「枢轴设到镜头」按钮仍在世界模式显示。
- **应用放置只做平移**（与 BBS「移动影片」一致）；要整体转向请旋转相机图层锚点或应用后调整。
- **打包角色的数据**：原样保存回放完整数据（形态、关键帧、属性轨道、动作片段）。若引用了只存在于来源存档资源包里的外部模型/图片，目标存档需有相同资源包（资源包本身是全局的）。
- **角色根场景的原点是参考角色 tick 0 位置**：所以放置点 = 「这个角色起点放在哪」，与相机预设的「相机锚点放在哪」语义不同（详情面板会标明根类型；v1.4 对含角色的预设默认把放置点设在当前镜头水平前方 4 格，防止角色出现在视点内或远处地下）。
- **校准中的角色时间平移有作用域代价**：平移的是影片里该回放自身的轨道，会影响同一影片里引用该角色的其他镜头，因此默认不勾选且仅在使用者明确勾选后执行；「修复失效绑定为世界固定」保留的是原偏移数值（角色丢失后局部偏移直接作为世界坐标）。
- **内部类依赖**：BBS 插件 API 合约不含 `Film`/`Replay`/`UIElement` 等；本插件按 BBS 2.7 源码编译，升级 BBS 后若内部签名变化需重新编译适配。
