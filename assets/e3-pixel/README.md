# E3 奶油粉彩像素风（Pastel Lo-Fi Pixel）完整美术资产包规范

> **风格基准**：[style_e3_pastel_lofi_pixel.png](../../art-concepts/style_e3_pastel_lofi_pixel.png)  
> **总计资产数量**：**78 张可直接接入游戏的分层 PNG**（1 背景 + 1 镂空房屋框 + 4 墙纸 + 4 透明房间硬装 + 48 独立透明家具 + 16 独立透明 UI 图标 + 4 张 4×4 母图）及 4 张验收/界面概念预览图（`preview_assembly_demo.png`、`preview_style_families.png`、`ui_mockup_desktop.png`、`ui_mockup_mobile.png`）。

---

## 一、目录与资源清单

```text
assets/e3-pixel/
├── README.md                              # 本规范文档
├── preview_assembly_demo.png              # 5层实机拼装验收图（每间房展示1套同风格异色全家福 + 防混色测试）
├── preview_style_families.png             # 4风格跨品类家族对照图（每行=异色但同风格的灯饰+壁画+摆件）
├── backdrop/
│   └── bg_backdrop.png                    # 16:9 全局暖米白 Lo-Fi 像素背景
├── house/
│   └── house_frame.png                    # 2336×1752 RGBA 2×2 镂空房屋木框与屋顶（4房间全透明）
├── wallpapers/                            # 4色全幅墙纸（内置色盲友好微暗纹）
│   ├── wallpaper_red.png                  # 蜜桃珊瑚红（菱形花瓣暗纹）
│   ├── wallpaper_blue.png                 # 天空粉蓝（贝壳波纹暗纹）
│   ├── wallpaper_yellow.png               # 奶油黄油黄（四角星点暗纹）
│   └── wallpaper_green.png                # 抹茶薄荷绿（植物叶片暗纹）
├── rooms/                                 # 4个房间硬装前景层（1152×864 RGBA，上墙全透明、底边齐平）
│   ├── room_bedroom_base.png              # 卧室（空床头柜 + 床上留白 + 右侧空木架）
│   ├── room_bathroom_base.png             # 浴室（白瓷砖裙边 + 浴缸洗手台 + 右侧空木架）
│   ├── room_livingroom_base.png           # 客厅（沙发茶几唱片柜 + 左侧落地灯位 + 右侧空木架）
│   └── room_kitchen_base.png              # 厨房（原木厨台灶具冰箱餐桌 + 右侧空木架）
├── sheets/                                # 3张 2048×2048 RGBA 4×4 家具母图（便于后续统一微调/打包图集）
│   ├── sheet_lamps_4x4.png                # 灯饰 4风格×4颜色
│   ├── sheet_wall_hangings_4x4.png        # 壁画 4风格×4颜色
│   └── sheet_curios_4x4.png               # 摆件 4风格×4颜色
└── furniture/                             # 48张独立 256×256 RGBA 透明精灵（自带2px柔白防混色描边）
    ├── lamps/                             # lamp_{modern|antique|retro|unusual}_{red|blue|yellow|green}.png (16张)
    ├── wall_hangings/                     # hanging_{modern|antique|retro|unusual}_{red|blue|yellow|green}.png (16张)
    └── curios/                            # curio_{modern|antique|retro|unusual}_{red|blue|yellow|green}.png (16张)
└── ui/                                    # 《同梦》(Same Dream) 配套 UI 像素图标与双端排版概念图
    ├── sheets/sheet_ui_icons_4x4.png      # 16个 UI 像素图标透明母图 (2048×2048 RGBA)
    ├── icons/                             # 16张独立 256×256 透明 UI PNG (react_*, emote_*, paint_*, token_*, icon_*)
    └── mockups/
        ├── ui_mockup_desktop.png          # 16:9 桌面端对局主界面概念图（含悬停高亮与小纸条区）
        └── ui_mockup_mobile.png           # 9:16 手机竖屏对局主界面概念图（含底部抽屉与确认按钮）
```

---

## 二、48 件家具跨品类统一风格母题（Style DNA）与命名映射表

所有独立家具均采用 `{type}_{style}_{color}.png` 统一命名规范；每种风格在灯饰、壁画、摆件三类之间共享**专属非颜色视觉母题**，保证即使在灰度或跨色混搭下也能 0.5 秒一眼归类：

