#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# 长截图识别：导入选中 + 验证笔数
import re, subprocess, time, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
def sh(*a): return subprocess.run([ADB]+list(a), capture_output=True).stdout.decode("utf-8","ignore")
def dump():
    for _ in range(5):
        sh("shell","rm","-f","/sdcard/ui.xml"); sh("shell","uiautomator","dump","/sdcard/ui.xml")
        out = sh("shell","cat","/sdcard/ui.xml")
        if out.strip().startswith("<"):
            try:
                if len(list(ET.fromstring(out).iter("node"))) > 5: return out
            except Exception: pass
        time.sleep(1)
    return out
def nodes(x):
    try: root = ET.fromstring(x)
    except Exception: return []
    out=[]
    for n in root.iter("node"):
        m=re.findall(r"-?\d+", n.get("bounds") or "")
        if len(m)==4: out.append((n.get("text") or n.get("content-desc") or "", tuple(map(int,m))))
    return out
def txt(x): return " | ".join(t for t,_ in nodes(x) if t)
def find(pat, x=None):
    for t,b in nodes(x or dump()):
        if pat in t: return b
    return None
def tap(b):
    sh("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(1.2)
def shot(n):
    open("D:/Tool/Object/Hermes_temp/"+n+".png","wb").write(
        subprocess.run([ADB,"exec-out","screencap","-p"],capture_output=True).stdout)

x = dump()
print("当前: ", txt(x)[:120])
b = find("导入选中", x)
print("导入按钮:", b)
if b:
    tap(b); time.sleep(2.5)
    x = dump(); t = txt(x)
    print("导入后: ", t[:150])
    m = re.search(r"共\s*(\d+)\s*笔", t)
    print("笔数:", m.group(1) if m else None)
    shot("ocr_imported")
    # 切到 5 月看导入结果
    mb = find("2026年10月", x) or find("年", x)
    print("月份标签:", mb)
