# SignPalette（告示牌调色板）

> **v26.3.1 · Minecraft 26.3 · Fabric 0.20.1 · Java 25 · 纯客户端 · MIT**

一个为 **Minecraft 26.3（Fabric）** 打造的纯客户端告示牌调色与排版增强 Mod。打开普通告示牌或悬挂式告示牌编辑界面时，会在两侧呈现高 DPI 抗锯齿的**液态磨砂玻璃（Liquid Frosted Glass）**纯中文工具面板，支持**单色连续取色**、**线性渐变色生成**、**单行/全文原样复制**、纯中文样式排版与实时彩色富文本预览。

零服务端依赖，兼容原版及支持 `&#rrggbb` 与 `&` 格式代码的多人服务器插件生态（如 **EssentialsX / CMI / TAB** 等）。

---

## 核心特性

### 左侧面板：单色 / 渐变双模式调色盘
顶部内置带滑动纯白高光胶囊的玻璃分段开关 **`单色` | `渐变`**，复用同一套取色盘、色相条、Hex 编辑框与 4×4 预设色网格，紧凑高效：

* **2D 饱和度 / 明度色盘（SV Box）**：支持点击定位与按住连续拖动，鼠标移出控件边界仍按 `[0, 1]` 钳制平滑响应；原生高 DPI 双环抗锯齿取色光标在极亮与极暗区域均清晰可见。
* **水平色相彩虹条（Hue Slider）**：`0° → 360°` 平滑拖动（滑至最右端不回跳），实时刷新上方 SV 色盘（仅在色相变化时上传纹理，拖动 SV 光标零纹理上传）。
* **渐变色模式（v2.0.0 新增）**：
  * **起止色槽位 + 一键反转（`⇄`）**：默认 `#ff6b6b → #4ecdc4`（持久化至 `config/signpalette.json`），当前编辑槽位以纯白高亮外环与「正在编辑：起始色 / 终点色」提示标明；拖动色盘、色相条、修改 Hex 或点选 4×4 预设色均实时更新当前槽位。
  * **实时水平渐变预览条**：基于 `DynamicTexture` + `NativeImage` 按需缓存生成，仅在起止色或尺寸/缩放变化时更新，零每帧重传。
  * **智能渐变生成引擎**：支持**选中片段局部渐变**（自动继承选区前生效样式）或**整行渐变**；基于 `String.codePoints()` 完美兼容中文与 Emoji；逐字保留 `&l / &o / &n / &m / &k`（支持对已渐变文本无损重刷）；未启用下划线（`&n`）或删除线（`&m`）时自动跳过空白字符以节省长度；单字使用起始色，空文本或超出 `256` 字符上限时弹出轻提示。
* **实时色值预览与 Hex 编辑栏**：
  * 固定 `&#` 前缀的 6 位十六进制输入框，兼容大小写及粘贴 `#eeaa6b`、`&#eeaa6b`、`0xeeaa6b`，支持双击全选、`Ctrl+A/C/V/X`、方向键选区；满 6 位自动反向同步色盘与色相条。
  * 右侧主按钮随模式自动切换为 **`插入`**（单色）或 **`应用渐变`**（渐变）；按 `Enter` 确认执行并自动归还焦点，按 `Esc` 还原并失焦。
* **4×4 常用预设色网格**：内置 16 个高频精选色，悬停显示中文色名与色码（极暗色值在深色提示框内自动提亮 hex 文字确保可读性）。
* **最近使用颜色（8 格 LRU）**：自动记录并去重最近使用颜色，持久化保存至 `config/signpalette.json`（渐变模式下在垂直空间充裕时同步展示）。

### 右侧面板：3 分区 2 列网格排版（v2.0.0 重构）
采用极轻盈的半透明纯白玻璃材质与左右渐隐微光分割线，自上而下分为 3 个清晰分区：

