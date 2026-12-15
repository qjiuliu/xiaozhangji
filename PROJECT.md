# 小账记（原「记账本」）· 项目交接说明

> 给下一个会话 / 维护者看的。**先读这份，再动代码。**
> 最后更新：2026-12-15 · v0.0.3（versionCode 18）
> 远程仓库：Gitee https://gitee.com/n123_55_0/xiaozhangji · GitHub https://github.com/qjiuliu/xiaozhangji （均公开）
> 推送：Gitee 用 `git push https://oauth2:<token>@gitee.com/n123_55_0/xiaozhangji.git main`；
> GitHub 本机直连不通，走 `git -c http.extraHeader="Authorization: basic <base64(user:token)>" push https://ghfast.top/https://github.com/qjiuliu/xiaozhangji.git main`

## 当前状态（2026-12-15）

- 交付物：项目根 **`小账记.apk`** = `v0.0.3 / versionCode 18 / 33,675,152 字节 / sha256 b2989cd3de848b37…`
  桌面副本 `C:\Users\31621\Desktop\小账记\小账记 v0.0.3.apk` 已同步
- 上一版保留：桌面 `小账记\小账记 v0.3.apk`（17）、`小账记 v0.2.apk`（16）
- 测试基线：`testdata/full_test.py` **34/34**；Maestro E2E `.maestro/` **11/11**（见 `TEST-MAESTRO.md`）
- 模拟器上装的是 release 包（arm64 由 API 37 镜像的 arm 翻译跑）；debug 包另装过，用于跑 `run-as` 相关项

**v0.0.3 已打包（2026-12-15）**：① 修日期选择器 11 月看不到 30 号（`CalendarView` 高度 300→340dp + `setShownWeekCount(6)`，BUGFIXES 33）
② 含上一轮 v0.3 全部改动（吸顶去重、月份箭头、滚动缓存、时间弹层「确定」）；③ 新增 Maestro E2E 11 个 flow。

**v0.2 已打包（2026-10-18）**：① 改名「小账记」 ② 开机动画 —— `SplashView.java`（1.5s 招财猫，纯 Canvas，冷启动播一次）。
`assembleRelease` SUCCESSFUL，`full_test` 34/34；release 包已在模拟器安装并启动验证（动画 / 空账本 / FATAL 0）。

**v0.3 已打包（2026-10-31）**：① 修吸顶时出现两个一样的日期 ② 月份箭头只指向「有记录的月份」
（空月跳过、该方向无记录时置灰不可点）③ 吸顶绘制加缓存（滚动 Janky 19.4% → 冷态 5.4%，90th 48ms → 19ms）
④ 修「选了历史时间后确定关不掉时间弹层」—— 见 `CHANGELOG.md` §23、`BUGFIXES.md` 第 31/32 条。

### 下一步待办（按优先级）

1. **真机验证**（最重要，模拟器测不出性能）：装桌面那个 APK，走「记一笔 → 导出 → 卸载 → 重装 → 导入」，
   并感受列表滑动是否卡顿
2. **列表性能**：570 笔 = 约 4,500 个 View 常驻，若要上大数量级得把记录页换 **RecyclerView 虚拟化**（结构性重构）
3. 相机拍照端到端未验证（模拟器抓不到快门按钮）
4. 可选：配图入库前压缩（≤1600px，省 70-85%）；备份加「不含图片」开关

## 一句话

本地记账 App（显示名 **小账记**，包名 `com.jizhang.app` 不变），Android 原生 Java（单 Activity，全代码构建 UI，无 XML 布局）。
7 套主题、多账本（含自定义图标）、离线 OCR（PP-OCR / ONNX Runtime）、拍照配图、
崩溃前自动备份 + 每周自动备份。**数据只存本机，不联网，无账号。**

| 项 | 值 |
|---|---|
| 包名 | `com.jizhang.app` |
| 工程 | `D:\Tool\Object\JiZhangApp` |
| 版本 | `versionName "0.0.3"` · `versionCode 18` 单调递增（覆盖安装靠它） |
| SDK | compileSdk 34 / targetSdk 34 / minSdk 26 |
| 体积 | release 33.66 MB（只打 `arm64-v8a`；debug 另带 `x86_64` 给模拟器） |

## 构建 / 运行 / 安装

