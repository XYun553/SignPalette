# SignPalette（告示牌调色板）

> **Minecraft 26.2 · Fabric 0.20.1 · Java 25 · 纯客户端 · MIT**

一个为 **Minecraft 26.2（Fabric）** 打造的纯客户端告示牌调色与排版增强 Mod。打开普通告示牌或悬挂式告示牌编辑界面时，会在两侧呈现现代极简磨砂玻璃（Frosted Glass）风格的纯中文工具面板，并在告示牌上方提供实时彩色富文本预览。

零服务端依赖，兼容原版及支持 `&#rrggbb` 与 `&` 格式代码的多人服务器插件生态（如 **EssentialsX / CMI / TAB** 等）。

---

## 核心特性

### 左侧面板：连续取色与颜色代码
* **2D 饱和度 / 明度色盘（SV Box）**：支持点击定位与按住连续拖动，鼠标移出控件边界仍按 `[0, 1]` 钳制平滑响应；双环抗锯齿取色光标在极亮与极暗区域均清晰可见。
* **水平色相彩虹条（Hue Slider）**：`0° → 360°` 平滑拖动，实时刷新上方 SV 色盘（仅在色相变化时上传纹理，拖动 SV 光标零纹理上传）。
* **实时色值预览与 Hex 编辑栏**：
  * 左侧色块预览当前颜色（点击可直接插入）。
  * 中间固定 `&#` 前缀的 6 位十六进制输入框，兼容大小写及粘贴 `#eeaa6b`、`&#eeaa6b`、`0xeeaa6b`，支持双击全选、`Ctrl+A/C/V/X`、方向键选区；修改满 6 位后反向同步色盘与色相条。
  * 按 `Enter` 确认插入并自动归还焦点，按 `Esc` 还原未完成输入并失焦。
* **4×4 常用预设色网格**：内置 16 个高频精选色，悬停显示中文色名与对应色码（极暗色值在深色提示框内自动提亮文字保证可读性），单击即同步取色器并插入。
* **最近使用颜色（8 格 LRU）**：自动记录并去重最近插入或拖动选取的颜色，持久化保存至 `config/signpalette.json`。

### 右侧面板：纯中文文本样式与快捷操作
* 全部按钮均为纯中文，且按钮文字本身实时展示对应样式效果，同时高亮光标当前生效的样式：

| 按钮文案 | 插入代码 | 效果说明 |
| :--- | :---: | :--- |
| **加粗** | `&l` | 粗体 |
| *斜体* | `&o` | 斜体 |
| 下划线 | `&n` | 下划线 |
| 删除线 | `&m` | 删除线 |
| 乱码特效 | `&k` | 随机跳动字符 |
| 重置样式 | `&r` | 重置颜色与所有样式 |

* **清除本行格式**：仅移除当前行中合法的 `&#[0-9a-fA-F]{6}` 与 `&[0-9a-fk-orA-FK-OR]` 代码，保留纯文本与普通 `&` 符号（如 `A & B`、`AT&T`）。
* **隐藏面板 / 展开调色板**：一键收起左右面板，右上角保留精致胶囊按钮随时展开，状态持久化保存。

### 智能编辑体验
* **颜色防堆叠替换**：光标左侧紧邻颜色代码时，再次选色直接原地替换，避免生成 `&#aaaaaa&#bbbbbb`。
* **拖动实时改色**：拖动 SV 色盘或色相条时，若光标前已有 `&#rrggbb`（即使后面跟着 `&l&o`），自动实时同步替换色值。
* **先色后样顺序保护**：Minecraft 中颜色代码会清空其前面的样式。当光标前紧邻样式代码（如 `&l&o`）时插入颜色，自动重排为 `&#eeaa6b&l&o`。
* **重复样式防呆**：同一连续样式链内不会重复叠加相同的 `&l&l` 或 `&r&r`。
* **焦点无缝归还**：除显式点击 Hex 输入框外，任何点选色块、拖动色盘或点击样式按钮操作后均可直接键盘打字；Hex 输入框聚焦时拦截键盘与中文 IME 预编辑，防止误输入告示牌正文。
* **行宽限制适配**：校验告示牌行宽时自动剥离格式代码后按可见文本像素宽度判断，同时设置 `256` 字符硬上限保障封包安全。
* **实时富文本效果预览条**：位于标题与告示牌之间，所见即所得渲染当前编辑行；**悬停预览条可查看全部 4 行的完整彩色预览**。底层发往服务器的 `messages[]` 始终保持原始纯文本格式代码不变。

