#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# 弹层开/关回归：每个弹层的 ✕ 必须在屏幕内，且点了能关掉（本次 bug 的回归用例）
import re, subprocess, time, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
PKG = "com.jizhang.app"
res = []
def sh(*a): return subprocess.run([ADB]+list(a), capture_output=True).stdout.decode("utf-8","ignore")
def dump():
    for _ in range(6):
        sh("shell","rm","-f","/sdcard/ui.xml"); sh("shell","uiautomator","dump","/sdcard/ui.xml")
        o = sh("shell","cat","/sdcard/ui.xml")
        if o.strip().startswith("<"):
            try:
                if len(list(ET.fromstring(o).iter("node"))) > 5: return o
            except Exception: pass
        time.sleep(1)
    return o
def nodes(x=None):
    x = x or dump()
    try: r = ET.fromstring(x)
    except Exception: return []
    out = []
    for n in r.iter("node"):
        m = re.findall(r"-?\d+", n.get("bounds") or "")
        if len(m) == 4: out.append((n.get("text") or n.get("content-desc") or "", tuple(map(int, m))))
    return out
def txt(x=None): return " | ".join(t for t,_ in nodes(x) if t)
def find(pat, x=None):
    for t,b in nodes(x):
        if pat in t: return b
    return None
def tap(b, d=1.3):
    sh("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(d)
def tapT(pat, d=1.5):
    b = find(pat)
    if b: tap(b, d); return True
    return False
def shot(n):
    open("D:/Tool/Object/Hermes_temp/"+n+".png","wb").write(
        subprocess.run([ADB,"exec-out","screencap","-p"],capture_output=True).stdout)
def check(name, ok, detail=""):
    res.append((name, bool(ok), detail)); print(("PASS " if ok else "FAIL ")+name+("  "+detail if detail else ""))

h = int(sh("shell","wm","size").split(":")[-1].split("x")[1].strip())

sh("shell","am","force-stop","com.jizhangya.app"); sh("shell","am","force-stop",PKG); time.sleep(1.5)
sh("shell","am","start","-n",PKG+"/.MainActivity"); time.sleep(6)
for _ in range(3):
    if find("本月结余"): break
    sh("shell","input","keyevent","4"); time.sleep(1)

def open_close(label, opener, marker):
    tapT(opener, 2.2)
    x = dump()
    ok_open = find(marker, x) is not None
    xb = find("✕", x)
    inside = xb is not None and xb[1] >= 0 and xb[3] <= h
    check(label+" 弹层打开", ok_open, txt(x)[:40])
    check(label+" 的 ✕ 在屏幕内", inside, "bounds=%s 屏高=%d" % (xb, h))
    if xb:
        tap(xb, 1.8)
    x2 = dump()
    closed = find(marker, x2) is None
    if label == "主题":
        closed = find("换个主题", x2) is None
    check(label+" 点 ✕ 能关掉", closed, txt(x2)[:40])
    if not closed:
        shot("sheet_stuck_" + label)
        sh("shell","input","keyevent","4"); time.sleep(1)

# 主题/我的（底部弹层，有 ✕）
open_close("主题", "我的", "换个主题")
# 统计 / 备份：老式对话框，检查「关闭」按钮能关
def open_close_legacy(label, opener, marker):
    tapT(opener, 2.2)
    x = dump()
    check(label+" 对话框打开", find(marker, x) is not None, txt(x)[:40])
    if tapExactClose("关闭"):
        time.sleep(1.2)
    x2 = dump()
    check(label+" 点「关闭」能关掉", find(marker, x2) is None, txt(x2)[:40])

def tapExactClose(label):
    for t,b in nodes():
        if t == label:
            tap(b, 1.2); return True
    return False

open_close_legacy("统计", "统计", "分类统计")
open_close_legacy("备份", "备份", "导出")
# 记一笔（加号菜单 → 记一笔）
tapT("＋", 1.5)
x = dump()
check("加号菜单打开", find("长截图识别", x) is not None and find("背景", x) is not None, txt(x)[:60])
tapT("记一笔", 2.2)
x = dump()
xb = find("✕", x)
check("记一笔 弹层打开", find("保存", x) is not None, txt(x)[:40])
check("记一笔 的 ✕ 在屏幕内", xb is not None and xb[1] >= 0, "bounds=%s" % (xb,))
if xb: tap(xb, 1.5)
x2 = dump()
check("记一笔 点 ✕ 能关掉", find("保存", x2) is None, txt(x2)[:40])
if find("保存", x2) is not None: shot("sheet_stuck_add")
# 背景（加号 → 背景）
tapT("＋", 1.5)
tapT("背景", 2.2)
x = dump()
xb = find("✕", x)
check("背景 弹层打开", find("选一张图片", x) is not None)
check("背景 的 ✕ 在屏幕内", xb is not None and xb[1] >= 0, "bounds=%s" % (xb,))
if xb: tap(xb, 1.5)
x2 = dump()
check("背景 点 ✕ 能关掉", find("选一张图片", x2) is None)

print("\n==== 汇总 ====")
ok = sum(1 for _,o,_ in res if o)
print("%d/%d 通过" % (ok, len(res)))
for n,o,d in res:
    if not o: print("  未通过: "+n+"  "+d)
