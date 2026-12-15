# 小账记 · Maestro E2E 测试

> 工具：Maestro CLI **2.14.0**（`D:\Tool\AndroidDev\maestro\bin\maestro.bat`，需 `JAVA_HOME=D:\Tool\AndroidDev\jdk-17`）
> 方法论来自技能 `maestro-mobile-testing`（skills.sh · tovimx，MIT）
> 设备：`emulator-5554`（Android 17，1080×2400）

## 怎么跑

```bash
export JAVA_HOME="D:/Tool/AndroidDev/jdk-17"
cd D:/Tool/Object/JiZhangApp
D:/Tool/AndroidDev/maestro/bin/maestro.bat --device emulator-5554 test \
  --test-output-dir .maestro/out .maestro/
```

单个 flow：把 `.maestro/` 换成具体文件名。报告/截图落在 `.maestro/out/<时间>/<flow>/`。

## flow 清单

| 文件 | 覆盖 | 关键断言 |
|---|---|---|
| `01-launch.yaml` | 冷启动（含 1.5s 开机动画）进首页 | 「本月支出」「记录」「搜索」可见 |
| `02-add-record.yaml` | FAB → 记一笔 → 输入金额 → 保存 | 弹层「保存」可见 → 保存后回到「本月支出」（必须先 `waitForAnimationToEnd`，且跑完会多一条 ¥12.34 记录）|
| `03-search.yaml` | 搜索弹层 → 输入金额 → 搜索 | 弹层提示文案可见；结果出现（无「没有匹配的记录」）。**依赖 02 留下的记录**（当前月为空时会失败），所以按编号顺序跑 |
| `04-month-nav.yaml` | ‹ › 切月 | 切月后首页汇总区仍在 |
| `05-date-picker.yaml` | 记一笔 → 消费时间 → 选日期 → 昨天 → 确定；再选 11 月 30 日 | BUGFIXES 32（确定能关弹层）、33（11 月 30 号可选） |
| `06-theme.yaml` | 主题切夜灯 → 切回自然有机 | 切完回首页，弹层已关 |
| `07-stats.yaml` | 统计弹层 | 「分类统计」可见 → 关闭 |
| `08-backup.yaml` | 备份弹层 | 「数据备份 · 导入导出」可见 → 关闭 |
| `09-mine.yaml` | 底部「我的」（设置弹层：主题+备份） | 「换个主题」「备份」→ 完成 |
| `10-budget.yaml` | 预算弹层 | 「设置本月预算 · …」→ 取消 |
| `11-ledger.yaml` | 账本弹层 | 「新建账本」「重命名」→ ✕ 关闭 |

## 写 flow 时踩到的坑（给下一个人）

1. **FAB 是 Canvas 自绘 View，没有文本** → `tapOn: point: "975,2035"`（不能 `tapOn: "记一笔"`，那是菜单项）。
2. **百分比坐标 `"90%,85%"` 点不中 FAB**（实测无效），用绝对像素。
3. **开机动画 1.5s 期间点的所有东西都会被吞**（主界面文本在无障碍树里已「可见」，但被 SplashView 盖住）→ 首页断言后先 `waitForAnimationToEnd` 再点。
4. **`tapOn` 文本是正则完全匹配**：`"12.34"` 匹配不到 `"-¥12.34"`，要写 `".*12\\.34.*"`。
5. **中文输入 `inputText` 不可靠** → 用数字（搜「12」）或英文。
6. **CalendarView 月份箭头是内部 ImageView 无文本** → 坐标 `"156,1505"`（日历高 340dp 时）。
7. **日历日期格子的坐标是原始像素**，别按截图缩略图算。
8. **点主题选项 = 立即应用 + 关弹层**（没有「完成」确认），只有从「我的」进入时才有「完成」。
9. Maestro 在 Windows 控制台中文输出是 GBK 乱码（`| iconv -f CP936 -t UTF-8` 可读），**断言本身按 UTF-8 正常工作**。
10. 测完记得删掉测试记录（02 会写入一条 ¥12.34）。

## 环境状态

模拟器数据库里有 570 笔历史数据（9 月 131 笔 / 10 月 66 笔 等），跑完 02 后记得清理新增的那条。
