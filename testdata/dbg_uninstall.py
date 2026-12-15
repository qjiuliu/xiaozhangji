#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# 卸载前保留备份：点入口 → 导出 zip 到「下载」→ 系统卸载页出现（不确认）
import re, subprocess, time, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
PKG = "com.jizhang.app"
def sh(*a): return subprocess.run([ADB]+list(a), capture_output=True).stdout.decode("utf-8","ignore")
def dump():
    for _ in range(6):
        sh("shell","rm","-f","/sdcard/ui.xml"); sh("shell","uiautomator","dump","/sdcard/ui.xml")
        out = sh("shell","cat","/sdcard/ui.xml")
        if out.strip().startswith("<"):
            try:
                if len(list(ET.fromstring(out).iter("node"))) > 5: return out
            except Exception: pass
        time.sleep(1)
    return out
def nodes(x=None):
    x = x or dump()
    try: root = ET.fromstring(x)
    except Exception: return []
    out=[]
    for n in root.iter("node"):
        m=re.findall(r"-?\d+", n.get("bounds") or "")
        if len(m)==4: out.append((n.get("text") or n.get("content-desc") or "", tuple(map(int,m)), n.get("scrollable")))
    return out
def txt(x=None): return " | ".join(t for t,_,_ in nodes(x) if t)
def find(pat, x=None):
    for t,b,_ in nodes(x):
        if pat in t: return b
    return None

sh("shell","am","force-stop","com.jizhangya.app"); sh("shell","am","force-stop",PKG); time.sleep(1.5)
sh("shell","am","start","-n",PKG+"/.MainActivity"); time.sleep(5)
for _ in range(3):
    if find("本月结余"): break
    sh("shell","input","keyevent","4"); time.sleep(1)
b = find("我的")
sh("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(2.5)
x = dump()
print("我的弹层:", txt(x)[:90])
sc = [(t,bb) for t,bb,s in nodes(x) if s == "true"]
print("可滚动节点:", sc[:2])
for _ in range(3):
    sh("shell","input","swipe","540","1800","540","1100","300"); time.sleep(1)
x = dump()
print("滚动后:", txt(x)[:160])
b = find("卸载前保留一版备份", x)
print("卸载入口:", b)
if b:
    sh("shell","input","tap",str((b[0]+b[2])//2),str((b[1]+b[3])//2))
    time.sleep(6)
    open("D:/Tool/Object/Hermes_temp/uninstall1.png","wb").write(
        subprocess.run([ADB,"exec-out","screencap","-p"],capture_output=True).stdout)
    x = dump()
    print("点击后界面:", txt(x)[:150])
    print("=== 下载目录 ===")
    print(sh("shell","ls","-l","/sdcard/Download/")[:400])
    sh("shell","input","keyevent","4"); time.sleep(1)   # 取消卸载，不真卸
    print("已返回（未确认卸载）:", find("本月结余") is not None)