1. **文本样式**：2×2 高频网格（**加粗** `&l` | *斜体* `&o` / 下划线 `&n` | 删除线 `&m`）+ 2 列（乱码特效 `&k` | 重置样式 `&r`）。按钮文字本身实时呈对应样式，并自动高亮光标处当前生效的样式。
2. **内容复制（v2.0.0 新增）**：2 列等宽按钮：
   * **复制本行**：原样复制当前编辑行（保留 `&#rrggbb` 与 `&x` 格式代码）。
   * **复制全文**：以 `\n` 拼接全部 4 行原始文本，保留中间空行并自动裁掉末尾连续空白行（全空时不覆盖剪贴板并提示「内容为空」）。
   * 复制成功后按钮文案在 **`1.5` 秒**内平滑切换为 **`已复制 ✓`** 并带柔和纯白高光边框，随后自动恢复并归还键盘焦点。
3. **快捷操作**：2 列等宽按钮——**清除格式**（仅移除合法 `&#[0-9a-fA-F]{6}` 与 `&[0-9a-fk-orA-FK-OR]`，保留 `A & B`、`AT&T` 等普通 `&` 符号）与 **隐藏面板**（收起后右上角保留「展开调色板」胶囊按钮，状态持久化）。

### 智能编辑与实时预览
* **单色防堆叠替换**：光标左侧紧邻颜色代码时原地替换，不产生 `&#aaaaaa&#bbbbbb`。
* **拖动实时改色**：单色模式下拖动色盘或色相条时，若光标前已有 `&#rrggbb`（即使后接 `&l&o`），自动实时同步替换色值。
* **先色后样顺序保护**：光标前紧邻样式代码（如 `&l&o`）时插入颜色，自动重排为 `&#eeaa6b&l&o`，防止颜色重置样式。
* **重复样式防呆**：连续样式链内不重复叠加相同的 `&l&l` 或 `&r&r`。
* **焦点无缝归还**：除显式点击 Hex 输入框外，所有操作后均可直接键盘打字；Hex 输入框聚焦时拦截键盘与中文 IME 预编辑。
* **行宽限制适配**：校验告示牌行宽时自动剥离格式代码后按可见文本像素宽度判断，同时设置 `256` 字符硬上限保障封包安全。
* **顶部实时富文本预览条**：启用时自动微调原版标题高度，与告示牌木板保留 `8px–10px` 清晰间距；所见即所得渲染当前编辑行，**悬停可预览全部 4 行完整彩色效果**。底层发往服务器的 `messages[]` 始终保持原始纯文本格式代码不变。

### 视觉与兼容性
* **原生 HiDPI 抗锯齿 & 双后端安全**：按 `Window.getGuiScale()`（`1x–4x`）生成物理像素级解析 SDF 圆角面板、九宫格遮罩与取色光标，彻底消除高缩放下的圆角锯齿；100% 基于 MC 26.3 官方 `GuiGraphicsExtractor` 与缓存 `DynamicTexture`，**零原始 OpenGL / `RenderSystem` 调用**，兼容 OpenGL 与 Vulkan 后端。
* **严格防重叠响应式布局**：同时支持普通落地/墙面告示牌与悬挂式告示牌；严格避开底部 `200px` 原版「完成 / 取消」按钮中心禁区及 `16px` 安全间隙（`±116px`），顶部预留 `>= 22px` 避开常见左上角 HUD，预览条宽度 `<= 196px` 且与两侧保持留白；超窄屏自动折叠。

---

## 环境要求与安装

| 依赖项 | 要求版本 |
| :--- | :--- |
| **Minecraft** | `26.3` |
| **Fabric Loader** | `>= 0.20.1` |
| **Fabric API** | `0.169.0+26.3`（或同系列 `26.3` 版本） |
| **Java** | `>= 25` |

