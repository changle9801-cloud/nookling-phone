# 小窝 · 手机版（nookling-phone）

一个开源、本地优先、直连个人 API（BYOK）的**手机端 AI 陪伴桌宠与双层立方体小家**。

- **双层立方体小屋**：不再是电脑上的大平层平面图，而是一只专为竖屏设计的**可单指 360° 旋转的两层立体小盒子**（一楼客厅与书桌、二楼阁楼卧室与书架、木质楼梯上下贯通）。面对镜头的两面外墙会自动剖面隐藏；可随时切换「双层 / 1层 / 2层 / 外壳」。
- **克制的四边探头交互**：默认「平时不在，偶尔从屏幕下 / 左 / 右 / 上边缘探出半个脑袋」问你在干嘛；不理她几秒后自动缩回去零打扰。点她一下，她整只爬上来，头上冒出快捷图标：
  - **👁️ 眼睛（可开关）**：点一下就截取当前一帧屏幕发给你自己的多模态模型，她看懂画面后直接浮窗陪你聊。另有「主动陪刷」**默认开启**：开了无障碍并配好识图模型后，她会定时（默认约 45 秒）自己瞄一眼屏幕，画面有变化才发给模型，不想要可在设置里关掉。截图不落盘，内置银行/支付/密码页自动屏蔽。
  - **💬 聊聊**：不离开当前 App，直接拉出悬浮聊天气泡；开启「应用使用情况」权限后，她能知道你正在看什么软件、看了多久。
  - **🏠 回小家** / **✕ 先回去**。
- **多连接 API 管理 & 本地记忆**：支持在设置页点击按钮一键添加多个连接（**OpenAI、DeepSeek、Claude 原生协议、Gemini、OpenRouter、硅基流动、本地 Ollama、自定义**），可分别指定「日常聊天模型」和「👁️ 点击眼睛看屏模型」，API Key 与分层记忆（私密 / 公开）全部留在手机本地，并带每日调用上限防烧钱。
- **两个人互相串门（零服务器隐私版）**：一键复制只含公开信息的「串门名片」发给朋友，带自家这位去对方双层小屋串门、听她回来讲见闻、带回伴手礼并在一楼茶几上摆出礼物盒，再把「回访纸条」发回给对方。

## 截图

| 双层小屋 | 桌面陪伴 | 角色卡 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/room.jpg" width="260" alt="可旋转的双层小屋，她在一楼客厅"> | <img src="docs/screenshots/desktop.jpg" width="260" alt="她站在手机桌面上，头顶冒出对话气泡"> | <img src="docs/screenshots/character.jpg" width="260" alt="设置页的角色卡：五个角色和多种画风"> |

## 下载

在 [Releases](https://github.com/changle9801-cloud/nookling-phone/releases) 下载最新的 APK，直接安装即可（需要 Android 8.0 及以上）。

## 开发计划

[桌宠陪伴开发清单](docs/companion-roadmap.md) 记录了她的小笔记、自己的生活、你们的默契与共同回忆等后续计划，按批次列出待办和验收场景。

## 代码结构

| 文件 | 做什么 |
| --- | --- |
| `assets/web/room.html`、`room.js` | 可旋转双层立方体小屋（OrbitControls + 动态剖面外墙 + 楼梯上下楼 + 屋内聊天抽屉） |
| `assets/web/pet.html`、`pet.js` | 悬浮桌宠：四边探头 / 爬上来动画、头顶快捷气泡（👁️ 眼睛 / 💬 / 🏠 / ✕）、人物射线点击判定 |
| `assets/web/her.js` | 3D 人物加载、Mixamo 动作裁剪适配与降帧省电循环 |
| `PetService.kt` | 前台保活服务、四边偶发探头调度、敏感应用自动隐藏、👁️ 点眼截屏调度 |
| `ChatOverlay.kt` | 悬浮迷你聊天窗（不切出当前应用即可聊天与看屏） |
| `AppTracker.kt` | 基于 `UsageStatsManager` 识别前台软件与连续观看时长 + 内置隐私黑名单 |
| `KeyboardWatch.kt` | 只感知软键盘弹没弹出、多高（不用无障碍，也不知道你在哪打什么字），好让她打字时让开 |
| `ScreenEyeService.kt` | 无障碍服务：点 👁️ 或「主动陪刷」时截一帧屏幕、感知滑动和前台应用切换、专注锁屏、桌面捉迷藏时找桌面图标的位置和名字（为此声明了 `canRetrieveWindowContent="true"`；代码只在桌面上读图标，不读其他 App 的界面文字和输入框） |
| `Brain.kt` | 本机直连 OpenAI 兼容文本/视觉 API、反幻觉约束、探头问候与串门小剧场生成 |
| `MemoryStore.kt`、`MemoryActivity.kt`、`assets/web/memory.html` | 类桌面版小窝的可见记忆本：三层记忆（认知/经历/没聊完）、当时感觉、自然淡化、中文二字切片相关度召回、手动增删改常驻与一键整理对话 |
| `VisitManager.kt` | 隐私安全的串门名片与回访纸条编解码（绝不含 API Key 与私密记忆） |
| `RoomActivity.kt`、`SettingsActivity.kt` | 小屋主页、串门弹窗、完整权限/探头/角色卡/API 设置页 |

## 构建与安装（含荣耀 Magic V5 说明）

### 命令行构建 APK

```powershell
$env:JAVA_HOME = "A:\Android Studio\jbr"
cd D:\github\nookling-phone
.\gradlew.bat assembleDebug
```

产物位于 `app\build\outputs\apk\debug\app-debug.apk`。

### 安装到手机

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r D:\github\nookling-phone\app\build\outputs\apk\debug\app-debug.apk
```

### 首次使用建议顺序

1. 打开 App，先转一转两层立方体小家，点「设置」。
2. **开启权限**：
   - 悬浮窗权限（必须）；
   - 应用使用情况权限（想让她知道你在看什么软件、看了多久就开）；
   - 无障碍「小窝 · 眼睛看屏」（想点 👁️ 截图给她看、让她主动陪刷或玩桌面捉迷藏就开；本服务声明了 `canRetrieveWindowContent="true"`，系统会提示它能读取屏幕内容，实际只在捉迷藏时读桌面图标的位置和名字，不读输入框；但截图会拍到当时屏幕上显示的内容）；
   - 荣耀手机建议关闭应用启动自动管理并锁后台。
   - 荣耀等手机划掉 App 时会强制停止它，系统随之关掉「眼睛看屏」。在电脑上执行一次下面这行，之后小窝每次打开都会自己把它开回来（只开自己这一项，不动别的无障碍设置）：

     ```powershell
     & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell pm grant org.nookling.phone android.permission.WRITE_SECURE_SETTINGS
     ```

3. **填好 API 与角色卡**：填上接口地址、API Key、聊天模型（若聊天模型不支持识图，可单独填一个看屏视觉模型），点「测试连接」确认畅通。
4. 点「**马上探头试试**」，退回桌面即可看到她从屏幕边缘探出脑袋；点她爬上来，再点她头上的 **👁️** 或 **💬** 开始聊！

## 开源素材与致谢

- [three.js](https://threejs.org)（MIT）
- KayKit : Furniture Bits，Kay Lousberg（CC0，`assets/web/models/kaykit/LICENSE.txt`）
- 人物模型与动作（`assets/web/models/her/`），复用自桌面版小窝（Mixamo 骨骼）
