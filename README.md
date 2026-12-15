# 小账记 · 安卓记账 App

一个简单好用的记账 App：**打开就能记一笔，数据只存在自己的手机里**。不注册、不登录、不联网、不申请权限。

<img src="docs/screenshots/home.png" width="32%" /> <img src="docs/screenshots/splash.png" width="32%" />

## 能做什么

- **记一笔**：支出 / 收入，4 个分类（吃饭、交通、购物、其他），可写备注、加图片凭证、改消费时间
- **看本月**：顶部大字是本月支出，下面有收入、笔数、日均
- **按天看流水**：记录按日期分组，日期栏吸顶跟着滚动
- **按月翻**：点 ‹ › 切月份，没记录的月份自动跳过
- **搜索**：按备注 / 分类 / 金额查（当前月份内）
- **统计**：本月各分类占比
- **预算**：设月度预算，超支变红
- **备份与迁移**：导出 .zip / 导出 .csv；导入微信、支付宝账单（xlsx / csv）；每天自动备份到「下载/小账记」
- **7 套主题**：自然有机、原始结构感、纵深空间、编辑式极繁、软浮雕、夜灯、莫兰迪
- **开机动画**：1.5 秒招财猫

## 怎么运行

需要 JDK 17 和 Android SDK（compileSdk 34）。

```bash
./gradlew assembleDebug      # 调试包（模拟器 / 真机都能装）
./gradlew assembleRelease    # 正式包：app/build/outputs/apk/release/app-release.apk
```

装到手机：把 APK 发到手机（微信文件传输助手即可）→ 点开 → 允许安装未知来源。

> 仓库里不包含 APK（已忽略），请自己编译。

## 数据存在哪

全部在 App 私有目录里（SharedPreferences + `files/images/`），卸载会清空。想更保险就用「备份 → 导出备份」存一份到自己选的地方。

## 目录

```
app/src/main/java/com/jizhang/app/   MainActivity.java（主界面全部逻辑）
                                     SplashView.java（开机动画）
                                     Theme.java（7 套主题配色）
app/src/main/assets/                 OCR 识别模型（截图 / 账单识别）
.maestro/                            Maestro 端到端测试（11 个 flow）
testdata/                            测试脚本与样例账单
design/                              HTML 设计稿
```

## 文档

| 文件 | 内容 |
|---|---|
| `CHANGELOG.md` | 每一版改了什么（完整变更历史） |
| `PROJECT.md` | 给接手的人：结构、构建、测试基线、迭代约定 |
| `BUGFIXES.md` | 修过的 bug 记录（症状 → 原因 → 修法） |
| `TEST-MAESTRO.md` | Maestro E2E 测试报告 |

## 版本

当前 **v0.0.3**（versionCode 18）· 包名 `com.jizhang.app` · minSdk 26 / targetSdk 34 · 纯 Java，无第三方依赖。