### 视觉与兼容性
* **OpenGL / Vulkan 双后端安全**：100% 使用 MC 26.2 官方 `GuiGraphicsExtractor` 与缓存 `DynamicTexture` 绘制圆角磨砂玻璃面板与折光描边，零原始 OpenGL / `RenderSystem` 调用。
* **响应式防遮挡布局**：同时覆盖普通落地/墙面告示牌与悬挂式告示牌，自动适配窗口尺寸与 GUI Scale（`1x–4x`），支持完整模式、紧凑模式与超窄屏自动折叠，确保不遮挡告示牌本体与原版「完成」按钮。

---

## 环境要求与安装

| 依赖项 | 要求版本 |
| :--- | :--- |
| **Minecraft** | `26.2` |
| **Fabric Loader** | `>= 0.20.1` |
| **Fabric API** | `0.161.0+26.2`（或同系列 26.2 版本） |
| **Java** | `>= 25` |

1. 安装对应版本的 **Fabric Loader** 与 **Fabric API**。
2. 将 `signpalette-x.x.x.jar` 放入客户端 `.minecraft/mods/` 目录。
3. 启动游戏，右键编辑任意普通告示牌或悬挂式告示牌即可使用（无需任何服务端安装，无额外前置 UI 库）。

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

首次启动会自动生成：`<游戏目录>/config/signpalette.json`

```json
{
  "uppercaseHex": false,
  "livePreviewBar": true,
  "dragUpdatesExistingColor": true,
  "smartStyleOrder": true,
  "ignoreFormatCodesInLineWidth": true,
  "panelCollapsed": false,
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
| `dragUpdatesExistingColor` | `true` | 拖动取色盘/色相条时是否实时更新光标前的色码 |
| `smartStyleOrder` | `true` | 插入颜色时是否自动重排到连续样式代码之前 |
| `ignoreFormatCodesInLineWidth` | `true` | 校验告示牌行宽时是否忽略格式代码宽度（上限 256 字符） |
| `panelCollapsed` | `false` | 是否默认折叠左右面板 |
| `recentColors` | `["eeaa6b", ...]` | 最近使用颜色 LRU 列表（最多保存 8 个） |

---

## 从源码构建

本项目基于 **Minecraft 26.2 无混淆官方命名**、**Java 25** 与 **Gradle 9.8.2**（已内置 Gradle Wrapper）：

```bash
# 运行单元测试（JUnit 5）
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
│   │   ├── SignPaletteClient.java       # 客户端入口
│   │   ├── config/SignPaletteConfig.java# JSON 配置与最近颜色 LRU
│   │   ├── logic/                       # 纯 Java 核心逻辑（颜色、解析、智能插入）
│   │   ├── ui/                          # 控制器、响应式布局、玻璃/色盘渲染与控件
│   │   └── mixin/                       # AbstractSignEditScreen 与 TextFieldHelper 接入
│   └── resources/
│       ├── fabric.mod.json
│       ├── signpalette.mixins.json
│       └── assets/signpalette/lang/     # zh_cn.json（纯中文）与 en_us.json
└── test/                                # JUnit 5 单元测试（逻辑、配置、响应式布局）
```

---

## 许可证

本项目基于 [MIT License](LICENSE) 开源。