1. 安装对应版本的 **Fabric Loader** 与 **Fabric API**。
2. 前往 [Releases](https://github.com/XYun553/SignPalette/releases) 下载最新版 `signpalette-26.3.1.jar`（普通玩家无需下载 `-sources.jar`），放入客户端 `.minecraft/mods/` 目录。
3. 启动游戏，右键编辑任意普通告示牌或悬挂式告示牌即可使用（零服务端依赖，无额外前置 UI 库）。

---

## 预设色表（4×4）

| 第一行 | 第二行 | 第三行 | 第四行 |
| :--- | :--- | :--- | :--- |
| 墨黑 `&#1c1c1e` | 深灰 `&#57606f` | 钴蓝 `&#3742fa` | 天青 `&#54a0ff` |
| 翡翠绿 `&#2ecc71` | 荧光绿 `&#55ff55` | 青碧 `&#1abc9c` | 冰蓝 `&#48dbfb` |
| 朱砂红 `&#e74c3c` | 珊瑚粉 `&#ff6b6b` | 绛紫 `&#9b59b6` | 樱粉 `&#ff9ff3` |
| 琥珀橙 `&#f39c12` | 明柠檬 `&#ffd32a` | 银灰 `&#a4b0be` | 纯白 `&#ffffff` |

---

## 配置文件

首次启动会自动生成：`<游戏目录>/config/signpalette.json`（向后兼容 v1.0.0 配置文件）

```json
{
  "uppercaseHex": false,
  "livePreviewBar": true,
  "dragUpdatesExistingColor": true,
  "smartStyleOrder": true,
  "ignoreFormatCodesInLineWidth": true,
  "panelCollapsed": false,
  "gradientStartColor": "ff6b6b",
  "gradientEndColor": "4ecdc4",
  "recentColors": [
    "eeaa6b",
    "ff6b6b",
    "54a0ff"
  ]
}
```

| 配置项 | 默认值 | 说明 |
| :--- | :---: | :--- |
| `uppercaseHex` | `false` | 是否输出大写十六进制色码（如 `&#EEAA6B`） |
| `livePreviewBar` | `true` | 是否显示顶部实时富文本预览条 |
| `dragUpdatesExistingColor` | `true` | 单色模式下拖动取色盘/色相条时是否实时更新光标前的色码 |
| `smartStyleOrder` | `true` | 插入颜色时是否自动重排到连续样式代码之前 |
| `ignoreFormatCodesInLineWidth` | `true` | 校验告示牌行宽时是否忽略格式代码宽度（上限 256 字符） |
| `panelCollapsed` | `false` | 是否默认折叠左右面板 |
| `gradientStartColor` | `"ff6b6b"` | 渐变模式默认/上次使用的起始色（6 位 Hex） |
| `gradientEndColor` | `"4ecdc4"` | 渐变模式默认/上次使用的终点色（6 位 Hex） |
| `recentColors` | `["eeaa6b", ...]` | 最近使用颜色 LRU 列表（最多保存 8 个） |

---

## 从源码构建

本项目基于 **Minecraft 26.3 无混淆官方命名**、**Java 25** 与 **Gradle 9.8.2**（已内置 Gradle Wrapper）：

```bash
# 运行单元测试（JUnit 5，共 34 项）
./gradlew test

# 编译并打包 JAR（产物位于 build/libs/）
./gradlew clean test build

# 启动开发环境客户端
./gradlew runClient
```

Windows PowerShell 可将 `./gradlew` 替换为 `.\gradlew.bat`。

### 目录结构

```text
src/
├── main/
│   ├── java/com/signpalette/
│   │   ├── SignPaletteClient.java        # 客户端入口
│   │   ├── config/SignPaletteConfig.java # JSON 配置、渐变起止色与最近颜色 LRU
│   │   ├── logic/                        # 纯 Java 核心逻辑（ColorUtils / FormatCodeEngine / GradientEngine / SignTextParser）
│   │   ├── ui/                           # 控制器、防重叠响应式布局、HiDPI 液态玻璃渲染与独立控件
│   │   └── mixin/                        # AbstractSignEditScreen 与 TextFieldHelper 轻量级接入
│   └── resources/
│       ├── fabric.mod.json
│       ├── signpalette.mixins.json
│       └── assets/signpalette/lang/      # zh_cn.json（纯中文）与 en_us.json
└── test/                                 # JUnit 5 单元测试（颜色、插入与复制、渐变、解析、配置、多分辨率布局）
```

---

## 许可证

本项目基于 [MIT License](LICENSE) 开源。