```bash
export JAVA_HOME="D:\Tool\AndroidDev\jdk-17"
export GRADLE_USER_HOME="D:\Tool\AndroidDev\gradle-home"
cd "D:/Tool/Object/JiZhangApp"

./gradlew assembleDebug     # 迭代期只跑这个
./gradlew assembleRelease   # 只有用户说「打包」时才跑
```

产物链：`app/build/outputs/apk/release/app-release.apk`
→ 拷成项目根 `记账本.apk` → 拷到桌面 `C:\Users\31621\Desktop\记账本\记账本 v0.1.apk`

- 模拟器：`C:/Users/31621/AppData/Local/Android/Sdk/emulator/emulator.exe -avd Medium_Phone_API_37.0 -no-snapshot-save`
  （D 盘 SDK **没有** system-images，必须用 C 盘这个 SDK 的 emulator）
- adb：`C:/Users/31621/AppData/Local/Android/Sdk/platform-tools/adb.exe`
- Gradle 得钉 JDK 17（`gradle.properties` 里 `org.gradle.java.home`），AS 自带 JBR 25 不兼容
- 构建日志是 CP936 → `iconv -f CP936 -t UTF-8` 后再 grep
- 跟 `app` 同级的一堆 `build*.log` 是历史构建日志，可以忽略/删

## 代码结构

```
app/src/main/java/com/jizhang/app/
  MainActivity.java   7463 行  全部 UI + 业务（单 Activity，代码建视图）
  SplashView.java      432 行  开机动画（1.5s，纯 Canvas，不引资源）
  PpOcr.java           421 行  PP-OCR：ONNX Runtime（DB 检测 → CRNN → CTC）
  Theme.java           387 行  7 套主题 token（颜色/圆角/字面/投影/组件形态）
  Drawables.java       280 行  背景/纹理/形状绘制
  BillOCR.java         138 行  转发 PpOcr（对外接口不变）
app/src/main/assets/           pp_det.onnx(9.9MB) + pp_rec.onnx(4.5MB) + pp_keys.txt(6904 字)
app/src/main/res/values/strings.xml   全部中文文案（改文案只动这里）
```

`MainActivity` 按注释分块，找东西用这些关键词：
`buildRoot` / `paintAgenda` / `renderAgenda` / `agendaSection`（记录页）·
`showAddSheet` / `saveRecord` / `dlgDate` / `showTimePicker`（记一笔）·
`showStats` / `showBackupDlg`（统计·备份弹窗）·
`books()` / `saveBooks` / `curBookId` / `setBook` / `showBookSheet` / `showIconPicker` / `bookRow`（账本）·
`writeBackup` / `readBackup` / `applyRestore` / `writeAutoBackup` / `maybeDailyBackup` / `pruneBackups` / `deleteDownloadsByName`（备份）·
`installCrashGuard` / `checkCrashBackup` / `pruneCrashZips`（崩溃兜底）·
`PpOcr.recognize`（识图）

## 数据存哪（重要，别猜）

| 内容 | 位置 |
|---|---|
| 记录 | SharedPreferences **`jizhang`** → key **`records`**（JSON 数组，退出前 `commit()`） |
| 账本 | 同 prefs `books`：一行 `id<TAB>名字<TAB>图标`（缺第三列 = 老数据，默认 📚；`@b<id>.jpg` = 自定义图） |
| 预算 | prefs `budget_<bookId>_<年>_<月>` |
| 配图 | `files/images/` |
| 账本图标 | `files/bookicon/b<id>.jpg`（512×512 JPEG） |
| 背景 | `files/bg/` |
| 崩溃备份 | `files/crash/crash-<yyyyMMdd-HHmmss>.zip`（只留最近 2 份） |
| 每周备份 | `Download/记账本/自动备份-<本周周一日期>.zip`（只留最近 4 份） |

记录字段：`t` 时间戳(ms) · `b` 账本 id · `type` 0支出/1收入 · `am` 金额 · `cat` 分类 · `note` 备注 · `img` 图片名

**注意：记录不在 `files/data.json`**，是 prefs 里的 `jizhang.xml`（踩过这个坑）。

## 备份体系（4 层）

1. **崩溃兜底**：全局 `UncaughtExceptionHandler` → 进程死前同步写 zip（`commit()`，不用 apply），下次启动弹「上次异常退出了」
2. **每周自动**：当天最后一次退出/切后台时，给「全部账本」写一个包；文件名按周一起算的日期；只留 4 份；
   记住 URI **原地覆盖**（避免 MediaStore 生成 `(1)(2)`）
