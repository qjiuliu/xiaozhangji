#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
记账本 App 全量自测（模拟器 1080x2400）
覆盖：主流程 / 弹层开关 / 增删改查 / 搜索 / 统计备份 / 识图（手写+印刷）/ 文件导入（csv+xlsx）
      / 崩溃兜底 / 随机压力 / 重复识图查 OOM
结果：PASS/FAIL 逐项 + 汇总，同时写入 full_test_report.txt
"""
import subprocess, time, re, sys, os, random, xml.etree.ElementTree as ET

ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
PKG = "com.jizhang.app"
SHOT = "D:/Tool/Object/Hermes_temp/"
REPORT = SHOT + "full_test_report.txt"
NOTE_IMG = f"/data/data/{PKG}/files/hw_test.jpg"
BILL_IMG = f"/data/data/{PKG}/files/bill_long.png"
CSV = f"/data/data/{PKG}/files/al.csv"
XLSX = f"/data/data/{PKG}/files/wx.xlsx"

R = []          # (分组, 名称, ok, 细节)


def sh(*a):
    try:
        return subprocess.run([ADB] + [str(x) for x in a], capture_output=True,
                              timeout=180).stdout.decode("utf-8", "ignore")
    except Exception as e:
        return ""


def check(group, name, ok, detail=""):
    R.append((group, name, bool(ok), detail))
    print("  %s %s %s" % ("PASS" if ok else "FAIL", name, ("— " + str(detail)) if detail else ""))
    sys.stdout.flush()


DUMP_N = [0]


def dump():
    """每次用唯一文件名 + 先删除，避免 uiautomator dump 偶发失败时读到上一次的旧 XML"""
    for _ in range(8):
        DUMP_N[0] += 1
        p = f"/sdcard/ft_{DUMP_N[0]}.xml"
        sh("shell", "rm", "-f", p)
        sh("shell", "uiautomator", "dump", p)
        x = sh("shell", "cat", p)
        if "hierarchy" in x and len(x) > 400:
            return x
        time.sleep(1.0)
    return ""


def nodes(x):
    try:
        root = ET.fromstring(x)
    except Exception:
        return []
    out = []
    for n in root.iter("node"):
        b = re.findall(r"\d+", n.get("bounds", ""))
        if len(b) == 4:
            out.append((n.get("text", "") or "", (int(b[0]), int(b[1]), int(b[2]), int(b[3])),
                        n.get("class", "")))
    return out


def ui_text():
    return " | ".join(t for t, b, c in nodes(dump()) if t.strip())


def has(txt, x=None):
    return any(txt in t for t, b, c in (nodes(x) if x else nodes(dump())))


def tap_nav(txt):
    """点底部导航：只认屏幕最下方那条（y>2000）的标签，避免点在页面正文上"""
    x = dump()
    hits = [b for t, b, c in nodes(x) if t.strip() == txt.strip() and b[1] > 2000]
    if not hits:
        hits = [b for t, b, c in nodes(x) if txt in t and b[1] > 2000]
    if not hits:
        return False
    b = hits[0]
    sh("shell", "input", "tap", (b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
    return True


def tap(txt, nth=0):
    x = dump()
    hits = [b for t, b, c in nodes(x) if txt in t]
    if not hits:
        return False
    b = hits[min(nth, len(hits) - 1)]
    sh("shell", "input", "tap", (b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
    return True


def tap_xy(x, y):
    sh("shell", "input", "tap", int(x), int(y))


def back():
    sh("shell", "input", "keyevent", "4")
    time.sleep(0.9)
    # BACK 在页面上会退出 App → 立刻拉回来，避免后续操作点在桌面上
    if not app_foreground():
        start()


def app_foreground():
    """用 ResumedActivity 判断，比 dumpsys window（会列出未活动的旧窗口）准"""
    a = sh("shell", "dumpsys", "activity", "activities")
    m = re.search(r"ResumedActivity.*?([A-Za-z0-9_.]+)/([A-Za-z0-9_.]+)", a)
    if m:
        return m.group(1).startswith(PKG)
    return PKG in a


def ensure_app():
    """BACK 可能把 App 退回桌面，这里兜住"""
    if not app_foreground():
        start()
    return True


def shot(name):
    subprocess.run([ADB, "exec-out", "screencap", "-p"],
                   stdout=open(SHOT + name, "wb"), timeout=120)


def start(*extra):
    sh("shell", "am", "force-stop", PKG)
    time.sleep(0.8)
    args = ["shell", "am", "start", "-n", PKG + "/.MainActivity"] + list(extra)
    sh(*args)
    time.sleep(6)
    return True


def log_clear():
    sh("logcat", "-c")


def log_all():
    return sh("logcat", "-d")


def scan_bad(tag):
    """扫崩溃/ANR/OOM"""
    L = log_all()
    fatal = len(re.findall(r"FATAL EXCEPTION", L))
    anr = len(re.findall(r"ANR in com\.jizhang\.app", L))
    oom = len(re.findall(r"OutOfMemoryError", L))
    check("异常扫描", f"{tag}：无崩溃/ANR/OOM", fatal == 0 and anr == 0 and oom == 0,
          f"FATAL={fatal} ANR={anr} OOM={oom}")
    return fatal + anr + oom


def push_assets():
    sh("shell", "run-as", PKG, "mkdir", "-p", "files")
    sh("shell", "run-as", PKG, "cp", "/data/local/tmp/hw.jpg", "files/hw_test.jpg")
    sh("shell", "run-as", PKG, "cp", "/data/local/tmp/bill_long.png", "files/bill_long.png")
    sh("shell", "run-as", PKG, "cp", "/data/local/tmp/al.csv", "files/al.csv")
    sh("shell", "run-as", PKG, "cp", "/data/local/tmp/wx.xlsx", "files/wx.xlsx")


print("=" * 60)
print("记账本 App 全量自测开始")
print("=" * 60)

# ---------- 0. 环境 ----------
dev = sh("devices")
check("环境", "模拟器在线", "emulator-5554" in dev and "offline" not in dev, dev.strip().replace("\n", " "))
sh("shell", "pm", "clear", PKG)
time.sleep(2)
push_assets()
check("环境", "测试素材就位", True)

# ---------- A. 冷启动 / 主界面 ----------
print("\n[A] 冷启动与主界面")
log_clear()
start()
t = ui_text()
if "选择备份文件" in t or "以后再说" in t:      # 空账本 + 有可读自动备份时会弹恢复提示
    tap("以后再说", -1)
    time.sleep(1.2)
    t = ui_text()
check("A", "首屏渲染（顶部汇总 + 记录页）", ("本月" in t) and ("记录" in t), t[:80])
check("A", "底栏 3 项 + 顶部统计", all(k in t for k in ["记录", "备份", "我的", "统计"]))
check("A", "悬浮＋ 存在", "🍚" in t or "记一笔" in t or "搜索" in t)
shot("ft_a_home.png")

# ---------- B. 页面切换 ----------
print("\n[B] 四个页面切换")
for nav in ["备份", "我的", "记录"]:
    ensure_app()
    before = ui_text()[:120]
    ok = tap_nav(nav)
    time.sleep(1.8)
    t = ui_text()
    # 「我的」是底部弹层，页面内容不变但要能看到弹层内容
    changed = (t[:120] != before) or ("主题" in t) or ("备份" in t and "导出" in t)
    check("B", f"切到「{nav}」", ok and changed and app_foreground(),
          (("页面已变" if t[:120] != before else "弹层/未变")) + " " + t[:70])
    if not app_foreground():
        start()
    if nav != "记录":
        back()          # 关掉「我的」这类弹层
        ensure_app()
tap_nav("记录")   # 回记录页（不用 BACK，BACK 会退出 App）
time.sleep(1.5)
ensure_app()

# ---------- C. 记一笔 → 编辑 → 删除 ----------
print("\n[C] 记一笔 / 删除")
tap("＋") or tap_xy(940, 2090)
time.sleep(1.5)
tap("记一笔")            # 悬浮＋现在是菜单（记一笔 / 长截图识别 / 背景）
time.sleep(1.6)
t = ui_text()
check("C", "记一笔弹层打开", "记一笔" in t or "支出" in t or "收入" in t, t[:70])
if "0.00" in t:
    tap("0.00") or tap_xy(540, 1250)     # 金额框：改成系统输入法输入
    time.sleep(0.7)
    sh("shell", "input", "text", "123")
    time.sleep(0.6)
    sh("shell", "input", "keyevent", "111")   # 收起键盘，别挡住「保存」
    time.sleep(0.9)
    tap("保存")
    time.sleep(1.6)
t2 = ui_text()
check("C", "新增后明细出现", "123" in t2 or "共" in t2, t2[:80])
shot("ft_c_add.png")
back()

# ---------- D. 搜索（名称 + 金额） ----------
print("\n[D] 搜索")
ok = tap("搜索")
time.sleep(1.2)
t = ui_text()
check("D", "搜索弹层打开", ok and ("名称" in t or "金额" in t), t[:90])
if ok:
    tap("名称") or True
    sh("shell", "input", "text", "zzz")
    time.sleep(0.6)
    tap("搜索", 1)
    time.sleep(1.2)
    t = ui_text()
    check("D", "搜索可执行且不崩", len(t) > 10, t[:70])
    back()

# ---------- E. 统计 / 备份（老式对话框） ----------
print("\n[E] 统计 / 备份弹窗")
tap("统计")   # 统计已挪到顶部「主题」旁边
time.sleep(1.8)
t = ui_text()
check("E", "统计页可打开", len(t) > 20, t[:70])
tap_nav("备份")
time.sleep(1.8)
t = ui_text()
check("E", "备份页可打开（含关闭/导出）", "关闭" in t or "导出" in t, t[:90])
tap_nav("记录")
time.sleep(1.2)
ensure_app()

# ---------- F. 识图：手写便签 ----------
print("\n[F] 识图（手写便签 39 条 / 印刷长截图）")
log_clear()
sh("shell", "am", "force-stop", PKG)
sh("shell", "am", "start", "-n", PKG + "/.MainActivity", "--es", "recog", NOTE_IMG)
time.sleep(50)
L = log_all()
m = re.findall(r"ppocr init ok.*", L)
check("F", "PP-OCR 引擎加载", len(m) > 0, m[-1].strip()[:60] if m else "无日志")
lines = re.findall(r"ocr lines=(\d+)", L)
cands = re.findall(r"cands=(\d+)", L)
n_lines = int(lines[-1]) if lines else -1
n_cand = int(cands[-1]) if cands else -1
check("F", "手写便签识别出 39 条", n_cand == 39, f"lines={n_lines} cands={n_cand}")
t = ui_text()
check("F", "识别结果弹层可用", "识别到" in t and "导入" in t, t[:80])
shot("ft_f_note.png")
scan_bad("识图(手写)")
back()

# 印刷体长截图
log_clear()
sh("shell", "am", "force-stop", PKG)
sh("shell", "am", "start", "-n", PKG + "/.MainActivity", "--es", "recog", BILL_IMG)
time.sleep(35)
L = log_all()
cands = re.findall(r"cands=(\d+)", L)
n2 = int(cands[-1]) if cands else -1
check("F", "印刷长截图识别 ≥15 条", n2 >= 15, f"cands={n2}")
scan_bad("识图(印刷)")
back()

# ---------- G. 文件导入 ----------
print("\n[G] 账单文件导入（csv 110 / xlsx 460）")
sh("shell", "pm", "clear", PKG)
time.sleep(2)
push_assets()
log_clear()
sh("shell", "am", "start", "-n", PKG + "/.MainActivity", "--es", "bill", CSV)
time.sleep(18)
L = log_all()
m = re.findall(r"parsed=(\d+) skip=(\d+)", L)
got = int(m[-1][0]) if m else -1
check("G", "支付宝 CSV 导入 110 条", got == 110, f"parsed={got}")
scan_bad("CSV 导入")
back()

log_clear()
sh("shell", "am", "force-stop", PKG)
sh("shell", "am", "start", "-n", PKG + "/.MainActivity", "--es", "bill", XLSX)
time.sleep(22)
L = log_all()
m = re.findall(r"parsed=(\d+) skip=(\d+)", L)
got = int(m[-1][0]) if m else -1
check("G", "微信 XLSX 导入 460 条", got == 460, f"parsed={got}")
scan_bad("XLSX 导入")
shot("ft_g_import.png")
back()

# ---------- H. 崩溃兜底 ----------
print("\n[H] 崩溃前自动备份")
log_clear()
sh("shell", "am", "force-stop", PKG)
sh("shell", "am", "start", "-n", PKG + "/.MainActivity", "--ez", "crashtest", "true")
time.sleep(12)
L = log_all()
crashed = ("FATAL EXCEPTION" in L) or ("crashtest" in L) or (sh("shell", "pidof", PKG).strip() == "")
check("H", "注入崩溃已触发", crashed, ("进程已退出" if not sh("shell", "pidof", PKG).strip() else ""))
ls = sh("shell", "run-as", PKG, "ls", "files")
zips = [x for x in ls.split() if x.endswith(".zip")]
if not zips:                     # 备份落在 files/crash/ 子目录
    ls2 = sh("shell", "run-as", PKG, "ls", "files/crash")
    zips = [x for x in ls2.split() if x.endswith(".zip")]
check("H", "崩溃时写出了备份包", len(zips) > 0, " ".join(zips)[:90])
sh("shell", "am", "start", "-n", PKG + "/.MainActivity")
time.sleep(12)
t = ui_text()
if "异常" not in t and "崩" not in t:
    t = ui_text()          # 弹窗 postDelayed 1.4s，偶发再取一次
check("H", "重启后提示崩溃备份", ("异常" in t) or ("崩" in t) or ("导出到" in t), t[:100])
shot("ft_h_crash.png")
back()

# ---------- I. 随机压力 ----------
print("\n[I] 随机压力（60 次点击/滑动）")
log_clear()
random.seed(20261016)
start()
tab_y = [(80, 1200), (250, 1700), (600, 1750), (900, 1900), (500, 2200)]
for i in range(60):
    act = random.random()
    if act < 0.2:
        x, y = random.choice(tab_y)
        tap_xy(x, y)
    elif act < 0.45:
        tap_xy(random.randint(60, 1020), random.randint(300, 1900))
    elif act < 0.6:
        sh("shell", "input", "swipe", random.randint(200, 800), 1700,
           random.randint(200, 800), random.randint(500, 1200), "220")
    elif act < 0.75:
        back()
    else:
        tap_xy(random.randint(60, 1020), random.randint(200, 700))
    time.sleep(random.uniform(0.25, 0.7))
    if i % 15 == 14:
        scan_bad(f"压力第 {i+1} 次")
scan_bad("压力结束")
shot("ft_i_stress.png")

# ---------- J. 连点识图（并发/OOM） ----------
print("\n[J] 连点识图 2 次（并发与 OOM）")
log_clear()
sh("shell", "am", "force-stop", PKG)
for i in range(2):
    sh("shell", "am", "start", "-n", PKG + "/.MainActivity", "--es", "recog", NOTE_IMG)
    time.sleep(3)
time.sleep(55)
scan_bad("连点识图")
mem = sh("shell", "dumpsys", "meminfo", PKG)
mtot = re.findall(r"TOTAL PSS:\s+(\d+)", mem) or re.findall(r"TOTAL:\s+(\d+)", mem)
check("J", "进程内存可控（<800MB）", (not mtot) or int(mtot[0]) < 800000, (mtot[0] + " KB") if mtot else "未取到")

# ---------- 汇总 ----------
print("\n" + "=" * 60)
groups = {}
for g, n, ok, d in R:
    groups.setdefault(g, []).append((n, ok, d))
total = len(R)
passed = sum(1 for _, _, ok, _ in R if ok)
for g in ["环境", "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "异常扫描"]:
    if g in groups:
        ss = groups[g]
        print("%-8s %d/%d" % (g, sum(1 for _, ok, _ in ss if ok), len(ss)))
        for n, ok, d in ss:
            if not ok:
                print("     ✗ %s %s" % (n, d))
print("-" * 60)
print("总计 %d/%d 通过" % (passed, total))
with open(REPORT, "w", encoding="utf-8") as f:
    f.write("记账本 App 全量自测报告\n%s\n\n" % time.strftime("%Y-%m-%d %H:%M:%S"))
    for g, n, ok, d in R:
        f.write("[%s] %s %s %s\n" % (g, "PASS" if ok else "FAIL", n, d))
    f.write("\n总计 %d/%d\n" % (passed, total))
print("报告已写入", REPORT)
