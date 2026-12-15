#!/usr/bin/env python3
# -*- coding: utf-8 -*-
import re, subprocess, time, xml.etree.ElementTree as ET
ADB = "D:/Tool/AndroidDev/sdk/platform-tools/adb.exe"
def sh(*a): return subprocess.run([ADB]+list(a), capture_output=True).stdout.decode("utf-8","ignore")
def dump():
    sh("shell","rm","-f","/sdcard/ui.xml"); sh("shell","uiautomator","dump","/sdcard/ui.xml")
    return sh("shell","cat","/sdcard/ui.xml")
def nodes(x):
    try: root=ET.fromstring(x)
    except Exception: return []
    return [(n.get("text") or "", tuple(map(int, re.findall(r"-?\d+", n.get("bounds") or ""))))
            for n in root.iter("node") if len(re.findall(r"-?\d+", n.get("bounds") or ""))==4]
def find(x,pat,ex=True):
    for t,b in nodes(x):
        if (t==pat if ex else pat in t): return b
    return None
def ctr(b): return ((b[0]+b[2])//2,(b[1]+b[3])//2)
def tap(b): sh("shell","input","tap",*map(str,ctr(b)))

sh("shell","logcat","-c")
sh("shell","am","force-stop","com.jizhang.app"); time.sleep(1.5)
sh("shell","am","start","-n","com.jizhang.app/.MainActivity"); time.sleep(5)
x=dump(); print("笔数:", re.search(r"共\s*(\d+)\s*笔", " | ".join(t for t,_ in nodes(x))).group(1))
tap(find(x,"＋")); time.sleep(2)
x=dump()
co={k:ctr(find(x,k,True)) for k in ["6",".","⌫","5"] if find(x,k,True)}
for k in ["6","6",".","5"]:
    sh("shell","input","tap",*map(str,co[k])); time.sleep(1.0)
x=dump(); print("金额:", [t for t,_ in nodes(x) if re.match(r"^[\d.]+$",t or "")][:3])
tap(find(x,"保存"))
time.sleep(0.6)
subprocess.run([ADB,"exec-out","screencap","-p"],stdout=open("D:/Tool/Object/Hermes_temp/uitest/dbg_toast.png","wb"))
print("--- 点 (690,1882) ---")
sh("shell","input","tap","690","1882")
time.sleep(2.0)
subprocess.run([ADB,"exec-out","screencap","-p"],stdout=open("D:/Tool/Object/Hermes_temp/uitest/dbg_undo.png","wb"))
x=dump()
tt=" | ".join(t for t,_ in nodes(x) if t)
print("点击后:", tt[:160])
m=re.search(r"共\s*(\d+)\s*笔", tt)
print("笔数:", m.group(1) if m else None)
print("--- 扫描底部区域的可点节点 ---")
for t,b in nodes(x):
    if b[1] > 1700: print(repr(t), b)
print("--- 异常 ---")
log=sh("logcat","-d")
for l in log.splitlines():
    if ("Exception" in l or "jizhang" in l.lower()) and (" E " in l or "FATAL" in l or "Exception" in l):
        print(l[:200])
