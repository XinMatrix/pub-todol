# TODOL 界面主题

在设置里打开「界面主题」，通过同一组示例待办预览三块区域，点「应用主题」保存。简洁使用原版列表布局，其他主题也沿用相同的行距。功能区高度同时控制按钮文字大小。

- 星轨控制台取材于轨道、刻度与深空配色。[NASA Eyes](https://science.nasa.gov/eyes/)
- 圣诞冬夜借用雪景壁纸的松枝、暖灯与落雪。[Snowfalling Live Wallpapers](https://play.google.com/store/apps/details?id=kisoft.snowfalllivewallpaper)
- 蓝金竞技场借鉴符文世界的蓝晶、金属边线与徽记构图。[Arcane 制作幕后](https://www.netflix.com/tudum/features/arcane-season-two-behind-the-scenes)
- 矩阵终端借鉴 CRT 荧光和竖向符号。[《黑客帝国》视效设计访谈](https://www.ausfilm.com.au/news/20-years-ago-pop-culture-history-was-written-in-australia-with-the-matrix/)
- 像素游戏采用方角和码点装饰。[Retro Mode 像素图标](https://play.google.com/store/apps/details?id=app.moertel.retro.iconpack.neon)

## 美术素材

三张四宫格图由内置 ImageGen 生成。图块顺序均为星轨、冬夜、竞技场、矩阵终端。安卓按区域取图，内容区压低底图亮度，功能区和托盘各使用专用横向区域。

| 区域 | 安卓素材 |
| --- | --- |
| 内容区 | `app/src/main/res/drawable-nodpi/theme_content_art.png` |
| 功能区 | `app/src/main/res/drawable-nodpi/theme_tools_art.png` |
| 底部托盘 | `app/src/main/res/drawable-nodpi/theme_tray_art.png` |

### 生成提示词

**内容区**

> Use case: stylized-concept. Create one square 2×2 texture atlas for TODOL, a personal Android productivity app. Four equal square quadrants filled edge-to-edge, with seams precisely at 50% width and height, no gutters and no borders, each quadrant an independent original wallpaper. Top left: deep-navy orbital science-fiction star chart, icy cyan orbital rings with a bright planet limb and tiny calibrated ticks. Top right: an understated Christmas winter postcard, evergreen branches, ruby red berries, warm brass fairy lights and small falling snow against deep forest green, cream highlights. Bottom left: original dark midnight-lapis and antique brass fantasy tournament aesthetic, finely engraved angular Deco metal, a simple original radial faceted blue crystal emblem and faint hand-painted texture. Bottom right: nearly black CRT terminal texture, sparse luminous emerald columns of invented short numeric and geometric marks with phosphor tails, crisp depth. Prioritize readable silhouettes and polished mobile wallpaper art. Place the visual focus around the center of each quadrant so a wide horizontal center crop remains recognizable. No text, no letters forming words, no UI, no phone frames, no brand names, no game or movie assets, no watermarks.

**功能区**

> Use case: stylized-concept. Make a single square 2 by 2 Android UI texture atlas of four empty FUNCTION TOOLBAR faceplates, equal square quadrants, seams precisely at 50% width and height, no gutter. Each quadrant is very horizontally symmetrical and the same material continues across the entire tile so a central very thin wide crop remains useful as an app toolbar. Top left orbital console: dark matte navy metal, fine cyan machining and calibrated ticks around perimeter, selective electric cyan micro reflections. Top right winter Christmas: warm oxblood lacquered wood with fine antique-gold inlay, a suggestion of fir texture near edges. Bottom left fantasy competition: midnight lapis enamel, refined brass Art Deco incisions, beveled embossed long horizontal bands. Bottom right CRT terminal: black-green smoked glass, restrained fine green scanline bands and tiny abstract LED bars around edges. Empty dark subdued central regions reserved for independently rendered app labels. Product-quality materials, distinct from illustrated wallpapers, original art. No letters, numerals, words, branding, glyph logos, emblems, artificial text, or actual buttons.

**底部托盘**

> Use case: stylized-concept. A single square 2 by 2 texture atlas with four decorative Android app bottom TRAY artwork options, exactly equal square tiles, seams at width and height midpoint and no gutter. Each tile should also work as a wide centered strip with the design centered vertically. Top left: sapphire and cyan instrument deck with a flowing luminous orbital trail and tiny stars, mainly at right and left, deep navy center. Top right: graceful small Christmas garland with snow-dusted pine tips, ruby holly berries, and warm fairy lights curling in from both edges, dark evergreen center. Bottom left: layered brass rails drawing to an original tiny angular diamond at middle, sapphire and black slate relief, luxurious fantasy tournament design. Bottom right: quiet jade phosphor streams and short abstract marks drifting in from corners on a black CRT monitor, with small emerald dots. These are decorative illustrations with a compact composition. Keep the middle band readable under independently rendered labels after a slight dark overlay. No words, phone frames, character art, recognizable franchise assets, watermarks or text.