| 风格枚举 (`style`) | 中文重构词 | **跨品类共享视觉母题（非颜色识别锚点）** | `lamp`（灯饰） | `hanging`（壁画） | `curio`（摆件） |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `modern` | **极简** | 平滑无纹纯色几何 + 拱门/圆环 + 极细直线边 | 光面几何半球细杆台灯 | 细直线框拱门圆点抽象画 | 光面镂空甜甜圈陶瓷瓶 |
| `antique` | **古典** | **暖金色巴洛克卷草雕花 + 顶部小皇冠尖顶** | 皇冠金边雕花巴洛克台灯 | 皇冠金边椭圆卷草花框 | 皇冠金边双耳卷草瓷瓶 |
| `retro` | **波普** | **70s 胖圆角 + 复古波浪彩条纹 + 怀旧圆旋钮** | 波浪条纹旋钮蘑菇灯 | 波浪条纹双旋钮复古框画 | 波浪条纹双旋钮天线迷你电视 |
| `unusual` | **奇趣** | **一对尖猫耳异形轮廓 + 金色小星星点缀** | 微笑猫耳星星吊坠台灯 | 猫耳异形睡猫星星挂饰 | 抱金色大星星坐姿小猫摆件 |

**4 种颜色枚举 (`color`)**：`red`（珊瑚红）/ `blue`（天空蓝）/ `yellow`（奶油黄）/ `green`（薄荷绿）。  
**防混色保障**：48 件家具均自带约 2px 暖奶油白贴纸外圈（Sticker Rim），已在 `preview_assembly_demo.png` 中通过**同色墙面叠加同色家具**（如红墙配红兔灯、蓝墙配蓝画框、黄墙配黄电视、绿墙配绿壁画）验证清晰可读。

---

## 三、Compose Multiplatform 5 层渲染与归一化坐标规范

渲染顺序（由底到顶 `Z-Index 0 -> 4`）：
1. **Layer 0**：`bg_backdrop.png`（全屏居中裁切 `ContentScale.Crop`）
2. **Layer 1**：4 个房间各自渲染当前墙色对应的 `wallpaper_{color}.png`
3. **Layer 2**：4 个房间各自叠放对应的 `room_{room}_base.png`
4. **Layer 3**：每个房间按槽位叠放 0–3 件当前摆放的家具 `furniture/{folder}/{prefix}_{style}_{color}.png`（空槽位可绘制半透明虚线圆角框提示玩家可点击添置）
5. **Layer 4**：最顶层叠放 `house_frame.png`，木质梁柱自然遮挡所有房间拼接边缘

### 3.1 `house_frame.png`（`2336×1752`）内 4 个房间的归一化矩形坐标

| 房间 | 归一化 `x` | 归一化 `y` | 归一化 `width` | 归一化 `height` |
| :--- | :---: | :---: | :---: | :---: |
| **卧室 (`bedroom`)** | `0.1387` | `0.1895` | `0.3527` | `0.3459` |
| **浴室 (`bathroom`)** | `0.5081` | `0.1895` | `0.3532` | `0.3459` |
| **客厅 (`livingroom`)** | `0.1387` | `0.5576` | `0.3527` | `0.3419` |
| **厨房 (`kitchen`)** | `0.5081` | `0.5576` | `0.3532` | `0.3419` |

### 3.2 各房间内 3 个交互槽位的推荐归一化锚点（已合图校验落地）

坐标以对应房间矩形为 `[0..1, 0..1]` 基准，`sizeFrac` 为家具正方形边长占房间高度的比例：

| 房间 | 灯饰 `lamp` `(cx, cy, sizeFrac)` | 壁画 `hanging` `(cx, cy, sizeFrac)` | 摆件 `curio` `(cx, cy, sizeFrac)` |
| :--- | :---: | :---: | :---: |
| **卧室** | `(0.115, 0.655, 0.27)` — 左侧床头柜顶面 | `(0.390, 0.260, 0.34)` — 床头上方墙面 | `(0.675, 0.345, 0.24)` — 右侧悬浮木架 |
| **浴室** | `(0.410, 0.435, 0.27)` — 瓷砖裙边台面 | `(0.215, 0.260, 0.30)` — 浴缸上方墙面 | `(0.890, 0.365, 0.23)` — 右侧悬浮木架 |
| **客厅** | `(0.175, 0.725, 0.31)` — 沙发左侧地面 | `(0.480, 0.240, 0.34)` — 沙发上方墙面 | `(0.785, 0.255, 0.23)` — 唱片柜上方木架 |
| **厨房** | `(0.515, 0.465, 0.26)` — 原木厨台台面 | `(0.145, 0.250, 0.30)` — 水槽上方墙面 | `(0.890, 0.380, 0.23)` — 冰箱右侧木架 |

---

## 四、Web (`wasmJs`) 上线前体积优化提示

当前目录保存的是**无损高清母版 PNG**（便于后期二次精修与高分屏裁切）。未来正式接入 Compose Web 时建议一步批量转换：
* 将 `bg_backdrop`、`house_frame`、4 墙纸、4 房间硬装转为 **WebP（质量 85–90）**，48 件家具转为 **128×128 或 192×192 透明 WebP**（或直接加载 3 张压缩后的 4×4 Sprite Sheet 切片渲染），全套美术资源网络传输总体积可压至 **1.5MB–2.5MB 以内**。