3. **手动导出/导入**：备份页（系统文件选择器），zip 或 csv
4. **卸载**：已移除 `hasFragileUserData`（不再问「保留数据」）→ **只有下载目录那份自动备份能保底**

导入逻辑：`mergeBooks()` 先补齐账本（含图标）→ 记录**保留各自账本归属**（不再统一倒进当前账本）→
指向未知账本的记录归默认账本；去重键 = 账本 + 分钟 + 类型 + 金额 + 备注。

zip 结构：`data.json`（全部记录）+ `books.json`（全部账本）+ `说明.txt`（人可读）+ `images/*`

## 自测入口（adb，省得手点）

```bash
am start -n com.jizhang.app/.MainActivity --es recog  <图片绝对路径>   # 识图
am start -n com.jizhang.app/.MainActivity --es bill   <xlsx/csv 路径>  # 账单导入
am start -n com.jizhang.app/.MainActivity --es restore <zip 路径>      # 导入备份
am start -n com.jizhang.app/.MainActivity --es setbg  <图片路径>       # 设背景
am start -n com.jizhang.app/.MainActivity --ez autobk true            # 立刻写一次备份
am start -n com.jizhang.app/.MainActivity --ez crashtest true         # 故意崩溃（测兜底）
```

## 测试

| 脚本 | 内容 | 基线 |
|---|---|---|
| `testdata/full_test.py` | 全量 35 项：首屏/四页/记一笔/搜索/统计备份/识图 39 条/账单导入 110·460/崩溃兜底/60 次压力/内存 | **35/35** |
| `testdata/ui_test.py` | UI 交互 24 项 | 24/24 |
| `D:\Tool\Object\Hermes_temp\check_01..12.py` | 分项：账本/撤销/相机/高亮/zip 炸弹/备份删除/单包恢复/图标 | 全 PASS |

打包前必跑 `full_test.py`，别只看编译通过。

## 已知限制 / 坑

- **MediaStore 同名文件**：`insert()` 遇到同名会改名 `(1)`；`owner_package_name=NULL` 的老文件 App 删不掉 →
  现在靠「记住 URI 原地覆盖 + 候选名 `-1..-4` + `displayNameOf()` 核对真实名」兜住
- **模拟器长时间跑会渲染卡死**（文字全消失，形状还在）——重启模拟器即恢复，不是 App bug
- **模拟器相机界面 uiautomator 抓不到快门** → 「拍完回传配图」端到端仍未在模拟器验证
- 模拟器重启会清 `/data/local/tmp` → 测试素材（hw.jpg / al.csv / wx.xlsx）要重推
- zip 炸弹防护：单条目 16MB / 总量 96MB / 600 条目 / 压缩比 400 / 单图 8MB·总 48MB / 记录 20 万条
- release 包不可 `run-as`（debug 才行）；OCR 自测要用 debug 包
- 手写便签识别靠 PP-OCR + 纠错词典 + 日期前缀规则（`NOTE_ENTRY` / `NOTE_DATE_HEAD` / `NOTE_WORDS`），
  改识别逻辑前先跑 `--es recog` 确认 39 条 / 41 行的基线没有退化

## 迭代约定（用户明确要求，别违背）

1. **先出 HTML 设计稿 → 用户看 UI 确认 → 再改代码 → 全面测试 → 最后打包**
2. 迭代期**只 `assembleDebug`**，不要每改一步就打 release；用户说「打包」才打
3. 每次改完 UI 要**留一个运行中的实例**给他看
4. 版本 0.x 递增（0.1→0.2…），**不整体加号**；安装包名字不带「内测」
5. 主题之间是不同组件形态，不只是换颜色；整体布局锁死
6. 回复要极简：结论 + 关键证据，不要长篇报告

## 详细变更历史

- `CHANGELOG.md` §21 —— 开机动画的时间线、实现方式、七套主题材质、验收记录
- **`BUGFIXES.md`** —— 30 条 bug 的修改日志（症状 → 根因 → 修法 → 怎么验证），按严重度分五类：
  数据安全 5 条 / 识图导入 6 条 / 崩溃卡顿泄漏 5 条 / 交互 UI 10 条 / 测试脚本自身的坑 4 条。
  排查问题时先在这里搜症状，大概率已经遇到过。
- `CHANGELOG.md` 按 §1…§20.5 分节，记录每轮做了什么功能、怎么实现的，需要实现细节去那里翻。
