#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""手写便签识别：截图结果弹层 → 点「全部导入」→ 截图记录页。"""
import subprocess, time, re, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
SHOT = "D:/Tool/Object/Hermes_temp/"

def sh(*a):
    return subprocess.run([ADB] + list(a), capture_output=True).stdout.decode("utf-8", "ignore")

def dump():
    for _ in range(6):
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
        t = n.get("text", "") or ""
        b = n.get("bounds", "")
        m = re.findall(r"\d+", b)
        if len(m) == 4:
            out.append((t, (int(m[0]), int(m[1]), int(m[2]), int(m[3]))))
    return out

def shot(name):
    subprocess.run([ADB, "exec-out", "screencap", "-p"], stdout=open(SHOT + name, "wb"))
    print("shot", name)

def tap_text(txt, nth=0):
    x = dump()
    hits = [b for t, b in nodes(x) if txt in t]
    if not hits:
        print("NOT FOUND", txt); return False
    b = hits[min(nth, len(hits) - 1)]
    sh("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
    print("tap", txt, "->", b)
    return True

sh("shell", "am", "force-stop", "com.jizhang.app")
time.sleep(1)
sh("shell", "am", "start", "-n", "com.jizhang.app/.MainActivity",
   "--es", "recog", "/data/data/com.jizhang.app/files/hw_test.jpg")
time.sleep(26)
shot("hw_sheet.png")
x = dump()
for t, b in nodes(x):
    if t.strip():
        print("  UI:", t.replace("\n", " ")[:30], b)
