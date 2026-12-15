#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""最小验证：识别结果长按 → 对话框「修改这一笔」→ 直接点保存 → 弹窗关闭但识别弹层仍在。"""
import subprocess, time, re, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"

def sh(*a):
    return subprocess.run([ADB] + list(a), capture_output=True).stdout.decode("utf-8", "ignore")

def dump():
    for _ in range(8):
        sh("shell", "uiautomator", "dump", "/sdcard/w.xml")
        x = sh("shell", "cat", "/sdcard/w.xml")
        if "hierarchy" in x and len(x) > 500:
            return x
        time.sleep(1.2)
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

def texts(x):
    return " | ".join(t for t, b, c in nodes(x) if t.strip())

sh("shell", "am", "force-stop", "com.jizhang.app")
time.sleep(1)
sh("shell", "am", "start", "-n", "com.jizhang.app/.MainActivity",
   "--es", "recog", "/data/data/com.jizhang.app/files/hw_test.jpg")
time.sleep(28)
x = dump()
row = None
for t, b, c in nodes(x):
    if "P信带" in t:
        row = b
        break
if not row:
    print("NO ROW"); raise SystemExit(1)
cx, cy = (row[0] + row[2]) // 2, (row[1] + row[3]) // 2
sh("shell", "input", "swipe", str(cx), str(cy), str(cx), str(cy), "900")
time.sleep(1.6)
x2 = dump()
print("1) 长按后弹窗:", texts(x2)[:120])

# 直接点保存（找最下面的「保存」）
btns = [(t, b) for t, b, c in nodes(x2) if t.strip() == "保存"]
if btns:
    b = btns[-1][1]
    sh("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
    print("2) 点了保存", b)
    time.sleep(1.6)
    x3 = dump()
    t3 = texts(x3)
    print("3) 保存后弹层还在:", "识别到 39 笔" in t3)
    print("   第一行:", [s for s in t3.split(" | ") if "信带" in s or "未识别" in s][:2])
else:
    print("没找到保存按钮:", texts(x2)[:200])
