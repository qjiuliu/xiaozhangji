#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""验证：识别结果弹层里长按一行 → 弹出「修改这一笔」→ 改名+改金额 → 保存后行内刷新。"""
import subprocess, time, re, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
SHOT = "D:/Tool/Object/Hermes_temp/"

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

def shot(n):
    subprocess.run([ADB, "exec-out", "screencap", "-p"], stdout=open(SHOT + n, "wb"))

def texts(x):
    return " | ".join(t for t, b, c in nodes(x) if t.strip())

print("启动识别…")
sh("shell", "am", "force-stop", "com.jizhang.app")
time.sleep(1)
sh("shell", "am", "start", "-n", "com.jizhang.app/.MainActivity",
   "--es", "recog", "/data/data/com.jizhang.app/files/hw_test.jpg")
time.sleep(28)
x = dump()
print("弹层:", texts(x)[:160])
shot("hw_after_fix.png")

# 长按第一行（含「未识别商户」的那行）
target = None
for t, b, c in nodes(x):
    if "未识别商户" in t or "P信带" in t:
        target = b
        break
if not target:
    print("没找到可长按的行"); raise SystemExit(1)
cx, cy = (target[0] + target[2]) // 2, (target[1] + target[3]) // 2
print("长按", cx, cy)
sh("shell", "input", "swipe", str(cx), str(cy), str(cx), str(cy), "900")
time.sleep(1.6)
x2 = dump()
print("弹窗:", texts(x2)[:200])

# 在第一个输入框里打字
edits = [(t, b) for t, b, c in nodes(x2) if "EditText" in c]
print("输入框数:", len(edits))
if edits:
    b = edits[0][1]
    sh("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
    time.sleep(0.6)
    sh("shell", "input", "keyevent", "123")   # 光标到末尾
    for _ in range(12):
        sh("shell", "input", "keyevent", "67")  # 退格清空
    sh("shell", "input", "text", "shougong")
    time.sleep(0.5)
    if len(edits) > 1:
        b2 = edits[1][1]
        sh("shell", "input", "tap", str((b2[0] + b2[2]) // 2), str((b2[1] + b2[3]) // 2))
        time.sleep(0.5)
        for _ in range(10):
            sh("shell", "input", "keyevent", "67")
        sh("shell", "input", "text", "7.77")
        time.sleep(0.5)
    x3 = dump()
    if not any(t.strip() == "保存" for t, b, c in nodes(x3)):
        sh("shell", "input", "keyevent", "111")     # 先收键盘，露出按钮
        time.sleep(1.0)
        x3 = dump()
    for t, b, c in nodes(x3):
        if t.strip() in ("保存",):
            sh("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
            print("点了保存")
            break
    time.sleep(1.5)
    x4 = dump()
    print("保存后:", texts(x4)[:200])
    shot("hw_edit_done.png")
